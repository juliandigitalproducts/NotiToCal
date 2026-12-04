// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.places

import de.juliandigitalproducts.notitocal.analysis.DateWords
import de.juliandigitalproducts.notitocal.analysis.rx
import java.text.Normalizer

/**
 * Places as they are written in a message, without network: addresses in German, Austrian, Swiss, British and US
 * format, abbreviations ("Str.", "Pl.", "Bhf.", "St."), online meetings and places only the people involved know
 * ("bei mir", "im Büro", "bei Oma"). Used by the rules ([de.juliandigitalproducts.notitocal.analysis.RuleEngine]), the
 * check of a model's place ([de.juliandigitalproducts.notitocal.analysis.Hybrid]) and the enrichment.
 */
object PlaceText {

  /** German street names: "Goethestr.", "Karl-Marx-Straße", "Marktpl.", "Mariahilfer Straße", "Kölner Str.". */
  private const val DE_STREET =
    """(?:[A-ZÄÖÜ][\p{L}\-]*er\s+(?:Straße|Strasse|Str\.|Platz|Pl\.|Allee|Weg|Gasse|Ring|Damm|Ufer|Chaussee|Markt)""" +
      """|(?!(?:[Bb]r|[Ss]pr|[Ss]tr|[Gg]er|[Hh]er)ing\b)[A-ZÄÖÜ][\p{L}\-]*(?:straße|strasse|str\.|platz|pl\.|weg|allee|gasse|ring|chaussee|damm|ufer|pfad|zeile|markt|steig|kamp)""" +
      // Typed in lower case in a chat ("hauptstr. 7"): only the unambiguous endings.
      """|[a-zäöü][\p{L}\-]{2,}(?:straße|strasse|str\.|platz|allee|gasse))"""

  /** Street first, then the number: "Rue du Marché 7", "Via Roma 5", "Calle Mayor 3", "ul. Długa 5". */
  private const val ROMANCE_STREET =
    """(?:Rue|Avenue|Av\.|Boulevard|Bd|Chemin|Place|Quai|Via|Viale|Piazza|Corso|Calle|Avenida|Plaza|Rua|ul\.|al\.)(?:\s+[\p{L}'’\-]+){1,4}?"""

  private const val HOUSE_NUMBER = """\d{1,4}(?:\s?[a-zA-Z](?![\p{L}]))?(?:\s?[-–/]\s?\d{1,4}(?:[a-zA-Z](?![\p{L}]))?)?(?![\d:]|\.\d)"""
  private const val CITY = """[A-ZÄÖÜÉÈ][\p{L}\-]+(?:\s+(?:am|an\s+der|im|bei|ob\s+der)\s+[A-ZÄÖÜ][\p{L}\-]+)?"""

  /** "Kastanienallee 21, 10435 Berlin", "Mariahilfer Straße 12, 1060 Wien", "Hauptstraße 5 in Ulm", "Goethestr. 12". */
  private val DE_ADDRESS = rx(
    """(?<![\p{L}])((?:$DE_STREET|$ROMANCE_STREET)\s+$HOUSE_NUMBER)(?:\s*,\s*(\d{4,5}\s+$CITY)|\s+in\s+($CITY))?""",
    ignoreCase = false,
  )

  /** UK / US street suffixes after the name ("14 Elm Road", "350 Maple Ave", "12 Oak St."). */
  private const val EN_SUFFIX =
    """(?:Street|St\.|Road|Rd\.?|Avenue|Ave\.?|Lane|Ln\.?|Drive|Boulevard|Blvd\.?|Way|Close|Court|Ct\.|Crescent|Terrace|Gardens|Square|Sq\.|Row|Hill|Parkway|Pkwy\.?|Place)"""

