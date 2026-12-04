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

import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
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
}
