// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.analysis

/**
 * Event titles of the offline rules built from parts instead of a cut-out sentence: **what – with whom – where**,
 * "Essen mit Tom im Restaurant" / "Lunch with Tom at Nando's" (Erkennung 02.12.2026: titles were whole chat sentences
 * cut at 67 characters, "Ich gehe davon aus dass …").
 *
 * The sentence piece the rules found is kept when it already reads like a title ("Probe im Gemeindesaal",
 * "Call mit dem Team in New York"); otherwise the title is made of the activity named in the message, the sender's first
 * name and the place as written.
 */
internal object TitleBuilder {

  /** Words that start a sentence, never a title ("Ich gehe …", "Hast du Zeit …", "Soll mich melden …"). */
  private val SENTENCE_START = setOf(
    "ich", "du", "er", "es", "wir", "man", "hast", "hab", "habe", "hat", "haben", "habt", "kannst", "kann", "können", "könnt",
    "könntest", "kommst", "kömmst", "kommt", "soll", "sollen", "sollte", "solltest", "gehe", "gehen", "geht", "bin", "bist", "sind",
    "war", "waren", "werde", "wirst", "will", "möchte", "möchtest", "würde", "würdest", "wollen", "wollt", "lass", "lasst", "mach",
    "machen", "sag", "melde", "meld", "danke", "sorry", "ok", "okay", "ja", "nein", "also", "dann", "und", "aber", "weil", "dass",
    "wenn", "ob", "wie", "wo", "wann", "was", "warum", "i", "i'm", "you", "we", "he", "she", "they", "it", "are", "is", "was",
    "were", "can", "could", "would", "will", "shall", "should", "do", "did", "does", "have", "has", "had", "let's", "lets", "thanks",
    "thank", "yes", "no", "so", "and", "but", "because", "that", "if", "how", "when", "where", "what", "why",
    // Erkennungstest 03.12.2026: "Thursday 4pm then, room Atlas" made the title "Then".
    "then", "noch", "schon", "eben",
  )

  /** Persons of a spoken sentence; inside a title they show it is none ("hol ich dich ab", "are you free"). */
  private val PRONOUNS = setOf(
    "ich", "du", "dich", "dir", "mich", "mir", "wir", "uns", "euch", "er", "ihm", "ihn", "man",
    "i", "you", "we", "me", "us", "he", "him", "she", "they", "them",
  )

  /** Labels in front of the subject ("Erinnerung: …", "Betreff: Einladung …", "Invitation: …"). */
  private val LABEL = rx(
    """^\s*(?:(?:betreff|erinnerung|einladung|kleine\s+änderung|änderung|update|info|hinweis|wichtig|achtung|terminerinnerung|""" +
      """terminbestätigung|subject|reminder|invitation|invite|re|aw|wg|fwd|fw)\s*:\s*)+""",
  )
  /** A leading "Einladung zum …" / "Invitation to …" without a colon. */
  private val INVITE_WORD = rx("""^\s*(?:einladung(?:\s+(?:zum|zur|zu|für))?|invitation(?:\s+(?:to|for))?)\s+(?=\S)""")
  /** Asking phrases in front of the occasion: "Can we do the | sprint review", "Hast du Lust auf nen | Kaffee". */
  private val REQUEST = rx(
    """^\s*(?:(?:can|could|shall|should)\s+we\s+(?:do|have|schedule|move|grab|get|hop\s+on|jump\s+on)?\s*|let'?s\s+(?:do|have|grab|get)?\s*|""" +
      """(?:are|r)\s+(?:you|u)\s+(?:free|around|up)\s+for\s+|(?:hast\s+du|habt\s+ihr|haben\s+sie)\s+(?:\p{L}+\s+){0,2}(?:zeit|lust)\s+(?:auf|für|zum|zur)\s+|""" +
      """(?:kommst\s+du|kommt\s+ihr)\s+(?:mit\s+)?(?:zum|zur|zu)\s+|(?:wäre|passt|geht)\s+(?:\p{L}+\s+){0,2}(?:für|zum|zur)\s+|""" +
      """(?:wollen|sollen)\s+wir\s+(?:zum|zur|ins|in\s+die)?\s*)""",
  )
  private val ARTICLE = rx("""^\s*(?:der|die|das|dem|den|ein|eine|einen|nen|ne|'nen|'ne|the|a|an|unser|unsere|unseren|our|ihr|ihre|ihren|your|dein|deine|deinen|mein|meine|meinen|my)\s+""")

