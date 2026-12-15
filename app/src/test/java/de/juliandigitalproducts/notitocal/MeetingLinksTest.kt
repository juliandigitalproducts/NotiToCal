// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal

import de.juliandigitalproducts.notitocal.analysis.DateParser
import de.juliandigitalproducts.notitocal.analysis.MeetingLinks
import de.juliandigitalproducts.notitocal.analysis.ModelSourceSelector
import de.juliandigitalproducts.notitocal.analysis.OnDeviceRunner
import de.juliandigitalproducts.notitocal.analysis.RuleEngine
import de.juliandigitalproducts.notitocal.analysis.StyleTemplates
import de.juliandigitalproducts.notitocal.model.Detection
import de.juliandigitalproducts.notitocal.model.Kind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.TimeZone

/**
 * Meeting-Links, Fristen, Titel und Notizen (Erkennung 15.12.2026): eine Zoom-Einladung im Chat kam nicht in den Termin,
 * "für heute" verlor gegen den Anmeldeschluss, der Titel behielt eine offene Klammer. Alle Namen, Links und Codes sind
 * ausgedacht.
 */
class MeetingLinksTest {
  private val now = LocalDateTime.of(2026, 12, 15, 13, 20) // Dienstag
  private val savedZone = TimeZone.getDefault()
  @Before fun pinZone() { TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin")) }
  @After fun restoreZone() { TimeZone.setDefault(savedZone) }

  private val zoomInvite = """
    Erika Beispiel lädt Sie zu einem Zoom-Meeting ein.

    Thema: Projektbesprechung Januar

    An Zoom-Meeting teilnehmen
    https://zoom.us/j/81234567890?pwd=AbCdEf123

    Mit Notizen beitreten
    https://zoom.us/j/81234567890?pwd=AbCdEf123&mynotes=on

    Meeting-ID: 812 3456 7890
    Kenncode: x7Yq2
  """.trimIndent()

  private val heuteMitFrist = "Für heute das Teammeeting ab 19:15 Uhr (weil Anmeldeschluss ist der 20.12.2026):"

  // --- Link-Erkennung -------------------------------------------------------------------------------------------------

  @Test fun zoomEinladungEinLinkMitIdUndKenncode() {
    val links = MeetingLinks.find(zoomInvite)
    assertEquals(1, links.size)
    val l = links.single()
    assertEquals("Zoom", l.provider)
    assertEquals("https://zoom.us/j/81234567890?pwd=AbCdEf123", l.url)
    assertEquals("812 3456 7890", l.meetingId)
    assertEquals("x7Yq2", l.passcode)
  }

  @Test fun zoomNotizenVarianteAlleinWirdBereinigt() {
    val l = MeetingLinks.find("Link: https://zoom.us/j/81234567890?pwd=Q1&mynotes=on").single()
    assertEquals("https://zoom.us/j/81234567890?pwd=Q1", l.url)
    assertEquals("812 3456 7890", l.meetingId)
  }

  @Test fun teamsMitKonferenzIdUndPasscode() {
    val l = MeetingLinks.find(
      "Microsoft Teams-Besprechung\nJetzt an der Besprechung teilnehmen https://teams.microsoft.com/l/meetup-join/19%3ameeting_abc%40thread.v2/0?context=%7b%7d\nBesprechungs-ID: 345 678 901 234\nPasscode: hT7kQ9",
    ).single()
    assertEquals("Microsoft Teams", l.provider)
    assertTrue(l.url.startsWith("https://teams.microsoft.com/l/meetup-join/"))
    assertEquals("345 678 901 234", l.meetingId)
    assertEquals("hT7kQ9", l.passcode)
    assertEquals("Microsoft Teams", MeetingLinks.find("https://teams.live.com/meet/9312345678901?p=abc").single().provider)
  }

  @Test fun googleMeetAuchOhneHttps() {
    val l = MeetingLinks.find("Morgen 10 Uhr kurz abstimmen: meet.google.com/abc-defg-hij").single()
    assertEquals("Google Meet", l.provider)
    assertEquals("https://meet.google.com/abc-defg-hij", l.url)
  }

  @Test fun weitereDienste() {
    val cases = mapOf(
      "https://meet.jit.si/VereinsabendBeispiel" to "Jitsi",
      "https://beispiel.webex.com/meet/erika.muster" to "Webex",
      "https://meet.goto.com/123456789" to "GoTo Meeting",
      "https://global.gotomeeting.com/join/123456789" to "GoTo Meeting",
      "https://whereby.com/beispielraum" to "Whereby",
      "https://bbb.beispiel-schule.de/b/abc-d1e-f2g" to "BigBlueButton",
      "https://join.skype.com/AbCdEfGhIjKl" to "Skype",
      "https://meet.ffmuc.net/Stammtisch" to "Online-Meeting",
    )
    for ((url, provider) in cases) {
      val found = MeetingLinks.find("Hier der Link: $url bis später")
      assertEquals(url, 1, found.size)
      assertEquals(url, provider, found.single().provider)
      assertEquals(url, url, found.single().url)
    }
  }

  @Test fun keineMeetingLinks() {
    assertTrue(MeetingLinks.find("Dein Rabattcode: https://shop.example.com/rabatt?code=WINTER").isEmpty())
    assertTrue(MeetingLinks.find("Treffpunkt https://maps.app.goo.gl/abc123 um 18 Uhr").isEmpty())
    assertTrue(MeetingLinks.find("Wir machen das per Zoom, Link folgt").isEmpty())
  }

  @Test fun zweiVerschiedeneMeetingsBleibenGetrennt() {
    val links = MeetingLinks.find("Teil 1: https://meet.google.com/aaa-bbbb-ccc Teil 2: https://meet.google.com/ddd-eeee-fff")
    assertEquals(2, links.size)
  }

  // --- Thema und Beschreibung -----------------------------------------------------------------------------------------

  @Test fun themaUndBeschreibung() {
    assertEquals("Projektbesprechung Januar", MeetingLinks.topic(zoomInvite))
    assertEquals("die Planung der Weihnachtsfeier", MeetingLinks.about("Treffen morgen 19 Uhr, es geht um die Planung der Weihnachtsfeier. Bitte Ideen mitbringen"))
    assertEquals("Sprint review", MeetingLinks.about("Call tomorrow 3pm\nTopic: Sprint review"))
    assertNull(MeetingLinks.about("Kino morgen um 20 Uhr?"))
  }

  // --- Datum: Fristen und Nebensätze ---------------------------------------------------------------------------------

  @Test fun heuteGewinntGegenAnmeldeschluss() {
    val w = DateParser.parse(heuteMitFrist, now)
    assertEquals(LocalDate.of(2026, 12, 15), w.date)
    assertEquals(LocalTime.of(19, 15), w.time)
    assertEquals(LocalDate.of(2026, 12, 20) to "Anmeldeschluss: 20.12.2026", DateParser.asideDeadline(heuteMitFrist))
  }

  @Test fun fristOhneAnderenTagBleibtDasDatum() {
    assertEquals(LocalDate.of(2026, 12, 20), DateParser.parse("Bitte bis 20.12. anmelden", now).date)
    assertNull(DateParser.asideDeadline("Bitte bis 20.12. anmelden"))
  }

  @Test fun anmeldeschlussZaehltNichtAlsTermin() {
    assertEquals(LocalDate.of(2026, 12, 16), DateParser.parse("Morgen 19 Uhr Treffen im Vereinsheim, Anmeldeschluss 20.12.", now).date)
    assertEquals(LocalDate.of(2026, 12, 18), DateParser.parse("Freitag 18 Uhr Weihnachtsessen, bestellen bitte bis zum 16.12.", now).date)
  }

  @Test fun zeitraumMitBisZumBleibtZeitraum() {
    val w = DateParser.parse("Wir sind vom 21. bis zum 23.12. an der Ostsee", now)
    assertEquals(LocalDate.of(2026, 12, 21), w.date)
  }

  @Test fun heuteBeiDerUhrzeitGewinnt() {
    assertEquals(LocalDate.of(2026, 12, 15), DateParser.parse("Heute 18 Uhr kurzes Treffen, am 20.12. dann die Weihnachtsfeier", now).date)
    // The clock time stands at the date: that date is the day.
    assertEquals(LocalDate.of(2026, 12, 24), DateParser.parse("Am 24.12. um 18 Uhr Bescherung, heute nur Vorbereitung", now).date)
    assertEquals(LocalDate.of(2026, 12, 16), DateParser.parse("Morgen um 10 Uhr Zahnarzt, Rechnung vom 01.12. mitbringen", now).date)
  }

  @Test fun mehrereDatenOhneUhrzeitBleibenWieBisher() {
    assertEquals(LocalDate.of(2026, 12, 16), DateParser.parse("Vortreffen am 16.12., Hauptveranstaltung am 18.12. um 19 Uhr", now).date)
  }

  // --- Titel ---------------------------------------------------------------------------------------------------------

  @Test fun titelOhneRelativesWortUndOhneKlammer() {
    val d = RuleEngine.analyze(heuteMitFrist, "Lea Muster @ Verein Musterstadt", now)
    assertEquals(Kind.EVENT, d.kind)
    assertEquals("2026-12-15T19:15", d.start)
    assertFalse(d.title, d.title.contains("("))
    assertFalse(d.title, d.title.contains("heute", ignoreCase = true))
    assertFalse(d.title, d.title.contains("Anmeldeschluss"))
    assertTrue(d.title, d.title.startsWith("Teammeeting"))
  }

  @Test fun einladungMitThemaUndZeitHatDasThemaAlsTitel() {
    val d = RuleEngine.analyze("$zoomInvite\nZeit: 15.12.2026 19:15", "Erika Beispiel", now)
    assertEquals(Kind.EVENT, d.kind)
    assertEquals("Projektbesprechung Januar", d.title)
    assertEquals("2026-12-15T19:15", d.start)
  }

  @Test fun teamsLinkInDerselbenNachricht() {
    val d = RuleEngine.analyze("Teams-Meeting morgen 11 Uhr: https://teams.microsoft.com/l/meetup-join/abc123", "Erika", now)
    assertEquals("2026-12-16T11:00", d.start)
    val e = MeetingLinks.enrich(d, "Teams-Meeting morgen 11 Uhr: https://teams.microsoft.com/l/meetup-join/abc123", "de", withNotes = true)
    assertEquals("https://teams.microsoft.com/l/meetup-join/abc123", e.location)
    assertTrue(e.description, e.description.startsWith("🔗 Microsoft Teams: https://teams.microsoft.com/l/meetup-join/abc123"))
  }

  // --- Notizen -------------------------------------------------------------------------------------------------------

  @Test fun notizenOben() {
    val base = Detection(Kind.EVENT, title = "Meeting", description = "Nachricht", start = "2026-12-15T19:15", engine = "rules")
    val e = MeetingLinks.enrich(base, zoomInvite, "de", withNotes = true)
    assertEquals(
      "Thema: Projektbesprechung Januar\n🔗 Zoom: https://zoom.us/j/81234567890?pwd=AbCdEf123\nMeeting-ID: 812 3456 7890 · Kenncode: x7Yq2\nNachricht",
      e.description,
    )
    assertEquals("https://zoom.us/j/81234567890?pwd=AbCdEf123", e.location)
    assertEquals(e.location, e.meetingUrl)
    // Twice is the same as once.
    assertEquals(e.description, MeetingLinks.enrich(e, zoomInvite, "de", withNotes = true).description)
  }

  @Test fun fristKommtInDieNotizen() {
    val d = RuleEngine.analyze(heuteMitFrist, "Lea", now)
    val e = MeetingLinks.enrich(d, heuteMitFrist, "de", withNotes = true)
    assertTrue(e.description, e.description.startsWith("Anmeldeschluss: 20.12.2026"))
    assertEquals(Kind.EVENT, e.kind)
  }

  @Test fun beschreibungKommtNachOben() {
    val text = "Treffen morgen 19 Uhr im Vereinsheim, es geht um die Planung der Weihnachtsfeier"
    val e = MeetingLinks.enrich(RuleEngine.analyze(text, "Erika", now), text, "de", withNotes = true)
    assertTrue(e.description, e.description.startsWith("Thema: die Planung der Weihnachtsfeier\n"))
  }

  @Test fun ohneNachrichtentextNurDerOrt() {
    val base = Detection(Kind.EVENT, title = "Meeting", description = "", start = "2026-12-15T19:15", engine = "rules")
    val e = MeetingLinks.enrich(base, zoomInvite, "de", withNotes = false)
    assertEquals("", e.description)
    assertEquals("https://zoom.us/j/81234567890?pwd=AbCdEf123", e.location)
  }

  @Test fun echterOrtBleibtLinkInDieNotizen() {
    val base = Detection(Kind.EVENT, title = "Sitzung", description = "x", start = "2026-12-15T19:15", location = "Vereinsheim Musterstraße 3", engine = "rules")
    val e = MeetingLinks.enrich(base, zoomInvite, "de", withNotes = true)
    assertEquals("Vereinsheim Musterstraße 3", e.location)
    assertTrue(e.description.contains("🔗 Zoom:"))
    val online = MeetingLinks.enrich(base.copy(location = "Zoom"), zoomInvite, "de", withNotes = true)
    assertEquals("https://zoom.us/j/81234567890?pwd=AbCdEf123", online.location)
  }

  @Test fun fokuszeitNichtBeiMeetings() {
    val meeting = Detection(Kind.EVENT, title = "Meeting mit Lea", description = "Nachricht", start = "2026-12-15T19:15", engine = "rules")
    val styled = StyleTemplates.applyToRuleEntry(meeting, "event_focus", "task_clean", "de", withMessage = true)
    assertFalse(styled.description, styled.description.contains("Fokuszeit"))
    val focus = StyleTemplates.applyToRuleEntry(meeting.copy(title = "Steuererklärung"), "event_focus", "task_clean", "de", withMessage = true)
    assertTrue(focus.description, focus.description.contains("Fokuszeit"))
  }

  // --- Modell-Meldungen ----------------------------------------------------------------------------------------------

  @Test fun klareModellMeldungen() {
    val missing = ModelSourceSelector.select(ModelSourceSelector.Input("", false, "/data/x/models/Qwen.task", false))
    assertEquals(ModelSourceSelector.Choice.UNAVAILABLE, missing.choice)
    assertTrue(missing.importedMissing)
    assertEquals(
      "Model file not found (Qwen.task), download or choose it again under Models",
      OnDeviceRunner.unavailableMessage(missing, "/data/x/models/Qwen.task"),
    )
    val none = ModelSourceSelector.select(ModelSourceSelector.Input("", false, "", false))
    assertFalse(none.importedMissing)
    assertTrue(OnDeviceRunner.unavailableMessage(none, "").startsWith("No on-device model selected"))
    assertNotNull(OnDeviceRunner.unavailableMessage(ModelSourceSelector.Decision(ModelSourceSelector.Choice.UNAVAILABLE, sharedMissing = true), ""))
  }

  @Test fun zoomDatumMitMonatsnamenUndDoppelpunkt() {
    // Zoom schreibt deutsche Einladungen als "Zeit: 01.Jan..2026 06:30 PM Amsterdam, Berlin, Rom".
    val cases = mapOf(
      "Zeit: 01.Jan..2026 06:30 PM Amsterdam, Berlin, Rom, Stockholm, Wien" to LocalDateTime.of(2026, 1, 1, 18, 30),
      "Zeit: 01. Jan. 2026 06:30 PM" to LocalDateTime.of(2026, 1, 1, 18, 30),
      "Zeit: 1.Jan.2026 6:30 PM" to LocalDateTime.of(2026, 1, 1, 18, 30),
      "Zeit: 01.Januar..2026 18:30" to LocalDateTime.of(2026, 1, 1, 18, 30),
      "Zeit: 20.Dez..2026 09:05 AM" to LocalDateTime.of(2026, 12, 20, 9, 5),
      "Zeit: 20.Dez..2026 12:00 PM" to LocalDateTime.of(2026, 12, 20, 12, 0),
      "Time: Jan 1, 2026 06:30 PM Amsterdam, Berlin" to LocalDateTime.of(2026, 1, 1, 18, 30),
    )
    for ((text, expected) in cases) {
      val w = DateParser.parse(text, now)
      assertEquals(text, expected.toLocalDate(), w.date)
      assertEquals(text, expected.toLocalTime(), w.time)
    }
  }
}
