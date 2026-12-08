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
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import net.akehurst.kotlin.compose.editor.api.AutocompleteItem
import net.akehurst.kotlin.compose.editor.api.AutocompleteItemDivider
import net.akehurst.kotlin.compose.editor.api.AutocompleteRequestData
import net.akehurst.kotlin.compose.editor.api.simple.AutocompleteItemSimple
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Autocomplete through the editor: Ctrl+Space, the request, choosing with keys or a click, closing, stale results. */
@OptIn(ExperimentalTestApi::class)
class test_Autocomplete {

    private val items: List<AutocompleteItem> = listOf(
        AutocompleteItemSimple("println", 2, "fun"),
        AutocompleteItemDivider,
        AutocompleteItemSimple("print", 2, "fun"),
    )

    private fun ComposeUiTest.editor(text: String, cursor: Int = text.length): CodeEditorStateHolder {
        val state = CodeEditorStateHolder(initialText = text)
        setContent { Box(Modifier.size(500.dp, 300.dp)) { CodeEditorView(editorState = state) } }
        waitForIdle()
        field().performClick()
        field().performTextInputSelection(TextRange(cursor))
        waitForIdle()
        return state
    }

    private fun ComposeUiTest.field() = onAllNodes(hasSetTextAction()).onFirst()

    private fun ComposeUiTest.keys(block: KeyInjectionScope.() -> Unit) {
        field().performKeyInput(block)
        waitForIdle()
    }

    private fun ComposeUiTest.ctrlSpace() = keys { withKeyDown(Key.CtrlLeft) { pressKey(Key.Spacebar) } }

    private fun ComposeUiTest.waitForItems(state: CodeEditorStateHolder) {
        waitUntil(timeoutMillis = 5_000) { !state._autocompleteState.isLoading }
        waitForIdle()
    }

    @Test
    fun ctrl_space_requests_suggestions_at_the_cursor() = runComposeUiTest {
        var request: AutocompleteRequestData? = null
        val state = editor("val x = pr\nnext", cursor = 10)
        state.requestAutocompleteSuggestions = { req, result -> request = req; result.provide(items) }
        ctrlSpace()
        waitForItems(state)
        assertTrue(state._autocompleteState.isVisible)
        assertEquals(10, request?.position)
        assertEquals("val x = pr\nnext", request?.text.toString())
        assertEquals(3, state._autocompleteState.items.size)
        assertEquals(0, state._autocompleteState.selectedIndex)
        onNodeWithText("println").assertExists()
    }

    @Test
    fun enter_inserts_the_selected_item_replacing_its_offset() = runComposeUiTest {
        val state = editor("val x = pr\nnext", cursor = 10)
        state.requestAutocompleteSuggestions = { _, result -> result.provide(items) }
        ctrlSpace()
        waitForItems(state)
        keys { pressKey(Key.Enter) }
        assertEquals("val x = println\nnext", state.rawText)
        assertFalse(state._autocompleteState.isVisible)
    }

    @Test
    fun down_skips_dividers_and_stops_at_the_last_item() = runComposeUiTest {
        val state = editor("pr")
        state.requestAutocompleteSuggestions = { _, result -> result.provide(items) }
        ctrlSpace()
        waitForItems(state)
        keys { pressKey(Key.DirectionDown) }
        assertEquals(2, state._autocompleteState.selectedIndex)
        keys { pressKey(Key.DirectionDown) }
        assertEquals(2, state._autocompleteState.selectedIndex)
        keys { pressKey(Key.DirectionUp) }
        assertEquals(0, state._autocompleteState.selectedIndex)
        keys { pressKey(Key.DirectionDown); pressKey(Key.Enter) }
        assertEquals("print", state.rawText)
    }

    @Test
    fun clicking_an_item_inserts_it() = runComposeUiTest {
        val state = editor("pr")
        state.requestAutocompleteSuggestions = { _, result -> result.provide(items) }
        ctrlSpace()
        waitForItems(state)
        onNodeWithText("print").performClick()
        waitForIdle()
        assertEquals("print", state.rawText)
        assertFalse(state._autocompleteState.isVisible)
    }

    @Test
    fun escape_closes_without_inserting() = runComposeUiTest {
        val state = editor("pr")
        state.requestAutocompleteSuggestions = { _, result -> result.provide(items) }
        ctrlSpace()
        waitForItems(state)
        keys { pressKey(Key.Escape) }
        assertFalse(state._autocompleteState.isVisible)
        assertEquals("pr", state.rawText)
    }

    @Test
    fun no_items_shows_no_suggestions() = runComposeUiTest {
        val state = editor("zz")
        state.requestAutocompleteSuggestions = { _, result -> result.provide(emptyList()) }
        ctrlSpace()
        waitForItems(state)
        onNodeWithText("No suggestions").assertExists()
    }

    @Test
    fun a_slow_older_request_does_not_replace_newer_items() = runComposeUiTest {
        val state = editor("pr")
        val firstMayFinish = CompletableDeferred<Unit>()
        val firstDone = CompletableDeferred<Unit>()
        var calls = 0
        state.requestAutocompleteSuggestions = { _, result ->
            when (++calls) {
                1 -> try {
                    firstMayFinish.await()
                    result.provide(listOf(AutocompleteItemSimple("old", 0, null)))
                } finally {
                    firstDone.complete(Unit) // also when the newer request cancels this one
                }
                else -> result.provide(listOf(AutocompleteItemSimple("new", 0, null)))
            }
        }
        ctrlSpace() // first request, still running
        ctrlSpace() // popup open: Ctrl+Space asks again
        waitForItems(state)
        firstMayFinish.complete(Unit)
        waitUntil(timeoutMillis = 5_000) { firstDone.isCompleted }
        waitForIdle()
        assertEquals(listOf("new"), state._autocompleteState.items.map { (it as AutocompleteItemSimple).text })
    }
}
