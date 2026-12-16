// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import de.juliandigitalproducts.notitocal.R
import de.juliandigitalproducts.notitocal.mcp.McpAccess
import de.juliandigitalproducts.notitocal.mcp.McpApproval
import de.juliandigitalproducts.notitocal.mcp.McpController
import de.juliandigitalproducts.notitocal.mcp.McpDiscovery
import de.juliandigitalproducts.notitocal.mcp.McpGateway
import de.juliandigitalproducts.notitocal.mcp.McpToken
import de.juliandigitalproducts.notitocal.mcp.McpToolError
import de.juliandigitalproducts.notitocal.mcp.PublicRouteTransport
import kotlinx.coroutines.launch

private fun endpoint(s: McpController.State) = "http://" + s.address + ":" + s.port + McpGateway.PATH

/** Settings › AI access (MCP): switch, tokens with their access mode, pending approvals, prepared public route. */
@Composable
fun McpScreen(onBack: () -> Unit) {
  val mcp = Ui.app.mcp
  val cfg by mcp.store.state.collectAsState()
  val approvals by mcp.store.approvals.collectAsState()
  val state by mcp.state.collectAsState()
  var creating by remember { mutableStateOf(false) }
  var created by remember { mutableStateOf<Pair<McpToken, String>?>(null) }
  var revoke by remember { mutableStateOf<McpToken?>(null) }
  // The Wi-Fi name, needed to check the approved networks, comes only with location access.
  val locationAccess = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { mcp.refreshNetworks() }

  SubScreen(stringResource(R.string.mcp_title), onBack) {
    Hint(stringResource(R.string.mcp_intro))
    SettingGroupCard(title = stringResource(R.string.mcp_title), emphasized = true) {
      SettingSwitch(stringResource(R.string.mcp_enable), cfg.enabled, stringResource(R.string.mcp_enable_body)) { mcp.store.setEnabled(it) }
      val status = when {
        state.running -> stringResource(R.string.mcp_status_running, endpoint(state), McpDiscovery.SERVICE_NAME)
        state.error != null -> stringResource(R.string.mcp_status_error, state.error.orEmpty())
        state.waitingForNetwork -> stringResource(R.string.mcp_status_waiting)
        state.networkNameUnknown -> stringResource(R.string.mcp_status_name_unknown)
        state.waitingForApproval && state.unapprovedEthernet -> stringResource(R.string.mcp_status_unapproved_ethernet)
        state.waitingForApproval -> stringResource(R.string.mcp_status_unapproved, state.unapprovedSsid.orEmpty())
        else -> stringResource(R.string.mcp_status_off)
      }
      Hint(status)
      val buttonModifier = Modifier.padding(horizontal = Gaps.Inner, vertical = 6.dp)
      when {
        state.networkNameUnknown -> OutlinedButton(
          onClick = { locationAccess.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) },
          modifier = buttonModifier,
        ) { Text(stringResource(R.string.mcp_location_allow)) }
        state.waitingForApproval && state.unapprovedEthernet -> OutlinedButton(onClick = { mcp.store.setTrustEthernet(true) }, modifier = buttonModifier) {
          Text(stringResource(R.string.mcp_network_approve_ethernet))
        }
        state.waitingForApproval && state.unapprovedSsid != null -> OutlinedButton(onClick = { mcp.store.trustNetwork(state.unapprovedSsid.orEmpty()) }, modifier = buttonModifier) {
          Text(stringResource(R.string.mcp_network_approve, state.unapprovedSsid.orEmpty()))
        }
      }
    }

    SettingGroupCard(title = stringResource(R.string.mcp_networks)) {
      Hint(stringResource(R.string.mcp_networks_body))
      if (cfg.trustedNetworks.isEmpty() && !cfg.trustEthernet) Hint(stringResource(R.string.mcp_networks_empty))
      cfg.trustedNetworks.forEach { ssid -> NetworkRow(ssid) { mcp.store.untrustNetwork(ssid) } }
      if (cfg.trustEthernet) NetworkRow(stringResource(R.string.mcp_network_ethernet)) { mcp.store.setTrustEthernet(false) }
    }

    if (approvals.isNotEmpty()) {
      SettingGroupCard(title = stringResource(R.string.mcp_approvals), emphasized = true) {
        approvals.forEach { a -> ApprovalRow(a) }
      }
    }

    SettingGroupCard(title = stringResource(R.string.mcp_tokens)) {
      if (cfg.tokens.isEmpty()) Hint(stringResource(R.string.mcp_tokens_empty))
      cfg.tokens.forEach { t -> TokenRow(t, onRevoke = { revoke = t }) }
      OutlinedButton(onClick = { creating = true }, modifier = Modifier.padding(horizontal = Gaps.Inner, vertical = 6.dp)) {
        Text(stringResource(R.string.mcp_token_new))
      }
    }

    SettingGroupCard(title = stringResource(R.string.mcp_public_route)) {
      SettingSwitch(
        stringResource(R.string.mcp_public_route), cfg.publicRoute.enabled && PublicRouteTransport.AVAILABLE,
        stringResource(R.string.mcp_public_route_body), enabled = PublicRouteTransport.AVAILABLE,
      ) { }
    }
  }

  if (creating) NewTokenDialog(onDismiss = { creating = false }) { name, access, anonymize ->
    creating = false
    created = mcp.store.createToken(name, access, anonymize)
  }
  created?.let { (token, secret) -> CreatedDialog(token, secret, state) { created = null } }
  revoke?.let { t ->
    AlertDialog(
      onDismissRequest = { revoke = null },
      title = { Text(t.name) },
      text = { Text(stringResource(R.string.mcp_token_revoke_body)) },
      confirmButton = { TextButton(onClick = { mcp.store.revoke(t.id); revoke = null }) { Text(stringResource(R.string.mcp_token_revoke)) } },
      dismissButton = { TextButton(onClick = { revoke = null }) { Text(stringResource(R.string.cancel)) } },
    )
  }
}

