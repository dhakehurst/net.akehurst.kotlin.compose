package net.akehurst.kotlin.compose.layout.graph

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Configures recursive compound layout sizing defaults.
 *
 * Container child-origin/inset geometry is provided as Compose-measured metrics at layout call sites.
 *
 * Units: the engine works in dp. Every length it takes (sizes, hints, padding, spacing, measured
 * metrics) and every position and length it returns is in dp. [CompoundGraphLayoutView] converts
 * measured pixel sizes to dp before calling the engine and the result back to pixels.
 */
data class CompoundLayoutConfig(
    /** Width of a node before its content is measured, when it has no [GraphLayoutCompoundNode.widthHint]. */
    val defaultNodeWidth: Double = 100.0,
    /** Height of a node before its content is measured, when it has no [GraphLayoutCompoundNode.heightHint]. */
    val defaultNodeHeight: Double = 56.0,
    /** Size of a port before its content is measured, when it has no hints. */
    val defaultPortWidth: Double = 20.0,
    /** As [defaultPortWidth], the height. */
    val defaultPortHeight: Double = 20.0,
    /**
     * Smallest gap along the border between a port and its label (see
     * [GraphLayoutCompoundGraphState.addPortLabelContent]), and between the label and the next port. The gaps
     * are wider where the edge router needs room for the edges of the ports beside the label.
     */
    val portLabelGap: Double = 4.0,
    /** The layout of graph levels that set no [GraphLayoutCompoundGraph.childLayout] and whose parents set none. */
    val defaultChildLayout: ChildLayoutAlgorithm = SugiyamaChildLayout.DEFAULT,
    /** Used for every edge when the state's routing is [EdgeRouting.RECTILINEAR]. */
    val edgeRouter: OrthogonalEdgeRouter = OrthogonalEdgeRouter(),
    /** Used when the state's routing is [EdgeRouting.BUS]; edges it does not put on a bus go to [edgeRouter]. */
    val busRouter: BusEdgeRouter = BusEdgeRouter(),
    /** Where the children of a container are placed inside it before the container's content has been measured. */
    val defaultContainerChildHostMetrics: ContainerChildHostMetrics = ContainerChildHostMetrics(
        originX = 12.0,
        originY = 24.0,
        insetRight = 12.0,
        insetBottom = 12.0
    )
)

/**
 * Where a container's content puts the host of its children (the `children` composable given to its node content),
 * measured from the container's top left corner, in dp. [CompoundGraphLayoutView] measures it and passes it to
 * [CompoundLayoutEngine.layout].
 */
data class ContainerChildHostMetrics(
    /** Distance from the container's left border to the left of the children host. */
    val originX: Double = 0.0,
    /** Distance from the container's top border to the top of the children host (below a header, for example). */
    val originY: Double = 0.0,
    /** Distance from the right of the children host to the container's right border. */
    val insetRight: Double = 0.0,
    /** Distance from the bottom of the children host to the container's bottom border. */
    val insetBottom: Double = 0.0,
)

/** Where the layout put one node or port, in dp. */
data class CompoundNodeLayout(
    /** The node's or port's id. */
    val nodeId: String,
    /** The graph level the node is in. For a port, the graph level of its owner. */
    val ownerGraphId: String,
    /** Left, relative to the top left of the content of [ownerGraphId]. */
    val localX: Double,
    /** Top, relative to the top left of the content of [ownerGraphId]. */
    val localY: Double,
    /** Left, in the coordinates of the whole diagram. */
    val globalX: Double,
    /** Top, in the coordinates of the whole diagram. */
    val globalY: Double,
    /** Width, including what its content and, for a container, its children need. */
    val width: Double,
    /** Height, including what its content and, for a container, its children need. */
    val height: Double,
    /** True when the node has a child graph, whether it is collapsed or not. */
    val isContainer: Boolean,
    /** For a port: the id of the node that owns it, and the side of that node it is on. */
    val borderHostId: String? = null,
    val borderSide: BorderSide? = null
)

/** Where the layout put one visible graph level (the root, or the child graph of an expanded container), in dp. */
data class CompoundGraphLayout(
    /** The graph's id. */
    val graphId: String,
    /** The graph level it is in; null for the root. */
    val parentGraphId: String?,
    /** The container node that holds it; null for the root. */
    val containerNodeId: String?,
    /** Left of its content, relative to the top left of the content of [parentGraphId]. */
    val localOffsetX: Double,
    /** Top of its content, relative to the top left of the content of [parentGraphId]. */
    val localOffsetY: Double,
    /** Left of its content, in the coordinates of the whole diagram. */
    val globalOffsetX: Double,
    /** Top of its content, in the coordinates of the whole diagram. */
    val globalOffsetY: Double,
    /** Width of the area its nodes take. */
    val contentWidth: Double,
    /** Height of the area its nodes take. */
    val contentHeight: Double,
    /** The algorithm that laid out its nodes (its own, or the one it inherited). */
    val childLayout: ChildLayoutAlgorithm,
    /**
     * How far the children are shifted right inside the container's child area, to centre them
     * when the container is wider than they need, or to keep them clear of border nodes on the left side.
     * The child area starts at globalOffsetX - centringX.
     */
    val centringX: Double = 0.0,
    /**
     * How far the children are shifted down inside the container's child area, to keep them clear of
     * border nodes on the top side. The child area starts at globalOffsetY - shiftY.
     */
    val shiftY: Double = 0.0
)

/** A rectangle in a graph layout, by its edges, in dp. */
data class CompoundRect(
    /** x of the left edge. */
    val left: Double,
    /** y of the top edge. */
    val top: Double,
    /** x of the right edge. */
    val right: Double,
    /** y of the bottom edge. */
    val bottom: Double
)

/**
 * The result of [CompoundLayoutEngine.layout], in dp. The result returned by the engine describes the whole diagram:
 * its maps hold every visible node, graph level and edge. [childResults] give the same per graph level, in which only
 * the graph's own nodes and edges are listed and [nodeLayoutsById] and [graphLayoutsById] are empty.
 */
data class CompoundLayoutResult(
    /** The id of the graph level this result is for. */
    val graphId: String = "",
    /** The area the graph level's nodes take, relative to its own top left (so left and top are 0). */
    val localBounds: CompoundRect = CompoundRect(0.0, 0.0, 0.0, 0.0),
    /** The area the graph level's nodes take, in the coordinates of the whole diagram. */
    val globalBounds: CompoundRect = CompoundRect(0.0, 0.0, 0.0, 0.0),
    /** Top left of each node of this graph level, relative to its content's top left. */
    val localNodePositions: Map<String, GraphPoint> = emptyMap(),
    /** Top left of each node of this graph level, in the coordinates of the whole diagram. */
    val globalNodePositions: Map<String, GraphPoint> = emptyMap(),
    /** The results of the child graphs of expanded containers, by graph id. */
    val childResults: Map<String, CompoundLayoutResult> = emptyMap(),
    /** Every visible node and port, by id. */
    val nodeLayoutsById: Map<String, CompoundNodeLayout>,
    /** Every visible graph level, by id. */
    val graphLayoutsById: Map<String, CompoundGraphLayout>,
    /**
     * The route of each edge, as points from its source end to its target end, in the coordinates of the whole
     * diagram.
     */
    val edgeRoutesByEdgeId: Map<String, List<GraphPoint>>,
    /**
     * For each routed edge, the visible nodes it is drawn between (source to target): its own ends, or the collapsed
     * containers that hide them.
     */
    val edgeEndpointsByEdgeId: Map<String, Pair<String, String>> = emptyMap(),
    /**
     * Where the ends of edges at nodes that limit their sides ([GraphLayoutCompoundNode.incomingSides],
     * [GraphLayoutCompoundNode.outgoingSides]) attach, by edge id, after routing (the router can move an end along
     * its side, see [OrthogonalEdgeRouter.endSymbolGap]). Edges without such an end are not in it.
     */
    val edgeEndAnchorsByEdgeId: Map<String, EdgeEndAnchors> = emptyMap(),
    /** For [EdgeRouting.BUS]: the edges drawn with a shared trunk and bus. */
    val edgeBuses: List<EdgeBus> = emptyList(),
    /** Where the label of each port that has one is, in global coordinates, keyed by port id. */
    val portLabelBoundsById: Map<String, CompoundRect> = emptyMap(),
    /**
     * For the edges that end on other edges (see [GraphLayoutCompoundEdge]), where those ends are, by edge id.
     * In [edgeEndpointsByEdgeId] such an end has the id of the edge it is on.
     */
    val edgeEndsOnEdgesByEdgeId: Map<String, EdgeEndsOnEdges> = emptyMap(),
    /**
     * For each edge held by an expanded container (the end that holds the other one, else the innermost container
     * holding both ends): that container's child area, in the coordinates of the whole diagram. The edge's labels stay
     * inside it. Edges at the top level are not in it.
     */
    val edgeAreaByEdgeId: Map<String, CompoundRect> = emptyMap()
)

private enum class BoundarySide {
    RIGHT,
    BOTTOM,
    LEFT,
    TOP
}

private data class RectBounds(
    val x: Double,
    val y: Double,
    val width: Double,
    val height: Double
)


private data class PlannedGraphLayout(
    val graphId: String,
    val childLayout: ChildLayoutAlgorithm,
    val childOriginByContainerNodeId: Map<String, GraphPoint>,
    val childTrailingXByContainerNodeId: Map<String, Double>,
    val nodeOrder: List<GraphLayoutCompoundNode>,
    val nodeSizesById: Map<String, GraphSize>,
    val nodeTopLeftById: Map<String, GraphPoint>,
    val edgeRoutesByEdgeId: Map<String, List<GraphPoint>>,
    val childPlansById: Map<String, PlannedGraphLayout>,
    /** All node IDs that have a child graph, regardless of collapse state. */
    val containerNodeIds: Set<String>,
    val contentWidth: Double,
    val contentHeight: Double,
    /**
     * Space reserved around a host for the border nodes that stick out of it (left, top, right, bottom).
     * The laid-out size includes it; the host itself is inset by it.
     */
    val hostInsetsById: Map<String, List<Double>> = emptyMap(),
    /** Room kept inside a container host for the part of its border nodes that reaches in (left, top, right, bottom). */
    val hostInnerInsetsById: Map<String, List<Double>> = emptyMap(),
    val busHintsByNodeId: Map<String, BusHint> = emptyMap()
)

private data class EdgeDescriptor(
    val edgeId: String,
    val ownerGraphId: String,
    val sourceId: String,
    val targetId: String
)

private data class CompoundGraphIndex(
    val nodeOwnerByNodeId: Map<String, String>,
    val parentGraphByGraphId: Map<String, String?>,
    /** Port id to the id of the node that owns it. */
    val borderHostByNodeId: Map<String, String> = emptyMap(),
    val portsById: Map<String, GraphLayoutCompoundPort> = emptyMap(),
    /** The outline of every node and port that is not a plain rectangle. */
    val outlineById: Map<String, NodeOutline> = emptyMap(),
    /** Every node (not port) of the graph, by id. */
    val modelNodesById: Map<String, GraphLayoutCompoundNode> = emptyMap(),
    /** Every edge of the graph, by id. */
    val edgesById: Map<String, GraphLayoutCompoundEdge> = emptyMap()
) {
    /** Whether [endId], an end of an edge, names another edge (not a node or port). */
    fun isEdge(endId: String): Boolean = endId !in nodeOwnerByNodeId && endId in edgesById

    /** Whether [edge] ends on another edge at either end. */
    fun isOnEdge(edge: GraphLayoutCompoundEdge): Boolean = isEdge(edge.sourceId) || isEdge(edge.targetId)

    /** The node that owns port [portId], through ports on ports; null when [portId] is not a port. */
    fun ownerNodeOfPort(portId: String): String? {
        var id: String? = portId.takeIf { it in portsById }
        while (null != id && id in portsById) id = borderHostByNodeId[id]
        return id
    }

    /**
     * Whether an edge between [endA] and [endB] leads from a port of a collapsed container (or a port on such a
     * port) into that container's hidden contents; such an edge is hidden (spec part 1 v1.3).
     */
    fun leadsIntoHiddenContents(endA: String, endB: String, collapsedRedirectMap: Map<String, String>): Boolean {
        fun intoOwn(port: String, other: String): Boolean =
            port !in collapsedRedirectMap && null != collapsedRedirectMap[other] && collapsedRedirectMap[other] == ownerNodeOfPort(port)
        return intoOwn(endA, endB) || intoOwn(endB, endA)
    }
}

/**
 * Lays out a [GraphLayoutCompoundGraphState]: each graph level with its [ChildLayoutAlgorithm], containers sized
 * around their children, ports placed on their owners and edges routed. It does not use Compose;
 * [CompoundGraphLayoutView] calls it with the sizes it measured. All lengths are in dp.
 */