  /** A verb that ends the subject: "Elternabend der Klasse 4b | findet …", "Flight LH 401 | departs …". */
  private val CUT_WORDS = setOf(
    "findet", "kommt", "ist", "sind", "wird", "werden", "beginnt", "startet", "fängt", "geht", "läuft", "wurde", "war",
    "is", "are", "was", "will", "has", "have", "been", "hat", "starts", "begins", "departs", "leaves", "arrives", "takes", "moved", "verschoben", "scheduled",
    "confirmed", "bestätigt", "every", "jeden", "jede", "starting", "ab",
  )
  /** Left over at the end once dates are cut out ("Standup moved to", "Termin am"). */
  private val TRAILING = setOf("to", "for", "von", "auf", "from", "at", "um", "am", "on", "bis", "ab", "für", "zum", "zur", "in", "and", "und", "mit", "with")

  private val URL = Regex("""(?:https?://|www\.)\S+""", RegexOption.IGNORE_CASE)

  // Erkennung 15.12.2026: "Für heute das Teammeeting (weil Anmeldeschluss mit Lea" – a relative day the parser did not take,
  // an aside in brackets and an unclosed bracket stayed in the title.
  private val ASIDE_IN_PARENS = rx(
    """\s*\((?:weil|da|denn|wegen|because|since|as|nb|hinweis|info|bestellschluss|anmeldeschluss|frist|deadline)(?![\p{L}])[^)]*\)""",
  )
  private val OPEN_PAREN_TAIL = Regex("""\s*\([^)]*$""")
  private val DEADLINE_TAIL = rx(
    """\s*[,;–—-]\s*(?:(?:bestell|anmelde|einsende|melde|annahme)schluss|(?:abgabe|anmelde)?frist|deadline|order\s+by|rsvp\s+by)(?![\p{L}]).*$""",
  )
  private val RELATIVE_DAY = rx(
    """(?<![\p{L}])(?<!\bam\s)(?<!guten\s)(?:(?:für|for)\s+)?(?:heute\s+abend|heute\s+nacht|heute|übermorgen|morgen\s+früh|morgen\s+abend|morgen|tonight|today|tomorrow)(?![\p{L}])""",
  )

  /** Without asides in brackets ("(weil Anmeldeschluss …)"), an unclosed bracket with what follows it, and a trailing deadline. */
  fun stripAsides(t: String): String = DEADLINE_TAIL.replace(OPEN_PAREN_TAIL.replace(ASIDE_IN_PARENS.replace(t, ""), ""), "")

  /** [t] with relative day words blanked out (same length, so date spans found in the sentence still fit). */
  fun blankRelativeDays(t: String): String = RELATIVE_DAY.replace(t) { m -> " ".repeat(m.value.length) }

  /** Without relative day words ("für heute", "morgen", "tonight"): the day is in the entry's date. */
  fun stripRelativeDays(t: String): String = RELATIVE_DAY.replace(t, " ").replace(Regex("""\s{2,}"""), " ").trim()
  private val LINK_LABEL = rx("""\s*[–—-]?\s*(?:link|zoom|teams|meet)\s*:?\s*$""")
  private val AT_DATE = rx("""\s+@\s*(?:mon|tue|wed|thu|fri|sat|sun|mo|di|mi|do|fr|sa|so)\w*\b.*$""")
  private val ALL_DAY_NOTE = rx("""\s*\((?:ganztägig|ganztags|all[\s-]day)\)""")

  /** What the appointment is about, as a word of the message, from the most to the least specific. */
  private data class Topic(val regex: Regex, val de: String?, val en: String?)

  private fun topic(pattern: String, de: String? = null, en: String? = null) = Topic(rx("""\b(?:$pattern)\b"""), de, en)

  /** A compound naming the occasion ("Zahnarzttermin", "Teammeeting", "Elternabend"), taken as written. */
  private val COMPOUND = rx(
    """\b(\p{Lu}\p{Ll}{2,}(?:termin|meeting|besprechung|sitzung|konferenz|gespräch|abend|feier|party|training|ausflug|freizeit|""" +
      """untersuchung|kurs|review|kickoff|probe|treffen|konzert|turnier|fest)|(?:Abend|Mittag|Weihnachts|Geburtstags|Familien|Firmen|""" +
      """Team|Grill|Oster)essen)(?:e|s|n|en)?\b""",
    ignoreCase = false,
  )
  /** First parts that make a compound a time, not an occasion ("Freitagabend", "Morgentraining"). */
  private val TIME_PREFIX = rx("""^(?:montag|dienstag|mittwoch|donnerstag|freitag|samstag|sonntag|heute|morgen|gestern|vor|jeden|letzten)s?""")

