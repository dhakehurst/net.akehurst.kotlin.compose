package net.akehurst.kotlin.compose.layout.graph

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * How the bus of a node's edges is drawn, given by a [ChildLayoutAlgorithm] that knows its node placement
 * (see [ChildLayoutResult.busHintsByNodeId]). Used only with [EdgeRouting.BUS].
 */
data class BusHint(
    /** The side of the node the trunk leaves from. */
    val side: BorderSide,
    /**
     * False: the bus runs across the trunk (a T shape), midway between the node and its nearest branch node.
     * True: the bus continues straight on from the trunk and the branches leave it sideways, as in an indented tree.
     */
    val busAlongTrunk: Boolean = false,
    /**
     * Where the trunk leaves the side, in dp from the side's start (its left end for TOP and BOTTOM, its top end
     * for LEFT and RIGHT). Null uses the middle of the side.
     */
    val trunkOffset: Double? = null,
    /** True lets a single edge use the bus shape too, so a tree looks the same whatever the number of children. */
    val allowSingleEdge: Boolean = false
)

/**
 * A set of edges drawn with one shared trunk and bus at [nodeId], and a branch to each of their other ends.
 * [edgeIds] are sorted; the view draws the symbol at the shared end only for the first one.
 */
data class EdgeBus(
    /** The node where the edges share their trunk. */
    val nodeId: String,
    /** The side of that node the trunk leaves from. */
    val side: BorderSide,
    /** The edges on the bus, sorted. */
    val edgeIds: List<String>
)

/**
 * An edge as seen by [BusEdgeRouter]. Edges only share a bus at a node when their keys at that end are equal
 * (for example the same bus group and the same end symbol).
 */
data class BusRouterEdge(
    /** The edge's id. */
    val id: String,
    /** The id of the node the edge starts at. */
    val sourceId: String,
    /** The id of the node the edge ends at. */
    val targetId: String,
    /** Edges share a bus at their source only when these keys are equal. */
    val sourceKey: Any? = null,
    /** Edges share a bus at their target only when these keys are equal. */
    val targetKey: Any? = null,
    /** The sides of the source the edge may leave through (on a bus or not); null: any. */
    val sourceSides: Set<BorderSide>? = null,
    /** The sides of the target the edge may arrive at (on a bus or not); null: any. */
    val targetSides: Set<BorderSide>? = null
)

/** The result of [BusEdgeRouter.route]. */
data class BusRoutingResult(
    /** Routes of the edges put on a bus, from source to target, in global coordinates. */
    val routesByEdgeId: Map<String, List<GraphPoint>>,
    /** The buses drawn, each with the edges on it. */
    val buses: List<EdgeBus>,
    /** Edges not put on a bus; route them some other way. */
    val unroutedEdgeIds: List<String>
)

/**
 * Merges edges that meet a node on the same side into one trunk, a bus and a branch per edge,
 * like the generalisation trees of UML class diagrams.
 *
 * An edge joins at most one bus: at the end with the bigger group, preferring the target end on a tie.
 * The direction of an edge does not matter. Edges whose bus would run through another node are left out
 * (see [BusRoutingResult.unroutedEdgeIds]). The result is deterministic for identical input.
 */
