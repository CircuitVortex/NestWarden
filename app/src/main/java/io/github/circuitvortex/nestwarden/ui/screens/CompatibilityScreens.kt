package io.github.circuitvortex.nestwarden.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DoNotDisturbOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.circuitvortex.nestwarden.BuildConfig
import io.github.circuitvortex.nestwarden.core.oem.CompatLevel
import io.github.circuitvortex.nestwarden.core.oem.OpStatus
import io.github.circuitvortex.nestwarden.ui.AppViewModel
import io.github.circuitvortex.nestwarden.ui.Nav
import io.github.circuitvortex.nestwarden.ui.Routes
import io.github.circuitvortex.nestwarden.ui.components.Banner
import io.github.circuitvortex.nestwarden.ui.components.BannerKind
import io.github.circuitvortex.nestwarden.ui.components.EmptyState
import io.github.circuitvortex.nestwarden.ui.components.KeyValue
import io.github.circuitvortex.nestwarden.ui.components.PackageRow
import io.github.circuitvortex.nestwarden.ui.components.Pill
import io.github.circuitvortex.nestwarden.ui.components.WardenCard
import io.github.circuitvortex.nestwarden.ui.components.SectionHeader
import io.github.circuitvortex.nestwarden.ui.components.rememberTextExporter

@Composable
fun compatColor(level: CompatLevel): Color = when (level) {
    CompatLevel.TESTED -> MaterialTheme.colorScheme.primary
    CompatLevel.PARTIAL -> Color(0xFF5CC8FF)
    CompatLevel.EXPERIMENTAL -> MaterialTheme.colorScheme.tertiary
    CompatLevel.GENERIC -> MaterialTheme.colorScheme.secondary
    CompatLevel.UNSUPPORTED -> MaterialTheme.colorScheme.error
}

@Composable
fun CompatibilityScreen(vm: AppViewModel, nav: Nav) {
    val device by vm.device.collectAsStateWithLifecycle()
    val access by vm.access.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val exporter = rememberTextExporter()
    val report = remember(device, access, history) { vm.compatibilityReport() }
    ScreenScaffold("Compatibility", nav, "compat", subtitle = "What NestWarden can do on this device",
        actions = {
            if (report != null) IconButton(onClick = { exporter.share("nestwarden-compatibility.txt", report.asText(BuildConfig.VERSION_NAME)) },
                modifier = Modifier.testTag("share_report")) { Icon(Icons.Outlined.ContentCopy, "Share report") }
        }) {
        if (report == null) {
            item { Text("Reading device…") }
            return@ScreenScaffold
        }
        val level = report.integration.compat
        item {
            WardenCard {
                Text(report.device, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill(level.label, compatColor(level))
                }
                Spacer(Modifier.height(8.dp))
                Text(report.integration.compatNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                KeyValue("Manufacturer", report.manufacturer)
                KeyValue("Integration", report.integration.title)
                KeyValue("Android", "${report.androidVersion} (API ${report.sdkInt})")
                KeyValue("Firmware", report.firmware?.toString() ?: "Not detected")
                KeyValue("Google services", if (report.services.gms) "Installed" else "Not available")
                if (report.services.hms) KeyValue("Huawei Mobile Services", "Installed")
                if (report.services.honorServices) KeyValue("Honor Mobile Services", "Installed")
            }
        }
        item { SectionHeader("Access") }
        item {
            WardenCard {
                KeyValue("Current tier", report.access.tier)
                KeyValue("Shizuku", when {
                    report.access.shizukuAuthorized -> "Running, NestWarden authorized"
                    report.access.shizukuRunning -> "Running, not authorized"
                    report.access.shizukuInstalled -> "Installed, not running"
                    else -> "Not installed"
                })
                KeyValue("Root", if (report.access.root) "Granted" else "Not granted")
                KeyValue("Usage access", if (report.access.usageAccess) "Granted" else "Not granted")
                KeyValue("Write secure settings", if (report.access.writeSecureSettings) "Granted" else "Not granted")
                if (!report.access.privileged) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { nav.go(Routes.SETUP) }, modifier = Modifier.fillMaxWidth()) { Text("Set up access") }
                }
            }
        }
        item { SectionHeader("Operations") }
        items(report.operations, key = { it.operation.name }) { o ->
            val (icon, tint) = when (o.status) {
                OpStatus.AVAILABLE -> Icons.Outlined.CheckCircle to MaterialTheme.colorScheme.primary
                OpStatus.NEEDS_ACCESS, OpStatus.NEEDS_USAGE -> Icons.Outlined.Lock to MaterialTheme.colorScheme.onSurfaceVariant
                OpStatus.UNSUPPORTED -> Icons.Outlined.DoNotDisturbOn to MaterialTheme.colorScheme.error
            }
            WardenCard(padding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(o.operation.label, style = MaterialTheme.typography.titleSmall)
                        Text("${o.status.label} · requires ${o.operation.requirement.label.lowercase()}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        o.caveat?.let {
                            Spacer(Modifier.height(4.dp))
                            Row {
                                Icon(Icons.Outlined.WarningAmber, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(14.dp).padding(top = 2.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(it, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        if (o.succeeded + o.failed > 0) {
                            Spacer(Modifier.height(4.dp))
                            Text("On this device: ${o.succeeded} succeeded, ${o.failed} failed", style = MaterialTheme.typography.labelSmall,
                                color = if (o.failed > 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary)
                            o.lastError?.let { Text("Last error: $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
        }
        if (report.limitations.isNotEmpty()) {
            item { SectionHeader("Known limitations") }
            items(report.limitations, key = { "lim" + it.title }) { l ->
                WardenCard {
                    Text(l.title, style = MaterialTheme.typography.titleSmall)
                    Text(l.text, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            Banner("Compatibility levels: Fully tested · Partially tested · Experimental · Generic · Unsupported. NestWarden never calls a device fully supported unless its automated tests ran on it. Share this report when you open an issue on GitHub.",
                BannerKind.INFO)
        }
    }
}

@Composable
fun DuplicatesScreen(vm: AppViewModel, nav: Nav) {
    val scan by vm.scan.collectAsStateWithLifecycle()
    val byPkg = remember(scan.apps) { scan.apps.associateBy { it.packageName } }
    ScreenScaffold("Duplicate apps", nav, "duplicates", subtitle = "App types installed more than once") {
        item {
            Text("Phones often ship a manufacturer app and a Google app for the same job. Keep the one you use; the others can usually be disabled. NestWarden never selects them automatically.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (scan.duplicates.isEmpty()) item {
            EmptyState("No duplicates", "Every app type is installed only once.", Icons.Outlined.CheckCircle)
        }
        scan.duplicates.forEach { g ->
            item(key = "h" + g.name) { SectionHeader("${g.name} (${g.packages.size})") }
            items(g.packages.mapNotNull { byPkg[it] }, key = { g.name + it.packageName }) { a ->
                PackageRow(a, subtitle = if (a.packageName == g.defaultPackage) "Default app · ${a.classification.sourceLabel}" else a.classification.sourceLabel,
                    onClick = { nav.go(Routes.app(a.packageName)) })
            }
        }
    }
}
