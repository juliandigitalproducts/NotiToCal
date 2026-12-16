// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal

import de.juliandigitalproducts.notitocal.analysis.Analyzer
import de.juliandigitalproducts.notitocal.analysis.CloudLlmClient
import de.juliandigitalproducts.notitocal.analysis.Decision
import de.juliandigitalproducts.notitocal.analysis.Hybrid
import de.juliandigitalproducts.notitocal.analysis.LlmJson
import de.juliandigitalproducts.notitocal.analysis.OnDeviceLlm
import de.juliandigitalproducts.notitocal.analysis.Prompt
import de.juliandigitalproducts.notitocal.analysis.Pseudonymizer
import de.juliandigitalproducts.notitocal.analysis.RuleEngine
import de.juliandigitalproducts.notitocal.analysis.StyleTemplates
import de.juliandigitalproducts.notitocal.analysis.TextNormalizer
import de.juliandigitalproducts.notitocal.data.AiEngine
import de.juliandigitalproducts.notitocal.data.AppSettings
import de.juliandigitalproducts.notitocal.data.LocationRecognitionMode
import de.juliandigitalproducts.notitocal.data.ProviderType
import de.juliandigitalproducts.notitocal.model.Captured
import de.juliandigitalproducts.notitocal.model.Detection
import de.juliandigitalproducts.notitocal.model.Kind
import de.juliandigitalproducts.notitocal.model.SourceType
import de.juliandigitalproducts.notitocal.model.Why
import de.juliandigitalproducts.notitocal.net.Http
import de.juliandigitalproducts.notitocal.output.Privacy
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDateTime
import java.util.TimeZone

/**
 * Erkennungstest mit 40 Nachrichten (20 de, 20 en, 9 Nicht-Termine) aus `src/test/resources/erkennung40/faelle.json`,
 * festes "jetzt" Mo 30.11.2026 09:15 Europe/Berlin. Jede Nachricht läuft den Weg der App ab der Analyse:
 * Erkennungsmodus MEDIUM (Pipeline: Regeln ab 0.75 sicher, sonst Analyzer) → Analyzer (Selbst-/Debugtext, Vorfilter,
 * Engine) → Stilvorlage für Regel-Einträge → [Analyzer.decide] (Schwellen, Vergangenheit, Standarddauer).
 * Nicht enthalten: Benachrichtigungsfilter, Gesprächs-Zusammenführung, Ortssuche im Netz, Duplikatprüfung, Schreiben.
 *
 * Varianten:
 * - `regeln`: App-Standard (Engine "Regeln"), läuft immer, ohne Netz.
 * - `ondevice-medium` / `ondevice-modell`: Engine "On-Device" mit dem in der App empfohlenen Qwen 2.5 1.5B Instruct.
 *   Der einzige Ersatz: statt MediaPipe (läuft nur auf Android) erzeugt Ollama die Antwort – dasselbe Grundmodell,
 *   aber GGUF Q4_K_M statt der .task-Datei q8, mit dem Qwen-Chat-Template der App (per Reflection aus OnDeviceLlm),
 *   demselben Prefill und dem Sampling der App (topK 40, Temperatur aus den Einstellungen), Seed 0.
 *   `ondevice-medium` = App-Standardmodus MEDIUM, `ondevice-modell` = jede Nachricht geht ans Modell (THOROUGH).
 * - `prompt-voll`: Engine Cloud/LAN mit dem vollen System-Prompt der App über den echten [CloudLlmClient] (Provider
 *   Ollama, wie auch der eigene Server im Ollama-Modus) – Beispielmodell [VOLL_MODELL], kein App-Standard.
 *
 * Die Modell-Varianten laufen nur mit `NOTITOCAL_ERKENNUNG_LLM=1` und erreichbarem Ollama (sonst übersprungen):
 * `NOTITOCAL_ERKENNUNG_LLM=1 ./gradlew --offline :app:testDebugUnitTest --tests '*Erkennung40Test*'`
 * Berichte: `app/build/reports/erkennung40-<variante>.md` und `.json`. Der Test misst nur; rot wird er bei kaputten
 * Testdaten, nicht bei schlechter Trefferquote.
 */
