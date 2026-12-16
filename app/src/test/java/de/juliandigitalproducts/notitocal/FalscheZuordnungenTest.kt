// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal

import de.juliandigitalproducts.notitocal.analysis.Analyzer
import de.juliandigitalproducts.notitocal.analysis.Decision
import de.juliandigitalproducts.notitocal.analysis.Hybrid
import de.juliandigitalproducts.notitocal.analysis.LlmJson
import de.juliandigitalproducts.notitocal.analysis.PipelineB
import de.juliandigitalproducts.notitocal.analysis.RuleEngine
import de.juliandigitalproducts.notitocal.data.AppSettings
import de.juliandigitalproducts.notitocal.model.Detection
import de.juliandigitalproducts.notitocal.model.Kind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDateTime
import java.util.TimeZone

/** Erfundene Nachrichten, die bei der Suche nach weiteren Fällen wie der Mailbox-SMS falsch zugeordnet wurden (16.12.2026). */
class FalscheZuordnungenTest {
  private val now = LocalDateTime.of(2026, 12, 16, 10, 5)
  private val savedZone = TimeZone.getDefault()
  @Before fun pinZone() { TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin")) }
  @After fun restoreZone() { TimeZone.setDefault(savedZone) }

  private fun rules(text: String) = Analyzer.decide(RuleEngine.analyze(text, "", now), text, AppSettings(), now)
  private fun event(text: String, start: String, end: String? = null) =
    Analyzer.decide(Detection(kind = Kind.EVENT, title = "x", start = start, end = end, confidence = 0.95), text, AppSettings(), now)

  @Test fun toldAboutAfterwards() {
    listOf(
      "Gestern um 18 Uhr war ich beim Arzt",
      "Wir waren gestern um 20 Uhr im Kino",
      "Yesterday at 6pm I was at the dentist",
    ).forEach { assertEquals(it, Decision.IGNORE, event(it, "2026-12-16T18:00").decision) }
  }

  @Test fun yesterdayMentionedNextToAComingAppointment() {
    listOf(
      "Gestern war es zu spät, treffen wir uns heute um 18 Uhr?",
      "Wie gestern besprochen: Termin um 18 Uhr",
      "It was too late yesterday, dinner tonight at 6pm?",
    ).forEach { assertNotEquals(it, Decision.IGNORE, event(it, "2026-12-16T18:00").decision) }
  }

  @Test fun yesterdayMentionedInAMessageThatProposesSomething() {
    listOf(
      "Schade, dass du gestern nicht da warst. Kino Freitag 19 Uhr?" to "2026-12-18T19:00",
      "Gestern warst du nicht da, komm am 21.12. um 15 Uhr vorbei" to "2026-12-21T15:00",
      "Sorry I was sick yesterday, can we do Friday at 3pm?" to "2026-12-18T15:00",
      "Gestern war so schön, Samstag 20 Uhr wieder?" to "2026-12-19T20:00",
    ).forEach { (text, start) -> assertNotEquals(text, Decision.IGNORE, event(text, start).decision) }
  }

  @Test fun theWordHotlineAloneDropsNothing() {
    listOf(
      "Workshop mit dem Hotline-Team am Freitag um 14 Uhr" to "2026-12-18T14:00",
      "Meeting with the hotline team Friday 3pm" to "2026-12-18T15:00",
      "Schulung zu unseren neuen Öffnungszeiten am Freitag um 14 Uhr" to "2026-12-18T14:00",
    ).forEach { (text, start) -> assertNotEquals(text, Decision.IGNORE, event(text, start).decision) }
  }

  @Test fun aMeetingThatStartsNowIsToday() {
    val o = rules("Meeting startet jetzt, 10:00 Uhr, Zoom")
    assertEquals("2026-12-16T10:00", o.detection.start)
    assertNotEquals(Decision.IGNORE, o.decision)
  }

  @Test fun aPassedTimeWithoutNowIsStillTomorrow() {
    assertEquals("2026-12-17T10:00", RuleEngine.analyze("Meeting um 10:00 Uhr, Zoom", "", now).start)
  }

  @Test fun aMealAtSomeonesPlaceIsSuggested() {
    listOf("Essen am Freitag um 19 Uhr bei uns", "Dinner at ours on Friday at 7pm").forEach {
      val o = rules(it)
      assertEquals(it, Kind.EVENT, o.detection.kind)
      assertEquals(it, Decision.ASK, o.decision)
    }
  }

  @Test fun duplicatesWithoutAModelAnswerAreNoFinding() = runBlocking {
    val events = listOf(
      PipelineB.CandidateEvent("1", "Zahnarzt", 1_797_850_800_000, 1_797_854_400_000),
      PipelineB.CandidateEvent("2", "Geburtstag Oma", 1_798_045_200_000, 1_798_059_600_000),
    )
    val result = PipelineB.process(events, settings = AppSettings(), allowAlgorithmicFallback = false)
    assertTrue(result.mergeGroups.isEmpty())
  }

  @Test fun duplicateGroupsWithInventedIdsAreDropped() {
    val events = listOf(PipelineB.CandidateEvent("41", "Kino", 0, 1), PipelineB.CandidateEvent("42", "Kino", 0, 1))
    fun answer(a: String, b: String) = PipelineB.parseResultJson(
      """{"mergeGroups":[{"groupId":"g","sourceEventIds":["$a","$b"],"primaryKeepId":"$a","idsToDelete":["$b"],"mergeReason":"x","mergedResult":{"title":"Kino","startIso":"","endIso":"","durationMinutes":60,"locationTitle":"","locationAddress":"","locationSource":"NONE","description":""}}]}""",
    )!!
    assertTrue(PipelineB.onlyKnownEvents(answer("evt_1", "evt_2"), events).mergeGroups.isEmpty())
    assertEquals(1, PipelineB.onlyKnownEvents(answer("41", "42"), events).mergeGroups.size)
  }

  @Test fun timeStampsOfNotices() {
    listOf(
      "Your card was used on Dec 16 at 9:58 at Tesco" to "2026-12-16T09:58",
      "Julian hat dich am 16.12. um 10:03 zur Gruppe Skiurlaub hinzugefügt" to "2026-12-16T10:03",
      "Deine SMS konnte am 16.12. um 10:03 nicht zugestellt werden" to "2026-12-16T10:03",
    ).forEach { (text, start) -> assertEquals(text, Decision.IGNORE, event(text, start).decision) }
  }

  @Test fun aRunningAppointmentWithAWrittenEndStays() {
    assertNotEquals(Decision.IGNORE, event("Workshop heute 10 bis 17 Uhr", "2026-12-16T10:00", "2026-12-16T17:00").decision)
  }

  @Test fun anAppointmentInTenMinutesStays() {
    assertNotEquals(Decision.IGNORE, rules("Treffen wir uns heute um 10:15 im Café Lotte?").decision)
  }

  @Test fun openingHours() {
    listOf(
      "Unsere Hotline ist Montag bis Freitag von 9 bis 17 Uhr erreichbar",
      "Wir sind Montag bis Samstag von 8 bis 20 Uhr geöffnet",
      "We are open Monday to Friday from 9am to 5pm",
    ).forEach { assertEquals(it, Decision.IGNORE, event(it, "2026-12-21T09:00", "2026-12-21T17:00").decision) }
  }

  @Test fun anAppointmentThatMentionsTheHotlineStays() {
    val text = "Ihr Termin am 18.12. um 08:30. Bei Fragen erreichen Sie unsere Hotline."
    assertNotEquals(Decision.IGNORE, event(text, "2026-12-18T08:30").decision)
  }

  @Test fun aPercentageAdIsNoise() {
    assertTrue(RuleEngine.scores("Nur bis Sonntag: 20 % auf alle Wintermäntel!").noise >= 0.3)
  }

  private fun merged(text: String, confidence: Double = 0.9): Detection {
    val answer = """{"kind":"EVENT","title":"Sicherung","date":"2026-12-17","time":"14:00","location":null,"confidence":$confidence}"""
    return Hybrid.merge(LlmJson.parse(answer, "on-device"), RuleEngine.analyze(text, "", now), text, now, 60)
  }

  @Test fun aSureModelDoesNotLiftWeakRulesToAutomatic() {
    val text = "Sicherung läuft morgen um 14:00"
    val rules = RuleEngine.analyze(text, "", now)
    assertEquals(Kind.EVENT, rules.kind)
    assertTrue(rules.confidence < 0.6)
    assertEquals(Hybrid.WEAK_AGREE_MAX_CONFIDENCE, merged(text).confidence, 0.001)
    assertTrue(merged(text).confidence < AppSettings().autoAddConfidence)
  }

  @Test fun aSureModelWithSureRulesStaysSure() {
    assertTrue(merged("Zahnarzttermin morgen um 14 Uhr").confidence >= 0.9)
  }

  @Test fun severalLeftoverPrepositionsLeaveTheTitle() {
    assertEquals("Elternabend", Hybrid.cleanTitle("Elternabend am um", now))
  }
}