@Composable
private fun NetworkRow(name: String, onRemove: () -> Unit) {
  Row(Modifier.fillMaxWidth().padding(horizontal = Gaps.Inner, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    TextButton(onClick = onRemove) { Text(stringResource(R.string.mcp_network_remove)) }
  }
}

@Composable
private fun accessLabel(a: McpAccess) = stringResource(
  when (a) {
    McpAccess.ANONYMIZED -> R.string.mcp_access_anonymized
    McpAccess.CONFIG -> R.string.mcp_access_config
    McpAccess.READ_ONLY -> R.string.mcp_access_read
    McpAccess.FULL -> R.string.mcp_access_full
  },
)

@Composable
private fun accessBody(a: McpAccess) = stringResource(
  when (a) {
    McpAccess.ANONYMIZED -> R.string.mcp_access_anonymized_body
    McpAccess.CONFIG -> R.string.mcp_access_config_body
    McpAccess.READ_ONLY -> R.string.mcp_access_read_body
    McpAccess.FULL -> R.string.mcp_access_full_body
  },
)

@Composable
private fun TokenRow(t: McpToken, onRevoke: () -> Unit) {
  Column(Modifier.fillMaxWidth().padding(horizontal = Gaps.Inner, vertical = 6.dp)) {
    Text(t.name, style = MaterialTheme.typography.titleSmall)
    Text(accessLabel(t.access) + (if (t.anonymized) " · " + stringResource(R.string.mcp_token_anonymize) else ""), style = MaterialTheme.typography.bodySmall)
    Text(
      if (t.lastUsed > 0) stringResource(R.string.mcp_token_last_used, DateUtils.getRelativeTimeSpanString(t.lastUsed).toString())
      else stringResource(R.string.mcp_token_never_used),
      style = MaterialTheme.typography.bodySmall,
    )
    if (t.access == McpAccess.READ_ONLY) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.mcp_token_anonymize_body), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        Switch(checked = t.anonymize, onCheckedChange = { Ui.app.mcp.store.setAnonymize(t.id, it) })
      }
    }
    TextButton(onClick = onRevoke) { Text(stringResource(R.string.mcp_token_revoke)) }
  }
}

@Composable
private fun ApprovalRow(a: McpApproval) {
  val scope = rememberCoroutineScope()
  var error by remember(a.id) { mutableStateOf<String?>(null) }
  Column(Modifier.fillMaxWidth().padding(horizontal = Gaps.Inner, vertical = 6.dp)) {
    Text(stringResource(R.string.mcp_approval_item, a.tokenName, a.key, a.value.toString().take(300)), style = MaterialTheme.typography.bodyMedium)
    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      TextButton(onClick = {
        scope.launch {
          try {
            Ui.app.mcp.tools.applySettings(mapOf(a.key to a.value))
            Ui.app.mcp.store.removeApproval(a.id)
          } catch (e: McpToolError) {
            error = e.message
          }
        }
      }) { Text(stringResource(R.string.mcp_approve)) }
      TextButton(onClick = { Ui.app.mcp.store.removeApproval(a.id) }) { Text(stringResource(R.string.mcp_deny)) }
    }
  }
}

@Composable
private fun NewTokenDialog(onDismiss: () -> Unit, onCreate: (String, McpAccess, Boolean) -> Unit) {
  var name by remember { mutableStateOf("") }
  var access by remember { mutableStateOf(McpAccess.ANONYMIZED) }
  var anonymize by remember { mutableStateOf(true) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.mcp_token_new)) },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState())) {
        OutlinedTextField(name, { name = it.take(60) }, label = { Text(stringResource(R.string.mcp_token_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        McpAccess.entries.forEach { a ->
          Row(
            Modifier.fillMaxWidth().selectable(selected = access == a, onClick = { access = a }).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            RadioButton(selected = access == a, onClick = { access = a })
            Column {
              Text(accessLabel(a), style = MaterialTheme.typography.bodyLarge)
              Text(accessBody(a), style = MaterialTheme.typography.bodySmall)
            }
          }
        }
        if (access == McpAccess.READ_ONLY) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.mcp_token_anonymize_body), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            Switch(checked = anonymize, onCheckedChange = { anonymize = it })
          }
        }
      }
    },
    confirmButton = { TextButton(onClick = { onCreate(name, access, anonymize) }) { Text(stringResource(R.string.mcp_token_create)) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
  )
}

@Composable
private fun CreatedDialog(token: McpToken, secret: String, state: McpController.State, onDismiss: () -> Unit) {
  val context = LocalContext.current
  var copied by remember { mutableStateOf(false) }
  AlertDialog(
    onDismissRequest = {},
    title = { Text(stringResource(R.string.mcp_token_created_title)) },
    text = {
      Column {
        Text(stringResource(R.string.mcp_token_created_body))
        Text(token.name + " · " + accessLabel(token.access), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
        SelectionContainer {
          Text(secret, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
        }
        if (state.running) Text(endpoint(state), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
        if (copied) Text(stringResource(R.string.mcp_copied), style = MaterialTheme.typography.bodySmall)
      }
    },
    confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    dismissButton = {
      TextButton(onClick = {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("NotiToCal", secret))
        copied = true
      }) { Text(stringResource(R.string.mcp_copy)) }
    },
  )
}
