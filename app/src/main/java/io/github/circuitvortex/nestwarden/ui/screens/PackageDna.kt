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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.circuitvortex.nestwarden.core.inspect.CapabilitySeverity
import io.github.circuitvortex.nestwarden.core.inspect.ComponentKind
import io.github.circuitvortex.nestwarden.core.inspect.EvidenceDirection
import io.github.circuitvortex.nestwarden.core.inspect.PackageDna
import io.github.circuitvortex.nestwarden.core.inspect.RemovalConfidence
import io.github.circuitvortex.nestwarden.core.inspect.RemovalConfidenceEvaluator
import io.github.circuitvortex.nestwarden.core.model.AppPackage
import io.github.circuitvortex.nestwarden.ui.Nav
import io.github.circuitvortex.nestwarden.ui.Routes
import io.github.circuitvortex.nestwarden.ui.components.Banner
import io.github.circuitvortex.nestwarden.ui.components.BannerKind
import io.github.circuitvortex.nestwarden.ui.components.KeyValue
import io.github.circuitvortex.nestwarden.ui.components.Pill
import io.github.circuitvortex.nestwarden.ui.components.SectionHeader
import io.github.circuitvortex.nestwarden.ui.components.WardenCard
import io.github.circuitvortex.nestwarden.ui.theme.MonoStyle
import java.text.DateFormat
import java.util.Date

/**
 * Package DNA sections for the package detail screen. The inspection result is nullable while loading and may
 * contain an error when an OEM blocks a value; in both cases the UI says exactly what is missing.
 */
