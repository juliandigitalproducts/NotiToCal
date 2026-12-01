// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal

import de.juliandigitalproducts.notitocal.data.AppJson
import de.juliandigitalproducts.notitocal.data.AppSettings
import de.juliandigitalproducts.notitocal.ui.WizardProgress
import org.junit.Assert.assertEquals
import org.junit.Test

/** The open setup step is stored, so the wizard continues there (model download, leaving the setup, restart). */
class WizardProgressTest {
  @Test fun savedStepIsWhereTheSetupContinues() {
    assertEquals(0, WizardProgress.resumeIndex(0, 10))
    assertEquals(6, WizardProgress.resumeIndex(6, 10))
    assertEquals(9, WizardProgress.resumeIndex(9, 10))
  }

  @Test fun invalidStepStartsOver() {
    assertEquals(0, WizardProgress.resumeIndex(-1, 10))
    assertEquals(0, WizardProgress.resumeIndex(10, 10))
    assertEquals(0, WizardProgress.resumeIndex(99, 10))
  }

  @Test fun wizardHasTenSteps() {
    assertEquals(10, WizardProgress.stepCount)
  }

  @Test fun stepSurvivesSavingAndLoadingTheSettings() {
    val raw = AppJson.encodeToString(AppSettings.serializer(), AppSettings(onboardingStep = 6))
    assertEquals(6, AppJson.decodeFromString(AppSettings.serializer(), raw).onboardingStep)
  }

  @Test fun settingsFromOlderVersionsStartAtTheFirstStep() {
    val old = """{"settingsVersion":7,"onboardingDone":false}"""
    val s = AppJson.decodeFromString(AppSettings.serializer(), old)
    assertEquals(0, s.onboardingStep)
    assertEquals(false, s.onboardingDone)
  }
}
