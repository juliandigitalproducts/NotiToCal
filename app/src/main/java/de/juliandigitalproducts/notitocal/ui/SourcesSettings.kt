// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.ui

import androidx.core.net.toUri
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Launch
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import de.juliandigitalproducts.notitocal.data.ScreenshotAppFilter
import androidx.compose.material3.RadioButton
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.juliandigitalproducts.notitocal.R
import de.juliandigitalproducts.notitocal.capture.AntiVocaleUtils
import de.juliandigitalproducts.notitocal.capture.AntiVocaleWatch
import de.juliandigitalproducts.notitocal.capture.AntiVocaleWorker
import de.juliandigitalproducts.notitocal.capture.FolderWatch
import de.juliandigitalproducts.notitocal.capture.IcsCalendarSource
import de.juliandigitalproducts.notitocal.capture.NotificationCaptureService
import de.juliandigitalproducts.notitocal.capture.ShareAndClipboardSource
import de.juliandigitalproducts.notitocal.capture.SmsRcsSource
import de.juliandigitalproducts.notitocal.capture.TelegramUserApiSource
import de.juliandigitalproducts.notitocal.capture.VoiceNotes
import de.juliandigitalproducts.notitocal.capture.WhatsAppSource
import de.juliandigitalproducts.notitocal.data.AiEngine
import de.juliandigitalproducts.notitocal.data.AppSettings
import de.juliandigitalproducts.notitocal.data.FilterListMode
import de.juliandigitalproducts.notitocal.data.OcrEngineMode
import de.juliandigitalproducts.notitocal.diagnostics.SelfTest
import de.juliandigitalproducts.notitocal.model.Captured
import de.juliandigitalproducts.notitocal.model.SourceType
import de.juliandigitalproducts.notitocal.model.runSafely
import de.juliandigitalproducts.notitocal.widget.QuickCaptureActivity
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// ------------------------------------------------------------------ 10 Source Tiles Dashboard

private data class SourceTileSpec(
  val key: String,
  val title: String,
  val subtitle: String,
  val icon: ImageVector,
  val active: Boolean,
  val count: Int = 0,
)

@Composable
fun SourcesScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
  val context = LocalContext.current
  val s by Ui.app.settings.state.collectAsState()
  val recent by Ui.app.log.entries.collectAsState()
  // Counts per source over the whole history.
  val entries by androidx.compose.runtime.produceState(initialValue = recent, recent) {
    value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Ui.app.log.allEntries() }
  }
  val tick = rememberResumeTick()
  val access = remember(tick) { NotificationCaptureService.isEnabled(context) }
  val mediaGranted = remember(tick) { Ui.granted(context, Ui.imagePermission) }

  val counts = remember(entries) {
    mapOf(
      "whatsapp" to entries.count { it.source == SourceType.WHATSAPP || it.packageName.contains("whatsapp") || it.appLabel.contains("WhatsApp", ignoreCase = true) },
      "telegram_api" to entries.count { it.source == SourceType.TELEGRAM_API },
      "telegram_bot" to entries.count { it.source == SourceType.TELEGRAM },
      "notifications" to entries.count { it.source == SourceType.NOTIFICATION },
      "imap" to entries.count { it.source == SourceType.IMAP },
      "sms_rcs" to entries.count { it.source == SourceType.SMS_RCS || it.packageName in setOf("com.google.android.apps.messaging", "com.samsung.android.messaging") },
      "screenshots" to entries.count { it.source == SourceType.SCREENSHOT },
      "voice_memo" to entries.count { it.source == SourceType.VOICE_MEMO },
      "calendar_ics" to entries.count { it.source == SourceType.CALENDAR_ICS },
      "share_clipboard" to entries.count { it.source in setOf(SourceType.SHARED_TEXT, SourceType.SHARED_IMAGE, SourceType.CLIPBOARD, SourceType.MANUAL) },
    )
  }

  SubScreen(stringResource(R.string.section_sources), onBack) {
    Hint(stringResource(R.string.sources_dashboard_intro))

    SettingGroupCard {
      SettingNav(
        title = stringResource(R.string.diagnose),
        subtitle = stringResource(R.string.diagnose_body),
        icon = Icons.Filled.Science,
      ) { onOpen("settings/diagnose") }
    }

    Spacer(Modifier.height(6.dp))

    val tiles = listOf(
      SourceTileSpec(
        key = "whatsapp",
        title = stringResource(R.string.source_whatsapp_title),
        subtitle = stringResource(R.string.src_wa_sub),
        icon = Icons.AutoMirrored.Filled.Chat,
        active = (s.whatsappEnabled && (s.whatsappPersonalEnabled || s.whatsappBusinessEnabled)) && access,
        count = counts["whatsapp"] ?: 0,
      ),
      SourceTileSpec(
        key = "telegram",
        title = stringResource(R.string.source_telegram),
        subtitle = stringResource(R.string.src_tg_sub),
        icon = Icons.Filled.Security,
        active = ((s.notificationsEnabled && TelegramUserApiSource.TELEGRAM_PACKAGES.any { it in s.monitoredApps }) && access) ||
          s.telegramEnabled || (s.telegramApiEnabled && s.telegramApiConnectedUser.isNotBlank()),
        count = (counts["telegram_api"] ?: 0) + (counts["telegram_bot"] ?: 0) + entries.count { it.packageName in TelegramUserApiSource.TELEGRAM_PACKAGES },
      ),
      SourceTileSpec(
        key = "notifications",
        title = stringResource(R.string.source_notifications),
        subtitle = stringResource(R.string.src_notif_sub, installedCount(s.monitoredApps)),
        icon = Icons.Filled.Notifications,
        active = (s.notificationsEnabled || s.smsRcsEnabled) && access,
        count = (counts["notifications"] ?: 0) + (counts["sms_rcs"] ?: 0),
      ),
      SourceTileSpec(
        key = "imap",
        title = stringResource(R.string.source_imap),
        subtitle = if (s.imapAccounts.isEmpty()) stringResource(R.string.source_imap_sub) else stringResource(R.string.src_imap_count, s.imapAccounts.count { it.enabled }),
        icon = Icons.Filled.Email,
        active = s.imapEnabled && s.imapAccounts.any { it.enabled },
        count = counts["imap"] ?: 0,
      ),
      SourceTileSpec(
        key = "screenshots",
        title = stringResource(R.string.source_screenshots),
        subtitle = stringResource(R.string.source_screenshots_sub),
        icon = Icons.Filled.CameraAlt,
        active = s.screenshotsEnabled && mediaGranted,
        count = counts["screenshots"] ?: 0,
      ),
      SourceTileSpec(
        key = "voice_memo",
        title = stringResource(R.string.source_voice_memo),
        subtitle = stringResource(R.string.source_voice_memo_sub),
        icon = Icons.Filled.Mic,
        active = s.antiVocaleEnabled,
        count = counts["voice_memo"] ?: 0,
      ),
      SourceTileSpec(
        key = "calendar_ics",
        title = stringResource(R.string.source_ics_title),
        subtitle = stringResource(R.string.source_ics_sub),
        icon = Icons.Filled.CalendarMonth,
        active = s.icsEnabled,
        count = counts["calendar_ics"] ?: 0,
      ),
      SourceTileSpec(
        key = "share_clipboard",
        title = stringResource(R.string.source_share_clipboard),
        subtitle = stringResource(R.string.source_share_clipboard_sub),
        icon = Icons.Filled.Share,
        active = s.shareEnabled || s.clipboardEnabled,
        count = counts["share_clipboard"] ?: 0,
      ),
    )

    TileGrid(tiles, Modifier.padding(horizontal = Gaps.Edge), extraWideColumns = 4) { tile, _ ->
      SourceDashboardTile(spec = tile, onClick = { onOpen("settings/sources/${tile.key}") })
    }
  }
}

