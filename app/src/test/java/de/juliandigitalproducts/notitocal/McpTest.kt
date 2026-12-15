// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal

import androidx.test.core.app.ApplicationProvider
import de.juliandigitalproducts.notitocal.analysis.ConversationAggregator
import de.juliandigitalproducts.notitocal.analysis.RecentMeetingLinks
import de.juliandigitalproducts.notitocal.data.AliasEntry
import de.juliandigitalproducts.notitocal.data.AppJson
import de.juliandigitalproducts.notitocal.data.AppSettings
import de.juliandigitalproducts.notitocal.mcp.HomeNetwork
import de.juliandigitalproducts.notitocal.mcp.LanHttpTransport
import de.juliandigitalproducts.notitocal.mcp.McpAccess
import de.juliandigitalproducts.notitocal.mcp.McpAnonymizer
import de.juliandigitalproducts.notitocal.mcp.McpGateway
import de.juliandigitalproducts.notitocal.mcp.McpHttpRequest
import de.juliandigitalproducts.notitocal.mcp.McpProtocol
import de.juliandigitalproducts.notitocal.mcp.McpPublicRoute
import de.juliandigitalproducts.notitocal.mcp.McpStore
import de.juliandigitalproducts.notitocal.mcp.McpTools
import de.juliandigitalproducts.notitocal.mcp.PublicRouteTransport
import de.juliandigitalproducts.notitocal.model.Captured
import de.juliandigitalproducts.notitocal.model.SourceType
import de.juliandigitalproducts.notitocal.model.Status
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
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
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

