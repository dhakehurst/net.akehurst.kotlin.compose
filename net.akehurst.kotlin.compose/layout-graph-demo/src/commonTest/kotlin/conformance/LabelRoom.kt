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

import net.akehurst.kotlin.compose.layout.graph.CompoundLayoutResult
import net.akehurst.kotlin.compose.layout.graph.PlacedEdgeLabel

/** Overlaps of less than this, in dp, are not counted: the view's label placement allows as much (touching labels). */
internal const val LABEL_TOLERANCE = 0.5

/**
 * A7 (formal spec part 3, section 4): the number of edge labels without room, on the layout the view drew and the
 * labels as it placed them. A label counts once when its rectangle, shrunk by [LABEL_TOLERANCE], meets a node, a port,
 * a port label, another label or a segment of another edge, or when it leaves the child area of the container that
 * holds its edge ([CompoundLayoutResult.edgeAreaByEdgeId]). A node is a leaf or collapsed container by its box, and
 * an expanded container by its header (the part above its child area), as the view places labels.
 */
internal fun a7LabelOverlaps(layout: CompoundLayoutResult, labels: List<PlacedEdgeLabel>): Int {
    val obstacles = layout.nodeLayoutsById.values.sortedBy { it.nodeId }.mapNotNull { n ->
        val childArea = if (n.isContainer && null == n.borderHostId) layout.graphLayoutsById[n.nodeId] else null
        val bottom = childArea?.globalOffsetY ?: (n.globalY + n.height)
        if (bottom <= n.globalY) null else Box(n.globalX, n.globalY, n.globalX + n.width, bottom)
    } + layout.portLabelBoundsById.values.map { Box(it.left, it.top, it.right, it.bottom) }
    val boxes = labels.map { Box(it.bounds.left, it.bounds.top, it.bounds.right, it.bounds.bottom) }
    return labels.indices.count { i ->
        val box = boxes[i].grown(-LABEL_TOLERANCE)
        val otherSegments = layout.edgeRoutesByEdgeId.filterKeys { it != labels[i].edgeId }.values.flatMap { segmentsOf(it) }
        // A label outside the child area of the container holding its edge covers that container's border.
        val outsideArea = layout.edgeAreaByEdgeId[labels[i].edgeId]?.let { a ->
            box.left < a.left || box.top < a.top || box.right > a.right || box.bottom > a.bottom
        } ?: false
        outsideArea || obstacles.any { it.interiorsMeet(box) } ||
            boxes.indices.any { j -> i != j && boxes[j].interiorsMeet(box) } ||
            otherSegments.any { meetsInterior(it, box) }
    }
}
