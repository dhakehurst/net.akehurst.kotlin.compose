/*
 * Copyright (C) 2026 Dr. David H. Akehurst (http://dr.david.h.akehurst.net)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *         http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package net.akehurst.kotlin.compose.layout.graph.demo.conformance

import net.akehurst.kotlin.compose.layout.graph.EdgeRouting
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutEdgeSymbol
import net.akehurst.kotlin.compose.layout.graph.GraphPoint
import net.akehurst.kotlin.compose.layout.graph.LayerDirection
import net.akehurst.kotlin.compose.layout.graph.SugiyamaChildLayout
import net.akehurst.kotlin.compose.layout.graph.TreeChildLayout
import net.akehurst.kotlin.compose.layout.graph.TreeParentEnd
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * The goal measures A1-A16 of the formal spec (part 1, section 5; exact definitions in part 3, section 4 and 4.1)
 * for one layout. Smaller is better for each. [a7LabelOverlaps] is measured by the view, not here, so it is null;
 * [a11Stability] needs the layout it replaces, so it is null unless measured with [stability].
 */
internal data class GoalMeasures(
    val a1Crossings: Int,
    val a2ReversedEdges: Int,
    val a3Bends: Int,
    val a4Length: Double,
    val a5LaneConflicts: Int,
    val a6ClearanceShortfalls: Int,
    val a7LabelOverlaps: Int?,
    val a8Jogs: Int,
    val a9Balance: Double,
    val a10Area: Double,
    val a11Stability: Stability?,
    val a12TreeShape: Int,
    val a13GridShape: Int,
    val a14SpacingShortfall: Double,
    val a15CrossContainerReversals: Int,
    val a16EdgesThroughNodes: Int
)

/** A11 against a previous layout: layer changes, reversed pairs, and how far nodes of unchanged containers moved. */
internal data class Stability(val layerChanges: Int, val reversedPairs: Int, val displacement: Double)

/** Computes the goal measures of one laid-out instance. */
internal object Measures {

    /** All measures of [a]; A11 only when [previous] is given (the instance and layout [a] replaces). */
    fun of(a: LayoutAnalysis, previous: LayoutAnalysis? = null): GoalMeasures = GoalMeasures(
        a1Crossings = crossings(a),
        a2ReversedEdges = reversedEdges(a),
        a3Bends = bends(a),
        a4Length = length(a),
        a5LaneConflicts = laneConflicts(a),
        a6ClearanceShortfalls = clearanceShortfalls(a),
        a7LabelOverlaps = null,
        a8Jogs = jogs(a),
        a9Balance = balance(a),
        a10Area = area(a),
        a11Stability = previous?.let { stability(it, a) },
        a12TreeShape = treeShape(a),
        a13GridShape = gridShape(a),
        a14SpacingShortfall = spacingShortfall(a),
        a15CrossContainerReversals = crossContainerReversals(a),
        a16EdgesThroughNodes = edgesThroughNodes(a)
    )

    private fun isOrthogonal(a: LayoutAnalysis) = EdgeRouting.DIRECT != a.state.routing

    /** A1: proper crossings between segments of different routes; edges sharing a bus do not cross each other. */
    fun crossings(a: LayoutAnalysis): Int {
        // Without collinear points, so a crossing where a straight run was split is not taken for one at an end.
        val segments = a.routedEdgeIds.associateWith { segmentsOf(withoutCollinearPoints(a.route(it))) }
        val boxes = a.routedEdgeIds.associateWith { Box.around(a.route(it)).grown(1.0) }
        return pairsOf(a.routedEdgeIds).sumOf { (e, f) ->
            if (!boxes.getValue(e).interiorsMeet(boxes.getValue(f)) || a.shareBus(e, f)) {
                0
            } else {
                segments.getValue(e).sumOf { s -> segments.getValue(f).count { t -> crossProperly(s, t) } }
            }
        }
    }

    /** Every unordered pair of different elements of [list], each once. */
    private fun <T> pairsOf(list: List<T>): Sequence<Pair<T, T>> =
        list.indices.asSequence().flatMap { i -> (i + 1 until list.size).asSequence().map { j -> list[i] to list[j] } }

