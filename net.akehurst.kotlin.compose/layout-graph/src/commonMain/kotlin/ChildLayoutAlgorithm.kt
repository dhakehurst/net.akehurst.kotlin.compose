package net.akehurst.kotlin.compose.layout.graph

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt

/**
 * An edge between two nodes of the same graph level, as seen by a [ChildLayoutAlgorithm].
 * Edges that cross container boundaries are already projected onto the nodes of this level.
 */
data class ChildLayoutEdge(
    /** The edge's id. */
    val id: String,
    /** The node of this level the edge starts at (or the node of this level that contains its source). */
    val sourceId: String,
    /** The node of this level the edge ends at (or the node of this level that contains its target). */
    val targetId: String
)

/**
 * An edge of one graph level that ends on another edge of the level (see [GraphLayoutCompoundEdge]): its other end
 * is node [nodeId] (projected onto this level, like the ends of [ChildLayoutEdge]), and it ends on edge [hostEdgeId]
 * at [along] of that edge's length. A layout may place the node beside that point.
 */
data class ChildLayoutEdgeAttachment(val edgeId: String, val nodeId: String, val hostEdgeId: String, val along: Double = 0.5)

/**
 * The nodes and edges of one graph level, with the size each node needs.
 */
data class ChildLayoutInput(
    /** The id of the graph level being laid out. */
    val graphId: String,
    /** The nodes to place, in a stable order (sorted by id). */
    val nodes: List<GraphLayoutCompoundNode>,
    /**
     * The size each node needs, in dp: measured, from hints or the defaults, and for a container large enough for its
     * children and ports.
     */
    val nodeSizesById: Map<String, GraphSize>,
    /** The edges between the nodes of this level. */
    val edges: List<ChildLayoutEdge>,
    /**
     * How strongly a node should be placed to the left (negative) or right (positive) of its siblings,
     * for example because it connects to a port on that side of the container. Algorithms may ignore it.
     */
    val horizontalPullById: Map<String, Double> = emptyMap(),
    /**
     * Where nodes were in the layout this one replaces (local to this graph level, as [CompoundNodeLayout.localX]
     * and localY), for the nodes that were there. Empty when the layout starts from scratch. Algorithms may use
     * it to keep the layout close to the previous one, or ignore it.
     */
    val previousBoundsById: Map<String, CompoundRect> = emptyMap(),
    /**
     * The edges of this level that end on another of its [edges], with the node at their other end. They are not in
     * [edges]; the engine routes them after the edges they end on. Algorithms may place each node near its edge, or
     * ignore them.
     */
    val edgeAttachments: List<ChildLayoutEdgeAttachment> = emptyList(),
    /**
     * The smallest gap in dp the engine needs between two nodes of this level, so that an edge fits between them
     * clear of both (formal spec part 1, H3): the edge router's margin. A layout keeps its nodes at least this far
     * apart, using it in place of any smaller spacing of its own; a grid of cells may let its cells touch.
     */
    val minimumGap: Double = 0.0
)

/**
 * Where a [ChildLayoutAlgorithm] placed the nodes of one graph level.
 *
 * [nodeSizesById] may differ from the input sizes (for example, tessellation makes all cells the same size).
 * [edgeRoutesByEdgeId] may leave out edges; the engine routes any missing edge itself.
 * All coordinates are local to the graph level.
 */
data class ChildLayoutResult(
    /** The size of each node, in dp. Usually the input size; an algorithm may enlarge nodes. */
    val nodeSizesById: Map<String, GraphSize>,
    /** The top left of each node, in dp, relative to the level's top left. */
    val nodeTopLeftById: Map<String, GraphPoint>,
    /**
     * Routes for edges between nodes of this level, in local coordinates. Used only with [EdgeRouting.DIRECT]; the
     * other routings route every edge themselves.
     */
    val edgeRoutesByEdgeId: Map<String, List<GraphPoint>>,
    /** The width of the area the nodes take, in dp. */
    val contentWidth: Double,
    /** The height of the area the nodes take, in dp. */
    val contentHeight: Double,
    /**
     * For [EdgeRouting.BUS]: how the bus of a node's edges should be drawn, by node id, when the placement
     * calls for a particular shape. Nodes without a hint get a bus across the side facing their other ends.
     */
    val busHintsByNodeId: Map<String, BusHint> = emptyMap()
)

