// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import de.juliandigitalproducts.notitocal.analysis.ModelManager
import de.juliandigitalproducts.notitocal.data.AiEngine
import de.juliandigitalproducts.notitocal.data.AppSettings
import de.juliandigitalproducts.notitocal.ui.MainActivity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Regression for "the setup is lost while the model downloads": from the AI step the user opens the model list,
 * the download finishes, and the setup has to continue at the same step – also after leaving it or a restart.
 *
 * The finished download is simulated by placing a model file where DownloadManager would put it (the test needs
 * no network). An existing model is never touched: the dummy file is only written – and removed again – when no
 * file of that name exists. All settings are restored afterwards.
 *
 * Run (emulator or device connected):
 *   ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=de.juliandigitalproducts.notitocal.SetupModelDownloadE2eTest
 */
@RunWith(AndroidJUnit4::class)
class SetupModelDownloadE2eTest {
  private val instrumentation = InstrumentationRegistry.getInstrumentation()
  private val app get() = instrumentation.targetContext.applicationContext as NotiToCalApp
  private val device = UiDevice.getInstance(instrumentation)
  private lateinit var saved: AppSettings
  private var dummyModel: File? = null

  private val aiStep = 6 // 0-based index of the AI step
  private val steps = 10

  private fun s(id: Int, vararg args: Any) = app.getString(id, *args)
  private fun stepLabel(oneBased: Int) = s(R.string.wizard_step_of, oneBased, steps)

  private fun waitText(text: String, timeoutMs: Long = 10_000): UiObject2 =
    device.wait(Until.findObject(By.text(text)), timeoutMs) ?: throw AssertionError("\"$text\" not shown")

  /** Scrolls the step's content until [selector] is visible (the wizard and the model list are scrollable). */
  private fun scrollTo(selector: BySelector): UiObject2 {
    repeat(10) {
      // Only take it when it is clear of the wizard's bottom bar (Back / Next), which covers the lowest part.
      device.wait(Until.findObject(selector), 1_000)?.takeIf { it.visibleBounds.centerY() < device.displayHeight * 3 / 4 }?.let { return it }
      device.swipe(device.displayWidth / 2, device.displayHeight * 2 / 3, device.displayWidth / 2, device.displayHeight / 3, 20)
    }
    throw AssertionError("$selector not found")
  }

  /** Taps [label] (scrolling to it) until [expected] appears – a tap during a scroll fling can get lost. */
  private fun tapUntil(label: String, expected: String) {
    repeat(3) {
      device.waitForIdle()
      scrollTo(By.text(label)).click()
      if (device.wait(Until.hasObject(By.text(expected)), 5_000)) return
    }
    throw AssertionError("tapping \"$label\" did not show \"$expected\"")
  }

  private fun launch() {
    val intent = Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    app.startActivity(intent)
    device.waitForIdle()
  }

  @Before fun setUp() {
    runBlocking {
      saved = app.settings.current
      // Setup not finished, open at the AI step, no model selected yet.
      app.settings.update { it.copy(onboardingDone = false, onboardingStep = aiStep, engine = AiEngine.RULES, onDeviceModelFile = "", onDeviceModelUri = "") }
    }
  }

  @After fun tearDown() {
    device.pressHome()
    dummyModel?.delete() // only the file this test created
    runBlocking { app.settings.update { saved } }
  }

  @Test fun setupContinuesAtTheSameStepAfterTheModelDownload() {
    launch()
    // The saved step is where the setup continues.
    waitText(stepLabel(aiStep + 1))

    scrollTo(By.text(s(R.string.engine_on_device))).click()
    tapUntil(s(R.string.manage_models), s(R.string.models_title))
    // While the setup is open, the tab bar must not offer a way out of it.
    assertNull("tab bar shown during setup", device.findObject(By.text(s(R.string.nav_duplicates))))

    // The download finishes (simulated): the model file appears in the app's model folder.
    val spec = ModelManager.catalog.first { it.id == "smollm-135m" }
    val file = ModelManager.fileFor(app, spec)
    if (!file.exists()) {
      file.writeBytes(ByteArray(2_000_000))
      dummyModel = file
    }
    // The new model is selected automatically and "Next" leads back into the setup.
    waitText(s(R.string.next), 15_000).click()
    waitText(stepLabel(aiStep + 1))
    assertTrue(app.settings.current.onboardingStep == aiStep)

    // A restart continues at the same step instead of step 1.
    device.pressHome()
    launch()
    waitText(stepLabel(aiStep + 1))

    // Leaving the setup: the home screen is usable and the banner leads back to the open step.
    waitText(s(R.string.wizard_later)).click()
    waitText(s(R.string.setup_banner_title))
    assertNotNull(device.findObject(By.text(s(R.string.nav_duplicates))))
    waitText(s(R.string.setup_banner_action, aiStep + 1)).click()
    waitText(stepLabel(aiStep + 1))
  }
}
