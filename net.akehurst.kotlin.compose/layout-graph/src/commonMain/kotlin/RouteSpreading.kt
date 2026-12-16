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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

private typealias Rect = OrthogonalEdgeRouter.Rect
private typealias KeepOut = OrthogonalEdgeRouter.KeepOut

private const val EPS = 1e-6

/** Larger than any coordinate, so that which way an edge turns counts before where it turns. */
private const val SIDE_SCORE_RANGE = 1e7

/** At most this many passes over the node sides when spreading edge ends. */
private const val MAX_END_PASSES = 4

/** Groups of shared segments up to this size may be put in another order to keep them out of nodes. */
private const val MAX_REORDERED_GROUP = 5

/** Gap in dp the view leaves between a START or END label beside its line and the line ([END_LABEL_LINE_GAP]). */
private val LABEL_NEAR_GAP: Double = END_LABEL_LINE_GAP.toDouble()

/** Gap in dp kept between such a label and the next line, four times [LABEL_NEAR_GAP], so the label reads as its own line's. */
private const val LABEL_FAR_GAP = 12.0

/** A segment of an edge's route: its index in the route, whether it is horizontal, its line and its extent. */
private data class Seg(val edgeId: String, val index: Int, val horizontal: Boolean, val coord: Double, val lo: Double, val hi: Double)

/** An edge end on a node side: where it is along the side, its symbol's width and its label's size across the line. */
private class RouteEnd(
    val edgeId: String,
    val isSource: Boolean,
    val along: Double,
    val width: Double,
    val label: Double = 0.0,
    /** Whether the end is one of a self loop's. */
    val isLoop: Boolean = false
) {
    /** Whether the end needs room on the side: it has an end symbol or a label beside its line. */
    val needsRoom get() = 0.0 < width || 0.0 < label
}

/**
 * The last steps of [OrthogonalEdgeRouter]: pushing apart segments that different edges share ([nudge]), and spacing
 * edge ends with end symbols along their node's side ([spreadEnds]). Neither moves a route into a node ([KeepOut]).
 */
internal class RouteSpreader(private val edgeSpacing: Double, private val endSymbolGap: Double) {

    /**
     * Moves edge ends along their node's side so that neighbouring ends with end symbols do not overlap: they are at
     * least half of each symbol's width plus [endSymbolGap] apart, and at least [edgeSpacing]. Ends without a symbol
     * on both sides of a pair keep their distance. The ends move as little as they can, in their order along the side,
     * and stay on it; an end whose move would take its route into a node, or along another route, stays where it is.
     */
    fun spreadEnds(
        routes: Map<String, List<GraphPoint>>,
        edges: List<RouterEdge>,
        rectById: Map<String, Rect>,
        keepOutById: Map<String, KeepOut>
    ): Map<String, List<GraphPoint>> {
        val anyRoom = edges.any {
            0.0 < it.sourceEndWidth || 0.0 < it.targetEndWidth || null != it.sourceLabelSize || null != it.targetLabelSize
        }
        if (!anyRoom) return routes
        val mutable = routes.toMutableMap()
        val keys = endsBySide(routes, edges, rectById, keepOutById)
            .filterValues { ends -> 2 <= ends.size && ends.any { it.needsRoom } }
            .keys.sortedBy { "${it.first}:${it.second}" }
        // A straight route moves at both ends, so spreading one side can change another: the ends are read afresh
        // for each side, and the sides are spread again until nothing moves (a few passes at most).
        var pass = 0
        var changed = true
        while (changed && MAX_END_PASSES > pass) {
            changed = false
            keys.forEach { key ->
                val ends = endsBySide(mutable, edges, rectById, keepOutById)[key].orEmpty()
                if (2 <= ends.size) {
                    val horizontal = BorderSide.TOP == key.second || BorderSide.BOTTOM == key.second
                    changed = spreadSide(mutable, rectById.getValue(key.first), horizontal, ends, keepOutById) || changed
                }
            }
            pass++
        }
        return mutable
    }

