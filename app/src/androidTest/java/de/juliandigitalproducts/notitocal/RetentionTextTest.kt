// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products
package de.juliandigitalproducts.notitocal

import android.content.res.Configuration
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class RetentionTextTest {
  @Test fun notificationAccessExplainsTheConfiguredRetentionPeriod() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    for ((language, forms) in mapOf(
      "en" to listOf("1 day ", "2 days ", "5 days "),
      "de" to listOf("1 Tag ", "2 Tage ", "5 Tage "),
      "ru" to listOf("1 день)", "2 дня)", "5 дней)"),
      "pl" to listOf("1 dzień ", "2 dni ", "5 dni "),
    )) {
      val config = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }
      val resources = context.createConfigurationContext(config).resources
      for ((days, expected) in listOf(1, 2, 5).zip(forms)) {
        val duration = resources.getQuantityString(R.plurals.days, days, days)
        val message = resources.getString(R.string.notif_disc_store, duration)
        assertTrue("Expected $expected in $language", message.contains(expected))
      }
    }
  }
}
