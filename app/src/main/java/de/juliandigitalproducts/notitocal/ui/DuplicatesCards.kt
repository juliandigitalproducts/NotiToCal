// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.ui

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Launch
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.juliandigitalproducts.notitocal.R
import de.juliandigitalproducts.notitocal.output.DuplicateMatcher
import de.juliandigitalproducts.notitocal.output.DuplicateMatcher.CalendarEventItem
import de.juliandigitalproducts.notitocal.output.DuplicateMatcher.DuplicateCategory
import de.juliandigitalproducts.notitocal.output.DuplicateMatcher.DuplicateCluster
import de.juliandigitalproducts.notitocal.output.DuplicateMatcher.MatchReason
import de.juliandigitalproducts.notitocal.output.DuplicateMatcher.MergeHistoryRecord
import de.juliandigitalproducts.notitocal.output.DuplicateMatcher.MergeProposal
import de.juliandigitalproducts.notitocal.output.DuplicateMatcher.RemovalMode
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

// Duplicates: cluster card, merge and detail dialogs, merge history, and their labels.

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DuplicateClusterCard(
  cluster: DuplicateCluster,
  aiLoading: Boolean,
  onInspectEvent: (CalendarEventItem) -> Unit,
  onIgnore: () -> Unit,
  onAskAi: () -> Unit,
  onMergeRequest: (MergeProposal) -> Unit,
) {
  val context = LocalContext.current
  var customizeExpanded by rememberSaveable { mutableStateOf(false) }

  // Interactive user customization state for this cluster
  var selectedPrimaryId by remember(cluster.id, cluster.defaultPrimaryId) {
    mutableLongStateOf(cluster.defaultPrimaryId)
  }
  var selectedTitleEventId by remember(cluster.id, cluster.defaultPrimaryId) {
    mutableLongStateOf(cluster.defaultPrimaryId)
  }
  var includeLocation by rememberSaveable(cluster.id) { mutableStateOf(true) }
  var includeDescriptions by rememberSaveable(cluster.id) { mutableStateOf(true) }
  var includeAttendees by rememberSaveable(cluster.id) { mutableStateOf(true) }
  var includeReminders by rememberSaveable(cluster.id) { mutableStateOf(true) }

  val baseProposal = remember(
    cluster.events,
    selectedPrimaryId,
    selectedTitleEventId,
    includeLocation,
    includeDescriptions,
    includeAttendees,
    includeReminders,
  ) {
    DuplicateMatcher.buildMergeProposal(
      events = cluster.events,
      primaryEventId = selectedPrimaryId,
      includeTitleFromId = selectedTitleEventId,
      includeLocation = includeLocation,
      includeDescriptions = includeDescriptions,
      includeAttendees = includeAttendees,
      includeReminders = includeReminders,
    )
  }

  var customTitle by remember(baseProposal.title) { mutableStateOf(baseProposal.title) }
  var customLocation by remember(baseProposal.location) { mutableStateOf(baseProposal.location) }

  val effectiveProposal = baseProposal.copy(
    title = customTitle.ifBlank { baseProposal.title },
    location = customLocation,
  )

  val (catLabel, catColor) = when (cluster.category) {
    DuplicateCategory.CERTAIN -> stringResource(R.string.dup_cat_certain) to Color(0xFF2E7D32)
    DuplicateCategory.PROBABLE -> stringResource(R.string.dup_cat_probable) to Color(0xFFE65100)
    DuplicateCategory.UNSURE -> stringResource(R.string.dup_cat_unsure) to Color(0xFF6A1B9A)
  }

  val animatedConf by animateFloatAsState(
    targetValue = cluster.confidence.toFloat(),
    animationSpec = tween(durationMillis = 500),
    label = "conf",
  )

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = Gaps.Edge)
      .animateContentSize(animationSpec = tween(260)),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    border = BorderStroke(1.dp, catColor.copy(alpha = 0.45f)),
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
  ) {
    Column(Modifier.padding(Gaps.Inner), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      // Header: Category Badge + Confidence Score
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = catColor.copy(alpha = 0.15f),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              when (cluster.category) {
                DuplicateCategory.CERTAIN -> Icons.Filled.Verified
                DuplicateCategory.PROBABLE -> Icons.Filled.CheckCircle
                DuplicateCategory.UNSURE -> Icons.Filled.AutoAwesome
              },
              contentDescription = null,
              tint = catColor,
              modifier = Modifier.size(16.dp),
            )
            Text(
              catLabel,
              style = MaterialTheme.typography.labelMedium,
              color = catColor,
              fontWeight = FontWeight.Bold,
            )
          }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            stringResource(R.string.dup_confidence_badge, (cluster.confidence * 100).roundToInt()),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = catColor,
          )
        }
      }

      LinearProgressIndicator(
        progress = { animatedConf },
        modifier = Modifier
          .fillMaxWidth()
          .height(5.dp)
          .clip(RoundedCornerShape(3.dp)),
        color = catColor,
      )

      // Involved Events List
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        cluster.events.forEach { ev ->
          val isPrimary = ev.eventId == selectedPrimaryId
          val quality = DuplicateMatcher.dataQualityScore(ev)
          val isBestQuality = ev.eventId == cluster.defaultPrimaryId

          Surface(
            modifier = Modifier
              .fillMaxWidth()
              .clickable { onInspectEvent(ev) },
            shape = RoundedCornerShape(12.dp),
            color = if (isPrimary) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(
              width = if (isPrimary) 1.5.dp else 1.dp,
              color = if (isPrimary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
            ),
          ) {
            Row(
              modifier = Modifier.padding(12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              RadioButton(
                selected = isPrimary,
                onClick = { selectedPrimaryId = ev.eventId },
              )
              Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Text(
                    ev.title,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  if (isBestQuality) {
                    Surface(
                      shape = RoundedCornerShape(4.dp),
                      color = MaterialTheme.colorScheme.primary,
                    ) {
                      Row(
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                      ) {
                        Icon(Icons.Filled.Star, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(10.dp))
                        Text(
                          stringResource(R.string.dup_best_quality_badge, quality),
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.onPrimary,
                          maxLines = 1,
                          softWrap = false,
                        )
                      }
                    }
                  }
                }

                // Date & Time
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  Icon(Icons.Filled.Schedule, null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                  Text(
                    formatEventDateTime(context, ev),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }

                // Location if present
                if (ev.location.isNotBlank()) {
                  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.LocationOn, null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.secondary)
                    Text(
                      ev.location,
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }

                // Calendar badge
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  Box(
                    Modifier
                      .size(8.dp)
                      .clip(CircleShape)
                      .background(Color(ev.calendarColor or 0xFF000000.toInt())),
                  )
                  Text(
                    listOf(ev.calendarName, ev.calendarAccount).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }

              IconButton(onClick = { onInspectEvent(ev) }) {
                Icon(Icons.Filled.Info, contentDescription = stringResource(R.string.dup_view_details))
              }
            }
          }
        }
      }

      // Reasons why these events were flagged as duplicates
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          stringResource(R.string.dup_reasons_header),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          cluster.reasons.forEach { reason ->
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
            ) {
              Text(
                formatMatchReason(context, reason),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              )
            }
          }
        }
      }

      // AI Advice Banner if available
      AnimatedVisibility(visible = cluster.aiAdvice != null) {
        cluster.aiAdvice?.let { ai ->
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(12.dp),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              verticalAlignment = Alignment.Top,
            ) {
              Icon(Icons.Filled.AutoAwesome, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
              Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                  stringResource(R.string.dup_ai_advice_title, (ai.confidence * 100).roundToInt()),
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
                Text(
                  ai.explanation,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
              }
            }
          }
        }
      }

      // Expandable Manual Merge Customization & Field Picker
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clickable { customizeExpanded = !customizeExpanded }
          .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          stringResource(R.string.dup_customize_merge_label),
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.primary,
        )
        Icon(
          if (customizeExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
        )
      }

      AnimatedVisibility(
        visible = customizeExpanded,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          HorizontalDivider()
          Text(
            stringResource(R.string.dup_select_title_hint),
            style = MaterialTheme.typography.labelMedium,
          )
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            cluster.events.map { it.eventId to it.title }.distinctBy { it.second }.forEach { (id, t) ->
              FilterChip(
                selected = selectedTitleEventId == id && customTitle == t,
                onClick = {
                  selectedTitleEventId = id
                  customTitle = t
                },
                label = { Text(t) },
              )
            }
          }

          OutlinedTextField(
            value = customTitle,
            onValueChange = { customTitle = it },
            label = { Text(stringResource(R.string.dup_merged_title_field)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )

          OutlinedTextField(
            value = customLocation,
            onValueChange = { customLocation = it },
            label = { Text(stringResource(R.string.dup_merged_location_field)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )

          // Checkboxes for adopting fields from secondary events
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { includeLocation = !includeLocation }) {
            Checkbox(checked = includeLocation, onCheckedChange = { includeLocation = it })
            Text(stringResource(R.string.dup_adopt_location), style = MaterialTheme.typography.bodyMedium)
          }
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { includeDescriptions = !includeDescriptions }) {
            Checkbox(checked = includeDescriptions, onCheckedChange = { includeDescriptions = it })
            Text(stringResource(R.string.dup_adopt_description), style = MaterialTheme.typography.bodyMedium)
          }
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { includeAttendees = !includeAttendees }) {
            Checkbox(checked = includeAttendees, onCheckedChange = { includeAttendees = it })
            Text(stringResource(R.string.dup_adopt_attendees), style = MaterialTheme.typography.bodyMedium)
          }
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { includeReminders = !includeReminders }) {
            Checkbox(checked = includeReminders, onCheckedChange = { includeReminders = it })
            Text(stringResource(R.string.dup_adopt_reminders), style = MaterialTheme.typography.bodyMedium)
          }
        }
      }

      // Action Buttons Row
      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Button(
          onClick = { onMergeRequest(effectiveProposal) },
        ) {
          Icon(Icons.Filled.CallMerge, null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.dup_merge_action))
        }

        OutlinedButton(onClick = onIgnore) {
          Icon(Icons.Filled.Close, null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.dup_keep_not_duplicate))
        }

        if (cluster.aiAdvice == null) {
          TextButton(
            onClick = onAskAi,
            enabled = !aiLoading,
          ) {
            if (aiLoading) {
              CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            } else {
              Icon(Icons.Filled.AutoAwesome, null, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.dup_ask_ai_btn))
          }
        }
      }
    }
  }
}

