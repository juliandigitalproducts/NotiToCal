// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.ui

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.juliandigitalproducts.notitocal.R
import de.juliandigitalproducts.notitocal.analysis.ModelManager
import de.juliandigitalproducts.notitocal.data.BackupArchive
import de.juliandigitalproducts.notitocal.data.BackupCrypto
import de.juliandigitalproducts.notitocal.data.BackupExport
import de.juliandigitalproducts.notitocal.data.BackupMigration
import de.juliandigitalproducts.notitocal.data.HistoryBackup
import de.juliandigitalproducts.notitocal.data.SettingsBackup
import de.juliandigitalproducts.notitocal.data.screenshotFile
import de.juliandigitalproducts.notitocal.widget.WidgetConfigStore
import de.juliandigitalproducts.notitocal.model.runSafely
import de.juliandigitalproducts.notitocal.places.PlaceStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Restores a [SettingsBackup]: settings, secrets, duplicate, location and message history, screenshots, widgets, models. */
object BackupRestore {
  /** Key of the location history inside its encrypted map. */
  const val PLACES = BackupExport.PLACES_KEY

  /** The parts of a backup that only the password opens. */
  data class Opened(
    val secrets: Map<String, String>,
    val places: String? = null,
    val history: String? = null,
    /** Key of the screenshots in a ZIP backup. */
    val mediaKey: javax.crypto.SecretKey? = null,
  )

  /** A read backup; [archive] reopens the ZIP file for its screenshots and models (null for a plain JSON backup). */
  class Loaded(val backup: SettingsBackup, val archive: (() -> java.io.InputStream?)? = null)

  /** What [apply] restored; [partial] when the user left out parts the backup holds. */
  data class Restored(val history: Boolean, val screenshots: Int = 0, val models: Int = 0, val partial: Boolean = false)

  /** The parts of a backup the user can choose to restore. */
  enum class Part { SETTINGS, SECRETS, PLACES, HISTORY, SCREENSHOTS, DUPLICATES, WIDGETS, MODELS }

  /** The parts [backup] actually holds; screenshots and models only in a ZIP backup ([hasArchive]). */
  fun available(backup: SettingsBackup, hasArchive: Boolean): Set<Part> = buildSet {
    add(Part.SETTINGS)
    if (backup.secretsEncrypted != null || backup.secrets.isNotEmpty()) add(Part.SECRETS)
    if (backup.placesEncrypted != null) add(Part.PLACES)
    if (backup.historyEncrypted != null) add(Part.HISTORY)
    if (hasArchive && backup.mediaKey != null && backup.historyEncrypted != null) add(Part.SCREENSHOTS)
    if (backup.mergeHistory.isNotEmpty() || backup.ignoredDuplicates.isNotEmpty()) add(Part.DUPLICATES)
    if (backup.widgets.isNotEmpty()) add(Part.WIDGETS)
    if (hasArchive && backup.models.isNotEmpty()) add(Part.MODELS)
  }

  /** The chosen [parts] cleaned up: only what the backup holds, screenshots only together with the message history. */
  fun normalize(parts: Set<Part>, available: Set<Part>): Set<Part> {
    val chosen = parts intersect available
    return if (Part.HISTORY in chosen) chosen else chosen - Part.SCREENSHOTS
  }

  /** The parts that only the backup password opens. */
  val ENCRYPTED = setOf(Part.SECRETS, Part.PLACES, Part.HISTORY, Part.SCREENSHOTS)

  /** The encrypted location history for a backup, or null when there is none. */
  fun encryptPlaces(context: Context, password: String): de.juliandigitalproducts.notitocal.data.EncryptedSecrets? {
    val records = runSafely { PlaceStore.get(context).exportAll() }.getOrDefault(emptyList())
    return if (records.isEmpty()) null else BackupCrypto.encrypt(mapOf(PLACES to PlaceStore.encode(records)), password)
  }

  /** Whether the backup holds anything that needs the password. */
  fun needsPassword(backup: SettingsBackup) =
    backup.secretsEncrypted != null || backup.placesEncrypted != null || backup.historyEncrypted != null || backup.mediaKey != null

  /** Whether restoring [parts] of [backup] needs the password (plain secrets of very old backups do not). */
  fun needsPassword(backup: SettingsBackup, parts: Set<Part>) =
    (Part.SECRETS in parts && backup.secretsEncrypted != null) ||
      (Part.PLACES in parts && backup.placesEncrypted != null) ||
      (Part.HISTORY in parts && backup.historyEncrypted != null)

