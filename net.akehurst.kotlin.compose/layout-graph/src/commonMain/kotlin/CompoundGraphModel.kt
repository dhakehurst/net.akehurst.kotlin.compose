package net.akehurst.kotlin.compose.layout.graph

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraphState

/**
 * Compound graph root state used by the recursive layout pipeline.
 *
 * The layout algorithm only consumes [root] (UI-agnostic).
 * Compose content for each node / edge is held here, keyed by stable ID,
 * so the rendering layer can look them up without the algorithm needing to know about them.
 */
data class GraphLayoutCompoundGraphState(
    /**
     * Identifies the graph. A new id starts a new view: the view lays it out from scratch and places it again (see
     * [CompoundGraphLayoutView]'s `initialView`).
     */
    val id: String,
    /** How edges are routed, for the whole graph. Default [EdgeRouting.RECTILINEAR]. */
    val routing: EdgeRouting = EdgeRouting.RECTILINEAR,
    /** The top graph level. Its nodes, edges and child graphs are the diagram. */
    val root: GraphLayoutCompoundGraph = GraphLayoutCompoundGraph("root")
) {

    /** Optional debug overlay toggle used by the demo renderer. */
    val showContentOrigins = mutableStateOf(false)
    /** Temporary visual diagnostics: measured node bounds + adjusted edge endpoints. */
    val showDebugOverlay = mutableStateOf(false)

    /**
     * Compose content for each node, keyed by node ID.
     * The lambda receives a children composable that renders the node's contained children
     * at their layout-computed local positions. Container composables should call children
     * at the appropriate place in their visual hierarchy; leaf composables may ignore it.
     */
    val nodeContentById = mutableStateMapOf<String, @Composable (@Composable () -> Unit) -> Unit>()

    /** Structured rendering information for each edge, keyed by edge ID. */
    val edgeContentById = mutableStateMapOf<String, GraphLayoutEdgeContent>()

    /**
     * Compose content for the label of each port, keyed by port ID. A port with label content gets a label
     * placed by the layout beside the port (see [GraphLayoutCompoundPort.labelPlacement]).
     */
    val portLabelContentById = mutableStateMapOf<String, @Composable () -> Unit>()

    /**
     * Convenience: register Compose content for a node that already exists in [root] (or any child graph).
     * The [content] lambda receives the node's contained children as a composable argument.
     */
    fun addNodeContent(nodeId: String, content: @Composable (@Composable () -> Unit) -> Unit) {
        nodeContentById[nodeId] = content
    }

    /**
     * Convenience: register Compose content for an edge that already exists in [root] (or any child graph).
     */
    fun addEdgeContent(edgeId: String, content: GraphLayoutEdgeContent = GraphLayoutEdgeContent()) {
        edgeContentById[edgeId] = content
    }

    /**
     * Convenience: register Compose content for the label of a port that already exists in [root] (or any
     * child graph), for example its name. The layout measures it, places it beside the port, keeps room for it
     * and routes edges around it.
     */
    fun addPortLabelContent(portId: String, content: @Composable () -> Unit) {
        portLabelContentById[portId] = content
    }
}

/** Where along its edge a [GraphLayoutEdgeText] is drawn. */
enum class EdgeContentPosition {
    START,
    MIDDLE,
    END
}

/**
 * Symbol attached to an edge endpoint.
 *
 * [pathPoints] are expressed in symbol-local coordinates with the attachment point at `(0, 0)`.
 * [pathPoints] and [strokeWidth] are in dp.
 * The symbol's forward direction is positive X; the view rotates it to align with the edge tangent.
 */
data class GraphLayoutEdgeSymbol(
    /**
     * The outline of the symbol, in dp, with the edge end at (0, 0) and the edge's direction pointing along positive
     * x.
     */
    val pathPoints: List<Offset>,
    /**
     * True: the last point joins the first, so the symbol can be filled (for example an arrowhead). False: an open
     * line.
     */
    val isClosed: Boolean = true,
    /** Fill of a closed symbol. Transparent draws the outline only. */
    val fillColor: Color = Color.Transparent,
    /** Colour of the symbol's outline. */
    val strokeColor: Color = Color(0xFF444444),
    /** Width of the symbol's outline, in dp. */
    val strokeWidth: Float = 1.5f
)