/**
 * Lays out the direct children of one graph level.
 * Set it on [GraphLayoutCompoundGraph.childLayout], or as [CompoundLayoutConfig.defaultChildLayout].
 * Child graphs that do not set one inherit the algorithm of their parent.
 */
fun interface ChildLayoutAlgorithm {
    /** Places the nodes of one graph level. */
    fun layout(input: ChildLayoutInput): ChildLayoutResult

    /**
     * Which way the graph level flows, for the [FlowSide]s of its nodes
     * ([GraphLayoutCompoundNode.incomingSides], [GraphLayoutCompoundNode.outgoingSides]) and for
     * [LocalLayerDirection]. Layouts without a direction count as [LayerDirection.TOP_DOWN].
     */
    val layerDirection: LayerDirection get() = LayerDirection.TOP_DOWN
}

/** Which way the layers of a [SugiyamaChildLayout] follow each other. */
enum class LayerDirection {
    /** Layers are rows, from top to bottom. */
    TOP_DOWN,
    /** Layers are columns, from left to right. */
    LEFT_RIGHT
}

/**
 * Layered (Sugiyama) layout of a graph level.
 * The companion object holds the named presets that used to be `CompoundLayoutProfile`.
 */
data class SugiyamaChildLayout(
    /** Distance between layers, in dp (vertical for TOP_DOWN); at least [ChildLayoutInput.minimumGap] is used. */
    val layerSpacing: Double = 100.0,
    /** Distance between neighbouring nodes in a layer, in dp; at least [ChildLayoutInput.minimumGap] is used. */
    val nodeSpacing: Double = 100.0,
    /**
     * How this level's own edges are routed when the graph's routing is [EdgeRouting.DIRECT]. With other routings the
     * engine routes every edge itself.
     */
    val edgeRouting: EdgeRouting = EdgeRouting.DIRECT,
    /**
     * [LayerDirection.LEFT_RIGHT] lays the graph out as for TOP_DOWN with width and height swapped, then turns it
     * (so [layerSpacing] is then horizontal). [ChildLayoutInput.horizontalPullById] is ignored then.
     */
    val direction: LayerDirection = LayerDirection.TOP_DOWN
) : ChildLayoutAlgorithm {

    override val layerDirection: LayerDirection get() = direction

    companion object {
        /** Balanced spacing; the default child layout. */
        val DEFAULT = SugiyamaChildLayout(layerSpacing = 100.0, nodeSpacing = 100.0, edgeRouting = EdgeRouting.DIRECT)

        /** Wider layers, for diagrams with a strong top-down hierarchy. */
        val HIERARCHY_BIASED = SugiyamaChildLayout(layerSpacing = 130.0, nodeSpacing = 110.0, edgeRouting = EdgeRouting.DIRECT)

        /** Room for right-angled edges (its own edges routed [EdgeRouting.RECTILINEAR]). */
        val ORTHOGONAL_BIASED = SugiyamaChildLayout(layerSpacing = 110.0, nodeSpacing = 110.0, edgeRouting = EdgeRouting.RECTILINEAR)

        /** Smaller gaps, for a smaller diagram. */
        val COMPACT = SugiyamaChildLayout(layerSpacing = 70.0, nodeSpacing = 70.0, edgeRouting = EdgeRouting.DIRECT)

        /** Wider gaps between the nodes in a layer, for edges running in parallel channels. */
        val CHANNEL_BIASED = SugiyamaChildLayout(layerSpacing = 95.0, nodeSpacing = 130.0, edgeRouting = EdgeRouting.DIRECT)
    }

    override fun layout(input: ChildLayoutInput): ChildLayoutResult = when (direction) {
        LayerDirection.TOP_DOWN -> layoutTopDown(input)
        LayerDirection.LEFT_RIGHT -> {
            val turned = layoutTopDown(
                input.copy(
                    nodeSizesById = input.nodeSizesById.mapValues { it.value.transposed() },
                    horizontalPullById = emptyMap(),
                    previousBoundsById = input.previousBoundsById.mapValues { (_, r) -> CompoundRect(r.top, r.left, r.bottom, r.right) }
                )
            )
            ChildLayoutResult(
                nodeSizesById = turned.nodeSizesById.mapValues { it.value.transposed() },
                nodeTopLeftById = turned.nodeTopLeftById.mapValues { it.value.transposed() },
                edgeRoutesByEdgeId = turned.edgeRoutesByEdgeId.mapValues { (_, route) -> route.map { it.transposed() } },
                contentWidth = turned.contentHeight,
                contentHeight = turned.contentWidth
            )
        }
    }

    private fun layoutTopDown(input: ChildLayoutInput): ChildLayoutResult {
        val nodes = input.nodes
        val nodeSizesById = input.nodeSizesById
        val nodesById = nodes.associateBy { it.id }
        val edges = input.edges.mapNotNull { edge ->
            val source = nodesById[edge.sourceId]
            val target = nodesById[edge.targetId]
            if (source != null && target != null) SugiyamaEdge(edge.id, source, target) else null
        }
        val edgesById = edges.associateBy { it.id }
        val attachments = input.edgeAttachments.mapNotNull { a ->
            val node = nodesById[a.nodeId]
            val host = edgesById[a.hostEdgeId]
            if (null != node && null != host) SugiyamaEdgeAttachment(node, host) else null
        }

        val layoutData: SugiyamaLayoutData<GraphLayoutCompoundNode> = if (nodes.isEmpty()) {
            SugiyamaLayoutData()
        } else {
            SugiyamaLayout<GraphLayoutCompoundNode>(
                nodeWidth = { node -> nodeSizesById.getValue(node.id).width },
                nodeHeight = { node -> nodeSizesById.getValue(node.id).height },
                layerSpacing = max(layerSpacing, input.minimumGap),
                nodeSpacing = max(nodeSpacing, input.minimumGap),
                minimumGap = input.minimumGap,
                edgeRouting = edgeRouting,
                horizontalPull = { node -> input.horizontalPullById[node.id] ?: 0.0 },
                previousBounds = { node -> input.previousBoundsById[node.id] }
            ).layoutGraph(nodes = nodes, edges = edges, attachments = attachments)
        }

        val nodeTopLeftById = nodes.associate { node ->
            node.id to (layoutData.nodePositions[node] ?: GraphPoint.ZERO)
        }

        val maxRight = nodes.maxOfOrNull { node ->
            nodeTopLeftById.getValue(node.id).x + nodeSizesById.getValue(node.id).width
        } ?: 0.0
        val maxBottom = nodes.maxOfOrNull { node ->
            nodeTopLeftById.getValue(node.id).y + nodeSizesById.getValue(node.id).height
        } ?: 0.0

        val edgeRoutesByEdgeId = layoutData.edgeRoutes.entries
            .sortedBy { it.key.id }
            .associate { (edge, route) -> edge.id to route }

        return ChildLayoutResult(
            nodeSizesById = nodeSizesById,
            nodeTopLeftById = nodeTopLeftById,
            edgeRoutesByEdgeId = edgeRoutesByEdgeId,
            contentWidth = max(layoutData.totalWidth, maxRight),
            contentHeight = max(layoutData.totalHeight, maxBottom)
        )
    }
}

