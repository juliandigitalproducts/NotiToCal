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
  private fun scrollTo(selector: BySelector, bottom: Int = device.displayHeight * 3 / 4): UiObject2 {
    repeat(10) {
      // Only take it when it is clear of the wizard's bottom bar (Back / Next), which covers the lowest part.
      device.wait(Until.findObject(selector), 1_000)?.takeIf { it.visibleBounds.centerY() < bottom }?.let { return it }
      device.swipe(device.displayWidth / 2, device.displayHeight * 2 / 3, device.displayWidth / 2, device.displayHeight / 3, 20)
    }
    throw AssertionError("$selector not found")
  }

  /** Taps [label] (scrolling to it) until [expected] appears – a tap during a scroll fling can get lost. */
  private fun tapUntil(label: String, expected: String, bottom: Int = device.displayHeight * 3 / 4) {
    repeat(3) {
      device.waitForIdle()
      scrollTo(By.text(label), bottom).click()
      if (device.wait(Until.hasObject(By.text(expected)), 5_000)) return
    }
    throw AssertionError("tapping \"$label\" did not show \"$expected\"")
  }

  private fun launch() {
    val intent = Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    app.startActivity(intent)
    // An idle launcher is not proof that the activity has reached the foreground.
    if (!device.wait(Until.hasObject(By.pkg(app.packageName)), 20_000)) {
      throw AssertionError("Setup activity did not reach the foreground")
    }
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

  @Test fun monitoredAppsCanBeFilteredByPackageName() {
    runBlocking { app.settings.update { it.copy(onboardingDone = true) } }
    launch()
    val tab = waitText(s(R.string.nav_sources))
    val bottom = tab.visibleBounds.top
    tab.click()
    tapUntil(s(R.string.source_notifications), s(R.string.perm_listener), bottom)
    tapUntil(s(R.string.monitored_apps), s(R.string.search), bottom)
    val field = device.findObject(By.clazz("android.widget.EditText"))
    val settings = "com.android.settings"
    field.text = settings
    waitText(settings)
    field.text = "org.example.nonexistent"
    assertTrue(device.wait(Until.gone(By.text(settings)), 5_000))
    field.text = settings
    waitText(settings)
  }

  @Test fun newRoutingRuleOpensTheEditorAndKeepsItsName() {
    runBlocking { app.settings.update { it.copy(onboardingDone = true, routingRules = emptyList()) } }
    launch()
    val tab = waitText(s(R.string.nav_targets))
    val bottom = tab.visibleBounds.top
    tab.click()
    tapUntil(s(R.string.routing_rules), s(R.string.routing_empty), bottom)
    tapUntil(s(R.string.routing_add), s(R.string.routing_edit), bottom)
    val name = "Example calendar"
    val field = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 5_000)
      ?: throw AssertionError("Rule name field missing")
    field.text = name
    waitText(name)
    device.waitForIdle()
    device.findObject(By.desc(s(R.string.back))).click()
    waitText(name)
    assertTrue(app.settings.current.routingRules.single().name == name)
  }

  @Test fun settingsTilesOpenTheirPagesAndPreserveScrollPositionOnReturn() {
    runBlocking { app.settings.update { it.copy(onboardingDone = true) } }
    launch()
    // After navigating, the page title and the bottom tab share a label.
    val tab = waitText(s(R.string.nav_settings))
    val bottom = tab.visibleBounds.top
    tab.click()
    waitText(s(R.string.section_engine))
    val pages = listOf(
      R.string.section_templates to R.string.style_sample_input_label,
      R.string.section_sources to R.string.sources_dashboard_intro,
      R.string.section_targets to R.string.targets_card_events_title,
      R.string.monitored_folders to R.string.folders_screenshots,
      R.string.duplicates_title to R.string.dup_tab_finder,
      R.string.set_locations_title to R.string.loc_auto_group,
      R.string.section_battery to R.string.analysis_schedule,
      R.string.wizards_overview_title to R.string.wz_onboarding_title,
      R.string.full_history_title to R.string.full_history_search_placeholder,
      R.string.section_privacy to R.string.hiw_open,
      R.string.mcp_title to R.string.mcp_enable,
      R.string.statistics_title to R.string.stat_period,
      R.string.diagnose_and_backup to R.string.diagnose_tab_backup,
    )
    for ((tile, content) in pages) {
      tapUntil(s(tile), s(content), bottom)
      device.pressBack()
      waitText(s(tile))
    }
  }

  @Test fun deferredSetupStillAllowsReadingAllGuidePagesAndPrivacyNotices() {
    launch()
    waitText(s(R.string.wizard_later)).click()
    waitText(s(R.string.setup_banner_title))
    waitText(s(R.string.nav_settings)).click()
    tapUntil(s(R.string.section_privacy), s(R.string.hiw_open))
    tapUntil(s(R.string.hiw_open), s(R.string.hiw_1_title))
    val titles = listOf(
      R.string.hiw_2_title, R.string.hiw_3_title, R.string.hiw_4_title, R.string.hiw_5_title,
      R.string.hiw_6_title, R.string.hiw_7_title, R.string.hiw_8_title,
    )
    for (title in titles) {
      device.waitForIdle()
      waitText(s(R.string.next)).click()
      waitText(s(title))
    }
    waitText(s(R.string.ok)).click()
    waitText(s(R.string.hiw_open))
    tapUntil(s(R.string.licenses_google), s(R.string.licenses_google_intro))
    device.pressBack()
    waitText(s(R.string.licenses_open))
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
