// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal

import de.juliandigitalproducts.notitocal.places.LocationSampler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Approximate by default, precise only for the location history, no background location in the Play build. */
class LocationPermissionsTest {
  @Test fun approximatePositionsAreNotStored() {
    assertTrue(LocationSampler.preciseEnough(15f))
    assertTrue(LocationSampler.preciseEnough(250f))
    assertFalse(LocationSampler.preciseEnough(1600f))
    assertFalse(LocationSampler.preciseEnough(-1f))
  }

  @Test fun foregroundSamplingAtMostOncePerInterval() {
    val now = 10_000_000_000L
    assertTrue(LocationSampler.due(0L, 60, now))
    assertFalse(LocationSampler.due(now - 59 * 60_000L, 60, now))
    assertTrue(LocationSampler.due(now - 60 * 60_000L, 60, now))
  }

  @Test fun unitTestBuildUsesBackgroundUnlessPlay() {
    assertEquals(!BuildConfig.PLAY_BUILD, LocationSampler.usesBackground)
  }

  @Test fun playManifestRemovesBackgroundLocation() {
    val manifest = listOf(File("src/play/AndroidManifest.xml"), File("app/src/play/AndroidManifest.xml")).first { it.exists() }.readText()
    assertTrue(manifest.contains("""android.permission.ACCESS_BACKGROUND_LOCATION" tools:node="remove""""))
  }

  @Test fun homeLocationAsksOnlyForApproximate() {
    val src = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }
      .resolve("de/juliandigitalproducts/notitocal/ui/LocationEnrichmentScreen.kt").readText()
    assertTrue(src.contains("locationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION))"))
    assertFalse(src.contains("launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION"))
  }
}
