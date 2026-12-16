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
        // A ray that starts inside meets the outline at once, as for the other outlines.
        assertPoint(50.0, 40.0, diamond.firstHit(box, GraphPoint(50.0, 40.0), GraphPoint(50.0, -20.0)), "from inside")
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

    /** Points every 1 unit along [route], without its two end points' own segments' ends. */
    private fun samples(route: List<GraphPoint>): List<GraphPoint> = route.zipWithNext().flatMap { (p, q) ->
        val n = maxOf(1, kotlin.math.ceil(kotlin.math.hypot(q.x - p.x, q.y - p.y)).toInt())
        (0..n).map { i -> GraphPoint(p.x + (q.x - p.x) * i / n, p.y + (q.y - p.y) * i / n) }
    }

    @Test
    fun edge_ends_stop_at_rounded_and_polygon_outlines() {
        listOf(EdgeRouting.RECTILINEAR, EdgeRouting.DIRECT).forEach { routing ->
            val root = GraphLayoutCompoundGraph("root")
            root.nodes["R"] = GraphLayoutCompoundNode("R", widthHint = 120.0, heightHint = 60.0, outline = NodeOutline.RoundedRectangle(20.0))
            root.nodes["D"] = GraphLayoutCompoundNode("D", widthHint = 80.0, heightHint = 80.0, outline = NodeOutline.Polygon.DIAMOND)
            root.nodes["X"] = GraphLayoutCompoundNode("X", widthHint = 60.0, heightHint = 40.0)
            root.nodes["Y"] = GraphLayoutCompoundNode("Y", widthHint = 60.0, heightHint = 40.0)
            root.edges["rd"] = GraphLayoutCompoundEdge("rd", "R", "D")
            root.edges["xr"] = GraphLayoutCompoundEdge("xr", "X", "R")
            root.edges["yr"] = GraphLayoutCompoundEdge("yr", "Y", "R")
            val r = CompoundLayoutEngine().layout(GraphLayoutCompoundGraphState(id = "s", routing = routing, root = root))
            fun box(id: String) = r.nodeLayoutsById.getValue(id).let { OutlineBox(it.globalX, it.globalY, it.width, it.height) }

            // A point is on an outline when the ray from just outside it, through it, meets the outline there.
            fun assertOnOutline(outline: NodeOutline, id: String, end: GraphPoint, next: GraphPoint, message: String) {
                val hit = assertNotNull(outline.firstHit(box(id), next, end), message)
                assertEquals(end.x, hit.x, 1e-6, "$message x")
                assertEquals(end.y, hit.y, 1e-6, "$message y")
                val b = box(id)
                // Not the bounding box corner region: the point is inside the box.
                assertTrue(end.x >= b.x - eps && end.x <= b.x + b.width + eps && end.y >= b.y - eps && end.y <= b.y + b.height + eps, message)
            }
            val rd = r.edgeRoutesByEdgeId.getValue("rd")
            assertOnOutline(NodeOutline.RoundedRectangle(20.0), "R", rd.first(), rd[1], "$routing rd start")
            assertOnOutline(NodeOutline.Polygon.DIAMOND, "D", rd.last(), rd[rd.lastIndex - 1], "$routing rd end")
            listOf("xr", "yr").forEach { id ->
                val route = r.edgeRoutesByEdgeId.getValue(id)
                assertOnOutline(NodeOutline.RoundedRectangle(20.0), "R", route.last(), route[route.lastIndex - 1], "$routing $id end")
            }
        }
    }

    @Test
    fun route_ends_are_fitted_along_their_end_segment() {
        val d = CompoundNodeLayout("D", "root", 0.0, 0.0, 0.0, 0.0, 100.0, 100.0, false)
        val fitter = RouteEndFitter(mapOf("D" to d), mapOf("D" to NodeOutline.Polygon.DIAMOND))
        // Ends at the box top, 20 to the left of the top corner (the diamond is 20 lower there); the route repeats
        // its end, as router routes can.
        val route = listOf(GraphPoint(30.0, -50.0), GraphPoint(30.0, 0.0), GraphPoint(30.0, 0.0))
        val fitted = fitter.fitted(listOf(GraphPoint(-50.0, -60.0), GraphPoint(-50.0, -50.0)) + route, "X", "D")
        assertPoint(30.0, 20.0, fitted.last(), "end on the diamond")
        assertPoint(-50.0, -60.0, fitted.first(), "an end at a node without an outline stays")
    }

    @Test
    fun an_end_spread_to_a_corner_of_a_curved_port_slides_onto_it() {
        // A vertical end segment just left of an ellipse's box misses the ellipse; it slides right, with the
        // point before it, until it meets the ellipse, and the segment before it (along the side) stays horizontal.
        val p = CompoundNodeLayout("P", "root", 0.0, 0.0, 0.0, 0.0, 16.0, 16.0, false)
        val fitter = RouteEndFitter(mapOf("P" to p), mapOf("P" to NodeOutline.Ellipse))
        val route = listOf(GraphPoint(-40.0, -100.0), GraphPoint(-40.0, -10.0), GraphPoint(-1e-9, -10.0), GraphPoint(-1e-9, 0.0))
        val fitted = fitter.fitted(route, "X", "P")
        assertEquals(1.0, onEllipse(p, fitted.last()), 1e-6, "ends on the ellipse: $fitted")
        assertEquals(1.0, fitted.last().x, eps, "slid 1 past where it touches: $fitted")
        assertEquals(fitted[2].x, fitted[3].x, eps, "end segment stays vertical: $fitted")
        assertEquals(fitted[1].y, fitted[2].y, eps, "segment before stays horizontal: $fitted")
    }

    @Test
    fun edges_to_ports_on_an_ellipse_stay_out_of_it() {
        // A port near the end of the top side: the ellipse is higher than the port beside it, towards the middle.
        listOf(BorderSide.TOP, BorderSide.RIGHT).forEach { side ->
            val root = GraphLayoutCompoundGraph("root")
            root.nodes["Host"] = GraphLayoutCompoundNode(
                "Host", widthHint = 240.0, heightHint = 120.0, outline = NodeOutline.Ellipse,
                ports = listOf(
                    GraphLayoutCompoundPort("P1", side, widthHint = 14.0, heightHint = 14.0),
                    GraphLayoutCompoundPort("P2", side, widthHint = 14.0, heightHint = 14.0),
                    GraphLayoutCompoundPort("P3", side, widthHint = 14.0, heightHint = 14.0),
                )
            )
            listOf("A", "B", "C").forEach { root.nodes[it] = GraphLayoutCompoundNode(it, widthHint = 60.0, heightHint = 30.0) }
            root.edges["a"] = GraphLayoutCompoundEdge("a", "A", "P1")
            root.edges["b"] = GraphLayoutCompoundEdge("b", "B", "P2")
            root.edges["c"] = GraphLayoutCompoundEdge("c", "C", "P3")
            val r = CompoundLayoutEngine().layout(GraphLayoutCompoundGraphState(id = "s", root = root))
            val host = r.nodeLayoutsById.getValue("Host")
            listOf("a" to "P1", "b" to "P2", "c" to "P3").forEach { (e, p) ->
                val route = r.edgeRoutesByEdgeId.getValue(e)
                val port = r.nodeLayoutsById.getValue(p)
                // Every point of the route outside the port is outside the ellipse (allowing for rounding).
                val inPortX = { q: GraphPoint -> port.globalX - eps <= q.x && port.globalX + port.width + eps >= q.x }
                val inPortY = { q: GraphPoint -> port.globalY - eps <= q.y && port.globalY + port.height + eps >= q.y }
                samples(route).filter { q -> !(inPortX(q) && inPortY(q)) }.forEach { q ->
                    assertTrue(1.0 - 1e-3 <= onEllipse(host, q), "$side $e enters the ellipse at $q")
                }
            }
        }
    }

    @Test
    fun router_keeps_edges_of_a_port_on_an_ellipse_out_of_it() {
        // Host's ellipse is at y = 20.3 at x = 30, where P sits (straddling), and at y = 0 in the middle. Q is level
        // with the strip between the box top and P, so a route along that strip would cross the ellipse.
        val line = 60.0 - 60.0 * sqrt(1.0 - (90.0 / 120.0) * (90.0 / 120.0))
        val nodes = listOf(
            RouterNode("Host", 0.0, 0.0, 240.0, 120.0, null),
            RouterNode("P", 23.0, line - 7.0, 14.0, 14.0, null, borderHostId = "Host", borderSide = BorderSide.TOP, borderLine = line),
            RouterNode("Q", 300.0, 5.0, 40.0, 20.0, null),
        )
        val route = OrthogonalEdgeRouter().route(nodes, listOf(RouterEdge("e", "P", "Q"))).getValue("e")
        val host = CompoundNodeLayout("Host", "root", 0.0, 0.0, 0.0, 0.0, 240.0, 120.0, false)
        samples(route).filter { it.y < line - 7.0 - eps }.forEach { q ->
            assertTrue(1.0 - 1e-3 <= onEllipse(host, q), "route enters the ellipse at $q: $route")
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
        // The edge to T ends at T, from outside the ellipse.
        val xt = r.edgeRoutesByEdgeId.getValue("xt")
        assertTrue(xt.last().y <= t.globalY + eps, "xt ends at the top of T")
        assertTrue(1.0 <= onEllipse(host, xt[xt.lastIndex - 1]), "xt comes from outside the ellipse")
    }
}
