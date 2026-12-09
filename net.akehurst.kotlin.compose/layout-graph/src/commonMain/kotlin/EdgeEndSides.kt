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

package net.akehurst.kotlin.compose.layout.graph

import kotlin.math.abs

/**
 * Where one end of an edge attaches to a node that limits its sides ([GraphLayoutCompoundNode.incomingSides],
 * [GraphLayoutCompoundNode.outgoingSides]): a point on the node's outline, and the side of the node it is on.
 * The edge leaves the node through that side, away from it.
 */
data class EdgeEndAnchor(val point: GraphPoint, val side: BorderSide)

/** The anchors of an edge's ends; null for an end at a node that does not limit its sides. */
data class EdgeEndAnchors(val source: EdgeEndAnchor?, val target: EdgeEndAnchor?)

/** One end of an edge at a node that limits its sides, once its side is chosen. */
private class RestrictedEnd(
    val edgeId: String,
    val isSource: Boolean,
    val nodeId: String,
    val side: BorderSide,
    /** Centre of the node at the other end. */
    val other: GraphPoint
)

/** One end of an edge at a node that limits its sides, before its side is chosen. */
private class PendingEnd(
    val edgeId: String,
    val isSource: Boolean,
    val node: CompoundNodeLayout,
    /** Centre of the node at the other end. */
    val other: GraphPoint,
    /** The allowed sides, in [FlowSide] order. */
    val sides: List<BorderSide>
) {
    /** The allowed sides the other end is in front of. */
    val facing = sides.filter { 0.0 < beyondSide(node, it, other) }
}

private fun CompoundNodeLayout.centre() = GraphPoint(globalX + width / 2.0, globalY + height / 2.0)

/** How far [p] is beyond [side] of [n], away from [n] (negative when it is behind that side). */
internal fun beyondSide(n: CompoundNodeLayout, side: BorderSide, p: GraphPoint): Double = when (side) {
    BorderSide.TOP -> n.globalY - p.y
    BorderSide.BOTTOM -> p.y - (n.globalY + n.height)
    BorderSide.LEFT -> n.globalX - p.x
    BorderSide.RIGHT -> p.x - (n.globalX + n.width)
}

/**
 * The sides each edge end may attach to, for the ends at nodes that limit their sides; null for any other end.
 * An end is not restricted when the edge runs between a container and a node inside it, or is a self loop.
 */
internal class EdgeEndSideRules(
    private val endpointsByEdgeId: Map<String, Pair<String, String>>,
    private val nodeLayouts: Map<String, CompoundNodeLayout>,
    private val graphLayouts: Map<String, CompoundGraphLayout>,
    private val modelNodesById: Map<String, GraphLayoutCompoundNode>
) {
    val isEmpty: Boolean = modelNodesById.values.none { !it.incomingSides.isNullOrEmpty() || !it.outgoingSides.isNullOrEmpty() }

    private fun directionOf(n: CompoundNodeLayout): LayerDirection = graphLayouts[n.ownerGraphId]?.childLayout?.layerDirection ?: LayerDirection.TOP_DOWN

    /** Whether [inner] is inside the container [outerId] (through any number of levels), or is one of its ports. */
    private fun isInside(inner: CompoundNodeLayout, outerId: String): Boolean {
        var graph = graphLayouts[inner.ownerGraphId]
        var found = outerId == inner.borderHostId
        while (!found && null != graph) {
            found = outerId == graph.containerNodeId
            graph = graph.parentGraphId?.let { graphLayouts[it] }
        }
        return found
    }

    /** The source and target layouts of [edgeId] when its ends can be restricted, else null. */
    private fun ends(edgeId: String): Pair<CompoundNodeLayout, CompoundNodeLayout>? {
        val ids = endpointsByEdgeId[edgeId]?.takeIf { !isEmpty && it.first != it.second }
        val source = ids?.let { nodeLayouts[it.first] }
        val target = ids?.let { nodeLayouts[it.second] }
        val nested = null == source || null == target || isInside(source, target.nodeId) || isInside(target, source.nodeId)
        return if (nested) null else source to target
    }

    /** The allowed sides, in [FlowSide] order, of the source end ([atSource]) or target end of [edgeId]; null: any. */
    fun allowedSides(edgeId: String, atSource: Boolean): List<BorderSide>? = ends(edgeId)?.let { (source, target) ->
        val node = if (atSource) source else target
        val model = modelNodesById[node.nodeId]
        val sides = if (atSource) model?.outgoingSides else model?.incomingSides
        sides?.takeIf { it.isNotEmpty() }?.let { allowed ->
            val direction = directionOf(node)
            FlowSide.entries.filter { it in allowed }.map { it.toBorderSide(direction) }
        }
    }
}

