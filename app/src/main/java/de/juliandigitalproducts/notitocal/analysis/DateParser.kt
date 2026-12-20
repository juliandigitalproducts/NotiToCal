// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.analysis

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.regex.Pattern
import de.juliandigitalproducts.notitocal.model.runSafely

/**
 * Unicode-aware, case-insensitive regex. Android's ICU engine is Unicode-aware by default but rejects the
 * inline (?U) flag; on the JVM (unit tests) UNICODE_CHARACTER_CLASS is needed for \b and \w with umlauts/accents.
 */
internal fun rx(pattern: String, ignoreCase: Boolean = true): Regex {
  val android = System.getProperty("java.vm.name")?.contains("Dalvik", ignoreCase = true) == true
  var flags = if (ignoreCase) Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE else 0
  if (!android) flags = flags or Pattern.UNICODE_CHARACTER_CLASS
  return Pattern.compile(pattern, flags).toRegex()
}

/** Result of scanning a message for date/time expressions. */
data class ParsedWhen(
  val date: LocalDate? = null,
  val endDate: LocalDate? = null,
  val time: LocalTime? = null,
  val endTime: LocalTime? = null,
  /** A date was written (absolute or relative), not just inferred from a lone time. */
  val dateExplicit: Boolean = false,
  /** The time came from a vague hint ("evening") rather than a clock time. */
  val vagueTime: Boolean = false,
  /** The date is phrased as a deadline ("until Friday", "bis morgen"). */
  val deadline: Boolean = false,
  /** Character ranges of the matched expressions (used to clean up titles). */
  val spans: List<IntRange> = emptyList(),
  /** Marked true when only a month was provided and the 1st was used as a provisional day fallback. */
  val isProvisionalDay: Boolean = false,
  /** A written duration ("Dauer 90 Minuten", "for 30 min", "(2 Std.)"); used for the end when no end time is given. */
  val durationMinutes: Int? = null,
  /**
   * Only a day of the month was written ("am 4ten", "der 4te"): the date is the next such day. A caller that learns the
   * time later (another message of a chat) moves it a month on when that day and time are already over.
   */
  val dayOfMonth: Int? = null,
) {
  val hasAnything: Boolean get() = date != null || endDate != null || time != null
}

/**
 * Offline, multilingual (de, en, fr, es, it, pt, pl, ru, tr, ja, zh-Hans) date/time extraction. Deliberately heuristic:
 * it recognises the phrasing people use in chats, not every possible calendar notation.
 */
object DateParser {

  private val WEEKDAYS: Map<String, DayOfWeek> = buildMap {
    fun put(day: DayOfWeek, vararg names: String) = names.forEach { put(it, day) }
    put(DayOfWeek.MONDAY, "montag", "monday", "mon", "lundi", "lunes", "lunedì", "lunedi", "segunda-feira", "segunda", "poniedziałek", "poniedzialek")
    put(DayOfWeek.TUESDAY, "dienstag", "tuesday", "tue", "tues", "mardi", "martes", "martedì", "martedi", "terça-feira", "terca-feira", "terça", "terca", "wtorek")
    put(DayOfWeek.WEDNESDAY, "mittwoch", "wednesday", "wed", "mercredi", "miércoles", "miercoles", "mercoledì", "mercoledi", "quarta-feira", "quarta", "środa", "sroda", "środę", "srode")
    put(DayOfWeek.THURSDAY, "donnerstag", "thursday", "thu", "thurs", "jeudi", "jueves", "giovedì", "giovedi", "quinta-feira", "quinta", "czwartek")
    put(DayOfWeek.FRIDAY, "freitag", "friday", "fri", "vendredi", "viernes", "venerdì", "venerdi", "sexta-feira", "sexta", "piątek", "piatek")
    put(DayOfWeek.SATURDAY, "samstag", "sonnabend", "saturday", "sat", "samedi", "sábado", "sabado", "sabato", "sobota", "sobotę", "sobote")
    put(DayOfWeek.SUNDAY, "sonntag", "sunday", "sun", "dimanche", "domingo", "domenica", "niedziela", "niedzielę", "niedziele")
    // Recurring ("immer montags", "every mondays") → the next such day; frequent typos in chats ("Mitwoch", "Donerstag").
    put(DayOfWeek.MONDAY, "montags", "mondays", "montg")
    put(DayOfWeek.TUESDAY, "dienstags", "tuesdays", "dienstg", "dientag")
    put(DayOfWeek.WEDNESDAY, "mittwochs", "wednesdays", "mitwoch", "mittwoh", "mittwch", "mitwochs", "wensday", "wednsday")
    put(DayOfWeek.THURSDAY, "donnerstags", "thursdays", "donerstag", "donnerstg", "thurday")
    put(DayOfWeek.FRIDAY, "freitags", "fridays", "freitg", "fritag")
    put(DayOfWeek.SATURDAY, "samstags", "saturdays", "samstg", "samtag")
    put(DayOfWeek.SUNDAY, "sonntags", "sundays", "sonntg", "sontag")
    // ru: nominative, accusative ("в пятницу"), genitive ("до пятницы") and recurring ("по пятницам").
    put(DayOfWeek.MONDAY, "понедельник", "понедельника", "понедельникам")
    put(DayOfWeek.TUESDAY, "вторник", "вторника", "вторникам")
    put(DayOfWeek.WEDNESDAY, "среда", "среду", "среды", "средам")
    put(DayOfWeek.THURSDAY, "четверг", "четверга", "четвергам")
    put(DayOfWeek.FRIDAY, "пятница", "пятницу", "пятницы", "пятницам")
    put(DayOfWeek.SATURDAY, "суббота", "субботу", "субботы", "субботам")
    put(DayOfWeek.SUNDAY, "воскресенье", "воскресенья", "воскресеньям")
    // tr: also typed without Turkish letters, with the dative ("cumaya") and "günü" ("cuma günü"). "pazar" is also
    // "market": it only counts as Sunday with "günü", a prefix or a time right after it (see [AMBIGUOUS_WEEKDAYS]).
    put(DayOfWeek.MONDAY, "pazartesi", "pazartesiye", "pazartesi günü", "pazartesi gunu")
    put(DayOfWeek.TUESDAY, "salı", "sali", "salıya", "saliya", "salı günü", "sali gunu")
    put(DayOfWeek.WEDNESDAY, "çarşamba", "carsamba", "çarşambaya", "carsambaya", "çarşamba günü", "carsamba gunu")
    put(DayOfWeek.THURSDAY, "perşembe", "persembe", "perşembeye", "persembeye", "perşembe günü", "persembe gunu")
    put(DayOfWeek.FRIDAY, "cuma", "cumaya", "cuma günü", "cuma gunu")
    put(DayOfWeek.SATURDAY, "cumartesi", "cumartesiye", "cumartesi günü", "cumartesi gunu")
    put(DayOfWeek.SUNDAY, "pazar", "pazar günü", "pazar gunu")
  }

  /** Weekday words that are also everyday nouns ("pazar" = market, "среда" = environment). */
  private val AMBIGUOUS_WEEKDAYS = setOf("pazar", "среда", "среду", "среды")
  private val AMBIGUOUS_WEEKDAY_TAIL = rx("""\s*,?\s*(?:günü|gunu|akşam|aksam|sabah|öğle|ogle|saat|в\s+\d|с\s+\d|\d)""")
  private val AMBIGUOUS_WEEKDAY_HEAD = rx("""(?:^|[\s,.!?:;(])(?:в|во|до|к|ко|с|со|на|по|bu|gelecek|önümüzdeki)\s+$""")

  /**
   * German two-letter weekdays ("Mo 14 Uhr", "Fr. 18:00", "Do 3.12."), case-sensitive and only right before a time or
   * date, so "so", "do" or "Fr. Müller" never count.
   */
  private val WEEKDAY_ABBR_DE = rx("""(?<![\p{L}])(Mo|Di|Mi|Do|Fr|Sa|So)(\.?)(?=,?\s+(?:den\s+)?(?:(?:um|ab|gegen)\s+)?(\d{1,2}\.\d{1,2}\.|\d{1,2}(?:[:.]\d{2}|\s*[Uu]hr\b)))""", ignoreCase = false)
  /** "am Fr", "ab Mo", "jeden Di" (Erkennungstest 03.12.2026, "Kino am Fr um 20:15?"): the preposition makes it a day. */
  private val WEEKDAY_ABBR_AFTER_PREP = rx("""(?<![\p{L}])(?:am|ab|bis|jeden|nächsten|kommenden|diesen)\s+(Mo|Di|Mi|Do|Fr|Sa|So)\.?(?![\p{L}])""", ignoreCase = false)
  private val ABBR_DAYS = mapOf(
    "Mo" to DayOfWeek.MONDAY, "Di" to DayOfWeek.TUESDAY, "Mi" to DayOfWeek.WEDNESDAY, "Do" to DayOfWeek.THURSDAY,
    "Fr" to DayOfWeek.FRIDAY, "Sa" to DayOfWeek.SATURDAY, "So" to DayOfWeek.SUNDAY,
  )

  /** Fixed-date holidays people name instead of the date ("Silvester feiern wir …", "Christmas Eve dinner"). */
  private val HOLIDAYS: List<Pair<Regex, Pair<Int, Int>>> = listOf(
    rx("""\b(?:silvester(?:abend|party|feier)?|new\s+year'?s\s+eve|réveillon|nochevieja)\b""") to (12 to 31),
    rx("""\b(?:heilig(?:en)?\s*abend|christmas\s+eve)\b""") to (12 to 24),
    rx("""\b(?:(?:1\.|erste[rnm]?)\s*weihnachts(?:feier)?tag|christmas\s+day)\b""") to (12 to 25),
    rx("""\b(?:(?:2\.|zweite[rnm]?)\s*weihnachts(?:feier)?tag|boxing\s+day)\b""") to (12 to 26),
    rx("""\b(?:neujahrstag|new\s+year'?s\s+day)\b""") to (1 to 1),
  )

  /**
   * Rescheduling ("statt Dienstag jetzt Mittwoch", "vom Freitag auf Samstag", "moved from Monday to Tuesday"): the old
   * day is blanked out so the new one is read. Only with a rescheduling word in the message.
   */
  /** The [day] of the month after [from]'s month (clamped: the 31st in a 30-day month is its last day). */
  fun nextDayOfMonth(from: LocalDate, day: Int): LocalDate {
    val next = from.plusMonths(1)
    return next.withDayOfMonth(minOf(day, next.lengthOfMonth()))
  }

  /** The message moves an appointment ("verschoben auf", "moved to", "statt Dienstag"). */
  internal fun isReschedule(text: String): Boolean = RESCHEDULE.containsMatchIn(text)
  private val RESCHEDULE = rx("""\b(?:verschieb\w*|verschoben|verlegt|verlegen|umgelegt|statt|anstatt|stattdessen|moved?|rescheduled?|postponed?|instead|перен[её]с\w*|перенос\w*|ertelen\w*|ertele\w*)\b|改期|延期|改到|改成|変更|振替""")

