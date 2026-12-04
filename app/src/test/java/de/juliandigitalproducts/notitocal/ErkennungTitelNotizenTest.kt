// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal

import de.juliandigitalproducts.notitocal.analysis.Analyzer
import de.juliandigitalproducts.notitocal.analysis.DateParser
import de.juliandigitalproducts.notitocal.analysis.Decision
import de.juliandigitalproducts.notitocal.analysis.RuleEngine
import de.juliandigitalproducts.notitocal.analysis.TitleBuilder
import de.juliandigitalproducts.notitocal.data.AppSettings
import de.juliandigitalproducts.notitocal.model.Kind
import de.juliandigitalproducts.notitocal.output.Privacy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.TimeZone

/**
 * Titel, Notizen und Plausibilität der Offline-Regeln (Erkennung 02.12.2026). Alle Nachrichten sind ausgedacht; sie
 * bilden nur die Fehlermuster nach (ganzer Chatsatz als Titel, Wochentag in der Vergangenheit als künftiges Datum,
 * Termin ohne Zeitpunkt, geschätzte Uhrzeit mit voller Sicherheit, Emoji im Namen).
 */
class ErkennungTitelNotizenTest {
  private val now = LocalDateTime.of(2026, 12, 2, 10, 0) // Mittwoch
  private val savedZone = TimeZone.getDefault()
  @Before fun pinZone() { TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin")) }
  @After fun restoreZone() { TimeZone.setDefault(savedZone) }

  private fun analyze(text: String, sender: String = "") = RuleEngine.analyze(text, sender, now)

  // --- Titel: was – mit wem – wo ------------------------------------------------------------------------------------

  @Test fun langerChatsatzWirdZuWasMitWemWo() {
    val d = analyze(
      "Ich nehme an, Mia hat dir schon erzählt, dass sich für heute Abend nur der Ort geändert hat – eigentlich war das " +
        "Vereinsheim geplant, jetzt treffen wir uns aber lieber im Restaurant, damit wir auch was essen können",
      "Tom Berger",
    )
    assertEquals(Kind.EVENT, d.kind)
    assertEquals("Essen mit Tom im Restaurant", d.title)
  }

  @Test fun fragesatzWirdZuAnlassMitPersonUndOrt() {
    val d = analyze("Hast du morgen um 16 Uhr Lust auf nen Kaffee im Café Mondschein?", "Jonas Weber")
    assertEquals(Kind.EVENT, d.kind)
    assertEquals("Kaffee mit Jonas im Café Mondschein", d.title)
  }

  @Test fun englischerFragesatz() {
    val d = analyze("Are you free for lunch on Friday at 1pm at Rosie's?", "Sam Carter")
    assertEquals(Kind.EVENT, d.kind)
    assertEquals("Lunch with Sam at Rosie's", d.title)
  }

  @Test fun gutesSatzstueckBleibtUndBekommtDenNamen() {
    val d = analyze("Kino morgen um 20 Uhr?", "Nele 🌸")
    assertEquals("Kino mit Nele", d.title)
  }

  @Test fun verbNachDemThemaWirdAbgeschnitten() {
    val d = analyze("Liebe Eltern, das Sommerfest der Kita findet am Freitag, 11.12., um 15 Uhr im Garten statt.")
    assertEquals(Kind.EVENT, d.kind)
    assertTrue(d.title, d.title.startsWith("Sommerfest der Kita"))
    assertFalse(d.title, d.title.contains("findet"))
  }

  @Test fun etikettUndLinkGehenAusDemTitel() {
    assertEquals("Projektplanung", TitleBuilder.tidy("Erinnerung: Projektplanung"))
    assertEquals("Webinar", TitleBuilder.tidy("Webinar starts – link: https://example.invalid/w/1"))
    assertEquals("Standup", TitleBuilder.tidy("Standup moved to"))
    assertEquals("Flight XY 123", TitleBuilder.tidy("Flight XY 123 departs from MUC"))
  }

  @Test fun absenderOhnePersonBleibtInKlammern() {
    val d = analyze("Ihr Termin am 14.12. um 9:30 Uhr ist bestätigt.", "Praxis Dr. Sommer")
    assertEquals(Kind.EVENT, d.kind)
    assertTrue(d.title, d.title.contains("(Praxis Dr. Sommer)"))
    assertFalse(d.title, d.title.contains(" mit "))
  }

  @Test fun langerSatzOhneAnlassWirdZuTreffen() {
    val d = analyze("Ich wollte dir nur sagen, dass wir uns morgen um 18 Uhr bei Kai treffen, falls du noch kommen willst", "Tom")
    assertEquals(Kind.EVENT, d.kind)
    assertTrue(d.title, d.title.startsWith("Treffen mit Tom"))
    assertTrue(d.title, d.title.length <= 45)
  }

  @Test fun titelSindNieGanzeSaetze() {
    listOf(
      "Ich glaube, wir sehen uns dann morgen um 19 Uhr beim Griechen, oder hast du was anderes gehört?" to "Lea",
      "Soll ich dich am Samstag um 10 Uhr abholen, dann fahren wir zusammen zum Turnier" to "Max Kühn",
      "Hey du, ich hätte Freitag um 14 Uhr Zeit für das Gespräch wegen der Wohnung" to "Paula",
    ).forEach { (text, sender) ->
      val d = analyze(text, sender)
      assertEquals(text, Kind.EVENT, d.kind)
      assertFalse(d.title, d.title.endsWith("…"))
      assertTrue(d.title, TitleBuilder.isTitleLike(d.title.substringBefore(" mit ")))
    }
  }

  @Test fun nameOhneEmojiUndNurVorname() {
    assertEquals("Vera", TitleBuilder.firstName("Vera ❤️"))
    assertEquals("Tom", TitleBuilder.firstName("⭐ Tom Becker ⭐"))
    assertNull(TitleBuilder.firstName("Praxis Dr. Sommer"))
    assertNull(TitleBuilder.firstName("DHL"))
    assertNull(TitleBuilder.firstName("Lieferdienst 24"))
  }

  @Test fun absenderImTitelAusEntferntAuchDenNamenOhneEmoji() {
    val d = analyze("Kino morgen um 20 Uhr?", "Nele 🌸")
    val s = AppSettings().copy(senderInTitle = false)
    assertEquals("Kino", Privacy.titleForTargets(d, "Nele 🌸", s).title)
  }

  // --- Plausibilität -----------------------------------------------------------------------------------------------

  @Test fun wochentagInDerVergangenheitIstKeinKuenftigesDatum() {
    val w = DateParser.parse("Sie war Montag schon hier, um das zu besprechen", now)
    assertEquals(LocalDate.of(2026, 11, 30), w.date)
  }

  @Test fun naechsterWochentagNachEinemRueckblick() {
    val w = DateParser.parse("Montag hatte ich keine Zeit, aber Freitag um 15 Uhr geht", now)
    assertEquals(LocalDate.of(2026, 12, 4), w.date)
  }

  @Test fun wochentagOhneVergangenheitBleibtKuenftig() {
    assertEquals(LocalDate.of(2026, 12, 7), DateParser.parse("Montag um 9 beim Zahnarzt", now).date)
    assertEquals(LocalDate.of(2026, 12, 7), DateParser.parse("War schön gestern! Montag wird es wieder spannend", now).date)
  }

  @Test fun terminDenJemandNochAnsetztIstKeinTermin() {
    val text = "Hab meinen Teamleiter nochmal wegen der Beförderung gefragt. Er meinte, er war Dienstag schon bei der " +
      "Personalabteilung, um das zu klären. Ich soll mich melden und er stellt dann einen Termin ein, bin echt gespannt"
    val outcome = Analyzer.decide(analyze(text, "Lea"), text, AppSettings(), now)
    assertNotEquals(Decision.AUTO, outcome.decision)
    assertNotEquals(Kind.EVENT, analyze(text, "Lea").kind)
  }

  @Test fun einladungFolgtNochIstKeinTermin() {
    assertNotEquals(Kind.EVENT, analyze("Great talking today, I'll send you an invite for a meeting next week").kind)
    // With a clock time it is one.
    assertEquals(Kind.EVENT, analyze("I'll send you an invite for the meeting, it's Thursday at 3pm").kind)
  }

  @Test fun geschaetzteUhrzeitWirdNieAutomatischEingetragen() {
    val text = "Bowling heute Abend im Strike-Center, bist du dabei?"
    val d = analyze(text, "Jonas")
    assertEquals(Kind.EVENT, d.kind)
    assertTrue("${d.confidence}", d.confidence <= RuleEngine.VAGUE_TIME_MAX)
    assertNotEquals(Decision.AUTO, Analyzer.decide(d, text, AppSettings(), now).decision)
  }
}
