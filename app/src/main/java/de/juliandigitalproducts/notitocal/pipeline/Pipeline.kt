// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.pipeline

import android.content.Intent
import de.juliandigitalproducts.notitocal.NotiToCalApp
import de.juliandigitalproducts.notitocal.R
import de.juliandigitalproducts.notitocal.analysis.Analyzer
import de.juliandigitalproducts.notitocal.analysis.ConversationAggregator
import de.juliandigitalproducts.notitocal.analysis.Decision
import de.juliandigitalproducts.notitocal.analysis.DateParser
import de.juliandigitalproducts.notitocal.analysis.MeetingLinks
import de.juliandigitalproducts.notitocal.analysis.RecentMeetingLinks
import de.juliandigitalproducts.notitocal.analysis.StyleTemplates
import de.juliandigitalproducts.notitocal.analysis.TextNormalizer
import de.juliandigitalproducts.notitocal.analysis.TitleBuilder
import de.juliandigitalproducts.notitocal.data.AppSettings
import de.juliandigitalproducts.notitocal.data.HistoryPolicy
import de.juliandigitalproducts.notitocal.data.TargetType
import de.juliandigitalproducts.notitocal.data.LogEntry
import de.juliandigitalproducts.notitocal.model.Captured
import de.juliandigitalproducts.notitocal.model.Detection
import de.juliandigitalproducts.notitocal.model.Kind
import de.juliandigitalproducts.notitocal.model.SourceType
import de.juliandigitalproducts.notitocal.model.Status
import de.juliandigitalproducts.notitocal.model.Why
import de.juliandigitalproducts.notitocal.notify.Notifier
import de.juliandigitalproducts.notitocal.output.DeliveryResult
import de.juliandigitalproducts.notitocal.output.DuplicateJudge
import de.juliandigitalproducts.notitocal.output.Privacy
import de.juliandigitalproducts.notitocal.output.SourceInfo
import de.juliandigitalproducts.notitocal.output.Targets
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import de.juliandigitalproducts.notitocal.model.runSafely

/** Filter → analyse → decide → log → deliver or ask. */
class Pipeline(private val app: NotiToCalApp) {
  private val lock = Mutex()

  /**
   * Clock for the decisions that depend on the current time (an appointment already in the past, quiet hours). The
   * analysis itself uses the arrival time of the message. Tests pin it to a fixed instant.
   */
  internal var clock: java.time.Clock = java.time.Clock.systemDefaultZone()

  data class Result(val logId: Long, val detection: Detection, val decision: Decision, val note: String)

  /**
   * [userInitiated]: shared or typed by the user – always shown for confirmation, never filtered.
   * [logFiltered]: also log content that the filters drop before analysis (used by "behave like real" tests), so the
   * user can see why. Otherwise such content returns null.
   * [quiet]: part of a collected analysis – no "added" notification per entry (one summary instead).
   */
  suspend fun process(raw: Captured, userInitiated: Boolean = false, logFiltered: Boolean = false, quiet: Boolean = false): Result? {
    // C17: the analysis (a model call can take a minute) runs outside the lock, so one hanging call no longer blocks
    // every other message. The same text is never analysed twice at once ([inFlight]); the lock only guards the
    // short duplicate check + log insert.
    val key = HistoryPolicy.contentHash(TextNormalizer.normalize(raw.text))
    if (!userInitiated && !inFlight.add(key)) return null
    try {
      return processUnlocked(raw, userInitiated, logFiltered, quiet)
    } finally {
      if (!userInitiated) inFlight.remove(key)
    }
  }

  private val inFlight: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

