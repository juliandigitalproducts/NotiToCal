// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.analysis

import de.juliandigitalproducts.notitocal.data.AppSettings
import de.juliandigitalproducts.notitocal.model.SourceType
import de.juliandigitalproducts.notitocal.pipeline.ChatScope
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.ConcurrentHashMap

/**
 * Aggregates chat and notification messages belonging to the same chat (one person, or one whole group: every
 * member's messages together) within [DEFAULT_WINDOW_MILLIS] (14 days) into a coherent appointment structure.
 * Once an appointment was made from the chat, the thread is closed ([closeThread]): later messages start a new one,
 * independently of the duplicate check.
 * Supports:
 * - Multi-message timespan merge (e.g. "18 Uhr am Kino" + "22 Uhr zu Ende" -> "Kino (18–22 Uhr)")
 * - Context duration estimation (Kino: 180 min, Restaurant: 120 min, Arzt: 60 min)
 * - Slot-filling, negation/correction override ("nein die 123"), affirmation confirmation, cancellation.
 * - Rebuilding a thread from the stored history after the process was killed.
 */
object ConversationAggregator {
  private const val DEFAULT_MINUTES = 60

  data class SessionMessage(
    val sender: String,
    val text: String,
    val timestamp: Long,
  )

  enum class ThreadStatus { PROPOSED, CONFIRMED, CANCELLED }

  data class AggregatedSlotState(
    var date: LocalDate? = null,
    var time: LocalTime? = null,
    var endTime: LocalTime? = null,
    var durationMinutes: Int? = null,
    var isEndEstimated: Boolean = false,
    var estimationReason: String? = null,
    var street: String? = null,
    var houseNumber: String? = null,
    /** A complete address written in the conversation (street + number + PLZ/city), if any. */
    var location: String? = null,
    var title: String? = null,
    /** True when the title comes from a venue/event keyword ("Kino", "Arzt" ...), not the generic fallback. */
    var hasTopic: Boolean = false,
    var formattedTimeSpan: String = "",
    var status: ThreadStatus = ThreadStatus.PROPOSED,
    var confidence: Double = 0.5,
    val messageCount: Int,
    /** What it is about without hours ("Kino", "Treffen"). */
    val topicTitle: String? = null,
    /** People who wrote in the thread (own messages never arrive as notifications), in order of appearance. */
    val participants: List<String> = emptyList(),
    /** The group's name for group chats. */
    val chatName: String? = null,
    /** "Kino mit Anna und Tom", or with the group's name for more than [MAX_NAMED_PEOPLE] people. */
    val peopleTitle: String? = null,
    /** All messages of the thread together (place search: "Kino" in one message, "Marktplatz" in another). */
    val threadText: String = "",
    /** The messages that carry the plan (day, time, place, what), oldest first: the notes of the event. */
    val planMessages: List<SessionMessage> = emptyList(),
    /** A message wrote the day ("morgen", "der 4te"); false when [date] is only guessed from a lone time ("14 Uhr"). */
    val dateWritten: Boolean = true,
    /** Part of the thread was joined after a long pause on weak evidence: a local model should confirm it. */
    val uncertain: Boolean = false,
    /** More than [MAX_MESSAGES_BETWEEN] other messages since the plan: it waits for a fitting question. */
    val dormant: Boolean = false,
  ) {
    /**
     * Enough evidence to suggest an event assembled from several messages: a date, a time or topic, more than one
     * message, and no cancellation. A promoted event is only ever suggested (ASK), never added automatically.
     */
    val promotable: Boolean
      // A guessed day ("14 Uhr" → today or tomorrow) never makes a suggestion: the day may still follow ("der 4te").
      get() = !dormant && status != ThreadStatus.CANCELLED && date != null && dateWritten && messageCount >= 2 && (
        (status == ThreadStatus.CONFIRMED && (time != null || hasTopic)) ||
          // Day, time and what it is about all written: enough without an explicit "ok".
          (time != null && hasTopic)
        )
  }

  /** A plan in a chat may take a while ("Kino?" on Monday, "der 4te" on Friday): two weeks. */
  const val DEFAULT_WINDOW_MILLIS = 14 * 24 * 60 * 60 * 1000L