/**
 * How long the symbol is along its edge, in dp: the extent of [GraphLayoutEdgeSymbol.pathPoints] along it, plus the
 * stroke. The router keeps the end segment at least this long, plus [OrthogonalEdgeRouter.endSymbolGap].
 */
internal fun GraphLayoutEdgeSymbol.lengthAlong(): Double =
    if (pathPoints.isEmpty()) 0.0 else (pathPoints.maxOf { it.x } - pathPoints.minOf { it.x } + strokeWidth).toDouble()

/**
 * How wide the symbol is across its edge, in dp: the extent of [GraphLayoutEdgeSymbol.pathPoints] across the forward
 * direction, plus the stroke. The router keeps neighbouring edge ends apart by this (see
 * [OrthogonalEdgeRouter.endSymbolGap]).
 */
internal fun GraphLayoutEdgeSymbol.widthAcross(): Double =
    if (pathPoints.isEmpty()) 0.0 else (pathPoints.maxOf { it.y } - pathPoints.minOf { it.y } + strokeWidth).toDouble()

/**
 * Text label rendered at a deterministic position along an edge.
 */
data class GraphLayoutEdgeText(
    /** Where along the edge the text goes. */
    val position: EdgeContentPosition = EdgeContentPosition.MIDDLE,
    /**
     * Identifies the text among the texts at the same [position] of its edge, so state remembered in its [content]
     * stays with it when another text there is added or removed. The label's string will do, for example
     * `id = "car 1"`; if it changes, the state starts again. Use a stable id (such as the model element's) to keep
     * state across such changes. When null the text itself is the key, compared with `equals`: the state is kept
     * while the caller passes the same (or an equal) text, that is the same [position] and the same [content]
     * lambda instance. Give an id when the texts are created inside a composable, for example in a loop: Compose may
     * reuse a lambda instance by its place in the loop, so after an earlier text is removed the state could follow
     * the lambda to another text.
     */
    val id: String? = null,
    /** The text's Compose content, measured and placed by the view. */
    val content: @Composable () -> Unit
)

/** What a text's composition is keyed by among the texts at its position: its [GraphLayoutEdgeText.id], or itself. */
internal val GraphLayoutEdgeText.compositionKey: Any get() = id ?: this

/**
 * Caller-facing edge rendering description.
 *
 * Geometry still comes from the layout result; this structure adds visuals that attach to that geometry,
 * such as endpoint symbols and text labels at the start, middle, or end of the route.
 */
data class GraphLayoutEdgeContent(
    /** Symbol drawn at the source end of the edge, or none. */
    val startSymbol: GraphLayoutEdgeSymbol? = null,
    /** Symbol drawn at the target end of the edge, or none. */
    val endSymbol: GraphLayoutEdgeSymbol? = null,
    /** Texts drawn along the edge (see [GraphLayoutEdgeText]). */
    val texts: List<GraphLayoutEdgeText> = emptyList(),
    /** Colour of the edge line. Null uses [CompoundGraphLayoutColors.edgeLine] of the view. */
    val lineColor: Color? = null,
    /** Width of the edge line, in dp. */
    val lineWidth: Float = DEFAULT_LINE_WIDTH,
    /**
     * Dash pattern of the edge line, in dp: on, off, on, off, ...
     * For example `listOf(6f, 4f)` for dashed or `listOf(1.5f, 3f)` for dotted.
     * The pattern runs along the whole route, bends included. Start and end symbols stay solid.
     * Null draws a solid line.
     */
    val lineDash: List<Float>? = null
) {
    companion object {
        /** The line width the view has always used, in dp. */
        const val DEFAULT_LINE_WIDTH = 2f
    }
}