@Composable
internal fun MergeConfirmationDialog(
  cluster: DuplicateCluster,
  proposal: MergeProposal,
  removalMode: RemovalMode,
  onConfirm: () -> Unit,
  onExportBackupFirst: () -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val primary = cluster.events.firstOrNull { it.eventId == proposal.primaryEventId } ?: cluster.events.first()
  val removed = cluster.events.filter { it.eventId != primary.eventId }
  val sourceCalendars = cluster.events.map { it.calendarName.ifBlank { "Kalender #${it.calendarId}" } }.distinct()

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.dup_confirm_title)) },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        // 1. Which event stays?
        Text(
          stringResource(R.string.dup_confirm_kept_header),
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.primary,
        )
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(proposal.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (proposal.location.isNotBlank()) {
              Text("📍 ${proposal.location}", style = MaterialTheme.typography.bodySmall)
            }
            Text("🗓️ ${proposal.targetCalendarName}", style = MaterialTheme.typography.bodySmall)
          }
        }

        // 2. Which events are removed / marked?
        Text(
          stringResource(
            if (removalMode == RemovalMode.DELETE) R.string.dup_confirm_removed_header
            else R.string.dup_confirm_marked_header
          ),
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.error,
        )
        removed.forEach { sec ->
          Text(
            "• „${sec.title}“ (${sec.calendarName})",
            style = MaterialTheme.typography.bodySmall,
          )
        }

        // 3. Which information is adopted?
        Text(
          stringResource(R.string.dup_confirm_adopted_header),
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.primary,
        )
        if (proposal.adoptedFieldsSummary.isEmpty()) {
          Text(
            stringResource(R.string.dup_confirm_adopted_default),
            style = MaterialTheme.typography.bodySmall,
          )
        } else {
          proposal.adoptedFieldsSummary.forEach { item ->
            Text("✓ " + adoptedLabel(item), style = MaterialTheme.typography.bodySmall)
          }
        }

        // 4. Which calendars do the events come from?
        Text(
          stringResource(R.string.dup_confirm_calendars_header, sourceCalendars.joinToString(", ")),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // 5. Safety & 30-day undo note + optional file backup button
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = MaterialTheme.colorScheme.surfaceContainerHighest,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              stringResource(R.string.dup_confirm_undo_hint),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
              onClick = onExportBackupFirst,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Icon(Icons.Filled.FileUpload, null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text(stringResource(R.string.dup_export_backup))
            }
          }
        }
      }
    },
    confirmButton = {
      Button(onClick = onConfirm) {
        Icon(Icons.Filled.Check, null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.dup_merge_action))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.cancel))
      }
    },
  )
}

