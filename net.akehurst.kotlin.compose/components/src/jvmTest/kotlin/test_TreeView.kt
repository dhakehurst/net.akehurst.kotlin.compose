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
package net.akehurst.kotlin.compose.components.tree

import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** TreeView: expanding (with fetched children), selection by click and keys, expand/collapse all, flattenVisible. */
@OptIn(ExperimentalTestApi::class)
class test_TreeView {

    /** root a (children a1, a2 fetched on demand; a1 has child a1x), root b (leaf). */
    private fun tree(): List<TreeViewNode> {
        val a1x = TreeViewNode("a1x")
        val a1 = TreeViewNode("a1").apply { hasChildren = true; fetchChildren = { listOf(a1x) } }
        val a2 = TreeViewNode("a2")
        val a = TreeViewNode("a").apply { hasChildren = true; fetchChildren = { listOf(a1, a2) } }
        val b = TreeViewNode("b")
        return listOf(a, b)
    }

    private fun ComposeUiTest.show(roots: List<TreeViewNode>, selected: MutableList<String> = mutableListOf()): TreeViewStateHolder {
        val state = TreeViewStateHolder()
        state.updateItems(roots)
        setContent { TreeView(stateHolder = state, onSelectItem = { selected.add(it.id) }, modifier = Modifier.size(300.dp).testTag("tree")) }
        waitForIdle()
        return state
    }

    private fun ComposeUiTest.keys(block: KeyInjectionScope.() -> Unit) {
        onNodeWithTag("tree").performKeyInput(block)
        waitForIdle()
    }

    @Test
    fun clicking_the_arrow_expands_and_fetches_children() = runComposeUiTest {
        val roots = tree()
        show(roots)
        onNodeWithText("a1").assertDoesNotExist()
        onAllNodesWithContentDescription("Open").onFirst().performClick()
        waitForIdle()
        assertTrue(roots[0].expanded)
        onNodeWithText("a1").assertIsDisplayed()
        onNodeWithText("a2").assertIsDisplayed()
        onAllNodesWithContentDescription("Close").onFirst().performClick()
        waitForIdle()
        onNodeWithText("a1").assertDoesNotExist()
    }

    @Test
    fun clicking_a_node_selects_it() = runComposeUiTest {
        val selected = mutableListOf<String>()
        val state = show(tree(), selected)
        onNodeWithText("b").performClick()
        waitForIdle()
        assertEquals("b", state.selectedItem?.id)
        assertEquals(listOf("b"), selected)
    }

    @Test
    fun arrow_keys_move_the_selection_and_expand_and_collapse() = runComposeUiTest {
        val selected = mutableListOf<String>()
        val roots = tree()
        val state = show(roots, selected)
        keys { pressKey(Key.DirectionDown) } // nothing selected: selects the first row
        assertEquals("a", state.selectedItem?.id)
        keys { pressKey(Key.DirectionRight) } // expands a
        assertTrue(roots[0].expanded)
        keys { pressKey(Key.DirectionRight) } // a is expanded: moves to its first child
        assertEquals("a1", state.selectedItem?.id)
        keys { pressKey(Key.DirectionDown) }
        assertEquals("a2", state.selectedItem?.id)
        keys { pressKey(Key.DirectionDown); pressKey(Key.DirectionDown) } // stops at the last row
        assertEquals("b", state.selectedItem?.id)
        keys { pressKey(Key.DirectionUp); pressKey(Key.DirectionLeft) } // a2 is a leaf: Left goes to the parent
        assertEquals("a", state.selectedItem?.id)
        keys { pressKey(Key.DirectionLeft) } // a is expanded: Left collapses it
        assertFalse(roots[0].expanded)
        // onSelectItem is called for each move (also when Down at the last row keeps the same row)
        assertEquals(listOf("a", "a1", "a2", "b", "a2", "a"), selected.zipWithNext().filter { (x, y) -> x != y }.map { it.second }.let { listOf(selected.first()) + it })
    }

    @Test
    fun ctrl_right_expands_all_and_ctrl_left_collapses_all() = runComposeUiTest {
        val roots = tree()
        val state = show(roots)
        onNodeWithText("a").performClick()
        waitForIdle()
        keys { withKeyDown(Key.CtrlLeft) { pressKey(Key.DirectionRight) } }
        waitUntil(timeoutMillis = 5_000) { roots[0].children.value.firstOrNull()?.expanded == true }
        waitForIdle()
        onNodeWithText("a1x").assertIsDisplayed()
        keys { withKeyDown(Key.CtrlLeft) { pressKey(Key.DirectionLeft) } }
        assertFalse(roots[0].expanded)
        assertFalse(roots[0].children.value[0].expanded)
        assertEquals("a", state.selectedItem?.id)
    }

    @Test
    fun flatten_visible_follows_expanded_nodes() {
        val roots = tree()
        runBlocking { TreeViewStateHolder().expandAll(roots[0]) }
        val (all, parents) = TreeViewStateHolder.flattenVisible(roots)
        assertEquals(listOf("a", "a1", "a1x", "a2", "b"), all.map { it.id })
        assertEquals("a1", parents[all[2]]?.id)
        assertNull(parents[roots[1]])

        TreeViewStateHolder().collapseAll(roots[0])
        assertEquals(listOf("a", "b"), TreeViewStateHolder.flattenVisible(roots).first.map { it.id })
    }
}
