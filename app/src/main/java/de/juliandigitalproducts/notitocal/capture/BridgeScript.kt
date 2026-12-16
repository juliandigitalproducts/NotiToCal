// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.capture

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * Builds the Telegram bridge script for one language from one template and that language's texts
 * (assets/bridge/notitocal_telegram_bridge.template.py and assets/bridge/strings/<lang>.json).
 *
 * Keys starting with DOC_ replace their {{DOC_…}} placeholder in the header comment, {{SCRIPT}} becomes the file
 * name, and all other keys become the Python dict `M` (written like Python's json.dumps(indent=4, ensure_ascii=False)).
 */
object BridgeScript {
  const val TEMPLATE_ASSET = "bridge/notitocal_telegram_bridge.template.py"
  fun stringsAsset(langCode: String) = "bridge/strings/$langCode.json"

  /** The texts of one language file, in file order. */
  fun parseStrings(json: String): Map<String, String> =
    Json.parseToJsonElement(json).jsonObject.mapValues { (k, v) -> (v as? JsonPrimitive)?.takeIf { it.isString }?.content ?: error("$k is not a text") }

  fun render(template: String, strings: Map<String, String>, scriptName: String): String {
    var out = template
      .replace("{{MESSAGES}}", pythonDict(strings.filterKeys { !it.startsWith(DOC_PREFIX) }))
      .replace("{{SCRIPT}}", scriptName)
    strings.filterKeys { it.startsWith(DOC_PREFIX) }.forEach { (k, v) -> out = out.replace("{{$k}}", v) }
    check("{{" !in out.substringBefore("M = ")) { "unreplaced placeholder in the bridge script header" }
    return out
  }

  private fun pythonDict(m: Map<String, String>): String =
    if (m.isEmpty()) "{}" else m.entries.joinToString(",\n", "{\n", "\n}") { (k, v) -> "    " + quote(k) + ": " + quote(v) }

  private fun quote(s: String): String = buildString(s.length + 2) {
    append('"')
    for (c in s) when (c) {
      '"' -> append("\\\"")
      '\\' -> append("\\\\")
      '\n' -> append("\\n")
      '\r' -> append("\\r")
      '\t' -> append("\\t")
      '\b' -> append("\\b")
      '\u000c' -> append("\\f")
      else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
    }
    append('"')
  }

  private const val DOC_PREFIX = "DOC_"
}
