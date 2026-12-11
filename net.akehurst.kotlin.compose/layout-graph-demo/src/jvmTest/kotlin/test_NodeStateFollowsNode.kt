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

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import net.akehurst.kotlin.compose.layout.graph.CompoundGraphLayoutView
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraph
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraphState
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundNode
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutViewState
import kotlin.test.Test

/**
 * State remembered inside a node's content stays with that node when a node drawn before it is removed,
 * at the top level and inside a container.
 */
@OptIn(ExperimentalTestApi::class) // runComposeUiTest v2, as in the other view tests of this module
class test_NodeStateFollowsNode {

    /** A node whose content remembers a flag, shown as "on" or "off" and switched by a click. */
    private fun GraphLayoutCompoundGraphState.switchNode(id: String) = addNodeContent(id) { _ ->
        var on by remember { mutableStateOf(false) }
        Text(
            if (on) "on" else "off",
            Modifier.size(60.dp, 30.dp).border(1.dp, Color.Black).testTag("switch-$id").clickable { on = !on }
        )
    }

    private fun ComposeUiTest.show(s: GraphLayoutCompoundGraphState) {
        setContent {
            Box(Modifier.size(600.dp, 600.dp)) {
                CompoundGraphLayoutView(s, GraphLayoutViewState(zoom = 1f, offset = Offset(20f, 20f)), { _, _ -> }, Modifier.fillMaxSize())
            }
        }
        waitForGraphLayout()
    }

    private fun ComposeUiTest.checkRemoving(graph: GraphLayoutCompoundGraph) {
        onNodeWithTag("switch-C", useUnmergedTree = true).performClick()
        waitForIdle()
        onNodeWithTag("switch-C", useUnmergedTree = true).assertTextEquals("on")

        runOnIdle { graph.nodes.remove("A") }
        waitForGraphLayout()
        onNodeWithTag("switch-B", useUnmergedTree = true).assertTextEquals("off")
        onNodeWithTag("switch-C", useUnmergedTree = true).assertTextEquals("on")
    }

    @Test
    fun top_level_node_keeps_its_state() = runComposeUiTest {
        val root = GraphLayoutCompoundGraph("root")
        val s = GraphLayoutCompoundGraphState(id = "state-top", root = root)
        listOf("A", "B", "C").forEach {
            root.nodes[it] = GraphLayoutCompoundNode(it)
            s.switchNode(it)
        }
        show(s)
        checkRemoving(root)
    }

    @Test
    fun node_in_a_container_keeps_its_state() = runComposeUiTest {
        val root = GraphLayoutCompoundGraph("root")
        val inner = GraphLayoutCompoundGraph("P")
        root.nodes["P"] = GraphLayoutCompoundNode("P")
        root.children["P"] = inner
        val s = GraphLayoutCompoundGraphState(id = "state-inner", root = root)
        s.addNodeContent("P") { children ->
            Column(Modifier.border(1.dp, Color.Blue)) {
                Text("P")
                children()
            }
        }
        listOf("A", "B", "C").forEach {
            inner.nodes[it] = GraphLayoutCompoundNode(it)
            s.switchNode(it)
        }
        show(s)
        checkRemoving(inner)
    }
}