  private val MONTHS: Map<String, Int> = buildMap {
    fun put(m: Int, vararg names: String) = names.forEach { put(it, m) }
    put(1, "januar", "jänner", "january", "jan", "janvier", "enero", "gennaio", "janeiro", "styczeń", "stycznia", "styczniu")
    put(2, "februar", "february", "feb", "février", "fevrier", "febrero", "febbraio", "fevereiro", "luty", "lutego", "lutym")
    put(3, "märz", "maerz", "mär", "mrz", "march", "mar", "mars", "marzo", "março", "marco", "marzec", "marca", "marcu")
    put(4, "april", "apr", "avril", "abril", "aprile", "kwiecień", "kwietnia", "kwietniu")
    put(5, "mai", "may", "mayo", "maggio", "maio", "maj", "maja", "maju")
    put(6, "juni", "june", "jun", "juin", "junio", "giugno", "junho", "czerwiec", "czerwca", "czerwcu")
    put(7, "juli", "july", "jul", "juillet", "julio", "luglio", "julho", "lipiec", "lipca", "lipcu")
    put(8, "august", "aug", "août", "aout", "agosto", "sierpień", "sierpnia", "sierpniu")
    put(9, "september", "sep", "sept", "septembre", "septiembre", "setiembre", "settembre", "setembro", "wrzesień", "września", "wrześniu")
    put(10, "oktober", "october", "okt", "oct", "octobre", "octubre", "ottobre", "outubro", "październik", "października", "październiku")
    put(11, "november", "nov", "novembre", "noviembre", "novembro", "listopad", "listopada", "listopadzie")
    put(12, "dezember", "december", "dez", "dec", "décembre", "decembre", "diciembre", "dicembre", "dezembro", "grudzień", "grudnia", "grudniu")
    // ru: nominative, genitive ("5 декабря") and prepositional ("в декабре").
    put(1, "январь", "января", "январе"); put(2, "февраль", "февраля", "феврале"); put(3, "март", "марта", "марте")
    put(4, "апрель", "апреля", "апреле"); put(5, "май", "мая", "мае"); put(6, "июнь", "июня", "июне")
    put(7, "июль", "июля", "июле"); put(8, "август", "августа", "августе"); put(9, "сентябрь", "сентября", "сентябре")
    put(10, "октябрь", "октября", "октябре"); put(11, "ноябрь", "ноября", "ноябре"); put(12, "декабрь", "декабря", "декабре")
    // tr: also without Turkish letters and with the locative ("5 Aralık'ta" is caught by the apostrophe, "Aralıkta" here).
    put(1, "ocak", "ocakta"); put(2, "şubat", "subat", "şubatta", "subatta"); put(3, "mart", "martta")
    put(4, "nisan", "nisanda"); put(5, "mayıs", "mayis", "mayısta", "mayista"); put(6, "haziran", "haziranda")
    put(7, "temmuz", "temmuzda"); put(8, "ağustos", "agustos", "ağustosta", "agustosta"); put(9, "eylül", "eylul", "eylülde", "eylulde")
    put(10, "ekim", "ekimde"); put(11, "kasım", "kasim", "kasımda", "kasimda"); put(12, "aralık", "aralik", "aralıkta", "aralikta")
  }

  private val NUMBER_WORDS = mapOf(
    "a" to 1, "an" to 1, "one" to 1, "einem" to 1, "einer" to 1, "ein" to 1, "un" to 1, "une" to 1, "uno" to 1, "una" to 1,
    "um" to 1, "uma" to 1, "jeden" to 1, "jedną" to 1,
    "two" to 2, "zwei" to 2, "deux" to 2, "dos" to 2, "due" to 2, "dois" to 2, "duas" to 2, "dwa" to 2, "dwie" to 2,
    "three" to 3, "drei" to 3, "trois" to 3, "tres" to 3, "tre" to 3, "três" to 3, "trzy" to 3,
    "один" to 1, "одну" to 1, "два" to 2, "две" to 2, "три" to 3, "bir" to 1, "iki" to 2, "üç" to 3, "uc" to 3,
  )