@Composable
private fun SourceDashboardTile(
  spec: SourceTileSpec,
  onClick: () -> Unit,
) {
  Card(
    onClick = onClick,
    modifier = Modifier.fillMaxWidth().fillMaxHeight(),
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(
      containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp, pressedElevation = 3.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          shape = CircleShape,
          color = if (spec.active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
          modifier = Modifier.size(38.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              spec.icon,
              contentDescription = null,
              tint = if (spec.active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(20.dp),
            )
          }
        }
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = if (spec.active) Color(0xFF2E7D32).copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerHighest,
        ) {
          Text(
            text = stringResource(if (spec.active) R.string.status_active_short else R.string.off),
            style = MaterialTheme.typography.labelSmall,
            color = if (spec.active) Color(0xFF2E7D32) else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      Spacer(Modifier.height(10.dp))

      Text(
        spec.title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(Modifier.height(2.dp))
      Text(
        spec.subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        lineHeight = 15.sp,
      )
      Spacer(Modifier.height(8.dp))
      Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f),
      ) {
        Text(
          text = stringResource(R.string.src_processed_count, spec.count),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
        )
      }
    }
  }
}

// ------------------------------------------------------------------ Reusable Interactive Setup Wizard Card

@Composable
fun SourceDetailScreen(sourceKey: String, onBack: () -> Unit, onOpen: (String) -> Unit) {
  when (sourceKey) {
    "whatsapp" -> WhatsAppSourceSubScreen(onBack, onOpen, initialTab = 0)
    "whatsapp_business" -> WhatsAppSourceSubScreen(onBack, onOpen, initialTab = 1)
    "telegram" -> TelegramCombinedSubScreen(onBack, onOpen, initialTab = 0)
    "telegram_bot" -> TelegramCombinedSubScreen(onBack, onOpen, initialTab = 1)
    "telegram_api" -> TelegramCombinedSubScreen(onBack, onOpen, initialTab = 2)
    "notifications" -> NotificationsSourceSubScreen(onBack, onOpen, initialTab = 0)
    "sms_rcs" -> NotificationsSourceSubScreen(onBack, onOpen, initialTab = 1)
    "imap" -> ImapSourceSubScreen(onBack)
    "screenshots" -> ScreenshotsSourceSubScreen(onBack, onOpen)
    "voice_memo" -> VoiceMemoSourceSubScreen(onBack)
    "calendar_ics" -> CalendarIcsSourceSubScreen(onBack)
    "share_clipboard" -> ShareClipboardSourceSubScreen(onBack, onOpen)
    else -> SourcesScreen(onBack, onOpen)
  }
}

