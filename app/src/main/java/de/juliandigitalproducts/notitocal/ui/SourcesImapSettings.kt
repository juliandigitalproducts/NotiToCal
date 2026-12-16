// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.juliandigitalproducts.notitocal.R
import de.juliandigitalproducts.notitocal.capture.ImapClient
import de.juliandigitalproducts.notitocal.data.ImapAccount
import de.juliandigitalproducts.notitocal.data.SecretKeys
import de.juliandigitalproducts.notitocal.diagnostics.SelfTest
import kotlinx.coroutines.launch

// Sources › E-mail (IMAP): accounts, polling and the account dialog.

// 5. IMAP E-Mail (Read-Only, Multi-Account) Submenu
@Composable
internal fun ImapSourceSubScreen(onBack: () -> Unit) {
  val s by Ui.app.settings.state.collectAsState()
  var editingImap by remember { mutableStateOf<ImapAccount?>(null) }

  SubScreen(stringResource(R.string.source_imap), onBack) {
    InteractiveSetupWizardCard(
      wizardTitle = stringResource(R.string.wizard_interactive_title),
      steps = listOf(
        InteractiveStep(
          title = stringResource(R.string.imap_enabled),
          description = stringResource(R.string.imap_intro),
          isCompleted = s.imapEnabled,
        ) {
          SettingSwitch(stringResource(R.string.imap_enabled), s.imapEnabled) { v ->
            Ui.update { it.copy(imapEnabled = v) }
          }
        },
        InteractiveStep(
          title = stringResource(R.string.imap_add_account),
          description = stringResource(R.string.app_password_hint),
          isCompleted = s.imapAccounts.isNotEmpty(),
        ) {
          Button(onClick = { editingImap = ImapAccount() }) {
            Icon(Icons.Filled.Add, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.imap_add_account))
          }
        },
        InteractiveStep(
          title = stringResource(R.string.source_test_button),
          description = stringResource(R.string.imap_enabled_body),
          isCompleted = s.imapAccounts.any { it.enabled },
        ) {
          SourceTestAction { SelfTest.checkImap(Ui.app) }
        },
      ),
    )

    SettingGroupCard(title = stringResource(R.string.source_imap), emphasized = true) {
      Hint(stringResource(R.string.imap_intro))
      SettingSwitch(
        stringResource(R.string.imap_enabled),
        s.imapEnabled,
        stringResource(R.string.imap_enabled_body),
      ) { v -> Ui.update { it.copy(imapEnabled = v) } }
      TimeWindowSelector(
        selectedHours = s.imapTimeWindowHours,
        title = stringResource(R.string.imap_time_window),
        subtitle = stringResource(R.string.imap_time_window_desc),
        onSelect = { h -> Ui.update { it.copy(imapTimeWindowHours = h) } },
      )

      s.imapAccounts.forEach { acc ->
        HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
        ImapAccountRow(
          account = acc,
          onToggle = { on ->
            Ui.update { st ->
              st.copy(imapAccounts = st.imapAccounts.map { if (it.id == acc.id) it.copy(enabled = on) else it })
            }
          },
          onEdit = { editingImap = acc },
          onDelete = {
            Ui.app.secrets.put(SecretKeys.imap(acc.id), "")
            Ui.update { st -> st.copy(imapAccounts = st.imapAccounts.filterNot { it.id == acc.id }) }
          },
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Gaps.Inner, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = { editingImap = ImapAccount() },
          modifier = Modifier.weight(1f),
        ) {
          Icon(Icons.Filled.Add, null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.imap_add_account))
        }
      }
      HorizontalDivider(Modifier.padding(horizontal = Gaps.Inner))
      SourceTestAction { SelfTest.checkImap(Ui.app) }
    }
  }

  editingImap?.let { acc ->
    ImapAccountDialog(
      initial = acc,
      onDismiss = { editingImap = null },
      onSave = { saved, password ->
        if (password != null) Ui.app.secrets.put(SecretKeys.imap(saved.id), password)
        Ui.update { st ->
          val exists = st.imapAccounts.any { it.id == saved.id }
          val nextList = if (exists) st.imapAccounts.map { if (it.id == saved.id) saved else it } else st.imapAccounts + saved
          st.copy(imapAccounts = nextList, imapEnabled = true)
        }
        editingImap = null
      },
    )
  }
}

