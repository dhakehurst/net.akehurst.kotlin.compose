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
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Find and replace: the state on its own, and through the editor (keys, edits, undo). */
@OptIn(ExperimentalTestApi::class)
class test_FindReplace {

    private class Fixture(initial: String, oneEditReplaceAll: Boolean = false) {
        val text = StringBuilder(initial)
        val scrolledTo = mutableListOf<Int>()
        var replaceInTextCalls = 0
        val state = FindReplaceStateCompose(
            getText = { text },
            replaceInText = { s, e, r -> replaceInTextCalls++; text.replace(s, e, r) },
            scrollToOffset = { scrolledTo.add(it) },
            replaceRangesInText = if (oneEditReplaceAll) { ranges, r ->
                ranges.sortedByDescending { it.first }.forEach { text.replace(it.first, it.last + 1, r) }
            } else null,
        )

        fun search(q: String) {
            state.searchQueryState.setTextAndPlaceCursorAtEnd(q)
            state.updateMatches()
        }

        fun replacement(r: String) = state.replaceTextState.setTextAndPlaceCursorAtEnd(r)
    }

    @Test
    fun plain_search_ignores_case_until_case_sensitive() {
        val f = Fixture("Foo foo FOO bar")
        f.state.open(showReplace = false)
        f.search("foo")
        assertEquals(3, f.state.matchCount)
        assertEquals(0, f.state.currentMatchIndex)
        f.state.toggleCaseSensitive()
        assertEquals(1, f.state.matchCount)
    }

    @Test
    fun empty_query_has_no_matches() {
        val f = Fixture("abc")
        f.state.open(showReplace = false)
        f.search("")
        assertEquals(0, f.state.matchCount)
        assertEquals(-1, f.state.currentMatchIndex)
    }

    @Test
    fun matches_do_not_overlap() {
        val f = Fixture("aaaa")
        f.search("aa")
        assertEquals(2, f.state.matchCount)
    }

    @Test
    fun regex_search_and_regex_error() {
        val f = Fixture("a1 b22 c333")
        f.state.toggleRegex()
        f.search("[0-9]+")
        assertEquals(3, f.state.matchCount)
        assertFalse(f.state.isRegexError)

        f.search("([0-9]")
        assertTrue(f.state.isRegexError)
        assertEquals(0, f.state.matchCount)
    }

    @Test
    fun regex_zero_length_matches_are_skipped() {
        val f = Fixture("abc")
        f.state.toggleRegex()
        f.search("x*")
        assertEquals(0, f.state.matchCount)
    }

    @Test
    fun next_and_previous_wrap_and_scroll_to_the_match() {
        val f = Fixture("x.x.x")
        f.search("x")
        assertEquals(0, f.state.currentMatchIndex)
        f.state.findNext(); f.state.findNext()
        assertEquals(2, f.state.currentMatchIndex)
        f.state.findNext()
        assertEquals(0, f.state.currentMatchIndex)
        f.state.findPrevious()
        assertEquals(2, f.state.currentMatchIndex)
        assertEquals(listOf(2, 4, 0, 4), f.scrolledTo)
    }

    @Test
    fun replace_current_replaces_one_match() {
        val f = Fixture("cat cat cat")
        f.search("cat")
        f.state.findNext() // second match
        f.replacement("dog")
        f.state.replaceCurrent()
        assertEquals("cat dog cat", f.text.toString())
        assertEquals(2, f.state.matchCount)
    }

    @Test
    fun replace_all_one_range_at_a_time() {
        val f = Fixture("cat cat cat")
        f.search("cat")
        f.replacement("lion")
        f.state.replaceAll()
        assertEquals("lion lion lion", f.text.toString())
        assertEquals(3, f.replaceInTextCalls)
        assertEquals(0, f.state.matchCount)
    }

    @Test
    fun replace_all_in_one_edit() {
        val f = Fixture("cat cat cat", oneEditReplaceAll = true)
        f.search("cat")
        f.replacement("ox")
        f.state.replaceAll()
        assertEquals("ox ox ox", f.text.toString())
        assertEquals(0, f.replaceInTextCalls)
    }

    @Test
    fun markers_only_while_visible_with_the_current_match_highlighted() {
        val f = Fixture("ab ab")
        f.search("ab")
        assertTrue(f.state.getMatchMarkers().isEmpty(), "markers shown while closed")
        f.state.open(showReplace = false)
        val markers = f.state.getMatchMarkers()
        assertEquals(listOf(0, 3), markers.map { it.position })
        assertEquals(listOf(2, 2), markers.map { it.length })
        assertEquals(FindReplaceStateCompose.CURRENT_MATCH_HIGHLIGHT, markers[0].style.background)
        assertEquals(FindReplaceStateCompose.MATCH_HIGHLIGHT, markers[1].style.background)
        f.state.close()
        assertFalse(f.state.isVisible)
        assertEquals(0, f.state.matchCount)
    }

    // --- through the editor ---

    private fun ComposeUiTest.editor(text: String): CodeEditorStateHolder {
        val state = CodeEditorStateHolder(initialText = text)
        setContent { Box(Modifier.size(500.dp, 300.dp)) { CodeEditorView(editorState = state) } }
        waitForIdle()
        onAllNodes(hasSetTextAction()).onFirst().performClick()
        waitForIdle()
        return state
    }

    private fun ComposeUiTest.ctrl(key: Key) {
        onAllNodes(hasSetTextAction()).onFirst().performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(key) } }
        waitForIdle()
    }

    @Test
    fun ctrl_f_opens_find_and_ctrl_r_opens_replace() = runComposeUiTest {
        val state = editor("one two")
        ctrl(Key.F)
        assertTrue(state._findReplaceState.isVisible)
        assertFalse(state._findReplaceState.isReplaceVisible)
        // the find bar takes the focus; close it and give the focus back to the editor
        runOnUiThread { state._findReplaceState.close() }
        waitForIdle()
        onAllNodes(hasSetTextAction()).onFirst().performClick()
        waitForIdle()
        ctrl(Key.R)
        assertTrue(state._findReplaceState.isVisible)
        assertTrue(state._findReplaceState.isReplaceVisible)
    }

    @Test
    fun matches_follow_text_changes_while_open() = runComposeUiTest {
        val state = editor("ab")
        runOnUiThread {
            state._findReplaceState.open(showReplace = true)
            state._findReplaceState.searchQueryState.setTextAndPlaceCursorAtEnd("ab")
            state._findReplaceState.updateMatches()
        }
        waitForIdle()
        assertEquals(1, state._findReplaceState.matchCount)
        runOnUiThread { state.rawText = "ab ab ab" }
        waitForIdle()
        assertEquals(3, state._findReplaceState.matchCount)
    }

    @Test
    fun replace_all_in_the_editor_is_one_undo_step() = runComposeUiTest {
        val state = editor("cat cat")
        runOnUiThread {
            state._findReplaceState.open(showReplace = true)
            state._findReplaceState.searchQueryState.setTextAndPlaceCursorAtEnd("cat")
            state._findReplaceState.replaceTextState.setTextAndPlaceCursorAtEnd("dog")
            state._findReplaceState.updateMatches()
            state._findReplaceState.replaceAll()
        }
        waitForIdle()
        assertEquals("dog dog", state.rawText)
        runOnUiThread { state._findReplaceState.close() }
        waitForIdle()
        onAllNodes(hasSetTextAction()).onFirst().performClick()
        waitForIdle()
        onAllNodes(hasSetTextAction()).onFirst().performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.Z) } }
        waitForIdle()
        assertEquals("cat cat", state.rawText)
    }
}
