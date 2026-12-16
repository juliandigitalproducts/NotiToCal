// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.mcp

import de.juliandigitalproducts.notitocal.BuildConfig
import de.juliandigitalproducts.notitocal.NotiToCalApp
import de.juliandigitalproducts.notitocal.analysis.Analyzer
import de.juliandigitalproducts.notitocal.data.AppJson
import de.juliandigitalproducts.notitocal.data.AppSettings
import de.juliandigitalproducts.notitocal.data.LogEntry
import de.juliandigitalproducts.notitocal.model.Captured
import de.juliandigitalproducts.notitocal.model.Detection
import de.juliandigitalproducts.notitocal.model.SourceType
import de.juliandigitalproducts.notitocal.model.Status
import de.juliandigitalproducts.notitocal.model.runSafely
import de.juliandigitalproducts.notitocal.notify.Notifier
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

/** A tool call the client may not make, or one with wrong arguments: reported to the client as a tool error. */
class McpToolError(message: String) : Exception(message)

/**
 * The tools NotiToCal offers over MCP and which access mode may use each one (see [McpAccess]).
 * Secrets (API keys, passwords) live in the SecretStore and are never part of any answer.
 */
class McpTools(private val app: NotiToCalApp, private val store: McpStore) {
  class Tool(
    val name: String,
    val title: String,
    val description: String,
    val access: Set<McpAccess>,
    val readOnly: Boolean,
    val schema: JsonObject,
    val run: suspend (Call) -> JsonElement,
  )

  class Call(val args: JsonObject, val token: McpToken, val anon: McpAnonymizer?) {
    /** A string argument; placeholders («Person 1») are translated back here, inside the app. */
    fun string(name: String): String? = (args[name] as? JsonPrimitive)?.contentOrNull?.let { anon?.restore(it) ?: it }
    fun int(name: String): Int? = (args[name] as? JsonPrimitive)?.intOrNull
    fun long(name: String): Long? = (args[name] as? JsonPrimitive)?.longOrNull
    fun bool(name: String): Boolean? = (args[name] as? JsonPrimitive)?.booleanOrNull
  }

  /** One placeholder table per token, so «Person 1» means the same person across calls (in memory only). */
  private val sessions = ConcurrentHashMap<String, McpAnonymizer>()

  private fun anonymizerFor(token: McpToken, s: AppSettings): McpAnonymizer? {
    if (!token.anonymized) return null
    val a = sessions.getOrPut(token.id) { McpAnonymizer(s.aliases) }
    app.log.entries.value.forEach { a.learnSender(it.sender, it.isGroup) }
    return a
  }

  fun forget(tokenId: String) { sessions.remove(tokenId) }

  fun listFor(token: McpToken): List<Tool> = all.filter { token.access in it.access }

  fun allNames(): Set<String> = all.mapTo(HashSet()) { it.name }

  suspend fun call(name: String, args: JsonObject, token: McpToken): JsonElement {
    val tool = all.firstOrNull { it.name == name } ?: throw McpToolError("Unknown tool: $name")
    if (token.access !in tool.access) throw McpToolError("The access ${token.access.name} of this token does not allow $name")
    val s = app.settings.loaded()
    val anon = anonymizerFor(token, s)
    val out = tool.run(Call(args, token, anon))
    return anon?.anonymize(out, KEEP_PLAIN) ?: out
  }

