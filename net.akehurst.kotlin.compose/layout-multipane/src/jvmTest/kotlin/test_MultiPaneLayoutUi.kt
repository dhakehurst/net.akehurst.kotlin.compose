/**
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

package net.akehurst.kotlin.compose.layout.multipane

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import net.akehurst.kotlin.compose.components.SplitOrientation
import net.akehurst.kotlinx.utils.UniqueIdentityGenerator
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** UI tests for MultiPaneLayout: panes and tabs shown, tab selection, closing a tab, dragging a splitter. */
@OptIn(ExperimentalTestApi::class)
class test_MultiPaneLayoutUi {

    @BeforeTest
    fun freshIds() {
        LayoutNode.idGenerator = UniqueIdentityGenerator()
    }

    private fun layout() = layoutNode {
        split(id = "root", orientation = SplitOrientation.Horizontal) {
            pane(0.5f, id = "a", title = "Pane A") { Text("content A") }
            tabbed(0.5f, id = "tabs") {
                pane(id = "t1", title = "Tab 1") { Text("content 1") }
                pane(id = "t2", title = "Tab 2") { Text("content 2") }
            }
        }
    }

    private fun ComposeUiTest.show(state: MultiPaneLayoutState) {
        setContent { Box(Modifier.size(800.dp, 400.dp).testTag("root")) { MultiPaneLayout(state) } }
        waitForIdle()
    }

    private fun tabbed(state: MultiPaneLayoutState) = ((state.rootLayout as LayoutNode.Split).children[1] as LayoutNode.Tabbed)

    @Test
    fun shows_panes_and_the_selected_tab_only() = runComposeUiTest {
        show(MultiPaneLayoutState(layout()))
        onNodeWithText("content A").assertExists()
        onNodeWithText("content 1").assertExists()
        onNodeWithText("content 2").assertDoesNotExist()
        onNodeWithText("Tab 1").assertExists()
        onNodeWithText("Tab 2").assertExists()
    }

    @Test
    fun clicking_a_tab_selects_it() = runComposeUiTest {
        val changes = mutableListOf<LayoutNode>()
        val state = MultiPaneLayoutState(layout(), onLayoutChanged = { changes += it })
        show(state)
        onNodeWithText("Tab 2").performClick()
        waitForIdle()
        onNodeWithText("content 2").assertExists()
        onNodeWithText("content 1").assertDoesNotExist()
        assertEquals(1, tabbed(state).selectedTabIndex)
    }

    @Test
    fun closing_a_tab_removes_its_pane() = runComposeUiTest {
        val state = MultiPaneLayoutState(layout())
        show(state)
        onNodeWithContentDescription("Close Tab 1").performClick()
        waitForIdle()
        onNodeWithText("Tab 1").assertDoesNotExist()
        onNodeWithText("content 2").assertExists()
        assertEquals(listOf("t2"), tabbed(state).children.map { it.id })
    }

    @Test
    fun dragging_the_splitter_changes_the_weights() = runComposeUiTest {
        val state = MultiPaneLayoutState(layout())
        show(state)
        val before = (state.rootLayout as LayoutNode.Split).weights
        onNodeWithTag("root").performTouchInput {
            // the splitter sits between the two halves
            val y = height / 2f
            down(androidx.compose.ui.geometry.Offset(width / 2f, y))
            moveBy(androidx.compose.ui.geometry.Offset(100f, 0f))
            moveBy(androidx.compose.ui.geometry.Offset(100f, 0f))
            up()
        }
        waitForIdle()
        val after = (state.rootLayout as LayoutNode.Split).weights
        assertTrue(after[0] > before[0] + 0.1f, "weights $before -> $after")
        assertEquals(1f, after.sum(), 0.001f)
    }
}
