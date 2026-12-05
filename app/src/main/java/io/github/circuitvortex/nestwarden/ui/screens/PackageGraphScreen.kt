package io.github.circuitvortex.nestwarden.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.circuitvortex.nestwarden.core.inspect.DependencyGraph
import io.github.circuitvortex.nestwarden.core.inspect.DependencyGraphBuilder
import io.github.circuitvortex.nestwarden.core.health.HealthAction
import io.github.circuitvortex.nestwarden.ui.AppViewModel
import io.github.circuitvortex.nestwarden.ui.Nav
import io.github.circuitvortex.nestwarden.ui.Routes
import io.github.circuitvortex.nestwarden.ui.components.Banner
import io.github.circuitvortex.nestwarden.ui.components.BannerKind
import io.github.circuitvortex.nestwarden.ui.components.EmptyState
import io.github.circuitvortex.nestwarden.ui.components.KeyValue
import io.github.circuitvortex.nestwarden.ui.components.Pill
import io.github.circuitvortex.nestwarden.ui.components.SectionHeader
import io.github.circuitvortex.nestwarden.ui.components.WardenCard
import io.github.circuitvortex.nestwarden.ui.theme.LocalRiskColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@Composable
fun PackageGraphScreen(vm: AppViewModel, nav: Nav, pkg: String) {
    val scan by vm.scan.collectAsStateWithLifecycle()
    val app = scan.apps.firstOrNull { it.packageName == pkg }
    if (app == null) {
        ScreenScaffold("Dependency graph", nav, "graph") {
            item { EmptyState("Package not installed", "NestWarden only graphs packages that are currently visible on this device.", Icons.Outlined.AccountTree) }
        }
        return
    }
    val graph = remember(app.packageName, scan.apps) { DependencyGraphBuilder.build(app, scan.apps) }
    ScreenScaffold("Dependency graph", nav, "graph", subtitle = app.label) {
        item {
            Banner(
                "Lines are declared relationships from NestWarden's database and facts visible on this phone. " +
                    "They are not a complete runtime dependency map; Android does not expose one to apps.",
                BannerKind.INFO,
            )
        }
        item {
            WardenCard {
                DependencyCanvas(graph)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("You are here", MaterialTheme.colorScheme.primary)
                    Pill("installed", MaterialTheme.colorScheme.secondary)
                    Pill("not installed", MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item { SectionHeader("Relationships") }
        if (graph.edges.isEmpty()) {
            item {
                WardenCard {
                    Text("NestWarden has no recorded relationship for this package. That does not prove it is safe to remove.",
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        items(graph.edges) { edge ->
            val fromLabel = if (edge.from == graph.center) app.label else graph.nodes.firstOrNull { it.packageName == edge.from }?.label ?: edge.from
            val toLabel = if (edge.to == graph.center) app.label else graph.nodes.firstOrNull { it.packageName == edge.to }?.label ?: edge.to
            val other = if (edge.from == graph.center) edge.to else edge.from
            val installed = scan.apps.firstOrNull { it.packageName == other }
            WardenCard(
                onClick = installed?.let { { nav.go(Routes.app(it.packageName)) } },
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("$fromLabel → $toLabel", style = MaterialTheme.typography.titleSmall)
                        Text(edge.kind.label.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary)
                        Text(edge.evidence, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                    }
                    installed?.risk?.let { Pill(it.label, MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
        if (graph.unknownNeighbors.isNotEmpty()) {
            item { SectionHeader("Declared but not installed") }
            item {
                WardenCard {
                    Text("These package names appear in the rules but are not installed for this user. They may be removed for this user, absent on this firmware, or installed for another user.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    graph.unknownNeighbors.forEach { node ->
                        KeyValue(node.label, "not installed")
                    }
                }
            }
        }
        if (graph.truncated > 0) {
            item { Text("${graph.truncated} more related packages are not drawn.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        item {
            Text("NestWarden never claims that a missing dependency means removal is guaranteed safe.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp))
        }
    }
}

@Composable
private fun DependencyCanvas(graph: DependencyGraph) {
    val riskColors = LocalRiskColors.current
    val centerColor = MaterialTheme.colorScheme.primary
    val installedColor = MaterialTheme.colorScheme.secondary
    val missingColor = MaterialTheme.colorScheme.outline
    val labelColor = MaterialTheme.colorScheme.onSurface
    val lineColor = MaterialTheme.colorScheme.outlineVariant
    val density = LocalDensity.current
    val paint = remember {
        android.graphics.Paint().apply {
            isAntiAlias = true
            textAlign = android.graphics.Paint.Align.CENTER
        }
    }
    paint.color = labelColor.toArgb()
    paint.textSize = with(density) { 9.sp.toPx() }

    Box(Modifier.fillMaxWidth().height(330.dp).testTag("dependency_canvas")) {
        Canvas(Modifier.fillMaxWidth().height(330.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = min(size.width, size.height) * 0.34f
            val nodes = graph.nodes
            val positions = nodes.mapIndexed { i, _ ->
                val angle = -PI / 2 + 2 * PI * i / nodes.size.coerceAtLeast(1)
                Offset(
                    center.x + (cos(angle) * radius).toFloat(),
                    center.y + (sin(angle) * radius).toFloat(),
                )
            }
            nodes.forEachIndexed { i, node ->
                drawLine(lineColor, center, positions[i], strokeWidth = 2.dp.toPx())
            }
            drawCircle(centerColor.copy(alpha = 0.20f), radius = 34.dp.toPx(), center = center)
            drawCircle(centerColor, radius = 27.dp.toPx(), center = center)
            drawCircle(Color.White.copy(alpha = 0.9f), radius = 8.dp.toPx(), center = center)
            nodes.forEachIndexed { i, node ->
                val color = if (node.installed) node.risk?.let { riskColors.of(it) } ?: installedColor else missingColor
                drawCircle(color.copy(alpha = 0.22f), radius = 25.dp.toPx(), center = positions[i])
                drawCircle(color, radius = 17.dp.toPx(), center = positions[i])
                val label = node.label.take(16)
                drawContext.canvas.nativeCanvas.drawText(label, positions[i].x, positions[i].y + 38.dp.toPx(), paint)
            }
            if (nodes.isEmpty()) {
                val text = "No related packages found"
                drawContext.canvas.nativeCanvas.drawText(
                    text, center.x, center.y + 62.dp.toPx(), paint.apply { textSize = with(density) { 11.sp.toPx() } },
                )
            }
        }
    }
}