// 1. WhatsApp & WhatsApp Business Submenu
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WhatsAppSourceSubScreen(
  onBack: () -> Unit,
  onOpen: (String) -> Unit,
  initialTab: Int = 0,
) {
  val context = LocalContext.current
  val s by Ui.app.settings.state.collectAsState()
  val tick = rememberResumeTick()
  val access = remember(tick) { NotificationCaptureService.isEnabled(context) }
  var selectedTab by rememberSaveable { mutableIntStateOf(initialTab) }

  SubScreen(stringResource(R.string.source_whatsapp_title), onBack) {
    Hint(stringResource(R.string.whatsapp_notification_mode_info))

    if (s.whatsappPersonalEnabled && s.whatsappBusinessEnabled) {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 8.dp, vertical = 4.dp),
      ) {
        Row(
          modifier = Modifier.padding(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
          Spacer(Modifier.width(10.dp))
          Text(
            text = stringResource(R.string.whatsapp_both_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
          )
        }
      }
    }

    val personalActive = s.whatsappPersonalEnabled && (WhatsAppSource.PKG_PERSONAL in s.monitoredApps) && access
    val businessActive = s.whatsappBusinessEnabled && (WhatsAppSource.PKG_BUSINESS in s.monitoredApps) && access

    Card(
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
      Row(
        modifier = Modifier.padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(10.dp))
        Text(
          text = stringResource(R.string.whatsapp_config_notice),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    SingleChoiceSegmentedButtonRow(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
      SegmentedButton(
        selected = selectedTab == 0,
        onClick = { selectedTab = 0 },
        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
        icon = {
          if (personalActive) {
            Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.status_active_short), modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
          } else {
            Icon(Icons.AutoMirrored.Filled.Chat, null, modifier = Modifier.size(16.dp))
          }
        },
        modifier = Modifier.defaultMinSize(minHeight = 44.dp),
      ) {
        Text(
          text = stringResource(R.string.whatsapp_personal),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          style = MaterialTheme.typography.labelMedium,
          modifier = Modifier.padding(horizontal = 2.dp),
        )
      }
      SegmentedButton(
        selected = selectedTab == 1,
        onClick = { selectedTab = 1 },
        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
        icon = {
          if (businessActive) {
            Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.status_active_short), modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
          } else {
            Icon(Icons.AutoMirrored.Filled.Chat, null, modifier = Modifier.size(16.dp))
          }
        },
        modifier = Modifier.defaultMinSize(minHeight = 44.dp),
      ) {
        Text(
          text = stringResource(R.string.whatsapp_business),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          style = MaterialTheme.typography.labelMedium,
          modifier = Modifier.padding(horizontal = 2.dp),
        )
      }
    }

    when (selectedTab) {
      0 -> {
        // Tab 0: WhatsApp (Privat)
        InteractiveSetupWizardCard(
          wizardTitle = stringResource(R.string.wz_whatsapp_title),
          steps = listOf(
            InteractiveStep(
              title = stringResource(R.string.wa_p_enable),
              description = stringResource(R.string.wa_p_enable_desc),
              isCompleted = s.whatsappPersonalEnabled && (WhatsAppSource.PKG_PERSONAL in s.monitoredApps),
            ) {
              SettingSwitch(stringResource(R.string.whatsapp_personal), s.whatsappPersonalEnabled) { v ->
                Ui.update {
                  val apps = if (v) it.monitoredApps + WhatsAppSource.PKG_PERSONAL else it.monitoredApps - WhatsAppSource.PKG_PERSONAL
                  it.copy(
                    whatsappPersonalEnabled = v,
                    whatsappEnabled = if (v) true else it.whatsappBusinessEnabled,
                    monitoredApps = apps,
                  )
                }
              }
            },
            InteractiveStep(
              title = stringResource(R.string.perm_listener),
              description = stringResource(R.string.perm_listener_body),
              isCompleted = access,
            ) {
              PermissionRow(stringResource(R.string.perm_listener), stringResource(R.string.perm_listener_body), access) {
                Ui.openNotificationAccess(context)
              }
            },
            InteractiveStep(
              title = stringResource(R.string.filter_groups_persons_title),
              description = stringResource(R.string.whatsapp_step3_desc),
              isCompleted = true,
            ) {
              FilterModeSelector(
                mode = s.whatsappFilterMode,
                onModeChange = { m -> Ui.update { it.copy(whatsappFilterMode = m) } },
              )
              SettingText(
                label = stringResource(
                  if (s.whatsappFilterMode == FilterListMode.ALL_EXCEPT) R.string.filter_excluded_names else R.string.filter_allowed_names,
                ),
                value = s.whatsappFilterContacts,
                placeholder = stringResource(R.string.wa_p_filter_ph),
              ) { v -> Ui.update { it.copy(whatsappFilterContacts = v) } }
            },
            InteractiveStep(
              title = stringResource(R.string.wa_p_check),
              description = stringResource(R.string.wa_p_check_desc),
              isCompleted = s.whatsappPersonalEnabled && access,
            ) {
              SourceTestAction { SelfTest.checkWhatsAppPersonal(Ui.app) }
            },
          ),
        )

        SettingGroupCard(title = stringResource(R.string.wz_whatsapp_title), emphasized = true) {
          SettingSwitch(stringResource(R.string.whatsapp_personal), s.whatsappPersonalEnabled) { v ->
            Ui.update {
              val apps = if (v) it.monitoredApps + WhatsAppSource.PKG_PERSONAL else it.monitoredApps - WhatsAppSource.PKG_PERSONAL
              it.copy(
                whatsappPersonalEnabled = v,
                whatsappEnabled = if (v) true else it.whatsappBusinessEnabled,
                monitoredApps = apps,
              )
            }
          }
          HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
          SettingSwitch(stringResource(R.string.ignore_groups), s.whatsappIgnoreGroups, stringResource(R.string.ignore_groups_body)) { v ->
            Ui.update { it.copy(whatsappIgnoreGroups = v) }
          }
          HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
          SettingSlider(
            title = stringResource(R.string.rate_limit_per_min),
            value = s.whatsappMaxMsgsPerMinute.toFloat(),
            range = 1f..30f,
            format = { "${it.roundToInt()} / Min." },
            subtitle = stringResource(R.string.rate_limit_per_min_desc),
          ) { v -> Ui.update { it.copy(whatsappMaxMsgsPerMinute = v.roundToInt()) } }
        }

        SettingGroupCard(title = stringResource(R.string.wa_filter_groups)) {
          Column(Modifier.padding(horizontal = Gaps.Inner, vertical = 8.dp)) {
            FilterModeSelector(
              mode = s.whatsappFilterMode,
              onModeChange = { m -> Ui.update { it.copy(whatsappFilterMode = m) } },
            )
          }
          SettingText(
            label = stringResource(
              if (s.whatsappFilterMode == FilterListMode.ALL_EXCEPT) R.string.filter_excluded_names else R.string.filter_allowed_names,
            ),
            value = s.whatsappFilterContacts,
            placeholder = stringResource(R.string.wa_p_filter_ph2),
            supporting = stringResource(R.string.filter_comma_hint),
          ) { v -> Ui.update { it.copy(whatsappFilterContacts = v) } }
          FilterSuggestionsChips(
            currentFilterText = s.whatsappFilterContacts,
            filterPredicate = { it.source == SourceType.WHATSAPP || it.packageName == WhatsAppSource.PKG_PERSONAL },
            onUpdateFilterText = { v -> Ui.update { it.copy(whatsappFilterContacts = v) } },
          )
          HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
          SourceTestAction { SelfTest.checkWhatsAppPersonal(Ui.app) }
        }
      }
      1 -> {
        // Tab 1: WhatsApp Business
        InteractiveSetupWizardCard(
          wizardTitle = stringResource(R.string.wz_wa_business_title),
          steps = listOf(
            InteractiveStep(
              title = stringResource(R.string.wa_b_enable),
              description = stringResource(R.string.wa_b_enable_desc),
              isCompleted = s.whatsappBusinessEnabled && (WhatsAppSource.PKG_BUSINESS in s.monitoredApps),
            ) {
              SettingSwitch(stringResource(R.string.whatsapp_business), s.whatsappBusinessEnabled, stringResource(R.string.whatsapp_business_desc)) { v ->
                Ui.update {
                  val apps = if (v) it.monitoredApps + WhatsAppSource.PKG_BUSINESS else it.monitoredApps - WhatsAppSource.PKG_BUSINESS
                  it.copy(
                    whatsappBusinessEnabled = v,
                    whatsappEnabled = if (v) true else it.whatsappPersonalEnabled,
                    monitoredApps = apps,
                  )
                }
              }
            },
            InteractiveStep(
              title = stringResource(R.string.perm_listener),
              description = stringResource(R.string.perm_listener_body),
              isCompleted = access,
            ) {
              PermissionRow(stringResource(R.string.perm_listener), stringResource(R.string.perm_listener_body), access) {
                Ui.openNotificationAccess(context)
              }
            },
            InteractiveStep(
              title = stringResource(R.string.wa_b_filter),
              description = stringResource(R.string.wa_b_filter_desc),
              isCompleted = true,
            ) {
              FilterModeSelector(
                mode = s.whatsappFilterMode,
                onModeChange = { m -> Ui.update { it.copy(whatsappFilterMode = m) } },
              )
              SettingText(
                label = stringResource(
                  if (s.whatsappFilterMode == FilterListMode.ALL_EXCEPT) R.string.filter_excluded_names else R.string.filter_allowed_names,
                ),
                value = s.whatsappFilterContacts,
                placeholder = stringResource(R.string.wa_b_filter_ph),
              ) { v -> Ui.update { it.copy(whatsappFilterContacts = v) } }
            },
            InteractiveStep(
              title = stringResource(R.string.wa_b_check),
              description = stringResource(R.string.wa_b_check_desc),
              isCompleted = s.whatsappBusinessEnabled && access,
            ) {
              SourceTestAction { SelfTest.checkWhatsAppBusiness(Ui.app) }
            },
          ),
        )

        SettingGroupCard(title = stringResource(R.string.wz_wa_business_title), emphasized = true) {
          SettingSwitch(stringResource(R.string.whatsapp_business), s.whatsappBusinessEnabled, stringResource(R.string.whatsapp_business_desc)) { v ->
            Ui.update {
              val apps = if (v) it.monitoredApps + WhatsAppSource.PKG_BUSINESS else it.monitoredApps - WhatsAppSource.PKG_BUSINESS
              it.copy(
                whatsappBusinessEnabled = v,
                whatsappEnabled = if (v) true else it.whatsappPersonalEnabled,
                monitoredApps = apps,
              )
            }
          }
          HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
          SettingSwitch(stringResource(R.string.ignore_groups), s.whatsappIgnoreGroups, stringResource(R.string.ignore_groups_body)) { v ->
            Ui.update { it.copy(whatsappIgnoreGroups = v) }
          }
          HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
          SettingSlider(
            title = stringResource(R.string.rate_limit_per_min),
            value = s.whatsappMaxMsgsPerMinute.toFloat(),
            range = 1f..30f,
            format = { "${it.roundToInt()} / Min." },
            subtitle = stringResource(R.string.rate_limit_per_min_desc),
          ) { v -> Ui.update { it.copy(whatsappMaxMsgsPerMinute = v.roundToInt()) } }
        }

        SettingGroupCard(title = stringResource(R.string.wa_b_filter_title)) {
          Column(Modifier.padding(horizontal = Gaps.Inner, vertical = 8.dp)) {
            FilterModeSelector(
              mode = s.whatsappFilterMode,
              onModeChange = { m -> Ui.update { it.copy(whatsappFilterMode = m) } },
            )
          }
          SettingText(
            label = stringResource(
              if (s.whatsappFilterMode == FilterListMode.ALL_EXCEPT) R.string.filter_excluded_names else R.string.filter_allowed_names,
            ),
            value = s.whatsappFilterContacts,
            placeholder = stringResource(R.string.wa_b_filter_ph2),
            supporting = stringResource(R.string.filter_comma_hint),
          ) { v -> Ui.update { it.copy(whatsappFilterContacts = v) } }
          FilterSuggestionsChips(
            currentFilterText = s.whatsappFilterContacts,
            filterPredicate = { it.source == SourceType.WHATSAPP || it.packageName == WhatsAppSource.PKG_BUSINESS },
            onUpdateFilterText = { v -> Ui.update { it.copy(whatsappFilterContacts = v) } },
          )
          HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
          SourceTestAction { SelfTest.checkWhatsAppBusiness(Ui.app) }
        }
      }
    }
  }
}

