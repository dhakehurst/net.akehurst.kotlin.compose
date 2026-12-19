package net.akehurst.kotlin.compose.layout.graph

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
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
    val model: LayoutModel,
    val routing: EdgeRouting,
    val containerMetrics: Map<String, ContainerChildHostMetrics>,
    val contentSizes: Map<String, GraphSize>,
    val density: Float,
    /** The ports that have label content, with the label's measured size (zero until it is measured). */
    val portLabelSizes: Map<String, GraphSize> = emptyMap(),
    /** The end symbols of the edges that have them: the layout spaces edge ends and keeps end segments long by them. */
    val edgeEndSymbols: Map<String, GraphLayoutEdgeContent> = emptyMap(),
    /** The measured sizes (dp) of START and END labels beside their line: the layout makes room for them. */
    val edgeEndLabelSizes: Map<String, EdgeEndLabelSizes> = emptyMap(),
    /** The measured sizes (dp) of MIDDLE labels on their line: the layout makes room for them. */
    val edgeMiddleLabelSizes: Map<String, GraphSize> = emptyMap(),
    /** The measured port keep-out boxes ([portKeepOut]) of nodes, in pixels relative to each node's top left. */
    val portKeepOuts: Map<String, List<CompoundRect>> = emptyMap(),
)

/**
 * Keeps port keep-out boxes ([portKeepOut]) from starting new layouts for ever. The boxes are measured in each node
 * as last laid out, so a box whose size follows its node's size (marked against the advice of [portKeepOut]) changes
 * whenever the node does, and could make each layout start the next. New boxes of a node are not taken when the
 * layout they were measured in was started by new keep-out boxes alone and changed the node's size: the node's size
 * then changed because of the boxes. Boxes that change for any other reason (new content, a toggled modifier) are taken.
 */
private class KeepOutRelayoutGuard {
    /** True when the latest layout differs from the one before only in its keep-out boxes. */
    private var keepOutOnly = false

    /** Width and height of each node and port in the layout before the latest one. */
    private var previousSizes: Map<String, Pair<Double, Double>> = emptyMap()

    /** Called when the layout for [inputs] replaces [previous]. */
    fun published(previous: Pair<LayoutInputs, CompoundLayoutResult>?, inputs: LayoutInputs) {
        keepOutOnly = null != previous && previous.first.portKeepOuts != inputs.portKeepOuts &&
            previous.first.copy(portKeepOuts = emptyMap()) == inputs.copy(portKeepOuts = emptyMap())
        previousSizes = previous?.second?.nodeLayoutsById?.mapValues { (_, n) -> n.width to n.height } ?: emptyMap()
    }

    /** Whether new keep-out boxes of [nodeId], measured in [layout] (the latest), may start a new layout. */
    fun accepts(nodeId: String, layout: CompoundLayoutResult): Boolean {
        val now = layout.nodeLayoutsById[nodeId]
        val before = previousSizes[nodeId]
        val sizeChanged = null != now && null != before &&
            (SIZE_TOLERANCE_PX < kotlin.math.abs(now.width - before.first) || SIZE_TOLERANCE_PX < kotlin.math.abs(now.height - before.second))
        return !(keepOutOnly && sizeChanged)
    }

    private companion object {
        const val SIZE_TOLERANCE_PX = 0.5
    }
}

/**
 * A copy of the graph the layout engine reads ([GraphLayoutCompoundGraph.frozenCopy]), so the layout can run while
 * the caller changes the graph. Compared by identity: a new one is made only when the graph changed.
 */
private class LayoutModel(val root: GraphLayoutCompoundGraph) {
    /** The ids of every node and port in the graph. */
    val nodeAndPortIds: Set<String> by lazy {
        val ids = mutableSetOf<String>()
        fun addPorts(ports: List<GraphLayoutCompoundPort>) {
            ports.forEach { port ->
                ids.add(port.id)
                addPorts(port.ports)
            }
        }
        fun walk(graph: GraphLayoutCompoundGraph) {
            graph.nodes.values.forEach { node ->
                ids.add(node.id)
                addPorts(node.ports)
            }
            graph.children.values.forEach(::walk)
        }
        walk(root)
        ids
    }
}