/**
 * Core compound graph structure consumed by the layout engine.
 *
 * Layout semantics (nodes, edges, containment, collapse state) live here.
 * Container presentation geometry comes from Compose measurement at render time.
 *
 * [nodes], [edges], [children] and [isCollapsed] are observed by Compose: a [CompoundGraphLayoutView] showing the
 * graph lays it out again by itself after any change to them, in this graph or in any graph below it. The maps
 * keep the order in which entries were added. The maps given to the constructor are copied. Change the graph on
 * the UI thread, in the global snapshot (not inside `Snapshot.withMutableSnapshot` or a similar nested snapshot):
 * the contents and the collapse state are not held in snapshots, so a change made in a nested snapshot is seen at
 * once and stays if that snapshot is discarded. Two graphs are equal when their ids, child layouts, collapse states and contents are equal;
 * comparing them is not observed.
 */
class GraphLayoutCompoundGraph private constructor(
    /** Identifies the graph. For a child graph it is also the id of the container node that holds it. */
    val id: String,
    /** Optional layout algorithm for this graph's immediate children. Null inherits from parent. */
    val childLayout: ChildLayoutAlgorithm?,
    /** The nodes of this graph level, by id. Observed and kept in insertion order; change it to change the graph. */
    val nodes: MutableMap<String, GraphLayoutCompoundNode>,
    /**
     * The edges owned by this graph level, by id. Their ends may be nodes anywhere in the graph. Observed and kept in
     * insertion order.
     */
    val edges: MutableMap<String, GraphLayoutCompoundEdge>,
    /**
     * The child graphs, by id. A child graph's id is the id of the node in [nodes] that contains it. Observed and kept
     * in insertion order.
     */
    val children: MutableMap<String, GraphLayoutCompoundGraph>,
    /** Read when [isCollapsed] is read and changed when it changes, like the maps' versions; null in frozen copies. */
    private val collapsedVersion: MutableIntState?,
    private var collapsedValue: Boolean,
) {
    constructor(
        id: String,
        /** Optional layout algorithm for this graph's immediate children. Null inherits from parent. */
        childLayout: ChildLayoutAlgorithm? = null,
        nodes: Map<String, GraphLayoutCompoundNode> = emptyMap(),
        edges: Map<String, GraphLayoutCompoundEdge> = emptyMap(),
        children: Map<String, GraphLayoutCompoundGraph> = emptyMap(),
        isCollapsed: Boolean = false,
    ) : this(
        id, childLayout, ObservedOrderedMap(nodes), ObservedOrderedMap(edges), ObservedOrderedMap(children),
        mutableIntStateOf(0), isCollapsed,
    )

    /** When true, the graph is drawn as its container node only, without its contents. */
    var isCollapsed: Boolean
        get() {
            collapsedVersion?.intValue
            return collapsedValue
        }
        set(value) {
            if (value == collapsedValue) return
            collapsedValue = value
            // The increment reads the version too; not observed, as in ObservedOrderedMap.
            collapsedVersion?.let { Snapshot.withoutReadObservation { it.intValue++ } }
        }

    /**
     * A copy of this graph and every graph below it in plain (not observed) maps, for the layout to read while
     * the caller changes the graph. Reading this graph to make it is observed, so a `derivedStateOf` of it
     * changes with the graph. It creates no snapshot state.
     */
    internal fun frozenCopy(): GraphLayoutCompoundGraph = GraphLayoutCompoundGraph(
        id, childLayout,
        LinkedHashMap(nodes), LinkedHashMap(edges),
        children.entries.associateTo(LinkedHashMap()) { (key, child) -> key to child.frozenCopy() },
        null, isCollapsed,
    )

    /**
     * Equal, and with the entries of every map in the same order, so laid out the same way. Compared one level at
     * a time, so each graph of the tree is compared once.
     */
    internal fun sameLayoutAs(other: GraphLayoutCompoundGraph): Boolean {
        if (other === this) return true
        if (id != other.id || childLayout != other.childLayout || isCollapsed != other.isCollapsed) return false
        if (nodes.entries.toList() != other.nodes.entries.toList()) return false
        if (edges.entries.toList() != other.edges.entries.toList()) return false
        if (children.keys.toList() != other.children.keys.toList()) return false
        return children.all { (key, child) -> child.sameLayoutAs(other.children.getValue(key)) }
    }

    // equals, hashCode and toString are not observed: Compose compares the parameters of a composable with equals,
    // and observing that would make a caller that builds an equal graph in each composition recompose for ever.
    override fun equals(other: Any?): Boolean {
        if (other === this) return true
        if (other !is GraphLayoutCompoundGraph) return false
        return Snapshot.withoutReadObservation {
            id == other.id && childLayout == other.childLayout && isCollapsed == other.isCollapsed &&
                nodes == other.nodes && edges == other.edges && children == other.children
        }
    }

    override fun hashCode(): Int = Snapshot.withoutReadObservation {
        var result = id.hashCode()
        result = 31 * result + (childLayout?.hashCode() ?: 0)
        result = 31 * result + nodes.hashCode()
        result = 31 * result + edges.hashCode()
        result = 31 * result + children.hashCode()
        result = 31 * result + isCollapsed.hashCode()
        result
    }

    override fun toString(): String = Snapshot.withoutReadObservation {
        "GraphLayoutCompoundGraph(id=$id, childLayout=$childLayout, nodes=$nodes, edges=$edges, children=$children, isCollapsed=$isCollapsed)"
    }
}

