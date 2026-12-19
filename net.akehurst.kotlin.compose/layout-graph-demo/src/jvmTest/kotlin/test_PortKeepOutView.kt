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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import net.akehurst.kotlin.compose.layout.graph.BorderSide
import net.akehurst.kotlin.compose.layout.graph.CompoundGraphLayoutView
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundEdge
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraph
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraphState
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundNode
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundPort
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutViewState
import net.akehurst.kotlin.compose.layout.graph.portKeepOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A diagram frame drawn as a container whose content marks its name tab with [portKeepOut]: the view measures the
 * tab and the port on the frame's top side keeps off it.
 */
@OptIn(ExperimentalTestApi::class)
class test_PortKeepOutView {

    /** The size of the marked box: a fixed tab, or (marked against advice) boxes whose width follows the frame's. */
    private enum class TabKind { FIXED, INSET_HEADER, FRACTION }

    private fun state(markTab: Boolean, kind: TabKind = TabKind.FIXED): GraphLayoutCompoundGraphState {
        val root = GraphLayoutCompoundGraph("root")
        root.nodes["frame"] = GraphLayoutCompoundNode("frame", ports = listOf(GraphLayoutCompoundPort("p", BorderSide.TOP)))
        root.nodes["out"] = GraphLayoutCompoundNode("out")
        root.edges["e"] = GraphLayoutCompoundEdge("e", "out", "p")
        root.children["frame"] = GraphLayoutCompoundGraph("frame").also { g ->
            listOf("a", "b", "c").forEach { g.nodes[it] = GraphLayoutCompoundNode(it) }
        }
        return GraphLayoutCompoundGraphState(id = "port-keep-out-$markTab-$kind", root = root).also { s ->
            s.addNodeContent("frame") { children ->
                Box(Modifier.testTag("frame").fillMaxSize().border(1.dp, Color.Blue)) {
                    val tabSize = when (kind) {
                        TabKind.FIXED -> Modifier.size(160.dp, 24.dp)
                        TabKind.INSET_HEADER -> Modifier.fillMaxWidth().padding(horizontal = 4.dp).height(24.dp)
                        TabKind.FRACTION -> Modifier.fillMaxWidth(0.9f).height(24.dp)
                    }
                    Box(
                        Modifier.testTag("tab").then(tabSize).then(if (markTab) Modifier.portKeepOut() else Modifier)
                            .border(1.dp, Color.Blue)
                    )
                    Column(Modifier.padding(horizontal = 8.dp)) {
                        Spacer(Modifier.height(32.dp))
                        Box { children() }
                    }
                }
            }
            s.addNodeContent("p") { _ -> Box(Modifier.testTag("node-p").size(16.dp, 16.dp).background(Color.Gray)) }
            listOf("a", "b", "c", "out").forEach { id ->
                s.addNodeContent(id) { _ -> Text(id, Modifier.testTag("node-$id").border(1.dp, Color.Black).padding(8.dp)) }
            }
        }
    }

    private fun boundsOf(markTab: Boolean): Pair<Rect, Rect> {
        var result: Pair<Rect, Rect>? = null
        runComposeUiTest {
            val s = state(markTab)
            setContent {
                Box(Modifier.fillMaxSize().background(Color.White)) {
                    CompoundGraphLayoutView(
                        state = s, viewState = GraphLayoutViewState(), updateView = { _, _ -> },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            waitForGraphLayout()
            waitForIdle()
            val port = onNodeWithTag("node-p", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val tab = onNodeWithTag("tab", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            result = port to tab
        }
        return result!!
    }

    @Test
    fun a_marked_header_that_grows_with_the_frame_lets_the_layout_settle() = assertSettles(TabKind.INSET_HEADER)

    @Test
    fun a_marked_box_a_fraction_of_the_frame_wide_lets_the_layout_settle() = assertSettles(TabKind.FRACTION)

    /** A box whose width follows the frame's must not make the layout change on every pass. */
    private fun assertSettles(kind: TabKind) {
        runComposeUiTest {
            val s = state(markTab = true, kind = kind)
            setContent {
                Box(Modifier.fillMaxSize().background(Color.White)) {
                    CompoundGraphLayoutView(
                        state = s, viewState = GraphLayoutViewState(), updateView = { _, _ -> },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            waitForGraphLayout(timeoutMillis = 20_000)
            fun frameSize() = onNodeWithTag("frame", useUnmergedTree = true).fetchSemanticsNode().size
            fun portBounds() = onNodeWithTag("node-p", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val settled = frameSize() to portBounds()
            repeat(3) {
                mainClock.advanceTimeBy(500)
                waitForGraphLayout(timeoutMillis = 20_000)
                assertEquals(settled, frameSize() to portBounds(), "frame size and port after another ${500 * (it + 1)} ms")
            }
        }
    }

    private fun Rect.overlapsAlongX(other: Rect) = left < other.right && other.left < right

    @Test
    fun without_a_keep_out_the_top_port_is_over_the_tab() {
        // Shows the test below tests something: the port goes over the tab unless it is marked.
        val (port, tab) = boundsOf(markTab = false)
        assertTrue(port.overlapsAlongX(tab), "port $port, tab $tab")
    }

    @Test
    fun the_top_port_keeps_off_the_marked_tab() {
        val (port, tab) = boundsOf(markTab = true)
        assertTrue(port.left >= tab.right, "port $port starts after the tab $tab")
    }
}
