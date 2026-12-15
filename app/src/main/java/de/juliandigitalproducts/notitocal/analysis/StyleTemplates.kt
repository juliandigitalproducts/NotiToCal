// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.analysis

import de.juliandigitalproducts.notitocal.model.Detection
import de.juliandigitalproducts.notitocal.model.Kind

/** One visual and textual style for an event or a task. The instruction is added to the analysis prompt. */
data class StyleTemplate(
  val id: String,
  val kind: TemplateKind,
  val emoji: String,
  val accent: Long,
  val titleFormat: String,
  val descriptionFormat: String,
  val instruction: String,
  val sampleTitle: String,
  val sampleDescription: String,
  val sampleLocation: String?,
  val sampleWhen: String,
)

enum class TemplateKind { EVENT, TASK }

data class TemplatePreview(
  val title: String,
  val description: String,
  val location: String?,
  val whenLabel: String,
  val emoji: String,
  val accent: Long,
)

object StyleTemplates {
  const val DEFAULT_EVENT = "event_clean"
  const val DEFAULT_TASK = "task_check"

  val events: List<StyleTemplate> = listOf(
    template(
      "event_clean", TemplateKind.EVENT, "", 0xFF5C6BC0, "{title}", "{description}",
      "Style id event_clean: plain title without emoji or prefix, one short sentence as the description.",
      "Dentist", "Check-up with Dr Keller.", "Main Street 12", "Tue 12 May · 09:30",
    ),
    template(
      "event_pin", TemplateKind.EVENT, "📌", 0xFF00897B, "📌 {title}", "📍 {location}\n{description}",
      "Style id event_pin: start the title with 📌 and put the place on the first description line.",
      "Team sync", "Weekly planning.", "Room 4", "Mon 11 May · 10:00",
    ),
    template(
      "event_brief", TemplateKind.EVENT, "📅", 0xFFEF6C00, "📅 {title}", "• {description}",
      "Style id event_brief: start the title with 📅 and write the description as a single bullet.",
      "School play", "Arrive ten minutes early.", "Hall", "Fri 15 May · 18:00",
    ),
    template(
      "event_formal", TemplateKind.EVENT, "", 0xFF455A64, "{w_appointment}: {title}",
      "{w_subject}: {title}\n{w_where}: {location}\n{w_notes}: {description}",
      "Style id event_formal: prefix the title with the word for \"Appointment\" in the output language and a colon, and structure the description as Subject, Where and Notes (these labels in the output language).",
      "Budget review", "Bring the Q2 sheet.", "Office", "Wed 13 May · 14:00",
    ),
    template(
      "event_focus", TemplateKind.EVENT, "🗓️", 0xFF8E24AA, "🗓️ {title}", "{w_focus}\n{description}",
      "Style id event_focus: start the title with 🗓️ and begin the description with the words \"Focus block\" in the output language.",
      "Deep work", "No meetings in this block.", null, "Thu 14 May · 08:00",
    ),
    template(
      "event_chat", TemplateKind.EVENT, "💬", 0xFF0288D1, "💬 {title}", "📍 {location}\n{description}",
      "Style id event_chat (group chats): start the title with 💬 and keep it short (what, with whom). Put the place on the first description line after 📍, then one line naming the chat and who proposed or confirmed the plan, then the messages about the plan, each on its own line as \"Name: text\" (only names you were given).",
      "Board game night", "From the chat \"Neighbours\"\nSam: Friday 7pm at mine?\nAlex: I'll bring snacks", "Sam's place", "Fri 15 May · 19:00",
    ),
    template(
      "event_summary", TemplateKind.EVENT, "📋", 0xFF6D4C41, "{title}", "🕒 {when}\n📍 {location}\n{w_notes}: {description}",
      "Style id event_summary (detailed summary): plain title without emoji. Description: first line 🕒 with day, time and end (or \"all day\" in the output language), second line 📍 with the place, then the word for \"Notes\" in the output language and a colon followed by a short summary of what to bring, prepare or know, and who is involved.",
      "Parents' evening", "Talk with Ms Weber about the class trip. Bring the signed form.", "School, room 12", "Wed 13 May · 18:30–19:30",
    ),
  )

