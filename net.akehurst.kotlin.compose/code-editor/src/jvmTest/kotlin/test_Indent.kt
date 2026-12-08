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

package net.akehurst.kotlin.compose.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Tab and Shift+Tab with the default indent (four spaces), a tab indent, and a two-space indent. */
@OptIn(ExperimentalTestApi::class)
class test_Indent {

    private fun ComposeUiTest.editor(text: String, indent: String = CodeEditorStateHolder.DEFAULT_INDENT): CodeEditorStateHolder {
        val state = CodeEditorStateHolder(initialText = text, indent = indent)
        setContent { Box(Modifier.size(400.dp, 200.dp)) { CodeEditorView(editorState = state, modifier = Modifier.testTag("editor")) } }
        waitForIdle()
        onNode(hasSetTextAction()).performClick()
        waitForIdle()
        return state
    }

    private fun ComposeUiTest.select(start: Int, end: Int = start) {
        onNode(hasSetTextAction()).performTextInputSelection(TextRange(start, end))
        waitForIdle()
    }

    private fun ComposeUiTest.tab() {
        onNode(hasSetTextAction()).performKeyInput { pressKey(Key.Tab) }
        waitForIdle()
    }

    private fun ComposeUiTest.shiftTab() {
        onNode(hasSetTextAction()).performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Tab) } }
        waitForIdle()
    }

    @Test
    fun default_indent_is_four_spaces() = runComposeUiTest {
        val state = editor("ab\ncd")
        select(1)
        tab() // with no selection, Tab inserts at the cursor
        assertEquals("a    b\ncd", state.rawText)
        select(0)
        tab()
        assertEquals("    a    b\ncd", state.rawText)
        shiftTab() // removes from the start of the line
        assertEquals("a    b\ncd", state.rawText)
    }

    @Test
    fun tab_indent_on_selected_lines() = runComposeUiTest {
        val state = editor("ab\ncd\nef", indent = "\t")
        select(1, 4) // from line 0 into line 1
        tab()
        assertEquals("\tab\n\tcd\nef", state.rawText)
        select(0, state.rawText.length)
        shiftTab()
        assertEquals("ab\ncd\nef", state.rawText)
    }

    @Test
    fun outdent_removes_a_tab_or_spaces_whatever_the_indent() = runComposeUiTest {
        val state = editor("\tab\n      cd\n  ef", indent = "  ")
        select(0, state.rawText.length)
        shiftTab()
        // a leading tab; two spaces (the indent); then the indent again
        assertEquals("ab\n    cd\nef", state.rawText)
    }

    @Test
    fun outdent_with_a_tab_indent_removes_up_to_four_spaces() = runComposeUiTest {
        val state = editor("      ab", indent = "\t")
        select(7)
        shiftTab()
        assertEquals("  ab", state.rawText)
    }

    @Test
    fun indent_can_be_changed() = runComposeUiTest {
        val state = editor("ab")
        state.indent = "\t"
        select(0)
        tab()
        assertEquals("\tab", state.rawText)
    }

    @Test
    fun empty_indent_is_refused() {
        assertFailsWith<IllegalArgumentException> { CodeEditorStateHolder(indent = "") }
        assertFailsWith<IllegalArgumentException> { CodeEditorStateHolder().indent = "" }
    }
}
