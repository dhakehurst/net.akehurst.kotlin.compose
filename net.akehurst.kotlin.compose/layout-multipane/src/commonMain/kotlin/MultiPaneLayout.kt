/**
 * Copyright (C) 2025 Dr. David H. Akehurst (http://dr.david.h.akehurst.net)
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

package net.akehurst.kotlin.compose.layout.multipane

import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import net.akehurst.kotlin.compose.components.SplitOrientation
import net.akehurst.kotlin.compose.components.Splitter
import net.akehurst.kotlinx.logging.api.logger
import kotlin.math.roundToInt

/** A rectangle in window coordinates (pixels), as given by `boundsInWindow`. */
data class RectInWindow(val value: Rect) {
    companion object {
        /** The empty rectangle at the origin. */
        val Zero = RectInWindow(Rect.Zero)
    }

    /** y of the top edge. */
    val top get() = value.top

    /** x of the right edge. */
    val right get() = value.left + value.width

    /** y of the bottom edge. */
    val bottom get() = value.top + value.height

    /** x of the left edge. */
    val left get() = value.left

    /** Width. */
    val width get() = value.width

    /** Height. */
    val height get() = value.height

    /** The top left corner. */
    val topLeft get() = value.topLeft

    /** True when [offsetInWindow] is inside this rectangle. */
    fun contains(offsetInWindow: OffsetInWindow) = value.contains(offsetInWindow.value)
}

/** A position in window coordinates (pixels). */
data class OffsetInWindow(val value: Offset) {
    /** x in the window. */
    val x get() = value.x

    /** y in the window. */
    val y get() = value.y
}

/** A position in screen coordinates (pixels). */
data class OffsetInScreen(val value: Offset) {
    /** x on the screen. */
    val x get() = value.x

    /** y on the screen. */
    val y get() = value.y

    /** This position in the coordinates of a window whose top left is at [windowTopLeft] on the screen. */
    fun offsetInWindow(windowTopLeft: OffsetInScreen): OffsetInWindow = OffsetInWindow(value - windowTopLeft.value)
}


/**
 * Represents the state of a drag operation for a pane.
 * @param isDragging True if a pane is currently being dragged.
 * @param draggedPaneId The ID of the pane being dragged.
 * @param initialTouchOffsetInPane The offset from the top-left of the *entire pane* to the initial touch point, in local coordinates.
 * @param currentTouchScreenPosition The current absolute screen position of the touch point.
 * @param paneContent The Composable content of the dragged pane for visual representation.
 * @param paneTitle The title of the dragged pane for visual representation.
 * @param paneBounds The bounds of the pane being dragged.
 */
data class DragState(
    val isDragging: Boolean = false,
    val draggedPaneId: String?,
    val initialTouchOffsetInPane: Offset = Offset.Zero,
    val currentTouchScreenPosition: OffsetInScreen = OffsetInScreen(Offset.Zero),
    val paneContent: (@Composable () -> Unit)? = null,
    val paneTitle: String = "",
    val paneBounds: RectInWindow = RectInWindow(Rect.Zero)
)

/**
 * CompositionLocal to provide and consume the global drag state.
 * This now correctly provides a MutableState<DragState>.
 */
private val log = logger("MultiPaneLayout")

/** The pane drag in progress inside a [MultiPaneLayout], or null. [MultiPaneLayout] provides it to its panes. */
val LocalDragState: ProvidableCompositionLocal<MutableState<DragState?>> = compositionLocalOf { mutableStateOf(null) }

/**
 * Represents a potential drop target during a drag operation.
 * This would be used for the "preview" ghosting.
 */
sealed class DropTarget {
    /**
     * Drop the pane as a new tab of the tabbed node [targetNodeId], before or after its tab [otherId] (with no
     * [otherId]: first or last).
     */
    data class Tabbed(
        override val rect: RectInWindow,
        /** Before or after [otherId]. */
        val type: Kind,
        /** The id of the tabbed node that gets the new tab. */
        override val targetNodeId: String,
        /** The id of the tab (pane) the new tab goes next to; null puts it first or last. */
        val otherId: String? = null
    ) : DropTarget() {
        /** Where the new tab goes. */
        enum class Kind { BEFORE, AFTER }

        override fun previewRect(): RectInWindow = when (type) {
            DropTarget.Tabbed.Kind.BEFORE -> RectInWindow(Rect(rect.left, rect.top, rect.left + 5, rect.bottom))
            DropTarget.Tabbed.Kind.AFTER -> RectInWindow(Rect(rect.right - 5, rect.top, rect.right, rect.bottom))
        }

        override fun toString(): String = "DropTarget.Tabbed $type $targetNodeId $otherId $rect"
    }