  private suspend fun processUnlocked(raw: Captured, userInitiated: Boolean, logFiltered: Boolean, quiet: Boolean): Result? {
    val pm = app.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager
    val wakeLock = pm?.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "NotiToCal:Pipeline")
    wakeLock?.acquire(60_000L)
    try {
      val s = app.settings.current
    val c = raw.copy(text = TextNormalizer.normalize(raw.text), sender = TextNormalizer.fixEncoding(raw.sender))
    // Same text from another app (SMS + WhatsApp, notification + screenshot) counts as the same message.
    val hash = HistoryPolicy.contentHash(c.text)
    // Relative dates ("tomorrow") refer to when the message arrived, also when it is analysed hours later.
    val received = LocalDateTime.ofInstant(Instant.ofEpochMilli(c.postedAt), ZoneId.systemDefault())

    // Update conversation session thread for multi-message aggregation
    fun aggregate() = de.juliandigitalproducts.notitocal.analysis.ConversationAggregator.addMessageAndEvaluate(
      source = c.source,
      packageName = c.packageName,
      sender = c.sender,
      text = c.text,
      timestamp = c.postedAt,
      nowDateTime = received,
      s = s,
      isGroup = c.isGroup,
      history = { since ->
        // An empty app or sender would match every shared/manual entry: no history then.
        if (c.packageName.isBlank() || c.sender.isBlank()) emptyList()
        else {
          val chat = app.log.chatSince(c.packageName, c.sender, c.isGroup, since).filter { it.created < c.postedAt }
          // The thread starts after the last appointment made from this chat (also after a restart).
          val lastMade = chat.lastOrNull { it.detection.kind == Kind.EVENT && it.status in listOf(Status.ADDED, Status.PENDING, Status.PARTIAL) }
          chat.filter { lastMade == null || it.created > lastMade.created }.map {
            de.juliandigitalproducts.notitocal.analysis.ConversationAggregator.SessionMessage(it.sender, it.text, it.created)
          }
        }
      },
    )
    var earlySession: de.juliandigitalproducts.notitocal.analysis.ConversationAggregator.AggregatedSlotState? = null
    if (!userInitiated) {
      val pre = preCheck(c, s, hash)
      // A follow-up to what this chat just planned ("ach nee, lieber 20 Uhr", "doch im Café Mondschein", "wir müssen
      // das Mittagessen absagen") changes that suggestion instead of starting anew – also when it is short.
      // Messages the Telegram API fetches only take part with a meeting link (the invitation for what the chat planned).
      val remoteChat = (c.source == SourceType.TELEGRAM_API || c.source == SourceType.TELEGRAM) && MeetingLinks.find(c.text).isNotEmpty()
      if ((pre == null || pre.first == Why.TOO_SHORT) && (c.source == SourceType.NOTIFICATION || remoteChat) && c.sender.isNotBlank() && !isSelfTest(c)) {
        chatFollowUp(c, s, received, quiet)?.let { return it }
      }
      // Short answers in a chat ("ja", "14 Uhr", "der 4te") say nothing on their own but belong to the conversation:
      // they still go into its thread, and when that completes an appointment the message is processed after all.
      if (pre?.first == Why.TOO_SHORT && c.source == SourceType.NOTIFICATION && c.sender.isNotBlank() && c.text.isNotBlank()) {
        earlySession = aggregate()
      }
      if (pre != null && earlySession?.promotable != true) {
        if (!logFiltered && c.source != SourceType.VOICE_MEMO) {
          dropProcessed()
          return null
        }
        val d = Detection(Kind.NONE, engine = "filter", why = pre.first.name, whyLimit = pre.second, realDecision = Decision.IGNORE.name)
        // A filtered voice memo is listed too, but its text only with "Keep message text" on.
        val shownText = if (s.storeMessageText || logFiltered) c.text else ""
        val id = app.log.insert(c.source, c.packageName, c.appLabel, c.sender, shownText, d, Status.IGNORED, hash + ":test", fingerprintText = c.text, isGroup = c.isGroup)
        if (c.source == SourceType.VOICE_MEMO) {
          runSafely { de.juliandigitalproducts.notitocal.widget.VoiceMemosWidgetProvider.updateAll(app) }
        }
        dropProcessed()
        return Result(id, d, Decision.IGNORE, pre.first.name)
      }
    }

    // Texts typed into the app to try it out are no one's message: they stay visible for the test.
    val keepText = c.source == SourceType.MANUAL || logFiltered || isSelfTest(c)
    // "Sender in title" for every engine, then the chosen style for entries of the offline rules (a model gets it in
    // its prompt), with the message as notes only when it may be kept.
    val language = app.resources.configuration.locales[0]?.language ?: java.util.Locale.getDefault().language
    // Meeting link, topic and a deadline go on top of the notes, the link also into the place field (Erkennung 15.12.2026).
    fun styled(d: Detection, earlierLink: RecentMeetingLinks.Entry? = null) = StyleTemplates.applyToRuleEntry(
      Privacy.titleForTargets(
        MeetingLinks.enrich(withNotesHeader(d, c, s, keepText), c.text, language, withNotes = s.storeMessageText || keepText, extra = earlierLink),
        c.sender, s,
      ),
      s.eventTemplateId, s.taskTemplateId, language,
      withMessage = s.storeMessageText || keepText,
    )

    val sessionState = earlySession ?: aggregate()

    // Context for the AI only from the same chat (same person or same group of the same app), never from other chats.
    val recentChatMessages = app.log.entries.value
      .filter { ChatScope.sameChat(c.packageName, c.sender, it.packageName, it.sender, c.isGroup, it.isGroup) && it.text.isNotBlank() }
      .take(6)
      .map { it.text }

    // Only appointments of the same chat are offered to the model (and so may leave the device with a remote engine).
    val existingEvents = app.log.entries.value
      .filter { it.detection.kind == Kind.EVENT && it.status in listOf(Status.ADDED, Status.PENDING, Status.PARTIAL) }
      .filter { ChatScope.sameChat(c.packageName, c.sender, it.packageName, it.sender, c.isGroup, it.isGroup) }
      .take(10)
      .map {
        // These go into the model request: without the sender's name ("Treffen (Anna)") unless it may be shared.
        val shown = Privacy.forAi(it.detection, it.sender, s)
        de.juliandigitalproducts.notitocal.analysis.Prompt.ExistingEventContext(
          id = it.id.toString(),
          title = shown.title,
          start = it.detection.start,
          location = shown.location,
          isProvisionalDay = it.detection.isProvisionalDay,
        )
      }

    // Provisional events ("im Januar") of the same chat from the last weeks. Another member of the same group may
    // complete one, but only when the new detection is relevant to it (checked after the analysis, see [relevantTo]).
    val provisionalWindow = System.currentTimeMillis() - java.time.Duration.ofDays(PROVISIONAL_DAYS).toMillis()
    val provisionalCandidates = app.log.entries.value.filter {
      it.created >= provisionalWindow &&
      it.detection.kind == Kind.EVENT &&
      it.detection.isProvisionalDay &&
      ChatScope.sameChat(c.packageName, c.sender, it.packageName, it.sender, c.isGroup, it.isGroup)
    }
    val provisionalCandidate = provisionalCandidates.firstOrNull { ChatScope.sameSender(c.packageName, c.sender, it.packageName, it.sender) }
      ?: provisionalCandidates.firstOrNull()
    val provisionalDate = provisionalCandidate?.detection?.start?.let {
      runSafely { java.time.LocalDate.parse(it.substring(0, 10)) }.getOrNull()
    }

    // Mode-aware analysis:
    // FAST: pure algorithm (rules + regex + slot engine), 0 token cost, minimal latency
    // MEDIUM: algorithm first; if confidence >= 0.75 use rules, else trigger AI model
    // THOROUGH: full AI semantic analysis with algorithmic pre-structuring
    val rawDetection = when (s.locationRecognitionMode) {
      de.juliandigitalproducts.notitocal.data.LocationRecognitionMode.FAST -> {
        val cleanText = de.juliandigitalproducts.notitocal.analysis.RuleEngine.stripDebugAndSystemText(c.text)
        de.juliandigitalproducts.notitocal.analysis.RuleEngine.analyze(cleanText, c.sender, received, s.defaultEventMinutes, s.addressSuggestions, provisionalDate)
      }
      de.juliandigitalproducts.notitocal.data.LocationRecognitionMode.MEDIUM -> {
        val cleanText = de.juliandigitalproducts.notitocal.analysis.RuleEngine.stripDebugAndSystemText(c.text)
        val ruleResult = de.juliandigitalproducts.notitocal.analysis.RuleEngine.analyze(cleanText, c.sender, received, s.defaultEventMinutes, s.addressSuggestions, provisionalDate)
        if (ruleResult.kind != Kind.NONE && ruleResult.confidence >= 0.75) {
          ruleResult
        } else {
          app.analyzer.analyze(c, s, received, recentChatMessages, existingEvents)
        }
      }
      de.juliandigitalproducts.notitocal.data.LocationRecognitionMode.THOROUGH -> {
        app.analyzer.analyze(c, s, received, recentChatMessages, existingEvents)
      }
    }

    // Smart Patching & UPDATE_EXISTING.
    // The model may only name an event we offered it (existingEvents) – an id smuggled in through a message is ignored.
    val offeredIds = existingEvents.mapNotNull { it.id.toLongOrNull() }.toSet()
    val modelTarget = rawDetection.targetEventId?.toLongOrNull()?.takeIf { rawDetection.isUpdateExisting() && it in offeredIds }
    val provisionalTarget = if (modelTarget == null && rawDetection.kind == Kind.EVENT && !rawDetection.isProvisionalDay && rawDetection.start != null) {
      provisionalCandidates.firstOrNull { relevantTo(it, rawDetection, c) }
    } else null
    val isSmartUpdate = modelTarget != null || provisionalTarget != null
    // Blocked keywords still apply to updates.
    val updateAllowed = isSmartUpdate && Analyzer.decide(rawDetection, c.text, s, LocalDateTime.now(clock)).decision != Decision.IGNORE
    if (updateAllowed) {
      val targetId = modelTarget ?: provisionalTarget?.id
      val existingEntry = targetId?.let { app.log.get(it) }
      if (existingEntry != null) return patchExisting(existingEntry, styled(rawDetection), c, s, quiet)
    }

    // Several messages together can form an appointment ("am 14ten" + "Musterstraße 3" + "ok machen wir so").
    // Such an assembled event is only suggested (ASK), never added automatically, see below.
    // Also when the last message alone says too little to be kept ("der 4te": a day, but no appointment by itself).
    // A message with a time and place but no day of its own ("18:30 am Haupteingang") in a chat that already named the
    // day ("Mittwoch nach der Arbeit"): the conversation's day wins over the guessed "today" (Erkennungstest 03.12.2026).
    val threadDayWins = rawDetection.kind == Kind.EVENT && sessionState.dateWritten && sessionState.messageCount >= 2 &&
      sessionState.date != null && rawDetection.startDateTime()?.toLocalDate() != sessionState.date &&
      !de.juliandigitalproducts.notitocal.analysis.DateParser.parse(c.text, received).dateExplicit
    // "Thursday 4pm then, room Atlas" alone is a "Termin"; the chat said what it is ("Retro this week?").
    val threadNamesIt = rawDetection.kind == Kind.EVENT && sessionState.hasTopic && sessionState.messageCount >= 2 &&
      sessionState.dateWritten && sessionState.date == rawDetection.startDateTime()?.toLocalDate() &&
      TitleBuilder.isGenericTitle(rawDetection.title)
    val promotable = sessionState.promotable && (
      rawDetection.kind == Kind.NONE || threadDayWins || threadNamesIt ||
        (rawDetection.kind == Kind.EVENT && Analyzer.decide(styled(rawDetection), c.text, s, LocalDateTime.now(clock)).decision == Decision.IGNORE)
      )
    // Joined after a long pause on weak evidence: the local model decides whether it is still the same plan. Without
    // a model (or an answer) it stays a suggestion, as every assembled event.
    val modelCheck = if (promotable && sessionState.uncertain) localModelConfirmsThread(s, sessionState) else null
    val promoted = promotable && modelCheck != false
    val effectiveDetection = if (promoted) {
      val st = sessionState.street ?: ""
      val nr = sessionState.houseNumber ?: ""
      // A written address first, then a street, then the place one of the messages names ("im Proberaum", "at Taverna Olympia").
      val loc = sessionState.location ?: (if (st.isNotBlank()) "$st $nr".trim() else null)
        ?: rawDetection.location?.takeIf { rawDetection.kind == Kind.EVENT && it.isNotBlank() }
        ?: sessionState.planMessages.asReversed().firstNotNullOfOrNull { m ->
          de.juliandigitalproducts.notitocal.analysis.RuleEngine.extractLocation(m.text, m.sender)
        }
      val allDay = sessionState.time == null
      val fmt = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")
      val startDt = sessionState.time?.let { sessionState.date!!.atTime(it) }
      val endDt = startDt?.let { st0 ->
        sessionState.endTime?.let { e -> sessionState.date!!.atTime(e).let { if (it.isAfter(st0)) it else it.plusDays(1) } }
          ?: st0.plusMinutes((sessionState.durationMinutes ?: s.defaultEventMinutes).toLong())
      }
      Detection(
        kind = Kind.EVENT,
        // "Kino mit Anna und Tom" (more than three people: the group's name) when names may be in titles.
        title = sessionState.peopleTitle?.takeIf { s.senderInTitle } ?: sessionState.title ?: app.getString(R.string.default_meeting_title),
        // The messages that carry the plan, not only the newest one ("bin am Gate" after ten messages about the meeting).
        description = if (s.storeMessageText) sessionNotes(sessionState, s.senderInTitle) else "",
        start = startDt?.format(fmt) ?: sessionState.date.toString(),
        end = endDt?.format(fmt),
        allDay = allDay,
        location = loc,
        confidence = sessionState.confidence,
        reason = listOfNotNull(
          app.getString(R.string.conversation_reason, sessionState.messageCount),
          when {
            modelCheck == true -> "local model: same plan"
            sessionState.uncertain -> "unsure (long pause, no local model)"
            else -> null
          },
        ).joinToString(" · "),
        engine = SESSION_ENGINE,
        isEndEstimated = sessionState.isEndEstimated,
        estimationReason = sessionState.estimationReason,
      )
    } else rawDetection

    // Location lookups need the network: while offline they are postponed and done later (Deferred).
    val wantsLocation = s.locationEnrichmentEnabled && effectiveDetection.kind == Kind.EVENT
    val online = !wantsLocation || Deferred.isOnline(app)
    val detection = when {
      wantsLocation && online ->
        // An assembled event searches its place with the whole thread ("Kino" and "Marktplatz" in different messages).
        de.juliandigitalproducts.notitocal.analysis.LocationEnricher.enrich(
          app, effectiveDetection, if (promoted) sessionState.threadText else c.text, s, c.sender,
        )
      wantsLocation && de.juliandigitalproducts.notitocal.analysis.RuleEngine.fullAddress(effectiveDetection.location.orEmpty()) == null -> {
        Deferred.scheduleLocationRetry(app)
        effectiveDetection.copy(locationSource = Deferred.LOCATION_PENDING)
      }
      else -> effectiveDetection
    }
    // The invitation came before the day and time ("Zoom-Link vorab" … "heute 19:15"): its link goes into this appointment
    // when exactly one fits.
    val ownLinks = MeetingLinks.find(c.text)
    val earlierLink = if (ownLinks.isEmpty() && detection.kind == Kind.EVENT && detection.meetingUrl == null &&
      c.source != SourceType.MANUAL && !isSelfTest(c)
    ) RecentMeetingLinks.match(ChatScope.appKey(c.source, c.packageName), c.sender, c.isGroup, c.postedAt, detection) else null
    // A meeting link without a day or time of its own is only suggested: the appointment it belongs to may follow.
    val linkOnly = ownLinks.isNotEmpty() && !DateParser.parse(c.text, received).hasAnything
    val outcome = Analyzer.decide(styled(detection, earlierLink), c.text, s, LocalDateTime.now(clock))
    // An assembled event is only ever suggested; its explanation says so instead of "added automatically".
    val sessionAsk = detection.engine == SESSION_ENGINE && outcome.decision == Decision.AUTO
    var realDecision = if (sessionAsk) Decision.ASK else outcome.decision
    var why = if (sessionAsk) Why.CONVERSATION else outcome.why
    var whyValue = outcome.value
    var whyLimit = outcome.limit
    var note = outcome.note
    if (linkOnly && realDecision == Decision.AUTO) {
      realDecision = Decision.ASK
      why = Why.NO_DATE
    }

    // Same day, related content, other clock time: the end of an event, a moved appointment – or a second one.
    // Decided before the lock, because an unsure case asks the AI (that can take a while).
    // A short follow-up ("Ende der Veranstaltung 15 Uhr") is often too weak for an appointment of its own (below the
    // minimum confidence); as an end time or a move of an existing appointment it still counts.
    var possibleDuplicateOf: Long? = null
    val weakOnly = realDecision == Decision.IGNORE && why in setOf(Why.BELOW_MIN, Why.ASK_CONFIDENCE) &&
      outcome.detection.kind == Kind.EVENT && outcome.detection.hasExplicitTime()
    if ((realDecision != Decision.IGNORE || weakOnly) && c.source != SourceType.MANUAL && !isSelfTest(c)) {
      val related = app.log.classify(outcome.detection, c.text, maxOf(s.dedupeMinutes, 12 * 60), c.sender)
        ?.takeIf { !weakOnly || it.second == DuplicateJudge.Verdict.END_TIME || it.second == DuplicateJudge.Verdict.MOVED }
      if (related != null) {
        val (entry, verdict) = related
        val newStart = outcome.detection.start
        when (verdict) {
          DuplicateJudge.Verdict.END_TIME -> {
            // "Ende der Veranstaltung 15 Uhr": the new time is the end of the existing event, not a second event.
            val upd = outcome.detection.copy(title = "", start = entry.detection.start, end = newStart, location = outcome.detection.location)
            dropProcessed()
            return patchExisting(entry, upd, c, s, quiet)
          }
          DuplicateJudge.Verdict.MOVED -> return patchExisting(entry, outcome.detection.copy(end = null), c, s, quiet)
          DuplicateJudge.Verdict.UNCERTAIN -> when (
            DuplicateJudge.askAi(app, s, app.secrets, Privacy.forAi(entry.detection, entry.sender, s), Privacy.forAi(outcome.detection, c.sender, s), c.text)
          ) {
            true -> return patchExisting(entry, outcome.detection.copy(end = null), c, s, quiet)
            false -> Unit // the AI says: a second appointment
            null -> possibleDuplicateOf = entry.id // no AI: keep both, but let the user confirm the new one
          }
          DuplicateJudge.Verdict.SAME, DuplicateJudge.Verdict.DIFFERENT -> Unit // SAME is handled below, under the lock
        }
      }
    }
    if (possibleDuplicateOf != null && realDecision == Decision.AUTO) {
      realDecision = Decision.ASK
      why = Why.POSSIBLE_DUPLICATE
      whyValue = possibleDuplicateOf.toDouble()
      note = "possible duplicate of #$possibleDuplicateOf"
    }

    val (id, d, decision) = lock.withLock {
      if (realDecision != Decision.IGNORE) {
        app.log.findDuplicate(outcome.detection, c.text, maxOf(s.dedupeMinutes, 12 * 60), c.sender)?.let { dup ->
          realDecision = Decision.IGNORE
          why = Why.DUPLICATE
          whyValue = dup.id.toDouble()
          note = "duplicate of #${dup.id}"
        }
      }
      val isSelfTest = isSelfTest(c)
      val found = outcome.detection.kind in setOf(Kind.EVENT, Kind.TASK)
      val decision = when {
        isSelfTest -> if (found) Decision.ASK else Decision.IGNORE
        !userInitiated -> realDecision
        // "Test text" only shows what would happen; it never adds anything by itself.
        c.source == SourceType.MANUAL -> if (found) Decision.ASK else Decision.IGNORE
        // Shared content is added like a notification would be, and otherwise shown for confirmation.
        realDecision == Decision.AUTO -> Decision.AUTO
        found -> Decision.ASK
        else -> Decision.IGNORE
      }
      val route = Router.match(s.routingRules, outcome.detection, c.text, c.sender)
      val d = Privacy.forStorage(
        outcome.detection.copy(
          reason = listOf(outcome.detection.reason, note).filter { it.isNotBlank() }.joinToString(" · "),
          route = route?.id,
          why = why.name,
          whyValue = whyValue,
          whyLimit = whyLimit,
          realDecision = realDecision.name,
        ),
        c.text, s, keep = keepText,
      )

      val status = when (decision) {
        Decision.IGNORE -> Status.IGNORED
        else -> Status.PENDING
      }
      // "Keep message text" off: also a shared message is not stored (only the entry made from it).
      val storedText = if (s.storeMessageText || keepText) c.text else ""
      val id = app.log.insert(c.source, c.packageName, c.appLabel, c.sender, storedText, d, status, hash, fingerprintText = c.text, isGroup = c.isGroup)
      Triple(id, d, decision)
    }

    if (linkOnly && c.source != SourceType.MANUAL && !isSelfTest(c)) {
      RecentMeetingLinks.remember(
        RecentMeetingLinks.Entry(
          ChatScope.appKey(c.source, c.packageName), c.sender, c.isGroup, c.postedAt, ownLinks, MeetingLinks.topic(c.text),
          logId = id.takeIf { decision != Decision.IGNORE },
        ),
      )
    }
    if (earlierLink != null && decision != Decision.IGNORE) {
      // The suggestion made from the invitation alone is now part of this appointment.
      RecentMeetingLinks.forget(earlierLink)
      earlierLink.logId?.let { oldId -> app.log.get(oldId) }?.takeIf { it.status == Status.PENDING && it.id != id }?.let { old ->
        val reason = listOf(old.detection.reason, "merged into #$id").filter { it.isNotBlank() }.joinToString(" · ")
        app.log.update(old.id, d = old.detection.copy(reason = reason), status = Status.DISMISSED)
        runSafely { Notifier.cancel(app, old.id) }
      }
    }

    // An appointment made (or suggested) from this chat ends its conversation thread: the same messages never make a
    // second one, independently of the duplicate check.
    if (decision != Decision.IGNORE && d.kind == Kind.EVENT && c.source != SourceType.MANUAL && !isSelfTest(c)) {
      de.juliandigitalproducts.notitocal.analysis.ConversationAggregator.closeThread(c.source, c.packageName, c.sender, c.isGroup, c.postedAt)
    }

    val isSelfTest = isSelfTest(c)
    when (decision) {
      // The message goes along only when it is kept: a later confirmed entry has nothing else to send either, so
      // "Send message text" behaves the same for both (it needs "Keep message text").
      Decision.AUTO -> if (!isSelfTest) deliver(id, d, c.toSource().let { if (s.storeMessageText || keepText) it else it.copy(text = "") }, quiet = quiet)
      Decision.ASK -> if (!isSelfTest && c.source != SourceType.MANUAL && s.notifyConfirm) {
        // During quiet hours the question is not lost: one summary follows when they end.
        if (inQuietHours(s)) Deferred.scheduleQuietSummary(app, s)
        else Notifier.confirm(app, id, d, c, quiet = why == Why.LOCATION_ONLY)
      }
      Decision.IGNORE -> Unit
    }
    if (s.unfilteredTargets.isNotEmpty() && !isSelfTest && c.source != SourceType.MANUAL && d.confidence >= s.unfilteredAutoConfidence) {
      val alreadyDelivered = if (decision == Decision.AUTO) {
        val rule = Router.rule(s, d)
        Router.targets(Router.apply(s, rule), d, rule)
      } else emptySet()
      val extraUnfiltered = s.unfilteredTargets - alreadyDelivered
      if (extraUnfiltered.isNotEmpty()) {
        val src = c.toSource()
        extraUnfiltered.sortedBy { it.ordinal }.forEach { target ->
          runSafely { Targets.deliver(app, target, d, s, app.secrets, src, unfiltered = true) }
        }
      }
    }
    if (c.source == SourceType.VOICE_MEMO) {
      runSafely { de.juliandigitalproducts.notitocal.widget.VoiceMemosWidgetProvider.updateAll(app) }
    }
    dropProcessed()
    return Result(id, d, decision, note)
    } finally {
      if (wakeLock?.isHeld == true) {
        try { wakeLock.release() } catch (_: Exception) {}
      }
    }
  }

  /**
   * A message that only changes what the same chat planned a moment ago (Erkennungstest 03.12.2026):
   * - a clock time without a day of its own ("ach nee, lieber 20 Uhr", "Korrektur: erst um 20 Uhr", "в 18:00") moves the
   *   start of that suggestion or entry; a place ("doch im Café Mondschein", "at Taverna Olympia") fills in its place;
   * - a cancellation ("wir müssen das Mittagessen absagen") withdraws a suggestion that was not added yet. An entry that
   *   is already in the calendar is never removed automatically; the message then takes the normal way.
   * In a group only the person who proposed it, or a clear cancellation word, cancels; "kann nicht" of another member
   * is no cancellation of the whole plan. Null: no follow-up, the message is processed as usual.
   */
  private suspend fun chatFollowUp(c: Captured, s: AppSettings, received: LocalDateTime, quiet: Boolean): Result? {
    val text = c.text.trim()
    if (text.isBlank()) return null
    // The meeting link for what this chat just planned ("Für heute das Teammeeting ab 19:15 Uhr:" + the Zoom invitation).
    val links = MeetingLinks.find(text)
    if (links.isNotEmpty()) return meetingFollowUp(c, s, received, quiet, links)
    val wallNow = System.currentTimeMillis()
    val entry = app.log.entries.value
      .filter { it.detection.kind == Kind.EVENT && it.status in listOf(Status.PENDING, Status.ADDED, Status.PARTIAL) }
      .filter { ChatScope.sameChat(c.packageName, c.sender, it.packageName, it.sender, c.isGroup, it.isGroup) }
      .filter { wallNow - it.created in 0..ConversationAggregator.DEFAULT_WINDOW_MILLIS }
      .maxByOrNull { it.created } ?: return null
    val start = entry.detection.startDateTime() ?: return null
    if (start.toLocalDate().isBefore(received.toLocalDate())) return null
    val recent = wallNow - entry.created <= FOLLOW_UP_MILLIS
    val sameWriter = ChatScope.sameSender(c.packageName, c.sender, entry.packageName, entry.sender)
    val w = de.juliandigitalproducts.notitocal.analysis.DateParser.parse(text, received)

    // 1. Withdrawn.
    if (de.juliandigitalproducts.notitocal.analysis.RuleEngine.isCancellation(text) && !w.dateExplicit && (sameWriter || STRONG_CANCEL.containsMatchIn(text))) {
      if (entry.status != Status.PENDING) return null
      val reason = listOf(entry.detection.reason, app.getString(R.string.cancelled_in_chat)).filter { it.isNotBlank() }.joinToString(" · ")
      app.log.update(entry.id, d = entry.detection.copy(reason = reason), status = Status.DISMISSED)
      runSafely { Notifier.cancel(app, entry.id) }
      ConversationAggregator.closeThread(c.source, c.packageName, c.sender, c.isGroup, c.postedAt)
      dropProcessed()
      return Result(entry.id, entry.detection, Decision.IGNORE, "cancelled in chat")
    }
    if (!recent || w.dateExplicit) return null

    // 2. Another time and/or the place.
    val words = text.split(Regex("""\s+""")).size
    val cue = CORRECTION_CUE.containsMatchIn(text)
    val newTime = w.time?.takeIf { !w.vagueTime && w.endTime == null && (cue || sameWriter || entry.detection.allDay || !entry.detection.hasExplicitTime()) }
    val place = de.juliandigitalproducts.notitocal.analysis.RuleEngine.extractLocation(text, c.sender)
      ?.takeIf { words <= 10 && (cue || entry.detection.location.isNullOrBlank()) }
    if (newTime == null && place == null) return null
    val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")
    val upd = Detection(
      kind = Kind.EVENT,
      start = newTime?.let { start.toLocalDate().atTime(it).format(fmt) },
      location = place,
    )
    return patchExisting(entry, upd, c, s, quiet)
  }

  /**
   * A message with a meeting link (often the invitation the chat app sends on its own, right after "heute ab 19:15 Uhr:")
   * adds the link, its id and passcode and the meeting's topic to the appointment this chat planned in the last hours.
   * Only when exactly one appointment fits (same day and time when the invitation names them); otherwise null, and the
   * invitation becomes a suggestion of its own (Erkennung 15.12.2026).
   */
  private suspend fun meetingFollowUp(c: Captured, s: AppSettings, received: LocalDateTime, quiet: Boolean, links: List<MeetingLinks.Link>): Result? {
    val wallNow = System.currentTimeMillis()
    val w = DateParser.parse(c.text, received)
    val time = w.time?.takeIf { !w.vagueTime }
    val candidates = app.log.entries.value
      .filter { it.detection.kind == Kind.EVENT && it.status in listOf(Status.PENDING, Status.ADDED, Status.PARTIAL) }
      .filter { ChatScope.sameChat(ChatScope.appKey(c.source, c.packageName), c.sender, ChatScope.appKey(it.source, it.packageName), it.sender, c.isGroup, it.isGroup) }
      .filter { wallNow - it.created in 0..FOLLOW_UP_MILLIS && it.detection.meetingUrl == null }
      .filter { e ->
        val start = e.detection.startDateTime() ?: return@filter false
        !start.toLocalDate().isBefore(received.toLocalDate()) &&
          (!w.dateExplicit || start.toLocalDate() == w.date) &&
          (time == null || !e.detection.hasExplicitTime() || kotlin.math.abs(java.time.Duration.between(start.toLocalTime(), time).toMinutes()) <= 15)
      }
    val entry = candidates.singleOrNull() ?: return null
    val language = app.resources.configuration.locales[0]?.language ?: java.util.Locale.getDefault().language
    val first = links.first()
    val topic = MeetingLinks.topic(c.text)
    // A title that only says "Meeting mit Lea" gets the invitation's topic; a style's prefix ("🗓️ ") stays.
    val oldTitle = entry.detection.title
    val prefix = oldTitle.takeWhile { !it.isLetterOrDigit() }
    val newTitle = topic?.takeIf { TitleBuilder.isGenericTitle(oldTitle.removePrefix(prefix)) }?.let { prefix + it }.orEmpty()
    val upd = Detection(
      kind = Kind.EVENT,
      title = newTitle,
      location = first.url.takeIf { MeetingLinks.replaceableLocation(entry.detection.location) },
      meetingUrl = first.url,
    )
    val notes = listOfNotNull(topic?.let { MeetingLinks.topicLine(it, language) }, MeetingLinks.notesBlock(links, language)).joinToString("\n")
    return patchExisting(entry, upd, c, s, quiet, extraNotes = notes)
  }

  /**
   * Changes an already captured entry with what a new message says (other day, time, end, place) and passes the
   * change on to every target that already has the entry.
   */
  private suspend fun patchExisting(
    existingEntry: LogEntry, upd: Detection, c: Captured, s: AppSettings, quiet: Boolean,
    /** Lines to add instead of the whole message (a meeting invitation: link, id, passcode, topic). */
    extraNotes: String? = null,
  ): Result {
    val oldStart = existingEntry.detection.start
    var updatedStart = upd.start ?: oldStart
    if (updatedStart != null && oldStart != null && oldStart.contains('T') && !updatedStart.contains('T')) {
      updatedStart = "${updatedStart}T${oldStart.substringAfter('T')}"
    }

    // Without a new end time the event keeps its previous length (not the default length).
    val oldStartDt = existingEntry.detection.startDateTime()
    val oldEndDt = existingEntry.detection.endDateTime()
    val keptMinutes = if (oldStartDt != null && oldEndDt != null && oldEndDt.isAfter(oldStartDt)) {
      java.time.Duration.between(oldStartDt, oldEndDt).toMinutes()
    } else s.defaultEventMinutes.toLong()
    val updatedEnd = if (updatedStart != null && upd.end != null && upd.end.contains('T')) {
      upd.end
    } else if (updatedStart != null && updatedStart.contains('T')) {
      runSafely {
        val parsedStart = LocalDateTime.parse(updatedStart)
        parsedStart.plusMinutes(keptMinutes).format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"))
      }.getOrNull() ?: existingEntry.detection.end
    } else existingEntry.detection.end

    val updatedTitle = if (upd.title.isNotBlank() && upd.title.lowercase() !in GENERIC_TITLES) upd.title else existingEntry.detection.title
    val updatedLoc = upd.location?.takeIf { it.isNotBlank() } ?: existingEntry.detection.location
    // The message text is only kept when the user allows storing it.
    val updatedDesc = when {
      !s.storeMessageText -> existingEntry.detection.description
      extraNotes != null -> StyleTemplates.insertNotes(
        existingEntry.detection, extraNotes, s.eventTemplateId, s.taskTemplateId,
        app.resources.configuration.locales[0]?.language ?: java.util.Locale.getDefault().language,
      )
      else -> "${existingEntry.detection.description}\n\n${app.getString(R.string.update_note, c.text)}".trim()
    }

    val patchedDetection = existingEntry.detection.copy(
      title = updatedTitle,
      start = updatedStart,
      end = updatedEnd,
      allDay = if (updatedStart?.contains('T') == true) false else existingEntry.detection.allDay,
      location = updatedLoc,
      description = updatedDesc,
      meetingUrl = upd.meetingUrl ?: existingEntry.detection.meetingUrl,
      isProvisionalDay = false,
      isEndEstimated = if (upd.end != null) false else existingEntry.detection.isEndEstimated,
      actionType = "UPDATE_EXISTING",
      targetEventId = existingEntry.id.toString(),
      reason = if (s.storeMessageText) app.getString(R.string.update_reason_text, c.text.take(60)) else app.getString(R.string.update_reason),
    )

    // A styled rule entry gets its style's lines ("📍 …", "🕒 …") from the new time and place (Erkennungstest 03.12.2026).
    val language = app.resources.configuration.locales[0]?.language ?: java.util.Locale.getDefault().language
    val restyled = patchedDetection.copy(
      description = StyleTemplates.restyle(existingEntry.detection, patchedDetection, s.eventTemplateId, s.taskTemplateId, language),
    )
    app.log.update(existingEntry.id, d = restyled, status = existingEntry.status)
    if (existingEntry.status == Status.ADDED || existingEntry.status == Status.PARTIAL) {
      syncUpdate(existingEntry, restyled)
    }

    if (s.notifyOnAdd && !quiet) {
      Notifier.merged(app, existingEntry.id, restyled)
    }

    dropProcessed()
    return Result(existingEntry.id, restyled, Decision.AUTO, app.getString(R.string.update_reason))
  }

  /**
   * Passes a changed entry on to the targets that already received it: the device calendar (by event id) and every
   * target that can update ([Targets.UPDATABLE]). The others (calendar app, Google Tasks, share …) are listed in the
   * entry as "not updated", so the user knows where the old state still is.
   */
  suspend fun syncUpdate(entry: LogEntry, patched: Detection) {
    val rule = Router.rule(app.settings.current, patched)
    val s = Router.apply(app.settings.current, rule)
    val delivered = Targets.succeededTargets(entry.result).ifEmpty { Router.targets(s, patched, rule) }
    val lines = mutableListOf<String>()
    if (TargetType.DEVICE_CALENDAR in delivered) {
      val ok = runSafely {
        Targets.updateDeviceCalendar(
          app, patched, s,
          oldTitle = entry.detection.title,
          eventId = entry.detection.calendarEventId,
          oldStartMillis = entry.detection.startDateTime()?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli(),
          sender = entry.sender,
        )
      }.getOrNull()
      lines += "↻ ${TargetType.DEVICE_CALENDAR.name}: " + (if (ok?.ok == true) "updated" else ok?.message ?: "not updated")
      // The event could have been created anew (deleted by the user meanwhile): remember the new id.
      val newId = ok?.let { r -> r.intent?.data?.lastPathSegment?.toLongOrNull()?.takeIf { r.ok } }
      if (newId != null && newId != patched.calendarEventId) app.log.update(entry.id, d = patched.copy(calendarEventId = newId))
    }
    val src = SourceInfo(entry.appLabel, entry.packageName, entry.sender, entry.text, entry.source.name)
    delivered.filter { it != TargetType.DEVICE_CALENDAR }.sortedBy { it.ordinal }.forEach { t ->
      val r = Targets.update(app, t, patched, s, app.secrets, src)
      lines += "↻ ${t.name}: " + when {
        r == null -> "not updated automatically"
        r.ok -> r.message
        else -> "✗ " + r.message
      }
    }
    if (lines.isNotEmpty()) {
      val kept = entry.result.lineSequence().filterNot { it.startsWith("↻ ") }.joinToString("\n")
      app.log.update(entry.id, result = (kept + "\n" + lines.joinToString("\n")).trim())
    }
  }

  /** Filters applied before analysis; returns the reason and the setting involved. */
  /**
   * Asks the on-device model whether the messages of a thread joined after a long pause still belong to one plan.
   * True / false as answered, null without a model or a readable answer. Nothing leaves the device.
   */
  private suspend fun localModelConfirmsThread(
    s: AppSettings,
    st: de.juliandigitalproducts.notitocal.analysis.ConversationAggregator.AggregatedSlotState,
  ): Boolean? {
    if (!de.juliandigitalproducts.notitocal.analysis.OnDeviceRunner.hasModel(app, s)) return null
    return try {
      val system = "You read messages of one chat, oldest first. Do they all belong to the SAME plan to meet " +
        "(one appointment: what, when, where)? A message about something else means no. Answer only yes or no."
      val user = st.threadText.lines().filter { it.isNotBlank() }.takeLast(15).joinToString("\n") { "- " + it.take(200) }
      val raw = de.juliandigitalproducts.notitocal.analysis.OnDeviceRunner.complete(
        app, s,
        de.juliandigitalproducts.notitocal.analysis.Pseudonymizer.apply(system, s.aliases),
        de.juliandigitalproducts.notitocal.analysis.Pseudonymizer.apply(user, s.aliases),
        8,
      )
      val a = de.juliandigitalproducts.notitocal.analysis.Thinking.strip(raw).trim().lowercase()
      when {
        a.startsWith("yes") || a.startsWith("ja") -> true
        a.startsWith("no") || a.startsWith("nein") -> false
        else -> null
      }
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
      throw e
    } catch (_: Exception) {
      null
    }
  }

  private fun preCheck(c: Captured, s: AppSettings, hash: String): Pair<Why, Double?>? = when {
    s.paused -> Why.PAUSED to null
    c.packageName == app.packageName || de.juliandigitalproducts.notitocal.analysis.RuleEngine.isSelfOrDebugText(c.text) -> Why.NOTHING to null
    c.source == SourceType.NOTIFICATION && !s.notificationsEnabled -> Why.PAUSED to null
    (c.source == SourceType.SHARED_TEXT || c.source == SourceType.SHARED_IMAGE) && !s.shareEnabled -> Why.PAUSED to null
    c.text.trim().length < s.minTextLength && !(s.addressSuggestions && de.juliandigitalproducts.notitocal.analysis.RuleEngine.fullAddress(c.text) != null) -> Why.TOO_SHORT to s.minTextLength.toDouble()
    c.source == SourceType.NOTIFICATION && c.isGroup && s.ignoreGroupChats -> Why.GROUP to null
    c.sender.isNotBlank() && Analyzer.matchesAny(c.sender, s.blockedSenders) -> Why.BLOCKED_SENDER to null
    app.log.seenRecently(hash, s.dedupeMinutes, c.text) -> Why.SEEN to s.dedupeMinutes.toDouble()
    else -> null
  }

  /** Sends a detection to all configured targets of its kind. */
  /**
   * [alreadyDone]: targets that got the entry in an earlier, partly successful delivery – they are skipped (no second
   * copy), and their "✓" lines from [previousSummary] stay in the entry.
   */
  suspend fun deliver(
    logId: Long, d0: Detection, src: SourceInfo, fromUi: Boolean = false, quiet: Boolean = false,
    alreadyDone: Set<TargetType> = emptySet(), previousSummary: String = "",
  ): List<DeliveryResult> {
    // A stable id, so a later change of this entry updates the same item at CalDAV, the server and automations.
    val d = if (d0.syncUid == null) d0.copy(syncUid = java.util.UUID.randomUUID().toString()) else d0
    val rule = Router.rule(app.settings.current, d)
    val s = Router.apply(app.settings.current, rule)
    val allTargets = Router.targets(s, d, rule)
    val targets = allTargets - alreadyDone
    if (allTargets.isEmpty()) {
      app.log.update(logId, d, Status.FAILED, "no target configured")
      Notifier.failed(app, logId, d, "no target configured")
      dropProcessed()
      return emptyList()
    }
    val results = targets.sortedBy { it.ordinal }.map { Targets.deliver(app, it, d, s, app.secrets, src) }
    val ok = results.count { it.ok } + alreadyDone.count { it in allTargets }
    val total = results.size + alreadyDone.count { it in allTargets }
    val status = when {
      results.isNotEmpty() && results.all { it.skippedReadonly } && alreadyDone.isEmpty() -> Status.IGNORED
      ok == total -> Status.ADDED
      ok > 0 -> Status.PARTIAL
      else -> Status.FAILED
    }
    val keptLines = previousSummary.lineSequence()
      .filter { line -> alreadyDone.any { line.startsWith("✓ ${it.name}:") } }
      .toList()
    val summary = (keptLines + results.map { (if (it.ok) "✓ " else "✗ ") + it.target.name + ": " + it.message }).joinToString("\n")
    // Remember the created calendar event and the ids of the services, so later updates change exactly these items.
    val eventId = results.firstNotNullOfOrNull { Targets.calendarEventId(it) } ?: d.calendarEventId
    val remoteIds = d.remoteIds + results.filter { it.ok && it.remoteId != null }.associate { it.target.name to it.remoteId!! }
    app.log.update(logId, d.copy(calendarEventId = eventId, remoteIds = remoteIds), status, summary)

    results.firstOrNull { it.ok && it.target == TargetType.AI_AGENT }?.let { Notifier.agentResult(app, logId, d, it.message) }
    val interactive = results.filter { it.ok && it.intent != null && it.target.interactive }
    if (fromUi) {
      interactive.forEach { r -> runSafely { app.startActivity(r.intent!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    } else {
      interactive.forEach { r -> Notifier.openIntent(app, logId, d, r.intent!!) }
    }
    results.filter { it.skippedReadonly }.forEach { Notifier.duplicateReadonly(app, logId, d, it.message) }
    val hardFailures = results.filter { !it.ok && !it.skippedReadonly }
    if (status == Status.FAILED && hardFailures.isNotEmpty()) Notifier.failed(app, logId, d, hardFailures.first().message)
    else if (results.any { it.merged } && s.notifyOnAdd && !fromUi && !quiet) Notifier.merged(app, logId, d)
    else if (s.notifyOnAdd && !fromUi && !quiet && results.any { it.ok && !it.target.interactive }) Notifier.added(app, logId, d, results.filter { it.ok }.map { it.target })
    dropProcessed()
    return results
  }

  private fun dropProcessed() {
    app.log.dropFinalEntries(app.settings.current.deleteAfterProcessing)
  }

  /**
   * Delivers a confirmed entry. After a partly successful delivery only the failed targets are tried again; when the
   * user changed the entry meanwhile, the targets that already have it get the change as an update.
   */
  suspend fun deliverEntry(entry: LogEntry, d: Detection = entry.detection, fromUi: Boolean): List<DeliveryResult> {
    val done = if (entry.status == Status.PARTIAL) Targets.succeededTargets(entry.result) else emptySet()
    val src = SourceInfo(entry.appLabel, entry.packageName, entry.sender, entry.text, entry.source.name)
    val results = deliver(entry.id, d, src, fromUi, alreadyDone = done, previousSummary = entry.result)
    if (done.isNotEmpty() && d != entry.detection) {
      app.log.get(entry.id)?.let { fresh -> syncUpdate(fresh.copy(result = entry.result), fresh.detection) }
    }
    return results
  }

  private fun Captured.toSource() = SourceInfo(appLabel, packageName, sender, text, source.name)

  private fun inQuietHours(s: AppSettings): Boolean = Deferred.minutesUntilQuietEnd(s, LocalTime.now(clock)) != null

  /** Only real self-tests (diagnosis) – never a user message that happens to contain the test sentence. */
  private fun isSelfTest(c: Captured) =
    c.isSelfTest || c.appLabel == app.getString(R.string.diagnose_test_label) || c.appLabel == "Diagnose"

  /**
   * A new detection belongs to a provisional event of the same app when it comes from the same person, or when it is
   * about the same thing: similar title or place, or a generic title ("Treffen") in the same month.
   */
  private fun relevantTo(candidate: LogEntry, d: Detection, c: Captured): Boolean {
    if (ChatScope.sameSender(c.packageName, c.sender, candidate.packageName, candidate.sender)) return true
    val titleSim = de.juliandigitalproducts.notitocal.output.DuplicateMatcher.similarity(d.title, candidate.detection.title)
    val locSim = if (!d.location.isNullOrBlank() && !candidate.detection.location.isNullOrBlank()) {
      de.juliandigitalproducts.notitocal.output.DuplicateMatcher.locationSimilarity(d.location!!, candidate.detection.location!!)
    } else 0.0
    val generic = d.title.isBlank() || d.title.lowercase() in GENERIC_TITLES
    val sameMonth = runSafely {
      val a = java.time.LocalDate.parse(d.start!!.substring(0, 10))
      val b = java.time.LocalDate.parse(candidate.detection.start!!.substring(0, 10))
      a.year == b.year && a.month == b.month
    }.getOrDefault(false)
    // Another member of the same chat: a matching title or place. A generic title ("Treffen") alone says little,
    // so it only counts in the same month (the former rule "generic + same month" without any match is gone).
    return (titleSim >= 0.45 && (!generic || sameMonth)) || locSim >= 0.70
  }

  /**
   * Notes of an entry of the offline rules: who wrote it and through which app, a hint when the time was only guessed
   * ("heute Abend" → 19:00), then the message (Erkennung 02.12.2026). Only when the message may be kept, never for
   * texts typed into the app; the sender's name only with "Sender in title" on. An assembled event has its own notes.
   */
  private fun withNotesHeader(d: Detection, c: Captured, s: AppSettings, keepText: Boolean): Detection {
    if (d.kind == Kind.NONE || d.engine != "rules" || d.description.isBlank()) return d
    if (!(s.storeMessageText || keepText) || c.source == SourceType.MANUAL || isSelfTest(c)) return d
    val appName = c.appLabel.trim()
    val person = TitleBuilder.cleanName(c.sender.substringBefore(" @ ")).takeIf { s.senderInTitle && it.isNotBlank() }
    val from = when {
      person != null && appName.isNotBlank() -> app.getString(R.string.notes_from, person, appName)
      appName.isNotBlank() -> app.getString(R.string.notes_from_app, appName)
      else -> null
    }
    val guessed = if (d.kind == Kind.EVENT && d.reason.contains("vague time")) app.getString(R.string.notes_time_guessed) else null
    if (from == null && guessed == null) return d
    val header = listOfNotNull(guessed, from).joinToString("\n")
    return d.copy(description = header + "\n" + d.description, notesHeader = header)
  }

  /** "Aus dem Chat mit Anna und Tom (5 Nachrichten):" and the messages about the plan, each with its writer. */
  private fun sessionNotes(st: ConversationAggregator.AggregatedSlotState, withNames: Boolean): String {
    val lines = st.planMessages.mapNotNull { m ->
      val text = m.text.trim().takeIf { it.isNotBlank() } ?: return@mapNotNull null
      val who = ConversationAggregator.personOf(m.sender)?.let { TitleBuilder.cleanName(it) }?.takeIf { withNames && it.isNotBlank() }
      if (who != null) "$who: $text" else text
    }
    if (lines.isEmpty()) return ""
    val people = st.participants.takeIf { withNames && it.isNotEmpty() }?.let { ps ->
      st.chatName?.takeIf { ps.size > ConversationAggregator.MAX_NAMED_PEOPLE } ?: ps.joinToString(", ")
    }
    val head = if (people != null) app.getString(R.string.notes_chat, people, st.messageCount) else app.getString(R.string.notes_chat_anon, st.messageCount)
    return head + "\n" + lines.joinToString("\n")
  }

  companion object {
    const val SESSION_ENGINE = "session_aggregator"
    /** A correction of time or place belongs to a suggestion of the same chat only this soon after it. */
    private const val FOLLOW_UP_MILLIS = 3 * 60 * 60 * 1000L
    private val CORRECTION_CUE = Regex(
      """\b(?:lieber|doch|eher|stattdessen|korrektur|korrigier\w*|erst\s+um|schon\s+um|später|früher|ach\s+nee|rather|instead|actually|make\s+it|correction|лучше|давай|yerine)\b|改成|改到|やっぱり""",
      RegexOption.IGNORE_CASE,
    )
    private val STRONG_CANCEL = Regex(
      """\b(?:absagen|abgesagt|sagen?\s+\w+\s+ab|fällt\s+\w*\s*aus|faellt\s+aus|entfällt|cancel(?:l?ed|ling)?|called\s+off|отмен\w*|не\s+состоится|iptal)\b|取消|中止|キャンセル""",
      RegexOption.IGNORE_CASE,
    )
    private const val PROVISIONAL_DAYS = 45L
    private val GENERIC_TITLES = setOf("treffen", "termin", "meeting", "verabredung", "appointment")
  }
}
