package net.akehurst.kotlin.compose.layout.graph

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.absoluteValue

internal fun nodeBoundsInLayer(
    graphLayerCoordinates: LayoutCoordinates?,
    nodeCoordinates: LayoutCoordinates?
): Rect? {
    if (graphLayerCoordinates == null || nodeCoordinates == null) {
        return null
    }
    return graphLayerCoordinates.localBoundingBoxOf(nodeCoordinates, clipBounds = false)
}

/** Default for [CompoundGraphLayoutOptions.directEdgeEndGap]. */
val DEFAULT_DIRECT_EDGE_END_GAP: Dp = 2.dp

/**
 * Moves the first point of [route] towards the second, and the last point towards the one before it,
 * by [gap] each, so the route stops short of the nodes at its ends. [atStart] and [atEnd] false leave that end
 * where it is (an end on another edge touches it).
 * An end segment is shortened by at most a third of its length, so short segments keep their direction.
 */
internal fun withEndGaps(route: List<GraphPoint>, gap: Double, atStart: Boolean = true, atEnd: Boolean = true): List<GraphPoint> {
    if (route.size < 2 || gap <= 0.0) return route
    fun moveToward(from: GraphPoint, to: GraphPoint): GraphPoint {
        val dx = to.x - from.x
        val dy = to.y - from.y
        val length = kotlin.math.sqrt(dx * dx + dy * dy)
        if (length < 1e-9) return from
        val d = minOf(gap, length / 3.0)
        return GraphPoint(from.x + dx / length * d, from.y + dy / length * d)
    }
    val result = route.toMutableList()
    if (atStart) result[0] = moveToward(route[0], route[1])
    if (atEnd) result[result.lastIndex] = moveToward(route[route.lastIndex], route[route.lastIndex - 1])
    return result
}

/**
 * Moves each end of an edge on an edge (see [GraphLayoutCompoundEdge]) to its place along the edge it is on, as that
 * edge is in [routes] (for example after its ends were moved to the drawn nodes): edges on edges after the edges they
 * are on. Returns the ends with their new points. [routes] is changed in place; [adjust] can then change the route
 * of each edge on an edge, for example to move an end at a node to the drawn node, before edges on it are placed.
 */
internal fun placeEndsOnDrawnEdges(
    routes: MutableMap<String, List<GraphPoint>>,
    endsOnEdges: Map<String, EdgeEndsOnEdges>,
    /** Called with each edge on an edge once its ends on edges are placed; its result replaces the route. */
    adjust: (String, List<GraphPoint>) -> List<GraphPoint> = { _, route -> route }
): Map<String, EdgeEndsOnEdges> {
    val placed = endsOnEdges.toMutableMap()
    val toPlace = endsOnEdges.keys.filter { it in routes }.sorted().toMutableList()
    var progress = true
    while (progress && toPlace.isNotEmpty()) {
        progress = false
        toPlace.toList().forEach { id ->
            val ends = endsOnEdges.getValue(id)
            val hosts = listOfNotNull(ends.source?.edgeId, ends.target?.edgeId)
            if (hosts.none { it in toPlace && it != id }) {
                toPlace.remove(id)
                progress = true
                placed[id] = placeEndsOnDrawnEdge(id, ends, routes, adjust)
            }
        }
    }
    return placed
}

/** [placeEndsOnDrawnEdges] for one edge on an edge, [id], whose ends are [ends]. */
private fun placeEndsOnDrawnEdge(
    id: String,
    ends: EdgeEndsOnEdges,
    routes: MutableMap<String, List<GraphPoint>>,
    adjust: (String, List<GraphPoint>) -> List<GraphPoint>
): EdgeEndsOnEdges {
    fun moved(end: EdgeEndOnEdge?): EdgeEndOnEdge? {
        val host = end?.let { routes[it.edgeId] }?.takeIf { 2 <= it.size }
        return if (null == host) end else end.copy(point = pointAlongRoute(host, end.along * routeLength(host)).first)
    }
    val source = moved(ends.source)
    val target = moved(ends.target)
    val route = routes.getValue(id).toMutableList()
    if (2 <= route.size) {
        source?.let { route[0] = it.point }
        target?.let { route[route.lastIndex] = it.point }
        routes[id] = adjust(id, route)
    }
    return EdgeEndsOnEdges(source, target)
}

