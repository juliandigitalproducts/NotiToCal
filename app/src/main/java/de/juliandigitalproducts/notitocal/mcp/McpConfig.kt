// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.mcp

import android.content.Context
import androidx.core.content.edit
import de.juliandigitalproducts.notitocal.data.AppJson
import de.juliandigitalproducts.notitocal.model.runSafely
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * What an AI client may do with one access token (MCP interface, 0.1.11).
 *
 * - [ANONYMIZED]: reads the activity and may suggest entries; names, links, e-mail addresses and phone numbers leave the
 *   app as placeholders («Person 1») and are translated back inside the app when the client sends them again.
 * - [CONFIG]: reads and changes settings only (no messages, no history).
 * - [READ_ONLY]: reads the activity only; anonymized unless the user switches that off for the token.
 * - [FULL]: everything the interface offers (settings, activity, suggestions, adding and dismissing entries).
 */
@Serializable
enum class McpAccess { ANONYMIZED, CONFIG, READ_ONLY, FULL }

@Serializable
data class McpToken(
  val id: String,
  val name: String,
  val access: McpAccess,
  /** Only used for [McpAccess.READ_ONLY]: false = the user allowed plain text for this token. */
  val anonymize: Boolean = true,
  /** SHA-256 of the secret (hex); the secret itself is shown once and never stored. */
  val hash: String,
  val created: Long,
  val lastUsed: Long = 0,
) {
  val anonymized: Boolean get() = access == McpAccess.ANONYMIZED || (access == McpAccess.READ_ONLY && anonymize)
}

/**
 * Prepared for a later public route (relay or reverse proxy). Stored, but no transport uses it yet:
 * [PublicRouteTransport.AVAILABLE] is false and the switch in the app stays disabled.
 */
@Serializable
data class McpPublicRoute(val enabled: Boolean = false, val url: String = "")

@Serializable
data class McpConfig(
  /** Off by default: nothing listens until the user switches the interface on. */
  val enabled: Boolean = false,
  val port: Int = DEFAULT_PORT,
  val tokens: List<McpToken> = emptyList(),
  val publicRoute: McpPublicRoute = McpPublicRoute(),
  /** Wi-Fi names (SSIDs) the server may run in. Empty by default: it runs nowhere until the user approves a network. */
  val trustedNetworks: List<String> = emptyList(),
  /** Whether a wired network (Ethernet) counts as approved; off by default. */
  val trustEthernet: Boolean = false,
) {
  companion object { const val DEFAULT_PORT = 8765 }
}

/** A settings change an AI asked for that is not on the list of harmless keys; it waits for the user's approval. */
@Serializable
data class McpApproval(
  val id: String,
  val tokenId: String,
  val tokenName: String,
  val key: String,
  val value: JsonElement,
  val requested: Long,
)

@Serializable
private data class McpStored(val config: McpConfig = McpConfig(), val approvals: List<McpApproval> = emptyList())

/** MCP configuration and tokens, kept apart from the app settings (not part of backups, not changeable over MCP). */
class McpStore(context: Context) {
  private val prefs = context.getSharedPreferences("mcp", Context.MODE_PRIVATE)
  private val random = SecureRandom()
  private val _state = MutableStateFlow(load())
  private val _config = MutableStateFlow(_state.value.config)
  val state: StateFlow<McpConfig> = _config.asStateFlow()
  private val _approvals = MutableStateFlow(_state.value.approvals)
  val approvals: StateFlow<List<McpApproval>> = _approvals.asStateFlow()

  val current: McpConfig get() = _state.value.config

  private fun load(): McpStored =
    prefs.getString(KEY, null)?.let { raw -> runSafely { AppJson.decodeFromString(McpStored.serializer(), raw) }.getOrNull() } ?: McpStored()

  @Synchronized private fun save(transform: (McpStored) -> McpStored) {
    val next = transform(_state.value)
    prefs.edit { putString(KEY, AppJson.encodeToString(McpStored.serializer(), next)) }
    _state.value = next
    _config.value = next.config
    _approvals.value = next.approvals
  }

  fun setEnabled(on: Boolean) = save { it.copy(config = it.config.copy(enabled = on)) }

  fun trustNetwork(ssid: String) = save { s ->
    val name = ssid.trim()
    if (name.isEmpty() || name in s.config.trustedNetworks) s else s.copy(config = s.config.copy(trustedNetworks = s.config.trustedNetworks + name))
  }

  fun untrustNetwork(ssid: String) = save { it.copy(config = it.config.copy(trustedNetworks = it.config.trustedNetworks - ssid)) }

  fun setTrustEthernet(on: Boolean) = save { it.copy(config = it.config.copy(trustEthernet = on)) }

  fun setPort(port: Int) = save { it.copy(config = it.config.copy(port = port.coerceIn(1024, 65535))) }

  /** Creates a token and returns it with its secret; the secret is shown to the user once and not kept. */
  fun createToken(name: String, access: McpAccess, anonymize: Boolean = true): Pair<McpToken, String> {
    val secret = "ntc_" + hex(ByteArray(32).also(random::nextBytes))
    val token = McpToken(
      id = hex(ByteArray(6).also(random::nextBytes)),
      name = name.trim().ifBlank { access.name.lowercase() }.take(60),
      access = access,
      anonymize = if (access == McpAccess.READ_ONLY) anonymize else access == McpAccess.ANONYMIZED,
      hash = sha256(secret),
      created = System.currentTimeMillis(),
    )
    save { it.copy(config = it.config.copy(tokens = it.config.tokens + token)) }
    return token to secret
  }

  fun revoke(id: String) = save { s ->
    s.copy(config = s.config.copy(tokens = s.config.tokens.filterNot { it.id == id }), approvals = s.approvals.filterNot { it.tokenId == id })
  }

  fun setAnonymize(id: String, on: Boolean) = save { s ->
    s.copy(config = s.config.copy(tokens = s.config.tokens.map { if (it.id == id && it.access == McpAccess.READ_ONLY) it.copy(anonymize = on) else it }))
  }

  /** The token for [secret], compared in constant time; null for an unknown or revoked one. */
  fun verify(secret: String): McpToken? {
    if (secret.isBlank()) return null
    val hash = sha256(secret.trim()).toByteArray()
    val token = current.tokens.firstOrNull { MessageDigest.isEqual(it.hash.toByteArray(), hash) } ?: return null
    val now = System.currentTimeMillis()
    if (now - token.lastUsed > 60_000) {
      save { s -> s.copy(config = s.config.copy(tokens = s.config.tokens.map { if (it.id == token.id) it.copy(lastUsed = now) else it })) }
    }
    return token
  }

  fun addApproval(token: McpToken, key: String, value: JsonElement): McpApproval {
    val a = McpApproval(hex(ByteArray(6).also(random::nextBytes)), token.id, token.name, key, value, System.currentTimeMillis())
    save { s -> s.copy(approvals = s.approvals.filterNot { it.tokenId == token.id && it.key == key } + a) }
    return a
  }

  fun removeApproval(id: String) = save { s -> s.copy(approvals = s.approvals.filterNot { it.id == id }) }

  companion object {
    private const val KEY = "mcp_json"
    fun sha256(text: String): String = hex(MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)))
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
  }
}
