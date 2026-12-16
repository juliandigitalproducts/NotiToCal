// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.juliandigitalproducts.notitocal.R

// Reusable interactive setup wizard card with copyable commands.

@Composable
internal fun CopyableCommandCard(
  command: String,
  label: String? = null,
  clipboard: androidx.compose.ui.platform.ClipboardManager,
  onCopied: (String) -> Unit,
) {
  Card(
    shape = RoundedCornerShape(10.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
        if (label != null) {
          Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(command, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
      }
      IconButton(onClick = {
        clipboard.setText(AnnotatedString(command))
        onCopied(command)
      }) {
        Icon(Icons.Filled.ContentCopy, contentDescription = stringResource(R.string.copy_text), modifier = Modifier.size(18.dp))
      }
    }
  }
}

data class InteractiveStep(
  val title: String,
  val description: String,
  val isCompleted: Boolean = false,
  val content: @Composable ColumnScope.() -> Unit,
)

@Composable
fun InteractiveSetupWizardCard(
  wizardTitle: String,
  steps: List<InteractiveStep>,
  modifier: Modifier = Modifier,
) {
  val s by Ui.app.settings.state.collectAsState()
  if (s.hideWizardsInMenus) return

  val allCompleted = steps.isNotEmpty() && steps.all { it.isCompleted }
  var expanded by rememberSaveable(allCompleted) { mutableStateOf(!allCompleted) }
  var currentStep by rememberSaveable { mutableIntStateOf(0) }
  val safeStep = currentStep.coerceIn(0, (steps.size - 1).coerceAtLeast(0))
  var unlockedSteps by rememberSaveable { mutableStateOf(setOf<Int>()) }
  var confirmEditStep by remember { mutableStateOf<Int?>(null) }

  if (allCompleted && !expanded) {
    Surface(
      onClick = { expanded = true },
      shape = RoundedCornerShape(12.dp),
      color = Color(0xFF2E7D32).copy(alpha = 0.12f),
      border = BorderStroke(1.dp, Color(0xFF2E7D32).copy(alpha = 0.35f)),
      modifier = modifier.fillMaxWidth().padding(horizontal = Gaps.Edge, vertical = 6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = Color(0xFF2E7D32), modifier = Modifier.size(18.dp))
          Text(
            stringResource(R.string.wizard_already_configured),
            style = MaterialTheme.typography.labelMedium,
            color = Color(0xFF2E7D32),
            fontWeight = FontWeight.SemiBold,
          )
        }
        Text(
          stringResource(R.string.wizard_open_btn),
          style = MaterialTheme.typography.labelSmall,
          color = Color(0xFF2E7D32),
          fontWeight = FontWeight.Bold,
        )
      }
    }
    return
  }

  Card(
    modifier = modifier.fillMaxWidth().padding(horizontal = Gaps.Edge, vertical = 8.dp),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(Gaps.Inner),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            wizardTitle,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            stringResource(R.string.wizard_step_counter, safeStep + 1, steps.size),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        TextButton(onClick = { expanded = !expanded }) {
          Text(stringResource(if (expanded) R.string.wizard_hide else R.string.wizard_show))
        }
      }

      if (allCompleted) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = Color(0xFF2E7D32).copy(alpha = 0.15f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = Color(0xFF2E7D32), modifier = Modifier.size(18.dp))
            Text(
              stringResource(R.string.wizard_all_steps_done),
              style = MaterialTheme.typography.labelMedium,
              color = Color(0xFF2E7D32),
              fontWeight = FontWeight.SemiBold,
            )
          }
        }
      }

      if (expanded && steps.isNotEmpty()) {
        LinearProgressIndicator(
          progress = { (safeStep + 1) / steps.size.toFloat() },
          modifier = Modifier.fillMaxWidth(),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          steps.forEachIndexed { idx, st ->
            FilterChip(
              selected = idx == safeStep,
              onClick = { currentStep = idx },
              label = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                  if (st.isCompleted) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = Color(0xFF2E7D32), modifier = Modifier.size(13.dp))
                  }
                  Text("${idx + 1}")
                }
              },
            )
          }
        }

        val step = steps[safeStep]
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.surface,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                "${safeStep + 1}. ${step.title}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f, fill = false),
              )
              if (step.isCompleted) {
                Surface(
                  shape = RoundedCornerShape(8.dp),
                  color = Color(0xFF2E7D32).copy(alpha = 0.15f),
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = Color(0xFF2E7D32), modifier = Modifier.size(12.dp))
                    Text(stringResource(R.string.wizard_step_done_badge), style = MaterialTheme.typography.labelSmall, color = Color(0xFF2E7D32), fontWeight = FontWeight.Bold)
                  }
                }
              }
            }
            Text(
              step.description,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (step.isCompleted && safeStep !in unlockedSteps) {
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFF2E7D32).copy(alpha = 0.08f),
                border = BorderStroke(1.dp, Color(0xFF2E7D32).copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(
                  modifier = Modifier.padding(12.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = Color(0xFF2E7D32), modifier = Modifier.size(18.dp))
                    Text(
                      stringResource(R.string.wizard_step_locked_notice),
                      style = MaterialTheme.typography.bodySmall,
                      color = Color(0xFF1B5E20),
                      fontWeight = FontWeight.Medium,
                      modifier = Modifier.weight(1f),
                    )
                  }
                  OutlinedButton(
                    onClick = { confirmEditStep = safeStep },
                    modifier = Modifier.align(Alignment.End),
                  ) {
                    Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.wizard_step_edit_btn))
                  }
                }
              }
            } else {
              step.content(this)
            }
          }
        }

        if (confirmEditStep != null) {
          AlertDialog(
            onDismissRequest = { confirmEditStep = null },
            title = { Text(stringResource(R.string.wizard_step_already_filled_title)) },
            text = { Text(stringResource(R.string.wizard_step_already_filled_msg)) },
            confirmButton = {
              Button(onClick = {
                confirmEditStep?.let { unlockedSteps = unlockedSteps + it }
                confirmEditStep = null
              }) {
                Text(stringResource(R.string.wizard_step_edit_btn))
              }
            },
            dismissButton = {
              TextButton(onClick = { confirmEditStep = null }) {
                Text(stringResource(R.string.cancel))
              }
            },
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (safeStep > 0) {
            OutlinedButton(onClick = { currentStep = safeStep - 1 }) {
              Text(stringResource(R.string.back))
            }
          } else {
            Spacer(Modifier.width(1.dp))
          }

          if (safeStep < steps.size - 1) {
            Button(onClick = { currentStep = safeStep + 1 }) {
              Text(stringResource(R.string.next))
            }
          } else {
            Button(onClick = { expanded = false }) {
              Icon(Icons.Filled.CheckCircle, null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text(stringResource(R.string.wizard_hide))
            }
          }
        }
      }
    }
  }
}

// ------------------------------------------------------------------ Dedicated Submenu Screen per Source
