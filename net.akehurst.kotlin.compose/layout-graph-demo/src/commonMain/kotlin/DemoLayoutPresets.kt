package net.akehurst.kotlin.compose.layout.graph.demo

import net.akehurst.kotlin.compose.layout.graph.ChildLayoutAlgorithm
import net.akehurst.kotlin.compose.layout.graph.EdgeRouting
import net.akehurst.kotlin.compose.layout.graph.SugiyamaChildLayout
import net.akehurst.kotlin.compose.layout.graph.TreeChildLayout

/**
 * A layout preset for the demo (Implementation Plan step 6): the layout of the top level, which containers inherit
 * unless the scenario gives them their own. Null keeps the scenario's own layout.
 *
 * These are for comparing layouts in the demo only; they are not library API. The Sugiyama ones are the
 * presets in [SugiyamaChildLayout]'s companion object.
 */
data class DemoLayoutPreset(
    val id: String,
    val title: String,
    val description: String,
    val layout: ChildLayoutAlgorithm?
)

object DemoLayoutPresets {
    val scenario = DemoLayoutPreset("scenario", "Scenario's own", "The layout the scenario defines.", null)
    val genericCompound = DemoLayoutPreset(
        "generic_compound", "Generic compound", "SugiyamaChildLayout.DEFAULT: layers 100, nodes 100 dp apart.",
        SugiyamaChildLayout.DEFAULT
    )
    val hierarchyBiased = DemoLayoutPreset(
        "hierarchy_biased", "Hierarchy biased", "SugiyamaChildLayout.HIERARCHY_BIASED: layers further apart (130 dp).",
        SugiyamaChildLayout.HIERARCHY_BIASED
    )
    val orthogonalBiased = DemoLayoutPreset(
        "orthogonal_biased", "Orthogonal biased", "SugiyamaChildLayout.ORTHOGONAL_BIASED: 110 dp; its rectilinear routes show only with \"direct\" routing, on edges inside one container; the other routings reroute every edge.",
        SugiyamaChildLayout.ORTHOGONAL_BIASED
    )
    val compact = DemoLayoutPreset(
        "compact", "Compact", "SugiyamaChildLayout.COMPACT: layers and nodes 70 dp apart.",
        SugiyamaChildLayout.COMPACT
    )
    val channelBiased = DemoLayoutPreset(
        "channel_biased", "Channel biased", "SugiyamaChildLayout.CHANNEL_BIASED: nodes wider apart (130 dp) than layers (95 dp).",
        SugiyamaChildLayout.CHANNEL_BIASED
    )
    val treeLike = DemoLayoutPreset(
        "tree_like", "Tree-like", "TreeChildLayout: indented tree, one child per row (best with bus routing).",
        TreeChildLayout()
    )

    val all = listOf(scenario, genericCompound, hierarchyBiased, orthogonalBiased, compact, channelBiased, treeLike)
}

/** Routing choices for the demo; null keeps the scenario's own. */
val demoRoutings: List<EdgeRouting?> = listOf(null, EdgeRouting.RECTILINEAR, EdgeRouting.DIRECT, EdgeRouting.BUS)

/** The scenario with [preset]'s top-level layout and [routing], where they are given. */
fun DemoScenario.withPreset(preset: DemoLayoutPreset, routing: EdgeRouting? = null): DemoScenario = copy(
    rootLayout = preset.layout ?: rootLayout,
    routing = routing ?: this.routing
)
