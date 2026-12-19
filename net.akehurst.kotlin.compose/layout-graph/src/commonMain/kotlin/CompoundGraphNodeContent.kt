package net.akehurst.kotlin.compose.layout.graph

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * How far a node's ports, and their labels placed [PortLabelPlacement.INSIDE], reach into the node from each
 * side of its border, in dp. Zero on a side where no port reaches inside.
 *
 * Read it in node content with [LocalNodePortReach], for example to draw a container's header below the
 * ports on its top side, or to keep text clear of the ports on its left and right.
 */
data class NodePortReach(
    /** How far ports reach in from the top side. */
    val top: Dp = 0.dp,
    /** How far ports reach in from the right side. */
    val right: Dp = 0.dp,
    /** How far ports reach in from the bottom side. */
    val bottom: Dp = 0.dp,
    /** How far ports reach in from the left side. */
    val left: Dp = 0.dp,
) {
    companion object {
        /** No port reaches in. */
        val NONE = NodePortReach()
    }
}

/**
 * The [NodePortReach] of the node whose content is being composed. [CompoundGraphLayoutView] provides it to
 * each node's content; elsewhere it is [NodePortReach.NONE].
 */
val LocalNodePortReach = compositionLocalOf { NodePortReach.NONE }

/**
 * The [LayerDirection] of the graph level the node whose content is being composed is in
 * ([ChildLayoutAlgorithm.layerDirection]), for example so a fork or join bar can draw itself across the flow.
 * [CompoundGraphLayoutView] provides it to each node's content; elsewhere it is [LayerDirection.TOP_DOWN].
 */
val LocalLayerDirection = compositionLocalOf { LayerDirection.TOP_DOWN }

/** The ports of each node in [layoutResult], keyed by the id of the node they are on. */
internal fun portsByHostId(layoutResult: CompoundLayoutResult): Map<String, List<CompoundNodeLayout>> =
    layoutResult.nodeLayoutsById.values.filter { null != it.borderHostId }.groupBy { it.borderHostId!! }

/**
 * How far [ports] (the ports of [node]) and their labels ([labelBounds], keyed by port id) reach inside it from
 * each side, in the units of the layout: top, right, bottom, left. A port's side is the side the layout put it
 * on, chosen or pinned; its label is on the same side.
 */
internal fun portReachInside(node: CompoundNodeLayout, ports: List<CompoundNodeLayout>, labelBounds: Map<String, CompoundRect> = emptyMap()): List<Double> {
    var top = 0.0
    var right = 0.0
    var bottom = 0.0
    var left = 0.0
    ports.forEach { port ->
        val rects = listOfNotNull(CompoundRect(port.globalX, port.globalY, port.globalX + port.width, port.globalY + port.height), labelBounds[port.nodeId])
        rects.forEach { r ->
            when (port.borderSide) {
                BorderSide.TOP -> top = max(top, r.bottom - node.globalY)
                BorderSide.BOTTOM -> bottom = max(bottom, node.globalY + node.height - r.top)
                BorderSide.LEFT -> left = max(left, r.right - node.globalX)
                BorderSide.RIGHT -> right = max(right, node.globalX + node.width - r.left)
                null -> {}
            }
        }
    }
    return listOf(top, right, bottom, left)
}

/**
 * Draws the label content of every port that has a label in [layoutResult] (in pixels), at its place, and
 * reports the content's own size with [onLabelMeasured] so the next layout can make room for it.
 * [originX], [originY] is the global position drawn at the top left of this layer.
 */
