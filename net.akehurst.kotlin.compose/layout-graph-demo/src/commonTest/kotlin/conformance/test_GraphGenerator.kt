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

import net.akehurst.kotlin.compose.layout.graph.EdgeLabelPlacement
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraph
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundPort
import net.akehurst.kotlin.compose.layout.graph.LayerDirection
import net.akehurst.kotlin.compose.layout.graph.SugiyamaChildLayout
import net.akehurst.kotlin.compose.layout.graph.TessellateChildLayout
import net.akehurst.kotlin.compose.layout.graph.TreeChildLayout
import net.akehurst.kotlin.compose.layout.graph.validateInvariants
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The seeded generator of corpus C3 (formal spec part 3, section 2). */
class test_GraphGenerator {

    private fun levels(g: GraphLayoutCompoundGraph): List<GraphLayoutCompoundGraph> = listOf(g) + g.children.values.flatMap { levels(it) }

    private fun depth(g: GraphLayoutCompoundGraph): Int = 1 + (g.children.values.maxOfOrNull { depth(it) } ?: 0)

    @Test
    fun the_same_seed_gives_the_same_instance() {
        GraphGenerator.routings.forEach { routing ->
            (0 until 20).forEach { seed ->
                val a = GraphGenerator.generate(seed, routing)
                val b = GraphGenerator.generate(seed, routing)
                assertEquals(a.id, b.id)
                assertEquals(a.state.root, b.state.root, a.id)
                // A label's content is a new lambda each time, so labels are compared by their ids and sizes.
                fun contents(i: ConformanceInstance) = i.state.edgeContentById.mapValues { (_, c) ->
                    c.copy(texts = emptyList()) to c.texts.map { it.position to it.id }
                }
                assertEquals(contents(a), contents(b), a.id)
                assertEquals(a.portLabelSizesById, b.portLabelSizesById, a.id)
                assertEquals(a.endLabelPlacement, b.endLabelPlacement, a.id)
                assertEquals(a.endLabelSizesById, b.endLabelSizesById, a.id)
            }
        }
    }

    @Test
    fun every_instance_is_valid_and_within_the_corpus_limits() {
        GraphGenerator.corpus().forEach { instance ->
            val validation = instance.state.validateInvariants()
            assertTrue(validation.isValid, "${instance.id}: ${validation.errors}")
            val all = levels(instance.state.root)
            assertTrue(4 >= depth(instance.state.root), "${instance.id}: deeper than 3 levels below the root")
            assertTrue(60 >= all.sumOf { it.nodes.size }, "${instance.id}: too many nodes")
            all.forEach { level -> assertTrue(level.nodes.size in 2..30, "${instance.id}: level ${level.id} has ${level.nodes.size} nodes") }
        }
    }

    /** What one generated instance holds, read from its model. */
    private class Contents(instance: ConformanceInstance) {
        val levels = levels(instance.state.root)
        val nodes = levels.flatMap { it.nodes.values }
        val edges = levels.flatMap { it.edges.values }
        val ports = nodes.flatMap { allPorts(it.ports) }
        val portIds = ports.map { it.id }.toSet()
        val edgeIds = edges.map { it.id }.toSet()
        val nodeLevel = levels.flatMap { level -> level.nodes.keys.map { it to level.id } }.toMap()

        private fun levels(g: GraphLayoutCompoundGraph): List<GraphLayoutCompoundGraph> = listOf(g) + g.children.values.flatMap { levels(it) }

        private fun allPorts(ports: List<GraphLayoutCompoundPort>): List<GraphLayoutCompoundPort> = ports + ports.flatMap { allPorts(it.ports) }
    }

    /** Each feature the corpus must hold somewhere, with how to see it in one instance. */
    private val features: Map<String, (ConformanceInstance, Contents) -> Boolean> = listOf(
        feature("layered top down") { _, c -> c.levels.any { LayerDirection.TOP_DOWN == (it.childLayout as? SugiyamaChildLayout)?.direction } },
        feature("layered left right") { _, c -> c.levels.any { LayerDirection.LEFT_RIGHT == (it.childLayout as? SugiyamaChildLayout)?.direction } },
        feature("tree") { _, c -> c.levels.any { it.childLayout is TreeChildLayout } },
        feature("grid") { _, c -> c.levels.any { TessellateChildLayout == it.childLayout } },
        feature("inherited layout") { _, c -> c.levels.any { null == it.childLayout } },
        feature("depth 3") { i, _ -> 4 == depth(i.state.root) },
        feature("pinned port") { _, c -> c.ports.any { null != it.side } },
        feature("free port") { _, c -> c.ports.any { null == it.side } },
        feature("nested port") { _, c -> c.ports.any { it.ports.isNotEmpty() } },
        feature("port label") { i, _ -> i.portLabelSizesById.isNotEmpty() },
        feature("side restriction") { _, c -> c.nodes.any { null != it.incomingSides || null != it.outgoingSides } },
        feature("all outlines") { _, c -> 4 <= c.nodes.map { it.outline::class }.toSet().size },
        feature("self loop") { _, c -> c.edges.any { it.sourceId == it.targetId } },
        feature("edge on edge") { _, c -> c.edges.any { it.sourceId in c.edgeIds || it.targetId in c.edgeIds } },
        feature("edge at port") { _, c -> c.edges.any { it.sourceId in c.portIds || it.targetId in c.portIds } },
        feature("edge across levels") { _, c ->
            c.edges.any { it.sourceId in c.nodeLevel && it.targetId in c.nodeLevel && c.nodeLevel[it.sourceId] != c.nodeLevel[it.targetId] }
        },
        feature("bus group") { _, c -> c.edges.any { null != it.busGroup } },
        feature("end symbol") { i, _ -> i.state.edgeContentById.values.any { null != it.startSymbol || null != it.endSymbol } },
        feature("edge label") { i, _ -> i.state.edgeContentById.values.any { it.texts.isNotEmpty() } },
        feature("end labels beside their line") { i, _ -> EdgeLabelPlacement.BESIDE_LINE == i.endLabelPlacement && i.endLabelSizesById.isNotEmpty() },
        feature("end labels on their line") { i, _ -> EdgeLabelPlacement.ON_LINE == i.endLabelPlacement && i.endLabelSizesById.isNotEmpty() }
    ).toMap() + GraphGenerator.routings.associate { routing -> feature("routing $routing") { i, _ -> routing == i.state.routing } }

    private fun feature(name: String, check: (ConformanceInstance, Contents) -> Boolean) = name to check

    @Test
    fun the_corpus_covers_every_feature_it_should() {
        val missing = features.keys.toMutableSet()
        GraphGenerator.corpus().forEach { instance ->
            val contents = Contents(instance)
            missing.removeAll { features.getValue(it)(instance, contents) }
        }
        assertEquals(emptySet(), missing)
    }

    @Test
    fun generated_instances_lay_out_and_can_be_measured() {
        GraphGenerator.corpus(seedsPerRouting = 3).forEach { instance ->
            val measures = Measures.of(instance.analyse())
            assertTrue(0.0 < measures.a10Area, instance.id)
        }
    }
}
