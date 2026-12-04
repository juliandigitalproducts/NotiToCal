// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal

import de.juliandigitalproducts.notitocal.data.AiEngine
import de.juliandigitalproducts.notitocal.data.AppJson
import de.juliandigitalproducts.notitocal.data.AppSettings
import de.juliandigitalproducts.notitocal.data.BackupCrypto
import de.juliandigitalproducts.notitocal.data.BackupMigration
import de.juliandigitalproducts.notitocal.data.BackupMigration.Reason
import de.juliandigitalproducts.notitocal.data.HistoryBackup
import de.juliandigitalproducts.notitocal.data.HistoryRecord
import de.juliandigitalproducts.notitocal.data.LocationRecognitionMode
import de.juliandigitalproducts.notitocal.data.ProviderType
import de.juliandigitalproducts.notitocal.data.RuleKind
import de.juliandigitalproducts.notitocal.data.SettingsBackup
import de.juliandigitalproducts.notitocal.data.SettingsMigration
import de.juliandigitalproducts.notitocal.data.TargetType
import de.juliandigitalproducts.notitocal.output.DuplicateMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Backup files of earlier versions. The files in `resources/backups` were written by the original export code of each
 * release (CalNotifAI 1.4.2, 1.5.0, 1.5.4, 1.5.19 and NotiToCal 1.0.0, compiled from the git history); only the
 * plain-text test keys were renamed afterwards. `notitocal-nach-0.1.8-v4.json` (format 4 with the message history) was
 * built from the 1.0.0 file with the same encryption (PBKDF2-HMAC-SHA256, AES-GCM, test password below), since no
 * released version writes format 4 yet.
 */
class BackupMigrationTest {
  private val password = "test-passwort-123"

  private fun fixture(name: String): String =
    requireNotNull(javaClass.classLoader?.getResource("backups/$name")) { "missing fixture $name" }.readText()

  /** The values every fixture was exported with. */
  private fun assertCommonSettings(settings: AppSettings) {
    assertTrue(settings.onboardingDone)
    assertEquals(14, settings.keepLogDays)
    assertEquals(AiEngine.CLOUD, settings.engine)
    assertEquals(ProviderType.ANTHROPIC, settings.provider)
    assertEquals(45, settings.dedupeMinutes)
    assertEquals(7L, settings.calendarId)
    val rule = settings.routingRules.single()
    assertEquals("Arbeit", rule.name)
    assertEquals(RuleKind.EVENT, rule.kind)
    assertEquals("Meeting", rule.keywords)
    assertEquals(setOf(TargetType.TODOIST), rule.extraTargets)
    assertEquals(SettingsMigration.CURRENT, settings.settingsVersion)
  }

  private fun assertCurrentFormat(backup: SettingsBackup) {
    assertEquals(BackupMigration.APP, backup.app)
    assertEquals(BackupMigration.CURRENT_VERSION, backup.backupVersion)
  }

  /** No version before backup format 4 exported the message history: statistics start empty after such an import. */
  private fun assertNoMessageHistory(backup: SettingsBackup) = assertNull(backup.historyEncrypted)

  private fun assertMergeHistory(backup: SettingsBackup) {
    val record = backup.mergeHistory.single()
    assertEquals("Zahnarzt Dr. Weber", record.primaryAfter.title)
    assertEquals(DuplicateMatcher.RemovalMode.MARK_DUPLICATE, record.removalMode)
    assertEquals(setOf("sig-a", "sig-b"), backup.ignoredDuplicates)
  }

  @Test fun calNotifAi142Version1() {
    val backup = BackupMigration.decode(fixture("calnotifai-1.4.2-v1.json"))
    assertCurrentFormat(backup)
    assertNoMessageHistory(backup)
    assertCommonSettings(backup.settings)
    assertEquals(mapOf("anthropic_key" to "testwert-142"), backup.secrets)
    // "Transcriber off" in 1.4.2 becomes a switched-off Anti-Vocale (SettingsMigration), not the default "on".
    assertFalse(backup.settings.antiVocaleEnabled)
    assertNull(backup.secretsEncrypted)
    assertTrue(backup.mergeHistory.isEmpty())
  }