class BusEdgeRouter(
    /** Smallest gap kept between a bus and the nodes it connects. */
    val margin: Double = 12.0,
    /** Distance between buses that would otherwise lie on the same line. */
    val busSpacing: Double = 8.0
) {
    private val eps = 1e-6

    private data class Rect(val left: Double, val top: Double, val right: Double, val bottom: Double) {
        val cx get() = (left + right) / 2.0
        val cy get() = (top + bottom) / 2.0
    }

    /**
     * Coordinates turned so that [side] faces down: u grows away from the node through the side, v runs along it.
     */
    private class Frame(val side: BorderSide) {
        fun u(x: Double, y: Double) = when (side) {
            BorderSide.BOTTOM -> y
            BorderSide.TOP -> -y
            BorderSide.RIGHT -> x
            BorderSide.LEFT -> -x
        }

        fun v(x: Double, y: Double) = when (side) {
            BorderSide.BOTTOM, BorderSide.TOP -> x
            BorderSide.RIGHT, BorderSide.LEFT -> y
        }

        fun xy(u: Double, v: Double): GraphPoint = when (side) {
            BorderSide.BOTTOM -> GraphPoint(v, u)
            BorderSide.TOP -> GraphPoint(v, -u)
            BorderSide.RIGHT -> GraphPoint(u, v)
            BorderSide.LEFT -> GraphPoint(-u, v)
        }

        /** (uMin, uMax, vMin, vMax) of a rectangle. */
        fun box(r: Rect): List<Double> {
            val us = listOf(u(r.left, r.top), u(r.right, r.bottom))
            val vs = listOf(v(r.left, r.top), v(r.right, r.bottom))
            return listOf(us.min(), us.max(), vs.min(), vs.max())
        }
    }

    private data class Candidate(
        val nodeId: String,
        val side: BorderSide,
        val key: Any?,
        /** Edge id to the id of its other end. */
        val others: Map<String, String>,
        /** Edge ids whose target is the shared node. */
        val targetEnded: Set<String>
    )

    private data class Group(val nodeId: String, val side: BorderSide, val hint: BusHint?, val members: Map<String, String>)

    /** Where a line meets a node side: the bus or edge it belongs to and its position along the side. */
    private data class Attachment(val nodeId: String, val side: BorderSide, val owner: String, val order: Double)

    /**
     * Puts edges that meet a node on the same side, with equal keys there, on a shared bus and routes them; [nodes]
     * are the obstacles, in global coordinates. Edges it cannot put on a bus are returned in
     * [BusRoutingResult.unroutedEdgeIds]. [hintsByNodeId] asks for a particular bus shape at a node (see
     * [ChildLayoutResult.busHintsByNodeId]).
     */
    fun route(
        nodes: List<RouterNode>,
        edges: List<BusRouterEdge>,
        hintsByNodeId: Map<String, BusHint> = emptyMap()
    ): BusRoutingResult {
        val nodesById = nodes.associateBy { it.id }
        val rectById = nodes.associate { it.id to Rect(it.x, it.y, it.x + it.width, it.y + it.height) }

        fun ancestors(id: String): Set<String> {
            val result = mutableSetOf<String>()
            var current = nodesById[id]?.containerId
            while (current != null && result.add(current)) {
                current = nodesById[current]?.containerId
            }
            return result
        }

        val sortedEdges = edges.sortedBy { it.id }
        // Self loops, ports, and edges between a container and something inside it keep their usual routes.
        val eligible = sortedEdges.filter { e ->
            e.sourceId != e.targetId &&
                e.sourceId in rectById && e.targetId in rectById &&
                nodesById.getValue(e.sourceId).borderHostId == null && nodesById.getValue(e.targetId).borderHostId == null &&
                e.sourceId !in ancestors(e.targetId) && e.targetId !in ancestors(e.sourceId)
        }

        // Can the edge from [nodeId] to [otherId] leave [nodeId] through [side] and use a bus there?
        fun admissible(nodeId: String, otherId: String, side: BorderSide, hint: BusHint?): Boolean {
            val f = Frame(side)
            val n = f.box(rectById.getValue(nodeId))
            val o = f.box(rectById.getValue(otherId))
            return if (hint?.busAlongTrunk == true) {
                val trunkV = trunkV(n, hint)
                val oCentreU = (o[0] + o[1]) / 2.0
                oCentreU > n[1] + 2 * margin && (o[2] > trunkV + margin || o[3] < trunkV - margin)
            } else {
                o[0] - n[1] >= 2 * margin
            }
        }

        // Candidate buses: a node, a side, and the key of the edges' ends at that node.
        val candidates = mutableListOf<Candidate>()
        val candidateMembers = mutableMapOf<Triple<String, BorderSide, Any?>, Pair<MutableMap<String, String>, MutableSet<String>>>()

        // The side of [otherId] a branch from a bus on [side] of [nodeId] arrives at.
        fun arrivalSide(nodeId: String, otherId: String, side: BorderSide, hint: BusHint?): BorderSide = if (hint?.busAlongTrunk == true) {
            val f = Frame(side)
            val o = f.box(rectById.getValue(otherId))
            sideOf(side, toLarger = o[2] > trunkV(f.box(rectById.getValue(nodeId)), hint), across = true)
        } else {
            opposite(side)
        }
        eligible.forEach { e ->
            listOf(
                Triple(e.sourceId, e.targetId, e.sourceKey) to (e.sourceSides to e.targetSides),
                Triple(e.targetId, e.sourceId, e.targetKey) to (e.targetSides to e.sourceSides)
            ).forEach { (end, allowed) ->
                val (nodeId, otherId, key) = end
                val (ownSides, otherSides) = allowed
                val hint = hintsByNodeId[nodeId]
                val sides = (hint?.let { listOf(it.side) } ?: BorderSide.entries).filter { null == ownSides || it in ownSides }
                sides.filter {
                    admissible(nodeId, otherId, it, hint) && (null == otherSides || arrivalSide(nodeId, otherId, it, hint) in otherSides)
                }.forEach { side ->
                    val entry = candidateMembers.getOrPut(Triple(nodeId, side, key)) { mutableMapOf<String, String>() to mutableSetOf() }
                    // Parallel edges to the same other node would draw on top of each other: keep the first.
                    if (otherId !in entry.first.values) {
                        entry.first[e.id] = otherId
                        if (nodeId == e.targetId) entry.second.add(e.id)
                    }
                }
            }
        }
        candidateMembers.forEach { (k, v) -> candidates.add(Candidate(k.first, k.second, k.third, v.first, v.second)) }

        // Greedy: the biggest group first; an edge joins at most one group.
        val assigned = mutableSetOf<String>()
        val groups = mutableListOf<Group>()
        val remaining = candidates.toMutableList()
        while (true) {
            val scored = remaining.mapNotNull { c ->
                val members = c.others.filterKeys { it !in assigned }
                val minSize = if (hintsByNodeId[c.nodeId]?.allowSingleEdge == true) 1 else 2
                if (members.size < minSize) null else Triple(c, members, members.keys.count { it in c.targetEnded })
            }
            // Width of the gap between the node and its nearest member on that side: a wider gap leaves more room.
            fun gap(c: Candidate, members: Map<String, String>): Double {
                val f = Frame(c.side)
                val nFace = f.box(rectById.getValue(c.nodeId))[1]
                return members.values.minOf { f.box(rectById.getValue(it))[0] } - nFace
            }
            val best = scored.maxWithOrNull(
                compareBy<Triple<Candidate, Map<String, String>, Int>>({ it.second.size }, { it.third }, { gap(it.first, it.second) })
                    .thenByDescending { it.first.nodeId }
                    .thenByDescending { it.first.side.ordinal }
            ) ?: break
            remaining.remove(best.first)
            groups.add(Group(best.first.nodeId, best.first.side, hintsByNodeId[best.first.nodeId], best.second))
            assigned.addAll(best.second.keys)
        }

        // Spread the lines that meet the same side of a node, so they do not overlap.
        val attachments = mutableListOf<Attachment>()
        groups.forEach { g ->
            val f = Frame(g.side)
            val othersV = g.members.values.map { val b = f.box(rectById.getValue(it)); (b[2] + b[3]) / 2.0 }
            if (g.hint?.trunkOffset == null) {
                attachments.add(Attachment(g.nodeId, g.side, "bus:${g.nodeId}:${g.side}:${groups.indexOf(g)}", othersV.average()))
            }
            val n = f.box(rectById.getValue(g.nodeId))
            g.members.forEach { (edgeId, otherId) ->
                val o = f.box(rectById.getValue(otherId))
                val arrivalSide = if (g.hint?.busAlongTrunk == true) {
                    // Branches leave the trunk sideways.
                    val trunkV = trunkV(n, g.hint)
                    sideOf(g.side, toLarger = o[2] > trunkV, across = true)
                } else {
                    opposite(g.side)
                }
                val sharedCentre = Frame(arrivalSide).let { af -> val b = af.box(rectById.getValue(g.nodeId)); (b[2] + b[3]) / 2.0 }
                attachments.add(Attachment(otherId, arrivalSide, "edge:$edgeId", sharedCentre))
            }
        }
        val slotByOwnerAndNode = mutableMapOf<Pair<String, String>, Double>()
        attachments.groupBy { it.nodeId to it.side }.forEach { (key, list) ->
            val (nodeId, side) = key
            val f = Frame(side)
            val b = f.box(rectById.getValue(nodeId))
            val sorted = list.sortedWith(compareBy({ it.order }, { it.owner }))
            sorted.forEachIndexed { i, a ->
                val v = if (sorted.size == 1) (b[2] + b[3]) / 2.0 else b[2] + (b[3] - b[2]) * (i + 1) / (sorted.size + 1)
                slotByOwnerAndNode[a.owner to nodeId] = v
            }
        }

        // Obstacles for a line: every node that is not one of [endIds], or a container of / inside one of them.
        fun obstaclesFor(endIds: Set<String>): List<Rect> {
            val related = endIds.flatMap { ancestors(it) }.toSet() + endIds
            return nodes.filter { n -> n.id !in related && ancestors(n.id).none { it in endIds } }
                .sortedBy { it.id }
                .map { rectById.getValue(it.id) }
        }

        fun hits(a: GraphPoint, b: GraphPoint, obstacles: List<Rect>): Boolean {
            val l = min(a.x, b.x); val r = max(a.x, b.x)
            val t = min(a.y, b.y); val btm = max(a.y, b.y)
            return obstacles.any { o -> l < o.right - eps && r > o.left + eps && t < o.bottom - eps && btm > o.top + eps }
        }

        /**
         * [busCoord] is the bus line's u; the bus runs along v from [busLo] to [busHi]. A bus across its trunk may move
         * between [channelLo] and [channelHi] (u), the gap between the shared node and its nearest branch node.
         */
        data class Built(
            val busCoord: Double, val busLo: Double, val busHi: Double, val routes: Map<String, List<GraphPoint>>,
            val channelLo: Double = busCoord, val channelHi: Double = busCoord
        )

        val routes = mutableMapOf<String, List<GraphPoint>>()
        val buses = mutableListOf<EdgeBus>()
        // Per group, after filtering: (group, frame, bus line in u/v) for spacing buses apart.
        val builtGroups = mutableListOf<Triple<Group, Built, MutableMap<String, String>>>()
        val obstaclesByGroup = mutableMapOf<Group, Pair<List<Rect>, Map<String, List<Rect>>>>()

        // Segments of a route from the shared node: across the trunk, (trunk, bus, branch); along it, (trunk, branch).
        fun trunkOrBusHits(g: Group, pts: List<GraphPoint>, obstacles: List<Rect>) =
            if (g.hint?.busAlongTrunk == true) hits(pts[0], pts[1], obstacles) else hits(pts[0], pts[1], obstacles) || hits(pts[1], pts[2], obstacles)
        fun branchHits(g: Group, pts: List<GraphPoint>, obstacles: List<Rect>) =
            if (g.hint?.busAlongTrunk == true) hits(pts[1], pts[2], obstacles) else hits(pts[2], pts[3], obstacles)

        groups.forEachIndexed { gi, g ->
            val f = Frame(g.side)
            val n = f.box(rectById.getValue(g.nodeId))
            val busOwner = "bus:${g.nodeId}:${g.side}:$gi"
            val trunkV = if (g.hint?.trunkOffset != null) trunkV(n, g.hint) else slotByOwnerAndNode[busOwner to g.nodeId] ?: ((n[2] + n[3]) / 2.0)
            val members = g.members.toMutableMap()
            val minSize = if (g.hint?.allowSingleEdge == true) 1 else 2
            // The trunk and bus may touch only the shared node; a branch only the shared node and its own end.
            // (Other members' nodes are obstacles too: a branch must not run through another branch's node.)
            val trunkObstacles = obstaclesFor(setOf(g.nodeId))
            val branchObstacles = members.values.toSet().associateWith { obstaclesFor(setOf(g.nodeId, it)) }

            fun build(): Built {
                val list = members.entries.sortedBy { it.key }
                val built = mutableMapOf<String, List<GraphPoint>>()
                if (g.hint?.busAlongTrunk == true) {
                    var far = n[1]
                    list.forEach { (edgeId, otherId) ->
                        val o = f.box(rectById.getValue(otherId))
                        val toLarger = o[2] > trunkV
                        val arrival = sideOf(g.side, toLarger, across = true)
                        val uSlot = slotByOwnerAndNode["edge:$edgeId" to otherId]?.let { uOfSlot(arrival, g.side, it) } ?: ((o[0] + o[1]) / 2.0)
                        far = max(far, uSlot)
                        val oFace = if (toLarger) o[2] else o[3]
                        built[edgeId] = listOf(f.xy(n[1], trunkV), f.xy(uSlot, trunkV), f.xy(uSlot, oFace))
                    }
                    return Built(trunkV, n[1], far, built)
                }
                val nearest = list.minOf { f.box(rectById.getValue(it.value))[0] }
                val c = (n[1] + nearest) / 2.0
                var lo = trunkV; var hi = trunkV
                list.forEach { (edgeId, otherId) ->
                    val o = f.box(rectById.getValue(otherId))
                    val v = slotByOwnerAndNode["edge:$edgeId" to otherId] ?: ((o[2] + o[3]) / 2.0)
                    lo = min(lo, v); hi = max(hi, v)
                    built[edgeId] = listOf(f.xy(n[1], trunkV), f.xy(c, trunkV), f.xy(c, v), f.xy(o[0], v))
                }
                return Built(c, lo, hi, built, channelLo = n[1], channelHi = nearest)
            }

            // Leave out members whose branch hits a node, then members that make the trunk or bus hit one,
            // until nothing hits (the bus moves when members leave, so check again each time).
            var built = build()
            while (members.size >= minSize) {
                built = build()
                val branchHitters = built.routes.filter { (edgeId, pts) -> branchHits(g, pts, branchObstacles.getValue(members.getValue(edgeId))) }.keys
                if (branchHitters.isNotEmpty()) {
                    members.keys.removeAll(branchHitters)
                    continue
                }
                if (built.routes.values.none { pts -> trunkOrBusHits(g, pts, trunkObstacles) }) break
                // Drop the member furthest along the bus from the trunk.
                val furthest = built.routes.entries.maxWithOrNull(compareBy<Map.Entry<String, List<GraphPoint>>> { (_, pts) ->
                    abs(f.v(pts.last().x, pts.last().y) - trunkV) + abs(f.u(pts.last().x, pts.last().y) - n[1])
                }.thenBy { it.key }) ?: break
                members.remove(furthest.key)
            }
            if (members.size < minSize) return@forEachIndexed
            builtGroups.add(Triple(g, build(), members))
            obstaclesByGroup[g] = trunkObstacles to branchObstacles
        }

        // Buses across their trunk that share a channel (the gap between rows or columns of nodes) and overlap
        // along it are spread evenly across the part of the channel they share, so they are easy to tell apart.
        // Absolute coordinates: y for a horizontal bus, x for a vertical one.
        fun absU(side: BorderSide, u: Double) = if (side == BorderSide.BOTTOM || side == BorderSide.RIGHT) u else -u
        data class Placed(val group: Group, val coord: Double, val chLo: Double, val chHi: Double, val lo: Double, val hi: Double)
        val spacedCoordByGroup = mutableMapOf<Group, Double>()
        builtGroups.filter { it.first.hint?.busAlongTrunk != true }
            .groupBy { it.first.side == BorderSide.TOP || it.first.side == BorderSide.BOTTOM }
            .values.forEach { sameOrientation ->
                val placed = sameOrientation.map { (g, b, _) ->
                    val a = absU(g.side, b.channelLo); val z = absU(g.side, b.channelHi)
                    Placed(g, absU(g.side, b.busCoord), min(a, z), max(a, z), b.busLo, b.busHi)
                }.sortedWith(compareBy({ it.lo }, { it.group.nodeId }, { it.group.side.ordinal }))
                fun related(p: Placed, q: Placed) =
                    min(p.chHi, q.chHi) > max(p.chLo, q.chLo) + eps &&
                        p.lo <= q.hi + busSpacing && q.lo <= p.hi + busSpacing
                // Connected sets of related buses.
                val seen = mutableSetOf<Int>()
                placed.indices.forEach { start ->
                    if (!seen.add(start)) return@forEach
                    val cluster = mutableListOf(start)
                    var k = 0
                    while (k < cluster.size) {
                        val i = cluster[k++]
                        placed.indices.filter { it !in seen && related(placed[i], placed[it]) }.forEach { seen.add(it); cluster.add(it) }
                    }
                    if (cluster.size < 2) return@forEach
                    val members = cluster.sorted().map { placed[it] }
                    // Buses that overlap along their length need different lines.
                    val levels = mutableListOf<MutableList<Placed>>()
                    val levelOf = mutableMapOf<Group, Int>()
                    members.forEach { p ->
                        val level = levels.indexOfFirst { list -> list.none { it.lo <= p.hi + busSpacing && p.lo <= it.hi + busSpacing } }
                            .let { if (it < 0) { levels.add(mutableListOf()); levels.lastIndex } else it }
                        levels[level].add(p)
                        levelOf[p.group] = level
                    }
                    if (levels.size < 2) return@forEach
                    val shareLo = members.maxOf { it.chLo }
                    val shareHi = members.minOf { it.chHi }
                    val n = levels.size
                    val step = (shareHi - shareLo) / (n + 1)
                    members.forEach { p ->
                        val level = levelOf.getValue(p.group)
                        val coord = if (step >= busSpacing) {
                            shareLo + step * (level + 1)
                        } else {
                            // Too narrow to spread: keep them [busSpacing] apart around the middle.
                            (shareLo + shareHi) / 2.0 + (level - (n - 1) / 2.0) * busSpacing
                        }
                        // A cluster is connected through overlapping channels, but its members' channels need not
                        // all overlap: a bus moves only to a line inside its own channel, half the bus spacing clear
                        // of its sides.
                        if (coord > p.chLo + busSpacing / 2.0 && coord < p.chHi - busSpacing / 2.0) spacedCoordByGroup[p.group] = absU(p.group.side, coord)
                    }
                }
            }

        builtGroups.forEach { (g, b, members) ->
            val f = Frame(g.side)
            val newCoord = spacedCoordByGroup[g]
            val movedRoutes = b.routes.mapValues { (_, pts) ->
                if (newCoord == null) pts else pts.mapIndexed { i, p -> if (i == 1 || i == 2) f.xy(newCoord, f.v(p.x, p.y)) else p }
            }
            // Moving the bus apart from another must not take it into a node; then it stays where it was.
            val (trunkObstacles, branchObstacles) = obstaclesByGroup.getValue(g)
            val movedHits = newCoord != null && movedRoutes.any { (edgeId, pts) ->
                trunkOrBusHits(g, pts, trunkObstacles) || branchHits(g, pts, branchObstacles.getValue(members.getValue(edgeId)))
            }
            (if (movedHits) b.routes else movedRoutes).forEach { (edgeId, moved) ->
                val edge = sortedEdges.first { it.id == edgeId }
                val fromShared = simplify(moved)
                routes[edgeId] = if (edge.sourceId == g.nodeId) fromShared else fromShared.reversed()
            }
            buses.add(EdgeBus(g.nodeId, g.side, members.keys.sorted()))
        }

        return BusRoutingResult(
            routesByEdgeId = routes,
            buses = buses.sortedWith(compareBy({ it.nodeId }, { it.side.ordinal })),
            unroutedEdgeIds = sortedEdges.map { it.id }.filter { it !in routes }
        )
    }

    private fun trunkV(n: List<Double>, hint: BusHint?): Double {
        val offset = hint?.trunkOffset ?: return (n[2] + n[3]) / 2.0
        return (n[2] + offset).coerceIn(n[2], n[3])
    }

    /** The side a branch arrives at when it leaves an along-trunk bus sideways. */
    private fun sideOf(trunkSide: BorderSide, toLarger: Boolean, across: Boolean): BorderSide {
        check(across)
        return when (trunkSide) {
            // v is x: a node at larger x is entered on its left.
            BorderSide.BOTTOM, BorderSide.TOP -> if (toLarger) BorderSide.LEFT else BorderSide.RIGHT
            // v is y: a node at larger y is entered on its top.
            BorderSide.RIGHT, BorderSide.LEFT -> if (toLarger) BorderSide.TOP else BorderSide.BOTTOM
        }
    }

    /** A slot position along [arrivalSide] (its v) as a u coordinate of the trunk's frame. */
    private fun uOfSlot(arrivalSide: BorderSide, trunkSide: BorderSide, slotV: Double): Double {
        // The slot's v runs along the arrival side, which is the trunk frame's u axis (up to sign).
        val (x, y) = Frame(arrivalSide).xy(0.0, slotV)
        val along = when (arrivalSide) {
            BorderSide.LEFT, BorderSide.RIGHT -> y
            BorderSide.TOP, BorderSide.BOTTOM -> x
        }
        return when (trunkSide) {
            BorderSide.BOTTOM, BorderSide.RIGHT -> along
            BorderSide.TOP, BorderSide.LEFT -> -along
        }
    }

    private fun opposite(side: BorderSide) = when (side) {
        BorderSide.TOP -> BorderSide.BOTTOM
        BorderSide.BOTTOM -> BorderSide.TOP
        BorderSide.LEFT -> BorderSide.RIGHT
        BorderSide.RIGHT -> BorderSide.LEFT
    }

    /** Removes repeated and collinear points. */
    private fun simplify(points: List<GraphPoint>): List<GraphPoint> {
        val dedup = mutableListOf<GraphPoint>()
        points.forEach { p -> if (dedup.isEmpty() || abs(dedup.last().x - p.x) > eps || abs(dedup.last().y - p.y) > eps) dedup.add(p) }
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
}