  /**
   * Decrypts the chosen [parts] of secrets, location and message history and screenshots; null when the password is
   * wrong (or the file damaged). Parts not chosen stay closed.
   */
  fun decrypt(backup: SettingsBackup, password: String, parts: Set<Part> = Part.entries.toSet()): Opened? = runSafely {
    Opened(
      secrets = backup.secretsEncrypted?.takeIf { Part.SECRETS in parts }?.let { BackupCrypto.decrypt(it, password) }.orEmpty(),
      places = backup.placesEncrypted?.takeIf { Part.PLACES in parts }?.let { BackupCrypto.decrypt(it, password)[PLACES] },
      history = backup.historyEncrypted?.takeIf { Part.HISTORY in parts }?.let { BackupCrypto.decrypt(it, password)[HistoryBackup.KEY] },
      mediaKey = backup.mediaKey?.takeIf { Part.SCREENSHOTS in parts && Part.HISTORY in parts }?.let { BackupCrypto.mediaKey(it, password) },
    )
  }.getOrNull()

  /**
   * Restores the chosen [parts] as far as the backup and the password give them; parts not chosen stay on this device
   * as they are. The history comes first, so the screenshots of a ZIP backup find their (new) entries; the settings
   * come last, pointing at a restored on-device model.
   */
  fun apply(
    context: Context,
    backup: SettingsBackup,
    opened: Opened = Opened(backup.secrets),
    archive: (() -> java.io.InputStream?)? = null,
    parts: Set<Part> = Part.entries.toSet(),
  ): Restored {
    val offered = available(backup, archive != null)
    val chosen = normalize(parts, offered)
    if (Part.PLACES in chosen) opened.places?.let { json -> runSafely { PlaceStore.get(context).importAll(PlaceStore.decode(json)) } }
    val history = if (Part.HISTORY in chosen) {
      opened.history?.let { packed -> runSafely { Ui.app.log.importHistory(HistoryBackup.decode(packed)) }.getOrNull() }
    } else null
    val withScreenshots = Part.SCREENSHOTS in chosen && history != null && opened.mediaKey != null
    val files = archive?.takeIf { withScreenshots || Part.MODELS in chosen }?.let { open ->
      runSafely {
        open()?.use { input ->
          BackupArchive.restoreFiles(
            input = input,
            screenshotTarget = { name -> if (withScreenshots) history?.screenshotIds?.get(name)?.let { screenshotFile(context, it) } else null },
            mediaKey = opened.mediaKey.takeIf { withScreenshots },
            modelDir = if (Part.MODELS in chosen) ModelManager.dir(context) else null,
          )
        }
      }.getOrNull()
    }
    if (Part.SETTINGS in chosen) {
      // A model chosen on the old device: point at the same file here once it is in the model folder (restored or not).
      val modelName = backup.settings.onDeviceModelFile.substringAfterLast('/')
      val localModel = modelName.takeIf { it.isNotBlank() }?.let { java.io.File(ModelManager.dir(context), ModelManager.safeFileName(it)) }
      val modelPath = localModel?.takeIf { it.isFile }?.absolutePath ?: backup.settings.onDeviceModelFile
      // The onboarding state stays as it is: importing in the setup wizard must not end the wizard by itself.
      Ui.update {
        backup.settings.copy(onboardingDone = it.onboardingDone, onboardingStep = it.onboardingStep, onDeviceModelFile = modelPath)
      }
    }
    if (Part.SECRETS in chosen) {
      val combinedSecrets = backup.secrets + opened.secrets
      if (combinedSecrets.isNotEmpty()) Ui.app.secrets.restoreAll(BackupCrypto.sanitize(combinedSecrets))
    }
    if (Part.DUPLICATES in chosen) {
      de.juliandigitalproducts.notitocal.output.CalendarDuplicates.restoreHistoryAndIgnored(
        context = context,
        records = backup.mergeHistory,
        ignored = backup.ignoredDuplicates,
      )
    }
    if (Part.WIDGETS in chosen) runSafely { WidgetConfigStore.restore(context, backup.widgets) }
    return Restored(
      history = history != null,
      screenshots = files?.screenshots ?: 0,
      models = files?.models?.size ?: 0,
      partial = chosen != offered,
    )
  }

