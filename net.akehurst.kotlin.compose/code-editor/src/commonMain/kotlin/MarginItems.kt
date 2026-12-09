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

import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import net.akehurst.kotlin.compose.editor.api.MarginItem

/** The [MarginItem] that [MarginItemsStateHolder.addAnnotation] makes. */
data class MarginItemDefault(
    override val lineNumber: Int,
    override val kind: String,
    override val text: String,
    override val icon: ImageVector,
    override val color: Color
) : MarginItem

/** The margin's width and its items, placed for the current view. */
data class MarginItemListState(
    /** The width of the margin. */
    val marginWidth: Dp,
    /** The margin items with their places (at present all items, not only those in view). */
    val visibleItems: List<MarginItemState>
)

/** A margin item and where it is drawn. */
data class MarginItemState(
    /** The margin item. */
    val item: MarginItem,
    /** The top of the item's line, in pixels from the top of the view. */
    val offsetFromTopOfViewport: Float,
    /**
     * The middle of the item's line, in pixels from the top of the view; where the item's detail (on hover) is placed.
     */
    val detailOffsetFromTopOfViewport: Float,
)

/**
 * The list of margin items, as a state flow.
 *
 * @property _mutableStateFlow the list, to change.
 */
@Stable
class MarginItemsStateHolder {

    val _mutableStateFlow = MutableStateFlow(emptyList<MarginItem>())

    /** The list, to read and collect. */
    val stateFlow = _mutableStateFlow.asStateFlow()

    /** The current list. */
    val value get() = _mutableStateFlow.value

    /** Removes all items. */
    fun clear() {
        _mutableStateFlow.update { emptyList() }
    }

    /** Adds an item for [lineNumber] (counted from 0). */
    fun addAnnotation(lineNumber: Int, kind:String, text: String, icon: ImageVector, color: Color) {
        _mutableStateFlow.update {
            it + MarginItemDefault(lineNumber, kind, text, icon, color)
        }
    }
}