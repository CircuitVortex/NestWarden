package io.github.circuitvortex.nestwarden.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.circuitvortex.nestwarden.core.ai.AiMode
import io.github.circuitvortex.nestwarden.core.ai.AiProfiles
import io.github.circuitvortex.nestwarden.core.ai.AiSection
import io.github.circuitvortex.nestwarden.core.ai.ParsedAiPlan
import io.github.circuitvortex.nestwarden.core.ai.AiParser
import io.github.circuitvortex.nestwarden.core.model.AppPackage
import io.github.circuitvortex.nestwarden.core.plan.DebloatLevel
import io.github.circuitvortex.nestwarden.core.plan.Plan
import io.github.circuitvortex.nestwarden.core.plan.PlanBuilder
import io.github.circuitvortex.nestwarden.core.plan.PlannedChange
import io.github.circuitvortex.nestwarden.core.plan.ProfileOptions
import io.github.circuitvortex.nestwarden.core.settings.AppSettings
import io.github.circuitvortex.nestwarden.repository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AiReviewLine(val title: String, val detail: String)

data class AiImport(
    val plan: ParsedAiPlan,
    val accepted: List<AiReviewLine>,
    val skipped: List<AiReviewLine>,
    val note: String? = null,
)

data class AiPlanState(
    val section: AiSection = AiSection.DEBLOAT,
    val mode: AiMode = AiMode.MINIMAL,
    val brief: String = "",
    val imported: AiImport? = null,
    val importError: String? = null,
    val exec: ExecState = ExecState.Idle,
)

class AiPlanViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = application.repository
    private val optimizer = repo.optimizer
    private val settings = repo.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    private val _state = MutableStateFlow(AiPlanState())
    val state: StateFlow<AiPlanState> = _state.asStateFlow()

    fun refresh() {
        val s = _state.value
        val apps = repo.scan.value.apps
        val animations = runCatching { optimizer.animationState() }.getOrNull()
        val brief = when (s.section) {
            AiSection.DEBLOAT -> AiProfiles.debloatBrief(repo.device.value, apps, s.mode)
            AiSection.OPTIMIZE -> AiProfiles.optimizeBrief(repo.device.value, apps, animations, s.mode)
        }
        _state.update { it.copy(brief = brief) }
    }

    fun setSection(section: AiSection) {
        if (_state.value.section == section) return
        _state.update { it.copy(section = section, imported = null, importError = null, exec = ExecState.Idle) }
        refresh()
    }

    fun setMode(mode: AiMode) {
        if (_state.value.mode == mode) return
        _state.update { it.copy(mode = mode, brief = "") }
        refresh()
    }

    fun importText(text: String) {
        val plan = AiParser.parse(text)
        if (plan.isEmpty) {
            _state.update { it.copy(imported = null, importError = "No usable lines found. Paste the full NESTWARDEN-… block from the AI.") }
            return
        }
        if (plan.section != _state.value.section) {
            _state.update { it.copy(imported = null, importError = "That answer is for ${plan.section.name.lowercase()}. Switch the section above and import it there.") }
            return
        }
        val result = when (plan.section) {
            AiSection.DEBLOAT -> validateDebloat(plan)
            AiSection.OPTIMIZE -> validateOptimize(plan)
        }
        _state.update { it.copy(imported = result, importError = null, exec = ExecState.Idle) }
    }

    private fun validateDebloat(plan: ParsedAiPlan): AiImport {
        val used = io.github.circuitvortex.nestwarden.core.settings.SettingsStore.effectiveUsed(
            settings.value,
            repo.database.ecosystems.map { it.key }.toSet(),
        )
        val options = ProfileOptions.defaults(DebloatLevel.CUSTOM, used)
        val apps = repo.scan.value.apps.associateBy { it.packageName }
        val candidates = PlanBuilder.candidates(repo.scan.value.apps, options).associateBy { it.app.packageName }
        val accepted = mutableListOf<AiReviewLine>()
        val skipped = mutableListOf<AiReviewLine>()
        plan.remove.distinct().forEach { pkg ->
            val app = apps[pkg]
            val candidate = candidates[pkg]
            when {
                app == null -> skipped += AiReviewLine("Not installed: $pkg", "not found on this phone")
                app.packageName == getApplication<Application>().packageName -> skipped += AiReviewLine(app.label, "this is NestWarden itself")
                app.isLocked -> skipped += AiReviewLine(app.label, "locked: removing it could break the phone")
                app.status != io.github.circuitvortex.nestwarden.core.model.PackageStatus.ENABLED ->
                    skipped += AiReviewLine(app.label, "already disabled or removed")
                candidate == null -> skipped += AiReviewLine(app.label, "not selectable by any debloat level")
                candidate.keptBecause != null -> skipped += AiReviewLine(app.label, candidate.keptBecause!!.lowercase())
                else -> accepted += AiReviewLine("Remove ${app.label}", pkg)
            }
        }
        return AiImport(plan, accepted, skipped, if (plan.keep.isNotEmpty()) "${plan.keep.size} KEEP lines respected." else null)
    }

    private fun validateOptimize(plan: ParsedAiPlan): AiImport {
        val apps = repo.scan.value.apps.associateBy { it.packageName }
        val accepted = mutableListOf<AiReviewLine>()
        val skipped = mutableListOf<AiReviewLine>()
        plan.actions.forEach { a ->
            when (a.kind) {
                "ANIMATIONS" -> {
                    val v = a.value?.toFloatOrNull()
                    if (v == null || v !in listOf(0f, 0.5f, 1f)) skipped += AiReviewLine("ANIMATIONS ${a.value}", "only 0, 0.5 or 1")
                    else accepted += AiReviewLine("Animation scale → $v×", "system setting")
                }
                "BLUR" -> {
                    if (a.value != "off" && a.value != "on") skipped += AiReviewLine("BLUR ${a.value}", "only off or on")
                    else accepted += AiReviewLine("Window blur → ${a.value}", "system setting")
                }
                "CONTRAST" -> {
                    if (a.value != "on" && a.value != "off") skipped += AiReviewLine("CONTRAST ${a.value}", "only on or off")
                    else accepted += AiReviewLine("High contrast text → ${a.value}", "system setting")
                }
                "TRIM_CACHES" -> accepted += AiReviewLine("Clear cached files", "all apps")
                "IDLE_MAINT" -> accepted += AiReviewLine("Idle storage maintenance", "system job")
                "DEXOPT" -> accepted += AiReviewLine("Compile apps now", "background dexopt")
                else -> {
                    val app = a.packageName?.let { apps[it] }
                    val title = when (a.kind) {
                        "RESTRICT_BACKGROUND" -> "Restrict background"
                        "ALLOW_BACKGROUND" -> "Allow background"
                        "NOTIFICATIONS_OFF" -> "Notifications off"
                        "REMOVE_EXEMPTION" -> "Remove battery exemption"
                        else -> a.kind
                    }
                    when {
                        app == null -> skipped += AiReviewLine("${a.packageName}", "not installed or invalid package")
                        app.isLocked -> skipped += AiReviewLine(app.label, "locked package")
                        app.facts.isSystem -> skipped += AiReviewLine(app.label, "system app: package optimizations are limited to user apps")
                        !app.facts.enabled || !app.facts.installedForUser -> skipped += AiReviewLine(app.label, "not enabled")
                        else -> accepted += AiReviewLine("$title · ${app.label}", app.packageName)
                    }
                }
            }
        }
        return AiImport(plan, accepted, skipped)
    }

    fun buildDebloatPlan(appVm: AppViewModel): Plan? {
        val plan = _state.value.imported?.plan ?: return null
        if (plan.remove.isEmpty()) return null
        val options = ProfileOptions.defaults(DebloatLevel.CUSTOM, appVm.usedEcosystems()).copy(
            method = appVm.settings.value.method,
            fallbackUninstall = appVm.settings.value.fallbackUninstall,
            includeGoogle = true,
        )
        val candidates = PlanBuilder.candidates(appVm.scan.value.apps, options).associateBy { it.app.packageName }
        val selected = plan.remove.distinct().mapNotNull { candidates[it]?.takeIf { c -> c.keptBecause == null }?.app }
        if (selected.isEmpty()) return null
        val title = "AI debloat · ${plan.mode?.replaceFirstChar { it.uppercase() } ?: _state.value.mode.label}"
        val built = PlanBuilder.plan(title, "Imported AI profile", selected, options)
        appVm.review(built)
        return built
    }

    fun startOptimize() {
        val actions = _state.value.imported?.plan?.actions ?: return
        val changes = changesFor(actions)
        if (changes.isEmpty()) return
        val shell = repo.access.shell()
        if (shell == null) {
            _state.update { it.copy(importError = "Shizuku or root is required to apply optimizations.") }
            return
        }
        viewModelScope.launch {
            val plan = Plan("AI optimization", "Imported AI profile", changes)
            val batch = repo.executor.apply(plan, shell) { p -> _state.update { it.copy(exec = ExecState.Running(p)) } }
            _state.update { it.copy(exec = ExecState.Done(batch)) }
            repo.rescan()
        }
    }

    private fun changesFor(actions: List<io.github.circuitvortex.nestwarden.core.ai.AiAction>): List<PlannedChange> {
        val apps = repo.scan.value.apps.associateBy { it.packageName }
        val out = mutableListOf<PlannedChange>()
        actions.forEach { a ->
            when (a.kind) {
                "ANIMATIONS" -> a.value?.toFloatOrNull()?.let { out += optimizer.animationChanges(it) }
                "BLUR" -> out += optimizer.blurChange(a.value == "off")
                "CONTRAST" -> out += optimizer.contrastChange(a.value == "on")
                "TRIM_CACHES" -> out += optimizer.trimCachesChange()
                "IDLE_MAINT" -> out += optimizer.idleMaintenanceChange()
                "DEXOPT" -> out += optimizer.dexoptChange()
                "RESTRICT_BACKGROUND", "ALLOW_BACKGROUND" ->
                    apps[a.packageName]?.let { out += optimizer.backgroundChange(it, a.kind == "RESTRICT_BACKGROUND") }
                "NOTIFICATIONS_OFF" -> apps[a.packageName]?.let { out += optimizer.notificationChange(it) }
                "REMOVE_EXEMPTION" -> apps[a.packageName]?.let { out += optimizer.exemptionChange(it) }
            }
        }
        return out.distinctBy { c -> c.type.name + "|" + (c.params["key"] ?: c.packageName ?: c.label) }
    }

    fun resetExec() {
        _state.update { it.copy(exec = ExecState.Idle) }
    }
}
