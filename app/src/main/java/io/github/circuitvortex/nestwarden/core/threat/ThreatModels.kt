package io.github.circuitvortex.nestwarden.core.threat

/** How serious one signal is. Weights are additive and capped at 100 in the report. */
enum class ThreatSeverity(val label: String, val rank: Int) {
    INFO("INFO", 0),
    LOW("LOW", 1),
    MEDIUM("MEDIUM", 2),
    HIGH("HIGH", 3),
    CRITICAL("CRITICAL", 4),
}

/** One explainable signal found while inspecting an APK. */
data class ThreatFinding(
    val title: String,
    val evidence: String,
    val why: String,
    val severity: ThreatSeverity,
    val weight: Int,
)

/** Result of one static analysis pass. */
data class ThreatReport(
    val label: String,
    val pkg: String,
    val version: String,
    val apkPath: String,
    val sha256: String,
    val certSubject: String,
    val certSha256: String,
    val targetSdk: Int,
    val systemApp: Boolean,
    val debuggable: Boolean,
    val allowBackup: Boolean,
    val classCount: Int,
    val nativeLibs: Int,
    val permissions: List<String>,
    val score: Int,
    val findings: List<ThreatFinding>,
    val notes: List<String> = emptyList(),
) {
    val tier: String
        get() = when {
            score >= 80 -> "CRITICAL"
            score >= 60 -> "HIGH"
            score >= 40 -> "SUSPICIOUS"
            score >= 20 -> "LOW"
            else -> "CLEAN"
        }

    val headline: String get() = "$label — $score/100 $tier"

    fun summary(): String = buildString {
        append(pkg).append('\n')
        append("Version: ").append(version).append('\n')
        append("Target SDK: ").append(targetSdk).append('\n')
        append("Classes: ").append(classCount).append('\n')
        append("Native libs: ").append(nativeLibs).append('\n')
        append("SHA-256: ").append(sha256).append('\n')
        append("Signer: ").append(certSubject.ifBlank { "?" }).append('\n')
        if (certSha256.isNotBlank()) append("Cert SHA-256: ").append(certSha256).append('\n')
        append("Debug build: ").append(if (debuggable) "yes" else "no").append('\n')
        append("Backup allowed: ").append(if (allowBackup) "yes" else "no").append('\n')
        append("Findings: ").append(findings.size)
        notes.forEach { n -> append('\n').append("Note: ").append(n) }
    }
}
