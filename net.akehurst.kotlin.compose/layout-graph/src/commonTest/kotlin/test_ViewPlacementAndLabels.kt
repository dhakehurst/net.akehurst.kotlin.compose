package net.akehurst.kotlin.compose.layout.graph

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class test_ViewPlacementAndLabels {

    // ── initialViewState ────────────────────────────────────────────────────

    @Test
    fun as_given_leaves_the_view_state_alone() {
        assertNull(initialViewState(InitialViewPlacement.AS_GIVEN, 100f, 100f, 400f, 300f))
    }

    @Test
    fun centre_keeps_zoom_1() {
        val v = initialViewState(InitialViewPlacement.CENTRE, 100f, 50f, 400f, 300f)!!
        assertEquals(1f, v.zoom)
        assertEquals(Offset(150f, 125f), v.offset)
    }

    @Test
    fun fit_does_not_zoom_in_a_small_graph() {
        val v = initialViewState(InitialViewPlacement.FIT_AND_CENTRE, 100f, 50f, 400f, 300f)!!
        assertEquals(1f, v.zoom)
        assertEquals(Offset(150f, 125f), v.offset)
    }

    @Test
    fun fit_zooms_out_a_big_graph_and_centres_it() {
        // Width limits: 400 / 800 = 0.5.
        val v = initialViewState(InitialViewPlacement.FIT_AND_CENTRE, 800f, 200f, 400f, 300f)!!
        assertEquals(0.5f, v.zoom)
        assertEquals(Offset(0f, 100f), v.offset)
    }

    // ── placeEdgeLabels ─────────────────────────────────────────────────────

    private fun label(route: List<GraphPoint>, w: Float = 40f, h: Float = 10f): EdgeLabelToPlace {
        val (p, _) = pointAlongRoute(route, 50.0)
        return EdgeLabelToPlace(route, EdgeContentPosition.MIDDLE, w, h, Offset(p.x.toFloat(), p.y.toFloat()))
    }

    private fun box(c: Offset, l: EdgeLabelToPlace) = Rect(c.x - l.width / 2, c.y - l.height / 2, c.x + l.width / 2, c.y + l.height / 2)

    @Test
    fun labels_that_do_not_overlap_stay_at_their_usual_place() {
        val a = label(listOf(GraphPoint(0.0, 0.0), GraphPoint(0.0, 100.0)))
        val b = label(listOf(GraphPoint(200.0, 0.0), GraphPoint(200.0, 100.0)))
        assertEquals(listOf(a.defaultCentre, b.defaultCentre), placeEdgeLabels(listOf(a, b), emptyList(), 4f, 18f, true))
    }

    @Test
    fun overlapping_label_slides_along_its_own_route() {
        // Two parallel vertical edges 8 apart: the labels overlap at the middle.
        val a = label(listOf(GraphPoint(0.0, 0.0), GraphPoint(0.0, 100.0)))
        val b = label(listOf(GraphPoint(8.0, 0.0), GraphPoint(8.0, 100.0)))
        val centres = placeEdgeLabels(listOf(a, b), emptyList(), 4f, 18f, true)
        assertEquals(a.defaultCentre, centres[0])
        assertEquals(8f, centres[1].x)
        assertFalse(box(centres[0], a).overlaps(box(centres[1], b)))
    }

    @Test
    fun slid_label_avoids_nodes() {
        val a = label(listOf(GraphPoint(0.0, 0.0), GraphPoint(0.0, 100.0)))
        val b = label(listOf(GraphPoint(8.0, 0.0), GraphPoint(8.0, 100.0)))
        // A node covering the lower part of b's route, so it must go up.
        val node = Rect(-50f, 60f, 50f, 100f)
        val centres = placeEdgeLabels(listOf(a, b), listOf(node), 4f, 18f, true)
        val bBox = box(centres[1], b)
        assertFalse(bBox.overlaps(node))
        assertFalse(bBox.overlaps(box(centres[0], a)))
        kotlin.test.assertTrue(centres[1].y < 50f)
    }

    @Test
    fun label_on_a_bend_slides_off_it() {
        // An L-shaped route with its bend at the middle, where the label would usually go.
        val route = listOf(GraphPoint(0.0, 0.0), GraphPoint(50.0, 0.0), GraphPoint(50.0, 50.0))
        val a = label(route)
        assertEquals(Offset(50f, 0f), a.defaultCentre)
        val c = placeEdgeLabels(listOf(a), emptyList(), 4f, 18f, true).single()
        assertFalse(box(c, a).contains(Offset(50f, 0f)), "the bend is not under the label at $c")
    }

    @Test
    fun label_on_a_node_moves_off_it() {
        // No other label, but a node covers the usual place on the route.
        val a = label(listOf(GraphPoint(0.0, 0.0), GraphPoint(0.0, 100.0)))
        val node = Rect(-30f, 40f, 30f, 60f)
        val c = placeEdgeLabels(listOf(a), listOf(node), 4f, 18f, true).single()
        assertFalse(box(c, a).overlaps(node))
    }

    @Test
    fun label_too_long_for_a_short_edge_goes_beside_it() {
        // A horizontal edge of 30 between two nodes; the 40 wide label cannot sit on it without covering one.
        val route = listOf(GraphPoint(0.0, 0.0), GraphPoint(30.0, 0.0))
        val a = EdgeLabelToPlace(route, EdgeContentPosition.MIDDLE, 40f, 10f, Offset(15f, 0f))
        val left = Rect(-40f, -12f, 0f, 12f)
        val right = Rect(30f, -12f, 70f, 12f)
        val c = placeEdgeLabels(listOf(a), listOf(left, right), 4f, 18f, true).single()
        val b = box(c, a)
        assertFalse(b.overlaps(left) || b.overlaps(right), "label at $c overlaps a node")
        kotlin.test.assertTrue(c.y < -12f || c.y > 12f, "label at $c is above or below the nodes")
    }

    @Test
    fun off_keeps_usual_places() {
        val a = label(listOf(GraphPoint(0.0, 0.0), GraphPoint(0.0, 100.0)))
        val b = label(listOf(GraphPoint(8.0, 0.0), GraphPoint(8.0, 100.0)))
        assertEquals(listOf(a.defaultCentre, b.defaultCentre), placeEdgeLabels(listOf(a, b), emptyList(), 4f, 18f, false))
    }

    @Test
    fun point_along_route_follows_bends() {
        val route = listOf(GraphPoint(0.0, 0.0), GraphPoint(10.0, 0.0), GraphPoint(10.0, 10.0))
        assertEquals(GraphPoint(10.0, 5.0), pointAlongRoute(route, 15.0).first)
        assertEquals(GraphPoint(5.0, 0.0), pointAlongRoute(route, 5.0).first)
        assertEquals(GraphPoint(10.0, 10.0), pointAlongRoute(route, 99.0).first)
    }
}
