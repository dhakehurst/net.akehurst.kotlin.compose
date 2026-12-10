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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import net.akehurst.kotlin.compose.layout.graph.CompoundGraphLayoutColors
import net.akehurst.kotlin.compose.layout.graph.CompoundGraphLayoutView
import net.akehurst.kotlin.compose.layout.graph.EdgeContentPosition
import net.akehurst.kotlin.compose.layout.graph.EdgeRouting
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundEdge
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraph
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraphState
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundNode
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutEdgeContent
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutEdgeText
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutViewState
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** While the pointer is over an edge's label, the view draws a highlight under that edge, and only that edge. */
@OptIn(ExperimentalTestApi::class) // captureToImage, performMouseInput, as in the other view tests of this module
class test_EdgeHighlightOnLabelHover {

    private val outDir = File("../.gradle-build/layout-graph-demo/edge-highlight").also { it.mkdirs() }
    private val highlight = Color(0xFF00C853)

    private fun state(): GraphLayoutCompoundGraphState {
        val root = GraphLayoutCompoundGraph("root")
        listOf("A", "B", "C").forEach { root.nodes[it] = GraphLayoutCompoundNode(it) }
        root.edges["e1"] = GraphLayoutCompoundEdge("e1", "A", "B")
        root.edges["e2"] = GraphLayoutCompoundEdge("e2", "A", "C")
        return GraphLayoutCompoundGraphState(id = "edge-highlight", routing = EdgeRouting.RECTILINEAR, root = root).also { s ->
            listOf("A", "B", "C").forEach { id -> s.addNodeContent(id) { _ -> Box(Modifier.size(100.dp, 50.dp).border(1.dp, Color.Black)) } }
            listOf("e1", "e2").forEach { id ->
                val label = GraphLayoutEdgeText(EdgeContentPosition.END) { Box(Modifier.testTag("label-$id").size(30.dp, 12.dp).background(Color.LightGray)) }
                s.addEdgeContent(id, GraphLayoutEdgeContent(texts = listOf(label)))
            }
        }
    }

    private fun highlightPixels(img: BufferedImage): Int {
        val argb = highlight.toArgb()
        fun close(v: Int) = listOf(16, 8, 0).all { 40 >= abs(((v shr it) and 0xFF) - ((argb shr it) and 0xFF)) }
        return (0 until img.width).sumOf { x -> (0 until img.height).count { y -> close(img.getRGB(x, y)) } }
    }

    @Test
    fun hovering_a_label_highlights_its_edge() = runComposeUiTest {
        val s = state()
        setContent {
            Box(Modifier.testTag("root").fillMaxSize().background(Color.White)) {
                CompoundGraphLayoutView(
                    s, GraphLayoutViewState(zoom = 1f, offset = Offset(20f, 20f)), { _, _ -> }, Modifier.fillMaxSize(),
                    colors = CompoundGraphLayoutColors(edgeHighlight = highlight)
                )
            }
        }
        waitForGraphLayout()
        val before = highlightPixels(onNodeWithTag("root").captureToImage().toAwtImage())
        assertEquals(0, before, "highlight drawn before any hover")

        onNodeWithTag("label-e1", useUnmergedTree = true).performMouseInput { moveTo(center) }
        waitForIdle()
        val img = onNodeWithTag("root").captureToImage().toAwtImage()
        ImageIO.write(img, "png", File(outDir, "hover-e1.png"))
        // A halo along e1 (at least 50 dp long and a few dp wide), behind its label too.
        assertTrue(200 < highlightPixels(img), "no highlight after hovering e1's label")

        onNodeWithTag("root").performMouseInput { moveTo(Offset(1f, 1f)) }
        waitForIdle()
        assertEquals(0, highlightPixels(onNodeWithTag("root").captureToImage().toAwtImage()), "highlight stays after the pointer left")
    }
}
