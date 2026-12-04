// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal

import de.juliandigitalproducts.notitocal.analysis.Hybrid
import de.juliandigitalproducts.notitocal.analysis.LocationEnricher
import de.juliandigitalproducts.notitocal.analysis.LocationMemory
import de.juliandigitalproducts.notitocal.analysis.RuleEngine
import de.juliandigitalproducts.notitocal.model.Detection
import de.juliandigitalproducts.notitocal.model.Kind
import de.juliandigitalproducts.notitocal.places.PlaceText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDateTime
import kotlin.random.Random

/**
 * Ortserkennung (Master-Prompt 10, Schritt 3): erfundene Nachrichten mit erwartetem Ort, ohne Netz.
 *
 * „Ortslogik offline“ = Regeln ([RuleEngine.analyze]) → bei einer Modellantwort [Hybrid.merge] (Ort nur, wenn er im Text
 * steht) → [LocationEnricher.resolveOffline] (Online-Treffen, gelernte Orte). Die Online-Suche (Photon/OSM) und der
 * Kalenderverlauf bleiben außen vor; dass implizite Orte nie online gesucht werden, prüft [impliziteOrteWerdenNieGesucht].
 *
 * Erwartungen stehen fest und werden nie an die Ausgabe angepasst. Bericht: app/build/reports/ortserkennung.md.
 */
class OrtserkennungTest {
  private val now = LocalDateTime.of(2026, 12, 3, 10, 0)

  /** Ein gelernter Ort: [alias] („home“ = Wohnung des Absenders, „work“, „oma“ …), optional nur für einen Absender. */
  data class Gelernt(val alias: String, val address: String, val sender: String = "")

  data class Fall(
    val id: String,
    val text: String,
    /** Erwarteter Ort (Vergleich ohne Groß/Klein und Mehrfach-Leerzeichen); null = kein Ort. */
    val ort: String?,
    val sender: String = "Anna",
    /** Ort, den ein Modell geliefert hat (Hybrid); null = nur Regeln. */
    val modell: String? = null,
    val gelernt: List<Gelernt> = emptyList(),
    /** Link, der in der Notiz stehen muss (Online-Treffen). */
    val linkInNotiz: String? = null,
    val gruppe: String,
  )

