// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Launch
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Warning
import android.widget.Toast
import de.juliandigitalproducts.notitocal.capture.TelegramBridgeExporter
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.juliandigitalproducts.notitocal.R
import de.juliandigitalproducts.notitocal.capture.NotificationCaptureService
import de.juliandigitalproducts.notitocal.capture.TelegramSource
import de.juliandigitalproducts.notitocal.capture.TelegramUserApiSource
import de.juliandigitalproducts.notitocal.data.AppSettings
import de.juliandigitalproducts.notitocal.data.FilterListMode
import de.juliandigitalproducts.notitocal.data.SecretKeys
import de.juliandigitalproducts.notitocal.data.TelegramDialogItem
import de.juliandigitalproducts.notitocal.data.TelegramDialogKind
import de.juliandigitalproducts.notitocal.diagnostics.SelfTest
import de.juliandigitalproducts.notitocal.model.SourceType
import de.juliandigitalproducts.notitocal.model.runSafely
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// Sources › Telegram: account connection (user API with the bridge script), bot and notifications.

// 2. Telegram User-API (Invisible Client-API + Explicit Group & Person Filter + Flood Protection)
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TelegramUserApiContent(onOpen: (String) -> Unit = {}) {
  val context = LocalContext.current
  val s by Ui.app.settings.state.collectAsState()
  val scope = rememberCoroutineScope()
  var loginCode by rememberSaveable { mutableStateOf("") }
  var authStatus by remember { mutableStateOf<String?>(null) }
  var authOk by remember { mutableStateOf(true) }
  var busy by remember { mutableStateOf(false) }
  var isSyncing by remember { mutableStateOf(false) }
  var syncNotice by remember { mutableStateOf<String?>(null) }
  var showAddDialog by remember { mutableStateOf(false) }
  var bridgeTestResult by remember { mutableStateOf<TelegramUserApiSource.BridgeCheckResult?>(null) }
  var testingBridge by remember { mutableStateOf(false) }
  var showBridgeHelpModal by remember { mutableStateOf(false) }

  fun triggerSync() {
    isSyncing = true
    syncNotice = null
    scope.launch {
      try {
        syncNotice = TelegramUserApiSource.syncDialogs(Ui.app).summary(Ui.app)
      } catch (e: Exception) {
        syncNotice = Ui.app.getString(R.string.error_detail, e.message.orEmpty())
      } finally {
        isSyncing = false
      }
    }
  }

  androidx.compose.runtime.LaunchedEffect(Unit) {
    runSafely { TelegramUserApiSource.syncDialogs(Ui.app) }
  }

  var bridgeLang by rememberSaveable { mutableStateOf(TelegramBridgeExporter.detectDefaultLanguageCode()) }
  var bridgeWeg by rememberSaveable { mutableIntStateOf(0) } // 0 = Termux, 1 = Server
  val clipboard = LocalClipboardManager.current
  var copiedFeedback by remember { mutableStateOf<String?>(null) }

  InteractiveSetupWizardCard(
    wizardTitle = stringResource(R.string.telegram_api_wizard_title),
    steps = listOf(
      InteractiveStep(
        title = stringResource(R.string.tg_step_path),
        description = stringResource(R.string.tg_step_path_desc),
        isCompleted = s.telegramApiBridgeUrl.isNotBlank(),
      ) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
          SegmentedButton(
            selected = bridgeWeg == 0,
            onClick = {
              bridgeWeg = 0
              if (s.telegramApiBridgeUrl.isBlank()) {
                Ui.update { it.copy(telegramApiBridgeUrl = "http://127.0.0.1:8085") }
              }
            },
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
            modifier = Modifier.defaultMinSize(minHeight = 44.dp),
          ) {
            Text(stringResource(R.string.telegram_path_termux), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
          }
          SegmentedButton(
            selected = bridgeWeg == 1,
            onClick = { bridgeWeg = 1 },
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
            modifier = Modifier.defaultMinSize(minHeight = 44.dp),
          ) {
            Text(stringResource(R.string.telegram_path_server), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
          }
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            stringResource(R.string.telegram_bridge_script_language),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
          )
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            TelegramBridgeExporter.SUPPORTED_LANGUAGES.forEach { lang ->
              FilterChip(
                selected = bridgeLang == lang.code,
                onClick = { bridgeLang = lang.code },
                label = { Text(lang.code.uppercase()) },
              )
            }
          }
        }

        if (bridgeWeg == 0) {
          Text(
            stringResource(R.string.telegram_path_termux_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = { Ui.openUrl(context, "https://f-droid.org/packages/com.termux/") },
              modifier = Modifier.weight(1f),
            ) {
              Icon(Icons.AutoMirrored.Filled.Launch, null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text(stringResource(R.string.telegram_termux_download_btn), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Button(
              onClick = {
                val msg = TelegramBridgeExporter.saveScriptToDownloads(context, langCode = bridgeLang).second
                copiedFeedback = msg
                if (s.telegramApiBridgeUrl.isBlank()) {
                  Ui.update { it.copy(telegramApiBridgeUrl = "http://127.0.0.1:8085") }
                }
              },
              modifier = Modifier.weight(1f),
            ) {
              Icon(Icons.Filled.FileDownload, null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text("${stringResource(R.string.telegram_download_script_btn)} (${bridgeLang.uppercase()})", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }

          Text(stringResource(R.string.tg_termux_cmds), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)

          CopyableCommandCard(
            command = "pkg update && pkg install python && pip install telethon",
            label = stringResource(R.string.tg_cmd_install),
            clipboard = clipboard,
            onCopied = { copiedFeedback = Ui.app.getString(R.string.tg_cmd_copied) },
          )
          CopyableCommandCard(
            command = "termux-setup-storage",
            label = stringResource(R.string.tg_cmd_storage),
            clipboard = clipboard,
            onCopied = { copiedFeedback = Ui.app.getString(R.string.tg_cmd_copied) },
          )
          CopyableCommandCard(
            command = "python ~/storage/downloads/notitocal_telegram_bridge.py",
            label = stringResource(R.string.tg_cmd_start),
            clipboard = clipboard,
            onCopied = { copiedFeedback = Ui.app.getString(R.string.tg_cmd_copied) },
          )
        } else {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Filled.Warning, null, tint = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(20.dp))
              Text(
                stringResource(R.string.telegram_server_wifi_vpn_notice),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
              )
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Button(
              onClick = { TelegramBridgeExporter.shareScript(context, langCode = bridgeLang) },
              modifier = Modifier.weight(1f),
            ) {
              Icon(Icons.Filled.Share, null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text(stringResource(R.string.telegram_share_script_btn), maxLines = 1)
            }
            OutlinedButton(
              onClick = {
                val msg = TelegramBridgeExporter.saveAllLanguagesToDownloads(context).second
                copiedFeedback = msg
              },
              modifier = Modifier.weight(1f),
            ) {
              Icon(Icons.Filled.FileDownload, null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text(stringResource(R.string.telegram_download_all_languages_btn), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }

          Text(stringResource(R.string.tg_pc_cmds), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)

          CopyableCommandCard(
            command = "pip install telethon",
            label = stringResource(R.string.tg_cmd_pc_install),
            clipboard = clipboard,
            onCopied = { copiedFeedback = Ui.app.getString(R.string.tg_cmd_copied) },
          )
          CopyableCommandCard(
            command = "python3 notitocal_telegram_bridge.py --lan",
            label = stringResource(R.string.tg_cmd_pc_lan),
            clipboard = clipboard,
            onCopied = { copiedFeedback = Ui.app.getString(R.string.tg_cmd_copied) },
          )
          CopyableCommandCard(
            command = "adb reverse tcp:8085 tcp:8085 && python3 notitocal_telegram_bridge.py",
            label = stringResource(R.string.tg_cmd_pc_usb),
            clipboard = clipboard,
            onCopied = { copiedFeedback = Ui.app.getString(R.string.tg_cmd_copied) },
          )
        }

        copiedFeedback?.let { msg ->
          Text("✓ $msg", color = Color(0xFF2E7D32), style = MaterialTheme.typography.bodySmall)
        }
      },
      InteractiveStep(
        title = stringResource(R.string.tg_step_creds),
        description = stringResource(R.string.tg_step_creds_desc),
        isCompleted = s.telegramApiId.isNotBlank() && s.telegramPhone.isNotBlank() && Ui.app.secrets.get(SecretKeys.TELEGRAM_API_HASH).isNotBlank(),
      ) {
        OutlinedButton(onClick = { Ui.openUrl(context, "https://my.telegram.org/apps") }) {
          Icon(Icons.AutoMirrored.Filled.Launch, null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.telegram_bridge_open_apps_btn))
        }
        SettingText(
          label = stringResource(R.string.telegram_api_id),
          value = s.telegramApiId,
          number = true,
          placeholder = "12345678",
        ) { v -> Ui.update { it.copy(telegramApiId = v.trim()) } }
        SecretField(
          label = stringResource(R.string.telegram_api_hash),
          key = SecretKeys.TELEGRAM_API_HASH,
          supporting = stringResource(R.string.telegram_api_hash_hint),
        )
        SettingText(
          label = stringResource(R.string.telegram_api_phone),
          value = s.telegramPhone,
          placeholder = "+491701234567",
        ) { v -> Ui.update { it.copy(telegramPhone = v.trim()) } }
        SecretField(
          label = stringResource(R.string.telegram_2fa_password),
          key = SecretKeys.TELEGRAM_2FA_PASSWORD,
          supporting = stringResource(R.string.telegram_2fa_password_hint),
        )
      },
      InteractiveStep(
        title = stringResource(R.string.tg_step_connect),
        description = stringResource(R.string.tg_step_connect_desc),
        isCompleted = bridgeTestResult?.ok == true || s.telegramApiConnectedUser.isNotBlank(),
      ) {
        SettingText(
          label = stringResource(R.string.telegram_api_bridge_url),
          value = s.telegramApiBridgeUrl,
          placeholder = if (bridgeWeg == 0) "http://127.0.0.1:8085" else "http://192.168.178.50:8085",
          supporting = stringResource(R.string.telegram_api_bridge_hint),
        ) { v -> Ui.update { it.copy(telegramApiBridgeUrl = v.trim()) } }
        SecretField(
          label = stringResource(R.string.telegram_bridge_token),
          key = SecretKeys.TELEGRAM_BRIDGE_TOKEN,
          supporting = stringResource(R.string.telegram_bridge_token_hint),
        )
        Text(
          stringResource(R.string.tg_token_wrap_hint),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
          onClick = {
            testingBridge = true
            scope.launch {
              bridgeTestResult = TelegramUserApiSource.testBridgeConnection(
                Ui.app,
                s.telegramApiBridgeUrl,
                Ui.app.secrets.get(SecretKeys.TELEGRAM_BRIDGE_TOKEN),
              )
              testingBridge = false
            }
          },
          enabled = !testingBridge,
          modifier = Modifier.fillMaxWidth(),
        ) {
          if (testingBridge) {
            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.checking_progress))
          } else {
            Icon(Icons.Filled.NetworkCheck, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.telegram_test_bridge_btn))
          }
        }
        bridgeTestResult?.let { bRes ->
          Card(
            colors = CardDefaults.cardColors(
              containerColor = if (bRes.ok) Color(0xFFE8F5E9) else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f),
            ),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(10.dp),
              verticalAlignment = Alignment.Top,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = if (bRes.ok) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                contentDescription = null,
                tint = if (bRes.ok) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp),
              )
              Column {
                Text(
                  text = if (bRes.ok) stringResource(R.string.telegram_bridge_reachable, bRes.latencyMs) else stringResource(R.string.telegram_bridge_unreachable),
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.Bold,
                  color = if (bRes.ok) Color(0xFF1B5E20) else MaterialTheme.colorScheme.error,
                )
                Text(
                  text = bRes.detail,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
            }
          }
        }
      },
      InteractiveStep(
        title = stringResource(R.string.tg_step_login),
        description = stringResource(R.string.tg_step_login_desc),
        isCompleted = s.telegramApiConnectedUser.isNotBlank(),
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            enabled = !busy,
            onClick = {
              busy = true
              scope.launch {
                val res = TelegramUserApiSource.requestLoginCode(
                  context = Ui.app,
                  apiId = s.telegramApiId,
                  apiHash = Ui.app.secrets.get(SecretKeys.TELEGRAM_API_HASH),
                  phone = s.telegramPhone,
                  bridgeUrl = s.telegramApiBridgeUrl,
                  bridgeToken = Ui.app.secrets.get(SecretKeys.TELEGRAM_BRIDGE_TOKEN),
                )
                authOk = res.ok
                authStatus = res.detail
                busy = false
              }
            },
          ) {
            Text(stringResource(R.string.telegram_api_request_code))
          }
        }
        SettingText(
          label = stringResource(R.string.telegram_api_code),
          value = loginCode,
          number = true,
          placeholder = "12345",
        ) { loginCode = it }
        Button(
          enabled = !busy,
          onClick = {
            busy = true
            scope.launch {
              val res = TelegramUserApiSource.completeLogin(
                app = Ui.app,
                apiId = s.telegramApiId,
                apiHash = Ui.app.secrets.get(SecretKeys.TELEGRAM_API_HASH),
                phone = s.telegramPhone,
                code = loginCode,
                bridgeUrl = s.telegramApiBridgeUrl,
                bridgeToken = Ui.app.secrets.get(SecretKeys.TELEGRAM_BRIDGE_TOKEN),
                password2fa = Ui.app.secrets.get(SecretKeys.TELEGRAM_2FA_PASSWORD),
              )
              authOk = res.ok
              authStatus = res.detail
              if (res.ok) {
                runSafely { TelegramUserApiSource.syncDialogs(Ui.app) }
              }
              busy = false
            }
          },
        ) {
          Text(stringResource(R.string.telegram_api_connect_btn))
        }
        authStatus?.let { msg ->
          Text(
            text = (if (authOk) "✓ " else "✗ ") + msg,
            style = MaterialTheme.typography.bodySmall,
            color = if (authOk) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error,
          )
        }
      },
      InteractiveStep(
        title = stringResource(R.string.tg_step_filter),
        description = stringResource(R.string.tg_step_filter_desc),
        isCompleted = s.telegramDialogs.isNotEmpty(),
      ) {
        FilterModeSelector(
          mode = s.telegramFilterMode,
          onModeChange = { m -> Ui.update { it.copy(telegramFilterMode = m) } },
        )
        SettingSwitch(
          stringResource(R.string.telegram_rate_limit_switch),
          s.telegramRateLimitEnabled,
          stringResource(R.string.telegram_rate_limit_desc),
        ) { v -> Ui.update { it.copy(telegramRateLimitEnabled = v) } }
        if (s.telegramRateLimitEnabled) {
          SettingSlider(
            title = stringResource(R.string.rate_limit_per_min),
            value = s.telegramMaxMsgsPerMinute.toFloat(),
            range = 1f..30f,
            format = { "${it.roundToInt()} / Min." },
            subtitle = stringResource(R.string.rate_limit_per_min_desc),
          ) { v -> Ui.update { it.copy(telegramMaxMsgsPerMinute = v.roundToInt()) } }
        }
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Button(
            onClick = { triggerSync() },
            enabled = !isSyncing,
            modifier = Modifier.fillMaxWidth(),
          ) {
            if (isSyncing) {
              CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
              )
              Spacer(Modifier.width(8.dp))
              Text(stringResource(R.string.loading_dialogs_progress))
            } else {
              Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text(stringResource(R.string.telegram_sync_dialogs))
            }
          }
          OutlinedButton(
            onClick = { showAddDialog = true },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Icon(Icons.Filled.Add, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.telegram_add_dialog))
          }
          syncNotice?.let { notice ->
            Text(
              text = notice,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }
        }
        TelegramDialogChecklist(s)
      },
      InteractiveStep(
        title = stringResource(R.string.tg_step_enable),
        description = stringResource(R.string.tg_step_enable_desc),
        isCompleted = s.telegramApiEnabled && s.telegramApiConnectedUser.isNotBlank(),
      ) {
        SettingSwitch(
          stringResource(R.string.telegram_api_enabled),
          s.telegramApiEnabled,
          stringResource(R.string.telegram_api_enabled_body),
        ) { v -> Ui.update { it.copy(telegramApiEnabled = v) } }
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        SourceTestAction { SelfTest.checkTelegramUserApi(Ui.app) }
      },
    ),
  )

    // Connection & Credentials Card
    SettingGroupCard(title = stringResource(R.string.source_telegram_api_title), emphasized = true) {
      SettingSwitch(
        stringResource(R.string.telegram_api_enabled),
        s.telegramApiEnabled,
        stringResource(R.string.telegram_api_enabled_body),
      ) { v -> Ui.update { it.copy(telegramApiEnabled = v) } }
      HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
      SettingText(
        label = stringResource(R.string.telegram_api_id),
        value = s.telegramApiId,
        number = true,
        placeholder = "12345678",
      ) { v -> Ui.update { it.copy(telegramApiId = v.trim()) } }
      SecretField(
        label = stringResource(R.string.telegram_api_hash),
        key = SecretKeys.TELEGRAM_API_HASH,
        supporting = stringResource(R.string.telegram_api_hash_hint),
      )
      SettingText(
        label = stringResource(R.string.telegram_api_phone),
        value = s.telegramPhone,
        placeholder = "+491701234567",
      ) { v -> Ui.update { it.copy(telegramPhone = v.trim()) } }
      SecretField(
        label = stringResource(R.string.telegram_2fa_password),
        key = SecretKeys.TELEGRAM_2FA_PASSWORD,
        supporting = stringResource(R.string.telegram_2fa_password_hint),
      )
      SettingText(
        label = stringResource(R.string.telegram_api_bridge_url),
        value = s.telegramApiBridgeUrl,
        placeholder = "http://127.0.0.1:8085",
        supporting = stringResource(R.string.telegram_api_bridge_hint),
      ) { v -> Ui.update { it.copy(telegramApiBridgeUrl = v.trim()) } }
      SecretField(
        label = stringResource(R.string.telegram_bridge_token),
        key = SecretKeys.TELEGRAM_BRIDGE_TOKEN,
        supporting = stringResource(R.string.telegram_bridge_token_hint),
      )
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Gaps.Inner, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Button(
          onClick = {
            testingBridge = true
            scope.launch {
              bridgeTestResult = TelegramUserApiSource.testBridgeConnection(
                Ui.app,
                s.telegramApiBridgeUrl,
                Ui.app.secrets.get(SecretKeys.TELEGRAM_BRIDGE_TOKEN),
              )
              testingBridge = false
            }
          },
          enabled = !testingBridge,
          modifier = Modifier.weight(1f),
        ) {
          if (testingBridge) {
            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.checking_progress))
          } else {
            Icon(Icons.Filled.NetworkCheck, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.telegram_test_bridge_btn))
          }
        }
        OutlinedButton(
          onClick = { showBridgeHelpModal = true },
          modifier = Modifier.weight(1f),
        ) {
          Icon(Icons.Filled.Terminal, null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.telegram_bridge_script_btn))
        }
      }
      bridgeTestResult?.let { bRes ->
        Box(modifier = Modifier.padding(horizontal = Gaps.Inner, vertical = 4.dp)) {
          Card(
            colors = CardDefaults.cardColors(
              containerColor = if (bRes.ok) Color(0xFFE8F5E9) else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f),
            ),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(10.dp),
              verticalAlignment = Alignment.Top,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = if (bRes.ok) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                contentDescription = null,
                tint = if (bRes.ok) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp),
              )
              Column {
                Text(
                  text = if (bRes.ok) stringResource(R.string.telegram_bridge_reachable, bRes.latencyMs) else stringResource(R.string.telegram_bridge_unreachable),
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.Bold,
                  color = if (bRes.ok) Color(0xFF1B5E20) else MaterialTheme.colorScheme.error,
                )
                Text(
                  text = bRes.detail,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
            }
          }
        }
      }
      if (s.telegramApiConnectedUser.isNotBlank()) {
        Text(
          text = "✓ ${stringResource(R.string.telegram_api_connected_as, s.telegramApiConnectedUser)}",
          style = MaterialTheme.typography.bodySmall,
          color = Color(0xFF2E7D32),
          modifier = Modifier.padding(horizontal = Gaps.Inner, vertical = 4.dp),
        )
      }
    }

    // Flood Protection & Group/Person Selection Card
    SettingGroupCard(title = stringResource(R.string.filter_groups_persons_title)) {
      SettingSwitch(
        stringResource(R.string.telegram_rate_limit_switch),
        s.telegramRateLimitEnabled,
        stringResource(R.string.telegram_rate_limit_desc),
      ) { v -> Ui.update { it.copy(telegramRateLimitEnabled = v) } }
      if (s.telegramRateLimitEnabled) {
        SettingSlider(
          title = stringResource(R.string.rate_limit_per_min),
          value = s.telegramMaxMsgsPerMinute.toFloat(),
          range = 1f..30f,
          format = { "${it.roundToInt()} / Min." },
          subtitle = stringResource(R.string.rate_limit_per_min_desc),
        ) { v -> Ui.update { it.copy(telegramMaxMsgsPerMinute = v.roundToInt()) } }
      }

      HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner, vertical = 6.dp))

      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Gaps.Inner, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          stringResource(R.string.filter_mode_label),
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
        )
        FilterModeSelector(
          mode = s.telegramFilterMode,
          onModeChange = { m -> Ui.update { it.copy(telegramFilterMode = m) } },
        )
        Text(
          text = stringResource(
            if (s.telegramFilterMode == FilterListMode.ALL_EXCEPT) {
              R.string.telegram_filter_all_except_help
            } else {
              R.string.telegram_filter_only_selected_help
            },
          ),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Button(
            onClick = { triggerSync() },
            enabled = !isSyncing,
            modifier = Modifier.fillMaxWidth(),
          ) {
            if (isSyncing) {
              CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
              )
              Spacer(Modifier.width(8.dp))
              Text(stringResource(R.string.loading_dialogs_progress))
            } else {
              Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text(stringResource(R.string.telegram_sync_dialogs))
            }
          }
          OutlinedButton(
            onClick = { showAddDialog = true },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Icon(Icons.Filled.Add, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.telegram_add_dialog))
          }
          syncNotice?.let { notice ->
            Text(
              text = notice,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }
        }

        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        TimeWindowSelector(
          selectedHours = s.telegramTimeWindowHours,
          title = stringResource(R.string.tg_time_window),
          subtitle = stringResource(R.string.tg_time_window_desc),
          onSelect = { h -> Ui.update { it.copy(telegramTimeWindowHours = h) } },
        )

        TelegramDialogChecklist(s)
      }

      HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
      SourceTestAction { SelfTest.checkTelegramUserApi(Ui.app) }
    }

  if (showAddDialog) {
    AddTelegramDialogModal(
      onDismiss = { showAddDialog = false },
      onAdd = { item ->
        Ui.update { st -> st.copy(telegramDialogs = st.telegramDialogs + item) }
        showAddDialog = false
      },
    )
  }

  if (showBridgeHelpModal) {
    TelegramBridgeHelpModal(onDismiss = { showBridgeHelpModal = false })
  }
}

