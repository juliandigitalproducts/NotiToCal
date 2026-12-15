// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.analysis

import de.juliandigitalproducts.notitocal.model.Detection
import de.juliandigitalproducts.notitocal.model.Kind
import de.juliandigitalproducts.notitocal.places.PlaceText
import de.juliandigitalproducts.notitocal.pipeline.ChatScope
import java.time.LocalDate
import java.time.LocalTime

/**
 * Links to online meetings (Zoom, Teams, Google Meet, Jitsi, Webex, GoTo, Whereby, BigBlueButton, Skype, …) with the
 * meeting id and passcode written next to them (Erkennung 15.12.2026: a Zoom invitation in the chat never reached the
 * calendar entry). The link goes into the place field and, with the topic of the meeting, on top of the notes.
 */
object MeetingLinks {

  data class Link(
    /** Display name of the service ("Zoom", "Microsoft Teams", …). */
    val provider: String,
    val url: String,
    val meetingId: String? = null,
    val passcode: String? = null,
  )

  private const val TAIL = """[^\s<>"'\u00A0]+"""

  private data class Provider(val name: String, val regex: Regex)

  private fun provider(name: String, pattern: String) = Provider(name, Regex(pattern, RegexOption.IGNORE_CASE))

  // Most specific first: a generic "meet.<host>" link is only taken when no known service matched it.
  private val PROVIDERS = listOf(
    provider("Zoom", """(?:https?://)?(?:[\w-]+\.)*zoom(?:gov)?\.(?:us|com|de)/(?:j|my|w|s|wc/join|meeting/register)/$TAIL"""),
    provider("Microsoft Teams", """(?:https?://)?teams\.(?:microsoft|live)\.com/(?:l/meetup-join|meet|dl/launcher)/$TAIL"""),
    provider("Google Meet", """(?:https?://)?meet\.google\.com/[a-z]{3}-[a-z]{4}-[a-z]{3}(?:\?$TAIL)?"""),
    provider("Webex", """(?:https?://)?(?:[\w-]+\.)*webex\.com/$TAIL"""),
    provider("GoTo Meeting", """(?:https?://)?(?:[\w-]+\.)*(?:gotomeeting\.com|gotomeet\.me|goto\.com/meeting|meet\.goto\.com)/?$TAIL"""),
    provider("Whereby", """(?:https?://)?(?:[\w-]+\.)?whereby\.com/$TAIL"""),
    provider("Jitsi", """(?:https?://)?(?:meet\.jit\.si|8x8\.vc|(?:[\w-]+\.)*jitsi(?:\.[\w-]+)+)/$TAIL"""),
    provider("BigBlueButton", """(?:https?://)?(?:bbb\d*(?:\.[\w-]+)+|(?:[\w-]+\.)*bigbluebutton(?:\.[\w-]+)+)/$TAIL|(?:https?://)?(?:[\w-]+\.)+[a-z]{2,}/b/[a-z0-9]{3,}-[a-z0-9]{3,}-[a-z0-9]{3,}(?:/$TAIL)?"""),
    provider("Skype", """(?:https?://)?join\.skype\.com/$TAIL"""),
    provider("Signal", """https?://signal\.link/call/$TAIL"""),
    provider("WhatsApp", """https?://call\.whatsapp\.com/(?:voice|video)/$TAIL"""),
    provider("Discord", """https?://discord\.(?:gg|com/invite)/$TAIL"""),
    provider("Online-Meeting", """https?://meet\.(?:[\w-]+\.)+[a-z]{2,}/$TAIL"""),
  )

