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

import net.akehurst.kotlin.compose.layout.graph.CompoundLayoutEngine
import net.akehurst.kotlin.compose.layout.graph.CompoundLayoutResult
import net.akehurst.kotlin.compose.layout.graph.EdgeRouting
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundEdge
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraph
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraphState
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundNode
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundPort
import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * The hard constraints H1-H17 of the formal spec (part 1, section 4) as property tests over the corpus (part 3,
 * section 3): the demo scenarios (C1), each with one container collapsed (C2), and the generated instances (C3, all
 * on the JVM, the first [generatedSeedsPerRouting] of each routing elsewhere). A failure that is not in
 * [KnownFailures] fails the test, and so does a known failure that no longer happens, so the list stays exact.
 */
class test_HardConstraints {

    private fun check(constraint: String) {
        val laid = Corpus.laidOut
        val unlaid = laid.filter { null == it.analysis }
        assertTrue(unlaid.isEmpty(), "not laid out: ${unlaid.joinToString { "${it.instance.id}: ${it.error}" }}")
        val predicate = HardConstraints.all.getValue(constraint)
        val violations = laid.associate { it.instance.id to predicate(it.analysis!!) }.filterValues { it.isNotEmpty() }
        val ran = laid.map { it.instance.id }.toSet()
        val expected = KnownFailures.failingIds(constraint).filter { it in ran }.toSet()
        val new = violations.keys - expected
        val fixed = expected - violations.keys
        if (new.isNotEmpty() || fixed.isNotEmpty()) {
            fail(
                buildString {
                    append("$constraint: ${new.size} new failures, ${fixed.size} known failures no longer fail.")
                    new.sorted().take(SHOWN).forEach { append("\n  new: $it: ${violations.getValue(it).take(SHOWN).joinToString { v -> v.detail }}") }
                    if (fixed.isNotEmpty()) append("\n  fixed: ${fixed.sorted().take(SHOWN * SHOWN)}")
                }
            )
        }
    }

    @Test fun H1_size() = check("H1")

    @Test fun H2_containment() = check("H2")

    @Test fun H3_minimum_gap() = check("H3")

    @Test fun H4_collapsed() = check("H4")

    @Test fun H5_port_on_border() = check("H5")

    @Test fun H6_ports_apart() = check("H6")

    @Test fun H7_port_label() = check("H7")

    @Test fun H8_ends_on_outlines() = check("H8")

    @Test fun H9_orthogonal() = check("H9")

    @Test fun H10_avoid_unrelated_nodes() = check("H10")

    @Test fun H11_confined() = check("H11")

    @Test fun H12_perpendicular_at_fixed_sides() = check("H12")

    @Test fun H13_ends_on_edges() = check("H13")

    @Test fun H14_self_loops() = check("H14")

    @Test fun H15_bus() = check("H15")

    /** Every instance [KnownFailures] names is one of the full corpus, so a misspelt id cannot hide on any platform. */
    @Test
    fun known_failures_name_instances_of_the_corpus() {
        val generated = GraphGenerator.routings.flatMap { routing -> (0 until GraphGenerator.SEEDS_PER_ROUTING).map { "gen_${routing.name.lowercase()}_$it" } }
        val all = (Corpus.demo() + Corpus.collapsed()).map { it.id }.toSet() + generated
        KnownFailures.entries.map { it.constraint }.distinct().forEach { constraint ->
            val unknown = KnownFailures.failingIds(constraint) - all
            assertTrue(unknown.isEmpty(), "$constraint: known failures name no instance: ${unknown.sorted().take(SHOWN)}")
        }
    }

    /**
     * H16 (a): laying out a generated instance again, with a new or the same engine, gives the same layout. The demo
     * scenarios are covered by test_LayoutDeterminismAndParity. One test per routing, so that each stays within the
     * JS test timeout.
     */
    @Test
    fun H16_deterministic_rectilinear() = deterministic(EdgeRouting.RECTILINEAR)

    /** H16 (a) for [EdgeRouting.DIRECT]. */
    @Test
    fun H16_deterministic_direct() = deterministic(EdgeRouting.DIRECT)

    /** H16 (a) for [EdgeRouting.BUS]. */
    @Test
    fun H16_deterministic_bus() = deterministic(EdgeRouting.BUS)

    private fun deterministic(routing: EdgeRouting) {
        (0 until PARITY_SEEDS).map { GraphGenerator.generate(it, routing) }.forEach { instance ->
            val engine = CompoundLayoutEngine(instance.config)
            fun layOut() = engine.layout(
                instance.state,
                portLabelSizesById = instance.portLabelSizesById,
                edgeEndLabelSizesById = instance.edgeEndLabelSizesById,
                edgeMiddleLabelSizesById = instance.edgeMiddleLabelSizesById
            )
            val first = layOut()
            assertEquals(first, layOut(), "${instance.id}: same engine again")
            assertEquals(first, instance.layout(), "${instance.id}: new engine")
            assertEquals(first, GraphGenerator.generate(seedOf(instance.id), instance.state.routing).layout(), "${instance.id}: generated again")
        }
    }

    /** H16 (b): the first generated instances of each routing lay out on every platform as on the JVM. */
    @Test
    fun H16_same_on_every_platform() {
        val actual = GraphGenerator.routings.associateWith { routing ->
            (0 until PARITY_SEEDS).joinToString(" ") { seed -> fingerprint(GraphGenerator.generate(seed, routing).layout()) }
        }
        GraphGenerator.routings.forEach { routing ->
            assertEquals(LayoutFingerprints.byRouting.getValue(routing), actual.getValue(routing), "layouts of $routing differ from the JVM's")
        }
    }

