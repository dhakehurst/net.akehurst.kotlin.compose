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

private const val EPS = 1e-6

/**
 * Positions for edge ends at [alongs] (in order along their side, with [gaps] between neighbours) as
 * [spreadKeepingOrder] gives them, where the [fixed] ends keep their places and the ends between two of them (or
 * between one and [lo] or [hi]) are spread in the room between.
 */
internal fun spreadAroundFixed(alongs: List<Double>, fixed: List<Boolean>, gaps: List<Double>, lo: Double, hi: Double): List<Double> {
    val pins = alongs.indices.filter { fixed[it] }
    if (pins.isEmpty()) return spreadKeepingOrder(alongs, gaps, lo, hi)
    val result = alongs.toMutableList()
    // Runs of movable ends: before the first pin, between pins, after the last.
    (listOf(-1) + pins).zip(pins + alongs.size).filter { (a, b) -> a + 1 < b }.forEach { (a, b) ->
        val run = (a + 1) until b
        val runLo = if (0 > a) lo else alongs[a] + gaps[a]
        val runHi = if (alongs.size == b) hi else alongs[b] - gaps[b - 1]
        if (runLo <= runHi) {
            spreadKeepingOrder(run.map { alongs[it] }, run.toList().dropLast(1).map { gaps[it] }, runLo, runHi)
                .forEachIndexed { i, v -> result[run.first + i] = v }
        }
    }
    return result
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
