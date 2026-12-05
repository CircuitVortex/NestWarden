package io.github.circuitvortex.nestwarden

import io.github.circuitvortex.nestwarden.core.inspect.CapabilityEntry
import io.github.circuitvortex.nestwarden.core.inspect.CapabilitySeverity
import io.github.circuitvortex.nestwarden.core.inspect.PackageDna
import io.github.circuitvortex.nestwarden.core.inspect.RemovalConfidenceEvaluator
import io.github.circuitvortex.nestwarden.core.model.AppPackage
import io.github.circuitvortex.nestwarden.core.model.Classification
import io.github.circuitvortex.nestwarden.core.model.PackageFacts
import io.github.circuitvortex.nestwarden.core.model.RecommendedAction
import io.github.circuitvortex.nestwarden.core.model.Risk
import io.github.circuitvortex.nestwarden.core.model.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RemovalConfidenceTest {

    private fun app(
        pkg: String = "com.example.optional",
        system: Boolean = true,
        risk: Risk = Risk.LOW,
        dependencies: List<String> = emptyList(),
        neededBy: List<String> = emptyList(),
        inDatabase: Boolean = true,
        sharedUid: String? = null,
        duplicate: String? = null,
        lastUsed: Long? = null,
    ): AppPackage {
        val facts = PackageFacts(
            packageName = pkg, label = pkg.substringAfterLast('.'), isSystem = system, isUpdatedSystem = false,
            isPersistent = false, sharedUserId = sharedUid, installedForUser = true, enabled = true,
            versionName = "1.0", uid = 10001,
        )
        val classification = Classification(
            source = if (system) Source.OEM else Source.USER,
            risk = risk, level = 2, description = "test", notes = emptyList(), groups = emptySet(),
            warnings = emptyList(), lockedReason = if (risk == Risk.LOCKED) "test lock" else null,
            recommendedAction = RecommendedAction.REVIEW, inDatabase = inDatabase,
            dependencies = dependencies, neededBy = neededBy,
        )
        return AppPackage(facts, classification, lastUsed, duplicate)
    }

    private fun dna(capabilities: List<CapabilityEntry> = emptyList(), targetSdk: Int = 35): PackageDna = PackageDna(
        packageName = "com.example.optional",
        label = "Optional",
        versionName = "1.0",
        versionCode = 1,
        targetSdk = targetSdk,
        minSdk = 28,
        isSystem = true,
        isUpdatedSystem = false,
        isDebuggable = false,
        isTestOnly = false,
        allowBackup = false,
        hasCode = true,
        usesCleartextTraffic = false,
        installerPackage = null,
        initiatingPackage = null,
        originatingPackage = null,
        firstInstallTime = null,
        lastUpdateTime = null,
        apkBytes = 10_000_000,
        dataBytes = 1_000_000,
        cacheBytes = 0,
        signerSha256 = listOf("AA:BB"),
        signerSubject = "CN=Test",
        sharedLibraries = emptyList(),
        processName = null,
        splitCount = 0,
        requestedPermissions = emptyList(),
        components = emptyList(),
        capabilities = capabilities,
        standbyBucket = "Rare",
        batteryExemption = false,
        launcherActivity = null,
        notes = emptyList(),
    )

    @Test fun lockedPackageCannotBeRemoved() {
        val result = RemovalConfidenceEvaluator.assess(app(risk = Risk.LOCKED), dna())
        assertEquals(0, result.score)
        assertEquals("Protected", result.label)
        assertTrue(result.evidence.any { it.factor == "Protected" })
    }

    @Test fun safeUserAppScoresHigherThanRiskySystemApp() {
        val safe = RemovalConfidenceEvaluator.assess(app(system = false, risk = Risk.SAFE), dna())
        val risky = RemovalConfidenceEvaluator.assess(app(system = true, risk = Risk.HIGH), dna())
        assertTrue("safe=${safe.score} risky=${risky.score}", safe.score > risky.score)
        assertTrue(safe.score >= 80)
    }

    @Test fun declaredDependentsLowerConfidence() {
        val plain = RemovalConfidenceEvaluator.assess(app(risk = Risk.MODERATE), dna())
        val needed = RemovalConfidenceEvaluator.assess(app(risk = Risk.MODERATE, neededBy = listOf("com.example.user")), dna())
        assertTrue(needed.score < plain.score)
        assertTrue(needed.evidence.any { it.factor == "Declared dependents" })
    }

    @Test fun privilegedCapabilitiesLowerConfidenceAndAreExplained() {
        val plain = RemovalConfidenceEvaluator.assess(app(risk = Risk.MODERATE), dna())
        val sensitive = RemovalConfidenceEvaluator.assess(
            app(risk = Risk.MODERATE),
            dna(listOf(
                CapabilityEntry("accessibility", "Accessibility service", "reads screen", CapabilitySeverity.SENSITIVE),
                CapabilityEntry("device_admin", "Device administrator", "can wipe", CapabilitySeverity.SENSITIVE),
            )),
        )
        assertTrue(sensitive.score < plain.score)
        assertTrue(sensitive.evidence.any { it.factor == "Accessibility service" })
        assertTrue(sensitive.evidence.any { it.direction == io.github.circuitvortex.nestwarden.core.inspect.EvidenceDirection.CAUTION })
    }

    @Test fun unknownPackageIsNotPresentedAsConfident() {
        val result = RemovalConfidenceEvaluator.assess(app(risk = Risk.UNKNOWN, inDatabase = false), null)
        assertTrue(result.score < 40)
        assertTrue(result.caveat.contains("not a guarantee"))
    }

    @Test fun recentUseIsACaution() {
        val recent = RemovalConfidenceEvaluator.assess(
            app(risk = Risk.LOW, lastUsed = System.currentTimeMillis() - 2L * 24 * 60 * 60 * 1000), dna(),
        )
        val unused = RemovalConfidenceEvaluator.assess(
            app(risk = Risk.LOW, lastUsed = System.currentTimeMillis() - 90L * 24 * 60 * 60 * 1000), dna(),
        )
        assertTrue(recent.score < unused.score)
    }
}