    /** Drop the pane beside a node, splitting the space it had: on its left, right, top or bottom. */
    data class Split(
        override val rect: RectInWindow,
        /** The side the pane goes on. */
        val type: Kind,
        /** The id of the node that is split: a tabbed node, or the split that holds [otherId]. */
        override val targetNodeId: String,
        /** When [targetNodeId] is a split, the id of its child that is split. */
        val otherId: String? = null
    ) : DropTarget() {
        /** The side the dropped pane goes on. */
        enum class Kind { LEFT, RIGHT, TOP, BOTTOM }

        override fun previewRect(): RectInWindow = when (type) {
            Kind.LEFT -> RectInWindow(Rect(rect.left, rect.top, rect.left + rect.width / 2, rect.bottom))
            Kind.RIGHT -> RectInWindow(Rect(rect.left + rect.width / 2, rect.top, rect.right, rect.bottom))
            Kind.TOP -> RectInWindow(Rect(rect.left, rect.top, rect.right, rect.top + rect.height / 2))
            Kind.BOTTOM -> RectInWindow(Rect(rect.left, rect.top + rect.height / 2, rect.right, rect.bottom))
        }

        override fun toString(): String = "DropTarget.Split $type $targetNodeId $otherId $rect"
    }

    /** Drop the pane as a new child of the split [targetNodeId], before or after its child [otherId]. */
    data class Reorder(
        override val rect: RectInWindow,
        /** Before or after [otherId]. */
        val type: Kind,
        /** The id of the split that gets the new child. */
        override val targetNodeId: String,
        /** The id of the child the new one goes next to. */
        val otherId: String? = null
    ) : DropTarget() {
        /** Where the new child goes. */
        enum class Kind { BEFORE, AFTER }

        override fun previewRect(): RectInWindow = when (type) {
            Kind.BEFORE -> RectInWindow(Rect(rect.left, rect.top, rect.right, rect.top + rect.height / 2))
            Kind.AFTER -> RectInWindow(Rect(rect.left, rect.top + rect.height / 2, rect.right, rect.bottom))
        }

        override fun toString(): String = "DropTarget.Reorder $type $targetNodeId $otherId $rect"
    }

    /** The area of the window the drop applies to (a tab or a pane's content). */
    abstract val rect: RectInWindow

    /** The id of the layout node the pane is dropped into. */
    abstract val targetNodeId: String?

    /**
     * Returns the preview rectangle in window coordinates for this drop target.
     */
    abstract fun previewRect(): RectInWindow
}

