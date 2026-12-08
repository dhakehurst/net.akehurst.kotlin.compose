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

/**
 * Prefix of the ids the engine gives port labels when it passes them to the edge routers as obstacles.
 * It starts with a control character, so it cannot clash with the id of a node.
 */
internal const val PORT_LABEL_ROUTER_ID_PREFIX = "\u0001portLabel:"

/** Extra room so a route along a port's centre line is clearly outside the obstacle of a label beside it. */
private const val LABEL_CLEARANCE_SLACK = 0.5

/** Samples taken along a label to find where a non-rectangular outline is. */
private const val OUTLINE_SAMPLES = 8

/**
 * The gaps along the border around the label of a port that is [portAlong] long along its owner's side:
 * [near] between the port (with its own ports) and the label, and [far] beyond the label.
 *
 * Both are wide enough that the routers' obstacle for the label (inflated by [routerMargin]) leaves the centre
 * line of the port, and of the next port beyond the label, free, so their edges can leave them straight.
 */
internal data class PortLabelGaps(val near: Double, val far: Double) {
    val total get() = near + far

    companion object {
        fun of(portAlong: Double, minimumGap: Double, routerMargin: Double): PortLabelGaps {
            val clearance = routerMargin + LABEL_CLEARANCE_SLACK
            return PortLabelGaps(near = max(minimumGap, clearance - portAlong / 2.0), far = max(minimumGap, clearance))
        }
    }
}

/**
 * Where the label of a port goes along its owner's side: [before] is the side of the port with smaller
 * coordinates (left of a top or bottom port, above a left or right port).
 *
 * The label goes where fewer of the port's edges head ([endsAlong]: where the other ends of its edges are along
 * the side, [portCentre]: where the port is), and away from an end of the port that has ports of its own
 * ([portsBefore], [portsAfter]). On a tie it goes after the port.
 */
internal fun labelBeforePort(endsAlong: List<Double>, portCentre: Double, portsBefore: Boolean, portsAfter: Boolean): Boolean {
    val eps = 1e-6
    val nestedWeight = endsAlong.size + 1
    val before = endsAlong.count { portCentre - eps > it } + (if (portsBefore) nestedWeight else 0)
    val after = endsAlong.count { portCentre + eps < it } + (if (portsAfter) nestedWeight else 0)
    return before < after
}

/**
 * The bounds of a label of [labelSize] beside a port, outside or inside its host.
 *
 * [start] is where the label starts along the side. [borderAt] gives where the host's outline is at a point
 * along the side (a y for top and bottom, an x for left and right); for a rectangle it is the box side. An
 * outside label stays outside the outline along its whole length, an inside one inside it.
 */
internal fun portLabelBounds(
    side: BorderSide,
    placement: PortLabelPlacement,
    labelSize: GraphSize,
    start: Double,
    borderAt: (Double) -> Double,
): CompoundRect {
    val horizontal = BorderSide.TOP == side || BorderSide.BOTTOM == side
    val along = if (horizontal) labelSize.width else labelSize.height
    val depth = if (horizontal) labelSize.height else labelSize.width
    val samples = (0..OUTLINE_SAMPLES).map { borderAt(start + along * it / OUTLINE_SAMPLES) }
    // Top and left: outside is towards smaller coordinates.
    val outwardIsNegative = BorderSide.TOP == side || BorderSide.LEFT == side
    val outside = PortLabelPlacement.OUTSIDE == placement
    val line = if (outwardIsNegative == outside) samples.min() else samples.max()
    // The label's extent across the side: from the line outwards or inwards.
    val (lo, hi) = if (outwardIsNegative == outside) (line - depth) to line else line to (line + depth)
    return if (horizontal) CompoundRect(start, lo, start + along, hi) else CompoundRect(lo, start, hi, start + along)
}

/** Whether two rectangles overlap by more than [eps]. */
internal fun CompoundRect.overlaps(other: CompoundRect, eps: Double = 1e-6): Boolean =
    min(right, other.right) - max(left, other.left) > eps && min(bottom, other.bottom) - max(top, other.top) > eps