/**
 * The anchors of the ends of edges at nodes that limit their sides ([rules]), by edge id, for the edges not in
 * [skipEdgeIds]; edges with no such end are left out. Of the allowed sides that the node at the other end is in
 * front of, an end gets the one with the fewest ends (ends with fewer such sides choose first; on a tie, the side
 * the other end is furthest in front of); when the other end is in front of none, the side it is least behind.
 * The ends on one side of a node (incoming and outgoing together) are spread evenly along it, in
 * the order of the other ends along that side. [occupiedAlong] gives, by node id and side, where lines already
 * meet that side (for example buses): they keep the slot nearest to them, and the ends take the others.
 */
internal fun edgeEndAnchors(
    rules: EdgeEndSideRules,
    endpointsByEdgeId: Map<String, Pair<String, String>>,
    nodeLayouts: Map<String, CompoundNodeLayout>,
    outlineById: Map<String, NodeOutline>,
    skipEdgeIds: Set<String> = emptySet(),
    occupiedAlong: Map<Pair<String, BorderSide>, List<Double>> = emptyMap()
): Map<String, EdgeEndAnchors> {
    val pending = mutableListOf<PendingEnd>()
    endpointsByEdgeId.keys.sorted().filter { it !in skipEdgeIds }.forEach { edgeId ->
        val (sourceId, targetId) = endpointsByEdgeId.getValue(edgeId)
        val source = nodeLayouts[sourceId]
        val target = nodeLayouts[targetId]
        if (null != source && null != target) {
            rules.allowedSides(edgeId, true)?.let { pending.add(PendingEnd(edgeId, true, source, target.centre(), it)) }
            rules.allowedSides(edgeId, false)?.let { pending.add(PendingEnd(edgeId, false, target, source.centre(), it)) }
        }
    }
    val ends = chooseSides(pending)
    val anchorByEnd = mutableMapOf<Pair<String, Boolean>, EdgeEndAnchor>()
    ends.groupBy { it.nodeId to it.side }.entries.sortedBy { "${it.key.first}:${it.key.second}" }.forEach { (key, sideEnds) ->
        spreadAlongSide(nodeLayouts.getValue(key.first), key.second, sideEnds, occupiedAlong[key].orEmpty(), outlineById[key.first])
            .forEach { (end, anchor) -> anchorByEnd[end.edgeId to end.isSource] = anchor }
    }
    return ends.map { it.edgeId }.distinct().sorted().associateWith { edgeId ->
        EdgeEndAnchors(anchorByEnd[edgeId to true], anchorByEnd[edgeId to false])
    }
}

/**
 * The side of each end: ends with fewer facing sides choose first; each takes, among the sides it faces, the one
 * with the fewest ends so far (then the one it faces most). An end that faces none of its sides takes the one it
 * is least behind.
 */
private fun chooseSides(pending: List<PendingEnd>): List<RestrictedEnd> {
    val countBySide = mutableMapOf<Pair<String, BorderSide>, Int>()
    val order = compareBy<PendingEnd>({ if (it.facing.isEmpty()) Int.MAX_VALUE else it.facing.size }, { it.edgeId }, { !it.isSource })
    return pending.sortedWith(order).map { p ->
        val candidates = p.facing.ifEmpty { p.sides }
        val side = candidates.sortedWith(
            compareBy<BorderSide>(
                { if (p.facing.isEmpty()) 0 else countBySide[p.node.nodeId to it] ?: 0 },
                { -beyondSide(p.node, it, p.other) }
            )
        ).first()
        countBySide[p.node.nodeId to side] = (countBySide[p.node.nodeId to side] ?: 0) + 1
        RestrictedEnd(p.edgeId, p.isSource, p.node.nodeId, side, p.other)
    }
}