@Composable
internal fun FilterModeSelector(
  mode: FilterListMode,
  onModeChange: (FilterListMode) -> Unit,
) {
  SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
    SegmentedButton(
      selected = mode == FilterListMode.ALL_EXCEPT,
      onClick = { onModeChange(FilterListMode.ALL_EXCEPT) },
      shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
    ) {
      Text(stringResource(R.string.filter_mode_all_except))
    }
    SegmentedButton(
      selected = mode == FilterListMode.ONLY_SELECTED,
      onClick = { onModeChange(FilterListMode.ONLY_SELECTED) },
      shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
    ) {
      Text(stringResource(R.string.filter_mode_only_selected))
    }
  }
}

private data class ContactSuggestionChip(
  val filterValue: String,
  val displayLabel: String,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterSuggestionsChips(
  currentFilterText: String,
  filterPredicate: ((de.juliandigitalproducts.notitocal.data.LogEntry) -> Boolean)? = null,
  onUpdateFilterText: (String) -> Unit,
) {
  val entries by Ui.app.log.entries.collectAsState()
  val now = remember { System.currentTimeMillis() }
  val cutoff = remember(now) { now - (90L * 24 * 60 * 60 * 1000L) }
  val suggestions = remember(entries, cutoff) {
    val birthdayNames = mutableSetOf<String>()
    val birthdayRegex = Regex(
      """\b(?:geburtstag\s+von|hat(?:\s+(?:heute|morgen|übermorgen|bald|am\s+\d{1,2}\.?(?:\s+[a-zäöü]+)?))?\s+geburtstag|geburtstag(?:\s+hat|\s*:)?)\s+([A-ZÄÖÜ][a-zäöüß]+)|([A-ZÄÖÜ][a-zäöüß]+)\s+hat(?:\s+(?:heute|morgen|übermorgen|bald|am\s+\d{1,2}\.?(?:\s+[a-zäöü]+)?))?\s+geburtstag\b""",
      RegexOption.IGNORE_CASE
    )

    fun cleanSender(raw: String): String {
      var s = raw.trim()
      s = s.replace(Regex("""\s*\((?:\d+\s*(?:neue\s+)?(?:nachrichten?|messages?|msgs?|ungelesen|new)|[\+\d]+)\)""", RegexOption.IGNORE_CASE), "")
      s = s.replace(Regex("""\s*:\s*\d+\s*(?:neue\s+)?(?:nachrichten?|messages?)\s*$""", RegexOption.IGNORE_CASE), "")
      return s.trim()
    }

    entries.asSequence()
      .filter { it.created >= cutoff }
      .forEach { e ->
        birthdayRegex.findAll(e.text).forEach { m ->
          val n1 = m.groupValues[1].trim()
          val n2 = m.groupValues[2].trim()
          if (n1.isNotBlank()) birthdayNames.add(n1.lowercase())
          if (n2.isNotBlank()) birthdayNames.add(n2.lowercase())
        }
      }

    val chipsMap = mutableMapOf<ContactSuggestionChip, Int>()
    entries.asSequence()
      .filter { it.created >= cutoff }
      .filter { filterPredicate?.invoke(it) ?: true }
      .map { cleanSender(it.sender) }
      .filter { it.length >= 2 && !it.startsWith("+") }
      .forEach { raw ->
        if (raw.contains(" @ ") || raw.contains(" › ")) {
          val sep = if (raw.contains(" @ ")) " @ " else " › "
          val person = raw.substringBefore(sep).trim()
          val group = raw.substringAfter(sep).trim()
          if (group.isNotBlank() && person.isNotBlank()) {
            val linked = ContactSuggestionChip(filterValue = group, displayLabel = "$group › $person")
            chipsMap[linked] = (chipsMap[linked] ?: 0) + 3
            if (!birthdayNames.contains(person.lowercase())) {
              val indPerson = ContactSuggestionChip(filterValue = person, displayLabel = person)
              chipsMap[indPerson] = (chipsMap[indPerson] ?: 0) + 1
            }
            val grpOnly = ContactSuggestionChip(filterValue = group, displayLabel = group)
            chipsMap[grpOnly] = (chipsMap[grpOnly] ?: 0) + 1
          } else {
            val single = raw.ifBlank { group.ifBlank { person } }
            if (single.isNotBlank() && !birthdayNames.contains(single.lowercase())) {
              val c = ContactSuggestionChip(filterValue = single, displayLabel = single)
              chipsMap[c] = (chipsMap[c] ?: 0) + 1
            }
          }
        } else {
          if (!birthdayNames.contains(raw.lowercase())) {
            val c = ContactSuggestionChip(filterValue = raw, displayLabel = raw)
            chipsMap[c] = (chipsMap[c] ?: 0) + 1
          }
        }
      }

    chipsMap.entries
      .sortedByDescending { it.value }
      .take(14)
      .map { it.key }
  }

  if (suggestions.isNotEmpty()) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = Gaps.Inner, vertical = 6.dp)) {
      Text(
        text = stringResource(R.string.filter_suggestions_title),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(Modifier.height(4.dp))
      val existingItems = remember(currentFilterText) {
        currentFilterText.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
      }
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        suggestions.forEach { chip ->
          val isSelected = chip.filterValue.lowercase() in existingItems
          FilterChip(
            selected = isSelected,
            onClick = {
              val currentList = currentFilterText.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
              if (isSelected) {
                currentList.removeAll { it.equals(chip.filterValue, ignoreCase = true) }
              } else {
                currentList.add(chip.filterValue)
              }
              onUpdateFilterText(currentList.joinToString(", "))
            },
            label = { Text(chip.displayLabel, style = MaterialTheme.typography.labelSmall) },
            leadingIcon = if (isSelected) {
              { Icon(Icons.Filled.Check, null, modifier = Modifier.size(14.dp)) }
            } else null,
          )
        }
      }
    }
  }
}