  private val all: List<Tool> = listOf(
    Tool(
      "get_status", "Status", "NotiToCal version, the access mode of this token and how many entries the history holds per state.",
      McpAccess.entries.toSet(), readOnly = true, schema = objectSchema {},
    ) { c ->
      val entries = app.log.entries.value
      buildJsonObject {
        put("app", "NotiToCal")
        put("version", BuildConfig.VERSION_NAME)
        put("access", c.token.access.name)
        put("anonymized", c.token.anonymized)
        if (c.token.access != McpAccess.CONFIG) putJsonObject("entries") { Status.entries.forEach { st -> put(st.name, entries.count { it.status == st }) } }
        put("engine", app.settings.current.engine.name)
      }
    },
    Tool(
      "get_settings", "Read settings",
      "All NotiToCal settings as JSON (no API keys, passwords, home location, mail accounts or phone number). Keys listed in needs_approval can be changed only after the user approves in the app.",
      setOf(McpAccess.CONFIG, McpAccess.FULL), readOnly = true, schema = objectSchema {},
    ) { _ ->
      buildJsonObject {
        val all = AppJson.encodeToJsonElement(AppSettings.serializer(), app.settings.loaded()).jsonObject
        put("settings", JsonObject(all.filterKeys { it !in HIDDEN_KEYS }))
        putJsonArray("needs_approval") { all.keys.filter { it !in BLOCKED_KEYS && needsApproval(it) }.sorted().forEach { add(JsonPrimitive(it)) } }
        putJsonArray("not_changeable") { BLOCKED_KEYS.sorted().forEach { add(JsonPrimitive(it)) } }
      }
    },
    Tool(
      "update_settings", "Change settings",
      "Changes settings. Pass {\"changes\": {\"key\": value}} with keys and value types as get_settings returns them. " +
        "Only timing, thresholds and display settings apply right away; every other change (targets, servers, AI, sources, automatic actions) waits for the user's approval in the app.",
      setOf(McpAccess.CONFIG, McpAccess.FULL), readOnly = false,
      schema = objectSchema(required = listOf("changes")) { putJsonObject("changes") { put("type", "object"); put("description", "Setting keys and their new values") } },
    ) { c -> updateSettings(c) },
    Tool(
      "list_activity", "Read activity",
      "The latest entries of the history (newest first): source, sender, state and what was recognised.",
      setOf(McpAccess.READ_ONLY, McpAccess.ANONYMIZED, McpAccess.FULL), readOnly = true,
      schema = objectSchema {
        putJsonObject("limit") { put("type", "integer"); put("minimum", 1); put("maximum", MAX_LIST); put("default", 20) }
        putJsonObject("status") { put("type", "string"); putJsonArray("enum") { Status.entries.forEach { add(JsonPrimitive(it.name)) } } }
        putJsonObject("since") { put("type", "string"); put("description", "Only entries from this day on (yyyy-MM-dd)") }
      },
    ) { c ->
      val status = c.string("status")?.let { st -> Status.entries.firstOrNull { it.name == st } ?: throw McpToolError("Unknown status $st") }
      val since = c.string("since")?.let { runSafely { LocalDate.parse(it) }.getOrNull() ?: throw McpToolError("since must be yyyy-MM-dd") }
      val zone = ZoneId.systemDefault()
      val list = app.log.entries.value
        .filter { status == null || it.status == status }
        .filter { since == null || !Instant.ofEpochMilli(it.created).atZone(zone).toLocalDate().isBefore(since) }
        .sortedByDescending { it.created }
        .take((c.int("limit") ?: 20).coerceIn(1, MAX_LIST))
      buildJsonObject { putJsonArray("entries") { list.forEach { add(entryJson(it)) } } }
    },
    Tool(
      "get_activity_entry", "Read one entry", "One entry of the history with everything that was recognised.",
      setOf(McpAccess.READ_ONLY, McpAccess.ANONYMIZED, McpAccess.FULL), readOnly = true,
      schema = objectSchema(required = listOf("id")) { putJsonObject("id") { put("type", "integer") } },
    ) { c -> entryJson(entry(c)) },
    Tool(
      "analyze_text", "Analyse a text",
      "Shows what NotiToCal would recognise in a message (appointment, task, day, time, place), without saving or adding anything. " +
        "The text goes to the recognition the user chose in the app (on the device or their AI provider).",
      setOf(McpAccess.ANONYMIZED, McpAccess.FULL), readOnly = true,
      schema = objectSchema(required = listOf("text")) { putJsonObject("text") { put("type", "string") } },
    ) { c ->
      val text = c.string("text")?.takeIf { it.isNotBlank() } ?: throw McpToolError("text is missing")
      val s = app.settings.loaded()
      val d = app.analyzer.analyze(Captured(SourceType.MANUAL, appLabel = SOURCE_LABEL, text = text.take(MAX_TEXT)), s)
      val o = Analyzer.decide(d, text, s)
      buildJsonObject { put("decision", o.decision.name); put("detection", detectionJson(o.detection)) }
    },
    Tool(
      "create_entry", "Suggest an entry",
      "Creates a suggestion from a text; the user confirms it in the app. With full access, deliver=true adds it right away.",
      setOf(McpAccess.ANONYMIZED, McpAccess.FULL), readOnly = false,
      schema = objectSchema(required = listOf("text")) {
        putJsonObject("text") { put("type", "string") }
        putJsonObject("deliver") { put("type", "boolean"); put("default", false) }
      },
    ) { c ->
      val text = c.string("text")?.takeIf { it.isNotBlank() } ?: throw McpToolError("text is missing")
      val deliver = c.bool("deliver") == true
      if (deliver && c.token.access != McpAccess.FULL) throw McpToolError("deliver needs full access")
      val r = app.pipeline.process(Captured(SourceType.MANUAL, appLabel = SOURCE_LABEL, text = text.take(MAX_TEXT)), userInitiated = true)
        ?: throw McpToolError("Nothing recognised")
      var e = app.log.get(r.logId) ?: throw McpToolError("Entry not saved")
      if (deliver && e.status == Status.PENDING) {
        app.pipeline.deliverEntry(e, fromUi = false)
        e = app.log.get(e.id) ?: e
      }
      entryJson(e)
    },
    Tool(
      "confirm_entry", "Add a suggestion", "Adds a waiting suggestion to its calendar or task targets, like tapping \"Add\" in the app.",
      setOf(McpAccess.FULL), readOnly = false,
      schema = objectSchema(required = listOf("id")) { putJsonObject("id") { put("type", "integer") } },
    ) { c ->
      val e = entry(c)
      if (e.status !in setOf(Status.PENDING, Status.FAILED, Status.PARTIAL)) throw McpToolError("Entry ${e.id} is ${e.status.name}, not waiting")
      val results = app.pipeline.deliverEntry(e, fromUi = false)
      buildJsonObject {
        put("entry", entryJson(app.log.get(e.id) ?: e))
        putJsonArray("results") { results.forEach { add(JsonPrimitive(it.toString())) } }
      }
    },
    Tool(
      "dismiss_entry", "Dismiss a suggestion", "Dismisses a waiting suggestion, like tapping \"Dismiss\" in the app.",
      setOf(McpAccess.FULL), readOnly = false,
      schema = objectSchema(required = listOf("id")) { putJsonObject("id") { put("type", "integer") } },
    ) { c ->
      val e = entry(c)
      if (e.status != Status.PENDING) throw McpToolError("Entry ${e.id} is ${e.status.name}, not waiting")
      app.log.update(e.id, status = Status.DISMISSED)
      runSafely { Notifier.cancel(app, e.id) }
      entryJson(app.log.get(e.id) ?: e)
    },
  )