/**
 * Finds the point where a ray from [center] (which is inside the rectangle) exits
 * the rectangle, going in the direction of [toward].
 *
 * Returns [center] if no exit is found (degenerate case).
 */
internal fun rectExitPoint(
    center: GraphPoint,
    toward: GraphPoint,
    rectLeft: Double,
    rectTop: Double,
    rectRight: Double,
    rectBottom: Double
): GraphPoint {
    val dx = toward.x - center.x
    val dy = toward.y - center.y
    if (dx.absoluteValue < 1e-9 && dy.absoluteValue < 1e-9) return center

    var tExit = Double.MAX_VALUE

    // For each boundary side, find t where the ray crosses it (must be positive = forward)
    if (dx.absoluteValue > 1e-9) {
        val t = if (dx > 0) (rectRight - center.x) / dx else (rectLeft - center.x) / dx
        if (t > 0) tExit = minOf(tExit, t)
    }
    if (dy.absoluteValue > 1e-9) {
        val t = if (dy > 0) (rectBottom - center.y) / dy else (rectTop - center.y) / dy
        if (t > 0) tExit = minOf(tExit, t)
    }

    if (tExit == Double.MAX_VALUE) return center
    return GraphPoint(center.x + tExit * dx, center.y + tExit * dy)
}

/**
 * Where the line from [center] toward [toward] crosses [outline] in [box], coming from [toward]; null for a
 * rectangle (or no outline), or when [toward] is inside the outline. [box] is in pixels.
 */
private fun DrawScope.outlineExitPoint(outline: NodeOutline?, center: GraphPoint, toward: GraphPoint, box: OutlineBox): GraphPoint? {
    val hit = outline?.takeIf { NodeOutline.Rectangle != it }?.firstHit(box, toward, center, density.toDouble())
    return hit?.takeIf { !samePoint(it, toward) }
}

private const val SAME_POINT_EPS = 1e-6

private fun samePoint(a: GraphPoint, b: GraphPoint) = SAME_POINT_EPS > (a.x - b.x).absoluteValue && SAME_POINT_EPS > (a.y - b.y).absoluteValue

internal fun drawEdgeSymbol(
    symbol: GraphLayoutEdgeSymbol,
    anchor: EdgeAnchor,
    globalToViewportOffsetX: Double,
    globalToViewportOffsetY: Double,
    /** Pixels per dp: the symbol's points and stroke width are in dp. */
    scale: Float,
    drawPathOnCanvas: (Path, Color?, Stroke?) -> Unit
) {
    if (symbol.pathPoints.isEmpty()) return

    val cosTheta = cos(anchor.angleRadians)
    val sinTheta = sin(anchor.angleRadians)
    val anchorX = (anchor.point.x + globalToViewportOffsetX).toFloat()
    val anchorY = (anchor.point.y + globalToViewportOffsetY).toFloat()
    val transformedPath = Path().apply {
        symbol.pathPoints.forEachIndexed { index, point ->
            val x = anchorX + (point.x * scale * cosTheta) - (point.y * scale * sinTheta)
            val y = anchorY + (point.x * scale * sinTheta) + (point.y * scale * cosTheta)
            if (index == 0) moveTo(x, y) else lineTo(x, y)
        }
        if (symbol.isClosed) close()
    }

    if (symbol.isClosed && symbol.fillColor.alpha > 0f) {
        drawPathOnCanvas(transformedPath, symbol.fillColor, null)
    }
    if (symbol.strokeWidth > 0f && symbol.strokeColor.alpha > 0f) {
        drawPathOnCanvas(transformedPath, symbol.strokeColor, Stroke(width = symbol.strokeWidth * scale))
    }
}

/** Radius of a bus junction dot, in line widths. */
private const val JUNCTION_DOT_RADIUS_FACTOR = 2f

/** How much wider, in dp, the highlight halo under an edge is than its line. */
private const val EDGE_HIGHLIGHT_EXTRA_WIDTH = 6f

