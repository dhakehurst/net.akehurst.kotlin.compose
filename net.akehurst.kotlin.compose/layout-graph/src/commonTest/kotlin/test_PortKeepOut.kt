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
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class test_PortKeepOut {

    private val eps = 1e-6

    /** The gap the engine keeps between ports, and between a port and a corner or a blocked part of a side. */
    private val gap = 8.0

    private fun port(id: String, side: BorderSide? = null) = GraphLayoutCompoundPort(id, side, widthHint = 20.0, heightHint = 20.0)

    private fun layout(root: GraphLayoutCompoundGraph, keepOuts: Map<String, List<CompoundRect>>) = CompoundLayoutEngine().layout(
        GraphLayoutCompoundGraphState(id = "s", routing = EdgeRouting.RECTILINEAR, root = root),
        portKeepOutsById = keepOuts
    )

    // ── spreadAlongSide ──────────────────────────────────────────────────────

    @Test
    fun spread_without_blocked_parts_keeps_ports_near_their_wanted_places_in_order() {
        val starts = spreadAlongSide(listOf(10.0, 12.0, 90.0), listOf(20.0, 20.0, 20.0), lo = 8.0, hi = 100.0, gap = gap)
        // The first stays where it wants to be, the second goes a gap after it; the third is pulled back inside hi.
        assertContentEquals(doubleArrayOf(10.0, 38.0, 80.0), starts)
    }

    @Test
    fun spread_moves_a_port_past_a_blocked_part() {
        // Wanted at 10 inside the blocked part 0..80, which is nearer its end: placed a gap after it.
        val starts = spreadAlongSide(listOf(10.0), listOf(20.0), lo = 8.0, hi = 300.0, gap = gap, blocked = listOf(SideSpan(0.0, 80.0)))
        assertContentEquals(doubleArrayOf(88.0), starts)
    }

    @Test
    fun spread_moves_a_port_to_the_nearer_free_side_of_a_blocked_part() {
        // Blocked 100..200; one port wanted at 105 (nearer before), one at 180 (nearer after).
        val starts = spreadAlongSide(
            listOf(105.0, 180.0), listOf(20.0, 20.0), lo = 8.0, hi = 400.0, gap = gap, blocked = listOf(SideSpan(100.0, 200.0))
        )
        assertContentEquals(doubleArrayOf(72.0, 208.0), starts)
    }

    @Test
    fun spread_pulls_ports_back_before_a_blocked_part_when_they_would_pass_the_end() {
        // Blocked 60..100 of a side ending at 140: both ports want to be after it but do not fit there, so the first goes before it.
        val starts = spreadAlongSide(
            listOf(110.0, 112.0), listOf(20.0, 20.0), lo = 8.0, hi = 140.0, gap = gap, blocked = listOf(SideSpan(60.0, 100.0))
        )
        assertContentEquals(doubleArrayOf(32.0, 120.0), starts)
    }

    // ── portKeepOutSpans ─────────────────────────────────────────────────────

    @Test
    fun a_box_blocks_only_the_sides_it_comes_within_reach_of() {
        val tab = listOf(CompoundRect(0.0, 0.0, 80.0, 24.0))
        assertEquals(listOf(SideSpan(0.0, 80.0)), portKeepOutSpans(tab, BorderSide.TOP, 200.0, 100.0, reach = 18.0, sideLength = 200.0))
        assertEquals(listOf(SideSpan(0.0, 24.0)), portKeepOutSpans(tab, BorderSide.LEFT, 200.0, 100.0, reach = 18.0, sideLength = 100.0))
        assertEquals(emptyList(), portKeepOutSpans(tab, BorderSide.BOTTOM, 200.0, 100.0, reach = 18.0, sideLength = 200.0))
        assertEquals(emptyList(), portKeepOutSpans(tab, BorderSide.RIGHT, 200.0, 100.0, reach = 18.0, sideLength = 100.0))
        // Text further in than the ports reach does not block the side.
        val text = listOf(CompoundRect(10.0, 30.0, 80.0, 50.0))
        assertEquals(emptyList(), portKeepOutSpans(text, BorderSide.TOP, 200.0, 100.0, reach = 18.0, sideLength = 200.0))
    }

    @Test
    fun overlapping_boxes_are_merged_and_a_box_covering_a_whole_side_does_not_block_it() {
        val boxes = listOf(CompoundRect(50.0, 0.0, 90.0, 10.0), CompoundRect(0.0, 0.0, 60.0, 10.0), CompoundRect(120.0, 0.0, 130.0, 10.0))
        assertEquals(
            listOf(SideSpan(0.0, 90.0), SideSpan(120.0, 130.0)),
            portKeepOutSpans(boxes, BorderSide.TOP, 200.0, 100.0, reach = 18.0, sideLength = 200.0)
        )
        val band = listOf(CompoundRect(0.0, 0.0, 200.0, 24.0))
        assertEquals(emptyList(), portKeepOutSpans(band, BorderSide.TOP, 200.0, 100.0, reach = 18.0, sideLength = 200.0))
        // The same band still blocks the top of the left and right sides.
        assertEquals(listOf(SideSpan(0.0, 24.0)), portKeepOutSpans(band, BorderSide.LEFT, 200.0, 100.0, reach = 18.0, sideLength = 100.0))
    }

    @Test
    fun a_box_leaving_too_little_room_at_both_ends_covers_the_whole_side() {
        // A header filling the width with a 4 dp inset: no port fits beside it (shortest port 20 plus two gaps of 8).
        val header = listOf(CompoundRect(4.0, 0.0, 196.0, 24.0))
        assertEquals(emptyList(), portKeepOutSpans(header, BorderSide.TOP, 200.0, 100.0, reach = 18.0, sideLength = 200.0, endRoom = 36.0))
        assertEquals(listOf(SideSpan(4.0, 196.0)), portKeepOutSpans(header, BorderSide.TOP, 200.0, 100.0, reach = 18.0, sideLength = 200.0))
        // A tab leaving room after it still blocks.
        val tab = listOf(CompoundRect(0.0, 0.0, 150.0, 24.0))
        assertEquals(listOf(SideSpan(0.0, 150.0)), portKeepOutSpans(tab, BorderSide.TOP, 200.0, 100.0, reach = 18.0, sideLength = 200.0, endRoom = 36.0))
    }

    // ── layout ───────────────────────────────────────────────────────────────

    /** A host with a port pinned to its top, linked to a node placed above and to the left of it. */
    private fun hostWithTopPort(): GraphLayoutCompoundGraph {
        val root = GraphLayoutCompoundGraph("root")
        root.nodes["A"] = GraphLayoutCompoundNode("A", widthHint = 40.0, heightHint = 30.0)
        root.nodes["Wide"] = GraphLayoutCompoundNode("Wide", widthHint = 300.0, heightHint = 30.0)
        root.nodes["Host"] = GraphLayoutCompoundNode("Host", widthHint = 300.0, heightHint = 100.0, ports = listOf(port("P", BorderSide.TOP)))
        root.edges["e1"] = GraphLayoutCompoundEdge("e1", "A", "P")
        root.edges["e2"] = GraphLayoutCompoundEdge("e2", "Wide", "Host")
        return root
    }

    @Test
    fun a_pinned_port_moves_along_its_side_past_the_keep_out() {
        val tab = CompoundRect(0.0, 0.0, 120.0, 24.0)
        val free = layout(hostWithTopPort(), emptyMap())
        val freeHost = assertNotNull(free.nodeLayoutsById["Host"])
        val freePort = assertNotNull(free.nodeLayoutsById["P"])
        assertTrue(freePort.globalX < freeHost.globalX + tab.right, "without a keep-out the port is over the tab (test set-up)")

        val r = layout(hostWithTopPort(), mapOf("Host" to listOf(tab)))
        val host = assertNotNull(r.nodeLayoutsById["Host"])
        val p = assertNotNull(r.nodeLayoutsById["P"])
        assertEquals(BorderSide.TOP, p.borderSide)
        assertEquals(host.globalY, p.globalY + p.height / 2.0, eps, "still on the top side")
        assertEquals(host.globalX + tab.right + gap, p.globalX, eps, "a gap past the tab, the nearest free place")
    }

    @Test
    fun the_node_grows_when_the_rest_of_the_side_is_too_short_for_its_ports() {
        val root = GraphLayoutCompoundGraph("root")
        root.nodes["Host"] = GraphLayoutCompoundNode(
            "Host", widthHint = 100.0, heightHint = 60.0,
            ports = listOf(port("P1", BorderSide.TOP), port("P2", BorderSide.TOP), port("P3", BorderSide.TOP))
        )
        val tab = CompoundRect(0.0, 0.0, 80.0, 20.0)
        val r = layout(root, mapOf("Host" to listOf(tab)))
        val host = assertNotNull(r.nodeLayoutsById["Host"])
        val ports = listOf("P1", "P2", "P3").map { assertNotNull(r.nodeLayoutsById[it]) }.sortedBy { it.globalX }
        // Three ports of 20 with gaps between them and at both ends, plus the tab and the gap after it.
        assertTrue(host.width >= 3 * 20.0 + 4 * gap + tab.right + gap - eps, "host width ${host.width}")
        ports.forEach { p -> assertTrue(p.globalX >= host.globalX + tab.right + gap - eps, "${p.nodeId} at ${p.globalX - host.globalX}") }
        assertTrue(ports.last().globalX + 20.0 <= host.globalX + host.width - gap + eps, "within the side")
    }

    @Test
    fun a_box_wider_than_the_node_grows_it_only_by_the_part_within_its_own_size() {
        // As if measured after the node had grown: a box following the node's width must not grow it again and again.
        val root = GraphLayoutCompoundGraph("root")
        root.nodes["Host"] = GraphLayoutCompoundNode("Host", widthHint = 100.0, heightHint = 60.0, ports = listOf(port("P", BorderSide.TOP)))
        val box = CompoundRect(10.0, 0.0, 1000.0, 20.0)
        val r = layout(root, mapOf("Host" to listOf(box)))
        val host = assertNotNull(r.nodeLayoutsById["Host"])
        // The port and its gaps (20 + 2 * 8) plus the part of the box within the 100 dp own width (90) and a gap.
        assertEquals(20.0 + 2 * gap + 90.0 + gap, host.width, eps)
    }

    @Test
    fun a_port_on_a_left_side_keeps_below_a_keep_out_there() {
        val root = GraphLayoutCompoundGraph("root")
        root.nodes["Host"] = GraphLayoutCompoundNode("Host", widthHint = 200.0, heightHint = 100.0, ports = listOf(port("P", BorderSide.LEFT)))
        val tab = CompoundRect(0.0, 0.0, 120.0, 40.0)
        val r = layout(root, mapOf("Host" to listOf(tab)))
        val host = assertNotNull(r.nodeLayoutsById["Host"])
        val p = assertNotNull(r.nodeLayoutsById["P"])
        assertTrue(p.globalY >= host.globalY + tab.bottom + gap - eps, "port at ${p.globalY - host.globalY}")
    }

    @Test
    fun a_box_covering_the_whole_top_leaves_top_ports_where_they_were() {
        val band = CompoundRect(0.0, 0.0, 300.0, 24.0)
        val without = layout(hostWithTopPort(), emptyMap())
        val with = layout(hostWithTopPort(), mapOf("Host" to listOf(band)))
        assertEquals(without.nodeLayoutsById.getValue("P"), with.nodeLayoutsById.getValue("P"))
        assertEquals(without.nodeLayoutsById.getValue("Host"), with.nodeLayoutsById.getValue("Host"))
    }
}
