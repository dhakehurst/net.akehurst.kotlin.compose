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

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** START and END labels beside their line, near their end, clear of every edge (UML association end texts). */
class test_EdgeLabelsBeside {

    private fun beside(route: List<GraphPoint>, position: EdgeContentPosition, w: Float = 30f, h: Float = 10f, clearance: Float = 4f): EdgeLabelToPlace {
        val l = EdgeLabelToPlace(route, position, w, h, Offset.Zero, EdgeLabelPlacement.BESIDE_LINE, clearance)
        return l.copy(defaultCentre = besideCandidates(l, 4f, 4f).first().centre)
    }

    private fun box(c: Offset, l: EdgeLabelToPlace) = Rect(c.x - l.width / 2, c.y - l.height / 2, c.x + l.width / 2, c.y + l.height / 2)

    private fun segmentsOf(vararg routes: List<GraphPoint>) = routes.flatMap { r ->
        r.zipWithNext { a, b -> Offset(a.x.toFloat(), a.y.toFloat()) to Offset(b.x.toFloat(), b.y.toFloat()) }
    }

    // A vertical edge from (0,0) down to a node whose top is at y = 100.
    private val down = listOf(GraphPoint(0.0, 0.0), GraphPoint(0.0, 100.0))

    @Test
    fun end_label_goes_right_of_a_vertical_line_next_to_its_end() {
        val l = beside(down, EdgeContentPosition.END)
        val c = placeEdgeLabels(listOf(l), emptyList(), 4f, 18f, true, segmentsOf(down)).single()
        val b = box(c, l)
        assertEquals(4f, b.left, "left of the label keeps the clearance from the line")
        assertEquals(96f, b.bottom, "the label starts a gap away from the end")
    }

    @Test
    fun start_label_goes_above_a_horizontal_line_next_to_its_start() {
        val right = listOf(GraphPoint(0.0, 0.0), GraphPoint(100.0, 0.0))
        val l = beside(right, EdgeContentPosition.START)
        val c = placeEdgeLabels(listOf(l), emptyList(), 4f, 18f, true, segmentsOf(right)).single()
        val b = box(c, l)
        assertEquals(-4f, b.bottom)
        assertEquals(4f, b.left)
    }

    @Test
    fun end_label_takes_the_other_side_when_another_edge_runs_there() {
        val other = listOf(GraphPoint(12.0, 0.0), GraphPoint(12.0, 100.0))
        val l = beside(down, EdgeContentPosition.END)
        val c = placeEdgeLabels(listOf(l), emptyList(), 4f, 18f, true, segmentsOf(down, other)).single()
        val b = box(c, l)
        assertEquals(-4f, b.right, "label at $c is not left of the line")
        segmentsOf(down, other).forEach { (a, z) -> assertFalse(segmentCrossesBox(a, z, b), "label $b crosses $a-$z") }
    }

    @Test
    fun end_label_clears_its_end_symbol() {
        // A 14 wide end symbol: the label keeps half of it plus the gap from the line.
        val l = beside(down, EdgeContentPosition.END, clearance = 7f + 4f)
        val c = placeEdgeLabels(listOf(l), emptyList(), 4f, 18f, true, segmentsOf(down)).single()
        assertEquals(11f, box(c, l).left)
    }

    @Test
    fun end_labels_of_two_edges_do_not_overlap_and_cross_no_edge() {
        val a = listOf(GraphPoint(0.0, 0.0), GraphPoint(0.0, 100.0))
        val b = listOf(GraphPoint(40.0, 0.0), GraphPoint(40.0, 100.0))
        val la = beside(a, EdgeContentPosition.END)
        val lb = beside(b, EdgeContentPosition.END)
        val segments = segmentsOf(a, b)
        val centres = placeEdgeLabels(listOf(la, lb), emptyList(), 4f, 18f, true, segments)
        val boxes = listOf(box(centres[0], la), box(centres[1], lb))
        assertFalse(boxes[0].overlaps(boxes[1]), "labels overlap: $boxes")
        boxes.forEach { bx -> segments.forEach { (p, q) -> assertFalse(segmentCrossesBox(p, q, bx), "label $bx crosses $p-$q") } }
    }

    @Test
    fun beside_label_avoids_nodes() {
        // A node right of the line near the end: the label goes left.
        val node = Rect(2f, 60f, 60f, 98f)
        val l = beside(down, EdgeContentPosition.END)
        val c = placeEdgeLabels(listOf(l), listOf(node), 4f, 18f, true, segmentsOf(down)).single()
        assertFalse(box(c, l).overlaps(node))
        assertTrue(0f > c.x, "label at $c is not left of the line")
    }

    @Test
    fun without_overlap_avoidance_the_label_keeps_its_usual_place_beside_the_line() {
        val l = beside(down, EdgeContentPosition.END)
        assertEquals(listOf(l.defaultCentre), placeEdgeLabels(listOf(l), emptyList(), 4f, 18f, false, segmentsOf(down)))
        assertEquals(4f, box(l.defaultCentre, l).left)
    }