  private val ID = Regex(
    """(?:meeting[\s-]?id|besprechungs[\s-]?id|konferenz[\s-]?id|sitzungs[\s-]?id|meeting[\s-]?(?:number|nummer)|webinar[\s-]?id|zugangs[\s-]?nummer)\s*[:#]?\s*(\d[\d ]{5,18}\d)""",
    RegexOption.IGNORE_CASE,
  )
  private val PASSCODE = Regex(
    """(?:kenncode|passcode|password|passwort|kennwort|zugangscode|meeting[\s-]?(?:code|pin)|pin)\s*[:=]\s*([\p{L}\p{N}._@$!*#+-]{3,32})""",
    RegexOption.IGNORE_CASE,
  )
  private val ZOOM_ID_IN_URL = Regex("""zoom(?:gov)?\.(?:us|com|de)/(?:j|w|s)/(\d{9,12})""", RegexOption.IGNORE_CASE)
  /** Zoom's second link of the same meeting (a second join link with a notes flag): the same meeting with a notes flag. */
  private val ZOOM_NOTES_PARAM = Regex("""[?&]mynotes=on\b""", RegexOption.IGNORE_CASE)

  /** All meeting links in [text], one per meeting, in the order written. */
  fun find(text: String): List<Link> {
    if (text.isBlank()) return emptyList()
    val hits = mutableListOf<Pair<IntRange, Link>>()
    for (p in PROVIDERS) {
      for (m in p.regex.findAll(text)) {
        if (hits.any { (r, _) -> r.first <= m.range.last && m.range.first <= r.last }) continue
        val url = clean(m.value)
        if (url.length < 12) continue
        hits += m.range to Link(p.name, url)
      }
    }
    if (hits.isEmpty()) return emptyList()
    val ordered = hits.sortedBy { it.first.first }.map { it.second }
    val unique = LinkedHashMap<String, Link>()
    for (l in ordered) {
      val key = key(l)
      val old = unique[key]
      // Zoom writes the same meeting twice: keep the plain join link, not the one with "mynotes=on".
      if (old == null || (ZOOM_NOTES_PARAM.containsMatchIn(old.url) && !ZOOM_NOTES_PARAM.containsMatchIn(l.url))) unique[key] = l
    }
    val id = ID.find(text)?.groupValues?.get(1)?.trim()?.replace(Regex("""\s+"""), " ")
    val pass = PASSCODE.find(text)?.groupValues?.get(1)?.trim()
    val links = unique.values.toList()
    // Id and passcode belong to the meeting when there is only one (a list of several links has its own per link).
    return if (links.size == 1) {
      val l = links.first()
      listOf(l.copy(meetingId = id ?: zoomId(l.url), passcode = pass))
    } else links.map { it.copy(meetingId = zoomId(it.url)) }
  }

  fun primary(text: String): Link? = find(text).firstOrNull()

  private val ANY_URL = Regex("""(?:https?://|www\.)\S+""", RegexOption.IGNORE_CASE)

  /** [text] with every web and meeting link replaced by spaces of the same length (positions stay valid). */
  fun blankLinks(text: String): String {
    var t = ANY_URL.replace(text) { m -> " ".repeat(m.value.length) }
    for (p in PROVIDERS) t = p.regex.replace(t) { m -> " ".repeat(m.value.length) }
    return t
  }

