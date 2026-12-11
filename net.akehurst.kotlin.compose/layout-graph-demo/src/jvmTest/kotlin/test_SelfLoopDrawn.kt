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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import net.akehurst.kotlin.compose.layout.graph.CompoundGraphLayoutView
import net.akehurst.kotlin.compose.layout.graph.EdgeContentPosition
import net.akehurst.kotlin.compose.layout.graph.EdgeRouting
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundEdge
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraph
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraphState
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundNode
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutEdgeContent
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutEdgeSymbol
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutEdgeText
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutViewState
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * A node A with a message to itself (a self loop) and one to B, as in a UML communication diagram. The loop is drawn
 * out of a side of A, and its label is placed beside the loop, clear of A.
 */
@OptIn(ExperimentalTestApi::class)
class test_SelfLoopDrawn {

    private companion object {
        /** Blue channel below this counts as a dark (line) pixel. */
        const val DARK = 128
    }

    private val outDir = File("../.gradle-build/layout-graph-demo/self-loop-renders").also { it.mkdirs() }

    private fun state(routing: EdgeRouting): GraphLayoutCompoundGraphState {
        val root = GraphLayoutCompoundGraph("root")
        root.nodes["A"] = GraphLayoutCompoundNode("A")
        root.nodes["B"] = GraphLayoutCompoundNode("B")
        root.edges["ab"] = GraphLayoutCompoundEdge("ab", "A", "B")
        root.edges["aa"] = GraphLayoutCompoundEdge("aa", "A", "A")
        return GraphLayoutCompoundGraphState("self", routing, root).also { s ->
            root.nodes.keys.forEach { id ->
                s.addNodeContent(id) { _ ->
                    Box(Modifier.testTag("node-$id").background(Color(0xFFEEEEFF)).border(1.dp, Color.Gray).padding(12.dp)) { Text("Object $id") }
                }
            }
            root.edges.keys.forEach { id ->
                val content = GraphLayoutEdgeContent(
                    endSymbol = GraphLayoutEdgeSymbol(pathPoints = listOf(Offset(0f, 0f), Offset(-10f, -5f), Offset(-10f, 5f)), fillColor = Color.DarkGray),
                    texts = listOf(
                        GraphLayoutEdgeText(EdgeContentPosition.MIDDLE) {
                            Box(Modifier.testTag("label-$id").background(Color.White)) { Text("1: $id()") }
                        }
                    )
                )
                s.addEdgeContent(id, content)
            }
        }
    }

    private fun check(routing: EdgeRouting) = runComposeUiTest {
        val s = state(routing)
        setContent {
            Box(Modifier.size(600.dp, 400.dp).background(Color.White).testTag("root")) {
                CompoundGraphLayoutView(s, GraphLayoutViewState(), { _, _ -> }, Modifier.fillMaxSize())
            }
        }
        waitForGraphLayout()
        val image = onNodeWithTag("root").captureToImage().toAwtImage()
        ImageIO.write(image, "png", File(outDir, "${routing.name.lowercase()}.png"))
        val node = onNodeWithTag("node-A", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val label = onNodeWithTag("label-aa", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(0f < label.width && 0f < label.height, "the loop's label is placed: $label")
        assertTrue(!label.overlaps(node), "the loop's label is beside the loop, not over A: $label, $node")
        val gap = with(density) { 60.dp.toPx() }
        assertTrue(label.left < node.right + gap && label.right > node.left - gap, "the label is near A: $label, $node")
        // The loop is drawn just right of A (A's other edge leaves its bottom): dark pixels there, beside A.
        val loopX = (node.right.toInt() + 2)..(node.right + with(density) { 30.dp.toPx() }).toInt()
        val loopY = node.top.toInt()..node.bottom.toInt()
        val dark = loopX.sumOf { x -> loopY.count { y -> DARK > (image.getRGB(x, y) and 0xFF) } }
        assertTrue(20 < dark, "the loop is drawn beside A ($dark dark pixels)")
    }

    @Test
    fun rectilinear_self_loop_and_its_label_are_drawn() = check(EdgeRouting.RECTILINEAR)

    @Test
    fun direct_self_loop_and_its_label_are_drawn() = check(EdgeRouting.DIRECT)
}
