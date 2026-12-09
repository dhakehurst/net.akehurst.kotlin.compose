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

package net.akehurst.kotlin.compose.layout.graph.demo

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import net.akehurst.kotlin.compose.layout.graph.CompoundGraphLayoutView
import net.akehurst.kotlin.compose.layout.graph.EdgeRouting
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundEdge
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraph
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraphState
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundNode
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutEdgeContent
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutViewState
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * An edge on an edge is drawn ending on the edge as drawn, also when the view moves that edge's ends to the drawn
 * nodes and the edge bends (DIRECT routing).
 */
@OptIn(ExperimentalTestApi::class) // captureToImage, as in the other render tests of this module
class test_EdgesOnEdgesDrawn {

    private val outDir = File("../.gradle-build/layout-graph-demo/edges-on-edges").also { it.mkdirs() }
    private val hostColour = Color(0xFF00C853)
    private val onEdgeColour = Color(0xFFFF1744)

    private fun state(routing: EdgeRouting): GraphLayoutCompoundGraphState {
        val root = GraphLayoutCompoundGraph("root")
        listOf("A", "B", "C", "D").forEach { root.nodes[it] = GraphLayoutCompoundNode(it) }
        // A has two children, so B is not below A and e1 bends at its point in C's layer.
        root.edges["e1"] = GraphLayoutCompoundEdge("e1", "A", "B")
        root.edges["e3"] = GraphLayoutCompoundEdge("e3", "A", "D")
        root.edges["e2"] = GraphLayoutCompoundEdge("e2", "C", "e1", targetAlong = 0.25)
        return GraphLayoutCompoundGraphState(id = "edges-on-edges-$routing", routing = routing, root = root).also { s ->
            listOf("A", "B", "C", "D").forEach { id ->
                s.addNodeContent(id) { _ -> Box(Modifier.testTag("node-$id").size(100.dp, 50.dp).border(1.dp, Color.Black)) }
            }
            s.addEdgeContent("e1", GraphLayoutEdgeContent(lineColor = hostColour, lineWidth = 2f))
            s.addEdgeContent("e3", GraphLayoutEdgeContent(lineWidth = 2f))
            s.addEdgeContent("e2", GraphLayoutEdgeContent(lineColor = onEdgeColour, lineWidth = 2f))
        }
    }

    /** The pixels close to colour [c] (lines are anti-aliased, so a diagonal line has few pixels of exactly [c]). */
    private fun pixels(img: BufferedImage, c: Color): List<Pair<Int, Int>> {
        val argb = c.toArgb()
        fun channel(v: Int, shift: Int) = (v shr shift) and 0xFF
        fun close(v: Int) = listOf(16, 8, 0).all { 48 >= kotlin.math.abs(channel(v, it) - channel(argb, it)) }
        val list = mutableListOf<Pair<Int, Int>>()
        for (x in 0 until img.width) for (y in 0 until img.height) if (close(img.getRGB(x, y))) list += x to y
        return list
    }

    private fun distance(r: Rect, x: Int, y: Int): Double {
        val dx = maxOf(r.left - x, 0f, x - r.right).toDouble()
        val dy = maxOf(r.top - y, 0f, y - r.bottom).toDouble()
        return hypot(dx, dy)
    }

    private fun check(routing: EdgeRouting) {
        runComposeUiTest {
            val s = state(routing)
            setContent {
                Box(Modifier.testTag("root").fillMaxSize().background(Color.White)) {
                    CompoundGraphLayoutView(s, GraphLayoutViewState(zoom = 1f, offset = Offset(20f, 20f)), { _, _ -> }, Modifier.fillMaxSize())
                }
            }
            waitForGraphLayout()
            val img = onNodeWithTag("root").captureToImage().toAwtImage()
            ImageIO.write(img, "png", File(outDir, "$routing.png"))
            val c = onNodeWithTag("node-C", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val host = pixels(img, hostColour)
            val onEdge = pixels(img, onEdgeColour)
            assertTrue(host.isNotEmpty() && onEdge.isNotEmpty(), "$routing: both edges drawn")
            // The end of e2 away from C touches e1 as drawn (lines are 2 px wide).
            val (ex, ey) = onEdge.maxBy { (x, y) -> distance(c, x, y) }
            val gap = host.minOf { (x, y) -> hypot((x - ex).toDouble(), (y - ey).toDouble()) }
            assertTrue(2.0 >= gap, "$routing: e2's end ($ex, $ey) is $gap px from e1 as drawn")
        }
    }

    @Test
    fun direct_end_on_bent_edge_is_on_the_drawn_edge() = check(EdgeRouting.DIRECT)

    @Test
    fun rectilinear_end_on_edge_is_on_the_drawn_edge() = check(EdgeRouting.RECTILINEAR)
}