fun LazyListScope.packageDnaItems(
    app: AppPackage,
    result: Result<PackageDna>?,
    nav: Nav,
    showAllComponents: Boolean,
    onToggleComponents: () -> Unit,
) {
    item { SectionHeader("Package DNA") }
    when {
        result == null -> item {
            WardenCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Info, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(10.dp))
                    Text("Reading package details from Android…", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        result.isFailure -> item {
            Banner(
                "Android could not return the details for this package: ${result.exceptionOrNull()?.message ?: "unknown error"}. " +
                    "The basic package information above is still valid.",
                BannerKind.WARNING,
            )
        }
        else -> {
            val dna = result.getOrNull() ?: return
            val confidence = RemovalConfidenceEvaluator.assess(app, dna)
            item { DnaOverviewCard(dna) }
            item { ConfidenceCard(confidence) }
            item { SectionHeader("Permissions") }
            item { PermissionsCard(dna) }
            if (dna.capabilities.isNotEmpty()) {
                item { SectionHeader("Capabilities") }
                item { CapabilitiesCard(dna) }
            }
            item { SectionHeader("Components") }
            item {
                ComponentsCard(
                    dna, showAllComponents = showAllComponents, onToggle = onToggleComponents,
                )
            }
            item { SectionHeader("Dependencies and related packages") }
            item { DependenciesCard(app, nav) }
            if (dna.notes.isNotEmpty()) {
                item {
                    WardenCard(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Text("Inspection notes", style = MaterialTheme.typography.titleSmall)
                        dna.notes.forEach {
                            Text("· $it", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 2.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DnaOverviewCard(dna: PackageDna) {
    WardenCard {
        KeyValue("Version", (dna.versionName ?: "Not reported") + " (${dna.versionCode})")
        KeyValue("Target SDK", if (dna.targetSdk > 0) "API ${dna.targetSdk}" else "Not reported")
        KeyValue("Minimum SDK", if (dna.minSdk > 0) "API ${dna.minSdk}" else "Not reported")
        KeyValue("Install source", dna.installerPackage ?: "Not reported (preinstalled or sideloaded)")
        dna.initiatingPackage?.let { KeyValue("Install initiated by", it) }
        dna.originatingPackage?.let { KeyValue("Package origin", it) }
        dna.firstInstallTime?.let { KeyValue("First installed", date(it)) }
        dna.lastUpdateTime?.let { KeyValue("Last updated", date(it)) }
        KeyValue("APK size", dna.apkBytes?.let(::formatBytes) ?: "Not readable")
        KeyValue("App data", dna.dataBytes?.let(::formatBytes) ?: "Not reported")
        KeyValue("Cache", dna.cacheBytes?.let(::formatBytes) ?: "Not reported")
        if (dna.splitCount > 0) KeyValue("Split APKs", dna.splitCount.toString())
        dna.processName?.let { KeyValue("Process", it) }
        KeyValue("Standby bucket", dna.standbyBucket ?: "Not reported")
        KeyValue("Battery exemption", dna.batteryExemption?.let { if (it) "Exempt (Unrestricted)" else "Optimized by Android" } ?: "Not reported")
        KeyValue("Cleartext traffic allowed", dna.usesCleartextTraffic?.let { if (it) "Yes" else "No" } ?: "Not reported")
        KeyValue("Flags", buildList {
            if (dna.isDebuggable) add("debuggable")
            if (dna.isTestOnly) add("test-only")
            if (dna.allowBackup) add("allow backup")
            if (dna.hasCode) add("contains code")
            if (dna.isUpdatedSystem) add("updated system app")
        }.joinToString(", ").ifEmpty { "None reported" })
        if (dna.sharedLibraries.isNotEmpty()) KeyValue("Shared libraries", dna.sharedLibraries.joinToString("\n"))
        dna.launcherActivity?.let { KeyValue("Launcher activity", it.substringAfterLast('.')) }
        if (dna.signerSha256.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text("Signing certificate", style = MaterialTheme.typography.titleSmall)
            dna.signerSubject?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SelectionContainer {
                dna.signerSha256.forEach { hash ->
                    Text(hash, style = MonoStyle, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(vertical = 2.dp))
                }
            }
            Text("Compare this fingerprint with the signer the app's official source publishes.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ConfidenceCard(confidence: RemovalConfidence) {
    val color = when {
        confidence.score >= 80 -> MaterialTheme.colorScheme.primary
        confidence.score >= 60 -> MaterialTheme.colorScheme.secondary
        confidence.score >= 40 -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.error
    }
    WardenCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${confidence.score}", style = MaterialTheme.typography.headlineMedium, color = color)
            Text(" / 100", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Pill(confidence.label, color)
        }
        Text(confidence.summary, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { confidence.score / 100f },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(MaterialTheme.shapes.small),
            color = color,
        )
        Spacer(Modifier.height(10.dp))
        confidence.evidence.forEach { evidence ->
            val (icon, tint) = when (evidence.direction) {
                EvidenceDirection.SUPPORTS -> Icons.Outlined.CheckCircle to MaterialTheme.colorScheme.primary
                EvidenceDirection.CAUTION -> Icons.Outlined.WarningAmber to MaterialTheme.colorScheme.tertiary
                EvidenceDirection.BLOCKS -> Icons.Outlined.Lock to MaterialTheme.colorScheme.error
            }
            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(evidence.factor, style = MaterialTheme.typography.titleSmall)
                    Text(evidence.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (evidence.points != 0) {
                    Text(
                        if (evidence.points > 0) "+${evidence.points}" else evidence.points.toString(),
                        style = MaterialTheme.typography.labelMedium, color = tint,
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(confidence.caveat, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PermissionsCard(dna: PackageDna) {
    WardenCard {
        KeyValue("Requested", dna.requestedPermissions.size.toString())
        KeyValue("Granted", dna.grantedPermissions.toString())
        KeyValue("Dangerous (runtime)", dna.dangerousPermissions.size.toString())
        Spacer(Modifier.height(6.dp))
        if (dna.requestedPermissions.isEmpty()) {
            Text("No permissions are declared in the manifest.", style = MaterialTheme.typography.bodyMedium)
        } else {
            Text("Dangerous permissions", style = MaterialTheme.typography.titleSmall)
            val dangerous = dna.dangerousPermissions.sortedWith(
                compareByDescending<io.github.circuitvortex.nestwarden.core.inspect.PermissionEntry> { it.granted }
                    .thenBy { it.label },
            )
            if (dangerous.isEmpty()) {
                Text("None of the requested permissions have a dangerous protection level.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                dangerous.take(40).forEach { p ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.label, style = MaterialTheme.typography.bodyMedium)
                            Text(p.name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.width(6.dp))
                        Pill(if (p.granted) "granted" else "not granted",
                            if (p.granted) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (dangerous.size > 40) {
                    Text("…and ${dangerous.size - 40} more dangerous permissions.", style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Requested is not the same as granted. Android shows the runtime permissions the user approved; system and signature permissions may never produce a prompt.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CapabilitiesCard(dna: PackageDna) {
    WardenCard {
        dna.capabilities.forEach { cap ->
            val color = when (cap.severity) {
                CapabilitySeverity.SENSITIVE -> MaterialTheme.colorScheme.error
                CapabilitySeverity.ATTENTION -> MaterialTheme.colorScheme.tertiary
                CapabilitySeverity.INFO -> MaterialTheme.colorScheme.primary
            }
            Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Outlined.WarningAmber, null, tint = color, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(cap.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        cap.active?.let {
                            Pill(if (it) "active" else "declared", if (it) color else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Text(cap.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text("These are manifest capabilities. An accessibility or notification listener capability only works after the user grants access in Android Settings.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ComponentsCard(dna: PackageDna, showAllComponents: Boolean, onToggle: () -> Unit) {
    WardenCard {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            dna.componentCount[ComponentKind.ACTIVITY]?.let { Pill("$it activities", MaterialTheme.colorScheme.primary) }
            dna.componentCount[ComponentKind.SERVICE]?.let { Pill("$it services", MaterialTheme.colorScheme.secondary) }
            dna.componentCount[ComponentKind.RECEIVER]?.let { Pill("$it receivers", MaterialTheme.colorScheme.tertiary) }
            dna.componentCount[ComponentKind.PROVIDER]?.let { Pill("$it providers", MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Text("${dna.exportedComponents.size} exported and enabled components",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp))
        val shown = dna.components.sortedWith(
            compareByDescending<io.github.circuitvortex.nestwarden.core.inspect.ComponentEntry> { it.exported && it.enabled }
                .thenBy { it.kind.ordinal }.thenBy { it.name },
        ).take(if (showAllComponents) 250 else 20)
        Spacer(Modifier.height(6.dp))
        shown.forEach { c ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(c.shortName.ifBlank { c.name }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text("${c.kind.label}${c.permission?.let { " · requires ${it.substringAfterLast('.')}" } ?: ""}",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(6.dp))
                if (c.exported) Pill("exported", if (c.enabled) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant)
                if (!c.enabled) Pill("off", MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (dna.components.size > shown.size || showAllComponents) {
            TextButton(onClick = onToggle) {
                Text(if (showAllComponents) "Show fewer components" else "Show more (${dna.components.size - shown.size} more)")
            }
        }
        if (dna.exportedComponents.any { it.kind == ComponentKind.PROVIDER }) {
            Text("An exported provider is reachable by other apps if it has no permission; providers usually guard access with read/write permissions.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DependenciesCard(app: AppPackage, nav: Nav) {
    WardenCard {
        if (app.classification.dependencies.isEmpty() && app.classification.neededBy.isEmpty()) {
            Text("No declared dependency is recorded for this package.", style = MaterialTheme.typography.bodyMedium)
            Text("Absence of a detected dependency does not mean removal is guaranteed safe: Android and OEM firmware can have links apps cannot see.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp))
        } else {
            if (app.classification.dependencies.isNotEmpty()) {
                KeyValue("Depends on", app.classification.dependencies.joinToString("\n"))
            }
            if (app.classification.neededBy.isNotEmpty()) {
                KeyValue("May be needed by", app.classification.neededBy.joinToString("\n"))
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { nav.go(Routes.graph(app.packageName)) }, modifier = Modifier.fillMaxWidth()) {
            Text("Open dependency graph")
        }
        Text("The graph also shows shared UIDs and duplicate app groups found on this phone.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp))
    }
}

private fun date(time: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(time))

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> "%.1f GB".format(bytes / 1_000_000_000.0)
    bytes >= 1_000_000 -> "%.0f MB".format(bytes / 1_000_000.0)
    bytes >= 1_000 -> "%.0f KB".format(bytes / 1_000.0)
    else -> "$bytes B"
}
