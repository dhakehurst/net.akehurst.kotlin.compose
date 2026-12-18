package net.akehurst.kotlin.compose.layout.graph

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * A node as seen by [OrthogonalEdgeRouter], in global coordinates.
 *
 * [containerId] is the node that directly contains this one (null at the top level).
 */
data class RouterNode(
    /** The node's id, as used by [RouterEdge.sourceId] and [RouterEdge.targetId]. */
    val id: String,
    /** Left, in global coordinates. */
    val x: Double,
    /** Top, in global coordinates. */
    val y: Double,
    /** Width. */
    val width: Double,
    /** Height. */
    val height: Double,
    /**
     * The node that directly contains this one, or null at the top level. Edges may run inside the containers of their
     * ends.
     */
    val containerId: String?,
    /**
     * For a container: where its child area starts and ends, as insets from its border
     * (left, top, right, bottom). Edges avoid running inside the band between border and child area,
     * for example along a header.
     */
    val childAreaInsets: List<Double> = listOf(0.0, 0.0, 0.0, 0.0),
    /**
     * For a node on another node's border (e.g. a port): the host's id and the side the node is on.
     * Its edges leave it straight out through that side, or straight in towards the host's inside
     * when the other end is the host or inside it.
     */
    val borderHostId: String? = null,
    val borderSide: BorderSide? = null,
    /**
     * For a border node whose host is not a rectangle (see [NodeOutline]): where the host's outline is at this
     * node, as a y for the top and bottom sides and an x for the left and right. The host's bounding box beyond
     * that line is no obstacle for this node's edges, so they can reach the node. Null: the bounding box side.
     */
    val borderLine: Double? = null
)

/** An edge as seen by [OrthogonalEdgeRouter]. */
data class RouterEdge(
    /** The edge's id. */
    val id: String,
    /** The [RouterNode.id] the edge starts at. */
    val sourceId: String,
    /** The [RouterNode.id] the edge ends at. */
    val targetId: String,
    /** When given, the route starts at this point and leaves the source straight out through its side. */
    val sourceAnchor: EdgeEndAnchor? = null,
    /** When given, the route ends at this point, coming straight in through its side of the target. */
    val targetAnchor: EdgeEndAnchor? = null,
    /** Width across the edge of the symbol drawn at the source end, in dp; 0 for none. See [OrthogonalEdgeRouter.endSymbolGap]. */
    val sourceEndWidth: Double = 0.0,
    /** Width across the edge of the symbol drawn at the target end, in dp; 0 for none. */
    val targetEndWidth: Double = 0.0,
    /**
     * Length along the edge of the symbol drawn at the source end, in dp; 0 for none. The route runs straight out of
     * the source for at least this plus [OrthogonalEdgeRouter.endSymbolGap] before it bends, so the symbol sits on a
     * straight piece.
     */
    val sourceEndLength: Double = 0.0,
    /** Length along the edge of the symbol drawn at the target end, in dp; 0 for none. */
    val targetEndLength: Double = 0.0,
    /**
     * Size of the label drawn beside the line at the source end, in dp; null for none. Ends on one side of a node
     * are spread so that the label fits between its line and the next one: right of a vertical line, above a
     * horizontal one, as the view places it (see [OrthogonalEdgeRouter.endSymbolGap]).
     */
    val sourceLabelSize: GraphSize? = null,
    /** Size of the label drawn beside the line at the target end, in dp; null for none. */
    val targetLabelSize: GraphSize? = null,
    /**
     * Size of the MIDDLE label drawn on the line, in dp; null for none. Where no segment of the route has room for it
     * (half its size across the line clear of the nodes and of the child area of the container holding the edge), a
     * segment between two bends is moved across to where it has room, if it can be without entering a node.
     */
    val middleLabelSize: GraphSize? = null
)

/**
 * Routes edges with horizontal and vertical segments only, going around every node
 * that is not the source, the target, or a container of either.
 *
 * The search runs over a sparse grid made of the obstacle borders (plus [margin]) and the
 * node centre lines, and minimises length plus a cost per bend. Edges that share a segment
 * are then pushed apart by [edgeSpacing], in an order that avoids crossings where they part, and never into a
 * node; ends with end symbols on one side of a node are spaced by the symbols' widths ([endSymbolGap]).
 * The result is deterministic for identical input.
 */