    /** H17: each kind of invalid input is rejected with a message and not laid out. */
    @Test
    fun H17_valid_input_only() {
        fun graph(vararg nodes: String, edges: List<GraphLayoutCompoundEdge> = emptyList(), children: Map<String, GraphLayoutCompoundGraph> = mapOf()) =
            GraphLayoutCompoundGraph(
                "root",
                nodes = nodes.associateWith { GraphLayoutCompoundNode(it) },
                edges = edges.associateBy { it.id },
                children = children,
            )
        val cyclic = graph("A").also { root ->
            val inner = GraphLayoutCompoundGraph("A", nodes = mapOf("B" to GraphLayoutCompoundNode("B")))
            root.children["A"] = inner
            inner.children["root"] = root
        }
        val inner = GraphLayoutCompoundGraph(
            "A",
            nodes = listOf("C", "D").associateWith { GraphLayoutCompoundNode(it) },
            edges = mapOf("e" to GraphLayoutCompoundEdge("e", "C", "D"))
        )
        val invalid = mapOf(
            "containment cycle" to cyclic,
            "unknown end" to graph("A", edges = listOf(GraphLayoutCompoundEdge("e", "A", "missing"))),
            "edge cycle" to graph(
                "A", "B",
                edges = listOf(GraphLayoutCompoundEdge("e0", "A", "B"), GraphLayoutCompoundEdge("e1", "A", "e2"), GraphLayoutCompoundEdge("e2", "B", "e1"))
            ),
            "duplicate node id" to graph(
                "A", children = mapOf("A" to GraphLayoutCompoundGraph("A", nodes = mapOf("A" to GraphLayoutCompoundNode("A"))))
            ),
            "fraction outside 0..1" to graph(
                "A", "B", edges = listOf(GraphLayoutCompoundEdge("e0", "A", "B"), GraphLayoutCompoundEdge("e1", "A", "e0", targetAlong = 1.5))
            ),
            "edge ending on itself" to graph("A", edges = listOf(GraphLayoutCompoundEdge("e", "A", "e"))),
            "duplicate edge id" to graph(
                "A", "B",
                edges = listOf(GraphLayoutCompoundEdge("e", "A", "B")),
                children = mapOf("A" to inner)
            ),
            "duplicate port id" to GraphLayoutCompoundGraph(
                "root",
                nodes = listOf("A", "B").associateWith { GraphLayoutCompoundNode(it, ports = listOf(GraphLayoutCompoundPort("p"))) }
            ),
            "port id equal to a node id" to GraphLayoutCompoundGraph(
                "root",
                nodes = mapOf("A" to GraphLayoutCompoundNode("A", ports = listOf(GraphLayoutCompoundPort("B"))), "B" to GraphLayoutCompoundNode("B"))
            )
        )
        invalid.forEach { (kind, root) ->
            val outcome = runCatching { CompoundLayoutEngine().layout(GraphLayoutCompoundGraphState("invalid", root = root)) }
            if (kind in KnownFailures.invalidInputAccepted) {
                assertTrue(outcome.isSuccess, "$kind: now rejected, remove it from KnownFailures.invalidInputAccepted")
            } else {
                val error = outcome.exceptionOrNull()
                assertTrue(error is IllegalArgumentException, "$kind: not rejected with IllegalArgumentException but $error")
                assertTrue(true == error.message?.isNotBlank(), "$kind: no message")
            }
        }
        assertTrue(invalid.keys.containsAll(KnownFailures.invalidInputAccepted.keys), "KnownFailures.invalidInputAccepted names a kind not tested")
    }

    private companion object {
        /** How many violations and ids a failure message shows. */
        const val SHOWN = 5

        /** How many seeds of each routing the H16 tests use, on every platform. */
        const val PARITY_SEEDS = 50

        fun seedOf(id: String): Int = id.substringAfterLast('_').toInt()

        /** Positions in hundredths of a dp, as whole numbers, so the text is the same on every target. */
        private fun r(v: Double): Long = (v * 100.0).roundToLong()

        /** A short hash of everything the layout placed, the same on every platform for the same layout. */
        fun fingerprint(result: CompoundLayoutResult): String {
            val text = buildString {
                result.nodeLayoutsById.keys.sorted().forEach { id ->
                    val n = result.nodeLayoutsById.getValue(id)
                    append("n $id ${r(n.globalX)} ${r(n.globalY)} ${r(n.width)} ${r(n.height)} ${n.borderSide}\n")
                }
                result.edgeRoutesByEdgeId.keys.sorted().forEach { id ->
                    append("e $id ${result.edgeRoutesByEdgeId.getValue(id).joinToString(" ") { "${r(it.x)},${r(it.y)}" }}\n")
                }
                result.portLabelBoundsById.keys.sorted().forEach { id ->
                    val b = result.portLabelBoundsById.getValue(id)
                    append("l $id ${r(b.left)} ${r(b.top)} ${r(b.right)} ${r(b.bottom)}\n")
                }
            }
            // FNV-1a, 32 bits, over the UTF-16 code units: the same arithmetic on every target.
            var hash = FNV_OFFSET
            text.forEach { c -> hash = (hash xor c.code) * FNV_PRIME }
            return hash.toUInt().toString(HEX)
        }

        const val FNV_OFFSET = -2128831035
        const val FNV_PRIME = 16777619
        const val HEX = 16
    }
}
