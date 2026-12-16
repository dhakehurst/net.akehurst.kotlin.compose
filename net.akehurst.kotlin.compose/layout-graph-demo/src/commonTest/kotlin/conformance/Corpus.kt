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

import net.akehurst.kotlin.compose.layout.graph.EdgeRouting
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraph
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraphState
import net.akehurst.kotlin.compose.layout.graph.demo.DemoScenario
import net.akehurst.kotlin.compose.layout.graph.demo.DemoScenarios
import net.akehurst.kotlin.compose.layout.graph.demo.toCompoundGraphState
import kotlin.random.Random

/**
 * How many seeds of each routing of the generated corpus C3 the property tests run on this platform: all
 * ([GraphGenerator.SEEDS_PER_ROUTING]) on the JVM, the first 50 on JS and Wasm, to keep browser test time short.
 */
internal expect val generatedSeedsPerRouting: Int

/** The corpus of formal spec part 3, section 2, that the property tests run over. */
internal object Corpus {

    /** C1: the demo scenarios, each with every routing. */
    fun demo(): List<ConformanceInstance> = DemoScenarios.all.flatMap { scenario ->
        GraphGenerator.routings.map { routing ->
            ConformanceInstance("${scenario.id}_${routing.name.lowercase()}", scenario.stateWith(routing))
        }
    }

    /** C2: C1 with each expanded container collapsed in turn. */
    fun collapsed(): List<ConformanceInstance> = DemoScenarios.all.flatMap { scenario ->
        GraphGenerator.routings.flatMap { routing ->
            containerIds(scenario.toCompoundGraphState().root).mapNotNull { containerId ->
                val state = scenario.stateWith(routing)
                val container = find(state.root, containerId)
                if (null == container || container.isCollapsed) {
                    null
                } else {
                    container.isCollapsed = true
                    ConformanceInstance("${scenario.id}_${routing.name.lowercase()}_collapsed_$containerId", state)
                }
            }
        }
    }

    /** C3: the generated instances this platform runs. */
    fun generated(): List<ConformanceInstance> = GraphGenerator.corpus(generatedSeedsPerRouting).toList()

    /** How many pairs the stable corpus C4 has (formal spec part 3, section 2). */
    const val STABLE_PAIRS = 200

    /** Keeps the random source of a C4 change apart from the one that generated its instance. */
    private const val STABLE_SALT = 1_000_003

    /** A C4 pair: a generated instance, and the same instance after [change], to be laid out against the first one. */
    class StablePair(val before: ConformanceInstance, val after: ConformanceInstance, val change: String)

    /**
     * C4: pairs of a generated instance (the first seeds, the routings in turn) and the same instance with one node or
     * edge added or removed ([OneChange]).
     */
    fun stable(): List<StablePair> = (0 until STABLE_PAIRS).map { i ->
        val routing = GraphGenerator.routings[i % GraphGenerator.routings.size]
        val seed = i / GraphGenerator.routings.size
        val before = GraphGenerator.generate(seed, routing)
        val changed = GraphGenerator.generate(seed, routing)
        val change = OneChange.apply(changed.state.root, Random(STABLE_SALT + i))
        val after = ConformanceInstance(
            "stable_${routing.name.lowercase()}_$seed", changed.state, changed.portLabelSizesById, changed.config,
            changed.endLabelPlacement, changed.endLabelSizesById
        )
        StablePair(before, after, change)
    }

    /**
     * The scenario's graph with [routing], and its node, edge and port label contents: `copy` of the state keeps only
     * the graph, and an edge's end symbols take room in the layout.
     */
    private fun DemoScenario.stateWith(routing: EdgeRouting): GraphLayoutCompoundGraphState {
        val original = toCompoundGraphState()
        return original.copy(routing = routing).also { state ->
            state.nodeContentById.putAll(original.nodeContentById)
            state.edgeContentById.putAll(original.edgeContentById)
            state.portLabelContentById.putAll(original.portLabelContentById)
        }
    }

    private fun containerIds(graph: GraphLayoutCompoundGraph): List<String> =
        graph.children.keys.sorted().flatMap { listOf(it) + containerIds(graph.children.getValue(it)) }

    private fun find(graph: GraphLayoutCompoundGraph, id: String): GraphLayoutCompoundGraph? =
        graph.children[id] ?: graph.children.values.firstNotNullOfOrNull { find(it, id) }

    /** One instance, laid out and read, or why it could not be laid out. */
    class Laid(val instance: ConformanceInstance, val analysis: LayoutAnalysis?, val error: Throwable?)

    /** C1, C2 and C3, each laid out once for all the property tests of a run. */
    val laidOut: List<Laid> by lazy {
        (demo() + collapsed() + generated()).map { instance ->
            val analysis = runCatching { instance.analyse() }
            Laid(instance, analysis.getOrNull(), analysis.exceptionOrNull())
        }
    }
}