/** Padding of a container, in dp. */
data class PaddingHint(
    /** Extra height above, in dp. */
    val top: Double = 0.0,
    /** Extra width on the right, in dp. */
    val right: Double = 0.0,
    /** Extra height below, in dp. */
    val bottom: Double = 0.0,
    /** Extra width on the left, in dp. */
    val left: Double = 0.0,
)

/**
 * A node of a graph level. Its position is always chosen by the layout; its size comes from its measured Compose
 * content (see [GraphLayoutCompoundGraphState.addNodeContent]), with the hints as minimums. A node with a child graph
 * of the same id (in [GraphLayoutCompoundGraph.children]) is a container.
 */
data class GraphLayoutCompoundNode(
    /** Identifies the node. Node and port ids share one id space across the whole graph. */
    val id: String,
    /**
     * Smallest width, in dp. Before the content is measured, the width (or [CompoundLayoutConfig.defaultNodeWidth]
     * when null).
     */
    val widthHint: Double? = null,
    /**
     * Smallest height, in dp. Before the content is measured, the height (or [CompoundLayoutConfig.defaultNodeHeight]
     * when null).
     */
    val heightHint: Double? = null,
    /**
     * Extra size added to the node on top of its measured size, in dp: left and right to its width, top and bottom to
     * its height.
     */
    val containerPaddingHint: PaddingHint? = null,
    /**
     * Nodes owned by this node and placed on its border, for example ports. Any node can have them,
     * leaf or container. Edges can connect to a port from outside this node and from its children.
     */
    val ports: List<GraphLayoutCompoundPort> = emptyList(),
    /** The node's outline inside its bounding box: edge ends stop at it and its ports sit on it. */
    val outline: NodeOutline = NodeOutline.Rectangle,

    /**
     * The sides of this node that the ends of edges targeting it may attach to, relative to the layer direction
     * of the graph level the node is in (see [FlowSide]). Null: any side, as the router chooses.
     * Several ends on one side are spread along it. It does not apply to edges to the node's ports.
     */
    val incomingSides: Set<FlowSide>? = null,

    /** As [incomingSides], for the ends of edges whose source is this node. */
    val outgoingSides: Set<FlowSide>? = null,

    /**
     * True: [widthHint] and [heightHint] are given for [LayerDirection.TOP_DOWN] and are swapped when the graph
     * level the node is in is [LayerDirection.LEFT_RIGHT] (for example a fork bar, wide across a downward flow).
     * Content can also follow the direction itself with [LocalLayerDirection].
     */
    val hintsFollowFlow: Boolean = false
) {
    /** Free data for the caller, for example the model element the node stands for. The layout does not read it. */
    val metadata: MutableMap<String, String> = mutableMapOf()
}

/** A side of a node's border. */
enum class BorderSide { TOP, RIGHT, BOTTOM, LEFT }