@Composable
internal fun PortLabels(
    state: GraphLayoutCompoundGraphState,
    layoutResult: CompoundLayoutResult,
    originX: Double,
    originY: Double,
    nodeAlpha: Map<String, Float>,
    onLabelMeasured: (String, GraphSize) -> Unit,
) {
    val labels = layoutResult.portLabelBoundsById.entries
        .filter { null != state.portLabelContentById[it.key] }
        .sortedBy { it.key }
    if (labels.isEmpty()) return
    Layout(
        content = {
            labels.forEach { (portId, _) ->
                // Keyed by port id, so state remembered in a label stays with it when other labels come or go.
                key(portId) {
                    val alpha = nodeAlpha[portId] ?: 1f
                    Box(if (1f > alpha) Modifier.graphicsLayer(alpha = alpha) else Modifier) {
                        state.portLabelContentById[portId]?.invoke()
                    }
                }
            }
        },
        measurePolicy = { measurables, constraints ->
            val placeables = labels.mapIndexed { i, (portId, r) ->
                val measurable = measurables[i]
                val naturalWidth = measurable.maxIntrinsicWidth(Constraints.Infinity)
                val naturalHeight = measurable.maxIntrinsicHeight(naturalWidth)
                onLabelMeasured(portId, GraphSize(naturalWidth.toDouble(), naturalHeight.toDouble()))
                val width = max(naturalWidth, (r.right - r.left).roundToInt())
                val height = max(naturalHeight, (r.bottom - r.top).roundToInt())
                measurable.measure(Constraints.fixed(width, height))
            }
            val width = if (constraints.hasBoundedWidth) constraints.maxWidth else constraints.minWidth
            val height = if (constraints.hasBoundedHeight) constraints.maxHeight else constraints.minHeight
            layout(width, height) {
                labels.forEachIndexed { i, (_, r) ->
                    placeables[i].placeRelative((r.left - originX).roundToInt(), (r.top - originY).roundToInt())
                }
            }
        }
    )
}

/**
 * This function is a custom compose-layout for the childnodes.
 * children size should be constrained to the max of the layed out or measures size
 *
 * this node size should be big enough for measured size/position of all children
 */
internal fun composeLayout(
    nodeId:String,
    childNodes: List<CompoundNodeLayout>,
    contentOriginX: Double,
    contentOriginY: Double,
    onContentMeasured: (String, GraphSize) -> Unit
): MeasurePolicy = MeasurePolicy { measurables, constraints ->
    val placeables = childNodes.mapIndexed { i, childNode ->
        val measurable = measurables[i]
        // The content's own size, reported so the next layout pass can size the node to fit it.
        // For a container this leaves out its children: the children host has no intrinsic size.
        val naturalWidth = measurable.maxIntrinsicWidth(Constraints.Infinity)
        val naturalHeight = measurable.maxIntrinsicHeight(naturalWidth)
        onContentMeasured(childNode.nodeId, GraphSize(naturalWidth.toDouble(), naturalHeight.toDouble()))
        val layoutWidth = childNode.width.roundToInt()
        val layoutHeight = childNode.height.roundToInt()
        val (width, height) = if (layoutWidth >= naturalWidth && layoutHeight >= naturalHeight) {
            // The usual case once the layout has the content's size: with at least the natural width
            // and height the content needs no more of either, so no more intrinsic queries are needed.
            // This assumes content does not need more width at a greater height (or the reverse); content
            // that does, such as Modifier.aspectRatio, is kept to the layout size, which is where edges end.
            layoutWidth to layoutHeight
        } else {
            // maxIntrinsicWidth takes the available height, and maxIntrinsicHeight the chosen width.
            val w = max(measurable.maxIntrinsicWidth(layoutHeight), layoutWidth)
            w to max(measurable.maxIntrinsicHeight(w), layoutHeight)
        }
        measurable.measure(Constraints.fixed(width, height))
    }
    val requiredChildWidth = requiredChildHostWidth(placeables.map { it.width.toDouble() }, childNodes, contentOriginX)
    val requiredChildHeight = requiredChildHostHeight(placeables.map { it.height.toDouble() }, childNodes, contentOriginY)

    // Never report more than the constraints allow: Compose centres a layout that is larger than its
    // constraints, which shifted every node away from the edges (drawn unshifted) when the diagram was
    // bigger than the view. Children outside the reported size are still placed and drawn.
    val layoutWidth = when {
        constraints.hasBoundedWidth -> constraints.maxWidth
        else -> requiredChildWidth.roundToInt().coerceAtLeast(constraints.minWidth)
    }
    val layoutHeight = when {
        constraints.hasBoundedHeight -> constraints.maxHeight
        else -> requiredChildHeight.roundToInt().coerceAtLeast(constraints.minHeight)
    }

    layout(layoutWidth, layoutHeight) {
        childNodes.forEachIndexed { i, childNode ->
            placeables[i].placeRelative(
                (childNode.globalX - contentOriginX).roundToInt(),
                (childNode.globalY - contentOriginY).roundToInt()
            )
        }
    }
}