  val tasks: List<StyleTemplate> = listOf(
    template(
      "task_check", TemplateKind.TASK, "☐", 0xFF2E7D32, "☐ {title}", "{description}",
      "Style id task_check: start the task title with ☐ and keep the description to one sentence.",
      "Pay the electricity bill", "Due before Friday.", null, "Due Fri 15 May",
    ),
    template(
      "task_todo", TemplateKind.TASK, "", 0xFF1565C0, "TODO: {title}", "{w_next_step}: {description}",
      "Style id task_todo: prefix the title with TODO: and start the description with \"Next step:\" in the output language.",
      "Send the report", "Attach the signed PDF.", null, "Due Thu 14 May",
    ),
    template(
      "task_next", TemplateKind.TASK, "⚡", 0xFFC62828, "⚡ {title}", "{w_do_next}: {description}",
      "Style id task_next: start the title with ⚡ and start the description with \"Do next:\" in the output language.",
      "Call the school", "Ask about the trip.", null, "Due today",
    ),
    template(
      "task_note", TemplateKind.TASK, "📝", 0xFFF9A825, "📝 {title}", "{w_note}: {description}",
      "Style id task_note: start the title with 📝 and start the description with \"Note:\" in the output language.",
      "Buy milk", "Oat milk, two cartons.", null, "Due tomorrow",
    ),
    template(
      "task_plain", TemplateKind.TASK, "", 0xFF546E7A, "{title}", "{description}",
      "Style id task_plain: short title with no emoji and a one-line description.",
      "Renew the passport", "Check the expiry date first.", null, "Due 1 Jun",
    ),
    template(
      "task_due", TemplateKind.TASK, "⏰", 0xFF00695C, "⏰ {title}", "{w_due}: {when}\n{description}",
      "Style id task_due: start the title with ⏰ and begin the description with the word for \"Due\" in the output language, a colon and the due date (with time if known), then one line with what to do.",
      "Return the library books", "Three books, desk on the ground floor.", null, "Sat 16 May",
    ),
  )

  fun event(id: String): StyleTemplate = events.firstOrNull { it.id == id } ?: events.first()
  fun task(id: String): StyleTemplate = tasks.firstOrNull { it.id == id } ?: tasks.first()

  fun promptBlock(eventId: String, taskId: String): String {
    val event = event(eventId)
    val task = task(taskId)
    return """
Style instruction:
- EVENT: ${event.instruction}
- TASK: ${task.instruction}
""".trim()
  }

  /**
   * Example of [template] in [language] (ISO code, e.g. "de"). The English samples in the template are the
   * fallback for languages without a translation in [StyleSamples].
   */
  fun preview(
    template: StyleTemplate,
    language: String = "en",
    customText: String = "",
    customDescription: String? = null,
    customLocation: String? = null,
    customWhen: String? = null,
  ): TemplatePreview {
    val sample = StyleSamples.sample(language, template.id)
    val title = customText.trim().ifBlank { sample?.title ?: template.sampleTitle }
    val description = customDescription?.trim()?.ifBlank { null }
      ?: sample?.description
      ?: template.sampleDescription
    val location = customLocation?.trim()?.ifBlank { null }
      ?: if (template.sampleLocation == null) null else sample?.location ?: template.sampleLocation
    val whenLabel = customWhen?.trim()?.ifBlank { null }
      ?: sample?.whenLabel
      ?: template.sampleWhen
    fun fill(pattern: String) = render(template, pattern, language, title, description, location, whenLabel)
    return TemplatePreview(
      title = fill(template.titleFormat),
      description = fill(template.descriptionFormat),
      location = location,
      whenLabel = whenLabel,
      emoji = template.emoji,
      accent = template.accent,
    )
  }

