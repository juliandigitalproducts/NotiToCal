// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.widget

import android.content.Context
import androidx.core.content.edit
import de.juliandigitalproducts.notitocal.data.AppJson
import de.juliandigitalproducts.notitocal.data.AppSettings
import de.juliandigitalproducts.notitocal.data.LogEntry
import de.juliandigitalproducts.notitocal.model.runSafely
import de.juliandigitalproducts.notitocal.ui.CalendarFilter
import kotlinx.serialization.Serializable

@Serializable
enum class WidgetTheme { SYSTEM, LIGHT, DARK }

/** The kinds of home screen widget; they offer different options. */
enum class WidgetKind(val hasEntries: Boolean, val hasActions: Boolean) {
  MEMOS(hasEntries = true, hasActions = true),
  MEMOS_UNFILTERED(hasEntries = true, hasActions = true),
  QUICK_CAMERA(hasEntries = false, hasActions = false);

  companion object {
    fun of(providerClassName: String?): WidgetKind = when (providerClassName) {
      UnfilteredVoiceMemosWidgetProvider::class.java.name -> MEMOS_UNFILTERED
      QuickCameraWidgetProvider::class.java.name -> QUICK_CAMERA
      else -> MEMOS
    }
  }
}

/** Look and content of one placed widget. */
@Serializable
data class WidgetConfig(
  /** Background opacity, 0.2 … 1. */
  val opacity: Float = DEFAULT_OPACITY,
  /** Calendar keys as in [CalendarFilter] (a routing rule id or [CalendarFilter.DEFAULT]); empty = all calendars. */
  val calendars: Set<String> = emptySet(),
  /** Shows the "Photo appointment" and "Open app" buttons. */
  val showActions: Boolean = true,
  val theme: WidgetTheme = WidgetTheme.SYSTEM,
  /** Text zoom, 0.5 … 2. */
  val textScale: Float = 1f,
) {
  /** Values from an old or edited store are pulled back into range. */
  fun sanitized() = copy(opacity = opacity.coerceIn(MIN_OPACITY, 1f), textScale = textScale.coerceIn(MIN_TEXT_SCALE, MAX_TEXT_SCALE))

  /** Whether [e] belongs to one of the chosen calendars (with the current routing rules). */
  fun shows(e: LogEntry, s: AppSettings): Boolean {
    // A calendar whose rule was deleted or disabled meanwhile no longer counts; none left = all calendars.
    val keys = calendars.mapNotNull { CalendarFilter.valid(it, s) }
    return keys.isEmpty() || keys.any { CalendarFilter.matches(e, it, s) }
  }

  companion object {
    const val DEFAULT_OPACITY = 0.94f
    const val MIN_OPACITY = 0.2f
    const val MIN_TEXT_SCALE = 0.5f
    const val MAX_TEXT_SCALE = 2f
  }
}

/** The settings of one placed widget in a backup; [kind] is a [WidgetKind] name. */
@Serializable
data class WidgetBackup(val kind: String, val config: WidgetConfig)

/** One stored [WidgetConfig] per widget id. */
object WidgetConfigStore {
  private const val PREFS = "widget_config"
  /** Widget settings from a backup that wait for a widget of the same kind to be placed (ids differ per device). */
  private const val RESTORED = "restored_from_backup"
  private fun key(id: Int) = "widget_$id"
  private val BACKUPS = kotlinx.serialization.builtins.ListSerializer(WidgetBackup.serializer())

  private val PROVIDERS = listOf(
    VoiceMemosWidgetProvider::class.java, UnfilteredVoiceMemosWidgetProvider::class.java, QuickCameraWidgetProvider::class.java,
  )

  fun has(context: Context, id: Int) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains(key(id))

  /** The settings of every widget placed now, for a backup. */
  fun exportAll(context: Context): List<WidgetBackup> {
    val manager = android.appwidget.AppWidgetManager.getInstance(context) ?: return emptyList()
    return PROVIDERS.flatMap { provider ->
      val ids = runSafely { manager.getAppWidgetIds(android.content.ComponentName(context, provider)) }.getOrNull() ?: IntArray(0)
      ids.map { WidgetBackup(WidgetKind.of(provider.name).name, load(context, it)) }
    }
  }

  /** Keeps the widget settings of a backup until widgets are placed again ([restoredFor]). */
  fun restore(context: Context, widgets: List<WidgetBackup>) {
    if (widgets.isEmpty()) return
    val valid = widgets.filter { w -> WidgetKind.entries.any { it.name == w.kind } }.map { it.copy(config = it.config.sanitized()) }.take(50)
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(RESTORED, AppJson.encodeToString(BACKUPS, valid)) }
  }

  private fun restoredList(context: Context): List<WidgetBackup> {
    val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(RESTORED, null) ?: return emptyList()
    return runSafely { AppJson.decodeFromString(BACKUPS, raw) }.getOrDefault(emptyList())
  }

  /** The next restored settings for a newly placed widget of [kind], or null. */
  fun restoredFor(context: Context, kind: WidgetKind): WidgetConfig? = restoredList(context).firstOrNull { it.kind == kind.name }?.config

  /** Uses up the restored settings [restoredFor] returned, so the next widget gets the next one. */
  fun consumeRestored(context: Context, kind: WidgetKind) {
    val list = restoredList(context).toMutableList()
    val index = list.indexOfFirst { it.kind == kind.name }
    if (index < 0) return
    list.removeAt(index)
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
      if (list.isEmpty()) remove(RESTORED) else putString(RESTORED, AppJson.encodeToString(BACKUPS, list))
    }
  }

  fun load(context: Context, id: Int): WidgetConfig {
    val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key(id), null) ?: return WidgetConfig()
    return runSafely { AppJson.decodeFromString<WidgetConfig>(raw) }.getOrDefault(WidgetConfig()).sanitized()
  }

  fun save(context: Context, id: Int, config: WidgetConfig) =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(key(id), AppJson.encodeToString(config.sanitized())) }

  fun delete(context: Context, ids: IntArray) =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { ids.forEach { remove(key(it)) } }
}
