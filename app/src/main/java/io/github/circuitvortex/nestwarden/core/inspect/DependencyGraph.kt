package io.github.circuitvortex.nestwarden.core.inspect

import io.github.circuitvortex.nestwarden.core.model.AppPackage
import io.github.circuitvortex.nestwarden.core.model.Risk

enum class DependencyKind(val label: String) {
    DEPENDS_ON("depends on"),
    NEEDED_BY("needed by"),
    SHARED_UID("shares a UID with"),
    DUPLICATE("same job as"),
}

data class DependencyNode(
    val packageName: String,
    val label: String,
    val installed: Boolean,
    val risk: Risk?,
    val relation: DependencyKind,
)

/** from -> to means "from depends on / relates to to" according to [kind]. */
data class DependencyEdge(
    val from: String,
    val to: String,
    val kind: DependencyKind,
    val evidence: String,
)

data class DependencyGraph(
    val center: String,
    val nodes: List<DependencyNode>,
    val edges: List<DependencyEdge>,
    val unknownPackages: List<String>,
    val truncated: Int,
) {
    val installedNeighbors get() = nodes.filter { it.installed }
    val unknownNeighbors get() = nodes.filterNot { it.installed }
}

/**
 * Builds the one-hop neighborhood of a package from NestWarden's database plus facts that are visible on the device
 * (shared UIDs, duplicate app groups). It does not infer dependencies from package-name similarity.
 */
object DependencyGraphBuilder {

    fun build(center: AppPackage, apps: List<AppPackage>, maxNeighbors: Int = 16): DependencyGraph {
        val byName = apps.associateBy { it.packageName }
        val nodes = LinkedHashMap<String, DependencyNode>()
        val edges = mutableListOf<DependencyEdge>()
        val unknown = linkedSetOf<String>()

        fun add(pkg: String, relation: DependencyKind, evidence: String, edgeFrom: String, edgeTo: String) {
            if (pkg == center.packageName) return
            val installed = byName[pkg]
            nodes.putIfAbsent(pkg, DependencyNode(
                packageName = pkg,
                label = installed?.label ?: pkg,
                installed = installed != null,
                risk = installed?.risk,
                relation = relation,
            ))
            edges += DependencyEdge(edgeFrom, edgeTo, relation, evidence)
            if (installed == null) unknown += pkg
        }

        center.classification.dependencies.distinct().forEach { dep ->
            add(dep, DependencyKind.DEPENDS_ON, "NestWarden database: ${center.label} declares a dependency on $dep.",
                center.packageName, dep)
        }
        center.classification.neededBy.distinct().forEach { user ->
            add(user, DependencyKind.NEEDED_BY, "NestWarden database: $user may need ${center.label}.",
                user, center.packageName)
        }
        center.facts.sharedUserId?.let { uid ->
            apps.asSequence()
                .filter { it.packageName != center.packageName && it.facts.sharedUserId == uid }
                .take(6)
                .forEach { peer ->
                    add(peer.packageName, DependencyKind.SHARED_UID, "Both run as shared user $uid.",
                        center.packageName, peer.packageName)
                }
        }
        center.duplicateGroup?.let { group ->
            apps.asSequence()
                .filter { it.packageName != center.packageName && it.duplicateGroup == group }
                .take(6)
                .forEach { peer ->
                    add(peer.packageName, DependencyKind.DUPLICATE, "Both are installed as \"$group\".",
                        center.packageName, peer.packageName)
                }
        }

        val limited = nodes.values.toList().take(maxNeighbors)
        val kept = limited.map { it.packageName }.toSet()
        return DependencyGraph(
            center = center.packageName,
            nodes = limited,
            edges = edges.filter { it.from == center.packageName && it.to in kept || it.to == center.packageName && it.from in kept },
            unknownPackages = unknown.sorted(),
            truncated = (nodes.size - kept.size).coerceAtLeast(0),
        )
    }
}
