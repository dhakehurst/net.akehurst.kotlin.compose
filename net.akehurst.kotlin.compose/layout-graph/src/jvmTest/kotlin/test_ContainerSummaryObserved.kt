package net.akehurst.kotlin.compose.layout.graph

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshots.Snapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * [containerSummary] reads the observed graph model, so a composition (or a derived state) that shows it is told
 * about a later change to the graph and shows the new summary without being asked.
 */
class test_ContainerSummaryObserved {

    /** Whether [write] changes a snapshot state object that [read] read, as Compose decides invalidation. */
    private fun writeIsSeen(read: () -> Unit, write: () -> Unit): Boolean {
        val reads = mutableSetOf<Any>()
        val snapshot = Snapshot.takeSnapshot(readObserver = { reads.add(it) })
        try {
            snapshot.enter(read)
        } finally {
            snapshot.dispose()
        }
        val applied = mutableSetOf<Any>()
        val handle = Snapshot.registerApplyObserver { changed, _ -> applied.addAll(changed) }
        try {
            write()
            Snapshot.sendApplyNotifications()
        } finally {
            handle.dispose()
        }
        return applied.any { it in reads }
    }

    /** root: a, box (container); box: x, inner (container); inner: z; edge a-x crosses box's border. */
    private fun state(): GraphLayoutCompoundGraphState {
        val inner = GraphLayoutCompoundGraph("inner", nodes = mapOf("z" to GraphLayoutCompoundNode("z")))
        val box = GraphLayoutCompoundGraph(
            "box",
            nodes = mapOf("x" to GraphLayoutCompoundNode("x"), "inner" to GraphLayoutCompoundNode("inner")),
            children = mapOf("inner" to inner),
        )
        val root = GraphLayoutCompoundGraph(
            "root",
            nodes = listOf("a", "box").associateWith { GraphLayoutCompoundNode(it) },
            edges = mapOf("a-x" to GraphLayoutCompoundEdge("a-x", "a", "x")),
            children = mapOf("box" to box),
        )
        return GraphLayoutCompoundGraphState(id = "s", root = root)
    }

    @Test
    fun every_change_that_alters_the_summary_is_seen() {
        val changes: List<Pair<String, (GraphLayoutCompoundGraphState) -> Unit>> = listOf(
            "node in container" to { s -> s.root.children.getValue("box").nodes["w"] = GraphLayoutCompoundNode("w") },
            "node in nested container" to { s ->
                s.root.children.getValue("box").children.getValue("inner").nodes["v"] = GraphLayoutCompoundNode("v")
            },
            "edge inside container" to { s -> s.root.children.getValue("box").edges["x-z"] = GraphLayoutCompoundEdge("x-z", "x", "z") },
            "crossing edge added outside the container" to { s -> s.root.edges["z-a"] = GraphLayoutCompoundEdge("z-a", "z", "a") },
            "crossing edge removed" to { s -> s.root.edges.remove("a-x") },
        )
        changes.forEach { (name, change) ->
            val s = state()
            assertTrue(writeIsSeen({ s.containerSummary("box") }, { change(s) }), "not seen: $name")
        }
    }

    @Test
    fun derived_summary_follows_the_graph() {
        val s = state()
        val summary = derivedStateOf { s.containerSummary("box") }
        assertEquals(ContainerSummary(nodeCount = 3, edgeCount = 0, crossingEdgeCount = 1), summary.value)

        s.root.children.getValue("box").nodes["w"] = GraphLayoutCompoundNode("w")
        s.root.edges["w-a"] = GraphLayoutCompoundEdge("w-a", "w", "a")
        Snapshot.sendApplyNotifications()

        assertEquals(ContainerSummary(nodeCount = 4, edgeCount = 0, crossingEdgeCount = 2), summary.value)
    }
}
