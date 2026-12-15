// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.mcp

import de.juliandigitalproducts.notitocal.BuildConfig
import de.juliandigitalproducts.notitocal.data.AppJson
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Model Context Protocol (JSON-RPC 2.0) on top of [McpTools]: initialize, ping, tools/list and tools/call.
 * Independent of the transport, so the home network server and a later public route share it.
 */
class McpProtocol(private val tools: McpTools) {
  /** The JSON-RPC answer for one message, or null for a notification (the transport answers 202 then). */
  suspend fun handle(body: String, token: McpToken): String? {
    val msg = runCatching { AppJson.parseToJsonElement(body) }.getOrNull() ?: return error(JsonNull, PARSE_ERROR, "Parse error")
    if (msg !is JsonObject) return error(JsonNull, INVALID_REQUEST, "Expected one JSON-RPC object (batches are not supported)")
    val id = msg["id"]
    val method = (msg["method"] as? JsonPrimitive)?.contentOrNull
    if (method == null) return if (id == null) null else error(id, INVALID_REQUEST, "method is missing")
    // Notifications (notifications/initialized, notifications/cancelled …) need no answer.
    if (id == null || id == JsonNull) return null
    val params = msg["params"] as? JsonObject ?: JsonObject(emptyMap())
    return try {
      when (method) {
        "initialize" -> result(id, initialize(params, token))
        "ping" -> result(id, JsonObject(emptyMap()))
        "tools/list" -> result(id, buildJsonObject { put("tools", buildJsonArray { tools.listFor(token).forEach { add(describe(it)) } }) })
        "tools/call" -> result(id, call(params, token))
        else -> error(id, METHOD_NOT_FOUND, "Method not found: $method")
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: InvalidParams) {
      error(id, INVALID_PARAMS, e.message ?: "Invalid params")
    }
  }

  private fun initialize(params: JsonObject, token: McpToken): JsonObject {
    val asked = (params["protocolVersion"] as? JsonPrimitive)?.contentOrNull
    return buildJsonObject {
      put("protocolVersion", asked?.takeIf { it in SUPPORTED_VERSIONS } ?: SUPPORTED_VERSIONS.first())
      putJsonObject("capabilities") { putJsonObject("tools") { put("listChanged", false) } }
      putJsonObject("serverInfo") {
        put("name", "notitocal")
        put("title", "NotiToCal")
        put("version", BuildConfig.VERSION_NAME)
      }
      put("instructions", instructions(token))
    }
  }

  private fun instructions(token: McpToken): String = buildString {
    append("NotiToCal turns messages into calendar entries and tasks. This token has the access ").append(token.access.name).append(". ")
    when (token.access) {
      McpAccess.ANONYMIZED -> append("Names, links, e-mail addresses and phone numbers appear as placeholders like «Person 1»; use them unchanged, the app translates them back. ")
      McpAccess.CONFIG -> append("Only settings can be read and changed. ")
      McpAccess.READ_ONLY -> append("Only the activity can be read. ").append(if (token.anonymized) "Personal details appear as placeholders like «Person 1». " else "")
      McpAccess.FULL -> append("All tools are available. ")
    }
    append("Changes that send data somewhere else wait for the user's approval in the app.")
  }

  private fun describe(t: McpTools.Tool): JsonObject = buildJsonObject {
    put("name", t.name)
    put("title", t.title)
    put("description", t.description)
    put("inputSchema", t.schema)
    putJsonObject("annotations") {
      put("title", t.title)
      put("readOnlyHint", t.readOnly)
      put("destructiveHint", false)
      put("openWorldHint", false)
    }
  }

  private suspend fun call(params: JsonObject, token: McpToken): JsonObject {
    val name = (params["name"] as? JsonPrimitive)?.contentOrNull ?: throw InvalidParams("name is missing")
    val args = when (val a = params["arguments"]) {
      null, JsonNull -> JsonObject(emptyMap())
      is JsonObject -> a
      else -> throw InvalidParams("arguments must be an object")
    }
    if (tools.listFor(token).none { it.name == name } && name !in tools.allNames()) throw InvalidParams("Unknown tool: $name")
    return try {
      val out = tools.call(name, args, token)
      buildJsonObject {
        putJsonArray("content") { add(text(AppJson.encodeToString(JsonElement.serializer(), out))) }
        if (out is JsonObject) put("structuredContent", out)
        put("isError", false)
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: McpToolError) {
      toolError(e.message ?: "Error")
    } catch (e: Exception) {
      toolError("The app could not run $name: " + (e.message ?: e.javaClass.simpleName))
    }
  }

  private fun toolError(message: String) = buildJsonObject {
    putJsonArray("content") { add(text(message)) }
    put("isError", true)
  }

  private fun text(t: String) = buildJsonObject { put("type", "text"); put("text", t) }

  private fun result(id: JsonElement, result: JsonElement) =
    AppJson.encodeToString(JsonObject.serializer(), buildJsonObject { put("jsonrpc", "2.0"); put("id", id); put("result", result) })

  private class InvalidParams(message: String) : Exception(message)

  companion object {
    /** Newest first; an older client gets its own version back when it is listed here. */
    val SUPPORTED_VERSIONS = listOf("2025-06-18", "2025-03-26", "2024-11-05")
    const val PARSE_ERROR = -32700
    const val INVALID_REQUEST = -32600
    const val METHOD_NOT_FOUND = -32601
    const val INVALID_PARAMS = -32602

    fun error(id: JsonElement, code: Int, message: String): String =
      AppJson.encodeToString(
        JsonObject.serializer(),
        buildJsonObject {
          put("jsonrpc", "2.0")
          put("id", id)
          putJsonObject("error") { put("code", code); put("message", message) }
        },
      )
  }
}
