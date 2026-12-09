/**
 * Copyright (C) 2025 Dr. David H. Akehurst (http://dr.david.h.akehurst.net)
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

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp

/** State of a [TableView]: whether the body is lazy, and the column widths measured from the header. */
//TODO: fix this
@Stable
class TableState(
    isLazy:Boolean = false,
) {
    /**
     * True: the body is a `LazyColumn`, so only the rows on screen are composed (see [TableBodyScope.tableRows]).
     * False: every row is composed.
     */
    var isLazy by mutableStateOf(isLazy)

    /**
     * The width of each column, in pixels, by column index, measured from its header cell. Body cells of a column take
     * this width (50 px until measured).
     */
    val columnWidthPx = mutableStateMapOf<Int, Int>()
}

/**
 * A table: a header row, a body and a footer row. Body cells take the width of the header cell of their column.
 * [headerContent] declares the header with [TableHeaderScope.tableHeader], [bodyContent] the rows with
 * [TableBodyScope.tableRow] and [TableBodyScope.tableRows], and [footerContent] the footer with
 * [TableFooterScope.tableFooter]. The modifiers apply to the whole table and to each of its three parts.
 */
@Composable
fun TableView(
    state: TableState,
    tableModifier: Modifier = Modifier,
    headerModifier: Modifier = Modifier,
    bodyModifier: Modifier = Modifier,
    footerModifier: Modifier = Modifier,
    headerContent: @Composable TableHeaderScope.() -> Unit = {},
    footerContent: @Composable TableFooterScope.() -> Unit = {},
    bodyContent: @Composable TableBodyScope.() -> Unit = {}
) {
    Column(
        modifier = tableModifier
    ) {
        // header
        Row(
            modifier = headerModifier,
        ) {
            headerContent.invoke(object : TableHeaderScope, RowScope by this {
                @Composable
                override fun tableHeader(rowModifier: Modifier, content: @Composable (TableHeaderRowScope.() -> Unit)) {
                    Row(modifier = rowModifier) {
                        content.invoke(object : TableHeaderRowScope, RowScope by this {
                            @Composable
                            override fun tableHeaderCell(column: Int, boxModifier: Modifier, content: @Composable BoxScope.() -> Unit) {
                                Box(modifier = boxModifier.onSizeChanged { size -> state.columnWidthPx[column] = size.width }) {
                                    content.invoke(this)
                                }
                            }
                        })
                    }
                }
            })
        }
        // body
        if (state.isLazy) {
            lazyBody(state, bodyModifier, bodyContent)
        } else {
            staticBody(state, bodyModifier, bodyContent)
        }
        // footer
        Row(
            modifier = footerModifier,
        ) {
            footerContent.invoke(object : TableFooterScope, RowScope by this {
                @Composable
                override fun tableFooter(rowModifier: Modifier, content: @Composable TableFooterRowScope.() -> Unit) {
                    Row(modifier = rowModifier) {
                        content.invoke(object : TableFooterRowScope, RowScope by this {
                            @Composable
                            override fun tableFooterCell(boxModifier: Modifier, content: @Composable (BoxScope.() -> Unit)) {
                                Box(modifier = boxModifier) {
                                    content.invoke(this)
                                }
                            }
                        })
                    }
                }
            })
        }
    }
}


/** What a table body declares, in order: single rows, and blocks of rows made from a list of items. */
private sealed class TableBodySection {
    class Single(val rowModifier: @Composable () -> Modifier, val content: @Composable TableRowScope.() -> Unit) : TableBodySection()
    class Many<T>(
        val items: List<T>,
        val key: ((T) -> Any)?,
        val rowModifier: @Composable (T) -> Modifier,
        val content: @Composable TableRowScope.(T) -> Unit,
    ) : TableBodySection()
}

/**
 * Runs [bodyContent] to collect what it declares. Only the declarations run here: the content of a row
 * runs when the row is shown, so in lazy mode the rows of a [TableBodyScope.tableRows] block that are
 * off screen never run.
 */
@Composable
private fun collectBodySections(bodyContent: @Composable TableBodyScope.() -> Unit): List<TableBodySection> {
    // a fresh list for each composition (not remembered): it reflects the latest bodyContent
    val sections = mutableListOf<TableBodySection>()
    // bodyContent is a composable lambda, so it can recompose on its own (e.g. when a list it reads changes);
    // its declarations then arrive after this collection has finished, so the body (the caller, which shows
    // the collected rows) is recomposed to collect them again
    val bodyScope = currentRecomposeScope
    var collecting = true
    fun add(section: TableBodySection) {
        if (collecting) sections.add(section) else bodyScope.invalidate()
    }
    bodyContent(
        object : TableBodyScope {
            @Composable
            override fun tableRow(rowModifier: @Composable () -> Modifier, content: @Composable TableRowScope.() -> Unit) {
                add(TableBodySection.Single(rowModifier, content))
            }

            override fun <T> tableRows(
                items: List<T>,
                key: ((item: T) -> Any)?,
                rowModifier: @Composable (item: T) -> Modifier,
                content: @Composable TableRowScope.(item: T) -> Unit
            ) {
                add(TableBodySection.Many(items, key, rowModifier, content))
            }
        }
    )
    collecting = false
    return sections
}