// 4. General Messenger & System Notifications Submenu (including SMS & RCS)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotificationsSourceSubScreen(
  onBack: () -> Unit,
  onOpen: (String) -> Unit,
  initialTab: Int = 0,
) {
  val context = LocalContext.current
  val s by Ui.app.settings.state.collectAsState()
  val tick = rememberResumeTick()
  val access = remember(tick) { NotificationCaptureService.isEnabled(context) }
  var selectedTab by rememberSaveable { mutableIntStateOf(initialTab) }

  SubScreen(
    title = if (selectedTab == 0) stringResource(R.string.source_notifications) else stringResource(R.string.source_sms_rcs_title),
    onBack = onBack,
  ) {
    SingleChoiceSegmentedButtonRow(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
      SegmentedButton(
        selected = selectedTab == 0,
        onClick = { selectedTab = 0 },
        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
        icon = { Icon(Icons.Filled.Notifications, null, modifier = Modifier.size(16.dp)) },
        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
      ) {
        Text(
          text = stringResource(R.string.source_notifications),
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          textAlign = TextAlign.Center,
          style = MaterialTheme.typography.labelMedium,
        )
      }
      SegmentedButton(
        selected = selectedTab == 1,
        onClick = { selectedTab = 1 },
        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
        icon = { Icon(Icons.Filled.Sms, null, modifier = Modifier.size(16.dp)) },
        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
      ) {
        Text(
          text = stringResource(R.string.source_sms_rcs_title),
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          textAlign = TextAlign.Center,
          style = MaterialTheme.typography.labelMedium,
        )
      }
    }

    when (selectedTab) {
      0 -> {
        InteractiveSetupWizardCard(
          wizardTitle = stringResource(R.string.wizard_interactive_title),
          steps = listOf(
            InteractiveStep(
              title = stringResource(R.string.perm_listener),
              description = stringResource(R.string.perm_listener_body),
              isCompleted = access,
            ) {
              PermissionRow(stringResource(R.string.perm_listener), stringResource(R.string.perm_listener_body), access) {
                Ui.openNotificationAccess(context)
              }
            },
            InteractiveStep(
              title = stringResource(R.string.monitored_apps),
              description = stringResource(R.string.wizard_apps_body),
              isCompleted = s.monitoredApps.isNotEmpty(),
            ) {
              Button(onClick = { onOpen("apps") }) {
                Text(stringResource(R.string.monitored_apps))
              }
            },
            InteractiveStep(
              title = stringResource(R.string.source_test_button),
              description = stringResource(R.string.diagnose_body),
              isCompleted = s.notificationsEnabled && access,
            ) {
              SourceTestAction { SelfTest.checkNotifications(Ui.app) }
            },
          ),
        )

        SettingGroupCard(title = stringResource(R.string.source_notifications), emphasized = true) {
          SettingSwitch(
            stringResource(R.string.source_notifications),
            s.notificationsEnabled,
          ) { v -> Ui.update { it.copy(notificationsEnabled = v) } }
          HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
          PermissionRow(stringResource(R.string.perm_listener), stringResource(R.string.perm_listener_body), access) {
            Ui.openNotificationAccess(context)
          }
          HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
          SettingNav(
            stringResource(R.string.monitored_apps),
            installedCount(s.monitoredApps).let { n -> pluralStringResource(R.plurals.summary_apps, n, n) },
          ) { onOpen("apps") }
          HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
          SettingSwitch(
            stringResource(R.string.ignore_groups),
            s.ignoreGroupChats,
            stringResource(R.string.ignore_groups_body),
          ) { v -> Ui.update { it.copy(ignoreGroupChats = v) } }
          HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
          SourceTestAction { SelfTest.checkNotifications(Ui.app) }
        }
      }
      1 -> {
        InteractiveSetupWizardCard(
          wizardTitle = stringResource(R.string.wz_sms_title),
          steps = listOf(
            InteractiveStep(
              title = stringResource(R.string.source_sms_rcs_title),
              description = stringResource(R.string.source_sms_rcs_sub),
              isCompleted = s.smsRcsEnabled && access,
            ) {
              SettingSwitch(stringResource(R.string.source_sms_rcs_title), s.smsRcsEnabled) { v ->
                Ui.update { st ->
                  val apps = if (v) st.monitoredApps + SmsRcsSource.PACKAGES else st.monitoredApps - SmsRcsSource.PACKAGES
                  st.copy(smsRcsEnabled = v, monitoredApps = apps)
                }
              }
              PermissionRow(stringResource(R.string.perm_listener), stringResource(R.string.perm_listener_body), access) {
                Ui.openNotificationAccess(context)
              }
            },
            InteractiveStep(
              title = stringResource(R.string.sms_ignore_2fa),
              description = stringResource(R.string.sms_ignore_2fa_desc),
              isCompleted = true,
            ) {
              SettingSwitch(stringResource(R.string.sms_ignore_2fa), s.smsIgnore2fa, stringResource(R.string.sms_ignore_2fa_desc)) { v ->
                Ui.update { it.copy(smsIgnore2fa = v) }
              }
            },
            InteractiveStep(
              title = stringResource(R.string.filter_groups_persons_title),
              description = stringResource(R.string.filter_comma_hint),
              isCompleted = true,
            ) {
              FilterModeSelector(
                mode = s.smsFilterMode,
                onModeChange = { m -> Ui.update { it.copy(smsFilterMode = m) } },
              )
              SettingText(
                label = stringResource(
                  if (s.smsFilterMode == FilterListMode.ALL_EXCEPT) R.string.filter_excluded_names else R.string.filter_allowed_names,
                ),
                value = s.smsFilterSenders,
                placeholder = stringResource(R.string.sms_filter_ph),
              ) { v -> Ui.update { it.copy(smsFilterSenders = v) } }
              SourceTestAction { SelfTest.checkSmsRcs(Ui.app) }
            },
          ),
        )

        SettingGroupCard(title = stringResource(R.string.source_sms_rcs_title), emphasized = true) {
          SettingSwitch(stringResource(R.string.source_sms_rcs_title), s.smsRcsEnabled, stringResource(R.string.source_sms_rcs_sub)) { v ->
            Ui.update { st ->
              val apps = if (v) st.monitoredApps + SmsRcsSource.PACKAGES else st.monitoredApps - SmsRcsSource.PACKAGES
              st.copy(smsRcsEnabled = v, monitoredApps = apps)
            }
          }
          HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
          SettingSwitch(stringResource(R.string.sms_ignore_2fa), s.smsIgnore2fa, stringResource(R.string.sms_ignore_2fa_desc)) { v ->
            Ui.update { it.copy(smsIgnore2fa = v) }
          }
          HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
          Column(Modifier.padding(horizontal = Gaps.Inner, vertical = 8.dp)) {
            FilterModeSelector(
              mode = s.smsFilterMode,
              onModeChange = { m -> Ui.update { it.copy(smsFilterMode = m) } },
            )
          }
          SettingText(
            label = stringResource(
              if (s.smsFilterMode == FilterListMode.ALL_EXCEPT) R.string.filter_excluded_names else R.string.filter_allowed_names,
            ),
            value = s.smsFilterSenders,
            placeholder = stringResource(R.string.sms_filter_ph2),
            supporting = stringResource(R.string.filter_comma_hint),
          ) { v -> Ui.update { it.copy(smsFilterSenders = v) } }
          FilterSuggestionsChips(
            currentFilterText = s.smsFilterSenders,
            filterPredicate = { it.source == SourceType.SMS_RCS || it.packageName in setOf("com.google.android.apps.messaging", "com.samsung.android.messaging") },
            onUpdateFilterText = { v -> Ui.update { it.copy(smsFilterSenders = v) } },
          )
          HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
          SourceTestAction { SelfTest.checkSmsRcs(Ui.app) }
        }
      }
    }
  }
}

// 6. SMS & RCS Submenu (forwarder to combined Notifications & SMS/RCS screen)
@Composable
private fun SmsRcsSourceSubScreen(onBack: () -> Unit) {
  NotificationsSourceSubScreen(onBack = onBack, onOpen = {}, initialTab = 1)
}

