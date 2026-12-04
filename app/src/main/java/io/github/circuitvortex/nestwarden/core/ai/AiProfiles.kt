package io.github.circuitvortex.nestwarden.core.ai

import io.github.circuitvortex.nestwarden.core.device.DeviceInfo
import io.github.circuitvortex.nestwarden.core.model.AppPackage
import io.github.circuitvortex.nestwarden.core.model.Risk
import io.github.circuitvortex.nestwarden.core.optimize.AnimationState
import kotlin.math.roundToInt

enum class AiMode(val level: Int, val label: String, val blurb: String) {
    MINIMAL(1, "Minimal", "Only obvious bloat: promoted, carrier and preload apps plus ad/tip services. Nothing you might notice is touched."),
    BALANCED(2, "Balanced", "Debloat's default: clear extras, diagnostics and data collection, but keep manufacturer and Google ecosystems."),
    AGGRESSIVE(3, "Aggressive", "Go further: Google apps you do not need, optional system parts, ecosystem extras you never use. Expect lost features."),
    EXTREME(4, "Extreme", "Every selectable package is on the table. Maximum cleanup and maximum risk: read every warning in review."),
}

enum class AiSection { DEBLOAT, OPTIMIZE }

const val DEBLOAT_HEADER = "NESTWARDEN-DEBLOAT v1"
const val OPTIMIZE_HEADER = "NESTWARDEN-OPTIMIZE v1"

/**
 * Builds the pure-text brief the user copies to any AI, and parses the answer back.
 * No networking: the text always travels through the user's clipboard.
 */
object AiProfiles {

    fun debloatBrief(device: DeviceInfo?, apps: List<AppPackage>, mode: AiMode, now: Long = System.currentTimeMillis()): String = buildString {
        appendLine("You are planning a safe Android debloat for me. You do not have the phone; I will import your answer into NestWarden, review it, and apply it with Shizuku.")
        appendLine()
        appendHeader(device)
        appendLine()
        appendLine("GOAL: LEVEL ${mode.level} — ${mode.label.uppercase()} cleanup. ${mode.blurb}")
        appendLine()
        appendLine("LEVELS (match the level I selected)")
        appendLine("- L1 Minimal: only promoted/carrier/third-party preload apps and ad/tip/promotion services.")
        appendLine("- L2 Balanced: L1 plus diagnostics, telemetry, data collection and optional manufacturer apps; keep ecosystems working.")
        appendLine("- L3 Aggressive: L2 plus unneeded Google apps, optional system components and ecosystem parts the user does not use.")
        appendLine("- L4 Extreme: every package that is optional, including risky ones. Never essentials.")
        appendLine()
        appendLine("RULES")
        appendLine("- Only use package names from the list below. Never invent or guess a package.")
        appendLine("- Never suggest packages marked LOCKED or not installed; they are not listed.")
        appendLine("- Keep anything needed for calls, SMS, emergency services, system UI, launcher, keyboard, settings, SIM/telephony, package installer and security updates.")
        appendLine("- Prefer disabling optional OEM/carrier/Google extras, ads, telemetry, duplicate apps and unused preloads.")
        appendLine("- If unsure, keep it. Losing a feature must be worth it.")
        appendLine("- Stay inside the selected level. Do not add aggressive removals to Minimal.")
        appendLine()
        appendLine("PACKAGES (one per line: package | name | risk | debloat level 1-4 | system/user | last used | source)")
        apps.filter { it.facts.installedForUser && !it.isLocked }
            .sortedWith(compareBy({ it.risk.ordinal }, { it.label.lowercase() }))
            .take(600)
            .forEach { a ->
                val system = if (a.facts.isSystem) "system" else "user"
                val used = a.lastUsed?.let { d ->
                    val days = ((now - d) / 86_400_000L).coerceAtLeast(0)
                    if (days == 0L) "today" else "${days}d ago"
                } ?: "never"
                val level = a.classification.level?.toString() ?: "-"
                appendLine("${a.packageName} | ${a.label.take(40)} | ${a.risk.name} | $level | $system | $used | ${a.classification.source.name}")
            }
        appendLine()
        appendLine("OUTPUT CONTRACT — answer with ONE plain-text block, no markdown, no explanation outside it:")
        appendLine(DEBLOAT_HEADER)
        appendLine("MODE: ${mode.label.lowercase()}")
        appendLine("REMOVE <package>")
        appendLine("REMOVE <package>")
        appendLine("END")
        appendLine("One REMOVE line per package you want gone. Everything you do not list stays installed. Add KEEP <package> only for packages you explicitly considered and kept; it is optional.")
    }