  @Test fun calNotifAi150Version2WithEncryptedSecrets() {
    val backup = BackupMigration.decode(fixture("calnotifai-1.5.0-v2.json"))
    assertCurrentFormat(backup)
    assertNoMessageHistory(backup)
    assertCommonSettings(backup.settings)
    assertTrue(backup.secrets.isEmpty())
    assertEquals(mapOf("anthropic_key" to "sk-test-150"), BackupCrypto.decrypt(assertNotNullAndGet(backup.secretsEncrypted), password))
  }

  @Test fun calNotifAi154Version3WithDuplicateHistory() {
    val backup = BackupMigration.decode(fixture("calnotifai-1.5.4-v3.json"))
    assertCurrentFormat(backup)
    assertNoMessageHistory(backup)
    assertCommonSettings(backup.settings)
    assertEquals(mapOf("anthropic_key" to "testwert-154"), backup.secrets)
    assertMergeHistory(backup)
  }

  @Test fun calNotifAi1519Version3WithLocationHistory() {
    val backup = BackupMigration.decode(fixture("calnotifai-1.5.19-v3.json"))
    assertCurrentFormat(backup)
    assertNoMessageHistory(backup)
    assertCommonSettings(backup.settings)
    assertFalse(backup.settings.antiVocaleEnabled)
    assertEquals(LocationRecognitionMode.THOROUGH, backup.settings.locationRecognitionMode)
    assertMergeHistory(backup)
    assertEquals(mapOf("anthropic_key" to "sk-test-v1519"), BackupCrypto.decrypt(assertNotNullAndGet(backup.secretsEncrypted), password))
    assertEquals("[]", BackupCrypto.decrypt(assertNotNullAndGet(backup.placesEncrypted), password)["places"])
  }

  @Test fun notiToCal100Version3() {
    val backup = BackupMigration.decode(fixture("notitocal-1.0.0-v3.json"))
    assertCurrentFormat(backup)
    assertNoMessageHistory(backup)
    assertCommonSettings(backup.settings)
    assertMergeHistory(backup)
    assertEquals(mapOf("anthropic_key" to "sk-test-ntc100"), BackupCrypto.decrypt(assertNotNullAndGet(backup.secretsEncrypted), password))
  }

  @Test fun currentExportRoundTrips() {
    val original = SettingsBackup(
      settings = AppSettings(onboardingDone = true, keepLogDays = 21, engine = AiEngine.SELF_HOSTED),
      secrets = mapOf("k" to "v"),
      ignoredDuplicates = setOf("x"),
    )
    val decoded = BackupMigration.decode(AppJson.encodeToString(SettingsBackup.serializer(), original))
    assertEquals(original, decoded)
  }

  @Test fun currentExportWithEveryEncryptedPartRoundTrips() {
    val history = listOf(
      HistoryRecord(created = 1L, source = "WHATSAPP", pkg = "com.whatsapp", sender = "Anna", text = "Kino um 8", status = "ADDED", hash = "h1"),
    )
    val original = SettingsBackup(
      settings = AppSettings(onboardingDone = true, keepLogDays = 21),
      secretsEncrypted = BackupCrypto.encrypt(mapOf("anthropic_key" to "sk-test"), password),
      placesEncrypted = BackupCrypto.encrypt(mapOf("places" to "[]"), password),
      historyEncrypted = HistoryBackup.encrypt(history, password),
      ignoredDuplicates = setOf("x"),
    )
    val decoded = BackupMigration.decode(AppJson.encodeToString(SettingsBackup.serializer(), original))
    assertEquals(original, decoded)
    assertEquals(4, decoded.backupVersion)
    val packed = BackupCrypto.decrypt(assertNotNullAndGet(decoded.historyEncrypted), password)[HistoryBackup.KEY]
    assertEquals(history, HistoryBackup.decode(assertNotNullAndGet(packed)))
  }

  @Test fun emptyHistoryIsNotWritten() = assertNull(HistoryBackup.encrypt(emptyList(), password))

  @Test fun damagedHistoryIsRejected() {
    try {
      HistoryBackup.decode("bm8gZ3ppcA==")
      fail("damaged history must not be accepted")
    } catch (_: Exception) {
      // expected
    }
  }