  private val faelle = listOf(
    // Abkürzungen
    Fall("abk-01", "Treffen morgen 15 Uhr in der Goethestr. 12", "Goethestr. 12", gruppe = "Abkürzung"),
    Fall("abk-02", "Flohmarkt Samstag 8 Uhr, Marktpl. 3", "Marktpl. 3", gruppe = "Abkürzung"),
    Fall("abk-03", "Wir treffen uns Freitag um 9 am Bhf. Altona", "Bhf. Altona", gruppe = "Abkürzung"),
    Fall("abk-04", "Konzert Sonntag 17 Uhr in der St.-Marien-Kirche", "St.-Marien-Kirche", gruppe = "Abkürzung"),
    Fall("abk-05", "Meet me at 12 Oak St. on Friday at 6pm", "12 Oak St.", gruppe = "Abkürzung"),
    Fall("abk-06", "Kneipenabend Donnerstag 20 Uhr in St. Pauli", "St. Pauli", gruppe = "Abkürzung"),
    Fall("abk-07", "Elternabend am 10.12. um 19:30, Schulstr. 4-6", "Schulstr. 4-6", gruppe = "Abkürzung"),
    Fall("abk-08", "Abholung Montag 7:45 am Hbf. Gleis 5", "Hbf. Gleis 5", gruppe = "Abkürzung"),
    // Unvollständige Adressen
    Fall("unv-01", "Besichtigung morgen 17:00, Lindenstraße 12, 3. OG", "Lindenstraße 12", gruppe = "Unvollständig"),
    Fall("unv-02", "Probe Mittwoch 18 Uhr, Hauptstraße 5 in Ulm", "Hauptstraße 5, Ulm", gruppe = "Unvollständig"),
    Fall("unv-03", "Kaffee am Freitag um 10 am Schillerplatz 3?", "Schillerplatz 3", gruppe = "Unvollständig"),
    Fall("unv-04", "Workshop am 15.12. um 9 Uhr in 79098 Freiburg", "79098 Freiburg", gruppe = "Unvollständig"),
    Fall("unv-05", "Treffpunkt Ecke Bahnhofstraße/Kantstraße, Samstag 11 Uhr", "Ecke Bahnhofstraße/Kantstraße", gruppe = "Unvollständig"),
    Fall("unv-07", "treffen morgen 18 uhr hauptstr. 7", "hauptstr. 7", gruppe = "Unvollständig"),
    Fall("unv-06", "Sprechstunde Dienstag 14 Uhr, Raum 2.07, Gebäude C", "Raum 2.07, Gebäude C", gruppe = "Unvollständig"),
    // Länderformate
    Fall("land-de", "Vorstellungsgespräch am 8.12. um 10 Uhr, Kastanienallee 21, 10435 Berlin", "Kastanienallee 21, 10435 Berlin", gruppe = "Länderformat"),
    Fall("land-at", "Termin Donnerstag 9 Uhr, Mariahilfer Straße 12, 1060 Wien", "Mariahilfer Straße 12, 1060 Wien", gruppe = "Länderformat"),
    Fall("land-ch", "Abendessen Samstag 19 Uhr, Seefeldstrasse 40, 8008 Zürich", "Seefeldstrasse 40, 8008 Zürich", gruppe = "Länderformat"),
    Fall("land-ch2", "Treffen am Montag um 14 Uhr, Rue du Marché 7, 1204 Genève", "Rue du Marché 7, 1204 Genève", gruppe = "Länderformat"),
    Fall("land-uk", "Viewing on Tuesday at 11am, 14 Elm Road, Leeds LS6 2AB", "14 Elm Road, Leeds LS6 2AB", gruppe = "Länderformat"),
    Fall("land-uk2", "Dinner Friday 7pm at 3 Harbour Lane, Bristol BS1 5TY", "3 Harbour Lane, Bristol BS1 5TY", gruppe = "Länderformat"),
    Fall("land-us", "Interview Monday 9:30am at 350 Maple Ave, Springfield, IL 62704", "350 Maple Ave, Springfield, IL 62704", gruppe = "Länderformat"),
    Fall("land-us2", "Party Saturday 8pm, 1200 Pine Street, Apt 4B, Portland, OR 97205", "1200 Pine Street, Apt 4B, Portland, OR 97205", gruppe = "Länderformat"),
    // Online-Treffen
    Fall("onl-01", "Meeting morgen 10 Uhr per Zoom: https://zoom.us/j/123456789", null, linkInNotiz = "https://zoom.us/j/123456789", gruppe = "Online"),
    Fall("onl-02", "Teams-Meeting Dienstag 11 Uhr: https://teams.microsoft.com/l/meetup-join/abc123", null, linkInNotiz = "https://teams.microsoft.com/l/meetup-join/abc123", gruppe = "Online"),
    Fall("onl-03", "Call Friday 2pm, join here: https://meet.google.com/abc-defg-hij", null, linkInNotiz = "https://meet.google.com/abc-defg-hij", gruppe = "Online"),
    Fall("onl-04", "Webex am Mittwoch um 9:30 https://example.webex.com/meet/team42", null, linkInNotiz = "https://example.webex.com/meet/team42", gruppe = "Online"),
    Fall("onl-05", "Jour fixe Montag 11 Uhr in Teams", null, gruppe = "Online"),
    Fall("onl-06", "Weekly Donnerstag 10 Uhr", null, modell = "Zoom", gruppe = "Online"),
    Fall("onl-07", "Planung Freitag 13 Uhr im Raum B oder per Zoom https://zoom.us/j/987654321", "Raum B", linkInNotiz = "https://zoom.us/j/987654321", gruppe = "Online"),
    // Implizite Orte: nur über gelernte Orte
    Fall("imp-01", "Wir sehen uns morgen um 8 im Büro", "Büro", gruppe = "Implizit"),
    Fall("imp-02", "Wir sehen uns morgen um 8 im Büro", "Werftstraße 4, 24143 Kiel", gelernt = listOf(Gelernt("work", "Werftstraße 4, 24143 Kiel")), gruppe = "Implizit"),
    Fall("imp-03", "Kaffee bei Oma am Sonntag 15 Uhr", "Oma", gruppe = "Implizit"),
    Fall("imp-04", "Kaffee bei Oma am Sonntag 15 Uhr", "Birkenweg 7, 31134 Hildesheim", gelernt = listOf(Gelernt("oma", "Birkenweg 7, 31134 Hildesheim")), gruppe = "Implizit"),
    Fall("imp-05", "Spieleabend bei mir am Freitag 19 Uhr", "Mia", sender = "Mia", gruppe = "Implizit"),
    Fall("imp-06", "Spieleabend bei mir am Freitag 19 Uhr", "Ahornring 9, 04109 Leipzig", sender = "Mia",
      gelernt = listOf(Gelernt("home", "Ahornring 9, 04109 Leipzig", sender = "Mia")), gruppe = "Implizit"),
    // Gelernter Ort eines anderen Absenders darf nicht übernommen werden.
    Fall("imp-07", "Spieleabend bei mir am Freitag 19 Uhr", "Tom", sender = "Tom",
      gelernt = listOf(Gelernt("home", "Ahornring 9, 04109 Leipzig", sender = "Mia")), gruppe = "Implizit"),
    Fall("imp-08", "Komme morgen um 18 Uhr zu dir", "Lerchenweg 2, 90402 Nürnberg", gelernt = listOf(Gelernt("you", "Lerchenweg 2, 90402 Nürnberg")), gruppe = "Implizit"),
    Fall("imp-09", "Komme morgen um 18 Uhr zu dir", null, gruppe = "Implizit"),
    Fall("imp-10", "See you at the office tomorrow at 9", "Dock 3, 20457 Hamburg", gelernt = listOf(Gelernt("work", "Dock 3, 20457 Hamburg")), gruppe = "Implizit"),
    // Ort vom Modell
    Fall("mod-01", "Kaffee morgen um 10?", null, modell = "Café Central", gruppe = "Modell"),
    Fall("mod-02", "Essen beim Italiener Freitag 19 Uhr", "Italiener", modell = "Pizzeria Roma", gruppe = "Modell"),
    Fall("mod-03", "Treffen morgen 15 Uhr, Hauptstraße 5", "Hauptstraße 5", modell = "Hauptstraße 5, 10115 Berlin", gruppe = "Modell"),
    Fall("mod-04", "Laufen Sonntag 9 Uhr im Stadtpark", "Stadtpark", modell = "Stadtpark", gruppe = "Modell"),
    // Gegenproben: kein Ort
    Fall("geg-01", "Zahnarzttermin am 12.03. um 9 Uhr", null, gruppe = "Gegenprobe"),
    Fall("geg-02", "Bin am Montag im Stress, lass uns Dienstag 18 Uhr telefonieren", null, gruppe = "Gegenprobe"),
    Fall("geg-03", "Rechnung bis Freitag bezahlen", null, gruppe = "Gegenprobe"),
    Fall("geg-04", "Ich komme um 5 Uhr bei Dr. Weber vorbei", null, gruppe = "Gegenprobe"),
    Fall("geg-06", "Bring 2 Flaschen mit, Party Samstag 20 Uhr", null, gruppe = "Gegenprobe"),
    // "Bei mir passt …" spricht über die Person, nicht über ihre Wohnung – auch wenn eine gelernt ist.
    Fall("geg-05", "Bei mir passt Freitag 18 Uhr", null, sender = "Mia",
      gelernt = listOf(Gelernt("home", "Ahornring 9, 04109 Leipzig", sender = "Mia")), gruppe = "Gegenprobe"),
  )