  /**
   * Number first: "14 Elm Road, Leeds LS6 2AB", "1200 Pine Street, Apt 4B, Portland, OR 97205", "12 Oak St.".
   * The city with UK postcode or US state + ZIP is taken when it follows, the bare street otherwise.
   */
  private val EN_ADDRESS = rx(
    """(?<![\p{L}\d])(\d{1,5}[A-Z]?\s+(?!Uhr\b)(?:[A-Z][\p{L}'’\-]+\s+){1,3}$EN_SUFFIX(?![\p{L}]))""" +
      """((?:,\s*(?:Apt|Apartment|Suite|Ste|Unit|Flat|#)\.?\s*[\w\-]+)?""" +
      """(?:,\s*[A-Z][\p{L}\-]+(?:\s+[A-Z][\p{L}\-]+){0,2}(?:,\s*[A-Z]{2}\s+\d{5}(?:-\d{4})?|\s+[A-Z]{1,2}\d[A-Z\d]?\s*\d[A-Z]{2}\b)))?""",
    ignoreCase = false,
  )

  /** "Ecke Bahnhofstraße/Kantstraße", "Bahnhofstraße Ecke Kantstraße". */
  private val CORNER = rx("""(?<![\p{L}])((?:Ecke\s+)?$DE_STREET\s*(?:/|\s+Ecke\s+)\s*$DE_STREET)""", ignoreCase = false)

  /** A room at the start of a part of the message: "…, Raum 2.07, Gebäude C". */
  private val ROOM_SEGMENT = rx(
    """(?:^|[,;:]\s*)((?:Raum|raum|Room|room|Zimmer|Saal|Hörsaal|Besprechungsraum)\s+[A-Z\d][\w.]*(?:,\s*(?:Gebäude|Building|Haus|Etage|Floor|Stock)\s+[A-Z\d][\w.]*)?)""",
    ignoreCase = false,
  )

  /** Postal code and city without a street: "in 79098 Freiburg". */
  private val ZIP_CITY = rx("""\bin\s+(\d{4,5}\s+$CITY)""", ignoreCase = false)

  /** The address or room written in [text] (as written; "Hauptstraße 5 in Ulm" → "Hauptstraße 5, Ulm"), or null. */
  fun address(text: String): String? {
    EN_ADDRESS.find(text)?.let { m -> return (m.groupValues[1] + m.groupValues[2]).trim() }
    CORNER.find(text)?.let { return it.groupValues[1].trim() }
    DE_ADDRESS.find(text)?.let { m ->
      val street = m.groupValues[1].trim()
      val city = m.groupValues[2].ifBlank { m.groupValues[3] }.trim()
      return if (city.isBlank() || DateWords.isDateWord(city.substringAfterLast(' '))) street else "$street, $city"
    }
    ROOM_SEGMENT.find(text)?.let { return it.groupValues[1].trim().removeSuffix(".") }
    ZIP_CITY.find(text)?.let { return it.groupValues[1].trim() }
    return null
  }

  // ---- Online meetings ------------------------------------------------------------------------------------------

  private val ONLINE_LINK = rx(
    """\bhttps?://(?:[\w\-]+\.)*(?:zoom\.us|zoom\.com|teams\.microsoft\.com|teams\.live\.com|meet\.google\.com|webex\.com|gotomeeting\.com|meet\.jit\.si|whereby\.com|skype\.com|discord\.gg|bigbluebutton\.\w+)/\S*""" +
      """|\bhttps?://teams\.\S+/l/meetup-join/\S*""",
  )
  private val ONLINE_WORD = rx(
    """^(?:(?:per|via|über|in|im|on|auf)\s+)?(?:zoom|teams|ms\s+teams|microsoft\s+teams|google\s+meet|meet|webex|skype|jitsi|whereby|discord|facetime|gotomeeting|bigbluebutton|online|video(?:call|konferenz|anruf)?|videocall|call|telefon|phone)(?:[\s\-](?:call|meeting|besprechung|link|konferenz|room|raum))?\s*[.!]?$""",
  )
  private val ANY_LINK = rx("""\bhttps?://|\bwww\.""")

  /** The link of an online meeting in [text], or null. */
  fun onlineLink(text: String): String? = ONLINE_LINK.find(text)?.value?.trimEnd('.', ',', ')', '!', '?')