  /** At most this many messages of a thread go into the notes of the assembled event. */
  const val MAX_NOTE_MESSAGES = 10

  /** Up to this many people are named in the title, more get the group's name. */
  const val MAX_NAMED_PEOPLE = 3

  private val sessions = ConcurrentHashMap<String, MutableList<SessionMessage>>()

  /** Per thread: messages up to this time belong to an appointment already made (see [closeThread]). */
  private val closedAt = ConcurrentHashMap<String, Long>()

  /** One thread per chat: a person, or a whole group ("Anna @ Kino-Gruppe" and "Tom @ Kino-Gruppe" together). */
  fun sessionKey(source: SourceType, packageName: String, sender: String, isGroup: Boolean = false): String {
    return "$source:$packageName:${ChatScope.chatOf(sender, isGroup).lowercase()}"
  }

  // Regex patterns for negation & correction:
  // e.g. "nein die 123", "nicht 3 sondern 123", "doch lieber 123", "falsch, 123", "ne die 123"
  val NEGATION_CORRECTION_REGEX = Regex(
    """\b(?:nein|nicht|doch\s+lieber|eher|falsch|stattdessen|doch\s+die|lieber\s+die|ne\s+die|nein\s+die|nicht\s+die)\b.*?(?:nr\.?|hausnummer|die\s+)?\s*(\d{1,4}[a-zA-Z]?)\b""",
    RegexOption.IGNORE_CASE,
  )

  // Regex patterns for affirmation & confirmation:
  // e.g. "ok machen wir so", "passt", "alles klar", "abgemacht", "super machen wir so"
  val AFFIRMATION_CONFIRMATION_REGEX = Regex(
    """\b(?:ja|jo|jap|jep|jup|klar\s+doch|na\s+klar|bin\s+dabei|wäre\s+dabei|sind\s+dabei|ich\s+komme|komme\s+mit|yes|yep|yeah|i'?m\s+in|count\s+me\s+in|ok|okay|passt|machen\s+wir(?:\s+so)?|alles\s+klar|top|abgemacht|gerne|super|gut|geht\s+klar|einverstanden|perfekt|sounds\s+good|deal|sure|agreed|perfect|great|works\s+for\s+me|see\s+you(?:\s+then)?)\b""",
    RegexOption.IGNORE_CASE,
  )

  // A declining/cancelling message ("kann nicht", "bin nicht da", "absagen") never confirms a meeting.
  val CANCEL_REGEX = Regex(
    """\b(?:kann\s+(?:ich\s+)?nicht|bin\s+(?:da\s+)?nicht\s+da|nicht\s+da|keine\s+zeit|absagen|abgesagt|fällt\s+aus|faellt\s+aus|klappt\s+nicht|geht\s+nicht|can'?t\s+make\s+it|cannot\s+make\s+it|won'?t\s+make\s+it|can'?t\s+come|not\s+able\s+to\s+(?:come|make\s+it)|no\s+time|called\s+off|cancel(?:l?ed)?)\b""",
    RegexOption.IGNORE_CASE,
  )

  // Street address pattern with optional prefix and house number:
  val STREET_PATTERN = Regex(
    """\b(?:(?:an\s+der|in\s+der|auf\s+der|am|im|bei)\s+)?((?:[A-ZÄÖÜ][a-zäöüß\-]+\s+){0,3}[A-ZÄÖÜa-zäöüß\-]+(?:straße|strasse|str\.|weg|platz|allee|gasse|ring|chaussee|damm|ufer|pfad|zeile|street|road|avenue|lane|drive|boulevard))\s*(\d{1,4}[a-zA-Z]?)?""",
    RegexOption.IGNORE_CASE,
  )