/**
 * Measures and places like [policy], but has no intrinsic size. Used for a container's children host,
 * so the intrinsic size of a container's content is the size of what the content itself draws,
 * not of its children (whose size comes from the layout).
 */
internal fun withoutIntrinsicSize(policy: MeasurePolicy): MeasurePolicy = object : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult =
        with(policy) { measure(measurables, constraints) }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int = 0
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int = 0
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int = 0
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int = 0
}

/**
 * Renders one node recursively. If the node is a container, its node-content lambda receives
 * a children composable that places direct child nodes (containers first, then leaves)
 * at their layout-computed local positions.
 *
 * The container composable decides where in its visual tree to call children, which defines
 * the child-host origin in Compose and gives full z-order control over overlays (dividers, etc.).
 */
@Composable
internal fun NodeContent(
    node: CompoundNodeLayout,
    state: GraphLayoutCompoundGraphState,
    layoutResult: CompoundLayoutResult,
    /** [portsByHostId] of [layoutResult]. */
    portsByHostId: Map<String, List<CompoundNodeLayout>>,
    nodeCoordinatesById: MutableMap<String, LayoutCoordinates>,
    onChildHostMeasured: (String, ContainerChildHostMetrics) -> Unit,
    onContentMeasured: (String, GraphSize) -> Unit,
    /** Reports the port keep-out boxes ([portKeepOut]) of a node's content, in its own coordinates (pixels). */
    onPortKeepOutsMeasured: (String, List<CompoundRect>) -> Unit,
    /** Opacity of nodes that fade in or out during a transition (1 when missing). */
    nodeAlpha: Map<String, Float>,
    /** The layout measurements are reported against; null while a transition is drawn (nothing is reported). */
    reportMetricsFor: CompoundLayoutResult?,
) {
    val content = state.nodeContentById[node.nodeId]
    val density = LocalDensity.current
    // layoutResult is in pixels here.
    val ports = portsByHostId[node.nodeId].orEmpty()
    val portReach = remember(node, ports, layoutResult.portLabelBoundsById, density) {
        val reach = portReachInside(node, ports, layoutResult.portLabelBoundsById).map { with(density) { it.toFloat().toDp() } }
        NodePortReach(top = reach[0], right = reach[1], bottom = reach[2], left = reach[3])
    }
    val layerDirection = layoutResult.graphLayoutsById[node.ownerGraphId]?.childLayout?.layerDirection ?: LayerDirection.TOP_DOWN
    val alpha = nodeAlpha[node.nodeId] ?: 1f
    val alphaModifier = if (alpha < 1f) Modifier.graphicsLayer(alpha = alpha) else Modifier
    val keepOutReporter = remember(node.nodeId) { PortKeepOutReporter() }
    SideEffect {
        keepOutReporter.onMeasured = { boxes -> onPortKeepOutsMeasured(node.nodeId, boxes) }
        keepOutReporter.active = null != reportMetricsFor
    }
    // Reported again for each new layout, like the container metrics below.
    LaunchedEffect(keepOutReporter, onPortKeepOutsMeasured, reportMetricsFor) {
        if (null != reportMetricsFor) {
            withFrameNanos { }
            keepOutReporter.report()
        }
    }
    if (node.isContainer) {
        val containerGraphLayout = layoutResult.graphLayoutsById[node.nodeId]
        // The child area's origin; children may be shifted right of it to centre them.
        val contentOriginX = containerGraphLayout?.let { it.globalOffsetX - it.centringX } ?: node.globalX
        val contentOriginY = containerGraphLayout?.let { it.globalOffsetY - it.shiftY } ?: node.globalY
        val childNodes = layoutResult.nodeLayoutsById.values
            .filter { it.ownerGraphId == node.nodeId }
            // Border nodes last, so they are drawn on top of their host.
            .sortedWith(compareBy({ drawOrder(it, layoutResult) }, { it.nodeId }))
        // Store the container's LayoutCoordinates (not boundsInRoot) so child-host
        // insets are computed in zoom-independent layout pixels.
        var containerCoordinates by remember(node.nodeId) { mutableStateOf<LayoutCoordinates?>(null) }
        var childHostCoordinates by remember(node.nodeId) { mutableStateOf<LayoutCoordinates?>(null) }
        val reportContainerMetrics: () -> Unit = {
            val containerCoords = containerCoordinates
            val hostCoords = childHostCoordinates
            if (containerCoords != null && hostCoords != null) {
                try {
                    // Use localBoundingBoxOf so that values are in container-local layout
                    // pixels, completely independent of graphicsLayer zoom / translation.
                    val hostInContainer = containerCoords.localBoundingBoxOf(hostCoords, clipBounds = false)
                    onChildHostMeasured(
                        node.nodeId,
                        resolveContainerChildHostMetrics(
                            containerWidth = containerCoords.size.width.toDouble(),
                            containerHeight = containerCoords.size.height.toDouble(),
                            measuredHostLeft = hostInContainer.left.toDouble(),
                            measuredHostTop = hostInContainer.top.toDouble(),
                            measuredHostRight = hostInContainer.right.toDouble(),
                            measuredHostBottom = hostInContainer.bottom.toDouble(),
                            childNodes = childNodes,
                            contentOriginX = contentOriginX,
                            contentOriginY = contentOriginY
                        )
                    )
                } catch (_: IllegalStateException) {
                    // Coordinates may be detached if composition order causes callbacks to fire
                    // out of sync; silently defer until both are stable.
                }
            }
        }
        // Sample on the next frame so the coordinate pair is attached before measuring.
        // A new onChildHostMeasured (new state id, or a change to the graph) starts with no metrics, so they are
        // reported again, although the coordinates are the same objects as before. They are also reported
        // again for each new layout: the layout runs in the background, so after a change to the graph they can be
        // reported from the previous layout (for example of the collapsed container) while the new one is computed.
        LaunchedEffect(containerCoordinates, childHostCoordinates, onChildHostMeasured, reportMetricsFor) {
            val containerCoords = containerCoordinates
            val hostCoords = childHostCoordinates
            if (reportMetricsFor != null && containerCoords != null && hostCoords != null) {
                withFrameNanos { }
                reportContainerMetrics()
            }
        }
        val children: @Composable () -> Unit = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { coordinates ->
                        childHostCoordinates = coordinates
                    }
            ) {
                if (childNodes.isNotEmpty()) {
                    Layout(
                        content = {
                            childNodes.forEach { childNode ->
                                // Keyed by node id, so state remembered in a node's content stays with that node when others come or go.
                                key(childNode.nodeId) {
                                    NodeContent(
                                        node = childNode,
                                        state = state,
                                        layoutResult = layoutResult,
                                        portsByHostId = portsByHostId,
                                        nodeCoordinatesById = nodeCoordinatesById,
                                        onChildHostMeasured = onChildHostMeasured,
                                        onContentMeasured = onContentMeasured,
                                        onPortKeepOutsMeasured = onPortKeepOutsMeasured,
                                        nodeAlpha = nodeAlpha,
                                        reportMetricsFor = reportMetricsFor,
                                    )
                                }
                            }
                        },
                        measurePolicy = withoutIntrinsicSize(composeLayout(node.nodeId, childNodes, contentOriginX, contentOriginY, onContentMeasured))
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(alphaModifier)
                .onGloballyPositioned { coordinates ->
                    containerCoordinates = coordinates
                    nodeCoordinatesById[node.nodeId] = coordinates
                    keepOutReporter.nodeCoordinates = coordinates
                }
        ) {
            CompositionLocalProvider(
                LocalNodePortReach provides portReach,
                LocalLayerDirection provides layerDirection,
                LocalPortKeepOutReporter provides keepOutReporter,
            ) {
                if (content != null) content(children) else MissingNodeContent(node.nodeId)
            }
        }
    } else {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(alphaModifier)
                .onGloballyPositioned { coordinates ->
                    nodeCoordinatesById[node.nodeId] = coordinates
                    keepOutReporter.nodeCoordinates = coordinates
                }
        ) {
            CompositionLocalProvider(
                LocalNodePortReach provides portReach,
                LocalLayerDirection provides layerDirection,
                LocalPortKeepOutReporter provides keepOutReporter,
            ) {
                if (content != null) content {} else MissingNodeContent(node.nodeId)
            }
        }
    }
}