/**
 * A side of a node relative to the [LayerDirection] of the graph level the node is in
 * ([ChildLayoutAlgorithm.layerDirection]).
 *
 * | FlowSide        | TOP_DOWN | LEFT_RIGHT |
 * |-----------------|----------|------------|
 * | UPSTREAM        | TOP      | LEFT       |
 * | DOWNSTREAM      | BOTTOM   | RIGHT      |
 * | LEFT_OF_FLOW    | LEFT     | TOP        |
 * | RIGHT_OF_FLOW   | RIGHT    | BOTTOM     |
 *
 * LEFT_RIGHT is TOP_DOWN with x and y swapped, so the sides across the flow keep the order of the nodes
 * in a layer: the side where a TOP_DOWN layer starts (LEFT) becomes the side where a LEFT_RIGHT layer starts (TOP).
 */
enum class FlowSide {
    /** The side the flow comes from. */
    UPSTREAM,

    /** The side the flow goes to. */
    DOWNSTREAM,

    /** The side across the flow where the nodes of a layer start. */
    LEFT_OF_FLOW,

    /** The side across the flow where the nodes of a layer end. */
    RIGHT_OF_FLOW;

    /** The side of the node's border this is, for [direction]. */
    fun toBorderSide(direction: LayerDirection): BorderSide = when (direction) {
        LayerDirection.TOP_DOWN -> when (this) {
            UPSTREAM -> BorderSide.TOP
            DOWNSTREAM -> BorderSide.BOTTOM
            LEFT_OF_FLOW -> BorderSide.LEFT
            RIGHT_OF_FLOW -> BorderSide.RIGHT
        }
        LayerDirection.LEFT_RIGHT -> when (this) {
            UPSTREAM -> BorderSide.LEFT
            DOWNSTREAM -> BorderSide.RIGHT
            LEFT_OF_FLOW -> BorderSide.TOP
            RIGHT_OF_FLOW -> BorderSide.BOTTOM
        }
    }
}

/** Where a border node sits relative to its host's border line. */
enum class BorderPlacement {
    /** Centred on the border line: half inside the host, half outside. */
    STRADDLE,
    /** Just inside the host, touching the border. */
    INSIDE,
    /** Just outside the host, touching the border. */
    OUTSIDE
}

/**
 * Where the label of a port (see [GraphLayoutCompoundGraphState.addPortLabelContent]) sits.
 *
 * Either way the label is beside the port along its owner's border, on the side of the port the layout finds
 * freer of edges and neighbours, and the layout keeps room for it.
 */
enum class PortLabelPlacement {
    /** Outside the owner, touching its border. */
    OUTSIDE,

    /**
     * Inside the owner, touching its border. Children of a container keep clear of it; the content of a node
     * can keep clear of it with [LocalNodePortReach].
     */
    INSIDE
}

/**
 * A node on the border of the node that owns it, for example a port.
 *
 * Its id is a node id like any other: edges connect to it and its Compose content is registered with
 * [GraphLayoutCompoundGraphState.addNodeContent]. Its size is measured from that content, with the hints
 * as minimums.
 *
 * When [side] is null the layout chooses the side, facing the nodes the port connects to (inside or outside
 * its owner). The position along the side is always chosen by the layout.
 */
data class GraphLayoutCompoundPort(
    /** Identifies the port. Port and node ids share one id space, so edges connect to a port by this id. */
    val id: String,
    /** The side of its owner the port is on. Null: the layout chooses it. */
    val side: BorderSide? = null,
    /** Where the port sits relative to its owner's border line. */
    val placement: BorderPlacement = BorderPlacement.STRADDLE,
    /**
     * Smallest width, in dp. Before the content is measured, the width (or [CompoundLayoutConfig.defaultPortWidth]
     * when null).
     */
    val widthHint: Double? = null,
    /**
     * Smallest height, in dp. Before the content is measured, the height (or [CompoundLayoutConfig.defaultPortHeight]
     * when null).
     */
    val heightHint: Double? = null,
    /** Ports on this port's border (for example SysML v2 nested ports). They work like any port. */
    val ports: List<GraphLayoutCompoundPort> = emptyList(),
    /** The port's outline inside its bounding box: edge ends stop at it and the ports on it sit on it. */
    val outline: NodeOutline = NodeOutline.Rectangle,
    /** Where the port's label sits, when it has one (see [GraphLayoutCompoundGraphState.addPortLabelContent]). */
    val labelPlacement: PortLabelPlacement = PortLabelPlacement.OUTSIDE
)