  /**
   * Adds a message to its thread and evaluates the thread. [history] is asked for stored messages of the same
   * thread since a cutoff when the in-memory thread is empty (e.g. after the process was killed).
   */
  @Synchronized
  fun addMessageAndEvaluate(
    source: SourceType,
    packageName: String,
    sender: String,
    text: String,
    timestamp: Long = System.currentTimeMillis(),
    windowMillis: Long = DEFAULT_WINDOW_MILLIS,
    nowDateTime: LocalDateTime = LocalDateTime.now(),
    s: AppSettings,
    history: ((since: Long) -> List<SessionMessage>)? = null,
    isGroup: Boolean = false,
  ): AggregatedSlotState {
    val key = sessionKey(source, packageName, sender, isGroup)
    val cutoff = maxOf(timestamp - windowMillis, (closedAt[key] ?: Long.MIN_VALUE) + 1)
    // Threads that went quiet are dropped so the map does not grow forever.
    sessions.entries.removeIf { (k, v) -> k != key && v.all { it.timestamp < timestamp - windowMillis } }
    closedAt.entries.removeIf { (_, at) -> at < timestamp - windowMillis }
    val list = sessions.computeIfAbsent(key) { mutableListOf() }

    if (list.isEmpty() && history != null) {
      runCatching { history(cutoff) }.getOrNull()
        ?.filter { it.timestamp in cutoff until timestamp && it.text.isNotBlank() }
        ?.sortedBy { it.timestamp }
        ?.let { list.addAll(it) }
    }

    list.removeAll { it.timestamp < cutoff }
    list.add(SessionMessage(sender, text, timestamp))

    return evaluateThread(list, nowDateTime, s, sender)
  }

  /**
   * An appointment was made from this chat: the thread ends here, so its messages never make a second one (also not
   * after the process was restarted: the pipeline then starts the history after that appointment).
   */
  @Synchronized
  fun closeThread(source: SourceType, packageName: String, sender: String, isGroup: Boolean, at: Long) {
    val key = sessionKey(source, packageName, sender, isGroup)
    sessions.remove(key)
    closedAt[key] = maxOf(at, closedAt[key] ?: Long.MIN_VALUE)
  }

  /** Person part of a stored sender ("Anna @ Kino-Gruppe" → "Anna"); a group title alone is no person. */
  internal fun personOf(sender: String): String? {
    val i = sender.indexOf(" @ ")
    val p = if (i >= 0) sender.substring(0, i) else sender
    return p.trim().ifBlank { null }
  }

  /** "Kino mit Anna", "Kino mit Anna und Tom", "Kino mit Anna, Tom und Lea", more than three: "Kino mit Kino-Gruppe". */
  internal fun peopleTitle(lang: TextLang, topic: String, people: List<String>, chatName: String?): String? {
    if (people.isEmpty()) return null
    val with = if (lang == TextLang.DE) "mit" else "with"
    val and = if (lang == TextLang.DE) "und" else "and"
    val who = when {
      people.size > MAX_NAMED_PEOPLE -> chatName ?: return "$topic $with ${people.take(MAX_NAMED_PEOPLE).joinToString(", ")} …"
      people.size == 1 -> people[0]
      else -> people.dropLast(1).joinToString(", ") + " $and " + people.last()
    }
    return "$topic $with $who"
  }

  /** Question and answer belong together only this close: a longer pause needs a message about the plan itself. */
  const val CONTEXT_GAP_MILLIS = 3 * 60 * 60 * 1000L

  /** Words that talk about meeting up, so a message after a long pause still continues the plan. */
  private val PLAN_WORDS = Regex(
    """\b(?:treffen|treffpunkt|termin|verabred\w*|wann|uhrzeit|datum|meet(?:ing)?|when|where|what\s+time|date|plan(?:en)?|kino\w*)\b""",
    RegexOption.IGNORE_CASE,
  )

  /** The message is about the plan: what (cinema …), when (a day or a clock time), where (a street, square, address). */
  internal fun aboutThePlan(text: String, now: LocalDateTime): Boolean {
    if (Activity.find(text) != null || PLAN_WORDS.containsMatchIn(text)) return true
    if (STREET_PATTERN.containsMatchIn(text) || RuleEngine.fullAddress(text) != null) return true
    val w = DateParser.parse(text, now)
    return w.dateExplicit || (w.time != null && !w.vagueTime)
  }

  /** More messages in between than this, and an old plan only comes back with a fitting question and its answer. */
  const val MAX_MESSAGES_BETWEEN = 10

  /** A question about the plan's open points: when, where, what time, which day. */
  private val PLAN_QUESTION = Regex(
    """\b(?:wann|wo|um\s+wie\s*viel|uhrzeit|datum|welche[nrs]?\s+tag|treffpunkt|when|where|what\s+time|which\s+day)\b""",
    RegexOption.IGNORE_CASE,
  )

