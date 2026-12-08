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
package net.akehurst.kotlin.compose.components.table

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Body cells take the width of their header column, in static and lazy mode; rows keep their order. */
@OptIn(ExperimentalTestApi::class)
class test_Table {

    private fun ComposeUiTest.table(state: TableState, rows: Int) {
        setContent {
            TableView(
                state = state,
                headerContent = {
                    tableHeader {
                        tableHeaderCell(0, boxModifier = Modifier.width(80.dp).testTag("h0")) { Text("Name") }
                        tableHeaderCell(1, boxModifier = Modifier.width(130.dp).testTag("h1")) { Text("Value") }
                    }
                },
            ) {
                for (r in 0 until rows) {
                    tableRow(rowModifier = { Modifier.testTag("row$r") }) {
                        tableCell(0, boxModifier = Modifier.testTag("c$r-0")) { Text("n$r") }
                        tableCell(1, boxModifier = Modifier.testTag("c$r-1")) { Text("v$r") }
                    }
                }
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.width(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().size.width
    private fun ComposeUiTest.top(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.y

    private fun ComposeUiTest.checkCellsFollowHeader() {
        assertEquals(width("h0"), width("c0-0"))
        assertEquals(width("h1"), width("c0-1"))
        assertEquals(width("h1"), width("c2-1"))
        assertTrue(top("row0") < top("row1") && top("row1") < top("row2"), "rows out of order")
        onNodeWithText("v2").assertIsDisplayed()
    }

    @Test
    fun static_body_cells_take_the_header_widths() = runComposeUiTest {
        table(TableState(isLazy = false), rows = 3)
        checkCellsFollowHeader()
    }

    @Test
    fun lazy_body_cells_take_the_header_widths() = runComposeUiTest {
        table(TableState(isLazy = true), rows = 3)
        checkCellsFollowHeader()
    }

    @Test
    fun switching_to_lazy_keeps_the_rows() = runComposeUiTest {
        val state = TableState(isLazy = false)
        table(state, rows = 3)
        runOnUiThread { state.isLazy = true }
        waitForIdle()
        checkCellsFollowHeader()
    }

    @Test
    fun cell_without_a_header_width_is_50_pixels() = runComposeUiTest {
        setContent {
            TableView(state = TableState()) {
                tableRow { tableCell(5, boxModifier = Modifier.testTag("c")) { Text("x") } }
            }
        }
        waitForIdle()
        assertEquals(50, width("c"))
    }

    // --- tableRows ---

    private fun ComposeUiTest.listTable(state: TableState, items: List<Int>, composed: MutableSet<Int>, key: ((Int) -> Any)? = { it }) {
        setContent {
            TableView(
                state = state,
                headerContent = { tableHeader { tableHeaderCell(0, boxModifier = Modifier.width(80.dp).testTag("h0")) { Text("N") } } },
                bodyModifier = Modifier.height(200.dp),
            ) {
                tableRow(rowModifier = { Modifier.testTag("first") }) { tableCell(0) { Text("first") } }
                tableRows(items, key = key, rowModifier = { Modifier.testTag("row$it") }) { item ->
                    composed.add(item)
                    tableCell(0, boxModifier = Modifier.testTag("c$item")) { Text("r$item") }
                }
            }
        }
        waitForIdle()
    }

    @Test
    fun lazy_table_rows_composes_only_the_rows_on_screen() = runComposeUiTest {
        val composed = mutableSetOf<Int>()
        listTable(TableState(isLazy = true), (0 until 1000).toList(), composed)
        onNodeWithTag("first").assertIsDisplayed()
        onNodeWithText("r0").assertIsDisplayed()
        assertTrue(composed.size in 1..50, "composed ${composed.size} of 1000 rows")
        assertEquals(width("h0"), width("c0"))
        onNodeWithText("r999").assertDoesNotExist()
    }

    @Test
    fun static_table_rows_composes_every_row() = runComposeUiTest {
        val composed = mutableSetOf<Int>()
        listTable(TableState(isLazy = false), (0 until 30).toList(), composed)
        assertEquals((0 until 30).toSet(), composed)
        assertTrue(top("first") < top("row0") && top("row0") < top("row1"), "rows out of order")
        assertEquals(width("h0"), width("c29"))
    }

    @Test
    fun keyed_rows_keep_their_state_when_a_row_is_inserted_before_them() {
        for (lazy in listOf(true, false)) runComposeUiTest {
            var items by mutableStateOf(listOf(1, 2, 3))
            val created = mutableListOf<Int>()
            setContent {
                TableView(state = TableState(isLazy = lazy)) {
                    tableRows(items, key = { it }) { item ->
                        // remembered per row: created again only when the row loses its state
                        remember { created.add(item); item }
                        tableCell(0) { Text("r$item") }
                    }
                }
            }
            waitForIdle()
            assertEquals(listOf(1, 2, 3), created)
            runOnUiThread { items = listOf(0, 1, 2, 3) }
            waitForIdle()
            assertEquals(listOf(1, 2, 3, 0), created, "lazy=$lazy: rows lost their state")
            onNodeWithText("r0").assertIsDisplayed()
        }
    }

    @Test
    fun changing_the_items_updates_the_rows() = runComposeUiTest {
        var items by mutableStateOf(listOf("a", "b"))
        setContent {
            TableView(state = TableState(isLazy = true)) {
                tableRows(items) { item -> tableCell(0) { Text(item) } }
            }
        }
        waitForIdle()
        onNodeWithText("b").assertExists()
        runOnUiThread { items = listOf("c") }
        waitForIdle()
        onNodeWithText("b").assertDoesNotExist()
        onNodeWithText("c").assertExists()
    }
}