    @Test
    fun middle_label_beside_its_line_is_centred_on_the_middle() {
        val l = beside(down, EdgeContentPosition.MIDDLE)
        val c = placeEdgeLabels(listOf(l), emptyList(), 4f, 18f, true, segmentsOf(down)).single()
        assertEquals(50f, c.y)
        assertEquals(4f, box(c, l).left)
    }

    @Test
    fun segment_crossing_box() {
        val r = Rect(0f, 0f, 10f, 10f)
        assertTrue(segmentCrossesBox(Offset(-5f, 5f), Offset(15f, 5f), r))
        assertTrue(segmentCrossesBox(Offset(-5f, -5f), Offset(15f, 15f), r))
        assertFalse(segmentCrossesBox(Offset(-5f, 12f), Offset(15f, 12f), r))
        assertFalse(segmentCrossesBox(Offset(10f, -5f), Offset(10f, 15f), r), "touching the border is not crossing")
    }

    @Test
    fun end_label_does_not_jump_over_another_line() {
        // Another edge runs 8 to the right of the line, only near its end: the label must not sit beyond it.
        val other = listOf(GraphPoint(8.0, 0.0), GraphPoint(8.0, 40.0), GraphPoint(200.0, 40.0))
        val left = listOf(GraphPoint(-8.0, 0.0), GraphPoint(-8.0, 100.0))
        val l = beside(down, EdgeContentPosition.START)
        val c = placeEdgeLabels(listOf(l), emptyList(), 4f, 18f, true, segmentsOf(down, other, left)).single()
        val b = box(c, l)
        assertTrue((0f < b.left && 8f > b.left) || 40f < b.top, "label $b is beyond the other line or not near its own")
        assertTrue(40f < b.top, "label $b is not below where the other line turns away")
        assertTrue(0f < b.left, "label $b is not right of its own line")
    }

    @Test
    fun end_label_that_does_not_slide_stays_at_its_end_over_another_line() {
        // As above, but the label stays by its end, over the other line, rather than slide along its own.
        val other = listOf(GraphPoint(8.0, 0.0), GraphPoint(8.0, 40.0), GraphPoint(200.0, 40.0))
        val left = listOf(GraphPoint(-8.0, 0.0), GraphPoint(-8.0, 100.0))
        val l = beside(down, EdgeContentPosition.START).copy(withoutRoom = EdgeLabelWithoutRoom.OVERLAP_EDGES)
        val c = placeEdgeLabels(listOf(l), emptyList(), 4f, 18f, true, segmentsOf(down, other, left)).single()
        val b = box(c, l)
        assertTrue(12f >= b.top, "label $b slid away from its end")
        assertTrue(0f < b.left, "label $b is not right of its own line")
    }

    @Test
    fun segments_cross() {
        assertTrue(segmentsCross(Offset(0f, 0f), Offset(10f, 0f), Offset(5f, -5f), Offset(5f, 5f)))
        assertFalse(segmentsCross(Offset(0f, 0f), Offset(10f, 0f), Offset(0f, -5f), Offset(0f, 5f)), "touching at an end")
        assertFalse(segmentsCross(Offset(0f, 0f), Offset(10f, 0f), Offset(12f, -5f), Offset(12f, 5f)))
    }

    @Test
    fun middle_label_on_its_line_moves_off_where_another_line_crosses() {
        // A horizontal line (a bus) crosses the vertical edge exactly at its middle.
        val bus = listOf(GraphPoint(-100.0, 50.0), GraphPoint(100.0, 50.0))
        val l = EdgeLabelToPlace(down, EdgeContentPosition.MIDDLE, 30f, 10f, Offset(0f, 50f))
        val c = placeEdgeLabels(listOf(l), emptyList(), 4f, 18f, true, segmentsOf(down, bus)).single()
        assertEquals(0f, c.x, "stays on its line: $c")
        assertFalse(segmentCrossesBox(Offset(-100f, 50f), Offset(100f, 50f), box(c, l)), "label at $c is on the crossing line")
    }

    @Test
    fun middle_label_on_its_line_stays_near_its_middle_when_lines_cross_most_of_it() {
        // A long vertical edge, crossed every 10 dp from 100 to 300: the only places free of lines are near its ends.
        val long = listOf(GraphPoint(0.0, 0.0), GraphPoint(0.0, 400.0))
        val crossing = (100..300 step 10).map { y -> listOf(GraphPoint(-100.0, y.toDouble()), GraphPoint(100.0, y.toDouble())) }
        val l = EdgeLabelToPlace(long, EdgeContentPosition.MIDDLE, 30f, 10f, Offset(0f, 200f))
        val c = placeEdgeLabels(listOf(l), emptyList(), 4f, 18f, true, segmentsOf(long, *crossing.toTypedArray())).single()
        assertTrue(100f >= abs(c.y - 200f), "label at $c is far from the middle of its edge")
    }
}
