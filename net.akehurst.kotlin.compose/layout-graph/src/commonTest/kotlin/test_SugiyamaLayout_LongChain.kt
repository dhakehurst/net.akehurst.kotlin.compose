package net.akehurst.kotlin.compose.layout.graph

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A long chain of nodes closed into a cycle: finding the edge to reverse must not overflow the stack
 * (the search used to be recursive, one call per node in the chain).
 */
class test_SugiyamaLayout_LongChain {

    @Test
    fun long_cycle_is_laid_out() {
        val n = 20_000
        val nodes = (0 until n).map { "N$it" }
        val chain = (0 until n - 1).map { SugiyamaEdge("e$it", "N$it", "N${it + 1}") }
        val closing = SugiyamaEdge("back", "N${n - 1}", "N0")
        val d = SugiyamaLayout<String>().layoutGraph(nodes, chain + closing)

        assertEquals(n, d.nodePositions.size)
        // the chain keeps its direction: each node is below the one before it
        for (i in 1 until n) {
            assertTrue(d.nodePositions.getValue("N$i").second > d.nodePositions.getValue("N${i - 1}").second, "N$i is not below N${i - 1}")
        }
        assertTrue(d.edgeRoutes.containsKey(closing), "the closing edge has a route")
    }
}
