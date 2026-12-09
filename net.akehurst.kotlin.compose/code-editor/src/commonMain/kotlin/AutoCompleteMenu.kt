/**
 * Copyright (C) 2024 Dr. David H. Akehurst (http://dr.david.h.akehurst.net)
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

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import net.akehurst.kotlin.compose.editor.AutocompleteStateCompose.Companion.setOrAdd
import net.akehurst.kotlin.compose.editor.api.*

/**
 * Shorten to at most [maxLen] characters, ending with an ellipsis when shortened.
 * A negative [maxLen] means no limit.
 */
fun String.fixLength(maxLen: Int) = when {
    maxLen < 0 -> this
    maxLen >= this.length -> this
    0 == maxLen -> ""
    else -> this.substring(0, maxLen - 1) + "\u2026"
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AutocompletePopup2(
    modifier: Modifier = Modifier,
    state: AutocompleteStateCompose
) {
    if (state.isVisible) {
        Box(
            modifier = Modifier
                .offset { state.getMenuOffset() }
                .padding(vertical = 2.dp)
                .onPreviewKeyEvent { ev -> state.handlePreviewKeyEvent(ev) }
        ) {
            state.dropdownItemHeight.clear()
            DropdownMenu(
                expanded = state.isVisible,
                onDismissRequest = { state.close() },
                border = BorderStroke(Dp.Hairline, MaterialTheme.colorScheme.onSurface),
                properties = PopupProperties(focusable = false),
                scrollState = state.scrollState,
                modifier = modifier
            ) {
                when {
                    state.isLoading -> {
                        CircularProgressIndicator()
                    }

                    state.items.isEmpty() -> {
                        Text("No suggestions")
                    }

                    else -> {
                        var nonDividerIdx = 0
                        state.items.forEachIndexed { idx, item ->
                            val oddNum = nonDividerIdx % 2 == 0
                            val rowBgColour = when {
                                state.isSelected(idx) -> MaterialTheme.colorScheme.primaryContainer
                                oddNum -> MaterialTheme.colorScheme.surfaceVariant
                                else -> MaterialTheme.colorScheme.surface
                            }
                            val textDefaultColour = when {
                                state.isSelected(idx) -> MaterialTheme.colorScheme.onPrimaryContainer
                                oddNum -> MaterialTheme.colorScheme.onSurfaceVariant
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                            when (item) {
                                is AutocompleteItemDivider -> HorizontalDivider(
                                    thickness = 2.dp, color = Color.Black,
                                    modifier = Modifier
                                        // need height of items in order to scroll
                                        .onSizeChanged { size ->
                                            state.dropdownItemHeight.setOrAdd(idx, size.height)
                                        }
                                )

                                is AutocompleteItemContent -> {
                                    nonDividerIdx++
//                                    DropdownMenuItem(
                                    MyDropdownMenuItem(
                                        text = {
                                            Row(
                                                modifier = Modifier
//                                                    .layout { measurable, constraints ->
//                                                        val placeable = measurable.measure(constraints)
//                                                        state.dropdownItemHeight.setOrAdd(idx,placeable.height)
//                                                        layout(width = placeable.width, height = placeable.height) {
//                                                            placeable.placeRelative(x = 0, y = 0)
//                                                        }
//                                                    }
//                                                    .onSizeChanged { size ->
//                                                        state.dropdownItemHeight.setOrAdd(idx,size.height)
//                                                    }
                                                    //.border(1.dp, Color.Green)
                                                    .fillMaxWidth()
                                            ) {
                                                item.label?.let { Text(it.fixLength(state.itemLabelLength), fontSize = 0.7.em, modifier = Modifier.weight(0.3f), color = Color.Gray) }
                                                Spacer(Modifier.width(5.dp))
                                                Text(item.text.fixLength(state.itemTextLength), modifier = Modifier.weight(0.7f), color = textDefaultColour)
                                            }
                                        },
                                        onClick = { state.choose(item) },
                                        contentPadding = PaddingValues(5.dp),
                                        modifier = Modifier
                                            // need height of items in order to scroll
                                            .onSizeChanged { size ->
                                                state.dropdownItemHeight.setOrAdd(idx, size.height)
                                            }
//                                            .height(with(LocalDensity.current) {
//                                                state.dropdownItemHeight.getOrNull(idx)?.toDp() ?: 20.dp }
//                                            )
//                                            .layout { measurable, constraints ->
//                                                val placeable = measurable.measure(constraints)
//                                                val h = state.dropdownItemHeight.getOrNull(idx)?: 48
//                                                layout(width = placeable.width, height = h) {
//                                                     val yOffset = (h - placeable.height) / 2
//                                                     placeable.placeRelative(x = 0, y = yOffset)
//                                                }
//                                            }
                                            .background(color = rowBgColour)
                                    )
                                }

                                else -> error("subtype not handled")
                            }
                        }
                    }
                }
            }
        }
    }
}


/**
 * The autocomplete list of a code editor ([CodeEditorStateHolder.autocomplete]): its items, the selected item, and the
 * requests for suggestions.
 */
@Stable
class AutocompleteStateCompose(
    //val editorState: EditorState,
    /** Gives the editor's current text. */
    val getText: () -> CharSequence,
    /** Gives the cursor position in the text. */
    val getCursorPosition: () -> Int,
    /** Gives where the list is drawn (at the cursor), in pixels. */
    val getMenuOffset: () -> IntOffset,
    /** Inserts the text of a chosen item, replacing `offset` characters before the cursor. */
    val insertText: (offset: Int, text: String) -> Unit
) : AutocompleteState {

    companion object {
        /** Sets the height of dropdown item [index], or adds it; any gap before it is filled with -1. */
        internal fun MutableList<Int>.setOrAdd(index: Int, element: Int) {
            when {
                index < this.size -> this[index] = element
                index == this.size -> this.add(element)
                else -> {
                    while (this.size < index) {
                        this.add(-1)
                    }
                    this.add(element)
                }
            }
        }
    }

    /** Finds the suggestions for a request (see [AutocompleteFunction]). */
    var requestAutocompleteSuggestions: AutocompleteFunction = { _, _ -> }

    // one scope for background work, so requests can be cancelled
    private val _scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var _requestJob: Job? = null
    private var _requestId = 0

    /** Longest item text shown, in characters, longer ones end with an ellipsis; -1 for no limit. */
    var itemTextLength by mutableStateOf(-1)

    /** Longest item label shown, in characters, longer ones end with an ellipsis; -1 for no limit. */
    var itemLabelLength by mutableStateOf(-1)

    /** Not used by the list at present; it scrolls with [scrollState]. */
    val lazyListState = LazyListState()

    /** The list's scroll position. */
    val scrollState = ScrollState(0)

    /** The measured height of each item of the list, in pixels, used to scroll to the selected item. */
    val dropdownItemHeight = mutableListOf<Int>()
    override var isVisible by mutableStateOf(false)
    override var isLoading by mutableStateOf(true)

    /** The index of the selected item, or -1. */
    var selectedIndex by mutableStateOf<Int>(-1)

    /** The items of the list. */
    var items = mutableStateListOf<AutocompleteItem>()

    //val scrollState by mutableStateOf(ScrollState(0))

    /** The selected item, or null. */
    val selectedItem get() = items.getOrNull(selectedIndex)

    /** Shows the list and asks for suggestions. */
    fun open() {
        isVisible = true
        isLoading = true
        requestSuggestions(false, 0, 0)
    }

    override fun clear() {
        items.clear()
    }

    /** Scrolls the list so the selected item is in view. */
    fun scrollToSelected() {
        _scope.launch {
            val dist = dropdownItemHeight.take(selectedIndex).sum()
            scrollState.scrollTo(dist - 100)
        }
    }

    /** Selects the next item that is not a divider, if there is one. */
    fun selectNext() {
        var nextItemIdx = selectedIndex + 1
        while (items.getOrNull(nextItemIdx) !is AutocompleteItemContent && nextItemIdx < items.size) {
            nextItemIdx++
        }
        when {
            nextItemIdx < items.size -> {
                selectedIndex = nextItemIdx
                scrollToSelected()
            }

            else -> Unit
        }
    }

    /** Selects the previous item that is not a divider, if there is one. */
    fun selectPrevious() {
        var nextItemIdx = selectedIndex - 1
        while (items.getOrNull(nextItemIdx) !is AutocompleteItemContent && nextItemIdx >= 0) {
            nextItemIdx--
        }
        when {
            nextItemIdx >= 0 -> {
                selectedIndex = nextItemIdx
                scrollToSelected()
            }

            else -> Unit
        }
    }

    /**
     * Asks for suggestions again with a proposal path change of [propDelta] (see
     * [AutocompleteRequestData.proposalPathDelta]).
     */
    fun selectPath(propDelta: Int) {
        requestSuggestions(true, propDelta, 0)
    }

    /** Selects [item] and inserts it. */
    fun choose(item: AutocompleteItem) {
        selectedIndex = items.indexOf(item)
        chooseSelected()
    }

    /** True when item [idx] is selected. */
    fun isSelected(idx: Int): Boolean = selectedIndex == idx

    /** Inserts the selected item, if it is not a divider, and closes the list. */
    fun chooseSelected() {
        val sel = this.selectedItem
        when (sel) {
            is AutocompleteItemContent -> {
                insertText(sel.offset, sel.text)
                close()
            }
        }
    }

    /** Hides and empties the list, and ignores the results of requests still running. */
    fun close() {
        _requestJob?.cancel()
        _requestJob = null
        _requestId++ // ignore results of any request still in flight
        isVisible = false
        items.clear()
        selectedIndex = -1
    }

    /**
     * Handles a key while the list is shown: Escape closes it, Enter inserts the selected item, Up and Down move the
     * selection, Right and Left and Ctrl+Space ask for suggestions again. Returns false for any other key.
     */
    fun handlePreviewKeyEvent(ev: KeyEvent): Boolean {
        var handled = true
        when {
            ev.isCtrlSpace -> requestSuggestions(true, 0, +1)
            else -> when (ev.key) {
                Key.Escape -> this.close()
                Key.Enter -> this.chooseSelected()
                Key.DirectionDown -> this.selectNext()
                Key.DirectionUp -> this.selectPrevious()
                Key.DirectionRight -> this.selectPath(+1)
                Key.DirectionLeft -> this.selectPath(-1)
                else -> handled = false
            }
        }
        return handled
    }

    private fun requestSuggestions(isOpen: Boolean, proposalPathDelta: Int, depthDelta: Int) {
        // a newer request replaces any request still in flight
        _requestJob?.cancel()
        val requestId = ++_requestId
        this.clear()
        val result = object : AutocompleteSuggestion {
            override fun provide(items: List<AutocompleteItem>) {
                if (requestId != _requestId) return // stale result from an older request
                Snapshot.withMutableSnapshot {
                    this@AutocompleteStateCompose.items.addAll(items)
                    isLoading = false
                    if (items.isNotEmpty()) {
                        selectedIndex = 0
                    }
                }
                if (items.isNotEmpty()) {
                    scrollToSelected()
                }
            }
        }
        val requestData = AutocompleteRequestData(getCursorPosition(), getText(), isOpen, selectedIndex, proposalPathDelta, depthDelta)
        _requestJob = _scope.launch {
            requestAutocompleteSuggestions.invoke(requestData, result)
        }
    }

}

