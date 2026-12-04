package io.github.circuitvortex.nestwarden.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.circuitvortex.nestwarden.core.threat.ThreatFinding
import io.github.circuitvortex.nestwarden.core.threat.ThreatReport
import io.github.circuitvortex.nestwarden.core.threat.VtState
import io.github.circuitvortex.nestwarden.ui.ThreatViewModel
import io.github.circuitvortex.nestwarden.ui.components.Banner
import io.github.circuitvortex.nestwarden.ui.components.BannerKind
import io.github.circuitvortex.nestwarden.ui.components.Pill
import io.github.circuitvortex.nestwarden.ui.components.SectionHeader
import io.github.circuitvortex.nestwarden.ui.components.WardenCard
import io.github.circuitvortex.nestwarden.ui.theme.MonoStyle

@Composable
private fun severityColor(label: String): Color = when (label) {
    "CRITICAL" -> MaterialTheme.colorScheme.error
    "HIGH" -> Color(0xFFFF6B57)
    "MEDIUM", "SUSPICIOUS" -> MaterialTheme.colorScheme.tertiary
    "LOW" -> MaterialTheme.colorScheme.primary
    else -> MaterialTheme.colorScheme.primary
}

@Composable
fun ThreatScreen(vm: ThreatViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.scanUri(uri)
    }
    var showPicker by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    val report = state.report

    ScreenScaffold(
        title = "Guard",
        nav = null,
        tag = "guard",
        subtitle = "APK threat scanner",
        actions = {
            if (state.report != null) {
                TextButton(onClick = { vm.clear() }) { Text("Clear") }
            }
        },
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { picker.launch(arrayOf("*/*")) },
                    modifier = Modifier.weight(1f).testTag("guard_pick"),
                ) {
                    Icon(Icons.Outlined.Description, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Pick APK")
                }
                OutlinedButton(
                    onClick = { showPicker = true },
                    modifier = Modifier.weight(1f).testTag("guard_installed"),
                ) {
                    Icon(Icons.Outlined.Apps, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Installed")
                }
            }
        }

        item {
            Column {
                Text(state.status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (state.scanning) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        }

        item {
            WardenCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Public, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Online reputation", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Optional VirusTotal check. Only the APK's SHA-256 hash is sent, never the APK.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = state.vtEnabled, onCheckedChange = { vm.setVtEnabled(it) })
                }
                if (state.vtEnabled) {
                    OutlinedTextField(
                        value = state.vtKey,
                        onValueChange = { vm.setVtKey(it) },
                        label = { Text("VirusTotal API key") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = { vm.checkOnline() },
                            enabled = report != null && !state.scanning && state.vt !is VtState.Loading,
                            modifier = Modifier.padding(top = 6.dp),
                        ) { Text("Check hash") }
                        val hash = report?.sha256.orEmpty()
                        if (hash.isNotBlank()) {
                            TextButton(onClick = { clipboard.setText(AnnotatedString(hash)) }) {
                                Icon(Icons.Outlined.ContentCopy, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy SHA-256")
                            }
                        }
                    }
                    when (val vt = state.vt) {
                        VtState.Idle -> Unit
                        VtState.Loading -> Text(
                            "Contacting VirusTotal…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        VtState.NotFound -> Banner(
                            "This exact APK is not in VirusTotal yet. Unknown is not clean: no engine has seen this file.",
                            BannerKind.WARNING,
                        )
                        is VtState.Verdict -> VtVerdictCard(vt)
                        is VtState.Error -> Text(
                            vt.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    Text(
                        "Free API key: virustotal.com → your profile → API key. Offline analysis always runs without it.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }

        if (report == null) {
            item {
                WardenCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Shield, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Static analysis, explainable results", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "NestWarden inspects the manifest, certificate, DEX and native libraries of an APK. " +
                                    "It never runs the app and never uploads it.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            item {
                Banner(
                    "This is a triage tool, not an antivirus. Packed or obfuscated malware can hide from static checks, " +
                        "and a clean score is not a guarantee of safety.",
                    BannerKind.WARNING,
                )
            }
        } else {
            item { ScoreCard(report) }
            item {
                SectionHeader("Report")
            }
            item {
                Text(report.summary(), style = MonoStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (report.notes.isNotEmpty()) {
                item {
                    WardenCard {
                        Text("Scan coverage", style = MaterialTheme.typography.titleSmall)
                        report.notes.forEach { note ->
                            Text(
                                "• $note",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
            }
            item { SectionHeader("Findings (${report.findings.size})") }
            if (report.findings.isEmpty()) {
                item {
                    WardenCard {
                        Text(
                            "No signals found. Absence of signals is not a guarantee: a packed or obfuscated app can evade static analysis.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            } else {
                items(report.findings) { f -> FindingCard(f) }
            }
            item {
                Banner(
                    "Static analysis only. This tool does not intercept runtime behaviour and is not a substitute for an antivirus.",
                    BannerKind.INFO,
                )
            }
        }

        item {
            Text(
                "Threat scanner: new in NestWarden · built on Prune by cyb3rl00m (GPL-3.0)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }

    if (showPicker) {
        val apps = vm.packages
            .filter {
                query.isBlank() ||
                    it.facts.label.contains(query, ignoreCase = true) ||
                    it.facts.packageName.contains(query, ignoreCase = true)
            }
            .sortedBy { it.facts.label.lowercase() }
        AlertDialog(
            onDismissRequest = { showPicker = false },
            title = { Text("Scan installed app") },
            text = {
                Column {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Outlined.Search, null) },
                        placeholder = { Text("Search apps") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (apps.isEmpty()) {
                        Text(
                            "No apps found. NestWarden needs its package scan to finish first.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    } else {
                        LazyColumn(Modifier.heightIn(max = 380.dp).padding(top = 8.dp)) {
                            items(apps, key = { it.facts.packageName }) { app ->
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            showPicker = false
                                            vm.scanInstalled(app.facts.packageName)
                                        }
                                        .padding(vertical = 10.dp),
                                ) {
                                    Text(app.facts.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        app.facts.packageName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showPicker = false }) { Text("Close") } },
        )
    }
}

@Composable
private fun VtVerdictCard(vt: VtState.Verdict) {
    val color = when {
        vt.malicious > 0 -> MaterialTheme.colorScheme.error
        vt.suspicious > 0 -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    WardenCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    vt.malicious > 0 -> "Flagged by ${vt.malicious} engines"
                    vt.suspicious > 0 -> "${vt.suspicious} engine(s) suspicious"
                    else -> "No engine flagged this file"
                },
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            Pill("${vt.malicious}/${vt.total}", color)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "VirusTotal: ${vt.malicious} malicious · ${vt.suspicious} suspicious · ${vt.harmless} harmless · ${vt.undetected} undetected.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (vt.names.isNotEmpty()) {
            Text("Known as: ${vt.names.joinToString(", ")}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (vt.malicious == 0) {
            Text(
                "No detections at scan time. New or private malware can be missed; treat this as one signal, not a guarantee.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ScoreCard(report: ThreatReport) {
    val color = severityColor(report.tier)
    WardenCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(86.dp).clip(CircleShape).background(color.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) {
                Text("${report.score}", style = MaterialTheme.typography.headlineMedium, color = color)
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(report.label, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    report.pkg,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Pill("${report.tier} · ${report.score}/100", color)
            }
        }
    }
}

@Composable
private fun FindingCard(f: ThreatFinding) {
    val color = severityColor(f.severity.label)
    WardenCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill(f.severity.label, color)
            Spacer(Modifier.width(8.dp))
            Text(f.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text("+${f.weight}", style = MaterialTheme.typography.labelSmall, color = color)
        }
        if (f.evidence.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(f.evidence, style = MonoStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (f.why.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(f.why, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