  /** Die Ortslogik ohne Netz, wie sie die Pipeline durchläuft. */
  private fun ortslogik(f: Fall): Detection {
    LocationMemory.clear()
    f.gelernt.forEach { LocationMemory.learnPlace(it.alias, it.address, it.sender) }
    val rules = RuleEngine.analyze(f.text, f.sender, now)
    val merged = if (f.modell != null) {
      val llm = Detection(kind = Kind.EVENT, title = "Termin", start = now.plusDays(1).toString(), location = f.modell, confidence = 0.8)
      Hybrid.merge(llm, rules, f.text, now, 60)
    } else rules
    return LocationEnricher.resolveOffline(merged, f.text, f.sender)
  }

  private fun norm(s: String?) = s?.trim()?.replace(Regex("""\s+"""), " ")?.lowercase()?.ifBlank { null }

  private fun ok(f: Fall, d: Detection): Boolean =
    norm(d.location) == norm(f.ort) && (f.linkInNotiz == null || d.description.contains(f.linkInNotiz))

  @Test fun trefferquoteUndLaufzeit() {
    val rows = faelle.map { f -> val d = ortslogik(f); Triple(f, d, ok(f, d)) }
    val hits = rows.count { it.third }
    val perGroup = rows.groupBy { it.first.gruppe }.map { (g, r) -> "| $g | ${r.count { it.third }}/${r.size} |" }

    val lauf = laufzeit()
    val report = buildString {
      appendLine("# Ortserkennung – ${faelle.size} Fälle")
      appendLine()
      appendLine("Treffer: **$hits/${faelle.size}** (${hits * 100 / faelle.size} %)")
      appendLine()
      appendLine("| Gruppe | Treffer |")
      appendLine("|---|---|")
      perGroup.forEach { appendLine(it) }
      appendLine()
      appendLine("Laufzeit (1.000 erfundene Nachrichten, Median aus 5 Läufen nach Aufwärmen):")
      appendLine("- nur Ortsfunktionen: ${"%.1f".format(lauf.first)} ms gesamt")
      appendLine("- ganze Regel-Analyse + Ortslogik: ${"%.1f".format(lauf.second)} ms gesamt")
      appendLine()
      appendLine("| id | Nachricht | erwartet | erkannt | OK |")
      appendLine("|---|---|---|---|---|")
      rows.forEach { (f, d, good) ->
        appendLine("| ${f.id} | ${f.text.replace("|", "/")} | ${f.ort ?: "–"} | ${d.location ?: "–"} | ${if (good) "✅" else "❌"} |")
      }
    }
    File("build/reports").mkdirs()
    File("build/reports/ortserkennung.md").writeText(report)
    println(report)
    val failed = rows.filterNot { it.third }.map { it.first.id }
    assertTrue("Abweichungen: $failed", failed.isEmpty())
  }

