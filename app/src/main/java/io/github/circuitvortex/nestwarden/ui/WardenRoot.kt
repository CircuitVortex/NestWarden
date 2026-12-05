package io.github.circuitvortex.nestwarden.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.circuitvortex.nestwarden.core.optimize.OptimizationSection
import io.github.circuitvortex.nestwarden.core.plan.DebloatLevel
import io.github.circuitvortex.nestwarden.ui.screens.AppDetailScreen
import io.github.circuitvortex.nestwarden.ui.screens.AiPlanScreen
import io.github.circuitvortex.nestwarden.ui.screens.AppsScreen
import io.github.circuitvortex.nestwarden.ui.screens.BatchScreen
import io.github.circuitvortex.nestwarden.ui.screens.CustomizeScreen
import io.github.circuitvortex.nestwarden.ui.screens.DebloatScreen
import io.github.circuitvortex.nestwarden.ui.screens.DeviceScreen
import io.github.circuitvortex.nestwarden.ui.screens.HealthScreen
import io.github.circuitvortex.nestwarden.ui.screens.HomeScreen
import io.github.circuitvortex.nestwarden.ui.screens.OptimizeScreen
import io.github.circuitvortex.nestwarden.ui.screens.PackageGraphScreen
import io.github.circuitvortex.nestwarden.ui.screens.OptimizeSectionScreen
import io.github.circuitvortex.nestwarden.ui.screens.RestoreScreen
import io.github.circuitvortex.nestwarden.ui.screens.ReviewScreen
import io.github.circuitvortex.nestwarden.ui.screens.SettingsScreen
import io.github.circuitvortex.nestwarden.ui.screens.SetupScreen
import io.github.circuitvortex.nestwarden.ui.screens.ThreatScreen

object Routes {
    const val HOME = "home"
    const val DEBLOAT = "debloat"
    const val APPS = "apps"
    const val OPTIMIZE = "optimize"
    const val RESTORE = "restore"
    const val CUSTOMIZE = "customize/{level}"
    const val REVIEW = "review"
    const val APP = "app/{pkg}"
    const val SECTION = "section/{name}"
    const val BATCH = "batch/{id}"
    const val SETUP = "setup"
    const val SETTINGS = "settings"
    const val DEVICE = "device"
    const val COMPAT = "compat"
    const val DUPLICATES = "duplicates"
    const val GUARD = "guard"
    const val HEALTH = "health"
    const val AI = "ai"
    const val GRAPH = "graph/{pkg}"

    fun customize(level: DebloatLevel) = "customize/${level.number}"
    fun app(pkg: String) = "app/$pkg"
    fun graph(pkg: String) = "graph/$pkg"
    fun section(s: OptimizationSection) = "section/${s.name}"
    fun batch(id: String) = "batch/$id"
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab(Routes.HOME, "Home", Icons.Outlined.Dashboard),
    Tab(Routes.DEBLOAT, "Debloat", Icons.Outlined.ContentCut),
    Tab(Routes.APPS, "Packages", Icons.Outlined.Apps),
    Tab(Routes.GUARD, "Guard", Icons.Outlined.Shield),
    Tab(Routes.RESTORE, "Restore", Icons.Outlined.History),
)

/** Navigation helpers handed to every screen. */
class Nav(private val controller: NavHostController) {
    fun go(route: String) = controller.navigate(route) { launchSingleTop = true }
    fun back() { controller.popBackStack() }
    fun tab(route: String) = controller.navigate(route) {
        popUpTo(controller.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
fun WardenRoot(vm: AppViewModel) {
    val controller = rememberNavController()
    val nav = remember(controller) { Nav(controller) }
    val snackbar = remember { SnackbarHostState() }
    val entry by controller.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val optimizeVm: OptimizeViewModel = viewModel()
    val access by vm.access.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    // Usage access granted in Settings while NestWarden was in the background: rescan to load usage data.
    var hadUsageAccess by remember { mutableStateOf(access.usageAccess) }
    LaunchedEffect(access.usageAccess) {
        if (access.usageAccess && !hadUsageAccess) vm.rescan()
        hadUsageAccess = access.usageAccess
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (tabs.any { it.route == route }) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    tabs.forEach { t ->
                        NavigationBarItem(
                            selected = route == t.route,
                            onClick = { nav.tab(t.route) },
                            icon = { Icon(t.icon, null) },
                            label = { Text(t.label) },
                            modifier = Modifier.testTag("tab_${t.route}"),
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                }
            }
        },
    ) { padding: PaddingValues ->
        val bottomPadding = PaddingValues(bottom = padding.calculateBottomPadding())
        // Wide screens (tablets, TVs): keep the phone layout readable instead of stretching it edge to edge.
        Box(Modifier.fillMaxSize().padding(bottomPadding).consumeWindowInsets(bottomPadding), contentAlignment = Alignment.TopCenter) {
            NavHost(controller, startDestination = Routes.HOME, modifier = Modifier.widthIn(max = 840.dp)) {
                composable(Routes.HOME) { HomeScreen(vm, nav) }
                composable(Routes.DEBLOAT) { DebloatScreen(vm, nav) }
                composable(Routes.APPS) { AppsScreen(vm, nav) }
                composable(Routes.OPTIMIZE) { OptimizeScreen(vm, optimizeVm, nav) }
                composable(Routes.GUARD) { ThreatScreen() }
                composable(Routes.HEALTH) { HealthScreen(nav) }
                composable(Routes.AI) { AiPlanScreen(vm, nav) }
                composable(Routes.RESTORE) { RestoreScreen(vm, nav) }
                composable(Routes.CUSTOMIZE, arguments = listOf(navArgument("level") { type = NavType.IntType })) {
                    CustomizeScreen(vm, nav, DebloatLevel.of(it.arguments?.getInt("level") ?: 2))
                }
                composable(Routes.REVIEW) { ReviewScreen(vm, nav) }
                composable(Routes.APP, arguments = listOf(navArgument("pkg") { type = NavType.StringType })) {
                    AppDetailScreen(vm, nav, it.arguments?.getString("pkg").orEmpty())
                }
                composable(Routes.GRAPH, arguments = listOf(navArgument("pkg") { type = NavType.StringType })) {
                    PackageGraphScreen(vm, nav, it.arguments?.getString("pkg").orEmpty())
                }
                composable(Routes.SECTION, arguments = listOf(navArgument("name") { type = NavType.StringType })) {
                    val s = runCatching { OptimizationSection.valueOf(it.arguments?.getString("name").orEmpty()) }
                        .getOrDefault(OptimizationSection.ANIMATIONS)
                    OptimizeSectionScreen(vm, optimizeVm, nav, s)
                }
                composable(Routes.BATCH, arguments = listOf(navArgument("id") { type = NavType.StringType })) {
                    BatchScreen(vm, nav, it.arguments?.getString("id").orEmpty())
                }
                composable(Routes.SETUP) { SetupScreen(vm, nav) }
                composable(Routes.SETTINGS) { SettingsScreen(vm, nav) }
                composable(Routes.DEVICE) { DeviceScreen(vm, nav) }
                composable(Routes.COMPAT) { io.github.circuitvortex.nestwarden.ui.screens.CompatibilityScreen(vm, nav) }
                composable(Routes.DUPLICATES) { io.github.circuitvortex.nestwarden.ui.screens.DuplicatesScreen(vm, nav) }
            }
        }
    }
}
