// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/**
 * One row of the message history ([LogRepository]) in a backup. Statistics and the overview are computed from these
 * rows, so without them a restored app starts with empty statistics.
 *
 * Source, status and detection stay plain strings: a row written by a newer app version with an unknown value is
 * still imported and read with the same fallbacks as a stored row.
 */
@Serializable
data class HistoryRecord(
  val created: Long,
  val source: String,
  val pkg: String = "",
  val app: String = "",
  val sender: String = "",
  val text: String = "",
  /** The detection as stored (JSON of [de.juliandigitalproducts.notitocal.model.Detection]). */
  val detection: String = "{}",
  val status: String,
  val result: String = "",
  val hash: String = "",
  val isGroup: Boolean = false,
  /** Name of this row's screenshot inside a ZIP backup ([BackupArchive]), null when it has none or it was not saved. */
  val screenshot: String? = null,
)

/**
 * Packs the message history for a backup: JSON, gzip-compressed, Base64. The history holds message texts and senders,
 * so – like the location history – it only ever leaves the app encrypted with the backup password.
 */
object HistoryBackup {
  /** Key of the history inside its encrypted map. */
  const val KEY = "history"

  /** Upper bound of the unpacked history: a manipulated file must not fill the memory (zip bomb). */
  const val MAX_UNPACKED_BYTES = 64 * 1024 * 1024

  private val RECORDS = ListSerializer(HistoryRecord.serializer())

  fun encode(records: List<HistoryRecord>): String {
    val json = AppJson.encodeToString(RECORDS, records).toByteArray(Charsets.UTF_8)
    val packed = java.io.ByteArrayOutputStream()
    java.util.zip.GZIPOutputStream(packed).use { it.write(json) }
    return java.util.Base64.getEncoder().encodeToString(packed.toByteArray())
  }

  /** Throws for damaged data or when the unpacked history exceeds [MAX_UNPACKED_BYTES]. */
  fun decode(packed: String): List<HistoryRecord> {
    val bytes = java.util.Base64.getDecoder().decode(packed)
    val json = java.util.zip.GZIPInputStream(bytes.inputStream()).use { input ->
      val out = java.io.ByteArrayOutputStream()
      val buf = ByteArray(16 * 1024)
      while (true) {
        val n = input.read(buf)
        if (n < 0) break
        require(out.size() + n <= MAX_UNPACKED_BYTES) { "history too large" }
        out.write(buf, 0, n)
      }
      out.toString(Charsets.UTF_8.name())
    }
    return AppJson.decodeFromString(RECORDS, json)
  }

  fun encrypt(records: List<HistoryRecord>, password: String): EncryptedSecrets? =
    if (records.isEmpty()) null else BackupCrypto.encrypt(mapOf(KEY to encode(records)), password)
}
