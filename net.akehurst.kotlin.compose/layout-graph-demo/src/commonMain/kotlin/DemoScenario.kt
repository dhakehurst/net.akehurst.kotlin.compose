package net.akehurst.kotlin.compose.layout.graph.demo

import androidx.compose.runtime.Composable
import net.akehurst.kotlin.compose.layout.graph.BorderPlacement
import net.akehurst.kotlin.compose.layout.graph.BorderSide
import net.akehurst.kotlin.compose.layout.graph.ChildLayoutAlgorithm
import net.akehurst.kotlin.compose.layout.graph.EdgeRouting
import net.akehurst.kotlin.compose.layout.graph.FlowSide
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutEdgeContent
import net.akehurst.kotlin.compose.layout.graph.NodeOutline
import net.akehurst.kotlin.compose.layout.graph.PaddingHint
import net.akehurst.kotlin.compose.layout.graph.PortLabelPlacement

/**
 * Deterministic IDs are required so visual comparisons stay stable between runs.
 */
data class DemoScenario(
    val id: String,
    val title: String,
    val nodes: List<DemoNode>,
    val edges: List<DemoEdge>,
    val routing: EdgeRouting = EdgeRouting.RECTILINEAR,
    /** Layout of the top-level nodes. Null uses the engine default. */
    val rootLayout: ChildLayoutAlgorithm? = null
)

data class DemoNode(
    val id: String,
    /** Optional first-pass width hint passed to the layout engine. When null the engine uses its default. */
    val widthHint: Float? = null,
    /** Optional first-pass height hint passed to the layout engine. When null the engine uses its default. */
    val heightHint: Float? = null,
    val paddingHint: PaddingHint? = null,
    val containerId: String? = null,
    /** If true, this container starts collapsed. */
    val defaultCollapsed: Boolean = false,
    /** Optional layout strategy for this node's immediate children. */
    val childLayout: ChildLayoutAlgorithm? = null,
    /** Nodes on this node's border, for example ports. */
    val ports: List<DemoPort> = emptyList(),
    /** The node's outline; its content should draw the same shape. */
    val outline: NodeOutline = NodeOutline.Rectangle,
    /** Sides the ends of incoming edges may attach to; null: any. */
    val incomingSides: Set<FlowSide>? = null,
    /** Sides the ends of outgoing edges may attach to; null: any. */
    val outgoingSides: Set<FlowSide>? = null,
    val content: (@Composable (@Composable () -> Unit) -> Unit)
)

data class DemoPort(
    val id: String,
    /** Null lets the layout choose. */
    val side: BorderSide? = null,
    val placement: BorderPlacement = BorderPlacement.STRADDLE,
    /** Ports on this port's border. */
    val ports: List<DemoPort> = emptyList(),
    /** The port's outline; its content should draw the same shape. */
    val outline: NodeOutline = NodeOutline.Rectangle,
    /** Shown beside the port, placed by the layout; null for no label. */
    val label: (@Composable () -> Unit)? = null,
    val labelPlacement: PortLabelPlacement = PortLabelPlacement.OUTSIDE,
    val content: @Composable () -> Unit
)


data class DemoEdge(
    val id: String,
    val sourceId: String,
    val targetId: String,
    val content: GraphLayoutEdgeContent = GraphLayoutEdgeContent(),
    /** For [EdgeRouting.BUS]: only edges in the same group share a bus. */
    val busGroup: String? = null
)

data class DebugOverlaySettings(
    val showBounds: Boolean = true,
    val showPorts: Boolean = false,
    val showEdgeIds: Boolean = false,
    val showContentOrigins: Boolean = false
)


