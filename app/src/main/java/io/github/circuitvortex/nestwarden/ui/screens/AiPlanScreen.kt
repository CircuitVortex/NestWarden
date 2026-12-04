package io.github.circuitvortex.nestwarden.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.circuitvortex.nestwarden.core.ai.AiMode
import io.github.circuitvortex.nestwarden.core.ai.AiSection
import io.github.circuitvortex.nestwarden.ui.AiPlanViewModel
import io.github.circuitvortex.nestwarden.ui.AppViewModel
import io.github.circuitvortex.nestwarden.ui.ExecState
import io.github.circuitvortex.nestwarden.ui.Routes
import io.github.circuitvortex.nestwarden.ui.components.Banner
import io.github.circuitvortex.nestwarden.ui.components.BannerKind
import io.github.circuitvortex.nestwarden.ui.components.Pill
import io.github.circuitvortex.nestwarden.ui.components.SectionHeader
import io.github.circuitvortex.nestwarden.ui.components.WardenCard
import io.github.circuitvortex.nestwarden.ui.Nav

@Composable
fun AiPlanScreen(appVm: AppViewModel, nav: Nav, vm: AiPlanViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val scan by appVm.scan.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var showImport by remember { mutableStateOf(false) }
    var pasted by remember { mutableStateOf("") }

    LaunchedEffect(scan.lastScan, state.section, state.mode) { vm.refresh() }

    ScreenScaffold("AI profiles", nav, "ai", subtitle = "Copy a brief · import the answer · apply") {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = state.section == AiSection.DEBLOAT,
                    onClick = { vm.setSection(AiSection.DEBLOAT) },
                    label = { Text("Debloat") },
                    modifier = Modifier.testTag("ai_tab_debloat"),
                )
                FilterChip(
                    selected = state.section == AiSection.OPTIMIZE,
                    onClick = { vm.setSection(AiSection.OPTIMIZE) },
                    label = { Text("Optimizer") },
                    modifier = Modifier.testTag("ai_tab_optimize"),
                )
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AiMode.entries.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { mode ->
                            FilterChip(
                                selected = state.mode == mode,
                                onClick = { vm.setMode(mode) },
                                label = { Text(mode.label) },
                                leadingIcon = { Text("L${mode.level}", style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                }
            }
        }
        item {
            Text(
                "Level ${state.mode.level} · ${state.mode.blurb} " + if (state.section == AiSection.DEBLOAT)
                    "Debloat and optimizer are separate: this brief only plans app removals." else
                    "Optimizer changes apply after you confirm the imported plan.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            SectionHeader("1 · Ask an AI")
        }
        item {
            WardenCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Pure-text brief, ready to paste", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Contains your device, settings and the installed ${if (state.section == AiSection.DEBLOAT) "packages" else "apps"}. " +
                                "Works with any chat AI. Nothing is sent by the app.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { clipboard.setText(AnnotatedString(state.brief)) },
                        modifier = Modifier.weight(1f).testTag("ai_copy"),
                    ) {
                        Icon(Icons.Outlined.ContentCopy, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Copy prompt")
                    }
                    OutlinedButton(onClick = {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, state.brief)
                        runCatching { context.startActivity(Intent.createChooser(send, "Share AI brief")) }
                    }) {
                        Icon(Icons.Outlined.Share, null, Modifier.size(18.dp))
                    }
                }
                Text(
                    "${state.brief.length} characters · ${state.brief.lineSequence().count()} lines",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        item {
            SectionHeader("2 · Import the answer")
        }
        item {
            WardenCard {
                Text(
                    "Paste the AI's NESTWARDEN-… block. NestWarden checks every line against the apps really installed, then shows what it accepted and what it skipped.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { pasted = ""; showImport = true },
                    modifier = Modifier.fillMaxWidth().testTag("ai_import"),
                ) {
                    Icon(Icons.Outlined.ContentPaste, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Import AI reply")
                }
                state.importError?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }

        state.imported?.let { imported ->
            item {
                SectionHeader("3 · Review & start")
            }
            item {
                WardenCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (state.section == AiSection.DEBLOAT) "Accepted removals" else "Accepted actions",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        Pill("${imported.accepted.size}", MaterialTheme.colorScheme.primary)
                    }
                    imported.accepted.take(30).forEach { line ->
                        Column(Modifier.padding(top = 8.dp)) {
                            Text(line.title, style = MaterialTheme.typography.bodyMedium)
                            Text(line.detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (imported.accepted.size > 30) {
                        Text("+${imported.accepted.size - 30} more", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (imported.skipped.isNotEmpty()) {
                item {
                    WardenCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Skipped", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Pill("${imported.skipped.size}", MaterialTheme.colorScheme.error)
                        }
                        imported.skipped.take(20).forEach { line ->
                            Column(Modifier.padding(top = 6.dp)) {
                                Text(line.title, style = MaterialTheme.typography.bodySmall)
                                Text(line.detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            if (state.section == AiSection.DEBLOAT) {
                item {
                    Button(
                        onClick = {
                            if (vm.buildDebloatPlan(appVm) != null) nav.go(Routes.REVIEW)
                        },
                        enabled = imported.accepted.isNotEmpty() && state.exec !is ExecState.Running,
                        modifier = Modifier.fillMaxWidth().testTag("ai_start_debloat"),
                    ) {
                        Icon(Icons.Outlined.PlayArrow, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Start debloating · review first")
                    }
                    Text(
                        "Opens the same review screen as a normal debloat: every removal, warning and risk, then the Start button.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            } else {
                item {
                    when (val exec = state.exec) {
                        is ExecState.Running -> {
                            WardenCard {
                                Text(exec.progress.current.ifBlank { "Working…" }, style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.height(8.dp))
                                LinearProgressIndicator(
                                    progress = { if (exec.progress.total == 0) 0f else exec.progress.done.toFloat() / exec.progress.total },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Text(
                                    "${exec.progress.done} / ${exec.progress.total}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                            }
                        }
                        is ExecState.Done -> {
                            val ok = exec.batch.entries.count { it.success == true }
                            val total = exec.batch.entries.size
                            WardenCard {
                                Text("Optimization finished", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "$ok of $total changes verified. Failed changes are listed in History and can be retried there.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                exec.batch.entries.filter { it.success != true }.take(8).forEach { e ->
                                    Text(
                                        "✗ ${e.change.label}: ${e.message ?: "failed"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                }
                                TextButton(onClick = { vm.resetExec() }) { Text("Close") }
                            }
                        }
                        else -> {
                            Button(
                                onClick = { vm.startOptimize() },
                                enabled = imported.accepted.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth().testTag("ai_start_optimize"),
                            ) {
                                Icon(Icons.Outlined.PlayArrow, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Start optimizing")
                            }
                            Text(
                                "Applies the accepted optimizer changes now, with progress and a history entry for each. Debloat is separate.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                }
            }
        }
        item {
            Banner(
                "AI plans are suggestions. NestWarden validates packages, locks, OEM rules and risk, but you are the last check before applying.",
                BannerKind.WARNING,
            )
        }
    }

    if (showImport) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showImport = false },
            title = { Text("Import AI reply") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(
                        value = pasted,
                        onValueChange = { pasted = it },
                        placeholder = { Text("Paste the NESTWARDEN-… block here") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 420.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(
                            onClick = {
                                clipboard.getText()?.text?.let { pasted = it }
                            },
                            label = { Text("Paste clipboard") },
                            leadingIcon = { Icon(Icons.Outlined.ContentPaste, null, Modifier.size(16.dp)) },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showImport = false; vm.importText(pasted) },
                    enabled = pasted.isNotBlank(),
                ) { Text("Import") }
            },
            dismissButton = { TextButton(onClick = { showImport = false }) { Text("Cancel") } },
        )
    }
}
