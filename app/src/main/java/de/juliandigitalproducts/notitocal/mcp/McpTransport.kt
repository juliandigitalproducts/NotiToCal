// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.mcp

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

/** One HTTP request as a transport hands it to the [McpGateway]. Header names are lower case. */
data class McpHttpRequest(
  val method: String,
  val path: String,
  val headers: Map<String, String>,
  val body: String,
  val remote: InetAddress?,
  /** True only for a (future) public route; the home network check is skipped then and the route does its own. */
  val viaPublicRoute: Boolean = false,
)

data class McpHttpResponse(val status: Int, val body: String = "", val contentType: String = "application/json", val headers: Map<String, String> = emptyMap())

/**
 * How MCP messages reach the app. Exchangeable: today [LanHttpTransport] (home network), later a public route
 * ([PublicRouteTransport]) or anything else that can deliver an [McpHttpRequest].
 */
interface McpTransport {
  val name: String
  /** The port actually listened on (0 while stopped). */
  val port: Int
  fun start(scope: CoroutineScope, handler: suspend (McpHttpRequest) -> McpHttpResponse)
  fun stop()
}

/** Addresses of the home network: private IPv4 ranges, IPv6 unique-local and link-local, and the device itself. */
object HomeNetwork {
  fun isHome(address: InetAddress?): Boolean {
    if (address == null) return false
    if (address.isLoopbackAddress || address.isLinkLocalAddress || address.isSiteLocalAddress) return true
    if (address is Inet6Address) {
      val first = address.address[0].toInt() and 0xff
      return first and 0xfe == 0xfc // fc00::/7
    }
    // 100.64.0.0/10 (carrier-grade NAT) is deliberately not part of the home network.
    return false
  }

  /** A private IPv4 address of the device on the given addresses, preferred for binding. */
  fun pick(addresses: List<InetAddress>): InetAddress? =
    addresses.firstOrNull { it is Inet4Address && it.isSiteLocalAddress } ?: addresses.firstOrNull { isHome(it) && !it.isLoopbackAddress }
}

/**
 * Checks every request before it reaches the protocol: home network only, no browser requests (Origin header,
 * protection against DNS rebinding), POST to /mcp, a valid token, and a lockout after repeated wrong tokens.
 */
class McpGateway(private val store: McpStore, private val protocol: McpProtocol) {
  private class Failures(var count: Int, var since: Long, var blockedUntil: Long = 0)
  private val failures = ConcurrentHashMap<String, Failures>()

  suspend fun handle(req: McpHttpRequest): McpHttpResponse {
    if (!req.viaPublicRoute && !HomeNetwork.isHome(req.remote)) return plain(403, "Only reachable from the home network")
    if (req.path.substringBefore('?') != PATH) return plain(404, "Not found")
    // Any Origin, also "null" (sandboxed frames, file pages), comes from a browser: MCP clients send none.
    if (req.headers.containsKey("origin")) return plain(403, "Browser requests are not accepted")
    when (req.method) {
      "POST" -> Unit
      // No server-sent event stream: answers always come with the POST (allowed by the Streamable HTTP transport).
      "GET", "DELETE" -> return McpHttpResponse(405, "", headers = mapOf("Allow" to "POST"))
      else -> return McpHttpResponse(405, "", headers = mapOf("Allow" to "POST"))
    }
    val key = req.remote?.hostAddress ?: "?"
    val now = System.currentTimeMillis()
    failures[key]?.let { if (it.blockedUntil > now) return plain(429, "Too many wrong tokens, try again later") }
    val bearer = req.headers["authorization"]?.trim()?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }?.substring(7)?.trim().orEmpty()
    val token = store.verify(bearer)
    if (token == null) {
      val f = failures.getOrPut(key) { Failures(0, now) }
      if (now - f.since > WINDOW_MILLIS) { f.count = 0; f.since = now }
      f.count++
      if (f.count >= MAX_FAILURES) f.blockedUntil = now + WINDOW_MILLIS
      return McpHttpResponse(401, "", headers = mapOf("WWW-Authenticate" to "Bearer realm=\"NotiToCal\""))
    }
    failures.remove(key)
    val type = req.headers["content-type"].orEmpty()
    if (!type.contains("application/json", ignoreCase = true)) return plain(415, "Content-Type must be application/json")
    val answer = protocol.handle(req.body, token) ?: return McpHttpResponse(202, "")
    return McpHttpResponse(200, answer)
  }

  private fun plain(status: Int, text: String) = McpHttpResponse(status, text, contentType = "text/plain")

  companion object {
    const val PATH = "/mcp"
    private const val MAX_FAILURES = 10
    private const val WINDOW_MILLIS = 10 * 60_000L
  }
}

