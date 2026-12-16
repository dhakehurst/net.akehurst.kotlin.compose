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
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import net.akehurst.kotlin.compose.layout.graph.CompoundGraphLayoutOptions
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
import net.akehurst.kotlin.compose.layout.graph.InitialViewPlacement
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Edge labels wider than the nodes they sit between stay inside the drawing: a chain A -> B -> C laid out in one
 * column, nodes 50 dp wide, each edge with the middle text "SATISFIES". The view's drawing area includes the labels, so
 * with the view at its origin no label sticks out past the view's sides, and fitting the drawing to a view narrower
 * than the labels (but wider than the nodes) zooms out far enough to show the labels whole.
 */
@OptIn(ExperimentalTestApi::class) // captureToImage, as in the other render tests of this module
class test_EdgeLabelsInsideDrawing {

    private val outDir = File("../.gradle-build/layout-graph-demo/edge-labels-inside-drawing").also { it.mkdirs() }

    private fun state(routing: EdgeRouting): GraphLayoutCompoundGraphState {
        val root = GraphLayoutCompoundGraph("root")
        listOf("A", "B", "C").forEach { root.nodes[it] = GraphLayoutCompoundNode(it) }
        root.edges["ab"] = GraphLayoutCompoundEdge("ab", "A", "B")
        root.edges["bc"] = GraphLayoutCompoundEdge("bc", "B", "C")
        return GraphLayoutCompoundGraphState("chain-${routing.name}", routing, root).also { s ->
            root.nodes.keys.forEach { addNode(s, it) }
            root.edges.keys.forEach { addEdgeLabel(s, it) }
        }
    }

    private fun addNode(s: GraphLayoutCompoundGraphState, id: String) {
        s.addNodeContent(id) { _ ->
            Box(Modifier.testTag("node-$id").size(50.dp, 30.dp).background(Color(0xFFEEEEFF)).border(1.dp, Color.Gray)) { Text(id) }
        }
    }

    private fun addEdgeLabel(s: GraphLayoutCompoundGraphState, id: String) {
        val label = GraphLayoutEdgeText(EdgeContentPosition.MIDDLE) {
            Box(Modifier.testTag("label-$id").background(Color.White)) { Text("SATISFIES") }
        }
        s.addEdgeContent(id, GraphLayoutEdgeContent(texts = listOf(label)))
    }

    private fun check(routing: EdgeRouting, initialView: InitialViewPlacement) = runComposeUiTest {
        // Fitted, the view is narrower than the labels but wider than the nodes, so only the labels need it to zoom out.
        val (viewWidth, viewHeight) = if (InitialViewPlacement.FIT_AND_CENTRE == initialView) 60.dp to 400.dp else 400.dp to 300.dp
        val s = state(routing)
        setContent {
            // The view state follows the view, so it can be fitted and centred.
            var view by remember { mutableStateOf(GraphLayoutViewState()) }
            Box(Modifier.size(viewWidth, viewHeight).background(Color.White).testTag("root")) {
                CompoundGraphLayoutView(
                    s, view, { offset, zoom -> view = GraphLayoutViewState(zoom, offset) }, Modifier.fillMaxSize(),
                    initialView = initialView
                )
            }
        }
        waitForGraphLayout()
        waitForIdle()
        ImageIO.write(
            onNodeWithTag("root").captureToImage().toAwtImage(), "png",
            File(outDir, "${routing.name.lowercase()}_${initialView.name.lowercase()}.png")
        )
        val view = onNodeWithTag("root").fetchSemanticsNode().boundsInRoot
        listOf("ab", "bc").forEach { id ->
            // boundsInRoot is cut to the clip of the view: take the label's whole box, zoomed, instead.
            val coordinates = onNodeWithTag("label-$id", useUnmergedTree = true).fetchSemanticsNode().layoutInfo.coordinates
            val label = coordinates.findRootCoordinates().localBoundingBoxOf(coordinates, clipBounds = false)
            assertTrue(
                label.left >= view.left - 0.5f && label.top >= view.top - 0.5f &&
                    label.right <= view.right + 0.5f && label.bottom <= view.bottom + 0.5f,
                "$routing $initialView: label of $id $label is not inside the view $view"
            )
        }
    }

    @Test
    fun rectilinear_as_given() = check(EdgeRouting.RECTILINEAR, InitialViewPlacement.AS_GIVEN)

    @Test
    fun rectilinear_fit_and_centre() = check(EdgeRouting.RECTILINEAR, InitialViewPlacement.FIT_AND_CENTRE)

    @Test
    fun direct_as_given() = check(EdgeRouting.DIRECT, InitialViewPlacement.AS_GIVEN)

    @Test
    fun direct_fit_and_centre() = check(EdgeRouting.DIRECT, InitialViewPlacement.FIT_AND_CENTRE)

    /**
     * On a relayout (node C and its labelled edge B -> C removed) the drawing keeps the room of the labels placed before
     * until the new layout's labels are placed, so A stays where it is on the screen in every frame, with and without
     * an animated transition. (A removal, because a node added is first laid out with a guessed size, which moves the
     * other nodes for a frame whatever the labels do.)
     */
    private fun nodeStaysStill(animationMillis: Int) = runComposeUiTest {
        val s = state(EdgeRouting.RECTILINEAR)
        setContent {
            Box(Modifier.size(400.dp, 400.dp).background(Color.White).testTag("root")) {
                CompoundGraphLayoutView(
                    s, GraphLayoutViewState(), { _, _ -> }, Modifier.fillMaxSize(),
                    options = CompoundGraphLayoutOptions(relayoutAnimationMillis = animationMillis)
                )
            }
        }
        waitForGraphLayout()
        waitForIdle()
        fun leftOfA() = onNodeWithTag("node-A", useUnmergedTree = true).fetchSemanticsNode().positionInRoot.x
        val before = leftOfA()
        mainClock.autoAdvance = false
        runOnIdle {
            s.root.edges.remove("bc")
            s.root.nodes.remove("C")
        }
        // The layout runs in the background: step frames until C is gone, sampling A in each.
        val samples = mutableListOf<Float>()
        var frames = 0
        while (onAllNodesWithTag("node-C", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() && 2000 > frames) {
            Thread.sleep(5)
            mainClock.advanceTimeByFrame()
            samples += leftOfA()
            frames++
        }
        assertTrue(2000 > frames, "C was never removed")
        repeat(20) {
            mainClock.advanceTimeByFrame()
            samples += leftOfA()
            Thread.sleep(2)
        }
        mainClock.autoAdvance = true
        waitForGraphLayout()
        waitForIdle()
        samples += leftOfA()
        val worst = samples.maxOf { abs(it - before) }
        assertTrue(0.5f >= worst, "A moved up to $worst px on the relayout (at $before before; frames: $samples)")
    }

    @Test
    fun node_stays_still_on_relayout() = nodeStaysStill(0)

    @Test
    fun node_stays_still_on_animated_relayout() = nodeStaysStill(300)
}