/** A new [LayoutModel] only when the graph would be laid out differently. */
private object LayoutModelPolicy : SnapshotMutationPolicy<LayoutModel> {
    override fun equivalent(a: LayoutModel, b: LayoutModel): Boolean = a.root.sameLayoutAs(b.root)
}

/**
 * Runs [write] (which stores the result of the layout of [inputs]) unless a newer layout has been started, or has
 * already stored its result, in the meantime; returns whether it ran.
 *
 * Normally a newer layout cancels the older one first. But when the effect's dispatcher does not dispatch (as in
 * Compose UI tests), the older layout's last steps run on the background thread that computed it, at the same time
 * as the composition starts the newer layout. Without this check the older result could be stored last, and the
 * view would wait for a layout of its current inputs that never comes. The write runs in a snapshot that is only
 * applied when nothing else stored a result meanwhile: every publish also sets [published] to its inputs, so two
 * publishes always conflict, even when [write] stores the same value as the other one (such as no error).
 */
internal fun <T> publishLayout(newest: State<T?>, published: MutableState<T?>, inputs: T, write: () -> Unit): Boolean {
    val snapshot = Snapshot.takeMutableSnapshot()
    return try {
        val wrote = snapshot.enter {
            if (newest.value == inputs) {
                published.value = inputs
                write()
                true
            } else false
        }
        wrote && snapshot.apply().succeeded
    } finally {
        snapshot.dispose()
    }
}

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
    /** Colours for the edge lines, placeholders and overlays the view draws itself. */
    colors: CompoundGraphLayoutColors = CompoundGraphLayoutColors(),
    /**
     * Where to put the graph when it is first laid out. Other than [InitialViewPlacement.AS_GIVEN],
     * the view calls [updateView] once the graph is measured, and again while measurement changes the
     * layout, until the user pans or zooms. It is done again for a new [state] id.
     */
    initialView: InitialViewPlacement = InitialViewPlacement.AS_GIVEN,
    /** Label placement, edge end gap, relayout behaviour, zoom range and line crossing marks; see [CompoundGraphLayoutOptions]. */
    options: CompoundGraphLayoutOptions = CompoundGraphLayoutOptions(),
    /**
     * Shown, centred in the view, while the first layout of [state] is computed. The layout runs off the
     * UI thread; later layouts (after measuring, or after a change to the graph) keep the previous one on screen.
     */
    layingOutPlaceholder: @Composable () -> Unit = {},
    /**
     * Shown, filling the view, instead of the graph when the layout fails, for example because the graph is
     * invalid (see [validateInvariants]). It receives the exception. It is replaced by the graph as soon as a
     * later layout of [state] succeeds. The default shows the message in the view's [CompoundGraphLayoutColors.error] colours.
     */
    layoutErrorContent: @Composable (Throwable) -> Unit = { DefaultLayoutErrorContent(it) },
    /** Called with the exception each time a layout fails, for example to log it; [layoutErrorContent] is shown as well. */
    onLayoutError: (Throwable) -> Unit = {},
    /**
     * Called with the layout as drawn and the edge labels as placed on it, both in dp in the layout's coordinates,
     * each time the labels are placed again: for a new layout, new label sizes or other label options; with no labels
     * once for each layout when no edge has a label. Not called during a relayout transition.
     */
    onEdgeLabelsPlaced: (layout: CompoundLayoutResult, labels: List<PlacedEdgeLabel>) -> Unit = { _, _ -> },
) {
    CompositionLocalProvider(LocalCompoundGraphLayoutColors provides colors) {
        CompoundGraphLayoutViewContent(
            state, viewState, updateView, modifier, colors, initialView,
            options.avoidLabelOverlap, options.endLabelPlacement, options.middleLabelPlacement, options.endLabelWithoutRoom,
            options.directEdgeEndGap, layingOutPlaceholder, options.focusNodeId,
            options.relayoutAnimationMillis, options.stableRelayout, layoutErrorContent, onLayoutError, onEdgeLabelsPlaced,
            options.minZoom, options.maxZoom, options.lineCrossings, options.lineCrossingSize, options.junctionDots,
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun CompoundGraphLayoutViewContent(
    state: GraphLayoutCompoundGraphState,
    viewState: GraphLayoutViewState,
    updateView: (offset: Offset, zoom: Float) -> Unit,
    modifier: Modifier,
    colors: CompoundGraphLayoutColors,
    initialView: InitialViewPlacement,
    avoidLabelOverlap: Boolean,
    endLabelPlacement: EdgeLabelPlacement,
    middleLabelPlacement: EdgeLabelPlacement,
    endLabelWithoutRoom: EdgeLabelWithoutRoom,
    directEdgeEndGap: Dp,
    layingOutPlaceholder: @Composable () -> Unit,
    focusNodeId: String?,
    relayoutAnimationMillis: Int,
    stableRelayout: Boolean,
    layoutErrorContent: @Composable (Throwable) -> Unit,
    onLayoutError: (Throwable) -> Unit,
    onEdgeLabelsPlaced: (CompoundLayoutResult, List<PlacedEdgeLabel>) -> Unit,
    minZoom: Float?,
    maxZoom: Float,
    lineCrossings: LineCrossingStyle,
    lineCrossingSize: Dp,
    junctionDots: Boolean,
) {
    // What the layout reads of the graph, copied again after each change to it (the graph holds Compose state).
    // The graph is read outside the composition: a caller may build an equal graph in each composition, and
    // reading graph state created in a composition would invalidate that composition again, for ever.
    // Compared by identity, not with rememberUpdatedState (structural): a new but equal state object must replace
    // the old one, or the flow below would go on reading the old graph and miss later changes to the new one.
    val currentState = remember { mutableStateOf(state, referentialEqualityPolicy()) }.apply { value = state }
    var model by remember(state.id) {
        mutableStateOf(Snapshot.withoutReadObservation { LayoutModel(state.root.frozenCopy()) }, LayoutModelPolicy)
    }
    LaunchedEffect(state.id) {
        snapshotFlow { LayoutModel(currentState.value.root.frozenCopy()) }.collect { model = it }
    }
    var measuredContainerMetrics by remember(state.id, model) {
        mutableStateOf<Map<String, ContainerChildHostMetrics>>(emptyMap())
    }
    var graphLayerCoordinates by remember(state.id, model) { mutableStateOf<LayoutCoordinates?>(null) }
    val nodeCoordinatesById = remember(state.id, model) { mutableStateMapOf<String, LayoutCoordinates>() }
    var measuredContentSizes by remember(state.id, model) {
        mutableStateOf<Map<String, GraphSize>>(emptyMap())
    }
    // Kept across changes to the graph (unlike the node sizes): a label's size rarely changes with the graph, and a
    // new layout with labels of size zero until they are measured again would move their ports twice. Labels are
    // measured again on every pass, so a size that did change is corrected by the next layout.
    var measuredLabelSizes by remember(state.id) {
        mutableStateOf<Map<String, GraphSize>>(emptyMap())
    }
    val labelledPortIds = state.portLabelContentById.keys.sorted()
    val portLabelSizes = labelledPortIds.associateWith { measuredLabelSizes[it] ?: GraphSize(0.0, 0.0) }
    // The engine works in dp. Everything measured here is in pixels, so convert on the way in,
    // and convert the result back to pixels for placing and drawing.
    val density = LocalDensity.current.density
    // The layout is computed off the UI thread (it can take a while for large graphs). Until a new one is
    // ready, the previous layout of this graph stays on screen; before the first one, [layingOutPlaceholder].
    // Only the symbols: a change to an edge's texts or colours needs no new layout.
    val edgeEndSymbols = state.edgeContentById
        .filterValues { null != it.startSymbol || null != it.endSymbol }
        .mapValues { (_, content) -> GraphLayoutEdgeContent(startSymbol = content.startSymbol, endSymbol = content.endSymbol) }
    // The edge whose label the pointer is over: it and its labels are highlighted.
    var hoveredLabelEdgeId by remember(state.id) { mutableStateOf<String?>(null) }
    // Kept across changes to the graph, like the port label sizes; only edges still in the graph are passed on.
    var measuredEndLabelSizes by remember(state.id) { mutableStateOf<Map<String, EdgeEndLabelSizes>>(emptyMap()) }
    var measuredMiddleLabelSizes by remember(state.id) { mutableStateOf<Map<String, GraphSize>>(emptyMap()) }
    // Kept across changes to the graph, like the port label sizes: a keep-out box rarely changes with the graph, and
    // without it until it is measured again the ports next to it would move onto it and back.
    var measuredPortKeepOuts by remember(state.id) { mutableStateOf<Map<String, List<CompoundRect>>>(emptyMap()) }
    val layoutInputs = LayoutInputs(
        model, state.routing, measuredContainerMetrics, measuredContentSizes, density, portLabelSizes, edgeEndSymbols,
        if (EdgeLabelPlacement.BESIDE_LINE == endLabelPlacement) measuredEndLabelSizes else emptyMap(),
        if (EdgeLabelPlacement.ON_LINE == middleLabelPlacement) measuredMiddleLabelSizes else emptyMap(),
        // Only the nodes and ports still in the graph: one removed and added again is measured again.
        remember(model, measuredPortKeepOuts) { measuredPortKeepOuts.filterKeys { it in model.nodeAndPortIds } }
    )
    var computedLayout by remember(state.id) { mutableStateOf<Pair<LayoutInputs, CompoundLayoutResult>?>(null) }
    val keepOutGuard = remember(state.id) { KeepOutRelayoutGuard() }
    // The exception of the latest layout, when it failed; null once a layout succeeds.
    var layoutError by remember(state.id) { mutableStateOf<Throwable?>(null) }
    val currentOnLayoutError by rememberUpdatedState(onLayoutError)
    // The inputs of the newest layout started. Not read by the composition; see publishLayout.
    val newestLayoutInputs = remember(state.id) { mutableStateOf<LayoutInputs?>(null) }
    // The inputs of the layout whose result (or error) was stored last; see publishLayout.
    val publishedLayoutInputs = remember(state.id) { mutableStateOf<LayoutInputs?>(null) }
    LaunchedEffect(state.id, layoutInputs) {
        newestLayoutInputs.value = layoutInputs
        // The copy of the graph, so the caller can change the graph while the layout runs.
        val snapshot = GraphLayoutCompoundGraphState(id = state.id, routing = layoutInputs.routing, root = layoutInputs.model.root)
        snapshot.edgeContentById.putAll(layoutInputs.edgeEndSymbols)
        val previous = if (stableRelayout) computedLayout?.second else null
        val result = try {
            withContext(Dispatchers.Default) {
                val job = coroutineContext.job
                val pxToDp = 1.0 / density
                // Whole dp: at a fractional density (1.5x) measured sizes come out as fractions of a dp, and
                // tiny differences can tip layout choices (for example which side an edge is routed on).
                // Leaf sizes round up so content always fits.
                CompoundLayoutEngine().also { engine ->
                    // A layout superseded by newer measurements (or a change to the graph) stops early.
                    engine.checkCancelled = { job.ensureActive() }
                }.layout(
                    snapshot,
                    layoutInputs.containerMetrics.mapValues { (_, metrics) -> metrics.scaledBy(pxToDp).roundedToWholeDp() },
                    layoutInputs.contentSizes.mapValues { (_, size) -> GraphSize(ceilDp(size.width * pxToDp), ceilDp(size.height * pxToDp)) },
                    previous?.scaledBy(pxToDp),
                    layoutInputs.portLabelSizes.mapValues { (_, size) -> GraphSize(ceilDp(size.width * pxToDp), ceilDp(size.height * pxToDp)) },
                    layoutInputs.edgeEndLabelSizes,
                    layoutInputs.edgeMiddleLabelSizes,
                    // Whole dp, rounded outwards so the box keeps covering what it marks.
                    layoutInputs.portKeepOuts.mapValues { (_, boxes) ->
                        boxes.map { b ->
                            CompoundRect(floorDp(b.left * pxToDp), floorDp(b.top * pxToDp), ceilDp(b.right * pxToDp), ceilDp(b.bottom * pxToDp))
                        }
                    }
                ).scaledBy(density.toDouble())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // An exception here would end the composition (and the app); show it in the view instead.
            if (publishLayout(newestLayoutInputs, publishedLayoutInputs, layoutInputs) { layoutError = e }) currentOnLayoutError(e)
            return@LaunchedEffect
        }
        publishLayout(newestLayoutInputs, publishedLayoutInputs, layoutInputs) {
            layoutError = null
            keepOutGuard.published(computedLayout, layoutInputs)
            computedLayout = layoutInputs to result
        }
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
    val portsByHost = remember(layoutResult) { portsByHostId(layoutResult) }
    // The outlines of the graph copy the target layout was made from: once per layout, not per animation frame,
    // and never from a newer graph than the one laid out.
    val outlineById = remember(targetLayout) { computedLayout?.first?.model?.root?.nonRectangleOutlines().orEmpty() }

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

    // Hops and junction dots of the routes drawn last, kept while the view pans and zooms.
    val crossingCache = remember(state.id) { LineCrossingCache() }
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
    val tessellatedGraphIds = remember(state.id, model) {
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
        collect(model.root)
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
            xDividers.map { x -> GraphPoint(x, minGraphY) to GraphPoint(x, maxGraphY) } +
                yDividers.map { y -> GraphPoint(minGraphX, y) to GraphPoint(maxGraphX, y) }
        }
    }
    val contentOrigins = remember(layoutResult) {
        layoutResult.graphLayoutsById.values
            .filter { it.containerNodeId != null }
            .sortedBy { it.graphId }
            .map { GraphPoint(it.globalOffsetX, it.globalOffsetY) }
    }

    // How far the edge labels, as last placed, reach past the rest of the drawing on each side (in the layout's
    // pixels). Labels are placed only after a layout is drawn, so a new layout, and each frame of a transition, uses
    // the margin of the labels placed before it until its own are placed: the drawing does not jump on a relayout.
    var edgeLabelMargin by remember(state.id) { mutableStateOf(EdgeLabelMargin.NONE) }
    val currentLayoutResult by rememberUpdatedState(layoutResult)
    val currentAnimating by rememberUpdatedState(animating)
    // A layout made before every node was measured is a first guess (the measured one follows at once): its labels may
    // only widen the margin, so the drawing does not jump for the frame or two the guess is shown.
    val firstGuess = !animating && computedLayout?.first?.let { inputs -> targetLayout.nodeLayoutsById.keys.any { it !in inputs.contentSizes } } ?: false
    val currentFirstGuess by rememberUpdatedState(firstGuess)
    val currentOnEdgeLabelsPlaced by rememberUpdatedState(onEdgeLabelsPlaced)
    val onLabelsPlaced: (CompoundLayoutResult, List<PlacedEdgeLabel>) -> Unit = remember(state.id, density) {
        { layoutInDp, labels ->
            val rects = labels.map {
                CompoundRect(it.bounds.left * density, it.bounds.top * density, it.bounds.right * density, it.bounds.bottom * density)
            }
            val placedMargin = EdgeLabelMargin.of(drawingBounds(currentLayoutResult), drawingBounds(currentLayoutResult, rects))
            val margin = if (currentFirstGuess) edgeLabelMargin.atLeast(placedMargin) else placedMargin
            if (edgeLabelMargin != margin) edgeLabelMargin = margin
            // A transition's frames are not a layout of the graph; its end is reported.
            if (!currentAnimating) currentOnEdgeLabelsPlaced(layoutInDp, labels)
        }
    }
    // No margin once no edge has a text (the label layer then reports no labels).
    val anyEdgeText = state.edgeContentById.values.any { it.texts.isNotEmpty() }
    val labelMargin = if (anyEdgeText) edgeLabelMargin else EdgeLabelMargin.NONE
    val drawing = remember(layoutResult, labelMargin) { labelMargin.around(drawingBounds(layoutResult)) }
    val minX = drawing.left
    val minY = drawing.top
    val totalWidth = (drawing.right - minX).coerceAtLeast(100.0)
    val totalHeight = (drawing.bottom - minY).coerceAtLeast(100.0)
    val globalToViewportOffsetX = -minX
    val globalToViewportOffsetY = -minY

    // Keyed like measuredContainerMetrics, so after a change to the graph it writes to the new state, not the first one.
    val onChildHostMeasured: (String, ContainerChildHostMetrics) -> Unit = remember(state.id, model) {
        { nodeId, metrics ->
            if (measuredContainerMetrics[nodeId] != metrics) {
                measuredContainerMetrics = measuredContainerMetrics + (nodeId to metrics)
            }
        }
    }

    val currentTargetLayout by rememberUpdatedState(targetLayout)
    val onLabelMeasured: (String, GraphSize) -> Unit = remember(state.id, model) {
        { portId, size ->
            if (portId in currentTargetLayout.portLabelBoundsById && measuredLabelSizes[portId] != size) {
                measuredLabelSizes = measuredLabelSizes + (portId to size)
            }
        }
    }
    val onEndLabelsMeasured: (Map<String, EdgeEndLabelSizes>) -> Unit = remember(state.id, model) {
        { sizes ->
            // Labels of edges still drawn while they fade out are not in the graph any more.
            val current = sizes.filterKeys { it in currentTargetLayout.edgeRoutesByEdgeId }
            if (measuredEndLabelSizes != current) measuredEndLabelSizes = current
        }
    }
    val onMiddleLabelsMeasured: (Map<String, GraphSize>) -> Unit = remember(state.id, model) {
        { sizes ->
            // Labels of edges still drawn while they fade out are not in the graph any more.
            val current = sizes.filterKeys { it in currentTargetLayout.edgeRoutesByEdgeId }
            if (measuredMiddleLabelSizes != current) measuredMiddleLabelSizes = current
        }
    }
    val onPortKeepOutsMeasured: (String, List<CompoundRect>) -> Unit = remember(state.id, model) {
        { nodeId, boxes ->
            // Nodes still drawn while they fade out are not in the graph any more.
            val changed = (measuredPortKeepOuts[nodeId] ?: emptyList()) != boxes
            if (changed && nodeId in currentTargetLayout.nodeLayoutsById && keepOutGuard.accepts(nodeId, currentTargetLayout)) {
                measuredPortKeepOuts = if (boxes.isEmpty()) measuredPortKeepOuts - nodeId else measuredPortKeepOuts + (nodeId to boxes)
            }
        }
    }
    val onContentMeasured: (String, GraphSize) -> Unit = remember(state.id, model) {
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
        val (targetMinX, targetMinY) = labelMargin.around(drawingBounds(targetLayout)).let { it.left to it.top }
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
    val (graphWidth, graphHeight) = remember(targetLayout, labelMargin) {
        labelMargin.around(drawingBounds(targetLayout)).let { (it.right - it.left).toFloat() to (it.bottom - it.top).toFloat() }
    }
    val zoomLimits by rememberUpdatedState(
        effectiveMinZoom(minZoom, graphWidth, graphHeight, viewportSize.width.toFloat(), viewportSize.height.toFloat()) to maxZoom
    )
    LaunchedEffect(state.id, initialView, targetLayout, graphWidth, graphHeight, viewportSize, userMovedView) {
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
                val symbol = when (position) {
                    EdgeContentPosition.START -> content.startSymbol
                    EdgeContentPosition.END -> content.endSymbol
                    EdgeContentPosition.MIDDLE -> null
                }
                if (textsAtPosition.isEmpty()) {
                    null
                } else {
                    EdgeTextPlacement(
                        edgeId = edgeId, position = position, texts = textsAtPosition,
                        symbolWidth = symbol?.widthAcross()?.toFloat() ?: 0f
                    )
                }
            }
        }
    }
    // A label that goes away (its edge removed, or its texts) takes no pointer Exit with it, so the hover
    // would stay on, and come back if the edge or its texts are added again: clear it here.
    val labelledEdgeIds = edgeTextPlacements.filterNot { it.isMissing }.mapTo(mutableSetOf()) { it.edgeId }
    LaunchedEffect(labelledEdgeIds) {
        val hovered = hoveredLabelEdgeId
        if (null != hovered && hovered !in labelledEdgeIds) {
            hoveredLabelEdgeId = null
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
                            // Keyed by node id, so state remembered in a node's content stays with that node when others come or go.
                            key(node.nodeId) {
                                NodeContent(
                                    node = node,
                                    state = state,
                                    layoutResult = layoutResult,
                                    portsByHostId = portsByHost,
                                    nodeCoordinatesById = nodeCoordinatesById,
                                    onChildHostMeasured = onChildHostMeasured,
                                    onContentMeasured = onContentMeasured,
                                    onPortKeepOutsMeasured = onPortKeepOutsMeasured,
                                    nodeAlpha = drawn.nodeAlpha,
                                    reportMetricsFor = if (animating) null else targetLayout,
                                )
                            }
                        }
                    },
                    measurePolicy = composeLayout("root", rootNodes, -globalToViewportOffsetX, -globalToViewportOffsetY, onContentMeasured)
                )

                // ── Layer 1b: Port labels, over the nodes ────────────────────────
                PortLabels(state, layoutResult, -globalToViewportOffsetX, -globalToViewportOffsetY, drawn.nodeAlpha, onLabelMeasured)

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
                        outlineById = outlineById,
                        colors = colors,
                        highlightedEdgeId = hoveredLabelEdgeId,
                        lineCrossings = lineCrossings,
                        lineCrossingSize = lineCrossingSize,
                        junctionDots = junctionDots,
                        crossingCache = crossingCache,
                    )
                }
                // ── Layer 3: Edge text overlays ───────────────────────────────────
                EdgeLabelsLayer(
                    edgeTextPlacements = edgeTextPlacements,
                    layoutResult = layoutResult,
                    edgeAlpha = drawn.edgeAlpha,
                    avoidLabelOverlap = avoidLabelOverlap,
                    endLabelPlacement = endLabelPlacement,
                    middleLabelPlacement = middleLabelPlacement,
                    totalWidth = totalWidth,
                    totalHeight = totalHeight,
                    globalToViewportOffsetX = globalToViewportOffsetX,
                    globalToViewportOffsetY = globalToViewportOffsetY,
                    endLabelWithoutRoom = endLabelWithoutRoom,
                    onEndLabelsMeasured = onEndLabelsMeasured,
                    onMiddleLabelsMeasured = onMiddleLabelsMeasured,
                    highlightedEdgeId = hoveredLabelEdgeId,
                    highlightColor = colors.edgeHighlight,
                    onLabelHover = { hoveredLabelEdgeId = it },
                    onLabelsPlaced = onLabelsPlaced,
                    placementKey = animating,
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