@Composable
internal fun EventDetailsDialog(
  event: CalendarEventItem,
  onDismiss: () -> Unit,
  onOpenInCalendar: () -> Unit,
) {
  val context = LocalContext.current
  val quality = DuplicateMatcher.dataQualityScore(event)
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(event.title) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("🕒 ${formatEventDateTime(context, event)}", style = MaterialTheme.typography.bodyMedium)
        if (event.location.isNotBlank()) {
          Text("📍 ${event.location}", style = MaterialTheme.typography.bodyMedium)
        }
        Text(
          "🗓️ ${event.calendarName}" + (if (event.calendarAccount.isNotBlank()) " (${event.calendarAccount})" else ""),
          style = MaterialTheme.typography.bodyMedium,
        )
        Text(
          stringResource(R.string.dup_best_quality_badge, quality),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
        )
        if (event.attendees.isNotEmpty()) {
          Text("👥 ${event.attendees.joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
        }
        if (event.reminderMinutes.isNotEmpty()) {
          val res = LocalResources.current
          Text("🔔 ${event.reminderMinutes.joinToString { res.getString(R.string.interval_minutes, it) }}", style = MaterialTheme.typography.bodySmall)
        }
        if (event.description.isNotBlank()) {
          HorizontalDivider()
          Text(
            event.description.take(600),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onOpenInCalendar) {
        Icon(Icons.AutoMirrored.Filled.Launch, null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.open_in_calendar_app))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.ok))
      }
    },
  )
}

