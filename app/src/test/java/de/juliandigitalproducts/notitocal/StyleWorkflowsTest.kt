// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal

import de.juliandigitalproducts.notitocal.analysis.StyleSamples
import de.juliandigitalproducts.notitocal.analysis.StyleTemplates
import de.juliandigitalproducts.notitocal.model.Detection
import de.juliandigitalproducts.notitocal.model.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Styles and workflows (optimisation 03.12.2026): switching between styles loses nothing, empty fields leave no
 * empty labels, long titles stay whole, every style has samples and words in every app language.
 */
class StyleWorkflowsTest {
  private val all = StyleTemplates.events + StyleTemplates.tasks

  private fun rule(kind: Kind, title: String, description: String, location: String? = null, start: String? = null, end: String? = null, due: String? = null, allDay: Boolean = false) =
    Detection(kind, title = title, description = description, location = location, start = start, end = end, due = due, allDay = allDay, engine = "rules")

  private fun apply(d: Detection, id: String, lang: String = "de") =
    if (d.kind == Kind.TASK) StyleTemplates.applyToRuleEntry(d, StyleTemplates.DEFAULT_EVENT, id, lang, withMessage = true)
    else StyleTemplates.applyToRuleEntry(d, id, StyleTemplates.DEFAULT_TASK, lang, withMessage = true)

  private fun templatesFor(kind: Kind) = if (kind == Kind.TASK) StyleTemplates.tasks else StyleTemplates.events

  /** Bug until 0.1.9: a notes line ending with ":" ("Mitbringen:") or a lone "•" was dropped by every style. */
  @Test fun notesLinesSurviveEveryStyle() {
    val notes = "Nachricht von Anna (WhatsApp)\nMitbringen:\n- Brot\n•\nBitte pünktlich sein"
    listOf(
      rule(Kind.EVENT, "Grillen bei Tom", notes, "Gartenweg 3", start = "2026-12-05T16:00", end = "2026-12-05T19:00"),
      rule(Kind.TASK, "Salat machen", notes, due = "2026-12-05"),
    ).forEach { d ->
      templatesFor(d.kind).forEach { t ->
        val out = apply(d, t.id)
        // A style may put its label in front of the first notes line by design ("• ", "Notizen: ", "Nächster Schritt: ");
        // every line itself must be there whole.
        notes.lines().forEach { line -> assertTrue("${t.id} lost '$line':\n${out.description}", out.description.lines().any { it == line || it.endsWith(" $line") }) }
        assertTrue("${t.id} title ${out.title}", out.title.contains(d.title))
        assertEquals("${t.id} place", d.location, out.location)
        assertEquals("${t.id} start", d.start, out.start)
        assertEquals("${t.id} due", d.due, out.due)
      }
    }
  }

  /** Text from a message is never read as part of the format ("{location}" typed by someone stays as it is). */
  @Test fun messageTextIsNotAPlaceholder() {
    val d = rule(Kind.EVENT, "Party {location}", "Code {w_notes} {title}", "Halle", start = "2026-12-05T20:00")
    all.filter { it.kind.name == "EVENT" }.forEach { t ->
      val out = apply(d, t.id)
      assertTrue("${t.id} ${out.title}", out.title.contains("Party {location}"))
      assertTrue("${t.id} ${out.description}", out.description.contains("Code {w_notes} {title}"))
    }
  }

  /** Empty fields: no "📍", "🕒", "Ort:", "Notizen:" or "Fällig:" without a value, in any style. */
  @Test fun emptyFieldsLeaveNoEmptyLabels() {
    listOf(rule(Kind.EVENT, "Treffen", ""), rule(Kind.TASK, "Anrufen", "")).forEach { d ->
      templatesFor(d.kind).forEach { t ->
        val out = apply(d, t.id)
        out.description.lines().forEach { line ->
          val l = line.trim()
          assertFalse("${t.id} empty label '$l'", l.endsWith(":") || l in setOf("📍", "🕒", "•"))
        }
        assertTrue("${t.id} ${out.title}", out.title.contains("Treffen") || out.title.contains("Anrufen"))
      }
    }
  }

  /** Long titles and long unbroken words are kept whole (the preview cuts them visually, the entry never). */
  @Test fun longTitlesStayWhole() {
    val longWord = "Donaudampfschifffahrtsgesellschaftskapitänsmützenhalterungsreparaturtermin"
    val title = "$longWord mit sehr vielen weiteren Wörtern ".repeat(4).trim()
    val d = rule(Kind.EVENT, title, "Notiz", "Ort", start = "2026-12-05T10:00")
    StyleTemplates.events.forEach { t ->
      val out = apply(d, t.id)
      assertTrue(t.id, out.title.contains(title))
      assertTrue(t.id, out.title.length <= title.length + 20)
    }
  }