/**
 * An edge of the graph. Each end names a node, a port, or another edge.
 *
 * An end that names another edge (an edge on an edge) attaches to a point on that edge's route, at [sourceAlong] or
 * [targetAlong] of its length (by default its midpoint). For example: a comment or constraint anchored to a
 * relationship, the dashed line of an association class, or a constraint such as {xor} between two associations.
 * Edges on edges are routed after the edges they end on; an edge may end on another edge on an edge, but not in a
 * cycle. A [SugiyamaChildLayout] puts the node at the other end beside the middle of the edge it is on, when both
 * are in the same graph level. Ids of nodes, ports and edges named by an edge end must not be the same.
 *
 * It is drawn with the [GraphLayoutEdgeContent] registered for its id (see
 * [GraphLayoutCompoundGraphState.addEdgeContent]).
 */
data class GraphLayoutCompoundEdge(
    /** Identifies the edge, unique in the whole graph. */
    val id: String,
    /** The node, port or edge the edge starts at. */
    val sourceId: String,
    /** The node, port or edge the edge ends at. */
    val targetId: String,
    /**
     * For [EdgeRouting.BUS]: only edges with the same bus group share a bus, for example to keep
     * generalisations and associations apart. Null is a group of its own (edges with null share with each other).
     */
    val busGroup: String? = null,
    /**
     * When [sourceId] names an edge: where on that edge's route this edge starts, as a fraction of the route's length
     * from its source (0) to its target (1). Ignored when [sourceId] names a node or port.
     */
    val sourceAlong: Double = 0.5,
    /**
     * When [targetId] names an edge: where on that edge's route this edge ends, as a fraction of the route's length
     * from its source (0) to its target (1). Ignored when [targetId] names a node or port.
     */
    val targetAlong: Double = 0.5
) {
    /** Free data for the caller, for example the model element the edge stands for. The layout does not read it. */
    val metadata: MutableMap<String, String> = mutableMapOf()
}

/** The result of [validateInvariants]. */
data class CompoundGraphValidationResult(
    /** A description of each problem found. Empty when the graph is valid. */
    val errors: List<String>
) {
    /** True when no problems were found. */
    val isValid: Boolean get() = errors.isEmpty()
}

/**
 * Step 1 adapter: keeps current flat callers working while routing through the new compound model.
 */
@Suppress("DEPRECATION")
@Deprecated("The flat graph model is deprecated; build a GraphLayoutCompoundGraphState directly. Deprecated in 2.4.10, to be removed in the release after it.")
fun GraphLayoutGraphState.toCompoundGraphState(rootId: String = "root"): GraphLayoutCompoundGraphState {
    val root = GraphLayoutCompoundGraph(id = rootId)
    nodesById.values.forEach { node ->
        root.nodes[node.id] = GraphLayoutCompoundNode(id = node.id)
    }
    edgesById.values.forEach { edge ->
        root.edges[edge.id] = GraphLayoutCompoundEdge(
            id = edge.id,
            sourceId = edge.sourceId,
            targetId = edge.targetId
        )
    }
    return GraphLayoutCompoundGraphState(id = id, routing = routing, root = root).also { compoundState ->
        nodesById.values.forEach { node ->
            compoundState.addNodeContent(node.id) {
                node.content()
            }
        }
        edgesById.values.forEach { edge ->
            compoundState.addEdgeContent(edge.id, GraphLayoutEdgeContent())
        }
    }
}

/**
 * Toggles the [GraphLayoutCompoundGraph.isCollapsed] flag of the child graph with [graphId].
 * No-op if the graph is not found.
 */
fun GraphLayoutCompoundGraphState.toggleCollapsed(graphId: String) {
    fun find(graph: GraphLayoutCompoundGraph): GraphLayoutCompoundGraph? {
        if (graph.id == graphId) return graph
        return graph.children.values.firstNotNullOfOrNull { find(it) }
    }
    find(root)?.let { it.isCollapsed = !it.isCollapsed }
}

/**
 * Returns all descendant child graphs (i.e. every graph that is a child of some graph in the
 * containment tree, excluding the root itself).  These are the graphs that can be
 * collapsed/expanded by the user.
 */