/**
 * Plain HTTP/1.1 server for the home network (MCP "Streamable HTTP", answers as application/json). It binds only to the
 * device's Wi-Fi/Ethernet address [bindAddress] (never to mobile data) and closes every connection after one answer.
 * Plain HTTP is acceptable here because it never leaves the home network; the token still guards every call.
 * Reading a request and writing its answer each have an overall deadline ([deadlineMillis]), so a slow or stalled
 * client cannot keep one of the few connection slots, even without a token.
 */
class LanHttpTransport(
  private val bindAddress: InetAddress,
  private val requestedPort: Int,
  private val deadlineMillis: Long = DEADLINE_MILLIS,
) : McpTransport {
  override val name = "lan"
  @Volatile override var port: Int = 0
    private set
  private var server: ServerSocket? = null
  private var job: Job? = null
  private val slots = Semaphore(MAX_CONNECTIONS)

  override fun start(scope: CoroutineScope, handler: suspend (McpHttpRequest) -> McpHttpResponse) {
    stop()
    val ss = ServerSocket()
    ss.reuseAddress = true
    try {
      ss.bind(InetSocketAddress(bindAddress, requestedPort), BACKLOG)
    } catch (_: java.io.IOException) {
      // The port is taken: any free port (the autodiscovery announces the real one).
      ss.bind(InetSocketAddress(bindAddress, 0), BACKLOG)
    }
    server = ss
    port = ss.localPort
    job = scope.launch(Dispatchers.IO) {
      while (isActive) {
        val socket = runCatching { ss.accept() }.getOrNull() ?: break
        if (!slots.tryAcquire()) { runCatching { socket.close() }; continue }
        launch {
          try { serve(socket, handler) } finally { slots.release(); runCatching { socket.close() } }
        }
      }
    }
  }

  override fun stop() {
    job?.cancel()
    job = null
    runCatching { server?.close() }
    server = null
    port = 0
  }

  private suspend fun serve(socket: Socket, handler: suspend (McpHttpRequest) -> McpHttpResponse) {
    socket.soTimeout = READ_TIMEOUT_MILLIS
    val input = BufferedInputStream(socket.getInputStream())
    val read = withDeadline(socket) { runCatching { read(input, socket.inetAddress) } }
    if (socket.isClosed) return // the deadline ran out
    val response = read.fold(
      onSuccess = { req -> req?.let { runCatching { handler(it) }.getOrElse { McpHttpResponse(500, "Internal error", "text/plain") } } },
      onFailure = { McpHttpResponse(400, "Bad request", "text/plain") },
    ) ?: return
    withDeadline(socket) { runCatching { write(socket, response) } }
  }

  /** Runs the blocking [block] and closes [socket] when it takes longer than [deadlineMillis] (that ends the block). */
  private suspend fun <T> withDeadline(socket: Socket, block: () -> T): T = coroutineScope {
    val watchdog = launch(Dispatchers.IO) { delay(deadlineMillis); runCatching { socket.close() } }
    try { block() } finally { watchdog.cancel() }
  }

  private fun read(input: InputStream, remote: InetAddress?): McpHttpRequest? {
    val head = ByteArrayOutputStream()
    var last4 = 0
    while (true) {
      val b = input.read()
      if (b < 0) return null
      head.write(b)
      last4 = (last4 shl 8) or b
      if (last4 == 0x0d0a0d0a) break
      if (head.size() > MAX_HEADER_BYTES) throw IllegalArgumentException("header too large")
    }
    val lines = head.toString(Charsets.ISO_8859_1.name()).split("\r\n").filter { it.isNotEmpty() }
    val parts = lines.firstOrNull()?.split(' ') ?: throw IllegalArgumentException("no request line")
    if (parts.size < 3) throw IllegalArgumentException("bad request line")
    val headers = lines.drop(1).mapNotNull { l -> l.indexOf(':').takeIf { it > 0 }?.let { l.substring(0, it).trim().lowercase() to l.substring(it + 1).trim() } }.toMap()
    if (headers["transfer-encoding"] != null) throw IllegalArgumentException("chunked bodies are not supported")
    val length = headers["content-length"]?.toIntOrNull() ?: 0
    if (length < 0 || length > MAX_BODY_BYTES) throw IllegalArgumentException("body too large")
    val body = ByteArray(length)
    var off = 0
    while (off < length) {
      val n = input.read(body, off, length - off)
      if (n < 0) throw IllegalArgumentException("body ended early")
      off += n
    }
    return McpHttpRequest(parts[0].uppercase(), parts[1], headers, String(body, Charsets.UTF_8), remote)
  }

  private fun write(socket: Socket, r: McpHttpResponse) {
    val body = r.body.toByteArray(Charsets.UTF_8)
    val head = buildString {
      append("HTTP/1.1 ").append(r.status).append(' ').append(reason(r.status)).append("\r\n")
      if (body.isNotEmpty()) append("Content-Type: ").append(r.contentType).append("; charset=utf-8\r\n")
      append("Content-Length: ").append(body.size).append("\r\n")
      append("Cache-Control: no-store\r\n")
      append("Connection: close\r\n")
      r.headers.forEach { (k, v) -> append(k).append(": ").append(v).append("\r\n") }
      append("\r\n")
    }
    val out = socket.getOutputStream()
    out.write(head.toByteArray(Charsets.ISO_8859_1))
    out.write(body)
    out.flush()
  }

  private fun reason(code: Int) = when (code) {
    200 -> "OK"; 202 -> "Accepted"; 400 -> "Bad Request"; 401 -> "Unauthorized"; 403 -> "Forbidden"; 404 -> "Not Found"
    405 -> "Method Not Allowed"; 415 -> "Unsupported Media Type"; 429 -> "Too Many Requests"; else -> "Error"
  }

  companion object {
    private const val BACKLOG = 16
    private const val MAX_CONNECTIONS = 8
    private const val READ_TIMEOUT_MILLIS = 15_000
    /** Overall time for receiving one request, and again for sending its answer. */
    const val DEADLINE_MILLIS = 20_000L
    private const val MAX_HEADER_BYTES = 16 * 1024
    private const val MAX_BODY_BYTES = 512 * 1024
  }
}

/**
 * Placeholder for a later public route (for example a relay the app connects to, or a reverse proxy with TLS).
 * Deliberately not usable yet: [AVAILABLE] is false, [start] refuses, and the controller never creates it.
 * A real implementation must use TLS, keep the token check of [McpGateway] and pass viaPublicRoute = true.
 */
class PublicRouteTransport(@Suppress("unused") private val route: McpPublicRoute) : McpTransport {
  override val name = "public"
  override val port = 0
  override fun start(scope: CoroutineScope, handler: suspend (McpHttpRequest) -> McpHttpResponse) {
    throw UnsupportedOperationException("The public route is prepared but not activated")
  }
  override fun stop() = Unit

  companion object { const val AVAILABLE = false }
}
