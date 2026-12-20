// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.juliandigitalproducts.notitocal.R
import de.juliandigitalproducts.notitocal.places.LocationSampler

/** The privacy policy that the Play Store listing links to as well. */
const val PRIVACY_POLICY_WEB = "https://notitocal.de/datenschutzerklaerung/"

/**
 * Prominent disclosure before notification access (Google Play User Data policy): what is read, what for, where it is
 * processed and stored, and how to revoke it. Only "Agree" opens the system screen; dismissing counts as declining.
 * Shown from [Ui.openNotificationAccess], so every place that asks for access gets it.
 */
@Composable
fun NotificationAccessDisclosure() {
  if (!Ui.notificationDisclosure.value) return
  val context = LocalContext.current
  val s by Ui.app.settings.state.collectAsState()
  DisclosureDialog(
    icon = Icons.Filled.Notifications,
    title = stringResource(R.string.notif_disc_title),
    intro = stringResource(R.string.notif_disc_intro),
    points = listOf(
      DisclosurePoint(Icons.Filled.Visibility, stringResource(R.string.disc_what_title), stringResource(R.string.notif_disc_what)),
      DisclosurePoint(Icons.Filled.EventAvailable, stringResource(R.string.disc_why_title), stringResource(R.string.notif_disc_why)),
      DisclosurePoint(Icons.Filled.Cloud, stringResource(R.string.disc_where_title), stringResource(R.string.notif_disc_where)),
      DisclosurePoint(
        Icons.Filled.History,
        stringResource(R.string.disc_store_title),
        stringResource(R.string.notif_disc_store, pluralStringResource(R.plurals.days, s.keepLogDays, s.keepLogDays)),
      ),
    ),
    footer = stringResource(R.string.notif_disc_next),
    testTag = "notification_disclosure",
    onAgree = {
      Ui.notificationDisclosure.value = false
      Ui.openNotificationAccessSettings(context)
    },
    onDecline = { Ui.notificationDisclosure.value = false },
  )
}

/**
 * Prominent disclosure before the location history asks for the precise location (and, outside the Play Store build,
 * for "Allow all the time"). The default everywhere else in the app is the approximate location.
 */
@Composable
fun LocationHistoryDisclosure(onAgree: () -> Unit, onDecline: () -> Unit) {
  val background = LocationSampler.usesBackground
  DisclosureDialog(
    icon = Icons.Filled.LocationOn,
    title = stringResource(R.string.loc_disc_title),
    intro = stringResource(R.string.loc_disc_intro),
    points = listOf(
      DisclosurePoint(
        Icons.Filled.Visibility,
        stringResource(R.string.disc_what_title),
        stringResource(if (background) R.string.loc_disc_what_bg else R.string.loc_disc_what_play),
      ),
      DisclosurePoint(Icons.Filled.EventAvailable, stringResource(R.string.disc_why_title), stringResource(R.string.loc_disc_why)),
      DisclosurePoint(Icons.Filled.PhoneAndroid, stringResource(R.string.disc_store_title), stringResource(R.string.loc_disc_store)),
      DisclosurePoint(
        Icons.Filled.MyLocation,
        stringResource(R.string.loc_disc_precise_title),
        stringResource(R.string.loc_disc_precise) + if (background) "\n" + stringResource(R.string.loc_disc_precise_bg) else "",
      ),
    ),
    footer = null,
    testTag = "location_disclosure",
    onAgree = onAgree,
    onDecline = onDecline,
  )
}

private data class DisclosurePoint(val icon: ImageVector, val title: String, val body: String)

@Composable
private fun DisclosureDialog(
  icon: ImageVector,
  title: String,
  intro: String,
  points: List<DisclosurePoint>,
  footer: String?,
  testTag: String,
  onAgree: () -> Unit,
  onDecline: () -> Unit,
) {
  val context = LocalContext.current
  AlertDialog(
    modifier = Modifier.testTag(testTag),
    onDismissRequest = onDecline,
    icon = { Icon(icon, null) },
    title = { Text(title) },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(intro, style = MaterialTheme.typography.bodyMedium)
        points.forEach { p ->
          Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
            Icon(p.icon, null, Modifier.size(20.dp).padding(top = 2.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.fillMaxWidth()) {
              Text(p.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
              Text(p.body, style = MaterialTheme.typography.bodySmall)
            }
          }
        }
        footer?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        TextButton(onClick = { Ui.openUrl(context, PRIVACY_POLICY_WEB) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
          Text(stringResource(R.string.privacy_policy))
        }
      }
    },
    confirmButton = { Button(onClick = onAgree) { Text(stringResource(R.string.disc_agree)) } },
    dismissButton = { TextButton(onClick = onDecline) { Text(stringResource(R.string.disc_decline)) } },
  )
}