    /** The ends of [edges] that leave their node straight out through a side, by node id and side. */
    private fun endsBySide(
        routes: Map<String, List<GraphPoint>>,
        edges: List<RouterEdge>,
        rectById: Map<String, Rect>,
        keepOutById: Map<String, KeepOut>
    ): Map<Pair<String, BorderSide>, List<RouteEnd>> {
        val result = mutableMapOf<Pair<String, BorderSide>, MutableList<RouteEnd>>()
        edges.sortedBy { it.id }.forEach { edge ->
            val pts = routes[edge.id]?.takeIf { 2 <= it.size && null != keepOutById[edge.id] } ?: return@forEach
            listOf(true, false).forEach { isSource ->
                routeEnd(edge, isSource, pts, rectById)?.let { (key, end) -> result.getOrPut(key) { mutableListOf() }.add(end) }
            }
        }
        return result
    }

    /** The source or target end of [edge]'s route [pts], with its node and side; null if it does not leave a side straight. */
    private fun routeEnd(edge: RouterEdge, isSource: Boolean, pts: List<GraphPoint>, rectById: Map<String, Rect>): Pair<Pair<String, BorderSide>, RouteEnd>? {
        val nodeId = if (isSource) edge.sourceId else edge.targetId
        val end = if (isSource) pts.first() else pts.last()
        val next = if (isSource) pts[1] else pts[pts.size - 2]
        val side = rectById[nodeId]?.let { sideLeft(it, end, next) } ?: return null
        val acrossX = BorderSide.TOP == side || BorderSide.BOTTOM == side
        val width = if (isSource) edge.sourceEndWidth else edge.targetEndWidth
        // A label beside a vertical line (on a top or bottom side) takes its width across the line.
        val label = (if (isSource) edge.sourceLabelSize else edge.targetLabelSize)?.let { if (acrossX) it.width else it.height } ?: 0.0
        val isLoop = edge.sourceId == edge.targetId
        return (nodeId to side) to RouteEnd(edge.id, isSource, if (acrossX) end.x else end.y, width, label, isLoop)
    }

    /**
     * The distance wanted between neighbouring ends [a] and [b] (b further along the side). Symbols need half their
     * widths plus [endSymbolGap]. A label goes right of a vertical line ([horizontal] side) or above a horizontal one,
     * so it sits between [a] and [b] when it is [a]'s on a horizontal side, or [b]'s on a vertical side; but the
     * label of the first or last end goes outside the ends ([aFirst], [bLast]), where it needs no room. A label needs
     * its size across the line, [LABEL_NEAR_GAP] to its own line and [LABEL_FAR_GAP] (four times as much) to
     * the next, so it reads as its own line's label, besides half of each neighbouring symbol.
     */
    private fun roomBetween(a: RouteEnd, b: RouteEnd, horizontal: Boolean, aFirst: Boolean, bLast: Boolean): Double {
        val label = when {
            horizontal && !aFirst -> a.label
            !horizontal && !bLast -> b.label
            else -> 0.0
        }
        val halves = (a.width + b.width) / 2.0
        return when {
            0.0 < label -> max(edgeSpacing, halves + LABEL_NEAR_GAP + label + LABEL_FAR_GAP)
            0.0 < a.width || 0.0 < b.width -> max(edgeSpacing, halves + endSymbolGap)
            // The two ends of a self loop stay apart, so the loop keeps its three segments.
            a.edgeId == b.edgeId -> edgeSpacing
            else -> 0.0
        }
    }

