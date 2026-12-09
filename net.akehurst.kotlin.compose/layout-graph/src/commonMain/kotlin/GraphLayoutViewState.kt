package net.akehurst.kotlin.compose.layout.graph

import androidx.compose.ui.geometry.Offset

/** Pan and zoom of a graph view: drawn at offset + zoom * position. */
data class GraphLayoutViewState(
    /** Scale of the drawing: 1 draws one dp of the layout as one dp on screen. */
    val zoom: Float = 1f,
    /** Where the layout's origin is drawn in the view, in pixels. */
    val offset: Offset = Offset.Zero
)