/**
 * Draws the edge lines and their end symbols, the tessellation dividers and the debug overlays.
 * Route points are in layout global space; adding [globalToViewportOffsetX]/[globalToViewportOffsetY]
 * gives canvas space.
 */
internal fun DrawScope.drawGraphEdges(
    state: GraphLayoutCompoundGraphState,
    layoutResult: CompoundLayoutResult,
    sortedEdgeIds: List<String>,
    edgeContentById: Map<String, GraphLayoutEdgeContent>,
    edgeAlpha: Map<String, Float>,
    hiddenBusSymbolEnds: Map<String, Boolean>,
    nodeCoordinatesById: Map<String, LayoutCoordinates>,
    graphLayerCoordinates: LayoutCoordinates?,
    tessellationDividers: List<Pair<GraphPoint, GraphPoint>>,
    contentOrigins: List<GraphPoint>,
    globalToViewportOffsetX: Double,
    globalToViewportOffsetY: Double,
    directEdgeEndGap: Dp,
    colors: CompoundGraphLayoutColors,
    /** Outlines of the nodes and ports that are not rectangles, by id. */
    outlineById: Map<String, NodeOutline> = emptyMap(),
    /** The edge to draw a [CompoundGraphLayoutColors.edgeHighlight] halo under, if any. */
    highlightedEdgeId: String? = null,
    /** How crossings of edge lines are marked; see [CompoundGraphLayoutOptions.lineCrossings]. */
    lineCrossings: LineCrossingStyle = LineCrossingStyle.NONE,
    /** Half width and height of a hop; see [CompoundGraphLayoutOptions.lineCrossingSize]. */
    lineCrossingSize: Dp = DEFAULT_LINE_CROSSING_SIZE,
    /** Whether bus junctions get a dot; see [CompoundGraphLayoutOptions.junctionDots]. */
    junctionDots: Boolean = false,
    /** Keeps the hops and junctions of the last drawn routes, so panning and zooming do not compute them again. */
    crossingCache: LineCrossingCache = LineCrossingCache(),
) {
    // Draw tessellation separators once per tessellated graph to avoid doubled region borders.
    tessellationDividers.forEach { (start, end) ->
        drawLine(
            color = colors.tessellationBorder,
            start = Offset((start.x + globalToViewportOffsetX).toFloat(), (start.y + globalToViewportOffsetY).toFloat()),
            end = Offset((end.x + globalToViewportOffsetX).toFloat(), (end.y + globalToViewportOffsetY).toFloat()),
            strokeWidth = 1.5.dp.toPx()
        )
    }

    // The routes as drawn: DIRECT ends moved to the drawn nodes, then ends on edges put on the drawn edges.
    val clippedRoutes = mutableMapOf<String, List<GraphPoint>>()
    sortedEdgeIds.forEach { edgeId ->
        val route = layoutResult.edgeRoutesByEdgeId[edgeId] ?: return@forEach

        // Get the actual rendered node positions to properly attach edge endpoints
        val endpoints = layoutResult.edgeEndpointsByEdgeId[edgeId]
        // Orthogonal routes already end on the node borders; moving their end points
        // to the rendered bounds would add diagonal segments.
        val onEdges = layoutResult.edgeEndsOnEdgesByEdgeId[edgeId]
        val clippedRoute = if (state.routing == EdgeRouting.DIRECT && endpoints != null && graphLayerCoordinates != null) {
            val (sourceNodeId, targetNodeId) = endpoints
            val sourceCoords = nodeCoordinatesById[sourceNodeId]
            val targetCoords = nodeCoordinatesById[targetNodeId]

            if (null != onEdges || sourceNodeId == targetNodeId) {
                // An edge on an edge: its ends are placed below, after the edges it is on. A self loop keeps its shape.
                route
            } else if (sourceCoords != null && targetCoords != null) {
                // nodeBoundsInLayer returns bounds in canvas/viewport space.
                // Route points are in layout global space.
                // viewport = global + globalToViewportOffset  =>  global = viewport - globalToViewportOffset
                val sourceBoundsViewport = nodeBoundsInLayer(graphLayerCoordinates, sourceCoords)
                val targetBoundsViewport = nodeBoundsInLayer(graphLayerCoordinates, targetCoords)

                when {
                    sourceBoundsViewport == null || targetBoundsViewport == null -> route
                    route.size < 2 -> route
                    else -> {
                        // Convert measured viewport bounds to layout global space so they
                        // are in the same coordinate space as the stored route points.
                        val srcLeft = sourceBoundsViewport.left - globalToViewportOffsetX
                        val srcTop = sourceBoundsViewport.top - globalToViewportOffsetY
                        val srcRight = sourceBoundsViewport.right - globalToViewportOffsetX
                        val srcBottom = sourceBoundsViewport.bottom - globalToViewportOffsetY

                        val dstLeft = targetBoundsViewport.left - globalToViewportOffsetX
                        val dstTop = targetBoundsViewport.top - globalToViewportOffsetY
                        val dstRight = targetBoundsViewport.right - globalToViewportOffsetX
                        val dstBottom = targetBoundsViewport.bottom - globalToViewportOffsetY

                        // Use the actual measured node centers as the origin of each endpoint ray.
                        // This ensures the edge exits/enters the correct boundary regardless of
                        // any difference between layout-predicted and Compose-rendered positions.
                        val srcCenter = GraphPoint((srcLeft + srcRight) / 2.0, (srcTop + srcBottom) / 2.0)
                        val dstCenter = GraphPoint((dstLeft + dstRight) / 2.0, (dstTop + dstBottom) / 2.0)

                        // Ends at a node that limits its sides stay where the layout put them.
                        val anchors = layoutResult.edgeEndAnchorsByEdgeId[edgeId]
                        // Direction for start: from source center toward first waypoint (or target)
                        val startToward = when {
                            route.size > 2 -> route[1]
                            null != anchors?.target -> route.last()
                            else -> dstCenter
                        }
                        // Direction for end: from target center toward last waypoint (or source)
                        val endToward = when {
                            route.size > 2 -> route[route.size - 2]
                            null != anchors?.source -> route.first()
                            else -> srcCenter
                        }

                        val adjustedStart = anchors?.source?.let { route.first() } ?: outlineExitPoint(
                            outlineById[sourceNodeId], srcCenter, startToward, OutlineBox(srcLeft, srcTop, srcRight - srcLeft, srcBottom - srcTop)
                        ) ?: rectExitPoint(
                            center = srcCenter, toward = startToward,
                            rectLeft = srcLeft, rectTop = srcTop,
                            rectRight = srcRight, rectBottom = srcBottom
                        )
                        val adjustedEnd = anchors?.target?.let { route.last() } ?: outlineExitPoint(
                            outlineById[targetNodeId], dstCenter, endToward, OutlineBox(dstLeft, dstTop, dstRight - dstLeft, dstBottom - dstTop)
                        ) ?: rectExitPoint(
                            center = dstCenter, toward = endToward,
                            rectLeft = dstLeft, rectTop = dstTop,
                            rectRight = dstRight, rectBottom = dstBottom
                        )

                        // Preserve intermediate waypoints; only replace endpoints
                        when {
                            route.size == 2 -> listOf(adjustedStart, adjustedEnd)
                            else -> listOf(adjustedStart) + route.drop(1).dropLast(1) + listOf(adjustedEnd)
                        }
                    }
                }
            } else {
                route
            }
        } else {
            route
        }
        clippedRoutes[edgeId] = clippedRoute
    }
    // An end of an edge on an edge at a node goes to the drawn node's border, towards the route's next point.
    fun atDrawnNode(nodeId: String, toward: GraphPoint, layoutEnd: GraphPoint): GraphPoint {
        val b = nodeBoundsInLayer(graphLayerCoordinates, nodeCoordinatesById[nodeId]) ?: return layoutEnd
        val left = b.left - globalToViewportOffsetX
        val top = b.top - globalToViewportOffsetY
        val right = b.right - globalToViewportOffsetX
        val bottom = b.bottom - globalToViewportOffsetY
        val centre = GraphPoint((left + right) / 2.0, (top + bottom) / 2.0)
        return outlineExitPoint(outlineById[nodeId], centre, toward, OutlineBox(left, top, right - left, bottom - top))
            ?: rectExitPoint(center = centre, toward = toward, rectLeft = left, rectTop = top, rectRight = right, rectBottom = bottom)
    }
    placeEndsOnDrawnEdges(clippedRoutes, layoutResult.edgeEndsOnEdgesByEdgeId) { edgeId, route ->
        val ends = layoutResult.edgeEndsOnEdgesByEdgeId.getValue(edgeId)
        val endpoints = layoutResult.edgeEndpointsByEdgeId[edgeId]
        if (EdgeRouting.DIRECT != state.routing || null == endpoints || route.size < 2) {
            route
        } else {
            val result = route.toMutableList()
            if (null == ends.source) result[0] = atDrawnNode(endpoints.first, route[1], route[0])
            if (null == ends.target) result[result.lastIndex] = atDrawnNode(endpoints.second, route[route.lastIndex - 1], route.last())
            result
        }
    }

    val drawRoutes = sortedEdgeIds.mapNotNull { edgeId ->
        val clippedRoute = clippedRoutes[edgeId] ?: return@mapNotNull null
        val onEdges = layoutResult.edgeEndsOnEdgesByEdgeId[edgeId]
        edgeId to if (state.routing == EdgeRouting.DIRECT) {
            withEndGaps(clippedRoute, directEdgeEndGap.toPx().toDouble(), atStart = null == onEdges?.source, atEnd = null == onEdges?.target)
        } else {
            clippedRoute
        }
    }.toMap()
    val hopSize = lineCrossingSize.toPx()
    val crossings = crossingCache.marks(
        drawRoutes = drawRoutes,
        drawOrder = sortedEdgeIds,
        hopSize = if (LineCrossingStyle.NONE == lineCrossings) 0.0 else hopSize.toDouble(),
        endClearance = { edgeId ->
            val content = edgeContentById[edgeId]
            ((content?.startSymbol?.lengthAlong() ?: 0.0) * density) to ((content?.endSymbol?.lengthAlong() ?: 0.0) * density)
        },
        buses = if (junctionDots) layoutResult.edgeBuses.map { it.edgeIds } else emptyList(),
    )

    sortedEdgeIds.forEach { edgeId ->
        val drawRoute = drawRoutes[edgeId] ?: return@forEach

        val edgeContent = edgeContentById[edgeId]
        val edgeAlpha = edgeAlpha[edgeId] ?: 1f
        if (drawRoute.size >= 2) {
            val path = lineWithHops(
                points = drawRoute.map { Offset((it.x + globalToViewportOffsetX).toFloat(), (it.y + globalToViewportOffsetY).toFloat()) },
                hops = crossings.hopsByEdgeId[edgeId] ?: emptyList(),
                style = lineCrossings,
                hopSize = hopSize,
            )
            if (edgeId == highlightedEdgeId) {
                val halo = (edgeContent?.lineWidth ?: GraphLayoutEdgeContent.DEFAULT_LINE_WIDTH) + EDGE_HIGHLIGHT_EXTRA_WIDTH
                drawPath(path = path, color = colors.edgeHighlight, alpha = edgeAlpha, style = Stroke(width = halo.dp.toPx()))
            }
            drawPath(
                alpha = edgeAlpha,
                path = path,
                color = edgeContent?.lineColor ?: colors.edgeLine,
                style = Stroke(
                    width = (edgeContent?.lineWidth ?: GraphLayoutEdgeContent.DEFAULT_LINE_WIDTH).dp.toPx(),
                    pathEffect = edgeContent?.lineDash?.let { dash ->
                        PathEffect.dashPathEffect(FloatArray(dash.size) { dash[it].dp.toPx() }, phase = 0f)
                    }
                )
            )
        }

        // Draw debug endpoint circles if enabled
        if (state.showDebugOverlay.value && drawRoute.size >= 2) {
            // Draw circle at start endpoint
            val startX = (drawRoute[0].x + globalToViewportOffsetX).toFloat()
            val startY = (drawRoute[0].y + globalToViewportOffsetY).toFloat()
            drawCircle(color = colors.debugEdgeStart, radius = 4.dp.toPx(), center = Offset(startX, startY))
            // Draw circle at end endpoint
            val endX = (drawRoute[drawRoute.lastIndex].x + globalToViewportOffsetX).toFloat()
            val endY = (drawRoute[drawRoute.lastIndex].y + globalToViewportOffsetY).toFloat()
            drawCircle(color = colors.debugEdgeEnd, radius = 4.dp.toPx(), center = Offset(endX, endY))
        }

        if (edgeContent != null) {
            edgeContent.startSymbol?.takeIf { hiddenBusSymbolEnds[edgeId] != true }?.let { symbol ->
                drawEdgeSymbol(
                    symbol = symbol,
                    anchor = routeAnchor(drawRoute, EdgeContentPosition.START),
                    globalToViewportOffsetX = globalToViewportOffsetX,
                    globalToViewportOffsetY = globalToViewportOffsetY,
                    scale = density
                ) { path, color, stroke ->
                    if (stroke == null) {
                        drawPath(path = path, color = color ?: Color.Transparent, alpha = edgeAlpha)
                    } else {
                        drawPath(path = path, color = color ?: Color.Transparent, style = stroke, alpha = edgeAlpha)
                    }
                }
            }
            edgeContent.endSymbol?.takeIf { hiddenBusSymbolEnds[edgeId] != false }?.let { symbol ->
                drawEdgeSymbol(
                    symbol = symbol,
                    anchor = routeAnchor(drawRoute, EdgeContentPosition.END),
                    globalToViewportOffsetX = globalToViewportOffsetX,
                    globalToViewportOffsetY = globalToViewportOffsetY,
                    scale = density
                ) { path, color, stroke ->
                    if (stroke == null) {
                        drawPath(path = path, color = color ?: Color.Transparent, alpha = edgeAlpha)
                    } else {
                        drawPath(path = path, color = color ?: Color.Transparent, style = stroke, alpha = edgeAlpha)
                    }
                }
            }
        }
    }

    // Junction dots, over the bus lines, in the line colour of the bus's first edge.
    crossings.junctions.forEach { (point, edgeId) ->
        val edgeContent = edgeContentById[edgeId]
        drawCircle(
            color = edgeContent?.lineColor ?: colors.edgeLine,
            radius = (edgeContent?.lineWidth ?: GraphLayoutEdgeContent.DEFAULT_LINE_WIDTH).dp.toPx() * JUNCTION_DOT_RADIUS_FACTOR,
            center = Offset((point.x + globalToViewportOffsetX).toFloat(), (point.y + globalToViewportOffsetY).toFloat()),
            alpha = edgeAlpha[edgeId] ?: 1f,
        )
    }

    // Overlays: drawn once, after all the edges.
    if (state.showContentOrigins.value) {
        contentOrigins.forEach { origin ->
            val ox = (origin.x + globalToViewportOffsetX).toFloat()
            val oy = (origin.y + globalToViewportOffsetY).toFloat()
            val r = 6.dp.toPx()
            drawLine(
                color = colors.contentOrigin,
                start = Offset(ox - r, oy),
                end = Offset(ox + r, oy),
                strokeWidth = 1.5.dp.toPx()
            )
            drawLine(
                color = colors.contentOrigin,
                start = Offset(ox, oy - r),
                end = Offset(ox, oy + r),
                strokeWidth = 1.5.dp.toPx()
            )
        }
    }

    if (state.showDebugOverlay.value) {
        // ── DEBUG: Draw measured node bounds ────────────────────────
        val debugColors = colors.debugNodeBounds
        nodeCoordinatesById.entries.sortedBy { it.key }.forEachIndexed { index, (_, coordinates) ->
            val rect = nodeBoundsInLayer(graphLayerCoordinates, coordinates) ?: return@forEachIndexed
            val color = debugColors[index % debugColors.size]
            drawRect(
                color = color,
                topLeft = Offset(rect.left, rect.top),
                size = androidx.compose.ui.geometry.Size(rect.width, rect.height),
                style = Stroke(width = 2.dp.toPx())
            )
        }
    }
}
