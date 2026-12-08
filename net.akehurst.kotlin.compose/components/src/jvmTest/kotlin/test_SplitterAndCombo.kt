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
package net.akehurst.kotlin.compose.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Splitter weights and dragging; Combo filtering and choosing. */
@OptIn(ExperimentalTestApi::class)
class test_SplitterAndCombo {

    private fun assertClose(expected: Float, actual: Float) = assertTrue(abs(expected - actual) < 1e-5f, "expected $expected, was $actual")

    @Test
    fun weights_move_by_the_drag_and_keep_their_sum() {
        val (a, b) = adjustSplitterWeights(totalSize = 200f, f1 = 0.5f, f2 = 0.5f, dragAmount = 20f)
        assertClose(0.6f, a)
        assertClose(0.4f, b)
    }

    @Test
    fun weights_stop_at_the_minimum() {
        val (a, b) = adjustSplitterWeights(totalSize = 100f, f1 = 0.5f, f2 = 0.5f, dragAmount = 500f)
        assertClose(0.99f, a)
        assertClose(0.01f, b)
        val (c, d) = adjustSplitterWeights(totalSize = 100f, f1 = 0.5f, f2 = 0.5f, dragAmount = -500f)
        assertClose(0.01f, c)
        assertClose(0.99f, d)
    }

    @Test
    fun weights_unchanged_when_there_is_no_size() {
        assertEquals(Pair(0.3f, 0.7f), adjustSplitterWeights(totalSize = 0f, f1 = 0.3f, f2 = 0.7f, dragAmount = 10f))
    }

    @Test
    fun dragging_a_vertical_splitter_reports_horizontal_movement() = runComposeUiTest {
        var dragged = 0f
        setContent {
            Row(Modifier.size(300.dp, 100.dp)) {
                Box(Modifier.size(100.dp))
                Box(Modifier.testTag("splitter")) { Splitter(SplitOrientation.Vertical, 8.dp) { dragged += it } }
            }
        }
        waitForIdle()
        onNodeWithTag("splitter").performTouchInput { down(center); moveBy(androidx.compose.ui.geometry.Offset(60f, 0f)); moveBy(androidx.compose.ui.geometry.Offset(0f, 40f)); up() }
        waitForIdle()
        // touch slop is taken from the first movement; vertical movement is ignored
        assertTrue(dragged > 0f && dragged <= 60f, "dragged $dragged")
    }

    @Test
    fun dragging_a_horizontal_splitter_reports_vertical_movement() = runComposeUiTest {
        var dragged = 0f
        setContent {
            Column(Modifier.size(100.dp, 300.dp)) {
                Box(Modifier.size(100.dp))
                Box(Modifier.testTag("splitter")) { Splitter(SplitOrientation.Horizontal, 8.dp) { dragged += it } }
            }
        }
        waitForIdle()
        onNodeWithTag("splitter").performTouchInput { down(center); moveBy(androidx.compose.ui.geometry.Offset(0f, -60f)); up() }
        waitForIdle()
        assertTrue(dragged < 0f && dragged >= -60f, "dragged $dragged")
    }

    private val values = mapOf("apple" to 1, "apricot" to 2, "banana" to 3)

    @Test
    fun combo_shows_the_initial_value_and_lists_all_values() = runComposeUiTest {
        setContent { Combo("banana", { values }, onValueChange = {}) }
        waitForIdle()
        onNodeWithText("banana").assertExists()
        onNodeWithContentDescription("Dropdown").performClick()
        waitForIdle()
        onNodeWithText("apple").assertExists()
        onNodeWithText("apricot").assertExists()
        onAllNodesWithText("banana").assertCountEquals(2) // the field and the menu item
    }

    @Test
    fun typing_filters_and_an_exact_key_chooses_it() = runComposeUiTest {
        val chosen = mutableListOf<Int>()
        setContent { Combo("", { values }, onValueChange = { chosen.add(it) }) }
        waitForIdle()
        onNode(hasSetTextAction()).performTextInput("ap")
        waitForIdle()
        onNodeWithText("apple").assertExists()
        onNodeWithText("apricot").assertExists()
        onNodeWithText("banana").assertDoesNotExist()
        assertEquals(emptyList(), chosen)
        onNode(hasSetTextAction()).performTextInput("ple")
        waitForIdle()
        assertEquals(listOf(1), chosen)
    }

    @Test
    fun choosing_from_the_menu_sets_the_text() = runComposeUiTest {
        val chosen = mutableListOf<Int>()
        setContent { Combo("apple", { values }, onValueChange = { chosen.add(it) }) }
        waitForIdle()
        onNodeWithContentDescription("Dropdown").performClick()
        waitForIdle()
        onNodeWithText("apricot").performClick()
        waitForIdle()
        assertEquals(listOf(2), chosen)
        onNode(hasSetTextAction()).assert(hasText("apricot"))
        onNodeWithText("banana").assertDoesNotExist() // menu closed
    }
}
