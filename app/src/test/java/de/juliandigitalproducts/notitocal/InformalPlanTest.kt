// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products
package de.juliandigitalproducts.notitocal

import de.juliandigitalproducts.notitocal.analysis.DateParser
import de.juliandigitalproducts.notitocal.analysis.RuleEngine
import de.juliandigitalproducts.notitocal.data.AppSettings
import de.juliandigitalproducts.notitocal.model.Kind
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime
import java.time.LocalTime

class InformalPlanTest {
  private val now = LocalDateTime.of(2026, 12, 1, 9, 0)
  private val settings = AppSettings()

  private fun suggested(text: String) {
    val result = RuleEngine.analyze(text, now = now)
    assertEquals(text, Kind.EVENT, result.kind)
    assertTrue("$text: ${result.confidence}", result.confidence >= settings.eventMinConfidence)
  }

  @Test fun socialQuestionsHaveATimeAndAnActivity() {
    suggested("Morgen 18:30 Tennis?")
    suggested("Saturday at 8pm, movie?")
    suggested("Freitag um 15 Uhr zum Gebutstag von Kim?")
  }

  @Test fun aPersonalPickupIsNotAnErrand() {
    suggested("Um 6 Uhr morgen früh hole ich euch ab")
    suggested("Ich hol dich morgen um 18 Uhr ab")
    assertNotEquals(Kind.EVENT, RuleEngine.analyze("Bitte morgen um 10 Uhr Paket abholen", now = now).kind)
  }

  @Test fun medicalRemindersCanAlreadyHaveAScheduledTime() {
    suggested("Reminder: dental checkup on Friday at 2pm")
    suggested("Reminder: dental cleaning on Friday at 2pm")
  }

  @Test fun approximateHourKeepsItsUncertainty() {
    for ((message, hour) in mapOf(
      "Dinner on Friday 7ish?" to 19,
      "Lunch on Friday at 1-ish?" to 13,
      "Breakfast tomorrow 6ish?" to 6,
    )) {
      val parsed = DateParser.parse(message, now)
      assertEquals(message, LocalTime.of(hour, 0), parsed.time)
      assertTrue(message, parsed.vagueTime)
      suggested(message)
      assertTrue(RuleEngine.analyze(message, now = now).confidence < settings.autoAddConfidence)
    }
  }

  @Test fun quantitiesAndOrdinaryQuestionsAreNotPlans() {
    for (message in listOf("Dinner on Friday for 6ish people", "Friday 5ish tickets", "We need 4ish chairs tomorrow")) {
      assertNull(message, DateParser.parse(message, now).time)
    }
    for (message in listOf("Morgen um 10 Uhr?", "Tennis?", "Movie tickets?", "Tomorrow at 5 buy milk")) {
      val result = RuleEngine.analyze(message, now = now)
      assertFalse(message, result.kind == Kind.EVENT && result.confidence >= settings.eventMinConfidence)
    }
  }

  @Test fun cinemaAfterTheQuestionBelongsToThePlan() {
    assertEquals("Cinema Central", RuleEngine.extractLocation("Film on Saturday at 7pm? Cinema Central"))
    assertNull(RuleEngine.extractLocation("Cinema tickets for tomorrow?"))
  }
}