    /** The centre of the node at a visible end, or null for an end on an edge. */
    private fun endCentre(a: LayoutAnalysis, endId: String): GraphPoint? = a.endNode(endId)?.let { a.box(it).centre }

    /** Whether [to] is strictly downstream of [from] in [direction]. */
    private fun downstream(direction: LayerDirection, from: GraphPoint, to: GraphPoint): Boolean = when (direction) {
        LayerDirection.TOP_DOWN -> EPS < to.y - from.y
        LayerDirection.LEFT_RIGHT -> EPS < to.x - from.x
    }

    /** The level of the node at each end of a drawn edge, when both ends are nodes or ports and they differ. */
    private fun endLevels(a: LayoutAnalysis, edgeId: String): Triple<String, String, Pair<String, String>>? {
        val nodes = a.ends(edgeId)?.let { (s, t) -> a.endNode(s) to a.endNode(t) }
        val sn = nodes?.first
        val tn = nodes?.second
        return if (null == sn || null == tn || sn == tn) null else Triple(a.levelOfNode.getValue(sn), a.levelOfNode.getValue(tn), sn to tn)
    }

    /**
     * A2: edges with both end nodes in one LAYERED level whose target centre is not strictly downstream of the source
     * centre. Edges whose two ends are on one node (self loops, a port and its owner) have no direction and are left
     * out, here and in A9 and A15.
     */
    fun reversedEdges(a: LayoutAnalysis): Int = a.routedEdgeIds.count { edgeId ->
        val (ls, lt, nodes) = endLevels(a, edgeId) ?: return@count false
        ls == lt && LevelStyle.LAYERED == a.styleOf(ls) &&
            !downstream(a.directionOf(ls), a.box(nodes.first).centre, a.box(nodes.second).centre)
    }

    /** A15: edges whose end nodes are in different levels pointing against the innermost LAYERED level holding both. */
    fun crossContainerReversals(a: LayoutAnalysis): Int = a.routedEdgeIds.count { edgeId ->
        val (ls, lt, nodes) = endLevels(a, edgeId) ?: return@count false
        if (ls == lt) return@count false
        val targetChain = a.levelChain(lt).toSet()
        val holding = a.levelChain(ls).filter { it in targetChain }.firstOrNull { LevelStyle.LAYERED == a.styleOf(it) }
            ?: return@count false
        !downstream(a.directionOf(holding), a.box(nodes.first).centre, a.box(nodes.second).centre)
    }

    /** A3: bends, after removing collinear points; not measured for DIRECT. */
    fun bends(a: LayoutAnalysis): Int = if (!isOrthogonal(a)) {
        0
    } else {
        a.routedEdgeIds.sumOf { max(0, withoutCollinearPoints(a.route(it)).size - 2) }
    }

    /** A4: the total length of the routes. */
    fun length(a: LayoutAnalysis): Double = a.routedEdgeIds.sumOf { lengthOf(a.route(it)) }

    /**
     * A5: parallel overlapping segments closer than the edge spacing, plus ends on one node side closer than their gap.
     * Edges on one bus share its lines, so their segments on one line (0 apart) and their ends are not counted; their
     * parallel segments closer than the spacing still are.
     */
    fun laneConflicts(a: LayoutAnalysis): Int {
        if (!isOrthogonal(a)) return 0
        val spacing = a.config.edgeRouter.edgeSpacing
        val segments = a.routedEdgeIds.associateWith { segmentsOf(withoutCollinearPoints(a.route(it))) }
        fun closeLanes(s: Segment, t: Segment, onOneBus: Boolean): Boolean {
            val parallel = (s.isHorizontal && t.isHorizontal) || (s.isVertical && t.isVertical)
            val sharedLine = onOneBus && EPS > distanceAcross(s, t)
            return parallel && !sharedLine && EPS < overlapAlong(s, t) && spacing - EPS > distanceAcross(s, t)
        }
        val lanes = pairsOf(a.routedEdgeIds).sumOf { (e, f) ->
            val onOneBus = a.shareBus(e, f)
            segments.getValue(e).sumOf { s -> segments.getValue(f).count { t -> closeLanes(s, t, onOneBus) } }
        }
        return lanes + endConflicts(a)
    }