/**
 * The main composable for the multi-window tiled layout.
 * Manages the root layout node and global drag state.
 * @param layoutState The MultiPaneLayoutState.
 * @param topRow Content shown above the panes, for example a toolbar.
 * @param modifier Modifier for the overall layout.
 * @param splitterThickness The thickness of the splitters.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MultiPaneLayout(
    layoutState: MultiPaneLayoutState,
    topRow:  @Composable ColumnScope.() -> Unit = {},
    modifier: Modifier = Modifier,
    splitterThickness: Dp = 8.dp
) {
    // use the caller's state directly, so a different layoutState passed later takes effect
    val state = layoutState
    // dragState is now the MutableState<DragState> object
    val dragState: MutableState<DragState?> = remember { mutableStateOf(null) }

    // State for the potential drop target (for preview ghosting)
    var potentialDropTarget by remember { mutableStateOf<DropTarget?>(null) }

    // State to hold the LayoutCoordinates of the root Box (MultiWindowLayout itself)
    var rootLayoutCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

    Column(
        modifier = modifier
    ) {
        topRow.invoke(this)
        // Provide the MutableState<DragState> object to all children via CompositionLocal
        CompositionLocalProvider(LocalDragState provides dragState) { // Corrected: Provides the MutableState object
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { coordinates ->
                        rootLayoutCoordinates = coordinates // Capture coordinates of the root Box
                    }
                    // Global safety net: detect when all pointers are released while drag is active.
                    // This handles cases where detectDragGestures' onDragEnd/onDragCancel don't fire
                    // (e.g., composable teardown during drag due to layout recomposition).
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Final)
                                if (dragState.value != null) {
                                    val allReleased = event.changes.all { !it.pressed }
                                    if (allReleased) {
                                        // All pointers released — force clear the drag overlay
                                        dragState.value = null
                                        potentialDropTarget = null
                                    }
                                }
                            }
                        }
                    }
            ) {
                // Render the actual layout
                LayoutNodeRenderer(
                    state = state,
                    node = state.rootLayout,
                    splitterThickness = splitterThickness,
                    onSplitterDrag = { splitId, newWeights ->
                        val newLayout = state.updateSplitWeights(state.rootLayout, splitId, newWeights)
                        state.setRootLayout(newLayout)
                    },
                    onPaneDragStart = { paneId, title, content, initialTouchOffsetInPane, initialTouchScreenPosition, paneBounds ->
                        dragState.value = DragState( // Corrected: Update the value of the MutableState
                            isDragging = true,
                            draggedPaneId = paneId,
                            initialTouchOffsetInPane = initialTouchOffsetInPane,
                            currentTouchScreenPosition = initialTouchScreenPosition,
                            paneContent = content,
                            paneTitle = title,
                            paneBounds = paneBounds // Pass the pane size
                        )
                    },
                    onPaneDrag = onPaneDrag@{ currentScreenPosition ->
                        val ds = dragState.value ?: return@onPaneDrag
                        val localDragPos = rootLayoutCoordinates?.screenToLocal(currentScreenPosition.value) ?: Offset.Zero
                        val winDragPos = rootLayoutCoordinates?.localToWindow(localDragPos) ?: Offset.Zero
                        val updatedDs = ds.copy(currentTouchScreenPosition = currentScreenPosition)
                        dragState.value = updatedDs
                        // Calculate potential drop target based on current drag position and pane bounds
                        val draggedPaneId = updatedDs.draggedPaneId ?: return@onPaneDrag
                        val dt = state.calculateDropTarget(
                            rootLayout = state.rootLayout,
                            draggedPaneId = draggedPaneId,
                            currentDragPositionInWindow = OffsetInWindow(winDragPos)
                        )
                        potentialDropTarget = dt
                    },
                    onPaneDragEnd = {
                        // Capture state before clearing — clearing first ensures the overlay
                        // is removed before applyDrop triggers a layout recomposition.
                        val ds = dragState.value
                        val dt = potentialDropTarget
                        dragState.value = null
                        potentialDropTarget = null
                        if (ds != null && dt != null && ds.draggedPaneId != null) {
                            try {
                                state.applyDrop(
                                    root = state.rootLayout,
                                    draggedPaneId = ds.draggedPaneId,
                                    draggedPaneContent = ds.paneContent!!,
                                    draggedPaneTitle = ds.paneTitle,
                                    dropTarget = dt
                                )
                            } catch (e: Exception) {
                                log.logError(e) { "applyDrop failed: ${e.message}" }
                            }
                        }
                    }
                )

                // Render the floating dragged pane visual
                val ds = dragState.value
                if (null != ds && ds.isDragging && ds.draggedPaneId != null) {
                    val winOffset = rootLayoutCoordinates?.positionOnScreen() ?: Offset.Zero
                    val renderPositionScreen = ds.currentTouchScreenPosition.value - ds.initialTouchOffsetInPane
                    // Animate the position of the dragged pane visual
                    // The target value is the absolute screen position of the pane's top-left
                    val animatedOffsetInScreen by animateOffsetAsState(
                        targetValue = renderPositionScreen,
                        animationSpec = tween(durationMillis = 50), // Smooth movement
                        label = "draggedPaneOffsetAnimation"
                    )
                    // Convert window coordinates to local coordinates relative to the root Box
                    val localOffset = rootLayoutCoordinates?.screenToLocal(animatedOffsetInScreen) ?: Offset.Zero
                    // Use Box instead of Surface to avoid intercepting pointer events
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(localOffset.x.roundToInt(), localOffset.y.roundToInt()) }
                            .zIndex(100f) // Ensure it's on top
                            .alpha(0.7f) // Semi-transparent
                            .graphicsLayer {
                                shadowElevation = 8.dp.toPx()
                                scaleX = 1.05f
                                scaleY = 1.05f
                            }
                            // Use the actual pane size for the floating visual
                            .width(with(LocalDensity.current) { ds.paneBounds.width.toDp() })
                            .height(with(LocalDensity.current) { ds.paneBounds.height.toDp() })
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .border(1.dp, MaterialTheme.colorScheme.primary)
                        ) {
                            Text(
                                text = ds.paneTitle,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(8.dp)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Drop ${potentialDropTarget}  PointerPosInWindow: ${ds.currentTouchScreenPosition.value - winOffset}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                        }
                    }
                }

                potentialDropTarget?.let { target ->
                    // Convert target rect bounds from window coordinates to local coordinates of the root Box
                    val offset = rootLayoutCoordinates?.localToWindow(Offset.Zero) ?: Offset.Zero
                    val rectInWindow = target.previewRect()
                    val localRect = rectInWindow.value.translate(offset * -1f)
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(localRect.left.roundToInt(), localRect.top.roundToInt()) }
                            .size(with(LocalDensity.current) { localRect.width.toDp() }, with(LocalDensity.current) { localRect.height.toDp() })
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                            .border(2.dp, MaterialTheme.colorScheme.primary)
                            .zIndex(99f) // Below dragged pane, above regular content
                    )
                }
            }
        }
    }
}

/**
 * Icons used by [MultiPaneLayout].
 *
 * @property Close the icon of the close button on each tab.
 */
interface MultiPaneLayoutIcons {
    val Close: ImageVector
}

/** Look of a [MultiPaneLayout]. */
interface MultiPaneLayoutTheme {
    /** The icons it uses. */
    val icons: MultiPaneLayoutIcons
}

/** The default icons (a Material-style close cross). */
object MultiPaneLayoutIconsDefault : MultiPaneLayoutIcons {
    private var _Close: ImageVector? = null
    override val Close: ImageVector
        get() {
            if (_Close != null) {
                return _Close!!
            }
            _Close = ImageVector.Builder(
                name = "Close",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 960f,
                viewportHeight = 960f
            ).apply {
                path(
                    fill = SolidColor(Color.Black),
                    fillAlpha = 1.0f,
                    stroke = null,
                    strokeAlpha = 1.0f,
                    strokeLineWidth = 1.0f,
                    strokeLineCap = StrokeCap.Butt,
                    strokeLineJoin = StrokeJoin.Miter,
                    strokeLineMiter = 1.0f,
                    pathFillType = PathFillType.NonZero
                ) {
                    moveTo(256f, 760f)
                    lineToRelative(-56f, -56f)
                    lineToRelative(224f, -224f)
                    lineToRelative(-224f, -224f)
                    lineToRelative(56f, -56f)
                    lineToRelative(224f, 224f)
                    lineToRelative(224f, -224f)
                    lineToRelative(56f, 56f)
                    lineToRelative(-224f, 224f)
                    lineToRelative(224f, 224f)
                    lineToRelative(-56f, 56f)
                    lineToRelative(-224f, -224f)
                    close()
                }
            }.build()
            return _Close!!
        }
}

