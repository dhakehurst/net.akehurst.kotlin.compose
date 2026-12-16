/*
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

package net.akehurst.kotlin.compose.layout.graph.demo.conformance

import java.util.Locale

/**
 * The score table of formal spec part 3, section 6: one row per instance with its tier totals and every measure, as
 * CSV, and the comparison of two tables (a branch against its base) by the tier order.
 */
internal object ScoreTable {

    /** The columns after the instance id and its corpus set. */
    val measureColumns = listOf(
        "T1", "T2", "T3", "A1", "A2", "A3", "A4", "A5", "A6", "A7", "A8", "A9", "A10",
        "A11layers", "A11order", "A11moved", "A12", "A13", "A14", "A15", "A16"
    )

    /** One row: an instance's id, its corpus set, and its values by column (text, as written). */
    data class Row(val id: String, val set: String, val values: Map<String, String>) {
        val tiers: List<Double>? get() = listOf("T1", "T2", "T3").map { values[it]?.toDoubleOrNull() ?: return null }
    }

    private const val NOT_MEASURED = "-"
    private const val ERROR = "error"

    /** The row of an instance laid out and measured. */
    fun rowOf(id: String, set: String, m: GoalMeasures): Row {
        val score = ScoreWeights.scoreOf(m)
        val stability = m.a11Stability
        val values = listOf(
            fmt(score.tier1), fmt(score.tier2), fmt(score.tier3),
            "${m.a1Crossings}", "${m.a2ReversedEdges}", "${m.a3Bends}", fmt(m.a4Length), "${m.a5LaneConflicts}",
            "${m.a6ClearanceShortfalls}", m.a7LabelOverlaps?.toString() ?: NOT_MEASURED, "${m.a8Jogs}", fmt(m.a9Balance),
            fmt(m.a10Area), stability?.layerChanges?.toString() ?: NOT_MEASURED, stability?.reversedPairs?.toString() ?: NOT_MEASURED,
            stability?.let { fmt(it.displacement) } ?: NOT_MEASURED, "${m.a12TreeShape}", "${m.a13GridShape}", fmt(m.a14SpacingShortfall),
            "${m.a15CrossContainerReversals}", "${m.a16EdgesThroughNodes}"
        )
        return Row(id, set, measureColumns.zip(values).toMap())
    }

    /** The row of an instance that could not be laid out or measured. */
    fun errorRow(id: String, set: String): Row = Row(id, set, measureColumns.associateWith { ERROR })

    /** Two decimals, the same on every machine, so a table only changes where a layout changed. */
    fun fmt(value: Double): String = String.format(Locale.ROOT, "%.2f", value)

    fun toCsv(rows: List<Row>): String = buildString {
        appendLine((listOf("id", "set") + measureColumns).joinToString(","))
        rows.forEach { row -> appendLine((listOf(row.id, row.set) + measureColumns.map { row.values.getValue(it) }).joinToString(",")) }
    }

    fun fromCsv(text: String): List<Row> {
        val lines = text.lines().filter { it.isNotBlank() }
        if (lines.isEmpty()) return emptyList()
        val header = lines.first().split(",")
        return lines.drop(1).map { line ->
            val cells = header.zip(line.split(",")).toMap()
            Row(cells.getValue("id"), cells.getValue("set"), cells - "id" - "set")
        }
    }

    /** How one instance's score moved: by the first tier that differs, lower being better. */
    enum class Change { BETTER, WORSE, SAME, NEW, GONE, ERROR }

    /** An instance's change, its base and current tier totals, and the first tier that differs (1-3, 0 if none). */
    data class Difference(val id: String, val set: String, val change: Change, val base: List<Double>?, val current: List<Double>?, val tier: Int)