/**
 * KI-Zugriff über MCP: Token, Zugriffsarten, Anonymisierung mit Rückübersetzung, Heimnetz-Prüfung und ein echter
 * MCP-Ablauf über HTTP (initialize → tools/list → tools/call). Alle Namen und Links sind ausgedacht.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = NotiToCalApp::class)
class McpTest {
  private val app get() = ApplicationProvider.getApplicationContext<NotiToCalApp>()
  private lateinit var store: McpStore
  private lateinit var transport: LanHttpTransport
  private lateinit var scope: CoroutineScope
  private var nextId = 1

  @Before fun setUp() = runBlocking {
    ConversationAggregator.clearAll()
    RecentMeetingLinks.clear()
    app.log.clear()
    app.settings.update { AppSettings().copy(onboardingDone = true, locationEnrichmentEnabled = false, notifyConfirm = false, quietHours = false) }
    store = McpStore(app)
    store.current.tokens.forEach { store.revoke(it.id) }
    scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    transport = LanHttpTransport(InetAddress.getLoopbackAddress(), 0)
    val gateway = McpGateway(store, McpProtocol(McpTools(app, store)))
    transport.start(scope) { gateway.handle(it) }
  }

  @After fun tearDown() {
    transport.stop()
    scope.cancel()
  }

  private data class Http(val code: Int, val body: String)

  private fun http(method: String, body: String?, token: String?, headers: Map<String, String> = emptyMap()): Http {
    val c = URL("http://127.0.0.1:" + transport.port + "/mcp").openConnection() as HttpURLConnection
    c.requestMethod = method
    c.connectTimeout = 5000
    c.readTimeout = 20000
    token?.let { c.setRequestProperty("Authorization", "Bearer $it") }
    headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
    if (body != null) {
      c.doOutput = true
      c.setRequestProperty("Content-Type", "application/json")
      c.setRequestProperty("Accept", "application/json, text/event-stream")
      c.outputStream.use { it.write(body.toByteArray()) }
    }
    val code = c.responseCode
    val text = (if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
    return Http(code, text)
  }

  private fun rpc(token: String, method: String, params: String = "{}"): JsonObject {
    val id = nextId++
    val r = http("POST", """{"jsonrpc":"2.0","id":$id,"method":"$method","params":$params}""", token)
    assertEquals(r.body, 200, r.code)
    return AppJson.parseToJsonElement(r.body).jsonObject
  }

  private fun tool(token: String, name: String, args: String = "{}"): JsonObject =
    rpc(token, "tools/call", """{"name":"$name","arguments":$args}""")["result"]!!.jsonObject

  private fun toolNames(token: String) =
    rpc(token, "tools/list")["result"]!!.jsonObject["tools"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content }.toSet()

  private fun isError(result: JsonObject) = result["isError"]!!.jsonPrimitive.boolean

  private fun textOf(result: JsonObject) = result["content"]!!.jsonArray.first().jsonObject["text"]!!.jsonPrimitive.content

  private fun notification(sender: String, text: String) = runBlocking {
    app.pipeline.process(Captured(SourceType.NOTIFICATION, "org.telegram.messenger.web", "Telegram", sender, text, isGroup = true))
  }

  @Test fun ohneTokenKeinZugriff() {
    val (_, secret) = store.createToken("Test", McpAccess.FULL)
    val init = """{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18"}}"""
    assertEquals(401, http("POST", init, null).code)
    assertEquals(401, http("POST", init, "ntc_falsch").code)
    assertEquals(405, http("GET", null, secret).code)
    assertEquals(200, http("POST", init, secret).code)
  }

  @Test fun mcpAblaufInitializeListCall() {
    val (_, secret) = store.createToken("Assistent", McpAccess.FULL)
    val init = rpc(secret, "initialize", """{"protocolVersion":"2025-06-18","capabilities":{},"clientInfo":{"name":"test","version":"1"}}""")["result"]!!.jsonObject
    assertEquals("2025-06-18", init["protocolVersion"]!!.jsonPrimitive.content)
    assertEquals("notitocal", init["serverInfo"]!!.jsonObject["name"]!!.jsonPrimitive.content)
    assertEquals(202, http("POST", """{"jsonrpc":"2.0","method":"notifications/initialized"}""", secret).code)
    assertEquals(McpTools(app, store).listFor(store.current.tokens.single()).map { it.name }.toSet(), toolNames(secret))
    val status = tool(secret, "get_status")
    assertFalse(isError(status))
    assertEquals("FULL", status["structuredContent"]!!.jsonObject["access"]!!.jsonPrimitive.content)
    // Unknown method and unknown tool are protocol errors.
    assertNotNull(rpc(secret, "resources/list")["error"])
    assertNotNull(rpc(secret, "tools/call", """{"name":"gibt_es_nicht"}""")["error"])
  }

  @Test fun zugriffsartenBegrenzenDieWerkzeuge() {
    val (_, config) = store.createToken("Konfig", McpAccess.CONFIG)
    val (_, read) = store.createToken("Lesen", McpAccess.READ_ONLY)
    val (_, anon) = store.createToken("Anonym", McpAccess.ANONYMIZED)
    assertEquals(setOf("get_status", "get_settings", "update_settings"), toolNames(config))
    assertEquals(setOf("get_status", "list_activity", "get_activity_entry"), toolNames(read))
    assertEquals(setOf("get_status", "list_activity", "get_activity_entry", "analyze_text", "create_entry"), toolNames(anon))
    assertTrue(isError(tool(config, "list_activity")))
    assertTrue(isError(tool(read, "update_settings", """{"changes":{"minTextLength":5}}""")))
    assertTrue(isError(tool(anon, "create_entry", """{"text":"Morgen 10 Uhr Zahnarzt","deliver":true}""")))
  }

  @Test fun lesenAnonymisiertUndAufWunschImKlartext() {
    notification("Lea Muster @ Verein Musterstadt", "Morgen 19 Uhr Treffen im Vereinsheim, Infos unter https://example.org/abc oder 0170 1234567")
    val (token, secret) = store.createToken("Lesen", McpAccess.READ_ONLY)
    val anonText = textOf(tool(secret, "list_activity"))
    assertFalse(anonText, anonText.contains("Lea"))
    assertFalse(anonText, anonText.contains("Musterstadt"))
    assertFalse(anonText, anonText.contains("example.org"))
    assertFalse(anonText, anonText.contains("1234567"))
    assertTrue(anonText, anonText.contains("«Person 1»"))
    store.setAnonymize(token.id, false)
    val plain = textOf(tool(secret, "list_activity"))
    assertTrue(plain, plain.contains("Lea Muster @ Verein Musterstadt"))
  }

  @Test fun anonymisiertMitRueckuebersetzungInDerApp() {
    notification("Lea Muster @ Verein Musterstadt", "Morgen 19 Uhr Treffen im Vereinsheim")
    val (_, secret) = store.createToken("Anonym", McpAccess.ANONYMIZED)
    val listed = textOf(tool(secret, "list_activity"))
    assertTrue(listed, listed.contains("«Person 1»"))
    // The AI writes with the placeholder; the app stores the real name, the answer shows the placeholder again.
    val created = tool(secret, "create_entry", """{"text":"Übermorgen 15 Uhr Kaffee mit «Person 1»"}""")
    assertFalse(textOf(created), isError(created))
    assertFalse(textOf(created), textOf(created).contains("Lea"))
    val entry = app.log.entries.value.first { it.source == SourceType.MANUAL }
    assertTrue(entry.text, entry.text.contains("Lea Muster"))
    assertEquals(Status.PENDING, entry.status)
  }

  @Test fun einstellungenAendernUndFreigabe() = runBlocking {
    val (_, secret) = store.createToken("Konfig", McpAccess.CONFIG)
    val r = tool(secret, "update_settings", """{"changes":{"minTextLength":7,"webhookUrl":"https://example.org/hook"}}""")
    assertFalse(textOf(r), isError(r))
    assertEquals(7, app.settings.current.minTextLength)
    assertEquals("", app.settings.current.webhookUrl)
    assertEquals(listOf("webhookUrl"), store.approvals.value.map { it.key })
    // Approved in the app: now it applies.
    McpTools(app, store).applySettings(mapOf("webhookUrl" to JsonPrimitive("https://example.org/hook")))
    assertEquals("https://example.org/hook", app.settings.current.webhookUrl)
    tool(secret, "update_settings", """{"changes":{"engine":"GIBT_ES_NICHT"}}""").let { assertTrue(textOf(it), isError(it)) }
    tool(secret, "update_settings", """{"changes":{"settingsVersion":1}}""").let { assertTrue(textOf(it), isError(it)) }
    tool(secret, "update_settings", """{"changes":{"unbekannt":1}}""").let { assertTrue(textOf(it), isError(it)) }
    tool(secret, "update_settings", """{"changes":{"minTextLength":"viele"}}""").let { assertTrue(textOf(it), isError(it)) }
    assertEquals(7, app.settings.current.minTextLength)
  }

  @Test fun vollzugriffVerwirftVorschlag() {
    val (_, secret) = store.createToken("Voll", McpAccess.FULL)
    val created = tool(secret, "create_entry", """{"text":"Am 20.12.2026 um 10 Uhr Probe im Gemeindehaus"}""")
    val id = created["structuredContent"]!!.jsonObject["id"]!!.jsonPrimitive.content.toLong()
    assertEquals(Status.PENDING, app.log.get(id)!!.status)
    assertFalse(isError(tool(secret, "dismiss_entry", """{"id":$id}""")))
    assertEquals(Status.DISMISSED, app.log.get(id)!!.status)
  }

  @Test fun nurHeimnetz() = runBlocking {
    assertTrue(HomeNetwork.isHome(InetAddress.getByName("192.168.178.20")))
    assertTrue(HomeNetwork.isHome(InetAddress.getByName("10.0.0.5")))
    assertTrue(HomeNetwork.isHome(InetAddress.getByName("fd12:3456::1")))
    assertFalse(HomeNetwork.isHome(InetAddress.getByName("8.8.8.8")))
    assertFalse(HomeNetwork.isHome(InetAddress.getByName("100.70.1.2")))
    val (_, secret) = store.createToken("Voll", McpAccess.FULL)
    val gateway = McpGateway(store, McpProtocol(McpTools(app, store)))
    val req = McpHttpRequest("POST", "/mcp", mapOf("authorization" to "Bearer $secret", "content-type" to "application/json"),
      """{"jsonrpc":"2.0","id":1,"method":"ping"}""", InetAddress.getByName("8.8.8.8"))
    assertEquals(403, gateway.handle(req).status)
    assertEquals(200, gateway.handle(req.copy(remote = InetAddress.getByName("192.168.1.30"))).status)
    // A browser (Origin header) is refused, also from the home network: protection against DNS rebinding.
    assertEquals(403, gateway.handle(req.copy(remote = InetAddress.getByName("192.168.1.30"), headers = req.headers + ("origin" to "http://example.org"))).status)
  }

  @Test fun oeffentlicheRouteNurVorbereitet() {
    assertFalse(PublicRouteTransport.AVAILABLE)
    val failed = runCatching { PublicRouteTransport(McpPublicRoute(enabled = true, url = "https://example.org")).start(scope) { error("nie") } }
    assertTrue(failed.exceptionOrNull() is UnsupportedOperationException)
    assertFalse(McpStore(app).current.enabled)
  }

  @Test fun tokenWiderrufen() {
    val (token, secret) = store.createToken("Weg", McpAccess.FULL)
    assertNotNull(store.verify(secret))
    store.revoke(token.id)
    assertNull(store.verify(secret))
    assertEquals(401, http("POST", """{"jsonrpc":"2.0","id":1,"method":"ping"}""", secret).code)
  }

  @Test fun anonymisiererRundreise() {
    val a = McpAnonymizer(listOf(AliasEntry("Firma Beispiel", "Firma X")))
    a.learnSender("Max Probe @ Chor Beispielstadt")
    val text = "Max Probe schreibt: Probe am 2026-12-20 um 19 Uhr bei Firma Beispiel, Mail max@example.org, Tel. +49 170 1234567, https://meet.example.org/abc"
    val out = a.anonymize(text)
    listOf("Max Probe", "Firma Beispiel", "max@example.org", "1234567", "meet.example.org").forEach { assertFalse(out, out.contains(it)) }
    assertTrue(out, out.contains("2026-12-20"))
    assertEquals(text, a.restore(out))
  }
}