@Composable
internal fun MergeHistoryCard(
  record: MergeHistoryRecord,
  onUndo: () -> Unit,
) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = Gaps.Edge),
    shape = RoundedCornerShape(14.dp),
    colors = CardDefaults.cardColors(
      containerColor = if (record.undone) MaterialTheme.colorScheme.surfaceContainerLow
      else MaterialTheme.colorScheme.surfaceContainer,
    ),
  ) {
    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          record.summary,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.weight(1f),
        )
        Text(
          DateUtils.getRelativeTimeSpanString(record.timestamp, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString(),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Text(
        stringResource(R.string.dup_history_primary, record.primaryAfter.title, record.primaryAfter.calendarName),
        style = MaterialTheme.typography.bodySmall,
      )
      record.removedEvents.forEach { sec ->
        Text(
          stringResource(R.string.dup_history_merged, sec.title, sec.calendarName),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
      ) {
        if (record.undone) {
          Text(
            stringResource(R.string.dup_already_undone),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.outline,
          )
        } else {
          OutlinedButton(onClick = onUndo) {
            Icon(Icons.AutoMirrored.Filled.Undo, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.dup_undo_btn))
          }
        }
      }
    }
  }
}

private fun formatEventDateTime(context: android.content.Context, ev: CalendarEventItem): String {
  val dateFmt = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
  val timeFmt = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
  val date = ev.localDate()
  return if (ev.allDay) {
    "${date.format(dateFmt)} · ${context.getString(R.string.all_day)}"
  } else {
    val zone = ZoneId.systemDefault()
    val startDt = Instant.ofEpochMilli(ev.startMillis).atZone(zone).toLocalDateTime()
    val endDt = Instant.ofEpochMilli(ev.endMillis).atZone(zone).toLocalDateTime()
    "${startDt.format(dateFmt)}, ${startDt.format(timeFmt)}–${endDt.format(timeFmt)}"
  }
}

private fun formatMatchReason(context: android.content.Context, reason: MatchReason): String = when (reason.code) {
  "EXACT_TIME" -> context.getString(R.string.dup_reason_exact_time)
  "OVERLAPPING_TIME" -> context.getString(R.string.dup_reason_overlapping_time)
  "ALLDAY_AND_TIMED" -> context.getString(R.string.dup_reason_allday_and_timed)
  "SAME_DAY_ALLDAY" -> context.getString(R.string.dup_reason_same_day_allday)
  "SAME_DAY_NEAR_TIME" -> context.getString(R.string.dup_reason_same_day_near, reason.detail)
  "SAME_DAY" -> context.getString(R.string.dup_reason_same_day)
  "NEAR_TIME" -> context.getString(R.string.dup_reason_near_time)
  "EXACT_TITLE" -> context.getString(R.string.dup_reason_exact_title, reason.detail)
  "STEM_OR_TYPO_TITLE" -> context.getString(R.string.dup_reason_stem_title, reason.detail)
  "SIMILAR_TITLE" -> context.getString(R.string.dup_reason_similar_title, reason.detail)
  "PARTIAL_TITLE" -> context.getString(R.string.dup_reason_similar_title, reason.detail)
  "LOCATION_MATCH" -> context.getString(R.string.dup_reason_location_match, reason.detail)
  "LOCATION_SIMILAR" -> context.getString(R.string.dup_reason_location_match, reason.detail)
  "CROSS_CALENDAR" -> context.getString(R.string.dup_reason_cross_calendar, reason.detail)
  else -> reason.detail.ifBlank { reason.code }
}

/** Text for one code of [DuplicateMatcher.MergeProposal.adoptedFieldsSummary]; older entries are shown as they are. */
@Composable
private fun adoptedLabel(code: String): String {
  val arg = code.substringAfter('|', "")
  return when (code.substringBefore('|')) {
    "title" -> stringResource(R.string.dup_adopt_title, arg)
    "time" -> stringResource(R.string.dup_adopt_time)
    "location" -> stringResource(R.string.dup_adopt_location, arg)
    "description" -> stringResource(R.string.dup_adopt_description)
    "attendees" -> stringResource(R.string.dup_adopt_attendees, arg.toIntOrNull() ?: 0)
    "reminders" -> stringResource(R.string.dup_adopt_reminders, arg)
    else -> code
  }
}
