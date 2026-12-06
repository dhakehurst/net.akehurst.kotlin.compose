package net.akehurst.kotlin.compose.layout.graph

import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Pinch/drag to pan and zoom, and the scroll wheel to zoom about the pointer, within [zoomLimits]
 * (min, max). [onViewChanged] is called with each new view; [currentView] and [zoomLimits] are read
 * at each event, so they follow the latest values.
 */
internal fun Modifier.panAndZoomGestures(
    currentView: () -> GraphLayoutViewState,
    zoomLimits: () -> Pair<Float, Float>,
    onViewChanged: (GraphLayoutViewState) -> Unit,
): Modifier = this
    .pointerInput(Unit) {
        detectTransformGestures { centroid, pan, zoom, _ ->
            val current = currentView()
            val (minZoom, maxZoom) = zoomLimits()
            val next = applyPanAndZoomGesture(
                state = current,
                centroid = centroid,
                pan = pan,
                zoomChange = zoom,
                minZoom = minZoom,
                maxZoom = maxZoom,
            )
            if (next != current) onViewChanged(next)
        }
    }
    .pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                if (event.type == PointerEventType.Scroll) {
                    val change = event.changes.firstOrNull() ?: continue
                    // The scroll zooms this view, so a scrolling parent must not scroll as well.
                    event.changes.forEach { it.consume() }
                    val scale = zoomFactorFromScrollDelta(
                        deltaY = change.scrollDelta.y,
                        // this pointer input's density, which follows the current one
                        density = this.density
                    )
                    val current = currentView()
                    val (minZoom, maxZoom) = zoomLimits()
                    val next = zoomAboutPointer(
                        state = current,
                        pointer = change.position,
                        targetZoom = current.zoom * scale,
                        minZoom = minZoom,
                        maxZoom = maxZoom,
                    )
                    if (next != current) onViewChanged(next)
                }
            }
        }
    }
