// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.mcp

import de.juliandigitalproducts.notitocal.analysis.Pseudonymizer
import de.juliandigitalproducts.notitocal.data.AliasEntry
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Replaces personal details with placeholders before anything leaves the app over MCP, and maps the placeholders back
 * when the client sends them again ("Rückübersetzung in der App"). The table stays in memory, in this app only.
 *
 * Covered: the user's own aliases, links, e-mail addresses, phone numbers (8+ digits) and every sender and group name
 * the app knows from its history. A name that never wrote to the user is not known and stays as it is.
 */
class McpAnonymizer(private val aliases: List<AliasEntry> = emptyList()) {
  private val toPlaceholder = HashMap<String, String>()
  private val toOriginal = HashMap<String, String>()
  private val counters = HashMap<String, Int>()
  /** Lower-case name → kind ("Person", "Gruppe"). */
  private val names = LinkedHashMap<String, Pair<String, String>>()
  private var nameRegex: Regex? = null

  @Synchronized fun learnSender(sender: String, isGroup: Boolean = false) {
    val raw = sender.trim()
    if (raw.isEmpty()) return
    val i = raw.indexOf(" @ ")
    val person = if (i >= 0) raw.substring(0, i).trim() else if (isGroup) "" else raw
    val group = if (i >= 0) raw.substring(i + 3).trim() else if (isGroup) raw else ""
    addName(person, PERSON)
    addName(group, GROUP)
    // "Lea" alone for "Lea Muster".
    if (' ' in person) person.substringBefore(' ').takeIf { it.length >= 3 && it.first().isUpperCase() }?.let { addName(it, PERSON) }
  }

  private fun addName(name: String, kind: String) {
    if (name.length < 3 || name.none { it.isLetter() }) return
    if (names.putIfAbsent(name.lowercase(), name to kind) == null) nameRegex = null
  }

  @Synchronized fun anonymize(text: String): String {
    if (text.isEmpty()) return text
    var t = Pseudonymizer.apply(text, aliases)
    t = URL.replace(t) { placeholder(LINK, it.value) }
    t = EMAIL.replace(t) { placeholder(EMAIL_KIND, it.value) }
    t = PHONE.replace(t) { m ->
      val digits = m.value.count { it.isDigit() }
      if (digits < 8 || ISO_DATE.containsMatchIn(m.value)) m.value else placeholder(PHONE_KIND, m.value)
    }
    regex()?.let { rx -> t = rx.replace(t) { m -> names[m.value.lowercase()]?.let { (orig, kind) -> placeholder(kind, orig) } ?: m.value } }
    return t
  }

  /** Placeholders back to what they stand for, then the user's aliases back to the real terms. */
  @Synchronized fun restore(text: String): String {
    if (text.isEmpty()) return text
    val t = PLACEHOLDER.replace(text) { m -> toOriginal[m.value] ?: m.value }
    return Pseudonymizer.reverse(t, aliases)
  }

  /** Every string in [el], except the values of [keep] (ids, dates, states). */
  fun anonymize(el: JsonElement, keep: Set<String> = emptySet()): JsonElement = map(el, keep, ::anonymize)

  fun restore(el: JsonElement): JsonElement = map(el, emptySet(), ::restore)

  private fun map(el: JsonElement, keep: Set<String>, f: (String) -> String): JsonElement = when (el) {
    is JsonObject -> JsonObject(el.mapValues { (k, v) -> if (k in keep) v else map(v, keep, f) })
    is JsonArray -> JsonArray(el.map { map(it, keep, f) })
    is JsonPrimitive -> if (el.isString) JsonPrimitive(f(el.content)) else el
  }

  private fun placeholder(kind: String, original: String): String {
    val key = kind + "\u0000" + original.lowercase()
    toPlaceholder[key]?.let { return it }
    val n = (counters[kind] ?: 0) + 1
    counters[kind] = n
    val p = "«$kind $n»"
    toPlaceholder[key] = p
    toOriginal[p] = original
    return p
  }

  private fun regex(): Regex? {
    if (names.isEmpty()) return null
    nameRegex?.let { return it }
    val alt = names.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
    return Regex("(?<![\\p{L}\\p{N}«])(?:$alt)(?![\\p{L}\\p{N}»])", RegexOption.IGNORE_CASE).also { nameRegex = it }
  }

  companion object {
    const val PERSON = "Person"
    const val GROUP = "Gruppe"
    const val LINK = "Link"
    const val EMAIL_KIND = "E-Mail"
    const val PHONE_KIND = "Telefon"
    private val URL = Regex("""(?i)\b(?:https?://|www\.)[^\s<>"«»]+""")
    private val EMAIL = Regex("""[\p{L}\p{N}._%+-]+@[\p{L}\p{N}-]+(?:\.[\p{L}\p{N}-]+)+""")
    private val PHONE = Regex("""(?<![\p{L}\p{N}])\+?\d[\d ()/-]{6,}\d(?![\p{L}\p{N}])""")
    private val ISO_DATE = Regex("""\d{4}-\d{2}-\d{2}""")
    private val PLACEHOLDER = Regex("«[^«»\n]{1,40}»")
  }
}
