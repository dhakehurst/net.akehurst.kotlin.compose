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

import net.akehurst.kotlin.compose.layout.graph.CompoundRect
import net.akehurst.kotlin.compose.layout.graph.EdgeRouting
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundPort
import net.akehurst.kotlin.compose.layout.graph.LayerDirection
import net.akehurst.kotlin.compose.layout.graph.SugiyamaChildLayout
import net.akehurst.kotlin.compose.layout.graph.TessellateChildLayout
import net.akehurst.kotlin.compose.layout.graph.TreeChildLayout
import net.akehurst.kotlin.compose.layout.graph.TreeParentEnd
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The goal measures of formal spec part 3, section 4, on layouts made by hand whose values are known. */
class test_ConformanceMeasures {

    private fun assertClose(expected: Double, actual: Double, message: String? = null) = assertEquals(expected, actual, 1e-9, message)

    // A1

    @Test
    fun a1_counts_proper_crossings_only() {
        val h = HandLayout()
        h.node("A", 0.0, 0.0)
        h.node("B", 200.0, 0.0)
        // e1 and e2 cross once; e3 ends on e1's line (a T, not proper); e4 runs along e1 (collinear, not proper).
        h.edge("e1", "A", "B", 0.0 to 50.0, 100.0 to 50.0)
        h.edge("e2", "A", "B", 50.0 to 0.0, 50.0 to 100.0)
        h.edge("e3", "A", "B", 80.0 to 0.0, 80.0 to 50.0)
        h.edge("e4", "A", "B", 60.0 to 50.0, 90.0 to 50.0)
        assertEquals(1, Measures.crossings(h.analysis()))
    }

    @Test
    fun a1_a_crossing_where_a_straight_run_is_split_still_counts() {
        val h = HandLayout()
        h.node("A", 0.0, 0.0)
        h.node("B", 200.0, 0.0)
        h.edge("e1", "A", "B", 0.0 to 50.0, 50.0 to 50.0, 100.0 to 50.0)
        h.edge("e2", "A", "B", 50.0 to 0.0, 50.0 to 100.0)
        assertEquals(1, Measures.crossings(h.analysis()))
    }

    @Test
    fun a1_edges_on_one_bus_do_not_cross_each_other() {
        val h = HandLayout(EdgeRouting.BUS)
        h.node("A", 0.0, 0.0)
        h.node("B", 200.0, 0.0)
        h.edge("e1", "A", "B", 0.0 to 50.0, 100.0 to 50.0)
        h.edge("e2", "A", "B", 50.0 to 0.0, 50.0 to 100.0)
        h.bus("A", "e1", "e2")
        assertEquals(0, Measures.crossings(h.analysis()))
    }

    // A2 and A15

    @Test
    fun a2_counts_edges_not_strictly_downstream_in_their_level() {
        val h = HandLayout()
        h.node("A", 0.0, 0.0)
        h.node("B", 0.0, 200.0)
        h.node("C", 100.0, 0.0)
        h.edge("down", "A", "B", 10.0 to 20.0, 10.0 to 200.0)
        h.edge("up", "B", "A", 10.0 to 200.0, 10.0 to 20.0)
        h.edge("level", "A", "C", 20.0 to 10.0, 100.0 to 10.0)
        assertEquals(2, Measures.reversedEdges(h.analysis()))
    }

    @Test
    fun a2_left_right_levels_flow_along_x() {
        val h = HandLayout(rootLayout = SugiyamaChildLayout(direction = LayerDirection.LEFT_RIGHT))
        h.node("A", 0.0, 0.0)
        h.node("B", 0.0, 200.0)
        h.node("C", 100.0, 0.0)
        h.edge("e1", "A", "B", 10.0 to 20.0, 10.0 to 200.0)
        h.edge("e2", "A", "C", 20.0 to 10.0, 100.0 to 10.0)
        assertEquals(1, Measures.reversedEdges(h.analysis()))
    }

    @Test
    fun a15_counts_edges_across_levels_against_the_holding_level() {
        val h = HandLayout()
        h.node("K", 0.0, 0.0, 200.0, 200.0)
        h.container("K")
        h.node("A", 20.0, 100.0, level = "K")
        h.node("B", 0.0, 400.0)
        h.node("C", 300.0, -200.0)
        h.edge("e1", "A", "B", 30.0 to 120.0, 10.0 to 400.0)
        h.edge("e2", "A", "C", 30.0 to 100.0, 310.0 to -180.0)
        val a = h.analysis()
        assertEquals(1, Measures.crossContainerReversals(a))
        assertEquals(0, Measures.reversedEdges(a))
    }

    // A3 and A4

