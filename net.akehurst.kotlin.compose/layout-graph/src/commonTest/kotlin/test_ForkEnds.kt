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

class test_ForkEnds {

    private val edgeSpacing = OrthogonalEdgeRouter().edgeSpacing

    private fun node(id: String, w: Double = 100.0, h: Double = 50.0, outline: NodeOutline = NodeOutline.Rectangle) =
        GraphLayoutCompoundNode(id = id, widthHint = w, heightHint = h, outline = outline)

    /**
     * An activity: S into decision D, D to L (left) and R (right) in the next layer, both into merge M. D and M are
     * small diamonds.
     */
    private fun decisionAndMerge(): GraphLayoutCompoundGraph {
        val root = GraphLayoutCompoundGraph("root", childLayout = SugiyamaChildLayout(edgeRouting = EdgeRouting.RECTILINEAR))
        root.nodes["S"] = node("S")
        root.nodes["D"] = node("D", 30.0, 30.0, NodeOutline.Polygon.DIAMOND)
        root.nodes["L"] = node("L")
        root.nodes["R"] = node("R")
        root.nodes["M"] = node("M", 30.0, 30.0, NodeOutline.Polygon.DIAMOND)
        root.edges["sd"] = GraphLayoutCompoundEdge("sd", "S", "D")
        root.edges["dl"] = GraphLayoutCompoundEdge("dl", "D", "L")
        root.edges["dr"] = GraphLayoutCompoundEdge("dr", "D", "R")
        root.edges["lm"] = GraphLayoutCompoundEdge("lm", "L", "M")
        root.edges["rm"] = GraphLayoutCompoundEdge("rm", "R", "M")
        return root
    }

    private fun layout() = CompoundLayoutEngine().layout(GraphLayoutCompoundGraphState(id = "s", routing = EdgeRouting.RECTILINEAR, root = decisionAndMerge()))

    private fun checkPair(a: String, b: String) {
        val r = layout()
        val ra = assertNotNull(r.edgeRoutesByEdgeId[a])
        val rb = assertNotNull(r.edgeRoutesByEdgeId[b])
        assertFalse(shareSegment(ra, rb), "$a and $b share a segment: $ra $rb")
        // Not just apart by the spacing either: they do not run alongside each other at all.
        segmentsOf(ra).forEach { s ->
            segmentsOf(rb).forEach { t -> assertFalse(runAlongside(s, t, edgeSpacing), "$a and $b run alongside: $s $t") }
        }
        val ends = r.edgeEndpointsByEdgeId
        r.edgeRoutesByEdgeId.forEach { (id, route) ->
            val (s, t) = ends.getValue(id)
            r.nodeLayoutsById.values.filter { it.nodeId != s && it.nodeId != t }.forEach { n ->
                assertFalse(crossesNode(route, n), "$id crosses ${n.nodeId}: $route")
            }
        }
    }

    @Test
    fun edges_out_of_a_decision_to_either_side_share_no_line() = checkPair("dl", "dr")

    @Test
    fun edges_into_a_merge_from_either_side_share_no_line() = checkPair("lm", "rm")
}