/**
 * Group / person list for the Telegram filter. The whole row is tappable; the label next to the
 * checkbox tells what a check means in the current mode ("ausgeschlossen" vs. "ausgewertet").
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TelegramDialogChecklist(s: AppSettings) {
  var searchQuery by rememberSaveable { mutableStateOf("") }
  var kindFilter by rememberSaveable { mutableStateOf<TelegramDialogKind?>(null) }
  var quickAddTitle by rememberSaveable { mutableStateOf("") }
  var quickAddKind by rememberSaveable { mutableStateOf(TelegramDialogKind.GROUP) }
  var showImportModal by remember { mutableStateOf(false) }
  var quickNotice by remember { mutableStateOf<String?>(null) }
  val allExcept = s.telegramFilterMode == FilterListMode.ALL_EXCEPT
  val checkedLabel = if (allExcept) stringResource(R.string.tg_excluded) else stringResource(R.string.tg_analysed)
  val uncheckedLabel = if (allExcept) stringResource(R.string.tg_analysed) else stringResource(R.string.tg_ignored)

  fun setSelected(id: String, checked: Boolean) {
    Ui.update { st ->
      st.copy(telegramDialogs = st.telegramDialogs.map { if (it.id == id) it.copy(selected = checked) else it })
    }
  }

  fun addQuickDialog() {
    val clean = quickAddTitle.trim()
    if (clean.isBlank()) return
    val newItem = TelegramDialogItem(
      id = "tg_${clean.lowercase().hashCode()}",
      title = clean,
      username = if (clean.startsWith("@")) clean else "",
      kind = quickAddKind,
      selected = true,
    )
    Ui.update { st ->
      if (st.telegramDialogs.any { it.title.equals(clean, ignoreCase = true) }) {
        st.copy(telegramDialogs = st.telegramDialogs.map {
          if (it.title.equals(clean, ignoreCase = true)) it.copy(selected = true) else it
        })
      } else {
        st.copy(telegramDialogs = st.telegramDialogs + newItem)
      }
    }
    quickAddTitle = ""
  }

  Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    val selectedCount = s.telegramDialogs.count { it.selected }
    Text(
      text = if (s.telegramDialogs.isEmpty()) stringResource(R.string.tg_groups_people) else
        stringResource(R.string.tg_groups_people_count, s.telegramDialogs.size, selectedCount, checkedLabel),
      style = MaterialTheme.typography.titleSmall,
      fontWeight = FontWeight.SemiBold,
    )

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      OutlinedButton(
        onClick = { showImportModal = true },
        modifier = Modifier.fillMaxWidth(),
      ) {
        Icon(Icons.Filled.FileDownload, null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.telegram_import_allowlist))
      }
    }

    // Inline quick-add row so groups/persons can always be added with 1 tap
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      OutlinedTextField(
        value = quickAddTitle,
        onValueChange = { quickAddTitle = it },
        singleLine = true,
        label = { Text(if (quickAddKind == TelegramDialogKind.GROUP) stringResource(R.string.tg_add_group) else stringResource(R.string.tg_add_person)) },
        placeholder = { Text(if (quickAddKind == TelegramDialogKind.GROUP) stringResource(R.string.tg_group_ph) else stringResource(R.string.tg_person_ph)) },
        modifier = Modifier.weight(1f),
      )
      FilterChip(
        selected = quickAddKind == TelegramDialogKind.GROUP,
        onClick = {
          quickAddKind = if (quickAddKind == TelegramDialogKind.GROUP) TelegramDialogKind.PERSON else TelegramDialogKind.GROUP
        },
        label = { Text(if (quickAddKind == TelegramDialogKind.GROUP) "Gruppe" else "Person") },
      )
      IconButton(
        enabled = quickAddTitle.isNotBlank(),
        onClick = { addQuickDialog() },
      ) {
        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.telegram_add_dialog))
      }
    }
    if (s.telegramDialogs.isNotEmpty()) {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(
          onClick = { Ui.update { st -> st.copy(telegramDialogs = st.telegramDialogs.map { it.copy(selected = true) }) } },
          modifier = Modifier.weight(1f),
        ) { Text(stringResource(R.string.select_all)) }
        TextButton(
          onClick = { Ui.update { st -> st.copy(telegramDialogs = st.telegramDialogs.map { it.copy(selected = false) }) } },
          modifier = Modifier.weight(1f),
        ) { Text(stringResource(R.string.deselect_all)) }
        TextButton(
          onClick = { Ui.update { st -> st.copy(telegramDialogs = emptyList()) } },
          modifier = Modifier.weight(1f),
        ) { Text(stringResource(R.string.clear_list)) }
      }
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = kindFilter == null, onClick = { kindFilter = null }, label = { Text(stringResource(R.string.filter_all)) })
        FilterChip(
          selected = kindFilter == TelegramDialogKind.GROUP,
          onClick = { kindFilter = TelegramDialogKind.GROUP },
          label = { Text(stringResource(R.string.telegram_kind_group)) },
        )
        FilterChip(
          selected = kindFilter == TelegramDialogKind.PERSON,
          onClick = { kindFilter = TelegramDialogKind.PERSON },
          label = { Text(stringResource(R.string.telegram_kind_person)) },
        )
      }
      OutlinedTextField(
        value = searchQuery,
        onValueChange = { searchQuery = it },
        singleLine = true,
        label = { Text(stringResource(R.string.search_groups_persons)) },
        placeholder = { Text(stringResource(R.string.tg_search)) },
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        modifier = Modifier.fillMaxWidth(),
      )
    }

    TelegramDialogSuggestionsChips(
      existingDialogs = s.telegramDialogs,
      onAddDialog = { newDialog ->
        Ui.update { it.copy(telegramDialogs = it.telegramDialogs + newDialog) }
      },
    )

    val filtered = s.telegramDialogs.filter { d ->
      (kindFilter == null || d.kind == kindFilter || (kindFilter == TelegramDialogKind.GROUP && d.kind == TelegramDialogKind.CHANNEL)) &&
        (searchQuery.isBlank() || d.title.contains(searchQuery, ignoreCase = true) || d.username.contains(searchQuery, ignoreCase = true))
    }.sortedWith(compareBy<TelegramDialogItem> { it.kind == TelegramDialogKind.PERSON }.thenBy { it.title.lowercase() })

    if (filtered.isEmpty()) {
      Text(
        stringResource(R.string.telegram_no_dialogs_yet),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    } else {
      filtered.forEach { dialog ->
        HorizontalDivider()
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clickable { setSelected(dialog.id, !dialog.selected) }
            .padding(vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = if (dialog.kind == TelegramDialogKind.PERSON) Icons.Filled.Person else Icons.Filled.Group,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
          )
          Column(modifier = Modifier.weight(1f)) {
            Text(dialog.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val kindLabel = when (dialog.kind) {
              TelegramDialogKind.PERSON -> stringResource(R.string.telegram_kind_person)
              TelegramDialogKind.CHANNEL -> "Kanal"
              TelegramDialogKind.GROUP -> stringResource(R.string.telegram_kind_group)
            }
            val sub = listOfNotNull(
              kindLabel,
              dialog.username.takeIf { it.isNotBlank() }?.let { if (it.startsWith("@")) it else "@$it" },
              if (dialog.selected) checkedLabel else uncheckedLabel,
            ).joinToString(" · ")
            Text(
              sub,
              style = MaterialTheme.typography.bodySmall,
              color = if (dialog.selected && allExcept) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Checkbox(checked = dialog.selected, onCheckedChange = { setSelected(dialog.id, it) })
          IconButton(onClick = { Ui.update { st -> st.copy(telegramDialogs = st.telegramDialogs.filterNot { it.id == dialog.id }) } }) {
            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete))
          }
        }
      }
    }
  }

  if (showImportModal) {
    ImportAllowlistModal(onDismiss = { showImportModal = false })
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TelegramDialogSuggestionsChips(
  existingDialogs: List<TelegramDialogItem>,
  onAddDialog: (TelegramDialogItem) -> Unit,
) {
  val entries by Ui.app.log.entries.collectAsState()
  val now = remember { System.currentTimeMillis() }
  val cutoff = remember(now) { now - (90L * 24 * 60 * 60 * 1000L) }
  val suggestions = remember(entries, cutoff) {
    entries.asSequence()
      .filter { it.created >= cutoff }
      .filter { it.source == SourceType.TELEGRAM || it.source == SourceType.TELEGRAM_API || it.packageName in TelegramUserApiSource.TELEGRAM_PACKAGES }
      .map { it.sender.trim() }
      .filter { it.length >= 2 && !it.startsWith("+") }
      .groupingBy { it }
      .eachCount()
      .entries
      .sortedByDescending { it.value }
      .take(10)
      .map { it.key }
  }

  val existingTitles = remember(existingDialogs) {
    existingDialogs.map { it.title.trim().lowercase() }.toSet()
  }

  val available = suggestions.filter { it.lowercase() !in existingTitles }

  if (available.isNotEmpty()) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = Gaps.Inner, vertical = 6.dp)) {
      Text(
        text = stringResource(R.string.filter_suggestions_title),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(Modifier.height(4.dp))
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        available.forEach { name ->
          FilterChip(
            selected = false,
            onClick = {
              onAddDialog(TelegramDialogItem(title = name, kind = TelegramDialogKind.GROUP, selected = true))
            },
            label = { Text(name, style = MaterialTheme.typography.labelSmall) },
            leadingIcon = { Icon(Icons.Filled.Add, null, modifier = Modifier.size(14.dp)) },
          )
        }
      }
    }
  }
}

@Composable
private fun AddTelegramDialogModal(
  onDismiss: () -> Unit,
  onAdd: (TelegramDialogItem) -> Unit,
) {
  var title by remember { mutableStateOf("") }
  var username by remember { mutableStateOf("") }
  var kind by remember { mutableStateOf(TelegramDialogKind.GROUP) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.telegram_add_dialog)) },
    confirmButton = {
      Button(
        enabled = title.isNotBlank() || username.isNotBlank(),
        onClick = {
          onAdd(
            TelegramDialogItem(
              title = title.trim().ifBlank { username.trim() },
              username = username.trim(),
              kind = kind,
              selected = true,
            ),
          )
        },
      ) { Text(stringResource(R.string.alias_save)) }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
    },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
          SegmentedButton(
            selected = kind == TelegramDialogKind.GROUP,
            onClick = { kind = TelegramDialogKind.GROUP },
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
          ) { Text(stringResource(R.string.telegram_kind_group)) }
          SegmentedButton(
            selected = kind == TelegramDialogKind.PERSON,
            onClick = { kind = TelegramDialogKind.PERSON },
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
          ) { Text(stringResource(R.string.telegram_kind_person)) }
        }
        SettingText(
          label = stringResource(R.string.field_title),
          value = title,
          placeholder = if (kind == TelegramDialogKind.GROUP) stringResource(R.string.tg_group_ph2) else stringResource(R.string.tg_person_ph),
        ) { title = it }
        SettingText(
          label = "@Username / Chat-ID (optional)",
          value = username,
          placeholder = "@username",
        ) { username = it }
      }
    },
  )
}

@Composable
private fun ImportAllowlistModal(onDismiss: () -> Unit) {
  var jsonText by remember { mutableStateOf("") }
  var errorMsg by remember { mutableStateOf<String?>(null) }
  val sampleJson = """{
  "-1001234567890": "Projekt-Team",
  "-1009876543210": "Familienchat",
  "123456789": "Max Mustermann"
}"""

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.telegram_import_allowlist)) },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          stringResource(R.string.tg_import_hint),
          style = MaterialTheme.typography.bodySmall,
        )
        OutlinedButton(
          onClick = { jsonText = sampleJson },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Icon(Icons.Filled.ContentPaste, null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.tg_import_example))
        }
        OutlinedTextField(
          value = jsonText,
          onValueChange = {
            jsonText = it
            errorMsg = null
          },
          label = { Text("allowlist.json / Text") },
          placeholder = { Text(sampleJson) },
          modifier = Modifier.fillMaxWidth().height(180.dp),
          textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
        )
        errorMsg?.let { err ->
          Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val imported = TelegramUserApiSource.importFromAllowlist(jsonText)
          if (imported.isEmpty()) {
            errorMsg = Ui.app.getString(R.string.tg_import_none)
          } else {
            Ui.update { st ->
              val existingIds = st.telegramDialogs.map { it.id }.toSet()
              val existingTitles = st.telegramDialogs.map { it.title.lowercase().trim() }.toSet()
              val toAdd = imported.filterNot { it.id in existingIds || it.title.lowercase().trim() in existingTitles }
              st.copy(telegramDialogs = st.telegramDialogs + toAdd)
            }
            onDismiss()
          }
        },
      ) {
        Text(stringResource(R.string.import_btn))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.cancel))
      }
    },
  )
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun TelegramBridgeHelpModal(onDismiss: () -> Unit) {
  val context = LocalContext.current
  val resources = LocalResources.current
  val clipboard = LocalClipboardManager.current
  var copied by remember { mutableStateOf<String?>(null) }
  var selectedLang by rememberSaveable { mutableStateOf(TelegramBridgeExporter.detectDefaultLanguageCode()) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Filled.Terminal, null, tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.telegram_bridge_help_title))
      }
    },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          stringResource(R.string.telegram_bridge_help_intro),
          style = MaterialTheme.typography.bodyMedium,
        )

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            stringResource(R.string.telegram_bridge_script_language),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
          )
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            TelegramBridgeExporter.SUPPORTED_LANGUAGES.forEach { lang ->
              FilterChip(
                selected = selectedLang == lang.code,
                onClick = { selectedLang = lang.code },
                label = { Text(lang.code.uppercase()) },
              )
            }
          }
        }

        Text(stringResource(R.string.telegram_download_script_btn), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Button(
            onClick = {
              val msg = TelegramBridgeExporter.saveScriptToDownloads(context, langCode = selectedLang).second
              copied = msg
            },
            modifier = Modifier.weight(1f),
          ) {
            Icon(Icons.Filled.FileDownload, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("${stringResource(R.string.telegram_bridge_save_to_downloads)} (${selectedLang.uppercase()})", maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
          OutlinedButton(
            onClick = { TelegramBridgeExporter.shareScript(context, langCode = selectedLang) },
            modifier = Modifier.weight(1f),
          ) {
            Icon(Icons.Filled.Share, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.telegram_share_script_btn), maxLines = 1)
          }
        }

        OutlinedButton(
          onClick = {
            val msg = TelegramBridgeExporter.saveAllLanguagesToDownloads(context).second
            copied = msg
          },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Icon(Icons.Filled.FileDownload, null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.telegram_download_all_languages_btn))
        }

        OutlinedButton(
          onClick = {
            TelegramBridgeExporter.copyScriptToClipboard(context, langCode = selectedLang)
            copied = resources.getString(R.string.telegram_bridge_code_copied_feedback)
          },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Icon(Icons.Filled.ContentCopy, null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.telegram_bridge_copy_all_code))
        }

        Text(stringResource(R.string.telegram_bridge_step1_title), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
          modifier = Modifier.fillMaxWidth().clickable {
            clipboard.setText(AnnotatedString("pkg update && pkg install python && pip install telethon"))
            copied = resources.getString(R.string.telegram_bridge_pip_copied_feedback)
          },
        ) {
          Text("pkg update && pkg install python && pip install telethon", modifier = Modifier.padding(10.dp), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
        }
        Text(stringResource(R.string.telegram_bridge_step2_title), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
          modifier = Modifier.fillMaxWidth().clickable {
            clipboard.setText(AnnotatedString("python ~/storage/downloads/notitocal_telegram_bridge.py"))
            copied = resources.getString(R.string.telegram_bridge_start_copied_feedback)
          },
        ) {
          Text("python ~/storage/downloads/notitocal_telegram_bridge.py", modifier = Modifier.padding(10.dp), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
        }
        Text(stringResource(R.string.telegram_bridge_step3_title), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
        Text(
          stringResource(R.string.telegram_bridge_step3_desc),
          style = MaterialTheme.typography.bodySmall,
        )
        copied?.let { msg ->
          Text("✓ $msg", color = Color(0xFF2E7D32), style = MaterialTheme.typography.bodySmall)
        }
      }
    },
    confirmButton = {
      Button(onClick = {
        val msg = TelegramBridgeExporter.saveScriptToDownloads(context, langCode = selectedLang).second
        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        onDismiss()
      }) {
        Icon(Icons.Filled.FileDownload, null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.telegram_bridge_save_and_done))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.close))
      }
    },
  )
}

// 3. Telegram-Bot & Combined Submenu
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun TelegramCombinedSubScreen(
  onBack: () -> Unit,
  onOpen: (String) -> Unit = {},
  initialTab: Int = 0,
) {
  var selectedTab by rememberSaveable { mutableIntStateOf(initialTab) }
  val s by Ui.app.settings.state.collectAsState()

  val notifActive = s.notificationsEnabled && TelegramUserApiSource.TELEGRAM_PACKAGES.any { it in s.monitoredApps }
  val botActive = s.telegramEnabled
  val apiActive = s.telegramApiEnabled && s.telegramApiConnectedUser.isNotBlank()
  val activeCount = listOf(notifActive, botActive, apiActive).count { it }

  SubScreen(stringResource(R.string.source_telegram), onBack) {
    if (activeCount > 1) {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 8.dp, vertical = 6.dp),
      ) {
        Row(
          modifier = Modifier.padding(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
          Spacer(Modifier.width(10.dp))
          Text(
            text = stringResource(R.string.telegram_multi_hint, activeCount),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
          )
        }
      }
    }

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
          text = stringResource(R.string.telegram_config_notice),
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
        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3),
        icon = {
          if (notifActive) {
            Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.status_active_short), modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
          } else {
            Icon(Icons.Filled.Notifications, contentDescription = null, modifier = Modifier.size(16.dp))
          }
        },
        modifier = Modifier.defaultMinSize(minHeight = 44.dp),
      ) {
        Text(stringResource(R.string.source_mode_notification), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
      }
      SegmentedButton(
        selected = selectedTab == 1,
        onClick = { selectedTab = 1 },
        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 3),
        icon = {
          if (botActive) {
            Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.status_active_short), modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
          } else {
            Icon(Icons.Filled.SmartToy, contentDescription = null, modifier = Modifier.size(16.dp))
          }
        },
        modifier = Modifier.defaultMinSize(minHeight = 44.dp),
      ) {
        Text("Bot", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
      }
      SegmentedButton(
        selected = selectedTab == 2,
        onClick = { selectedTab = 2 },
        shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3),
        icon = {
          if (apiActive) {
            Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.status_active_short), modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
          } else {
            Icon(Icons.Filled.Security, contentDescription = null, modifier = Modifier.size(16.dp))
          }
        },
        modifier = Modifier.defaultMinSize(minHeight = 44.dp),
      ) {
        Text("API", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
      }
    }

    when (selectedTab) {
      0 -> TelegramNotificationsContent(onOpen = onOpen)
      1 -> TelegramBotContent(onOpen = onOpen)
      2 -> TelegramUserApiContent(onOpen = onOpen)
    }
  }
}

@Composable
private fun TelegramNotificationsContent(onOpen: (String) -> Unit = {}) {
  val context = LocalContext.current
  val s by Ui.app.settings.state.collectAsState()
  val tick = rememberResumeTick()
  val access = remember(tick) { NotificationCaptureService.isEnabled(context) }
  val isTgMonitored = TelegramUserApiSource.TELEGRAM_PACKAGES.any { it in s.monitoredApps }

  InteractiveSetupWizardCard(
    wizardTitle = stringResource(R.string.tg_notif_options_title),
    steps = listOf(
      InteractiveStep(
        title = stringResource(R.string.tg_notif_step_capture),
        description = stringResource(R.string.tg_notif_step_capture_body),
        isCompleted = s.notificationsEnabled && isTgMonitored,
      ) {
        SettingSwitch(stringResource(R.string.tg_notif_options_title), s.notificationsEnabled && isTgMonitored) { v ->
          Ui.update {
            val apps = if (v) it.monitoredApps + TelegramUserApiSource.TELEGRAM_PACKAGES else it.monitoredApps - TelegramUserApiSource.TELEGRAM_PACKAGES
            it.copy(
              notificationsEnabled = if (v) true else it.notificationsEnabled,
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
        description = stringResource(R.string.tg_notif_step_filter_body),
        isCompleted = true,
      ) {
        FilterModeSelector(
          mode = s.telegramFilterMode,
          onModeChange = { m -> Ui.update { it.copy(telegramFilterMode = m) } },
        )
      },
    ),
  )

  SettingGroupCard(title = stringResource(R.string.tg_notif_options_title), emphasized = true) {
    SettingSwitch(
      title = stringResource(R.string.tg_notif_active),
      checked = isTgMonitored,
      subtitle = stringResource(R.string.tg_notif_active_body),
    ) { v ->
      Ui.update {
        val apps = if (v) it.monitoredApps + TelegramUserApiSource.TELEGRAM_PACKAGES else it.monitoredApps - TelegramUserApiSource.TELEGRAM_PACKAGES
        it.copy(monitoredApps = apps)
      }
    }

    SettingSwitch(
      title = stringResource(R.string.telegram_rate_limit_switch),
      checked = s.telegramRateLimitEnabled,
      subtitle = stringResource(R.string.telegram_rate_limit_desc),
    ) { v -> Ui.update { it.copy(telegramRateLimitEnabled = v) } }

    if (s.telegramRateLimitEnabled) {
      SettingSlider(
        title = stringResource(R.string.tg_max_per_minute),
        value = s.telegramMaxMsgsPerMinute.toFloat(),
        range = 5f..120f,
        steps = 22,
        format = { "${it.toInt()} / Min" },
      ) { v -> Ui.update { it.copy(telegramMaxMsgsPerMinute = v.toInt()) } }
    }
  }

  SettingGroupCard(title = stringResource(R.string.filter_groups_persons_title)) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = Gaps.Inner, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(stringResource(R.string.filter_mode_label), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
      FilterModeSelector(
        mode = s.telegramFilterMode,
        onModeChange = { m -> Ui.update { it.copy(telegramFilterMode = m) } },
      )
      TelegramDialogChecklist(s)
    }
  }
}

@Composable
private fun TelegramUserApiSubScreen(onBack: () -> Unit, onOpen: (String) -> Unit = {}) {
  TelegramCombinedSubScreen(onBack = onBack, onOpen = onOpen, initialTab = 2)
}

@Composable
private fun TelegramBotSubScreen(onBack: () -> Unit, onOpen: (String) -> Unit = {}) {
  TelegramCombinedSubScreen(onBack = onBack, onOpen = onOpen, initialTab = 1)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TelegramBotContent(onOpen: (String) -> Unit = {}) {
  val s by Ui.app.settings.state.collectAsState()
  val scope = rememberCoroutineScope()
  var isSyncing by remember { mutableStateOf(false) }
  var syncNotice by remember { mutableStateOf<String?>(null) }
  var showAddDialog by remember { mutableStateOf(false) }
  var bridgeTestResult by remember { mutableStateOf<TelegramUserApiSource.BridgeCheckResult?>(null) }
  var testingBridge by remember { mutableStateOf(false) }
  var showBridgeHelpModal by remember { mutableStateOf(false) }

  androidx.compose.runtime.LaunchedEffect(Unit) {
    runSafely { TelegramUserApiSource.syncDialogs(Ui.app) }
  }

  Hint(stringResource(R.string.telegram_mode_switcher_info))
  FlowRow(
    modifier = Modifier.padding(horizontal = Gaps.Inner),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    OutlinedButton(onClick = { onOpen("apps") }) {
      Text(stringResource(R.string.monitored_apps))
    }
  }
    InteractiveSetupWizardCard(
      wizardTitle = stringResource(R.string.wizard_interactive_title),
      steps = listOf(
        InteractiveStep(
          title = stringResource(R.string.tg_bot_step_create),
          description = stringResource(R.string.telegram_guide),
          isCompleted = Ui.app.secrets.get(SecretKeys.TELEGRAM_BOT).isNotBlank(),
        ) {
          SettingSwitch(stringResource(R.string.telegram_enabled), s.telegramEnabled) { v ->
            Ui.update { it.copy(telegramEnabled = v) }
          }
          SecretField(
            label = stringResource(R.string.telegram_token),
            key = SecretKeys.TELEGRAM_BOT,
            supporting = stringResource(R.string.telegram_token_hint),
          )
        },
        InteractiveStep(
          title = stringResource(R.string.telegram_chat_id),
          description = stringResource(R.string.telegram_chat_id_hint),
          isCompleted = s.telegramEnabled && Ui.app.secrets.get(SecretKeys.TELEGRAM_BOT).isNotBlank(),
        ) {
          SettingText(
            label = stringResource(R.string.telegram_chat_id),
            value = s.telegramChatId,
            placeholder = "123456789",
          ) { v -> Ui.update { it.copy(telegramChatId = v.trim()) } }
          SourceTestAction {
            val step = SelfTest.checkTelegram(Ui.app)
            if (step.passed && s.telegramChatId.isBlank()) {
              val token = Ui.app.secrets.get(SecretKeys.TELEGRAM_BOT)
              val disc = TelegramSource.testConnection(token, s.telegramChatId).discoveredChatId
              if (!disc.isNullOrBlank()) Ui.update { it.copy(telegramChatId = disc) }
            }
            step
          }
        },
      ),
    )

    SettingGroupCard(title = stringResource(R.string.source_telegram), emphasized = true) {
      Hint(stringResource(R.string.telegram_intro))
      SettingSwitch(
        stringResource(R.string.telegram_enabled),
        s.telegramEnabled,
        stringResource(R.string.telegram_enabled_body),
      ) { v -> Ui.update { it.copy(telegramEnabled = v) } }
      SecretField(
        label = stringResource(R.string.telegram_token),
        key = SecretKeys.TELEGRAM_BOT,
        supporting = stringResource(R.string.telegram_token_hint),
      )
      SettingText(
        label = stringResource(R.string.telegram_chat_id),
        value = s.telegramChatId,
        placeholder = "123456789",
        supporting = stringResource(R.string.telegram_chat_id_hint),
      ) { v -> Ui.update { it.copy(telegramChatId = v.trim()) } }
      Hint(stringResource(R.string.telegram_guide))
      HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
      SourceTestAction {
        val step = SelfTest.checkTelegram(Ui.app)
        if (step.passed && s.telegramChatId.isBlank()) {
          val token = Ui.app.secrets.get(SecretKeys.TELEGRAM_BOT)
          val disc = TelegramSource.testConnection(token, s.telegramChatId).discoveredChatId
          if (!disc.isNullOrBlank()) Ui.update { it.copy(telegramChatId = disc) }
        }
        runSafely { TelegramUserApiSource.syncDialogs(Ui.app) }
        step
      }
    }

    // Shared Group & Person Selection Card in Telegram Bot submenu as well
    SettingGroupCard(title = stringResource(R.string.filter_groups_persons_title)) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Gaps.Inner, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          stringResource(R.string.filter_mode_label),
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
        )
        FilterModeSelector(
          mode = s.telegramFilterMode,
          onModeChange = { m -> Ui.update { it.copy(telegramFilterMode = m) } },
        )
        Text(
          text = stringResource(
            if (s.telegramFilterMode == FilterListMode.ALL_EXCEPT) {
              R.string.telegram_filter_all_except_help
            } else {
              R.string.telegram_filter_only_selected_help
            },
          ),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
          onClick = {
            isSyncing = true
            syncNotice = null
            scope.launch {
              try {
                syncNotice = TelegramUserApiSource.syncDialogs(Ui.app).summary(Ui.app)
              } catch (e: Exception) {
                syncNotice = Ui.app.getString(R.string.error_detail, e.message.orEmpty())
              } finally {
                isSyncing = false
              }
            }
          },
          enabled = !isSyncing,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text(if (isSyncing) stringResource(R.string.loading_dialogs_progress) else stringResource(R.string.telegram_sync_dialogs))
        }
        OutlinedButton(
          onClick = { showAddDialog = true },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Icon(Icons.Filled.Add, null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.telegram_add_dialog))
        }
        syncNotice?.let { notice ->
          Text(
            text = notice,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
          )
        }
        TelegramDialogChecklist(s)
      }
    }

  if (showAddDialog) {
    AddTelegramDialogModal(
      onDismiss = { showAddDialog = false },
      onAdd = { item ->
        Ui.update { st -> st.copy(telegramDialogs = st.telegramDialogs + item) }
        showAddDialog = false
      },
    )
  }

  if (showBridgeHelpModal) {
    TelegramBridgeHelpModal(onDismiss = { showBridgeHelpModal = false })
  }
}