    @Test
    fun a3_counts_bends_after_removing_collinear_points() {
        val h = HandLayout()
        h.node("A", 0.0, 0.0)
        h.node("B", 200.0, 200.0)
        h.edge("e1", "A", "B", 0.0 to 0.0, 0.0 to 10.0, 0.0 to 10.0, 0.0 to 20.0, 10.0 to 20.0, 10.0 to 30.0)
        val a = h.analysis()
        assertEquals(2, Measures.bends(a))
        assertClose(40.0, Measures.length(a))
    }

    @Test
    fun a3_is_not_measured_for_direct() {
        val h = HandLayout(EdgeRouting.DIRECT)
        h.node("A", 0.0, 0.0)
        h.node("B", 200.0, 200.0)
        h.edge("e1", "A", "B", 0.0 to 0.0, 50.0 to 10.0, 100.0 to 100.0)
        assertEquals(0, Measures.bends(h.analysis()))
    }

    // A5

    @Test
    fun a5_counts_parallel_overlapping_segments_closer_than_the_edge_spacing() {
        val h = HandLayout()
        h.node("A", 0.0, 0.0)
        h.node("B", 300.0, 0.0)
        h.edge("e1", "A", "B", 0.0 to 100.0, 100.0 to 100.0)
        h.edge("e2", "A", "B", 50.0 to 104.0, 150.0 to 104.0)
        h.edge("e3", "A", "B", 50.0 to 120.0, 150.0 to 120.0)
        // Close but not overlapping along the line.
        h.edge("e4", "A", "B", 200.0 to 100.0, 250.0 to 100.0)
        assertEquals(1, Measures.laneConflicts(h.analysis()))
    }

    @Test
    fun a5_bus_edges_do_not_conflict_on_their_shared_line_but_do_beside_it() {
        val h = HandLayout(EdgeRouting.BUS)
        h.node("A", 0.0, 0.0)
        h.node("B", 300.0, 0.0)
        h.edge("e1", "A", "B", 0.0 to 100.0, 100.0 to 100.0)
        h.edge("e2", "A", "B", 50.0 to 100.0, 150.0 to 100.0)
        h.edge("e3", "A", "B", 50.0 to 104.0, 150.0 to 104.0)
        h.bus("A", "e1", "e2", "e3")
        // e1 and e2 share the bus line; e3 runs 4 beside both.
        assertEquals(2, Measures.laneConflicts(h.analysis()))
    }

    @Test
    fun a5_counts_ends_on_one_side_closer_than_their_gap() {
        val h = HandLayout()
        h.node("A", 0.0, 0.0, 100.0, 40.0)
        h.node("B", 0.0, 200.0, 100.0, 40.0)
        h.node("C", 200.0, 200.0, 100.0, 40.0)
        // Two ends on A's bottom 5 dp apart (closer than the edge spacing of 8), leaving downwards to different
        // targets, so their segments do not overlap along their lines for long enough to be lanes.
        h.edge("e1", "A", "B", 20.0 to 40.0, 20.0 to 200.0)
        h.edge("e2", "A", "C", 25.0 to 40.0, 25.0 to 60.0, 250.0 to 60.0, 250.0 to 200.0)
        // e1 and e2 also run 5 dp apart from y 40 to 60: one lane conflict, plus one end conflict.
        assertEquals(2, Measures.laneConflicts(h.analysis()))
    }

    // A6 and A16

    @Test
    fun a6_counts_segments_between_half_and_full_margin_from_an_obstacle() {
        val h = HandLayout()
        h.node("A", 0.0, 0.0)
        h.node("B", 300.0, 0.0)
        h.node("X", 100.0, 100.0, 50.0, 50.0)
        h.node("Y", 100.0, 300.0, 50.0, 50.0)
        h.node("Z", 100.0, 500.0, 50.0, 50.0)
        // Margin 12: 8 from X counts, 3 from Y is below half (an H10 failure, not A6), 12 from Z is enough.
        h.edge("e1", "A", "B", 0.0 to 92.0, 300.0 to 92.0)
        h.edge("e2", "A", "B", 0.0 to 297.0, 300.0 to 297.0)
        h.edge("e3", "A", "B", 0.0 to 488.0, 300.0 to 488.0)
        assertEquals(1, Measures.clearanceShortfalls(h.analysis()))
    }

    @Test
    fun a6_obstacles_include_unrelated_ports_and_port_labels() {
        val h = HandLayout()
        h.node("A", 0.0, 400.0)
        h.node("B", 300.0, 400.0)
        h.node("X", 100.0, 100.0, 50.0, 50.0, ports = listOf(GraphLayoutCompoundPort("q")))
        h.port("q", "X", 120.0, 148.0, label = CompoundRect(160.0, 100.0, 180.0, 110.0))
        // e1 is 12 below X (enough) but 8 below X's port, which sticks out below X; e2 is 8 right of the port's label.
        h.edge("e1", "A", "B", 110.0 to 162.0, 140.0 to 162.0)
        h.edge("e2", "A", "B", 188.0 to 80.0, 188.0 to 130.0)
        assertEquals(2, Measures.clearanceShortfalls(h.analysis()))
    }