  private fun clean(raw: String): String {
    var u = raw.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}', '»', '«', '“', '”', '"', '\'', '>')
    u = ZOOM_NOTES_PARAM.replace(u) { m -> if (m.value.startsWith("?")) "?" else "" }.removeSuffix("?").replace("?&", "?")
    if (!u.startsWith("http", ignoreCase = true)) u = "https://$u"
    return u
  }

  private fun key(l: Link): String {
    zoomId(l.url)?.let { return "zoom:" + it.replace(" ", "") }
    return l.url.lowercase().substringBefore('#').removeSuffix("/")
  }

  private fun zoomId(url: String): String? = ZOOM_ID_IN_URL.find(url)?.groupValues?.get(1)?.let { d ->
    // Zoom writes ids as "881 0453 1592".
    if (d.length == 11) "${d.substring(0, 3)} ${d.substring(3, 7)} ${d.substring(7)}" else d
  }

  /** Whether [location] may be replaced by the meeting link: empty, a meeting word ("Zoom", "online") or a link. */
  fun replaceableLocation(location: String?): Boolean =
    location.isNullOrBlank() || PlaceText.isOnlinePlace(location) || PlaceText.isNonMapLink(location)

  // ---- Topic and description ---------------------------------------------------------------------------------------

  private val TOPIC_LINE = Regex(
    """(?im)^\s*(?:thema|topic|meeting[\s-]?thema|betreff|subject|titel|title|agenda[\s-]?titel)\s*:\s*(.{3,120}?)\s*$""",
  )
  private val ABOUT = Regex(
    """(?i)(?:\bes\s+geht\s+um|\bgeht\s+es\s+um|\bworum\s+es\s+geht\s*:?|\bthema(?:\s+ist)?\s*:|\bagenda\s*:|\btagesordnung\s*:|\binhalt\s*:|\bit'?s\s+about|\bwe(?:'ll|\s+will)\s+(?:talk|discuss)\s+(?:about)?|\bwir\s+(?:sprechen|reden)\s+über|\bbesprechen\s+wir|\btopic\s*:)\s*([^\n.!?]{3,140})""",
  )

  /** The topic line of an invitation ("Thema: Projektbesprechung", "Topic: Sprint review"), or null. */
  fun topic(text: String): String? = TOPIC_LINE.find(text)?.groupValues?.get(1)
    ?.trim(' ', '"', '“', '”', '„', '\'', '.', ',')
    ?.takeIf { t -> t.isNotBlank() && t.any { it.isLetter() } && !t.contains("://") }

  /** What the message says the appointment is about ("es geht um die Planung der Weihnachtsfeier"), or null. */
  fun about(text: String): String? {
    topic(text)?.let { return it }
    val m = ABOUT.find(text) ?: return null
    return m.groupValues[1].trim(' ', ',', ';', ':', '-', '–').takeIf { t -> t.length >= 3 && t.any { it.isLetter() } && !t.contains("://") }
  }

  /** Whether [text] reads like an invitation to an online meeting (a meeting link is in it). */
  fun isInvitation(text: String): Boolean = find(text).isNotEmpty()

  // ---- Notes -------------------------------------------------------------------------------------------------------

  private data class Labels(val topic: String, val id: String, val passcode: String)

  private fun labels(language: String) = when (language.lowercase().take(2)) {
    "de" -> Labels("Thema", "Meeting-ID", "Kenncode")
    "fr" -> Labels("Sujet", "ID de réunion", "Code secret")
    "es" -> Labels("Tema", "ID de reunión", "Código de acceso")
    "it" -> Labels("Argomento", "ID riunione", "Passcode")
    "pt" -> Labels("Tópico", "ID da reunião", "Senha")
    "pl" -> Labels("Temat", "Identyfikator spotkania", "Kod dostępu")
    else -> Labels("Topic", "Meeting ID", "Passcode")
  }

  /** The lines for the notes: "🔗 Zoom: <link>" and "Meeting-ID: … · Kenncode: …" per meeting. */
  fun notesBlock(links: List<Link>, language: String): String {
    val l = labels(language)
    return links.joinToString("\n") { link ->
      val details = listOfNotNull(link.meetingId?.let { "${l.id}: $it" }, link.passcode?.let { "${l.passcode}: $it" })
      (listOf("🔗 ${link.provider}: ${link.url}") + listOfNotNull(details.takeIf { it.isNotEmpty() }?.joinToString(" · "))).joinToString("\n")
    }
  }

  fun topicLine(topic: String, language: String) = "${labels(language).topic}: $topic"

  /**
   * [d] with what [text] says beyond day, time and place: the meeting link in the place field (unless a real place is
   * named) and on top of the notes, the topic above it and a deadline that is no appointment day ("Anmeldeschluss:
   * 20.12.2026") below it. [extra] is a meeting link sent earlier in the same chat. [withNotes]: the notes may carry
   * parts of the message ("Keep message text"); without it only the place field gets the link.
   */
  fun enrich(d: Detection, text: String, language: String, withNotes: Boolean, extra: RecentMeetingLinks.Entry? = null): Detection {
    if (d.kind != Kind.EVENT) return d
    val links = find(text).ifEmpty { extra?.links.orEmpty() }
    val topic = (if (links.isNotEmpty()) topic(text) ?: extra?.topic else null) ?: about(text)
    val deadline = DateParser.asideDeadline(text)?.takeIf { (day, _) -> d.startDateTime()?.toLocalDate() != day }?.second
    if (links.isEmpty() && topic == null && deadline == null) return d
    val first = links.firstOrNull()
    val location = if (first != null && replaceableLocation(d.location)) first.url else d.location
    if (!withNotes) return d.copy(location = location, meetingUrl = first?.url ?: d.meetingUrl)
    val desc = d.description
    val top = buildList {
      topic?.let { t -> topicLine(t, language).takeIf { line -> !desc.contains(line) }?.let { add(it) } }
      links.filter { !desc.contains("🔗 ${it.provider}: ${it.url}") }.takeIf { it.isNotEmpty() }?.let { add(notesBlock(it, language)) }
      deadline?.takeIf { !desc.contains(it) }?.let { add(it) }
    }
    if (top.isEmpty()) return d.copy(location = location, meetingUrl = first?.url ?: d.meetingUrl)
    return d.copy(
      location = location,
      meetingUrl = first?.url ?: d.meetingUrl,
      description = (top + listOf(desc)).filter { it.isNotBlank() }.joinToString("\n"),
    )
  }
}