/**
 * Spreads [sideEnds] evenly along [side] of [n], in the order of their other ends along that side, leaving the
 * slots nearest to the [occupied] positions free. The points are on [outline] when it is given.
 */
private fun spreadAlongSide(
    n: CompoundNodeLayout,
    side: BorderSide,
    sideEnds: List<RestrictedEnd>,
    occupied: List<Double>,
    outline: NodeOutline?
): List<Pair<RestrictedEnd, EdgeEndAnchor>> {
    val horizontal = BorderSide.TOP == side || BorderSide.BOTTOM == side
    val sorted = sideEnds.sortedWith(compareBy<RestrictedEnd>({ if (horizontal) it.other.x else it.other.y }, { it.edgeId }, { it.isSource }))
    val start = if (horizontal) n.globalX else n.globalY
    val length = if (horizontal) n.width else n.height
    val count = sorted.size + occupied.size
    val slots = (0 until count).map { start + length * (it + 1) / (count + 1) }.toMutableList()
    occupied.sorted().forEach { along -> slots.minByOrNull { abs(it - along) }?.let { slots.remove(it) } }
    return sorted.mapIndexed { i, end ->
        val along = slots[i]
        val onBox = when (side) {
            BorderSide.TOP -> GraphPoint(along, n.globalY)
            BorderSide.BOTTOM -> GraphPoint(along, n.globalY + n.height)
            BorderSide.LEFT -> GraphPoint(n.globalX, along)
            BorderSide.RIGHT -> GraphPoint(n.globalX + n.width, along)
        }
        val point = outline?.pointOnSide(OutlineBox(n.globalX, n.globalY, n.width, n.height), side, along) ?: onBox
        end to EdgeEndAnchor(point, side)
    }
}

/**
 * The point [distance] out of the bounding box side of [n] that [anchor] is on, in front of the anchor:
 * where an edge from the anchor has cleared the node.
 */
internal fun stubPoint(n: CompoundNodeLayout, anchor: EdgeEndAnchor, distance: Double): GraphPoint = when (anchor.side) {
    BorderSide.TOP -> GraphPoint(anchor.point.x, n.globalY - distance)
    BorderSide.BOTTOM -> GraphPoint(anchor.point.x, n.globalY + n.height + distance)
    BorderSide.LEFT -> GraphPoint(n.globalX - distance, anchor.point.y)
    BorderSide.RIGHT -> GraphPoint(n.globalX + n.width + distance, anchor.point.y)
}

/** The side of a node that a route leaves through, from its end point [end] towards [next]. */
private fun sideTowards(end: GraphPoint, next: GraphPoint): BorderSide = when {
    abs(next.x - end.x) > abs(next.y - end.y) -> if (next.x > end.x) BorderSide.RIGHT else BorderSide.LEFT
    else -> if (next.y > end.y) BorderSide.BOTTOM else BorderSide.TOP
}

/**
 * The anchors of the restricted ends ([rules]) of edges routed on a bus ([routesByEdgeId]): where their routes
 * meet the node, on the side they leave it through.
 */
internal fun busEdgeEndAnchors(rules: EdgeEndSideRules, routesByEdgeId: Map<String, List<GraphPoint>>): Map<String, EdgeEndAnchors> =
    routesByEdgeId.keys.sorted().mapNotNull { edgeId ->
        val route = routesByEdgeId.getValue(edgeId).takeIf { 2 <= it.size }
        val source = route?.takeIf { null != rules.allowedSides(edgeId, true) }?.let { EdgeEndAnchor(it.first(), sideTowards(it.first(), it[1])) }
        val target = route?.takeIf { null != rules.allowedSides(edgeId, false) }
            ?.let { EdgeEndAnchor(it.last(), sideTowards(it.last(), it[it.size - 2])) }
        if (null == source && null == target) null else edgeId to EdgeEndAnchors(source, target)
    }.toMap()