  private fun entry(c: Call): LogEntry {
    val id = c.long("id") ?: throw McpToolError("id is missing")
    return app.log.get(id) ?: throw McpToolError("No entry $id")
  }

  private fun entryJson(e: LogEntry): JsonObject = buildJsonObject {
    put("id", e.id)
    put("created", Instant.ofEpochMilli(e.created).atZone(ZoneId.systemDefault()).toLocalDateTime().withNano(0).toString())
    put("source", e.source.name)
    put("app", e.appLabel)
    put("sender", e.sender)
    put("group", e.isGroup)
    put("status", e.status.name)
    if (e.text.isNotBlank()) put("text", e.text)
    if (e.result.isNotBlank()) put("result", e.result)
    put("detection", detectionJson(e.detection))
  }

  private fun detectionJson(d: Detection): JsonObject {
    val all = AppJson.encodeToJsonElement(Detection.serializer(), d).jsonObject
    return JsonObject(all.filterKeys { it in DETECTION_KEYS }.filterValues { it != JsonNull && !(it is JsonPrimitive && it.isString && it.content.isEmpty()) })
  }

  private suspend fun updateSettings(c: Call): JsonElement {
    val changes = c.args["changes"] as? JsonObject ?: throw McpToolError("changes must be an object")
    if (changes.isEmpty()) throw McpToolError("changes is empty")
    val current = AppJson.encodeToJsonElement(AppSettings.serializer(), app.settings.loaded()).jsonObject
    val unknownKeys = changes.keys.filter { it !in current }
    val blockedKeys = changes.keys.filter { it in BLOCKED_KEYS }
    if (unknownKeys.isNotEmpty()) throw McpToolError("Unknown settings: " + unknownKeys.joinToString())
    if (blockedKeys.isNotEmpty()) throw McpToolError("Not changeable over MCP: " + blockedKeys.joinToString())
    // Every value is checked first, also those that wait for approval: nothing is applied or queued when one is wrong.
    val invalidKeys = merge(app.settings.loaded(), changes).second
    if (invalidKeys.isNotEmpty()) throw McpToolError("Invalid value for: " + invalidKeys.joinToString())
    val (needApproval, direct) = changes.entries.partition { needsApproval(it.key) }
    val applied = if (direct.isEmpty()) emptyList() else applySettings(direct.associate { it.key to it.value })
    val waiting = needApproval.map { (k, v) -> store.addApproval(c.token, k, v) }
    if (waiting.isNotEmpty()) runSafely { Notifier.mcpApproval(app, c.token.name, waiting.map { it.key }) }
    return buildJsonObject {
      putJsonArray("applied") { applied.forEach { add(JsonPrimitive(it)) } }
      putJsonArray("waiting_for_user_approval") { waiting.forEach { add(JsonPrimitive(it.key)) } }
    }
  }

