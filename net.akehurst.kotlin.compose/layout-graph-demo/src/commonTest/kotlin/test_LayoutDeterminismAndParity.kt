package net.akehurst.kotlin.compose.layout.graph.demo

import net.akehurst.kotlin.compose.layout.graph.CompoundLayoutEngine
import net.akehurst.kotlin.compose.layout.graph.CompoundLayoutResult
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraph
import net.akehurst.kotlin.compose.layout.graph.EdgeRouting
import net.akehurst.kotlin.compose.layout.graph.toggleCollapsed
import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Implementation Plan step 7: the same input gives the same layout, every time and on every target.
 *
 * This is common test code, so it runs on the JVM, JS and Wasm. The snapshots below were taken on the JVM;
 * the parity test fails on a target whose layout differs from them.
 */
class test_LayoutDeterminismAndParity {

    private val routings = listOf(EdgeRouting.RECTILINEAR, EdgeRouting.DIRECT, EdgeRouting.BUS)

    @Test
    fun repeated_layouts_are_identical() {
        val reused = CompoundLayoutEngine()
        DemoScenarios.all.forEach { scenario ->
            routings.forEach { routing ->
                val state = scenario.toCompoundGraphState().copy(routing = routing)
                val first = CompoundLayoutEngine().layout(state)
                repeat(2) {
                    assertEquals(first, CompoundLayoutEngine().layout(state), "${scenario.id} $routing, new engine")
                    assertEquals(first, reused.layout(state), "${scenario.id} $routing, same engine")
                }
                assertEquals(first, CompoundLayoutEngine().layout(scenario.toCompoundGraphState().copy(routing = routing)), "${scenario.id} $routing, new state")
            }
        }
    }

    @Test
    fun collapsing_and_expanding_again_gives_the_same_layout() {
        DemoScenarios.all.forEach { scenario ->
            val state = scenario.toCompoundGraphState()
            val engine = CompoundLayoutEngine()
            val before = engine.layout(state)
            containerIds(state.root).forEach { id ->
                state.toggleCollapsed(id)
                engine.layout(state)
                state.toggleCollapsed(id)
                assertEquals(before, engine.layout(state), "${scenario.id}: collapse and expand $id")
            }
        }
    }

    @Test
    fun demo_rerun_reports_identical_runs() {
        val status = rerunLayout(DemoScenarios.deepNesting.toCompoundGraphState())
        kotlin.test.assertTrue(status.identical, status.text)
        kotlin.test.assertTrue(status.text.startsWith("5 runs identical"), status.text)
    }

    @Test
    fun layouts_match_the_snapshots_taken_on_the_jvm() {
        parityScenarios.forEach { (scenario, expected) ->
            val actual = snapshot(CompoundLayoutEngine().layout(scenario.toCompoundGraphState()))
            assertEquals(expected.trimIndent(), actual, "layout of ${scenario.id} differs from the JVM snapshot")
        }
    }

    private fun containerIds(graph: GraphLayoutCompoundGraph): List<String> =
        graph.children.keys.sorted().flatMap { listOf(it) + containerIds(graph.children.getValue(it)) }

    /** Positions in hundredths of a dp, as whole numbers, so the text is the same on every target. */
    private fun r(v: Double): Long = (v * 100.0).roundToLong()

    private fun snapshot(result: CompoundLayoutResult): String = buildString {
        result.nodeLayoutsById.keys.sorted().forEach { id ->
            val n = result.nodeLayoutsById.getValue(id)
            appendLine("node $id ${r(n.globalX)} ${r(n.globalY)} ${r(n.width)} ${r(n.height)}${n.borderSide?.let { " $it" } ?: ""}")
        }
        result.edgeRoutesByEdgeId.keys.sorted().forEach { id ->
            appendLine("edge $id " + result.edgeRoutesByEdgeId.getValue(id).joinToString(" ") { "${r(it.x)},${r(it.y)}" })
        }
    }.trimEnd()

    private val parityScenarios by lazy {
        listOf(
            DemoScenarios.umlLikeInheritanceAssociation to SNAPSHOT_UML_LIKE,
            DemoScenarios.stateLikeRegions to SNAPSHOT_STATE_LIKE,
            DemoScenarios.deepNesting to SNAPSHOT_DEEP_NESTING,
            DemoScenarios.collapsedContainerExternalLinks to SNAPSHOT_COLLAPSED,
        )
    }

    /** Prints the snapshots; used to (re)take them on the JVM after an intended layout change. */
    fun printSnapshots() = parityScenarios.forEach { (scenario, _) ->
        println("=== ${scenario.id}\n" + snapshot(CompoundLayoutEngine().layout(scenario.toCompoundGraphState())))
    }
}

private const val SNAPSHOT_UML_LIKE = """
node Base 10000 31200 10000 5600
node DerivedA 0 15600 10000 5600
node DerivedB 20000 15600 10000 5600
node Service 10000 0 10000 5600
edge e_uml_1 10000,18400 14600,18400 14600,31200
edge e_uml_2 20000,18400 15400,18400 15400,31200
edge e_uml_3 10000,2800 5000,2800 5000,15600
edge e_uml_4 20000,2800 25000,2800 25000,15600
"""
private const val SNAPSHOT_STATE_LIKE = """
node A1 2400 4800 10000 5600
node A2 2400 20400 10000 5600
node B1 14800 4800 10000 5600
node B2 14800 20400 10000 5600
node RegionA 1200 2400 12400 24800
node RegionB 13600 2400 12400 24800
node StateMachine 0 0 27200 28400
edge e_state_1 7000,10400 7000,20400
edge e_state_2 7800,20400 7800,11600 19400,11600 19400,10400
edge e_state_3 20200,10400 20200,20400
"""
private const val SNAPSHOT_DEEP_NESTING = """
node In Level1 3600 39600 10000 5600
node LeafA 3600 7200 10000 5600
node LeafB 3600 22800 10000 5600
node Level1 1200 2400 14800 44000
node Level2 2400 4800 12400 24800
node RootContainer 0 0 17200 47600
edge e_deep_1 8600,12800 8600,22800
edge e_deep_2 8600,28400 8600,39600
"""
private const val SNAPSHOT_COLLAPSED = """
node CollapsedMid 0 15600 10000 5600
node Downstream 0 31200 10000 5600
node Upstream 0 0 10000 5600
edge e_collapsed_1 5000,5600 5000,15600
edge e_collapsed_3 5000,21200 5000,31200
"""