// 7. Screenshots & FotoTermin Submenu
@Composable
private fun ScreenshotsSourceSubScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
  val context = LocalContext.current
  val s by Ui.app.settings.state.collectAsState()
  val tick = rememberResumeTick()
  var refresh by remember { mutableIntStateOf(0) }
  val mediaGranted = remember(tick, refresh) { Ui.granted(context, Ui.imagePermission) }
  val mediaLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
    refresh++
    if (ok) Ui.update { it.copy(screenshotsEnabled = true) }
  }

  SubScreen(stringResource(R.string.source_screenshots), onBack) {
    InteractiveSetupWizardCard(
      wizardTitle = stringResource(R.string.wizard_interactive_title),
      steps = listOf(
        InteractiveStep(
          title = stringResource(R.string.screenshots_enabled),
          description = stringResource(R.string.screenshots_body),
          isCompleted = s.screenshotsEnabled && mediaGranted,
        ) {
          SettingSwitch(
            stringResource(R.string.screenshots_enabled),
            s.screenshotsEnabled && mediaGranted,
          ) { v ->
            if (v && !mediaGranted) mediaLauncher.launch(Ui.imagePermission) else Ui.update { it.copy(screenshotsEnabled = v) }
          }
        },
        InteractiveStep(
          title = stringResource(R.string.widget_photo_event),
          description = stringResource(R.string.source_screenshots_sub),
          isCompleted = true,
        ) {
          Button(
            onClick = {
              runSafely {
                context.startActivity(
                  Intent(context, QuickCaptureActivity::class.java).apply {
                    action = QuickCaptureActivity.ACTION_QUICK_CAMERA
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                  },
                )
              }
            },
          ) {
            Icon(Icons.Filled.CameraAlt, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.widget_photo_event))
          }
        },
        InteractiveStep(
          title = stringResource(R.string.source_test_button),
          description = stringResource(R.string.selftest_ocr),
          isCompleted = s.screenshotsEnabled && mediaGranted,
        ) {
          SourceTestAction { SelfTest.checkScreenshots(Ui.app) }
        },
      ),
    )

    SettingGroupCard(title = stringResource(R.string.source_screenshots), emphasized = true) {
      SettingSwitch(
        stringResource(R.string.screenshots_enabled),
        s.screenshotsEnabled && mediaGranted,
        stringResource(R.string.screenshots_body),
      ) { v ->
        if (v && !mediaGranted) mediaLauncher.launch(Ui.imagePermission) else Ui.update { it.copy(screenshotsEnabled = v) }
      }
      HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
      SettingSwitch(
        stringResource(R.string.analyze_notification_images),
        s.analyzeNotificationImages,
        stringResource(R.string.analyze_notification_images_desc),
      ) { v ->
        Ui.update { it.copy(analyzeNotificationImages = v) }
      }
      if (s.analyzeNotificationImages) {
        SettingSwitch(
          stringResource(R.string.notification_images_to_ai),
          s.notificationImagesToAi,
          stringResource(R.string.notification_images_to_ai_desc),
        ) { v ->
          Ui.update { it.copy(notificationImagesToAi = v) }
        }
      }
      HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
      Column(Modifier.padding(horizontal = Gaps.Inner, vertical = 8.dp)) {
        Text(
          stringResource(R.string.ocr_quick_switch_title),
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(6.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
          OcrEngineMode.entries.forEachIndexed { idx, mode ->
            SegmentedButton(
              selected = s.ocrEngineMode == mode,
              onClick = { Ui.update { it.copy(ocrEngineMode = mode) } },
              shape = SegmentedButtonDefaults.itemShape(index = idx, count = OcrEngineMode.entries.size),
            ) {
              Text(mode.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
            }
          }
        }
      }
      HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
      SettingSwitch(
        stringResource(R.string.screenshot_vision),
        s.screenshotVision,
        stringResource(R.string.screenshot_vision_body),
        enabled = s.engine == AiEngine.CLOUD || s.engine == AiEngine.SELF_HOSTED,
      ) { v ->
        Ui.update { it.copy(screenshotVision = v) }
      }
      HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
      SettingNav(
        stringResource(R.string.monitored_folders),
        stringResource(R.string.monitored_folders_body),
      ) { onOpen("settings/folders") }
      HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
      SourceTestAction { SelfTest.checkScreenshots(Ui.app) }
    }

    ScreenshotAppFilterCard(s, onOpen)
  }
}

/** Which apps' screenshots are analysed: all, the ones watched for notifications, or a chosen list. */
@Composable
private fun ScreenshotAppFilterCard(s: AppSettings, onOpen: (String) -> Unit) {
  SettingGroupCard(title = stringResource(R.string.shot_apps_title)) {
    listOf(
      ScreenshotAppFilter.ALL to R.string.shot_apps_all,
      ScreenshotAppFilter.NOTIFICATION_APPS to R.string.shot_apps_notif,
      ScreenshotAppFilter.SELECTED to R.string.shot_apps_selected,
    ).forEach { (mode, label) ->
      Row(
        Modifier.fillMaxWidth()
          .selectable(selected = s.screenshotAppFilter == mode, role = Role.RadioButton) { Ui.update { it.copy(screenshotAppFilter = mode) } }
          .padding(horizontal = Gaps.Inner, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        RadioButton(selected = s.screenshotAppFilter == mode, onClick = null)
        Spacer(Modifier.width(12.dp))
        Text(stringResource(label), style = MaterialTheme.typography.bodyLarge)
      }
    }
    if (s.screenshotAppFilter == ScreenshotAppFilter.SELECTED) {
      SettingNav(stringResource(R.string.shot_apps_pick), stringResource(R.string.shot_apps_count, s.screenshotApps.size)) {
        onOpen("settings/screenshot_apps")
      }
    }
    Hint(stringResource(R.string.shot_apps_hint))
  }
}

// 8. Voice Memos & Anti-Vocale Submenu
@Composable
private fun VoiceMemoSourceSubScreen(onBack: () -> Unit) {
  val context = LocalContext.current
  val s by Ui.app.settings.state.collectAsState()

  SubScreen(stringResource(R.string.source_voice_memo), onBack) {
    InteractiveSetupWizardCard(
      wizardTitle = stringResource(R.string.wizard_interactive_title),
      steps = listOf(
        InteractiveStep(
          title = stringResource(R.string.anti_vocale_open_app),
          description = stringResource(R.string.anti_vocale_intro),
          isCompleted = true,
        ) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { AntiVocaleUtils.openApp(context) }) {
              Text(stringResource(R.string.anti_vocale_open_app))
            }
            OutlinedButton(onClick = { AntiVocaleUtils.openPlayStore(context) }) {
              Text(stringResource(R.string.anti_vocale_play_store))
            }
          }
        },
        InteractiveStep(
          title = stringResource(R.string.anti_vocale_pick_folder),
          description = stringResource(R.string.anti_vocale_guide_steps),
          isCompleted = s.antiVocaleEnabled,
        ) {
          SettingSwitch(
            stringResource(R.string.anti_vocale_switch),
            s.antiVocaleEnabled,
          ) { v -> Ui.update { it.copy(antiVocaleEnabled = v) } }
        },
        InteractiveStep(
          title = stringResource(R.string.source_test_button),
          description = stringResource(R.string.anti_vocale_check_connection),
          isCompleted = s.antiVocaleEnabled,
        ) {
          SourceTestAction { SelfTest.checkVoiceMemos(Ui.app) }
        },
      ),
    )

    SettingGroupCard(title = stringResource(R.string.source_voice_memo), emphasized = true) {
      Hint(stringResource(R.string.anti_vocale_intro))
      SettingSwitch(
        stringResource(R.string.anti_vocale_switch),
        s.antiVocaleEnabled,
        stringResource(R.string.anti_vocale_switch_desc),
      ) { v ->
        Ui.update { it.copy(antiVocaleEnabled = v) }
      }
      if (s.antiVocaleEnabled) {
        AntiVocaleIntegrationCard()
      }
      SettingSwitch(
        stringResource(R.string.memo_summary),
        s.memoSummary,
        stringResource(R.string.memo_summary_body),
      ) { v -> Ui.update { it.copy(memoSummary = v) } }
      HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
      SourceTestAction { SelfTest.checkVoiceMemos(Ui.app) }
    }
  }
}

