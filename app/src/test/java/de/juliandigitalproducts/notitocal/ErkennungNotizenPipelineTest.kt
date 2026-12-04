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
import de.juliandigitalproducts.notitocal.model.Why
import de.juliandigitalproducts.notitocal.pipeline.Pipeline
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * Notizen und Hinweis durch die ganze Pipeline (Erkennung 02.12.2026), mit ausgedachten Nachrichten:
 * - ein Termin aus mehreren Chat-Nachrichten bekommt die Nachrichten zum Plan als Notizen, nicht nur die letzte, und
 *   sein Hinweis sagt "immer bestätigen" statt "automatisch eingetragen";
 * - ein Termin der Regeln bekommt Absender und App über den Nachrichtentext; mit "Absender im Titel" aus ohne Namen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = NotiToCalApp::class)
class ErkennungNotizenPipelineTest {
  private val app get() = ApplicationProvider.getApplicationContext<NotiToCalApp>()
  private val zone = ZoneId.of("Europe/Berlin")
  private val savedZone = TimeZone.getDefault()
  private val savedLocale = Locale.getDefault()
  private val start = LocalDateTime.of(2026, 12, 2, 12, 0) // Mittwoch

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

  private fun send(sender: String, text: String, at: LocalDateTime, group: Boolean, pkg: String = "com.whatsapp", label: String = "WhatsApp"): Pipeline.Result? = runBlocking {
    app.pipeline.clock = Clock.fixed(at.atZone(zone).toInstant(), zone)
    app.pipeline.process(Captured(SourceType.NOTIFICATION, pkg, label, sender, text, isGroup = group, postedAt = at.atZone(zone).toInstant().toEpochMilli()))
  }

  @Test fun gespraechsterminHatDieNachrichtenZumPlanAlsNotizen() = runBlocking {
    // "Automatisch eintragen, wenn sicher" on: the assembled event is still only suggested, and says why.
    app.settings.update { it.copy(eventMode = de.juliandigitalproducts.notitocal.data.ActionMode.AUTO) }
    // Each message alone is no appointment; together they are one ("Kino" + "ja gerne" + "Freitag").
    send("Anna Roth @ Wandergruppe", "Hat jemand Lust auf Kino", start, group = true)
    send("Lukas 🎬 @ Wandergruppe", "ja gerne", start.plusMinutes(2), group = true)
    send("Anna Roth @ Wandergruppe", "Freitag?", start.plusMinutes(4), group = true)
    send("Lukas 🎬 @ Wandergruppe", "20 Uhr", start.plusMinutes(5), group = true)
    val d = app.log.entries.value.firstOrNull { it.detection.kind == Kind.EVENT }?.detection
    assertNotNull(app.log.entries.value.joinToString("\n") { "${it.text} → ${it.detection.kind} ${it.detection.reason}" }, d)
    d!!
    assertEquals(Pipeline.SESSION_ENGINE, d.engine)
    // Not only the newest message ("Freitag?"): the messages about the plan, each with its writer.
    assertTrue(d.description, d.description.contains("Anna Roth: Hat jemand Lust auf Kino"))
    assertTrue(d.description, d.description.contains("Anna Roth: Freitag?"))
    assertFalse(d.title, d.title.contains("🎬"))
    assertTrue(d.title, d.title.startsWith("Kino mit Anna"))
    // Sure enough for "automatic", but an assembled event is always asked: the explanation says so.
    assertEquals(Decision.ASK.name, d.realDecision)
    assertFalse(d.why, d.why == Why.AUTO.name)
    if (d.confidence >= AppSettings().autoAddConfidence) assertEquals(Why.CONVERSATION.name, d.why)
    else assertEquals(Why.ASK_CONFIDENCE.name, d.why)
  }

  @Test fun regelterminHatAbsenderUndAppInDenNotizen() {
    val r = send("Tom Berger", "Treffen morgen um 18 Uhr im Café Rosa", start, group = false, pkg = "org.telegram.messenger", label = "Telegram")
    assertNotNull(r)
    val d = r!!.detection
    assertEquals(Kind.EVENT, d.kind)
    assertTrue(d.description, d.description.contains("Tom Berger"))
    assertTrue(d.description, d.description.contains("Telegram"))
    assertTrue(d.description, d.description.contains("Treffen morgen um 18 Uhr im Café Rosa"))
  }

  @Test fun ohneAbsenderImTitelKeinNameInDenNotizen() = runBlocking {
    app.settings.update { it.copy(senderInTitle = false) }
    val r = send("Tom Berger", "Treffen morgen um 18 Uhr im Café Rosa", start, group = false, pkg = "org.telegram.messenger", label = "Telegram")
    val d = r!!.detection
    assertFalse(d.description, d.description.contains("Tom"))
    assertFalse(d.title, d.title.contains("Tom"))
    assertTrue(d.description, d.description.contains("Telegram"))
  }
}