    fun optimizeBrief(
        device: DeviceInfo?,
        apps: List<AppPackage>,
        animations: AnimationState?,
        mode: AiMode,
        now: Long = System.currentTimeMillis(),
    ): String = buildString {
        appendLine("You are planning Android performance and battery optimizations for me. You do not have the phone; I will import your answer into NestWarden, review it, and apply it with Shizuku.")
        appendLine()
        appendHeader(device)
        if (animations != null) {
            appendLine("Current animation scales: window ${animations.window}×, transition ${animations.transition}×, animator ${animations.animator}×")
        }
        appendLine()
        appendLine("GOAL: LEVEL ${mode.level} — ${mode.label.uppercase()} optimization. ${mode.blurb}")
        appendLine()
        appendLine("ALLOWED COMMANDS — use only these, one per line:")
        appendLine("ANIMATIONS <0|0.5|1>          system-wide animation scale")
        appendLine("BLUR <off|on>                 disable window blur")
        appendLine("CONTRAST <on|off>             high-contrast text")
        appendLine("RESTRICT_BACKGROUND <package> stop an app running in the background")
        appendLine("ALLOW_BACKGROUND <package>    undo a background restriction")
        appendLine("NOTIFICATIONS_OFF <package>   revoke POST_NOTIFICATIONS (Android 13+)")
        appendLine("REMOVE_EXEMPTION <package>    remove an app from battery optimization whitelist")
        appendLine("TRIM_CACHES                   clear cached files of all apps")
        appendLine("IDLE_MAINT                    run Android's idle storage maintenance")
        appendLine("DEXOPT                        recompile apps in the background")
        appendLine()
        appendLine("RULES")
        appendLine("- Only reference packages from the list below for package commands.")
        appendLine("- Never restrict messaging, calling, alarms, banking, authenticator, accessibility, VPN, keyboard, launcher or system packages.")
        appendLine("- L1 Minimal: 0.5× animations, restrictions only for apps unused 90+ days, nothing else.")
        appendLine("- L2 Balanced: L1 plus notifications off for obvious ad apps and DRM-free battery-exemption cleanup after 60+ days unused.")
        appendLine("- L3 Aggressive: 0.5× animations, restrictions for 30+ days unused, notifications off for ad-heavy apps, battery-exemption removal.")
        appendLine("- L4 Extreme: 0× animations, restrictions for 14+ days unused, aggressive notification and exemption cleanup; still keep critical apps.")
        appendLine("- Do not suggest anything that can brick the phone or break OTA updates.")
        appendLine()
        appendLine("APPS (package | name | last used | notification permission | battery exempt)")
        apps.filter { it.facts.installedForUser && it.facts.enabled && !it.facts.isSystem && !it.isLocked }
            .sortedBy { it.label.lowercase() }
            .take(400)
            .forEach { a ->
                val used = a.lastUsed?.let { d ->
                    val days = ((now - d) / 86_400_000L).coerceAtLeast(0)
                    if (days == 0L) "today" else "${days}d ago"
                } ?: "never"
                appendLine("${a.packageName} | ${a.label.take(40)} | $used")
            }
        appendLine()
        appendLine("OUTPUT CONTRACT — answer with ONE plain-text block, no markdown, no explanation outside it:")
        appendLine(OPTIMIZE_HEADER)
        appendLine("MODE: ${mode.label.lowercase()}")
        appendLine("ANIMATIONS 0.5")
        appendLine("RESTRICT_BACKGROUND com.example.app")
        appendLine("TRIM_CACHES")
        appendLine("END")
        appendLine("Only include commands you actually recommend. Every package command must match a listed package exactly.")
    }