// 9. Calendar Invitations & ICS Files Submenu
@Composable
private fun CalendarIcsSourceSubScreen(onBack: () -> Unit) {
  val context = LocalContext.current
  val s by Ui.app.settings.state.collectAsState()
  val scope = rememberCoroutineScope()
  var scanMsg by remember { mutableStateOf<String?>(null) }
  val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
    if (uri != null) {
      runSafely { FolderWatch.persist(context, uri) }
      Ui.update { it.copy(icsFolderUri = uri.toString(), icsEnabled = true) }
    }
  }

  SubScreen(stringResource(R.string.source_ics_title), onBack) {
    InteractiveSetupWizardCard(
      wizardTitle = stringResource(R.string.wizard_interactive_title),
      steps = listOf(
        InteractiveStep(
          title = stringResource(R.string.source_ics_title),
          description = stringResource(R.string.source_ics_desc),
          isCompleted = s.icsEnabled,
        ) {
          SettingSwitch(stringResource(R.string.source_ics_title), s.icsEnabled) { v ->
            Ui.update { it.copy(icsEnabled = v) }
          }
        },
        InteractiveStep(
          title = stringResource(R.string.ics_pick_folder),
          description = stringResource(R.string.ics_folder_hint),
          isCompleted = s.icsFolderUri.isNotBlank(),
        ) {
          Button(onClick = { folderPicker.launch(null) }) {
            Icon(Icons.Filled.FolderOpen, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.ics_pick_folder))
          }
          if (s.icsFolderUri.isNotBlank()) {
            Text(
              FolderWatch.label(s.icsFolderUri),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }
        },
        InteractiveStep(
          title = stringResource(R.string.source_test_button),
          description = stringResource(R.string.source_ics_sub),
          isCompleted = s.icsEnabled && s.icsFolderUri.isNotBlank(),
        ) {
          SourceTestAction { SelfTest.checkCalendarIcs(Ui.app) }
        },
      ),
    )

    SettingGroupCard(title = stringResource(R.string.source_ics_title), emphasized = true) {
      Hint(stringResource(R.string.source_ics_desc))
      SettingSwitch(stringResource(R.string.source_ics_title), s.icsEnabled, stringResource(R.string.source_ics_sub)) { v ->
        Ui.update { it.copy(icsEnabled = v) }
      }
      HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Gaps.Inner, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        OutlinedButton(onClick = { folderPicker.launch(null) }, modifier = Modifier.weight(1f)) {
          Icon(Icons.Filled.FolderOpen, null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text(if (s.icsFolderUri.isBlank()) stringResource(R.string.ics_pick_folder) else FolderWatch.label(s.icsFolderUri))
        }
        if (s.icsFolderUri.isNotBlank()) {
          Button(onClick = {
            scope.launch {
              val n = IcsCalendarSource.scanFolder(Ui.app)
              scanMsg = "$n .ics Datei(en) importiert"
            }
          }) {
            Text(stringResource(R.string.voice_scan_now))
          }
        }
      }
      scanMsg?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = Gaps.Inner, vertical = 4.dp))
      }
      HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
      SourceTestAction { SelfTest.checkCalendarIcs(Ui.app) }
    }
  }
}

// 10. Share Menu & Clipboard Import Submenu
@Composable
private fun ShareClipboardSourceSubScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
  val context = LocalContext.current
  val resources = LocalResources.current
  val s by Ui.app.settings.state.collectAsState()
  val scope = rememberCoroutineScope()
  var clipResult by remember { mutableStateOf<String?>(null) }

  SubScreen(stringResource(R.string.source_share_clipboard), onBack) {
    InteractiveSetupWizardCard(
      wizardTitle = stringResource(R.string.wizard_interactive_title),
      steps = listOf(
        InteractiveStep(
          title = stringResource(R.string.share_source_enabled),
          description = stringResource(R.string.wizard_share_tip_body),
          isCompleted = s.shareEnabled,
        ) {
          SettingSwitch(stringResource(R.string.share_source_enabled), s.shareEnabled) { v ->
            Ui.update { it.copy(shareEnabled = v) }
          }
        },
        InteractiveStep(
          title = stringResource(R.string.clipboard_enabled),
          description = stringResource(R.string.clipboard_enabled_body),
          isCompleted = s.clipboardEnabled,
        ) {
          SettingSwitch(stringResource(R.string.clipboard_enabled), s.clipboardEnabled) { v ->
            Ui.update { it.copy(clipboardEnabled = v) }
          }
        },
        InteractiveStep(
          title = stringResource(R.string.source_test_button),
          description = stringResource(R.string.clipboard_analyze_now),
          isCompleted = s.shareEnabled || s.clipboardEnabled,
        ) {
          SourceTestAction { SelfTest.checkShareAndClipboard(Ui.app) }
        },
      ),
    )

    SettingGroupCard(title = stringResource(R.string.source_share_clipboard), emphasized = true) {
      Hint(stringResource(R.string.wizard_share_tip_body))
      SettingSwitch(
        stringResource(R.string.share_source_enabled),
        s.shareEnabled,
        stringResource(R.string.share_source_enabled_body),
      ) { v -> Ui.update { it.copy(shareEnabled = v) } }
      HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
      SettingSwitch(
        stringResource(R.string.clipboard_enabled),
        s.clipboardEnabled,
        stringResource(R.string.clipboard_enabled_body),
      ) { v -> Ui.update { it.copy(clipboardEnabled = v) } }

      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Gaps.Inner, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = {
            val text = ShareAndClipboardSource.readClipboard(context)
            if (text.isNullOrBlank()) {
              clipResult = resources.getString(R.string.clipboard_empty)
            } else {
              scope.launch {
                val res = runSafely {
                  Ui.app.pipeline.process(
                    Captured(
                      source = SourceType.CLIPBOARD,
                      appLabel = resources.getString(R.string.source_share_clipboard),
                      text = text,
                    ),
                    userInitiated = true,
                  )
                }.getOrNull()
                clipResult = if (res != null) {
                  onOpen("entry/${res.logId}")
                  null
                } else {
                  resources.getString(R.string.share_nothing_found)
                }
              }
            }
          },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Icon(Icons.Filled.ContentPaste, null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(8.dp))
          Text(stringResource(R.string.clipboard_analyze_now))
        }
      }
      clipResult?.let {
        Text(
          it,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = Gaps.Inner, vertical = 2.dp),
        )
      }
      HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
      SourceTestAction { SelfTest.checkShareAndClipboard(Ui.app) }
    }
  }
}

