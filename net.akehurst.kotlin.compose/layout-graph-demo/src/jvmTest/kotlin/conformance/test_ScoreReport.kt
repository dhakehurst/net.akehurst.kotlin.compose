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

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The score report of formal spec part 3, section 6. It measures C1, C3 and C4 (A7 on C1 and C3 only, rendered in the
 * view), writes the table and its comparison with the committed base table to the build directory, and does not fail
 * on a worse score: the score informs a review, the hard constraints are what fail the build.
 *
 * A pull request that changes layouts copies the written `scores.csv` over [BASE_RESOURCE] (in `src/jvmTest/resources`),
 * so the base table is always that of the base branch.
 */
class test_ScoreReport {

    private companion object {
        const val BASE_RESOURCE = "/conformance/score-base.csv"
        const val SHOWN = 5
        val outDir = File("../.gradle-build/layout-graph-demo/conformance")
    }

    @Test
    fun report() {
        val demoIds = Corpus.demo().map { it.id }.toSet()
        val laid = Corpus.laidOut.filter { it.instance.id in demoIds || it.instance.id.startsWith("gen_") }
        // A7 is measured on the view's own layout, with the labels as the view placed them (part 3, section 4.1).
        val placed = viewLabels(laid.filter { null != it.analysis }.map { it.instance })
        val unreported = laid.filter { l -> null != l.analysis && l.instance.state.edgeContentById.values.any { it.texts.isNotEmpty() } }
            .map { it.instance.id }.filter { it !in placed }
        assertTrue(unreported.isEmpty(), "labels not reported by the view: ${unreported.take(SHOWN)}")
        val rows = laid.map { l ->
            val set = if (l.instance.id in demoIds) "C1" else "C3"
            val analysis = l.analysis
            if (null == analysis) {
                ScoreTable.errorRow(l.instance.id, set)
            } else {
                measured(l.instance.id, set) {
                    // The view reports no labels for an instance whose edges have none.
                    val a7 = placed[l.instance.id]?.let { a7LabelOverlaps(it.layout, it.labels) } ?: 0
                    Measures.of(analysis).copy(a7LabelOverlaps = a7)
                }
            }
        } + Corpus.stable().map { pair ->
            measured(pair.after.id, "C4") {
                val before = pair.before.layout()
                val after = pair.after.layout(previous = before)
                Measures.of(LayoutAnalysis(pair.after.state, after, pair.after.config), LayoutAnalysis(pair.before.state, before, pair.before.config))
            }
        }
        val base = test_ScoreReport::class.java.getResourceAsStream(BASE_RESOURCE)?.bufferedReader()?.use { ScoreTable.fromCsv(it.readText()) }
        val report = ScoreTable.report(base, rows)
        outDir.mkdirs()
        File(outDir, "scores.csv").writeText(ScoreTable.toCsv(rows))
        File(outDir, "score-report.md").writeText(report)
        println(report.lines().takeWhile { !it.startsWith("## ") }.joinToString("\n"))
        assertEquals(demoIds.size + GraphGenerator.routings.size * generatedSeedsPerRouting + Corpus.STABLE_PAIRS, rows.size)
        // A worse score never fails the build, but an instance that could not be laid out or measured does.
        val errors = rows.filter { null == it.tiers }.map { it.id }
        assertTrue(errors.isEmpty(), "not laid out or measured: ${errors.take(SHOWN)}")
    }

    private fun measured(id: String, set: String, measure: () -> GoalMeasures): ScoreTable.Row =
        runCatching { ScoreTable.rowOf(id, set, measure()) }.getOrElse { ScoreTable.errorRow(id, set) }
}