  /** Implizite Orte, Absendernamen und Online-Treffen gehen nie an Photon/OSM; echte Orte schon. */
  @Test fun impliziteOrteWerdenNieGesucht() {
    assertFalse(LocationEnricher.shouldSearchOnline("Oma", "Kaffee bei Oma am Sonntag 15 Uhr"))
    assertFalse(LocationEnricher.shouldSearchOnline("Büro", "Wir sehen uns morgen um 8 im Büro"))
    assertFalse(LocationEnricher.shouldSearchOnline("Mia", "Spieleabend bei mir am Freitag 19 Uhr", "Mia"))
    assertFalse(LocationEnricher.shouldSearchOnline("", "Meeting 10 Uhr https://zoom.us/j/123456789"))
    assertFalse(LocationEnricher.shouldSearchOnline("Zoom", "Weekly Donnerstag 10 Uhr"))
    assertTrue(LocationEnricher.shouldSearchOnline("Café Lotte", "Treffen morgen um 9 Uhr im Café Lotte"))
    assertTrue(LocationEnricher.shouldSearchOnline("Goethestr. 12", "Treffen morgen 15 Uhr in der Goethestr. 12"))
    assertEquals(emptyList<String>(), LocationEnricher.extractSearchQueries("", "Kaffee bei Oma am Sonntag 15 Uhr", ""))
    assertEquals(emptyList<String>(), LocationEnricher.extractSearchQueries("Büro", "Wir sehen uns morgen um 8 im Büro", ""))
  }