    /** Compares [current] with [base], instance by instance, in the order of [current] then instances that are gone. */
    fun compare(base: List<Row>, current: List<Row>): List<Difference> {
        val baseById = base.associateBy { it.id }
        val currentIds = current.map { it.id }.toSet()
        val compared = current.map { row ->
            val before = baseById[row.id]
            val beforeTiers = before?.tiers
            val afterTiers = row.tiers
            when {
                null == before -> Difference(row.id, row.set, Change.NEW, null, afterTiers, 0)
                null == afterTiers -> Difference(row.id, row.set, if (null == beforeTiers) Change.SAME else Change.ERROR, beforeTiers, null, 0)
                null == beforeTiers -> Difference(row.id, row.set, Change.BETTER, null, afterTiers, 0)
                else -> differenceOf(row, beforeTiers, afterTiers)
            }
        }
        val gone = base.filter { it.id !in currentIds }.map { Difference(it.id, it.set, Change.GONE, it.tiers, null, 0) }
        return compared + gone
    }

    private fun differenceOf(row: Row, before: List<Double>, after: List<Double>): Difference {
        val tier = before.indices.firstOrNull { before[it] != after[it] }
        return when {
            null == tier -> Difference(row.id, row.set, Change.SAME, before, after, 0)
            after[tier] < before[tier] -> Difference(row.id, row.set, Change.BETTER, before, after, tier + 1)
            else -> Difference(row.id, row.set, Change.WORSE, before, after, tier + 1)
        }
    }

    /** The report of formal spec part 3, section 6, in Markdown: totals per set, then the instances that changed. */
    fun report(base: List<Row>?, current: List<Row>, listed: Int = LISTED): String = buildString {
        appendLine("# Layout score report")
        appendLine()
        appendLine("Lower is better. Tier 1 beats tier 2, tier 2 beats tier 3 (formal spec part 3, section 5; weights provisional).")
        appendLine("A7 is measured in the view, on C1 and C3 only.")
        appendLine()
        appendLine("| Set | Instances | Errors | T1 | T2 | T3 | base T1 | base T2 | base T3 |")
        appendLine("|---|---|---|---|---|---|---|---|---|")
        current.map { it.set }.distinct().forEach { set ->
            val rows = current.filter { set == it.set }
            val baseRows = base?.filter { set == it.set }
            appendLine("| $set | ${rows.size} | ${rows.count { null == it.tiers }} | ${totals(rows)} | ${baseRows?.let { totals(it) } ?: "- | - | -"} |")
        }
        appendLine()
        if (null == base) {
            appendLine("No base table to compare with.")
            return@buildString
        }
        val differences = compare(base, current)
        val counts = Change.entries.joinToString(", ") { change -> "${differences.count { change == it.change }} ${change.name.lowercase()}" }
        appendLine("Against the base: $counts.")
        listOf(Change.WORSE, Change.ERROR, Change.BETTER, Change.NEW, Change.GONE).forEach { change ->
            val changed = differences.filter { change == it.change }.sortedWith(compareBy({ it.tier }, { it.id }))
            if (changed.isNotEmpty()) {
                appendLine()
                val title = change.name.lowercase().replaceFirstChar { it.uppercase() }
                val shown = if (listed < changed.size) ", first $listed" else ""
                appendLine("## $title (${changed.size}$shown)")
                appendLine()
                appendLine("| Instance | Tier | base T1, T2, T3 | T1, T2, T3 |")
                appendLine("|---|---|---|---|")
                changed.take(listed).forEach { d ->
                    val tier = if (0 == d.tier) "-" else "${d.tier}"
                    appendLine("| ${d.id} | $tier | ${tiersText(d.base)} | ${tiersText(d.current)} |")
                }
            }
        }
    }

    private fun tiersText(tiers: List<Double>?): String = tiers?.joinToString { fmt(it) } ?: "-"

    private fun totals(rows: List<Row>): String {
        val tiers = rows.mapNotNull { it.tiers }
        return (0 until TIERS).joinToString(" | ") { i -> fmt(tiers.sumOf { it[i] }) }
    }

    private const val TIERS = 3
    private const val LISTED = 50
}