  /**
   * The messages of the current plan; [uncertain] when a part was joined on weak evidence (then ask a model);
   * [dormant] when more than [MAX_MESSAGES_BETWEEN] other messages followed the plan (it waits for a fitting question).
   */
  data class Chain(val messages: List<SessionMessage>, val uncertain: Boolean, val dormant: Boolean = false)

  /**
   * The messages that still belong to the current plan:
   * - Within [CONTEXT_GAP_MILLIS] a message continues the conversation ("Kino?" – "ja", "wann?" – "14 Uhr"), as long
   *   as at most [MAX_MESSAGES_BETWEEN] messages came since the last one about the plan.
   * - After a longer pause only a message about the plan continues it ("Marktplatz", "der 4te"); anything else is
   *   left out, so "wie alt ist dein Handy?" – "6" is never read as a time of the plan.
   * - After more than [MAX_MESSAGES_BETWEEN] other messages the plan rests: it only comes back (within the 14 days)
   *   with a question that fits it ("wann gehen wir ins Kino?") answered right away. Another message about meeting
   *   starts a new plan instead.
   * Joining after a long pause without a strong sign (the same topic or a written day) is [Chain.uncertain].
   */
  internal fun coherentChain(messages: List<SessionMessage>, now: LocalDateTime): Chain {
    val sorted = messages.sortedBy { it.timestamp }
    val newest = sorted.lastOrNull()?.timestamp ?: return Chain(emptyList(), false)
    fun nowOf(m: SessionMessage) = now.minusSeconds(((newest - m.timestamp) / 1000).coerceAtLeast(0))
    var core = mutableListOf<SessionMessage>()
    val tail = mutableListOf<SessionMessage>() // other messages close after the last one about the plan
    var since = 0 // messages since the last one about the plan
    var uncertain = false
    sorted.forEachIndexed { idx, m ->
      if (core.isEmpty()) { core.add(m); return@forEachIndexed }
      val last = tail.lastOrNull() ?: core.last()
      val plan = aboutThePlan(m.text, nowOf(m))
      val near = m.timestamp - last.timestamp <= CONTEXT_GAP_MILLIS
      val topic = core.firstNotNullOfOrNull { Activity.find(it.text) }
      fun join() { core.addAll(tail); tail.clear(); core.add(m); since = 0 }
      when {
        since <= MAX_MESSAGES_BETWEEN && plan -> {
          if (!near) {
            val strong = (topic != null && Activity.find(m.text) == topic) || DateParser.parse(m.text, nowOf(m)).dateExplicit
            if (!strong) uncertain = true
          }
          join()
        }
        since <= MAX_MESSAGES_BETWEEN && near -> { tail.add(m); since++ }
        // A long pause and something else: left out.
        since <= MAX_MESSAGES_BETWEEN -> since++
        // The plan rests. A fitting question answered right away brings it back.
        plan && PLAN_QUESTION.containsMatchIn(m.text) && sorted.getOrNull(idx + 1)?.let { next ->
          next.timestamp - m.timestamp <= CONTEXT_GAP_MILLIS &&
            (aboutThePlan(next.text, nowOf(next)) || AFFIRMATION_CONFIRMATION_REGEX.containsMatchIn(next.text))
        } == true -> {
          if (topic == null || Activity.find(m.text) != topic) uncertain = true
          tail.clear()
          join()
        }
        // Another message about meeting: a new plan begins here.
        plan -> { core = mutableListOf(m); tail.clear(); since = 0; uncertain = false }
        else -> { tail.clear(); since++ }
      }
    }
    val dormant = since > MAX_MESSAGES_BETWEEN
    return Chain(if (dormant) core else core + tail, uncertain, dormant)
  }

  internal fun coherent(messages: List<SessionMessage>, now: LocalDateTime): List<SessionMessage> = coherentChain(messages, now).messages