  /** Eine Nachricht mit „bei mir“ und voller Adresse lehrt den Ort; später gilt er nur für denselben Absender. */
  @Test fun ortWirdAusNachrichtGelernt() {
    LocationMemory.clear()
    LocationEnricher.learn("Spieleabend bei mir, Ahornring 9, 04109 Leipzig, Freitag 19 Uhr", "Mia")
    val text = "Diesmal wieder bei mir, Samstag 18 Uhr"
    assertEquals("Ahornring 9, 04109 Leipzig", LocationEnricher.resolveOffline(RuleEngine.analyze(text, "Mia", now), text, "Mia").location)
    assertEquals("Tom", LocationEnricher.resolveOffline(RuleEngine.analyze(text, "Tom", now), text, "Tom").location)
    LocationMemory.clear()
  }

  /** Abkürzungen werden für die Suche ausgeschrieben. */
  @Test fun abkuerzungenFuerDieSuche() {
    assertEquals("Goethestraße 12", PlaceText.expandAbbreviations("Goethestr. 12"))
    assertEquals("Marktplatz 3", PlaceText.expandAbbreviations("Marktpl. 3"))
    assertEquals("Bahnhof Altona", PlaceText.expandAbbreviations("Bhf. Altona"))
    assertEquals("Hauptbahnhof Gleis 5", PlaceText.expandAbbreviations("Hbf. Gleis 5"))
    assertEquals("Sankt-Marien-Kirche", PlaceText.expandAbbreviations("St.-Marien-Kirche"))
    assertEquals("12 Oak Street", PlaceText.expandAbbreviations("12 Oak St."))
    assertEquals("St. Pauli", PlaceText.expandAbbreviations("St. Pauli"))
  }

  /** Ortsfunktionen allein und die ganze Regel-Analyse, je für 1.000 Nachrichten (ms, Median aus 5 Läufen). */
  private fun laufzeit(): Pair<Double, Double> {
    val msgs = tausendNachrichten()
    fun ortsfunktionen(t: String) {
      RuleEngine.extractLocation(t, "Anna")
      RuleEngine.fullAddress(t)
      LocationEnricher.extractStreetAndNumber("", t)
      LocationEnricher.extractSearchQueries("", t, "")
      PlaceText.implicit(t)
      PlaceText.onlineLink(t)
    }
    fun ganz(t: String) {
      val d = LocationEnricher.resolveOffline(RuleEngine.analyze(t, "Anna", now), t, "Anna")
      if (LocationEnricher.shouldSearchOnline(d.location.orEmpty(), t, "Anna")) LocationEnricher.extractSearchQueries(d.location.orEmpty(), t, d.title)
    }
    repeat(2) { msgs.forEach { ortsfunktionen(it); ganz(it) } }
    fun median(block: () -> Unit): Double = (1..5).map {
      val t0 = System.nanoTime(); block(); (System.nanoTime() - t0) / 1e6
    }.sorted()[2]
    return median { msgs.forEach(::ortsfunktionen) } to median { msgs.forEach(::ganz) }
  }

  /** 1.000 erfundene Nachrichten aus Bausteinen (fester Zufall, damit Vorher/Nachher gleich sind). */
  private fun tausendNachrichten(): List<String> {
    val r = Random(20261203)
    val anlass = listOf("Treffen", "Probe", "Kaffee", "Meeting", "Dinner", "Arzttermin", "Training", "Besichtigung", "Call", "Elternabend")
    val wann = listOf("morgen 15 Uhr", "Freitag um 9", "am 12.12. um 18:30", "Sonntag 10 Uhr", "tomorrow at 6pm", "Monday 9:30am", "nächsten Dienstag 14 Uhr")
    val wo = listOf(
      "in der Goethestr. 12", "am Bhf. Altona", "Kastanienallee 21, 10435 Berlin", "Mariahilfer Straße 12, 1060 Wien",
      "14 Elm Road, Leeds LS6 2AB", "350 Maple Ave, Springfield, IL 62704", "per Zoom https://zoom.us/j/1234", "im Büro",
      "bei Oma", "bei mir", "im Café Lotte", "beim Italiener", "", "Raum 2.07", "at the Grand Hotel", "in 79098 Freiburg",
    )
    val rest = listOf("", " 🙂", ", bring bitte Kuchen mit", ". Gib Bescheid!", " – see you", ", Parkplatz hinten")
    return List(1_000) { "${anlass.random(r)} ${wann.random(r)} ${wo.random(r)}${rest.random(r)}".trim() }
  }
}
