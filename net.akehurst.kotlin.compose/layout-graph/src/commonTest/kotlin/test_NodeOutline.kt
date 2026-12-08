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

import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class test_NodeOutline {

    private val eps = 1e-6
    private val box = OutlineBox(0.0, 0.0, 100.0, 100.0)

    private fun assertPoint(x: Double, y: Double, p: GraphPoint?, message: String = "") {
        val q = assertNotNull(p, message)
        assertEquals(x, q.x, eps, "$message x")
        assertEquals(y, q.y, eps, "$message y")
    }

    @Test
    fun rectangle_is_hit_at_its_box() {
        assertPoint(0.0, 50.0, NodeOutline.Rectangle.firstHit(box, GraphPoint(-50.0, 50.0), GraphPoint(50.0, 50.0)))
    }

    @Test
    fun ellipse_is_hit_on_the_ellipse() {
        assertPoint(0.0, 50.0, NodeOutline.Ellipse.firstHit(box, GraphPoint(-50.0, 50.0), GraphPoint(50.0, 50.0)))
        // From a corner towards the centre: 50 from the centre, not at the box corner.
        val r = 50.0 / sqrt(2.0)
        assertPoint(50.0 - r, 50.0 - r, NodeOutline.Ellipse.firstHit(box, GraphPoint(-10.0, -10.0), GraphPoint(50.0, 50.0)))
        assertNull(NodeOutline.Ellipse.firstHit(box, GraphPoint(-10.0, -10.0), GraphPoint(-10.0, 200.0)), "misses")
    }

    @Test
    fun rounded_rectangle_is_hit_on_a_corner_arc() {
        val outline = NodeOutline.RoundedRectangle(10.0)
        val d = 10.0 / sqrt(2.0)
        assertPoint(10.0 - d, 10.0 - d, outline.firstHit(box, GraphPoint(-10.0, -10.0), GraphPoint(50.0, 50.0)))
        // Away from the corners it is the box side.
        assertPoint(50.0, 0.0, outline.firstHit(box, GraphPoint(50.0, -20.0), GraphPoint(50.0, 50.0)))
        // The corner radius is in dp: at 2 px per dp it is 20 px.
        val d2 = 20.0 / sqrt(2.0)
        assertPoint(20.0 - d2, 20.0 - d2, outline.firstHit(box, GraphPoint(-10.0, -10.0), GraphPoint(50.0, 50.0), unitScale = 2.0))
    }

    @Test
    fun polygon_is_hit_on_its_sides() {
        val diamond = NodeOutline.Polygon.DIAMOND
        assertPoint(25.0, 25.0, diamond.firstHit(box, GraphPoint(25.0, -20.0), GraphPoint(25.0, 50.0)))
        assertPoint(0.0, 50.0, diamond.firstHit(box, GraphPoint(-20.0, 50.0), GraphPoint(50.0, 50.0)))
        assertFailsWith<IllegalArgumentException> { NodeOutline.Polygon(listOf(GraphPoint.ZERO, GraphPoint(1.0, 1.0))) }
    }

    @Test
    fun point_on_side_follows_the_outline() {
        assertPoint(50.0, 0.0, NodeOutline.Ellipse.pointOnSide(box, BorderSide.TOP, 50.0))
        // x = 10 on a circle of radius 50 centred at (50, 50): y = 50 - 30.
        assertPoint(10.0, 20.0, NodeOutline.Ellipse.pointOnSide(box, BorderSide.TOP, 10.0))
        assertPoint(100.0, 50.0, NodeOutline.Ellipse.pointOnSide(box, BorderSide.RIGHT, 50.0))
        assertPoint(75.0, 75.0, NodeOutline.Polygon.DIAMOND.pointOnSide(box, BorderSide.BOTTOM, 75.0))
    }

    private fun onEllipse(n: CompoundNodeLayout, p: GraphPoint): Double {
        val a = n.width / 2.0
        val b = n.height / 2.0
        val dx = (p.x - (n.globalX + a)) / a
        val dy = (p.y - (n.globalY + b)) / b
        return dx * dx + dy * dy
    }

    @Test
    fun edge_ends_stop_at_the_outline_for_every_routing() {
        EdgeRouting.entries.forEach { routing ->
            val root = GraphLayoutCompoundGraph("root")
            root.nodes["A"] = GraphLayoutCompoundNode("A", widthHint = 120.0, heightHint = 60.0, outline = NodeOutline.Ellipse)
            root.nodes["B"] = GraphLayoutCompoundNode("B", widthHint = 120.0, heightHint = 60.0, outline = NodeOutline.Ellipse)
            root.nodes["C"] = GraphLayoutCompoundNode("C", widthHint = 60.0, heightHint = 40.0)
            root.edges["ab"] = GraphLayoutCompoundEdge("ab", "A", "B")
            root.edges["ac"] = GraphLayoutCompoundEdge("ac", "A", "C")
            val r = CompoundLayoutEngine().layout(GraphLayoutCompoundGraphState(id = "s", routing = routing, root = root))
            val a = r.nodeLayoutsById.getValue("A")
            val b = r.nodeLayoutsById.getValue("B")
            val ab = r.edgeRoutesByEdgeId.getValue("ab")
            assertEquals(1.0, onEllipse(a, ab.first()), 1e-6, "$routing: ab starts on A's ellipse")
            assertEquals(1.0, onEllipse(b, ab.last()), 1e-6, "$routing: ab ends on B's ellipse")
            val ac = r.edgeRoutesByEdgeId.getValue("ac")
            assertEquals(1.0, onEllipse(a, ac.first()), 1e-6, "$routing: ac starts on A's ellipse")
        }
    }

    @Test
    fun ports_sit_on_their_owners_outline() {
        val root = GraphLayoutCompoundGraph("root")
        root.nodes["Host"] = GraphLayoutCompoundNode(
            "Host", widthHint = 200.0, heightHint = 100.0, outline = NodeOutline.Ellipse,
            ports = listOf(
                GraphLayoutCompoundPort("T", BorderSide.TOP, widthHint = 20.0, heightHint = 20.0),
                GraphLayoutCompoundPort("L", BorderSide.LEFT, BorderPlacement.OUTSIDE, widthHint = 20.0, heightHint = 20.0),
            )
        )
        root.nodes["X"] = GraphLayoutCompoundNode("X")
        root.edges["xt"] = GraphLayoutCompoundEdge("xt", "X", "T")
        val r = CompoundLayoutEngine().layout(GraphLayoutCompoundGraphState(id = "s", root = root))
        val host = r.nodeLayoutsById.getValue("Host")
        val t = r.nodeLayoutsById.getValue("T")
        val l = r.nodeLayoutsById.getValue("L")
        // T straddles the ellipse: its centre is on it.
        assertEquals(1.0, onEllipse(host, GraphPoint(t.globalX + t.width / 2.0, t.globalY + t.height / 2.0)), 1e-6, "T centre on the ellipse")
        // L is outside: its right side touches the ellipse at its centre height.
        assertEquals(1.0, onEllipse(host, GraphPoint(l.globalX + l.width, l.globalY + l.height / 2.0)), 1e-6, "L touches the ellipse")
        assertTrue(t.globalY + t.height / 2.0 >= host.globalY - eps)
    }
}