  /**
   * Fills [pattern] of [template] in one pass, so text from a message ("{title}" typed by someone, a line "Bring:")
   * is never treated as part of the format. A line of the format whose values all stayed empty (a "📍" without a
   * place, "Notes:" without notes) is left out, so an entry without a description gets no empty labels. Lines of the
   * notes themselves are always kept, also one that ends with a colon or is a lone bullet.
   */
  internal fun render(
    template: StyleTemplate, pattern: String, language: String, title: String, description: String, location: String?, whenLabel: String = "",
  ): String {
    val values = mapOf(
      "emoji" to template.emoji,
      "title" to title.trim(),
      "description" to description.trim(),
      "location" to location.orEmpty().trim(),
      "when" to whenLabel.trim(),
    ) + StyleSamples.words(language)
    return pattern.lines()
      .filter { line ->
        val content = CONTENT.findAll(line).map { it.groupValues[1] }.toList()
        content.isEmpty() || content.any { values[it].orEmpty().isNotBlank() }
      }
      .joinToString("\n") { line -> PLACEHOLDER.replace(line) { m -> values[m.groupValues[1]] ?: m.value } }
      .lines()
      .dropWhile { it.isBlank() }
      .dropLastWhile { it.isBlank() }
      .joinToString("\n")
      .trim()
  }

  private val PLACEHOLDER = Regex("""\{(\w+)\}""")
  private val CONTENT = Regex("""\{(title|description|location|when)\}""")

  /**
   * "Fri, 5 Dec 2026 · 15:00–16:30", "Fri, 5 Dec 2026 · all day" or, for a task, its due date, in [language]; empty
   * without a date. Used by the styles that show the time ({when}) for entries of the offline rules.
   */
  fun whenLabel(d: Detection, language: String): String {
    val locale = java.util.Locale.forLanguageTag(language.ifBlank { "en" })
    val dateFmt = java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(locale)
    val timeFmt = java.time.format.DateTimeFormatter.ofPattern("HH:mm", locale)
    val words = StyleSamples.words(language)
    val start = (if (d.kind == Kind.TASK) d.dueDateTime() ?: d.startDateTime() else d.startDateTime()) ?: return ""
    val timed = if (d.kind == Kind.TASK) (d.due ?: d.start).orEmpty().contains('T') else d.start.orEmpty().contains('T')
    val day = start.format(dateFmt)
    if (d.allDay || !timed) return if (d.kind == Kind.EVENT) "$day · ${words.getValue("w_all_day")}" else day
    val end = d.endDateTime()?.takeIf { d.kind == Kind.EVENT && it.isAfter(start) }
    val time = when {
      end == null -> start.format(timeFmt)
      end.toLocalDate() == start.toLocalDate() -> start.format(timeFmt) + "–" + end.format(timeFmt)
      else -> start.format(timeFmt) + " – " + end.format(dateFmt) + " " + end.format(timeFmt)
    }
    return "$day · $time"
  }

  /** [title] is nothing but a style's prefix ("TODO:", "Termin:"), e.g. after the sender was taken out of it. */
  fun isOnlyPrefix(title: String): Boolean {
    val t = title.trim()
    return (events + tasks).any { tpl ->
      val prefix = tpl.titleFormat.substringBefore("{title}")
      prefix.isNotBlank() && StyleSamples.supportedLanguages.any { lang ->
        var p = prefix
        StyleSamples.words(lang).forEach { (key, word) -> p = p.replace("{$key}", word) }
        p.trim().trimEnd(':') == t.trimEnd(':')
      }
    }
  }

  /** Entries the offline rules made (also an assembled conversation): they get the style here, a model gets it in its prompt. */
  fun ruleMade(d: Detection): Boolean =
    d.engine == "rules" || d.engine == de.juliandigitalproducts.notitocal.pipeline.Pipeline.SESSION_ENGINE

  /**
   * The chosen event/task style applied to an entry of the offline rules, with the same visible result the style asks a
   * model for (title prefix, description layout, place line). [withMessage] false: the message is left out of the
   * description (the rules use it as notes), only the style's own lines stay – "Keep message text" off.
   * Deterministic and applied once, when the entry is made.
   */
  private val MEETING_WORD = rx(
    """\b(?:meeting|besprechung|sitzung|konferenz|telko|call|videocall|webinar|jour\s+fixe|stand-?up|zoom|teams|webex|interview|réunion|reunión|riunione|reunião|spotkanie|встреча|toplantı)\b""",
  )

  /** An online or group meeting: the "Focus block" line of the focus style does not fit it (Erkennung 15.12.2026). */
  internal fun isMeeting(d: Detection): Boolean = d.meetingUrl != null || MEETING_WORD.containsMatchIn(d.title)