    /** One end of a drawn edge at a node: where it is, which side, and the width of its symbol. */
    private data class EndAt(val edgeId: String, val nodeOrPortId: String, val side: Int, val point: GraphPoint, val symbolWidth: Double)

    private fun symbolWidth(symbol: GraphLayoutEdgeSymbol?): Double = symbol?.takeIf { it.pathPoints.isNotEmpty() }?.let { s ->
        (s.pathPoints.maxOf { it.y } - s.pathPoints.minOf { it.y } + s.strokeWidth).toDouble()
    } ?: 0.0

    /** The side of [box] (0 top, 1 right, 2 bottom, 3 left) that [p] is on, within 0.5 dp; null when on none. */
    private fun sideOf(box: Box, p: GraphPoint): Int? {
        val tolerance = 0.5
        val onX = box.left - tolerance <= p.x && p.x <= box.right + tolerance
        val onY = box.top - tolerance <= p.y && p.y <= box.bottom + tolerance
        return when {
            onX && tolerance >= abs(p.y - box.top) -> 0
            onY && tolerance >= abs(p.x - box.right) -> 1
            onX && tolerance >= abs(p.y - box.bottom) -> 2
            onY && tolerance >= abs(p.x - box.left) -> 3
            else -> null
        }
    }

    private fun endConflicts(a: LayoutAnalysis): Int {
        val router = a.config.edgeRouter
        val ends = a.routedEdgeIds.flatMap { edgeId ->
            val (s, t) = a.ends(edgeId) ?: return@flatMap emptyList()
            val route = a.route(edgeId)
            val content = a.state.edgeContentById[edgeId]
            listOfNotNull(
                endAt(a, edgeId, s, route.first(), symbolWidth(content?.startSymbol)),
                endAt(a, edgeId, t, route.last(), symbolWidth(content?.endSymbol))
            )
        }
        fun tooClose(p: EndAt, q: EndAt): Boolean {
            if (p.edgeId == q.edgeId || a.shareBus(p.edgeId, q.edgeId)) return false
            val required = if (0.0 < p.symbolWidth || 0.0 < q.symbolWidth) {
                max(router.edgeSpacing, (p.symbolWidth + q.symbolWidth) / 2.0 + router.endSymbolGap)
            } else {
                router.edgeSpacing
            }
            val along = if (0 == p.side % 2) abs(p.point.x - q.point.x) else abs(p.point.y - q.point.y)
            return required - EPS > along
        }
        return ends.groupBy { it.nodeOrPortId to it.side }.values.sumOf { group -> pairsOf(group).count { (p, q) -> tooClose(p, q) } }
    }

    private fun endAt(a: LayoutAnalysis, edgeId: String, endId: String, point: GraphPoint, width: Double): EndAt? =
        if (a.isEdge(endId)) null else sideOf(a.box(endId), point)?.let { EndAt(edgeId, endId, it, point, width) }

    /** A6: (segment, obstacle) pairs closer than the router margin but at least half of it; not measured for DIRECT. */
    fun clearanceShortfalls(a: LayoutAnalysis): Int {
        if (!isOrthogonal(a)) return 0
        val margin = a.config.edgeRouter.margin
        return a.routedEdgeIds.sumOf { edgeId ->
            val segments = segmentsOf(withoutCollinearPoints(a.route(edgeId)))
            a.obstacleBoxes(edgeId).sumOf { box ->
                segments.count { s ->
                    val d = distance(s, box)
                    margin / 2.0 - EPS <= d && margin - EPS > d
                }
            }
        }
    }

