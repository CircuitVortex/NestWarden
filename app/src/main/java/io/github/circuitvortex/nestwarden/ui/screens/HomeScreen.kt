package io.github.circuitvortex.nestwarden.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.TipsAndUpdates
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.circuitvortex.nestwarden.core.model.PackageStatus
import io.github.circuitvortex.nestwarden.core.plan.DebloatLevel
import io.github.circuitvortex.nestwarden.core.plan.PlanBuilder
import io.github.circuitvortex.nestwarden.core.shell.AccessKind
import io.github.circuitvortex.nestwarden.ui.AppViewModel
import io.github.circuitvortex.nestwarden.ui.Nav
import io.github.circuitvortex.nestwarden.ui.Routes
import io.github.circuitvortex.nestwarden.ui.components.Banner
import io.github.circuitvortex.nestwarden.ui.components.BannerKind
import io.github.circuitvortex.nestwarden.ui.components.Pill
import io.github.circuitvortex.nestwarden.ui.components.WardenCard
import io.github.circuitvortex.nestwarden.ui.components.SectionHeader
import io.github.circuitvortex.nestwarden.ui.components.StatTile

@Composable
fun HomeScreen(vm: AppViewModel, nav: Nav) {
    val device by vm.device.collectAsStateWithLifecycle()
    val scan by vm.scan.collectAsStateWithLifecycle()
    val access by vm.access.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val apps = scan.apps
    val installed = apps.count { it.facts.installedForUser }
    val system = apps.count { it.facts.isSystem }
    val removable = apps.count { !it.isLocked && it.status == PackageStatus.ENABLED && (it.classification.level ?: 9) <= 3 && it.facts.isSystem }
    val changed = apps.count { it.facts.isSystem && it.status != PackageStatus.ENABLED }
    val (done, total) = remember(apps, settings.progressLevel) { PlanBuilder.progress(apps, settings.progressLevel) }
    val recommendations by produceState(emptyList<io.github.circuitvortex.nestwarden.core.optimize.Recommendation>(), apps, scan.usage, access.privileged) {
        value = if (apps.isEmpty()) emptyList() else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            vm.repo.optimizer.recommendations(apps, scan.usage, access.privileged)
        }
    }

    ScreenScaffold(
        title = "NestWarden", nav = null, tag = "home",
        subtitle = "Android debloater & optimizer",
        actions = {
            IconButton(onClick = { vm.rescan() }, modifier = Modifier.testTag("rescan")) { Icon(Icons.Outlined.Refresh, "Scan again") }
            IconButton(onClick = { nav.go(Routes.SETTINGS) }, modifier = Modifier.testTag("open_settings")) { Icon(Icons.Outlined.Settings, "Settings") }
        },
    ) {
        item {
            val brush = Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                MaterialTheme.colorScheme.secondary.copy(alpha = 0.20f)))
            WardenCard(onClick = { nav.go(Routes.COMPAT) }, padding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                modifier = Modifier.testTag("device_card")) {
                Box(Modifier.fillMaxWidth().background(brush).padding(20.dp)) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Smartphone, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text(device?.brandName ?: "Detecting device…",
                                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f))
                            device?.let { Pill(it.compat.label, compatColor(it.compat)) }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(device?.fullName ?: "Reading device…", style = MaterialTheme.typography.headlineMedium)
                        Text(device?.model ?: "", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            device?.let { d ->
                                Pill("Android ${d.androidVersion}", MaterialTheme.colorScheme.onSurface)
                                d.firmware?.takeIf { it.name != "Android" }?.let { Pill(it.toString(), MaterialTheme.colorScheme.onSurface) }
                                d.cscCode?.let { Pill("CSC $it", MaterialTheme.colorScheme.onSurface) }
                                if (!d.services.gms) Pill("No Google services", MaterialTheme.colorScheme.tertiary)
                            }
                        }
                    }
                }
            }
        }

        device?.takeIf { it.compat == io.github.circuitvortex.nestwarden.core.oem.CompatLevel.EXPERIMENTAL ||
            it.compat == io.github.circuitvortex.nestwarden.core.oem.CompatLevel.GENERIC }?.let { d ->
            item {
                Banner(
                    if (d.compat == io.github.circuitvortex.nestwarden.core.oem.CompatLevel.EXPERIMENTAL)
                        "${d.integration.title}: experimental support. NestWarden has dedicated rules for this brand, but they are not tested on real hardware yet. Review every change."
                    else "${d.brandName}: generic compatibility. NestWarden uses its generic Android rules and the community database for this brand. Review every change.",
                    BannerKind.WARNING,
                    action = { androidx.compose.material3.TextButton(onClick = { nav.go(Routes.COMPAT) }) { Text("Compatibility report") } },
                )
            }
        }

        item {
            AccessCard(access.active, access.privileged) { nav.go(Routes.SETUP) }
        }

        item {
            WardenCard(onClick = { nav.go(Routes.HEALTH) }, modifier = Modifier.testTag("health_card")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Speed, null, tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("System health", style = MaterialTheme.typography.titleSmall)
                        Text("Measured RAM, CPU, thermal, battery and storage",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item {
            WardenCard(onClick = { nav.tab(Routes.GUARD) }, modifier = Modifier.testTag("guard_card")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Shield, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Threat scanner", style = MaterialTheme.typography.titleSmall)
                        Text("Inspect any APK for spyware signals",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item {
            WardenCard(onClick = { nav.go(Routes.AI) }, modifier = Modifier.testTag("ai_card")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.AutoAwesome, null, tint = MaterialTheme.colorScheme.tertiary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("AI profiles", style = MaterialTheme.typography.titleSmall)
                        Text("Copy a brief to any AI · import its plan",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item {
            WardenCard(onClick = { nav.go(Routes.OPTIMIZE) }, modifier = Modifier.testTag("optimize_card")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.AutoFixHigh, null, tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Optimizer", style = MaterialTheme.typography.titleSmall)
                        Text("Background app-ops, idle maintenance, animations",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(if (scan.scanning && apps.isEmpty()) "…" else installed.toString(), "Installed packages", Icons.Outlined.Apps, Modifier.weight(1f))
                StatTile(system.toString(), "System packages", Icons.Outlined.Inventory2, Modifier.weight(1f), MaterialTheme.colorScheme.secondary)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(removable.toString(), "Removable (Levels 1–3)", Icons.Outlined.ContentCut, Modifier.weight(1f), MaterialTheme.colorScheme.tertiary)
                StatTile(changed.toString(), "Disabled or removed", Icons.Outlined.CheckCircle, Modifier.weight(1f))
            }
        }

        item {
            WardenCard {
                Text("Debloat progress", style = MaterialTheme.typography.titleMedium)
                Text("Share of the optional packages at this level that are already off.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(DebloatLevel.MINIMAL, DebloatLevel.BALANCED, DebloatLevel.AGGRESSIVE).forEach { l ->
                        FilterChip(selected = settings.progressLevel == l.number, onClick = { vm.update { setProgressLevel(l.number) } },
                            label = { Text(l.title) })
                    }
                }
                Spacer(Modifier.height(10.dp))
                val fraction = if (total == 0) 0f else done.toFloat() / total
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)),
                    trackColor = MaterialTheme.colorScheme.surfaceVariant)
                Spacer(Modifier.height(8.dp))
                Text("$done of $total packages (${(fraction * 100).toInt()} %)", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { nav.tab(Routes.DEBLOAT) }, modifier = Modifier.fillMaxWidth().testTag("home_debloat")) {
                    Icon(Icons.Outlined.ContentCut, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Choose a debloat level")
                }
            }
        }

        if (scan.duplicates.isNotEmpty()) item {
            WardenCard(onClick = { nav.go(Routes.DUPLICATES) }, modifier = Modifier.testTag("duplicates_card")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Apps, null, tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${scan.duplicates.size} app types installed more than once", style = MaterialTheme.typography.titleSmall)
                        Text(scan.duplicates.take(3).joinToString { it.name } + if (scan.duplicates.size > 3) "…" else "",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item { SectionHeader("Optimization recommendations") }
        if (recommendations.isEmpty()) item {
            WardenCard { Text(if (scan.scanning) "Scanning…" else "No recommendations right now.", style = MaterialTheme.typography.bodyMedium) }
        }
        recommendations.forEach { r ->
            item {
                WardenCard(onClick = { nav.go(Routes.section(r.section)) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.TipsAndUpdates, null, tint = MaterialTheme.colorScheme.tertiary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.title, style = MaterialTheme.typography.titleSmall)
                            Text(r.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        scan.error?.let { e -> item { Banner("Scan failed: $e", BannerKind.ERROR) } }
        item {
            Text(
                if (scan.lastScan == 0L) "Scanning packages…" else "Last scan ${java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(scan.lastScan))} · database ${vm.repo.database.updated}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp, start = 4.dp),
            )
        }
        item {
            Text(
                "NestWarden is a fork of Prune by cyb3rl00m · GPL-3.0",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
            )
        }
    }
}

@Composable
fun AccessCard(active: AccessKind, privileged: Boolean, onSetup: () -> Unit) {
    WardenCard(onClick = onSetup, color = if (privileged) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.secondaryContainer) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Shield, null, tint = if (privileged) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(if (privileged) "Access: ${active.label}" else "Limited access", style = MaterialTheme.typography.titleSmall)
                Text(
                    if (privileged) "NestWarden can disable, remove and restore system packages."
                    else "NestWarden can scan and explain everything. To change system packages, set up Shizuku (no root needed).",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (!privileged) OutlinedButton(onClick = onSetup, modifier = Modifier.testTag("setup_access")) { Text("Set up") }
        }
    }
}
