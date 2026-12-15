// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.mcp

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import de.juliandigitalproducts.notitocal.BuildConfig
import de.juliandigitalproducts.notitocal.NotiToCalApp
import de.juliandigitalproducts.notitocal.model.runSafely
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.net.InetAddress

/**
 * Autodiscovery: announces the running server in the home network via DNS-SD/mDNS (Android NSD) as
 * "_mcp._tcp" with the TXT records path=/mcp, auth=bearer and the protocol version, so an MCP client finds
 * host and port on its own (for example "dns-sd -B _mcp._tcp" on a Mac). Says nothing about tokens.
 */
class McpDiscovery(context: Context) {
  private val nsd = context.getSystemService(NsdManager::class.java)
  private var listener: NsdManager.RegistrationListener? = null
  @Volatile var registeredName: String? = null
    private set

  fun register(port: Int) {
    unregister()
    val info = NsdServiceInfo().apply {
      serviceName = SERVICE_NAME
      serviceType = SERVICE_TYPE
      setPort(port)
      setAttribute("path", McpGateway.PATH)
      setAttribute("auth", "bearer")
      setAttribute("proto", McpProtocol.SUPPORTED_VERSIONS.first())
      setAttribute("app", "notitocal")
      setAttribute("version", BuildConfig.VERSION_NAME)
    }
    val l = object : NsdManager.RegistrationListener {
      override fun onServiceRegistered(s: NsdServiceInfo) { registeredName = s.serviceName }
      override fun onRegistrationFailed(s: NsdServiceInfo, errorCode: Int) { registeredName = null }
      override fun onServiceUnregistered(s: NsdServiceInfo) { registeredName = null }
      override fun onUnregistrationFailed(s: NsdServiceInfo, errorCode: Int) = Unit
    }
    listener = l
    runSafely { nsd?.registerService(info, NsdManager.PROTOCOL_DNS_SD, l) }
  }

  fun unregister() {
    listener?.let { l -> runSafely { nsd?.unregisterService(l) } }
    listener = null
    registeredName = null
  }

  companion object {
    const val SERVICE_TYPE = "_mcp._tcp"
    const val SERVICE_NAME = "NotiToCal"
  }
}

/**
 * Runs the MCP interface while the user has it switched on and the device is in a Wi-Fi or Ethernet network:
 * server on that network's address, autodiscovery announcement, stop as soon as either goes away.
 */
class McpController(private val app: NotiToCalApp, val store: McpStore) {
  data class State(
    val running: Boolean = false,
    val address: String? = null,
    val port: Int = 0,
    /** Switched on, but no Wi-Fi/Ethernet network: waiting. */
    val waitingForNetwork: Boolean = false,
    val error: String? = null,
  )

  val tools = McpTools(app, store)
  private val gateway = McpGateway(store, McpProtocol(tools))
  private val _state = MutableStateFlow(State())
  val state: StateFlow<State> = _state.asStateFlow()
  private var transport: McpTransport? = null
  private val discovery by lazy { McpDiscovery(app) }
  @Volatile private var homeAddress: InetAddress? = null
  private var callbackRegistered = false

  fun start() {
    app.scope.launch {
      store.state.map { it.enabled to it.port }.distinctUntilChanged().collect { (on, _) ->
        if (on) watchNetwork()
        apply()
      }
    }
    app.scope.launch {
      // A revoked token loses its placeholder table at once.
      store.state.map { c -> c.tokens.map { it.id }.toSet() }.distinctUntilChanged().collect { ids ->
        knownTokens.filter { it !in ids }.forEach { tools.forget(it) }
        knownTokens = ids
      }
    }
  }
  private var knownTokens: Set<String> = emptySet()

  @Synchronized private fun apply() {
    val cfg = store.current
    val address = homeAddress
    stopServer()
    if (!cfg.enabled) { _state.value = State(); return }
    if (address == null) { _state.value = State(waitingForNetwork = true); return }
    try {
      val t = LanHttpTransport(address, cfg.port)
      t.start(app.scope) { gateway.handle(it) }
      transport = t
      discovery.register(t.port)
      _state.value = State(running = true, address = address.hostAddress, port = t.port)
    } catch (e: Exception) {
      stopServer()
      _state.value = State(error = e.message ?: e.javaClass.simpleName)
    }
  }

  private fun stopServer() {
    runSafely { discovery.unregister() }
    transport?.stop()
    transport = null
  }

  private fun watchNetwork() {
    if (callbackRegistered) return
    val cm = app.getSystemService(ConnectivityManager::class.java) ?: return
    val request = NetworkRequest.Builder()
      .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
      .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
      .build()
    val networks = HashMap<Network, InetAddress?>()
    val cb = object : ConnectivityManager.NetworkCallback() {
      override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) = update(network, lp)
      override fun onLost(network: Network) { synchronized(networks) { networks.remove(network) }; recompute() }
      private fun update(network: Network, lp: LinkProperties) {
        synchronized(networks) { networks[network] = HomeNetwork.pick(lp.linkAddresses.map { it.address }) }
        recompute()
      }
      private fun recompute() {
        val next = synchronized(networks) { networks.values.firstOrNull { it != null } }
        if (next != homeAddress) { homeAddress = next; app.scope.launch { apply() } }
      }
    }
    runSafely { cm.registerNetworkCallback(request, cb); callbackRegistered = true }
  }
}
