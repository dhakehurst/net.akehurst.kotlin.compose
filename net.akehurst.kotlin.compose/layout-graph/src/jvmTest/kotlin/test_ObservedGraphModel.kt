package net.akehurst.kotlin.compose.layout.graph

import androidx.compose.runtime.snapshots.Snapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * The graph model holds Compose state: reading a graph and then changing it (in it or in a graph below it) is a
 * change Compose sees, which is what makes [CompoundGraphLayoutView] lay the graph out again by itself.
 */
class test_ObservedGraphModel {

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

    private fun graph(): GraphLayoutCompoundGraph {
        val root = GraphLayoutCompoundGraph("root")
        listOf("a", "b", "c").forEach { root.nodes[it] = GraphLayoutCompoundNode(it) }
        root.edges["a-b"] = GraphLayoutCompoundEdge("a-b", "a", "b")
        root.nodes["box"] = GraphLayoutCompoundNode("box")
        root.children["box"] = GraphLayoutCompoundGraph("box", nodes = mapOf("x" to GraphLayoutCompoundNode("x")))
        return root
    }

    @Test
    fun maps_keep_insertion_order() {
        val g = GraphLayoutCompoundGraph("root")
        val ids = listOf("z", "m", "a", "q", "b", "y", "c", "x", "n1", "n10", "n2")
        ids.forEach { g.nodes[it] = GraphLayoutCompoundNode(it) }
        assertEquals(ids, g.nodes.keys.toList())
        assertEquals(ids, g.nodes.values.map { it.id })
        assertEquals(ids, g.frozenCopy().nodes.keys.toList())
        val given = linkedMapOf("k" to GraphLayoutCompoundNode("k"), "b" to GraphLayoutCompoundNode("b"))
        assertEquals(listOf("k", "b"), GraphLayoutCompoundGraph("g", nodes = given).nodes.keys.toList())
    }

    @Test
    fun every_kind_of_change_is_seen() {
        val changes: List<Pair<String, (GraphLayoutCompoundGraph) -> Unit>> = listOf(
            "put node" to { g -> g.nodes["d"] = GraphLayoutCompoundNode("d") },
            "replace node" to { g -> g.nodes["a"] = GraphLayoutCompoundNode("a", widthHint = 50.0) },
            "remove edge" to { g -> g.edges.remove("a-b") },
            "putAll" to { g -> g.edges.putAll(mapOf("b-c" to GraphLayoutCompoundEdge("b-c", "b", "c"))) },
            "clear edges" to { g -> g.edges.clear() },
            "remove through keys" to { g -> g.nodes.keys.remove("c") },
            "remove through values iterator" to { g ->
                val it = g.nodes.values.iterator()
                it.next(); it.remove()
            },
            "entry setValue" to { g -> g.nodes.entries.first().setValue(GraphLayoutCompoundNode("a", heightHint = 9.0)) },
            "collapse child" to { g -> g.children.getValue("box").isCollapsed = true },
            "node in child" to { g -> g.children.getValue("box").nodes["y"] = GraphLayoutCompoundNode("y") },
            "remove child" to { g -> g.children.remove("box") },
        )
        changes.forEach { (name, change) ->
            val g = graph()
            assertTrue(writeIsSeen({ g.frozenCopy() }, { change(g) }), "not seen: $name")
        }
    }

    /**
     * Building or changing a graph reads no state, so a composition that builds one (for example a new graph in
     * each composition) does not depend on what it writes, which would make it run again for ever.
     */
    @Test
    fun building_and_changing_a_graph_reads_nothing() {
        val reads = mutableListOf<Any>()
        val snapshot = Snapshot.takeMutableSnapshot(readObserver = { reads.add(it) })
        try {
            snapshot.enter {
                val g = graph()
                g.nodes["d"] = GraphLayoutCompoundNode("d")
                g.edges.remove("a-b")
                g.children.getValue("box").isCollapsed = true
                assertEquals(graph().also { it.nodes["d"] = GraphLayoutCompoundNode("d") }.nodes, g.nodes)
                assertNotEquals(graph(), g)
                g.hashCode()
            }
        } finally {
            snapshot.dispose()
        }
        // getValue("box") above reads the children map; nothing else is read.
        assertEquals(1, reads.size, "reads: $reads")
    }

    @Test
    fun removing_a_missing_key_is_not_a_change() {
        val g = graph()
        assertFalse(writeIsSeen({ g.frozenCopy() }, { g.nodes.remove("missing") }))
    }

    @Test
    fun collapsing_to_the_same_state_is_not_a_change() {
        val g = graph()
        assertFalse(writeIsSeen({ g.frozenCopy() }, { g.children.getValue("box").isCollapsed = false }))
    }

    @Test
    fun same_layout_compares_order_and_contents_at_every_level() {
        val g = graph()
        assertTrue(g.sameLayoutAs(g.frozenCopy()))
        val changedDeep = g.frozenCopy().also { it.children.getValue("box").nodes["y"] = GraphLayoutCompoundNode("y") }
        assertFalse(g.sameLayoutAs(changedDeep))
        val replacedNode = g.frozenCopy().also { it.nodes["a"] = GraphLayoutCompoundNode("a", widthHint = 5.0) }
        assertFalse(g.sameLayoutAs(replacedNode))
        val collapsed = g.frozenCopy().also { it.children.getValue("box").isCollapsed = true }
        assertFalse(g.sameLayoutAs(collapsed))
    }

    @Test
    fun frozen_copy_does_not_follow_later_changes() {
        val g = graph()
        val copy = g.frozenCopy()
        assertEquals(g, copy)
        assertTrue(g.sameLayoutAs(copy))
        g.nodes["d"] = GraphLayoutCompoundNode("d")
        g.children.getValue("box").isCollapsed = true
        assertFalse(copy.nodes.containsKey("d"))
        assertFalse(copy.children.getValue("box").isCollapsed)
        assertNotEquals(g, copy)
    }

    @Test
    fun equal_graphs_in_another_order_are_equal_but_not_laid_out_the_same() {
        val ab = GraphLayoutCompoundGraph("g", nodes = linkedMapOf("a" to GraphLayoutCompoundNode("a"), "b" to GraphLayoutCompoundNode("b")))
        val ba = GraphLayoutCompoundGraph("g", nodes = linkedMapOf("b" to GraphLayoutCompoundNode("b"), "a" to GraphLayoutCompoundNode("a")))
        assertEquals(ab, ba)
        assertEquals(ab.hashCode(), ba.hashCode())
        assertFalse(ab.sameLayoutAs(ba))
    }

    @Test
    fun toggleCollapsed_is_seen() {
        val state = GraphLayoutCompoundGraphState(id = "s", root = graph())
        assertTrue(writeIsSeen({ state.root.frozenCopy() }, { state.toggleCollapsed("box") }))
        assertTrue(state.root.children.getValue("box").isCollapsed)
    }
}