/**
 * Places the children in a near-square grid of equal cells, ignoring edges.
 * Every cell takes the size of the largest child.
 */
object TessellateChildLayout : ChildLayoutAlgorithm {
    override fun layout(input: ChildLayoutInput): ChildLayoutResult {
        val nodes = input.nodes
        val nodeSizesById = input.nodeSizesById
        val count = nodes.size
        val cols = ceil(sqrt(count.toDouble())).toInt().coerceAtLeast(1)
        val rows = ceil(count.toDouble() / cols.toDouble()).toInt().coerceAtLeast(1)

        val cellWidth = nodes.maxOf { node -> nodeSizesById.getValue(node.id).width }
        val cellHeight = nodes.maxOf { node -> nodeSizesById.getValue(node.id).height }

        val positions = nodes.mapIndexed { index, node ->
            val row = index / cols
            val col = index % cols
            node.id to GraphPoint(col * cellWidth, row * cellHeight)
        }.toMap()

        return ChildLayoutResult(
            nodeSizesById = nodes.associate { node -> node.id to GraphSize(cellWidth, cellHeight) },
            nodeTopLeftById = positions,
            edgeRoutesByEdgeId = emptyMap(),
            contentWidth = cols * cellWidth,
            contentHeight = rows * cellHeight
        )
    }
}
