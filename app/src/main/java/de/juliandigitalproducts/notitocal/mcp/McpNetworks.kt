// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.mcp

import java.net.InetAddress

/** A Wi-Fi or Ethernet network the device is in, as far as the app can tell. */
data class LocalNetwork(
  /** The device's own address there that the server would bind to; null if it has none usable. */
  val address: InetAddress?,
  /** The Wi-Fi name without quotes; null for Ethernet or when Android does not tell it (no location access). */
  val ssid: String?,
  val ethernet: Boolean = false,
)

/**
 * Which networks the MCP server may run in. It runs only in a network the user approved by name (none by default),
 * so it never shows up in a hotel, café or office Wi-Fi.
 */
object McpNetworkPolicy {
  /** What the controller should do with the networks the device is in right now. */
  sealed interface Decision {
    /** No Wi-Fi or Ethernet with a home address. */
    data object NoNetwork : Decision
    /** In a network, but its name is not known: Android tells Wi-Fi names only with location access. */
    data object NameUnknown : Decision
    /** In a network the user has not approved; [ssid] can be offered for approval (null for Ethernet). */
    data class NotApproved(val ssid: String?, val ethernet: Boolean) : Decision
    data class Run(val address: InetAddress, val network: LocalNetwork) : Decision
  }

  fun decide(networks: List<LocalNetwork>, cfg: McpConfig): Decision {
    val usable = networks.filter { it.address != null && HomeNetwork.isHome(it.address) }
    if (usable.isEmpty()) return Decision.NoNetwork
    usable.firstOrNull { isApproved(it, cfg) }?.let { return Decision.Run(it.address!!, it) }
    val named = usable.firstOrNull { it.ssid != null || it.ethernet }
    return if (named == null) Decision.NameUnknown else Decision.NotApproved(named.ssid, named.ethernet)
  }

  fun isApproved(n: LocalNetwork, cfg: McpConfig): Boolean =
    if (n.ethernet) cfg.trustEthernet else n.ssid != null && n.ssid in cfg.trustedNetworks

  /** "\"Home\"" → "Home"; Android's placeholder for an unknown name → null. */
  fun normalizeSsid(raw: String?): String? {
    val s = raw?.trim()?.removeSurrounding("\"") ?: return null
    return s.takeIf { it.isNotEmpty() && it != UNKNOWN_SSID && it != "0x" }
  }

  /** WifiManager.UNKNOWN_SSID, repeated here so the policy needs no Android classes. */
  const val UNKNOWN_SSID = "<unknown ssid>"
}
