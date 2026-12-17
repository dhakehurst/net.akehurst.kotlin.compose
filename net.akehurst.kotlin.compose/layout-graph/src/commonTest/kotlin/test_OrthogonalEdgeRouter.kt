package net.akehurst.kotlin.compose.layout.graph

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class test_OrthogonalEdgeRouter {

    private val router = OrthogonalEdgeRouter()

    private fun node(id: String, x: Double, y: Double, w: Double = 100.0, h: Double = 50.0, container: String? = null) =
        RouterNode(id, x, y, w, h, container)

    private fun assertOrthogonal(route: List<GraphPoint>) {
        route.zipWithNext().forEach { (a, b) ->
            assertTrue(abs(a.x - b.x) < 1e-6 || abs(a.y - b.y) < 1e-6, "segment $a -> $b is not horizontal or vertical")
        }
    }

    private fun onBorder(p: GraphPoint, n: RouterNode): Boolean {
        val e = 1e-6
        val insideX = p.x >= n.x - e && p.x <= n.x + n.width + e
        val insideY = p.y >= n.y - e && p.y <= n.y + n.height + e
        val onVertical = abs(p.x - n.x) < e || abs(p.x - (n.x + n.width)) < e
        val onHorizontal = abs(p.y - n.y) < e || abs(p.y - (n.y + n.height)) < e
        return insideX && insideY && (onVertical || onHorizontal)
    }

    private fun crossesInterior(route: List<GraphPoint>, n: RouterNode): Boolean =
        route.zipWithNext().any { (a, b) ->
            // Sample along the segment; enough for axis-aligned segments.
            (0..20).any { i ->
                val t = i / 20.0
                val x = a.x + (b.x - a.x) * t
                val y = a.y + (b.y - a.y) * t
                x > n.x + 1e-6 && x < n.x + n.width - 1e-6 && y > n.y + 1e-6 && y < n.y + n.height - 1e-6
            }
        }

    @Test
    fun straight_vertical_edge_has_two_points_on_the_borders() {
        val a = node("A", 0.0, 0.0)
        val b = node("B", 0.0, 200.0)
        val route = router.route(listOf(a, b), listOf(RouterEdge("e", "A", "B"))).getValue("e")
        assertEquals(listOf(GraphPoint(50.0, 50.0), GraphPoint(50.0, 200.0)), route)
    }

    @Test
    fun edge_goes_around_a_node_in_the_way() {
        val a = node("A", 0.0, 0.0)
        val middle = node("M", 0.0, 150.0)
        val b = node("B", 0.0, 300.0)
        val route = router.route(listOf(a, middle, b), listOf(RouterEdge("e", "A", "B"))).getValue("e")
        assertOrthogonal(route)
        assertTrue(!crossesInterior(route, middle), "route $route crosses M")
        assertTrue(onBorder(route.first(), a), "route starts at ${route.first()}, not on the border of A")
        assertTrue(onBorder(route.last(), b), "route ends at ${route.last()}, not on the border of B")
    }

    @Test
    fun edge_goes_through_a_channel_narrower_than_twice_the_margin() {
        // N1 and N2 are 18 dp apart (between m and 2m, m = 12) and long: the route goes through the channel, at least
        // half the margin from both, instead of round them. S and T are off the channel's lines.
        val s = node("S", 0.0, 60.0, 20.0, 20.0)
        val n1 = node("N1", 100.0, -300.0, 100.0, 400.0)
        val n2 = node("N2", 100.0, 118.0, 100.0, 400.0)
        val t = node("T", 280.0, 140.0, 20.0, 20.0)
        val route = router.route(listOf(s, n1, n2, t), listOf(RouterEdge("e", "S", "T"))).getValue("e")
        assertOrthogonal(route)
        val throughChannel = route.zipWithNext().any { (a, b) ->
            abs(a.y - b.y) < 1e-6 && a.y in 106.0 - 1e-6..112.0 + 1e-6 && 100.0 >= minOf(a.x, b.x) && 200.0 <= maxOf(a.x, b.x)
        }
        assertTrue(throughChannel, "route $route goes through the channel, half the margin from N1 and N2")
        listOf(n1, n2).forEach { n -> assertTrue(!crossesInterior(route, n), "route $route crosses ${n.id}") }
    }

    @Test
    fun edge_with_no_way_through_keeping_half_the_margin_still_keeps_out_of_the_nodes() {
        // T is walled in; the only way in is a gap of 8 dp (less than the margin) between W1 and W2. The search
        // keeping half the margin finds no path, so it searches again keeping only out of the nodes. (S is off T's
        // line, so the single-bend fallback would run through WB.)
        val s = node("S", 0.0, 300.0, 20.0, 20.0)
        val t = node("T", 200.0, 100.0, 20.0, 20.0)
        val walls = listOf(
            node("W1", 150.0, 0.0, 20.0, 106.0),
            node("W2", 150.0, 114.0, 20.0, 106.0),
            node("WT", 150.0, -20.0, 170.0, 20.0),
            node("WB", 150.0, 220.0, 170.0, 20.0),
            node("WR", 300.0, 0.0, 20.0, 220.0)
        )
        val route = router.route(listOf(s, t) + walls, listOf(RouterEdge("e", "S", "T"))).getValue("e")
        assertOrthogonal(route)
        assertTrue(onBorder(route.first(), s), "route starts at ${route.first()}, not on the border of S")
        assertTrue(onBorder(route.last(), t), "route ends at ${route.last()}, not on the border of T")
        walls.forEach { w -> assertTrue(!crossesInterior(route, w), "route $route crosses ${w.id}") }
    }

    @Test
    fun edge_goes_around_an_unrelated_container_but_into_its_own() {
        val box = node("Box", 0.0, 150.0, 200.0, 100.0)
        val inner = node("Inner", 50.0, 175.0, container = "Box")
        val other = node("Other", 300.0, 150.0, 200.0, 100.0)
        val a = node("A", 0.0, 0.0)
        val b = node("B", 400.0, 400.0)
        val routes = router.route(
            listOf(box, inner, other, a, b),
            listOf(RouterEdge("toInner", "A", "Inner"), RouterEdge("toB", "A", "B"))
        )
        val toB = routes.getValue("toB")
        assertOrthogonal(toB)
        assertTrue(!crossesInterior(toB, box), "route $toB crosses Box")
        assertTrue(!crossesInterior(toB, other), "route $toB crosses Other")
        val toInner = routes.getValue("toInner")
        assertOrthogonal(toInner)
    }

    @Test
    fun overlapping_edges_are_pushed_apart() {
        val a = node("A", 0.0, 0.0)
        val b = node("B", 0.0, 200.0)
        val routes = router.route(listOf(a, b), listOf(RouterEdge("e1", "A", "B"), RouterEdge("e2", "B", "A")))
        val x1 = routes.getValue("e1").first().x
        val x2 = routes.getValue("e2").first().x
        assertTrue(abs(x1 - x2) >= router.edgeSpacing - 1e-6, "edges overlap at x=$x1 and x=$x2")
    }

    @Test
    fun routing_is_deterministic() {
        val nodes = listOf(node("A", 0.0, 0.0), node("M", 30.0, 150.0), node("B", 60.0, 300.0))
        val edges = listOf(RouterEdge("e", "A", "B"))
        assertEquals(router.route(nodes, edges), router.route(nodes, edges))
    }
}