  fun evaluateThread(
    allMessages: List<SessionMessage>,
    nowDateTime: LocalDateTime,
    @Suppress("UNUSED_PARAMETER") s: AppSettings,
    @Suppress("UNUSED_PARAMETER") chatSender: String = "",
  ): AggregatedSlotState {
    val chain = coherentChain(allMessages, nowDateTime)
    val messages = chain.messages
    var date: LocalDate? = null
    // A date guessed from a lone time ("14 Uhr" → today or tomorrow) only counts when no message writes a day.
    var inferredDate: LocalDate? = null
    var dayOfMonth: Int? = null
    var startTime: LocalTime? = null
    var vagueStart = false
    var endTime: LocalTime? = null
    var durationMinutes: Int? = null
    var isEndEstimated = false
    var estimationReason: String? = null

    var street: String? = null
    var houseNumber: String? = null

    var status = ThreadStatus.PROPOSED
    var confidence = 0.5
    var hasConfirmation = false
    var topic: Activity? = null
    var hasTopic = false

    val combinedText = messages.joinToString(" ") { it.text }
    // Titles follow the language of the chat (German and English are recognised side by side).
    val lang = TextLang.of(combinedText)
    // Relative words ("morgen") refer to when each message was written, not to the newest message.
    val newest = messages.maxOfOrNull { it.timestamp } ?: 0L

    for (msg in messages) {
      val text = msg.text
      val msgNow = nowDateTime.minusSeconds(((newest - msg.timestamp) / 1000).coerceAtLeast(0))

      // 1. Check Date / Start Time
      val whenParsed = DateParser.parse(text, msgNow)
      if (whenParsed.date != null && whenParsed.dateExplicit) {
        date = whenParsed.date
        dayOfMonth = whenParsed.dayOfMonth
        confidence = maxOf(confidence, 0.72)
      } else if (whenParsed.date != null) {
        inferredDate = whenParsed.date
      }
      // The newest clock time wins ("14 Uhr" … "doch lieber 15 Uhr"), except an end ("bis 22 Uhr zu Ende") and a
      // vague hint ("abends") after a written time.
      val endCue = TimeCues.end(text) != null && TimeCues.span(text) == null
      if (whenParsed.time != null && !endCue && (startTime == null || !whenParsed.vagueTime || vagueStart)) {
        startTime = whenParsed.time
        vagueStart = whenParsed.vagueTime
        confidence = maxOf(confidence, 0.78)
      }

      // 2. A time span in one message ("18-22 Uhr", "6 to 10 pm")
      TimeCues.span(text)?.let { (start, end) ->
        startTime = start
        endTime = end
        confidence = maxOf(confidence, 0.85)
      }

      // 3. An end time in a later message ("Sollte so 22 Uhr zu Ende sein", "should be over by 10 pm")
      if (endTime == null) {
        TimeCues.end(text)?.let {
          endTime = it
          confidence = maxOf(confidence, 0.85)
        }
      }

      // 4. Check Street & House number
      val streetMatch = STREET_PATTERN.find(text)
      if (streetMatch != null) {
        street = streetMatch.groupValues[1].trim()
        val num = streetMatch.groupValues[2].trim()
        if (num.isNotBlank()) {
          houseNumber = num
        }
        confidence = maxOf(confidence, 0.75)
      }

      // 5. Negation & Correction Override: e.g. "nein die 123"
      val negationMatch = NEGATION_CORRECTION_REGEX.find(text)
      if (negationMatch != null) {
        val correctedNum = negationMatch.groupValues[1].trim()
        if (correctedNum.isNotBlank()) {
          houseNumber = correctedNum
          confidence = maxOf(confidence, 0.82)
        }
      }

      // 6. Cancellation beats confirmation; a later confirmation re-opens the thread.
      if (CANCEL_REGEX.containsMatchIn(text)) {
        hasConfirmation = false
        status = ThreadStatus.CANCELLED
      } else if (AFFIRMATION_CONFIRMATION_REGEX.containsMatchIn(text)) {
        hasConfirmation = true
        status = ThreadStatus.CONFIRMED
        confidence = maxOf(confidence, 0.90)
      }

      // 7. What it is about ("Kino", "dinner", "Arzt", "meeting" …)
      Activity.find(text)?.let {
        topic = it
        hasTopic = true
      }
    }

    val dateWritten = date != null
    if (date == null) date = inferredDate
    // "der 4te" + "14 Uhr" on the 4th at 14:01: that 4th is over, the next one is meant (4 January after 4 December).
    val dom = dayOfMonth
    val st = startTime
    if (dom != null && date != null && st != null && !date!!.atTime(st).isAfter(nowDateTime)) {
      date = DateParser.nextDayOfMonth(date!!, dom)
    }

    // Process Timespan / Duration
    var formattedTimeSpan = ""
    val start = startTime
    if (start != null) {
      val writtenEnd = endTime
      if (writtenEnd != null) {
        durationMinutes = Duration.between(start, writtenEnd).toMinutes().toInt().let { if (it <= 0) it + 24 * 60 else it }
        isEndEstimated = false
        estimationReason = Wording.endFromFollowUp()
        formattedTimeSpan = Wording.span(lang, start, writtenEnd)
      } else {
        val minutes = Activity.typicalMinutes(combinedText) ?: DEFAULT_MINUTES
        val estimatedEnd = start.plusMinutes(minutes.toLong())
        durationMinutes = minutes
        endTime = estimatedEnd
        isEndEstimated = true
        estimationReason = Wording.estimated(minutes, topic)
        formattedTimeSpan = Wording.span(lang, start, estimatedEnd)
      }
    }

    // Only a written address counts; no venue names are invented.
    val resolvedLocation = RuleEngine.fullAddress(combinedText)

    // The very high confidence needs a confirmed date AND a time; a date alone stays a suggestion.
    if (hasConfirmation && date != null && startTime != null) {
      confidence = maxOf(confidence, 0.95)
    }
    if (status == ThreadStatus.CANCELLED) confidence = minOf(confidence, 0.4)

    // Without a topic it is a get-together. Cinema and get-togethers carry their hours: "Kino (18–22 Uhr)".
    // A more specific occasion of the chat ("Probe", "Weihnachtsmarkt", "Brunch") names it better than a general
    // activity ("Treffen", "Essen", "Termin") – Erkennungstest 03.12.2026.
    val specific = messages.firstNotNullOfOrNull { RuleEngine.topicWord(it.text) }
    if (specific != null) hasTopic = true
    val activity = topic ?: Activity.GET_TOGETHER
    val title = if (specific != null && (topic == null || topic in setOf(Activity.MEAL, Activity.GET_TOGETHER, Activity.APPOINTMENT))) specific else activity.title(lang)
    val spanStart = startTime
    val spanEnd = endTime
    val finalTitle = if (spanStart != null && spanEnd != null && title == activity.title(lang) && activity in setOf(Activity.CINEMA, Activity.GET_TOGETHER)) {
      Wording.titleWithHours(lang, title, spanStart, spanEnd)
    } else {
      title
    }

    val chatName = messages.firstNotNullOfOrNull { m -> m.sender.indexOf(" @ ").takeIf { it >= 0 }?.let { m.sender.substring(it + 3).trim() } }
    // First names without emoji: "Kino mit Anna und Tom", not "Kino mit Anna❤️ und Tom Becker".
    val participants = messages.mapNotNull { personOf(it.sender) }.filter { it != chatName }
      .map { TitleBuilder.firstName(it) ?: TitleBuilder.cleanName(it) }.filter { it.isNotBlank() }.distinct()

    return AggregatedSlotState(
      topicTitle = title,
      participants = participants,
      chatName = chatName,
      peopleTitle = peopleTitle(lang, title, participants, chatName),
      threadText = messages.joinToString("\n") { it.text },
      planMessages = messages.filter { aboutThePlan(it.text, nowDateTime) }.ifEmpty { messages }.takeLast(MAX_NOTE_MESSAGES),
      dateWritten = dateWritten,
      uncertain = chain.uncertain,
      dormant = chain.dormant,
      date = date,
      time = startTime,
      endTime = endTime,
      durationMinutes = durationMinutes,
      isEndEstimated = isEndEstimated,
      estimationReason = estimationReason,
      street = street,
      houseNumber = houseNumber,
      location = resolvedLocation,
      title = finalTitle,
      hasTopic = hasTopic,
      formattedTimeSpan = formattedTimeSpan,
      status = status,
      confidence = confidence,
      messageCount = messages.size,
    )
  }

  @Synchronized
  fun clearSession(source: SourceType, packageName: String, sender: String, isGroup: Boolean = false) {
    sessions.remove(sessionKey(source, packageName, sender, isGroup))
  }

  @Synchronized
  fun clearAll() {
    sessions.clear()
    closedAt.clear()
  }
}