class OrthogonalEdgeRouter(
    /**
     * Distance edges keep from the nodes they go around, in dp. Where no route keeps it, an edge still keeps out of the
     * nodes; spreading the routes apart keeps half of it (formal spec part 1, H10).
     */
    val margin: Double = 12.0,
    /** Cost of one bend, in dp of route length: a higher cost gives fewer bends and longer routes. */
    val bendCost: Double = 40.0,
    /** Cost multiplier for running inside a container's border band or along its border. */
    val bandCostFactor: Double = 6.0,
    /** Distance between edges that run side by side, in dp. */
    val edgeSpacing: Double = 8.0,
    /**
     * Smallest gap between the end symbols of neighbouring edge ends on one side of a node. Where an end has a symbol
     * ([RouterEdge.sourceEndWidth], [RouterEdge.targetEndWidth]), it and its neighbour on that side are at least half of
     * each symbol's width plus this gap apart, and at least [edgeSpacing]. A route also runs straight for at least
     * the symbol's length ([RouterEdge.sourceEndLength], [RouterEdge.targetEndLength]) plus this gap before it bends.
     */
    val endSymbolGap: Double = 4.0,
    /**
     * Extra cost of a route crossing another edge's route, in dp of route length. After all edges are routed, each
     * edge that crosses another is routed again with this cost, so it goes round where that is cheaper, for example
     * into another side of its target. 0 routes each edge on its own.
     */
    val crossingCost: Double = 2 * bendCost
) {

    private val eps = 1e-6

    internal companion object {
        /** Extra room on each side of a corridor to a port, so its centre line is clearly outside obstacles. */
        const val CORRIDOR_SLACK = 0.5

        /**
         * How far inside an end node the margin of one of its own ports stops blocking: the node's border stays blocked,
         * so no route leaves the node beside the port.
         */
        const val OWN_PORT_HOLE_INSET = 0.01

        /** How many times the states of an edge's first search its search in the crossing pass may take. */
        const val REROUTE_POLL_FACTOR = 2

        /** Directions are numbered 0 to 3: right (+x), down (+y), left (-x), up (-y); opposite ones are 2 apart. */
        const val DIRECTIONS = 4

        /** Index of the bottom inset in [RouterNode.childAreaInsets]. */
        const val BOTTOM_INSET = 3

        /**
         * Only an edge with at most this many crossings is routed again: in a dense diagram an edge that crosses
         * many others can rarely avoid them, and the search would cost much time.
         */
        const val MAX_REROUTED_CROSSINGS = 2
    }

    internal data class Rect(val left: Double, val top: Double, val right: Double, val bottom: Double) {
        val cx get() = (left + right) / 2.0
        val cy get() = (top + bottom) / 2.0
        fun inflate(d: Double) = Rect(left - d, top - d, right + d, bottom + d)

        /** This rectangle without the inside of [hole]: up to four rectangles, or this one when they do not overlap. */
        fun minus(hole: Rect): List<Rect> {
            val top = max(this.top, hole.top)
            val bottom = min(this.bottom, hole.bottom)
            if (max(left, hole.left) >= min(right, hole.right) || top >= bottom) return listOf(this)
            return listOfNotNull(
                Rect(left, this.top, right, hole.top).takeIf { it.bottom > it.top },
                Rect(left, hole.bottom, right, this.bottom).takeIf { it.bottom > it.top },
                Rect(left, top, hole.left, bottom).takeIf { it.right > it.left },
                Rect(hole.right, top, right, bottom).takeIf { it.right > it.left }
            )
        }

        fun containsStrict(x: Double, y: Double, e: Double) = x > left + e && x < right - e && y > top + e && y < bottom - e
        fun containsClosed(p: GraphPoint, e: Double) = p.x >= left - e && p.x <= right + e && p.y >= top - e && p.y <= bottom + e

        /** Whether the horizontal or vertical segment [a]-[b] runs through the inside of this rectangle. */
        fun crossedBy(a: GraphPoint, b: GraphPoint, e: Double): Boolean = if (abs(a.y - b.y) < e) {
            a.y > top + e && a.y < bottom - e && min(right, max(a.x, b.x)) - max(left, min(a.x, b.x)) > e
        } else {
            a.x > left + e && a.x < right - e && min(bottom, max(a.y, b.y)) - max(top, min(a.y, b.y)) > e
        }
    }

    /**
     * Where an edge's route may not go when its segments are pushed apart: through [rects] (the nodes it went
     * around, grown by half the router margin, and its own source and target, not grown), with its ends off [source]
     * and [target], or out of [confine].
     */
    internal class KeepOut(
        val rects: List<Rect>,
        val source: Rect,
        val target: Rect,
        val confine: Rect?,
        /** Shortest first and last segment wanted (for the end symbols); 0 for no limit. */
        val sourceEndLength: Double = 0.0,
        val targetEndLength: Double = 0.0,
        /** Whether the route may not move at all (an edge between a port and its owner); the others move clear of it. */
        val fixed: Boolean = false
    )

    /** What [findPath] needs to route one edge, worked out once and used again for a second pass. */
    internal data class Job(
        val edge: RouterEdge,
        val source: Rect,
        val target: Rect,
        val obstacles: List<Rect>,
        val bands: List<Pair<Rect, Rect>>,
        val nested: Boolean,
        val sourceDir: Int?,
        val targetDir: Int?,
        val confine: Rect?,
        val sourceLength: Double,
        val targetLength: Double,
        /** Lines drawn already (see [FixedLines]) that the route should not run along. */
        val along: FixedIndex = FixedIndex.NONE,
        /**
         * Obstacles among [obstacles] that are ports (or port labels) on the source node or the target node, each with
         * that node: their margin does not block the inside of the node, so the route can start or end at its centre.
         */
        val ownPorts: Map<Rect, Rect> = emptyMap()
    )

    /**
     * Routes [edges] around [nodes] and returns each route, from source to target, in the coordinates of the nodes.
     * Edges whose ends are not in [nodes] are left out.
     */
    fun route(nodes: List<RouterNode>, edges: List<RouterEdge>): Map<String, List<GraphPoint>> = route(nodes, edges, FixedLines.NONE)

    /**
     * As [route], keeping clear of [fixed] lines drawn already (for example buses): the routes avoid running along
     * them, and an end does not meet a node side next to where a fixed line meets it.
     */
    internal fun route(nodes: List<RouterNode>, edges: List<RouterEdge>, fixed: FixedLines): Map<String, List<GraphPoint>> {
        val graph = JobBuilder(nodes, FixedIndex.of(fixed.segments))
        val ends = RouteEndAdjuster(this, fixed)
        val routes = mutableMapOf<String, List<GraphPoint>>()
        val keepOutById = mutableMapOf<String, KeepOut>()
        val scratch = SearchScratch()
        val jobs = mutableListOf<Job>()
        val pollsById = mutableMapOf<String, Int>()
        val (loops, others) = edges.sortedBy { it.id }.partition { it.sourceId == it.targetId || isPortToOwner(it, graph.nodesById) }
        others.forEach { edge ->
            val job = graph.jobFor(edge)?.let { ends.anchorClearOfFixed(it) } ?: return@forEach
            jobs.add(job)
            routes[edge.id] = findPath(job, scratch, emptyList())
            pollsById[edge.id] = scratch.polls
            keepOutById[edge.id] = keepOutOf(job)
        }
        rerouteCrossing(jobs, routes, scratch, graph.rectById.values, pollsById)
        ends.splitForks(jobs, routes, scratch, keepOutById, pollsById)
        ends.clearFixedEnds(jobs, routes, scratch, keepOutById, pollsById)
        val placedLoops = selfLoopRoutes(nodes, loops.filter { it.sourceId in graph.rectById }, jobs.map { it.edge }, routes, fixed, keepOutById)
        routes.putAll(placedLoops)
        val spreader = RouteSpreader(edgeSpacing, endSymbolGap, minEndLength = margin / 2.0)
        val spread = spreader.spreadEnds(spreader.nudge(routes, keepOutById), edges, graph.rectById, keepOutById).toMutableMap()
        MiddleLabelRoomMaker(nodes, margin, edgeSpacing).make(others, spread, keepOutById)
        // A self loop that spreading has bent out of shape keeps the route it was placed with; so does every edge
        // between a port and its owner (spreading only moves the other routes clear of it).
        val loopShape = SelfLoopPlacer(margin, edgeSpacing)
        val broken = placedLoops.filter { (id, _) ->
            val loop = loops.first { it.id == id }
            loop.sourceId != loop.targetId || !loopShape.isLoopOn(spread[id], graph.rectById.getValue(loop.sourceId))
        }
        return spread + broken
    }

    /** The [nodes] as the searches see them, and the [Job] for routing an edge among them. */
    private inner class JobBuilder(private val nodes: List<RouterNode>, private val along: FixedIndex) {
        val nodesById = nodes.associateBy { it.id }
        val rectById = nodes.associate { it.id to Rect(it.x, it.y, it.x + it.width, it.y + it.height) }
        private val ancestorsById = mutableMapOf<String, Set<String>>()

        fun ancestors(id: String): Set<String> = ancestorsById.getOrPut(id) {
            val result = mutableSetOf<String>()
            var current = nodesById[id]?.containerId
            while (null != current && result.add(current)) {
                current = nodesById[current]?.containerId
            }
            result
        }

        /** The direction an edge leaves a border node in, or null for an ordinary node. */
        fun exitDirection(id: String, otherId: String): Int? {
            val n = nodesById[id]
            val host = n?.borderHostId
            val side = n?.borderSide
            if (null == host || null == side) return null
            val outward = dirOf(side)
            val inward = otherId == host || host in ancestors(otherId)
            return if (inward) (outward + 2) % DIRECTIONS else outward
        }

        /** The containers that [id] is inside of. A border node whose edge goes inwards (to [otherId]) counts as inside its host. */
        private fun inside(id: String, otherId: String): Set<String> {
            val host = nodesById[id]?.borderHostId
            val inward = null != host && (otherId == host || host in ancestors(otherId))
            return if (inward) ancestors(id) + host else ancestors(id)
        }

        /** The nodes [edge] goes around. A node inside its source or target is not one either (edge to/from a container). */
        private fun obstacles(edge: RouterEdge): List<Rect> {
            val sourceAncestors = ancestors(edge.sourceId)
            val targetAncestors = ancestors(edge.targetId)
            return nodes
                .filter { n ->
                    n.id != edge.sourceId && n.id != edge.targetId &&
                        n.id !in sourceAncestors && n.id !in targetAncestors &&
                        ancestors(n.id).none { it == edge.sourceId || it == edge.targetId }
                }
                .sortedBy { it.id }
                .flatMap { n ->
                    trimmedHost(nodesById[edge.sourceId], n.id, rectById)
                        ?: trimmedHost(nodesById[edge.targetId], n.id, rectById)
                        ?: listOf(rectById.getValue(n.id))
                }
        }

        /** The [containers] an edge is inside of, each with its child area: it may cross their band, but should not run along it. */
        private fun bands(containers: Set<String>): List<Pair<Rect, Rect>> = containers.sorted().mapNotNull { id ->
            val n = nodesById[id] ?: return@mapNotNull null
            val outer = rectById.getValue(id)
            val i = n.childAreaInsets
            outer to Rect(outer.left + i[0], outer.top + i[1], outer.right - i[2], outer.bottom - i[BOTTOM_INSET])
        }

        /** The job for routing [edge], or null when one of its ends is not a node. */
        fun jobFor(edge: RouterEdge): Job? {
            val source = rectById[edge.sourceId]
            val target = rectById[edge.targetId]
            if (null == source || null == target) return null
            val sourceAncestors = ancestors(edge.sourceId)
            val targetAncestors = ancestors(edge.targetId)
            // The route stays inside the innermost container holding both ends.
            val confine = (inside(edge.sourceId, edge.targetId) intersect inside(edge.targetId, edge.sourceId))
                .mapNotNull { rectById[it] }
                .minByOrNull { it.width() * it.height() }
            val nested = edge.targetId in sourceAncestors || edge.sourceId in targetAncestors
            return Job(
                edge, source, target, obstacles(edge), bands(sourceAncestors + targetAncestors), nested,
                edge.sourceAnchor?.let { dirOf(it.side) } ?: exitDirection(edge.sourceId, edge.targetId),
                edge.targetAnchor?.let { dirOf(it.side) } ?: exitDirection(edge.targetId, edge.sourceId),
                confine,
                sourceLength = if (0.0 < edge.sourceEndLength) edge.sourceEndLength + endSymbolGap else 0.0,
                targetLength = if (0.0 < edge.targetEndLength) edge.targetEndLength + endSymbolGap else 0.0,
                along = along,
                // Not for a node that holds the other end: a nested route runs inside it, where its ports must stay obstacles.
                ownPorts = (if (edge.sourceId in targetAncestors) emptyMap() else ownPorts(edge.sourceId)) +
                    (if (edge.targetId in sourceAncestors) emptyMap() else ownPorts(edge.targetId))
            )
        }

        /** The node a port (or port label, by its router id) is on, through any ports between them; null for a node. */
        private fun ownerOfPort(id: String): String? {
            var current: String = nodesById[id.removePrefix(PORT_LABEL_ROUTER_ID_PREFIX)]?.borderHostId ?: return null
            var host: String? = nodesById[current]?.borderHostId
            while (null != host) {
                current = host
                host = nodesById[current]?.borderHostId
            }
            return current
        }

        /** The ports and port labels on node [endId], each with the node's rectangle; empty when [endId] is a port. */
        private fun ownPorts(endId: String): Map<Rect, Rect> {
            val end = nodesById[endId]
            if (null == end || null != end.borderHostId) return emptyMap()
            val hole = rectById.getValue(endId)
            return portsByOwner[endId].orEmpty().associate { rectById.getValue(it) to hole }
        }

        /** The ids of the ports and port labels on each node, by the node's id. */
        private val portsByOwner: Map<String, List<String>> by lazy {
            nodes.mapNotNull { n -> ownerOfPort(n.id)?.let { it to n.id } }.groupBy({ it.first }, { it.second })
        }
    }

    /**
     * The obstacles of [hostId] for an edge of [end], when [end] is on [hostId]'s outline inside its bounding box:
     * the box with a corridor from the box side to the outline in front of [end], just wide enough (with the
     * obstacle [margin]) for a route along [end]'s centre line. Null otherwise.
     */
    private fun trimmedHost(end: RouterNode?, hostId: String, rectById: Map<String, Rect>): List<Rect>? {
        val line = end?.borderLine?.takeIf { hostId == end.borderHostId }
        val r = rectById.getValue(hostId)
        val port = end?.let { rectById[it.id] }
        return when {
            null == line || null == port -> null
            BorderSide.TOP == end.borderSide -> {
                val l = min(max(r.top, line), r.bottom)
                listOf(r.copy(top = l)) + beside(r.left, r.right, port.cx) { a, b -> Rect(a, r.top, b, l) }
            }
            BorderSide.BOTTOM == end.borderSide -> {
                val l = max(min(r.bottom, line), r.top)
                listOf(r.copy(bottom = l)) + beside(r.left, r.right, port.cx) { a, b -> Rect(a, l, b, r.bottom) }
            }
            BorderSide.LEFT == end.borderSide -> {
                val l = min(max(r.left, line), r.right)
                listOf(r.copy(left = l)) + beside(r.top, r.bottom, port.cy) { a, b -> Rect(r.left, a, l, b) }
            }
            BorderSide.RIGHT == end.borderSide -> {
                val l = max(min(r.right, line), r.left)
                listOf(r.copy(right = l)) + beside(r.top, r.bottom, port.cy) { a, b -> Rect(l, a, r.right, b) }
            }
            else -> null
        }
    }

    /**
     * The parts of the span [lo]..[hi] on either side of a corridor centred on [centre], made into rectangles by
     * [rect]. The corridor is 2 * ([margin] + [CORRIDOR_SLACK]) wide, so after inflating by [margin] the centre
     * line stays free.
     */
    private fun beside(lo: Double, hi: Double, centre: Double, rect: (Double, Double) -> Rect): List<Rect> {
        val gapLo = centre - margin - CORRIDOR_SLACK
        val gapHi = centre + margin + CORRIDOR_SLACK
        return listOfNotNull(
            if (gapLo > lo) rect(lo, gapLo) else null,
            if (hi > gapHi) rect(gapHi, hi) else null,
        )
    }

    /** Whether [edge] runs between a port and the node it is on (drawn like a self loop, see [SelfLoopPlacer.portLoop]). */
    internal fun isPortToOwner(edge: RouterEdge, nodesById: Map<String, RouterNode>): Boolean =
        edge.targetId == nodesById[edge.sourceId]?.borderHostId || edge.sourceId == nodesById[edge.targetId]?.borderHostId

    /**
     * Routes for the self loops among [loops] (edges whose source is their target), given the [routes] of the
     * [others] edges: a small loop out of one side of the node and back, on the side with the fewest other edge ends
     * that has room for it (see [SelfLoopPlacer]). When [keepOutById] is given, what the spreading of each loop must
     * keep is put in it: out of the other nodes, its ends on its node, inside its node's container, and its first and
     * last segments long enough for its end symbols. Edges among [loops] between a port and its owner are drawn like
     * self loops too ([PortLoopPlacer.loops]).
     */
    internal fun selfLoopRoutes(
        nodes: List<RouterNode>,
        loops: List<RouterEdge>,
        others: List<RouterEdge>,
        routes: Map<String, List<GraphPoint>>,
        fixed: FixedLines = FixedLines.NONE,
        keepOutById: MutableMap<String, KeepOut>? = null
    ): Map<String, List<GraphPoint>> {
        if (loops.isEmpty()) return emptyMap()
        val nodesById = nodes.associateBy { it.id }
        val rectById = nodes.associate { it.id to Rect(it.x, it.y, it.x + it.width, it.y + it.height) }
        val (ownLoops, portLoops) = loops.partition { it.sourceId == it.targetId }
        fun chain(id: String): Set<String> {
            val result = mutableSetOf(id)
            var current = nodesById[id]?.containerId
            while (null != current && result.add(current)) current = nodesById[current]?.containerId
            return result
        }

        // A node is no obstacle to a loop on itself, a node it contains, or a node it is inside. Ports are obstacles.
        fun related(loopNodeId: String, otherId: String): Boolean = loopNodeId in chain(otherId) || otherId in chain(loopNodeId)
        val fixedEnds = fixed.endsByNodeId.flatMap { (id, ends) -> ends.map { id to it.side } }
        fun holders(id: String): List<Rect> = (chain(id) - id).mapNotNull { rectById[it] }
        val placer = SelfLoopPlacer(margin, edgeSpacing)
        // A loop on a port goes out of the port's outward side (H12).
        val ownPlaced = placer.place(ownLoops, others, routes, rectById, ::related, fixedEnds, ::holders) { id ->
            nodesById[id]?.takeIf { null != it.borderHostId }?.borderSide
        }
        val portPlaced = PortLoopPlacer(margin, edgeSpacing).loops(portLoops, nodesById, rectById, routes + ownPlaced, ownPlaced.keys)
        val placed = ownPlaced + portPlaced
        keepOutById?.let { keepOuts ->
            ownLoops.filter { it.id in placed }.forEach { loop ->
                val r = rectById.getValue(loop.sourceId)
                val rects = rectById.filterKeys { !related(loop.sourceId, it) }.values.toList() + r
                // The same shortest end segments as an ordinary edge's job gets for its end symbols.
                keepOuts[loop.id] = KeepOut(
                    rects, r, r, nodesById[loop.sourceId]?.containerId?.let { rectById[it] },
                    sourceEndLength = if (0.0 < loop.sourceEndLength) loop.sourceEndLength + endSymbolGap else 0.0,
                    targetEndLength = if (0.0 < loop.targetEndLength) loop.targetEndLength + endSymbolGap else 0.0
                )
            }
            // An edge between a port and its owner keeps its place: the other routes are spread clear of it.
            portPlaced.keys.forEach { id ->
                val r = rectById.getValue(portLoops.first { id == it.id }.sourceId)
                keepOuts[id] = KeepOut(emptyList(), r, r, null, fixed = true)
            }
        }
        return placed
    }

    /**
     * The fewest bends from a point heading in [dir] to a point ([dx], [dy]) away, with nothing in the way
     * and no turning back on the spot.
     */
    private fun minBends(dx: Double, dy: Double, dir: Int): Int {
        // ahead: along dir; side: across it
        val ahead = dx * dxs[dir] + dy * dys[dir]
        val side = abs(dx * dys[dir] - dy * dxs[dir])
        val onLine = side < eps
        return when {
            onLine && ahead > -eps -> 0 // straight ahead, or there
            !onLine && ahead > -eps -> 1
            !onLine -> 2
            else -> 3 // straight behind
        }
    }

    /** Arrays for the searches of one [route] call, grown as needed and reused from edge to edge. */
    internal class SearchScratch {
        var stamps = IntArray(0)
        var dist = DoubleArray(0)
        var prev = IntArray(0)
        private var current = 0

        /** States taken from the queue by the last search. */
        var polls = 0

        /** The most states a search may take from the queue before it gives up (and returns no route). */
        var pollLimit = Int.MAX_VALUE

        /** Starts a search over [size] states; returns its stamp. */
        fun begin(size: Int): Int {
            if (stamps.size < size) {
                stamps = IntArray(size); dist = DoubleArray(size); prev = IntArray(size); current = 0
            }
            return ++current
        }
    }

    private fun Rect.width() = right - left
    private fun Rect.height() = bottom - top

    // direction: 0 = +x, 1 = +y, 2 = -x, 3 = -y

    private val dxs = intArrayOf(1, 0, -1, 0)
    private val dys = intArrayOf(0, 1, 0, -1)

    /** The direction going out of [side]. */
    internal fun dirOf(side: BorderSide): Int = when (side) {
        BorderSide.RIGHT -> 0
        BorderSide.BOTTOM -> 1
        BorderSide.LEFT -> 2
        BorderSide.TOP -> 3
    }

    /** The middle of the side of [r] that faces [dir], or the point of that side in front of [at] when given. */
    internal fun sideMiddle(r: Rect, dir: Int, at: GraphPoint? = null): GraphPoint = when (dir) {
        0 -> GraphPoint(r.right, at?.y ?: r.cy)
        1 -> GraphPoint(at?.x ?: r.cx, r.bottom)
        2 -> GraphPoint(r.left, at?.y ?: r.cy)
        else -> GraphPoint(at?.x ?: r.cx, r.top)
    }

    /** A point [distance] beyond the side of [r] that faces [dir] (in front of [at] when given). */
    private fun stub(r: Rect, dir: Int, distance: Double, at: GraphPoint? = null): GraphPoint =
        sideMiddle(r, dir, at).let { (x, y) -> GraphPoint(x + dxs[dir] * distance, y + dys[dir] * distance) }

    internal fun findPath(job: Job, scratch: SearchScratch, crossings: List<Pair<GraphPoint, GraphPoint>>): List<GraphPoint> = findPath(
        job.source, job.target, job.obstacles, job.bands, job.nested, job.sourceDir, job.targetDir, job.confine, scratch,
        job.edge.sourceAnchor?.point, job.edge.targetAnchor?.point, job.sourceLength, job.targetLength, crossings, job.along,
        ownPorts = job.ownPorts
    )

    /**
     * What the spreading of [job]'s route must keep: half the margin from the nodes it goes around (H10), on its ends,
     * inside its container.
     */
    internal fun keepOutOf(job: Job) = KeepOut(
        rects = job.obstacles.map { it.inflate(margin / 2.0) } + if (job.nested) emptyList() else listOf(job.source, job.target),
        source = job.source,
        target = job.target,
        confine = job.confine,
        sourceEndLength = job.sourceLength,
        targetEndLength = job.targetLength
    )

    /**
     * A second pass: each edge of [jobs] that crosses others in [routes] is routed again, with a cost for each
     * crossing. The new route is taken only when it crosses fewer edges and stays within the box around the [nodes]
     * and the old route, so avoiding a crossing never takes an edge round the outside of the diagram. A search may
     * take at most [REROUTE_POLL_FACTOR] times the states of the edge's first search ([pollsById]); one that needs
     * more keeps the old route, so the pass costs at most a few times the first one.
     */
    private fun rerouteCrossing(
        jobs: List<Job>,
        routes: MutableMap<String, List<GraphPoint>>,
        scratch: SearchScratch,
        nodes: Collection<Rect>,
        pollsById: Map<String, Int>
    ) {
        if (0.0 >= crossingCost || 2 > jobs.size || nodes.isEmpty()) return
        val nodeBox = Rect(nodes.minOf { it.left }, nodes.minOf { it.top }, nodes.maxOf { it.right }, nodes.maxOf { it.bottom })
        // Each route's segments with their bounding box, kept up to date as routes change.
        val segmentsById = routes.mapValuesTo(mutableMapOf()) { (_, r) -> boxedSegments(r) }
        fun othersNear(id: String, region: Rect) = segmentsById.asSequence()
            .filter { (other, _) -> other != id }
            .flatMap { (_, segments) -> segments.asSequence() }
            .filter { (box, _) -> box.left <= region.right && region.left <= box.right && box.top <= region.bottom && region.top <= box.bottom }
            .map { (_, segment) -> segment }
            .toList()
        jobs.forEach { job ->
            val id = job.edge.id
            val old = routes.getValue(id)
            // Only segments near the edge's ends and old route are charged in the search; the result is checked
            // against all segments near it.
            val near = othersNear(id, boundsOf(old, job.source, job.target).inflate(2 * margin))
            val crossings = crossingCount(old, near)
            if (crossings in 1..MAX_REROUTED_CROSSINGS) {
                val box = boundsOf(old, nodeBox)
                scratch.pollLimit = REROUTE_POLL_FACTOR * (pollsById[id] ?: 0) + REROUTE_POLL_FACTOR
                val new = findPath(job, scratch, near)
                scratch.pollLimit = Int.MAX_VALUE
                val better = new.isNotEmpty() && new.all { box.containsClosed(it, eps) } &&
                    crossingCount(new, othersNear(id, boundsOf(new))) < crossings
                if (better) {
                    routes[id] = new
                    segmentsById[id] = boxedSegments(new)
                }
            }
        }
    }

    /** The segments of [route], each with its bounding box. */
    internal fun boxedSegments(route: List<GraphPoint>) = route.zipWithNext { a, b ->
        Rect(min(a.x, b.x), min(a.y, b.y), max(a.x, b.x), max(a.y, b.y)) to (a to b)
    }

    /** The box around [points] and [rects]. */
    internal fun boundsOf(points: List<GraphPoint>, vararg rects: Rect): Rect = Rect(
        min(points.minOf { it.x }, rects.minOfOrNull { it.left } ?: Double.MAX_VALUE),
        min(points.minOf { it.y }, rects.minOfOrNull { it.top } ?: Double.MAX_VALUE),
        max(points.maxOf { it.x }, rects.maxOfOrNull { it.right } ?: -Double.MAX_VALUE),
        max(points.maxOf { it.y }, rects.maxOfOrNull { it.bottom } ?: -Double.MAX_VALUE)
    )

    /** How many times [route] properly crosses one of [others] (horizontal and vertical segments only). */
    internal fun crossingCount(route: List<GraphPoint>, others: List<Pair<GraphPoint, GraphPoint>>): Int =
        route.zipWithNext().sumOf { (a, b) -> others.count { (c, d) -> crosses(a, b, c, d) } }

    /** Whether the horizontal or vertical segments [a]-[b] and [c]-[d] cross, each passing strictly through the other. */
    private fun crosses(a: GraphPoint, b: GraphPoint, c: GraphPoint, d: GraphPoint): Boolean {
        val abHorizontal = abs(a.y - b.y) < eps
        val cdHorizontal = abs(c.y - d.y) < eps
        if (abHorizontal == cdHorizontal) return false
        val (h, v) = if (abHorizontal) (a to b) to (c to d) else (c to d) to (a to b)
        val (h1, h2) = h
        val (v1, v2) = v
        return abs(v1.x - v2.x) < eps &&
            v1.x > min(h1.x, h2.x) + eps && v1.x < max(h1.x, h2.x) - eps &&
            h1.y > min(v1.y, v2.y) + eps && h1.y < max(v1.y, v2.y) - eps
    }

    /**
     * [sourceDir] and [targetDir], when given, fix the direction the route leaves the source in and
     * the direction it leaves the target in (so it arrives the opposite way). The route then starts
     * and ends with a straight piece out of that side.
     */
    private fun findPath(
        source: Rect,
        target: Rect,
        obstacles: List<Rect>,
        bands: List<Pair<Rect, Rect>>,
        nested: Boolean,
        sourceDir: Int? = null,
        targetDir: Int? = null,
        /** When given, the route may not leave this rectangle. */
        confine: Rect? = null,
        scratch: SearchScratch = SearchScratch(),
        /** With [sourceDir]: the route starts here instead of the middle of the side. */
        sourceAt: GraphPoint? = null,
        /** With [targetDir]: the route ends here instead of the middle of the side. */
        targetAt: GraphPoint? = null,
        /** The route runs straight out of the source at least this far before it bends; 0 for no limit. */
        sourceLength: Double = 0.0,
        /** The route runs straight into the target at least this far after its last bend; 0 for no limit. */
        targetLength: Double = 0.0,
        /** Segments of other routes: crossing one costs [crossingCost]. */
        crossings: List<Pair<GraphPoint, GraphPoint>> = emptyList(),
        /** Fixed lines: running along one costs as much as running along a container's border band. */
        along: FixedIndex = FixedIndex.NONE,
        /** How far the route must keep from the [obstacles]. */
        clearance: Double = margin,
        /**
         * Whether the route may also turn at the end point, a margin out from the target, instead of coming in
         * straight from further out. Used only when no route comes in straight, for example where the end point
         * lies on the edge of [confine] (a node next to its container's border). The retry with clearance 0 keeps it.
         */
        turnAtEnd: Boolean = false,
        /** Obstacles that are ports on an end node, each with that node (see [Job.ownPorts]). */
        ownPorts: Map<Rect, Rect> = emptyMap()
    ): List<GraphPoint> {
        // The margin around a port of an end node does not block the inside of that node, but it does block its border:
        // the route still leaves the node at a side centre that keeps the margin from the port.
        val inflated = obstacles.flatMap { o ->
            val node = ownPorts[o]
            if (null == node) listOf(o.inflate(clearance)) else o.inflate(clearance).minus(node.inflate(-OWN_PORT_HOLE_INSET))
        }
        val xs = mutableSetOf<Double>()
        val ys = mutableSetOf<Double>()
        listOf(source, target).forEach { r ->
            xs.add(r.cx); ys.add(r.cy)
            xs.add(r.left - margin); xs.add(r.right + margin)
            ys.add(r.top - margin); ys.add(r.bottom + margin)
        }
        val startPoint = sourceDir?.let { stub(source, it, margin, sourceAt) } ?: GraphPoint(source.cx, source.cy)
        val endPoint = targetDir?.let { stub(target, it, margin, targetAt) } ?: GraphPoint(target.cx, target.cy)
        val sourceStub = sourceDir?.let { stub(source, it, 2 * margin, sourceAt) }
        val targetStub = targetDir?.let { stub(target, it, 2 * margin, targetAt) }
        listOfNotNull(sourceStub, targetStub, startPoint, endPoint)
            .forEach { (x, y) -> xs.add(x); ys.add(y) }
        // Lines where a route may first bend after an end symbol.
        listOf(source to sourceLength, target to targetLength).filter { 0.0 < it.second }.forEach { (r, l) ->
            xs.add(r.left - l); xs.add(r.right + l); ys.add(r.top - l); ys.add(r.bottom + l)
        }
        sourceDir?.takeIf { 0.0 < sourceLength }?.let { stub(source, it, sourceLength, sourceAt) }?.let { (x, y) -> xs.add(x); ys.add(y) }
        targetDir?.takeIf { 0.0 < targetLength }?.let { stub(target, it, targetLength, targetAt) }?.let { (x, y) -> xs.add(x); ys.add(y) }
        inflated.forEach { r -> xs.add(r.left); xs.add(r.right); ys.add(r.top); ys.add(r.bottom) }
        bands.forEach { (outer, inner) ->
            // Lines just inside the child area and just outside the border, so routes can keep clear of both.
            xs.add(inner.left + margin); xs.add(inner.right - margin); ys.add(inner.top + margin); ys.add(inner.bottom - margin)
            xs.add(outer.left - margin); xs.add(outer.right + margin); ys.add(outer.top - margin); ys.add(outer.bottom + margin)
        }
        // Length of a segment that runs along a container's border band (header, frame, or just outside the border).
        fun lengthAlongBands(x1: Double, y1: Double, x2: Double, y2: Double): Double = bands.sumOf { (outer, inner) ->
            val half = margin / 2.0
            if (abs(y1 - y2) < eps) {
                val inTop = y1 > outer.top - half && y1 < inner.top + half
                val inBottom = y1 > inner.bottom - half && y1 < outer.bottom + half
                if (!(inTop || inBottom)) 0.0 else max(0.0, min(max(x1, x2), outer.right) - max(min(x1, x2), outer.left))
            } else {
                val inLeft = x1 > outer.left - half && x1 < inner.left + half
                val inRight = x1 > inner.right - half && x1 < outer.right + half
                if (!(inLeft || inRight)) 0.0 else max(0.0, min(max(y1, y2), outer.bottom) - max(min(y1, y2), outer.top))
            }
        }

        // Lines midway between neighbouring coordinates give routes room in narrow channels.
        val xList = withMidpoints(xs.sorted())
        val yList = withMidpoints(ys.sorted())

        fun outsideConfine(x: Double, y: Double) =
            confine != null && (x < confine.left - eps || x > confine.right + eps || y < confine.top - eps || y > confine.bottom + eps)
        // Which grid points, and which midpoints of grid segments, are strictly inside an obstacle: worked out
        // once per search, a rectangle at a time, instead of testing every obstacle at every step.
        val xMid = DoubleArray(max(0, xList.size - 1)) { (xList[it] + xList[it + 1]) / 2.0 }
        val yMid = DoubleArray(max(0, yList.size - 1)) { (yList[it] + yList[it + 1]) / 2.0 }
        val xArr = xList.toDoubleArray()
        val yArr = yList.toDoubleArray()
        val pointInObstacle = insideAnyObstacle(inflated, xArr, yArr, eps)
        val hMidInObstacle = insideAnyObstacle(inflated, xMid, yArr, eps) // (x_i + x_i+1) / 2, y_j
        val vMidInObstacle = insideAnyObstacle(inflated, xArr, yMid, eps) // x_i, (y_j + y_j+1) / 2
        fun blockedGridPoint(xi: Int, yi: Int) = outsideConfine(xArr[xi], yArr[yi]) || pointInObstacle[xi * yArr.size + yi]
        fun blockedSegment(xi1: Int, yi1: Int, xi2: Int, yi2: Int): Boolean {
            val midBlocked = if (yi1 == yi2) {
                val i = min(xi1, xi2)
                outsideConfine(xMid[i], yArr[yi1]) || hMidInObstacle[i * yArr.size + yi1]
            } else {
                val j = min(yi1, yi2)
                outsideConfine(xArr[xi1], yMid[j]) || vMidInObstacle[xi1 * yMid.size + j]
            }
            return midBlocked || blockedGridPoint(xi1, yi1) || blockedGridPoint(xi2, yi2)
        }

        // Crossings of other routes, per grid step, only where there are any: horizontal steps (x_i to x_i+1 at y_j,
        // key i * ny + j) and vertical ones (key -1 - (i * (ny - 1) + j)). A segment lying exactly on a grid line
        // x_k is charged to the step x_(k-1) to x_k only, so a route that just reaches that line (and turns along it
        // or ends there) also pays for it; this only biases the cost, it never makes a route invalid.
        val crossed = HashMap<Int, Int>()
        crossings.forEach { (c, d) ->
            if (abs(c.x - d.x) < eps && abs(c.y - d.y) > eps) {
                val i = firstIndex(xArr) { it >= c.x - eps } - 1
                if (i in 0 until xArr.size - 1) {
                    for (j in firstIndex(yArr) { it > min(c.y, d.y) + eps } until firstIndex(yArr) { it >= max(c.y, d.y) - eps }) {
                        val key = i * yArr.size + j
                        crossed[key] = (crossed[key] ?: 0) + 1
                    }
                }
            } else if (abs(c.y - d.y) < eps && abs(c.x - d.x) > eps) {
                val j = firstIndex(yArr) { it >= c.y - eps } - 1
                if (j in 0 until yArr.size - 1) {
                    for (i in firstIndex(xArr) { it > min(c.x, d.x) + eps } until firstIndex(xArr) { it >= max(c.x, d.x) - eps }) {
                        val key = -1 - (i * (yArr.size - 1) + j)
                        crossed[key] = (crossed[key] ?: 0) + 1
                    }
                }
            }
        }
        // Whether a bend at (x, y) from dir to nd leaves too short a straight piece at an end with a symbol: the
        // piece just come out of the source, or the one about to go into the target.
        fun tooShortBend(x: Double, y: Double, dir: Int, nd: Int): Boolean {
            fun within(r: Rect, d: Int, l: Double): Boolean {
                val distance = when (d) {
                    0 -> r.left - x
                    1 -> r.top - y
                    2 -> x - r.right
                    else -> y - r.bottom
                }
                val across = if (0 == d % 2) y > r.top + eps && y < r.bottom - eps else x > r.left + eps && x < r.right - eps
                return across && distance > eps && distance < l - eps
            }
            // Heading nd towards the target, or having come in direction dir from the source (behind, opposite dir).
            return (0.0 < targetLength && within(target, nd, targetLength)) ||
                (0.0 < sourceLength && within(source, (dir + 2) % 4, sourceLength))
        }

        val sx = xList.indexOf(startPoint.x)
        val sy = yList.indexOf(startPoint.y)
        val tx = xList.indexOf(endPoint.x)
        val ty = yList.indexOf(endPoint.y)
        // Coming into the end point from outside the target, opposite to the way it would leave.
        val arrivalDir = targetDir?.let { (it + 2) % 4 }

        // Dijkstra over (grid point, direction); cost = length + bendCost per turn.
        // A state is the index (xi * ny + yi) * 4 + dir.
        val ny = yList.size
        val stateCount = xList.size * ny * 4
        // Reused from edge to edge: a state's dist and prev count only when its stamp is this search's.
        val stamp = scratch.begin(stateCount)
        val stamps = scratch.stamps
        val distArr = scratch.dist
        val prevArr = scratch.prev
        fun dist(s: Int) = if (stamps[s] == stamp) distArr[s] else Double.MAX_VALUE
        fun prev(s: Int) = if (stamps[s] == stamp) prevArr[s] else -1
        fun set(s: Int, d: Double, p: Int) { stamps[s] = stamp; distArr[s] = d; prevArr[s] = p }
        val queue = IntMinQueue()
        // A*: every step costs at least its length, so the remaining straight-line (Manhattan) distance
        // never overestimates; the route found is as cheap as with plain Dijkstra, with far fewer states visited.
        val ex = xArr[tx]
        val ey = yArr[ty]
        fun h(xi: Int, yi: Int): Double = abs(xArr[xi] - ex) + abs(yArr[yi] - ey)
        // Plus the fewest bends to the end point with nothing in the way, which is also never too many.
        fun hBends(xi: Int, yi: Int, dir: Int): Double = bendCost * minBends(ex - xArr[xi], ey - yArr[yi], dir)
        for (d in 0..3) {
            if (sourceDir != null && d != sourceDir) continue
            val s = (sx * ny + sy) * 4 + d
            set(s, 0.0, -1)
            queue.add(h(sx, sy) + hBends(sx, sy, d), 0.0, s)
        }
        // Whether a route heading nd may turn into arrival at the end point. As in the main loop, a nested edge
        // (between a container and something in it) does not keep room for its end symbols.
        fun turnsInto(nd: Int, arrival: Int): Boolean = nd != arrival && nd != (arrival + 2) % 4 && (nested || !tooShortBend(ex, ey, nd, arrival))

        // With turnAtEnd: reaching the end point across arrivalDir, then turning into the target there.
        fun arriveByTurning(from: Int, nd: Int, cost: Double) {
            val arrival = arrivalDir ?: return
            if (!turnsInto(nd, arrival)) return
            val fin = (tx * ny + ty) * 4 + arrival
            val fc = cost + bendCost
            if (fc + eps < dist(fin)) {
                set(fin, fc, from)
                queue.add(fc, fc, fin)
            }
        }
        var end = -1
        var gaveUp = false
        scratch.polls = 0
        // An end point inside an obstacle cannot be reached: no need to search everywhere else first.
        val unreachable = blockedGridPoint(tx, ty)
        while (!unreachable && queue.isNotEmpty()) {
            if (++scratch.polls > scratch.pollLimit) {
                gaveUp = true; break
            }
            val key = queue.peekCost()
            val state = queue.poll()
            val dir = state % 4
            val xi = state / 4 / ny
            val yi = state / 4 % ny
            val cost = dist(state)
            if (key > cost + h(xi, yi) + hBends(xi, yi, dir) + eps) continue
            if (xi == tx && yi == ty && (arrivalDir == null || dir == arrivalDir)) {
                end = state; break
            }
            for (nd in 0..3) {
                if (nd == (dir + 2) % 4) continue
                val nxi = xi + if (nd == 0) 1 else if (nd == 2) -1 else 0
                val nyi = yi + if (nd == 1) 1 else if (nd == 3) -1 else 0
                if (nxi !in xList.indices || nyi !in yList.indices) continue
                val x1 = xArr[xi]; val y1 = yArr[yi]
                val x2 = xArr[nxi]; val y2 = yArr[nyi]
                if (blockedSegment(xi, yi, nxi, nyi)) continue
                // Only cross the source on the way out, and the target on the way in.
                if (!nested) {
                    val reentersSource = source.containsStrict(x2, y2, eps) && !source.containsStrict(x1, y1, eps)
                    val leavesTarget = target.containsStrict(x1, y1, eps) && !target.containsStrict(x2, y2, eps)
                    if (reentersSource || leavesTarget) continue
                    // Inside the source or target, stay on its centre lines so the edge meets the border at a side centre.
                    if (offCentreInside(source, x1, y1, x2, y2) || offCentreInside(target, x1, y1, x2, y2)) continue
                }
                if (nd != dir && !nested && tooShortBend(x1, y1, dir, nd)) continue
                val length = abs(x2 - x1) + abs(y2 - y1)
                val crossCount = when {
                    crossed.isEmpty() -> 0
                    yi == nyi -> crossed[min(xi, nxi) * ny + yi] ?: 0
                    else -> crossed[-1 - (xi * (ny - 1) + min(yi, nyi))] ?: 0
                }
                // Crossing a band or a fixed line is fine; running along it is expensive.
                val alongLength = lengthAlongBands(x1, y1, x2, y2) + along.lengthAlong(x1, y1, x2, y2)
                val step = length + alongLength * (bandCostFactor - 1.0) + crossCount * crossingCost
                val turn = if (nd != dir) bendCost else 0.0
                val next = (nxi * ny + nyi) * 4 + nd
                val nc = cost + step + turn
                if (nc + eps < dist(next)) {
                    set(next, nc, state)
                    queue.add(nc + h(nxi, nyi) + hBends(nxi, nyi, nd), nc, next)
                }
                if (turnAtEnd && nxi == tx && nyi == ty) arriveByTurning(state, nd, nc)
            }
        }
        if (end < 0) {
            // Over the search limit: no route. No path coming straight into the target: search again letting it turn
            // at the end point. No free path keeping the margin: search again only keeping out of the nodes (I4);
            // with no path even then, fall back to a single bend.
            val fallback = listOf(startPoint, GraphPoint(endPoint.x, startPoint.y), endPoint)
            return when {
                gaveUp -> emptyList()
                !turnAtEnd && null != targetDir && !unreachable -> findPath(
                    source, target, obstacles, bands, nested, sourceDir, targetDir, confine, scratch, sourceAt, targetAt,
                    sourceLength, targetLength, crossings, along, clearance, turnAtEnd = true, ownPorts = ownPorts
                )
                // Keeps turnAtEnd: when the first retry let the route turn at the end point, this one does too.
                eps < clearance -> findPath(
                    source, target, obstacles, bands, nested, sourceDir, targetDir, confine, scratch, sourceAt, targetAt,
                    sourceLength, targetLength, crossings, along, clearance = 0.0, turnAtEnd = turnAtEnd, ownPorts = ownPorts
                )
                else -> clipEnds(fallback, source, target, sourceDir, targetDir, sourceAt, targetAt, nested)
            }
        }
        val points = mutableListOf<GraphPoint>()
        var cur = end
        while (cur >= 0) {
            points.add(GraphPoint(xArr[cur / 4 / ny], yArr[cur / 4 % ny]))
            cur = prev(cur)
        }
        points.reverse()
        return clipEnds(simplify(points), source, target, sourceDir, targetDir, sourceAt, targetAt, nested)
    }

    private fun offCentreInside(r: Rect, x1: Double, y1: Double, x2: Double, y2: Double): Boolean {
        val touchesInside = r.containsStrict(x1, y1, eps) || r.containsStrict(x2, y2, eps) ||
            r.containsStrict((x1 + x2) / 2.0, (y1 + y2) / 2.0, eps)
        if (!touchesInside) return false
        val onCentreColumn = abs(x1 - r.cx) < eps && abs(x2 - r.cx) < eps
        val onCentreRow = abs(y1 - r.cy) < eps && abs(y2 - r.cy) < eps
        return !(onCentreColumn || onCentreRow)
    }

    private fun withMidpoints(values: List<Double>): List<Double> {
        val result = mutableListOf<Double>()
        values.forEachIndexed { i, v ->
            if (i > 0) {
                val p = values[i - 1]
                if (v - p > 2 * margin) result.add((p + v) / 2.0)
            }
            result.add(v)
        }
        return result
    }

    /** Removes repeated and collinear points. */
    private fun simplify(points: List<GraphPoint>): List<GraphPoint> {
        val dedup = mutableListOf<GraphPoint>()
        points.forEach { p -> if (dedup.isEmpty() || !same(dedup.last(), p)) dedup.add(p) }
        if (dedup.size <= 2) return dedup
        val result = mutableListOf(dedup.first())
        for (i in 1 until dedup.size - 1) {
            val a = result.last(); val b = dedup[i]; val c = dedup[i + 1]
            val collinear = (abs(a.x - b.x) < eps && abs(b.x - c.x) < eps) ||
                (abs(a.y - b.y) < eps && abs(b.y - c.y) < eps)
            if (!collinear) result.add(b)
        }
        result.add(dedup.last())
        return result
    }

    internal fun same(a: GraphPoint, b: GraphPoint) = abs(a.x - b.x) < eps && abs(a.y - b.y) < eps

    /**
     * Where an end at [end], whose route goes on to [next], is clipped to [container]'s border: ahead of the route.
     * When the end is at a container holding the [other] end ([nested]: an edge into the container) and going ahead would
     * run the route on through the other end, it goes to the border behind the route instead, if the route does not
     * run through the other end from there too.
     */
    private fun clippedEnd(end: GraphPoint, next: GraphPoint, container: Rect, other: Rect, nested: Boolean): GraphPoint {
        val ahead = exitPoint(end, next, container)
        val holds = nested && container.left <= other.left && container.top <= other.top && container.right >= other.right && container.bottom >= other.bottom
        val behind = if (holds && other.crossedBy(ahead, next, eps)) exitPoint(end, GraphPoint(2 * end.x - next.x, 2 * end.y - next.y), container) else null
        return if (null == behind || other.crossedBy(behind, next, eps)) ahead else behind
    }

    /**
     * Moves the first and last point from the node centres to the node borders. An end with a fixed
     * direction already starts outside the node, so the middle of that side (or the given end point) is added
     * in front of it.
     */
    private fun clipEnds(
        points: List<GraphPoint>,
        source: Rect,
        target: Rect,
        sourceDir: Int? = null,
        targetDir: Int? = null,
        sourceAt: GraphPoint? = null,
        targetAt: GraphPoint? = null,
        /** Whether one end is inside the other (an edge between a container and something in it). */
        nested: Boolean = false
    ): List<GraphPoint> {
        if (points.size < 2) return points
        val result = points.toMutableList()

        fun clipped(end: GraphPoint, next: GraphPoint, container: Rect, other: Rect) = clippedEnd(end, next, container, other, nested)
        if (sourceDir == null) {
            result[0] = clipped(points[0], points[1], source, target)
        } else {
            result.add(0, sourceAt ?: sideMiddle(source, sourceDir))
        }
        if (targetDir == null) {
            val last = points.lastIndex
            result[result.lastIndex] = clipped(points[last], points[last - 1], target, source)
        } else {
            result.add(targetAt ?: sideMiddle(target, targetDir))
        }
        return simplify(result)
    }

    private fun exitPoint(inside: GraphPoint, toward: GraphPoint, r: Rect): GraphPoint {
        val dx = toward.x - inside.x
        val dy = toward.y - inside.y
        return when {
            abs(dx) > abs(dy) -> GraphPoint(if (dx > 0) r.right else r.left, inside.y)
            else -> GraphPoint(inside.x, if (dy > 0) r.bottom else r.top)
        }
    }
}