class CompoundLayoutEngine(
    private val config: CompoundLayoutConfig = CompoundLayoutConfig()
) {

    private val boundaryEpsilon = 1e-6

    /**
     * Called between the layouts of the graphs inside a compound graph; it can throw (for example a
     * CancellationException) to stop a layout that is no longer wanted.
     */
    internal var checkCancelled: () -> Unit = {}

    /**
     * Lays out [state] and returns where everything goes. Fails with an [IllegalArgumentException] when the graph is
     * invalid (see [validateInvariants]). [containerMetricsByNodeId] gives, per container node id, where its content
     * puts its children; a container without it uses [CompoundLayoutConfig.defaultContainerChildHostMetrics].
     */
    fun layout(
        state: GraphLayoutCompoundGraphState,
        containerMetricsByNodeId: Map<String, ContainerChildHostMetrics> = emptyMap(),
        /**
         * Measured content size of nodes: leaves, ports and containers (for a container,
         * what its content draws, not counting its children). Hints act as minimums.
         */
        leafSizesByNodeId: Map<String, GraphSize> = emptyMap(),
        /**
         * The layout this one replaces, if it should stay close to it. Each graph level's algorithm gets where
         * its nodes were ([ChildLayoutInput.previousBoundsById]); [SugiyamaChildLayout] then keeps nodes in their
         * layers and order where that costs no extra crossings. Null (the default) lays out from scratch.
         */
        previous: CompoundLayoutResult? = null,
        /**
         * The ports that have a label, with the label's measured size. The layout places each label beside its
         * port ([GraphLayoutCompoundPort.labelPlacement]), keeps room for it and routes edges around it; the result
         * has its bounds in [CompoundLayoutResult.portLabelBoundsById].
         */
        portLabelSizesById: Map<String, GraphSize> = emptyMap(),
        /**
         * The measured sizes of the START and END labels of edges, for labels drawn beside their line
         * ([EdgeLabelPlacement.BESIDE_LINE]). `RECTILINEAR` routing spreads the ends on a side of a node far enough
         * apart for each label to fit between its line and the next one (see [OrthogonalEdgeRouter.endSymbolGap]).
         */
        edgeEndLabelSizesById: Map<String, EdgeEndLabelSizes> = emptyMap(),
        /**
         * The measured sizes of the MIDDLE labels of edges drawn on their line ([EdgeLabelPlacement.ON_LINE]). The
         * layout keeps room for each on some segment of its edge, half its size across the line clear of the nodes and
         * of the child area of the container holding the edge ([CompoundLayoutResult.edgeAreaByEdgeId]): `RECTILINEAR`
         * routing moves a segment between two bends across to where there is room; where there is still none, the
         * container grows (wider, keeping its children centred, or taller at the bottom).
         */
        edgeMiddleLabelSizesById: Map<String, GraphSize> = emptyMap(),
        /**
         * Port keep-out boxes, by the id of the node (or port) whose content marks them (see [portKeepOut]): rectangles
         * relative to the node's top left corner. Its ports, pinned to a side or not, keep out of the part of each side
         * a box comes within their reach of: they move along the side past it, and the node grows when the rest of the
         * side is too short for them. A box that covers a whole side does not block that side.
         */
        portKeepOutsById: Map<String, List<CompoundRect>> = emptyMap()
    ): CompoundLayoutResult {
        val validation = state.validateInvariants()
        require(validation.isValid) { "Invalid compound graph state: ${validation.errors.joinToString()}" }

        val index = buildGraphIndex(state.root)
        val simple = index.borderHostByNodeId.isEmpty() && !hasEdgeIntoContainer(state.root, index)
        // The first pass chooses the free sides of border nodes from where the connected nodes are, and shows
        // on which side of a container the outside ends of the edges into it are; the second pass makes room
        // for the border nodes on those sides and orders the children of a container towards those ends.
        // Only where the nodes and border nodes are is used from it, so its edges are not routed.
        val first = if (simple) {
            null
        } else {
            layoutOnce(
                state, index, containerMetricsByNodeId, leafSizesByNodeId, portLabelSizesById, emptyMap(), previous, routeEdges = false,
                portKeepOutsById = portKeepOutsById
            )
        }
        val sides = first?.nodeLayoutsById?.values
            ?.filter { it.borderHostId != null && it.borderSide != null }
            ?.associate { it.nodeId to it.borderSide!! } ?: emptyMap()
        val centreXById = first?.nodeLayoutsById?.mapValues { (_, n) -> n.globalX + n.width / 2.0 } ?: emptyMap()
        fun pass(room: LabelRoomDemand) = layoutOnce(
            state, index, containerMetricsByNodeId, leafSizesByNodeId, portLabelSizesById, sides, previous, centreXById,
            edgeEndLabelSizesById = edgeEndLabelSizesById, edgeMiddleLabelSizesById = edgeMiddleLabelSizesById,
            minBoxSizesById = room.minBoxSizesById, minimumGapByGraphId = room.minimumGapByGraphId,
            portKeepOutsById = portKeepOutsById
        )
        var room = LabelRoomDemand()
        var result = pass(room)
        // A node whose ports or port labels come out of its far side (on a curved or slanted outline) grows, and the
        // pass is made again, until nothing comes out. The first pass is not used for this: its free ports have no
        // side yet, so it would grow nodes more than they need. After INSIDE_ROOM_PASSES the last result is used even
        // if something still comes out (the conformance tests report it). Containers too small for the MIDDLE labels of
        // their edges grow the same way, and graph levels where nodes leave a MIDDLE label no room get wider gaps.
        var passes = 0
        fun demand(r: CompoundLayoutResult): LabelRoomDemand {
            val labels = middleLabelDemand(r, edgeMiddleLabelSizesById, room.minimumGapByGraphId)
            val inside = if (simple) emptyMap() else sizesToHoldInsideItems(r, index.outlineById)
            return LabelRoomDemand(withMinimumSizes(inside, labels.minBoxSizesById), labels.minimumGapByGraphId)
        }
        var wanted = demand(result)
        while (!wanted.isEmpty && INSIDE_ROOM_PASSES > passes) {
            room = LabelRoomDemand(
                withMinimumSizes(room.minBoxSizesById, wanted.minBoxSizesById),
                room.minimumGapByGraphId + wanted.minimumGapByGraphId.mapValues { (id, g) -> max(g, room.minimumGapByGraphId[id] ?: 0.0) }
            )
            result = pass(room)
            wanted = demand(result)
            passes++
        }
        return result
    }

    /**
     * For each edge in [endpoints] held by an expanded container, the container's child area (see
     * [CompoundLayoutResult.edgeAreaByEdgeId]).
     */
    private fun edgeAreas(
        endpoints: Map<String, Pair<String, String>>,
        nodeLayouts: Map<String, CompoundNodeLayout>,
        graphLayouts: Map<String, CompoundGraphLayout>,
        containerMetricsByNodeId: Map<String, ContainerChildHostMetrics>
    ): Map<String, CompoundRect> {
        val areaById = mutableMapOf<String, CompoundRect?>()
        return edgeContainerIds(endpoints, nodeLayouts, graphLayouts).mapNotNull { (edgeId, c) ->
            val area = areaById.getOrPut(c) {
                val n = nodeLayouts[c]
                val i = n?.let { childAreaInsetsOf(it, graphLayouts, containerMetricsByNodeId) }
                if (null == n || null == i) null else CompoundRect(n.globalX + i[0], n.globalY + i[1], n.globalX + n.width - i[2], n.globalY + n.height - i[3])
            } ?: return@mapNotNull null
            edgeId to area
        }.toMap()
    }

    /** For each edge in [endpoints] held by an expanded container, that container's id (see [edgeContainerId]). */
    private fun edgeContainerIds(
        endpoints: Map<String, Pair<String, String>>,
        nodeLayouts: Map<String, CompoundNodeLayout>,
        graphLayouts: Map<String, CompoundGraphLayout>
    ): Map<String, String> {
        fun containerOf(id: String): String? = nodeLayouts[id]?.let { graphLayouts[it.ownerGraphId]?.containerNodeId }
        fun ancestors(id: String): List<String> = generateSequence(containerOf(id)) { containerOf(it) }.toList()
        fun containersOf(id: String, otherId: String): List<String> {
            val host = nodeLayouts[id]?.borderHostId
            val inward = null != host && (otherId == host || host in ancestors(otherId))
            return if (inward) listOf(host) + ancestors(host) else ancestors(id)
        }
        return endpoints.keys.sorted().mapNotNull { edgeId ->
            val (s, t) = endpoints.getValue(edgeId)
            edgeContainerId(s, t, ::containersOf)?.takeIf { it in graphLayouts }?.let { edgeId to it }
        }.toMap()
    }

    /** Where an expanded container's child area is, as insets from its border (left, top, right, bottom); null for other nodes. */
    private fun childAreaInsetsOf(
        n: CompoundNodeLayout,
        graphLayouts: Map<String, CompoundGraphLayout>,
        containerMetricsByNodeId: Map<String, ContainerChildHostMetrics>
    ): List<Double>? = graphLayouts[n.nodeId]?.let { g ->
        val left = g.globalOffsetX - g.centringX - n.globalX
        val top = g.globalOffsetY - g.shiftY - n.globalY
        val m = containerMetricsByNodeId[n.nodeId]
        listOf(left, top, m?.insetRight ?: left, m?.insetBottom ?: left)
    }

    /**
     * What the layout must change so that the MIDDLE labels of its edges, of [sizes], fit on their lines (see
     * [middleLabelGrowth]): the size of each container whose child area is too small for one, and, where nodes (or
     * too short segments) leave a label no room, a wider gap between the nodes of the graph level holding the edge
     * and of the levels between it and the edge's ends, as wide as the label's larger side plus [MIDDLE_LABEL_ROOM_GAP]
     * each side. A gap is only asked for when it is wider than in [gaps] (the gaps used already), and not for a
     * tessellated level, whose cells touch.
     */
    private fun middleLabelDemand(result: CompoundLayoutResult, sizes: Map<String, GraphSize>, gaps: Map<String, Double>): LabelRoomDemand {
        if (sizes.isEmpty()) return LabelRoomDemand()
        val nodes = result.nodeLayoutsById.values.sortedBy { it.nodeId }
        val portLabels = result.portLabelBoundsById.keys.sorted().map { result.portLabelBoundsById.getValue(it) }
            .map { OrthogonalEdgeRouter.Rect(it.left, it.top, it.right, it.bottom) }
        val growthById = mutableMapOf<String, GraphSize>()
        val gapById = mutableMapOf<String, Double>()
        val containerIds = edgeContainerIds(result.edgeEndpointsByEdgeId.filterKeys { it in sizes }, result.nodeLayoutsById, result.graphLayoutsById)
        sizes.keys.sorted().forEach { edgeId ->
            val route = result.edgeRoutesByEdgeId[edgeId]?.takeIf { 2 <= it.size } ?: return@forEach
            val size = sizes.getValue(edgeId)
            val containerId = containerIds[edgeId]
            val blockers = labelBlockers(result, containerId, nodes) + portLabels
            val area = result.edgeAreaByEdgeId[edgeId]?.let { OrthogonalEdgeRouter.Rect(it.left, it.top, it.right, it.bottom) }
            if (middleLabelFits(route, size, area, blockers, MIDDLE_LABEL_ROOM_GAP)) return@forEach
            val growth = area?.let { middleLabelGrowth(route, size, it, blockers, MIDDLE_LABEL_ROOM_GAP) }
            if (null != growth && null != containerId) {
                val n = result.nodeLayoutsById.getValue(containerId)
                growthById.raise(containerId, GraphSize(n.width + growth.width, n.height + growth.height))
            } else if (!middleLabelFits(route, size, null, blockers, MIDDLE_LABEL_ROOM_GAP)) {
                // Nodes (or too short segments) leave it no room: the levels it runs in spread their nodes.
                val gap = max(size.width, size.height) + 2.0 * MIDDLE_LABEL_ROOM_GAP
                gapLevels(result, edgeId, containerId ?: result.graphId, gap, gaps)
                    .forEach { graphId -> gapById[graphId] = max(gap, gapById[graphId] ?: 0.0) }
            }
        }
        return LabelRoomDemand(growthById, gapById)
    }

    /** The [levelsOf] [edgeId] that are not tessellated and whose gap, in [gaps], is narrower than [gap]. */
    private fun gapLevels(result: CompoundLayoutResult, edgeId: String, holding: String, gap: Double, gaps: Map<String, Double>): List<String> =
        levelsOf(result, edgeId, holding).filter { TessellateChildLayout != result.graphLayoutsById[it]?.childLayout && gap > (gaps[it] ?: 0.0) }

    /** The boxes of [nodes] that a label of an edge held by [containerId] must keep clear of: all but that container and its ancestors. */
    private fun labelBlockers(result: CompoundLayoutResult, containerId: String?, nodes: List<CompoundNodeLayout>): List<OrthogonalEdgeRouter.Rect> {
        val holders = generateSequence(containerId) { id ->
            result.nodeLayoutsById[id]?.let { result.graphLayoutsById[it.ownerGraphId]?.containerNodeId }
        }.toSet()
        return nodes.filter { it.nodeId !in holders }.map { n -> OrthogonalEdgeRouter.Rect(n.globalX, n.globalY, n.globalX + n.width, n.globalY + n.height) }
    }

    /** Puts [size] for [id], or the larger of it and the size there already, side by side. */
    private fun MutableMap<String, GraphSize>.raise(id: String, size: GraphSize) {
        val old = this[id]
        this[id] = if (null == old) size else GraphSize(max(old.width, size.width), max(old.height, size.height))
    }

    /**
     * The graph levels [edgeId] runs in: [holding] (the level that holds it) and the levels between it and the edge's
     * ends (an edge into a nested container runs among their nodes too).
     */
    private fun levelsOf(result: CompoundLayoutResult, edgeId: String, holding: String): List<String> {
        val (source, target) = result.edgeEndpointsByEdgeId.getValue(edgeId)
        return (
            listOf(source, target).flatMap { end ->
                generateSequence(result.nodeLayoutsById[end]?.ownerGraphId) { g -> result.graphLayoutsById[g]?.parentGraphId }
                    .takeWhile { it != holding }.toList()
            } + holding
            ).distinct()
    }

    /** [sizes] with each size in [minimums] as a minimum. */
    private fun withMinimumSizes(sizes: Map<String, GraphSize>, minimums: Map<String, GraphSize>): Map<String, GraphSize> {
        val raised = minimums.mapValues { (id, min) ->
            val s = sizes[id] ?: min
            GraphSize(max(s.width, min.width), max(s.height, min.height))
        }
        return sizes + raised
    }

    /** Whether an edge goes from inside an expanded container to outside it. */
    private fun hasEdgeIntoContainer(root: GraphLayoutCompoundGraph, index: CompoundGraphIndex): Boolean {
        fun anyIn(g: GraphLayoutCompoundGraph): Boolean = g.edges.values.any { e ->
            !index.isOnEdge(e) && index.nodeOwnerByNodeId[e.sourceId] != index.nodeOwnerByNodeId[e.targetId]
        } || g.children.values.any { !it.isCollapsed && anyIn(it) }
        return anyIn(root)
    }

    private fun layoutOnce(
        state: GraphLayoutCompoundGraphState,
        index: CompoundGraphIndex,
        containerMetricsByNodeId: Map<String, ContainerChildHostMetrics>,
        leafSizesByNodeId: Map<String, GraphSize>,
        portLabelSizesById: Map<String, GraphSize>,
        /** Sides of border nodes known before this pass (chosen in an earlier pass). Pinned sides are always known. */
        knownBorderSides: Map<String, BorderSide>,
        previous: CompoundLayoutResult?,
        /** Centre x of every node and port in an earlier pass (empty in the first pass). */
        earlierCentreXById: Map<String, Double> = emptyMap(),
        /** False for a pass whose edge routes are not used: RECTILINEAR and BUS edges are then not routed. */
        routeEdges: Boolean = true,
        edgeEndLabelSizesById: Map<String, EdgeEndLabelSizes> = emptyMap(),
        edgeMiddleLabelSizesById: Map<String, GraphSize> = emptyMap(),
        /** The smallest box of nodes and ports that grew in an earlier pass to hold their inside ports and labels. */
        minBoxSizesById: Map<String, GraphSize> = emptyMap(),
        /** The smallest gap between nodes of graph levels that widened it for MIDDLE labels in an earlier pass. */
        minimumGapByGraphId: Map<String, Double> = emptyMap(),
        /** Port keep-out boxes by node id (see [layout]). */
        portKeepOutsById: Map<String, List<CompoundRect>> = emptyMap()
    ): CompoundLayoutResult {
        val initialChildLayout = state.root.childLayout ?: config.defaultChildLayout
        val borderSizesById = mutableMapOf<String, GraphSize>()
        val borderFootprintsById = mutableMapOf<String, List<Double>>()
        val allEdges = mutableListOf<GraphLayoutCompoundEdge>()
        fun collectEdges(g: GraphLayoutCompoundGraph) {
            allEdges.addAll(g.edges.values)
            g.children.values.forEach(::collectEdges)
        }
        collectEdges(state.root)
        allEdges.sortBy { it.id }
        val rootPlan = planGraph(
            graph = state.root,
            routing = state.routing,
            index = index,
            inheritedChildLayout = initialChildLayout,
            containerMetricsByNodeId = containerMetricsByNodeId,
            leafSizesByNodeId = leafSizesByNodeId,
            minBoxSizesById = minBoxSizesById,
            minimumGapByGraphId = minimumGapByGraphId,
            portLabelSizesById = portLabelSizesById,
            portKeepOutsById = portKeepOutsById,
            knownBorderSides = knownBorderSides,
            borderSizesById = borderSizesById,
            allEdges = allEdges,
            borderFootprintsById = borderFootprintsById,
            earlierCentreXById = earlierCentreXById,
            previousByGraphId = previous?.nodeLayoutsById?.values
                ?.filter { it.borderHostId == null }
                ?.groupBy { it.ownerGraphId }
                ?.mapValues { (_, layouts) -> layouts.associate { it.nodeId to CompoundRect(it.localX, it.localY, it.localX + it.width, it.localY + it.height) } }
                ?: emptyMap()
        )
        val nodeLayouts = mutableMapOf<String, CompoundNodeLayout>()
        val graphLayouts = mutableMapOf<String, CompoundGraphLayout>()
        val edgeRoutesByEdgeId = mutableMapOf<String, List<GraphPoint>>()

        materialize(
            plan = rootPlan,
            parentGraphId = null,
            containerNodeId = null,
            localOffset = GraphPoint.ZERO,
            globalOffset = GraphPoint.ZERO,
            nodeLayouts = nodeLayouts,
            graphLayouts = graphLayouts,
            edgeRoutesByEdgeId = edgeRoutesByEdgeId
        )

        val edgeDescriptorsById = collectEdgeDescriptors(state.root)
        val collapsedRedirectMap = buildCollapsedNodeRedirectMap(state.root)
        val portLabelBounds = mutableMapOf<String, CompoundRect>()
        placeBorderNodes(
            root = state.root,
            index = index,
            knownBorderSides = knownBorderSides,
            borderSizesById = borderSizesById,
            borderFootprintsById = borderFootprintsById,
            edgeDescriptors = edgeDescriptorsById.values,
            collapsedRedirectMap = collapsedRedirectMap,
            nodeLayouts = nodeLayouts,
            graphLayouts = graphLayouts,
            portLabelSizesById = portLabelSizesById,
            portKeepOutsById = portKeepOutsById,
            portLabelBounds = portLabelBounds
        )
        val resolvedEdgeEndpointsById = mutableMapOf<String, Pair<String, String>>()
        edgeDescriptorsById.keys.sorted().forEach { edgeId ->
            val descriptor = edgeDescriptorsById.getValue(edgeId)
            val sourceId = collapsedRedirectMap[descriptor.sourceId] ?: descriptor.sourceId
            val targetId = collapsedRedirectMap[descriptor.targetId] ?: descriptor.targetId
            // An edge between two nodes hidden in the same collapsed container is hidden too; a self loop is kept.
            val selfLoop = descriptor.sourceId == descriptor.targetId && sourceId == descriptor.sourceId
            val shown = (sourceId != targetId || selfLoop) &&
                !index.leadsIntoHiddenContents(descriptor.sourceId, descriptor.targetId, collapsedRedirectMap)
            if (shown && null != nodeLayouts[sourceId] && null != nodeLayouts[targetId]) {
                resolvedEdgeEndpointsById[edgeId] = sourceId to targetId
            }
        }
        val sideRules = EdgeEndSideRules(resolvedEdgeEndpointsById, nodeLayouts, graphLayouts, index.modelNodesById)
        // With BUS routing the anchors are worked out after the buses, for the edges not on one.
        val anchorsByEdgeId = if (EdgeRouting.BUS == state.routing) {
            mutableMapOf()
        } else {
            edgeEndAnchors(sideRules, resolvedEdgeEndpointsById, nodeLayouts, index.outlineById, minGap = config.edgeRouter.edgeSpacing).toMutableMap()
        }

        val routerEdges = mutableListOf<RouterEdge>()
        val directLoops = mutableListOf<RouterEdge>()
        resolvedEdgeEndpointsById.keys.sorted().forEach { edgeId ->
            val descriptor = edgeDescriptorsById.getValue(edgeId)
            val (sourceId, targetId) = resolvedEdgeEndpointsById.getValue(edgeId)
            val source = nodeLayouts.getValue(sourceId)
            val target = nodeLayouts.getValue(targetId)
            val anchors = anchorsByEdgeId[edgeId]
            if (state.routing == EdgeRouting.RECTILINEAR || state.routing == EdgeRouting.BUS) {
                // All edges are routed together below, around unrelated nodes.
                val content = state.edgeContentById[edgeId]
                routerEdges.add(
                    RouterEdge(
                        edgeId, sourceId, targetId, anchors?.source, anchors?.target,
                        sourceEndWidth = content?.startSymbol?.widthAcross() ?: 0.0,
                        targetEndWidth = content?.endSymbol?.widthAcross() ?: 0.0,
                        sourceEndLength = content?.startSymbol?.lengthAlong() ?: 0.0,
                        targetEndLength = content?.endSymbol?.lengthAlong() ?: 0.0,
                        sourceLabelSize = edgeEndLabelSizesById[edgeId]?.start,
                        targetLabelSize = edgeEndLabelSizesById[edgeId]?.end,
                        middleLabelSize = edgeMiddleLabelSizesById[edgeId]
                    )
                )
                return@forEach
            }
            if (sourceId == targetId || targetId == source.borderHostId || sourceId == target.borderHostId) {
                // Self loops are placed below, after the other edges, on a free side of their node; so are edges
                // between a port and its owner, which are drawn like self loops.
                directLoops.add(RouterEdge(edgeId, sourceId, targetId))
                return@forEach
            }
            val isCrossBoundary =
                source.ownerGraphId != descriptor.ownerGraphId ||
                    target.ownerGraphId != descriptor.ownerGraphId

            if (isCrossBoundary || edgeId !in edgeRoutesByEdgeId) {
                edgeRoutesByEdgeId[edgeId] = routeDirectEdge(sourceNode = source, targetNode = target)
            }
            // The route from the level's layout runs between the nodes of that level (a port's owner stands in for
            // the port) as they were then; its ends go on the outlines of the ends as they are now.
            edgeRoutesByEdgeId[edgeId] = directEndsOnOutlines(edgeRoutesByEdgeId.getValue(edgeId), source, target, index.outlineById)
            if (null != anchors) {
                edgeRoutesByEdgeId[edgeId] = anchoredDirectRoute(edgeRoutesByEdgeId.getValue(edgeId), source, target, anchors, index.outlineById)
            }
        }

        var edgeBuses: List<EdgeBus> = emptyList()
        val routerNodes by lazy {
            nodeLayouts.values.sortedBy { it.nodeId }.map { n ->
                RouterNode(
                    id = n.nodeId,
                    x = n.globalX,
                    y = n.globalY,
                    width = n.width,
                    height = n.height,
                    containerId = graphLayouts[n.ownerGraphId]?.containerNodeId,
                    childAreaInsets = childAreaInsetsOf(n, graphLayouts, containerMetricsByNodeId) ?: listOf(0.0, 0.0, 0.0, 0.0),
                    borderHostId = n.borderHostId,
                    borderSide = n.borderSide,
                    borderLine = borderLineOf(n, nodeLayouts, index.outlineById)
                )
            } + portLabelRouterNodes(portLabelBounds, index, nodeLayouts, graphLayouts)
        }
        if (directLoops.isNotEmpty()) {
            val others = resolvedEdgeEndpointsById
                .filter { (id, ends) -> id in edgeRoutesByEdgeId && ends.first != ends.second }
                .map { (id, ends) -> RouterEdge(id, ends.first, ends.second) }
            edgeRoutesByEdgeId.putAll(config.edgeRouter.selfLoopRoutes(routerNodes, directLoops, others, edgeRoutesByEdgeId))
        }
        if (routeEdges && routerEdges.isNotEmpty()) {
            edgeRoutesByEdgeId.keys.removeAll(routerEdges.map { it.id }.toSet())
            // Edges between two cells of one GRID level run inside the cells or along the grid lines (spec H12 v1.12).
            val gridRoutes = routeGridEdges(
                routerEdges, nodeLayouts, graphLayouts, containerMetricsByNodeId, sideRules, portLabelBounds, index.outlineById
            )
            edgeRoutesByEdgeId.putAll(gridRoutes)
            anchorsByEdgeId.keys.removeAll(gridRoutes.keys)
            val routedEdges = routerEdges.filter { it.id !in gridRoutes }
            var orthogonalEdges: List<RouterEdge> = routedEdges
            var fixedLines = FixedLines.NONE
            if (state.routing == EdgeRouting.BUS && routedEdges.isNotEmpty()) {
                val edgesById = allEdges.associateBy { it.id }
                val busResult = config.busRouter.route(
                    nodes = routerNodes,
                    edges = routedEdges.map { e ->
                        val group = edgesById[e.id]?.busGroup
                        val content = state.edgeContentById[e.id]
                        // Edges share a bus at a node only when they look the same there.
                        BusRouterEdge(
                            e.id, e.sourceId, e.targetId, sourceKey = group to content?.startSymbol, targetKey = group to content?.endSymbol,
                            sourceSides = sideRules.allowedSides(e.id, true)?.toSet(),
                            targetSides = sideRules.allowedSides(e.id, false)?.toSet()
                        )
                    },
                    hintsByNodeId = collectBusHints(rootPlan)
                )
                edgeRoutesByEdgeId.putAll(busResult.routesByEdgeId)
                edgeBuses = busResult.buses
                val unrouted = busResult.unroutedEdgeIds.toSet()
                if (!sideRules.isEmpty) {
                    val busAnchors = busEdgeEndAnchors(sideRules, busResult.routesByEdgeId)
                    anchorsByEdgeId.putAll(
                        edgeEndAnchors(
                            sideRules, resolvedEdgeEndpointsById, nodeLayouts, index.outlineById,
                            skipEdgeIds = busResult.routesByEdgeId.keys,
                            occupiedAlong = occupiedAlong(busAnchors, resolvedEdgeEndpointsById),
                            minGap = config.edgeRouter.edgeSpacing
                        )
                    )
                }
                fixedLines = fixedLinesOf(busResult.routesByEdgeId, routedEdges, nodeLayouts)
                orthogonalEdges = routedEdges.filter { it.id in unrouted }.map { e ->
                    anchorsByEdgeId[e.id]?.let { e.copy(sourceAnchor = it.source, targetAnchor = it.target) } ?: e
                }
            }
            if (orthogonalEdges.isNotEmpty()) {
                val routed = config.edgeRouter.route(routerNodes, orthogonalEdges, fixedLines)
                edgeRoutesByEdgeId.putAll(routed)
                // The router may have moved anchored ends along their side (shared segments, end symbols).
                orthogonalEdges.filter { null != it.sourceAnchor || null != it.targetAnchor }.forEach { e ->
                    val route = routed[e.id]?.takeIf { 2 <= it.size } ?: return@forEach
                    anchorsByEdgeId[e.id] = EdgeEndAnchors(
                        e.sourceAnchor?.copy(point = route.first()),
                        e.targetAnchor?.copy(point = route.last())
                    )
                }
            }
        }

        fitRouteEndsToOutlines(edgeRoutesByEdgeId, resolvedEdgeEndpointsById, nodeLayouts, index.outlineById, anchorsByEdgeId)
        if (EdgeRouting.BUS == state.routing && !sideRules.isEmpty) {
            // Where the bus routes meet the restricted nodes, after fitting their ends to the outlines.
            val busEdgeIds = edgeBuses.flatMap { it.edgeIds }.toSet()
            anchorsByEdgeId.putAll(busEdgeEndAnchors(sideRules, edgeRoutesByEdgeId.filterKeys { it in busEdgeIds }))
        }

        // Edges on edges, after the edges they are on.
        val endsOnEdges = if (routeEdges || EdgeRouting.DIRECT == state.routing) {
            routeEdgesOnEdges(
                state.routing, index, edgeDescriptorsById, collapsedRedirectMap, nodeLayouts, graphLayouts,
                edgeRoutesByEdgeId, resolvedEdgeEndpointsById, { routerNodes }
            )
        } else {
            emptyMap()
        }
        fitRouteEndsToOutlines(edgeRoutesByEdgeId, resolvedEdgeEndpointsById.filterKeys { it in endsOnEdges }, nodeLayouts, index.outlineById, mutableMapOf())

        val resultByGraphId = buildResultsByGraphId(
            graph = state.root,
            graphLayouts = graphLayouts,
            nodeLayouts = nodeLayouts,
            edgeRoutesByEdgeId = edgeRoutesByEdgeId,
            edgeDescriptorsById = edgeDescriptorsById,
            edgeEndpointsByEdgeId = resolvedEdgeEndpointsById
        )
        val rootResult = resultByGraphId.getValue(state.root.id)

        return rootResult.copy(
            nodeLayoutsById = nodeLayouts,
            graphLayoutsById = graphLayouts,
            edgeRoutesByEdgeId = edgeRoutesByEdgeId,
            edgeEndpointsByEdgeId = resolvedEdgeEndpointsById,
            edgeEndAnchorsByEdgeId = anchorsByEdgeId,
            edgeBuses = edgeBuses,
            portLabelBoundsById = portLabelBounds,
            edgeEndsOnEdgesByEdgeId = endsOnEdges,
            edgeAreaByEdgeId = edgeAreas(resolvedEdgeEndpointsById, nodeLayouts, graphLayouts, containerMetricsByNodeId)
        )
    }

    /**
     * Routes the [edges] whose ends are on two different cells of one GRID (tessellated) level, or on their ports, with
     * the [GridEdgeRouter], and returns their routes. The others, and any it cannot route, are left out.
     */
    private fun routeGridEdges(
        edges: List<RouterEdge>,
        nodeLayouts: Map<String, CompoundNodeLayout>,
        graphLayouts: Map<String, CompoundGraphLayout>,
        containerMetricsByNodeId: Map<String, ContainerChildHostMetrics>,
        sideRules: EdgeEndSideRules,
        portLabelBounds: Map<String, CompoundRect>,
        outlineById: Map<String, NodeOutline>
    ): Map<String, List<GraphPoint>> {
        val r = config.edgeRouter
        val inputs = GridEdgeInputs(nodeLayouts, graphLayouts, outlineById, r.margin) { childAreaInsetsOf(it, graphLayouts, containerMetricsByNodeId) }
        val gridEdges = inputs.gridEdges(edges, sideRules)
        if (gridEdges.isEmpty()) return emptyMap()
        val labels = portLabelBounds.keys.sorted().map { id ->
            id to portLabelBounds.getValue(id).let { OrthogonalEdgeRouter.Rect(it.left, it.top, it.right, it.bottom) }
        }
        return GridEdgeRouter(r.margin, r.edgeSpacing, r.bendCost, r.endSymbolGap).route(gridEdges, inputs.allPorts, labels)
    }

    /**
     * Routes the edges that end on other edges, after the edges they end on (an edge on an edge on an edge after
     * that one, and so on), and adds their routes and ends to [routes] and [endpoints]. An end on an edge attaches
     * at its point along that edge's route; an end on an edge hidden in a collapsed container goes to that container.
     * DIRECT routes are straight; the others come from the edge router, leaving the edge they are on at a right angle.
     * Returns where the ends on edges are, by edge id.
     */
    private fun routeEdgesOnEdges(
        routing: EdgeRouting,
        index: CompoundGraphIndex,
        descriptorsById: Map<String, EdgeDescriptor>,
        collapsedRedirectMap: Map<String, String>,
        nodeLayouts: Map<String, CompoundNodeLayout>,
        graphLayouts: Map<String, CompoundGraphLayout>,
        routes: MutableMap<String, List<GraphPoint>>,
        endpoints: MutableMap<String, Pair<String, String>>,
        routerNodes: () -> List<RouterNode>
    ): Map<String, EdgeEndsOnEdges> {
        val pending = descriptorsById.keys.sorted().mapNotNull { index.edgesById[it] }.filter { index.isOnEdge(it) }.toMutableList()
        val result = mutableMapOf<String, EdgeEndsOnEdges>()
        val allowedSides = { n: CompoundNodeLayout, atSource: Boolean -> allowedSidesOf(n, atSource, index, graphLayouts) }
        var progress = true
        while (progress && pending.isNotEmpty()) {
            progress = false
            pending.toList().forEach { edge ->
                val source = onEdgeEnd(edge.sourceId, edge.sourceAlong, index, collapsedRedirectMap, nodeLayouts, routes)
                val target = onEdgeEnd(edge.targetId, edge.targetAlong, index, collapsedRedirectMap, nodeLayouts, routes)
                if (null != source && null != target) {
                    pending.remove(edge)
                    progress = true
                    // Both ends at one node (an edge and a comment both hidden in one collapsed container) is not drawn.
                    if (null == source.nodeId || source.nodeId != target.nodeId) {
                        val owner = graphLayouts[descriptorsById.getValue(edge.id).ownerGraphId]?.containerNodeId
                        routes[edge.id] = onEdgeRoute(routing, index.outlineById, edge.id, owner, source, target, routerNodes, allowedSides)
                        endpoints[edge.id] = (source.nodeId ?: edge.sourceId) to (target.nodeId ?: edge.targetId)
                        result[edge.id] = EdgeEndsOnEdges(source.onEdge, target.onEdge)
                    }
                }
            }
        }
        return result
    }

    /** The sides node [n], if it limits them, allows for the end of an edge leaving it ([atSource]) or coming into it. */
    private fun allowedSidesOf(
        n: CompoundNodeLayout,
        atSource: Boolean,
        index: CompoundGraphIndex,
        graphLayouts: Map<String, CompoundGraphLayout>
    ): List<BorderSide>? = index.modelNodesById[n.nodeId]
        ?.let { if (atSource) it.outgoingSides else it.incomingSides }
        ?.takeIf { it.isNotEmpty() }
        ?.let { sides ->
            val direction = graphLayouts[n.ownerGraphId]?.childLayout?.layerDirection ?: LayerDirection.TOP_DOWN
            FlowSide.entries.filter { it in sides }.map { it.toBorderSide(direction) }
        }

    /**
     * An end of an edge on an edge: at a node ([nodeId], [node]) or at a point on another edge ([onEdge], on a
     * segment at angle [direction]).
     */
    private class OnEdgeEnd(val nodeId: String?, val node: CompoundNodeLayout?, val onEdge: EdgeEndOnEdge?, val direction: Float) {
        val at: GraphPoint
            get() = onEdge?.point ?: node?.let { GraphPoint(it.globalX + it.width / 2.0, it.globalY + it.height / 2.0) } ?: GraphPoint.ZERO
    }

    /**
     * The end named [endId]: a node or port (or the collapsed container hiding it), a point on an edge that is
     * routed, or the collapsed container hiding the edge it names. Null while that edge is not routed yet (or when
     * the end cannot be drawn).
     */
    private fun onEdgeEnd(
        endId: String,
        along: Double,
        index: CompoundGraphIndex,
        collapsedRedirectMap: Map<String, String>,
        nodeLayouts: Map<String, CompoundNodeLayout>,
        routes: Map<String, List<GraphPoint>>
    ): OnEdgeEnd? {
        val route = routes[endId]?.takeIf { index.isEdge(endId) && 2 <= it.size }
        val nodeId = when {
            !index.isEdge(endId) -> collapsedRedirectMap[endId] ?: endId
            null == route -> hiddenIn(endId, index, collapsedRedirectMap, routes)
            else -> null
        }
        return when {
            null != route -> {
                val (point, direction) = pointAlongRoute(route, along * routeLength(route))
                OnEdgeEnd(null, null, EdgeEndOnEdge(endId, along, point), direction)
            }
            else -> nodeId?.let { id -> nodeLayouts[id]?.let { OnEdgeEnd(id, it, null, 0f) } }
        }
    }

    /**
     * The collapsed container that hides ordinary edge [edgeId] (both its ends go to it, or it leads from one of the
     * container's ports into its hidden contents), or null.
     */
    private fun hiddenIn(edgeId: String, index: CompoundGraphIndex, collapsedRedirectMap: Map<String, String>, routes: Map<String, List<GraphPoint>>): String? {
        val edge = index.edgesById[edgeId]?.takeIf { edgeId !in routes && !index.isOnEdge(it) } ?: return null
        val source = collapsedRedirectMap[edge.sourceId]
        val target = collapsedRedirectMap[edge.targetId]
        return when {
            null != source && source == target -> source
            index.leadsIntoHiddenContents(edge.sourceId, edge.targetId, collapsedRedirectMap) -> source ?: target
            else -> null
        }
    }

    /** The route of an edge on an edge: straight for [EdgeRouting.DIRECT] (or when the router finds none), else routed. */
    private fun onEdgeRoute(
        routing: EdgeRouting,
        outlineById: Map<String, NodeOutline>,
        edgeId: String,
        containerId: String?,
        source: OnEdgeEnd,
        target: OnEdgeEnd,
        routerNodes: () -> List<RouterNode>,
        allowedSides: (CompoundNodeLayout, Boolean) -> List<BorderSide>?
    ): List<GraphPoint> {
        val routed = if (EdgeRouting.DIRECT == routing) null else routedOnEdgeRoute(edgeId, containerId, source, target, routerNodes, allowedSides)
        return routed ?: directOnEdgeRoute(source, target, outlineById)
    }

    /** A straight route between two ends of an edge on an edge, from (to) the outline of an end at a node. */
    private fun directOnEdgeRoute(source: OnEdgeEnd, target: OnEdgeEnd, outlineById: Map<String, NodeOutline>): List<GraphPoint> {
        val start = source.node?.let { onOutline(it, target.at, outlineById) } ?: source.at
        val end = target.node?.let { onOutline(it, source.at, outlineById) } ?: target.at
        return collapseConsecutiveDuplicates(listOf(start, end)).map(::normalizePoint)
    }

    /**
     * The edge router's route of an edge on an edge (null if it finds none). For the router an end on an edge is a
     * node of no size at its point, in container [containerId], left at a right angle to that edge; an end at a node
     * leaves the side facing a point on an edge at the other end.
     */
    private fun routedOnEdgeRoute(
        edgeId: String,
        containerId: String?,
        source: OnEdgeEnd,
        target: OnEdgeEnd,
        routerNodes: () -> List<RouterNode>,
        allowedSides: (CompoundNodeLayout, Boolean) -> List<BorderSide>?
    ): List<GraphPoint>? {
        val sourceId = source.nodeId ?: "$edgeId\u0000source"
        val targetId = target.nodeId ?: "$edgeId\u0000target"
        val (sourceAnchor, targetAnchor) = routerAnchors(source, target, allowedSides)
        val pointNodes = listOfNotNull(pointNode(sourceId, source, containerId), pointNode(targetId, target, containerId))
        val routerEdge = RouterEdge(id = edgeId, sourceId = sourceId, targetId = targetId, sourceAnchor = sourceAnchor, targetAnchor = targetAnchor)
        return config.edgeRouter.route(routerNodes() + pointNodes, listOf(routerEdge))[edgeId]?.takeIf { 2 <= it.size }
    }

    /** For the router, an end on an edge as a node of no size at its point, in container [containerId]; null for an end at a node. */
    private fun pointNode(id: String, end: OnEdgeEnd, containerId: String?): RouterNode? =
        end.onEdge?.let { RouterNode(id = id, x = it.point.x, y = it.point.y, width = 0.0, height = 0.0, containerId = containerId) }

    /**
     * The router anchors of the two ends of an edge on an edge: an end on an edge leaves that edge at a right angle,
     * towards the other end; an end at a node leaves the side facing a point on an edge at the other end, of the sides
     * the node allows ([allowedSides]) when it limits them.
     */
    private fun routerAnchors(
        source: OnEdgeEnd,
        target: OnEdgeEnd,
        allowedSides: (CompoundNodeLayout, Boolean) -> List<BorderSide>?
    ): Pair<EdgeEndAnchor?, EdgeEndAnchor?> {
        // A node's side limits do not apply when the point on the edge is inside it (an edge between a container and
        // something inside it), as for edges between nodes (EdgeEndSideRules).
        fun limits(n: CompoundNodeLayout, p: GraphPoint, atSource: Boolean) = if (inside(n, p)) null else allowedSides(n, atSource)
        val sourceNodeAnchor = source.node?.let { n -> target.onEdge?.let { facingAnchor(n, it.point, limits(n, it.point, true)) } }
        val targetNodeAnchor = target.node?.let { n -> source.onEdge?.let { facingAnchor(n, it.point, limits(n, it.point, false)) } }
        val sourceEdgeAnchor = source.onEdge?.let { EdgeEndAnchor(it.point, sideFacing(source.direction, it.point, targetNodeAnchor?.point ?: target.at)) }
        val targetEdgeAnchor = target.onEdge?.let { EdgeEndAnchor(it.point, sideFacing(target.direction, it.point, sourceNodeAnchor?.point ?: source.at)) }
        return (sourceEdgeAnchor ?: sourceNodeAnchor) to (targetEdgeAnchor ?: targetNodeAnchor)
    }

    /** Whether [p] is inside the box of [n] or on its border. */
    private fun inside(n: CompoundNodeLayout, p: GraphPoint): Boolean {
        val acrossX = p.x >= n.globalX - boundaryEpsilon && p.x <= n.globalX + n.width + boundaryEpsilon
        return acrossX && p.y >= n.globalY - boundaryEpsilon && p.y <= n.globalY + n.height + boundaryEpsilon
    }

    /**
     * Where an edge from [node] to point [p] (on another edge) leaves the node: on the side [p] is furthest beyond, level
     * with [p] when that keeps the router's margin from the side's ends, else at the middle of the side. Null for a
     * port (its side is fixed by its owner) or when [p] is not beyond any side. A node that limits its sides
     * ([allowed]) uses the allowed side [p] is furthest beyond, or least behind, whether [p] is beyond it or not.
     */
    private fun facingAnchor(node: CompoundNodeLayout, p: GraphPoint, allowed: List<BorderSide>?): EdgeEndAnchor? {
        val side = (allowed ?: BorderSide.entries).maxBy { beyondSide(node, it, p) }
        val m = config.edgeRouter.margin
        val left = node.globalX
        val top = node.globalY
        val right = left + node.width
        val bottom = top + node.height
        val y = if (p.y >= top + m && p.y <= bottom - m) p.y else (top + bottom) / 2.0
        val x = if (p.x >= left + m && p.x <= right - m) p.x else (left + right) / 2.0
        val point = when (side) {
            BorderSide.LEFT -> GraphPoint(left, y)
            BorderSide.RIGHT -> GraphPoint(right, y)
            BorderSide.TOP -> GraphPoint(x, top)
            BorderSide.BOTTOM -> GraphPoint(x, bottom)
        }
        val usable = null == node.borderHostId && (null != allowed || boundaryEpsilon < beyondSide(node, side, p))
        return if (usable) EdgeEndAnchor(point, side) else null
    }

    /**
     * The port labels as obstacles for the edge routers. An outside label is in the same container as its port,
     * an inside one inside the port's owner, so the edges of that container (or owner) go around it.
     */
    private fun portLabelRouterNodes(
        portLabelBounds: Map<String, CompoundRect>,
        index: CompoundGraphIndex,
        nodeLayouts: Map<String, CompoundNodeLayout>,
        graphLayouts: Map<String, CompoundGraphLayout>
    ): List<RouterNode> = portLabelBounds.keys.sorted().mapNotNull { portId ->
        val port = nodeLayouts[portId]
        val r = portLabelBounds.getValue(portId)
        val inside = PortLabelPlacement.INSIDE == index.portsById[portId]?.labelPlacement
        if (null == port) {
            null
        } else {
            RouterNode(
                id = PORT_LABEL_ROUTER_ID_PREFIX + portId,
                x = r.left,
                y = r.top,
                width = r.right - r.left,
                height = r.bottom - r.top,
                containerId = if (inside) port.borderHostId else graphLayouts[port.ownerGraphId]?.containerNodeId
            )
        }
    }

    /**
     * Moves the ends of each route from the bounding box of its node to the node's outline, along the route's
     * end segment, for nodes and ports whose outline is not a rectangle. An anchored end is moved too (the router
     * may have moved it along its side, off the outline), and its anchor with it.
     */
    private fun fitRouteEndsToOutlines(
        routes: MutableMap<String, List<GraphPoint>>,
        endpointsByEdgeId: Map<String, Pair<String, String>>,
        nodeLayouts: Map<String, CompoundNodeLayout>,
        outlineById: Map<String, NodeOutline>,
        anchorsByEdgeId: MutableMap<String, EdgeEndAnchors>
    ) {
        if (outlineById.isEmpty()) return
        val fitter = RouteEndFitter(nodeLayouts, outlineById)
        endpointsByEdgeId.keys.sorted().forEach { edgeId ->
            val route = routes[edgeId] ?: return@forEach
            if (2 > route.size) return@forEach
            val (sourceId, targetId) = endpointsByEdgeId.getValue(edgeId)
            val result = fitter.fitted(route, sourceId, targetId)
            routes[edgeId] = result
            anchorsByEdgeId[edgeId]?.let { anchors ->
                anchorsByEdgeId[edgeId] = EdgeEndAnchors(anchors.source?.copy(point = result.first()), anchors.target?.copy(point = result.last()))
            }
        }
    }

    /**
     * Where the outline of [port]'s host is at the port's centre (a y for top and bottom, an x for left and
     * right), when the host's outline is not a rectangle; null otherwise.
     */
    private fun borderLineOf(port: CompoundNodeLayout, nodeLayouts: Map<String, CompoundNodeLayout>, outlineById: Map<String, NodeOutline>): Double? {
        val side = port.borderSide
        val outline = port.borderHostId?.let { outlineById[it] }
        val host = port.borderHostId?.let { nodeLayouts[it] }
        val horizontal = BorderSide.TOP == side || BorderSide.BOTTOM == side
        val along = if (horizontal) port.globalX + port.width / 2.0 else port.globalY + port.height / 2.0
        val p = if (null == side || null == outline || null == host) {
            null
        } else {
            outline.pointOnSide(OutlineBox(host.globalX, host.globalY, host.width, host.height), side, along)
        }
        return p?.let { if (horizontal) it.y else it.x }
    }

    /**
     * The bus [routes] as lines the other edges keep clear of: their segments, and where they meet node sides, with
     * the width of the end symbol there (from [edges]).
     */
    private fun fixedLinesOf(routes: Map<String, List<GraphPoint>>, edges: List<RouterEdge>, nodeLayouts: Map<String, CompoundNodeLayout>): FixedLines {
        val edgesById = edges.associateBy { it.id }
        val ends = mutableMapOf<String, MutableSet<FixedEnd>>()
        routes.keys.sorted().forEach { id ->
            val route = routes.getValue(id).takeIf { 2 <= it.size } ?: return@forEach
            val edge = edgesById[id] ?: return@forEach
            listOf(true, false).forEach { atSource ->
                val nodeId = if (atSource) edge.sourceId else edge.targetId
                val n = nodeLayouts[nodeId] ?: return@forEach
                val rect = OrthogonalEdgeRouter.Rect(n.globalX, n.globalY, n.globalX + n.width, n.globalY + n.height)
                val (end, next) = if (atSource) route[0] to route[1] else route.last() to route[route.size - 2]
                val side = sideLeft(rect, end, next) ?: return@forEach
                ends.getOrPut(nodeId) { mutableSetOf() }.add(FixedEnd(side, end, if (atSource) edge.sourceEndWidth else edge.targetEndWidth))
            }
        }
        val segments = routes.keys.sorted().flatMap { id -> routes.getValue(id).zipWithNext() }.distinct()
        return FixedLines(segments, ends.mapValues { it.value.toList() })
    }

    /** The bus hints of a plan and all the plans inside it. */
    private fun collectBusHints(plan: PlannedGraphLayout): Map<String, BusHint> =
        plan.busHintsByNodeId + plan.childPlansById.keys.sorted().flatMap { collectBusHints(plan.childPlansById.getValue(it)).entries }.associate { it.key to it.value }

    private fun planGraph(
        graph: GraphLayoutCompoundGraph,
        /** How the edges are drawn; DIRECT edges keep the bend points of the child layout. */
        routing: EdgeRouting,
        index: CompoundGraphIndex,
        inheritedChildLayout: ChildLayoutAlgorithm,
        containerMetricsByNodeId: Map<String, ContainerChildHostMetrics>,
        leafSizesByNodeId: Map<String, GraphSize>,
        /** The smallest box of nodes and ports that grew in an earlier pass (see [sizesToHoldInsideItems]). */
        minBoxSizesById: Map<String, GraphSize>,
        /** The smallest gap between nodes, by graph level, for levels that widened it for MIDDLE labels. */
        minimumGapByGraphId: Map<String, Double>,
        portLabelSizesById: Map<String, GraphSize>,
        /** Port keep-out boxes by node id (see [layout]). */
        portKeepOutsById: Map<String, List<CompoundRect>>,
        knownBorderSides: Map<String, BorderSide>,
        /** Collects the size of every port, for placing them after the layout. */
        borderSizesById: MutableMap<String, GraphSize>,
        allEdges: List<GraphLayoutCompoundEdge>,
        /** Collects how far each port's own ports stick out of it (left, top, right, bottom). */
        borderFootprintsById: MutableMap<String, List<Double>>,
        /** Centre x of every node and port in an earlier pass (empty in the first pass). */
        earlierCentreXById: Map<String, Double>,
        /** Where the nodes of each graph level were in the previous layout, by graph id then node id. */
        previousByGraphId: Map<String, Map<String, CompoundRect>>
    ): PlannedGraphLayout {
        checkCancelled()
        val effectiveChildLayout = graph.childLayout ?: inheritedChildLayout
        // Only recurse into non-collapsed children; collapsed containers are treated as plain nodes.
        val childPlansById = graph.children.keys.sorted()
            .filter { childId -> !graph.children.getValue(childId).isCollapsed }
            .associateWith { childId ->
                planGraph(
                    graph = graph.children.getValue(childId),
                    routing = routing,
                    index = index,
                    inheritedChildLayout = effectiveChildLayout,
                    containerMetricsByNodeId = containerMetricsByNodeId,
                    leafSizesByNodeId = leafSizesByNodeId,
                    minBoxSizesById = minBoxSizesById,
                    minimumGapByGraphId = minimumGapByGraphId,
                    portLabelSizesById = portLabelSizesById,
                    portKeepOutsById = portKeepOutsById,
                    knownBorderSides = knownBorderSides,
                    borderSizesById = borderSizesById,
                    allEdges = allEdges,
                    borderFootprintsById = borderFootprintsById,
                    earlierCentreXById = earlierCentreXById,
                    previousByGraphId = previousByGraphId
                )
            }

        // All container node IDs regardless of collapse state (used for isContainer flag).
        val containerNodeIds = graph.nodes.keys.filter { it in graph.children }.toSet()

        val nodes = graph.nodes.values.sortedBy { it.id }
        // Ports are not laid out with the nodes; they are placed on their owner's border afterwards.
        val ownSizesById = nodes.associate { node ->
            val childPlan = childPlansById[node.id]
            val metrics = containerMetricsByNodeId[node.id] ?: fallbackContainerMetrics(childPlan)
            val paddingHintWidth = node.containerPaddingHint?.let { it.left+it.right } ?: 0.0
            val paddingHintHeight = node.containerPaddingHint?.let { it.top+it.bottom } ?: 0.0
            // A measured node takes its content size, never smaller than its hints; an expanded container
            // is also large enough for its children. Until it is measured the default size is used when there is no hint.
            val measured = leafSizesByNodeId[node.id]
            // Hints written for TOP_DOWN are swapped on a LEFT_RIGHT level when the node asks for it.
            val swapHints = node.hintsFollowFlow && LayerDirection.LEFT_RIGHT == effectiveChildLayout.layerDirection
            val nodeWidthHint = if (swapHints) node.heightHint else node.widthHint
            val nodeHeightHint = if (swapHints) node.widthHint else node.heightHint
            val widthHint = if (measured != null) max(nodeWidthHint ?: 0.0, measured.width) else (nodeWidthHint ?: config.defaultNodeWidth)
            val heightHint = if (measured != null) max(nodeHeightHint ?: 0.0, measured.height) else (nodeHeightHint ?: config.defaultNodeHeight)
            val width = max(
                widthHint,
                (childPlan?.contentWidth ?: 0.0) + metrics.originX + metrics.insetRight
            ) + paddingHintWidth
            val height = max(
                heightHint,
                (childPlan?.contentHeight ?: 0.0) + metrics.originY + metrics.insetBottom
            ) + paddingHintHeight
            node.id to GraphSize(width, height)
        }
        // A port takes its measured content size, never smaller than its hints.
        val allPorts = mutableListOf<GraphLayoutCompoundPort>()
        fun collectNested(list: List<GraphLayoutCompoundPort>) {
            list.forEach { allPorts.add(it); collectNested(it.ports) }
        }
        nodes.forEach { collectNested(it.ports) }
        val baseSizeById = allPorts.associate { port ->
            val measured = leafSizesByNodeId[port.id]
            val w = if (measured != null) max(port.widthHint ?: 0.0, measured.width) else (port.widthHint ?: config.defaultPortWidth)
            val h = if (measured != null) max(port.heightHint ?: 0.0, measured.height) else (port.heightHint ?: config.defaultPortHeight)
            port.id to GraphSize(w, h)
        }
        // A port with ports of its own grows to fit them, like any host; its footprint is how far they stick out.
        val portSizesById = mutableMapOf<String, GraphSize>()
        fun sizeOf(port: GraphLayoutCompoundPort): GraphSize = portSizesById[port.id] ?: run {
            val base = baseSizeById.getValue(port.id)
            val size = if (port.ports.isEmpty()) {
                borderFootprintsById[port.id] = listOf(0.0, 0.0, 0.0, 0.0)
                base
            } else {
                val req = sideRequirements(port.ports, knownBorderSides, ::sizeOf, borderFootprintsById, portLabelSizesById)
                borderFootprintsById[port.id] = req.outside
                val grown = minBoxSizesById[port.id] ?: GraphSize(0.0, 0.0)
                val extra = keepOutExtra(portKeepOutsById[port.id].orEmpty(), req, base, 0.0)
                GraphSize(
                    maxOf(base.width, req.needed(1) + extra[1], req.needed(3) + extra[3], max(req.inside[0], req.inside[2]), grown.width),
                    maxOf(base.height, req.needed(0) + extra[0], req.needed(2) + extra[2], max(req.inside[1], req.inside[3]), grown.height)
                )
            }
            portSizesById[port.id] = size
            size
        }
        allPorts.forEach { sizeOf(it) }
        borderSizesById.putAll(portSizesById)

        // An owner must be long enough on each side for its ports there, and the layout reserves
        // room around it for the part of them that sticks out.
        val hostInsetsById = mutableMapOf<String, List<Double>>()
        val hostInnerInsetsById = mutableMapOf<String, List<Double>>()
        val hostMinSizeById = mutableMapOf<String, GraphSize>()
        nodes.filter { it.ports.isNotEmpty() }.forEach { owner ->
            val hostId = owner.id
            val req = sideRequirements(owner.ports, knownBorderSides, ::sizeOf, borderFootprintsById, portLabelSizesById)
            hostInsetsById[hostId] = req.outside
            // In a container, children keep clear of the ports, with a channel for edges between them
            // (wider than the router keeps clear of both), and left and right ports stay beside the child
            // area (not beside a header).
            val hostIsContainer = hostId in childPlansById
            val headerHeight = if (hostIsContainer) (containerMetricsByNodeId[hostId] ?: fallbackContainerMetrics(childPlansById[hostId])).originY else 0.0
            if (hostIsContainer) {
                hostInnerInsetsById[hostId] = req.inside.mapIndexed { i, d -> if (req.counts[i] == 0) 0.0 else d + 2 * config.edgeRouter.margin + borderNodeGap }
            }
            // A node (not a container, whose children keep clear of its ports) is also deep enough across for what its
            // ports and inside labels reach in from each side, so nothing sticks out of the far side. Items reaching in
            // from opposite sides at the same place along them can still overlap each other; no hard constraint asks
            // for more, so the node is not made deep enough for both.
            val across = if (hostIsContainer) GraphSize(0.0, 0.0) else GraphSize(max(req.inside[0], req.inside[2]), max(req.inside[1], req.inside[3]))
            val grown = minBoxSizesById[hostId] ?: GraphSize(0.0, 0.0)
            // Each side is also long enough for the parts of it its port keep-out boxes block.
            val extra = keepOutExtra(portKeepOutsById[hostId].orEmpty(), req, ownSizesById.getValue(hostId), headerHeight)
            hostMinSizeById[hostId] = GraphSize(
                maxOf(req.needed(1) + extra[1], req.needed(3) + extra[3], across.width, grown.width),
                maxOf(req.needed(0) + extra[0], req.needed(2) + extra[2], across.height, grown.height)
            )
        }
        reserveSelfLoopRoom(nodes, allEdges, effectiveChildLayout.layerDirection, knownBorderSides, hostInsetsById)
        val nodeSizesById = nodes.associate { node ->
            val inner = hostInnerInsetsById[node.id] ?: listOf(0.0, 0.0, 0.0, 0.0)
            val (w, h) = ownSizesById.getValue(node.id).let { (w, h) -> (w + inner[0] + inner[2]) to (h + inner[1] + inner[3]) }
            // A container may also have grown for the MIDDLE labels of its edges (see sizesForMiddleLabels).
            val min = (hostMinSizeById[node.id] ?: GraphSize(0.0, 0.0)).let { m ->
                minBoxSizesById[node.id]?.takeIf { node.id in childPlansById }?.let { g -> GraphSize(max(m.width, g.width), max(m.height, g.height)) } ?: m
            }
            val insets = hostInsetsById[node.id] ?: listOf(0.0, 0.0, 0.0, 0.0)
            node.id to GraphSize(max(w, min.width) + insets[0] + insets[2], max(h, min.height) + insets[1] + insets[3])
        }

        val childOriginByContainerNodeId = childPlansById.keys.associateWith { childId ->
            val childPlan = childPlansById[childId]
            val metrics = containerMetricsByNodeId[childId] ?: fallbackContainerMetrics(childPlan)
            GraphPoint(metrics.originX, metrics.originY)
        }
        // Space a container keeps to the right of its children (measured inset plus padding hint).
        val childTrailingXByContainerNodeId = childPlansById.keys.associateWith { childId ->
            val metrics = containerMetricsByNodeId[childId] ?: fallbackContainerMetrics(childPlansById[childId])
            val paddingHintWidth = graph.nodes[childId]?.containerPaddingHint?.let { it.left + it.right } ?: 0.0
            metrics.insetRight + paddingHintWidth
        }

        val edges = graph.edges.values
            .sortedBy { it.id }
            .mapNotNull { edge ->
                val sourceNodeId = projectToLevelNode(graph.id, edge.sourceId, index)
                val targetNodeId = projectToLevelNode(graph.id, edge.targetId, index)
                if (sourceNodeId != null && targetNodeId != null && sourceNodeId != targetNodeId &&
                    sourceNodeId in graph.nodes && targetNodeId in graph.nodes
                ) {
                    ChildLayoutEdge(edge.id, sourceNodeId, targetNodeId)
                } else {
                    null
                }
            }

        // Edges of this level that end on another of its edges, with the node at their other end.
        val levelEdgeIds = edges.map { it.id }.toSet()
        val attachments = graph.edges.values.sortedBy { it.id }.mapNotNull { edge ->
            val (nodeEndId, hostId, along) = when {
                index.isEdge(edge.targetId) && !index.isEdge(edge.sourceId) -> Triple(edge.sourceId, edge.targetId, edge.targetAlong)
                index.isEdge(edge.sourceId) && !index.isEdge(edge.targetId) -> Triple(edge.targetId, edge.sourceId, edge.sourceAlong)
                else -> return@mapNotNull null
            }
            val nodeId = projectToLevelNode(graph.id, nodeEndId, index)
            if (hostId in levelEdgeIds && null != nodeId && nodeId in graph.nodes) ChildLayoutEdgeAttachment(edge.id, nodeId, hostId, along) else null
        }

        // Ports of the container whose child graph this is are visible inside it too: a child connected to
        // a port on the left side is pulled to the left, and to the right for a port on the right.
        // Likewise a node connected to a port on the left or right side of a sibling node is pulled to that
        // side, so its edge does not cross the edges of the sibling's other ports.
        val pullById = mutableMapOf<String, Double>()
        allEdges.forEach { edge ->
            listOf(edge.sourceId to edge.targetId, edge.targetId to edge.sourceId).forEach { (endId, otherId) ->
                // The port on its owner itself (for a port on a port, the outer one).
                var portId = endId
                while (index.borderHostByNodeId[portId] in index.portsById) portId = index.borderHostByNodeId.getValue(portId)
                val ownerId = index.borderHostByNodeId[portId] ?: return@forEach
                if (ownerId != graph.id && ownerId !in graph.nodes) return@forEach
                val port = index.portsById.getValue(portId)
                val sign = when (port.side ?: knownBorderSides[portId]) {
                    BorderSide.LEFT -> -1.0
                    BorderSide.RIGHT -> 1.0
                    else -> return@forEach
                }
                val other = projectToLevelNode(graph.id, otherId, index) ?: return@forEach
                if (other in graph.nodes && other != ownerId) pullById[other] = (pullById[other] ?: 0.0) + sign
            }
        }
        // A child connected to a node outside this container is pulled towards the side of the container
        // where that node was in the earlier pass, so edges into the container do not cross each other.
        // (Ends on the container's own ports are handled above.)
        val containerCentreX = earlierCentreXById[graph.id]
        if (containerCentreX != null) {
            allEdges.forEach { edge ->
                listOf(edge.sourceId to edge.targetId, edge.targetId to edge.sourceId).forEach { (endId, otherId) ->
                    val child = projectToLevelNode(graph.id, endId, index) ?: return@forEach
                    if (child !in graph.nodes || projectToLevelNode(graph.id, otherId, index) != null) return@forEach
                    var otherOwner = otherId
                    while (true) otherOwner = index.borderHostByNodeId[otherOwner] ?: break
                    if (otherOwner == graph.id) return@forEach
                    val otherX = earlierCentreXById[otherId] ?: return@forEach
                    val sign = if (otherX < containerCentreX) -1.0 else if (otherX > containerCentreX) 1.0 else return@forEach
                    pullById[child] = (pullById[child] ?: 0.0) + sign
                }
            }
        }

        val laidOut = effectiveChildLayout.layout(
            ChildLayoutInput(
                graphId = graph.id,
                nodes = nodes,
                nodeSizesById = nodeSizesById,
                edges = edges,
                horizontalPullById = pullById,
                previousBoundsById = previousByGraphId[graph.id].orEmpty().filterKeys { it in graph.nodes },
                edgeAttachments = attachments,
                minimumGap = max(config.edgeRouter.margin, minimumGapByGraphId[graph.id] ?: 0.0)
            )
        )

        // DIRECT edges are drawn through the child layout's bend points, which can lie beyond the nodes; the content
        // holds them too, so the edges stay inside the container. The other routings route the edges again.
        val bends = if (EdgeRouting.DIRECT == routing) laidOut.edgeRoutesByEdgeId.values.flatten() else emptyList()
        return PlannedGraphLayout(
            graphId = graph.id,
            childLayout = effectiveChildLayout,
            childOriginByContainerNodeId = childOriginByContainerNodeId,
            childTrailingXByContainerNodeId = childTrailingXByContainerNodeId,
            nodeOrder = nodes,
            nodeSizesById = laidOut.nodeSizesById,
            nodeTopLeftById = laidOut.nodeTopLeftById,
            edgeRoutesByEdgeId = laidOut.edgeRoutesByEdgeId,
            childPlansById = childPlansById,
            containerNodeIds = containerNodeIds,
            contentWidth = max(laidOut.contentWidth, bends.maxOfOrNull { it.x } ?: 0.0),
            contentHeight = max(laidOut.contentHeight, bends.maxOfOrNull { it.y } ?: 0.0),
            hostInsetsById = hostInsetsById,
            hostInnerInsetsById = hostInnerInsetsById,
            busHintsByNodeId = laidOut.busHintsByNodeId
        )
    }

    private fun materialize(
        plan: PlannedGraphLayout,
        parentGraphId: String?,
        containerNodeId: String?,
        localOffset: GraphPoint,
        globalOffset: GraphPoint,
        nodeLayouts: MutableMap<String, CompoundNodeLayout>,
        /** Horizontal shift of the children inside the container's child area (included in the offsets). */
        centring: Double = 0.0,
        /** Vertical shift of the children inside the container's child area (included in the offsets). */
        shiftY: Double = 0.0,
        graphLayouts: MutableMap<String, CompoundGraphLayout>,
        edgeRoutesByEdgeId: MutableMap<String, List<GraphPoint>>
    ) {
        graphLayouts[plan.graphId] = CompoundGraphLayout(
            graphId = plan.graphId,
            parentGraphId = parentGraphId,
            containerNodeId = containerNodeId,
            localOffsetX = localOffset.x,
            localOffsetY = localOffset.y,
            globalOffsetX = globalOffset.x,
            globalOffsetY = globalOffset.y,
            contentWidth = plan.contentWidth,
            contentHeight = plan.contentHeight,
            childLayout = plan.childLayout,
            centringX = centring,
            shiftY = shiftY
        )

        plan.nodeOrder.forEach { node ->
            // A host is inset by the room reserved for its border nodes.
            val insets = plan.hostInsetsById[node.id] ?: listOf(0.0, 0.0, 0.0, 0.0)
            val laidOutTopLeft = plan.nodeTopLeftById.getValue(node.id)
            val localTopLeft = GraphPoint(laidOutTopLeft.x + insets[0], laidOutTopLeft.y + insets[1])
            val globalTopLeft = globalOffset + localTopLeft
            val laidOutSize = plan.nodeSizesById.getValue(node.id)
            val size = GraphSize(laidOutSize.width - insets[0] - insets[2], laidOutSize.height - insets[1] - insets[3])

            nodeLayouts[node.id] = CompoundNodeLayout(
                nodeId = node.id,
                ownerGraphId = plan.graphId,
                localX = localTopLeft.x,
                localY = localTopLeft.y,
                globalX = globalTopLeft.x,
                globalY = globalTopLeft.y,
                width = size.width,
                height = size.height,
                isContainer = node.id in plan.containerNodeIds
            )
        }

        plan.edgeRoutesByEdgeId.forEach { (edgeId, route) ->
            edgeRoutesByEdgeId[edgeId] = route.map { point ->
                point + globalOffset
            }
        }

        plan.childPlansById.keys.sorted().forEach { childId ->
            val childPlan = plan.childPlansById.getValue(childId)
            val childContainer = nodeLayouts[childId] ?: return@forEach
            val origin = plan.childOriginByContainerNodeId[childId] ?: GraphPoint.ZERO
            // When the container is wider than its children (e.g. a long name), centre them horizontally.
            // Room kept for border nodes that reach into the container.
            val inner = plan.hostInnerInsetsById[childId] ?: listOf(0.0, 0.0, 0.0, 0.0)
            val available = childContainer.width - origin.x - (plan.childTrailingXByContainerNodeId[childId] ?: 0.0) - inner[0] - inner[2]
            // Tessellated children fill the area instead (spec 6.3), so they are not centred.
            val centring = inner[0] + if (childPlan.childLayout == TessellateChildLayout) 0.0 else max(0.0, (available - childPlan.contentWidth) / 2.0)
            val shiftY = inner[1]
            val childOrigin = GraphPoint(origin.x + centring, origin.y + shiftY)
            val childLocalOffset = GraphPoint(childContainer.localX, childContainer.localY) + childOrigin
            val childGlobalOffset = GraphPoint(childContainer.globalX, childContainer.globalY) + childOrigin

            materialize(
                plan = childPlan,
                parentGraphId = plan.graphId,
                containerNodeId = childId,
                localOffset = childLocalOffset,
                globalOffset = childGlobalOffset,
                nodeLayouts = nodeLayouts,
                centring = centring,
                shiftY = shiftY,
                graphLayouts = graphLayouts,
                edgeRoutesByEdgeId = edgeRoutesByEdgeId
            )
        }
    }

    // ── Border nodes ────────────────────────────────────────────────────────

    /** Space between border nodes on the same side, and between them and the corners. */
    private val borderNodeGap = 8.0

    private companion object {
        /** How many times ports are placed again so that the two ports of an edge between ports line up. */
        const val PORT_ALIGN_PASSES = 3

        /** How many more times a layout is made with nodes grown so that nothing comes out of their far side. */
        const val INSIDE_ROOM_PASSES = 3
    }

    private fun labelGaps(portAlong: Double) = PortLabelGaps.of(portAlong, config.portLabelGap, config.edgeRouter.margin)

    /** Index into (left, top, right, bottom) lists. */
    private fun sideIndex(side: BorderSide): Int = when (side) {
        BorderSide.LEFT -> 0
        BorderSide.TOP -> 1
        BorderSide.RIGHT -> 2
        BorderSide.BOTTOM -> 3
    }

    /**
     * Keeps room in the layout beside each of [nodes] with self loops, so that the loops (placed after routing, see
     * [SelfLoopPlacer]) stay inside the node's container and clear of other nodes. The room is on a side across the
     * flow of [direction] (right then left, or bottom then top) that has no ports sticking out. Loops on a port of a
     * node go out of the port's side ([knownBorderSides] when the port leaves it free), so the room is beyond the
     * port there. The room is added to [hostInsetsById] (left, top, right, bottom).
     */
    private fun reserveSelfLoopRoom(
        nodes: List<GraphLayoutCompoundNode>,
        allEdges: List<GraphLayoutCompoundEdge>,
        direction: LayerDirection,
        knownBorderSides: Map<String, BorderSide>,
        hostInsetsById: MutableMap<String, List<Double>>
    ) {
        val loopsById = loopCountsById(nodes, allEdges)
        if (loopsById.isEmpty()) return
        val placer = SelfLoopPlacer(config.edgeRouter.margin, config.edgeRouter.edgeSpacing)
        val preferred = if (LayerDirection.LEFT_RIGHT == direction) listOf(3, 1) else listOf(2, 0)
        nodes.forEach { node ->
            val insets = (hostInsetsById[node.id] ?: listOf(0.0, 0.0, 0.0, 0.0)).toMutableList()
            loopsById[node.id]?.let { count ->
                val side = preferred.firstOrNull { 0.0 == insets[it] } ?: preferred[0]
                insets[side] = max(insets[side], placer.room(count))
            }
            val portRoom = DoubleArray(4)
            node.ports.forEach { port ->
                val count = loopsById[port.id] ?: return@forEach
                val side = port.side ?: knownBorderSides[port.id] ?: return@forEach
                portRoom[sideIndex(side)] = max(portRoom[sideIndex(side)], placer.room(count))
            }
            portRoom.indices.forEach { i -> insets[i] += portRoom[i] }
            if (insets.any { 0.0 < it }) hostInsetsById[node.id] = insets
        }
    }

    /** How many self loops, and edges between a port and its owner (drawn like loops out of the port), each of [nodes] and their ports has. */
    private fun loopCountsById(nodes: List<GraphLayoutCompoundNode>, allEdges: List<GraphLayoutCompoundEdge>): Map<String, Int> {
        val ownerByPortId = nodes.flatMap { node -> node.ports.map { it.id to node.id } }.toMap()
        return allEdges.mapNotNull { e ->
            when {
                e.sourceId == e.targetId -> e.sourceId
                e.targetId == ownerByPortId[e.sourceId] -> e.sourceId
                e.sourceId == ownerByPortId[e.targetId] -> e.targetId
                else -> null
            }
        }.groupingBy { it }.eachCount()
    }

    /** What a set of ports needs from the node they are on, per side (left, top, right, bottom). */
    private class SideRequirements(
        /** How far they stick out of the node. */
        val outside: List<Double>,
        /** How far they reach into the node. */
        val inside: List<Double>,
        val lengths: List<Double>,
        val counts: List<Int>,
        private val gap: Double
    ) {
        /** The length a side needs for its ports, with gaps between them and at the corners. */
        fun needed(i: Int) = if (counts[i] == 0) 0.0 else lengths[i] + gap * (counts[i] + 1)
    }

    /**
     * How much longer than [SideRequirements.needed] each side (left, top, right, bottom) of a host of [size] must be:
     * [header] on the left and right sides (ports there stay below a container's header), and, on a side with ports,
     * each part of it a port keep-out box in [boxes] blocks, beyond the header, with a gap.
     *
     * Only the parts of the boxes within [size] (the host's own size: its measured content, not grown for its ports)
     * count. The boxes were measured in the host as last laid out, so a box whose size follows the host's size would
     * otherwise grow the host again on every layout.
     */
    private fun keepOutExtra(boxes: List<CompoundRect>, req: SideRequirements, size: GraphSize, header: Double): List<Double> =
        listOf(BorderSide.LEFT, BorderSide.TOP, BorderSide.RIGHT, BorderSide.BOTTOM).map { side ->
            val i = sideIndex(side)
            val base = if (BorderSide.LEFT == side || BorderSide.RIGHT == side) header else 0.0
            if (0 == req.counts[i] || boxes.isEmpty()) {
                base
            } else {
                val sideLength = if (BorderSide.LEFT == side || BorderSide.RIGHT == side) size.height else size.width
                base + portKeepOutSpans(boxes, side, size.width, size.height, req.inside[i] + borderNodeGap, sideLength)
                    .sumOf { span -> (min(span.end, sideLength) - max(span.start, base)).let { if (0.0 < it) it + borderNodeGap else 0.0 } }
            }
        }

    /** Ports whose side is not known yet (free, before the first pass chooses it) are left out. */
    private fun sideRequirements(
        ports: List<GraphLayoutCompoundPort>,
        knownBorderSides: Map<String, BorderSide>,
        sizeOf: (GraphLayoutCompoundPort) -> GraphSize,
        footprints: Map<String, List<Double>>,
        portLabelSizesById: Map<String, GraphSize>
    ): SideRequirements {
        val outside = DoubleArray(4)
        val inside = DoubleArray(4)
        val lengths = DoubleArray(4)
        val counts = IntArray(4)
        ports.forEach { port ->
            val side = port.side ?: knownBorderSides[port.id] ?: return@forEach
            val (w, h) = sizeOf(port)
            val fp = footprints[port.id] ?: listOf(0.0, 0.0, 0.0, 0.0)
            val i = sideIndex(side)
            val horizontal = side == BorderSide.TOP || side == BorderSide.BOTTOM
            val depth = if (horizontal) h else w
            // Along the side, the port's own ports on its ends take room too.
            val length = if (horizontal) w + fp[0] + fp[2] else h + fp[1] + fp[3]
            val out = outsideDepth(depth, port.placement)
            outside[i] = max(outside[i], out + fp[i])
            inside[i] = max(inside[i], depth - out + fp[(i + 2) % 4])
            lengths[i] += length
            counts[i]++
            // A label goes beside the port, outside or inside the node.
            portLabelSizesById[port.id]?.let { label ->
                val labelDepth = if (horizontal) label.height else label.width
                lengths[i] += (if (horizontal) label.width else label.height) + labelGaps(if (horizontal) w else h).total
                if (PortLabelPlacement.OUTSIDE == port.labelPlacement) outside[i] = max(outside[i], labelDepth) else inside[i] = max(inside[i], labelDepth)
            }
        }
        return SideRequirements(outside.toList(), inside.toList(), lengths.toList(), counts.toList(), borderNodeGap)
    }

    /** How far a border node of the given depth sticks out of its host. */
    private fun outsideDepth(depth: Double, placement: BorderPlacement): Double = when (placement) {
        BorderPlacement.STRADDLE -> depth / 2.0
        BorderPlacement.INSIDE -> 0.0
        BorderPlacement.OUTSIDE -> depth
    }

    /**
     * Places every border node on its host's border, once the hosts and the nodes they connect to are placed.
     *
     * A free side faces the nodes the border node connects to (on average). Along the side, border nodes
     * are ordered by, and placed as close as they can be to, the position of those nodes.
     */
    private fun placeBorderNodes(
        root: GraphLayoutCompoundGraph,
        index: CompoundGraphIndex,
        knownBorderSides: Map<String, BorderSide>,
        borderSizesById: Map<String, GraphSize>,
        borderFootprintsById: Map<String, List<Double>>,
        edgeDescriptors: Collection<EdgeDescriptor>,
        collapsedRedirectMap: Map<String, String>,
        nodeLayouts: MutableMap<String, CompoundNodeLayout>,
        graphLayouts: Map<String, CompoundGraphLayout>,
        portLabelSizesById: Map<String, GraphSize>,
        /** Port keep-out boxes by node id (see [layout]). */
        portKeepOutsById: Map<String, List<CompoundRect>>,
        /** Collects where the label of each port that has one is. */
        portLabelBounds: MutableMap<String, CompoundRect>
    ) {
        val borderNodes = mutableListOf<Triple<GraphLayoutCompoundPort, String, String>>() // port, owner id, owner's graph id
        fun walk(graph: GraphLayoutCompoundGraph) {
            graph.nodes.values.sortedBy { it.id }.forEach { owner -> owner.ports.forEach { borderNodes.add(Triple(it, owner.id, graph.id)) } }
            graph.children.values.filter { !it.isCollapsed }.forEach(::walk)
        }
        walk(root)
        if (borderNodes.isEmpty()) return

        fun centreOf(id: String): GraphPoint? {
            val resolved = collapsedRedirectMap[id] ?: id
            // A port that is not placed yet: the nearest placed node it is on stands in for it.
            var id2: String? = resolved
            var n: CompoundNodeLayout? = null
            while (id2 != null && n == null) {
                n = nodeLayouts[id2]
                id2 = index.borderHostByNodeId[id2]
            }
            if (n == null) return null
            return GraphPoint(n.globalX + n.width / 2.0, n.globalY + n.height / 2.0)
        }

        // Centres of the nodes at the other end of each border node's edges; a port that is not placed yet stands for
        // its owner.
        val otherEndIds = mutableMapOf<String, MutableList<String>>()
        edgeDescriptors.sortedBy { it.edgeId }.filter { !index.leadsIntoHiddenContents(it.sourceId, it.targetId, collapsedRedirectMap) }.forEach { e ->
            if (e.sourceId in index.borderHostByNodeId) otherEndIds.getOrPut(e.sourceId) { mutableListOf() }.add(e.targetId)
            if (e.targetId in index.borderHostByNodeId) otherEndIds.getOrPut(e.targetId) { mutableListOf() }.add(e.sourceId)
        }
        val firstEnds = otherEndIds.mapValues { (_, ids) -> ids.mapNotNull { centreOf(it) } }
        // Sides and order along them chosen when the ports were first placed; kept when they are placed again (the layout
        // made room for them, and a new order could make edges cross).
        val placedSides = mutableMapOf<String, BorderSide>()
        val placedAlong = mutableMapOf<String, Double>()
        // The side of its port each label went on the first time, kept likewise.
        val labelSides = mutableMapOf<String, Boolean>()

        // Once the ports are placed, a port whose only edge goes to another port aims at that port: at the point midway
        // between them when that port has only this edge too and got where it aimed last time (so both line up where
        // their owners leave room), else at where that port is. Every other port keeps what it aimed at.
        val lastAims = mutableMapOf<String, GraphPoint>()
        fun alongOf(portId: String, p: GraphPoint) = if (BorderSide.LEFT == placedSides[portId] || BorderSide.RIGHT == placedSides[portId]) p.y else p.x
        fun reachedAim(portId: String, at: GraphPoint): Boolean =
            lastAims[portId]?.let { boundaryEpsilon > abs(alongOf(portId, it) - alongOf(portId, at)) } ?: true
        fun alignedEnds(): Map<String, List<GraphPoint>> = firstEnds.mapValues { (portId, ends) ->
            val otherId = otherEndIds.getValue(portId).singleOrNull()?.let { collapsedRedirectMap[it] ?: it }
            val own = centreOf(portId)
            val other = otherId?.takeIf { it in index.borderHostByNodeId }?.let { centreOf(it) }
            when {
                null == own || null == other -> ends
                1 == otherEndIds[otherId]?.size && reachedAim(otherId, other) -> listOf(GraphPoint((own.x + other.x) / 2.0, (own.y + other.y) / 2.0))
                else -> listOf(other)
            }
        }.also { aims -> aims.forEach { (id, ends) -> ends.singleOrNull()?.let { lastAims[id] = it } } }
        var otherEnds = firstEnds

        // A port's own ports connect through it, so their other ends count for it too.
        fun endsWithNested(id: String): List<GraphPoint> =
            otherEnds[id].orEmpty() + index.portsById[id]?.ports.orEmpty().flatMap { endsWithNested(it.id) }

        data class Item(val node: GraphLayoutCompoundPort, val ownerGraphId: String, val host: CompoundNodeLayout, val side: BorderSide, val ideal: Double)

        fun placeLevel(levelNodes: List<Triple<GraphLayoutCompoundPort, String, String>>) {
            val items = mutableListOf<Item>()
            val countBySide = mutableMapOf<Pair<String, BorderSide>, Int>()
            // Connected border nodes first, so unconnected ones can go to the least used side.
            val ordered = levelNodes.sortedWith(compareBy({ if (endsWithNested(it.first.id).isEmpty()) 1 else 0 }, { it.first.id }))
            ordered.forEach { (node, hostId, ownerGraphId) ->
                val host = nodeLayouts[hostId] ?: return@forEach
                val hostCx = host.globalX + host.width / 2.0
                val hostCy = host.globalY + host.height / 2.0
                val ends = endsWithNested(node.id)
                val meanX = if (ends.isEmpty()) hostCx else ends.sumOf { it.x } / ends.size
                val meanY = if (ends.isEmpty()) hostCy else ends.sumOf { it.y } / ends.size
                val chosen = node.side ?: placedSides[node.id] ?: knownBorderSides[node.id] ?: if (ends.isEmpty()) {
                    listOf(BorderSide.RIGHT, BorderSide.LEFT, BorderSide.BOTTOM, BorderSide.TOP)
                        .minBy { countBySide[hostId to it] ?: 0 }
                } else {
                    // Compare directions relative to the host's shape, so a wide host prefers top and bottom less.
                    val dx = (meanX - hostCx) / max(host.width / 2.0, 1.0)
                    val dy = (meanY - hostCy) / max(host.height / 2.0, 1.0)
                    if (abs(dx) >= abs(dy)) {
                        if (dx >= 0) BorderSide.RIGHT else BorderSide.LEFT
                    } else {
                        if (dy >= 0) BorderSide.BOTTOM else BorderSide.TOP
                    }
                }
                // A port on a port is not put on the side facing into the outer port's owner unless pinned there.
                val hostSide = host.borderSide
                val side = if (node.side == null && hostSide != null && sideIndex(chosen) == (sideIndex(hostSide) + 2) % 4) hostSide else chosen
                countBySide[hostId to side] = (countBySide[hostId to side] ?: 0) + 1
                val ideal = if (side == BorderSide.TOP || side == BorderSide.BOTTOM) meanX else meanY
                items.add(Item(node, ownerGraphId, host, side, ideal))
            }

            items.groupBy { it.host.nodeId to it.side }.entries.sortedBy { "${it.key.first}:${it.key.second}" }.forEach { (key, group) ->
                val (_, side) = key
                val host = group.first().host
                val horizontal = side == BorderSide.TOP || side == BorderSide.BOTTOM
                // Left and right border nodes of a container stay beside its child area, below any header.
                val header = graphLayouts[host.nodeId]?.let { g -> g.globalOffsetY - g.shiftY - host.globalY } ?: 0.0
                val lo = (if (horizontal) host.globalX else host.globalY + header) + borderNodeGap
                val hi = (if (horizontal) host.globalX + host.width else host.globalY + host.height) - borderNodeGap
                val sorted = group.sortedWith(compareBy({ placedAlong[it.node.id] ?: it.ideal }, { it.ideal }, { it.node.id }))
                fun footprint(item: Item) = borderFootprintsById[item.node.id] ?: listOf(0.0, 0.0, 0.0, 0.0)
                fun portAlong(item: Item) = borderSizesById.getValue(item.node.id).let { if (horizontal) it.width else it.height }
                fun labelAlong(item: Item) = portLabelSizesById[item.node.id]?.let { if (horizontal) it.width else it.height }
                // The label of a port goes on the side of it that fewer of its edges head to.
                val labelBefore = sorted.associate { item ->
                    val fp = footprint(item)
                    val endsAlong = endsWithNested(item.node.id).map { if (horizontal) it.x else it.y }
                    val before = if (horizontal) 0.0 < fp[0] else 0.0 < fp[1]
                    val after = if (horizontal) 0.0 < fp[2] else 0.0 < fp[3]
                    item.node.id to labelSides.getOrPut(item.node.id) {
                        labelBeforePort(endsAlong, item.ideal, before, after)
                    }
                }

                // Room taken along the side by the port's label, and before the port (when the label goes before it).
                fun labelRoom(item: Item) = labelAlong(item)?.let { it + labelGaps(portAlong(item)).total } ?: 0.0
                fun labelRoomBefore(item: Item) = if (labelBefore.getValue(item.node.id)) labelRoom(item) else 0.0

                // Along the side, a port's own ports on its ends take room too, and so does its label.
                fun length(item: Item): Double = portAlong(item) +
                    footprint(item).let { if (horizontal) it[0] + it[2] else it[1] + it[3] } + labelRoom(item)
                // The parts of the side the host's port keep-out boxes block, for ports reaching as far into it as these do.
                val blocked = portKeepOutsById[host.nodeId]?.let { boxes ->
                    val reach = sorted.maxOf { item ->
                        val (w, h) = borderSizesById.getValue(item.node.id)
                        val depth = if (horizontal) h else w
                        val labelInside = portLabelSizesById[item.node.id]
                            ?.takeIf { PortLabelPlacement.INSIDE == item.node.labelPlacement }
                            ?.let { if (horizontal) it.height else it.width } ?: 0.0
                        max(depth - outsideDepth(depth, item.node.placement) + footprint(item)[(sideIndex(side) + 2) % 4], labelInside)
                    } + borderNodeGap
                    val origin = if (horizontal) host.globalX else host.globalY
                    // A box leaving too little room at both ends of the side for even the shortest of these ports (for
                    // example one that fills the node's width with a small inset) covers the whole side.
                    val endRoom = sorted.minOf { length(it) } + 2 * borderNodeGap
                    portKeepOutSpans(boxes, side, host.width, host.height, reach, if (horizontal) host.width else host.height, endRoom)
                        .map { SideSpan(origin + it.start, origin + it.end) }
                }.orEmpty()
                // Start of each node along the side: as near its ideal centre as possible, without overlaps, within the
                // side and clear of the blocked parts.
                val starts = spreadAlongSide(
                    // The port (with its own ports) is centred on its ideal, with its label beside it.
                    wanted = sorted.map { item -> item.ideal - (length(item) - labelRoom(item)) / 2.0 - labelRoomBefore(item) },
                    lengths = sorted.map { length(it) },
                    lo = lo,
                    hi = hi,
                    gap = borderNodeGap,
                    blocked = blocked,
                )
                sorted.forEachIndexed { i, item ->
                    val (w, h) = borderSizesById.getValue(item.node.id)
                    val depth = if (horizontal) h else w
                    val out = outsideDepth(depth, item.node.placement)
                    val x: Double
                    val y: Double
                    // Where the host's outline is at the port's centre: its bounding box side for a rectangle.
                    val hostOutline = index.outlineById[host.nodeId]
                    fun borderAt(along: Double): GraphPoint? = hostOutline?.pointOnSide(
                        OutlineBox(host.globalX, host.globalY, host.width, host.height), side, along
                    )
                    val start = starts[i] + labelRoomBefore(item)
                    when (side) {
                        BorderSide.TOP -> {
                            x = start + footprint(item)[0]
                            y = (borderAt(x + w / 2.0)?.y ?: host.globalY) - out
                        }
                        BorderSide.BOTTOM -> {
                            x = start + footprint(item)[0]
                            y = (borderAt(x + w / 2.0)?.y ?: (host.globalY + host.height)) + out - depth
                        }
                        BorderSide.LEFT -> {
                            y = start + footprint(item)[1]
                            x = (borderAt(y + h / 2.0)?.x ?: host.globalX) - out
                        }
                        BorderSide.RIGHT -> {
                            y = start + footprint(item)[1]
                            x = (borderAt(y + h / 2.0)?.x ?: (host.globalX + host.width)) + out - depth
                        }
                    }
                    val graph = graphLayouts[item.ownerGraphId]
                    nodeLayouts[item.node.id] = CompoundNodeLayout(
                        nodeId = item.node.id,
                        ownerGraphId = item.ownerGraphId,
                        localX = x - (graph?.globalOffsetX ?: 0.0),
                        localY = y - (graph?.globalOffsetY ?: 0.0),
                        globalX = x,
                        globalY = y,
                        width = w,
                        height = h,
                        isContainer = false,
                        borderHostId = item.host.nodeId,
                        borderSide = side
                    )
                    portLabelSizesById[item.node.id]?.let { label ->
                        val along = if (horizontal) label.width else label.height
                        val gaps = labelGaps(portAlong(item))
                        val fp = footprint(item)
                        val portStart = if (horizontal) x - fp[0] else y - fp[1]
                        val portEnd = if (horizontal) x + w + fp[2] else y + h + fp[3]
                        val labelStart = if (labelBefore.getValue(item.node.id)) portStart - gaps.near - along else portEnd + gaps.near
                        val boxLine = when (side) {
                            BorderSide.TOP -> host.globalY
                            BorderSide.BOTTOM -> host.globalY + host.height
                            BorderSide.LEFT -> host.globalX
                            BorderSide.RIGHT -> host.globalX + host.width
                        }
                        portLabelBounds[item.node.id] = portLabelBounds(side, item.node.labelPlacement, label, labelStart) { a ->
                            borderAt(a)?.let { p -> if (horizontal) p.y else p.x } ?: boxLine
                        }
                    }
                }
            }
        }

        // Ports first, then ports on those ports, and so on.
        fun placeAll() {
            var level = borderNodes.toList()
            while (level.isNotEmpty()) {
                placeLevel(level)
                level = level.flatMap { (port, _, graphId) -> port.ports.map { Triple(it, port.id, graphId) } }
            }
        }
        placeAll()
        // Then again, with edges between ports aiming the two ports at each other, on the sides chosen the first time.
        if (edgeDescriptors.any { it.sourceId in index.borderHostByNodeId && it.targetId in index.borderHostByNodeId }) {
            nodeLayouts.values.forEach { n ->
                val side = n.borderSide
                if (null != n.borderHostId && null != side) {
                    placedSides[n.nodeId] = side
                    placedAlong[n.nodeId] = if (BorderSide.TOP == side || BorderSide.BOTTOM == side) n.globalX + n.width / 2.0 else n.globalY + n.height / 2.0
                }
            }
            repeat(PORT_ALIGN_PASSES) {
                otherEnds = alignedEnds()
                placeAll()
            }
        }
    }

    // ── Boundary-port routing helpers ───────────────────────────────────────

    /**
     * Straight route for an edge when routing is [EdgeRouting.DIRECT]: from border to border on the
     * line between the node centres. (Orthogonal routes come from [OrthogonalEdgeRouter].)
     */
    private fun routeDirectEdge(
        sourceNode: CompoundNodeLayout,
        targetNode: CompoundNodeLayout
    ): List<GraphPoint> {
        val sourceCenter = GraphPoint(sourceNode.globalX + sourceNode.width / 2.0, sourceNode.globalY + sourceNode.height / 2.0)
        val targetCenter = GraphPoint(targetNode.globalX + targetNode.width / 2.0, targetNode.globalY + targetNode.height / 2.0)
        val sourceRect = RectBounds(sourceNode.globalX, sourceNode.globalY, sourceNode.width, sourceNode.height)
        val targetRect = RectBounds(targetNode.globalX, targetNode.globalY, targetNode.width, targetNode.height)
        val sourceEndpoint = clipRayToRectBoundary(sourceCenter, targetCenter, sourceRect)
        val targetEndpoint = clipRayToRectBoundary(targetCenter, sourceCenter, targetRect)
        return collapseConsecutiveDuplicates(listOf(sourceEndpoint, targetEndpoint)).map(::normalizePoint)
    }

    /**
     * A DIRECT route with its anchored ends moved to their anchors. An anchored end whose neighbouring point is
     * not in front of its side first leaves the side at a right angle, for the router's margin, so the edge does
     * not cross the node. The other end is clipped again towards its new neighbour.
     */
    private fun anchoredDirectRoute(
        route: List<GraphPoint>,
        sourceNode: CompoundNodeLayout,
        targetNode: CompoundNodeLayout,
        anchors: EdgeEndAnchors,
        outlineById: Map<String, NodeOutline>
    ): List<GraphPoint> {
        val inner = if (2 < route.size) route.subList(1, route.size - 1) else emptyList()
        // The point each end faces: the first (last) inner point, else the other end's anchor or centre.
        val sourceFaces = inner.firstOrNull() ?: anchors.target?.point ?: centreOf(targetNode)
        val targetFaces = inner.lastOrNull() ?: anchors.source?.point ?: centreOf(sourceNode)
        val sourcePart = anchors.source?.let { anchoredEnd(sourceNode, it, sourceFaces) }
        val targetPart = anchors.target?.let { anchoredEnd(targetNode, it, targetFaces).reversed() }
        val sourceToward = inner.firstOrNull() ?: targetPart?.first() ?: sourceFaces
        val sourceEnd = sourcePart ?: listOf(onOutline(sourceNode, sourceToward, outlineById))
        val targetToward = inner.lastOrNull() ?: sourceEnd.last()
        val targetEnd = targetPart ?: listOf(onOutline(targetNode, targetToward, outlineById))
        return collapseConsecutiveDuplicates(sourceEnd + inner + targetEnd).map(::normalizePoint)
    }

    /**
     * The anchor, and when [faces] is not in front of its side, a stub out of the side and the points that take the
     * edge round the nearer end of the side (and past the far side when needed), so the edge does not cross the node.
     */
    private fun anchoredEnd(node: CompoundNodeLayout, anchor: EdgeEndAnchor, faces: GraphPoint): List<GraphPoint> =
        if (boundaryEpsilon < beyondSide(node, anchor.side, faces)) {
            listOf(anchor.point)
        } else {
            listOf(anchor.point) + aroundNode(node, anchor, faces, config.edgeRouter.margin)
        }

    /**
     * A DIRECT route with its ends on the outlines of [sourceNode] and [targetNode], each on the line from the
     * node's centre to the point the end faces (the next inner point, else the other node's centre). Inner points
     * inside either node are dropped.
     */
    private fun directEndsOnOutlines(
        route: List<GraphPoint>,
        sourceNode: CompoundNodeLayout,
        targetNode: CompoundNodeLayout,
        outlineById: Map<String, NodeOutline>
    ): List<GraphPoint> {
        // A route of fewer than two points (its ends met where the nodes touch) has no inner points.
        val inner = route.drop(1).dropLast(1).filter { p -> !isInside(sourceNode, p) && !isInside(targetNode, p) }
        val source = onOutline(sourceNode, inner.firstOrNull() ?: centreOf(targetNode), outlineById)
        val target = onOutline(targetNode, inner.lastOrNull() ?: centreOf(sourceNode), outlineById)
        return collapseConsecutiveDuplicates(listOf(source) + inner + listOf(target)).map(::normalizePoint)
    }

    private fun isInside(n: CompoundNodeLayout, p: GraphPoint): Boolean =
        n.globalX < p.x && p.x < n.globalX + n.width && n.globalY < p.y && p.y < n.globalY + n.height

    /**
     * Where the ray from the centre of [n] through [toward] leaves the outline of [n] ([toward] can be inside [n], as
     * for an edge to one of its own ports or children).
     */
    private fun onOutline(n: CompoundNodeLayout, toward: GraphPoint, outlineById: Map<String, NodeOutline>): GraphPoint {
        val outline = outlineById[n.nodeId] ?: NodeOutline.Rectangle
        val centre = centreOf(n)
        // sqrt, not hypot: sqrt is correctly rounded on every platform, so layouts stay the same everywhere (H16).
        val length = sqrt((toward.x - centre.x) * (toward.x - centre.x) + (toward.y - centre.y) * (toward.y - centre.y))
        // A point on the ray beyond the node's box, from which the ray back to the centre meets the outline.
        val outside = if (boundaryEpsilon < length) {
            val scale = (n.width + n.height + 1.0) / length
            GraphPoint(centre.x + (toward.x - centre.x) * scale, centre.y + (toward.y - centre.y) * scale)
        } else {
            null
        }
        val hit = outside?.let { outline.firstHit(OutlineBox(n.globalX, n.globalY, n.width, n.height), it, centre) }
        return hit ?: clipRayToRectBoundary(centre, toward, rectOf(n))
    }

    private fun centreOf(n: CompoundNodeLayout) = GraphPoint(n.globalX + n.width / 2.0, n.globalY + n.height / 2.0)

    private fun rectOf(n: CompoundNodeLayout) = RectBounds(n.globalX, n.globalY, n.width, n.height)

    private fun buildResultsByGraphId(
        graph: GraphLayoutCompoundGraph,
        graphLayouts: Map<String, CompoundGraphLayout>,
        nodeLayouts: Map<String, CompoundNodeLayout>,
        edgeRoutesByEdgeId: Map<String, List<GraphPoint>>,
        edgeDescriptorsById: Map<String, EdgeDescriptor>,
        edgeEndpointsByEdgeId: Map<String, Pair<String, String>>
    ): Map<String, CompoundLayoutResult> {
        val resultByGraphId = mutableMapOf<String, CompoundLayoutResult>()

        fun build(graphNode: GraphLayoutCompoundGraph): CompoundLayoutResult {
            val graphLayout = graphLayouts.getValue(graphNode.id)
            val localNodePositions = nodeLayouts.values
                .filter { it.ownerGraphId == graphNode.id }
                .associate { it.nodeId to GraphPoint(it.localX, it.localY) }
            val globalNodePositions = nodeLayouts.values
                .filter { it.ownerGraphId == graphNode.id }
                .associate { it.nodeId to GraphPoint(it.globalX, it.globalY) }
            val childResults = graphNode.children.keys.sorted()
                .filter { childId -> !graphNode.children.getValue(childId).isCollapsed }
                .associateWith { childId ->
                    build(graphNode.children.getValue(childId))
                }

            val edgeRoutesForGraph = edgeDescriptorsById.values
                .filter { it.ownerGraphId == graphNode.id }
                .sortedBy { it.edgeId }
                .associate { descriptor ->
                    descriptor.edgeId to (edgeRoutesByEdgeId[descriptor.edgeId] ?: emptyList())
                }

            val result = CompoundLayoutResult(
                graphId = graphNode.id,
                localBounds = CompoundRect(
                    left = 0.0,
                    top = 0.0,
                    right = graphLayout.contentWidth,
                    bottom = graphLayout.contentHeight
                ),
                globalBounds = CompoundRect(
                    left = graphLayout.globalOffsetX,
                    top = graphLayout.globalOffsetY,
                    right = graphLayout.globalOffsetX + graphLayout.contentWidth,
                    bottom = graphLayout.globalOffsetY + graphLayout.contentHeight
                ),
                localNodePositions = localNodePositions,
                globalNodePositions = globalNodePositions,
                childResults = childResults,
                nodeLayoutsById = emptyMap(),
                graphLayoutsById = emptyMap(),
                edgeRoutesByEdgeId = edgeRoutesForGraph,
                edgeEndpointsByEdgeId = edgeEndpointsByEdgeId.filterKeys { it in edgeRoutesForGraph.keys }
            )
            resultByGraphId[graphNode.id] = result
            return result
        }

        build(graph)
        return resultByGraphId
    }

    private fun clipRayToRectBoundary(
        from: GraphPoint,
        to: GraphPoint,
        rect: RectBounds
    ): GraphPoint {
        val dx = to.x - from.x
        val dy = to.y - from.y
        if (abs(dx) < boundaryEpsilon && abs(dy) < boundaryEpsilon) {
            return normalizePoint(sideCenter(rect, BoundarySide.RIGHT))
        }

        val candidates = mutableListOf<Triple<Double, BoundarySide, GraphPoint>>()

        if (abs(dx) >= boundaryEpsilon) {
            val tRight = (rect.x + rect.width - from.x) / dx
            if (tRight > boundaryEpsilon) {
                val y = from.y + tRight * dy
                if (y >= rect.y - boundaryEpsilon && y <= rect.y + rect.height + boundaryEpsilon) {
                    candidates.add(Triple(tRight, BoundarySide.RIGHT, GraphPoint(rect.x + rect.width, y)))
                }
            }

            val tLeft = (rect.x - from.x) / dx
            if (tLeft > boundaryEpsilon) {
                val y = from.y + tLeft * dy
                if (y >= rect.y - boundaryEpsilon && y <= rect.y + rect.height + boundaryEpsilon) {
                    candidates.add(Triple(tLeft, BoundarySide.LEFT, GraphPoint(rect.x, y)))
                }
            }
        }

        if (abs(dy) >= boundaryEpsilon) {
            val tBottom = (rect.y + rect.height - from.y) / dy
            if (tBottom > boundaryEpsilon) {
                val x = from.x + tBottom * dx
                if (x >= rect.x - boundaryEpsilon && x <= rect.x + rect.width + boundaryEpsilon) {
                    candidates.add(Triple(tBottom, BoundarySide.BOTTOM, GraphPoint(x, rect.y + rect.height)))
                }
            }

            val tTop = (rect.y - from.y) / dy
            if (tTop > boundaryEpsilon) {
                val x = from.x + tTop * dx
                if (x >= rect.x - boundaryEpsilon && x <= rect.x + rect.width + boundaryEpsilon) {
                    candidates.add(Triple(tTop, BoundarySide.TOP, GraphPoint(x, rect.y)))
                }
            }
        }

        if (candidates.isEmpty()) {
            return normalizePoint(from)
        }

        val minT = candidates.minOf { it.first }
        val best = candidates
            .filter { abs(it.first - minT) <= boundaryEpsilon }
            .minByOrNull { sidePriority(it.second) }
            ?: candidates.minByOrNull { it.first }!!

        return normalizePoint(best.third)
    }

    private fun sideCenter(rect: RectBounds, side: BoundarySide): GraphPoint = when (side) {
        BoundarySide.RIGHT -> GraphPoint(rect.x + rect.width, rect.y + rect.height / 2.0)
        BoundarySide.BOTTOM -> GraphPoint(rect.x + rect.width / 2.0, rect.y + rect.height)
        BoundarySide.LEFT -> GraphPoint(rect.x, rect.y + rect.height / 2.0)
        BoundarySide.TOP -> GraphPoint(rect.x + rect.width / 2.0, rect.y)
    }

    private fun sidePriority(side: BoundarySide): Int = when (side) {
        BoundarySide.RIGHT -> 0
        BoundarySide.BOTTOM -> 1
        BoundarySide.LEFT -> 2
        BoundarySide.TOP -> 3
    }

    private fun normalizePoint(point: GraphPoint): GraphPoint {
        fun normalizeValue(value: Double): Double = if (abs(value) < boundaryEpsilon) 0.0 else value
        return GraphPoint(normalizeValue(point.x), normalizeValue(point.y))
    }

    private fun samePoint(a: GraphPoint, b: GraphPoint): Boolean {
        return abs(a.x - b.x) <= boundaryEpsilon && abs(a.y - b.y) <= boundaryEpsilon
    }

    private fun collapseConsecutiveDuplicates(points: List<GraphPoint>): List<GraphPoint> {
        if (points.isEmpty()) return points
        val deduped = mutableListOf(points.first())
        points.drop(1).forEach { point ->
            if (!samePoint(deduped.last(), point)) {
                deduped.add(point)
            }
        }
        return deduped
    }

    /**
     * Returns a map from nodeId → containerNodeId for every node that is hidden inside a
     * collapsed container.  Nodes in non-collapsed containers are not in the map.
     */
    private fun allPortIds(ports: List<GraphLayoutCompoundPort>): List<String> =
        ports.flatMap { listOf(it.id) + allPortIds(it.ports) }

    private fun buildCollapsedNodeRedirectMap(root: GraphLayoutCompoundGraph): Map<String, String> {
        val redirect = mutableMapOf<String, String>()

        fun walkCollapsed(graph: GraphLayoutCompoundGraph, collapsedContainerNodeId: String?) {
            if (collapsedContainerNodeId != null) {
                // Everything inside a collapsed ancestor → redirect to that ancestor container node.
                graph.nodes.values.forEach { node ->
                    redirect[node.id] = collapsedContainerNodeId
                    allPortIds(node.ports).forEach { redirect[it] = collapsedContainerNodeId }
                }
                graph.children.values.forEach { child -> walkCollapsed(child, collapsedContainerNodeId) }
            } else {
                graph.children.entries.forEach { (childId, childGraph) ->
                    if (childGraph.isCollapsed) {
                        // Direct children of this collapsed graph redirect to the container node.
                        childGraph.nodes.values.forEach { node ->
                            redirect[node.id] = childId
                            allPortIds(node.ports).forEach { redirect[it] = childId }
                        }
                        childGraph.children.values.forEach { sub -> walkCollapsed(sub, childId) }
                    } else {
                        walkCollapsed(childGraph, null)
                    }
                }
            }
        }

        walkCollapsed(root, null)
        return redirect
    }

    private fun collectEdgeDescriptors(graph: GraphLayoutCompoundGraph): Map<String, EdgeDescriptor> {
        val current = graph.edges.values
            .sortedBy { it.id }
            .associate { edge ->
                edge.id to EdgeDescriptor(
                    edgeId = edge.id,
                    ownerGraphId = graph.id,
                    sourceId = edge.sourceId,
                    targetId = edge.targetId
                )
            }
        val child = graph.children.keys.sorted()
            .filter { childId -> !graph.children.getValue(childId).isCollapsed }
            .flatMap { childId ->
                collectEdgeDescriptors(graph.children.getValue(childId)).entries
            }
        return (current.entries + child).associate { it.toPair() }
    }

    private fun buildGraphIndex(root: GraphLayoutCompoundGraph): CompoundGraphIndex {
        val nodeOwnerByNodeId = mutableMapOf<String, String>()
        val parentGraphByGraphId = mutableMapOf<String, String?>()
        val borderHostByNodeId = mutableMapOf<String, String>()
        val portsById = mutableMapOf<String, GraphLayoutCompoundPort>()
        val outlineById = mutableMapOf<String, NodeOutline>()
        val modelNodesById = mutableMapOf<String, GraphLayoutCompoundNode>()
        val edgesById = mutableMapOf<String, GraphLayoutCompoundEdge>()

        fun walk(graph: GraphLayoutCompoundGraph, parentGraphId: String?) {
            parentGraphByGraphId[graph.id] = parentGraphId
            graph.nodes.values.forEach { node ->
                nodeOwnerByNodeId[node.id] = graph.id
                modelNodesById[node.id] = node
                if (NodeOutline.Rectangle != node.outline) outlineById[node.id] = node.outline
                fun addPorts(hostId: String, ports: List<GraphLayoutCompoundPort>) {
                    ports.forEach { port ->
                        // A port belongs to the same graph as its owner (it is drawn there).
                        nodeOwnerByNodeId[port.id] = graph.id
                        borderHostByNodeId[port.id] = hostId
                        portsById[port.id] = port
                        if (NodeOutline.Rectangle != port.outline) outlineById[port.id] = port.outline
                        addPorts(port.id, port.ports)
                    }
                }
                addPorts(node.id, node.ports)
            }
            graph.edges.values.forEach { edgesById[it.id] = it }
            graph.children.keys.sorted().forEach { childId ->
                walk(graph.children.getValue(childId), graph.id)
            }
        }

        walk(root, null)
        return CompoundGraphIndex(
            nodeOwnerByNodeId = nodeOwnerByNodeId,
            parentGraphByGraphId = parentGraphByGraphId,
            borderHostByNodeId = borderHostByNodeId,
            portsById = portsById,
            outlineById = outlineById,
            modelNodesById = modelNodesById,
            edgesById = edgesById
        )
    }

    private fun projectToLevelNode(graphId: String, borderOrNodeId: String, index: CompoundGraphIndex): String? {
        // For layout, an edge to a port counts as an edge to the node that owns it.
        var nodeId = borderOrNodeId
        while (true) nodeId = index.borderHostByNodeId[nodeId] ?: break
        val ownerGraphId = index.nodeOwnerByNodeId[nodeId] ?: return null
        if (ownerGraphId == graphId) {
            return nodeId
        }

        var currentGraphId = ownerGraphId
        while (true) {
            val parentGraphId = index.parentGraphByGraphId[currentGraphId] ?: return null
            if (parentGraphId == graphId) {
                return currentGraphId
            }
            currentGraphId = parentGraphId
        }
    }

    private fun fallbackContainerMetrics(childPlan: PlannedGraphLayout?): ContainerChildHostMetrics {
        return if (childPlan == null) {
            ContainerChildHostMetrics()
        } else {
            config.defaultContainerChildHostMetrics
        }
    }
}