    @Test
    fun a16_counts_direct_edges_through_unrelated_nodes() {
        val h = HandLayout(EdgeRouting.DIRECT)
        h.node("A", 0.0, 0.0)
        h.node("B", 300.0, 0.0)
        h.node("X", 100.0, 0.0)
        h.node("Y", 200.0, 50.0)
        // Through X; along Y's top border only (not its inside).
        h.edge("e1", "A", "B", 20.0 to 10.0, 300.0 to 10.0)
        h.edge("e2", "A", "B", 150.0 to 50.0, 250.0 to 50.0)
        assertEquals(1, Measures.edgesThroughNodes(h.analysis()))
    }

    @Test
    fun a16_ignores_the_ends_and_their_containers() {
        val h = HandLayout(EdgeRouting.DIRECT)
        h.node("K", 0.0, 0.0, 200.0, 200.0)
        h.container("K")
        h.node("A", 20.0, 20.0, level = "K")
        h.node("B", 400.0, 20.0)
        h.edge("e1", "A", "B", 30.0 to 30.0, 400.0 to 30.0)
        assertEquals(0, Measures.edgesThroughNodes(h.analysis()))
    }

    // A8, A9, A14 (layers)

    @Test
    fun layers_are_nodes_with_the_same_flow_start() {
        val h = HandLayout()
        h.node("A", 0.0, 0.0, h = 40.0)
        h.node("B", 100.0, 0.0)
        h.node("C", 0.0, 100.0)
        assertEquals(listOf(listOf("A", "B"), listOf("C")), h.analysis().layers("root"))
    }

    @Test
    fun a8_counts_jogs_of_long_edges_beyond_the_one_needed() {
        val h = HandLayout()
        h.node("A", 0.0, 0.0)
        h.node("M", 200.0, 100.0)
        h.node("B", 0.0, 200.0)
        h.node("C", 100.0, 200.0)
        // A to B: same x, but jogs out and back between the layers: 2 changes, none needed.
        h.edge("e1", "A", "B", 10.0 to 20.0, 10.0 to 50.0, 60.0 to 50.0, 60.0 to 150.0, 10.0 to 150.0, 10.0 to 200.0)
        // A to C: different x, one jog is needed.
        h.edge("e2", "A", "C", 15.0 to 20.0, 15.0 to 60.0, 110.0 to 60.0, 110.0 to 200.0)
        assertEquals(2, Measures.jogs(h.analysis()))
    }

    @Test
    fun a8_counts_the_part_of_end_segments_between_the_layers() {
        val h = HandLayout(EdgeRouting.DIRECT)
        h.node("A", 0.0, 0.0)
        h.node("M", 200.0, 100.0)
        h.node("B", 0.0, 200.0)
        // Same x at both ends, but a zigzag: out to x 60 and back, through the space between the layers.
        h.edge("e1", "A", "B", 10.0 to 20.0, 60.0 to 110.0, 10.0 to 200.0)
        assertEquals(2, Measures.jogs(h.analysis()))
    }

    @Test
    fun a9_counts_parallel_edges_once() {
        val h = HandLayout()
        h.node("A", 0.0, 0.0)
        h.node("B", 100.0, 100.0)
        h.node("C", 0.0, 100.0)
        h.edge("e1", "A", "B", 10.0 to 20.0, 10.0 to 50.0, 110.0 to 50.0, 110.0 to 100.0)
        h.edge("e2", "A", "B", 15.0 to 20.0, 15.0 to 60.0, 115.0 to 60.0, 115.0 to 100.0)
        h.edge("e3", "A", "C", 10.0 to 20.0, 10.0 to 100.0)
        // A is 50 from the mean of B and C (not 66.7, as if B counted twice); B is 100 from A, C is 0.
        assertClose(150.0, Measures.balance(h.analysis()))
    }

    @Test
    fun a2_a9_and_a15_leave_out_self_loops() {
        val h = HandLayout()
        h.node("A", 0.0, 0.0)
        h.edge("loop", "A", "A", 20.0 to 5.0, 30.0 to 5.0, 30.0 to 15.0, 20.0 to 15.0)
        val a = h.analysis()
        assertEquals(0, Measures.reversedEdges(a))
        assertClose(0.0, Measures.balance(a))
        assertEquals(0, Measures.crossContainerReversals(a))
    }