  private val TOPICS = listOf(
    topic("""geb\w{0,3}tstag\w*|birthday|bday""", "Geburtstag", "Birthday"),
    topic("""silvester|neujahr|heiligabend|weihnachten|weihnachtsfeier|ostern|fasching|karneval|halloween|new\s+year'?s(?:\s+eve)?|christmas|thanksgiving|easter"""),
    topic("""kaffee|coffee""", "Kaffee", "Coffee"),
    topic("""frühstück|breakfast|brunch"""),
    topic("""abendessen|mittagessen|dinner|lunch"""),
    topic("""dinnr""", "Abendessen", "Dinner"),
    topic("""restaurant|essen\s+gehen|(?:zu|was|etwas|zusammen)\s+essen|essen|meal""", "Essen", "Meal"),
    topic("""kino|movie|cinema|film""", "Kino", "Movie"),
    topic("""theater|theatre|konzert|concert|oper|opera|musical"""),
    topic("""bowling|yoga|massage|sauna|fußball|football|tennis|badminton|squash|klettern|bouldern|schwimmen|joggen|sport|gym|fitness"""),
    topic("""zahnarzt|dentist""", "Zahnarzt", "Dentist"),
    topic("""\w*arzt|doktor|doctor|praxis""", "Arzttermin", "Doctor's appointment"),
    topic("""friseur|frisör|hairdresser|haircut""", "Friseur", "Hairdresser"),
    topic("""vorstellungsgespräch|bewerbungsgespräch|interview"""),
    topic("""webinar|workshop|seminar|schulung|vortrag|konferenz|conference|präsentation|presentation|standup|stand-up|kickoff|review|retro"""),
    topic("""videocall|video\s+call|call|telefonat|telefonieren|anruf|phone\s+call""", "Call", "Call"),
    topic("""flug|flight""", "Flug", "Flight"),
    topic("""hochzeit|wedding|party|feier|grillen|bbq|barbecue|picknick|picnic"""),
    topic("""feiern|celebrate""", "Feier", "Celebration"),
    topic("""abholen|abholung|hol\w*\s+(?:\p{L}+\s+){0,3}ab|pick\s+(?:you\s+|me\s+)?up""", "Abholen", "Pick-up"),
    topic("""training|probe|kurs|unterricht|nachhilfe|class|lesson|practice|rehearsal"""),
    topic("""besprechung|sitzung|meeting"""),
  )
  private val MEET_WORDS = rx("""\b(?:treffen|trifft|sehen\s+uns|verabred\w*|meet(?:ing|\s*up)?|catch\s+up|get\s+together|hang\s+out)\b""")

  private const val MAX_WORDS = 8
  private const val MAX_LENGTH = 50

  /** [clause] names what the appointment is ("Elternabend", "brunch", "Termin"), not only who or when. */
  private fun namesOccasion(clause: String): Boolean =
    COMPOUND.containsMatchIn(clause) || TOPICS.any { it.regex.containsMatchIn(clause) } || MEET_WORDS.containsMatchIn(clause) ||
      GENERIC_WORDS.containsMatchIn(clause)
  private val GENERIC_WORDS = rx("""\b(?:termin\w*|appointment|reservierung|reservation|buchung|booking|einladung|invitation)\b""")

  /** The sentence piece has no sentence structure and is short enough to be a title as it is. */
  fun isTitleLike(t: String): Boolean {
    val words = t.split(Regex("""\s+""")).filter { it.isNotBlank() }
    if (words.isEmpty() || words.size > MAX_WORDS || t.length > MAX_LENGTH || t.endsWith("…")) return false
    val low = words.map { it.lowercase().trim(',', '.', '!', '?', ':', ';', '(', ')', '"', '„', '“') }
    if (low.first() in SENTENCE_START) return false
    if (low.any { it in PRONOUNS }) return false
    return !t.contains('?')
  }

