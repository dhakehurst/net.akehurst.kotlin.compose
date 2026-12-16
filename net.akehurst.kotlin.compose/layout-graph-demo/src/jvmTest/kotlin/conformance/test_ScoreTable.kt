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

import kotlin.test.Test
import kotlin.test.assertEquals

class test_ScoreTable {

    private fun row(id: String, t1: String, t2: String, t3: String) =
        ScoreTable.Row(id, "C1", ScoreTable.measureColumns.associateWith { "0.00" } + mapOf("T1" to t1, "T2" to t2, "T3" to t3))

    @Test
    fun csv_reads_back_what_it_writes() {
        val rows = listOf(row("a", "1.00", "2.50", "300.00"), ScoreTable.errorRow("b", "C3"))
        assertEquals(rows, ScoreTable.fromCsv(ScoreTable.toCsv(rows)))
    }

    @Test
    fun compare_goes_by_the_first_tier_that_differs() {
        val base = listOf(
            row("same", "1.00", "2.00", "3.00"),
            row("t1_better", "2.00", "1.00", "1.00"),
            row("t2_worse", "1.00", "2.00", "1.00"),
            row("t3_worse_t2_better", "1.00", "2.00", "1.00"),
            row("gone", "0.00", "0.00", "0.00"),
            ScoreTable.errorRow("fixed", "C3"),
            row("broken", "0.00", "0.00", "0.00")
        )
        val current = listOf(
            row("same", "1.00", "2.00", "3.00"),
            row("t1_better", "1.00", "900.00", "900.00"),
            row("t2_worse", "1.00", "2.01", "0.00"),
            row("t3_worse_t2_better", "1.00", "1.00", "9.00"),
            ScoreTable.errorRow("broken", "C3"),
            row("fixed", "0.00", "0.00", "0.00"),
            row("new", "0.00", "0.00", "0.00")
        )
        val changes = ScoreTable.compare(base, current).associate { it.id to (it.change to it.tier) }
        assertEquals(
            mapOf(
                "same" to (ScoreTable.Change.SAME to 0),
                "t1_better" to (ScoreTable.Change.BETTER to 1),
                "t2_worse" to (ScoreTable.Change.WORSE to 2),
                "t3_worse_t2_better" to (ScoreTable.Change.BETTER to 2),
                "broken" to (ScoreTable.Change.ERROR to 0),
                "fixed" to (ScoreTable.Change.BETTER to 0),
                "new" to (ScoreTable.Change.NEW to 0),
                "gone" to (ScoreTable.Change.GONE to 0)
            ),
            changes
        )
    }

    @Test
    fun report_lists_worse_instances() {
        val report = ScoreTable.report(listOf(row("a", "0.00", "1.00", "1.00")), listOf(row("a", "1.00", "1.00", "1.00")))
        assertEquals(true, report.contains("## Worse (1)"), report)
        assertEquals(true, report.contains("| a | 1 | 0.00, 1.00, 1.00 | 1.00, 1.00, 1.00 |"), report)
    }
}