  /**
   * The success message: after a partial import it says only the chosen parts were taken over; otherwise it says when
   * no message history came along, so empty statistics are not a surprise.
   */
  fun successMessage(restored: Restored): Int = when {
    restored.partial -> R.string.backup_import_success_selected
    restored.history -> R.string.backup_import_success
    else -> R.string.backup_import_success_no_history
  }

  /**
   * Reads a plain JSON backup (at most [MAX_FILE_BYTES]: a huge or endless file must not fill the memory) or the
   * manifest of a ZIP backup. Older backups, including those of the predecessor CalNotifAI, are brought up to the
   * current format by [BackupMigration].
   */
  fun read(context: Context, uri: android.net.Uri): Result<Loaded> = runSafely {
    val open = { context.contentResolver.openInputStream(uri) }
    val head = open()?.use { input -> ByteArray(4).also { var n = 0; while (n < 4) { val r = input.read(it, n, 4 - n); if (r < 0) break; n += r } } }
      ?: error("empty")
    if (BackupArchive.isArchive(head)) {
      val text = open()?.use { BackupArchive.readManifest(it, MAX_FILE_BYTES) } ?: error("empty")
      Loaded(BackupMigration.decode(text), archive = open)
    } else {
      val text = open()?.use { de.juliandigitalproducts.notitocal.net.Http.readLimited(it, MAX_FILE_BYTES) } ?: error("empty")
      Loaded(BackupMigration.decode(text))
    }
  }

  /** Upper bound of the backup JSON; the compressed, encrypted message history makes it larger than settings alone. */
  const val MAX_FILE_BYTES = 32 * 1024 * 1024

  /** The message for a failed [read]: a clear one for files that are no backup, the general one otherwise. */
  fun readError(error: Throwable): Int =
    if (error is BackupMigration.UnreadableBackupException) R.string.backup_import_unreadable else R.string.backup_import_error
}

/** A dialog that cannot be closed while a backup is written or restored (models can take minutes). */
@Composable
fun BackupBusyDialog(message: Int) {
  AlertDialog(
    onDismissRequest = {},
    confirmButton = {},
    title = { Text(stringResource(R.string.backup_and_restore)) },
    text = {
      Column {
        Text(stringResource(message))
        LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 16.dp))
      }
    },
  )
}

/**
 * Picks a backup file and imports it, asking for the password of encrypted parts. Returns the action that opens the
 * file picker; [onResult] gets whether the import worked (after the user closed the result message).
 */