    @Test
    fun a9_sums_distance_from_the_mean_of_neighbours_in_adjacent_layers() {
        val h = HandLayout()
        h.node("A", 0.0, 0.0)
        h.node("B", 0.0, 100.0)
        h.node("C", 100.0, 100.0)
        h.edge("e1", "A", "B", 10.0 to 20.0, 10.0 to 100.0)
        h.edge("e2", "A", "C", 10.0 to 20.0, 110.0 to 100.0)
        // A is 50 from the mean of B and C; B and C are 0 and 100 from A.
        assertClose(150.0, Measures.balance(h.analysis()))
    }

    @Test
    fun a14_sums_how_far_gaps_fall_short_of_the_spacings() {
        val h = HandLayout(rootLayout = SugiyamaChildLayout(layerSpacing = 50.0, nodeSpacing = 30.0))
        h.node("A", 0.0, 0.0)
        h.node("B", 40.0, 0.0)
        h.node("C", 100.0, 0.0)
        h.node("D", 0.0, 60.0)
        // A-B gap 20 (10 short), B-C gap 40, layers 40 apart (10 short).
        assertClose(20.0, Measures.spacingShortfall(h.analysis()))
    }

    // A10

    @Test
    fun a10_is_the_area_around_nodes_labels_and_routes() {
        val h = HandLayout()
        h.node("A", 0.0, 0.0)
        h.node("B", 80.0, 0.0)
        h.edge("e1", "A", "B", 10.0 to 20.0, 10.0 to 50.0, 90.0 to 50.0, 90.0 to 20.0)
        assertClose(100.0 * 50.0, Measures.area(h.analysis()))
    }

    // A11

    @Test
    fun a11_counts_layer_and_order_changes_and_moves_in_unchanged_containers() {
        fun layout(swap: Boolean, moveInside: Double): LayoutAnalysis {
            val h = HandLayout()
            h.node("A", if (swap) 100.0 else 0.0, 0.0)
            h.node("B", if (swap) 0.0 else 100.0, 0.0)
            h.node("C", 0.0, if (swap) 200.0 else 100.0)
            h.node("K", 300.0, 0.0, 100.0, 100.0)
            h.container("K")
            h.node("D", 310.0 + moveInside, 10.0, level = "K")
            return h.analysis()
        }
        // C stays in the second layer (an empty layer does not count); A and B swap; D moves 3 inside K.
        val stability = Measures.stability(layout(false, 0.0), layout(true, 3.0))
        assertEquals(Stability(layerChanges = 0, reversedPairs = 1, displacement = 3.0), stability)
    }

    // A12 and A13

    @Test
    fun a12_counts_children_not_below_right_of_their_parent_and_nodes_on_one_row() {
        val h = HandLayout(rootLayout = TreeChildLayout(parentEnd = TreeParentEnd.SOURCE))
        h.node("P", 0.0, 0.0)
        h.node("C1", 40.0, 40.0)
        h.node("C2", 40.0, 10.0)
        h.edge("e1", "P", "C1", 20.0 to 10.0, 40.0 to 50.0)
        h.edge("e2", "P", "C2", 20.0 to 10.0, 40.0 to 20.0)
        // C2 starts above P's bottom (1), and shares a row with P (1).
        assertEquals(2, Measures.treeShape(h.analysis()))
    }

    @Test
    fun a13_counts_gaps_and_cells_out_of_row_major_order() {
        val h = HandLayout(rootLayout = TessellateChildLayout)
        h.node("A", 0.0, 0.0)
        h.node("B", 25.0, 0.0)
        h.node("C", 0.0, 20.0)
        h.node("D", 20.0, 20.0)
        // A gap of 5 between A and B; the model order A, B, C, D is row-major.
        assertEquals(1, Measures.gridShape(h.analysis()))
    }

    @Test
    fun a13_reads_cells_with_their_ports() {
        val h = HandLayout(rootLayout = TessellateChildLayout)
        // A's port sticks out above it, so the engine places A 3 lower in its cell; A and B are one row, touching.
        h.node("A", 0.0, 3.0, h = 17.0, ports = listOf(GraphLayoutCompoundPort("q")))
        h.port("q", "A", 7.0, 0.0)
        h.node("B", 20.0, 0.0)
        assertEquals(0, Measures.gridShape(h.analysis()))
    }

    @Test
    fun a13_counts_pairs_out_of_model_order() {
        val h = HandLayout(rootLayout = TessellateChildLayout)
        h.node("A", 20.0, 0.0)
        h.node("B", 0.0, 0.0)
        assertEquals(1, Measures.gridShape(h.analysis()))
    }

    // All together

    @Test
    fun a7_is_not_measured_by_the_engine_and_a11_needs_a_previous_layout() {
        val h = HandLayout()
        h.node("A", 0.0, 0.0)
        val m = Measures.of(h.analysis())
        assertNull(m.a7LabelOverlaps)
        assertNull(m.a11Stability)
    }
}
