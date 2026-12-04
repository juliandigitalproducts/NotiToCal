// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.data

import de.juliandigitalproducts.notitocal.output.DuplicateMatcher
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Reads backup files of every known version and brings them up to the current [SettingsBackup] format.
 *
 * Known formats (reconstructed from the CalNotifAI and NotiToCal history):
 * - version 1, CalNotifAI 1.4.2 – 1.4.x: `app` "CalNotifAI", settings (settingsVersion 4, still with `transcriber`
 *   and the WhatsApp voice folders) and plain-text `secrets`.
 * - version 2, CalNotifAI 1.5.0 – 1.5.3: adds `secretsEncrypted` (password-protected secrets).
 * - version 3, CalNotifAI 1.5.4 and later: adds `ignoredDuplicates` and `mergeHistory`; from 1.5.18 also
 *   `placesEncrypted`. NotiToCal up to 0.1.8 writes the same version 3 with `app` "NotiToCal".
 * - version 4, NotiToCal after 0.1.8: adds `historyEncrypted` (the message history behind statistics and overview),
 *   `widgets`, `mediaKey` and `models`. With screenshots or on-device models the backup is a ZIP file ([BackupArchive]) whose
 *   first entry is this JSON document; without them it stays a plain JSON file.
 *   No earlier version ever exported the message history, so restoring an older backup starts with empty statistics.
 *
 * Fields this version does not know are ignored; a single unreadable value (a damaged or hand-edited entry) only drops
 * that value instead of the whole import. [UnreadableBackupException] is thrown only when the file is no backup at all.
 */
object BackupMigration {
  const val CURRENT_VERSION = 4
  const val APP = "NotiToCal"

  /** App names a backup may carry: this app and its predecessor CalNotifAI (also as package name). */
  private val KNOWN_APPS = setOf("notitocal", "calnotifai")

  /** Settings version of version-1 backups when the file has none (CalNotifAI 1.4.2 wrote 4). */
  private const val V1_SETTINGS_VERSION = 4

  /** Settings version assumed for a document without one, like [SettingsRepository] does. */
  private const val DEFAULT_SETTINGS_VERSION = 3

  enum class Reason { NOT_JSON, NOT_A_BACKUP, OTHER_APP }

  class UnreadableBackupException(val reason: Reason, message: String) : IllegalArgumentException(message)

  /** Parses a backup file of any known version; throws [UnreadableBackupException] for files that are no backup. */
  fun decode(text: String): SettingsBackup {
    val root = runCatching { AppJson.parseToJsonElement(text.trimStart('\uFEFF')) }.getOrNull() as? JsonObject
      ?: throw UnreadableBackupException(Reason.NOT_JSON, "not a JSON object")
    val app = (root["app"] as? JsonPrimitive)?.contentOrNull
    if (app != null && !isKnownApp(app)) throw UnreadableBackupException(Reason.OTHER_APP, "backup of another app: $app")
    val backup = when {
      root["settings"] is JsonObject -> root
      // A bare settings document (the stored settings JSON) instead of a backup file.
      app == null && looksLikeSettings(root) -> JsonObject(mapOf("backupVersion" to JsonPrimitive(CURRENT_VERSION), "settings" to root))
      else -> throw UnreadableBackupException(Reason.NOT_A_BACKUP, "no settings in the file")
    }
    var version = (backup["backupVersion"] as? JsonPrimitive)?.intOrNull ?: 1
    var migrated = backup
    while (version < CURRENT_VERSION) {
      migrated = step(version, migrated)
      version++
    }
    return build(migrated)
  }

  fun isKnownApp(app: String): Boolean =
    app.substringAfterLast('.').lowercase().filter { it.isLetterOrDigit() } in KNOWN_APPS

  /** One version step. Steps that only added optional fields need nothing: [build] fills their defaults. */
  private fun step(fromVersion: Int, backup: JsonObject): JsonObject = when (fromVersion) {
    // Version 1 carried no settingsVersion only if hand-made; CalNotifAI 1.4.2 always wrote 4. Keep the old
    // "transcriber" value: SettingsMigration turns "OFF" into a switched-off Anti-Vocale.
    1 -> backup.withSettings { settings ->
      if (settings["settingsVersion"] is JsonPrimitive) settings
      else JsonObject(settings + ("settingsVersion" to JsonPrimitive(V1_SETTINGS_VERSION)))
    }
    // Version 2 added secretsEncrypted (optional), version 3 the duplicate history (optional), version 4 the
    // encrypted message history (optional).
    else -> backup
  }

