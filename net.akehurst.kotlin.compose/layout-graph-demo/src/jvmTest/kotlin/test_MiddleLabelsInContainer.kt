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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import net.akehurst.kotlin.compose.layout.graph.CompoundGraphLayoutView
import net.akehurst.kotlin.compose.layout.graph.CompoundLayoutResult
import net.akehurst.kotlin.compose.layout.graph.EdgeContentPosition
import net.akehurst.kotlin.compose.layout.graph.EdgeRouting
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundEdge
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraph
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraphState
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundNode
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutEdgeContent
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutEdgeText
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutViewState
import net.akehurst.kotlin.compose.layout.graph.PlacedEdgeLabel
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * MIDDLE labels of edges inside a container stay inside the container's child area: container V holds A above B, both
 * 50 dp wide, and the edge A -> B has the middle text "SATISFIES", wider than the room between the edge and V's sides.
 * The view measures the label, the layout makes room for it (V grows), and the label is placed inside V's child area.
 */
@OptIn(ExperimentalTestApi::class) // captureToImage, as in the other render tests of this module
class test_MiddleLabelsInContainer {

    private val outDir = File("../.gradle-build/layout-graph-demo/middle-labels-in-container").also { it.mkdirs() }

    private fun state(routing: EdgeRouting): GraphLayoutCompoundGraphState {
        val root = GraphLayoutCompoundGraph("root")
        root.nodes["V"] = GraphLayoutCompoundNode("V")
        val v = GraphLayoutCompoundGraph("V")
        root.children["V"] = v
        listOf("A", "B").forEach { v.nodes[it] = GraphLayoutCompoundNode(it) }
        v.edges["ab"] = GraphLayoutCompoundEdge("ab", "A", "B")
        return GraphLayoutCompoundGraphState("container-${routing.name}", routing, root).also { s ->
            s.addNodeContent("V") { children ->
                Column(Modifier.testTag("node-V").border(1.dp, Color.DarkGray)) {
                    Text("V", Modifier.padding(4.dp))
                    Box(Modifier.padding(4.dp)) { children() }
                }
            }
            listOf("A", "B").forEach { id ->
                s.addNodeContent(id) { _ ->
                    Box(Modifier.size(50.dp, 30.dp).background(Color(0xFFEEEEFF)).border(1.dp, Color.Gray)) { Text(id) }
                }
            }
            val label = GraphLayoutEdgeText(EdgeContentPosition.MIDDLE) {
                Box(Modifier.background(Color.White)) { Text("SATISFIES") }
            }
            s.addEdgeContent("ab", GraphLayoutEdgeContent(texts = listOf(label)))
        }
    }

    private fun check(routing: EdgeRouting) = runComposeUiTest {
        val s = state(routing)
        var placed: Pair<CompoundLayoutResult, List<PlacedEdgeLabel>>? = null
        setContent {
            Box(Modifier.size(400.dp, 400.dp).background(Color.White).testTag("root")) {
                CompoundGraphLayoutView(
                    s, GraphLayoutViewState(), { _, _ -> }, Modifier.fillMaxSize(),
                    onEdgeLabelsPlaced = { layout, labels -> if (labels.isNotEmpty()) placed = layout to labels }
                )
            }
        }
        waitForGraphLayout()
        waitForIdle()
        ImageIO.write(onNodeWithTag("root").captureToImage().toAwtImage(), "png", File(outDir, "${routing.name.lowercase()}.png"))
        val (layout, labels) = assertNotNull(placed, "no labels placed")
        val area = layout.edgeAreaByEdgeId.getValue("ab")
        val label = labels.single { "ab" == it.edgeId }.bounds
        assertTrue(
            label.left >= area.left - 0.5 && label.top >= area.top - 0.5 && label.right <= area.right + 0.5 && label.bottom <= area.bottom + 0.5,
            "$routing: label $label is not inside V's child area $area"
        )
        // The label covers neither A nor B.
        listOf("A", "B").forEach { id ->
            val n = layout.nodeLayoutsById.getValue(id)
            val overlaps = label.left < n.globalX + n.width - 0.5 && n.globalX < label.right - 0.5 &&
                label.top < n.globalY + n.height - 0.5 && n.globalY < label.bottom - 0.5
            assertTrue(!overlaps, "$routing: label $label covers $id")
        }
    }

    @Test
    fun rectilinear() = check(EdgeRouting.RECTILINEAR)

    @Test
    fun direct() = check(EdgeRouting.DIRECT)
}
