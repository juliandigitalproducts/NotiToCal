// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal

import androidx.test.core.app.ApplicationProvider
import de.juliandigitalproducts.notitocal.analysis.ConversationAggregator
import de.juliandigitalproducts.notitocal.analysis.RuleEngine
import de.juliandigitalproducts.notitocal.analysis.StyleTemplates
import de.juliandigitalproducts.notitocal.data.AppSettings
import de.juliandigitalproducts.notitocal.model.Captured
import de.juliandigitalproducts.notitocal.model.Detection
import de.juliandigitalproducts.notitocal.model.Kind
import de.juliandigitalproducts.notitocal.model.SourceType
import de.juliandigitalproducts.notitocal.model.Status
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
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
 * Nachträge im selben Chat (Optimierung 03.12.2026): eine spätere kurze Nachricht ändert Uhrzeit oder Ort des eben
 * erkannten Termins, eine Absage verwirft den noch offenen Vorschlag. Alle Namen und Orte sind erfunden.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = NotiToCalApp::class)
class GespraechNachtraegeTest {
  private val app get() = ApplicationProvider.getApplicationContext<NotiToCalApp>()
  private val zone = ZoneId.of("Europe/Berlin")
  private val savedZone = TimeZone.getDefault()
  private val savedLocale = Locale.getDefault()
  private val start = LocalDateTime.of(2026, 12, 3, 10, 0)

  @Before fun setUp() = runBlocking {
    TimeZone.setDefault(TimeZone.getTimeZone(zone))
    Locale.setDefault(Locale.GERMANY)
    ConversationAggregator.clearAll()
    app.log.clear()
    app.settings.update { AppSettings().copy(onboardingDone = true, locationEnrichmentEnabled = false, notifyConfirm = false, quietHours = false) }
  }

  @After fun tearDown() {
    app.pipeline.clock = Clock.systemDefaultZone()
    TimeZone.setDefault(savedZone)
    Locale.setDefault(savedLocale)
    ConversationAggregator.clearAll()
  }

  private fun send(person: String, text: String, at: LocalDateTime) = runBlocking {
    app.pipeline.clock = Clock.fixed(at.atZone(zone).toInstant(), zone)
    app.pipeline.process(Captured(SourceType.NOTIFICATION, "com.whatsapp", "WhatsApp", person, text, postedAt = at.atZone(zone).toInstant().toEpochMilli()))
  }

  private fun active() = app.log.entries.value.filter { it.detection.kind == Kind.EVENT && it.status in listOf(Status.PENDING, Status.ADDED, Status.PARTIAL) }

  @Test fun spaetereUhrzeitAendertDenTermin() {
    send("Lea", "Kino morgen um 20 Uhr im Filmpalast?", start)
    assertEquals(1, active().size)
    assertEquals("2026-12-04T20:00", active().single().detection.start)
    send("Lea", "doch lieber 21 Uhr", start.plusMinutes(5))
    val e = active().single()
    assertEquals("2026-12-04T21:00", e.detection.start)
    assertEquals("Filmpalast", e.detection.location)
  }

  @Test fun ortWirdNachgereicht() {
    send("Lea", "Treffen wir uns morgen um 18 Uhr zum Essen?", start)
    assertEquals(1, active().size)
    send("Lea", "im Café Lotte", start.plusMinutes(3))
    val e = active().single()
    assertEquals("Café Lotte", e.detection.location)
    assertEquals("2026-12-04T18:00", e.detection.start)
  }

  @Test fun absageVerwirftDenOffenenVorschlag() {
    send("Lea", "Kino morgen um 20 Uhr im Filmpalast?", start)
    assertEquals(Status.PENDING, active().single().status)
    send("Lea", "sorry, ich muss absagen", start.plusMinutes(30))
    assertTrue(active().isEmpty())
    val e = app.log.entries.value.single { it.detection.kind == Kind.EVENT }
    assertEquals(Status.DISMISSED, e.status)
    assertTrue(e.detection.reason, e.detection.reason.contains(app.getString(R.string.cancelled_in_chat)))
  }

  /** Nach mehr als drei Stunden ist eine Uhrzeit allein kein Nachtrag mehr zum alten Termin. */
  @Test fun alteUhrzeitAendertNichts() {
    send("Lea", "Kino morgen um 20 Uhr im Filmpalast?", start)
    val wall = active().single().created
    // Das Fenster zählt nach der Uhr des Geräts, deshalb wird das Anlegedatum hier zurückgesetzt.
    app.log.writableDatabase.execSQL("UPDATE log SET created = ? WHERE id = ?", arrayOf<Any>(wall - 4 * 3_600_000L, active().single().id))
    app.log.reload()
    send("Lea", "21 Uhr", start.plusHours(4))
    assertEquals("2026-12-04T20:00", active().single().detection.start)
  }

  @Test fun themaAusDemGespraech() {
    assertEquals("Weihnachtsmarkt", RuleEngine.topicWord("Wollen wir am Samstag auf den Weihnachtsmarkt?"))
    assertNull(RuleEngine.topicWord("ok bis dann"))
  }

  /** Nach einer Änderung stehen oben in der Beschreibung die neuen Stil-Zeilen, die Notizen bleiben. */
  @Test fun stilZeilenFolgenDerAenderung() {
    val old = StyleTemplates.applyToRuleEntry(
      Detection(Kind.EVENT, title = "Kino", description = "Nachricht von Lea (WhatsApp)", location = "Filmpalast", start = "2026-12-04T20:00", end = "2026-12-04T22:00", engine = "rules"),
      "event_summary", StyleTemplates.DEFAULT_TASK, "de", withMessage = true,
    )
    val upd = old.copy(start = "2026-12-04T21:00", end = "2026-12-04T23:00", location = "Café Lotte")
    val text = StyleTemplates.restyle(old, upd, "event_summary", StyleTemplates.DEFAULT_TASK, "de")
    assertEquals("🕒 04.12.2026 · 21:00–23:00", text.lines()[0])
    assertEquals("📍 Café Lotte", text.lines()[1])
    assertTrue(text, text.contains("Nachricht von Lea (WhatsApp)"))
    assertTrue(text, !text.contains("Filmpalast") && !text.contains("20:00"))
  }
}