    /** A16: DIRECT only, pairs (edge, obstacle node) where the route meets the inside of the node. */
    fun edgesThroughNodes(a: LayoutAnalysis): Int {
        if (isOrthogonal(a)) return 0
        return a.routedEdgeIds.sumOf { edgeId ->
            val segments = segmentsOf(a.route(edgeId))
            a.obstacleNodes(edgeId).count { v -> segments.any { meetsInterior(it, a.box(v)) } }
        }
    }

    /** A10: the area of the box around all nodes, ports, port labels and route points. */
    fun area(a: LayoutAnalysis): Double {
        val boxes = a.result.nodeLayoutsById.keys.map { a.box(it) } + a.portLabelBoxes.values +
            a.routedEdgeIds.map { Box.around(a.route(it)) }
        if (boxes.isEmpty()) return 0.0
        val all = boxes.reduce { x, y -> x.union(y) }
        return all.width * all.height
    }

    /** The across-flow centre and flow interval of a box in [direction]. */
    private fun across(direction: LayerDirection, b: Box) = if (LayerDirection.TOP_DOWN == direction) b.centre.x else b.centre.y

    /** The layer index of each node of the visible LAYERED level [levelId]. */
    private fun layerIndex(a: LayoutAnalysis, levelId: String): Map<String, Int> =
        a.layers(levelId).flatMapIndexed { i, layer -> layer.map { it to i } }.toMap()

    private fun layeredLevels(a: LayoutAnalysis) = a.visibleLevelIds.filter { LevelStyle.LAYERED == a.styleOf(it) }

    /** The edges whose two end nodes are different nodes of level [levelId], as pairs of node ids. */
    private fun edgesInLevel(a: LayoutAnalysis, levelId: String): List<Pair<String, Pair<String, String>>> = a.routedEdgeIds.mapNotNull { edgeId ->
        val (ls, lt, nodes) = endLevels(a, edgeId) ?: return@mapNotNull null
        if (levelId == ls && levelId == lt) edgeId to nodes else null
    }

    /**
     * A8: for edges of a LAYERED level whose ends are at least two layers apart, the route segments whose part strictly
     * between the ends' layers changes the across-flow coordinate, less one when the ends' centres differ across the
     * flow.
     */
    fun jogs(a: LayoutAnalysis): Int = layeredLevels(a).sumOf { levelId ->
        val direction = a.directionOf(levelId)
        val topDown = LayerDirection.TOP_DOWN == direction
        val layers = a.layers(levelId)
        val index = layerIndex(a, levelId)
        // The flow interval of each layer: from its start to the largest end of its boxes.
        val bands = layers.map { layer ->
            val boxes = layer.map { a.extendedBox(it) }
            if (topDown) boxes.minOf { it.top } to boxes.maxOf { it.bottom } else boxes.minOf { it.left } to boxes.maxOf { it.right }
        }
        edgesInLevel(a, levelId).sumOf { (edgeId, nodes) ->
            val ls = index.getValue(nodes.first)
            val lt = index.getValue(nodes.second)
            if (2 > abs(ls - lt)) return@sumOf 0
            val upper = minOf(ls, lt)
            val lower = maxOf(ls, lt)
            val from = bands[upper].second
            val to = bands[lower].first
            fun flow(p: GraphPoint) = if (topDown) p.y else p.x
            fun acrossOf(p: GraphPoint) = if (topDown) p.x else p.y
            // The across-flow change of the part of each segment strictly between the two end layers.
            val changes = segmentsOf(withoutCollinearPoints(a.route(edgeId))).count { s ->
                val f0 = flow(s.a)
                val f1 = flow(s.b)
                val change = abs(acrossOf(s.b) - acrossOf(s.a))
                val inside = if (EPS > abs(f1 - f0)) {
                    if (from + EPS < f0 && f0 < to - EPS) change else 0.0
                } else {
                    val overlap = minOf(maxOf(f0, f1), to) - maxOf(minOf(f0, f1), from)
                    if (0.0 < overlap) change * overlap / abs(f1 - f0) else 0.0
                }
                EPS < inside
            }
            val needed = if (EPS < abs(across(direction, a.box(nodes.first)) - across(direction, a.box(nodes.second)))) 1 else 0
            max(0, changes - needed)
        }
    }