    /** Spreads the [ends] on one side of [r] (along x when [horizontal]), changing [routes]; whether any end moved. */
    private fun spreadSide(
        routes: MutableMap<String, List<GraphPoint>>,
        r: Rect,
        horizontal: Boolean,
        ends: List<RouteEnd>,
        keepOutById: Map<String, KeepOut>
    ): Boolean {
        var changed = false
        val sorted = ends.sortedWith(compareBy<RouteEnd>({ it.along }, { it.edgeId }, { it.isSource }))
        val gaps = sorted.zipWithNext { a, b -> roomBetween(a, b, horizontal, a === sorted.first(), b === sorted.last()) }
        // Inside the side, keeping the first and last symbol on it where there is room.
        val lo = if (horizontal) r.left else r.top
        val hi = if (horizontal) r.right else r.bottom
        // Half a symbol, and at least half of edgeSpacing, so no end sits on a corner of the node.
        val insetLo = lo + max(sorted.first().width, edgeSpacing) / 2.0
        val insetHi = hi - max(sorted.last().width, edgeSpacing) / 2.0
        val fitsInset = gaps.sum() <= insetHi - insetLo
        val wanted = spreadKeepingOrder(sorted.map { it.along }, gaps, if (fitsInset) insetLo else lo, if (fitsInset) insetHi else hi)
        sorted.forEachIndexed { i, end ->
            val delta = wanted[i] - end.along
            val before = routes.getValue(end.edgeId)
            val a = if (end.isSource) 0 else before.lastIndex
            val b = if (end.isSource) 1 else before.lastIndex - 1
            val after = before.toMutableList()
            listOf(a, b).forEach { j ->
                after[j] = if (horizontal) GraphPoint(after[j].x + delta, after[j].y) else GraphPoint(after[j].x, after[j].y + delta)
            }
            val from = min(a, b) - 1
            val to = max(a, b) + 1
            val others = routes.filterKeys { it != end.edgeId }.values
            val noNewSharing = sharedLength(after, from, to, others) <= sharedLength(before, from, to, others) + EPS
            // An end of a self loop does not go onto a corner, where it would leave through the next side.
            val allowed = noNewSharing && (!end.isLoop || wanted[i] in (insetLo - EPS)..(insetHi + EPS))
            if (EPS <= abs(delta) && allowed && keepsOut(keepOutById.getValue(end.edgeId), before, after, from, to)) {
                routes[end.edgeId] = after
                changed = true
            }
        }
        return changed
    }

    /**
     * Pushes apart segments of different edges that lie on the same line and overlap,
     * so they can be told apart. End segments move their end point along the node border.
     *
     * The segments of a line are spread [edgeSpacing] apart around the line, ordered so that edges do not cross where
     * they turn off the line (edges turning towards the low side, left or up, go on that side), then by edge id. Where
     * that would move a segment, or the segments it joins, into a node (see [KeepOut]), the whole group is shifted
     * along, one [edgeSpacing] at a time, to the nearest place where none does; for a group of up to
     * [MAX_REORDERED_GROUP] edges, other orders are tried next. Where nothing works, only the segments that can
     * move do so.
     */
    fun nudge(routes: Map<String, List<GraphPoint>>, keepOutById: Map<String, KeepOut>): Map<String, List<GraphPoint>> {
        val mutable = routes.entries.sortedBy { it.key }.associate { it.key to it.value.toMutableList() }
        val groups = segments(mutable)
            .groupBy { (if (it.horizontal) "h" else "v") + ":" + ((it.coord * 1000).toLong()) }
            .entries.sortedBy { it.key }.associate { it.key to it.value }
        groups.values.forEach { segs ->
            // Group overlapping segments of different edges into clusters.
            val sorted = segs.sortedWith(compareBy({ it.lo }, { it.edgeId }))
            val clusters = mutableListOf<MutableList<Seg>>()
            sorted.forEach { s ->
                val c = clusters.lastOrNull()
                if (null != c && c.any { it.hi > s.lo + EPS }) c.add(s) else clusters.add(mutableListOf(s))
            }
            clusters.filter { c -> 1 < c.map { it.edgeId }.distinct().size }.forEach { spreadCluster(mutable, it, keepOutById) }
        }
        return mutable.mapValues { it.value.toList() }
    }

