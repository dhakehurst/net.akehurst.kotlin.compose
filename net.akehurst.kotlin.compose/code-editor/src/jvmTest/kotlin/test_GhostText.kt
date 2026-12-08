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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Ghost text: shown without changing the text, accepted with Ctrl+Enter (inline or whole text), skipped while selecting. */
@OptIn(ExperimentalTestApi::class)
class test_GhostText {

    private fun ComposeUiTest.editor(text: String, cursor: Int, ghost: (String, Int) -> GhostTextState?): CodeEditorStateHolder {
        val state = CodeEditorStateHolder(initialText = text)
        state.ghostText = ghost
        setContent { Box(Modifier.size(500.dp, 300.dp)) { CodeEditorView(editorState = state) } }
        waitForIdle()
        field().performClick()
        field().performTextInputSelection(TextRange(cursor))
        waitForIdle()
        return state
    }

    private fun ComposeUiTest.field() = onAllNodes(hasSetTextAction()).onFirst()

    /** The text as drawn (after the output transformation, so with any ghost text). */
    private fun ComposeUiTest.shownText(): String = field().fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    private fun ComposeUiTest.ctrlEnter() {
        field().performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.Enter) } }
        waitForIdle()
    }

    private fun inline(text: String, at: Int) = GhostTextState(text, emptyMap(), at, isGhostVisible = true, replaceWholeText = false)

    @Test
    fun ghost_text_is_shown_but_not_part_of_the_text() = runComposeUiTest {
        val state = editor("fun f() = ", cursor = 10) { _, cursor -> inline("42", cursor) }
        assertEquals("fun f() = ", state.rawText)
        assertEquals("fun f() = 42", shownText())
        // annotatedText is the text without the ghost text, so its offsets match rawText
        assertEquals("fun f() = ", state.annotatedText.text)
    }

    @Test
    fun ctrl_enter_accepts_inline_ghost_text() = runComposeUiTest {
        var accepted: GhostTextState? = null
        val state = editor("a  b", cursor = 2) { text, cursor -> if (text == "a  b") inline("XY", cursor) else null }
        state.onGhostTextAccepted = { accepted = it }
        ctrlEnter()
        assertEquals("a XY b", state.rawText)
        assertEquals("XY", accepted?.ghostText)
    }

    @Test
    fun ctrl_enter_accepts_whole_text_replacement() = runComposeUiTest {
        val state = editor("old", cursor = 3) { text, _ ->
            if (text == "old") GhostTextState("new text", emptyMap(), 0, isGhostVisible = true, replaceWholeText = true) else null
        }
        ctrlEnter()
        assertEquals("new text", state.rawText)
    }

    @Test
    fun hidden_ghost_text_is_not_accepted() = runComposeUiTest {
        var accepted = false
        val state = editor("ab", cursor = 2) { _, cursor -> GhostTextState("zz", emptyMap(), cursor, isGhostVisible = false, replaceWholeText = false) }
        state.onGhostTextAccepted = { accepted = true }
        ctrlEnter()
        assertTrue(!accepted)
        assertTrue(!state.rawText.contains("zz"))
    }

    @Test
    fun no_ghost_text_while_a_range_is_selected() = runComposeUiTest {
        var asked = 0
        val state = editor("abcdef", cursor = 6) { _, cursor -> asked++; inline("!", cursor) }
        field().performTextInputSelection(TextRange(1, 4))
        waitForIdle()
        val before = asked
        assertEquals("abcdef", shownText())
        assertEquals(before, asked, "asked for ghost text while selecting")
    }
}
