// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal

import de.juliandigitalproducts.notitocal.analysis.Analyzer
import de.juliandigitalproducts.notitocal.analysis.DateParser
import de.juliandigitalproducts.notitocal.analysis.Decision
import de.juliandigitalproducts.notitocal.analysis.Hybrid
import de.juliandigitalproducts.notitocal.analysis.LlmJson
import de.juliandigitalproducts.notitocal.analysis.RuleEngine
import de.juliandigitalproducts.notitocal.data.AppSettings
import de.juliandigitalproducts.notitocal.model.Detection
import de.juliandigitalproducts.notitocal.model.Kind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.TimeZone

/** Fixes aus dem Erkennungstest vom 30.11.2026 (docs/erkennungstest-2026-11-30.md). */
class ErkennungFixes1130Test {
  private val now = LocalDateTime.of(2026, 11, 30, 9, 15) // Montag
  private val savedZone = TimeZone.getDefault()
  @Before fun pinZone() { TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin")) }
  @After fun restoreZone() { TimeZone.setDefault(savedZone) }

  private fun cancelled(text: String) = RuleEngine.scores(text.lowercase()).cancelled

  private fun decided(text: String) = Analyzer.decide(RuleEngine.analyze(text, "", now), text, AppSettings(), now)

  // --- Absagen -----------------------------------------------------------------------------------------------------

  @Test fun englishCancelIsACancellation() {
    assertTrue(cancelled("Sorry, I have to cancel our meeting on Wednesday at 2pm. Will get back to you."))
    assertTrue(cancelled("We need to cancel tomorrow's dinner"))
    assertTrue(cancelled("I can't make it on Friday at 6, sorry"))
    assertTrue(cancelled("Ich muss das Treffen morgen um 10 leider absagen."))
    val o = decided("Sorry, I have to cancel our meeting on Wednesday at 2pm. Will get back to you.")
    assertFalse(o.detection.kind == Kind.EVENT && o.decision != Decision.IGNORE)
  }

  @Test fun cancellationHintInAConfirmationIsNoCancellation() {
    val sms = "Praxis Dr. Albers: Ihr Termin am 07.12. um 08:40 Uhr ist bestätigt. Bei Verhinderung bitte 24 h vorher absagen."
    assertFalse(cancelled(sms))
    assertFalse(cancelled("Your appointment is on Dec 8 at 9:15 AM. If you need to cancel, please call us at least 24 hours in advance."))
    val o = decided(sms)
    assertEquals(Kind.EVENT, o.detection.kind)
    assertNotEquals(Decision.IGNORE, o.decision)
    assertEquals("2026-12-07T08:40", o.detection.start)
  }

  // --- Erfundene Termine (On-Device) -------------------------------------------------------------------------------

  @Test fun inventedMeetingFromSmallTalkIsDropped() {
    val text = "lol that was hilarious 😂 see you around"
    val answer = """{"kind":"EVENT","title":"Meeting with friend","description":"Meeting with friend","date":"2026-12-04","time":"14:00","location":"bei uns","confidence":0.95}"""
    val d = Hybrid.merge(LlmJson.parse(answer, "on-device"), RuleEngine.analyze(text, "", now), text, now, 60)
    assertEquals(Kind.NONE, d.kind)
  }

  @Test fun realPlaceOrTimeStillLetsTheModelDecide() {
    // No date words the rules know, but a time in the message: the model stays in charge.
    val text = "Yarın saat 15:00 kahve?"
    val answer = """{"kind":"EVENT","title":"Kaffee","description":"","date":"2026-12-01","time":"15:00","location":null,"confidence":0.9}"""
    val d = Hybrid.merge(LlmJson.parse(answer, "on-device"), RuleEngine.analyze(text, "", now), text, now, 60)
    assertEquals(Kind.EVENT, d.kind)
  }

  // --- US-Datum ------------------------------------------------------------------------------------------------------

  @Test fun usDateInEnglishText() {
    assertEquals(LocalDate.of(2026, 12, 8), DateParser.parse("Reminder: Your dental cleaning with Dr. Patel is on 12/8 at 9:15 AM. Reply C to confirm.", now).date)
    // The day-first reading is the nearer one: kept.
    assertEquals(LocalDate.of(2026, 12, 1), DateParser.parse("Meeting with the team on 1/12 at the office", now).date)
    // German text stays day/month.
    assertEquals(LocalDate.of(2027, 4, 3), DateParser.parse("Termin am 3/4 um 10 Uhr", now).date)
  }

  // --- Modellantworten (LlmJson) -----------------------------------------------------------------------------------

  @Test fun dateWithoutTimeIsAllDay() {
    val d = LlmJson.parse("""{"kind":"EVENT","title":"Geburtstag","start":"2026-12-05","end":"2026-12-05","all_day":false}""", "t")!!
    assertTrue(d.allDay)
  }

  @Test fun secondsAndOffsetsBecomeLocalMinutes() {
    val d = LlmJson.parse("""{"kind":"EVENT","title":"Call","start":"2026-12-02T10:00:00-05:00","end":"2026-12-02T11:00:00-05:00","all_day":false}""", "t")!!
    assertEquals("2026-12-02T16:00", d.start)
    assertEquals("2026-12-02T17:00", d.end)
    assertEquals("2026-12-01T15:00", LlmJson.parse("""{"kind":"EVENT","title":"x","start":"2026-12-01T15:00:00"}""", "t")!!.start)
  }

  // --- Voller Prompt: Abgleich mit Regeln und Parser ---------------------------------------------------------------

  private fun event(start: String, end: String? = null) =
    Detection(Kind.EVENT, title = "x", start = start, end = end, allDay = 'T' !in start, confidence = 0.9, engine = "cloud")

  @Test fun parserDateWinsOverModelArithmetic() {
    assertEquals("2026-12-14T10:30", Hybrid.checkModelAnswer(event("2026-12-10T10:30"), "Follow-up appointment in two weeks, same time (10:30)", now, 60).start)
    assertEquals("2026-12-02T20:00", Hybrid.checkModelAnswer(event("2026-12-02T11:00", "2026-12-02T12:00"), "Webinar starts Wednesday 11am PST – link: https://zoom.us/j/123456789", now, 60).start)
    assertEquals("2026-11-30T19:30", Hybrid.checkModelAnswer(event("2026-11-30T07:30"), "Heute um halb 8 Probe im Gemeindesaal, bitte pünktlich sein", now, 60).start)
    val massage = Hybrid.checkModelAnswer(event("2026-12-12T11:00", "2026-12-12T12:30"), "Massage am 12.12. um 11 Uhr, dauert 90 Minuten", now, 60)
    assertEquals("2026-12-12T12:30", massage.end)
  }

  @Test fun modelTimeKeptWhenParserHasOnlyTheDay() {
    val d = Hybrid.checkModelAnswer(event("2026-12-06T18:00"), "dinnr at moms on sunday 6ish?", now, 60)
    assertEquals("2026-12-06T18:00", d.start)
    assertFalse(d.allDay)
  }

  @Test fun cancellationEndsAModelEventUnlessItIsMoved() {
    assertEquals(Kind.NONE, Hybrid.checkModelAnswer(event("2026-12-01"), "Das Training morgen um 18 Uhr fällt leider aus, Halle ist gesperrt.", now, 60).kind)
    val moved = Hybrid.checkModelAnswer(event("2026-12-04T09:00"), "Kleine Änderung: Das Teammeeting wird von Donnerstag auf Freitag 9 Uhr verschoben.", now, 60)
    assertEquals(Kind.EVENT, moved.kind)
    assertEquals("2026-12-04T09:00", moved.start)
  }
}
