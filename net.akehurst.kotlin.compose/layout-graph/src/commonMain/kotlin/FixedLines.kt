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

import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/** Where a fixed line meets a node: the side, the point, and the width across the line of the symbol drawn there (0 for none). */
internal data class FixedEnd(val side: BorderSide, val point: GraphPoint, val symbolWidth: Double)

/**
 * The horizontal and vertical segments of fixed lines, by the line they lie on, for finding quickly how far a
 * horizontal or vertical step runs along them.
 */
internal class FixedIndex private constructor(private val horizontalByY: Map<Long, List<DoubleArray>>, private val verticalByX: Map<Long, List<DoubleArray>>) {
    private val empty = horizontalByY.isEmpty() && verticalByX.isEmpty()

    /** How much of the horizontal or vertical step ([x1], [y1]) to ([x2], [y2]) lies on a fixed segment. */
    fun lengthAlong(x1: Double, y1: Double, x2: Double, y2: Double): Double {
        val horizontal = y1 == y2
        val spans = when {
            empty -> null
            horizontal -> horizontalByY[key(y1)]
            else -> verticalByX[key(x1)]
        }
        val lo = if (horizontal) min(x1, x2) else min(y1, y2)
        val hi = if (horizontal) max(x1, x2) else max(y1, y2)
        return spans?.sumOf { max(0.0, min(hi, it[1]) - max(lo, it[0])) } ?: 0.0
    }

    companion object {
        /** No fixed lines. */
        val NONE = FixedIndex(emptyMap(), emptyMap())

        /** Keys a coordinate to a thousandth of a dp, so equal coordinates computed apart still meet. */
        private const val KEY_SCALE = 1000.0

        private fun key(v: Double): Long = round(v * KEY_SCALE).toLong()

        /** The index of [segments]. */
        fun of(segments: List<Pair<GraphPoint, GraphPoint>>): FixedIndex {
            if (segments.isEmpty()) return NONE
            val h = mutableMapOf<Long, MutableList<DoubleArray>>()
            val v = mutableMapOf<Long, MutableList<DoubleArray>>()
            segments.forEach { (a, b) ->
                when {
                    a.y == b.y && a.x != b.x -> h.getOrPut(key(a.y)) { mutableListOf() }.add(doubleArrayOf(min(a.x, b.x), max(a.x, b.x)))
                    a.x == b.x && a.y != b.y -> v.getOrPut(key(a.x)) { mutableListOf() }.add(doubleArrayOf(min(a.y, b.y), max(a.y, b.y)))
                }
            }
            return FixedIndex(h, v)
        }
    }
}

/**
 * Lines drawn already, that [OrthogonalEdgeRouter] keeps its routes clear of: for example the buses and trunks of
 * [BusEdgeRouter].
 */
internal class FixedLines(
    /** The horizontal and vertical segments of the lines. */
    val segments: List<Pair<GraphPoint, GraphPoint>>,
    /** Where the lines meet node sides, by node id. */
    val endsByNodeId: Map<String, List<FixedEnd>>
) {
    companion object {
        /** No fixed lines. */
        val NONE = FixedLines(emptyList(), emptyMap())
    }
}