  /** The style's description pattern for [d]; the focus style leaves its "Fokuszeit" line out for meetings. */
  private fun descriptionFormat(template: StyleTemplate, d: Detection): String =
    if (template.id == "event_focus" && d.kind == Kind.EVENT && isMeeting(d)) template.descriptionFormat.replace("{w_focus}\n", "")
    else template.descriptionFormat

  fun applyToRuleEntry(d: Detection, eventId: String, taskId: String, language: String, withMessage: Boolean): Detection {
    if (!ruleMade(d)) return d
    val template = when (d.kind) {
      Kind.EVENT -> event(eventId)
      Kind.TASK -> task(taskId)
      else -> return d
    }
    val notes = if (withMessage) d.description else ""
    val whenText = whenLabel(d, language)
    fun fill(pattern: String) = render(template, pattern, language, d.title, notes, d.location, whenText)
    return d.copy(
      title = fill(template.titleFormat).ifBlank { d.title },
      description = fill(descriptionFormat(template, d)),
      messageFreeDescription = !withMessage,
    )
  }

  /**
   * The description of a styled rule entry after its time or place changed ("lieber 20 Uhr", "doch im Café Mondschein"):
   * the style's own lines ("📍 …", "🕒 …", "Ort: …", "Fällig: …") are written anew from [updated], the notes stay.
   * Entries of a model are returned unchanged (their style came from the model).
   */
  fun restyle(old: Detection, updated: Detection, eventId: String, taskId: String, language: String): String {
    if (!ruleMade(old)) return updated.description
    val template = when (old.kind) {
      Kind.EVENT -> event(eventId)
      Kind.TASK -> task(taskId)
      else -> return updated.description
    }
    val oldLines = styleLines(template, old, language)
    val newLines = styleLines(template, updated, language)
    if (oldLines == newLines) return updated.description
    val rest = updated.description.lines().toMutableList()
    // The style's lines stand at the top of the description: take the old ones off there, put the new ones in.
    oldLines.forEach { line -> if (rest.firstOrNull() == line) rest.removeAt(0) }
    return (newLines + rest).joinToString("\n").trim()
  }

  private fun rawTitle(template: StyleTemplate, t: String, language: String): String {
    var prefix = template.titleFormat.substringBefore("{title}")
    StyleSamples.words(language).forEach { (k, w) -> prefix = prefix.replace("{$k}", w) }
    return if (prefix.isNotBlank()) t.removePrefix(prefix) else t
  }

  /** The lines a style writes itself at the top of the description ("📍 …", "🕒 …"), without the notes. */
  private fun styleLines(template: StyleTemplate, d: Detection, language: String) =
    render(template, descriptionFormat(template, d), language, rawTitle(template, d.title, language), "", d.location, whenLabel(d, language))
      .lines().filter { it.isNotBlank() }

  /**
   * [old]'s description with [block] inserted right below the style's own lines (a meeting link sent after the
   * appointment), so the block stands on top of the notes and [restyle] still finds the style's lines at the top.
   */
  fun insertNotes(old: Detection, block: String, eventId: String, taskId: String, language: String): String {
    val lines = old.description.lines()
    var head = 0
    if (ruleMade(old)) {
      val template = when (old.kind) {
        Kind.EVENT -> event(eventId)
        Kind.TASK -> task(taskId)
        else -> null
      }
      template?.let { t -> styleLines(t, old, language).forEach { line -> if (lines.getOrNull(head) == line) head++ } }
    }
    return (lines.take(head) + block.lines() + lines.drop(head)).joinToString("\n").trim()
  }

  private fun template(
    id: String,
    kind: TemplateKind,
    emoji: String,
    accent: Long,
    titleFormat: String,
    descriptionFormat: String,
    instruction: String,
    sampleTitle: String,
    sampleDescription: String,
    sampleLocation: String?,
    sampleWhen: String,
  ) = StyleTemplate(id, kind, emoji, accent, titleFormat, descriptionFormat, instruction, sampleTitle, sampleDescription, sampleLocation, sampleWhen)
}