@Composable
fun rememberBackupImport(onResult: (Boolean) -> Unit = {}): () -> Unit {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val latestOnResult by rememberUpdatedState(onResult)
  var pending by remember { mutableStateOf<BackupRestore.Loaded?>(null) }
  // A read backup whose parts the user is choosing, and the chosen parts.
  var choosing by remember { mutableStateOf<BackupRestore.Loaded?>(null) }
  var parts by remember { mutableStateOf(emptySet<BackupRestore.Part>()) }
  var password by remember { mutableStateOf("") }
  var busy by remember { mutableStateOf(false) }
  // Whether it worked, and the message to show.
  var result by remember { mutableStateOf<Pair<Boolean, Int>?>(null) }

  fun restore(loaded: BackupRestore.Loaded, opened: BackupRestore.Opened, chosen: Set<BackupRestore.Part>) {
    busy = true
    try {
      result = true to BackupRestore.successMessage(BackupRestore.apply(context, loaded.backup, opened, loaded.archive, chosen))
    } finally {
      busy = false
    }
  }

  // After the choice: ask for the password only when a chosen part needs it.
  fun proceed(loaded: BackupRestore.Loaded, chosen: Set<BackupRestore.Part>) {
    parts = chosen
    if (BackupRestore.needsPassword(loaded.backup, chosen)) {
      password = ""
      pending = loaded
    } else {
      scope.launch(Dispatchers.IO) { restore(loaded, BackupRestore.Opened(loaded.backup.secrets), chosen) }
    }
  }

  val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null) scope.launch(Dispatchers.IO) {
      val read = BackupRestore.read(context, uri)
      val loaded = read.getOrNull()
      if (loaded == null) {
        result = false to BackupRestore.readError(read.exceptionOrNull() ?: IllegalStateException())
      } else {
        val offered = BackupRestore.available(loaded.backup, loaded.archive != null)
        // Only settings in the file (old backups): nothing to choose.
        if (offered.size > 1) { parts = offered; choosing = loaded } else proceed(loaded, offered)
      }
    }
  }

  if (busy) BackupBusyDialog(R.string.backup_import_running)

  choosing?.let { loaded ->
    val offered = BackupRestore.available(loaded.backup, loaded.archive != null)
    val chosen = BackupRestore.normalize(parts, offered)
    fun toggle(part: BackupRestore.Part, on: Boolean) { parts = if (on) parts + part else parts - part }
    val needsPassword = stringResource(R.string.backup_part_needs_password)
    AlertDialog(
      onDismissRequest = { choosing = null },
      title = { Text(stringResource(R.string.backup_import_choose_title)) },
      text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
          Text(stringResource(R.string.backup_import_choose_body))
          for (part in BackupRestore.Part.entries) {
            if (part !in offered) continue
            val title = when (part) {
              BackupRestore.Part.SETTINGS -> stringResource(R.string.backup_part_settings)
              BackupRestore.Part.SECRETS -> stringResource(R.string.backup_part_secrets)
              BackupRestore.Part.PLACES -> stringResource(R.string.backup_part_places)
              BackupRestore.Part.HISTORY -> stringResource(R.string.backup_part_history)
              BackupRestore.Part.SCREENSHOTS -> stringResource(R.string.backup_part_screenshots)
              BackupRestore.Part.DUPLICATES -> stringResource(R.string.backup_part_duplicates)
              BackupRestore.Part.WIDGETS -> stringResource(R.string.backup_part_widgets)
              BackupRestore.Part.MODELS -> stringResource(R.string.backup_part_models, loaded.backup.models.joinToString(", "))
            }
            val subtitle = when (part) {
              BackupRestore.Part.SCREENSHOTS -> stringResource(R.string.backup_part_screenshots_body)
              BackupRestore.Part.SECRETS -> needsPassword.takeIf { loaded.backup.secretsEncrypted != null }
              in BackupRestore.ENCRYPTED -> needsPassword
              else -> null
            }
            SettingSwitch(
              title,
              part in chosen,
              subtitle,
              enabled = part != BackupRestore.Part.SCREENSHOTS || BackupRestore.Part.HISTORY in chosen,
            ) { toggle(part, it) }
          }
        }
      },
      confirmButton = {
        TextButton(enabled = chosen.isNotEmpty(), onClick = {
          choosing = null
          proceed(loaded, chosen)
        }) { Text(stringResource(R.string.backup_import_choose_confirm)) }
      },
      dismissButton = { TextButton(onClick = { choosing = null }) { Text(stringResource(R.string.cancel)) } },
    )
  }

  pending?.let { loaded ->
    AlertDialog(
      onDismissRequest = { pending = null },
      title = { Text(stringResource(R.string.backup_password)) },
      text = {
        Column {
          Text(stringResource(R.string.backup_password_import))
          SettingText(stringResource(R.string.backup_password), password, secret = true) { password = it }
        }
      },
      confirmButton = {
        TextButton(onClick = {
          val entered = password
          pending = null
          // PBKDF2 with 210 000 rounds takes a moment: not on the main thread.
          val chosen = parts
          scope.launch(Dispatchers.IO) {
            busy = true
            val opened = BackupRestore.decrypt(loaded.backup, entered, chosen)
            if (opened == null) { busy = false; result = false to R.string.backup_password_wrong } else restore(loaded, opened, chosen)
          }
        }) { Text(stringResource(R.string.import_settings)) }
      },
      dismissButton = {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          TextButton(onClick = { pending = null }) { Text(stringResource(R.string.cancel)) }
          TextButton(onClick = {
            // Without the password: no secrets, location and message history or screenshots; models and widgets come along.
            pending = null
            val chosen = parts - BackupRestore.ENCRYPTED
            scope.launch(Dispatchers.IO) { restore(loaded, BackupRestore.Opened(emptyMap()), chosen) }
          }) { Text(stringResource(R.string.backup_import_without_secrets)) }
        }
      },
    )
  }

  result?.let { (ok, message) ->
    AlertDialog(
      onDismissRequest = { result = null; latestOnResult(ok) },
      confirmButton = { TextButton(onClick = { result = null; latestOnResult(ok) }) { Text(stringResource(R.string.ok)) } },
      title = { Text(stringResource(R.string.backup_and_restore)) },
      text = { Text(stringResource(message)) },
    )
  }

  return { launcher.launch(arrayOf("application/json", "application/zip", "text/*", "*/*")) }
}
