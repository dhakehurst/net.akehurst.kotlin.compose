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

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import kotlin.math.round

/** A part of one side of a node, from [start] to [end] along it. */
internal data class SideSpan(val start: Double, val end: Double)

/**
 * Marks this element of a node's content as a place the node's ports must keep off, for example the name tab of a
 * diagram frame or the name compartment of a container.
 *
 * [CompoundGraphLayoutView] measures the element's box in the node and passes it to the layout
 * ([CompoundLayoutEngine.layout], `portKeepOutsById`). Where the box comes within reach of a side of the node (a
 * port there would cover it), the ports on that side, pinned to it with [GraphLayoutCompoundPort.side] or not, go
 * along the side past it, to the nearer free part; the node grows when the rest of the side is too short for them.
 * A node can mark several elements. Outside the content of a node of a [CompoundGraphLayoutView] it does nothing.
 *
 * Mark only what must stay clear and keeps its size when the node grows, such as the tab or the name text. A box that
 * covers the whole of a side, or leaves too little room at both ends of it for any port there (for example one that
 * fills the node's width with a small inset), does not block that side: its ports must go somewhere. The node grows
 * only for the part of a box within the node's own (measured) size, so a box whose size follows the node's size (for
 * example a fraction of its width) cannot make it grow without end, but its ports may not find room beside it.
 */
fun Modifier.portKeepOut(): Modifier = this then PortKeepOutElement

private data object PortKeepOutElement : ModifierNodeElement<PortKeepOutNode>() {
    override fun create(): PortKeepOutNode = PortKeepOutNode()

    // Nothing to update: the element has no parameters.
    override fun update(node: PortKeepOutNode) = Unit
    override fun InspectorInfo.inspectableProperties() {
        name = "portKeepOut"
    }
}

private class PortKeepOutNode :
    Modifier.Node(),
    GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode {
    private var reporter: PortKeepOutReporter? = null

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val current = currentValueOf(LocalPortKeepOutReporter)
        if (current !== reporter) reporter?.remove(this)
        reporter = current
        current?.put(this, coordinates)
    }

    override fun onDetach() {
        reporter?.remove(this)
        reporter = null
    }
}

/**
 * Collects the port keep-out boxes ([portKeepOut]) of one node's content and reports them, in the node's own
 * coordinates (pixels), with [onMeasured] while [active].
 */
internal class PortKeepOutReporter {
    /** The coordinates of the node's whole content box. */
    var nodeCoordinates: LayoutCoordinates? = null
    var onMeasured: (List<CompoundRect>) -> Unit = {}
    var active: Boolean = false
    private val boxes = LinkedHashMap<Any, LayoutCoordinates>()

    fun put(key: Any, coordinates: LayoutCoordinates) {
        boxes[key] = coordinates
        report()
    }

    fun remove(key: Any) {
        if (null != boxes.remove(key)) report()
    }

    fun report() {
        if (!active) return
        val node = nodeCoordinates?.takeIf { it.isAttached } ?: return
        val rects = boxes.values.filter { it.isAttached }.map { coordinates ->
            // Whole pixels: reported again each time the node moves (for example while the view pans), and noise in
            // the mapping between the two coordinates would otherwise start a new layout.
            val r = node.localBoundingBoxOf(coordinates, clipBounds = false)
            CompoundRect(round(r.left.toDouble()), round(r.top.toDouble()), round(r.right.toDouble()), round(r.bottom.toDouble()))
        }.sortedWith(compareBy({ it.left }, { it.top }, { it.right }, { it.bottom }))
        onMeasured(rects)
    }
}

/** The [PortKeepOutReporter] of the node whose content is being composed; null outside a [CompoundGraphLayoutView]. */
internal val LocalPortKeepOutReporter = staticCompositionLocalOf<PortKeepOutReporter?> { null }
