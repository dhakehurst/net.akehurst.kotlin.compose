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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import net.akehurst.kotlin.compose.layout.graph.BorderSide
import net.akehurst.kotlin.compose.layout.graph.CompoundGraphLayoutView
import net.akehurst.kotlin.compose.layout.graph.EdgeContentPosition
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundEdge
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraph
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraphState
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundNode
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundPort
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutEdgeContent
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutEdgeText
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutViewState
import net.akehurst.kotlin.compose.layout.ladder.LadderGroup
import net.akehurst.kotlin.compose.layout.ladder.LadderGroupPart
import net.akehurst.kotlin.compose.layout.ladder.LadderLayoutState
import net.akehurst.kotlin.compose.layout.ladder.LadderLayoutView
import net.akehurst.kotlin.compose.layout.ladder.LadderModel
import net.akehurst.kotlin.compose.layout.ladder.LadderRail
import net.akehurst.kotlin.compose.layout.ladder.LadderRung
import kotlin.test.Test

/**
 * State remembered inside a label's content stays with that label when a label drawn before it goes or a new one
 * comes before it: port labels, edge labels, and the ladder view's group part and rung labels.
 */
@OptIn(ExperimentalTestApi::class) // runComposeUiTest v2, as in the other view tests of this module
class test_LabelStateFollowsLabel {

    /** A label that remembers a flag, shown as "on" or "off" and switched by a click. */
    @Composable
    private fun Switch(id: String) {
        var on by remember { mutableStateOf(false) }
        Text(if (on) "on" else "off", Modifier.size(40.dp, 16.dp).border(1.dp, Color.Black).testTag("switch-$id").clickable { on = !on })
    }

    private fun ComposeUiTest.switchOn(id: String) {
        onNodeWithTag("switch-$id", useUnmergedTree = true).performClick()
        waitForIdle()
        onNodeWithTag("switch-$id", useUnmergedTree = true).assertTextEquals("on")
    }

    private fun ComposeUiTest.assertSwitch(id: String, expected: String) = onNodeWithTag("switch-$id", useUnmergedTree = true).assertTextEquals(expected)

    private fun ComposeUiTest.showGraph(s: GraphLayoutCompoundGraphState) {
        setContent {
            Box(Modifier.size(700.dp, 700.dp)) {
                CompoundGraphLayoutView(s, GraphLayoutViewState(zoom = 1f, offset = Offset(20f, 20f)), { _, _ -> }, Modifier.fillMaxSize())
            }
        }
        waitForGraphLayout()
    }

    @Test
    fun port_label_keeps_its_state() = runComposeUiTest {
        val root = GraphLayoutCompoundGraph("root")
        val ports = listOf("p1", "p2", "p3")
        root.nodes["h"] = GraphLayoutCompoundNode("h", widthHint = 300.0, ports = ports.map { GraphLayoutCompoundPort(it, BorderSide.TOP) })
        val s = GraphLayoutCompoundGraphState(id = "port-label-state", root = root)
        s.addNodeContent("h") { _ -> Box(Modifier.fillMaxSize().border(1.dp, Color.Black)) }
        ports.forEach { id ->
            s.addNodeContent(id) { _ -> Box(Modifier.size(10.dp).border(1.dp, Color.Black)) }
            s.addPortLabelContent(id) { Switch(id) }
        }
        showGraph(s)
        switchOn("p3")

        runOnIdle { s.portLabelContentById.remove("p1") }
        waitForGraphLayout()
        assertSwitch("p2", "off")
        assertSwitch("p3", "on")
    }

    @Test
    fun edge_label_keeps_its_state() = runComposeUiTest {
        val root = GraphLayoutCompoundGraph("root")
        val s = GraphLayoutCompoundGraphState(id = "edge-label-state", root = root)
        listOf("A", "B", "C", "D").forEach { id ->
            root.nodes[id] = GraphLayoutCompoundNode(id)
            s.addNodeContent(id) { _ -> Box(Modifier.size(80.dp, 30.dp).border(1.dp, Color.Black)) }
        }
        listOf("e1" to "B", "e2" to "C", "e3" to "D").forEach { (id, to) ->
            root.edges[id] = GraphLayoutCompoundEdge(id, "A", to)
            s.addEdgeContent(id, GraphLayoutEdgeContent(texts = listOf(GraphLayoutEdgeText(EdgeContentPosition.MIDDLE) { Switch(id) })))
        }
        showGraph(s)
        switchOn("e3")

        runOnIdle { root.edges.remove("e1") }
        waitForGraphLayout()
        assertSwitch("e2", "off")
        assertSwitch("e3", "on")
    }

