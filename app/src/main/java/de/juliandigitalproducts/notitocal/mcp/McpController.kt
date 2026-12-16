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
import android.net.wifi.WifiInfo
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
 * Runs the MCP interface while the user has it switched on and the device is in a Wi-Fi network the user approved
 * (see [McpNetworkPolicy]): server on that network's address, autodiscovery announcement only there, stop as soon as
 * the switch, the network or its approval goes away.
 */
class McpController(private val app: NotiToCalApp, val store: McpStore) {
  data class State(
    val running: Boolean = false,
    val address: String? = null,
    val port: Int = 0,
    /** The approved Wi-Fi the server runs in (null for Ethernet). */
    val network: String? = null,
    /** Switched on, but no Wi-Fi/Ethernet network: waiting. */
    val waitingForNetwork: Boolean = false,
    /** Switched on, in a network the user has not approved: [unapprovedSsid] can be approved (null for Ethernet). */
    val waitingForApproval: Boolean = false,
    val unapprovedSsid: String? = null,
    val unapprovedEthernet: Boolean = false,
    /** Switched on, but Android does not tell the Wi-Fi name (location access missing or location off). */
    val networkNameUnknown: Boolean = false,
    val error: String? = null,
  )

  val tools = McpTools(app, store)
  private val gateway = McpGateway(store, McpProtocol(tools))
  private val _state = MutableStateFlow(State())
  val state: StateFlow<State> = _state.asStateFlow()
  private var transport: McpTransport? = null
  private var runningOn: Pair<InetAddress, Int>? = null
  private val discovery by lazy { McpDiscovery(app) }
  private val networks = HashMap<Network, LocalNetwork>()
  private var callback: ConnectivityManager.NetworkCallback? = null

  fun start() {
    app.scope.launch {
      store.state.map { Triple(it.enabled, it.port, it.trustedNetworks to it.trustEthernet) }.distinctUntilChanged().collect { (on, _, _) ->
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

  /** Reads the networks again, for example after the user granted location access (needed for the Wi-Fi name). */
  fun refreshNetworks() {
    val cm = app.getSystemService(ConnectivityManager::class.java)
    callback?.let { cb -> runSafely { cm?.unregisterNetworkCallback(cb) } }
    callback = null
    synchronized(networks) { networks.clear() }
    if (store.current.enabled) watchNetwork()
    app.scope.launch { apply() }
  }

  @Synchronized private fun apply() {
    val cfg = store.current
    if (!cfg.enabled) { stopServer(); _state.value = State(); return }
    val decision = McpNetworkPolicy.decide(synchronized(networks) { networks.values.toList() }, cfg)
    if (decision !is McpNetworkPolicy.Decision.Run) {
      stopServer()
      _state.value = when (decision) {
        McpNetworkPolicy.Decision.NoNetwork -> State(waitingForNetwork = true)
        McpNetworkPolicy.Decision.NameUnknown -> State(networkNameUnknown = true)
        is McpNetworkPolicy.Decision.NotApproved -> State(waitingForApproval = true, unapprovedSsid = decision.ssid, unapprovedEthernet = decision.ethernet)
        is McpNetworkPolicy.Decision.Run -> error("unreachable")
      }
      return
    }
    // Already serving on this address and port: keep the connections and the announcement.
    if (transport != null && runningOn == (decision.address to cfg.port)) {
      _state.value = _state.value.copy(network = decision.network.ssid)
      return
    }
    stopServer()
    try {
      val t = LanHttpTransport(decision.address, cfg.port)
      t.start(app.scope) { gateway.handle(it) }
      transport = t
      runningOn = decision.address to cfg.port
      discovery.register(t.port)
      _state.value = State(running = true, address = decision.address.hostAddress, port = t.port, network = decision.network.ssid)
    } catch (e: Exception) {
      stopServer()
      _state.value = State(error = e.message ?: e.javaClass.simpleName)
    }
  }

  private fun stopServer() {
    runSafely { discovery.unregister() }
    transport?.stop()
    transport = null
    runningOn = null
  }

  private fun watchNetwork() {
    if (callback != null) return
    val cm = app.getSystemService(ConnectivityManager::class.java) ?: return
    val request = NetworkRequest.Builder()
      .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
      .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
      .build()
    val addresses = HashMap<Network, InetAddress?>()
    val caps = HashMap<Network, NetworkCapabilities>()
    // FLAG_INCLUDE_LOCATION_INFO: the Wi-Fi name comes with the capabilities (only with location access).
    val cb = object : ConnectivityManager.NetworkCallback(ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO) {
      override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) {
        synchronized(networks) { addresses[network] = HomeNetwork.pick(lp.linkAddresses.map { it.address }); rebuild(network) }
        changed()
      }
      override fun onCapabilitiesChanged(network: Network, nc: NetworkCapabilities) {
        synchronized(networks) { caps[network] = nc; rebuild(network) }
        changed()
      }
      override fun onLost(network: Network) {
        synchronized(networks) { networks.remove(network); addresses.remove(network); caps.remove(network) }
        changed()
      }
      private fun rebuild(network: Network) {
        val nc = caps[network]
        val ethernet = nc?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true && nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI).not()
        val ssid = (nc?.transportInfo as? WifiInfo)?.ssid
        networks[network] = LocalNetwork(addresses[network], McpNetworkPolicy.normalizeSsid(ssid), ethernet)
      }
      private fun changed() { app.scope.launch { apply() } }
    }
    runSafely { cm.registerNetworkCallback(request, cb); callback = cb }
  }
}