  private fun JsonObject.withSettings(transform: (JsonObject) -> JsonObject): JsonObject =
    JsonObject(this + ("settings" to transform(this["settings"] as JsonObject)))

  private fun looksLikeSettings(obj: JsonObject): Boolean {
    val known = defaultSettings.keys
    return obj.keys.count { it in known } >= 3
  }

  private val defaultSettings: JsonObject by lazy {
    AppJson.encodeToJsonElement(AppSettings.serializer(), AppSettings()) as JsonObject
  }

  private fun build(obj: JsonObject): SettingsBackup {
    val settingsJson = obj["settings"] as JsonObject
    val settingsVersion = (settingsJson["settingsVersion"] as? JsonPrimitive)?.intOrNull ?: DEFAULT_SETTINGS_VERSION
    val legacyTranscriber = (settingsJson["transcriber"] as? JsonPrimitive)?.contentOrNull
    val settings = SettingsMigration.migrate(decodeSettings(settingsJson), settingsVersion, legacyTranscriber)
    return SettingsBackup(
      app = APP,
      backupVersion = CURRENT_VERSION,
      exportedAt = (obj["exportedAt"] as? JsonPrimitive)?.longOrNull ?: 0L,
      settings = settings,
      secrets = stringMap(obj["secrets"]),
      secretsEncrypted = decodeOrNull(obj["secretsEncrypted"]) { AppJson.decodeFromJsonElement(EncryptedSecrets.serializer(), it) },
      ignoredDuplicates = (obj["ignoredDuplicates"] as? JsonArray).orEmpty()
        .mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }.toSet(),
      mergeHistory = (obj["mergeHistory"] as? JsonArray).orEmpty().mapNotNull { element ->
        decodeOrNull(element) { AppJson.decodeFromJsonElement(DuplicateMatcher.MergeHistoryRecord.serializer(), it) }
      },
      placesEncrypted = decodeOrNull(obj["placesEncrypted"]) { AppJson.decodeFromJsonElement(EncryptedSecrets.serializer(), it) },
      historyEncrypted = decodeOrNull(obj["historyEncrypted"]) { AppJson.decodeFromJsonElement(EncryptedSecrets.serializer(), it) },
      mediaKey = decodeOrNull(obj["mediaKey"]) { AppJson.decodeFromJsonElement(MediaKeyInfo.serializer(), it) },
      widgets = (obj["widgets"] as? JsonArray).orEmpty().mapNotNull { element ->
        decodeOrNull(element) { AppJson.decodeFromJsonElement(de.juliandigitalproducts.notitocal.widget.WidgetBackup.serializer(), it) }
      },
      models = (obj["models"] as? JsonArray).orEmpty()
        .mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content },
    )
  }

  /**
   * Decodes the settings; when that fails, starts from the defaults and takes over every value that can be read,
   * so one damaged value (or an enum constant that no longer exists inside a list) costs only that value.
   */
  private fun decodeSettings(json: JsonObject): AppSettings {
    runCatching { return AppJson.decodeFromJsonElement(AppSettings.serializer(), json) }
    val accepted = defaultSettings.toMutableMap()
    for ((key, value) in json) {
      if (key !in accepted) continue
      val candidate = JsonObject(accepted + (key to value))
      if (runCatching { AppJson.decodeFromJsonElement(AppSettings.serializer(), candidate) }.isSuccess) accepted[key] = value
    }
    return AppJson.decodeFromJsonElement(AppSettings.serializer(), JsonObject(accepted))
  }

  private fun stringMap(element: JsonElement?): Map<String, String> =
    (element as? JsonObject).orEmpty().mapNotNull { (key, value) ->
      (value as? JsonPrimitive)?.takeIf { it.isString }?.let { key to it.content }
    }.toMap()

  private inline fun <T> decodeOrNull(element: JsonElement?, decode: (JsonElement) -> T): T? =
    if (element == null || element is JsonNull) null else runCatching { decode(element) }.getOrNull()
}