/** The default theme, with [MultiPaneLayoutIconsDefault]. */
object MultiPaneLayoutThemeDefault : MultiPaneLayoutTheme {
    override val icons: MultiPaneLayoutIcons = MultiPaneLayoutIconsDefault
}

/**
 * The state of a [MultiPaneLayout]: its tree of splits, tabbed nodes and panes ([rootLayout]). Changing it through
 * these functions redraws the layout; the user's drags and drops, splitter moves, tab selections and tab closes change
 * it too.
 */
@Stable
class MultiPaneLayoutState(
    initialLayout: LayoutNode = LayoutNode.Empty,
    /** The look of the layout. */
    val theme: MultiPaneLayoutTheme = MultiPaneLayoutThemeDefault,
    /** Called with the new tree each time the layout changes. */
    var onLayoutChanged: (LayoutNode) -> Unit = {}
) {
    private var _rootLayout by mutableStateOf(initialLayout)

    /** The current tree of splits, tabbed nodes and panes. */
    val rootLayout: LayoutNode get() = _rootLayout

    /** Replaces the whole tree, and calls [onLayoutChanged]. */
    fun setRootLayout(value: LayoutNode) {
        _rootLayout = value
        // update paneBoundsMap to only contain the ids in layout
//        val currentPaneIds = getAllLayoutAndPaneIds()
//        val mapPaneIds = paneBoundsMap.keys.map { it.second }.toSet()
//        val stalePaneIds = mapPaneIds - currentPaneIds
//        if (stalePaneIds.isNotEmpty()) {
//            paneBoundsMap.keys.removeAll { it.second in stalePaneIds }
//        }
        onLayoutChanged.invoke(value)
    }

    /**
     * Recursively updates the weights of a specific Split node in the layout tree.
     * Returns a new LayoutNode tree with the updated split.
     */
    internal fun updateSplitWeights(
        root: LayoutNode,
        splitIdToUpdate: String,
        newWeights: List<Float>
    ): LayoutNode {
        return when (root) {
            is LayoutNode.Empty -> error("Should not be possible")
            is LayoutNode.Split -> {
                if (root.id == splitIdToUpdate) {
                    root.copy(weights = newWeights)
                } else {
                    root.copy(children = root.children.map {
                        updateSplitWeights(it, splitIdToUpdate, newWeights)
                    })
                }
            }

            is LayoutNode.Tabbed -> root
        }
    }

    /** The ids of all panes in the layout. */
    fun getAllPaneIds(): Set<String> {
        val ids = mutableSetOf<String>()
        val queue = mutableListOf<LayoutNode>(rootLayout)

        while (queue.isNotEmpty()) {
            when (val currentNode = queue.removeAt(0)) {
                is LayoutNode.Empty -> Unit
                is LayoutNode.Split -> queue.addAll(currentNode.children)
                is LayoutNode.Tabbed -> currentNode.children.forEach { pane -> ids.add(pane.id) }
            }
        }
        return ids
    }

    /** The ids of all nodes (splits and tabbed nodes) and panes in the layout. */
    fun getAllLayoutAndPaneIds(): Set<String> {
        val ids = mutableSetOf<String>()
        val queue = mutableListOf<LayoutNode>(rootLayout)
        while (queue.isNotEmpty()) {
            val currentNode = queue.removeAt(0)
            ids.add(currentNode.id)
            when (currentNode) {
                is LayoutNode.Empty -> Unit
                is LayoutNode.Split -> queue.addAll(currentNode.children)
                is LayoutNode.Tabbed -> currentNode.children.forEach { pane -> ids.add(pane.id) }
            }
        }
        return ids
    }

    /** The pane with [paneId], or null. */
    fun findPaneOrNull(paneId: String): Pane? = rootLayout.findPaneOrNull { it.id == paneId }

    /** Adds [newPane] as a tab of the tabbed node [targetTabbedId], after its tab [afterId], and selects it. */
    fun addPane(targetTabbedId: String, afterId: String, newPane: Pane) {
        val dropTarget = DropTarget.Tabbed(
            rect = RectInWindow(Rect.Zero),
            type = DropTarget.Tabbed.Kind.AFTER,
            targetNodeId = targetTabbedId,
            otherId = afterId
        )
        val layout = rootLayout.insertPaneIntoLayout(newPane, dropTarget)
        setRootLayout(layout)
    }

    /**
     * adds the new Pane after the first found tabbed pane,
     * or as a tabbed pane if layout is currently empty
     */
    fun addPane(newPane: Pane) {
        if (rootLayout is LayoutNode.Empty) {
            setRootLayout(LayoutNode.Tabbed(children=listOf(newPane)))
        } else {
            rootLayout.findTabbedOrNull { true }?.let { tgt ->
                val afterId = tgt.children.last().id
                this.addPane(tgt.id, afterId, newPane)
            }
        }
    }

    /** Removes the pane [paneId]. A tabbed node or split left empty is removed, and a split left with one child is replaced by it. */
    fun removePane(paneId: String) {
        val (layoutWithoutDragged, _) = removePaneFromLayout(rootLayout, paneId)
        setRootLayout(layoutWithoutDragged ?: LayoutNode.Empty)
    }

    /** Selects tab [index] of the tabbed node [tabbedNodeId]. */
    fun selectTab(tabbedNodeId: String, index: Int) {
        setRootLayout(layoutWithSelectedTab(rootLayout, tabbedNodeId, index))
    }



    /**
     * The first split that matches [predicate], or null. Only splits that directly hold a tabbed node with panes are
     * tested, in pane order.
     */
    fun findSplitOrNull(predicate: (LayoutNode.Split) -> Boolean): LayoutNode.Split? = rootLayout.firstPaneOfOrNull { split, tabbed, pane ->
        if (null != split && predicate.invoke(split)) split else null
    }

    /**
     * Applies a drop operation to the layout tree.
     * This function orchestrates the removal of the dragged pane from its original location
     * and its insertion into the new location based on the drop target.
     *
     * @param root The current root of the LayoutNode tree.
     * @param draggedPaneId The ID of the pane that was dragged.
     * @param draggedPaneContent The Composable content of the dragged pane.
     * @param draggedPaneTitle The title of the dragged pane.
     * @param dropTarget The calculated DropTarget indicating where the pane should be dropped.
     * @return A new LayoutNode tree after applying the drop operation.
     */
    internal fun applyDrop(
        root: LayoutNode,
        draggedPaneId: String,
        draggedPaneContent: @Composable () -> Unit,
        draggedPaneTitle: String,
        dropTarget: DropTarget
    ) {
        val tgtId = when(dropTarget) {
            is DropTarget.Tabbed -> dropTarget.otherId
            is DropTarget.Split -> dropTarget.targetNodeId
            is DropTarget.Reorder -> dropTarget.targetNodeId
        }
        // If the drop target is NONE, or if the dragged pane is dropped onto itself, do nothing.
        if (draggedPaneId == tgtId) {
            return
        } else {
            // 1. Create the new pane object that will be inserted
            val newPane = Pane(id = draggedPaneId, title = draggedPaneTitle, content = draggedPaneContent)

            // 2. Remove the dragged pane from its original location
            val (layoutWithoutDragged, _) = removePaneFromLayout(root, draggedPaneId)
            val newLayout = layoutWithoutDragged ?: LayoutNode.Empty

            // 3. Check that ALL referenced node IDs still exist after removal.
            //    Both the targetNodeId and otherId could be invalidated if removing the
            //    pane collapsed its container out of the tree.
            val targetNodeId = dropTarget.targetNodeId
            val otherId = when (dropTarget) {
                is DropTarget.Tabbed -> dropTarget.otherId
                is DropTarget.Split -> dropTarget.otherId
                is DropTarget.Reorder -> dropTarget.otherId
            }
            val targetExists = targetNodeId != null && newLayout.containsNodeId(targetNodeId)
            val otherExists = otherId == null || newLayout.containsNodeId(otherId)

            if (targetExists && otherExists) {
                // 4. Insert the dragged pane into the new location
                val layout = newLayout.insertPaneIntoLayout(newPane, dropTarget)
                setRootLayout(layout)
            } else {
                // Target was invalidated — put the pane back into the layout
                val layout = newLayout.including(newPane)
                setRootLayout(layout)
            }
        }
    }

    /**
     * Recursively removes a pane from the layout tree.
     * Handles collapsing of splits if they become empty or have only one child after removal.
     *
     * @param parent The current node being traversed.
     * @param paneIdToRemove The ID of the pane to remove.
     * @return A Pair where:
     * - first: The new LayoutNode tree (or null if the current node was removed/collapsed).
     * - second: The Pane that was removed (or null if not found in this branch).
     */
    private fun removePaneFromLayout(
        parent: LayoutNode,
        paneIdToRemove: String
    ): Pair<LayoutNode?, Pane?> {
        return when (parent) {
            is LayoutNode.Empty -> error("Should not be possible")
            is LayoutNode.Split -> {
                var removedPane: Pane? = null
                val newChildren = mutableListOf<LayoutNode>()
                val newWeights = mutableListOf<Float>()

                parent.children.forEachIndexed { index, child ->
                    val (updatedChild, foundPane) = removePaneFromLayout(child, paneIdToRemove)
                    if (foundPane != null) {
                        removedPane = foundPane // Pane found in a child branch
                    }

                    if (updatedChild != null) {
                        newChildren.add(updatedChild)
                        newWeights.add(parent.weights[index]) // Keep original weight for remaining children
                    }
                }

                if (removedPane != null) {
                    // Logic to collapse the split if necessary
                    return when (newChildren.size) {
                        0 -> null to removedPane // Split is now empty, remove it
                        1 -> newChildren.first() to removedPane // Split has one child, promote the child
                        else -> parent.copy(children = newChildren, weights = newWeights) to removedPane // Split still valid
                    }
                } else {
                    parent to null // Pane is not found in this branch
                }
            }

            is LayoutNode.Tabbed -> {
                var removedPane: Pane? = null
                val newChildren = mutableListOf<Pane>()
                parent.children.forEachIndexed { index, child ->
                    if (child.id == paneIdToRemove) {
                        removedPane = child
                    } else {
                        newChildren.add(child)
                    }
                }
                when {
                    null == removedPane -> Pair(parent, null) // Pane is not found in this branch
                    else -> when (newChildren.size) {
                        0 -> Pair(null, removedPane) // Tabbed is empty, remove it
                        else -> Pair(parent.copy(
                            children = newChildren,
                            selectedTabIndex = parent.selectedTabIndex.coerceIn(0, newChildren.size - 1)
                        ), removedPane)
                    }
                }
            }
        }
    }


    /**
     * Calculates the potential drop target based on the current drag position.
     * This function determines which pane is being hovered over and which type of drop operation
     * (split, reorder) is implied by the cursor's position within that pane.
     *
     * @param rootLayout The current root of the LayoutNode tree.
     * @param draggedPaneId The ID of the pane currently being dragged.
     * @param currentDragPositionInWindow The current drag position in window coordinates.
     * @return A DropTarget object indicating the potential drop location, or null if no valid target.
     */
    internal fun calculateDropTarget(
        rootLayout: LayoutNode,
        draggedPaneId: String,
        currentDragPositionInWindow: OffsetInWindow,
    ): DropTarget? {
        // Iterate through all panes
        return rootLayout.firstPaneOfOrNull { split, tabbed, pane ->
            //if (draggedPaneId == pane.id) {
            //    null
            //} else {
            when {
                (true == pane.tabBounds?.contains(currentDragPositionInWindow)) -> calculateDropTargetTabbed(tabbed, pane, currentDragPositionInWindow)
                (true == pane.contentBounds?.contains(currentDragPositionInWindow)) -> calculateDropTargetSplit(split, tabbed, pane, currentDragPositionInWindow)
                else -> null
            }
            //}
        }
    }

    internal fun calculateDropTargetTabbed(
        tabbed: LayoutNode.Tabbed,
        targetPane: Pane,
        currentDragPositionInWindow: OffsetInWindow,
    ): DropTarget? {
        val rect = targetPane.tabBounds!!
        val relativeX = (currentDragPositionInWindow.x - rect.left) / rect.width
        val threshold = 0.5f
        return when {
            relativeX < threshold -> DropTarget.Tabbed(rect, DropTarget.Tabbed.Kind.BEFORE, tabbed.id, targetPane.id)
            relativeX > (1f - threshold) -> DropTarget.Tabbed(rect, DropTarget.Tabbed.Kind.AFTER, tabbed.id, targetPane.id)
            else -> null
        }
    }

    internal fun calculateDropTargetSplit(
        split: LayoutNode.Split?,
        tabbed: LayoutNode.Tabbed,
        targetPane: Pane,
        currentDragPositionInWindow: OffsetInWindow
    ): DropTarget? {
        val rect = targetPane.contentBounds!!
        // Cursor is over this pane, now determine the specific drop zone
        val relativeX = (currentDragPositionInWindow.x - rect.left) / rect.width
        val relativeY = (currentDragPositionInWindow.y - rect.top) / rect.height
        // Define drop zone thresholds (e.g., 25% for split, 50% for reorder)
        val splitThreshold = 0.25f // 25% from edges for splitting
        val reorderThreshold = 0.5f // Middle 50% for reordering
        return when {
            // Split Left
            relativeX < splitThreshold -> DropTarget.Split(rect, DropTarget.Split.Kind.LEFT, tabbed.id)
            // Split Right
            relativeX > (1f - splitThreshold) -> DropTarget.Split(rect, DropTarget.Split.Kind.RIGHT, tabbed.id)
            // Split Top
            relativeY < splitThreshold -> DropTarget.Split(rect, DropTarget.Split.Kind.TOP, tabbed.id)
            // Split Bottom
            relativeY > (1f - splitThreshold) -> DropTarget.Split(rect, DropTarget.Split.Kind.BOTTOM, tabbed.id)
            // Reorder (middle zone)
            relativeX >= splitThreshold && relativeX <= (1f - splitThreshold) &&
                    relativeY >= splitThreshold && relativeY <= (1f - splitThreshold) -> when {
                null == split -> null
                else -> {
                    // Determine if reorder before or after based on orientation
                    if (split.orientation == SplitOrientation.Horizontal) {
                        if (relativeX < reorderThreshold) {
                            DropTarget.Reorder(rect, DropTarget.Reorder.Kind.BEFORE, split.id, tabbed.id)
                        } else {
                            DropTarget.Reorder(rect, DropTarget.Reorder.Kind.AFTER, split.id, tabbed.id)
                        }
                    } else { // Vertical orientation
                        if (relativeY < reorderThreshold) {
                            DropTarget.Reorder(rect, DropTarget.Reorder.Kind.BEFORE, split.id, tabbed.id)
                        } else {
                            DropTarget.Reorder(rect, DropTarget.Reorder.Kind.AFTER, split.id, tabbed.id)
                        }
                    }
                }
            }

            else -> null // No specific drop zone
        }
    }

    private fun layoutWithSelectedTab(root: LayoutNode, targetNodeId: String, index: Int): LayoutNode {
        return when (root) {
            is LayoutNode.Empty -> error("Should not be possible")
            is LayoutNode.Split -> if (root.id == targetNodeId) {
                root // id is a split not a tabbed
            } else {
                val newChildren = root.children.map { layoutWithSelectedTab(it, targetNodeId, index) }
                root.copy(children = newChildren)
            }

            is LayoutNode.Tabbed -> if (root.id == targetNodeId) root.copy(selectedTabIndex = index) else root
        }
    }

}

