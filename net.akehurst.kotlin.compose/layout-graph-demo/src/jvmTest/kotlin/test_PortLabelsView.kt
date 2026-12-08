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
import net.akehurst.kotlin.compose.layout.graph.LocalNodePortReach
import net.akehurst.kotlin.compose.layout.graph.NodePortReach
import net.akehurst.kotlin.compose.layout.graph.PortLabelPlacement
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The view draws port label content where the layout puts it, after measuring it. */
@OptIn(ExperimentalTestApi::class)
class test_PortLabelsView {

    private fun state(onReach: (NodePortReach) -> Unit): GraphLayoutCompoundGraphState {
        val root = GraphLayoutCompoundGraph("root")
        root.nodes["h"] = GraphLayoutCompoundNode(
            "h",
            ports = listOf(
                GraphLayoutCompoundPort("top", BorderSide.TOP),
                GraphLayoutCompoundPort("left", BorderSide.LEFT, labelPlacement = PortLabelPlacement.INSIDE),
            )
        )
        root.nodes["a"] = GraphLayoutCompoundNode("a")
        root.nodes["b"] = GraphLayoutCompoundNode("b")
        root.edges["e1"] = GraphLayoutCompoundEdge("e1", "a", "top")
        root.edges["e2"] = GraphLayoutCompoundEdge("e2", "b", "left")
        return GraphLayoutCompoundGraphState(id = "port-labels", root = root).also { s ->
            s.addNodeContent("h") { _ ->
                onReach(LocalNodePortReach.current)
                Box(Modifier.testTag("node-h").fillMaxSize().border(1.dp, Color.Black))
            }
            listOf("top", "left").forEach { id ->
                s.addNodeContent(id) { _ -> Box(Modifier.testTag("node-$id").size(14.dp).background(Color.Gray)) }
            }
            s.addPortLabelContent("top") { Text("top label", Modifier.testTag("label-top")) }
            s.addPortLabelContent("left") { Text("left label", Modifier.testTag("label-left")) }
            listOf("a", "b").forEach { id ->
                s.addNodeContent(id) { _ -> Text(id, Modifier.testTag("node-$id").border(1.dp, Color.Black).padding(8.dp)) }
            }
        }
    }

    @Test
    fun labels_are_drawn_beside_their_ports() {
        runComposeUiTest {
            var lastReach = NodePortReach.NONE
            val s = state { lastReach = it }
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
            fun bounds(tag: String) = onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val host = bounds("node-h")
            val topPort = bounds("node-top")
            val topLabel = bounds("label-top")
            val leftPort = bounds("node-left")
            val leftLabel = bounds("label-left")
            assertTrue(20f < topLabel.width && 5f < topLabel.height, "the top label has its text's size: $topLabel")
            assertTrue(topLabel.bottom <= host.top + 1f, "the top label $topLabel is above the host $host")
            assertFalse(topLabel.overlaps(topPort), "the top label $topLabel is beside its port $topPort")
            assertTrue(leftLabel.left >= host.left - 1f && leftLabel.right <= host.right + 1f, "the left label $leftLabel is inside the host $host")
            assertFalse(leftLabel.overlaps(leftPort), "the left label $leftLabel is beside its port $leftPort")
            // The host's content is told how far the inside label reaches.
            assertTrue(lastReach.left.value >= leftLabel.width - 1f, "left reach ${lastReach.left} covers the label width ${leftLabel.width}")
        }
    }
}
