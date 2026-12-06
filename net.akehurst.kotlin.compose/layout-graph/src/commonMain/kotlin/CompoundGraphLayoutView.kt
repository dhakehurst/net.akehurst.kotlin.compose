package net.akehurst.kotlin.compose.layout.graph

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.input.pointer.PointerEventPass
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Canvas

/** Longest a transition waits for the nodes of the new layout to be measured. */
private const val MEASURE_WAIT_MILLIS = 1000L

/** A transition from the layout drawn when a new one arrived. */
private class RelayoutTransition(val from: CompoundLayoutResult) {
    val progress = Animatable(0f)
}

/** Test tags set by [CompoundGraphLayoutView]. */
object CompoundGraphLayoutViewTags {
    /**
     * On the view while a layout is being computed (the first one, or one after new measurements),
     * and while a transition to a new layout is drawn.
     */
    const val LAYING_OUT = "CompoundGraphLayoutView.layingOut"

    /** On the view while [CompoundGraphLayoutView]'s `layoutErrorContent` is shown, because the layout failed. */
    const val LAYOUT_ERROR = "CompoundGraphLayoutView.layoutError"
}

/** What a layout of one graph state is computed from; a change starts a new layout. */
private data class LayoutInputs(
    val layoutKey: Any,
    val containerMetrics: Map<String, ContainerChildHostMetrics>,
    val contentSizes: Map<String, Pair<Double, Double>>,
    val density: Float,
)

/** A copy of what the layout engine reads, so the layout can run while the caller changes the graph. */
private fun GraphLayoutCompoundGraphState.copyForLayout(): GraphLayoutCompoundGraphState =
    GraphLayoutCompoundGraphState(id = id, routing = routing, root = root.copyForLayout())

private fun GraphLayoutCompoundGraph.copyForLayout(): GraphLayoutCompoundGraph = copy(
    nodes = nodes.toMutableMap(),
    edges = edges.toMutableMap(),
    children = children.mapValuesTo(mutableMapOf()) { (_, child) -> child.copyForLayout() },
)

