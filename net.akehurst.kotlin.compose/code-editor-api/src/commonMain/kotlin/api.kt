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

package net.akehurst.kotlin.compose.editor.api

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle

/**
 * Gives the styled segments of one line, from its number (counted from 0), the position where it starts in the text
 * and its text. For a caller that styles text line by line; the editor itself does not call it.
 */
typealias LineTokensFunction = ((lineNumber: Int, lineStartPosition: Int, lineText: String) -> List<EditorSegmentStyle>)

/**
 * Finds autocomplete suggestions for [AutocompleteRequestData] and passes them to [AutocompleteSuggestion.provide].
 * The editor calls it on a background coroutine (`Dispatchers.Default`); a newer request cancels the older one, and
 * suggestions provided for an older request are ignored.
 */
typealias AutocompleteFunction = suspend (request:AutocompleteRequestData, result: AutocompleteSuggestion) -> Unit


/** What an autocomplete request is for. */
data class AutocompleteRequestData(
    /** The cursor position in [text]. */
    val position: Int,
    /** The whole text. */
    val text: CharSequence,
    /** False when the user opens the suggestion list; true for a new request made while it is open. */
    val isOpen: Boolean,
    /** The index of the item selected in the list when the request is made, or -1. */
    val currentIndex: Int,
    /**
     * +1 or -1 when the user pressed Right or Left in the open list (to move to a next or previous proposal),
     * otherwise 0.
     */
    val proposalPathDelta: Int,
    /** +1 when the user pressed Ctrl+Space again in the open list (to ask for more), otherwise 0. */
    val depthDelta: Int
)

/** How a text marker underlines its text (see [ComposeCodeViewer.addTextMarker]). */
enum class TextDecorationStyle {
    /** No underline. */
    NONE,

    /** A straight underline. */
    STRAIGHT,

    /** A wavy underline, as for spelling or compile errors. */
    SQUIGGLY
}

/** A read-only code view: text with line styles, text markers and margin items. */
interface ComposeCodeViewer {
    /** The text. Setting it replaces the text. */
    var rawText: String

    /**
     * The styled segments of each line, by line number (lines split at `'\n'`,
     * counted from 0). Lines without an entry are drawn unstyled.
     */
    var lineStyles: Map<Int,List<EditorSegmentStyle>>

    /**
     * The text with the line styles and text markers of the lines in view applied (without any ghost text). Setting it
     * replaces the text with its text; the styles shown still come from [lineStyles] and the markers.
     */
    var annotatedText: AnnotatedString

    /**
     * Indicators that sit in the margin next to a specific line; see [addMarginItem].
     */
    val marginItems: List<MarginItem>

    /** Removes all text markers. */
    fun clearTextMarkers()

    /**
     * Marks [length] characters from [position] with [style] and an underline [decoration], for example to show an
     * error.
     */
    fun addTextMarker(position:Int, length:Int, style: SpanStyle, decoration:TextDecorationStyle = TextDecorationStyle.NONE)

    /** Removes all margin items. */
    fun clearMarginItems()

    /**
     * Shows [icon] in [color] in the margin next to line [lineNumber] (counted from 0), with [text] shown when the
     * pointer is over it. [kind] is for the caller, for example "error".
     */
    fun addMarginItem(lineNumber: Int, kind: String, text: String, icon: ImageVector, color: Color)

}

/** An editable code view, with autocomplete and find/replace. */
interface ComposeCodeEditor : ComposeCodeViewer {

    /** Called with the text once for the initial text and then once for each change. */
    var onTextChange: (CharSequence) -> Unit

    /** The state of the autocomplete list. */
    val autocomplete: AutocompleteState

    /** Finds the suggestions when the user asks for them (Ctrl+Space). */
    var requestAutocompleteSuggestions: AutocompleteFunction

    /** The state of the find/replace bar. */
    val findReplace: FindReplaceState

    /** Gives the editor the keyboard focus. */
    fun focus()
}

/** The state of an editor's find/replace bar (opened with Ctrl+F, or Ctrl+R for replace). */
interface FindReplaceState {
    /** True when the bar is shown. */
    val isVisible: Boolean

    /** True when the replace field is shown too. */
    val isReplaceVisible: Boolean

    /** The text or regular expression searched for. */
    val query: String

    /** The text that replaces a match. */
    val replacement: String

    /** How many matches there are in the text. */
    val matchCount: Int

    /** The index of the current match, or -1 when there is none. */
    val currentMatchIndex: Int

    /** True when the search tells upper from lower case. */
    val isCaseSensitive: Boolean

    /** True when [query] is a regular expression. */
    val isRegex: Boolean

    /** True when [query] is not a valid regular expression. */
    val isRegexError: Boolean

    /** Shows the bar, with the replace field when [showReplace] is true. */
    fun open(showReplace: Boolean = false)

    /** Hides the bar. */
    fun close()

    /** Moves to the next match, after the last back to the first. */
    fun findNext()

    /** Moves to the previous match, before the first to the last. */
    fun findPrevious()

    /** Switches [isCaseSensitive] and searches again. */
    fun toggleCaseSensitive()

    /** Switches [isRegex] and searches again. */
    fun toggleRegex()

    /** Replaces the current match with [replacement]. */
    fun replaceCurrent()

    /** Replaces every match with [replacement]. */
    fun replaceAll()
}

/** The state of an editor's autocomplete list. */
interface AutocompleteState {
    /** True when the list is shown. */
    val isVisible: Boolean

    /** True while the suggestions for the list are being found. */
    val isLoading: Boolean

    /** Removes the items from the list. */
    fun clear()
}

/** A styled segment of one line (see [ComposeCodeViewer.lineStyles]). */
interface EditorSegmentStyle {
    /**
     * style for this segment of text
     */
    val style: SpanStyle

    /**
     * starting offset in the line for this segment. Lines start at offset 0
     */
    val start: Int

    /**
     * finish offset (exclusive) in the line for this segment. Lines start at offset 0
     */
    val finish: Int
}

/** An entry of the autocomplete list: an [AutocompleteItemContent] or the [AutocompleteItemDivider]. */
interface AutocompleteItem

/** A suggestion the user can choose. */
interface AutocompleteItemContent : AutocompleteItem {

    /**
     * text to insert if selected
     */
    val text: String

    /**
     * how many characters before the cursor are replaced by [text] (for example the length of the prefix typed so far);
     * kept within the text, so a value larger than the cursor position replaces from the start of the text
     */
    val offset:Int

    /**
     * when not null, shown in the autocomplete list before [text], smaller and in grey (for example the kind of item)
     */
    val label: String?

    /** Whether this item is the same suggestion as [other]. The editor does not call it. */
    fun equalTo(other: AutocompleteItem): Boolean
}

/** A line between groups of suggestions. */
object AutocompleteItemDivider : AutocompleteItem {}

/** Receives the suggestions of one request. */
interface AutocompleteSuggestion {
    /**
     * Shows [items] in the list and selects the first. Suggestions for a request that a newer one replaced are
     * ignored.
     */
    fun provide(items: List<AutocompleteItem>)
}

/** An indicator in the margin next to a line (see [ComposeCodeViewer.addMarginItem]). */
interface MarginItem {
    /** The line, counted from 0. */
    val lineNumber: Int

    /** A category for the caller, for example "error". Not used for drawing. */
    val kind: String

    /** Shown when the pointer is over the icon. */
    val text: String

    /** The icon shown in the margin. */
    val icon: ImageVector

    /** The icon's colour. */
    val color: Color
}