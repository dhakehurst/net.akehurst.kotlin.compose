package net.akehurst.kotlin.compose.layout.graph.demo

import net.akehurst.kotlin.compose.layout.graph.GraphPoint
import net.akehurst.kotlin.compose.layout.graph.CompoundLayoutEngine
import net.akehurst.kotlin.compose.layout.graph.CompoundNodeLayout
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class test_CompoundLayoutCrossBoundaryEdgeAnchoring {

    private val engine = CompoundLayoutEngine()

    // ── single container: InsideB → Outside ────────────────────────────────

    @Test
    fun single_container_edge_starts_at_source_boundary() {
        val result = engine.layout(DemoScenarios.singleContainerTwoNodes.toCompoundGraphState())
        val source = result.nodeLayoutsById.getValue("InsideB")
        val route = result.edgeRoutesByEdgeId.getValue("e_single_2")
        assertTrue(isOnRectBoundary(route.first(), source), "source endpoint must be on source boundary")
    }

    @Test
    fun single_container_edge_ends_at_target_boundary() {
        val result = engine.layout(DemoScenarios.singleContainerTwoNodes.toCompoundGraphState())
        val target = result.nodeLayoutsById.getValue("Outside")
        val route = result.edgeRoutesByEdgeId.getValue("e_single_2")
        assertTrue(isOnRectBoundary(route.last(), target), "target endpoint must be on target boundary")
    }

    @Test
    fun single_container_direct_edge_uses_only_endpoints() {
        val result = engine.layout(DemoScenarios.singleContainerTwoNodes.toCompoundGraphState())
        val route = result.edgeRoutesByEdgeId.getValue("e_single_2")
        assertEquals(2, route.size, "direct routing should use only source and target endpoints")
    }

    @Test
    fun single_container_children_stay_inside_container_bounds() {
        val result = engine.layout(DemoScenarios.singleContainerTwoNodes.toCompoundGraphState())
        val container = result.nodeLayoutsById.getValue("Container1")
        val insideA = result.nodeLayoutsById.getValue("InsideA")
        val insideB = result.nodeLayoutsById.getValue("InsideB")

        assertInside(container, insideA)
        assertInside(container, insideB)
    }

    // ── sibling containers: L1 → R1 ────────────────────────────────────────

    @Test
    fun sibling_container_edge_starts_at_source_boundary() {
        val result = engine.layout(DemoScenarios.siblingContainersCrossEdges.toCompoundGraphState())
        val source = result.nodeLayoutsById.getValue("L1")
        val route = result.edgeRoutesByEdgeId.getValue("e_sibling_1")
        assertTrue(isOnRectBoundary(route.first(), source), "source endpoint must be on source boundary")
    }

    @Test
    fun sibling_container_edge_ends_at_target_boundary() {
        val result = engine.layout(DemoScenarios.siblingContainersCrossEdges.toCompoundGraphState())
        val target = result.nodeLayoutsById.getValue("R1")
        val route = result.edgeRoutesByEdgeId.getValue("e_sibling_1")
        assertTrue(isOnRectBoundary(route.last(), target), "target endpoint must be on target boundary")
    }

    @Test
    fun sibling_container_direct_edge_uses_only_endpoints() {
        val result = engine.layout(DemoScenarios.siblingContainersCrossEdges.toCompoundGraphState())
        val route = result.edgeRoutesByEdgeId.getValue("e_sibling_1")
        val source = result.nodeLayoutsById.getValue("L1")
        val target = result.nodeLayoutsById.getValue("R1")
        assertEquals(2, route.size, "direct routing should use only source and target endpoints")
        assertTrue(isOnRectBoundary(route.first(), source), "route start should be on source boundary")
        assertTrue(isOnRectBoundary(route.last(), target), "route end should be on target boundary")
    }

    // ── deep nesting: LeafB → "In Level1" (one level up) ──────────────────────

    @Test
    fun deep_nesting_direct_edge_uses_only_endpoints() {
        val result = engine.layout(DemoScenarios.deepNesting.toCompoundGraphState())
        val route = result.edgeRoutesByEdgeId.getValue("e_deep_2")
        val source = result.nodeLayoutsById.getValue("LeafB")
        val target = result.nodeLayoutsById.getValue("In Level1")
        assertEquals(2, route.size, "direct routing should use only source and target endpoints")
        assertTrue(isOnRectBoundary(route.first(), source), "source endpoint must be on source boundary")
        assertTrue(isOnRectBoundary(route.last(), target), "target endpoint must be on target boundary")
    }

    @Test
    fun direct_endpoints_follow_center_ray_clipping() {
        val result = engine.layout(DemoScenarios.siblingContainersCrossEdges.toCompoundGraphState())
        val source = result.nodeLayoutsById.getValue("L1")
        val target = result.nodeLayoutsById.getValue("R1")
        val route = result.edgeRoutesByEdgeId.getValue("e_sibling_1")

        val expectedSource = clipToBoundary(nodeCenter(source), nodeCenter(target), source)
        val expectedTarget = clipToBoundary(nodeCenter(target), nodeCenter(source), target)
        assertPointClose(expectedSource, route.first(), "source ray clipping")
        assertPointClose(expectedTarget, route.last(), "target ray clipping")
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private fun nodeCenter(node: CompoundNodeLayout) =
        GraphPoint(node.globalX + node.width / 2.0, node.globalY + node.height / 2.0)

    private fun isOnRectBoundary(point: GraphPoint, container: CompoundNodeLayout): Boolean {
        val x = point.x
        val y = point.y
        val left = container.globalX
        val right = container.globalX + container.width
        val top = container.globalY
        val bottom = container.globalY + container.height
        val eps = 0.001

        val onLeft   = abs(x - left)   < eps && y in (top - eps)..(bottom + eps)
        val onRight  = abs(x - right)  < eps && y in (top - eps)..(bottom + eps)
        val onTop    = abs(y - top)    < eps && x in (left - eps)..(right + eps)
        val onBottom = abs(y - bottom) < eps && x in (left - eps)..(right + eps)
        return onLeft || onRight || onTop || onBottom
    }

    private fun assertPointClose(
        expected: GraphPoint,
        actual: GraphPoint,
        label: String
    ) {
        assertTrue(abs(expected.x  - actual.x)  < 0.001, "$label x: expected=${expected.x},  actual=${actual.x}")
        assertTrue(abs(expected.y - actual.y) < 0.001, "$label y: expected=${expected.y}, actual=${actual.y}")
    }

    private fun clipToBoundary(
        from: GraphPoint,
        to: GraphPoint,
        rect: CompoundNodeLayout
    ): GraphPoint {
        val dx = to.x - from.x
        val dy = to.y - from.y
        val left = rect.globalX
        val right = rect.globalX + rect.width
        val top = rect.globalY
        val bottom = rect.globalY + rect.height
        val eps = 1e-6
        if (abs(dx) < eps && abs(dy) < eps) return GraphPoint(right, (top + rect.height / 2.0))

        val candidates = mutableListOf<Pair<Double, GraphPoint>>()
        if (abs(dx) >= eps) {
            val tr = (right - from.x) / dx
            val yr = from.y + tr * dy
            if (tr > eps && yr >= top - eps && yr <= bottom + eps) candidates += tr to (GraphPoint(right, yr))
            val tl = (left - from.x) / dx
            val yl = from.y + tl * dy
            if (tl > eps && yl >= top - eps && yl <= bottom + eps) candidates += tl to (GraphPoint(left, yl))
        }
        if (abs(dy) >= eps) {
            val tb = (bottom - from.y) / dy
            val xb = from.x + tb * dx
            if (tb > eps && xb >= left - eps && xb <= right + eps) candidates += tb to (GraphPoint(xb, bottom))
            val tt = (top - from.y) / dy
            val xt = from.x + tt * dx
            if (tt > eps && xt >= left - eps && xt <= right + eps) candidates += tt to (GraphPoint(xt, top))
        }
        return candidates.minBy { it.first }.second
    }

    private fun assertInside(container: CompoundNodeLayout, child: CompoundNodeLayout) {
        val eps = 0.001
        assertTrue(child.globalX >= container.globalX - eps, "${child.nodeId} should not extend left of ${container.nodeId}")
        assertTrue(child.globalY >= container.globalY - eps, "${child.nodeId} should not extend above ${container.nodeId}")
        assertTrue(
            child.globalX + child.width <= container.globalX + container.width + eps,
            "${child.nodeId} should not extend right of ${container.nodeId}"
        )
        assertTrue(
            child.globalY + child.height <= container.globalY + container.height + eps,
            "${child.nodeId} should not extend below ${container.nodeId}"
        )
    }
}