    /** Spreads the overlapping segments [c] of different edges, changing [routes]. */
    private fun spreadCluster(routes: Map<String, MutableList<GraphPoint>>, c: List<Seg>, keepOutById: Map<String, KeepOut>) {
        // Whether moving the segments by offset keeps the route out of the nodes it must not enter.
        fun canMove(edgeId: String, list: List<Seg>, offset: Double): Boolean {
            val keepOut = keepOutById[edgeId]
            val before = routes.getValue(edgeId)
            return EPS > abs(offset) || null == keepOut ||
                keepsOut(keepOut, before, moved(before, list, offset), list.minOf { it.index } - 1, list.maxOf { it.index } + 1)
        }
        val byEdge = c.groupBy { it.edgeId }.entries
            .sortedWith(compareBy({ sideScore(routes.getValue(it.key), it.value.first()) }, { it.key }))
            .map { it.key to it.value }
        val n = byEdge.size
        fun offset(slot: Int, shift: Int) = (slot - (n - 1) / 2.0 + shift) * edgeSpacing
        // Whether edge k can move to a slot depends only on the slot plus the shift: worked out once each.
        val canMoveTo = mutableMapOf<Pair<Int, Int>, Boolean>()
        fun fits(order: List<Int>, shift: Int) = order.withIndex().all { (slot, k) ->
            canMoveTo.getOrPut(k to slot + shift) { canMove(byEdge[k].first, byEdge[k].second, offset(slot, shift)) }
        }
        val shifts = (0..n).flatMap { if (0 == it) listOf(0) else listOf(-it, it) }
        // The usual order first, at the nearest shift; then other orders, for a short group.
        val orders = sequenceOf(byEdge.indices.toList()) +
            (if (MAX_REORDERED_GROUP >= n) permutations(n).drop(1) else emptySequence())
        val chosen = orders.flatMap { order -> shifts.asSequence().map { order to it } }
            .firstOrNull { (order, shift) -> fits(order, shift) }
        val (order, shift) = chosen ?: (byEdge.indices.toList() to 0)
        order.forEachIndexed { slot, k ->
            val (edgeId, list) = byEdge[k]
            val o = offset(slot, shift)
            if (EPS <= abs(o) && (null != chosen || canMove(edgeId, list, o))) {
                val pts = routes.getValue(edgeId)
                val result = moved(pts, list, o)
                result.indices.forEach { pts[it] = result[it] }
            }
        }
    }
}

/** The orders of 0 until [n], the identity first. */
private fun permutations(n: Int): Sequence<List<Int>> = sequence {
    if (1 >= n) {
        yield((0 until n).toList())
    } else {
        for (first in 0 until n) {
            permutations(n - 1).forEach { rest -> yield(listOf(first) + rest.map { if (it >= first) it + 1 else it }) }
        }
    }
}

/**
 * Whether the first and last segment of [after] stay long enough for the end symbols ([KeepOut.sourceEndLength],
 * [KeepOut.targetEndLength]), or no shorter than they were in [before].
 */
private fun endsLongEnough(keepOut: KeepOut, before: List<GraphPoint>, after: List<GraphPoint>): Boolean {
    fun length(p: GraphPoint, q: GraphPoint) = abs(p.x - q.x) + abs(p.y - q.y)
    val n = after.size
    if (2 > n) return true
    val firstOk = length(after[0], after[1]) >= min(keepOut.sourceEndLength, length(before[0], before[1])) - EPS
    val lastOk = length(after[n - 2], after[n - 1]) >= min(keepOut.targetEndLength, length(before[n - 2], before[n - 1])) - EPS
    return firstOk && lastOk
}