fun GraphLayoutCompoundGraphState.collapsibleChildGraphs(): List<GraphLayoutCompoundGraph> {
    val result = mutableListOf<GraphLayoutCompoundGraph>()
    fun walk(graph: GraphLayoutCompoundGraph) {
        graph.children.values.forEach { child ->
            result.add(child)
            walk(child)
        }
    }
    walk(root)
    return result
}

/**
 * What a container holds, for example to show on it while it is collapsed. See [containerSummary].
 *
 * @property nodeCount nodes inside the container, at every depth (ports not counted)
 * @property edgeCount edges with both ends inside the container (on its nodes or their ports)
 * @property crossingEdgeCount edges with one end inside the container and the other outside it; the container
 *   node itself and its own ports count as outside
 */
data class ContainerSummary(
    val nodeCount: Int,
    val edgeCount: Int,
    val crossingEdgeCount: Int,
)

/**
 * A summary of the contents of the container node [containerNodeId] (the key of its child graph in its parent's
 * [GraphLayoutCompoundGraph.children]), or null when there is no such container. Whether it is collapsed or
 * not makes no difference to the counts.
 *
 * Optional: the view shows nothing by itself. A container's node content can show it, typically while the
 * container is collapsed. Reading it in a composition observes the graph, so the content shows the counts of
 * the current graph.
 */
fun GraphLayoutCompoundGraphState.containerSummary(containerNodeId: String): ContainerSummary? {
    fun find(graph: GraphLayoutCompoundGraph): GraphLayoutCompoundGraph? =
        graph.children[containerNodeId] ?: graph.children.values.firstNotNullOfOrNull { find(it) }

    val container = find(root) ?: return null
    fun portIds(ports: List<GraphLayoutCompoundPort>): List<String> = ports.flatMap { listOf(it.id) + portIds(it.ports) }
    var nodeCount = 0
    val inside = mutableSetOf<String>()
    fun collect(graph: GraphLayoutCompoundGraph) {
        graph.nodes.values.forEach { node ->
            nodeCount++
            inside += node.id
            inside += portIds(node.ports)
        }
        graph.children.values.forEach(::collect)
    }
    collect(container)

    var edgeCount = 0
    var crossingEdgeCount = 0
    fun countEdges(graph: GraphLayoutCompoundGraph) {
        graph.edges.values.forEach { edge ->
            val sourceInside = edge.sourceId in inside
            val targetInside = edge.targetId in inside
            when {
                sourceInside && targetInside -> edgeCount++
                sourceInside || targetInside -> crossingEdgeCount++
            }
        }
        graph.children.values.forEach(::countEdges)
    }
    countEdges(root)
    return ContainerSummary(nodeCount, edgeCount, crossingEdgeCount)
}

/**
 * Checks that the graph can be laid out: graph ids are unique and the containment tree has no cycles, every node is in
 * one graph only, node and port ids are unique, every edge end exists, and edges that end on edges are valid (spec
 * §7.8). [CompoundLayoutEngine.layout] calls it and fails on an invalid graph; [CompoundGraphLayoutView] then shows its
 * `layoutErrorContent`.
 */