  private fun alt(words: Collection<String>) =
    words.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }

  private val monthAlt = alt(MONTHS.keys)
  private val weekdayAlt = alt(WEEKDAYS.keys)

  private val ISO_DATE = rx("""\b(\d{4})-(\d{1,2})-(\d{1,2})\b""")
  // (?<![\d.]) / (?!\.\d): "1.5.15.3" or "v2.1.5.15" are version numbers, not dates.
  private val DOT_DATE = rx("""(?<![\d.])\b(\d{1,2})\.(\d{1,2})\.(\d{2,4})?(?![\d:])(?!\.\d)""")
  private val SAAT_BEFORE = rx("""(?:\bsaat|(?<!\p{L})в)\s+$""")
  private val SHORT_DOT_DATE = rx("""\b(?:am|on|le|el|il|dia|dnia|den|vom|ab|bis|by|until|zum)\s+(\d{1,2})\.(\d{1,2})\b(?![.:\d])(?!\s*(?:uhr|h\b|€|eur|%))""")
  private val SLASH_DATE = rx("""\b(\d{1,2})/(\d{1,2})(?:/(\d{2,4}))?\b""")
  private val ENGLISH_WORDS = rx("""\b(?:the|is|are|your|you|with|and|for|at|on|reply|reminder|appointment|tomorrow|today|please)\b""")
  private val NON_ENGLISH_WORDS = rx("""\b(?:der|die|das|und|ist|uhr|ihr|bitte|mit|nicht|le|la|les|est|el|los|il|di|um)\b""")

  /** At least two different English function words and none of the other supported languages. */
  internal fun looksEnglish(text: String): Boolean =
    ENGLISH_WORDS.findAll(text).map { it.value.lowercase() }.distinct().count() >= 2 && !NON_ENGLISH_WORDS.containsMatchIn(text)
  private val DAY_MONTH = rx("""\b(\d{1,2})(?:\.|st|nd|rd|th|er|º|°|-?го|-?е)?\s*(?:de\s+|of\s+)?($monthAlt)\b\.{0,2}(?:\s*,?\s*(?:de\s+)?(\d{4}))?""")
  private val MONTH_DAY = rx("""\b($monthAlt)\.?\s+(\d{1,2})(?:st|nd|rd|th)?\b(?:\s*,?\s*(\d{4}))?""")
  // Month only without day (e.g. "im Januar", "in January", "en janvier", "für den März", "im Januar 2027")
  private val MONTH_ONLY = rx("""\b(?:im|in|en|nel|a|w|we|em|no|в|во|für\s+(?:den)?|fuer\s+(?:den)?|den|ab|zum|ab\s+dem)\s+($monthAlt)\b(?:\s*,?\s*(\d{4}))?""")
  private val WEEKDAY = rx("""\b(?:(next|this|coming|nächsten|nächste|naechsten|kommenden|kommende|diesen|letzten|letzter|vergangenen|vorigen|last|prochain|ce|el próximo|el proximo|este|prossimo|questo|próximo|proximo|próxima|proxima|esta|w|we|w przyszły|w przyszłą|przyszły|przyszłą|следующий|следующую|следующее|следующей|ближайший|ближайшую|ближайшее|эту|этот|это|прошлый|прошлую|прошлое|прошлой|gelecek|önümüzdeki|onumuzdeki|bu|geçen|gecen|geçtiğimiz)\s+)?($weekdayAlt)\b(?:\s+(prochain|que viene|prossimo|próximo))?""")
  private val OLD_DATE = rx("""\b(?:(?:statt|anstatt|anstelle\s+von|instead\s+of)\s+(?:dem\s+|am\s+|the\s+|on\s+)?(?:$weekdayAlt|\d{1,2}\.\d{1,2}\.?(?:\d{2,4})?|heute|morgen|today|tomorrow)|(?:vom|von|from)\s+(?:dem\s+|the\s+)?(?:$weekdayAlt|\d{1,2}\.\d{1,2}\.?(?:\d{2,4})?|heute|morgen|today|tomorrow)(?=\s+(?:auf|to|nach)\s))\b""")
  /** "das Essen am Samstag leider auf Sonntag verschieben", "the call on Monday to Tuesday": the day before "auf"/"to" is the old one. */
  private val OLD_DATE_BEFORE_NEW = rx("""\b(?:am|on)\s+(?:dem\s+|the\s+)?(?:$weekdayAlt|\d{1,2}\.\d{1,2}\.?(?:\d{2,4})?)\b(?=(?:\s+[\p{L}']+){0,4}\s+(?:auf|to)\s+(?:den\s+|the\s+|nächsten\s+|next\s+)?(?:$weekdayAlt|\d{1,2}\.|morgen|übermorgen|tomorrow)\b)""")
  private val PAST_WEEKDAY_PREFIX = setOf("letzten", "letzter", "vergangenen", "vorigen", "last", "прошлый", "прошлую", "прошлое", "прошлой", "geçen", "gecen", "geçtiğimiz")
  private val THIS_WEEKDAY_PREFIX = setOf("this", "diesen", "ce", "este", "questo", "esta", "w", "we", "эту", "этот", "это", "bu")

  /** Verbs of a finished past ("war", "hatte", "was", "had"), not of a plan ("wäre", "hätte", "would"). */
  private val PAST_VERB = Regex(
    """\b(?:war|waren|warst|wart|hatte|hatten|hattest|gewesen|was|were|had|did|went)\b""",
    RegexOption.IGNORE_CASE,
  )

  /** Words of a plan or a move that outweigh a past verb in the same clause ("was moved to Wednesday"). */
  private val FUTURE_HINT = Regex(
    """\b(?:wird|werden|will|kommt|kommenden|nächste[nr]?|geht|passt|können|könnten|next|coming|going\s+to|let'?s|""" +
      // A move or a booking told in the past ("was moved to Wednesday", "war für Montag geplant") names a day ahead.
      """moved|verschoben|verlegt|rescheduled|postponed|changed|geändert|statt|instead|scheduled|booked|gebucht|geplant|planned)\b""",
    RegexOption.IGNORE_CASE,
  )

  /** The clause around [range] (between punctuation, a comma or a line break) is told in the past tense. */
  internal fun inPastClause(text: String, range: IntRange): Boolean {
    val stops = charArrayOf('.', '!', '?', ';', ',', '\n', '–')
    val from = text.lastIndexOfAny(stops, (range.first - 1).coerceAtLeast(0)).let { if (it < 0 || it >= range.first) 0 else it + 1 }
    val to = text.indexOfAny(stops, range.last + 1).let { if (it < 0) text.length else it }
    val clause = text.substring(from, to)
    return PAST_VERB.containsMatchIn(clause) && !FUTURE_HINT.containsMatchIn(clause)
  }
  /** "через неделю", "через час": Russian without a number means one. */
  private val IN_ONE_RU = rx("""\bчерез\s+(день|неделю|час|полчаса)\b""")
  /** Turkish puts it after the number: "3 gün sonra", "2 hafta sonra", "1 saat sonra". */
  private val IN_N_TR = rx("""\b(\d{1,2}|${alt(NUMBER_WORDS.keys)})\s+(gün|gun|hafta|saat|dakika)\s+sonra\b""")
  private val IN_N = rx("""\b(?:in|dans|en|tra|fra|em|daqui a|za|через)\s+(\d{1,2}|${alt(NUMBER_WORDS.keys)})\s+(дней|дня|день|недели|недель|неделю|часов|часа|час|минут|минуты|минуту|tag|tagen|days?|jours?|días|dias|día|dia|giorni|giorno|dni|dzień|woche|wochen|weeks?|semaines?|semanas?|settimane|settimana|tygodnie|tygodni|tydzień|stunden?|hours?|heures?|horas?|ore|ora|godzin|godziny|godzinę|minuten|minutes?|minutos?|minuti|minut)\b""")

  // Relative ordinal day of month without explicit month (e.g. "am 14ten", "am 14.", "am 14te", "am 14tem", "am 14")
  /** "der 4te", "der 4." as an answer in a chat; only with an ordinal ending, so "der 2 Kinder" is no date. */
  private val DER_ORDINAL = rx("""\bder\s+(\d{1,2})(?:\.|ten|tem|te)(?![\p{L}\d])(?!\s*(?:uhr|h\b|€|eur|%|\.\d|\s*$monthAlt))""")
  private val DAY_ORDINAL_CURRENT_OR_NEXT = rx("""\b(?:am|den|zum|ab|vom|für\s+den|fuer\s+den|on\s+the|le|el|il|dia|dnia)\s+(\d{1,2})(?:\.|ten|tem|te|th|st|nd|rd)?\b(?!\s*(?:uhr|h\b|€|eur|%|\.\d|\s*$monthAlt))""")

  private val DAY_AFTER = rx("""\b(übermorgen|uebermorgen|übermorgn|day after tomorrow|après[- ]demain|apres[- ]demain|pasado mañana|pasado manana|dopodomani|depois de amanhã|depois de amanha|pojutrze|послезавтра|yarından sonra|yarindan sonra|öbür gün|obur gun)\b""")
  private val TONIGHT = rx("""\b(heute abend|heute nacht|tonight|ce soir|esta noche|stasera|hoje à noite|hoje a noite|esta noite|dziś wieczorem|dzisiaj wieczorem|dzis wieczorem|сегодня вечером|сегодня ночью|вечером сегодня|bu akşam|bu aksam|bu gece|bu akşamki)\b""")
  private val TODAY = rx("""\b(heute|today|aujourd['’]hui|hoy|oggi|hoje|dziś|dzis|dzisiaj|сегодня|bugün|bugun|bugünkü|bugunku)\b""")
  private val TOMORROW = rx("""(?<!guten |am |heute |des |zum |jeden |la |por la |de la |esta |cada |una )\b(morgen|morgn|tomorrow|tmrw|tmr|demain|mañana|manana|domani|amanhã|amanha|jutro|завтра|yarın|yarin|yarınki|yarinki|yarına|yarina)\b""")
  private val NEXT_WEEK = rx("""\b(nächste woche|naechste woche|nächster woche|naechster woche|kommende woche|kommender woche|next week|la semaine prochaine|semaine prochaine|la próxima semana|la proxima semana|la semana que viene|la prossima settimana|settimana prossima|próxima semana|proxima semana|w przyszłym tygodniu|przyszły tydzień|на следующей неделе|на будущей неделе|следующей неделе|gelecek hafta|önümüzdeki hafta|onumuzdeki hafta|haftaya)\b""")
  private val WEEKEND = rx("""\b(wochenende|weekend|week-end|fin de semana|fine settimana|weekend|fim de semana|выходные|выходных|hafta sonu|haftasonu|hafta sonunda)\b""")

  private val RANGE_DAY_MONTH = rx("""\b(?:vom\s+|from\s+|du\s+|del\s+)?(\d{1,2})\.?\s*(?:bis(?:\s+zum)?|-|–|—|to|au|a|al|até)\s*(\d{1,2})\.?\s*($monthAlt)\b(?:\s*(\d{2,4}))?""")
  private val RANGE_MONTH_DAYS = rx("""\b($monthAlt)\.?\s+(\d{1,2})(?:st|nd|rd|th)?\s*(?:-|–|—|to|until|through|thru)\s*(\d{1,2})(?:st|nd|rd|th)?\b(?![:.]\d)(?:\s*,?\s*(\d{4}))?""")
  private val RANGE_DOT_DATES = rx("""\b(?:vom\s+|from\s+)?(\d{1,2})\.(\d{1,2})\.?(?:\s*(\d{2,4}))?\s*(?:bis(?:\s+zum)?|-|–|—|to)\s*(\d{1,2})\.(\d{1,2})\.?(?:\s*(\d{2,4}))?\b""")
  private val RANGE_SHORT_DOT = rx("""\b(?:vom\s+|from\s+)?(\d{1,2})\.?\s*(?:bis(?:\s+zum)?|-|–|—|to)\s*(\d{1,2})\.(\d{1,2})\.?(?:\s*(\d{2,4}))?\b""")
  private val RANGE_WEEKDAY = rx("""\b(?:von\s+|from\s+)?($weekdayAlt)\s*(?:bis(?:\s+zum)?|-|–|—|to|until|au|a|al|até)\s*($weekdayAlt)\b""")

  private val DEADLINE = rx("""\b(bis|spätestens|by|until|till|before|due|avant|d'ici|jusqu'à|antes del?|hasta|entro|prima di|até|ate|antes de|do|przed|deadline|frist|fällig|échéance|fecha límite|scadenza|prazo|termin)\b""")

  // Time expressions.
  private val CLOCK = rx("""\b(\d{1,2}):(\d{2})\s*(a\.?m\.?|p\.?m\.?|uhr|h\b)?""")
  private val DOT_CLOCK = rx("""\b(\d{1,2})\.(\d{2})\s*(uhr|h)\b""")
  private val H_CLOCK = rx("""\b(\d{1,2})h(\d{2})?\b""")
  // Hour ranges with one marker: "14-16 Uhr", "14 bis 16 Uhr", "9–11h", "zwischen 14 und 16 Uhr" (both hours belong to
  // the range). "h" only written on: "2-3 h" is a duration. Group 1 or 2 is the start hour, group 3 the end hour.
  private val HOUR_RANGE = rx("""\b(?:(\d{1,2})\s*(?:-|–|—|bis|to)|zwischen\s+(\d{1,2})\s+und)\s*(\d{1,2})(?:\s*uhr\b|h\b|\s*([ap])\.?m\b\.?)""")
  // A day number right after a weekday: "viernes 27", "Freitag, den 27.", "Friday the 27th".
  private val WEEKDAY_DAY_TAIL = rx(""",?\s+(?:den\s+|der\s+|el\s+|le\s+|il\s+|the\s+)?(\d{1,2})(?:\.|st|nd|rd|th|º)?(?![\d:])(?!\s*(?:uhr|h\b|am\b|pm\b|a\.m|p\.m|[:.]\d|leute|personen|people|persons|€|eur|euro|%|min|std|stunden|hours))""")
  // German "um 7:45" is a 24h clock time (the evening would be written "um 19:45"). Matched with transparent bounds
  // right before the clock time, so "Datum 7:45" or "warum  7:45" do not count.
  private val UM_BEFORE = rx("""\bum\s{1,2}$""")
  private val MARKED_HOUR = rx("""\b(\d{1,2})\s*(uhr|a\.?m\.?|p\.?m\.?)(?![a-z])""")
  private val PREP_HOUR = rx("""(?:\b(?:um|gegen|at|around|à|vers|a las|a la|sobre las|alle|verso le|às|as|pelas|o|około|ok\.)\s+|(?<!\S)@\s*)(\d{1,2})(?![\d.:/,]|\s*(?:tag|day|jour|día|dia|giorn|dni|%|€|euro|uhr|h\b|min|std|hour|heure|hora|ora|godz|person|leute|people))""")
  // "von 9 bis 12:30 Uhr", "9-12:30": a bare start hour right before a clock time it ranges to.
  private val HOUR_TO_CLOCK = rx("""\b(?:(?:von|from|zwischen|between)\s+)?(\d{1,2})\s*(?:-|–|—|bis|to|till|until)\s*(?=\d{1,2}:\d{2}|\d{1,2}\.\d{2}\s*(?:uhr|h)\b)""")
  // "morgen ab 3": only used when a date is written and no other time was found ("ab 18 Jahren" has no date).
  // "Dinner Friday 7-ish?" is approximate. Require a plan context and exclude counts like "6ish people".
  private val APPROX_HOUR = rx("""(?<![\d:./-])\b(1[0-2]|[1-9])-?ish(?=\s*(?:$|[?!.;,]|at\b|on\b))""")
  private val MEAL_OR_MEETING = rx("""\b(?:breakfast|brunch|lunch|dinner|dinnr|meet|meeting|drinks|coffee|movie|party)\b""")
  private val AB_HOUR = rx("""\bab\s+(\d{1,2})(?![\d.:/,]|\s*(?:jahr|j\.|tag|woche|monat|%|€|euro|eur|person|leute|teilnehm|gäste|stück|stk|kg|km|grad|°|uhr|h\b|min|std|stunde|pers))""")
  private val DURATION = rx("""(?:\bdauer(?:t)?\s*(?:ca\.?|etwa|ungefähr|rund|circa)?\s*:?\s*|\bfür\s+(?:ca\.?\s+|etwa\s+|circa\s+)?|\bfor\s+(?:about\s+|around\s+|approx\.?\s+)?|\(\s*(?:ca\.?\s*)?)(\d{1,3}(?:[.,]\d{1,2})?|eine?|einer|an|one|two|three|zwei|drei|anderthalb|eineinhalb)\s*(minuten|min\.?|mins|minutes?|stunden?|std\.?|h|hours?|hrs?)(?![\p{L}])""")
  private val HALF_PAST_DE = rx("""\bhalb\s+(\d{1,2})\b""")
  // Colloquial quarters: "viertel nach 4" = 4:15, "viertel vor 5" = 4:45, "dreiviertel 5" = 4:45, regional "viertel 5" = 4:15.
  private val QUARTER_PAST = rx("""\b(?:viertel\s+nach|quarter\s+past|quarter\s+after)\s+(\d{1,2})\b(?![:.]\d)""")
  private val QUARTER_TO = rx("""\b(?:viertel\s+vor|quarter\s+to|quarter\s+till|quarter\s+of)\s+(\d{1,2})\b(?![:.]\d)""")
  private val THREE_QUARTER = rx("""\b(?:drei\s*viertel|dreiviertel)\s+(\d{1,2})\b(?![:.]\d)""")
  private val QUARTER_REGIONAL = rx("""(?<![a-zäöüß])viertel\s+(\d{1,2})\b(?![:.]\d)""")
  // ru: "в 15 часов", "в 3 часа дня", "в 7 вечера", "к 10", "в 15.30". The hit starts at the number, so "с 10 до 12"
  // keeps "до" between the two hours as the range word. Group 2: minutes, 3: "час", 4: part of the day.
  private val RU_HOUR = rx("""\b(?:в|во|к|около|с|со)\s+(\d{1,2})(?:[.:](\d{2}))?(?:\s*(час(?:а|ов)?|ч)\b\.?)?(?:\s+(утра|дня|вечера|ночи))?(?![\d.:/,])(?!\s*(?:раз|челов|лет|год|этаж|руб|минут|мин\b|кг|км|%|€|дн|день|недел|мес|штук|шт\b|процент|класс|кабинет|комнат|квартир|дом|корпус|ряд|мест|января|февраля|марта|апреля|мая|июня|июля|августа|сентября|октября|ноября|декабря))""")
  // "половина четвёртого" / "пол четвёртого" / "полчетвёртого" = 3:30 (half to the named hour, as German "halb 4").
  private val RU_HALF = rx("""\b(?:половин[аеу]|пол)\s*(первого|второго|третьего|четв[её]ртого|пятого|шестого|седьмого|восьмого|девятого|десятого|одиннадцатого|двенадцатого)\b""")
  private val RU_ORDINAL_HOURS = mapOf(
    "первого" to 1, "второго" to 2, "третьего" to 3, "четвёртого" to 4, "четвертого" to 4, "пятого" to 5, "шестого" to 6,
    "седьмого" to 7, "восьмого" to 8, "девятого" to 9, "десятого" to 10, "одиннадцатого" to 11, "двенадцатого" to 12,
  )
  // tr: "saat 15.00", "saat 15:30'da", "saat 3'te"; without "saat" only with the case suffix after an apostrophe ("7'de").
  private val TR_SAAT = rx("""\bsaat\s+(\d{1,2})(?:[.:](\d{2}))?(?:['’]?(?:te|ta|de|da|den|dan|ten|tan|e|a|ye|ya))?(?![\p{L}\d])""")
  private val TR_SUFFIX_HOUR = rx("""(?<![\d.:])\b(\d{1,2})(?:[.:](\d{2}))?['’](?:te|ta|de|da|den|dan|ten|tan|e|a|ye|ya)\b""")

  // Chinese and Japanese: no spaces, so no \b. Numbers are ASCII after [foldWidth]; Chinese numerals for hours too.
  private const val CN_NUM = """[零一二两兩三四五六七八九十]{1,3}"""
  private val CJK_YMD = Regex("""(\d{4})\s*年\s*(\d{1,2})\s*月\s*(\d{1,2})\s*[日号號]""")
  private val CJK_MD = Regex("""(?<!\d)(\d{1,2})\s*月\s*(\d{1,2})\s*[日号號]""")
  // A lone day ("5日に", "5号见"): not "3日間"/"3日后" (durations, relative), not "3号楼"/"5号线" (building, line).
  private val CJK_D = Regex("""(?<![\d月])(\d{1,2})\s*[日号號](?![間间后後前以之楼樓线線车車房桌门門院口馆館厅廳室机機位])""")
  private val CJK_DAY3 = Regex("""大后天|大後天|しあさって|明々後日|明明後日""")
  private val CJK_DAY_AFTER = Regex("""(?<!大)(?:后天|後天)|明後日|あさって""")
  private val CJK_TONIGHT = Regex("""今晚|今夜|今晩|今天晚上|今天夜里|今日の夜|今日の晩""")
  private val CJK_TOMORROW = Regex("""明天|明日|あした|明晚|明晩|明早""")
  private val CJK_TODAY = Regex("""今天|今日|きょう""")
  private val CJK_NEXT_WEEK = Regex("""下周|下週|下星期|下个星期|下個星期|下礼拜|下禮拜|来週""")
  private val CJK_WEEKEND = Regex("""周末|週末""")
  private val CJK_IN_N = Regex("""(\d{1,3}|$CN_NUM)\s*(?:个|個)?\s*(週間|星期|礼拜|禮拜|小时|小時|時間|分钟|分鐘|天|日|周|週|分)\s*(?:以后|以後|之后|之後|后|後)""")
  // zh "下周五", "这周五", "星期天", "周日"; not "一周一次" (once a week).
  private val ZH_WEEKDAY = Regex("""(下下|下|这|這|本|上)?(?:个|個)?(?:星期|周|週|礼拜|禮拜)([一二三四五六日天])(?![次遍回])""")
  // ja "金曜日", "来週の金曜", "次の土曜日".
  private val JA_WEEKDAY = Regex("""(再来週|来週|今週|先週|次|今度)?の?\s*([月火水木金土日])曜(?:日)?""")
  private val CJK_DAY_CHARS = mapOf(
    '一' to DayOfWeek.MONDAY, '二' to DayOfWeek.TUESDAY, '三' to DayOfWeek.WEDNESDAY, '四' to DayOfWeek.THURSDAY,
    '五' to DayOfWeek.FRIDAY, '六' to DayOfWeek.SATURDAY, '日' to DayOfWeek.SUNDAY, '天' to DayOfWeek.SUNDAY,
    '月' to DayOfWeek.MONDAY, '火' to DayOfWeek.TUESDAY, '水' to DayOfWeek.WEDNESDAY, '木' to DayOfWeek.THURSDAY,
    '金' to DayOfWeek.FRIDAY, '土' to DayOfWeek.SATURDAY,
  )
  // "下午3点半", "晚上8点", "3点15分", "十点"; group 1 part of the day, 2 hour, 3 "钟", 4 "半"/"一刻"/"三刻", 5 minutes
  // (a Chinese numeral below ten only with "分": "12点一起" is "together at 12", not 12:01).
  private val ZH_TIME = Regex("""(上午|早上|早晨|清晨|凌晨|中午|下午|傍晚|晚上|夜里|夜裡)?\s*(\d{1,2}|$CN_NUM)\s*[点點](?:\s*(钟|鐘))?(?:\s*(半|一刻|三刻)|\s*(\d{1,2}|[一二两三四五]?十[一二三四五六七八九]?|$CN_NUM(?=\s*分))\s*分?)?""")
  // "3点建议" (three points), "3点内容": a bare number before such a word is no clock time.
  private val ZH_POINTS_AFTER = Regex("""^\s*(?:建议|建議|意见|意見|要|个|個|项|項|条|條|方面|内容|內容|注意)""")
  // "午後3時", "夜7時半", "15時30分"; not "3時間" (three hours).
  private val JA_TIME = Regex("""(午前|午後|朝|昼|夕方|夜|晩)?\s*(\d{1,2})\s*時(?!間)(?:\s*(半)|\s*(\d{1,2})\s*分)?""")
  private val CJK_PM = setOf("下午", "傍晚", "晚上", "夜里", "夜裡", "午後", "夕方", "夜", "晩")
  private val CJK_NOON_PART = setOf("中午", "昼")
  private val CJK_EVENING = Regex("""晚上|今晚|明晚|夜里|夜裡|傍晚|夕方|今夜|今晩|明晩|の夜|の晩""")
  private val CJK_MORNING = Regex("""上午|早上|早晨|清晨|午前|朝""")
  private val CJK_AFTERNOON = Regex("""下午|午後|昼過ぎ""")
  private val CJK_NOON = Regex("""中午|正午|お昼|昼""")

  /** Chinese numerals up to 99 ("十" 10, "十二" 12, "二十五" 25, "两" 2); ASCII digits as they are. */
  internal fun cnNumber(s: String): Int? {
    s.toIntOrNull()?.let { return it }
    val d = mapOf('零' to 0, '一' to 1, '二' to 2, '两' to 2, '兩' to 2, '三' to 3, '四' to 4, '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9)
    val ten = s.indexOf('十')
    if (ten < 0) return if (s.length == 1) d[s[0]] else null
    val tens = if (ten == 0) 1 else d[s[0]] ?: return null
    val ones = if (ten == s.length - 1) 0 else d[s[ten + 1]] ?: return null
    return tens * 10 + ones
  }

  private fun isCjk(cp: Int): Boolean {
    val script = Character.UnicodeScript.of(cp)
    return script == Character.UnicodeScript.HAN || script == Character.UnicodeScript.HIRAGANA || script == Character.UnicodeScript.KATAKANA ||
      // "〜" stays: it joins two times ("15:00〜17:00").
      Character.UnicodeBlock.of(cp) == Character.UnicodeBlock.CJK_SYMBOLS_AND_PUNCTUATION && cp != '〜'.code
  }

  /** Full-width ASCII ("１５：００") → ASCII, ideographic space → space. Same length, so spans stay valid. */
  private fun foldWidth(text: String): String {
    if (text.none { it in '！'..'～' || it == '　' }) return text
    return buildString(text.length) {
      text.forEach { c -> append(if (c in '！'..'～') (c - 0xFEE0) else if (c == '　') ' ' else c) }
    }
  }

  /**
   * The text for the patterns of the other languages: Chinese/Japanese characters become spaces (same length), so
   * "明天15:00" gives "15:00" the word boundary its pattern needs. The CJK patterns read the unmasked text.
   */
  private fun maskCjk(text: String): String {
    val sb = StringBuilder(text.length)
    var i = 0
    while (i < text.length) {
      val cp = text.codePointAt(i)
      val n = Character.charCount(cp)
      if (isCjk(cp)) repeat(n) { sb.append(' ') } else sb.append(text, i, i + n)
      i += n
    }
    return sb.toString()
  }

  internal fun hasCjk(text: String): Boolean = text.codePoints().anyMatch { isCjk(it) }

  private val NOON = rx("""\b(mittag|mittags|noon|midi|mediodía|mediodia|mezzogiorno|meio-dia|południe|poludnie|полдень|в обед|öğle|öğlen|ogle|oglen)\b""")
  private val RANGE_SEP = rx("""^\s*(?:-|–|—|~|〜|bis|to|till|until|à|a|al|alle|às|ate|até|do|до|から|到|至)\s*$""")
  // "zwischen 14:00 und 16:00", "between 2pm and 4pm": "und"/"and" joins two times only after "zwischen"/"between".
  private val AND_SEP = rx("""^\s*(?:und|and)\s*$""")
  private val BETWEEN_BEFORE = rx("""\b(?:zwischen|between)\s+$""")

  /**
   * Time zone written right after the time ("17:00 CET", "3pm EST", "10 Uhr MEZ", "18:00 UTC+2"). Upper case only, so
   * words like "west" or "est" never count. Abbreviations stand for their region's local time all year ("CET" is
   * often written in summer too), only UTC/GMT (with an optional offset) are fixed. Ambiguous ones (CST, IST, BST …)
   * are left out on purpose: the time then stays as written.
   */
  private val TZ_AFTER = rx("""^\s*\(?((?:UTC|GMT)\s*[+-]\s*\d{1,2}(?::?\d{2})?|UTC|GMT|CET|CEST|MEZ|MESZ|WET|WEST|WEZ|WESZ|EET|EEST|OEZ|OESZ|EST|EDT|PST|PDT)\b\)?""", ignoreCase = false)
  private val TZ_OFFSET = Regex("""^(?:UTC|GMT)\s*([+-])\s*(\d{1,2})(?::?(\d{2}))?$""")
  private val TZ_REGIONS: Map<String, ZoneId> = buildMap {
    fun put(zone: String, vararg names: String) = names.forEach { put(it, ZoneId.of(zone)) }
    put("UTC", "UTC", "GMT")
    put("Europe/Berlin", "CET", "CEST", "MEZ", "MESZ")
    put("Europe/Lisbon", "WET", "WEST", "WEZ", "WESZ")
    put("Europe/Athens", "EET", "EEST", "OEZ", "OESZ")
    put("America/New_York", "EST", "EDT")
    put("America/Los_Angeles", "PST", "PDT")
  }

  internal fun zoneOf(abbreviation: String): ZoneId? {
    val a = abbreviation.replace(" ", "")
    TZ_OFFSET.matchEntire(a)?.let { m ->
      val h = m.groupValues[2].toInt()
      val min = m.groupValues[3].ifEmpty { "0" }.toInt()
      if (h > 14 || min > 59) return null
      val total = (h * 3600 + min * 60) * if (m.groupValues[1] == "-") -1 else 1
      return ZoneOffset.ofTotalSeconds(total)
    }
    return TZ_REGIONS[a]
  }

  private val EVENING = rx("""\b(abend|abends|evening|tonight|soir|soirée|noche|sera|stasera|noite|wieczór|wieczorem|nachmittag|nachmittags|afternoon|après-midi|apres-midi|tarde|pomeriggio|po południu|вечером|вечера|вечер|akşam|akşamı|aksam|aksami|akşamüstü|öğleden sonra|ogleden sonra|днём|днем)\b""")
  private val MORNING = rx("""\b(morgens|früh|frueh|vormittag|vormittags|morning|matin|matinée|por la mañana|de la mañana|mattina|mattino|manhã|de manhã|rano|rana|утром|утра|sabah|sabahı|sabahi|sabahleyin)\b""")
  private val AFTERNOON = rx("""\b(nachmittag|nachmittags|afternoon|après-midi|apres-midi|por la tarde|pomeriggio|à tarde|a tarde|po południu|днём|днем|после обеда|öğleden sonra|ogleden sonra)\b""")

  private const val DAY_WORDS = """montag|dienstag|mittwoch|donnerstag|freitag|samstag|sonntag|sonnabend|monday|tuesday|wednesday|thursday|friday|saturday|sunday|wochenende|weekend"""

  /**
   * Greetings and wishes that contain date words but name no date: "Guten Morgen", "Schönen Abend", "Happy Friday",
   * "Möge Gott uns heute und jeden Tag …". They are blanked out (same length, so spans stay valid) before parsing.
   */
  private val GREETING = rx(
    """(?<![\p{L}])(?:""" +
      """guten\s+(?:morgen|tag|abend)|gute\s+nacht|good\s+(?:morning|afternoon|evening|night)|""" +
      """(?:einen\s+|ein\s+)?(?:schönen|schoenen|schönes|schoenes|gesegneten|gesegnetes|frohen|frohes|angenehmen|entspannten|erholsamen|guten)\s+(?:abend|nachmittag|vormittag|morgen|tag|$DAY_WORDS)(?:\s+(?:noch|euch|dir|allen|zusammen))?|""" +
      """(?:have\s+a\s+)?(?:nice|good|great|lovely|blessed|happy)\s+(?:day|evening|morning|afternoon|$DAY_WORDS)|""" +
      """heute\s+und\s+(?:jeden\s+tag|immer|für\s+immer)|today\s+and\s+(?:every\s+day|always)|""" +
      """buona\s+sera|buongiorno|buenas\s+(?:noches|tardes)|buenos\s+d[ií]as|boa\s+(?:noite|tarde)|bom\s+dia|bonne\s+(?:soirée|soiree|nuit|journée|journee)|dobry\s+wieczór|dzień\s+dobry|""" +
      """добр(?:ое|ый|ой)\s+(?:утро|вечер|день|ночи)|спокойной\s+ночи|хорошего\s+(?:дня|вечера)|iyi\s+(?:akşamlar|aksamlar|geceler|günler|gunler|sabahlar)|günaydın|gunaydin""" +
      """)(?![\p{L}])""",
  )

  /** "Morgen!" / "Morgen, ihr Lieben" at the start of a line is short for "Guten Morgen". */
  private val MORNING_GREETING = rx("""(?m)^\s*(?:morgen|moin|mahlzeit)\s*(?=[!,.]|$)""")

  /** Chinese and Japanese greetings ("晚上好", "おはよう"): no word boundaries in these scripts. */
  private val GREETING_CJK = Regex("""早上好|早安|晚上好|晚安|下午好|中午好|おはよう(?:ございます)?|こんばんは|こんにちは|おやすみ(?:なさい)?""")

  internal fun maskGreetings(text: String): String {
    var t = text
    for (r in listOf(GREETING, MORNING_GREETING, GREETING_CJK)) {
      t = r.replace(t) { m -> " ".repeat(m.value.length) }
    }
    return t
  }


  // ---- Deadlines and asides (Erkennung 15.12.2026) ------------------------------------------------------------------
  // "Für heute das Teammeeting ab 19:15 Uhr (weil Anmeldeschluss ist der 20.12.2026)": the deadline's date is no appointment
  // day when the message names the day or time of the appointment elsewhere.

  private const val DATE_TOKEN =
    """(?:\d{4}-\d{2}-\d{2}|\d{1,2}\.\s?\d{1,2}\.(?:\s?\d{2,4})?|\d{1,2}\.?\s+(?:jan|feb|mär|maer|mar|apr|mai|may|jun|jul|aug|sep|okt|oct|nov|dez|dec)\p{L}*\.?(?:\s+\d{4})?)"""
  private const val DEADLINE_NOUN =
    """(?:bestell|anmelde|einsende|melde|annahme|redaktions|buchungs|teilnahme|abgabe|bewerbungs|zahlungs)schluss|""" +
      """(?:abgabe|anmelde|rückmelde|zahlungs|bewerbungs)?frist|deadline|fälligkeit|fällig|gültig\s+bis|""" +
      """(?:anmeldung|anmeldungen|rückmeldung|zahlung|bestellung|bestellungen)\s+(?:bitte\s+)?bis|bis\s+(?:zum|spätestens)|""" +
      """spätestens(?:\s+(?:am|bis))?|order\s+by|register\s+by|registration\s+(?:closes|deadline)|rsvp\s+by|valid\s+until|due\s+(?:date|by|on)"""
  private val DATE_TOKEN_RX = rx(DATE_TOKEN)
  private val ASIDE_DEADLINE = rx("""(?<![\p{L}])($DEADLINE_NOUN)(?![\p{L}])[^.!?\n()]{0,30}?($DATE_TOKEN)""")
  private val ASIDE_PAREN = rx("""\((?:weil|da|denn|wegen|because|since|as|nb|hinweis|info)\b[^)]*\)?""")
  private val RANGE_BEFORE = rx("""\b(?:vom|von|ab|from|zwischen|between)\b[^.!?\n]{0,20}$""")
  private val CLOCK_ANY = rx("""\b(?:[01]?\d|2[0-3])[:.][0-5]\d\b|\b(?:[01]?\d|2[0-3])\s*uhr\b|\b(?:1[0-2]|0?[1-9])\s*(?:am|pm)\b""")
  private val DATE_ANCHOR = rx(
    """\b(?:heute|morgen|übermorgen|today|tomorrow|tonight|montag|dienstag|mittwoch|donnerstag|freitag|samstag|sonntag|""" +
      """monday|tuesday|wednesday|thursday|friday|saturday|sunday)\b|$DATE_TOKEN""",
  )

  private fun blank(t: String, r: IntRange) = t.substring(0, r.first) + " ".repeat(r.last - r.first + 1) + t.substring(r.last + 1)

  /** Where [text] names a deadline or an aside with a date that is not the appointment's day (empty: none, or no other day). */
  internal fun asideRanges(text: String): List<IntRange> {
    val ranges = mutableListOf<IntRange>()
    ASIDE_DEADLINE.findAll(text).forEach { m ->
      // "vom 15. bis zum 20.12." is a span of days, no deadline.
      val noun = m.groupValues[1].lowercase()
      if (noun.startsWith("bis") && RANGE_BEFORE.containsMatchIn(text.substring(maxOf(0, m.range.first - 25), m.range.first))) return@forEach
      ranges += m.range
    }
    ASIDE_PAREN.findAll(text).forEach { m -> if (DATE_TOKEN_RX.containsMatchIn(m.value)) ranges += m.range }
    if (ranges.isEmpty()) return ranges
    var rest = text
    ranges.forEach { rest = blank(rest, it) }
    // Only when the message names the appointment's day or time elsewhere; otherwise the deadline is all there is (a task).
    return if (DATE_ANCHOR.containsMatchIn(rest) || CLOCK_ANY.containsMatchIn(rest)) ranges else emptyList()
  }

  internal fun maskAsides(text: String): String {
    var t = text
    asideRanges(text).forEach { t = blank(t, it) }
    return t
  }

  /**
   * The deadline [text] names besides the appointment, as a line for the notes ("Anmeldeschluss: 20.12.2026"), with its
   * day when it can be read without guessing the year. Null when there is none (or it is the only day in the message).
   */
  fun asideDeadline(text: String): Pair<LocalDate?, String>? {
    val ranges = asideRanges(text)
    if (ranges.isEmpty()) return null
    val m = ASIDE_DEADLINE.findAll(text).firstOrNull { mm -> ranges.any { r -> mm.range.first >= r.first && mm.range.last <= r.last } } ?: return null
    val noun = m.groupValues[1].trim().replace(Regex("""\s+"""), " ")
    val dateText = m.groupValues[2].trim()
    val low = noun.lowercase()
    val german = TextLang.of(text) == TextLang.DE
    val line = when {
      low.endsWith("schluss") || low.endsWith("frist") || low == "deadline" || low.startsWith("fällig") ->
        noun.replaceFirstChar { it.uppercase() } + ": " + dateText
      low.startsWith("bis") || low.startsWith("spätestens") || low.startsWith("due") -> (if (german) "Frist" else "Deadline") + ": " + dateText
      else -> noun.replaceFirstChar { it.uppercase() } + " " + dateText
    }
    val day = Regex("""^(\d{1,2})\.\s?(\d{1,2})\.\s?(\d{2,4})$""").find(dateText)?.let { d ->
      val y = d.groupValues[3].toInt().let { if (it < 100) 2000 + it else it }
      runSafely { LocalDate.of(y, d.groupValues[2].toInt(), d.groupValues[1].toInt()) }.getOrNull()
    } ?: Regex("""^(\d{4})-(\d{2})-(\d{2})$""").find(dateText)?.let { d ->
      runSafely { LocalDate.of(d.groupValues[1].toInt(), d.groupValues[2].toInt(), d.groupValues[3].toInt()) }.getOrNull()
    }
    return day to line
  }

  /**
   * [explicitAmPm]: am/pm was written. [explicit24h]: the writing leaves no doubt it is a 24h clock time
   * ("06:45", "6:45 Uhr"), so the afternoon heuristic must not move it.
   */
  private data class TimeHit(val range: IntRange, val time: LocalTime, val explicitAmPm: Boolean, val explicit24h: Boolean = false)

  private val STARTS_NOW = rx(
    """\b(?:startet|beginnt|geht)\s+(?:jetzt|gerade|los)\b|\bjetzt\s+(?:gleich\s+)?(?:los|startet|beginnt)\b|\b(?:starts?|starting|begins?|beginning)\s+(?:right\s+)?now\b""",
  )

  fun parse(
    raw: String,
    now: LocalDateTime,
    dayFirst: Boolean = true,
    provisionalContextDate: LocalDate? = null,
    /** The phone's time zone: a time written with another zone ("17:00 EST") is converted to it. */
    zone: ZoneId = ZoneId.systemDefault(),
  ): ParsedWhen {
    val src = maskAsides(maskGreetings(foldWidth(raw.replace('\u00A0', ' ')))).let { t ->
      if (RESCHEDULE.containsMatchIn(t)) {
        OLD_DATE.replace(OLD_DATE_BEFORE_NEW.replace(t) { m -> " ".repeat(m.value.length) }) { m -> " ".repeat(m.value.length) }
      } else t
    }
    // Chinese/Japanese: their own patterns read [src], all others the text with the CJK characters blanked out.
    val cjk = hasCjk(src)
    val text = if (cjk) maskCjk(src) else src
    val spans = mutableListOf<IntRange>()
    var date: LocalDate? = null
    var endDate: LocalDate? = null
    var dateRange: IntRange? = null
    var vagueTime: LocalTime? = null
    var isProvisionalDay = false
    var ordinalDay: Int? = null
    val today = now.toLocalDate()

    fun setDate(d: LocalDate?, r: IntRange, isProvisional: Boolean = false) {
      if (d != null && date == null) {
        date = d
        dateRange = r
        if (isProvisional) isProvisionalDay = true
      }
      if (d != null) spans += r
    }

    fun fixYear(day: Int, month: Int, year: String?): LocalDate? {
      if (year.isNullOrEmpty()) {
        // Without a year the nearest reading wins: a date of the last weeks stays in the past ("Fotos vom 14.11.",
        // "danke für den 21.11." – the event is then ignored as past), anything older means the coming year
        // (in November "am 3.1." is January next year, in January "am 28.12." the December just gone).
        val earliest = today.minusDays(RECENT_PAST_DAYS)
        return (-1..1).asSequence()
          .mapNotNull { runSafely { LocalDate.of(today.year + it, month, day) }.getOrNull() }
          .firstOrNull { !it.isBefore(earliest) }
      }
      val y = if (year.length == 2) 2000 + year.toInt() else year.toInt()
      return runSafely { LocalDate.of(y, month, day) }.getOrNull()
    }

    // 0) Date ranges (multi-day appointments)
    RANGE_DAY_MONTH.find(text)?.let { m ->
      val mo = MONTHS[m.groupValues[3].lowercase()] ?: return@let
      val y = m.groupValues[4].ifEmpty { null }
      val d1 = fixYear(m.groupValues[1].toInt(), mo, y)
      val d2 = fixYear(m.groupValues[2].toInt(), mo, y)
      if (d1 != null && d2 != null && !d2.isBefore(d1)) {
        setDate(d1, m.range)
        endDate = d2
        spans += m.range
      }
    }
    if (endDate == null) {
      RANGE_MONTH_DAYS.find(text)?.let { m ->
        val mo = MONTHS[m.groupValues[1].lowercase()] ?: return@let
        val y = m.groupValues[4].ifEmpty { null }
        val d1 = fixYear(m.groupValues[2].toInt(), mo, y)
        val d2 = fixYear(m.groupValues[3].toInt(), mo, y)
        if (d1 != null && d2 != null && d2.isAfter(d1)) {
          setDate(d1, m.range)
          endDate = d2
          spans += m.range
        }
      }
    }
    if (endDate == null) {
      RANGE_DOT_DATES.find(text)?.let { m ->
        val d1 = fixYear(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].ifEmpty { null })
        val d2 = fixYear(m.groupValues[4].toInt(), m.groupValues[5].toInt(), m.groupValues[6].ifEmpty { null })
        if (d1 != null && d2 != null && !d2.isBefore(d1)) {
          setDate(d1, m.range)
          endDate = d2
          spans += m.range
        }
      }
    }
    if (endDate == null) {
      RANGE_SHORT_DOT.find(text)?.let { m ->
        val mo = m.groupValues[3].toInt()
        val y = m.groupValues[4].ifEmpty { null }
        val d1 = fixYear(m.groupValues[1].toInt(), mo, y)
        val d2 = fixYear(m.groupValues[2].toInt(), mo, y)
        if (d1 != null && d2 != null && !d2.isBefore(d1)) {
          setDate(d1, m.range)
          endDate = d2
          spans += m.range
        }
      }
    }
    if (endDate == null) {
      RANGE_WEEKDAY.find(text)?.let { m ->
        val w1 = WEEKDAYS[m.groupValues[1].lowercase()]
        val w2 = WEEKDAYS[m.groupValues[2].lowercase()]
        if (w1 != null && w2 != null) {
          val d1 = today.with(TemporalAdjusters.nextOrSame(w1))
          var d2 = d1.with(TemporalAdjusters.nextOrSame(w2))
          if (d2 == d1) d2 = d2.plusWeeks(1)
          setDate(d1, m.range)
          endDate = d2
          spans += m.range
        }
      }
    }

    // 1) Absolute dates.
    ISO_DATE.find(text)?.let { m ->
      setDate(runSafely { LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }.getOrNull(), m.range)
    }
    DAY_MONTH.find(text)?.let { m ->
      val mo = MONTHS[m.groupValues[2].lowercase()] ?: return@let
      setDate(fixYear(m.groupValues[1].toInt(), mo, m.groupValues[3]), m.range)
    }
    MONTH_DAY.find(text)?.let { m ->
      val mo = MONTHS[m.groupValues[1].lowercase()] ?: return@let
      setDate(fixYear(m.groupValues[2].toInt(), mo, m.groupValues[3]), m.range)
    }
    DOT_DATE.find(text)?.let { m ->
      val d = m.groupValues[1].toInt(); val mo = m.groupValues[2].toInt()
      val resolved = if (d in 1..31 && mo in 1..12) fixYear(d, mo, m.groupValues[3]) else null
      // A two-digit year far in the past ("1.5.15") is almost always a version number, not an appointment.
      if (resolved != null && m.groupValues[3].length == 2 && resolved.year < today.year - 1) return@let
      // "saat 10.12", "в 10.12": a clock time in Turkish and Russian, no date.
      if (m.groupValues[3].isEmpty() && SAAT_BEFORE.containsMatchIn(text.substring(maxOf(0, m.range.first - 6), m.range.first))) return@let
      setDate(resolved, m.range)
    }
    SHORT_DOT_DATE.find(text)?.let { m ->
      val d = m.groupValues[1].toInt(); val mo = m.groupValues[2].toInt()
      if (d in 1..31 && mo in 1..12) setDate(fixYear(d, mo, null), m.range)
    }
    SLASH_DATE.find(text)?.let { m ->
      var a = m.groupValues[1].toInt(); var b = m.groupValues[2].toInt()
      // English text without a year, both readings possible ("on 12/8"): the US order (month/day) when it is the
      // nearer upcoming date, so a reminder sent on 30 Nov means 8 Dec, not 12 Aug next year (Erkennungstest, en-04).
      val usFirst = dayFirst && a <= 12 && b <= 12 && a != b && m.groupValues[3].isEmpty() && looksEnglish(text) &&
        fixYear(b, a, null).let { us -> us != null && !us.isBefore(today) && fixYear(a, b, null).let { eu -> eu == null || eu.isBefore(today) || us.isBefore(eu) } }
      // Chinese and Japanese write month/day ("12/5（土）").
      if (!dayFirst || usFirst || cjk || b > 12) { val t = a; a = b; b = t }
      if (a > 12 && b > 12) return@let
      if (a in 1..31 && b in 1..12) setDate(fixYear(a, b, m.groupValues[3]), m.range)
    }
    if (cjk) {
      CJK_YMD.find(src)?.let { m ->
        setDate(runSafely { LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }.getOrNull(), m.range)
      }
      CJK_MD.find(src)?.let { m ->
        val mo = m.groupValues[1].toInt(); val d = m.groupValues[2].toInt()
        if (mo in 1..12 && d in 1..31) setDate(fixYear(d, mo, null), m.range)
      }
    }
    for ((r, md) in HOLIDAYS) {
      // The holiday is the event's name ("Silvester feiern wir …"): it stays in the title, so its span is not kept.
      r.find(text)?.let { m -> setDate(fixYear(md.second, md.first, null), m.range); spans.remove(m.range) }
    }

    // "Für heute das Teammeeting ab 19:15 Uhr … am 24.12.": a relative day right at the clock time names the appointment's
    // day, a date elsewhere in the message is something else (Erkennung 15.12.2026).
    if (date != null && dateRange != null) {
      val rel = listOfNotNull(TONIGHT.find(text), TOMORROW.find(text), TODAY.find(text), DAY_AFTER.find(text)).minByOrNull { it.range.first }
      if (rel != null) {
        val absRange = dateRange!!
        val clocks = CLOCK_ANY.findAll(text).filter { c -> spans.none { s -> c.range.first <= s.last && s.first <= c.range.last } }.toList()
        fun gap(a: IntRange, b: IntRange) = if (a.last < b.first) b.first - a.last else if (b.last < a.first) a.first - b.last else 0
        val relGap = clocks.minOfOrNull { gap(rel.range, it.range) }
        val absGap = clocks.minOfOrNull { gap(absRange, it.range) }
        if (relGap != null && absGap != null && relGap <= 25 && relGap < absGap) {
          date = null
          dateRange = null
        }
      }
    }

    // 2) Relative dates.
    DAY_AFTER.find(text)?.let { setDate(today.plusDays(2), it.range) }
    TONIGHT.find(text)?.let { setDate(today, it.range); vagueTime = LocalTime.of(19, 0) }
    if (date == null) TOMORROW.find(text)?.let { setDate(today.plusDays(1), it.range) }
    if (date == null) TODAY.find(text)?.let { setDate(today, it.range) }
    if (cjk) {
      CJK_DAY3.find(src)?.let { setDate(today.plusDays(3), it.range) }
      CJK_DAY_AFTER.find(src)?.let { setDate(today.plusDays(2), it.range) }
      CJK_TONIGHT.find(src)?.let { setDate(today, it.range); vagueTime = LocalTime.of(19, 0) }
      if (date == null) CJK_TOMORROW.find(src)?.let { setDate(today.plusDays(1), it.range) }
      if (date == null) CJK_TODAY.find(src)?.let { setDate(today, it.range) }
      if (date == null) CJK_D.find(src)?.let { m ->
        val day = m.groupValues[1].toInt()
        if (day in 1..31) {
          val target = if (today.dayOfMonth <= day) today.withDayOfMonth(minOf(day, today.lengthOfMonth()))
          else nextDayOfMonth(today, day)
          setDate(target, m.range)
          if (date == target) ordinalDay = day
        }
      }
    }
    if (date == null) {
      (DAY_ORDINAL_CURRENT_OR_NEXT.find(text) ?: DER_ORDINAL.find(text))?.let { m ->
        val day = m.groupValues[1].toIntOrNull()
        if (day != null && day in 1..31) {
          val targetDate = if (provisionalContextDate != null) {
            val maxDay = provisionalContextDate.lengthOfMonth()
            provisionalContextDate.withDayOfMonth(minOf(day, maxDay))
          } else if (today.dayOfMonth <= day) {
            val maxDay = today.lengthOfMonth()
            today.withDayOfMonth(minOf(day, maxDay))
          } else {
            val nextMonth = today.plusMonths(1)
            val maxDay = nextMonth.lengthOfMonth()
            nextMonth.withDayOfMonth(minOf(day, maxDay))
          }
          setDate(targetDate, m.range)
          if (provisionalContextDate == null && date == targetDate) ordinalDay = day
        }
      }
    }
    // Lone month without day: Fallback to 1st of month + Jahreswechsel-Logik + isProvisionalDay = true
    if (date == null) {
      MONTH_ONLY.find(text)?.let { m ->
        val mo = MONTHS[m.groupValues[1].lowercase()]
        if (mo != null) {
          val explicitYear = m.groupValues[2].takeIf { it.isNotBlank() }?.toIntOrNull()
          val resolvedYear = when {
            explicitYear != null -> explicitYear
            mo < today.monthValue -> today.year + 1
            else -> today.year
          }
          val targetDate = LocalDate.of(resolvedYear, mo, 1)
          setDate(targetDate, m.range, isProvisional = true)
        }
      }
    }
    var weekdayHitDate: LocalDate? = null
    // A plain weekday that falls on today ("Thursday 2pm" said on Thursday afternoon): moved a week on below when the
    // time has passed already.
    var weekdayMayBeNextWeek = false
    val weekdayHits = WEEKDAY.findAll(text).filter { m ->
      // "mar"/"sat"/"sun" etc. are only accepted as weekday when written as a standalone token.
      val w = m.groupValues[2].lowercase()
      val prefixed = m.groupValues[1].isNotEmpty()
      if (w in AMBIGUOUS_WEEKDAYS && !prefixed) {
        AMBIGUOUS_WEEKDAY_TAIL.toPattern().matcher(text).region(m.range.last + 1, text.length).lookingAt() ||
          AMBIGUOUS_WEEKDAY_HEAD.containsMatchIn(text.substring(maxOf(0, m.range.first - 12), m.range.first))
      } else {
        w.length > 3 || prefixed
      }
    }.toList()
    // "sie war Montag schon hier", "Monday was great": a weekday told in the past tense is a look back. The next weekday
    // that is not ("Montag hatte ich keine Zeit, aber Mittwoch geht") is the date; with only looks back, the first one is
    // taken as the day before today (ignored as past later on), like "letzten Montag".
    val toldInPast: (MatchResult) -> Boolean = { m -> m.groupValues[1].isEmpty() && inPastClause(text, m.range) }
    (weekdayHits.firstOrNull { !toldInPast(it) } ?: weekdayHits.firstOrNull())?.let { m ->
      val dow = WEEKDAYS[m.groupValues[2].lowercase()] ?: return@let
      val prefix = m.groupValues[1].lowercase().ifEmpty { if (toldInPast(m)) "letzten" else "" }
      val next = prefix.isNotEmpty() && prefix !in THIS_WEEKDAY_PREFIX && prefix !in PAST_WEEKDAY_PREFIX
      var d = today.with(TemporalAdjusters.nextOrSame(dow))
      if (d == today && next) d = d.plusWeeks(1)
      // "letzten Freitag", "last Monday": the day before today, a look back (ignored as past later on).
      if (prefix in PAST_WEEKDAY_PREFIX) d = today.with(TemporalAdjusters.previous(dow))
      if (prefix.isEmpty() && d == today) weekdayMayBeNextWeek = true
      var range = m.range
      // "viernes 27": the weekday names the 27th, taken when that day really is such a weekday this or next month.
      val tail = WEEKDAY_DAY_TAIL.toPattern().matcher(text).region(m.range.last + 1, text.length)
      if (tail.lookingAt()) {
        val day = tail.group(1).toInt()
        val match = (0L..1L).asSequence()
          .map { today.withDayOfMonth(1).plusMonths(it) }
          .filter { day <= it.lengthOfMonth() }
          .map { it.withDayOfMonth(day) }
          .firstOrNull { !it.isBefore(today) && it.dayOfWeek == dow }
        if (match != null) { d = match; range = m.range.first until tail.end() }
      }
      weekdayHitDate = d
      setDate(d, range)
    }
    if (weekdayHitDate == null) {
      WEEKDAY_ABBR_DE.findAll(text).firstOrNull { m ->
        // "So" is also "so" at the start of a sentence: only "So." or "So 6.12." count.
        m.groupValues[1] != "So" || m.groupValues[2] == "." || m.groupValues[3].endsWith(".")
      }?.let { m ->
        val dow = ABBR_DAYS.getValue(m.groupValues[1])
        val d = today.with(TemporalAdjusters.nextOrSame(dow))
        if (d == today) weekdayMayBeNextWeek = true
        weekdayHitDate = d
        setDate(d, m.range)
      }
    }
    if (weekdayHitDate == null) {
      WEEKDAY_ABBR_AFTER_PREP.find(text)?.let { m ->
        val dow = ABBR_DAYS.getValue(m.groupValues[1])
        val d = today.with(TemporalAdjusters.nextOrSame(dow))
        if (d == today) weekdayMayBeNextWeek = true
        weekdayHitDate = d
        setDate(d, m.range)
      }
    }
    if (weekdayHitDate == null && cjk) {
      // "下周五" / "来週の金曜日": that weekday of next week; "这周五" / "今週の金曜": of this week; otherwise the next one.
      val m = listOfNotNull(ZH_WEEKDAY.find(src), JA_WEEKDAY.find(src)).minByOrNull { it.range.first }
      if (m != null) {
        val dow = CJK_DAY_CHARS.getValue(m.groupValues[2][0])
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val d = when (m.groupValues[1]) {
          "下", "来週" -> monday.plusWeeks(1).with(TemporalAdjusters.nextOrSame(dow))
          "下下", "再来週" -> monday.plusWeeks(2).with(TemporalAdjusters.nextOrSame(dow))
          "这", "這", "本", "今週" -> monday.with(TemporalAdjusters.nextOrSame(dow))
          "上", "先週" -> monday.minusWeeks(1).with(TemporalAdjusters.nextOrSame(dow))
          "次", "今度" -> today.with(TemporalAdjusters.next(dow))
          else -> today.with(TemporalAdjusters.nextOrSame(dow)).also { if (it == today) weekdayMayBeNextWeek = true }
        }
        weekdayHitDate = d
        setDate(d, m.range)
      }
    }
    fun addRelative(n: Int, unit: String, range: IntRange) {
      when (unit) {
        "week" -> { date = (weekdayHitDate ?: date ?: today).plusWeeks(n.toLong()); spans += range }
        "hour" -> { val t = now.plusHours(n.toLong()); setDate(t.toLocalDate(), range); vagueTime = vagueTime ?: t.toLocalTime().withSecond(0).withNano(0) }
        "minute" -> { val t = now.plusMinutes(n.toLong()); setDate(t.toLocalDate(), range); vagueTime = vagueTime ?: t.toLocalTime().withSecond(0).withNano(0) }
        else -> { date = (weekdayHitDate ?: date ?: today).plusDays(n.toLong()); spans += range }
      }
    }
    IN_ONE_RU.find(text)?.let { m ->
      when (m.groupValues[1].lowercase()) {
        "день" -> addRelative(1, "day", m.range)
        "неделю" -> addRelative(1, "week", m.range)
        "час" -> addRelative(1, "hour", m.range)
        else -> addRelative(30, "minute", m.range)
      }
    }
    IN_N_TR.find(text)?.let { m ->
      val n = m.groupValues[1].toIntOrNull() ?: NUMBER_WORDS[m.groupValues[1].lowercase()] ?: return@let
      val unit = when (m.groupValues[2].lowercase()) { "hafta" -> "week"; "saat" -> "hour"; "dakika" -> "minute"; else -> "day" }
      addRelative(n, unit, m.range)
    }
    if (cjk) CJK_IN_N.find(src)?.let { m ->
      val n = cnNumber(m.groupValues[1]) ?: return@let
      val unit = when (m.groupValues[2]) {
        "週間", "星期", "礼拜", "禮拜", "周", "週" -> "week"
        "小时", "小時", "時間" -> "hour"
        "分钟", "分鐘", "分" -> "minute"
        else -> "day"
      }
      addRelative(n, unit, m.range)
    }
    IN_N.find(text)?.let { m ->
      val n = m.groupValues[1].toIntOrNull() ?: NUMBER_WORDS[m.groupValues[1].lowercase()] ?: return@let
      val unit = m.groupValues[2].lowercase()
      when {
        listOf("week", "woche", "sem", "sett", "tyg", "tydz", "недел").any { unit.startsWith(it) } -> {
          val base = weekdayHitDate ?: date ?: today
          date = base.plusWeeks(n.toLong())
          spans += m.range
        }
        unit.startsWith("st") || unit.startsWith("hour") || unit.startsWith("heure") || unit.startsWith("hora") || unit.startsWith("ora") || unit == "ore" || unit.startsWith("godz") || unit.startsWith("час") -> {
          val t = now.plusHours(n.toLong())
          setDate(t.toLocalDate(), m.range); vagueTime = vagueTime ?: t.toLocalTime().withSecond(0).withNano(0)
        }
        unit.startsWith("min") || unit.startsWith("мин") -> {
          val t = now.plusMinutes(n.toLong())
          setDate(t.toLocalDate(), m.range); vagueTime = vagueTime ?: t.toLocalTime().withSecond(0).withNano(0)
        }
        else -> {
          val base = weekdayHitDate ?: date ?: today
          date = base.plusDays(n.toLong())
          spans += m.range
        }
      }
    }
    NEXT_WEEK.find(text)?.let { m ->
      val hit = weekdayHitDate
      if (hit != null && date == hit) {
        // "nächste Woche Dienstag": the weekday of next week, not the next occurrence of that weekday.
        val nextMonday = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
        date = nextMonday.with(TemporalAdjusters.nextOrSame(hit.dayOfWeek))
        spans += m.range
      } else {
        setDate(today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)), m.range)
      }
    }
    WEEKEND.find(text)?.let { setDate(today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY)), it.range) }
    if (cjk) {
      // "下周" / "来週" without a weekday (a weekday with it was read above): Monday of next week.
      CJK_NEXT_WEEK.find(src)?.let { setDate(today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)), it.range) }
      CJK_WEEKEND.find(src)?.let { setDate(today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY)), it.range) }
    }

    // 3) Times.
    // A duration ("Dauer 90 Minuten", "for 30 min", "(2 Std.)", "für 2h") is no clock time.
    var durationMinutes: Int? = null
    var durationRange: IntRange? = null
    DURATION.find(text)?.let { m ->
      val n = m.groupValues[1].lowercase()
      val amount = when (n) {
        "ein", "eine", "einer", "an", "one" -> 1.0
        "zwei", "two" -> 2.0
        "drei", "three" -> 3.0
        "anderthalb", "eineinhalb" -> 1.5
        else -> n.replace(',', '.').toDoubleOrNull()
      } ?: return@let
      val unit = m.groupValues[2].lowercase()
      val minutes = if (unit.startsWith("min")) amount else amount * 60
      if (minutes >= 5 && minutes <= 24 * 60) {
        durationMinutes = minutes.toInt()
        durationRange = m.range
        spans += m.range
      }
    }
    val hits = mutableListOf<TimeHit>()
    fun addHit(r: IntRange, h: Int, m: Int, marker: String?, explicit24h: Boolean = false) {
      durationRange?.let { d -> if (d.first <= r.last && r.first <= d.last) return }
      var hour = h
      val mk = marker?.lowercase()?.replace(".", "")
      val pm = mk == "pm"; val am = mk == "am"
      if (pm && hour < 12) hour += 12
      if (am && hour == 12) hour = 0
      if (hour !in 0..23 || m !in 0..59) return
      if (hits.any { it.range.first <= r.last && r.first <= it.range.last }) return
      hits += TimeHit(r, LocalTime.of(hour, m), pm || am, explicit24h)
    }
    // Half/quarter phrases first, so "halb 4 Uhr" is not taken as 4:00 by the marked-hour pattern.
    HALF_PAST_DE.findAll(text).forEach { m ->
      val h = m.groupValues[1].toInt()
      if (h in 1..24) addHit(m.range, (h - 1 + 24) % 24, 30, null)
    }
    QUARTER_PAST.findAll(text).forEach { m ->
      val h = m.groupValues[1].toInt()
      if (h in 0..24) addHit(m.range, h % 24, 15, null)
    }
    QUARTER_TO.findAll(text).forEach { m ->
      val h = m.groupValues[1].toInt()
      if (h in 1..24) addHit(m.range, (h - 1 + 24) % 24, 45, null)
    }
    THREE_QUARTER.findAll(text).forEach { m ->
      val h = m.groupValues[1].toInt()
      if (h in 1..24) addHit(m.range, (h - 1 + 24) % 24, 45, null)
    }
    QUARTER_REGIONAL.findAll(text).forEach { m ->
      val h = m.groupValues[1].toInt()
      if (h in 1..24) addHit(m.range, (h - 1 + 24) % 24, 15, null)
    }
    RU_HALF.findAll(text).forEach { m ->
      val h = RU_ORDINAL_HOURS[m.groupValues[1].lowercase()] ?: return@forEach
      addHit(m.range, (h - 1 + 24) % 24, 30, null)
    }
    /** A hit with a written part of the day ("下午", "вечера") is as good as am/pm: no afternoon guess afterwards. */
    fun addPartHit(range: IntRange, hour: Int, minute: Int) {
      val before = hits.size
      addHit(range, hour % 24, minute, null)
      if (hits.size > before) hits[hits.size - 1] = hits.last().copy(explicitAmPm = true)
    }
    if (cjk) {
      fun cjkHit(range: IntRange, part: String, hour: Int, minute: Int) {
        var h = hour
        if (part in CJK_PM && h in 1..11) h += 12
        if (part in CJK_NOON_PART && h in 1..5) h += 12
        if (part.isNotEmpty()) addPartHit(range, h, minute) else addHit(range, h, minute, null, explicit24h = h >= 13)
      }
      ZH_TIME.findAll(src).forEach { m ->
        val part = m.groupValues[1]
        val hourText = m.groupValues[2]
        val h = cnNumber(hourText) ?: return@forEach
        val extra = m.groupValues[3].isNotEmpty() || m.groupValues[4].isNotEmpty() || m.groupValues[5].isNotEmpty()
        // "一点" is also "a little": Chinese numerals only with a part of the day, "钟" or minutes.
        if (hourText.toIntOrNull() == null && part.isEmpty() && !extra) return@forEach
        if (part.isEmpty() && !extra && ZH_POINTS_AFTER.containsMatchIn(src.substring(m.range.last + 1))) return@forEach
        val min = when (m.groupValues[4]) {
          "半" -> 30; "一刻" -> 15; "三刻" -> 45
          else -> m.groupValues[5].takeIf { it.isNotEmpty() }?.let { cnNumber(it) } ?: 0
        }
        if (h in 0..24 && min in 0..59) cjkHit(m.range, part, h, min)
      }
      JA_TIME.findAll(src).forEach { m ->
        val h = m.groupValues[2].toInt()
        val min = if (m.groupValues[3].isNotEmpty()) 30 else m.groupValues[4].toIntOrNull() ?: 0
        if (h in 0..24 && min in 0..59) cjkHit(m.range, m.groupValues[1], h, min)
      }
    }
    CLOCK.findAll(text).forEach {
      val marker = it.groupValues[3].ifEmpty { null }
      // "06:45" (leading zero) or "6:45 Uhr" is an unambiguous 24h clock time.
      val strict = it.groupValues[1].length == 2 && it.groupValues[1].startsWith("0") ||
        marker?.lowercase() == "uhr" || marker?.lowercase() == "h" ||
        (marker == null && UM_BEFORE.toPattern().matcher(text).region(maxOf(0, it.range.first - 4), it.range.first).useTransparentBounds(true).find())
      addHit(it.range, it.groupValues[1].toInt(), it.groupValues[2].toInt(), marker, explicit24h = strict)
    }
    DOT_CLOCK.findAll(text).forEach { addHit(it.range, it.groupValues[1].toInt(), it.groupValues[2].toInt(), null, explicit24h = true) }
    H_CLOCK.findAll(text).forEach { addHit(it.range, it.groupValues[1].toInt(), it.groupValues[2].ifEmpty { "0" }.toInt(), null) }
    TR_SAAT.findAll(text).forEach { m ->
      val g = m.groups[1]!!
      val min = m.groupValues[2]
      addHit(g.range.first..m.range.last, g.value.toInt(), min.ifEmpty { "0" }.toInt(), null, explicit24h = min.isNotEmpty())
    }
    TR_SUFFIX_HOUR.findAll(text).forEach { m ->
      if (spans.any { it.first <= m.range.last && m.range.first <= it.last }) return@forEach
      val min = m.groupValues[2]
      addHit(m.range, m.groupValues[1].toInt(), min.ifEmpty { "0" }.toInt(), null, explicit24h = min.isNotEmpty())
    }
    RU_HOUR.findAll(text).forEach { m ->
      val g = m.groups[1]!!
      if (spans.any { it.first <= g.range.last && g.range.first <= it.last }) return@forEach
      val min = m.groupValues[2]
      val part = m.groupValues[4].lowercase()
      val marked = m.groupValues[3].isNotEmpty() || part.isNotEmpty() || min.isNotEmpty()
      // A bare "в 5" only together with a written date ("завтра в 5"), like "ab 3" in German.
      if (!marked && date == null) return@forEach
      var h = g.value.toInt()
      when (part) {
        "дня", "вечера" -> if (h in 1..11) h += 12
        "ночи" -> if (h in 9..11) h += 12 else if (h == 12) h = 0
      }
      val r = g.range.first..m.range.last
      if (part.isNotEmpty()) addPartHit(r, h, min.ifEmpty { "0" }.toInt())
      else addHit(r, h, min.ifEmpty { "0" }.toInt(), null, explicit24h = min.isNotEmpty())
    }
    HOUR_TO_CLOCK.findAll(text).forEach { m ->
      val g = m.groups[1]!!
      if (spans.none { it.first <= g.range.last && g.range.first <= it.last }) addHit(g.range, g.value.toInt(), 0, null)
    }
    HOUR_RANGE.findAll(text).forEach { m ->
      val start = m.groups[1] ?: m.groups[2]!!
      // "10-11am": the marker belongs to both hours; "11-1pm" starts in the morning.
      val endMarker = m.groups[4]?.value?.lowercase()?.let { it + "m" }
      val startMarker = endMarker?.let { if (start.value.toInt() % 12 > m.groupValues[3].toInt() % 12) (if (it == "pm") "am" else "pm") else it }
      addHit(start.range, start.value.toInt(), 0, startMarker)
      addHit(m.groups[3]!!.range.first..m.range.last, m.groupValues[3].toInt(), 0, endMarker)
    }
    MARKED_HOUR.findAll(text).forEach { addHit(it.range, it.groupValues[1].toInt(), 0, it.groupValues[2]) }
    var approximate = false
    if (hits.isEmpty() && date != null && MEAL_OR_MEETING.containsMatchIn(text)) {
      APPROX_HOUR.find(text)?.let { m ->
        val h = m.groupValues[1].toInt()
        val marker = when {
          text.contains("breakfast", ignoreCase = true) -> "am"
          text.contains("dinner", ignoreCase = true) || text.contains("dinnr", ignoreCase = true) -> "pm"
          else -> null
        }
        addHit(m.range, h, 0, marker)
        approximate = hits.isNotEmpty()
      }
    }
    PREP_HOUR.findAll(text).forEach { m ->
      val h = m.groupValues[1].toInt()
      // A date like "am 12." is caught by the date patterns; skip numbers that belong to one.
      if (spans.none { it.first <= m.range.last && m.range.first <= it.last }) addHit(m.range, h, 0, null)
    }
    if (hits.isEmpty() && date != null) {
      AB_HOUR.find(text)?.let { m -> if (spans.none { it.first <= m.range.last && m.range.first <= it.last }) addHit(m.range, m.groupValues[1].toInt(), 0, null) }
    }
    if (hits.isEmpty()) NOON.find(text)?.let { addHit(it.range, 12, 0, null) }
    if (hits.isEmpty() && cjk) CJK_NOON.find(src)?.let { addHit(it.range, 12, 0, null) }
    hits.sortBy { it.range.first }

    val evening = EVENING.containsMatchIn(text) || cjk && CJK_EVENING.containsMatchIn(src)
    val morning = MORNING.containsMatchIn(text) || cjk && CJK_MORNING.containsMatchIn(src)
    fun adjust(hit: TimeHit): LocalTime {
      val t = hit.time
      if (hit.explicitAmPm) return t
      if (evening && t.hour in 1..11) return t.plusHours(12)
      // "6:45 Uhr", "06:45" or "morgen früh um 7" are morning times and stay as written.
      if (hit.explicit24h || morning) return t
      // Chats rarely mean 1-7 o'clock at night; a bare "um 5" means the afternoon.
      if (t.hour in 1..7) return t.plusHours(12)
      return t
    }

    var time: LocalTime? = null
    var endTime: LocalTime? = null
    var timeEnd = -1
    if (hits.isNotEmpty()) {
      val first = hits.first()
      time = adjust(first)
      spans += first.range
      timeEnd = first.range.last
      val second = hits.getOrNull(1)
      if (second != null) {
        val between = src.substring(first.range.last + 1, second.range.first)
        val joinedByAnd = AND_SEP.matches(between) &&
          BETWEEN_BEFORE.containsMatchIn(text.substring(maxOf(0, first.range.first - 12), first.range.first))
        if (RANGE_SEP.matches(between) || joinedByAnd) {
          timeEnd = second.range.last
          var e = adjust(second)
          if (second.explicitAmPm.not() && e.isBefore(time) && e.plusHours(12).isAfter(time)) e = e.plusHours(12)
          endTime = e
          // One span for the whole range, so a title loses "14:00–15:00" and not just the two numbers.
          spans.remove(first.range)
          spans += first.range.first..second.range.last
        }
      }
    }

    var vague = approximate
    if (time == null) {
      when {
        vagueTime != null -> { time = vagueTime; vague = true }
        (AFTERNOON.containsMatchIn(text) || cjk && CJK_AFTERNOON.containsMatchIn(src)) && date != null -> { time = LocalTime.of(15, 0); vague = true }
        evening && date != null -> { time = LocalTime.of(19, 0); vague = true }
        morning && date != null -> { time = LocalTime.of(9, 0); vague = true }
      }
    }

    // "17:00 EST": converted to the phone's zone (the day may change, too). Without a written date only the clock
    // time moves; the day is then chosen below as for any lone time.
    if (time != null && !vague && timeEnd >= 0) {
      val tz = TZ_AFTER.find(text.substring(timeEnd + 1))
      val from = tz?.let { zoneOf(it.groupValues[1]) }
      if (tz != null && from != null && from.normalized() != zone.normalized()) {
        val base = date ?: today
        val local = LocalDateTime.of(base, time).atZone(from).withZoneSameInstant(zone).toLocalDateTime()
        val shift = ChronoUnit.DAYS.between(base, local.toLocalDate())
        endTime = endTime?.let { LocalDateTime.of(base, it).atZone(from).withZoneSameInstant(zone).toLocalTime() }
        time = local.toLocalTime()
        if (date != null) {
          date = local.toLocalDate()
          endDate = endDate?.plusDays(shift)
        }
      }
      if (tz != null && from != null) spans += (timeEnd + 1 + tz.range.first)..(timeEnd + 1 + tz.range.last)
    }

    // "Thursday 2pm" written on Thursday at 14:30 means next week's Thursday.
    if (weekdayMayBeNextWeek && date == today && time != null && time.isBefore(now.toLocalTime())) {
      date = today.plusWeeks(1)
      endDate = endDate?.plusWeeks(1)
    }

    val dateExplicit = date != null
    if (date == null && time != null && !vague) {
      // Only a clock time: today if it is still ahead, otherwise tomorrow. "Meeting startet jetzt, 10:00" read at 10:05
      // is the one that has just begun.
      val justBegun = STARTS_NOW.containsMatchIn(text) && ChronoUnit.MINUTES.between(time, now.toLocalTime()) in 0..60
      date = if (time.isAfter(now.toLocalTime()) || justBegun) today else today.plusDays(1)
    }

    val deadline = dateRange?.let { r ->
      val before = text.substring(maxOf(0, r.first - 14), r.first)
      DEADLINE.containsMatchIn(before)
    } ?: false

    // "am 4ten um 14 Uhr" on the 4th at 14:01: that 4th is over, the next one is meant (4 January after 4 December).
    if (ordinalDay != null && date == today && time != null && !time.isAfter(now.toLocalTime())) {
      date = nextDayOfMonth(today, ordinalDay!!)
    }
    return ParsedWhen(
      dayOfMonth = ordinalDay,
      date = date,
      endDate = endDate,
      time = time,
      endTime = endTime,
      dateExplicit = dateExplicit,
      vagueTime = vague,
      deadline = deadline,
      spans = spans.sortedBy { it.first },
      isProvisionalDay = isProvisionalDay,
      durationMinutes = durationMinutes,
    )
  }

  /** How far back a date without a year may lie and still be read as this year's (past) date. */
  private const val RECENT_PAST_DAYS = 60L
}