  @Test fun notiToCalVersion4WithMessageHistory() {
    val backup = BackupMigration.decode(fixture("notitocal-nach-0.1.8-v4.json"))
    assertCurrentFormat(backup)
    assertCommonSettings(backup.settings)
    assertMergeHistory(backup)
    assertEquals(mapOf("anthropic_key" to "sk-test-v4"), BackupCrypto.decrypt(assertNotNullAndGet(backup.secretsEncrypted), password))
    assertTrue(BackupCrypto.decrypt(assertNotNullAndGet(backup.placesEncrypted), password)["places"]!!.contains("Praxis Dr. Weber"))
    val packed = BackupCrypto.decrypt(assertNotNullAndGet(backup.historyEncrypted), password)[HistoryBackup.KEY]
    val history = HistoryBackup.decode(assertNotNullAndGet(packed))
    assertEquals(listOf("Zahnarzt am Freitag um 9 Uhr", "Bitte Milch kaufen", "Hallo"), history.map { it.text })
    assertTrue(history[1].isGroup)
  }

  @Test fun version4BackupWithoutHistoryStaysReadable() {
    val json = """{"app":"NotiToCal","backupVersion":4,"settings":{"keepLogDays":21}}"""
    val backup = BackupMigration.decode(json)
    assertEquals(21, backup.settings.keepLogDays)
    assertNull(backup.historyEncrypted)
  }

  @Test fun unknownFieldsAndNewerVersionsAreIgnored() {
    val json = """
      {"app":"NotiToCal","backupVersion":9,"futureField":{"a":1},"settings":{"keepLogDays":21,"brandNewSetting":true},
       "secrets":{"k":"v","n":5},"ignoredDuplicates":["a",3]}
    """
    val backup = BackupMigration.decode(json)
    assertEquals(21, backup.settings.keepLogDays)
    assertEquals(mapOf("k" to "v"), backup.secrets)
    assertEquals(setOf("a"), backup.ignoredDuplicates)
  }

  @Test fun oneDamagedValueOnlyDropsThatValue() {
    val json = """
      {"app":"CalNotifAI","backupVersion":3,"settings":{"keepLogDays":"lots","dedupeMinutes":33,"engine":"CLOUD",
       "routingRules":[{"name":"R","extraTargets":["TODOIST","REMOVED_TARGET"]}]},
       "mergeHistory":[{"broken":true}],"secretsEncrypted":{"salt":1}}
    """
    val backup = BackupMigration.decode(json)
    assertEquals(AppSettings().keepLogDays, backup.settings.keepLogDays)
    assertEquals(33, backup.settings.dedupeMinutes)
    assertEquals(AiEngine.CLOUD, backup.settings.engine)
    assertTrue(backup.mergeHistory.isEmpty())
    assertNull(backup.secretsEncrypted)
  }

  @Test fun appNameVariantsAndMissingNameAreAccepted() {
    for (app in listOf("CalNotifAI", "calnotifai", "de.juliandigitalproducts.calnotifai", "NotiToCal", "Noti-To-Cal")) {
      assertEquals(app, 5, BackupMigration.decode("""{"app":"$app","settings":{"dedupeMinutes":5}}""").settings.dedupeMinutes)
    }
    assertEquals(5, BackupMigration.decode("""{"settings":{"dedupeMinutes":5}}""").settings.dedupeMinutes)
  }

  @Test fun bareSettingsDocumentIsAccepted() {
    val backup = BackupMigration.decode("""{"onboardingDone":true,"keepLogDays":10,"engine":"CLOUD"}""")
    assertEquals(10, backup.settings.keepLogDays)
    assertTrue(backup.secrets.isEmpty())
  }

  @Test fun unreadableFilesGetAClearReason() {
    assertReason(Reason.NOT_JSON, "this is not json")
    assertReason(Reason.NOT_JSON, "[1,2,3]")
    assertReason(Reason.NOT_JSON, "")
    assertReason(Reason.OTHER_APP, """{"app":"SomeOtherApp","settings":{}}""")
    assertReason(Reason.NOT_A_BACKUP, """{"app":"CalNotifAI"}""")
    assertReason(Reason.NOT_A_BACKUP, """{"hello":"world"}""")
  }

  private fun assertReason(expected: Reason, text: String) {
    try {
      BackupMigration.decode(text)
      fail("expected $expected for: $text")
    } catch (e: BackupMigration.UnreadableBackupException) {
      assertEquals(text, expected, e.reason)
    }
  }

  private fun <T : Any> assertNotNullAndGet(value: T?): T { assertNotNull(value); return value!! }
}
