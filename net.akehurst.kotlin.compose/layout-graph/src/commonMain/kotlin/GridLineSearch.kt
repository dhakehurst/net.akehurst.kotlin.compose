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

import net.akehurst.kotlin.compose.layout.graph.OrthogonalEdgeRouter.Rect
import kotlin.math.abs
import kotlin.math.min

/** A grid point a route along the grid lines may start or end at, and the directions it may leave it in. */
internal class GridTerminal(
    val point: GraphPoint,
    val dirs: List<Int>,
    /** Where the end really is, when it is not [point]: on a curved outline or a port face, straight in line with it. */
    val lead: GraphPoint? = null,
    /** The direction the end should leave in, if any: leaving in another of [dirs] costs as much as a bend. */
    val preferred: Int? = null
)

/**
 * Dijkstra over (grid point, direction of arrival) on the lines [xs] by [ys] of a GRID [level]: length plus [bendCost]
 * per bend, never through a cell, a [blocked] box or out of the level's region, plus a large cost for each step that
 * comes into a [near] box or runs along an [avoid] segment. A route starts with a step from a source terminal in one of its directions and ends with a
 * step into a target terminal against one of its directions (a direction other than the terminal's preferred one
 * costs a bend). Where an end cannot leave in any of its directions (a port whose face meets a cell that does not
 * quite touch its own), it may leave in any.
 */
internal class GridLineSearch(
    xs: DoubleArray,
    ys: DoubleArray,
    level: GridEdgeRouter.Level,
    blocked: List<Rect>,
    near: List<Rect>,
    private val bendCost: Double,
    avoid: List<Pair<GraphPoint, GraphPoint>> = emptyList()
) {
    private val grid = GridLineGraph(xs, ys, level, blocked, near, avoid)
    private val dist = DoubleArray(grid.size * GRID_DIRECTIONS) { Double.MAX_VALUE }
    private val prev = IntArray(grid.size * GRID_DIRECTIONS) { -1 }
    private val heap = StateHeap()

    /** The cheapest route from a [source] terminal to a [target] terminal, as grid points; null when there is none. */
    fun find(source: List<GridTerminal>, target: List<GridTerminal>): List<GraphPoint>? {
        val goals = goalsOf(target)
        source.forEach(::seed)
        var best = -1
        var bestCost = Double.MAX_VALUE
        while (heap.isNotEmpty() && heap.peekCost() < bestCost) {
            val cost = heap.peekCost()
            val s = heap.poll()
            val arrival = goals[s / GRID_DIRECTIONS]?.get(s % GRID_DIRECTIONS)
            when {
                // A state reached again more cheaply since it was added.
                cost > dist[s] + GRID_EPS -> Unit
                null != arrival && cost + arrival < bestCost -> {
                    bestCost = cost + arrival
                    best = s
                }
                else -> expand(s, cost)
            }
        }
        return if (0 > best) null else pathTo(best)
    }

    private fun push(s: Int, cost: Double, from: Int) {
        if (cost < dist[s] - GRID_EPS) {
            dist[s] = cost
            prev[s] = from
            heap.add(cost, s)
        }
    }

    private fun penalty(t: GridTerminal, d: Int) = if (null == t.preferred || d == t.preferred) 0.0 else bendCost

    /** For each goal grid point: the cost of arriving in each direction (absent: cannot arrive that way). */
    private fun goalsOf(target: List<GridTerminal>): Map<Int, Map<Int, Double>> {
        val goals = mutableMapOf<Int, MutableMap<Int, Double>>()
        target.forEach { t ->
            val i = grid.xi(t.point.x)
            val j = grid.yi(t.point.y)
            if (0 <= i && 0 <= j) {
                val arrivals = goals.getOrPut(grid.pointOf(i, j)) { mutableMapOf() }
                grid.usable(i, j, t.dirs).forEach { d ->
                    val arrive = (d + 2) % GRID_DIRECTIONS
                    arrivals[arrive] = min(arrivals[arrive] ?: Double.MAX_VALUE, penalty(t, d))
                }
            }
        }
        return goals
    }

    /** The first steps out of source terminal [t]; a start is recorded as -1 - its grid point. */
    private fun seed(t: GridTerminal) {
        val i = grid.xi(t.point.x)
        val j = grid.yi(t.point.y)
        if (0 <= i && 0 <= j) {
            grid.usable(i, j, t.dirs).filter { grid.canStep(i, j, it) }.forEach { d ->
                val i2 = i + GRID_DX[d]
                val j2 = j + GRID_DY[d]
                push(grid.state(i2, j2, d), grid.stepCost(i, j, i2, j2) + penalty(t, d), -1 - grid.pointOf(i, j))
            }
        }
    }

    private fun expand(s: Int, cost: Double) {
        val d = s % GRID_DIRECTIONS
        val point = s / GRID_DIRECTIONS
        val i = grid.iOf(point)
        val j = grid.jOf(point)
        for (nd in 0 until GRID_DIRECTIONS) {
            if (nd != (d + 2) % GRID_DIRECTIONS && grid.canStep(i, j, nd)) {
                val i2 = i + GRID_DX[nd]
                val j2 = j + GRID_DY[nd]
                push(grid.state(i2, j2, nd), cost + grid.stepCost(i, j, i2, j2) + if (nd == d) 0.0 else bendCost, s)
            }
        }
    }

    private fun pathTo(best: Int): List<GraphPoint> {
        val points = mutableListOf<GraphPoint>()
        var s = best
        while (0 <= s) {
            val point = s / GRID_DIRECTIONS
            points.add(grid.pointAt(point))
            val p = prev[s]
            if (0 > p) {
                val start = -1 - p
                points.add(grid.pointAt(start))
            }
            s = p
        }
        return points.reversed()
    }
}