@Composable
private fun ImapAccountRow(
  account: ImapAccount,
  onToggle: (Boolean) -> Unit,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
) {
  val scope = rememberCoroutineScope()
  var testing by remember { mutableStateOf(false) }
  var testStatus by remember { mutableStateOf<ImapClient.CheckResult?>(null) }

  Column(modifier = Modifier.fillMaxWidth().padding(horizontal = Gaps.Inner, vertical = 8.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          account.label.ifBlank { account.username.ifBlank { account.host } },
          style = MaterialTheme.typography.bodyLarge,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          "${account.host}:${account.port} · ${account.folder} (read-only)",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      IconButton(
        enabled = !testing,
        onClick = {
          testing = true
          testStatus = null
          scope.launch {
            testStatus = ImapClient.testAccount(account, Ui.app.secrets.get(SecretKeys.imap(account.id)))
            testing = false
          }
        },
      ) {
        if (testing) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        else Icon(Icons.Filled.Science, contentDescription = stringResource(R.string.source_test_button))
      }
      IconButton(onClick = onEdit) {
        Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.edit))
      }
      IconButton(onClick = onDelete) {
        Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete))
      }
      Switch(checked = account.enabled, onCheckedChange = onToggle)
    }
    testStatus?.let { st ->
      Text(
        text = (if (st.ok) "✓ " else "✗ ") + st.detail,
        style = MaterialTheme.typography.bodySmall,
        color = if (st.ok) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error,
      )
    }
  }
}

@Composable
private fun ImapAccountDialog(
  initial: ImapAccount,
  onDismiss: () -> Unit,
  onSave: (ImapAccount, String?) -> Unit,
) {
  var label by remember(initial.id) { mutableStateOf(initial.label) }
  var host by remember(initial.id) { mutableStateOf(initial.host) }
  var portText by remember(initial.id) { mutableStateOf(initial.port.toString()) }
  var ssl by remember(initial.id) { mutableStateOf(initial.ssl) }
  var username by remember(initial.id) { mutableStateOf(initial.username) }
  var folder by remember(initial.id) { mutableStateOf(initial.folder) }
  var password by remember(initial.id) { mutableStateOf(Ui.app.secrets.get(SecretKeys.imap(initial.id))) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.imap_account_title)) },
    confirmButton = {
      Button(
        enabled = host.isNotBlank() && username.isNotBlank(),
        onClick = {
          onSave(
            initial.copy(
              label = label.trim(),
              host = host.trim(),
              port = portText.toIntOrNull()?.coerceIn(1, 65535) ?: 993,
              ssl = ssl,
              username = username.trim(),
              folder = folder.trim().ifBlank { "INBOX" },
            ),
            password,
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
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        SettingText(stringResource(R.string.field_title), label, placeholder = stringResource(R.string.imap_label_ph)) { label = it }
        SettingText(stringResource(R.string.imap_host), host, placeholder = "imap.example.com") { host = it }
        SettingText(stringResource(R.string.imap_port), portText, number = true) { portText = it }
        SettingSwitch(stringResource(R.string.imap_ssl), ssl) { ssl = it }
        SettingText(stringResource(R.string.username), username, placeholder = "user@example.com") { username = it }
        SettingText(stringResource(R.string.password), password, secret = true, supporting = stringResource(R.string.app_password_hint)) { password = it }
        SettingText(stringResource(R.string.imap_folder), folder, placeholder = "INBOX") { folder = it }
      }
    },
  )
}
