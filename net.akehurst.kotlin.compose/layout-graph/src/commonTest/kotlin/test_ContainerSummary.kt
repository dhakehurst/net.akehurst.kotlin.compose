package net.akehurst.kotlin.compose.layout.graph

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class test_ContainerSummary {

    /**
     * root: a, box (container), b
     * box: x (with port xp), y, inner (container)
     * inner: z
     * edges: x-y and y-z inside box; a-x, b-xp and z-a cross box's border; box-x ends on the container node itself.
     */
    private fun state(): GraphLayoutCompoundGraphState {
        val inner = GraphLayoutCompoundGraph("inner", nodes = mapOf("z" to GraphLayoutCompoundNode("z")))
        val box = GraphLayoutCompoundGraph(
            "box",
            nodes = mapOf(
                "x" to GraphLayoutCompoundNode("x", ports = listOf(GraphLayoutCompoundPort("xp"))),
                "y" to GraphLayoutCompoundNode("y"),
                "inner" to GraphLayoutCompoundNode("inner"),
            ),
            edges = mapOf(
                "x-y" to GraphLayoutCompoundEdge("x-y", "x", "y"),
                "y-z" to GraphLayoutCompoundEdge("y-z", "y", "z"),
            ),
            children = mapOf("inner" to inner),
            isCollapsed = true,
        )
        val root = GraphLayoutCompoundGraph(
            "root",
            nodes = listOf("a", "box", "b").associateWith { GraphLayoutCompoundNode(it) },
            edges = mapOf(
                "a-x" to GraphLayoutCompoundEdge("a-x", "a", "x"),
                "b-xp" to GraphLayoutCompoundEdge("b-xp", "b", "xp"),
                "z-a" to GraphLayoutCompoundEdge("z-a", "z", "a"),
                "box-x" to GraphLayoutCompoundEdge("box-x", "box", "x"),
                "a-b" to GraphLayoutCompoundEdge("a-b", "a", "b"),
            ),
            children = mapOf("box" to box),
        )
        return GraphLayoutCompoundGraphState(id = "s", root = root)
    }

    @Test
    fun counts_nodes_edges_and_crossing_edges_at_every_depth() {
        assertEquals(ContainerSummary(nodeCount = 4, edgeCount = 2, crossingEdgeCount = 4), state().containerSummary("box"))
    }

    @Test
    fun nested_container() {
        assertEquals(ContainerSummary(nodeCount = 1, edgeCount = 0, crossingEdgeCount = 2), state().containerSummary("inner"))
    }

    @Test
    fun unknown_or_leaf_node_has_no_summary() {
        assertNull(state().containerSummary("missing"))
        assertNull(state().containerSummary("a"))
    }

    @Test
    fun follows_changes_to_the_graph() {
        val s = state()
        s.root.children.getValue("box").nodes["w"] = GraphLayoutCompoundNode("w")
        s.root.edges["w-a"] = GraphLayoutCompoundEdge("w-a", "w", "a")
        assertEquals(ContainerSummary(nodeCount = 5, edgeCount = 2, crossingEdgeCount = 5), s.containerSummary("box"))
    }
}
