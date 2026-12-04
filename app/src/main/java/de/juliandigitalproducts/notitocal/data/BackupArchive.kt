// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.data

import android.content.Context
import de.juliandigitalproducts.notitocal.analysis.ModelManager
import de.juliandigitalproducts.notitocal.model.runSafely
import de.juliandigitalproducts.notitocal.output.CalendarDuplicates
import de.juliandigitalproducts.notitocal.places.PlaceStore
import de.juliandigitalproducts.notitocal.widget.WidgetConfigStore
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.SecretKey

/** What a backup should contain; the settings themselves (sources, targets, rules) are always part of it. */
data class BackupOptions(
  val secrets: Boolean = true,
  val places: Boolean = true,
  val history: Boolean = true,
  val duplicates: Boolean = true,
  /** Stored screenshots of history entries; only together with [history], only encrypted. */
  val screenshots: Boolean = false,
  val widgets: Boolean = true,
  /** Downloaded or imported on-device language models (large, not secret). */
  val models: Boolean = false,
)

/**
 * Backup files that carry files besides the settings: a ZIP whose first entry [MANIFEST] is the usual backup JSON,
 * followed by the screenshots (each encrypted with the backup password, see [BackupCrypto.encryptBytes]) and the
 * on-device models (unencrypted, not compressed: they are public model files and do not shrink).
 * A backup without such files stays a plain JSON file, readable by every earlier version.
 */
object BackupArchive {
  const val MANIFEST = "notitocal-backup.json"
  const val SCREENSHOT_PREFIX = "screenshots/"
  const val MODEL_PREFIX = "models/"
  /** Upper bound of one screenshot in a backup; larger entries are skipped. */
  const val MAX_SCREENSHOT_BYTES = 25 * 1024 * 1024

  /** Whether the file starts like a ZIP archive ("PK\u0003\u0004"). */
  fun isArchive(head: ByteArray): Boolean =
    head.size >= 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() && head[2] == 3.toByte() && head[3] == 4.toByte()

  /**
   * Writes [backup]: plain JSON without files, otherwise a ZIP with the manifest, the [screenshots] (entry name → file,
   * encrypted with [mediaKey]) and the [models].
   */
  fun write(out: OutputStream, backup: SettingsBackup, screenshots: Map<String, File> = emptyMap(), mediaKey: SecretKey? = null, models: List<File> = emptyList()) {
    val json = AppJson.encodeToString(SettingsBackup.serializer(), backup).toByteArray(Charsets.UTF_8)
    if (screenshots.isEmpty() && models.isEmpty()) {
      out.write(json)
      return
    }
    ZipOutputStream(out).use { zip ->
      zip.putNextEntry(ZipEntry(MANIFEST)); zip.write(json); zip.closeEntry()
      if (mediaKey != null) for ((name, file) in screenshots) {
        val bytes = runSafely { file.readBytes() }.getOrNull() ?: continue
        zip.putNextEntry(ZipEntry(name)); zip.write(BackupCrypto.encryptBytes(mediaKey, bytes)); zip.closeEntry()
      }
      zip.setLevel(Deflater.NO_COMPRESSION)
      for (model in models) {
        zip.putNextEntry(ZipEntry(MODEL_PREFIX + ModelManager.safeFileName(model.name)))
        model.inputStream().use { it.copyTo(zip, 1 shl 20) }
        zip.closeEntry()
      }
    }
  }

  /** The backup JSON inside a ZIP backup; throws when there is none or it is larger than [limit] bytes. */
  fun readManifest(input: InputStream, limit: Int): String {
    ZipInputStream(input).use { zip ->
      while (true) {
        val entry = zip.nextEntry ?: break
        if (entry.name == MANIFEST) return de.juliandigitalproducts.notitocal.net.Http.readLimited(zip, limit)
      }
    }
    throw BackupMigration.UnreadableBackupException(BackupMigration.Reason.NOT_A_BACKUP, "no $MANIFEST in the archive")
  }

  data class RestoredFiles(val screenshots: Int = 0, val models: List<File> = emptyList())