/**
 * For each (x, y) with x from [xs] and y from [ys] (both ascending), whether it is strictly inside
 * (by more than [eps]) any of [rects]; indexed x * ys.size + y. Uses a 2D difference array, so each
 * rectangle costs two binary searches per axis.
 */
private fun insideAnyObstacle(rects: List<OrthogonalEdgeRouter.Rect>, xs: DoubleArray, ys: DoubleArray, eps: Double): BooleanArray {
    val nx = xs.size
    val ny = ys.size
    if (0 == nx || 0 == ny) return BooleanArray(0)
    val diff = IntArray((nx + 1) * (ny + 1))
    val w = ny + 1
    rects.forEach { r ->
        val x0 = firstIndex(xs) { it > r.left + eps }
        val x1 = firstIndex(xs) { it >= r.right - eps } // exclusive
        val y0 = firstIndex(ys) { it > r.top + eps }
        val y1 = firstIndex(ys) { it >= r.bottom - eps }
        if (x0 < x1 && y0 < y1) {
            diff[x0 * w + y0]++
            diff[x0 * w + y1]--
            diff[x1 * w + y0]--
            diff[x1 * w + y1]++
        }
    }
    val result = BooleanArray(nx * ny)
    val acc = IntArray((nx + 1) * (ny + 1))
    for (i in 0 until nx) {
        for (j in 0 until ny) {
            val v = diff[i * w + j] +
                (if (0 < i) acc[(i - 1) * w + j] else 0) +
                (if (0 < j) acc[i * w + j - 1] else 0) -
                (if (0 < i && 0 < j) acc[(i - 1) * w + j - 1] else 0)
            acc[i * w + j] = v
            result[i * ny + j] = 0 < v
        }
    }
    return result
}