fun GraphLayoutCompoundGraphState.validateInvariants(): CompoundGraphValidationResult {
    val errors = mutableListOf<String>()
    val seenGraphIds = mutableSetOf<String>()
    val nodeOwnerByNodeId = mutableMapOf<String, String>()
    val allNodeIds = mutableSetOf<String>()

    fun walk(graph: GraphLayoutCompoundGraph, path: List<String>) {
        if (graph.id in path) {
            errors.add("Containment cycle detected at graph '${graph.id}' via path ${path + graph.id}")
            return
        }
        if (!seenGraphIds.add(graph.id)) {
            errors.add("Graph id '${graph.id}' is reused; graph ids must be unique in the containment tree")
            return
        }

        graph.nodes.values.forEach { node ->
            if (!allNodeIds.add(node.id) && node.id !in nodeOwnerByNodeId) {
                errors.add("Node id '${node.id}' is already used by a port")
            }
            val existingOwner = nodeOwnerByNodeId[node.id]
            if (existingOwner != null) {
                errors.add("Node '${node.id}' is contained by both '$existingOwner' and '${graph.id}'")
            } else {
                nodeOwnerByNodeId[node.id] = graph.id
            }
            fun checkPorts(ownerId: String, ports: List<GraphLayoutCompoundPort>) {
                ports.forEach { port ->
                    // Port ids share the node id space, so edges can refer to them.
                    if (!allNodeIds.add(port.id)) {
                        errors.add("Port id '${port.id}' of '$ownerId' is already used by another node or port")
                    }
                    checkPorts(port.id, port.ports)
                }
            }
            checkPorts(node.id, node.ports)
        }

        graph.children.values.forEach { child ->
            walk(child, path + graph.id)
        }
    }

    walk(root, emptyList())


    val edgesById = mutableMapOf<String, GraphLayoutCompoundEdge>()
    val duplicateEdgeIds = mutableSetOf<String>()
    val edgeGraphIds = mutableSetOf<String>()
    fun collectEdges(graph: GraphLayoutCompoundGraph) {
        // A graph reached twice (a containment cycle, reported above) is collected once.
        if (!edgeGraphIds.add(graph.id)) return
        graph.edges.values.forEach { edge ->
            if (null != edgesById.put(edge.id, edge)) duplicateEdgeIds.add(edge.id)
        }
        graph.children.values.forEach(::collectEdges)
    }
    collectEdges(root)
    val validatedEdgeGraphs = mutableSetOf<String>()

    fun validateEdges(graph: GraphLayoutCompoundGraph) {
        if (!validatedEdgeGraphs.add(graph.id)) {
            return
        }
        graph.edges.values.forEach { edge ->
            fun checkEnd(endId: String, along: Double, which: String) {
                when {
                    endId in allNodeIds && endId in edgesById ->
                        errors.add("Edge '${edge.id}' $which '$endId' names both a node or port and an edge")
                    endId in allNodeIds -> Unit
                    endId == edge.id -> errors.add("Edge '${edge.id}' $which is the edge itself")
                    endId in duplicateEdgeIds -> errors.add("Edge '${edge.id}' $which '$endId' names an edge id that is used more than once")
                    endId in edgesById -> if (!(0.0 <= along && 1.0 >= along)) {
                        errors.add("Edge '${edge.id}' $which position $along on edge '$endId' is not between 0 and 1")
                    }
                    else -> errors.add("Edge '${edge.id}' $which '$endId' does not exist")
                }
            }
            checkEnd(edge.sourceId, edge.sourceAlong, "source")
            checkEnd(edge.targetId, edge.targetAlong, "target")
        }
        graph.children.values.forEach(::validateEdges)
    }

    validateEdges(root)
    edgeOnEdgeCycles(edgesById, allNodeIds).forEach { cycle ->
        errors.add("Edges ${cycle.joinToString(" -> ") { "'$it'" }} end on each other in a cycle")
    }
    return CompoundGraphValidationResult(errors = errors.distinct())
}


/**
 * The cycles among edges that end on edges (each as the edge ids along it, the first repeated at the end), for
 * example e2 ending on e3 and e3 ending on e2. An id that is also a node or port id is not followed.
 */
internal fun edgeOnEdgeCycles(edgesById: Map<String, GraphLayoutCompoundEdge>, nodeIds: Set<String>): List<List<String>> {
    fun hosts(edge: GraphLayoutCompoundEdge) = listOf(edge.sourceId, edge.targetId)
        .filter { it in edgesById && it !in nodeIds && it != edge.id }
        .distinct()
    val cycles = mutableListOf<List<String>>()
    // 0 = not visited, 1 = on the current path, 2 = done.
    val state = mutableMapOf<String, Int>()
    val path = mutableListOf<String>()
    fun visit(id: String) {
        state[id] = 1
        path.add(id)
        hosts(edgesById.getValue(id)).forEach { hostId ->
            when (state[hostId] ?: 0) {
                0 -> visit(hostId)
                1 -> cycles.add(path.subList(path.indexOf(hostId), path.size).toList() + hostId)
                else -> Unit
            }
        }
        path.removeAt(path.lastIndex)
        state[id] = 2
    }
    edgesById.keys.sorted().forEach { if (0 == (state[it] ?: 0)) visit(it) }
    return cycles
}