/**
 * Whether [after], a changed copy of the route [before] whose segments [from] to [to] (clamped) changed, stays out
 * of the nodes of [keepOut] (it may still cross a node that [before] crosses there, such as the fallback route does,
 * but no other), keeps its ends on its nodes, keeps its first and last segment long enough for the end symbols
 * ([KeepOut.sourceEndLength], [KeepOut.targetEndLength]) and stays in its confining container.
 */
private fun keepsOut(keepOut: KeepOut, before: List<GraphPoint>, after: List<GraphPoint>, from: Int, to: Int): Boolean {
    val first = max(0, from)
    val last = min(after.size - 2, to)
    fun crossed(pts: List<GraphPoint>) = (first..last).flatMap { j -> keepOut.rects.filter { it.crossedBy(pts[j], pts[j + 1], EPS) } }.toSet()
    fun endsOn(pts: List<GraphPoint>) = keepOut.source.containsClosed(pts.first(), EPS) && keepOut.target.containsClosed(pts.last(), EPS)
    fun confined(pts: List<GraphPoint>) = keepOut.confine?.let { c -> (first..last + 1).all { c.containsClosed(pts[it], EPS) } } ?: true
    return crossed(before).containsAll(crossed(after)) && endsLongEnough(keepOut, before, after) &&
        (endsOn(after) || !endsOn(before)) &&
        (confined(after) || !confined(before))
}

/** The side of [r] that [end] is on, when the route leaves it from there straight outwards towards [next]. */
internal fun sideLeft(r: OrthogonalEdgeRouter.Rect, end: GraphPoint, next: GraphPoint): BorderSide? {
    val dx = next.x - end.x
    val dy = next.y - end.y
    val side = when {
        EPS > abs(dx) && EPS < abs(dy) -> if (0 > dy) BorderSide.TOP else BorderSide.BOTTOM
        EPS > abs(dy) && EPS < abs(dx) -> if (0 > dx) BorderSide.LEFT else BorderSide.RIGHT
        else -> null
    }
    val onSide = when (side) {
        BorderSide.TOP -> EPS > abs(end.y - r.top)
        BorderSide.BOTTOM -> EPS > abs(end.y - r.bottom)
        BorderSide.LEFT -> EPS > abs(end.x - r.left)
        BorderSide.RIGHT -> EPS > abs(end.x - r.right)
        null -> false
    }
    return side?.takeIf { onSide && r.containsClosed(end, EPS) }
}

/** How long the overlap of the horizontal or vertical segments [a]-[b] and [c]-[d] is, when they are on one line. */
private fun overlap(a: GraphPoint, b: GraphPoint, c: GraphPoint, d: GraphPoint): Double = when {
    EPS > abs(a.y - b.y) && EPS > abs(c.y - d.y) && EPS > abs(a.y - c.y) ->
        max(0.0, min(max(a.x, b.x), max(c.x, d.x)) - max(min(a.x, b.x), min(c.x, d.x)))
    EPS > abs(a.x - b.x) && EPS > abs(c.x - d.x) && EPS > abs(a.x - c.x) ->
        max(0.0, min(max(a.y, b.y), max(c.y, d.y)) - max(min(a.y, b.y), min(c.y, d.y)))
    else -> 0.0
}

/** How long segments [from] to [to] (clamped) of [route] run on top of segments of [others]. */
private fun sharedLength(route: List<GraphPoint>, from: Int, to: Int, others: Collection<List<GraphPoint>>): Double =
    (max(0, from)..min(route.size - 2, to)).sumOf { j ->
        others.sumOf { other -> other.zipWithNext().sumOf { (c, d) -> overlap(route[j], route[j + 1], c, d) } }
    }

/**
 * Positions for [alongs] (ascending) with at least [gaps] between neighbours, as close to [alongs] as possible
 * (least squares), inside [lo]..[hi]; where they do not fit, spread over the whole of [lo]..[hi].
 */