/**
 * Renders a [GraphLayoutCompoundGraphState] using the [CompoundLayoutEngine].
 *
 * Node content is resolved from [GraphLayoutCompoundGraphState.nodeContentById] by stable node ID.
 * Edge rendering is resolved from [GraphLayoutCompoundGraphState.edgeContentById] by stable edge ID.
 *
 * **Missing content contract:**
 * - If a node ID has no entry in [GraphLayoutCompoundGraphState.nodeContentById], a red
 *   [MissingNodeContent] placeholder is rendered in the node's bounds. Content must be provided.
 * - If an edge ID has no entry in [GraphLayoutCompoundGraphState.edgeContentById], a red
 *   [MissingEdgeContent] label is rendered at the edge midpoint. Content must be provided.
 * - If an edge ID maps to [GraphLayoutEdgeContent] with no symbols/texts, that is an intentional
 *   plain line and no error is shown.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun CompoundGraphLayoutView(
    state: GraphLayoutCompoundGraphState,
    viewState: GraphLayoutViewState,
    updateView: (offset: Offset, zoom: Float) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * An arbitrary key that, when changed, forces the layout to be recomputed.
     * Use this to invalidate the cached layout after toggling collapse state.
     */
    layoutKey: Any = Unit,
    /** Colours for the edge lines, placeholders and overlays the view draws itself. */
    colors: CompoundGraphLayoutColors = CompoundGraphLayoutColors(),
    /**
     * Where to put the graph when it is first laid out. Other than [InitialViewPlacement.AS_GIVEN],
     * the view calls [updateView] once the graph is measured, and again while measurement changes the
     * layout, until the user pans or zooms. It is done again for a new [state] id.
     */
    initialView: InitialViewPlacement = InitialViewPlacement.AS_GIVEN,
    /**
     * When true, an edge label that would overlap another edge label slides along its own edge to the
     * nearest place where it overlaps no other label and no node. Labels that do not overlap stay put.
     */
    avoidLabelOverlap: Boolean = true,
    /**
     * For [EdgeRouting.DIRECT]: space left between each end of an edge and the drawn border of its node,
     * so lines and end symbols stop just short of the node.
     */
    directEdgeEndGap: Dp = DEFAULT_DIRECT_EDGE_END_GAP,
    /**
     * Shown, centred in the view, while the first layout of [state] is computed. The layout runs off the
     * UI thread; later layouts (after measuring, or for a new [layoutKey]) keep the previous one on screen.
     */
    layingOutPlaceholder: @Composable () -> Unit = {},
    /**
     * A node that stays where it is on the screen when a new layout replaces the one shown, for example the
     * node the user just expanded or collapsed. When it is in both layouts the view changes the offset (not the
     * zoom) so that its centre stays put, and calls [updateView] with it; this takes the place of [initialView]
     * for that layout. Otherwise, and for the first layout, [initialView] applies as usual.
     */
    focusNodeId: String? = null,
    /**
     * Length of the animated transition when a new layout replaces the one shown (for the same [state] id):
     * nodes move and resize to their new places, new nodes fade in growing out of the node they belong to
     * or are connected to, removed nodes and edges fade out, and with [focusNodeId] the view moves with them
     * so the focus node stays still. Clicks are ignored while it runs. 0 (the default) switches at once.
     */
    relayoutAnimationMillis: Int = 0,
    /**
     * When true, a new layout of the same [state] id starts from the one shown: nodes keep their layers and
     * their order within a layer, unless reordering gives fewer edge crossings (for layered layouts, see
     * [SugiyamaChildLayout]). The layout of a graph then depends on what was shown before. False (the default)
     * lays out each time from scratch.
     */
    stableRelayout: Boolean = false,
    /**
     * Shown, filling the view, instead of the graph when the layout fails, for example because the graph is
     * invalid (see [validateInvariants]). It receives the exception. It is replaced by the graph as soon as a
     * later layout of [state] succeeds. The default shows the message in the view's [CompoundGraphLayoutColors.error] colours.
     */
    layoutErrorContent: @Composable (Throwable) -> Unit = { DefaultLayoutErrorContent(it) },
    /** Called with the exception each time a layout fails, for example to log it; [layoutErrorContent] is shown as well. */
    onLayoutError: (Throwable) -> Unit = {},
    /**
     * The smallest zoom the user can zoom out to (pinch or scroll wheel), and the furthest
     * [InitialViewPlacement.FIT_AND_CENTRE] zooms out. Null (the default) is the zoom at which the whole graph
     * just fits the view, but at least down to 0.5 for a graph that is smaller than that.
     */
    minZoom: Float? = null,
    /** The largest zoom the user can zoom in to (pinch or scroll wheel). */
    maxZoom: Float = DEFAULT_MAX_ZOOM,
) {
    CompositionLocalProvider(LocalCompoundGraphLayoutColors provides colors) {
        CompoundGraphLayoutViewContent(state, viewState, updateView, modifier, layoutKey, colors, initialView, avoidLabelOverlap, directEdgeEndGap, layingOutPlaceholder, focusNodeId, relayoutAnimationMillis, stableRelayout, layoutErrorContent, onLayoutError, minZoom, maxZoom)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun CompoundGraphLayoutViewContent(
    state: GraphLayoutCompoundGraphState,
    viewState: GraphLayoutViewState,
    updateView: (offset: Offset, zoom: Float) -> Unit,
    modifier: Modifier,
    layoutKey: Any,
    colors: CompoundGraphLayoutColors,
    initialView: InitialViewPlacement,
    avoidLabelOverlap: Boolean,
    directEdgeEndGap: Dp,
    layingOutPlaceholder: @Composable () -> Unit,
    focusNodeId: String?,
    relayoutAnimationMillis: Int,
    stableRelayout: Boolean,
    layoutErrorContent: @Composable (Throwable) -> Unit,
    onLayoutError: (Throwable) -> Unit,
    minZoom: Float?,
    maxZoom: Float,
) {
    var measuredContainerMetrics by remember(state.id, layoutKey) {
        mutableStateOf<Map<String, ContainerChildHostMetrics>>(emptyMap())
    }
    var graphLayerCoordinates by remember(state.id, layoutKey) { mutableStateOf<LayoutCoordinates?>(null) }
    val nodeCoordinatesById = remember(state.id, layoutKey) { mutableStateMapOf<String, LayoutCoordinates>() }
    var measuredContentSizes by remember(state.id, layoutKey) {
        mutableStateOf<Map<String, Pair<Double, Double>>>(emptyMap())
    }
    // The engine works in dp. Everything measured here is in pixels, so convert on the way in,
    // and convert the result back to pixels for placing and drawing.
    val density = LocalDensity.current.density
    // The layout is computed off the UI thread (it can take a while for large graphs). Until a new one is
    // ready, the previous layout of this graph stays on screen; before the first one, [layingOutPlaceholder].
    val layoutInputs = LayoutInputs(layoutKey, measuredContainerMetrics, measuredContentSizes, density)
    var computedLayout by remember(state.id) { mutableStateOf<Pair<LayoutInputs, CompoundLayoutResult>?>(null) }
    // The exception of the latest layout, when it failed; null once a layout succeeds.
    var layoutError by remember(state.id) { mutableStateOf<Throwable?>(null) }
    val currentOnLayoutError by rememberUpdatedState(onLayoutError)
    LaunchedEffect(state.id, layoutInputs) {
        // Copied here, on the UI thread, so the caller can change the graph while the layout runs.
        val snapshot = state.copyForLayout()
        val previous = if (stableRelayout) computedLayout?.second else null
        val result = try {
            withContext(Dispatchers.Default) {
                val job = coroutineContext.job
                val pxToDp = 1.0 / density
                // Whole dp: at a fractional density (1.5x) measured sizes come out as fractions of a dp, and
                // tiny differences can tip layout choices (for example which side an edge is routed on).
                // Leaf sizes round up so content always fits.
                CompoundLayoutEngine().also { engine ->
                    // A layout superseded by newer measurements (or a new layout key) stops early.
                    engine.checkCancelled = { job.ensureActive() }
                }.layout(
                    snapshot,
                    layoutInputs.containerMetrics.mapValues { (_, metrics) -> metrics.scaledBy(pxToDp).roundedToWholeDp() },
                    layoutInputs.contentSizes.mapValues { (_, size) -> ceilDp(size.first * pxToDp) to ceilDp(size.second * pxToDp) },
                    previous?.scaledBy(pxToDp)
                ).scaledBy(density.toDouble())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // An exception here would end the composition (and the app); show it in the view instead.
            layoutError = e
            currentOnLayoutError(e)
            return@LaunchedEffect
        }
        layoutError = null
        computedLayout = layoutInputs to result
    }
    layoutError?.let { error ->
        Box(modifier = modifier.testTag(CompoundGraphLayoutViewTags.LAYOUT_ERROR)) {
            layoutErrorContent(error)
        }
        return
    }
    val targetLayout = computedLayout?.second ?: run {
        Box(modifier = modifier.testTag(CompoundGraphLayoutViewTags.LAYING_OUT), contentAlignment = Alignment.Center) {
            layingOutPlaceholder()
        }
        return
    }

    // What was drawn last (layout and view state), for the focus node and the start of a transition.
    val shownPlacement = remember(state.id) { ShownPlacementHolder() }
    // Transition from what is drawn to a new layout. A layout that arrives during a transition starts
    // from the positions drawn at that moment.
    val transition = remember(targetLayout) {
        // Nodes and edges that were (nearly) invisible, such as new ones waiting to be measured, are not
        // carried into the next transition: there they fade in again instead of popping up.
        val previous = shownPlacement.last?.let { last ->
            val hiddenNodes = last.nodeAlpha.filterValues { it < 0.5f }.keys
            val hiddenEdges = last.edgeAlpha.filterValues { it < 0.5f }.keys
            if (hiddenNodes.isEmpty() && hiddenEdges.isEmpty()) last.layout else last.layout.copy(
                nodeLayoutsById = last.layout.nodeLayoutsById - hiddenNodes,
                edgeRoutesByEdgeId = last.layout.edgeRoutesByEdgeId - hiddenEdges,
                edgeEndpointsByEdgeId = last.layout.edgeEndpointsByEdgeId - hiddenEdges,
            )
        }
        if (relayoutAnimationMillis > 0 && previous != null && previous !== targetLayout) RelayoutTransition(previous) else null
    }
    // A layout made before its new nodes are measured is only a first guess (the measured one follows), so
    // the transition waits, drawing where it starts, until every node of the new layout has been measured.
    // The new nodes are composed meanwhile (invisible), which is what measures them.
    val newNodesMeasured by rememberUpdatedState(targetLayout.nodeLayoutsById.keys.all { it in measuredContentSizes })
    LaunchedEffect(transition) {
        if (transition == null) return@LaunchedEffect
        withTimeoutOrNull(MEASURE_WAIT_MILLIS) { snapshotFlow { newNodesMeasured }.first { it } }
        transition.progress.animateTo(1f, tween(durationMillis = relayoutAnimationMillis, easing = FastOutSlowInEasing))
    }
    val drawn = transition?.let { interpolateLayouts(it.from, targetLayout, it.progress.value, focusNodeId) } ?: DrawnLayout(targetLayout)
    val animating = drawn.layout !== targetLayout
    val layoutPending = computedLayout?.first != layoutInputs || animating
    // Everything below draws this; measurements are reported against the target layout only.
    val layoutResult = drawn.layout

    // Containers first so their composable content sits behind leaf-node content in z-order.
    // Also paint shallower containers first so parent backgrounds do not cover child containers.
    val rootNodes = remember(layoutResult) {
        layoutResult.nodeLayoutsById.values
            .filter { it.ownerGraphId == state.root.id }
            .sortedWith(
                compareBy<CompoundNodeLayout>(
                    { drawOrder(it, layoutResult) },
                    { it.nodeId }
                )
            )
    }

    val sortedEdgeIds = remember(layoutResult) {
        layoutResult.edgeRoutesByEdgeId.keys.sorted()
    }
    // On a bus the symbol at the shared node is drawn once, by the bus's first edge.
    // Edge id to true when its start symbol is hidden, false when its end symbol is.
    val hiddenBusSymbolEnds = remember(layoutResult) {
        layoutResult.edgeBuses.flatMap { bus ->
            bus.edgeIds.drop(1).mapNotNull { edgeId ->
                val ends = layoutResult.edgeEndpointsByEdgeId[edgeId] ?: return@mapNotNull null
                edgeId to (ends.first == bus.nodeId)
            }
        }.toMap()
    }
    val tessellatedGraphIds = remember(state.id, layoutKey) {
        fun collect(graph: GraphLayoutCompoundGraph): List<String> {
            val include = if (graph.childLayout == TessellateChildLayout && !graph.isCollapsed) {
                listOf(graph.id)
            } else {
                emptyList()
            }
            val children = graph.children.values
                .filter { !it.isCollapsed }
                .sortedBy { it.id }
                .flatMap { collect(it) }
            return include + children
        }
        collect(state.root)
    }
    // Dividing lines (global coordinates) between the regions of each tessellated graph, worked out once per layout.
    val tessellationDividers = remember(layoutResult, tessellatedGraphIds) {
        tessellatedGraphIds.flatMap { graphId ->
            val nodesInGraph = layoutResult.nodeLayoutsById.values.filter { it.ownerGraphId == graphId }
            if (nodesInGraph.size < 2) return@flatMap emptyList()
            val minGraphX = nodesInGraph.minOf { it.globalX }
            val maxGraphX = nodesInGraph.maxOf { it.globalX + it.width }
            val minGraphY = nodesInGraph.minOf { it.globalY }
            val maxGraphY = nodesInGraph.maxOf { it.globalY + it.height }
            val xDividers = nodesInGraph.map { it.globalX + it.width }.distinct().sorted().filter { it > minGraphX && it < maxGraphX }
            val yDividers = nodesInGraph.map { it.globalY + it.height }.distinct().sorted().filter { it > minGraphY && it < maxGraphY }
            xDividers.map { x -> (x to minGraphY) to (x to maxGraphY) } +
                yDividers.map { y -> (minGraphX to y) to (maxGraphX to y) }
        }
    }
    val contentOrigins = remember(layoutResult) {
        layoutResult.graphLayoutsById.values
            .filter { it.containerNodeId != null }
            .sortedBy { it.graphId }
            .map { it.globalOffsetX to it.globalOffsetY }
    }

    val minX = remember(layoutResult) { layoutTopLeft(layoutResult).first }
    val minY = remember(layoutResult) { layoutTopLeft(layoutResult).second }
    val maxX = remember(layoutResult) {
        val nodeMax = layoutResult.nodeLayoutsById.values.maxOfOrNull { it.globalX + it.width }
        val edgeMax = layoutResult.edgeRoutesByEdgeId.values
            .flatten()
            .maxOfOrNull { it.first }
        listOfNotNull(nodeMax, edgeMax).maxOrNull() ?: 100.0
    }
    val maxY = remember(layoutResult) {
        val nodeMax = layoutResult.nodeLayoutsById.values.maxOfOrNull { it.globalY + it.height }
        val edgeMax = layoutResult.edgeRoutesByEdgeId.values
            .flatten()
            .maxOfOrNull { it.second }
        listOfNotNull(nodeMax, edgeMax).maxOrNull() ?: 100.0
    }
    val totalWidth = (maxX - minX).coerceAtLeast(100.0)
    val totalHeight = (maxY - minY).coerceAtLeast(100.0)
    val globalToViewportOffsetX = -minX
    val globalToViewportOffsetY = -minY

    // Keyed like measuredContainerMetrics, so a new layout key writes to the new state, not the first one.
    val onChildHostMeasured: (String, ContainerChildHostMetrics) -> Unit = remember(state.id, layoutKey) {
        { nodeId, metrics ->
            if (measuredContainerMetrics[nodeId] != metrics) {
                measuredContainerMetrics = measuredContainerMetrics + (nodeId to metrics)
            }
        }
    }

    val currentTargetLayout by rememberUpdatedState(targetLayout)
    val onContentMeasured: (String, Pair<Double, Double>) -> Unit = remember(state.id, layoutKey) {
        { nodeId, size ->
            // Nodes still drawn while they fade out are not in the graph any more.
            if (nodeId in currentTargetLayout.nodeLayoutsById && measuredContentSizes[nodeId] != size) {
                measuredContentSizes = measuredContentSizes + (nodeId to size)
            }
        }
    }

    // Focus node: when a new layout replaces the one shown, the offset that keeps the focus node's centre
    // where it was on the screen. It is drawn with at once, and passed to updateView; it is used until the
    // caller's view state changes.
    val focusPlacement: FocusPlacement? = remember(targetLayout) {
        val (targetMinX, targetMinY) = layoutTopLeft(targetLayout)
        focusPlacementFor(shownPlacement.last, targetLayout, targetMinX, targetMinY, focusNodeId, viewState)
    }
    val drawnViewState = when {
        // Used until the caller's view state changes, other than to the offset passed to updateView.
        focusPlacement == null || (viewState != focusPlacement.from && viewState != focusPlacement.to) -> viewState
        !animating -> focusPlacement.to
        // During the transition the offset moves with the drawn layout, so the focus node stays still.
        else -> layoutResult.nodeLayoutsById[focusNodeId]?.let { f ->
            val zoom = focusPlacement.to.zoom
            GraphLayoutViewState(
                zoom = zoom,
                offset = Offset(
                    focusPlacement.screen.x - zoom * (f.globalX + f.width / 2.0 - minX).toFloat(),
                    focusPlacement.screen.y - zoom * (f.globalY + f.height / 2.0 - minY).toFloat(),
                )
            )
        } ?: focusPlacement.to
    }
    SideEffect { shownPlacement.last = ShownPlacement(layoutResult, minX, minY, drawnViewState, drawn.nodeAlpha, drawn.edgeAlpha) }
    LaunchedEffect(focusPlacement) {
        if (focusPlacement != null && focusPlacement.to != focusPlacement.from) updateView(focusPlacement.to.offset, focusPlacement.to.zoom)
    }

    val stateForGestures by rememberUpdatedState(drawnViewState)

    // Initial placement: follows the layout until the user moves the view.
    // The gesture handlers are not restarted for a new state, so they record which graph was moved.
    var movedStateId by remember { mutableStateOf<String?>(null) }
    val currentStateId by rememberUpdatedState(state.id)
    val userMovedView = movedStateId == state.id
    var viewportSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val currentUpdateView by rememberUpdatedState(updateView)
    // Placed for the layout being shown or moved to, not for each drawn step of a transition.
    val (graphWidth, graphHeight) = remember(targetLayout) {
        val (tMinX, tMinY) = layoutTopLeft(targetLayout)
        val tMaxX = listOfNotNull(
            targetLayout.nodeLayoutsById.values.maxOfOrNull { it.globalX + it.width },
            targetLayout.edgeRoutesByEdgeId.values.flatten().maxOfOrNull { it.first }
        ).maxOrNull() ?: 100.0
        val tMaxY = listOfNotNull(
            targetLayout.nodeLayoutsById.values.maxOfOrNull { it.globalY + it.height },
            targetLayout.edgeRoutesByEdgeId.values.flatten().maxOfOrNull { it.second }
        ).maxOrNull() ?: 100.0
        (tMaxX - tMinX).toFloat() to (tMaxY - tMinY).toFloat()
    }
    val zoomLimits by rememberUpdatedState(
        effectiveMinZoom(minZoom, graphWidth, graphHeight, viewportSize.width.toFloat(), viewportSize.height.toFloat()) to maxZoom
    )
    LaunchedEffect(state.id, initialView, targetLayout, viewportSize, userMovedView) {
        // The focus node decides where this layout goes.
        if (focusPlacement != null) return@LaunchedEffect
        if (userMovedView || viewportSize.width <= 0 || viewportSize.height <= 0) return@LaunchedEffect
        val placed = initialViewState(
            initialView, graphWidth, graphHeight,
            viewportSize.width.toFloat(), viewportSize.height.toFloat(),
            minZoom = zoomLimits.first,
        ) ?: return@LaunchedEffect
        if (placed != stateForGestures) currentUpdateView(placed.offset, placed.zoom)
    }

    val edgeContentById = state.edgeContentById.toMap()
    val edgeTextPlacements = sortedEdgeIds.flatMap { edgeId ->
        val content = edgeContentById[edgeId]
        when {
            content == null -> listOf(EdgeTextPlacement(edgeId = edgeId, position = EdgeContentPosition.MIDDLE, isMissing = true))
            else -> EdgeContentPosition.entries.mapNotNull { position ->
                val textsAtPosition = content.texts.filter { it.position == position }
                if (textsAtPosition.isEmpty()) null else EdgeTextPlacement(edgeId = edgeId, position = position, texts = textsAtPosition)
            }
        }
    }

    Box(
        modifier = modifier
            .then(if (layoutPending) Modifier.testTag(CompoundGraphLayoutViewTags.LAYING_OUT) else Modifier)
            .clip(RectangleShape)
            .onSizeChanged { viewportSize = it }
            .panAndZoomGestures(
                currentView = { stateForGestures },
                zoomLimits = { zoomLimits },
                onViewChanged = { next ->
                    movedStateId = currentStateId
                    currentUpdateView(next.offset, next.zoom)
                }
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    translationX = drawnViewState.offset.x,
                    translationY = drawnViewState.offset.y,
                )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        transformOrigin = TransformOrigin(0f, 0f),
                        scaleX = drawnViewState.zoom,
                        scaleY = drawnViewState.zoom,
                    )
                    // Taken inside the pan and zoom layers, so node bounds measured against it are in the
                    // same space the edge canvas draws in. Outside them, the view offset and zoom would be
                    // applied to DIRECT edge ends twice.
                    .onGloballyPositioned { coordinates ->
                        graphLayerCoordinates = coordinates
                    }
            ) {
                // ── Layer 1: Node content (recursive) ───────────────────────────
                // Container composables receive their children as a composable argument,
                // giving them full z-order control (e.g. overlays drawn after children).
                Layout(
                    content = {
                        rootNodes.forEach { node ->
                            NodeContent(
                                node = node,
                                state = state,
                                layoutResult = layoutResult,
                                nodeCoordinatesById = nodeCoordinatesById,
                                onChildHostMeasured = onChildHostMeasured,
                                onContentMeasured = onContentMeasured,
                                nodeAlpha = drawn.nodeAlpha,
                                reportMetricsFor = if (animating) null else targetLayout,
                            )
                        }
                    },
                    measurePolicy = composeLayout("root", rootNodes, -globalToViewportOffsetX, -globalToViewportOffsetY, onContentMeasured)
                )

                // ── Layer 2: Edge route lines ────────────────────────────────────
                Canvas(
                    modifier = Modifier.layout { measurable, constraints ->
                        val (viewportWidth, viewportHeight) = constraints.viewportSize(totalWidth, totalHeight)
                        val placeable = measurable.measure(constraints)
                        layout(viewportWidth, viewportHeight) {
                            placeable.placeRelative(0, 0)
                        }
                    }
                ) {
                    drawGraphEdges(
                        state = state,
                        layoutResult = layoutResult,
                        sortedEdgeIds = sortedEdgeIds,
                        edgeContentById = edgeContentById,
                        edgeAlpha = drawn.edgeAlpha,
                        hiddenBusSymbolEnds = hiddenBusSymbolEnds,
                        nodeCoordinatesById = nodeCoordinatesById,
                        graphLayerCoordinates = graphLayerCoordinates,
                        tessellationDividers = tessellationDividers,
                        contentOrigins = contentOrigins,
                        globalToViewportOffsetX = globalToViewportOffsetX,
                        globalToViewportOffsetY = globalToViewportOffsetY,
                        directEdgeEndGap = directEdgeEndGap,
                        colors = colors,
                    )
                }
                // ── Layer 3: Edge text overlays ───────────────────────────────────
                EdgeLabelsLayer(
                    edgeTextPlacements = edgeTextPlacements,
                    layoutResult = layoutResult,
                    edgeAlpha = drawn.edgeAlpha,
                    avoidLabelOverlap = avoidLabelOverlap,
                    totalWidth = totalWidth,
                    totalHeight = totalHeight,
                    globalToViewportOffsetX = globalToViewportOffsetX,
                    globalToViewportOffsetY = globalToViewportOffsetY,
                )
            }
        }
        // While a transition is drawn the nodes are not where the new layout puts them, so clicks are ignored.
        if (animating) {
            Box(
                Modifier
                    .matchParentSize()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                        }
                    }
            )
        }
    }
}

