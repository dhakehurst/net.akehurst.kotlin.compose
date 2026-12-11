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

package net.akehurst.kotlin.compose.layout.graph

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class test_ForkEnds {

    private val edgeSpacing = OrthogonalEdgeRouter().edgeSpacing

    private fun node(id: String, w: Double = 100.0, h: Double = 50.0, outline: NodeOutline = NodeOutline.Rectangle) =
        GraphLayoutCompoundNode(id = id, widthHint = w, heightHint = h, outline = outline)

    /**
     * An activity: S into decision D, D to L (left) and R (right) in the next layer, both into merge M. D and M are
     * diamonds [diamond] dp across.
     */
    private fun decisionAndMerge(diamond: Double): GraphLayoutCompoundGraph {
        val root = GraphLayoutCompoundGraph("root", childLayout = SugiyamaChildLayout(edgeRouting = EdgeRouting.RECTILINEAR))
        root.nodes["S"] = node("S")
        root.nodes["D"] = node("D", diamond, diamond, NodeOutline.Polygon.DIAMOND)
        root.nodes["L"] = node("L")
        root.nodes["R"] = node("R")
        root.nodes["M"] = node("M", diamond, diamond, NodeOutline.Polygon.DIAMOND)
        root.edges["sd"] = GraphLayoutCompoundEdge("sd", "S", "D")
        root.edges["dl"] = GraphLayoutCompoundEdge("dl", "D", "L")
        root.edges["dr"] = GraphLayoutCompoundEdge("dr", "D", "R")
        root.edges["lm"] = GraphLayoutCompoundEdge("lm", "L", "M")
        root.edges["rm"] = GraphLayoutCompoundEdge("rm", "R", "M")
        return root
    }

    private fun layout(diamond: Double) =
        CompoundLayoutEngine().layout(GraphLayoutCompoundGraphState(id = "s", routing = EdgeRouting.RECTILINEAR, root = decisionAndMerge(diamond)))

    private fun checkPair(a: String, b: String, diamond: Double = SMALL_DIAMOND) {
        val r = layout(diamond)
        val ra = assertNotNull(r.edgeRoutesByEdgeId[a])
        val rb = assertNotNull(r.edgeRoutesByEdgeId[b])
        assertFalse(shareSegment(ra, rb), "$a and $b share a segment (diamond $diamond): $ra $rb")
        // Not just apart by the spacing either: they do not run alongside each other at all.
        segmentsOf(ra).forEach { s ->
            segmentsOf(rb).forEach { t -> assertFalse(runAlongside(s, t, edgeSpacing), "$a and $b run alongside (diamond $diamond): $s $t") }
        }
        val ends = r.edgeEndpointsByEdgeId
        r.edgeRoutesByEdgeId.forEach { (id, route) ->
            val (s, t) = ends.getValue(id)
            r.nodeLayoutsById.values.filter { it.nodeId != s && it.nodeId != t }.forEach { n ->
                assertFalse(crossesNode(route, n), "$id crosses ${n.nodeId} (diamond $diamond): $route")
            }
        }
    }

    @Test
    fun edges_out_of_a_decision_to_either_side_share_no_line() = checkPair("dl", "dr")

    @Test
    fun edges_into_a_merge_from_either_side_share_no_line() = checkPair("lm", "rm")

    @Test
    fun edges_out_of_a_larger_decision_to_either_side_share_no_line() = LARGER_DIAMONDS.forEach { checkPair("dl", "dr", it) }

    @Test
    fun edges_into_a_larger_merge_from_either_side_share_no_line() = LARGER_DIAMONDS.forEach { checkPair("lm", "rm", it) }

    /**
     * A decision D with edges to L (left) and Y (right), and two more edges, to X1 and X2 between them, on a bus out of
     * D's bottom, where the fork to L and Y would leave too.
     */
    private fun decisionWithBus(): GraphLayoutCompoundGraphState {
        val root = GraphLayoutCompoundGraph("root", childLayout = SugiyamaChildLayout(edgeRouting = EdgeRouting.BUS))
        root.nodes["S"] = node("S")
        root.nodes["D"] = node("D", SMALL_DIAMOND, SMALL_DIAMOND, NodeOutline.Polygon.DIAMOND)
        // The layered layout keeps this (alphabetical) order: L, X1, X2, Y.
        listOf("L", "X1", "X2", "Y").forEach { root.nodes[it] = node(it) }
        root.edges["sd"] = GraphLayoutCompoundEdge("sd", "S", "D")
        root.edges["dl"] = GraphLayoutCompoundEdge("dl", "D", "L", busGroup = "left")
        root.edges["dy"] = GraphLayoutCompoundEdge("dy", "D", "Y", busGroup = "right")
        root.edges["dx1"] = GraphLayoutCompoundEdge("dx1", "D", "X1", busGroup = "x")
        root.edges["dx2"] = GraphLayoutCompoundEdge("dx2", "D", "X2", busGroup = "x")
        return GraphLayoutCompoundGraphState(id = "s", routing = EdgeRouting.BUS, root = root)
    }

    @Test
    fun a_fork_next_to_a_bus_stays_split() {
        val r = CompoundLayoutEngine().layout(decisionWithBus())
        assertTrue(r.edgeBuses.any { "dx1" in it.edgeIds && "dx2" in it.edgeIds }, "dx1 and dx2 are on a bus: ${r.edgeBuses}")
        val dl = assertNotNull(r.edgeRoutesByEdgeId["dl"])
        val dy = assertNotNull(r.edgeRoutesByEdgeId["dy"])
        assertFalse(shareSegment(dl, dy), "dl and dy share a segment: $dl $dy")
        segmentsOf(dl).forEach { s ->
            segmentsOf(dy).forEach { t -> assertFalse(runAlongside(s, t, edgeSpacing), "dl and dy run alongside: $s $t\n${r.edgeRoutesByEdgeId}") }
        }
    }

    private companion object {
        const val SMALL_DIAMOND = 30.0

        /** Diamonds at and above four router margins (48 dp), up to the width of the other nodes. */
        val LARGER_DIAMONDS = listOf(48.0, 60.0, 80.0, 100.0)
    }
}
