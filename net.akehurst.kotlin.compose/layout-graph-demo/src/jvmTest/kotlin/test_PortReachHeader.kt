package net.akehurst.kotlin.compose.layout.graph.demo

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.akehurst.kotlin.compose.layout.graph.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Container content reads [LocalNodePortReach] to draw its header below the ports on its top side,
 * so a top port no longer covers the header.
 */
@OptIn(ExperimentalTestApi::class)
class test_PortReachHeader {

    private fun state(onReach: (NodePortReach) -> Unit): GraphLayoutCompoundGraphState {
        val root = GraphLayoutCompoundGraph("root")
        root.nodes["c"] = GraphLayoutCompoundNode(
            "c",
            ports = listOf(GraphLayoutCompoundPort("p", BorderSide.TOP))
        )
        root.nodes["out"] = GraphLayoutCompoundNode("out")
        root.edges["e"] = GraphLayoutCompoundEdge("e", "out", "p")
        root.children["c"] = GraphLayoutCompoundGraph("c").also { g -> g.nodes["a"] = GraphLayoutCompoundNode("a") }
        return GraphLayoutCompoundGraphState(id = "port-reach", root = root).also { s ->
            s.addNodeContent("c") { children ->
                val reach = LocalNodePortReach.current
                onReach(reach)
                Column(Modifier.fillMaxSize().border(1.dp, Color.Blue).padding(horizontal = 4.dp)) {
                    Spacer(Modifier.height(reach.top))
                    Text("header", Modifier.testTag("header"))
                    Box { children() }
                }
            }
            s.addNodeContent("p") { _ -> Box(Modifier.testTag("node-p").size(24.dp, 16.dp).background(Color.Gray)) }
            listOf("a", "out").forEach { id ->
                s.addNodeContent(id) { _ -> Text(id, Modifier.testTag("node-$id").border(1.dp, Color.Black).padding(8.dp)) }
            }
        }
    }

    @Test
    fun header_is_drawn_below_a_top_port() {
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
            val port = onNodeWithTag("node-p", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val header = onNodeWithTag("header", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            // The port straddles the top border, so half of its 16 dp height is inside the container.
            assertEquals(8f, lastReach.top.value, 0.5f, "top reach")
            assertEquals(Dp(0f), lastReach.left)
            assertTrue(header.top >= port.bottom - 1f, "header top ${header.top} below port bottom ${port.bottom}")
        }
    }
}
