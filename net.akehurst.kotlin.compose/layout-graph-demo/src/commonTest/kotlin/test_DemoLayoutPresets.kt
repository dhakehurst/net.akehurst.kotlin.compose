package net.akehurst.kotlin.compose.layout.graph.demo

import net.akehurst.kotlin.compose.layout.graph.CompoundLayoutEngine
import net.akehurst.kotlin.compose.layout.graph.EdgeRouting
import net.akehurst.kotlin.compose.layout.graph.SugiyamaChildLayout
import net.akehurst.kotlin.compose.layout.graph.collapsibleChildGraphs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class test_DemoLayoutPresets {

    @Test
    fun every_preset_and_routing_lays_out_every_scenario() {
        // The same nodes are laid out (and shown) whatever the preset; nodes in a collapsed container are not.
        DemoScenarios.all.forEach { scenario ->
            val shown = CompoundLayoutEngine().layout(scenario.toCompoundGraphState()).nodeLayoutsById.keys
            DemoLayoutPresets.all.forEach { preset ->
                demoRoutings.forEach { routing ->
                    val state = scenario.withPreset(preset, routing).toCompoundGraphState()
                    val result = CompoundLayoutEngine().layout(state)
                    assertEquals(shown, result.nodeLayoutsById.keys, "${scenario.id} with ${preset.id} and $routing")
                }
            }
        }
    }

    @Test
    fun scenario_preset_and_routing_keep_the_scenario() {
        val s = DemoScenarios.umlClassAssociationsGeneralisation
        assertEquals(s, s.withPreset(DemoLayoutPresets.scenario, null))
        val changed = s.withPreset(DemoLayoutPresets.compact, EdgeRouting.BUS)
        assertEquals(SugiyamaChildLayout.COMPACT, changed.rootLayout)
        assertEquals(EdgeRouting.BUS, changed.routing)
    }

    @Test
    fun presets_give_different_layouts() {
        val s = DemoScenarios.umlClassAssociationsGeneralisation
        val bounds = DemoLayoutPresets.all.drop(1).associate { preset ->
            val r = CompoundLayoutEngine().layout(s.withPreset(preset).toCompoundGraphState())
            preset.id to r.nodeLayoutsById.values.let { n -> n.maxOf { it.globalX + it.width } to n.maxOf { it.globalY + it.height } }
        }
        val compact = bounds.getValue("compact")
        val hierarchy = bounds.getValue("hierarchy_biased")
        assertTrue(compact.first * compact.second < hierarchy.first * hierarchy.second, "compact $compact, hierarchy $hierarchy")
        assertNotEquals(bounds.getValue("generic_compound"), bounds.getValue("tree_like"))
    }

    @Test
    fun collapse_choices_apply_to_both_compared_views() {
        // The sidebar's collapse choices go to view A and view B, and to a state made later for another preset.
        val s = DemoScenarios.all.first { it.toCompoundGraphState().collapsibleChildGraphs().isNotEmpty() }
        val id = s.toCompoundGraphState().collapsibleChildGraphs().first().id
        val wasCollapsed = s.toCompoundGraphState().collapsibleChildGraphs().first().isCollapsed
        val choices = mapOf(id to !wasCollapsed)
        val a = s.withPreset(DemoLayoutPresets.genericCompound).toCompoundGraphState().withCollapsed(choices)
        val b = s.withPreset(DemoLayoutPresets.compact).toCompoundGraphState().withCollapsed(choices)
        listOf(a, b).forEach { state ->
            assertEquals(!wasCollapsed, state.collapsibleChildGraphs().first { it.id == id }.isCollapsed)
            assertEquals(CompoundLayoutEngine().layout(a).nodeLayoutsById.keys, CompoundLayoutEngine().layout(state).nodeLayoutsById.keys)
        }
    }
}
