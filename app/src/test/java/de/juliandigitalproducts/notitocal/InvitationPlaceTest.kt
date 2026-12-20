// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products
package de.juliandigitalproducts.notitocal

import de.juliandigitalproducts.notitocal.analysis.RuleEngine
import org.junit.Assert.assertEquals
import org.junit.Test

class InvitationPlaceTest {
  @Test fun explicitInvitationFields() {
    assertEquals("Conference Room C", RuleEngine.extractLocation("When: Thursday\nWhere: Conference Room C"))
    assertEquals(null, RuleEngine.extractLocation("Where: Microsoft Teams"))
  }

  @Test fun travelDestinations() {
    assertEquals("Köln", RuleEngine.extractLocation("Ausflug nach Köln am Freitag"))
    assertEquals("SFO", RuleEngine.extractLocation("Flight AB 123 departs tomorrow from SFO"))
    assertEquals(null, RuleEngine.extractLocation("Reminder from CEO"))
    assertEquals(null, RuleEngine.extractLocation("Nach Feierabend telefonieren"))
  }

  @Test fun cityAfterRelative() {
    assertEquals("Leipzig", RuleEngine.extractLocation("Essen bei Opa in Leipzig"))
  }

  @Test fun publicVenues() {
    assertEquals("sports center", RuleEngine.extractLocation("Meet at the sports center tomorrow"))
    assertEquals("park", RuleEngine.extractLocation("Lunch at the park"))
    assertEquals(null, RuleEngine.extractLocation("Look at the report"))
  }
}