/** Where the [anchors] meet their sides, by node id and side, as positions along the side. */
internal fun occupiedAlong(
    anchors: Map<String, EdgeEndAnchors>,
    endpointsByEdgeId: Map<String, Pair<String, String>>
): Map<Pair<String, BorderSide>, List<Double>> {
    val result = mutableMapOf<Pair<String, BorderSide>, MutableSet<Double>>()
    anchors.forEach { (edgeId, a) ->
        endpointsByEdgeId[edgeId]?.let { (sourceId, targetId) ->
            listOf(sourceId to a.source, targetId to a.target).forEach { (nodeId, anchor) ->
                if (null != anchor) {
                    val horizontal = BorderSide.TOP == anchor.side || BorderSide.BOTTOM == anchor.side
                    result.getOrPut(nodeId to anchor.side) { mutableSetOf() }.add(if (horizontal) anchor.point.x else anchor.point.y)
                }
            }
        }
    }
    // Lines of one bus share a point (its trunk): it counts once.
    return result.mapValues { (_, v) -> v.sorted() }
}

/**
 * Points that take an edge from [anchor] out of its side of [n] (a stub [gap] out), round the end of that side
 * nearer to [faces], and past the far side of [n] when the line from there to [faces] would still cross [n].
 * For an anchor whose other end [faces] is not in front of its side.
 */
internal fun aroundNode(n: CompoundNodeLayout, anchor: EdgeEndAnchor, faces: GraphPoint, gap: Double): List<GraphPoint> {
    // Work as if the anchor were on the top side: u along the side, v down into the node.
    val toFrame: (GraphPoint) -> GraphPoint = when (anchor.side) {
        BorderSide.TOP -> { p -> p }
        BorderSide.BOTTOM -> { p -> GraphPoint(p.x, -p.y) }
        BorderSide.LEFT -> { p -> GraphPoint(p.y, p.x) }
        BorderSide.RIGHT -> { p -> GraphPoint(p.y, -p.x) }
    }
    val fromFrame: (GraphPoint) -> GraphPoint = when (anchor.side) {
        BorderSide.TOP -> { p -> p }
        BorderSide.BOTTOM -> { p -> GraphPoint(p.x, -p.y) }
        BorderSide.LEFT -> { p -> GraphPoint(p.y, p.x) }
        BorderSide.RIGHT -> { p -> GraphPoint(-p.y, p.x) }
    }
    val c1 = toFrame(GraphPoint(n.globalX, n.globalY))
    val c2 = toFrame(GraphPoint(n.globalX + n.width, n.globalY + n.height))
    val left = minOf(c1.x, c2.x)
    val right = maxOf(c1.x, c2.x)
    val top = minOf(c1.y, c2.y)
    val bottom = maxOf(c1.y, c2.y)
    val a = toFrame(anchor.point)
    val f = toFrame(faces)
    val stub = GraphPoint(a.x, top - gap)
    val aroundX = if (f.x < (left + right) / 2.0) left - gap else right + gap
    val corner = GraphPoint(aroundX, top - gap)
    val pastFar = GraphPoint(aroundX, bottom + gap)
    val crosses = segmentCrossesRect(corner, f, left, top, right, bottom)
    return (if (crosses) listOf(stub, corner, pastFar) else listOf(stub, corner)).map(fromFrame)
}

/** Whether the segment from [p] to [q] passes through the inside of the rectangle (touching its border does not count). */
internal fun segmentCrossesRect(p: GraphPoint, q: GraphPoint, left: Double, top: Double, right: Double, bottom: Double): Boolean {
    val eps = 1e-6
    var t0 = 0.0
    var t1 = 1.0
    val dx = q.x - p.x
    val dy = q.y - p.y
    // Liang-Barsky clipping against the rectangle shrunk by eps.
    val checks = listOf(-dx to p.x - (left + eps), dx to (right - eps) - p.x, -dy to p.y - (top + eps), dy to (bottom - eps) - p.y)
    var inside = true
    checks.forEach { (pk, qk) ->
        if (abs(pk) < eps) {
            if (0.0 > qk) inside = false
        } else {
            val r = qk / pk
            if (0.0 > pk) t0 = maxOf(t0, r) else t1 = minOf(t1, r)
        }
    }
    return inside && t0 < t1
}
