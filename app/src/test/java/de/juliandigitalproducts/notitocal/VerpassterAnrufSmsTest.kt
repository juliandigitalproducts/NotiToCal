// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal

import de.juliandigitalproducts.notitocal.analysis.Analyzer
import de.juliandigitalproducts.notitocal.analysis.Decision
import de.juliandigitalproducts.notitocal.analysis.Hybrid
import de.juliandigitalproducts.notitocal.analysis.LlmJson
import de.juliandigitalproducts.notitocal.analysis.RuleEngine
import de.juliandigitalproducts.notitocal.data.AppSettings
import de.juliandigitalproducts.notitocal.model.Detection
import de.juliandigitalproducts.notitocal.model.Kind
import de.juliandigitalproducts.notitocal.model.Why
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import java.time.LocalDateTime
import java.util.TimeZone

/**
 * Meldung vom 16.12.2026: Eine Mailbox-SMS über einen verpassten Anruf wurde als Termin „Telefonat mit am“ automatisch
 * eingetragen. Text und Modellantwort wie auf dem Gerät, die Rufnummer ist ersetzt.
 */
class VerpassterAnrufSmsTest {
  private val now = LocalDateTime.of(2026, 12, 15, 18, 35)
  private val savedZone = TimeZone.getDefault()
  @Before fun pinZone() { TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin")) }
  @After fun restoreZone() { TimeZone.setDefault(savedZone) }

  private val sms = "o2 Mailbox: +4915550123456 hat Sie am 15/12/26 um 18:32 Uhr versucht anzurufen. " +
    "Es wurde keine Nachricht hinterlassen.\nWeitere Infos unter: www.o2.de/mailbox"
  private val answer = """{"kind":"EVENT","title":"Telefonat mit+4915550123456 am 15/12/26 um 18:32 Uhr","description":"Telefonat mit+4915550123456 am 15/12/26 um 18:32 Uhr","date":"2026-12-15","time":"18:32","location":"null","confidence":0.9}"""

  private fun event(start: String) = Detection(kind = Kind.EVENT, title = "Telefonat", start = start, confidence = 0.95)
  private fun decide(text: String, start: String, s: AppSettings = AppSettings()) = Analyzer.decide(event(start), text, s, now)

  @Test fun theReportedSmsIsNotAdded() {
    val d = Hybrid.merge(LlmJson.parse(answer, "on-device"), RuleEngine.analyze(sms, "", now), sms, now, 60)
    val o = Analyzer.decide(d, sms, AppSettings(), now)
    assertEquals(Decision.IGNORE, o.decision)
  }

  @Test fun otherMissedCallNoticesAtThePastTime() {
    listOf(
      "Anruf in Abwesenheit von +4915550123456 am 15.12. um 18:32",
      "Sie hatten einen verpassten Anruf von Praxis Weber um 18:32 Uhr.",
      "Tom hat dich am 15.12. um 18:32 angerufen.",
      "You have a missed call from +4915550123456 on 15/12 at 18:32.",
      "+4915550123456 tried to call you at 18:32 today.",
    ).forEach { assertEquals(it, Decision.IGNORE, decide(it, "2026-12-15T18:32").decision) }
  }

  @Test fun alsoWithPastAppointmentsAllowed() {
    val o = decide(sms, "2026-12-15T18:32", AppSettings(ignorePast = false))
    assertEquals(Decision.IGNORE, o.decision)
    assertEquals(Why.PAST, o.why)
  }

  @Test fun anAppointmentAheadInTheSameMessageStays() {
    listOf(
      "Ich habe versucht dich anzurufen. Können wir morgen um 15 Uhr telefonieren?" to "2026-12-16T15:00",
      "Anruf in Abwesenheit - Rückruf heute um 20 Uhr" to "2026-12-15T20:00",
      "Sorry, missed call! Let's talk tomorrow at 3pm" to "2026-12-16T15:00",
    ).forEach { (text, start) -> assertNotEquals(text, Decision.IGNORE, decide(text, start).decision) }
  }

  @Test fun anAppointmentThatJustStartedWithoutACallNoticeStays() {
    assertNotEquals(Decision.IGNORE, decide("Telefonat heute um 18:32 Uhr", "2026-12-15T18:32").decision)
  }

  @Test fun aPhoneNumberGluedToAWordStaysInTheTitle() {
    val d = RuleEngine.sanitizeDetection(Detection(kind = Kind.EVENT, title = "Telefonat mit+4915550123456"), "Telefonat morgen um 10")
    assertEquals("Telefonat mit +4915550123456", d.title)
  }
}
