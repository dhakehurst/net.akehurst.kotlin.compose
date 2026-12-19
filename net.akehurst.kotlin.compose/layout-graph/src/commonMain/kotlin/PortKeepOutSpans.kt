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

private const val SPAN_EPSILON = 1e-6

/**
 * The parts of [side] of a node where its ports may not go, because of the node's port keep-out boxes [boxes]
 * (see [portKeepOut]): sorted, merged, measured along the side from the node's top left corner, in the units of the
 * boxes. The node's box is [width] by [height], with its top left at (0, 0).
 *
 * A box blocks the part of a side beside it when it comes nearer to that side than [reach] (how far the ports on the
 * side reach into the node, plus a gap), so a port there would cover it. A box that covers the whole of a side does
 * not block that side: the ports on it must go somewhere. A box covers the whole side when it leaves no more than
 * [endRoom] free at each end of it ([sideLength] long), for example when that is too short for any port.
 */
internal fun portKeepOutSpans(
    boxes: List<CompoundRect>,
    side: BorderSide,
    width: Double,
    height: Double,
    reach: Double,
    sideLength: Double,
    endRoom: Double = 0.0
): List<SideSpan> = mergedSpans(boxes.mapNotNull { box -> blockedSpan(box, side, width, height, reach, sideLength, endRoom) })

/** The part of [side] that [box] blocks (see [portKeepOutSpans]), or null. */
private fun blockedSpan(box: CompoundRect, side: BorderSide, width: Double, height: Double, reach: Double, sideLength: Double, endRoom: Double): SideSpan? {
    val distance = when (side) {
        BorderSide.TOP -> box.top
        BorderSide.BOTTOM -> height - box.bottom
        BorderSide.LEFT -> box.left
        BorderSide.RIGHT -> width - box.right
    }
    val horizontal = BorderSide.TOP == side || BorderSide.BOTTOM == side
    val start = max(0.0, if (horizontal) box.left else box.top)
    val end = if (horizontal) box.right else box.bottom
    val coversWholeSide = endRoom + SPAN_EPSILON >= start && sideLength - endRoom - SPAN_EPSILON <= end
    return if (reach <= distance || SPAN_EPSILON >= end - start || coversWholeSide) null else SideSpan(start, end)
}

/** [spans] sorted by start, with overlapping ones joined. */
private fun mergedSpans(spans: List<SideSpan>): List<SideSpan> {
    val merged = mutableListOf<SideSpan>()
    spans.sortedBy { it.start }.forEach { span ->
        val last = merged.lastOrNull()
        if (null != last && span.start <= last.end) merged[merged.lastIndex] = SideSpan(last.start, max(last.end, span.end)) else merged.add(span)
    }
    return merged
}

/**
 * Where the ports on one side of a node start along it: each as near its [wanted] start as it can be, in order,
 * [gap] apart, between [lo] and [hi], and at least [gap] clear of each of [blocked] (sorted, not overlapping, in the
 * same units). A port whose wanted place is in a blocked span goes to the nearer free place on either side of it.
 * When there is not enough room the order is kept from [lo] on, and ports may go past [hi].
 */
internal fun spreadAlongSide(
    wanted: List<Double>,
    lengths: List<Double>,
    lo: Double,
    hi: Double,
    gap: Double,
    blocked: List<SideSpan> = emptyList()
): DoubleArray {
    val clear = BlockedSpans(blocked, gap)
    val starts = DoubleArray(wanted.size)
    fun lowerBound(i: Int) = if (0 == i) lo else starts[i - 1] + lengths[i - 1] + gap
    wanted.indices.forEach { i ->
        val lower = lowerBound(i)
        starts[i] = clear.forwards(max(lower, wanted[i]), lengths[i], lower, wanted[i])
    }
    for (i in wanted.indices.reversed()) {
        val limit = if (i == wanted.lastIndex) hi else starts[i + 1] - gap
        val s = min(starts[i], limit - lengths[i])
        starts[i] = if (s < starts[i]) clear.backwards(s, lengths[i]) else s
    }
    wanted.indices.forEach { i ->
        // When there is not enough room (e.g. before the host was enlarged), keep the order from the start.
        starts[i] = clear.after(max(starts[i], lowerBound(i)), lengths[i])
    }
    return starts
}

/** Moves an item along a side clear of [spans] (sorted, not overlapping), by at least [gap]. */
private class BlockedSpans(private val spans: List<SideSpan>, private val gap: Double) {

    private fun overlaps(start: Double, length: Double, span: SideSpan) = start < span.end + gap && start + length > span.start - gap

    /**
     * Past every span the item would overlap; or before a span, when that is nearer the wanted place [want], clear of
     * every earlier span and not before [lower].
     */
    fun forwards(start: Double, length: Double, lower: Double, want: Double): Double {
        var s = start
        spans.forEachIndexed { k, span ->
            if (overlaps(s, length, span)) {
                val before = span.start - gap - length
                val after = span.end + gap
                val beforeFree = before >= lower && (0 until k).none { overlaps(before, length, spans[it]) }
                s = if (beforeFree && abs(before - want) < abs(after - want)) before else after
            }
        }
        return s
    }

    /** Before every span the item would overlap. */
    fun backwards(start: Double, length: Double): Double {
        var s = start
        spans.asReversed().forEach { span -> if (overlaps(s, length, span)) s = span.start - gap - length }
        return s
    }

    /** Past every span the item would overlap. */
    fun after(start: Double, length: Double): Double {
        var s = start
        spans.forEach { span -> if (overlaps(s, length, span)) s = span.end + gap }
        return s
    }
}