  /** "Zoom", "per Teams", "Google Meet", a meeting link: no physical place. */
  fun isOnlinePlace(location: String?): Boolean {
    val l = location?.trim().orEmpty()
    if (l.isEmpty()) return false
    return ONLINE_WORD.matches(l) || ONLINE_LINK.containsMatchIn(l)
  }

  /** A web link that is not a map link ("maps.google…" names a real place). */
  fun isNonMapLink(location: String?): Boolean {
    val l = location?.trim().orEmpty()
    return ANY_LINK.containsMatchIn(l) && !Regex("""maps\.|goo\.gl/maps|maps\.app\.goo\.gl""").containsMatchIn(l)
  }

  // ---- Words after "im / am / in" that are no place ("im Stress", "im Anschluss", "am Telefon") ---------------------

  private val NOT_A_PLACE = setOf(
    "stress", "eile", "anschluss", "laufe", "rahmen", "namen", "auftrag", "voraus", "vorfeld", "nachgang", "notfall",
    "zweifel", "moment", "prinzip", "grunde", "ernst", "allgemeinen", "telefon", "chat", "kalender", "urlaub", "verzug",
    "gespräch", "kontakt", "austausch", "rückstand", "plan", "zeitplan", "home-office", "homeoffice",
  )

  /** True when [location] starts with a word that does not name a place ("Stress" in "im Stress"). */
  fun notAPlace(location: String?): Boolean =
    location?.trim()?.substringBefore(' ')?.lowercase()?.trim(',', '.', '!', '?') in NOT_A_PLACE

  // ---- Places only the people involved know -------------------------------------------------------------------------

  /** A place named by who lives or works there: [alias] for the memory, [word] as written ("Oma", "Büro"). */
  data class Implicit(val alias: String, val word: String)

  private val WORK = rx("""\b(?:(?:im|ins)\s+(büro)|(?:in|bei|auf)\s+der\s+(arbeit)|in\s+der\s+(firma)|(?:at|in|to)\s+the\s+(office)|at\s+(work))\b""")
  /** "Bei mir passt Freitag", "bei uns ist Feiertag": "bei mir" about the person, not a place. */
  internal const val NOT_PLACE_AFTER =
    """(?!\s+(?:passt|passts|geht|gehts|geht's|klappt|ist|sind|wird|wirds|wäre|würde|sieht|siehts|dauert|kann|könnte|auch|leider|nicht|eher|erst|nur|schon|noch|gerade|alles|ok|okay)\b)"""
  private val SELF = rx("""\b(?:bei\s+(mir|uns)$NOT_PLACE_AFTER(?:\s+(?:zu\s*hause|daheim))?|zu\s+(mir|uns)|(?:at|to)\s+(my|our)\s+(?:place|house|home|flat)|chez\s+(moi|nous))\b""")
  private val YOU = rx(
    """\b(?:zu\s+(dir|euch)|bei\s+(dir|euch)\s+(?:zu\s*hause|daheim)|(?:treffen|sehen)\s+(?:wir\s+)?uns\s+bei\s+(dir|euch)|(?:at|to)\s+(your)\s+(?:place|house|home|flat)|chez\s+(toi|vous))\b""",
  )
  private val RELATIVE = rx(
    """\b(?:bei|zu)\s+(?:(?:meiner|meinem|meinen|der|dem|den)\s+)?(oma|opa|omi|opi|mama|papa|mutti|vati|eltern|schwiegereltern|großeltern|tante\s+[A-ZÄÖÜ]\p{L}+|onkel\s+[A-ZÄÖÜ]\p{L}+|tante|onkel)\b""" +
      """|\b(?:at|to)\s+(?:my\s+)?(grandma|grandpa|granny|nan|mum|mom|dad|parents|aunt\s+[A-Z]\p{L}+|uncle\s+[A-Z]\p{L}+)(?:'s|’s|')?(?:\s+(?:place|house))?\b""",
  )