class Erkennung40Test {
  companion object {
    const val OLLAMA = "http://127.0.0.1:11434"
    val ONDEVICE_MODELL: String = System.getenv("NOTITOCAL_ONDEVICE_MODELL") ?: "qwen2.5:1.5b-instruct"
    val VOLL_MODELL: String = System.getenv("NOTITOCAL_VOLL_MODELL") ?: "gemma4:latest"
    /** Nutzersprache des Testgeräts (Prompt.userLanguage / Pipeline-Sprache). */
    const val SPRACHE = "German"
    const val SPRACHE_TAG = "de"
    val ISO: java.time.format.DateTimeFormatter = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")
  }

  private val savedZone = TimeZone.getDefault()
  @Before fun pinZone() { TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin")) }
  @After fun restoreZone() { TimeZone.setDefault(savedZone) }

  data class Erwartung(val kind: Kind, val start: String?, val end: String?, val allDay: Boolean, val titel: List<String>, val ort: String?)
  data class Fall(val id: String, val sprache: String, val quelle: String, val merkmal: String, val text: String, val erwartet: Erwartung)

  data class Lauf(
    val fall: Fall,
    val detection: Detection,
    val decision: Decision,
    val why: Why,
    val ms: Long,
    val modellMs: Long?,
    val modellAntwort: String?,
    val weg: String,
  ) {
    val istTermin get() = detection.kind == Kind.EVENT && decision != Decision.IGNORE
    private val e get() = fall.erwartet
    val positiv get() = e.kind == Kind.EVENT
    val erkanntRichtig get() = istTermin == positiv
    /**
     * Zeit so, wie die App sie in den Kalender schreibt: über Detection.startDateTime()/endDateTime() (Sekunden und
     * Offsets wie "10:00:00-05:00" werden dort in die Gerätezeit umgerechnet), ganztägig nur das Datum.
     */
    private fun norm(dt: LocalDateTime?, erwartet: String?) =
      dt?.let { if (erwartet != null && 'T' !in erwartet) it.toLocalDate().toString() else it.format(ISO) }
    val start get() = norm(detection.startDateTime(), e.start)
    val ende get() = norm(detection.endDateTime(), e.end)
    val startOk get() = istTermin && start == e.start
    val endeOk get() = istTermin && (e.end == null || ende == e.end)
    val ganztagOk get() = istTermin && detection.allDay == e.allDay
    val titelOk get() = istTermin && (e.titel.isEmpty() || e.titel.any { detection.title.contains(it, ignoreCase = true) })
    val ortOk get() = istTermin && e.ort.let { ort -> ort == null || detection.location?.contains(ort, ignoreCase = true) == true }
    val vollOk get() = if (positiv) startOk && endeOk && ganztagOk && titelOk && ortOk else !istTermin
    fun probleme(): List<String> = buildList {
      if (positiv && !istTermin) add("nicht erkannt (${detection.kind}/${why.name})")
      if (!positiv && istTermin) add("FALSCHER Termin ${detection.start}")
      if (positiv && istTermin) {
        if (!startOk) add("Start $start statt ${e.start}")
        if (!endeOk) add("Ende $ende statt ${e.end}")
        if (!ganztagOk) add("ganztägig ${detection.allDay}")
        if (!titelOk) add("Titel")
        if (!ortOk) add("Ort '${detection.location}' statt ~${e.ort}")
      }
    }
  }

  private fun laden(): Pair<LocalDateTime, List<Fall>> {
    val raw = javaClass.classLoader!!.getResource("erkennung40/faelle.json")!!.readText()
    val root = Json.parseToJsonElement(raw).jsonObject
    fun JsonObject.s(k: String) = this[k]?.jsonPrimitive?.contentOrNull
    val faelle = root["faelle"]!!.jsonArray.map { el ->
      val o = el.jsonObject
      val x = o["erwartet"]!!.jsonObject
      Fall(
        o.s("id")!!, o.s("sprache")!!, o.s("quelle")!!, o.s("merkmal")!!, o.s("text")!!,
        Erwartung(
          Kind.valueOf(x.s("kind")!!), x.s("start"), x.s("end"), x["allDay"]?.jsonPrimitive?.booleanOrNull ?: false,
          x["titel"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty(), x.s("ort"),
        ),
      )
    }
    return LocalDateTime.parse(root.s("jetzt")!!) to faelle
  }

  // ---------------------------------------------------------------------------------------------------------------
  // Der Weg der App (Pipeline.process → Analyzer.analyze → Analyzer.decide), mit einem austauschbaren Modellaufruf.

  /** Ein Modellaufruf, der die Zeit misst. */
  private class Modell(val call: suspend (system: String, user: String, prefill: String) -> String) {
    var ms = 0L
    var antwort: String? = null
    suspend operator fun invoke(system: String, user: String, prefill: String): String {
      val t = System.nanoTime()
      return call(system, user, prefill).also { ms += (System.nanoTime() - t) / 1_000_000; antwort = it }
    }
  }

  /** Analyzer.analyze, Zweig für Zweig wie in der App; nur der Modellaufruf ist [modell]. */
  private suspend fun analyzer(c: Captured, s: AppSettings, now: LocalDateTime, modell: Modell?): Detection {
    if (RuleEngine.isSelfOrDebugText(c.text)) return Detection(Kind.NONE, confidence = 0.0, reason = "self/debug text", engine = "rules")
    val cleanText = RuleEngine.stripDebugAndSystemText(c.text)
    val rules = { RuleEngine.analyze(cleanText, c.sender, now, s.defaultEventMinutes, s.addressSuggestions, null) }
    if (s.engine == AiEngine.RULES) return rules()
    Analyzer.prefilterRelevance(c.text, s, now, hasImage = false)?.let { relevance ->
      if (relevance < s.prefilterThreshold) {
        return Detection(
          Kind.NONE, confidence = 1 - relevance, reason = "pre-filter (%.2f)".format(relevance), engine = "rules",
          why = Why.PREFILTER.name, whyValue = relevance, whyLimit = s.prefilterThreshold,
        )
      }
    }
    return try {
      if (s.engine == AiEngine.ON_DEVICE) {
        val masked = Pseudonymizer.apply(c.text, s.aliases)
        val raw = modell!!(
          Pseudonymizer.apply(Prompt.compact(now, SPRACHE, s.eventTemplateId, s.taskTemplateId), s.aliases),
          "Message: " + masked.take(1500),
          Prompt.COMPACT_PREFILL,
        )
        val parsed = LlmJson.parse(raw, "on-device")?.copy(rawAnswer = raw.take(800))
        val llm = parsed?.let { Pseudonymizer.restoreIf(it, s) }
        val mergeText = if (s.restoreAliases) cleanText else masked
        val answer = if (s.restoreAliases) Pseudonymizer.reverse(raw, s.aliases) else raw
        val refused = parsed == null && LlmJson.isRefusal(raw)
        val merged = Hybrid.merge(llm, rules(), mergeText, now, s.defaultEventMinutes, refused).copy(rawAnswer = answer.take(800))
        return RuleEngine.sanitizeDetection(merged, cleanText, c.sender)
      }
      val system = Pseudonymizer.apply(Prompt.system(s, now, SPRACHE), s.aliases)
      val user = Pseudonymizer.apply(Prompt.user(c.copy(text = cleanText), s), s.aliases)
      val raw = modell!!(system, user, "")
      val parsed = LlmJson.parse(raw, "voll")?.copy(rawAnswer = raw.take(800)) ?: error("Unreadable answer: ${raw.take(120)}")
      val checked = Hybrid.checkModelAnswer(Pseudonymizer.restoreIf(parsed, s), cleanText, now, s.defaultEventMinutes)
      RuleEngine.sanitizeDetection(checked, cleanText, c.sender)
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
      throw e
    } catch (e: Exception) {
      if (s.fallbackToRules) rules().copy(reason = "AI failed (${e.message?.take(80)}), rules used")
      else Detection(Kind.NONE, reason = "AI error: ${e.message?.take(160)}", engine = "error", why = Why.AI_ERROR.name)
    }
  }

  private fun lauf(f: Fall, s: AppSettings, now: LocalDateTime, modell: Modell?): Lauf = runBlocking {
    val c = Captured(SourceType.NOTIFICATION, packageName = "test.${f.quelle.lowercase().filter { it.isLetter() }}", appLabel = f.quelle, text = f.text)
    val t0 = System.nanoTime()
    var weg = "analyzer"
    // Pipeline, Erkennungsmodus MEDIUM / THOROUGH / FAST
    val raw = when (s.locationRecognitionMode) {
      LocationRecognitionMode.FAST -> RuleEngine.analyze(RuleEngine.stripDebugAndSystemText(c.text), c.sender, now, s.defaultEventMinutes, s.addressSuggestions, null).also { weg = "regeln" }
      LocationRecognitionMode.MEDIUM -> {
        val r = RuleEngine.analyze(RuleEngine.stripDebugAndSystemText(c.text), c.sender, now, s.defaultEventMinutes, s.addressSuggestions, null)
        if (r.kind != Kind.NONE && r.confidence >= 0.75) r.also { weg = "regeln (≥0.75)" } else analyzer(c, s, now, modell)
      }
      LocationRecognitionMode.THOROUGH -> analyzer(c, s, now, modell)
    }
    if (weg == "analyzer") weg = when {
      raw.why == Why.PREFILTER.name -> "vorfilter"
      raw.engine == "rules" && s.engine != AiEngine.RULES -> "regeln (KI-Fehler)"
      else -> raw.engine.ifBlank { "?" }
    }
    // Pipeline.styled: Absender im Titel, Stilvorlage für Regel-Einträge
    val styled = StyleTemplates.applyToRuleEntry(Privacy.titleForTargets(raw, c.sender, s), s.eventTemplateId, s.taskTemplateId, SPRACHE_TAG, withMessage = s.storeMessageText)
    val o = Analyzer.decide(styled, c.text, s, now)
    val ms = (System.nanoTime() - t0) / 1_000_000
    Lauf(f, o.detection, o.decision, o.why, ms, modell?.ms?.takeIf { modell.antwort != null }, modell?.antwort, weg)
  }

  // ---------------------------------------------------------------------------------------------------------------
  // Modellaufrufe

  private fun ollamaHat(modell: String): Boolean = runCatching {
    val con = URL("$OLLAMA/api/tags").openConnection() as HttpURLConnection
    con.connectTimeout = 2000; con.readTimeout = 5000
    val body = con.inputStream.bufferedReader().readText()
    Json.parseToJsonElement(body).jsonObject["models"]!!.jsonArray.any { it.jsonObject["name"]?.jsonPrimitive?.content == modell }
  }.getOrDefault(false)

  /** Das Chat-Template, das die App an MediaPipe gibt (OnDeviceLlm.format, privat). */
  private fun appTemplate(template: String, system: String, user: String): String {
    val m = OnDeviceLlm::class.java.getDeclaredMethod("format", String::class.java, String::class.java, String::class.java)
    m.isAccessible = true
    return m.invoke(OnDeviceLlm, template, system, user) as String
  }

  /** OnDeviceLlm.complete mit Ollama statt MediaPipe: gleicher Prompt-Text, gleiches Prefill, gleiches Sampling. */
  private fun onDeviceModell(s: AppSettings) = Modell { system, user, prefill ->
    val prompt = appTemplate(s.onDeviceTemplate, system, user) + prefill
    val body = buildJsonObject {
      put("model", ONDEVICE_MODELL)
      put("prompt", prompt)
      put("raw", true)
      put("stream", false)
      putJsonObject("options") {
        put("temperature", s.temperature); put("top_k", 40); put("top_p", 1.0); put("seed", 0)
        put("num_predict", s.maxTokens)
        put("num_ctx", maxOf(1024, s.maxTokens + 768)) // LlmInferenceOptions.setMaxTokens in OnDeviceLlm
      }
    }
    val res = Http.postJson("$OLLAMA/api/generate", body.toString(), emptyMap(), 120_000)
    val text = Json.parseToJsonElement(res).jsonObject["response"]?.jsonPrimitive?.contentOrNull.orEmpty()
    TextNormalizer.fixEncoding(prefill + text)
  }

  /** Der echte CloudLlmClient (Provider Ollama) mit dem vollen System-Prompt. */
  private fun vollModell(s: AppSettings): Modell {
    val client = CloudLlmClient(s, "")
    return Modell { system, user, _ -> client.complete(system, user, null, null) }
  }

  // ---------------------------------------------------------------------------------------------------------------
  // Bericht

  private fun quote(n: Int, von: Int) = "$n/$von (${if (von == 0) "–" else "%.0f %%".format(100.0 * n / von)})"

  private fun bericht(variante: String, titel: String, now: LocalDateTime, rs: List<Lauf>): String {
    val md = buildString {
      appendLine("## $titel")
      appendLine()
      appendLine("jetzt = $now (Mo) Europe/Berlin · ${rs.size} Nachrichten")
      appendLine()
      appendLine("| Gruppe | vollständig korrekt | Termin ja/nein | Start | Ende | ganztägig | Titel | Ort | FP | FN | Ø ms | max ms |")
      appendLine("|---|---|---|---|---|---|---|---|---|---|---|---|")
      fun zeile(name: String, g: List<Lauf>) {
        val pos = g.filter { it.positiv }
        val mitOrt = pos.filter { it.fall.erwartet.ort != null }
        val mitEnde = pos.filter { it.fall.erwartet.end != null }
        appendLine(
          "| $name | ${quote(g.count { it.vollOk }, g.size)} | ${quote(g.count { it.erkanntRichtig }, g.size)} | " +
            "${quote(pos.count { it.startOk }, pos.size)} | ${quote(mitEnde.count { it.endeOk }, mitEnde.size)} | " +
            "${quote(pos.count { it.ganztagOk }, pos.size)} | ${quote(pos.count { it.titelOk }, pos.size)} | " +
            "${quote(mitOrt.count { it.ortOk }, mitOrt.size)} | ${g.count { !it.positiv && it.istTermin }} | ${pos.count { !it.istTermin }} | " +
            "${g.map { it.ms }.average().toLong()} | ${g.maxOf { it.ms }} |",
        )
      }
      zeile("gesamt", rs)
      rs.groupBy { it.fall.sprache }.forEach { (k, g) -> zeile(k, g) }
      appendLine()
      appendLine("Start/ganztägig/Titel: über alle ${rs.count { it.positiv }} Termine (nicht erkannt = falsch); Ende nur, wo die Nachricht ein Ende/eine Dauer nennt; Ort nur, wo ein Ort erwartet wird.")
      val wege = rs.groupingBy { it.weg }.eachCount()
      appendLine("Entschieden durch: " + wege.entries.joinToString(", ") { "${it.key} ${it.value}×" })
      appendLine("Entscheidungen: " + rs.groupingBy { it.decision }.eachCount().entries.joinToString(", ") { "${it.key} ${it.value}×" })
      appendLine()
      appendLine("| id | Nachricht | Ergebnis | Start | Ende | ganzt. | Titel | Ort | Weg | ms | Befund |")
      appendLine("|---|---|---|---|---|---|---|---|---|---|---|")
      val cell = { s: String? -> s.orEmpty().replace("|", "\\|").replace("\n", " ⏎ ") }
      rs.forEach { r ->
        val d = r.detection
        appendLine(
          "| ${r.fall.id} | ${cell(r.fall.text.take(70))} | ${d.kind}/${r.decision} | ${cell(d.start)}${if (r.start != null && r.start != d.start) " → " + r.start else ""} | ${cell(d.end)} | ${if (d.allDay) "ja" else ""} | " +
            "${cell(d.title)} | ${cell(d.location)} | ${r.weg} | ${r.ms} | ${if (r.vollOk) "✅" else "❌ " + cell(r.probleme().joinToString("; "))} |",
        )
      }
    }
    val json = buildJsonArray {
      rs.forEach { r ->
        add(buildJsonObject {
          put("id", r.fall.id); put("sprache", r.fall.sprache); put("kind", r.detection.kind.name); put("decision", r.decision.name)
          put("why", r.why.name); put("start", r.detection.start); put("end", r.detection.end); put("allDay", r.detection.allDay)
          put("title", r.detection.title); put("location", r.detection.location); put("confidence", r.detection.confidence)
          put("weg", r.weg); put("ms", r.ms); put("modellMs", r.modellMs); put("modellAntwort", r.modellAntwort)
          put("ok", r.vollOk); put("probleme", r.probleme().joinToString("; "))
        })
      }
    }
    File("build/reports").mkdirs()
    File("build/reports/erkennung40-$variante.md").writeText(md)
    File("build/reports/erkennung40-$variante.json").writeText(json.toString())
    println(md)
    return md
  }

  private fun pruefeDaten(faelle: List<Fall>) {
    assertEquals(40, faelle.size)
    assertEquals(20, faelle.count { it.sprache == "de" })
    assertEquals(20, faelle.count { it.sprache == "en" })
    assertEquals(9, faelle.count { it.erwartet.kind == Kind.NONE })
    assertEquals(40, faelle.map { it.id }.toSet().size)
  }

  // ---------------------------------------------------------------------------------------------------------------

  @Test fun regeln() {
    val (now, faelle) = laden()
    pruefeDaten(faelle)
    val s = AppSettings()
    bericht("regeln", "Regeln (App-Standard: Engine „Regeln“, Modus MEDIUM)", now, faelle.map { lauf(it, s, now, null) })
  }

  private fun llmAn() = System.getenv("NOTITOCAL_ERKENNUNG_LLM") == "1"

  @Test fun onDeviceMedium() {
    assumeTrue("NOTITOCAL_ERKENNUNG_LLM=1 und Ollama mit $ONDEVICE_MODELL nötig", llmAn() && ollamaHat(ONDEVICE_MODELL))
    val (now, faelle) = laden()
    val s = AppSettings(engine = AiEngine.ON_DEVICE)
    bericht("ondevice-medium", "On-Device $ONDEVICE_MODELL (Ollama statt MediaPipe), Modus MEDIUM (App-Standard)", now, faelle.map { lauf(it, s, now, onDeviceModell(s)) })
  }

  @Test fun onDeviceNurModell() {
    assumeTrue("NOTITOCAL_ERKENNUNG_LLM=1 und Ollama mit $ONDEVICE_MODELL nötig", llmAn() && ollamaHat(ONDEVICE_MODELL))
    val (now, faelle) = laden()
    val s = AppSettings(engine = AiEngine.ON_DEVICE, locationRecognitionMode = LocationRecognitionMode.THOROUGH)
    bericht("ondevice-modell", "On-Device $ONDEVICE_MODELL (Ollama statt MediaPipe), Modus THOROUGH (jede Nachricht ans Modell)", now, faelle.map { lauf(it, s, now, onDeviceModell(s)) })
  }

  @Test fun vollerPrompt() {
    assumeTrue("NOTITOCAL_ERKENNUNG_LLM=1 und Ollama mit $VOLL_MODELL nötig", llmAn() && ollamaHat(VOLL_MODELL))
    val (now, faelle) = laden()
    val s = AppSettings(
      engine = AiEngine.CLOUD, provider = ProviderType.OLLAMA, providerBaseUrl = "$OLLAMA/v1", providerModel = VOLL_MODELL,
      locationRecognitionMode = LocationRecognitionMode.THOROUGH, timeoutSeconds = 180,
    )
    bericht("prompt-voll", "Voller App-Prompt (Cloud/LAN-Weg, Provider Ollama) mit Beispielmodell $VOLL_MODELL, Modus THOROUGH", now, faelle.map { lauf(it, s, now, vollModell(s)) })
  }
}