internal fun resolveContainerChildHostMetrics(
    containerWidth: Double,
    containerHeight: Double,
    measuredHostLeft: Double,
    measuredHostTop: Double,
    measuredHostRight: Double,
    measuredHostBottom: Double,
    childNodes: List<CompoundNodeLayout>,
    contentOriginX: Double,
    contentOriginY: Double
): ContainerChildHostMetrics {
    val originX = max(0.0, measuredHostLeft)
    val originY = max(0.0, measuredHostTop)
    val measuredRight = max(originX, measuredHostRight)
    val measuredBottom = max(originY, measuredHostBottom)

    // Keep measured outer insets (for example container padding) stable.
    // Child overflow must expand container size, not erase measured padding.
    val measuredInsetRight = max(0.0, containerWidth - measuredRight)
    val measuredInsetBottom = max(0.0, containerHeight - measuredBottom)

    return ContainerChildHostMetrics(
        originX = originX,
        originY = originY,
        insetRight = measuredInsetRight,
        insetBottom = measuredInsetBottom
    )
}

/**
 * Containers first, then leaves, then ports; a port on a port after the port it is on,
 * so each is drawn on top of what it sits on.
 */
internal fun drawOrder(node: CompoundNodeLayout, layoutResult: CompoundLayoutResult): Int {
    if (node.borderHostId == null) return if (node.isContainer) 0 else 1
    var depth = 0
    var host: String? = node.borderHostId
    while (host != null && depth < 64) {
        depth++
        host = layoutResult.nodeLayoutsById[host]?.borderHostId
    }
    return 1 + depth
}

/**
 * @param childWidths measured width of each child, in the same order as [childNodes]
 */
internal fun requiredChildHostWidth(
    childWidths: List<Double>,
    childNodes: List<CompoundNodeLayout>,
    contentOriginX: Double
): Double = childNodes.mapIndexed { index, childNode ->
    max(0.0, childNode.globalX - contentOriginX) + childWidths[index]
}.maxOrNull() ?: 0.0

/**
 * @param childHeights measured height of each child, in the same order as [childNodes]
 */
internal fun requiredChildHostHeight(
    childHeights: List<Double>,
    childNodes: List<CompoundNodeLayout>,
    contentOriginY: Double
): Double = childNodes.mapIndexed { index, childNode ->
    max(0.0, childNode.globalY - contentOriginY) + childHeights[index]
}.maxOrNull() ?: 0.0
