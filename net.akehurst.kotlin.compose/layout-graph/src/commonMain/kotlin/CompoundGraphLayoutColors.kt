package net.akehurst.kotlin.compose.layout.graph

import androidx.compose.runtime.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** The default [CompoundGraphLayoutColors.edgeHighlight]: the tessellation blue at one third opacity. */
private const val DEFAULT_EDGE_HIGHLIGHT = 0x553F7ACCL

/**
 * Colours used by [CompoundGraphLayoutView] for the things it draws itself.
 * Node content and edge symbols/labels are drawn by the caller and keep their own colours.
 *
 * The defaults are the colours the view has always used, so a light theme looks as before.
 */
data class CompoundGraphLayoutColors(
    /** Edge line colour, used when [GraphLayoutEdgeContent.lineColor] is null. */
    val edgeLine: Color = Color(0xFF444444),
    /**
     * While the pointer is over an edge's label, a halo of this colour is drawn under that edge's line and behind its
     * labels, to show which edge the label belongs to. [Color.Transparent] turns it off.
     */
    val edgeHighlight: Color = Color(DEFAULT_EDGE_HIGHLIGHT),
    /** Text and border of the placeholder shown for a node or edge with no content. */
    val error: Color = Color(0xFFD32F2F),
    /** Background of the placeholder shown for a node or edge with no content. */
    val errorBackground: Color = Color(0x22D32F2F),
    /** Dividing lines between the regions of a tessellated container. */
    val tessellationBorder: Color = Color(0xFF3F7ACC),
    /** Debug overlay: marker at the start of each edge. */
    val debugEdgeStart: Color = Color(0xFF2196F3),
    /** Debug overlay: marker at the end of each edge. */
    val debugEdgeEnd: Color = Color(0xFFD32F2F),
    /** Debug overlay: outlines of the measured node bounds, used in turn. Must not be empty. */
    val debugNodeBounds: List<Color> = listOf(
        Color(0xB36200EE),
        Color(0xB303DAC6),
        Color(0xB3FF6D00),
        Color(0xB32196F3),
        Color(0xB3D32F2F),
        Color(0xB34CAF50),
    ),
    /** Content-origin overlay: cross at the content origin of each container. */
    val contentOrigin: Color = Color(0xFFD32F2F),
) {
    init {
        require(debugNodeBounds.isNotEmpty()) { "debugNodeBounds must not be empty" }
    }
}

internal val LocalCompoundGraphLayoutColors = staticCompositionLocalOf { CompoundGraphLayoutColors() }

/**
 * Shown when a node has no entry in [GraphLayoutCompoundGraphState.nodeContentById].
 * Fills the node's allocated bounds so the missing content is immediately visible.
 */
@Composable
internal fun MissingNodeContent(nodeId: String) {
    val colors = LocalCompoundGraphLayoutColors.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(colors.errorBackground)
            .border(2.dp, colors.error)
            .padding(4.dp)
    ) {
        Text(
            text = "⚠ no content\n$nodeId",
            color = colors.error,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center
        )
    }
}
/**
 * Shown when an edge has no entry in [GraphLayoutCompoundGraphState.edgeContentById].
 * Appears as a small label at the edge route midpoint.
 * An edge with [GraphLayoutEdgeContent] but no texts/symbols is treated as intentionally plain.
 */
@Composable
internal fun MissingEdgeContent(edgeId: String) {
    val colors = LocalCompoundGraphLayoutColors.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .background(colors.errorBackground)
            .border(1.dp, colors.error)
            .padding(horizontal = 4.dp, vertical = 2.dp)
    ) {
        Text(
            text = "⚠ $edgeId",
            color = colors.error,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

/** The default `layoutErrorContent` of [CompoundGraphLayoutView]: the exception's message. */
@Composable
internal fun DefaultLayoutErrorContent(error: Throwable) {
    val colors = LocalCompoundGraphLayoutColors.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.errorBackground)
            .border(2.dp, colors.error)
            .padding(8.dp)
    ) {
        Text(
            text = "⚠ layout failed\n${error.message ?: error.toString()}",
            color = colors.error,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