  /** Applies [changes] when every value is valid for its key (otherwise nothing changes). Returns the changed keys. */
  suspend fun applySettings(changes: Map<String, JsonElement>): List<String> {
    var invalidKeys: List<String> = emptyList()
    app.settings.update { s ->
      val (next, invalid) = merge(s, changes)
      invalidKeys = invalid
      next ?: s
    }
    if (invalidKeys.isNotEmpty()) throw McpToolError("Invalid value for: " + invalidKeys.joinToString())
    return changes.keys.toList()
  }

  /** [s] with [changes], or null and the keys whose values are not valid. */
  private fun merge(s: AppSettings, changes: Map<String, JsonElement>): Pair<AppSettings?, List<String>> {
    val current = AppJson.encodeToJsonElement(AppSettings.serializer(), s).jsonObject
    val next = runSafely { AppJson.decodeFromJsonElement(AppSettings.serializer(), JsonObject(current + changes)) }.getOrNull()
    // The decoder replaces a wrong value with its default instead of failing; a value that did not survive is invalid.
    val check = next?.let { AppJson.encodeToJsonElement(AppSettings.serializer(), it).jsonObject }
    val invalid = changes.keys.filter { k -> check == null || !sameValue(check[k], changes[k]) }
    return (if (invalid.isEmpty()) next else null) to invalid
  }