@Composable
fun SourceTestAction(runCheck: suspend () -> SelfTest.Step) {
  val scope = rememberCoroutineScope()
  var running by remember { mutableStateOf(false) }
  var result by remember { mutableStateOf<SelfTest.Step?>(null) }

  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = Gaps.Inner, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      OutlinedButton(
        enabled = !running,
        onClick = {
          running = true
          result = null
          scope.launch {
            result = runSafely { runCheck() }.getOrElse { e ->
              SelfTest.Step(passed = false, error = e.message ?: e.javaClass.simpleName)
            }
            running = false
          }
        },
      ) {
        if (running) {
          CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
          Spacer(Modifier.width(8.dp))
        }
        Text(stringResource(R.string.source_test_button))
      }

      result?.let { step ->
        Icon(
          if (step.passed) Icons.Filled.CheckCircle else Icons.Filled.Cancel,
          contentDescription = null,
          tint = if (step.passed) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error,
          modifier = Modifier.size(20.dp),
        )
        Text(
          text = step.error.ifBlank { step.analysis.ifBlank { stringResource(if (step.passed) R.string.selftest_passed else R.string.selftest_failed) } },
          style = MaterialTheme.typography.bodySmall,
          color = if (step.passed) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
          modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

/** Anti-Vocale local transcription integration card with setup instructions, links, and folder picker. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AntiVocaleIntegrationCard() {
  val context = LocalContext.current
  val resources = LocalResources.current
  val s by Ui.app.settings.state.collectAsState()
  val scope = rememberCoroutineScope()
  var checkMsg by remember { mutableStateOf<String?>(null) }
  var checking by remember { mutableStateOf(false) }
  var checkFailed by remember { mutableStateOf(false) }
  var scanning by remember { mutableStateOf(false) }
  var scanProgress by remember { mutableStateOf<Triple<Int, Int, String>?>(null) }

  val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
    if (uri != null) {
      runSafely { FolderWatch.persist(context, uri) }
      Ui.update { it.copy(antiVocaleFolderUri = uri.toString(), antiVocaleAutoImport = true) }
      checkMsg = null
    }
  }

  Card(
    modifier = Modifier.fillMaxWidth().padding(horizontal = Gaps.Edge, vertical = 8.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    shape = RoundedCornerShape(16.dp),
  ) {
    Column(Modifier.padding(Gaps.Inner), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Filled.Description, null, tint = MaterialTheme.colorScheme.primary)
        Text(
          stringResource(R.string.anti_vocale_title),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
        )
      }

      Text(
        stringResource(R.string.anti_vocale_intro),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Button(onClick = { AntiVocaleUtils.openApp(context) }) {
          Icon(Icons.AutoMirrored.Filled.Launch, null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.anti_vocale_open_app))
        }
        OutlinedButton(onClick = { AntiVocaleUtils.openPlayStore(context) }) {
          Text(stringResource(R.string.anti_vocale_play_store))
        }
        TextButton(onClick = { AntiVocaleUtils.openGitHub(context) }) {
          Text(stringResource(R.string.anti_vocale_github))
        }
      }

      HorizontalDivider()

      Text(
        stringResource(R.string.anti_vocale_guide_title),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        stringResource(R.string.anti_vocale_guide_steps),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface,
      )

      if (s.antiVocaleFolderUri.isBlank()) {
        Button(
          onClick = { folderPicker.launch(null) },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Icon(Icons.Filled.FolderOpen, null)
          Spacer(Modifier.width(8.dp))
          Text(stringResource(R.string.anti_vocale_pick_folder))
        }
      } else {
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Filled.Folder, null, tint = MaterialTheme.colorScheme.primary)
            Text(
              FolderWatch.label(s.antiVocaleFolderUri),
              style = MaterialTheme.typography.bodySmall,
              modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { folderPicker.launch(null) }) {
              Icon(Icons.Filled.Edit, stringResource(R.string.edit))
            }
          }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            enabled = !checking,
            onClick = {
              checking = true
              checkMsg = null
              scope.launch {
                val count = AntiVocaleWatch.checkFolder(context, s.antiVocaleFolderUri.toUri())
                checking = false
                checkFailed = count < 0
                checkMsg = if (count >= 0) {
                  resources.getQuantityString(R.plurals.anti_vocale_check_ok, count, count)
                } else {
                  resources.getString(R.string.anti_vocale_check_failed)
                }
              }
            },
          ) {
            Text(stringResource(R.string.anti_vocale_check_connection))
          }

          TextButton(onClick = {
            val old = s.antiVocaleFolderUri
            Ui.update { it.copy(antiVocaleFolderUri = "", antiVocaleAutoImport = false) }
            FolderWatch.release(context, old)
            checkMsg = null
          }) {
            Text(stringResource(R.string.remove))
          }
        }

        checkMsg?.let {
          Text(
            it,
            style = MaterialTheme.typography.bodySmall,
            color = if (checkFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
          )
        }

        SettingSwitch(
          stringResource(R.string.anti_vocale_auto_import),
          s.antiVocaleAutoImport,
          stringResource(R.string.anti_vocale_auto_import_desc),
        ) { v -> Ui.update { it.copy(antiVocaleAutoImport = v) } }
        if (s.antiVocaleAutoImport) {
          SettingDropdown(
            stringResource(R.string.anti_vocale_interval),
            AntiVocaleWorker.INTERVALS,
            s.antiVocaleCheckMinutes.takeIf { it in AntiVocaleWorker.INTERVALS } ?: 30,
            display = { m -> intervalLabel(context, m) },
          ) { m -> Ui.update { it.copy(antiVocaleCheckMinutes = m) } }
          Hint(stringResource(R.string.anti_vocale_interval_body))
          if (!NotificationCaptureService.isEnabled(context)) Hint(stringResource(R.string.voice_needs_listener))
        }
        SettingSwitch(stringResource(R.string.memo_notification), s.notifyMemoText, stringResource(R.string.memo_notification_body)) { v ->
          Ui.update { it.copy(notifyMemoText = v) }
        }
        OutlinedButton(enabled = !scanning, onClick = {
          scanning = true
          scanProgress = null
          scope.launch {
            val n = VoiceNotes.scan(Ui.app, maxAgeMinutes = 24 * 60, limit = 10) { curr, tot, name -> scanProgress = Triple(curr, tot, name) }
            checkMsg = resources.getQuantityString(R.plurals.memos_found, n, n)
            scanning = false
            scanProgress = null
          }
        }) { Text(stringResource(R.string.voice_scan_now)) }
      }
    }
  }
  if (scanning) {
    val p = scanProgress
    ProgressDialog(
      message = stringResource(R.string.busy_scanning),
      hint = p?.let { (curr, tot, name) -> resources.getString(R.string.scanning_file_progress, curr, tot, name) } ?: stringResource(R.string.busy_hint_wait),
      progress = p?.let { (curr, tot, _) -> if (tot > 0) curr / tot.toFloat() else null },
    )
  }
}

private fun intervalLabel(context: android.content.Context, minutes: Int): String = when {
  minutes <= 0 -> context.getString(R.string.anti_vocale_interval_off)
  minutes < 60 -> context.resources.getQuantityString(R.plurals.anti_vocale_interval_minutes, minutes, minutes)
  else -> context.getString(R.string.anti_vocale_interval_hours, minutes / 60)
}

@Composable
fun MediaSourcesContent(wizard: Boolean, onOpen: (String) -> Unit = {}) {
  val context = LocalContext.current
  val s by Ui.app.settings.state.collectAsState()
  val tick = rememberResumeTick()
  var refresh by remember { mutableIntStateOf(0) }
  val mediaGranted = remember(tick, refresh) { Ui.granted(context, Ui.imagePermission) }
  val mediaLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
    refresh++
    if (ok) Ui.update { it.copy(screenshotsEnabled = true) }
  }
  SettingGroupCard(title = stringResource(R.string.source_screenshots)) {
    SettingSwitch(stringResource(R.string.screenshots_enabled), s.screenshotsEnabled && mediaGranted, stringResource(R.string.screenshots_body)) { v ->
      if (v && !mediaGranted) mediaLauncher.launch(Ui.imagePermission) else Ui.update { it.copy(screenshotsEnabled = v) }
    }
    SettingSwitch(stringResource(R.string.screenshot_vision), s.screenshotVision, stringResource(R.string.screenshot_vision_body), enabled = s.engine == AiEngine.CLOUD || s.engine == AiEngine.SELF_HOSTED) { v ->
      Ui.update { it.copy(screenshotVision = v) }
    }
  }

  SettingGroupCard(title = stringResource(R.string.source_voice_memo)) {
    Hint(stringResource(R.string.anti_vocale_intro))
    SettingSwitch(
      stringResource(R.string.anti_vocale_switch),
      s.antiVocaleEnabled,
      stringResource(R.string.anti_vocale_switch_desc),
    ) { v ->
      Ui.update { it.copy(antiVocaleEnabled = v) }
    }
    if (s.antiVocaleEnabled) {
      AntiVocaleIntegrationCard()
    }
    SettingSwitch(stringResource(R.string.memo_summary), s.memoSummary, stringResource(R.string.memo_summary_body)) { v -> Ui.update { it.copy(memoSummary = v) } }
  }

  if (!wizard) SettingNav(stringResource(R.string.monitored_folders), stringResource(R.string.monitored_folders_body)) { onOpen("settings/folders") }
}