  /** The sentence piece without labels, articles, links and the verb part after the subject. */
  fun tidy(raw: String): String {
    var t = raw.replace(URL, " ")
    t = LABEL.replace(t, "")
    t = INVITE_WORD.replace(t, "")
    t = ALL_DAY_NOTE.replace(t, "")
    t = AT_DATE.replace(t, "")
    // The clause naming the occasion carries the subject ("Schatz denk dran, | Elternabend", "Probe im Gemeindesaal, |
    // bitte pünktlich sein"); without one the first clause.
    val clauses = t.split(Regex("""\s*(?:,|;|\s[–—]\s|\s-\s)\s*""")).filter { it.isNotBlank() }
    t = clauses.firstOrNull { namesOccasion(it) } ?: clauses.firstOrNull() ?: t
    t = LINK_LABEL.replace(t, "")
    t = REQUEST.replace(t, "")
    t = ARTICLE.replace(t, "")
    val words = t.trim().split(Regex("""\s+""")).filter { it.isNotBlank() }.toMutableList()
    // Drop a leading verb ("ist Betriebsausflug nach Bamberg"), then cut at the verb after the subject.
    while (words.size > 1 && words.first().lowercase() in CUT_WORDS) words.removeAt(0)
    // "kommt der Techniker", "ist die Abschlussprüfung": the article after the verb goes too.
    while (words.size > 1 && ARTICLE.matches(words.first() + " ")) words.removeAt(0)
    val cut = words.withIndex().drop(1).firstOrNull { (_, w) -> w.lowercase().trim(',', '.', ':') in CUT_WORDS }?.index
    val kept = if (cut != null) words.take(cut) else words
    val trimmed = kept.toMutableList()
    while (trimmed.size > 1 && trimmed.last().lowercase().trim(',', '.', ':') in TRAILING) trimmed.removeAt(trimmed.size - 1)
    return dropParticles(trimmed.joinToString(" ").trim(' ', ',', '.', '!', ':', ';', '-', '–', '@'))
  }

  private const val RU_PREP = "(?:в|во|на|у|к|с)"
  private val RU_STACK = Regex("""(?<![\p{L}])$RU_PREP\s+(?=$RU_PREP\s)""", RegexOption.IGNORE_CASE)
  private val RU_LEAD = Regex("""^$RU_PREP\s+(?=\p{IsCyrillic})""", RegexOption.IGNORE_CASE)
  private val CJK_LEAD = Regex("""^[\s、。，,・]*(?:(?:から|まで|に|で|は|を|の)(?=[\p{IsHan}\p{IsKatakana}\p{IsHiragana}]))?[\s、。，,・]*""")
  private val TR_LEAD = Regex("""^(?:saat\s+)?['’](?:te|ta|de|da|ten|tan|den|dan)\s+""", RegexOption.IGNORE_CASE)

  /**
   * Leftovers once dates are cut out of a sentence in Russian, Japanese/Chinese or Turkish: "Встреча в в в офисе",
   * "В приём у врача", "、から忘年会です", "に渋谷で…", "Saat 'te toplantı var".
   */
  internal fun dropParticles(t: String): String {
    var s = t
    while (RU_STACK.containsMatchIn(s)) s = RU_STACK.replace(s, "")
    s = RU_LEAD.replace(s, "")
    s = CJK_LEAD.replace(s, "")
    s = TR_LEAD.replace(s, "")
    return s.trim().replaceFirstChar { it.uppercase() }.ifBlank { t }
  }

  /** The occasion named in [text] as a title word ("Essen", "Kaffee", "Teammeeting"), or null. */
  fun activity(text: String, lang: TextLang): String? {
    COMPOUND.findAll(text).firstOrNull { m -> !TIME_PREFIX.containsMatchIn(m.groupValues[1].lowercase()) }?.let { m ->
      return m.groupValues[1].replaceFirstChar { it.uppercase() }
    }
    val hits = TOPICS.mapNotNull { t -> t.regex.find(text)?.let { m -> t to m } }
    val (t, m) = hits.firstOrNull() ?: return null
    val canonical = if (lang == TextLang.DE) t.de else t.en
    return (canonical ?: m.value).replaceFirstChar { it.uppercase() }
  }

  /** "Treffen" / "Meet-up" when the message is about meeting, otherwise "Termin" / "Appointment". */
  /** A title that only says "Termin"/"Treffen" (with a name or place after it), nothing about the occasion. */
  fun isGenericTitle(title: String): Boolean =
    title.trim().substringBefore(' ').lowercase().trimEnd(':') in setOf("termin", "treffen", "appointment", "meet-up", "meeting")

