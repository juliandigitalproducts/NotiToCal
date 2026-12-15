// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal

import androidx.test.core.app.ApplicationProvider
import de.juliandigitalproducts.notitocal.analysis.ConversationAggregator
import de.juliandigitalproducts.notitocal.analysis.RecentMeetingLinks
import de.juliandigitalproducts.notitocal.data.AppSettings
import de.juliandigitalproducts.notitocal.model.Captured
import de.juliandigitalproducts.notitocal.model.Kind
import de.juliandigitalproducts.notitocal.model.SourceType
import de.juliandigitalproducts.notitocal.model.Status
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone

/**
 * Meeting-Einladungen im Chat (Erkennung 15.12.2026): die Einladung kommt als eigene Nachricht nach dem Termin (oder
 * davor) und gehört in denselben Termin. Alle Namen, Gruppen, Links und Codes sind ausgedacht.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = NotiToCalApp::class, qualifiers = "de")
class MeetingEinladungPipelineTest {
  private val app get() = ApplicationProvider.getApplicationContext<NotiToCalApp>()
  private val zone = ZoneId.of("Europe/Berlin")
  private val savedZone = TimeZone.getDefault()
  private val savedLocale = Locale.getDefault()
  private val start = LocalDateTime.of(2026, 12, 15, 13, 20)
  private val group = "Lea Muster @ Verein Musterstadt"
  private val zoomUrl = "https://zoom.us/j/81234567890?pwd=AbCdEf123"
  private val invite = """
    Lea Muster lädt Sie zu einem Zoom-Meeting ein.
    An Zoom-Meeting teilnehmen
    $zoomUrl
    Mit Notizen beitreten
    $zoomUrl&mynotes=on
    Meeting-ID: 812 3456 7890
    Kenncode: x7Yq2
  """.trimIndent()

  @Before fun setUp() = runBlocking {
    TimeZone.setDefault(TimeZone.getTimeZone(zone))
    Locale.setDefault(Locale.GERMANY)
    ConversationAggregator.clearAll()
    RecentMeetingLinks.clear()
    app.log.clear()
    app.settings.update { AppSettings().copy(onboardingDone = true, locationEnrichmentEnabled = false, notifyConfirm = false, quietHours = false) }
  }

  @After fun tearDown() {
    app.pipeline.clock = Clock.systemDefaultZone()
    TimeZone.setDefault(savedZone)
    Locale.setDefault(savedLocale)
    ConversationAggregator.clearAll()
    RecentMeetingLinks.clear()
  }

  private fun send(sender: String, text: String, at: LocalDateTime, isGroup: Boolean = true, pkg: String = "org.telegram.messenger.web") = runBlocking {
    app.pipeline.clock = Clock.fixed(at.atZone(zone).toInstant(), zone)
    app.pipeline.process(
      Captured(SourceType.NOTIFICATION, pkg, "Telegram", sender, text, isGroup = isGroup, postedAt = at.atZone(zone).toInstant().toEpochMilli()),
    )
  }

  private fun active() = app.log.entries.value.filter { it.detection.kind == Kind.EVENT && it.status in listOf(Status.PENDING, Status.ADDED, Status.PARTIAL) }

  @Test fun einladungNachDemTerminKommtInDenTermin() {
    send(group, "Für heute das Teammeeting ab 19:15 Uhr (weil Anmeldeschluss ist der 20.12.2026):", start)
    assertEquals(1, active().size)
    assertEquals("2026-12-15T19:15", active().single().detection.start)
    send(group, invite, start.plusMinutes(4))
    val e = active().single()
    assertEquals("2026-12-15T19:15", e.detection.start)
    assertEquals(zoomUrl, e.detection.location)
    assertEquals(zoomUrl, e.detection.meetingUrl)
    val notes = e.detection.description
    assertTrue(notes, notes.contains("🔗 Zoom: $zoomUrl"))
    assertTrue(notes, notes.contains("Meeting-ID: 812 3456 7890 · Kenncode: x7Yq2"))
    assertTrue(notes, notes.contains("Anmeldeschluss: 20.12.2026"))
    assertFalse(notes, notes.contains("mynotes"))
    assertFalse(e.detection.title, e.detection.title.contains("("))
  }

  @Test fun einladungMitThemaGibtDemTerminDenTitel() {
    send(group, "Heute um 19 Uhr Meeting", start)
    send(group, invite.replace("An Zoom-Meeting teilnehmen", "Thema: Jahresplanung 2027\nAn Zoom-Meeting teilnehmen"), start.plusMinutes(2))
    val e = active().single()
    assertTrue(e.detection.title, e.detection.title.contains("Jahresplanung 2027"))
    assertTrue(e.detection.description, e.detection.description.contains("Thema: Jahresplanung 2027"))
  }

  @Test fun linkZuerstDannDerTermin() {
    send(group, invite, start)
    val pending = app.log.entries.value.filter { it.status == Status.PENDING }
    send(group, "Wir treffen uns heute um 19 Uhr zur Besprechung", start.plusMinutes(10))
    val e = active().single { it.detection.start == "2026-12-15T19:00" }
    assertEquals(zoomUrl, e.detection.location)
    assertTrue(e.detection.description, e.detection.description.contains("Kenncode: x7Yq2"))
    // A suggestion made from the invitation alone is dismissed: it is part of the appointment now.
    pending.forEach { p -> assertEquals(Status.DISMISSED, app.log.get(p.id)?.status) }
    assertEquals(1, active().size)
  }

  @Test fun mehrereTermineImChatKeineAutomatischeZuordnung() {
    send(group, "Heute um 17 Uhr Vereinstreffen", start)
    send(group, "Und heute um 20 Uhr Stammtisch in der Kneipe Zum Anker", start.plusMinutes(1))
    assertEquals(2, active().size)
    send(group, invite, start.plusMinutes(3))
    val withLink = active().filter { it.detection.meetingUrl != null && it.detection.start in setOf("2026-12-15T17:00", "2026-12-15T20:00") }
    assertTrue(withLink.isEmpty())
    // The invitation is only suggested, never added on its own.
    app.log.entries.value.filter { it.text.contains("zoom.us") || it.detection.meetingUrl == zoomUrl }.forEach {
      assertTrue(it.status in listOf(Status.PENDING, Status.IGNORED))
    }
  }

  @Test fun einladungAusAnderemChatWirdNichtAngehaengt() {
    send(group, "Heute um 19 Uhr Meeting", start)
    send("Erika Muster", invite, start.plusMinutes(2), isGroup = false, pkg = "com.whatsapp")
    val e = active().single { it.sender == group }
    assertNull(e.detection.meetingUrl)
  }

  @Test fun einladungMitAnderemTagWirdEigenerTermin() {
    send(group, "Heute um 19 Uhr Meeting", start)
    send(group, "Zoom am 18.12.2026 um 10 Uhr: https://meet.google.com/abc-defg-hij", start.plusMinutes(2))
    val today = active().single { it.detection.start == "2026-12-15T19:00" }
    assertNull(today.detection.meetingUrl)
    val other = active().single { it.detection.start == "2026-12-18T10:00" }
    assertEquals("https://meet.google.com/abc-defg-hij", other.detection.location)
  }

  @Test fun teamsLinkInDerselbenNachricht() {
    send("Erika Muster", "Teams-Meeting morgen 11 Uhr: https://teams.microsoft.com/l/meetup-join/abc123", start, isGroup = false, pkg = "com.whatsapp")
    val e = active().single()
    assertEquals("2026-12-16T11:00", e.detection.start)
    assertEquals("https://teams.microsoft.com/l/meetup-join/abc123", e.detection.location)
    assertTrue(e.detection.description.contains("🔗 Microsoft Teams:"))
  }

  @Test fun beschreibungStehtObenInDenNotizen() {
    send("Erika Muster", "Treffen morgen um 19 Uhr im Vereinsheim, es geht um die Planung der Weihnachtsfeier", start, isGroup = false, pkg = "com.whatsapp")
    val e = active().single()
    assertTrue(e.detection.description, e.detection.description.lines().first().startsWith("Thema: die Planung der Weihnachtsfeier"))
  }

  @Test fun ohneNachrichtentextNurLinkImOrt() = runBlocking {
    app.settings.update { it.copy(storeMessageText = false) }
    send("Erika Muster", "Teams-Meeting morgen 11 Uhr: https://teams.microsoft.com/l/meetup-join/abc123", start, isGroup = false, pkg = "com.whatsapp")
    val e = active().single()
    assertEquals("https://teams.microsoft.com/l/meetup-join/abc123", e.detection.location)
    assertFalse(e.detection.description.contains("Teams-Meeting morgen"))
  }

  private fun telegramApi(sender: String, text: String, at: LocalDateTime, isGroup: Boolean = true) = runBlocking {
    app.pipeline.clock = Clock.fixed(at.atZone(zone).toInstant(), zone)
    app.pipeline.process(Captured(SourceType.TELEGRAM_API, "", "Telegram API", sender, text, isGroup = isGroup, postedAt = at.atZone(zone).toInstant().toEpochMilli()))
  }

  @Test fun telegramApiEinladungNachDemTermin() {
    telegramApi(group, "Für heute das Teammeeting ab 19:15 Uhr:", start)
    assertEquals(1, active().size)
    telegramApi(group, invite, start.plusMinutes(3))
    val e = active().single()
    assertEquals("2026-12-15T19:15", e.detection.start)
    assertEquals(zoomUrl, e.detection.meetingUrl)
    assertEquals(zoomUrl, e.detection.location)
    assertTrue(e.detection.description, e.detection.description.contains("Kenncode: x7Yq2"))
  }

  @Test fun telegramApiLinkZuerstDannDerTermin() {
    telegramApi(group, invite, start)
    telegramApi(group, "Heute ab 19:15 Uhr Teammeeting", start.plusMinutes(5))
    val e = active().single()
    assertEquals("2026-12-15T19:15", e.detection.start)
    assertEquals(zoomUrl, e.detection.meetingUrl)
  }

  @Test fun telegramApiUndBenachrichtigungSindVerschiedeneChats() {
    send(group, "Für heute das Teammeeting ab 19:15 Uhr:", start)
    telegramApi(group, invite, start.plusMinutes(3))
    assertNull(active().first { it.source == SourceType.NOTIFICATION }.detection.meetingUrl)
  }

  @Test fun zoomEinladungMitDeutschemZoomDatum() {
    val text = "Lea Muster lädt Sie zu einem geplanten Zoom-Meeting ein.\nThema: Vereinsabend\nZeit: 20.Dez..2026 06:30 PM Amsterdam, Berlin, Rom\n$zoomUrl\nMeeting-ID: 812 3456 7890\nKenncode: x7Yq2"
    send(group, text, start)
    val e = active().single()
    assertEquals("2026-12-20T18:30", e.detection.start)
    assertEquals(zoomUrl, e.detection.meetingUrl)
  }
}