    /** A9: how far each node of a LAYERED level is across the flow from the mean of its neighbours in adjacent layers. */
    fun balance(a: LayoutAnalysis): Double = layeredLevels(a).sumOf { levelId ->
        val direction = a.directionOf(levelId)
        val index = layerIndex(a, levelId)
        // Neighbours are a set: parallel edges count once.
        val neighbours = mutableMapOf<String, MutableSet<String>>()
        edgesInLevel(a, levelId).forEach { (_, nodes) ->
            val (s, t) = nodes
            if (1 == abs(index.getValue(s) - index.getValue(t))) {
                neighbours.getOrPut(s) { mutableSetOf() }.add(t)
                neighbours.getOrPut(t) { mutableSetOf() }.add(s)
            }
        }
        neighbours.entries.sumOf { (v, list) ->
            abs(across(direction, a.box(v)) - list.map { across(direction, a.box(it)) }.average())
        }
    }

    /** A14: how far gaps between neighbouring nodes of LAYERED levels fall short of the level's spacings. */
    fun spacingShortfall(a: LayoutAnalysis): Double = layeredLevels(a).sumOf { levelId ->
        val layout = a.result.graphLayoutsById.getValue(levelId).childLayout as SugiyamaChildLayout
        val topDown = LayerDirection.TOP_DOWN == a.directionOf(levelId)
        val layers = a.layers(levelId).map { layer -> layer.map { a.extendedBox(it) } }
        val inLayer = layers.sumOf { boxes ->
            boxes.zipWithNext { p, q ->
                val gap = if (topDown) q.left - p.right else q.top - p.bottom
                max(0.0, layout.nodeSpacing - gap)
            }.sum()
        }
        val betweenLayers = layers.zipWithNext { p, q ->
            val gap = if (topDown) q.minOf { it.top } - p.maxOf { it.bottom } else q.minOf { it.left } - p.maxOf { it.right }
            max(0.0, layout.layerSpacing - gap)
        }.sum()
        inLayer + betweenLayers
    }

    /**
     * A12: in TREE levels, children not below their parent's bottom and right of its left, plus pairs of nodes on one
     * row (vertical extents overlapping).
     */
    fun treeShape(a: LayoutAnalysis): Int = a.visibleLevelIds.filter { LevelStyle.TREE == a.styleOf(it) }.sumOf { levelId ->
        val layout = a.result.graphLayoutsById.getValue(levelId).childLayout as TreeChildLayout
        val nodes = a.nodesOfLevel(levelId)
        val known = nodes.toSet()
        // The tree parent of each node, as TreeChildLayout chooses it: the first edge by id that makes it a child
        // and does not close a cycle.
        val parentById = mutableMapOf<String, String>()
        fun isAncestor(candidate: String, of: String): Boolean {
            var current: String? = of
            while (null != current) {
                if (candidate == current) return true
                current = parentById[current]
            }
            return false
        }
        edgesInLevel(a, levelId).forEach { (_, ends) ->
            val (parent, child) = if (TreeParentEnd.SOURCE == layout.parentEnd) ends else ends.second to ends.first
            val inLevel = parent in known && child in known
            if (inLevel && child !in parentById && !isAncestor(child, parent)) parentById[child] = parent
        }
        val misplaced = parentById.count { (child, parent) ->
            val c = a.box(child)
            val p = a.box(parent)
            !(p.bottom - EPS <= c.top && EPS < c.left - p.left)
        }
        val sameRow = pairsOf(nodes.map { a.box(it) }).count { (p, q) -> EPS < minOf(p.bottom, q.bottom) - maxOf(p.top, q.top) }
        misplaced + sameRow
    }