@Composable
private fun TableBodyRow(state: TableState, rowModifier: Modifier, content: @Composable TableRowScope.() -> Unit) {
    Row(modifier = rowModifier) {
        val tableRowScope = object : TableRowScope, RowScope by this {
            @Composable
            override fun tableCell(column: Int, boxModifier: Modifier, content: @Composable BoxScope.() -> Unit) {
                val widthPx = state.columnWidthPx[column] ?: 50
                val widthDp = with(LocalDensity.current) { widthPx.toDp() }
                Box(modifier = boxModifier.width(widthDp)) {
                    content.invoke(this)
                }
            }
        }
        content.invoke(tableRowScope)
    }
}

@Composable
private fun lazyBody(state: TableState, bodyModifier: Modifier, bodyContent: @Composable TableBodyScope.() -> Unit = {}) {
    val sections = collectBodySections(bodyContent)
    LazyColumn(
        modifier = bodyModifier
    ) {
        for (section in sections) {
            when (section) {
                is TableBodySection.Single -> item {
                    TableBodyRow(state, section.rowModifier(), section.content)
                }

                is TableBodySection.Many<*> -> lazyRows(state, section)
            }
        }
    }
}

private fun <T> LazyListScope.lazyRows(state: TableState, section: TableBodySection.Many<T>) {
    val key = section.key
    items(section.items.size, key = key?.let { k -> { index: Int -> k(section.items[index]) } }) { index ->
        val item = section.items[index]
        TableBodyRow(state, section.rowModifier(item)) { section.content(this, item) }
    }
}

@Composable
private fun staticBody(state: TableState, bodyModifier: Modifier, bodyContent: @Composable TableBodyScope.() -> Unit = {}) {
    val sections = collectBodySections(bodyContent)
    Column(
        modifier = bodyModifier
    ) {
        for (section in sections) {
            when (section) {
                is TableBodySection.Single -> TableBodyRow(state, section.rowModifier(), section.content)
                is TableBodySection.Many<*> -> staticRows(state, section)
            }
        }
    }
}

@Composable
private fun <T> staticRows(state: TableState, section: TableBodySection.Many<T>) {
    val key = section.key
    section.items.forEachIndexed { index, item ->
        // keyed like the lazy rows, so a row keeps its state when rows are added or removed before it
        key(key?.invoke(item) ?: index) {
            TableBodyRow(state, section.rowModifier(item)) { section.content(this, item) }
        }
    }
}


/** Where a [TableView]'s header is declared. */
interface TableHeaderScope : RowScope {
    /** The header row. Its cells ([TableHeaderRowScope.tableHeaderCell]) set the column widths. */
    @Composable
    fun tableHeader(rowModifier: Modifier = Modifier, content: @Composable TableHeaderRowScope.() -> Unit = {})
}

/** Where the cells of a header row are declared. */
interface TableHeaderRowScope : RowScope {
    /**
     * The header cell of [column] (counted from 0). Its measured width becomes the width of the column's body cells.
     */
    @Composable
    fun tableHeaderCell(column: Int, boxModifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit)
}

/** Where a [TableView]'s footer is declared. */
interface TableFooterScope : RowScope {
    /** The footer row. */
    @Composable
    fun tableFooter(rowModifier: Modifier = Modifier, content: @Composable TableFooterRowScope.() -> Unit = {})
}

/** Where the cells of a footer row are declared. */
interface TableFooterRowScope : RowScope {
    /** A footer cell. Footer cells size themselves; they do not follow the column widths. */
    @Composable
    fun tableFooterCell(boxModifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit)
}

/** Where a [TableView]'s body rows are declared. */
interface TableBodyScope {
    /**
     * One row. Its content runs whenever the body is composed, in lazy mode too, so for many rows
     * use [tableRows].
     */
    @Composable
    fun tableRow(rowModifier: @Composable () -> Modifier = { Modifier }, content: @Composable TableRowScope.() -> Unit = {})

    /**
     * One row for each of [items], like `LazyColumn`'s `items`. In lazy mode ([TableState.isLazy]) only the rows
     * on screen are composed. [key] gives each row a stable key (it must be unique among the table's keyed rows),
     * so a row keeps its state when rows are inserted, removed or moved; without it rows are keyed by position.
     */
    fun <T> tableRows(
        items: List<T>,
        key: ((item: T) -> Any)? = null,
        rowModifier: @Composable (item: T) -> Modifier = { Modifier },
        content: @Composable TableRowScope.(item: T) -> Unit
    )
}


/** Where the cells of a body row are declared. */
interface TableRowScope : RowScope {
    /** The cell of [column] (counted from 0), as wide as that column's header cell. */
    @Composable
    fun tableCell(column: Int, boxModifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit)
}