  /** Switching the style of the same entry back and forth gives the same result: nothing is lost on the way. */
  @Test fun switchingStylesIsLossless() {
    val d = rule(Kind.EVENT, "Kino mit Lea", "Nachricht von Lea (Signal)\nKarten habe ich", "Filmpalast", start = "2026-12-06T20:15", end = "2026-12-06T22:30")
    val first = StyleTemplates.events.associate { it.id to apply(d, it.id) }
    StyleTemplates.events.reversed().forEach { t -> assertEquals(t.id, first[t.id], apply(d, t.id)) }
  }

  @Test fun whenLabelForEveryCase() {
    fun w(d: Detection, lang: String = "de") = StyleTemplates.whenLabel(d, lang)
    assertEquals("05.12.2026 · 15:00–16:30", w(rule(Kind.EVENT, "a", "", start = "2026-12-05T15:00", end = "2026-12-05T16:30")))
    assertEquals("05.12.2026 · 15:00", w(rule(Kind.EVENT, "a", "", start = "2026-12-05T15:00")))
    assertEquals("05.12.2026 · ganztägig", w(rule(Kind.EVENT, "a", "", start = "2026-12-05", allDay = true)))
    assertEquals("05.12.2026 · 22:00 – 06.12.2026 02:00", w(rule(Kind.EVENT, "a", "", start = "2026-12-05T22:00", end = "2026-12-06T02:00")))
    assertEquals("05.12.2026 · 09:00", w(rule(Kind.TASK, "a", "", due = "2026-12-05T09:00")))
    assertEquals("05.12.2026", w(rule(Kind.TASK, "a", "", due = "2026-12-05")))
    assertEquals("", w(rule(Kind.EVENT, "a", "")))
    // An end before the start (bad data) is not shown.
    assertEquals("05.12.2026 · 15:00", w(rule(Kind.EVENT, "a", "", start = "2026-12-05T15:00", end = "2026-12-05T14:00")))
    // Other languages: a date in their own format, the "all day" word in that language.
    listOf("en", "fr", "ja", "zh", "ru", "tr").forEach { lang ->
      val label = w(rule(Kind.EVENT, "a", "", start = "2026-12-05", allDay = true), lang)
      assertTrue("$lang $label", label.endsWith(StyleSamples.words(lang).getValue("w_all_day")) && label.contains("2026"))
    }
  }

  /** Every style has its sample and every label word in every language the app speaks (also the four new ones). */
  @Test fun everyLanguageHasSamplesAndWords() {
    val languages = listOf("en", "de", "fr", "es", "it", "pt", "pl", "ja", "zh", "ru", "tr")
    assertEquals(languages.toSet(), StyleSamples.supportedLanguages)
    val keys = StyleSamples.words("en").keys
    languages.forEach { lang ->
      assertEquals(lang, keys, StyleSamples.words(lang).keys)
      all.forEach { t ->
        if (lang != "en") assertTrue("$lang ${t.id} sample", StyleSamples.sample(lang, t.id) != null)
        val p = StyleTemplates.preview(t, lang)
        assertFalse("$lang ${t.id} ${p.title} ${p.description}", (p.title + p.description).contains("{"))
        assertTrue("$lang ${t.id}", p.title.isNotBlank() && p.description.isNotBlank())
      }
    }
    assertEquals("Встреча: Обсуждение бюджета", StyleTemplates.preview(StyleTemplates.event("event_formal"), "ru").title)
    assertEquals("⏰ 図書館に本を返す", StyleTemplates.preview(StyleTemplates.task("task_due"), "ja").title)
  }

  @Test fun workflowStylesAndPromptInstructions() {
    assertEquals(all.size, all.map { it.id }.toSet().size)
    all.forEach { t -> assertTrue(t.id, t.instruction.startsWith("Style id ${t.id}")) }
    val block = StyleTemplates.promptBlock("event_chat", "task_due")
    assertTrue(block, block.contains("Style id event_chat") && block.contains("Style id task_due"))
    // Group chat: place first, then who wrote what; summary: time, place, notes.
    val chat = StyleTemplates.preview(StyleTemplates.event("event_chat"), "de")
    assertEquals("💬 Spieleabend", chat.title)
    assertEquals("📍 Bei Sam", chat.description.lines().first())
    assertTrue(chat.description, chat.description.contains("Sam: Freitag 19 Uhr bei mir?"))
    val summary = StyleTemplates.preview(StyleTemplates.event("event_summary"), "de")
    assertEquals(listOf("🕒 Mi 13. Mai · 18:30–19:30", "📍 Schule, Raum 12"), summary.description.lines().take(2))
    assertTrue(summary.description, summary.description.lines()[2].startsWith("Notizen: "))
    // A prefix-only title of a new style is recognised too.
    assertTrue(StyleTemplates.isOnlyPrefix("💬"))
    assertTrue(StyleTemplates.isOnlyPrefix("Встреча:"))
  }
}