private fun spreadKeepingOrder(alongs: List<Double>, gaps: List<Double>, lo: Double, hi: Double): List<Double> {
    val offsets = gaps.runningFold(0.0) { acc, g -> acc + g }
    val span = offsets.last()
    return when {
        alongs.zipWithNext().withIndex().all { (i, p) -> p.second - p.first >= gaps[i] - EPS } -> alongs
        span > hi - lo -> offsets.map { lo + it * (hi - lo) / span }
        else -> {
            val base = nonDecreasingFit(alongs.indices.map { alongs[it] - offsets[it] })
            val result = base.indices.map { base[it] + offsets[it] }
            val shift = when {
                result.first() < lo -> lo - result.first()
                result.last() > hi -> hi - result.last()
                else -> 0.0
            }
            result.map { it + shift }
        }
    }
}

/** The non-decreasing sequence closest (least squares) to [values]: pool adjacent violators. */
private fun nonDecreasingFit(values: List<Double>): List<Double> {
    val means = mutableListOf<Double>()
    val counts = mutableListOf<Int>()
    values.forEach { v ->
        means.add(v)
        counts.add(1)
        while (2 <= means.size && means[means.size - 2] > means.last()) {
            val n = counts[counts.size - 2] + counts.last()
            val mean = (means[means.size - 2] * counts[counts.size - 2] + means.last() * counts.last()) / n
            means.removeAt(means.lastIndex)
            counts.removeAt(counts.lastIndex)
            means[means.lastIndex] = mean
            counts[counts.lastIndex] = n
        }
    }
    return means.indices.flatMap { k -> List(counts[k]) { means[k] } }
}

/** The segments of [routes] that are horizontal or vertical. */
private fun segments(routes: Map<String, List<GraphPoint>>): List<Seg> = routes.flatMap { (id, pts) ->
    (0 until pts.size - 1).mapNotNull { i ->
        val a = pts[i]
        val b = pts[i + 1]
        when {
            EPS > abs(a.y - b.y) && EPS < abs(a.x - b.x) -> Seg(id, i, true, a.y, min(a.x, b.x), max(a.x, b.x))
            EPS > abs(a.x - b.x) && EPS < abs(a.y - b.y) -> Seg(id, i, false, a.x, min(a.y, b.y), max(a.y, b.y))
            else -> null
        }
    }
}

/**
 * Where an edge wants to be among the edges sharing segment [s] of its route [pts], so that they do not cross
 * where they part: negative for the low side (left or top), positive for the high side. An edge that turns to the
 * low side wants to be further that way the sooner it turns off; at the high end of the segment that is the
 * lowest turn, at the low end the highest one. A route that ends there has no preference.
 */
private fun sideScore(pts: List<GraphPoint>, s: Seg): Double {
    fun along(p: GraphPoint) = if (s.horizontal) p.x else p.y
    fun across(p: GraphPoint) = if (s.horizontal) p.y else p.x
    val i = s.index
    val (loIndex, hiIndex) = if (along(pts[i]) < along(pts[i + 1])) i to i + 1 else i + 1 to i
    fun turn(at: Int): Double {
        val beyond = if (at == i) i - 1 else i + 2
        val d = if (beyond in pts.indices) across(pts[beyond]) - across(pts[at]) else 0.0
        return if (EPS > abs(d)) 0.0 else sign(d)
    }
    return turn(hiIndex) * (SIDE_SCORE_RANGE - s.hi) + turn(loIndex) * (SIDE_SCORE_RANGE + s.lo)
}

/** [pts] with the segments [list] moved across by [offset]. */
private fun moved(pts: List<GraphPoint>, list: List<Seg>, offset: Double): MutableList<GraphPoint> {
    val result = pts.toMutableList()
    list.forEach { s ->
        listOf(s.index, s.index + 1).forEach { j ->
            result[j] = if (s.horizontal) GraphPoint(result[j].x, result[j].y + offset) else GraphPoint(result[j].x + offset, result[j].y)
        }
    }
    return result
}