    /**
     * A13: in GRID levels, gaps between neighbouring cells of a row and between consecutive rows, plus pairs of nodes
     * out of row-major order of [gridOrder]. Cells are the nodes' extended boxes, as the engine sizes cells with the
     * parts of ports that stick out, so such a node does not make a row of its own.
     */
    fun gridShape(a: LayoutAnalysis): Int = a.visibleLevelIds.filter { LevelStyle.GRID == a.styleOf(it) }.sumOf { levelId ->
        val nodes = gridOrder(a, levelId)
        val boxes = nodes.associateWith { a.extendedBox(it) }
        val rowTops = boxes.values.map { it.top }.sorted().fold(mutableListOf<Double>()) { acc, top ->
            if (acc.isEmpty() || EPS < top - acc.last()) acc.add(top)
            acc
        }
        fun rowOf(id: String) = rowTops.indexOfFirst { EPS >= abs(it - boxes.getValue(id).top) }
        val rows = nodes.groupBy { rowOf(it) }.entries.sortedBy { it.key }.map { (_, row) -> row.sortedBy { boxes.getValue(it).left } }
        val inRowGaps = rows.sumOf { row -> row.zipWithNext { p, q -> boxes.getValue(q).left - boxes.getValue(p).right }.count { EPS < it } }
        val betweenRowGaps = rows.zipWithNext { p, q ->
            q.minOf { boxes.getValue(it).top } - p.maxOf { boxes.getValue(it).bottom }
        }.count { EPS < it }
        val position = rows.flatMapIndexed { r, row -> row.mapIndexed { c, id -> id to (r to c) } }.toMap()
        val rowMajor = compareBy<Pair<Int, Int>>({ it.first }, { it.second })
        val outOfOrder = pairsOf(nodes).count { (u, v) -> 0 < rowMajor.compare(position.getValue(u), position.getValue(v)) }
        inRowGaps + betweenRowGaps + outOfOrder
    }

    /**
     * The order the cells of GRID level [levelId] should follow, row by row: the order in which the caller added the
     * nodes. Formal spec part 1 v1.4 makes this the fixed order of GRID(fixed); no level asks for a free order yet, so
     * every GRID level counts as fixed (part 3, section 4.1, item 10; the engine sorts the cells by id today, issue I15).
     */
    private fun gridOrder(a: LayoutAnalysis, levelId: String): List<String> = a.nodesOfLevel(levelId)

    /**
     * A11 of [current] against [previous]: per LAYERED level present in both, nodes whose layer index changed and pairs
     * of nodes in one layer in both whose order reversed; plus the total move of the nodes of containers whose contents
     * are equal in both, relative to their container.
     */
    fun stability(previous: LayoutAnalysis, current: LayoutAnalysis): Stability {
        var layerChanges = 0
        var reversedPairs = 0
        layeredLevels(current).filter { LevelStyle.LAYERED == previous.styleOf(it) }.forEach { levelId ->
            val before = layerIndex(previous, levelId)
            val after = layerIndex(current, levelId)
            val common = after.keys.filter { it in before }
            layerChanges += common.count { before.getValue(it) != after.getValue(it) }
            val direction = current.directionOf(levelId)
            reversedPairs += pairsOf(common).count { (u, v) ->
                val inOneLayer = before.getValue(u) == before.getValue(v) && after.getValue(u) == after.getValue(v)
                val wasBefore = across(direction, previous.box(u)) < across(direction, previous.box(v))
                val isBefore = across(direction, current.box(u)) < across(direction, current.box(v))
                inOneLayer && wasBefore != isBefore
            }
        }
        val unchanged = current.levelsById.keys.filter { levelId ->
            levelId != current.state.root.id && levelId in current.result.graphLayoutsById &&
                levelId in previous.result.graphLayoutsById && previous.levelsById[levelId] == current.levelsById[levelId]
        }
        val displacement = unchanged.sumOf { levelId ->
            current.nodesOfLevel(levelId).filter { it in previous.result.nodeLayoutsById }.sumOf { v ->
                val p = previous.result.nodeLayoutsById.getValue(v)
                val c = current.result.nodeLayoutsById.getValue(v)
                hypot(c.localX - p.localX, c.localY - p.localY)
            }
        }
        return Stability(layerChanges, reversedPairs, displacement)
    }
}
