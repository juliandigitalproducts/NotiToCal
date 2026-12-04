// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal

import androidx.test.core.app.ApplicationProvider
import de.juliandigitalproducts.notitocal.analysis.ModelManager
import de.juliandigitalproducts.notitocal.data.AppSettings
import de.juliandigitalproducts.notitocal.data.BackupArchive
import de.juliandigitalproducts.notitocal.data.BackupCrypto
import de.juliandigitalproducts.notitocal.data.BackupExport
import de.juliandigitalproducts.notitocal.data.BackupMigration
import de.juliandigitalproducts.notitocal.data.BackupOptions
import de.juliandigitalproducts.notitocal.data.HistoryBackup
import de.juliandigitalproducts.notitocal.data.LogRepository
import de.juliandigitalproducts.notitocal.data.SCREENSHOT_DIR
import de.juliandigitalproducts.notitocal.data.SettingsBackup
import de.juliandigitalproducts.notitocal.data.screenshotFile
import de.juliandigitalproducts.notitocal.model.Detection
import de.juliandigitalproducts.notitocal.model.Kind
import de.juliandigitalproducts.notitocal.model.SourceType
import de.juliandigitalproducts.notitocal.model.Status
import de.juliandigitalproducts.notitocal.ui.BackupRestore
import de.juliandigitalproducts.notitocal.ui.BackupRestore.Part
import de.juliandigitalproducts.notitocal.widget.WidgetBackup
import de.juliandigitalproducts.notitocal.widget.WidgetConfig
import de.juliandigitalproducts.notitocal.widget.WidgetConfigStore
import de.juliandigitalproducts.notitocal.widget.WidgetKind
import de.juliandigitalproducts.notitocal.widget.WidgetTheme
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** ZIP backups with screenshots and on-device models, the export choices and the restored widget settings. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class BackupArchiveTest {
  private val password = "test-passwort-123"
  private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()
  private lateinit var repo: LogRepository

  @Before fun setUp() {
    wipe()
    repo = LogRepository(context)
  }

  @After fun tearDown() {
    repo.close()
    wipe()
  }

  private fun wipe() {
    context.deleteDatabase("notitocal.db")
    File(context.filesDir, SCREENSHOT_DIR).deleteRecursively()
    ModelManager.dir(context).deleteRecursively()
  }

  private fun freshDevice() {
    repo.close()
    wipe()
    repo = LogRepository(context)
  }

  private fun addWithScreenshot(text: String, bytes: ByteArray): Long {
    val id = repo.insert(SourceType.SCREENSHOT, "", "Screenshot", "", text, Detection(Kind.EVENT, title = text), Status.ADDED, "h-$text")
    screenshotFile(context, id).apply { parentFile?.mkdirs(); writeBytes(bytes) }
    return id
  }

  private fun model(name: String, size: Int = 1_500_000): File =
    File(ModelManager.dir(context), name).apply { writeBytes(ByteArray(size) { (it % 251).toByte() }) }

  // Places stay out: PlaceStore is a process-wide singleton that PlacesTest checks with its own database.
  private fun export(options: BackupOptions, pw: String = password): ByteArray = ByteArrayOutputStream().also {
    BackupExport.write(context, it, options.copy(places = false), pw, AppSettings(keepLogDays = 21), mapOf("anthropic_key" to "sk-test"), repo)
  }.toByteArray()

  private fun manifest(bytes: ByteArray): SettingsBackup =
    if (BackupArchive.isArchive(bytes)) BackupMigration.decode(BackupArchive.readManifest(bytes.inputStream(), 32_000_000))
    else BackupMigration.decode(bytes.toString(Charsets.UTF_8))

  @Test fun screenshotsAndModelsTravelInAZipAndComeBack() {
    val shot = ByteArray(5000) { (it * 7).toByte() }
    addWithScreenshot("Kinokarte", shot)
    repo.insert(SourceType.NOTIFICATION, "pkg", "App", "Anna", "ohne Bild", Detection(Kind.TASK, title = "x"), Status.PENDING, "h-2")
    val modelBytes = model("gemma-test.task").readBytes()

    val file = export(BackupOptions(screenshots = true, models = true))
    assertTrue(BackupArchive.isArchive(file))
    val backup = manifest(file)
    assertNotNull(backup.mediaKey)
    // The image is stored encrypted (IV + cipher text + tag), not as it is.
    val stored = java.util.zip.ZipInputStream(file.inputStream()).use { z ->
      generateSequence { z.nextEntry }.first { it.name.startsWith(BackupArchive.SCREENSHOT_PREFIX) }
      z.readBytes()
    }
    assertEquals(shot.size + 12 + 16, stored.size)
    assertFalse(stored.copyOfRange(12, 12 + shot.size).contentEquals(shot))

    freshDevice()
    val history = HistoryBackup.decode(BackupCrypto.decrypt(backup.historyEncrypted!!, password)[HistoryBackup.KEY]!!)
    val imported = repo.importHistory(history)
    assertEquals(2, imported.added)
    val restored = BackupArchive.restoreFiles(
      file.inputStream(),
      screenshotTarget = { name -> imported.screenshotIds[name]?.let { screenshotFile(context, it) } },
      mediaKey = BackupCrypto.mediaKey(backup.mediaKey!!, password),
      modelDir = ModelManager.dir(context),
    )
    assertEquals(1, restored.screenshots)
    val newId = repo.allEntries().single { it.text == "Kinokarte" }.id
    assertArrayEquals(shot, screenshotFile(context, newId).readBytes())
    assertEquals(listOf("gemma-test.task"), restored.models.map { it.name })
    assertArrayEquals(modelBytes, File(ModelManager.dir(context), "gemma-test.task").readBytes())
  }

  @Test fun aWrongPasswordRestoresNoScreenshot() {
    addWithScreenshot("Bild", ByteArray(100) { 1 })
    val file = export(BackupOptions(screenshots = true))
    val backup = manifest(file)
    freshDevice()
    val restored = BackupArchive.restoreFiles(
      file.inputStream(),
      screenshotTarget = { File(context.cacheDir, "x.jpg") },
      mediaKey = BackupCrypto.mediaKey(backup.mediaKey!!, "falsches-passwort"),
      modelDir = null,
    )
    assertEquals(0, restored.screenshots)
  }

  @Test fun withoutFilesTheBackupStaysAPlainJsonFile() {
    addWithScreenshot("Bild", ByteArray(100) { 1 })
    model("phi-test.bin")
    val file = export(BackupOptions())
    assertFalse(BackupArchive.isArchive(file))
    assertEquals('{'.code.toByte(), file.first())
    val backup = manifest(file)
    assertNotNull(backup.historyEncrypted)
    assertNull(backup.mediaKey)
    assertNull(HistoryBackup.decode(BackupCrypto.decrypt(backup.historyEncrypted!!, password)[HistoryBackup.KEY]!!).single().screenshot)
  }

  @Test fun everyPartCanBeLeftOut() {
    addWithScreenshot("Bild", ByteArray(100) { 1 })
    val backup = manifest(export(BackupOptions(secrets = false, places = false, history = false, duplicates = false, screenshots = true, widgets = false)))
    assertNull(backup.secretsEncrypted)
    assertNull(backup.placesEncrypted)
    assertNull(backup.historyEncrypted)
    // Screenshots belong to history entries: without the history they stay out too.
    assertNull(backup.mediaKey)
    assertTrue(backup.mergeHistory.isEmpty() && backup.ignoredDuplicates.isEmpty() && backup.widgets.isEmpty())
    assertEquals(21, backup.settings.keepLogDays)
  }

  @Test fun withoutAPasswordNothingPersonalIsWritten() {
    addWithScreenshot("Bild", ByteArray(100) { 1 })
    val file = export(BackupOptions(screenshots = true), pw = "")
    val backup = manifest(file)
    assertNull(backup.secretsEncrypted)
    assertNull(backup.historyEncrypted)
    assertTrue(backup.secrets.isEmpty())
    assertFalse(String(file, Charsets.UTF_8).contains("sk-test"))
  }

  @Test fun modelEntriesCannotLeaveTheModelFolder() {
    val zip = ByteArrayOutputStream().also { out ->
      ZipOutputStream(out).use { z ->
        z.putNextEntry(ZipEntry(BackupArchive.MANIFEST)); z.write("{}".toByteArray()); z.closeEntry()
        z.putNextEntry(ZipEntry("models/../../boese.task")); z.write(ByteArray(10)); z.closeEntry()
        z.putNextEntry(ZipEntry("models/kein-modell.sh")); z.write(ByteArray(10)); z.closeEntry()
      }
    }.toByteArray()
    val dir = ModelManager.dir(context)
    val restored = BackupArchive.restoreFiles(zip.inputStream(), { null }, null, dir)
    assertEquals(listOf(File(dir, "boese.task")), restored.models)
    assertFalse(File(dir, "kein-modell.sh").exists())
  }

  @Test fun restoredWidgetSettingsWaitForTheNextWidgetOfTheirKind() {
    val dark = WidgetConfig(opacity = 0.5f, theme = WidgetTheme.DARK)
    WidgetConfigStore.restore(
      context,
      listOf(WidgetBackup(WidgetKind.MEMOS.name, dark), WidgetBackup("UNBEKANNT", WidgetConfig()), WidgetBackup(WidgetKind.MEMOS.name, WidgetConfig(textScale = 1.5f))),
    )
    assertNull(WidgetConfigStore.restoredFor(context, WidgetKind.QUICK_CAMERA))
    assertEquals(dark, WidgetConfigStore.restoredFor(context, WidgetKind.MEMOS))
    WidgetConfigStore.consumeRestored(context, WidgetKind.MEMOS)
    assertEquals(1.5f, WidgetConfigStore.restoredFor(context, WidgetKind.MEMOS)!!.textScale)
    WidgetConfigStore.consumeRestored(context, WidgetKind.MEMOS)
    assertNull(WidgetConfigStore.restoredFor(context, WidgetKind.MEMOS))
  }

  @Test fun theImportOffersExactlyThePartsTheBackupHolds() {
    addWithScreenshot("Bild", ByteArray(100) { 1 })
    model("gemma-test.task")
    val full = manifest(export(BackupOptions(screenshots = true, models = true)))
    assertEquals(listOf("gemma-test.task"), full.models)
    assertEquals(
      setOf(Part.SETTINGS, Part.SECRETS, Part.HISTORY, Part.SCREENSHOTS, Part.MODELS),
      BackupRestore.available(full, hasArchive = true),
    )
    // Read as plain JSON (no archive behind it) there are no files to offer.
    assertEquals(setOf(Part.SETTINGS, Part.SECRETS, Part.HISTORY), BackupRestore.available(full, hasArchive = false))
    val bare = manifest(export(BackupOptions(secrets = false, history = false, duplicates = false, widgets = false)))
    assertEquals(setOf(Part.SETTINGS), BackupRestore.available(bare, hasArchive = false))
  }

  @Test fun screenshotsAreOnlyRestoredTogetherWithTheHistory() {
    val offered = Part.entries.toSet()
    assertFalse(Part.SCREENSHOTS in BackupRestore.normalize(offered - Part.HISTORY, offered))
    assertTrue(Part.SCREENSHOTS in BackupRestore.normalize(offered, offered))
    // Parts the backup does not hold are never chosen.
    assertEquals(setOf(Part.SETTINGS), BackupRestore.normalize(setOf(Part.SETTINGS, Part.MODELS), setOf(Part.SETTINGS)))
  }

  @Test fun thePasswordIsOnlyAskedForChosenEncryptedParts() {
    addWithScreenshot("Bild", ByteArray(100) { 1 })
    val backup = manifest(export(BackupOptions()))
    assertTrue(BackupRestore.needsPassword(backup, setOf(Part.SETTINGS, Part.HISTORY)))
    assertTrue(BackupRestore.needsPassword(backup, setOf(Part.SECRETS)))
    assertFalse(BackupRestore.needsPassword(backup, setOf(Part.SETTINGS, Part.DUPLICATES, Part.WIDGETS)))
    // Plain secrets of very old backups need no password.
    val old = SettingsBackup(settings = AppSettings(), secrets = mapOf("anthropic_key" to "sk-alt"))
    assertFalse(BackupRestore.needsPassword(old, setOf(Part.SECRETS)))
  }

  @Test fun partsNotChosenStayClosed() {
    addWithScreenshot("Bild", ByteArray(100) { 1 })
    val backup = manifest(export(BackupOptions(screenshots = true)))
    val onlyHistory = BackupRestore.decrypt(backup, password, setOf(Part.SETTINGS, Part.HISTORY))!!
    assertNotNull(onlyHistory.history)
    assertTrue(onlyHistory.secrets.isEmpty())
    assertNull(onlyHistory.mediaKey)
    val onlySecrets = BackupRestore.decrypt(backup, password, setOf(Part.SECRETS))!!
    assertEquals("sk-test", onlySecrets.secrets["anthropic_key"])
    assertNull(onlySecrets.history)
    // A wrong password is still noticed when only one part is chosen.
    assertNull(BackupRestore.decrypt(backup, "falsches-passwort", setOf(Part.HISTORY)))
  }

  @Test fun modelsCanBeLeftOutOfTheRestore() {
    model("gemma-test.task")
    val file = export(BackupOptions(models = true))
    freshDevice()
    val restored = BackupArchive.restoreFiles(file.inputStream(), { null }, null, modelDir = null)
    assertTrue(restored.models.isEmpty())
    assertFalse(File(ModelManager.dir(context), "gemma-test.task").exists())
  }
}