/**
 * Meeting links of the last hours per chat, kept in memory only: when the invitation comes first and the day and time
 * follow in another message ("Zoom-Link vorab" … "Treffen heute 19:15"), the appointment still gets its link.
 */
object RecentMeetingLinks {
  const val WINDOW_MILLIS = 3 * 60 * 60 * 1000L

  data class Entry(
    val packageName: String,
    val sender: String,
    val isGroup: Boolean,
    val postedAt: Long,
    val links: List<MeetingLinks.Link>,
    val topic: String?,
    /** Day and time the invitation itself names, if any. */
    val date: LocalDate? = null,
    val time: LocalTime? = null,
    /** The suggestion made from the invitation alone (dismissed once the link moved into the real appointment). */
    val logId: Long? = null,
  )

  private val entries = mutableListOf<Entry>()

  @Synchronized fun remember(e: Entry) {
    entries.removeAll { it.postedAt < e.postedAt - WINDOW_MILLIS || (sameChat(it, e.packageName, e.sender, e.isGroup) && it.links == e.links) }
    entries += e
  }

  /**
   * The one meeting link sent in this chat within the last hours that fits [d] (same day and time when the invitation
   * names them). Null when there is none or several different ones (then nothing is attached automatically).
   */
  @Synchronized fun match(packageName: String, sender: String, isGroup: Boolean, postedAt: Long, d: Detection): Entry? {
    val day = d.startDateTime()?.toLocalDate()
    val time = d.startDateTime()?.toLocalTime()?.takeIf { d.hasExplicitTime() }
    val fits = entries.filter { e ->
      postedAt - e.postedAt in 0..WINDOW_MILLIS && sameChat(e, packageName, sender, isGroup) &&
        (e.date == null || e.date == day) && (e.time == null || time == null || e.time == time)
    }
    return fits.distinctBy { it.links.firstOrNull()?.url }.singleOrNull()
  }

  @Synchronized fun forget(e: Entry) { entries.remove(e) }

  @Synchronized fun clear() = entries.clear()

  private fun sameChat(e: Entry, packageName: String, sender: String, isGroup: Boolean) =
    ChatScope.sameChat(packageName, sender, e.packageName, e.sender, isGroup, e.isGroup)
}
