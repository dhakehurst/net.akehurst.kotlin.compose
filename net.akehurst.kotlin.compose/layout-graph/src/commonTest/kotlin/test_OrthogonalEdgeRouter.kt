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
    fun edge_with_no_way_through_keeping_the_margin_still_keeps_out_of_the_nodes() {
        // T is walled in; the only way in is a gap of 8 dp (less than the margin) between W1 and W2. The search
        // keeping the margin finds no path, so it searches again keeping only out of the nodes. (S is off T's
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
    fun edge_into_a_side_a_margin_from_its_container_border_turns_at_the_end_point() {
        // T's bottom is one margin above its container's border, so the route cannot come up into T from further
        // out than that: it must turn at the end point, a margin below T, and go straight up into T (H12).
        val m = router.margin
        val box = RouterNode("C", 0.0, 0.0, 400.0, 200.0, null, childAreaInsets = listOf(m, m, m, m))
        val s = node("S", m, 100.0, 50.0, 40.0, container = "C")
        val t = node("T", 200.0, 100.0, 100.0, 200.0 - m - 100.0, container = "C")
        val anchor = EdgeEndAnchor(GraphPoint(250.0, 200.0 - m), BorderSide.BOTTOM)
        val route = router.route(listOf(box, s, t), listOf(RouterEdge("e", "S", "T", targetAnchor = anchor))).getValue("e")
        assertOrthogonal(route)
        assertTrue(!crossesInterior(route, t), "route $route crosses T")
        val (before, last) = route.takeLast(2)
        assertEquals(anchor.point, last, "route $route does not end at the anchor")
        assertTrue(1e-6 > abs(before.x - last.x) && before.y > last.y, "route $route does not come up into T's bottom")
        assertTrue(route.all { it.y <= 200.0 + 1e-6 }, "route $route leaves the container")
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

    /** Distance between the horizontal or vertical segment [a]-[b] and node [n]'s rectangle; 0 when they meet. */
    private fun distance(a: GraphPoint, b: GraphPoint, n: RouterNode): Double {
        val dx = maxOf(0.0, maxOf(n.x - maxOf(a.x, b.x), minOf(a.x, b.x) - (n.x + n.width)))
        val dy = maxOf(0.0, maxOf(n.y - maxOf(a.y, b.y), minOf(a.y, b.y) - (n.y + n.height)))
        return kotlin.math.hypot(dx, dy)
    }

    /**
     * A small node whose own ports, with the margin around them, cover its centre: the route still starts at the
     * centre and leaves through the one side centre that keeps the margin from the ports, instead of running along
     * the node's border past a port (formal spec part 1, H10).
     */
    @Test
    fun own_ports_do_not_block_the_inside_of_their_node() {
        val a = node("A", 0.0, 0.0, w = 120.0, h = 46.0)
        val top = RouterNode("pTop", 52.0, -8.0, 16.0, 20.0, null, borderHostId = "A", borderSide = BorderSide.TOP)
        val bottom = RouterNode("pBottom", 52.0, 34.0, 16.0, 20.0, null, borderHostId = "A", borderSide = BorderSide.BOTTOM)
        val right = RouterNode("pRight", 120.0, 15.0, 15.0, 16.0, null, borderHostId = "A", borderSide = BorderSide.RIGHT)
        val b = node("B", 0.0, 300.0)
        val route = router.route(listOf(a, top, bottom, right, b), listOf(RouterEdge("e", "A", "B"))).getValue("e")
        assertOrthogonal(route)
        assertEquals(GraphPoint(0.0, 23.0), route.first(), "route $route does not leave A at its left side centre")
        listOf(top, bottom, right).forEach { port ->
            val closest = route.zipWithNext().minOf { (p, q) -> distance(p, q, port) }
            assertTrue(router.margin / 2.0 <= closest, "route $route is $closest from ${port.id}")
        }
    }

    /**
     * An edge between a container and a node inside it runs inside the container, so the container's own ports stay
     * obstacles there: the route keeps half the margin from them (formal spec part 1, H10).
     */
    @Test
    fun ports_of_a_container_stay_obstacles_for_its_nested_edges() {
        val c = node("C", 0.0, 0.0, w = 300.0, h = 200.0)
        val port = RouterNode("pB", 142.0, 192.0, 16.0, 16.0, null, borderHostId = "C", borderSide = BorderSide.BOTTOM)
        val x = node("X", 42.0, 172.0, w = 40.0, h = 24.0, container = "C")
        val route = router.route(listOf(c, port, x), listOf(RouterEdge("e", "X", "C"))).getValue("e")
        assertOrthogonal(route)
        val closest = route.zipWithNext().minOf { (p, q) -> distance(p, q, port) }
        assertTrue(router.margin / 2.0 <= closest, "route $route is $closest from pB")
    }
}
