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

import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraph
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class test_OneChange {

    private fun nodeIds(graph: GraphLayoutCompoundGraph): Set<String> = graph.nodes.keys + graph.children.values.flatMap { nodeIds(it) }

    private fun edgeIds(graph: GraphLayoutCompoundGraph): Set<String> = graph.edges.keys + graph.children.values.flatMap { edgeIds(it) }

    @Test
    fun stable_corpus_is_the_same_every_time() {
        assertEquals(Corpus.stable().map { it.after.id to it.change }, Corpus.stable().map { it.after.id to it.change })
    }

    @Test
    fun each_pair_differs_by_one_node_or_edge() {
        val pairs = Corpus.stable()
        assertEquals(Corpus.STABLE_PAIRS, pairs.size)
        pairs.forEach { pair ->
            val nodesBefore = nodeIds(pair.before.state.root)
            val nodesAfter = nodeIds(pair.after.state.root)
            val edgesBefore = edgeIds(pair.before.state.root)
            val edgesAfter = edgeIds(pair.after.state.root)
            val nodeChange = (nodesBefore - nodesAfter).size + (nodesAfter - nodesBefore).size
            val edgesAdded = (edgesAfter - edgesBefore).size
            val edgesRemoved = (edgesBefore - edgesAfter).size
            val ok = when {
                1 == nodeChange && nodesAfter.size > nodesBefore.size -> 1 >= edgesAdded && 0 == edgesRemoved
                1 == nodeChange -> 0 == edgesAdded
                else -> 0 == nodeChange && 1 == edgesAdded + edgesRemoved
            }
            assertTrue(ok, "${pair.after.id}: ${pair.change}")
        }
    }

    @Test
    fun changed_instances_lay_out_against_the_previous_layout() {
        Corpus.stable().take(GraphGenerator.routings.size * 2).forEach { pair ->
            val before = pair.before.layout()
            val after = pair.after.layout(previous = before)
            val current = LayoutAnalysis(pair.after.state, after, pair.after.config)
            val previous = LayoutAnalysis(pair.before.state, before, pair.before.config)
            val stability = Measures.of(current, previous).a11Stability
            assertTrue(null != stability, "${pair.after.id}: A11 not measured")
        }
    }
}