    @Test
    fun ladder_labels_keep_their_state() = runComposeUiTest {
        val parts = listOf("p1", "p2", "p3")
        val model = LadderModel(
            rails = listOf(LadderRail("a"), LadderRail("b")),
            events = listOf(
                LadderRung("r1", "a", "b"),
                LadderRung("r2", "a", "b"),
                LadderGroup("g", listOf("a", "b"), parts.mapIndexed { i, id -> LadderGroupPart(id, listOf(LadderRung("g$i", "a", "b"))) })
            )
        )
        val s = LadderLayoutState("ladder-label-state", model)
        listOf("r1", "r2").forEach { id ->
            s.addRungContent(id, GraphLayoutEdgeContent(texts = listOf(GraphLayoutEdgeText(EdgeContentPosition.MIDDLE) { Switch(id) })))
        }
        parts.forEach { id -> s.addGroupPartLabel(id) { Switch(id) } }
        setContent {
            Box(Modifier.size(700.dp, 900.dp)) {
                LadderLayoutView(s, GraphLayoutViewState(zoom = 1f, offset = Offset(20f, 20f)), { _, _ -> }, Modifier.fillMaxSize())
            }
        }
        waitForIdle()
        switchOn("r2")
        switchOn("p3")

        // A second text on r1 adds a label before r2's; p1's label goes.
        runOnIdle {
            s.addRungContent(
                "r1",
                GraphLayoutEdgeContent(
                    texts = listOf(
                        GraphLayoutEdgeText(EdgeContentPosition.START) { Text("start") },
                        GraphLayoutEdgeText(EdgeContentPosition.MIDDLE) { Switch("r1") }
                    )
                )
            )
            s.groupPartLabelById.remove("p1")
        }
        waitForIdle()
        assertSwitch("r1", "off")
        assertSwitch("r2", "on")
        assertSwitch("p2", "off")
        assertSwitch("p3", "on")
    }

    /** Texts at one position: t1 then t2, each a switch. */
    private fun twoTexts(withIds: Boolean) = listOf("t1", "t2").map { id ->
        GraphLayoutEdgeText(EdgeContentPosition.MIDDLE, id = if (withIds) id else null) { Switch(id) }
    }

    private fun ComposeUiTest.edgeTextsKeepTheirState(withIds: Boolean) {
        val root = GraphLayoutCompoundGraph("root")
        val s = GraphLayoutCompoundGraphState(id = "edge-texts-state-$withIds", root = root)
        listOf("A", "B").forEach { id ->
            root.nodes[id] = GraphLayoutCompoundNode(id)
            s.addNodeContent(id) { _ -> Box(Modifier.size(80.dp, 30.dp).border(1.dp, Color.Black)) }
        }
        root.edges["e"] = GraphLayoutCompoundEdge("e", "A", "B")
        val texts = twoTexts(withIds)
        s.addEdgeContent("e", GraphLayoutEdgeContent(texts = texts))
        showGraph(s)
        switchOn("t2")

        // With ids the texts may be new objects; without, the caller keeps the same text object.
        val kept = if (withIds) twoTexts(true).drop(1) else texts.drop(1)
        runOnIdle { s.addEdgeContent("e", GraphLayoutEdgeContent(texts = kept)) }
        waitForGraphLayout()
        assertSwitch("t2", "on")
    }

    @Test
    fun edge_text_with_an_id_keeps_its_state() = runComposeUiTest { edgeTextsKeepTheirState(withIds = true) }

    @Test
    fun edge_text_object_kept_by_the_caller_keeps_its_state() = runComposeUiTest { edgeTextsKeepTheirState(withIds = false) }

    @Test
    fun rung_text_with_an_id_keeps_its_state() = runComposeUiTest {
        val model = LadderModel(rails = listOf(LadderRail("a"), LadderRail("b")), events = listOf(LadderRung("r", "a", "b")))
        val s = LadderLayoutState("ladder-texts-state", model)
        s.addRungContent("r", GraphLayoutEdgeContent(texts = twoTexts(true)))
        setContent {
            Box(Modifier.size(500.dp, 400.dp)) {
                LadderLayoutView(s, GraphLayoutViewState(zoom = 1f, offset = Offset(20f, 20f)), { _, _ -> }, Modifier.fillMaxSize())
            }
        }
        waitForIdle()
        switchOn("t2")

        runOnIdle { s.addRungContent("r", GraphLayoutEdgeContent(texts = twoTexts(true).drop(1))) }
        waitForIdle()
        assertSwitch("t2", "on")
    }

    @Test
    fun texts_with_the_same_id_are_still_drawn() = runComposeUiTest {
        val root = GraphLayoutCompoundGraph("root")
        val s = GraphLayoutCompoundGraphState(id = "same-ids", root = root)
        listOf("A", "B").forEach { id ->
            root.nodes[id] = GraphLayoutCompoundNode(id)
            s.addNodeContent(id) { _ -> Box(Modifier.size(80.dp, 30.dp).border(1.dp, Color.Black)) }
        }
        root.edges["e"] = GraphLayoutCompoundEdge("e", "A", "B")
        val texts = listOf("t1", "t2").map { id -> GraphLayoutEdgeText(EdgeContentPosition.MIDDLE, id = "same") { Switch(id) } }
        s.addEdgeContent("e", GraphLayoutEdgeContent(texts = texts))
        showGraph(s)
        assertSwitch("t1", "off")
        assertSwitch("t2", "off")
    }
}
