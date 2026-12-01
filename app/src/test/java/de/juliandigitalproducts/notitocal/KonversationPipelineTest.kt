// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal

import androidx.test.core.app.ApplicationProvider
import de.juliandigitalproducts.notitocal.analysis.ConversationAggregator
import de.juliandigitalproducts.notitocal.analysis.Decision
import de.juliandigitalproducts.notitocal.data.AppSettings
import de.juliandigitalproducts.notitocal.model.Captured
import de.juliandigitalproducts.notitocal.model.Kind
import de.juliandigitalproducts.notitocal.model.SourceType
import de.juliandigitalproducts.notitocal.pipeline.Pipeline
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
 * Der Gruppenchat aus der Rückfrage vom 30.11.2026 durch die ganze Pipeline (ohne Ortssuche im Netz): ein Vorschlag
 * "Kino mit Person2 und Person3" am 4.12. um 14 Uhr, danach ist der Gesprächsfaden beendet.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = NotiToCalApp::class)
class KonversationPipelineTest {
  private val app get() = ApplicationProvider.getApplicationContext<NotiToCalApp>()
  private val zone = ZoneId.of("Europe/Berlin")
  private val savedZone = TimeZone.getDefault()
  private val savedLocale = Locale.getDefault()
  private val start = LocalDateTime.of(2026, 11, 29, 12, 0)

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

  private fun send(person: String, text: String, at: LocalDateTime): Pipeline.Result? = runBlocking {
    app.pipeline.clock = Clock.fixed(at.atZone(zone).toInstant(), zone)
    app.pipeline.process(
      Captured(SourceType.NOTIFICATION, "com.whatsapp", "WhatsApp", "$person @ Kinogruppe", text, isGroup = true, postedAt = at.atZone(zone).toInstant().toEpochMilli()),
    )
  }

  @Test fun gruppenchatWirdZumVorschlag() {
    send("Person2", "Hat jemand Lust auf Kino", start)
    send("Person3", "ja", start.plusMinutes(2))
    send("Person2", "Marktplatz", start.plusHours(26))
    send("Person2", "14 Uhr", start.plusHours(26).plusMinutes(3))
    val r = send("Person3", "der 4te", start.plusHours(26).plusMinutes(5))
    assertNotNull(r)
    val d = r!!.detection
    assertEquals(Kind.EVENT, d.kind)
    assertEquals(Decision.ASK, r.decision)
    assertEquals("2026-12-04T14:00", d.start)
    assertTrue(d.title, d.title.contains("Kino mit Person2 und Person3"))
    assertEquals("Marktplatz", d.location)

    // The thread is closed: more chat in the group makes no second appointment from the same messages.
    val again = send("Person2", "super, bis dann", start.plusHours(26).plusMinutes(8))
    assertTrue(again == null || again.detection.kind != Kind.EVENT || again.decision == Decision.IGNORE)
  }
}