  fun generic(text: String, lang: TextLang): String = when {
    MEET_WORDS.containsMatchIn(text) -> if (lang == TextLang.DE) "Treffen" else "Meet-up"
    else -> if (lang == TextLang.DE) "Termin" else "Appointment"
  }

  /** A contact name without emoji and decoration ("Vera❤️" → "Vera", "⭐ Tom ⭐" → "Tom"). */
  fun cleanName(name: String): String =
    name.replace(Regex("""[^\p{L}\p{N}\s.'’\-]"""), " ").replace(Regex("""\s{2,}"""), " ").trim(' ', '.', '-', '\'')

  private val ORG_WORDS = setOf(
    "praxis", "team", "gmbh", "ag", "kg", "ug", "ltd", "inc", "llc", "dr", "dr.", "prof", "prof.", "service", "info", "support",
    "bank", "shop", "verein", "gruppe", "group", "kita", "schule", "school", "newsletter", "noreply", "no-reply", "amt", "stadt",
    "klinik", "zentrum", "center", "centre", "hotel", "restaurant", "studio", "büro", "office", "familie", "family", "chat",
    "dhl", "dpd", "hermes", "ups", "amazon", "paypal",
  )

  /** First name of a person sender ("Lena Schulz" → "Lena"); null for a company, a practice or a group. */
  fun firstName(name: String?): String? {
    val clean = cleanName(name ?: return null)
    val words = clean.split(' ').filter { it.isNotBlank() }
    if (words.isEmpty() || words.size > 3) return null
    if (words.any { w -> w.any { it.isDigit() } || w.lowercase() in ORG_WORDS }) return null
    if (words.any { w -> w.length > 1 && w.all { it.isUpperCase() } }) return null
    val first = words.first()
    if (first.length < 2 || !first.first().isLetter()) return null
    return first.replaceFirstChar { it.uppercase() }
  }

  private val PLACE_PREP_DE = """im|in\s+der|in\s+den|in|beim|bei|am|an\s+der|auf\s+der|auf\s+dem|vor\s+dem|vorm|nach"""
  private val PLACE_PREP_EN = """at\s+the|at|in\s+the|in|on"""

  /** The place as the message writes it, with its preposition: "im Restaurant", "at Nando's"; null when not found. */
  fun placePhrase(text: String, location: String?, lang: TextLang): String? {
    val loc = location?.trim()?.takeIf { it.isNotBlank() && it.split(' ').size <= 4 && !it.contains("://") } ?: return null
    val preps = if (lang == TextLang.DE) PLACE_PREP_DE else "$PLACE_PREP_EN|$PLACE_PREP_DE"
    val m = Regex("""\b($preps)\s+${Regex.escape(loc)}""", RegexOption.IGNORE_CASE).find(text) ?: return null
    return m.groupValues[1].replace(Regex("""\s+"""), " ").lowercase() + " " + loc
  }

  /** "Essen mit Tom im Restaurant" / "Lunch with Tom at Nando's". A place already in [what] stays at its end. */
  fun compose(what: String, person: String?, place: String?, lang: TextLang): String {
    val with = if (lang == TextLang.DE) "mit" else "with"
    var head = what.trim()
    var tail = place
    if (place != null) {
      val loc = place.substringAfter(' ')
      val idx = head.indexOf(place, ignoreCase = true).takeIf { it > 0 } ?: head.indexOf(loc, ignoreCase = true).takeIf { it > 0 }?.let { i ->
        // The preposition in front of the place belongs to it ("Kaffee im Café Lotte").
        Regex("""\s+\S+\s*$""").find(head.substring(0, i))?.range?.first ?: i
      }
      // The place's main word already in the title ("Conference in Lisbon" and "Lisbon …"): not twice.
      val mainWord = loc.split(' ').firstOrNull { it.length >= 4 }
      if (idx != null) { tail = head.substring(idx).trim(); head = head.substring(0, idx).trim() }
      else if (head.contains(loc, ignoreCase = true) || (mainWord != null && head.contains(mainWord, ignoreCase = true))) tail = null
    }
    val who = person?.takeIf { p -> !head.contains(p, ignoreCase = true) && tail?.contains(p, ignoreCase = true) != true }
    return listOfNotNull(head.ifBlank { null }, who?.let { "$with $it" }, tail).joinToString(" ")
  }
}
