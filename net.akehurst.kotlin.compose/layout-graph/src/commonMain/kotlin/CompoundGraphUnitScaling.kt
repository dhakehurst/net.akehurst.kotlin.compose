package net.akehurst.kotlin.compose.layout.graph

import androidx.compose.runtime.*

internal fun ContainerChildHostMetrics.scaledBy(f: Double) = ContainerChildHostMetrics(
    originX = originX * f,
    originY = originY * f,
    insetRight = insetRight * f,
    insetBottom = insetBottom * f
)

internal fun ContainerChildHostMetrics.roundedToWholeDp() = ContainerChildHostMetrics(
    originX = kotlin.math.round(originX),
    originY = kotlin.math.round(originY),
    insetRight = kotlin.math.round(insetRight),
    insetBottom = kotlin.math.round(insetBottom)
)

/** Rounds up to a whole dp, ignoring floating-point noise (100.0000001 stays 100). */
internal fun ceilDp(v: Double): Double = kotlin.math.ceil(v - 1e-6)

/** [v] rounded down to a whole dp, ignoring floating-point noise just below a whole number (see [ceilDp]). */
internal fun floorDp(v: Double): Double = kotlin.math.floor(v + 1e-6)

internal fun CompoundRect.scaledBy(f: Double) = CompoundRect(left * f, top * f, right * f, bottom * f)

internal fun GraphPoint.scaledBy(f: Double) = GraphPoint(x * f, y * f)

/** Every length and position in the result multiplied by [f]; ids and structure unchanged. */
internal fun CompoundLayoutResult.scaledBy(f: Double): CompoundLayoutResult = copy(
    localBounds = localBounds.scaledBy(f),
    globalBounds = globalBounds.scaledBy(f),
    localNodePositions = localNodePositions.mapValues { (_, p) -> p.scaledBy(f) },
    globalNodePositions = globalNodePositions.mapValues { (_, p) -> p.scaledBy(f) },
    childResults = childResults.mapValues { (_, r) -> r.scaledBy(f) },
    nodeLayoutsById = nodeLayoutsById.mapValues { (_, n) ->
        n.copy(
            localX = n.localX * f, localY = n.localY * f,
            globalX = n.globalX * f, globalY = n.globalY * f,
            width = n.width * f, height = n.height * f
        )
    },
    graphLayoutsById = graphLayoutsById.mapValues { (_, g) ->
        g.copy(
            localOffsetX = g.localOffsetX * f, localOffsetY = g.localOffsetY * f,
            globalOffsetX = g.globalOffsetX * f, globalOffsetY = g.globalOffsetY * f,
            contentWidth = g.contentWidth * f, contentHeight = g.contentHeight * f,
            centringX = g.centringX * f, shiftY = g.shiftY * f
        )
    },
    edgeRoutesByEdgeId = edgeRoutesByEdgeId.mapValues { (_, route) -> route.map { it.scaledBy(f) } },
    portLabelBoundsById = portLabelBoundsById.mapValues { (_, r) -> r.scaledBy(f) },
    edgeEndAnchorsByEdgeId = edgeEndAnchorsByEdgeId.mapValues { (_, a) ->
        EdgeEndAnchors(a.source?.let { it.copy(point = it.point.scaledBy(f)) }, a.target?.let { it.copy(point = it.point.scaledBy(f)) })
    },
    edgeEndsOnEdgesByEdgeId = edgeEndsOnEdgesByEdgeId.mapValues { (_, e) ->
        EdgeEndsOnEdges(e.source?.let { it.copy(point = it.point.scaledBy(f)) }, e.target?.let { it.copy(point = it.point.scaledBy(f)) })
    },
    edgeAreaByEdgeId = edgeAreaByEdgeId.mapValues { (_, r) -> r.scaledBy(f) }
)
