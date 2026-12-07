package net.akehurst.kotlin.compose.layout.graph

import java.io.File
import java.lang.management.ManagementFactory
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Implementation Plan step 7: layout time and memory for representative graph sizes.
 *
 * Each size is laid out once to warm up and then [RUNS] times; the median time and the bytes allocated by one
 * layout are written to `.gradle-build/layout-graph/performance-baseline.md`. The recorded baseline is in
 * 5_Documentation/graph-layout/Performance-Baseline.md; compare a new run with it after a change to the
 * layout. The test fails only when a layout takes far longer than the baseline ([LIMIT_SECONDS]), which
 * catches a large slow-down without failing on a slower machine.
 */
class test_PerformanceBaseline {

    private companion object {
        const val RUNS = 3
        val LIMIT_SECONDS = mapOf(25 to 10.0, 50 to 20.0, 100 to 40.0, 200 to 80.0)
    }

    /** [classes] classes in [packages] packages (containers), each with [edgesPerClass] edges to random classes. */
    private fun graph(packages: Int, classes: Int, edgesPerClass: Int, routing: EdgeRouting): GraphLayoutCompoundGraphState {
        val rnd = Random(1)
        val root = GraphLayoutCompoundGraph("root")
        val pkgOf = mutableMapOf<String, String>()
        (0 until packages).forEach { p ->
            root.nodes["P$p"] = GraphLayoutCompoundNode("P$p")
            root.children["P$p"] = GraphLayoutCompoundGraph("P$p")
        }
        (0 until classes).forEach { c ->
            val p = "P${c % packages}"
            root.children.getValue(p).nodes["C$c"] = GraphLayoutCompoundNode("C$c", widthHint = 160.0, heightHint = 80.0)
            pkgOf["C$c"] = p
        }
        var n = 0
        (0 until classes).forEach { c ->
            repeat(edgesPerClass) {
                val t = rnd.nextInt(classes)
                if (t != c) {
                    val s = "C$c"
                    val d = "C$t"
                    val owner = if (pkgOf[s] == pkgOf[d]) root.children.getValue(pkgOf.getValue(s)) else root
                    val id = "E${n++}"
                    owner.edges[id] = GraphLayoutCompoundEdge(id, s, d)
                }
            }
        }
        return GraphLayoutCompoundGraphState(id = "s", routing = routing, root = root)
    }

    private val threadBean = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean

    @Test
    fun layout_time_and_memory() {
        val rows = mutableListOf<String>()
        for (routing in listOf(EdgeRouting.RECTILINEAR, EdgeRouting.BUS)) {
            for (classes in LIMIT_SECONDS.keys) {
                val state = graph(10, classes, 3, routing)
                val edges = state.root.edges.size + state.root.children.values.sumOf { it.edges.size }
                CompoundLayoutEngine().layout(state) // warm up
                val times = (1..RUNS).map {
                    val start = System.nanoTime()
                    CompoundLayoutEngine().layout(state)
                    (System.nanoTime() - start) / 1e9
                }.sorted()
                val allocatedBefore = threadBean.getThreadAllocatedBytes(Thread.currentThread().id)
                CompoundLayoutEngine().layout(state)
                val allocatedMb = (threadBean.getThreadAllocatedBytes(Thread.currentThread().id) - allocatedBefore) / 1e6
                val median = times[times.size / 2]
                rows += "| $routing | 10 | $classes | $edges | ${"%.3f".format(median)} | ${"%.0f".format(allocatedMb)} |"
                assertTrue(median < LIMIT_SECONDS.getValue(classes), "$routing, $classes classes: ${median}s is far over the baseline")
            }
        }
        val table = listOf(
            "| Routing | Packages | Classes | Edges | Median time (s) | Allocated per layout (MB) |",
            "|---|---|---|---|---|---|"
        ) + rows
        println(table.joinToString("\n"))
        File("../.gradle-build/layout-graph").mkdirs()
        File("../.gradle-build/layout-graph/performance-baseline.md").writeText(table.joinToString("\n") + "\n")
    }
}