/**
 * The lines [xs] by [ys] of a GRID [level] as a graph of grid points (numbered `i * ys.size + j`) and search states
 * (a grid point and a direction of arrival): which steps between neighbouring points are allowed (never through a cell,
 * a [blocked] box or out of the level's region) and what they cost (length, plus [NEAR_COST] for each [near] box crossed
 * and [AVOID_COST] for running along an [avoid] segment).
 */
private class GridLineGraph(
    private val xs: DoubleArray,
    private val ys: DoubleArray,
    private val level: GridEdgeRouter.Level,
    private val blocked: List<Rect>,
    private val near: List<Rect>,
    /** Segments of routes this one should not lie on: earlier routes between the same two cells. */
    private val avoid: List<Pair<GraphPoint, GraphPoint>>
) {
    private val nx = xs.size
    private val ny = ys.size

    /** The number of grid points. */
    val size = nx * ny

    private companion object {
        /** Cost of a step closer than half the margin to a port or port label, where no route keeps that clearance. */
        const val NEAR_COST = 10_000.0

        /** Cost of a step along a segment of a route between the same two cells, which would hide one of them. */
        const val AVOID_COST = 1_000.0
    }

    fun xi(x: Double) = xs.indexOfFirst { GRID_EPS > abs(it - x) }
    fun yi(y: Double) = ys.indexOfFirst { GRID_EPS > abs(it - y) }
    fun pointOf(i: Int, j: Int) = i * ny + j
    fun iOf(point: Int) = point / ny
    fun jOf(point: Int) = point % ny
    fun pointAt(point: Int) = GraphPoint(xs[point / ny], ys[point % ny])
    fun state(i: Int, j: Int, d: Int) = (i * ny + j) * GRID_DIRECTIONS + d

    fun canStep(i: Int, j: Int, d: Int): Boolean {
        val i2 = i + GRID_DX[d]
        val j2 = j + GRID_DY[d]
        return i2 in 0 until nx && j2 in 0 until ny && !blockedStep(GraphPoint(xs[i], ys[j]), GraphPoint(xs[i2], ys[j2]))
    }

    fun stepCost(i1: Int, j1: Int, i2: Int, j2: Int): Double {
        val a = GraphPoint(xs[i1], ys[j1])
        val b = GraphPoint(xs[i2], ys[j2])
        return abs(a.x - b.x) + abs(a.y - b.y) + NEAR_COST * near.count { it.crossedBy(a, b, GRID_EPS) } +
            AVOID_COST * avoid.count { (p, q) -> gridOverlap(a, b, p, q) }
    }

    /** The [dirs] an end at (i, j) can take a first step in; all four if none can. */
    fun usable(i: Int, j: Int, dirs: List<Int>) = dirs.filter { canStep(i, j, it) }.ifEmpty { (0 until GRID_DIRECTIONS).toList() }

    private fun blockedStep(a: GraphPoint, b: GraphPoint): Boolean {
        val mid = GraphPoint((a.x + b.x) / 2.0, (a.y + b.y) / 2.0)
        return !level.region.containsClosed(mid, GRID_EPS) ||
            level.cells.any { it.rect.containsStrict(mid.x, mid.y, GRID_EPS) } ||
            blocked.any { it.crossedBy(a, b, GRID_EPS) || it.containsStrict(mid.x, mid.y, GRID_EPS) }
    }
}

/** A min-heap of search states by cost, ties by state number (so the search is the same on every platform). */
private class StateHeap {
    private val costs = mutableListOf<Double>()
    private val states = mutableListOf<Int>()

    fun isNotEmpty() = costs.isNotEmpty()

    fun peekCost(): Double = costs[0]

    fun add(cost: Double, state: Int) {
        costs.add(cost)
        states.add(state)
        var i = costs.size - 1
        while (0 < i && less(i, (i - 1) / 2)) {
            swap(i, (i - 1) / 2)
            i = (i - 1) / 2
        }
    }

    fun poll(): Int {
        val top = states[0]
        val last = costs.size - 1
        swap(0, last)
        costs.removeAt(last)
        states.removeAt(last)
        var i = 0
        var smallest = smallestOf(i)
        while (smallest != i) {
            swap(i, smallest)
            i = smallest
            smallest = smallestOf(i)
        }
        return top
    }

    /** [i] or the child of [i] with the smallest cost. */
    private fun smallestOf(i: Int): Int {
        val l = 2 * i + 1
        val r = l + 1
        var smallest = i
        if (l < costs.size && less(l, smallest)) smallest = l
        if (r < costs.size && less(r, smallest)) smallest = r
        return smallest
    }

    private fun less(a: Int, b: Int) = costs[a] < costs[b] || (costs[a] == costs[b] && states[a] < states[b])

    private fun swap(a: Int, b: Int) {
        val c = costs[a]
        costs[a] = costs[b]
        costs[b] = c
        val s = states[a]
        states[a] = states[b]
        states[b] = s
    }
}