    private fun StringBuilder.appendHeader(device: DeviceInfo?) {
        if (device == null) {
            appendLine("DEVICE: unknown (still scanning)")
            return
        }
        appendLine("DEVICE: ${device.fullName} — ${device.brandName}, Android ${device.androidVersion} (SDK ${device.sdkInt}), ${device.cscCode ?: "no CSC"}, carrier ${device.carrier ?: "unknown"}")
        appendLine("RAM: ${device.totalRamBytes / 1_073_741_824.0.roundToInt()} GB, storage free ${device.storageFreeBytes / 1_073_741_824.0.roundToInt()} GB of ${device.storageTotalBytes / 1_073_741_824.0.roundToInt()} GB")
    }
}

data class AiAction(val kind: String, val packageName: String? = null, val value: String? = null)

data class ParsedAiPlan(
    val section: AiSection,
    val mode: String? = null,
    val remove: List<String> = emptyList(),
    val keep: List<String> = emptyList(),
    val actions: List<AiAction> = emptyList(),
    val ignored: List<String> = emptyList(),
) {
    val isEmpty get() = remove.isEmpty() && actions.isEmpty()
}

object AiParser {

    fun parse(text: String): ParsedAiPlan {
        val lines = text.lineSequence().map { it.trim().removePrefix("- ").trim() }.filter { it.isNotEmpty() }.toList()
        val debloat = lines.any { it.startsWith("NESTWARDEN-DEBLOAT", ignoreCase = true) }
        val optimize = lines.any { it.startsWith("NESTWARDEN-OPTIMIZE", ignoreCase = true) }
        val section = when {
            debloat -> AiSection.DEBLOAT
            optimize -> AiSection.OPTIMIZE
            lines.any { it.contains("REMOVE ", ignoreCase = true) || it.contains("KEEP ", ignoreCase = true) } -> AiSection.DEBLOAT
            else -> AiSection.OPTIMIZE
        }

        val remove = linkedSetOf<String>()
        val keep = linkedSetOf<String>()
        val actions = mutableListOf<AiAction>()
        val ignored = mutableListOf<String>()
        var mode: String? = null

        for (raw in lines) {
            val line = raw.removePrefix("```text").removePrefix("```").removeSuffix("```").trim()
            if (line.isEmpty()) continue
            val upper = line.uppercase()
            if (upper.startsWith("NESTWARDEN-") || upper == "END" || upper == "BEGIN" || upper.startsWith("OUTPUT")) continue
            if (upper.startsWith("MODE:")) { mode = line.substringAfter(':').trim().lowercase(); continue }

            val spaced = line.replaceFirst(Regex("^([A-Z_]+)[:\\s]+"), "$1 ")
            val parts = spaced.split(Regex("\\s+"), limit = 3)
            val verb = parts[0].uppercase().trim()
            when {
                section == AiSection.DEBLOAT && verb == "REMOVE" -> pkg(parts)?.let { remove += it } ?: ignored.add(line)
                section == AiSection.DEBLOAT && verb == "KEEP" -> pkg(parts)?.let { keep += it } ?: ignored.add(line)
                section == AiSection.OPTIMIZE -> {
                    when (verb) {
                        "ANIMATIONS", "BLUR", "CONTRAST" -> {
                            val v = parts.getOrNull(1)?.lowercase()
                            if (v != null) actions += AiAction(verb, value = v) else ignored.add(line)
                        }
                        "TRIM_CACHES", "IDLE_MAINT", "DEXOPT" ->
                            if (parts.size == 1) actions += AiAction(verb) else ignored.add(line)
                        "RESTRICT_BACKGROUND", "ALLOW_BACKGROUND", "NOTIFICATIONS_OFF", "REMOVE_EXEMPTION" -> {
                            val p = pkg(parts)
                            if (p != null) actions += AiAction(verb, packageName = p) else ignored.add(line)
                        }
                        else -> ignored.add(line)
                    }
                }
                else -> ignored.add(line)
            }
        }
        return ParsedAiPlan(section, mode, remove.toList(), keep.toList(), actions, ignored)
    }

    private fun pkg(parts: List<String>): String? {
        val candidate = parts.getOrNull(1)?.trim()?.trim('`', '"', '\'', ',', ';')?.removeSuffix(".") ?: return null
        return candidate.takeIf { Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$").matches(it) }
    }
}