/**
 * Recursively renders a LayoutNode tree.
 * @param node The current LayoutNode to render.
 * @param splitterThickness Thickness of splitters.
 * @param onSplitterDrag Callback for when a splitter is dragged.
 * @param onPaneBoundsChanged Callback to report the global bounds of a pane.
 * @param onPaneDragStart Callback when a pane drag starts.
 * @param onPaneDrag Callback during a pane drag.
 * @param onPaneDragEnd Callback when a pane drag ends.
 * @param modifier Modifier for the current node.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LayoutNodeRenderer(
    state: MultiPaneLayoutState,
    node: LayoutNode,
    splitterThickness: Dp,
    onSplitterDrag: (String, List<Float>) -> Unit,
    onPaneBoundsChanged: (String, Boolean, Rect) -> Unit = { _, _, _ -> },
    onPaneDragStart: (String, String, @Composable () -> Unit, Offset, OffsetInScreen, RectInWindow) -> Unit,
    onPaneDrag: (OffsetInScreen) -> Unit,
    onPaneDragEnd: () -> Unit,
    modifier: Modifier = Modifier
) {

    // State to hold the LayoutCoordinates of the drag handle Surface
    val tabCoordinates = remember { mutableStateMapOf<Int, LayoutCoordinates?>() }
    when (node) {
        is LayoutNode.Empty -> Unit //do nothing
        is LayoutNode.Split -> {
            // Ensure weights sum to 1 for correct proportional distribution
            val totalWeight = node.weights.sum()
            val normalizedWeights = node.weights.map { it / totalWeight }

            // Local mutable copy of weights that updates synchronously within drag callbacks.
            // This prevents fast-drag overshoot caused by multiple drag events reading the
            // same stale node.weights before recomposition propagates updated weights.
            val localWeights = remember { mutableStateListOf<Float>() }
            // Sync local weights when node.weights changes (e.g., after recomposition)
            LaunchedEffect(node.weights) {
                localWeights.clear()
                localWeights.addAll(node.weights)
            }

            // Track the parent container size for the drag ratio calculation.
            var parentSize by remember { mutableStateOf(IntSize.Zero) }
            val numSplitters = node.children.size - 1
            val splitterThicknessPx = with(LocalDensity.current) { splitterThickness.roundToPx() }
            val totalSplitterPx = numSplitters * splitterThicknessPx

            if (node.orientation == SplitOrientation.Horizontal) {
                Row(
                    modifier = modifier
                        .fillMaxSize()
                        .onSizeChanged { parentSize = it }
                ) {
                    node.children.forEachIndexed { index, child ->
                            LayoutNodeRenderer(
                                state = state,
                                node = child,
                                splitterThickness = splitterThickness,
                                onSplitterDrag = onSplitterDrag,
                                onPaneBoundsChanged = onPaneBoundsChanged,
                                onPaneDragStart = onPaneDragStart,
                                onPaneDrag = onPaneDrag,
                                onPaneDragEnd = onPaneDragEnd,
                                modifier = Modifier
                                    .weight(normalizedWeights[index])
                            )
                            if (index < node.children.size - 1) {
                                Splitter(
                                    orientation = SplitOrientation.Vertical,
                                    thickness = splitterThickness,
                                    onDrag = { dragAmount ->
                                        val weightedArea = (parentSize.width - totalSplitterPx).toFloat()
                                        if (weightedArea <= 0f || localWeights.size <= index + 1) return@Splitter
                                        val deltaWeight = dragAmount / weightedArea
                                        localWeights[index] = (localWeights[index] + deltaWeight).coerceAtLeast(0.01f)
                                        localWeights[index + 1] = (localWeights[index + 1] - deltaWeight).coerceAtLeast(0.01f)
                                        onSplitterDrag(node.id, localWeights.toList())
                                    }
                                )
                            }
                    }
                }
            } else { // Vertical Split
                Column(
                    modifier = modifier
                        .fillMaxSize()
                        .onSizeChanged { parentSize = it }
                ) {
                    node.children.forEachIndexed { index, child ->
                            LayoutNodeRenderer(
                                state = state,
                                node = child,
                                splitterThickness = splitterThickness,
                                onSplitterDrag = onSplitterDrag,
                                onPaneBoundsChanged = onPaneBoundsChanged,
                                onPaneDragStart = onPaneDragStart,
                                onPaneDrag = onPaneDrag,
                                onPaneDragEnd = onPaneDragEnd,
                                modifier = Modifier
                                    .weight(normalizedWeights[index])
                            )
                            if (index < node.children.size - 1) {
                                Splitter(
                                    orientation = SplitOrientation.Horizontal,
                                    thickness = splitterThickness,
                                    onDrag = { dragAmount ->
                                        val weightedArea = (parentSize.height - totalSplitterPx).toFloat()
                                        if (weightedArea <= 0f || localWeights.size <= index + 1) return@Splitter
                                        val deltaWeight = dragAmount / weightedArea
                                        localWeights[index] = (localWeights[index] + deltaWeight).coerceAtLeast(0.01f)
                                        localWeights[index + 1] = (localWeights[index + 1] - deltaWeight).coerceAtLeast(0.01f)
                                        onSplitterDrag(node.id, localWeights.toList())
                                    }
                                )
                            }
                    }
                }
            }
        }

        is LayoutNode.Tabbed -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(0.dp)
                    .border(width = Dp.Hairline, color = MaterialTheme.colorScheme.onBackground)
            ) {
                if (node.children.isNotEmpty()) {
                    val selectedTabIndex = node.selectedTabIndex.coerceIn(0, node.children.size - 1)
                    SecondaryScrollableTabRow(
                        edgePadding = 0.dp,
                        selectedTabIndex = selectedTabIndex,
                        indicator = {
                            TabRowDefaults.SecondaryIndicator(
                                modifier = Modifier.tabIndicatorOffset(
                                    selectedTabIndex = selectedTabIndex,
                                    matchContentSize = false // Set to true if you want the indicator to match text width instead of tab width
                                )
                            )
                        },
//                        indicator = @Composable { tabPositions ->
//                            TabRowDefaults.SecondaryIndicator(
//                                Modifier.tabIndicatorOffset(tabPositions[selectedTabIndex.coerceIn(0,tabPositions.size-1)])
//                            )
//                        },
                        modifier = Modifier
                            //.border(width = Dp.Hairline, color = Color.Red)
                            .height(30.dp)
                            .padding(0.dp)
                            .fillMaxWidth()
                    ) {
                        node.children.forEachIndexed { idx, pane ->
                            key(node, pane.id) {
                                Tab(
                                    selected = node.selectedTabIndex == idx,
                                    onClick = {
                                        state.selectTab(node.id, idx)
                                    },
                                    content = {
                                        Row {
                                            TooltipBox(
                                                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
                                                tooltip = {
                                                    PlainTooltip { Text(pane.id) }
                                                },
                                                state = rememberTooltipState()
                                            ) {
                                                Text(text = pane.title)
                                            }
                                            Icon(
                                                imageVector = state.theme.icons.Close,
                                                contentDescription = "Close ${pane.title}",
                                                modifier = Modifier
                                                    .clickable { state.removePane(pane.id) }
                                                    .size(15.dp)
                                            )
                                        }
                                    },
                                    modifier = Modifier
                                        .border(width = Dp.Hairline, color = MaterialTheme.colorScheme.onBackground)
                                        .height(30.dp)
                                        .padding(5.dp)
                                        .onPlaced { layoutCoordinates ->
                                            tabCoordinates[idx] = layoutCoordinates
                                            val inWindow = layoutCoordinates.boundsInWindow()
                                            pane.tabBounds = RectInWindow(inWindow)
                                        }
                                        .pointerInput(node.id) { // Use child.id as key to restart detector if ID changes
                                            detectDragGestures(
                                                onDragStart = { initialTouchOffsetInSurface ->
                                                    val tabCoords = tabCoordinates[idx]
                                                    if (tabCoords == null) {
                                                        log.logWarning { "dragHandleCoordinates is null on drag start for pane ${pane.id}" }
                                                        return@detectDragGestures // Cannot proceed without coordinates
                                                    }
                                                    // Get the absolute screen position of where the touch started
                                                    // convert the local touch offset in handle to window coordinates
                                                    val initialTouchScreenPosition = OffsetInScreen(tabCoords.localToScreen(initialTouchOffsetInSurface))
                                                    val initialTouchWindowPosition = tabCoords.localToWindow(initialTouchOffsetInSurface)
                                                    // Get the absolute screen bounds of the *entire pane*
                                                    // Use the stored paneBoundsInWindow, which is updated by the outer Card's onGloballyPositioned
                                                    // Calculate the offset from the *pane's* top-left to the initial touchpoint
                                                    val offsetRelativeToPaneTopLeft = initialTouchWindowPosition - pane.tabBounds!!.value.topLeft
                                                    onPaneDragStart(
                                                        pane.id,
                                                        pane.title,
                                                        pane.content,
                                                        offsetRelativeToPaneTopLeft, // Corrected: Offset from pane's top-left to touch point
                                                        initialTouchScreenPosition, // Absolute screen position of touch
                                                        pane.contentBounds ?: RectInWindow(Rect.Zero)
                                                    )
                                                },
                                                onDrag = { change: PointerInputChange, _: Offset ->
                                                    val tabCoords = tabCoordinates[idx]
                                                    if (tabCoords == null) {
                                                        log.logWarning { "dragHandleCoordinates is null on drag for pane ${pane.id}" }
                                                        return@detectDragGestures // Cannot proceed without coordinates
                                                    }
                                                    val currentScreenPosition = OffsetInScreen(tabCoords.localToScreen(change.position))
                                                    // Update the current drag position based on pointer changes
                                                    onPaneDrag(currentScreenPosition)
                                                    change.consume() // Consume the event so it doesn't propagate
                                                },
                                                onDragEnd = {
                                                    onPaneDragEnd()
                                                },
                                                onDragCancel = { onPaneDragEnd() }
                                            )
                                        },
                                )
                            }
                        }
                    }
                    // Pane Content
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .padding(0.dp)
                            .border(width = Dp.Hairline, color = MaterialTheme.colorScheme.onBackground)
                            .onGloballyPositioned { coordinates ->
                                val contentBounds = RectInWindow(coordinates.boundsInWindow())
                                node.children.forEach { it.contentBounds = contentBounds }
                            }
                    ) {
                        node.children.getOrNull(node.selectedTabIndex)?.content()
                    }
                }
            }
        }
    }
}
