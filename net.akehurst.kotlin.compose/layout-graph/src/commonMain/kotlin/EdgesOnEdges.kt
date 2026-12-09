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
import kotlin.math.cos
import kotlin.math.sin

/**
 * Where an end of an edge on an edge (see [GraphLayoutCompoundEdge]) attaches: to edge [edgeId], at [along] of its
 * route's length, which is [point] (in global coordinates).
 */
data class EdgeEndOnEdge(val edgeId: String, val along: Double, val point: GraphPoint)

/** The ends of an edge that are on other edges; null for an end on a node or port. */
data class EdgeEndsOnEdges(val source: EdgeEndOnEdge?, val target: EdgeEndOnEdge?)

/**
 * The side of a line through [point] at angle [directionRadians] that [other] is on: for a line more horizontal than
 * vertical, [BorderSide.TOP] or [BorderSide.BOTTOM], else [BorderSide.LEFT] or [BorderSide.RIGHT]. An edge on an edge
 * leaves the edge it is on from that side, at a right angle.
 */
internal fun sideFacing(directionRadians: Float, point: GraphPoint, other: GraphPoint): BorderSide =
    if (abs(cos(directionRadians)) >= abs(sin(directionRadians))) {
        if (other.y < point.y) BorderSide.TOP else BorderSide.BOTTOM
    } else {
        if (other.x < point.x) BorderSide.LEFT else BorderSide.RIGHT
    }
