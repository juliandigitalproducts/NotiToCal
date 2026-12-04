// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal

import de.juliandigitalproducts.notitocal.analysis.TitleBuilder
import org.junit.Assert.assertEquals
import org.junit.Test

/** Titel in den neuen Sprachen ohne Reste der herausgeschnittenen Datums- und Zeitangaben (03.12.2026). */
class TitelNeueSprachenTest {
  @Test fun russisch() {
    assertEquals("Встреча в офисе", TitleBuilder.dropParticles("Встреча в в в офисе"))
    assertEquals("Приём у врача", TitleBuilder.dropParticles("В приём у врача"))
    assertEquals("Встретимся", TitleBuilder.dropParticles("Встретимся"))
  }

  @Test fun japanischUndChinesisch() {
    assertEquals("忘年会です🍻", TitleBuilder.dropParticles("、から忘年会です🍻"))
    assertEquals("渋谷で打ち合わせしましょう", TitleBuilder.dropParticles("に渋谷で打ち合わせしましょう"))
    assertEquals("聚餐，别忘了", TitleBuilder.dropParticles("聚餐，别忘了"))
  }

  @Test fun tuerkisch() {
    assertEquals("Toplantı var", TitleBuilder.dropParticles("Saat 'te toplantı var"))
    assertEquals("Akşam yemeğe gelir misin", TitleBuilder.dropParticles("Akşam yemeğe gelir misin"))
  }

  /** Deutsch und Englisch bleiben, wie sie sind (auch ein Titel, der mit "in" oder "an" beginnt). */
  @Test fun andereSprachenUnveraendert() {
    listOf("Kino mit Lea", "Lunch at Rosie's", "In der Aula", "Essen bei Oma").forEach { assertEquals(it, TitleBuilder.dropParticles(it)) }
  }
}
