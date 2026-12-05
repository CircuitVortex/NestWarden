package io.github.circuitvortex.nestwarden

import io.github.circuitvortex.nestwarden.core.inspect.DependencyGraphBuilder
import io.github.circuitvortex.nestwarden.core.inspect.DependencyKind
import io.github.circuitvortex.nestwarden.core.model.AppPackage
import io.github.circuitvortex.nestwarden.core.model.Classification
import io.github.circuitvortex.nestwarden.core.model.PackageFacts
import io.github.circuitvortex.nestwarden.core.model.RecommendedAction
import io.github.circuitvortex.nestwarden.core.model.Risk
import io.github.circuitvortex.nestwarden.core.model.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DependencyGraphTest {

    private fun app(
        pkg: String,
        dependencies: List<String> = emptyList(),
        neededBy: List<String> = emptyList(),
        sharedUid: String? = null,
        duplicate: String? = null,
    ): AppPackage {
        val facts = PackageFacts(
            packageName = pkg, label = pkg.substringAfterLast('.'), isSystem = true, isUpdatedSystem = false,
            isPersistent = false, sharedUserId = sharedUid, installedForUser = true, enabled = true,
            versionName = "1.0", uid = 10000,
        )
        val classification = Classification(
            source = Source.OEM, risk = Risk.MODERATE, level = 2, description = "test", notes = emptyList(),
            groups = emptySet(), warnings = emptyList(), lockedReason = null,
            recommendedAction = RecommendedAction.REVIEW, inDatabase = true,
            dependencies = dependencies, neededBy = neededBy,
        )
        return AppPackage(facts, classification, duplicateGroup = duplicate)
    }

    @Test fun buildsOneHopGraphWithKnownAndMissingPackages() {
        val center = app(
            "com.example.center",
            dependencies = listOf("com.example.dep", "com.example.missing"),
            neededBy = listOf("com.example.user"),
            sharedUid = "android.uid.system",
        )
        val apps = listOf(
            center,
            app("com.example.dep"),
            app("com.example.user"),
            app("com.example.peer", sharedUid = "android.uid.system"),
            app("com.example.dupe", duplicate = "browser"),
        )
        val centerWithGroup = center.copy(duplicateGroup = "browser")
        val graph = DependencyGraphBuilder.build(centerWithGroup, apps)

        assertEquals("com.example.center", graph.center)
        assertTrue(graph.nodes.any { it.packageName == "com.example.dep" && it.installed })
        assertTrue(graph.nodes.any { it.packageName == "com.example.user" && it.installed })
        assertTrue(graph.nodes.any { it.packageName == "com.example.peer" && it.installed })
        assertTrue(graph.nodes.any { it.packageName == "com.example.dupe" && it.installed })
        assertTrue(graph.unknownPackages.contains("com.example.missing"))
        assertFalse(graph.nodes.any { it.packageName == "com.example.center" })

        val kinds = graph.edges.map { it.kind }.toSet()
        assertTrue(kinds.containsAll(setOf(
            DependencyKind.DEPENDS_ON, DependencyKind.NEEDED_BY, DependencyKind.SHARED_UID, DependencyKind.DUPLICATE,
        )))
        val missing = graph.nodes.first { it.packageName == "com.example.missing" }
        assertFalse(missing.installed)
    }

    @Test fun truncationIsReportedInsteadOfDroppedSilently() {
        val deps = (1..10).map { "com.example.dep$it" }
        val center = app("com.example.center", dependencies = deps)
        val graph = DependencyGraphBuilder.build(center, listOf(center), maxNeighbors = 3)
        assertEquals(3, graph.nodes.size)
        assertEquals(7, graph.truncated)
    }

    @Test fun graphWithoutRelationshipsIsEmpty() {
        val center = app("com.example.center")
        val graph = DependencyGraphBuilder.build(center, listOf(center))
        assertTrue(graph.nodes.isEmpty())
        assertTrue(graph.edges.isEmpty())
        assertTrue(graph.unknownPackages.isEmpty())
        assertEquals(0, graph.truncated)
    }
}