  /**
   * "bei mir" → home of the sender, "zu dir" → home of the user ("you"), "im Büro" → work, "bei Oma" → "oma".
   * Only a learned place may stand for it: these words are never searched on a map.
   */
  fun implicit(text: String): Implicit? {
    WORK.find(text)?.let { m -> return Implicit("work", m.groupValues.drop(1).first { it.isNotEmpty() }) }
    RELATIVE.find(text)?.let { m ->
      val w = m.groupValues.drop(1).first { it.isNotEmpty() }
      return Implicit(w.lowercase().replace(Regex("""\s+"""), " "), w)
    }
    YOU.find(text)?.let { m -> return Implicit("you", m.groupValues.drop(1).first { it.isNotEmpty() }) }
    SELF.find(text)?.let { m -> return Implicit("home", m.groupValues.drop(1).first { it.isNotEmpty() }) }
    return null
  }

  // ---- Abbreviations ----------------------------------------------------------------------------------------------

  private val ABBREVIATIONS = listOf(
    rx("""(?<=\p{L})str\.(?=\s|,|$)""", ignoreCase = false) to "straße",
    rx("""\bStr\.(?=\s|,|$)""", ignoreCase = false) to "Straße",
    rx("""(?<=\p{L})pl\.(?=\s|,|$)""", ignoreCase = false) to "platz",
    rx("""\bPl\.(?=\s|,|$)""", ignoreCase = false) to "Platz",
    rx("""\bHbf\.?(?![\p{L}])""", ignoreCase = false) to "Hauptbahnhof",
    rx("""\bBhf\.?(?![\p{L}])""", ignoreCase = false) to "Bahnhof",
    rx("""\bBf\.(?=\s|,|$)""", ignoreCase = false) to "Bahnhof",
    rx("""\bSt\.-(?=\p{Lu})""", ignoreCase = false) to "Sankt-",
    // "12 Oak St." / "Oak St, Boston": after a street name St. is "Street" ("St. Pauli" before a name stays).
    rx("""(?<=\p{L}\s)St\.?(?=\s*(?:,|$|\s+(?:on|at|in|\p{Ll})))""", ignoreCase = false) to "Street",
    rx("""\bAve\.?(?=\s*(?:,|$|\s))""", ignoreCase = false) to "Avenue",
    rx("""\bRd\.?(?=\s*(?:,|$|\s))""", ignoreCase = false) to "Road",
  )

  private val ABBREVIATION_END = rx("""(?<![\p{L}])(?:\p{L}*str|\p{L}*pl|St|Ave|Rd|Ln|Blvd|Bhf|Hbf|Bf|Sq|Ct|Pkwy)\.$""", ignoreCase = false)

  /** "12 Oak St.", "Goethestr.": the final dot is part of the place, not a full stop. */
  fun endsWithAbbreviation(place: String): Boolean = ABBREVIATION_END.containsMatchIn(place.trim())

  /** "Goethestr. 12" → "Goethestraße 12", "Bhf. Altona" → "Bahnhof Altona", "12 Oak St." → "12 Oak Street" (for searches). */
  fun expandAbbreviations(text: String): String = ABBREVIATIONS.fold(text) { t, (r, by) -> r.replace(t, by) }

  /** Lower case without accents and with ss for ß, to compare place names. */
  fun fold(text: String): String =
    Normalizer.normalize(text.lowercase().replace("ß", "ss"), Normalizer.Form.NFD).replace(Regex("""\p{M}+"""), "")

  /**
   * The model's place, if the message really names it: every word of it (longer than two letters) has to be in the text,
   * abbreviations written out ("Goethestr." counts for "Goethestraße"). "Hauptstraße 5, 10115 Berlin" for a message with
   * only "Hauptstraße 5" is not taken (the city is made up), nor an online meeting ("Zoom").
   */
  fun modelPlaceInText(model: String?, text: String): String? {
    val m = model?.trim()?.takeIf { it.isNotBlank() && it != "null" } ?: return null
    if (isOnlinePlace(m) || isNonMapLink(m)) return null
    val hay = fold(text + "\n" + expandAbbreviations(text))
    val words = fold(m).split(Regex("""[^\p{L}\d]+""")).filter { it.length > 2 }
    return m.takeIf { words.isNotEmpty() && words.all { it in hay } }
  }
}
