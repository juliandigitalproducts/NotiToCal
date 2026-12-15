// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal

import androidx.test.core.app.ApplicationProvider
import de.juliandigitalproducts.notitocal.analysis.ConversationAggregator
import de.juliandigitalproducts.notitocal.analysis.StyleSamples
import de.juliandigitalproducts.notitocal.analysis.StyleTemplate
import de.juliandigitalproducts.notitocal.analysis.StyleTemplates
import de.juliandigitalproducts.notitocal.data.AiEngine
import de.juliandigitalproducts.notitocal.data.AppSettings
import de.juliandigitalproducts.notitocal.data.LogEntry
import de.juliandigitalproducts.notitocal.model.Captured
import de.juliandigitalproducts.notitocal.model.Kind
import de.juliandigitalproducts.notitocal.model.SourceType
import de.juliandigitalproducts.notitocal.model.Status
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone

/**
 * Erkennungstest 50 (03.12.2026): die erfundenen Nachrichten aus `src/test/resources/termin/faelle-50.json` – 40
 * Einzelnachrichten und 12 Gesprächsfäden aus mehreren Nachrichten (5 davon Gruppenchats) – laufen durch die ganze
 * Pipeline (Engine Regeln, Standard-Einstellungen, keine Ortssuche im Netz, festes "jetzt", App-Sprache Deutsch), und
 * zwar mit **jedem** der 13 Stile. Gemessen wird, was am Ende im Verlauf aktiv ist (vorgeschlagen oder eingetragen):
 * Termin ja/nein, Art (Termin/Aufgabe), Start, Ende, ganztägig, Fälligkeit, Titel, Ort, Notizen und die Formatierung
 * des Stils. Bericht: `build/reports/erkennung50.md`.
 *
 * On-Device und Cloud brauchen ein Modell bzw. Netz und Schlüssel: hier nicht getestet.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = NotiToCalApp::class, qualifiers = "de-rDE")
class Erkennung50Test {
  companion object {
    /**
     * Untergrenzen gegen Rückschritte, gesetzt nach der Messung vom 03.12.2026 (siehe docs/erkennungstest-2026-12-03.md).
     * Die Formatierung der Stile muss immer stimmen, falsche Termine darf es nicht geben.
     */
    const val MIN_KORREKT = 0.80
    const val MIN_FORMAT = 1.0
    const val MAX_FALSCHE_TERMINE = 0
  }

  private val app get() = ApplicationProvider.getApplicationContext<NotiToCalApp>()
  private val zone = ZoneId.of("Europe/Berlin")
  private val savedZone = TimeZone.getDefault()
  private val savedLocale = Locale.getDefault()

  @Before fun setUp() {
    TimeZone.setDefault(TimeZone.getTimeZone(zone))
    Locale.setDefault(Locale.GERMANY)
  }

  @After fun tearDown() {
    app.pipeline.clock = Clock.systemDefaultZone()
    TimeZone.setDefault(savedZone)
    Locale.setDefault(savedLocale)
    ConversationAggregator.clearAll()
  }

  data class Nachricht(val von: String, val text: String, val min: Int)
  data class Erwartung(
    val kind: Kind, val start: String?, val end: String?, val allDay: Boolean, val due: String?,
    val titel: List<String>, val ort: String?, val ortLeer: Boolean, val notiz: List<String>,
  )
  data class Fall(
    val id: String, val kategorie: String, val sprache: String, val quelle: String, val paket: String, val gruppe: String?,
    val nachrichten: List<Nachricht>, val erwartet: Erwartung,
  ) {
    val mehrfach get() = nachrichten.size > 1
  }

  /** Ergebnis eines Falls mit einem Stil; [felder] = Prüfpunkt → bestanden (nur die, die für den Fall gelten). */
  data class Ergebnis(
    val fall: Fall, val stil: String, val aktiv: List<LogEntry>, val felder: Map<String, Boolean>, val probleme: List<String>,
  ) {
    val ok get() = probleme.isEmpty()
    val falscherTermin get() = fall.erwartet.kind == Kind.NONE && aktiv.isNotEmpty()
  }

  private fun laden(): Pair<LocalDateTime, List<Fall>> {
    val root = Json.parseToJsonElement(javaClass.classLoader!!.getResource("termin/faelle-50.json")!!.readText()).jsonObject
    fun JsonObject.s(k: String) = this[k]?.jsonPrimitive?.takeIf { it.isString }?.content
    fun JsonObject.b(k: String) = this[k]?.jsonPrimitive?.booleanOrNull ?: false
    fun JsonObject.l(k: String) = this[k]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList()
    val faelle = root["faelle"]!!.jsonArray.map { e ->
      val o = e.jsonObject
      val x = o["erwartet"]!!.jsonObject
      Fall(
        o.s("id")!!, o.s("kategorie")!!, o.s("sprache")!!, o.s("quelle")!!, o.s("paket")!!, o.s("gruppe"),
        o["nachrichten"]!!.jsonArray.map { n -> n.jsonObject.let { Nachricht(it.s("von")!!, it.s("text")!!, it["min"]!!.jsonPrimitive.int) } },
        Erwartung(Kind.valueOf(x.s("kind")!!), x.s("start"), x.s("end"), x.b("allDay"), x.s("due"), x.l("titel"), x.s("ort"), x.b("ortLeer"), x.l("notiz")),
      )
    }
    return LocalDateTime.parse(root["jetzt"]!!.jsonPrimitive.content) to faelle
  }

  private val aktivStatus = setOf(Status.PENDING, Status.ADDED, Status.PARTIAL, Status.FAILED)

  /** Ein Gesprächsfaden mit frischem Verlauf durch die Pipeline; zurück: die am Ende aktiven Einträge. */
  private fun durchlauf(f: Fall, jetzt: LocalDateTime, eventId: String, taskId: String): List<LogEntry> = runBlocking {
    ConversationAggregator.clearAll()
    app.log.clear()
    app.settings.update {
      AppSettings().copy(
        onboardingDone = true, engine = AiEngine.RULES, locationEnrichmentEnabled = false, notifyConfirm = false,
        quietHours = false, eventTemplateId = eventId, taskTemplateId = taskId,
      )
    }
    f.nachrichten.forEach { n ->
      val at = jetzt.plusMinutes(n.min.toLong())
      app.pipeline.clock = Clock.fixed(at.atZone(zone).toInstant(), zone)
      val sender = if (f.gruppe != null) "${n.von} @ ${f.gruppe}" else n.von
      app.pipeline.process(
        Captured(SourceType.NOTIFICATION, f.paket, f.quelle, sender, n.text, isGroup = f.gruppe != null, postedAt = at.atZone(zone).toInstant().toEpochMilli()),
      )
    }
    app.log.entries.value
      .filter { it.status in aktivStatus && it.detection.kind in setOf(Kind.EVENT, Kind.TASK) }
      .sortedBy { it.id }
  }

  private fun praefix(t: StyleTemplate): String {
    var p = t.titleFormat.substringBefore("{title}")
    StyleSamples.words("de").forEach { (k, w) -> p = p.replace("{$k}", w) }
    return p
  }

  /** Was der Stil sichtbar verspricht: Titel-Präfix, eigene Zeilen, keine leeren Beschriftungen, keine Platzhalter. */
  private fun formatProbleme(t: StyleTemplate, title: String, description: String, location: String?): List<String> {
    val p = mutableListOf<String>()
    val prefix = praefix(t)
    if (prefix.isNotBlank() && !title.startsWith(prefix)) p += "Präfix '$prefix' fehlt in '$title'"
    if (prefix.isBlank() && listOf("📌", "📅", "🗓️", "💬", "☐", "⚡", "📝", "⏰", "TODO:").any { title.startsWith(it) }) p += "fremdes Präfix in '$title'"
    if ((title + description).contains("{")) p += "Platzhalter übrig"
    val labels = StyleSamples.words("de").values.map { "$it:" }.toSet() + setOf("📍", "🕒", "•")
    description.lines().map { it.trim() }.filter { it in labels }.forEach { p += "leere Zeile '$it'" }
    val first = description.lines().firstOrNull().orEmpty()
    when (t.id) {
      "event_pin", "event_chat" -> if (!location.isNullOrBlank() && first != "📍 $location") p += "1. Zeile nicht '📍 $location'"
      "event_summary" -> if (!first.startsWith("🕒 ")) p += "1. Zeile ohne 🕒"
      "event_formal" -> if (!description.startsWith("Betreff: ")) p += "ohne 'Betreff:'"
      // Meetings leave the "Fokuszeit" line out (Erkennung 15.12.2026).
      "event_focus" -> {
        val meeting = de.juliandigitalproducts.notitocal.analysis.MeetingLinks.find(location.orEmpty()).isNotEmpty() ||
          de.juliandigitalproducts.notitocal.analysis.StyleTemplates.isMeeting(
            de.juliandigitalproducts.notitocal.model.Detection(de.juliandigitalproducts.notitocal.model.Kind.EVENT, title = title),
          )
        if (meeting && first == "Fokuszeit") p += "'Fokuszeit' bei einem Meeting"
        if (!meeting && first != "Fokuszeit") p += "ohne 'Fokuszeit'"
      }
      "task_due" -> if (!first.startsWith("Fällig: ")) p += "1. Zeile ohne 'Fällig:'"
    }
    return p
  }

  private fun pruefe(f: Fall, stil: StyleTemplate, aktiv: List<LogEntry>): Ergebnis {
    val e = f.erwartet
    val felder = linkedMapOf<String, Boolean>()
    val probleme = mutableListOf<String>()
    fun check(name: String, ok: Boolean, problem: () -> String) {
      felder[name] = ok
      if (!ok) probleme += problem()
    }
    check("Termin ja/nein", aktiv.isNotEmpty() == (e.kind != Kind.NONE)) {
      if (aktiv.isEmpty()) "nichts erkannt" else "falsch: ${aktiv.joinToString { "${it.detection.kind} ${it.detection.start ?: it.detection.due} '${it.detection.title}'" }}"
    }
    if (e.kind != Kind.NONE && aktiv.isNotEmpty()) {
      // Aus einem Gespräch wird genau ein Eintrag; eine Korrektur ändert ihn, statt einen zweiten anzulegen.
      check("ein Eintrag", aktiv.size == 1) { "${aktiv.size} aktive Einträge" }
      val d = aktiv.last().detection
      check("Art", d.kind == e.kind) { "Art ${d.kind}" }
      if (e.kind == Kind.EVENT) {
        check("Start", d.start == e.start) { "Start ${d.start} statt ${e.start}" }
        if (e.end != null) check("Ende", d.end == e.end) { "Ende ${d.end} statt ${e.end}" }
        check("ganztägig", d.allDay == e.allDay) { "ganztägig ${d.allDay}" }
      } else {
        val due = d.due ?: d.start
        check("Fälligkeit", due?.startsWith(e.due!!) == true) { "fällig $due statt ${e.due}" }
      }
      if (e.titel.isNotEmpty()) check("Titel", e.titel.any { d.title.contains(it, ignoreCase = true) }) { "Titel '${d.title}'" }
      if (e.ort != null) check("Ort", d.location?.contains(e.ort, ignoreCase = true) == true) { "Ort '${d.location}'" }
      if (e.ortLeer) check("Ort", d.location.isNullOrBlank()) { "Ort '${d.location}' (Online-Treffen)" }
      if (e.notiz.isNotEmpty()) check("Notiz", e.notiz.all { d.description.contains(it) }) { "Notiz ohne ${e.notiz}: '${d.description.replace("\n", " ⏎ ")}'" }
      if (d.kind == stil.kind.let { if (it.name == "EVENT") Kind.EVENT else Kind.TASK }) {
        val fp = formatProbleme(stil, d.title, d.description, d.location)
        check("Format", fp.isEmpty()) { fp.joinToString("; ") }
      }
    }
    return Ergebnis(f, stil.id, aktiv, felder, probleme)
  }

  private fun quote(n: Int, von: Int) = if (von == 0) "–" else "$n/$von (${"%.0f".format(100.0 * n / von)} %)"
  private fun feldQuote(rs: List<Ergebnis>, feld: String): String {
    val g = rs.mapNotNull { it.felder[feld] }
    return quote(g.count { it }, g.size)
  }

  @Test fun erkennungMitAllenStilen() {
    val (jetzt, faelle) = laden()
    assertTrue("mindestens 50 Fälle", faelle.size >= 50)
    assertTrue("mindestens 10 Mehrfach-Fälle", faelle.count { it.mehrfach } >= 10)
    // Jeder Fall läuft mit jedem Stil: Termine mit jedem Termin-Stil, Aufgaben mit jedem Aufgaben-Stil, Nicht-Termine einmal je Stil.
    val stile = StyleTemplates.events + StyleTemplates.tasks
    val rs = mutableListOf<Ergebnis>()
    val ms = mutableListOf<Long>()
    faelle.forEach { f ->
      stile.forEach { stil ->
        val eventId = if (stil.kind.name == "EVENT") stil.id else StyleTemplates.DEFAULT_EVENT
        val taskId = if (stil.kind.name == "TASK") stil.id else StyleTemplates.DEFAULT_TASK
        val t0 = System.nanoTime()
        val aktiv = durchlauf(f, jetzt, eventId, taskId)
        ms += (System.nanoTime() - t0) / 1_000_000
        rs += pruefe(f, stil, aktiv)
      }
    }
    // Der Stil darf an der Erkennung nichts ändern: je Fall dieselben Daten (Start, Ende, Art, Ort) mit jedem Stil.
    val stilAbhaengig = rs.groupBy { it.fall.id }.filterValues { g ->
      g.map { r -> r.aktiv.map { listOf(it.detection.kind, it.detection.start, it.detection.end, it.detection.due, it.detection.location) } }.toSet().size > 1
    }.keys

    val felder = listOf("Termin ja/nein", "Art", "ein Eintrag", "Start", "Ende", "ganztägig", "Fälligkeit", "Titel", "Ort", "Notiz", "Format")
    val md = buildString {
      appendLine("# Erkennungstest 50 – alle Stile (jetzt = $jetzt Europe/Berlin, Engine Regeln, App-Sprache Deutsch)")
      appendLine()
      appendLine("${faelle.size} Fälle (${faelle.count { it.mehrfach }} aus mehreren Nachrichten, ${faelle.count { it.gruppe != null }} Gruppenchats) × ${stile.size} Stile = ${rs.size} Durchläufe · Ø ${ms.average().toLong()} ms, max ${ms.max()} ms je Durchlauf")
      appendLine()
      appendLine("Fälle, deren erkannte Daten vom Stil abhängen: ${if (stilAbhaengig.isEmpty()) "keine" else stilAbhaengig.joinToString()}")
      appendLine()
      appendLine("## Je Stil")
      appendLine()
      appendLine("| Stil | vollständig korrekt | " + felder.joinToString(" | ") + " | falsche Termine |")
      appendLine("|---|---|" + felder.joinToString("") { "---|" } + "---|")
      rs.groupBy { it.stil }.forEach { (stil, g) ->
        appendLine("| $stil | ${quote(g.count { it.ok }, g.size)} | " + felder.joinToString(" | ") { feldQuote(g, it) } + " | ${g.count { it.falscherTermin }} |")
      }
      appendLine("| **gesamt** | ${quote(rs.count { it.ok }, rs.size)} | " + felder.joinToString(" | ") { feldQuote(rs, it) } + " | ${rs.count { it.falscherTermin }} |")
      appendLine()
      appendLine("## Je Gruppe (alle Stile)")
      appendLine()
      appendLine("| Gruppe | vollständig korrekt | Termin ja/nein |")
      appendLine("|---|---|---|")
      fun zeile(name: String, g: List<Ergebnis>) = appendLine("| $name | ${quote(g.count { it.ok }, g.size)} | ${feldQuote(g, "Termin ja/nein")} |")
      zeile("Einzelnachrichten", rs.filter { !it.fall.mehrfach })
      zeile("Mehrfach-Nachrichten", rs.filter { it.fall.mehrfach })
      zeile("davon Gruppenchats", rs.filter { it.fall.mehrfach && it.fall.gruppe != null })
      rs.groupBy { it.fall.sprache }.toSortedMap().forEach { (k, g) -> zeile("Sprache $k", g) }
      rs.groupBy { it.fall.kategorie }.toSortedMap().forEach { (k, g) -> zeile(k, g) }
      appendLine()
      appendLine("## Je Fall (Ergebnis mit dem Standard-Stil, Abweichungen aller Stile)")
      appendLine()
      appendLine("| id | Nachricht(en) | Ergebnis | Start/fällig | Ende | Titel | Ort | OK (Stile) | Abweichungen |")
      appendLine("|---|---|---|---|---|---|---|---|---|")
      val cell = { s: String? -> s.orEmpty().replace("|", "\\|").replace("\n", " ⏎ ") }
      rs.groupBy { it.fall }.forEach { (f, g) ->
        val std = g.first { it.stil == StyleTemplates.DEFAULT_EVENT }
        val d = std.aktiv.lastOrNull()?.detection
        val text = f.nachrichten.joinToString(" → ") { (if (f.mehrfach) "${it.von}: " else "") + it.text }
        val abw = g.filter { !it.ok }.groupBy { it.probleme.joinToString("; ") }.entries.joinToString(" · ") { (p, x) ->
          (if (x.size == g.size) "alle" else x.joinToString(",") { it.stil }) + ": " + p
        }
        appendLine(
          "| ${f.id} | ${cell(text)} | ${d?.kind ?: "–"} | ${cell(d?.start ?: d?.due)} | ${cell(d?.end)} | ${cell(d?.title)} | ${cell(d?.location)} | " +
            "${g.count { it.ok }}/${g.size} | ${cell(abw)} |",
        )
      }
    }
    File("build/reports").mkdirs()
    File("build/reports/erkennung50.md").writeText(md)
    println(md)

    val korrekt = rs.count { it.ok }.toDouble() / rs.size
    val format = rs.mapNotNull { it.felder["Format"] }
    val fehler = rs.filter { !it.ok }.take(40).joinToString("\n") { "${it.fall.id}/${it.stil}: ${it.probleme.joinToString("; ")}" }
    assertEquals("Stil ändert die Erkennung: $stilAbhaengig", emptySet<String>(), stilAbhaengig)
    assertTrue("Formatierung " + format.count { it } + "/" + format.size + "\n" + fehler, format.count { it }.toDouble() / format.size >= MIN_FORMAT)
    assertTrue("falsche Termine " + rs.count { it.falscherTermin } + "\n" + fehler, rs.count { it.falscherTermin } <= MAX_FALSCHE_TERMINE)
    assertTrue("korrekt " + "%.2f".format(korrekt) + " < $MIN_KORREKT\n" + fehler, korrekt >= MIN_KORREKT)
  }
}
