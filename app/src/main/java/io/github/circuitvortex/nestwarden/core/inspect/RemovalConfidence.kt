package io.github.circuitvortex.nestwarden.core.inspect

import io.github.circuitvortex.nestwarden.core.model.AppPackage
import io.github.circuitvortex.nestwarden.core.model.Risk

enum class EvidenceDirection { SUPPORTS, CAUTION, BLOCKS }

data class ConfidenceEvidence(
    val factor: String,
    val detail: String,
    val direction: EvidenceDirection,
    val points: Int,
)

data class RemovalConfidence(
    val score: Int,
    val label: String,
    val summary: String,
    val evidence: List<ConfidenceEvidence>,
    val caveat: String,
)

/**
 * Explainable "removal confidence" for one package. It combines NestWarden's curated/community risk with facts read
 * from the installed package (declared dependents, privileged components, active capabilities, use, installer).
 *
 * This is deliberately not called "safe to remove": absence of a detected dependency is not proof. The database and
 * Android only expose declared relationships, and an OEM firmware can have invisible links between packages.
 */
object RemovalConfidenceEvaluator {

    fun assess(app: AppPackage, dna: PackageDna?): RemovalConfidence {
        val risk = app.classification.risk
        val evidence = mutableListOf<ConfidenceEvidence>()
        if (risk == Risk.LOCKED) {
            evidence += ConfidenceEvidence(
                "Protected", app.classification.lockedReason ?: "NestWarden never changes this package.", EvidenceDirection.BLOCKS, 100,
            )
            return RemovalConfidence(
                score = 0, label = "Protected",
                summary = "This package is part of Android or this phone's active setup. NestWarden will not change it.",
                evidence = evidence, caveat = caveat(),
            )
        }

        var score = when (risk) {
            Risk.SAFE -> 88
            Risk.LOW -> 74
            Risk.MODERATE -> 52
            Risk.UNKNOWN -> 30
            Risk.HIGH -> 18
            Risk.LOCKED -> 0
        }
        evidence += ConfidenceEvidence(
            "Base risk", "${risk.label}: ${risk.meaning}", if (score >= 60) EvidenceDirection.SUPPORTS else EvidenceDirection.CAUTION, 0,
        )

        if (app.classification.inDatabase) {
            score += 4
            evidence += ConfidenceEvidence(
                "Known software", "NestWarden or the community database describes this package.", EvidenceDirection.SUPPORTS, 4,
            )
        } else {
            score -= 10
            evidence += ConfidenceEvidence(
                "Unknown software", "No database entry describes what this package does.", EvidenceDirection.CAUTION, -10,
            )
        }

        val neededBy = app.classification.neededBy.filter { it != app.packageName }
        if (neededBy.isNotEmpty()) {
            val penalty = (neededBy.size * 6).coerceAtMost(24)
            score -= penalty
            evidence += ConfidenceEvidence(
                "Declared dependents",
                "The database says these packages may need it: ${neededBy.take(5).joinToString()}${if (neededBy.size > 5) "…" else ""}.",
                EvidenceDirection.CAUTION, -penalty,
            )
        }
        if (app.classification.dependencies.isNotEmpty()) {
            evidence += ConfidenceEvidence(
                "Uses other packages",
                "It declares: ${app.classification.dependencies.take(5).joinToString()}${if (app.classification.dependencies.size > 5) "…" else ""}.",
                EvidenceDirection.SUPPORTS, 0,
            )
        }

        val caps = dna?.capabilities.orEmpty()
        fun cap(key: String): CapabilityEntry? = caps.firstOrNull { it.key == key }
        fun penalise(key: String, points: Int, detail: String) {
            if (cap(key) == null) return
            score -= points
            evidence += ConfidenceEvidence(cap(key)!!.title, detail, EvidenceDirection.CAUTION, -points)
        }
        penalise("accessibility", 10, "It declares an accessibility service, which can read the screen and act in other apps.")
        penalise("device_admin", 15, "It declares a device administrator. Active administrators can lock or wipe the phone.")
        penalise("notification_listener", 6, "It can read notifications from every app when access is granted.")
        penalise("vpn", 5, "It declares a VPN service that can route network traffic.")
        penalise("ime", 12, "It declares an input method. Replacing a keyboard can leave a phone hard to unlock.")
        penalise("overlay", 3, "It can draw over other apps.")
        penalise("install_packages", 3, "It can install other APKs.")
        penalise("all_files", 4, "It can access most files in shared storage.")

        app.facts.sharedUserId?.let { uid ->
            if (uid in PRIVILEGED_SHARED_UIDS) {
                score -= 12
                evidence += ConfidenceEvidence(
                    "Privileged shared user", "Runs as $uid with other system packages.", EvidenceDirection.CAUTION, -12,
                )
            }
        }

        if (app.duplicateGroup != null) {
            score += 3
            evidence += ConfidenceEvidence(
                "Duplicate found", "Another installed app does the same job. Check which one holds your data.", EvidenceDirection.SUPPORTS, 3,
            )
        }

        if (!app.facts.isSystem) {
            score += 8
            evidence += ConfidenceEvidence(
                "Not a system app", "It can be installed again normally from its source.", EvidenceDirection.SUPPORTS, 8,
            )
        }

        val lastUsed = app.lastUsed
        if (lastUsed != null && System.currentTimeMillis() - lastUsed < 30L * DAY) {
            score -= 6
            evidence += ConfidenceEvidence(
                "Recently used", "It was opened in the last 30 days.", EvidenceDirection.CAUTION, -6,
            )
        } else if (lastUsed != null) {
            score += 2
            evidence += ConfidenceEvidence(
                "Not recently used", "No launch recorded in the last 30 days.", EvidenceDirection.SUPPORTS, 2,
            )
        }

        if (dna != null) {
            if (dna.signerSha256.isEmpty()) {
                score -= 5
                evidence += ConfidenceEvidence(
                    "Unknown signer", "Android did not report a signing certificate.", EvidenceDirection.CAUTION, -5,
                )
            }
            if (dna.targetSdk in 1 until 28) {
                score -= 3
                evidence += ConfidenceEvidence(
                    "Old target SDK", "Targets API ${dna.targetSdk}; Android runs it with legacy compatibility behavior.",
                    EvidenceDirection.CAUTION, -3,
                )
            }
            if (dna.installerPackage in PARTNER_INSTALLERS || dna.originatingPackage in PARTNER_INSTALLERS) {
                score += 3
                evidence += ConfidenceEvidence(
                    "Partner preload", "Placed by a partner installation service, not chosen from an app store.",
                    EvidenceDirection.SUPPORTS, 3,
                )
            }
        }

        val clamped = score.coerceIn(0, 96)
        val (label, summary) = when {
            clamped >= 80 -> "High confidence" to "The facts NestWarden can see support removing it. Review its dependents first."
            clamped >= 60 -> "Moderate confidence" to "Likely removable, but at least one fact calls for a check."
            clamped >= 40 -> "Review carefully" to "It may carry a feature or capability this phone relies on."
            else -> "High risk" to "Many facts point to essential or deeply connected functionality."
        }
        return RemovalConfidence(
            score = clamped, label = label, summary = summary,
            evidence = evidence.sortedBy { it.direction.ordinal },
            caveat = caveat(),
        )
    }

    private fun caveat() = "Confidence is based on declared components, permissions and known database relationships. " +
        "Android does not expose every runtime dependency, and OEM firmware can link packages in ways apps cannot see. " +
        "A high score is not a guarantee that nothing will break."

    private const val DAY = 24L * 60 * 60 * 1000
    private val PRIVILEGED_SHARED_UIDS = setOf(
        "android.uid.system", "android.uid.phone", "android.uid.systemui", "android.uid.nfc",
        "android.uid.bluetooth", "android.uid.shell", "android.uid.networkstack", "android.uid.se",
    )
    private val PARTNER_INSTALLERS = setOf(
        "com.facebook.system", "com.aura.oobe.samsung", "com.aura.oobe.samsung.gl", "com.ironsource.appcloud.oobe",
        "com.digitalturbine.ignite", "com.dti", "com.miui.msa.global", "com.android.preinstall",
    )
}
