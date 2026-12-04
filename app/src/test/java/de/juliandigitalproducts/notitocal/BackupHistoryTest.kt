// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal

import androidx.test.core.app.ApplicationProvider
import de.juliandigitalproducts.notitocal.data.AppJson
import de.juliandigitalproducts.notitocal.data.AppSettings
import de.juliandigitalproducts.notitocal.data.BackupCrypto
import de.juliandigitalproducts.notitocal.data.BackupMigration
import de.juliandigitalproducts.notitocal.data.HistoryBackup
import de.juliandigitalproducts.notitocal.data.LogRepository
import de.juliandigitalproducts.notitocal.data.SettingsBackup
import de.juliandigitalproducts.notitocal.model.Detection
import de.juliandigitalproducts.notitocal.model.Kind
import de.juliandigitalproducts.notitocal.model.SourceType
import de.juliandigitalproducts.notitocal.model.Status
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The message history in a backup: statistics and the overview are computed from it, so a device change must bring it
 * along. Export on one "device", file round trip with password, import on a fresh one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class BackupHistoryTest {
  private val password = "test-passwort-123"
  private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()
  private lateinit var repo: LogRepository

  @Before fun setUp() {
    context.deleteDatabase("notitocal.db")
    repo = LogRepository(context)
  }

  @After fun tearDown() = repo.close()

  /** Simulates the new device: an empty database. */
  private fun freshDevice() {
    repo.close()
    context.deleteDatabase("notitocal.db")
    repo = LogRepository(context)
  }

  private fun restore(backup: SettingsBackup): Int {
    val packed = BackupCrypto.decrypt(requireNotNull(backup.historyEncrypted), password)[HistoryBackup.KEY]
    return repo.importHistory(HistoryBackup.decode(requireNotNull(packed))).added
  }

  @Test fun historyRoundTripsThroughTheBackupFile() {
    val event = Detection(Kind.EVENT, title = "Zahnarzt", start = "2026-12-04T09:00", confidence = 0.9)
    val idA = repo.insert(SourceType.WHATSAPP, "com.whatsapp", "WhatsApp", "Anna", "Zahnarzt Freitag 9 Uhr", event, Status.PENDING, "h-a")
    repo.update(idA, status = Status.ADDED, result = "Kalender")
    repo.insert(SourceType.SMS_RCS, "sms", "Nachrichten", "Familie", "Milch kaufen", Detection(Kind.TASK, title = "Milch"), Status.DISMISSED, "h-b", isGroup = true)
    repo.insert(SourceType.SCREENSHOT, "", "Screenshot", "", "", Detection(), Status.IGNORED, "h-c")
    val before = repo.allEntries()

    val file = AppJson.encodeToString(
      SettingsBackup.serializer(),
      SettingsBackup(settings = AppSettings(), historyEncrypted = HistoryBackup.encrypt(repo.exportHistory(), password)),
    )
    freshDevice()
    assertEquals(0, repo.count())

    assertEquals(3, restore(BackupMigration.decode(file)))
    val after = repo.allEntries()
    assertEquals(before.map { it.copy(id = 0) }.sortedBy { it.text }, after.map { it.copy(id = 0) }.sortedBy { it.text })
    // The overview list is filled right away, and the duplicate index knows the restored messages.
    assertEquals(3, repo.entries.value.size)
    val fingerprints = repo.readableDatabase.rawQuery("SELECT COUNT(*) FROM hash_store", null).use { it.moveToFirst(); it.getInt(0) }
    assertEquals(3, fingerprints)
  }

  @Test fun importingTheSameBackupTwiceAddsNothing() {
    repo.insert(SourceType.NOTIFICATION, "pkg", "App", "Anna", "Treffen", Detection(Kind.EVENT, title = "T"), Status.ADDED, "h-1")
    val backup = SettingsBackup(settings = AppSettings(), historyEncrypted = HistoryBackup.encrypt(repo.exportHistory(), password))
    freshDevice()
    assertEquals(1, restore(backup))
    assertEquals(0, restore(backup))
    assertEquals(1, repo.count())
  }

  @Test fun importKeepsTheEntriesAlreadyOnTheDevice() {
    repo.insert(SourceType.NOTIFICATION, "pkg", "App", "Anna", "alt", Detection(Kind.EVENT, title = "A"), Status.ADDED, "h-alt")
    val backup = SettingsBackup(settings = AppSettings(), historyEncrypted = HistoryBackup.encrypt(repo.exportHistory(), password))
    freshDevice()
    repo.insert(SourceType.NOTIFICATION, "pkg", "App", "Tom", "neu", Detection(Kind.TASK, title = "N"), Status.PENDING, "h-neu")
    assertEquals(1, restore(backup))
    assertEquals(setOf("alt", "neu"), repo.allEntries().map { it.text }.toSet())
  }

  @Test fun version4FixtureRestoresItsHistory() {
    val text = requireNotNull(javaClass.classLoader?.getResource("backups/notitocal-nach-0.1.8-v4.json")).readText()
    assertEquals(3, restore(BackupMigration.decode(text)))
    val entries = repo.allEntries().associateBy { it.text }
    val dentist = entries.getValue("Zahnarzt am Freitag um 9 Uhr")
    assertEquals(Status.ADDED, dentist.status)
    assertEquals(SourceType.WHATSAPP, dentist.source)
    assertEquals("Zahnarzt", dentist.detection.title)
    assertTrue(entries.getValue("Bitte Milch kaufen").isGroup)
    // Values of a newer app version fall back like a stored row does.
    val unknown = entries.getValue("Hallo")
    assertEquals(SourceType.MANUAL, unknown.source)
    assertEquals(Status.IGNORED, unknown.status)
  }
}