  /**
   * Restores the files of a ZIP backup. [screenshotTarget] gives the file for a screenshot entry (null skips it: its
   * history row was not imported); without [mediaKey] (no password) screenshots are skipped. Models go to [modelDir]
   * (null skips them); a model that is already there is kept as it is.
   */
  fun restoreFiles(input: InputStream, screenshotTarget: (String) -> File?, mediaKey: SecretKey?, modelDir: File?): RestoredFiles {
    var screenshots = 0
    val models = mutableListOf<File>()
    ZipInputStream(input).use { zip ->
      while (true) {
        val entry = zip.nextEntry ?: break
        val name = entry.name
        when {
          entry.isDirectory -> Unit
          name.startsWith(SCREENSHOT_PREFIX) -> {
            val target = screenshotTarget(name) ?: continue
            val key = mediaKey ?: continue
            val data = runSafely { readLimitedBytes(zip, MAX_SCREENSHOT_BYTES) }.getOrNull() ?: continue
            val plain = runSafely { BackupCrypto.decryptBytes(key, data) }.getOrNull() ?: continue
            if (runSafely { target.parentFile?.mkdirs(); target.writeBytes(plain) }.isSuccess) screenshots++
          }
          name.startsWith(MODEL_PREFIX) && modelDir != null -> {
            val fileName = ModelManager.safeFileName(name.removePrefix(MODEL_PREFIX))
            if (!fileName.endsWith(".task") && !fileName.endsWith(".bin")) continue
            val target = File(modelDir, fileName)
            if (target.exists()) { models += target; continue }
            val part = File(modelDir, "$fileName.part")
            val copied = runSafely {
              modelDir.mkdirs()
              part.outputStream().use { zip.copyTo(it, 1 shl 20) }
              check(part.renameTo(target)) { "rename failed" }
            }.isSuccess
            if (copied) models += target else part.delete()
          }
        }
      }
    }
    return RestoredFiles(screenshots, models)
  }

  private fun readLimitedBytes(input: InputStream, limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(64 * 1024)
    while (true) {
      val n = input.read(buf)
      if (n < 0) break
      require(out.size() + n <= limit) { "entry too large" }
      out.write(buf, 0, n)
    }
    return out.toByteArray()
  }
}

/** Builds a backup from the stored data and writes it ([BackupArchive.write]). */
object BackupExport {
  /** Sizes for the export screen. */
  data class Inventory(val screenshotCount: Int, val screenshotBytes: Long, val widgetCount: Int, val models: List<File>) {
    val modelBytes: Long get() = models.sumOf { it.length() }
  }

  fun inventory(context: Context): Inventory {
    val shots = File(context.filesDir, SCREENSHOT_DIR).listFiles().orEmpty().filter { screenshotId(it.name) != null }
    return Inventory(
      screenshotCount = shots.size,
      screenshotBytes = shots.sumOf { it.length() },
      widgetCount = runSafely { WidgetConfigStore.exportAll(context).size }.getOrDefault(0),
      models = runSafely { ModelManager.installed(context) }.getOrDefault(emptyList()),
    )
  }

  /** Whether [options] put anything into the file that needs the backup password. */
  fun needsPassword(options: BackupOptions, hasPlaces: Boolean, hasHistory: Boolean) =
    options.secrets || (options.places && hasPlaces) || (options.history && hasHistory)

  /**
   * Writes the backup to [out]. Everything personal (secrets, places, history, screenshots) is only included when
   * [password] is long enough, and then only encrypted.
   */
  fun write(
    context: Context,
    out: OutputStream,
    options: BackupOptions,
    password: String,
    settings: AppSettings,
    secrets: Map<String, String>,
    log: LogRepository,
  ) {
    val passwordOk = password.length >= BackupCrypto.MIN_PASSWORD
    val withScreenshots = options.screenshots && options.history && passwordOk
    val media = if (withScreenshots) BackupCrypto.newMediaKey(password) else null
    val screenshots = LinkedHashMap<String, File>()
    val history = if (options.history && passwordOk) {
      log.exportHistory { id ->
        val file = screenshotFile(context, id)
        if (withScreenshots && file.isFile) "${BackupArchive.SCREENSHOT_PREFIX}$id.bin".also { screenshots[it] = file } else null
      }
    } else emptyList()
    val models = if (options.models) runSafely { ModelManager.installed(context) }.getOrDefault(emptyList()) else emptyList()
    val places = if (options.places && passwordOk) runSafely { PlaceStore.get(context).exportAll() }.getOrDefault(emptyList()) else emptyList()
    val backup = SettingsBackup(
      settings = settings,
      secretsEncrypted = if (options.secrets && passwordOk) BackupCrypto.encrypt(BackupCrypto.sanitize(secrets), password) else null,
      // The location history shows where the user lives and goes: it only ever leaves the app encrypted.
      placesEncrypted = if (places.isEmpty()) null else BackupCrypto.encrypt(mapOf(PLACES_KEY to PlaceStore.encode(places)), password),
      // Message texts and senders, the source of statistics and overview: like the places only encrypted.
      historyEncrypted = HistoryBackup.encrypt(history, password),
      ignoredDuplicates = if (options.duplicates) CalendarDuplicates.loadIgnoredSignatures(context) else emptySet(),
      mergeHistory = if (options.duplicates) CalendarDuplicates.loadHistoryRecords(context) else emptyList(),
      mediaKey = media?.first?.takeIf { screenshots.isNotEmpty() },
      widgets = if (options.widgets) runSafely { WidgetConfigStore.exportAll(context) }.getOrDefault(emptyList()) else emptyList(),
      models = models.map { ModelManager.safeFileName(it.name) },
    )
    BackupArchive.write(out, backup, screenshots, media?.second, models)
  }

  /** Key of the location history inside its encrypted map. */
  const val PLACES_KEY = "places"
}
