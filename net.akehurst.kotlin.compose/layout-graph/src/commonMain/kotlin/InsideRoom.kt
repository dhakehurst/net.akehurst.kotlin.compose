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

/** Overhangs (dp) up to this are not worth growing a node for. */
private const val OVERHANG_EPS = 1e-6

/** The smallest width fraction used, so a node grows by at most 1 / this times its overhang (where its outline is very narrow). */
private const val MIN_WIDTH_FRACTION = 0.25

/**
 * The size each node (not an expanded container) or port must have so that its ports and their labels that reach
 * in from one side stay within its box on the far side, given where [result] placed them.
 *
 * The node sizes in the layout already make room for what reaches in from each side as if the outline were its
 * box. On a curved or slanted outline a port, or a label inside, is placed in from the box, where the outline is,
 * so it can still come out of the far side. The node then grows across by its overhang, divided by how wide the
 * outline is at the port compared with the box (the outline grows by only that much there). Only nodes that need to
 * grow are in the result.
 */
internal fun sizesToHoldInsideItems(result: CompoundLayoutResult, outlineById: Map<String, NodeOutline>): Map<String, GraphSize> {
    val layouts = result.nodeLayoutsById
    val growthById = mutableMapOf<String, Pair<Double, Double>>()
    layouts.values.forEach { port ->
        val hostId = port.borderHostId ?: return@forEach
        val side = port.borderSide ?: return@forEach
        val host = layouts[hostId] ?: return@forEach
        if (hostId in result.graphLayoutsById) return@forEach
        val rects = listOfNotNull(
            CompoundRect(port.globalX, port.globalY, port.globalX + port.width, port.globalY + port.height),
            result.portLabelBoundsById[port.nodeId]
        )
        rects.forEach { r ->
            val overhang = farSideOverhang(host, side, r)
            if (OVERHANG_EPS < overhang) {
                val fraction = widthFractionAt(host, side, r, outlineById[hostId] ?: NodeOutline.Rectangle)
                val grow = overhang / max(MIN_WIDTH_FRACTION, fraction)
                val (gw, gh) = growthById[hostId] ?: (0.0 to 0.0)
                growthById[hostId] = if (BorderSide.LEFT == side || BorderSide.RIGHT == side) max(gw, grow) to gh else gw to max(gh, grow)
            }
        }
    }
    return growthById.mapValues { (id, g) ->
        val host = layouts.getValue(id)
        GraphSize(host.width + g.first, host.height + g.second)
    }
}

/** How far [r], reaching in from [side] of [host], comes out of the host's box on the far side. */
private fun farSideOverhang(host: CompoundNodeLayout, side: BorderSide, r: CompoundRect): Double = when (side) {
    BorderSide.RIGHT -> host.globalX - r.left
    BorderSide.LEFT -> r.right - (host.globalX + host.width)
    BorderSide.BOTTOM -> host.globalY - r.top
    BorderSide.TOP -> r.bottom - (host.globalY + host.height)
}

/** The narrowest width of [outline] across [host], along the part of [side] that [r] covers, as a fraction of the box. */
private fun widthFractionAt(host: CompoundNodeLayout, side: BorderSide, r: CompoundRect, outline: NodeOutline): Double {
    val box = OutlineBox(host.globalX, host.globalY, host.width, host.height)
    val horizontal = BorderSide.TOP == side || BorderSide.BOTTOM == side
    val (from, to) = if (horizontal) r.left to r.right else r.top to r.bottom
    val (near, far) = if (horizontal) BorderSide.TOP to BorderSide.BOTTOM else BorderSide.LEFT to BorderSide.RIGHT
    val boxWidth = if (horizontal) host.height else host.width
    return listOf(from, (from + to) / 2.0, to).minOf { a ->
        val p = outline.pointOnSide(box, near, a)
        val q = outline.pointOnSide(box, far, a)
        if (null == p || null == q || 0.0 >= boxWidth) 0.0 else ((if (horizontal) q.y - p.y else q.x - p.x) / boxWidth)
    }
}