  private fun sameValue(a: JsonElement?, b: JsonElement?): Boolean {
    if (a == b) return true
    // 1 and 1.0 are the same number.
    val x = (a as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toDoubleOrNull()
    val y = (b as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toDoubleOrNull()
    return x != null && x == y
  }

  companion object {
    const val SOURCE_LABEL = "KI (MCP)"
    private const val MAX_LIST = 100
    private const val MAX_TEXT = 8000

    /** Values that stay as they are when the answer is anonymized. */
    val KEEP_PLAIN = setOf("id", "created", "source", "status", "group", "start", "end", "kind", "all_day", "confidence", "decision", "access", "version", "engine")

    private val DETECTION_KEYS = setOf("kind", "title", "start", "end", "all_day", "location", "description", "meeting_url", "category", "confidence", "reason")

    /** Bookkeeping the app manages itself. */
    val BLOCKED_KEYS = setOf("settingsVersion", "algorithmVersion", "sourceAlgorithmVersions", "onboardingDone", "onboardingStep")

    /**
     * Settings an AI may change without asking: timing, thresholds, wording and display. None of them lets data leave
     * the device, captures more, adds or deletes anything on its own or changes what goes into an AI prompt.
     * Every other key needs the user's approval in the app ("keine Datenweitergabe nach außen ohne ausdrückliche
     * Freigabe"), also keys added to [AppSettings] later: a new setting is never changeable without approval by accident.
     */
    val DIRECT_KEYS = setOf(
      "addressSuggestions", "advancedMode", "agentMaxTokens", "analysisSchedule", "analysisTimes", "analyzeOnlyCharging",
      "analyzeOnlyWifi", "antiVocaleCheckMinutes", "blockKeywords", "blockedSenders", "boostKeywords", "compactOverview", "dayFirst",
      "dedupeMinutes", "defaultEventMinutes", "duplicateAiThreshold", "duplicateCrossCalendar", "duplicateCustomDaysAhead",
      "duplicateCustomDaysBack", "duplicateIgnoreHolidays", "duplicateRangePreset", "duplicateSelectedCalendarIds",
      "duplicateThreshold", "eventMinConfidence", "eventTemplateId", "fallbackToRules", "hideWizardsInMenus", "ignorePast",
      "imapPollMinutes", "jsonMode", "locationRecognitionMode", "locationSearchEffort", "maxDaysAhead", "maxTokens", "minTextLength",
      "notifyConfirm", "notifyErrors", "notifyOnAdd", "notionDateProperty", "notionTitleProperty", "notionTypeProperty",
      "onDeviceTemplate", "prefilterThreshold", "quietEndMinute", "quietHours", "quietStartMinute", "reminderMinutes",
      "requireTimeForEvents", "rulePrefilter", "strictness", "taskMinConfidence", "taskTemplateId", "telegramMaxMsgsPerMinute",
      "telegramPollMinutes", "telegramRateLimitEnabled", "temperature", "timeoutSeconds", "undatedEventsAsTasks", "urgentImmediately",
      "voiceBatched", "whatsappMaxMsgsPerMinute", "widgetMemosOnlyActionable",
    )

    /**
     * Keys that wait for the user's approval. Only documentation and a check for the tests: what decides is
     * [needsApproval], which asks for approval for everything outside [DIRECT_KEYS].
     */
    val APPROVAL_KEYS = setOf(
      "agentBaseUrl", "agentInstructions", "agentModel", "agentProvider", "aiRouting", "aliases", "analyzeNotificationImages",
      "antiVocaleAutoImport", "antiVocaleEnabled", "antiVocaleFolderUri", "autoAddConfidence", "autoAddUnsure",
      "broadcastIncludesSource", "broadcastPackage", "caldavEventUrl", "caldavTaskUrl", "caldavUser", "calendarId", "clipboardEnabled",
      "deleteAfterProcessing", "diagnosticLoggingEnabled", "duplicateAutoDecide", "duplicateRemovalMode", "duplicateUseAiForUnsure",
      "engine", "eventMode", "eventTargets", "extraInstructions", "homeCity", "homeLatitude", "homeLongitude", "homePostalCode",
      "icsEnabled", "icsFolderUri", "ignoreGroupChats", "imapAccounts", "imapEnabled", "imapTimeWindowHours", "keepLogDays",
      "locationEnrichmentEnabled", "locationOnlineWithLocalEngine", "locationSampleMinutes", "locationSampling",
      "locationSearchSources", "memoSummary", "mergeDuplicateEvents", "monitoredApps", "notificationImagesToAi",
      "notificationsEnabled", "notifyMemoText", "notionDatabaseId", "ocrEngineMode", "onDeviceModelFile", "onDeviceModelName",
      "onDeviceModelUri", "paused", "provider", "providerBaseUrl", "providerModel", "restoreAliases", "routingRules",
      "screenshotAppFilter", "screenshotApps", "screenshotFolderUris", "screenshotVision", "screenshotsEnabled", "selfHostedUrl",
      "sendSourceToTargets", "senderInTitle", "shareEnabled", "sharePackage", "shareSenderWithAi", "smsFilterMode", "smsFilterSenders",
      "smsIgnore2fa", "smsRcsEnabled", "storeMessageText", "storeScreenshotHistory", "taskMode", "taskTargets", "tasksAuthority",
      "tasksListId", "telegramApiBridgeUrl", "telegramApiConnectedUser", "telegramApiEnabled", "telegramApiId", "telegramChatId",
      "telegramDialogs", "telegramEnabled", "telegramFilterMode", "telegramPhone", "telegramTimeWindowHours", "todoistProjectId",
      "unfilteredAutoConfidence", "unfilteredTargets", "webhookBodyTemplate", "webhookUrl", "whatsappBusinessEnabled",
      "whatsappEnabled", "whatsappFilterContacts", "whatsappFilterMode", "whatsappIgnoreGroups", "whatsappPersonalEnabled",
    )

    /** Personal data get_settings leaves out: the home location, mail accounts and the phone number. */
    val HIDDEN_KEYS = setOf("homeLatitude", "homeLongitude", "homeCity", "homePostalCode", "imapAccounts", "telegramPhone", "telegramApiConnectedUser")

    fun needsApproval(key: String): Boolean = key !in DIRECT_KEYS
  }
}

private fun objectSchema(required: List<String> = emptyList(), props: JsonObjectBuilder.() -> Unit): JsonObject =
  buildJsonObject {
    put("type", "object")
    putJsonObject("properties", props)
    if (required.isNotEmpty()) put("required", buildJsonArray { required.forEach { add(JsonPrimitive(it)) } })
  }
