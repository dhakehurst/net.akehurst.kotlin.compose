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

import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class test_PortLabels {

    private val eps = 1e-6
    private val label = GraphSize(40.0, 12.0)

    private fun port(id: String, side: BorderSide?, placement: PortLabelPlacement = PortLabelPlacement.OUTSIDE) =
        GraphLayoutCompoundPort(id, side, widthHint = 20.0, heightHint = 20.0, labelPlacement = placement)

    private fun layout(root: GraphLayoutCompoundGraph, labels: Map<String, GraphSize>, routing: EdgeRouting = EdgeRouting.RECTILINEAR) =
        CompoundLayoutEngine().layout(GraphLayoutCompoundGraphState(id = "s", routing = routing, root = root), portLabelSizesById = labels)

    private fun CompoundNodeLayout.rect() = CompoundRect(globalX, globalY, globalX + width, globalY + height)

    /** Whether the segment from [p] to [q] (horizontal or vertical) passes through the inside of [r]. */
    private fun crosses(p: GraphPoint, q: GraphPoint, r: CompoundRect): Boolean {
        val left = min(p.x, q.x)
        val right = max(p.x, q.x)
        val top = min(p.y, q.y)
        val bottom = max(p.y, q.y)
        return right > r.left + eps && left < r.right - eps && bottom > r.top + eps && top < r.bottom - eps
    }

    private fun assertNoRouteCrosses(r: CompoundLayoutResult) {
        r.portLabelBoundsById.forEach { (portId, bounds) ->
            r.edgeRoutesByEdgeId.forEach { (edgeId, route) ->
                route.zipWithNext().forEach { (p, q) ->
                    assertFalse(crosses(p, q, bounds), "edge $edgeId crosses the label of $portId: $route, label $bounds")
                }
            }
        }
    }

    /** A host with a labelled port on each side, each connected to a node. */
    private fun fourSides(placement: PortLabelPlacement = PortLabelPlacement.OUTSIDE): GraphLayoutCompoundGraph {
        val root = GraphLayoutCompoundGraph("root")
        root.nodes["Host"] = GraphLayoutCompoundNode(
            "Host", widthHint = 160.0, heightHint = 100.0,
            ports = listOf(
                port("T", BorderSide.TOP, placement),
                port("B", BorderSide.BOTTOM, placement),
                port("L", BorderSide.LEFT, placement),
                port("R", BorderSide.RIGHT, placement),
            )
        )
        listOf("A", "C", "D", "E").forEach { root.nodes[it] = GraphLayoutCompoundNode(it, widthHint = 60.0, heightHint = 30.0) }
        root.edges["t"] = GraphLayoutCompoundEdge("t", "A", "T")
        root.edges["b"] = GraphLayoutCompoundEdge("b", "B", "C")
        root.edges["l"] = GraphLayoutCompoundEdge("l", "D", "L")
        root.edges["r"] = GraphLayoutCompoundEdge("r", "R", "E")
        return root
    }

    private val fourLabels = listOf("T", "B", "L", "R").associateWith { label }

    @Test
    fun outside_labels_sit_beside_their_port_outside_the_owner() {
        val r = layout(fourSides(), fourLabels)
        val host = r.nodeLayoutsById.getValue("Host")
        assertEquals(setOf("T", "B", "L", "R"), r.portLabelBoundsById.keys)
        r.portLabelBoundsById.forEach { (portId, b) ->
            val port = r.nodeLayoutsById.getValue(portId)
            assertEquals(label.width, b.right - b.left, eps, "$portId label width")
            assertEquals(label.height, b.bottom - b.top, eps, "$portId label height")
            assertFalse(b.overlaps(port.rect()), "$portId label is beside its port, not on it")
            when (portId) {
                "T" -> {
                    assertEquals(host.globalY, b.bottom, eps, "T label touches the top border from outside")
                    assertTrue(b.right <= port.globalX + eps || b.left >= port.globalX + port.width - eps, "T label is left or right of T")
                }
                "B" -> assertEquals(host.globalY + host.height, b.top, eps, "B label touches the bottom border from outside")
                "L" -> {
                    assertEquals(host.globalX, b.right, eps, "L label touches the left border from outside")
                    assertTrue(b.bottom <= port.globalY + eps || b.top >= port.globalY + port.height - eps, "L label is above or below L")
                }
                "R" -> assertEquals(host.globalX + host.width, b.left, eps, "R label touches the right border from outside")
            }
            // Clear of every node and every other port.
            r.nodeLayoutsById.values.filter { "Host" != it.nodeId }.forEach { n ->
                assertFalse(b.overlaps(n.rect()), "$portId label overlaps ${n.nodeId}")
            }
        }
        assertNoRouteCrosses(r)
    }

    @Test
    fun inside_labels_sit_inside_the_owner() {
        val r = layout(fourSides(PortLabelPlacement.INSIDE), fourLabels)
        val host = r.nodeLayoutsById.getValue("Host")
        r.portLabelBoundsById.forEach { (portId, b) ->
            assertTrue(
                b.left >= host.globalX - eps && b.right <= host.globalX + host.width + eps &&
                    b.top >= host.globalY - eps && b.bottom <= host.globalY + host.height + eps,
                "$portId label $b is inside the host"
            )
            assertFalse(b.overlaps(r.nodeLayoutsById.getValue(portId).rect()), "$portId label is beside its port")
        }
        assertEquals(host.globalY, r.portLabelBoundsById.getValue("T").top, eps, "T label touches the top border from inside")
        assertEquals(host.globalX + host.width, r.portLabelBoundsById.getValue("R").right, eps, "R label touches the right border from inside")
        // The content of the node can keep clear of them.
        val reach = portReachInside(host, portsByHostId(r).getValue("Host"), r.portLabelBoundsById)
        assertEquals(listOf(label.height, label.width, label.height, label.width), reach)
        assertNoRouteCrosses(r)
    }

    @Test
    fun an_owner_grows_so_labels_inside_do_not_come_out_of_its_far_side() {
        // Labels inside, wider than the owner: on a box, and on outlines that curve or slant in from the box.
        val wide = GraphSize(90.0, 14.0)
        listOf(NodeOutline.Rectangle, NodeOutline.Ellipse, NodeOutline.RoundedRectangle(12.0), NodeOutline.Polygon.DIAMOND).forEach { outline ->
            val root = GraphLayoutCompoundGraph("root")
            root.nodes["Host"] = GraphLayoutCompoundNode(
                "Host", widthHint = 40.0, heightHint = 40.0, outline = outline,
                ports = listOf(
                    port("R", BorderSide.RIGHT, PortLabelPlacement.INSIDE),
                    port("B", BorderSide.BOTTOM, PortLabelPlacement.INSIDE)
                )
            )
            val r = layout(root, mapOf("R" to wide, "B" to wide.let { GraphSize(it.height, it.width) }))
            val host = r.nodeLayoutsById.getValue("Host")
            r.portLabelBoundsById.forEach { (portId, b) ->
                assertTrue(
                    b.left >= host.globalX - eps && b.right <= host.globalX + host.width + eps &&
                        b.top >= host.globalY - eps && b.bottom <= host.globalY + host.height + eps,
                    "$outline: $portId label $b is inside the host ${host.rect()}"
                )
            }
        }
    }

    @Test
    fun room_is_kept_for_labels_along_the_side() {
        // Three labelled ports on one side: the owner grows so the labels and ports do not overlap.
        fun build() = GraphLayoutCompoundGraph("root").also { root ->
            root.nodes["Host"] = GraphLayoutCompoundNode(
                "Host", widthHint = 60.0, heightHint = 40.0,
                ports = listOf(port("P1", BorderSide.TOP), port("P2", BorderSide.TOP), port("P3", BorderSide.TOP))
            )
        }
        val without = layout(build(), emptyMap())
        val with = layout(build(), listOf("P1", "P2", "P3").associateWith { label })
        assertTrue(without.portLabelBoundsById.isEmpty())
        assertTrue(
            with.nodeLayoutsById.getValue("Host").width > without.nodeLayoutsById.getValue("Host").width + 3 * label.width - eps,
            "the owner is wider by at least the labels"
        )
        val rects = listOf("P1", "P2", "P3").flatMap { listOf(with.nodeLayoutsById.getValue(it).rect(), with.portLabelBoundsById.getValue(it)) }
        rects.forEachIndexed { i, a ->
            rects.drop(i + 1).forEach { b -> assertFalse(a.overlaps(b), "$a overlaps $b") }
        }
        val host = with.nodeLayoutsById.getValue("Host")
        with.portLabelBoundsById.values.forEach { b ->
            assertTrue(b.left >= host.globalX - eps && b.right <= host.globalX + host.width + eps, "label $b is along the host's side")
        }
    }

    @Test
    fun labels_of_a_container_inside_keep_children_clear() {
        val root = GraphLayoutCompoundGraph("root")
        root.nodes["Box"] = GraphLayoutCompoundNode("Box", ports = listOf(port("In", BorderSide.LEFT, PortLabelPlacement.INSIDE)))
        val inner = GraphLayoutCompoundGraph("Box")
        inner.nodes["X"] = GraphLayoutCompoundNode("X", widthHint = 60.0, heightHint = 30.0)
        inner.nodes["Y"] = GraphLayoutCompoundNode("Y", widthHint = 60.0, heightHint = 30.0)
        inner.edges["xy"] = GraphLayoutCompoundEdge("xy", "X", "Y")
        root.children["Box"] = inner
        root.nodes["Src"] = GraphLayoutCompoundNode("Src", widthHint = 60.0, heightHint = 30.0)
        root.edges["s"] = GraphLayoutCompoundEdge("s", "Src", "In")
        root.edges["i"] = GraphLayoutCompoundEdge("i", "In", "X")
        val r = layout(root, mapOf("In" to label))
        val b = assertNotNull(r.portLabelBoundsById["In"])
        listOf("X", "Y").forEach { assertFalse(b.overlaps(r.nodeLayoutsById.getValue(it).rect()), "$it overlaps the label") }
        assertNoRouteCrosses(r)
    }

    @Test
    fun outside_labels_stay_outside_an_ellipse() {
        val root = GraphLayoutCompoundGraph("root")
        root.nodes["Host"] = GraphLayoutCompoundNode(
            "Host", widthHint = 200.0, heightHint = 100.0, outline = NodeOutline.Ellipse,
            ports = listOf(port("P", BorderSide.TOP), port("Q", BorderSide.TOP))
        )
        root.nodes["A"] = GraphLayoutCompoundNode("A", widthHint = 60.0, heightHint = 30.0)
        root.edges["a"] = GraphLayoutCompoundEdge("a", "A", "P")
        root.edges["b"] = GraphLayoutCompoundEdge("b", "A", "Q")
        val r = layout(root, mapOf("P" to label, "Q" to label))
        val host = r.nodeLayoutsById.getValue("Host")
        fun onEllipse(x: Double, y: Double): Double {
            val a = host.width / 2.0
            val bb = host.height / 2.0
            val dx = (x - (host.globalX + a)) / a
            val dy = (y - (host.globalY + bb)) / bb
            return dx * dx + dy * dy
        }
        r.portLabelBoundsById.forEach { (portId, b) ->
            (0..10).forEach { i ->
                val x = b.left + (b.right - b.left) * i / 10
                assertTrue(1.0 - 1e-6 <= onEllipse(x, b.bottom), "$portId label is outside the ellipse at x = $x")
            }
        }
        assertNoRouteCrosses(r)
    }

    @Test
    fun label_goes_where_fewer_edges_head() {
        // Two of the port's edges head before it, one after: the label goes after.
        assertFalse(labelBeforePort(listOf(10.0, 20.0, 80.0), 50.0, portsBefore = false, portsAfter = false))
        assertTrue(labelBeforePort(listOf(10.0, 80.0, 90.0), 50.0, portsBefore = false, portsAfter = false))
        // A tie goes after the port.
        assertFalse(labelBeforePort(listOf(10.0, 90.0), 50.0, portsBefore = false, portsAfter = false))
        assertFalse(labelBeforePort(emptyList(), 50.0, portsBefore = false, portsAfter = false))
        // The port's own ports on one end outweigh its edges.
        assertTrue(labelBeforePort(listOf(10.0, 20.0, 80.0), 50.0, portsBefore = false, portsAfter = true))
    }

    @Test
    fun label_gaps_leave_the_ports_edges_free() {
        // Router margin 12: a port 20 wide needs 12.5 - 10 = 2.5 from its side, less than the minimum gap 4.
        assertEquals(PortLabelGaps(4.0, 12.5), PortLabelGaps.of(20.0, 4.0, 12.0))
        // A narrow port needs more.
        assertEquals(PortLabelGaps(8.5, 12.5), PortLabelGaps.of(8.0, 4.0, 12.0))
    }

    @Test
    fun edges_go_around_labels_for_every_routing_but_direct() {
        listOf(EdgeRouting.RECTILINEAR, EdgeRouting.BUS).forEach { routing ->
            // Edges between other nodes pass the host; they keep off its labels.
            val root = fourSides()
            listOf("F", "G").forEach { root.nodes[it] = GraphLayoutCompoundNode(it, widthHint = 60.0, heightHint = 30.0) }
            root.edges["fa"] = GraphLayoutCompoundEdge("fa", "F", "A")
            root.edges["ge"] = GraphLayoutCompoundEdge("ge", "G", "E")
            root.edges["fc"] = GraphLayoutCompoundEdge("fc", "F", "C")
            val r = layout(root, fourLabels, routing)
            assertEquals(4, r.portLabelBoundsById.size, "$routing")
            assertNoRouteCrosses(r)
        }
    }

    @Test
    fun a_labelled_port_stays_lined_up_with_the_node_it_connects_to() {
        // B is straight below Host; the port on Host's bottom lines up with it, its label beside it, so the edge is straight.
        listOf(BorderSide.BOTTOM, BorderSide.TOP).forEach { side ->
            val root = GraphLayoutCompoundGraph("root")
            root.nodes["Host"] = GraphLayoutCompoundNode("Host", widthHint = 240.0, heightHint = 60.0, ports = listOf(port("P", side)))
            root.nodes["B"] = GraphLayoutCompoundNode("B", widthHint = 60.0, heightHint = 30.0)
            root.edges["e"] = if (BorderSide.BOTTOM == side) GraphLayoutCompoundEdge("e", "P", "B") else GraphLayoutCompoundEdge("e", "B", "P")
            val r = layout(root, mapOf("P" to label))
            val p = r.nodeLayoutsById.getValue("P")
            val b = r.nodeLayoutsById.getValue("B")
            assertEquals(b.globalX + b.width / 2.0, p.globalX + p.width / 2.0, eps, "$side: P is lined up with B")
            val route = r.edgeRoutesByEdgeId.getValue("e")
            assertTrue(route.all { kotlin.math.abs(it.x - route.first().x) < eps }, "$side: the edge is straight: $route")
        }
    }

    @Test
    fun layout_with_labels_is_deterministic() {
        val a = layout(fourSides(), fourLabels)
        val b = layout(fourSides(), fourLabels)
        assertEquals(a.portLabelBoundsById, b.portLabelBoundsById)
        assertEquals(a.edgeRoutesByEdgeId, b.edgeRoutesByEdgeId)
    }
}