/** The first index in ascending [values] where [predicate] holds (it must stay true after), or values.size. */
private inline fun firstIndex(values: DoubleArray, predicate: (Double) -> Boolean): Int {
    var lo = 0
    var hi = values.size
    while (lo < hi) {
        val mid = (lo + hi) ushr 1
        if (predicate(values[mid])) hi = mid else lo = mid + 1
    }
    return lo
}

/**
 * Small deterministic priority queue of ints: lowest cost first; among equal costs the one with the smaller
 * [tie] (the cost so far, so that among equally cheap routes the search mostly picks the one a plain
 * Dijkstra search picked before A* was used), then insertion order.
 */
private class IntMinQueue {
    private var costs = DoubleArray(64)
    private var ties = DoubleArray(64)
    private var seqs = LongArray(64)
    private var items = IntArray(64)
    private var size = 0
    private var seq = 0L

    fun isNotEmpty() = size > 0

    fun peekCost(): Double = costs[0]

    fun add(cost: Double, tie: Double, item: Int) {
        if (size == items.size) {
            costs = costs.copyOf(size * 2); ties = ties.copyOf(size * 2); seqs = seqs.copyOf(size * 2); items = items.copyOf(size * 2)
        }
        var i = size++
        costs[i] = cost; ties[i] = tie; seqs[i] = seq++; items[i] = item
        while (i > 0) {
            val p = (i - 1) / 2
            if (less(i, p)) { swap(i, p); i = p } else break
        }
    }

    fun poll(): Int {
        val top = items[0]
        size--
        if (size > 0) {
            costs[0] = costs[size]; ties[0] = ties[size]; seqs[0] = seqs[size]; items[0] = items[size]
            var i = 0
            while (true) {
                val l = 2 * i + 1; val r = l + 1
                var m = i
                if (l < size && less(l, m)) m = l
                if (r < size && less(r, m)) m = r
                if (m == i) break
                swap(i, m); i = m
            }
        }
        return top
    }

    private fun less(a: Int, b: Int) = costs[a] < costs[b] ||
        (costs[a] == costs[b] && (ties[a] < ties[b] || (ties[a] == ties[b] && seqs[a] < seqs[b])))

    private fun swap(a: Int, b: Int) {
        val c = costs[a]; costs[a] = costs[b]; costs[b] = c
        val t2 = ties[a]; ties[a] = ties[b]; ties[b] = t2
        val s = seqs[a]; seqs[a] = seqs[b]; seqs[b] = s
        val t = items[a]; items[a] = items[b]; items[b] = t
    }
}
