// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal

import de.juliandigitalproducts.notitocal.analysis.Prompt
import de.juliandigitalproducts.notitocal.analysis.RuleEngine
import de.juliandigitalproducts.notitocal.data.AppSettings
import de.juliandigitalproducts.notitocal.model.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/**
 * Decision 03.12.2026 (Julian): an announced parcel delivery day or window stays an appointment ("be at home"). The
 * rules did so already; the prompts said "delivery status → NONE" (open point of erkennungstest-2026-11-30, de-20).
 * Now prompts and rules say the same; a status without a coming day or window stays nothing.
 */
class ZustellfensterTest {
  private val now = LocalDateTime.of(2026, 12, 3, 9, 0)

  @Test fun promptsSayTheSameAsTheRules() {
    val full = Prompt.system(AppSettings(), now, "German")
    assertTrue(full.contains("announced delivery day or time window") && full.contains("is an EVENT"))
    assertFalse("old rule left", full.contains("one-time passwords, delivery status, past"))
    val compact = Prompt.compact(now, "German")
    assertTrue(compact.contains("announced parcel delivery day or time window is an \"EVENT\""))
  }

  @Test fun rulesKeepTheWindowAsAppointment() {
    val window = RuleEngine.analyze("Ihr DHL Paket kommt heute zwischen 14:00 und 16:00 Uhr.", "DHL", now)
    assertEquals(Kind.EVENT, window.kind)
    assertEquals("2026-12-03T14:00", window.start)
    assertEquals("2026-12-03T16:00", window.end)
    listOf(
      "Ihr Paket wurde heute zugestellt.",
      "Your parcel is on its way. Track it here: example.invalid/t/123",
      // Found 03.12.2026: these two were weak events (0.4 / 0.55) because of "heute".
      "Paket heute abgegeben bei Nachbar",
      "Your parcel was delivered today.",
    ).forEach { assertEquals(it, Kind.NONE, RuleEngine.analyze(it, "DHL", now).kind) }
    // Still an appointment: a window with a handover note in the future.
    assertEquals(Kind.EVENT, RuleEngine.analyze("Ihr Paket wird morgen zwischen 10 und 12 Uhr zugestellt.", "DHL", now).kind)
  }
}
