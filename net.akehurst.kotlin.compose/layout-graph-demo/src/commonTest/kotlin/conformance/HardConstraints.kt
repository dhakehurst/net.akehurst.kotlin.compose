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

import net.akehurst.kotlin.compose.layout.graph.BorderPlacement
import net.akehurst.kotlin.compose.layout.graph.BorderSide
import net.akehurst.kotlin.compose.layout.graph.EdgeRouting
import net.akehurst.kotlin.compose.layout.graph.GraphPoint
import net.akehurst.kotlin.compose.layout.graph.LayerDirection
import net.akehurst.kotlin.compose.layout.graph.NodeOutline
import net.akehurst.kotlin.compose.layout.graph.PaddingHint
import net.akehurst.kotlin.compose.layout.graph.PortLabelPlacement
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** One broken hard constraint in one layout. */
internal data class Violation(val constraint: String, val detail: String)

/**
 * The hard constraints H1-H15 of the formal spec (part 1, section 4; tests in part 3, section 3) as predicates on one
 * laid-out instance. Each returns the violations it finds, so a test can compare them with the known failures.
 * H16 and H17 are about the engine's behaviour, not one layout, and are tested separately.
 */
internal object HardConstraints {

    /** Ends of routes and ports may be this far from the outline they should be on (outlines can be curves). */
    private const val ON_OUTLINE = 0.5

    /** How many steps sample the edge of a port label facing its host (H7). */
    private const val LABEL_SAMPLES = 40

    /** Every constraint, by id. */
    val all: Map<String, (LayoutAnalysis) -> List<Violation>> = linkedMapOf(
        "H1" to ::h1Size,
        "H2" to ::h2Containment,
        "H3" to ::h3MinimumGap,
        "H4" to ::h4Collapsed,
        "H5" to ::h5PortOnBorder,
        "H6" to ::h6PortsApart,
        "H7" to ::h7PortLabel,
        "H8" to ::h8EndsOnOutlines,
        "H9" to ::h9Orthogonal,
        "H10" to ::h10AvoidUnrelatedNodes,
        "H11" to ::h11Confined,
        "H12" to ::h12Perpendicular,
        "H13" to ::h13EndsOnEdges,
        "H14" to ::h14SelfLoops,
        "H15" to ::h15Bus
    )

    private fun isOrthogonal(a: LayoutAnalysis) = EdgeRouting.DIRECT != a.state.routing

    private fun fmt(v: Double): String = ((v * 100.0).toLong() / 100.0).toString()

    /** H1: every node and port is at least its minimum size (hint, or the default when there is none). */
    fun h1Size(a: LayoutAnalysis): List<Violation> = a.result.nodeLayoutsById.keys.sorted().mapNotNull { id ->
        val (minW, minH) = if (a.isPort(id)) {
            val port = a.portsById.getValue(id)
            (port.widthHint ?: a.config.defaultPortWidth) to (port.heightHint ?: a.config.defaultPortHeight)
        } else {
            val node = a.modelNodesById.getValue(id)
            val swap = node.hintsFollowFlow && LayerDirection.LEFT_RIGHT == a.result.graphLayoutsById[a.levelOfNode.getValue(id)]?.childLayout?.layerDirection
            val w = (if (swap) node.heightHint else node.widthHint) ?: a.config.defaultNodeWidth
            val h = (if (swap) node.widthHint else node.heightHint) ?: a.config.defaultNodeHeight
            w to h
        }
        val box = a.box(id)
        if (minW - EPS > box.width || minH - EPS > box.height) {
            Violation("H1", "$id is ${fmt(box.width)} x ${fmt(box.height)}, smaller than ${fmt(minW)} x ${fmt(minH)}")
        } else {
            null
        }
    }

    /**
     * H2: each node of an expanded container, with the parts of its ports and labels that stick out, lies inside the
     * container's child area: the container's box less the default child-host insets (no measured metrics here) and
     * less its padding hint on each side (part 1, section 2.5).
     */
    fun h2Containment(a: LayoutAnalysis): List<Violation> {
        val metrics = a.config.defaultContainerChildHostMetrics
        return a.visibleLevelIds.filter { a.state.root.id != it }.flatMap { c ->
            val outer = a.box(c)
            val hint = a.modelNodesById[c]?.containerPaddingHint ?: PaddingHint()
            val area = Box(
                outer.left + metrics.originX + hint.left,
                outer.top + metrics.originY + hint.top,
                outer.right - metrics.insetRight - hint.right,
                outer.bottom - metrics.insetBottom - hint.bottom
            )
            a.nodesOfLevel(c).filter { !area.holds(a.extendedBox(it)) }.map { Violation("H2", "$it is not inside the child area of $c") }
        }
    }

    /** H3: nodes of one level are at least the router margin apart; in GRID levels they may touch but not overlap. */
    fun h3MinimumGap(a: LayoutAnalysis): List<Violation> {
        val gap = a.config.edgeRouter.margin
        return a.visibleLevelIds.flatMap { levelId ->
            val grid = LevelStyle.GRID == a.styleOf(levelId)
            val nodes = a.nodesOfLevel(levelId).sorted()
            pairs(nodes).mapNotNull { (u, v) ->
                val bu = a.extendedBox(u)
                val bv = a.extendedBox(v)
                val broken = if (grid) bu.interiorsMeet(bv) else gap - EPS > bu.distanceTo(bv)
                if (broken) Violation("H3", "$u and $v are ${fmt(bu.distanceTo(bv))} apart") else null
            }
        }
    }

    /**
     * H4 with the visible instance of formal spec part 1 (v1.5, section 2.4): nothing inside a collapsed container is
     * laid out, and exactly the visible edges are drawn, between their visible ends vis(x). An edge is visible when vis
     * of its ends differ or it is a self loop, unless it joins a port of a collapsed container (or a port on such a
     * port) to something hidden inside that container. An end on an edge h is h when h is visible, else the collapsed
     * container h disappeared into.
     */
    fun h4Collapsed(a: LayoutAnalysis): List<Violation> {
        val visible = VisibleInstance(a)
        val placed = a.result.nodeLayoutsById.keys.sorted().filter { visible.vis(it) != it }
            .map { Violation("H4", "$it is inside a collapsed container but laid out") }
        val edges = a.modelEdgesById.values.sortedBy { it.id }.mapNotNull { e ->
            val s = visible.visEnd(e.sourceId)
            val t = visible.visEnd(e.targetId)
            visibleEdgeProblem(e.id, visible.isVisible(e.sourceId, e.targetId, s, t), s, t, a.ends(e.id))
        }
        return placed + edges
    }

    private fun visibleEdgeProblem(e: String, visible: Boolean, s: String, t: String, drawn: Pair<String, String>?): Violation? = when {
        visible && null == drawn -> Violation("H4", "$e is visible but not drawn")
        !visible && null != drawn -> Violation("H4", "$e is drawn but should be hidden")
        visible && (s to t) != drawn -> Violation("H4", "$e is drawn between $drawn, not between $s and $t")
        else -> null
    }

    /** vis() and the visible edges of formal spec part 1, section 2.4, for one laid-out instance. */
    private class VisibleInstance(private val a: LayoutAnalysis) {
        private val collapsed = a.levelsById.values.filter { it.isCollapsed }.map { it.id }.toSet()
        private val visOfEdgeEnds = mutableMapOf<String, String>()

        /** The outermost collapsed container around node or port [id] (around its owner, for a port), or [id] when visible. */
        fun vis(id: String): String = a.ancestors(a.ownerOf(id)).lastOrNull { it in collapsed } ?: id

        /** vis of an end: of a node or port, or of an end on an edge, worked out in dependency order. */
        fun visEnd(id: String): String = if (a.isEdge(id)) visOfEdgeEnds.getOrPut(id) { visOfHost(id) } else vis(id)

        private fun visOfHost(h: String): String {
            val edge = a.modelEdgesById.getValue(h)
            val s = visEnd(edge.sourceId)
            val t = visEnd(edge.targetId)
            return when {
                isVisible(edge.sourceId, edge.targetId, s, t) -> h
                s == t -> s
                intoHidden(edge.sourceId, t) -> a.ownerOf(edge.sourceId)
                else -> a.ownerOf(edge.targetId)
            }
        }

        fun isVisible(source: String, target: String, s: String, t: String): Boolean =
            (s != t || source == target) && !intoHidden(source, t) && !intoHidden(target, s)

        private fun intoHidden(port: String, otherVis: String): Boolean = a.isPort(port) && a.ownerOf(port) in collapsed && otherVis == a.ownerOf(port)
    }

    /** The side line of [host] for [side]: its fixed coordinate, and the extent along it. */
    private fun sideLine(host: Box, side: BorderSide): Triple<Double, Double, Double> = when (side) {
        BorderSide.TOP -> Triple(host.top, host.left, host.right)
        BorderSide.BOTTOM -> Triple(host.bottom, host.left, host.right)
        BorderSide.LEFT -> Triple(host.left, host.top, host.bottom)
        BorderSide.RIGHT -> Triple(host.right, host.top, host.bottom)
    }

    private fun isHorizontal(side: BorderSide) = BorderSide.TOP == side || BorderSide.BOTTOM == side

    /** 1 when the outside of [side] is towards larger coordinates, else -1. */
    private fun outward(side: BorderSide) = if (BorderSide.BOTTOM == side || BorderSide.RIGHT == side) 1.0 else -1.0

    /** The near and far edge of [box] across [side]'s line, and its centre, in the coordinate across the line. */
    private fun across(box: Box, side: BorderSide): Triple<Double, Double, Double> =
        if (isHorizontal(side)) Triple(box.top, box.bottom, box.centre.y) else Triple(box.left, box.right, box.centre.x)

    /**
     * H5: a pinned port is on its pinned side, within the side's extent, and its centre (STRADDLE), its outer edge
     * (INSIDE) or its inner edge (OUTSIDE), at its middle, lies on its host's outline.
     */
    fun h5PortOnBorder(a: LayoutAnalysis): List<Violation> = a.visiblePortIds.flatMap { id ->
        val port = a.portsById.getValue(id)
        val side = a.result.nodeLayoutsById.getValue(id).borderSide ?: return@flatMap listOf(Violation("H5", "$id has no side"))
        val hostId = a.portHost.getValue(id)
        val host = a.box(hostId)
        val box = a.box(id)
        val problems = mutableListOf<String>()
        if (null != port.side && port.side != side) problems.add("is on $side, pinned to ${port.side}")
        val (_, from, to) = sideLine(host, side)
        val along = if (isHorizontal(side)) box.centre.x else box.centre.y
        if (from - ON_OUTLINE > along || to + ON_OUTLINE < along) problems.add("is beyond the end of its side")
        val (lo, hi, centre) = across(box, side)
        val out = outward(side)
        val position = when (port.placement) {
            BorderPlacement.STRADDLE -> centre
            BorderPlacement.INSIDE -> if (0.0 < out) hi else lo
            BorderPlacement.OUTSIDE -> if (0.0 < out) lo else hi
        }
        val point = if (isHorizontal(side)) GraphPoint(along, position) else GraphPoint(position, along)
        val d = distanceToOutline(outlineOf(a, hostId), host, point)
        if (ON_OUTLINE < d) problems.add("is ${fmt(d)} off its host's outline (${port.placement})")
        problems.map { Violation("H5", "$id $it") }
    }

    private fun outlineOf(a: LayoutAnalysis, id: String): NodeOutline = a.portsById[id]?.outline ?: a.modelNodesById.getValue(id).outline

    /** H6: the ports on one side of one host and their labels do not overlap. */
    fun h6PortsApart(a: LayoutAnalysis): List<Violation> {
        val groups = a.visiblePortIds.groupBy { a.portHost.getValue(it) to a.result.nodeLayoutsById.getValue(it).borderSide }
        return groups.values.flatMap { ports ->
            val boxes = ports.flatMap { p -> listOfNotNull("$p" to a.box(p), a.portLabelBoxes[p]?.let { "label of $p" to it }) }
            pairs(boxes).filter { (x, y) -> x.second.interiorsMeet(y.second) }.map { (x, y) -> Violation("H6", "${x.first} overlaps ${y.first}") }
        }
    }

    /**
     * H7: each port label touches its host's outline beside its port: the label's edge facing the host's border (its
     * inner edge when OUTSIDE, its outer edge when INSIDE) comes within 0.5 dp of the outline, and the label's extent
     * along the side overlaps or touches the port's.
     */
    fun h7PortLabel(a: LayoutAnalysis): List<Violation> = a.portLabelBoxes.keys.sorted().filter { it in a.result.nodeLayoutsById }.mapNotNull { id ->
        val port = a.portsById.getValue(id)
        val side = a.result.nodeLayoutsById.getValue(id).borderSide ?: return@mapNotNull null
        val hostId = a.portHost.getValue(id)
        val label = a.portLabelBoxes.getValue(id)
        val (lo, hi, _) = across(label, side)
        val outside = PortLabelPlacement.OUTSIDE == port.labelPlacement
        val facing = if ((0.0 < outward(side)) == outside) lo else hi
        val edge = if (isHorizontal(side)) {
            Segment(GraphPoint(label.left, facing), GraphPoint(label.right, facing))
        } else {
            Segment(GraphPoint(facing, label.top), GraphPoint(facing, label.bottom))
        }
        val d = (0..LABEL_SAMPLES).minOf { i ->
            val t = i.toDouble() / LABEL_SAMPLES
            val p = GraphPoint(edge.a.x + t * (edge.b.x - edge.a.x), edge.a.y + t * (edge.b.y - edge.a.y))
            distanceToOutline(outlineOf(a, hostId), a.box(hostId), p)
        }
        val portBox = a.box(id)
        val (labelFrom, labelTo) = if (isHorizontal(side)) label.left to label.right else label.top to label.bottom
        val (portFrom, portTo) = if (isHorizontal(side)) portBox.left to portBox.right else portBox.top to portBox.bottom
        val besideGap = a.config.edgeRouter.margin + ON_OUTLINE
        val beside = labelFrom <= portTo + besideGap && portFrom <= labelTo + besideGap
        when {
            ON_OUTLINE < d -> Violation("H7", "label of $id is ${fmt(d)} from its host's outline")
            !beside -> Violation("H7", "label of $id is not beside its port")
            else -> null
        }
    }

    /** H8: the first and last points of a route are on the outline of their end (ends on edges: H13). */
    fun h8EndsOnOutlines(a: LayoutAnalysis): List<Violation> = a.routedEdgeIds.flatMap { e ->
        val (s, t) = a.ends(e) ?: return@flatMap emptyList()
        val route = a.route(e)
        listOf(s to route.first(), t to route.last()).filter { (end, _) -> !a.isEdge(end) }.mapNotNull { (end, p) ->
            val d = distanceToOutline(outlineOf(a, end), a.box(end), p)
            if (ON_OUTLINE < d) Violation("H8", "$e ends ${fmt(d)} from the outline of $end") else null
        }
    }

    /** H9: RECTILINEAR and BUS routes are horizontal and vertical segments only. */
    fun h9Orthogonal(a: LayoutAnalysis): List<Violation> = if (!isOrthogonal(a)) {
        emptyList()
    } else {
        a.routedEdgeIds.flatMap { e ->
            segmentsOf(a.route(e)).filter { !it.isHorizontal && !it.isVertical }.map { Violation("H9", "$e has a slanted segment $it") }
        }
    }

    /**
     * H10: RECTILINEAR and BUS routes keep at least half the router margin from their obstacles; not within half the
     * margin of a border that a GRID cell shares with a touching cell (part 1 v1.11, [GridBorders]); for routes along the
     * grid lines, ports and port labels of the level's cells are only not to be passed through (part 1 v1.13).
     */
    fun h10AvoidUnrelatedNodes(a: LayoutAnalysis): List<Violation> {
        if (!isOrthogonal(a)) return emptyList()
        val half = a.config.edgeRouter.margin / 2.0
        val grid = GridBorders(a)
        return a.routedEdgeIds.flatMap { e ->
            val segments = segmentsOf(a.route(e))
            // Between two cells of one GRID level (part 1 v1.12): touching cells are not counted for routes inside
            // them, and no cell of the level is counted for routes along the grid lines.
            val gridEdge = grid.gridEdge(e)
            val notCounted = when {
                null == gridEdge -> emptySet()
                gridEdge.touching -> setOf(gridEdge.sourceCell, gridEdge.targetCell)
                else -> grid.cellsOf(gridEdge.levelId).toSet()
            }
            // Along the grid lines (part 1 v1.13), ports and port labels of the level's cells may be passed closer
            // than half the margin, but not through.
            val touchOnly = if (null == gridEdge || gridEdge.touching) emptySet() else notCounted
            val ports = a.obstaclePorts(e).map { Triple(it, it, a.box(it)) } + a.portLabelBoxes.map { (p, b) -> Triple("label of $p", p, b) }
            val (passOnly, kept) = ports.partition { (_, port, _) -> cellOfPort(a, port) in touchOnly }
            val obstacles = a.obstacleNodes(e).filter { it !in notCounted }.map { it to a.box(it) } + kept.map { (name, _, box) -> name to box }
            obstacles.mapNotNull { (name, box) ->
                val d = segments.flatMap { grid.outsideBands(it, name, half) }.minOfOrNull { distance(it, box) } ?: return@mapNotNull null
                if (half - EPS > d) Violation("H10", "$e is ${fmt(d)} from $name") else null
            } + passOnly.mapNotNull { (name, _, box) ->
                if (segments.any { meetsInterior(it, box) }) Violation("H10", "$e runs through $name") else null
            }
        }
    }

    /** The node that port [port] (or a port on a port) is on. */
    private fun cellOfPort(a: LayoutAnalysis, port: String): String {
        var current = port
        while (a.isPort(current)) current = a.portHost.getValue(current)
        return current
    }

    /** H11: an edge with both ends inside a container stays inside it. */
    fun h11Confined(a: LayoutAnalysis): List<Violation> = a.routedEdgeIds.flatMap { e ->
        val (s, t) = a.ends(e) ?: return@flatMap emptyList()
        val sn = a.endNode(s)
        val tn = a.endNode(t)
        if (null == sn || null == tn) return@flatMap emptyList()
        val common = a.ancestors(sn).filter { it in a.ancestors(tn) }
        common.filter { c -> !a.box(c).holds(Box.around(a.route(e))) }.map { Violation("H11", "$e leaves container $it") }
    }

    /**
     * H12: for RECTILINEAR and BUS, an end at a port leaves along the port's side normal, outwards, or inwards when the
     * other end itself is the port's owner or inside it; an end at a node that limits its sides leaves through an allowed side,
     * except self loops, edges between a node and something inside it, and edges to the node's own ports; and except
     * where a GRID cell's side is shared with a touching cell ([gridExempt]).
     */
    fun h12Perpendicular(a: LayoutAnalysis): List<Violation> {
        if (!isOrthogonal(a)) return emptyList()
        val grid = GridBorders(a)
        return a.routedEdgeIds.flatMap { e ->
            val (s, t) = a.ends(e) ?: return@flatMap emptyList()
            val route = withoutCollinearPoints(a.route(e))
            if (2 > route.size) return@flatMap emptyList()
            val last = route.size - 1
            val gridEdge = grid.gridEdge(e)
            if (null != gridEdge && gridEdge.touching) {
                return@flatMap listOfNotNull(
                    inwardProblem(a, e, s, gridEdge.sourceCell, route[0], route[1], isSource = true),
                    inwardProblem(a, e, t, gridEdge.targetCell, route[last], route[last - 1], isSource = false)
                ) + insideCellsProblems(a, e, gridEdge, route)
            }
            listOfNotNull(
                endProblem(a, e, s, t, route[0], route[1], isSource = true)?.takeUnless { gridExempt(a, grid, s, route[0], isSource = true) },
                endProblem(a, e, t, s, route[last], route[last - 1], isSource = false)?.takeUnless { gridExempt(a, grid, t, route[last], isSource = false) }
            ) + if (null != gridEdge) throughCellProblems(a, e, gridEdge, grid.cellsOf(gridEdge.levelId), route) else emptyList()
        }
    }

    /**
     * H12, edge between touching GRID cells (part 1 v1.12): the end leaves inwards, into its own [cell]. An end on a
     * port leaves along the port's side normal, in the direction that points into the cell; an end on the cell itself
     * goes into it (half the router margin along its first segment, the route is inside the cell's outline), through
     * an allowed side when it limits its sides.
     */
    private fun inwardProblem(a: LayoutAnalysis, e: String, end: String, cell: String, p: GraphPoint, next: GraphPoint, isSource: Boolean): Violation? =
        if (a.isPort(end)) {
            portInwardProblem(a, e, end, cell, p, next)
        } else {
            nodeInwardProblem(a, e, end, p, next) ?: allowedSideProblem(a, e, end, p, next, isSource)
        }

    /** A port end leaves along the port's side normal, in the direction that points into its [cell]. */
    private fun portInwardProblem(a: LayoutAnalysis, e: String, end: String, cell: String, p: GraphPoint, next: GraphPoint): Violation? {
        val side = a.result.nodeLayoutsById.getValue(end).borderSide
        val port = a.box(end).centre
        val centre = a.box(cell).centre
        return when {
            null == side -> Violation("H12", "$e: port $end has no side")
            leaves(side, p, next, 0.0 > (if (isHorizontal(side)) centre.y - port.y else centre.x - port.x) * outward(side)) -> null
            else -> Violation("H12", "$e does not leave $end along its $side side normal into $cell")
        }
    }

    /** A node end goes into the node: half the router margin along its first segment is inside its box and outline. */
    private fun nodeInwardProblem(a: LayoutAnalysis, e: String, end: String, p: GraphPoint, next: GraphPoint): Violation? {
        val length = hypot(next.x - p.x, next.y - p.y)
        val step = min(length, a.config.edgeRouter.margin / 2.0)
        val q = if (EPS > length) p else GraphPoint(p.x + (next.x - p.x) / length * step, p.y + (next.y - p.y) / length * step)
        val box = a.box(end)
        val inBox = q.x > box.left + EPS && q.x < box.right - EPS && q.y > box.top + EPS && q.y < box.bottom - EPS
        return when {
            EPS > length -> Violation("H12", "$e has an empty end segment at $end")
            inBox && insideOutline(outlineOf(a, end), box, q) -> null
            else -> Violation("H12", "$e does not leave $end inwards")
        }
    }

    /** A node end that limits its sides comes in through one of them: the side whose outward normal is against the first segment. */
    private fun allowedSideProblem(a: LayoutAnalysis, e: String, end: String, p: GraphPoint, next: GraphPoint, isSource: Boolean): Violation? {
        val node = a.modelNodesById.getValue(end)
        val allowed = if (isSource) node.outgoingSides else node.incomingSides
        val direction = a.result.graphLayoutsById[a.levelOfNode.getValue(end)]?.childLayout?.layerDirection ?: LayerDirection.TOP_DOWN
        val through = when {
            EPS > abs(next.x - p.x) -> if (next.y > p.y) BorderSide.TOP else BorderSide.BOTTOM
            else -> if (next.x > p.x) BorderSide.LEFT else BorderSide.RIGHT
        }
        return if (null == allowed || allowed.any { it.toBorderSide(direction) == through }) {
            null
        } else {
            Violation("H12", "$e does not leave $end inwards through a side in $allowed")
        }
    }

    /** H12, edge between touching GRID cells (part 1 v1.12): the route stays inside the two cells' boxes. */
    private fun insideCellsProblems(a: LayoutAnalysis, e: String, g: GridBorders.GridEdge, route: List<GraphPoint>): List<Violation> {
        val u = a.box(g.sourceCell)
        val v = a.box(g.targetCell)
        return segmentsOf(route).filter { s ->
            val inside = listOf(u, v).mapNotNull { b -> clippedRange(s, b.left - EPS, b.top - EPS, b.right + EPS, b.bottom + EPS) }.sortedBy { it.first }
            var reached = 0.0
            inside.forEach { (from, to) -> if (from <= reached + EPS) reached = max(reached, to) }
            1.0 - EPS > reached && EPS < s.length
        }.map { Violation("H12", "$e leaves cells ${g.sourceCell} and ${g.targetCell} at $it") }
    }

    /**
     * H12, edge between GRID cells that do not touch (part 1 v1.12): outside its end cells the route meets no cell's
     * interior (it runs on the cell borders and in the free space). An end cell is left alone for its own end segment.
     */
    private fun throughCellProblems(a: LayoutAnalysis, e: String, g: GridBorders.GridEdge, cells: List<String>, route: List<GraphPoint>): List<Violation> {
        val segments = segmentsOf(route)
        return cells.mapNotNull { cell ->
            val box = a.box(cell)
            val checked = when (cell) {
                g.sourceCell -> segments.drop(1)
                g.targetCell -> segments.dropLast(1)
                else -> segments
            }
            if (checked.any { meetsInterior(it, box) }) Violation("H12", "$e runs through cell $cell") else null
        }
    }

    /**
     * H12 GRID exemption (part 1 v1.11): an end on a GRID cell (or on a port of one, or a port on such a port) at [p]
     * is not held to the side it should leave through where that side is shared with a touching cell there. For a port
     * that is the port's own side, when it points the same way as the cell side its port chain sits on; for a side
     * restriction, only when every allowed side is shared along its whole length ([GridBorders.isWhollyShared]).
     */
    private fun gridExempt(a: LayoutAnalysis, grid: GridBorders, end: String, p: GraphPoint, isSource: Boolean): Boolean {
        val cell = if (a.isEdge(end)) null else grid.cellOf(end)
        return when {
            null == cell -> false
            a.isPort(end) -> {
                // The cell side that the port chain sits on, and the side the end itself leaves through.
                var outer = end
                while (cell != a.portHost.getValue(outer)) outer = a.portHost.getValue(outer)
                val side = a.result.nodeLayoutsById.getValue(end).borderSide
                null != side && side == a.result.nodeLayoutsById.getValue(outer).borderSide && grid.isSharedAt(cell, side, p)
            }
            else -> {
                val node = a.modelNodesById.getValue(end)
                val direction = a.result.graphLayoutsById[a.levelOfNode.getValue(end)]?.childLayout?.layerDirection ?: LayerDirection.TOP_DOWN
                val sides = (if (isSource) node.outgoingSides else node.incomingSides).orEmpty().map { it.toBorderSide(direction) }
                sides.isNotEmpty() && sides.all { grid.isWhollyShared(cell, it) }
            }
        }
    }

    private fun endProblem(a: LayoutAnalysis, e: String, end: String, other: String, p: GraphPoint, next: GraphPoint, isSource: Boolean): Violation? = when {
        a.isEdge(end) -> null
        a.isPort(end) -> portEndProblem(a, e, end, other, p, next)
        isUnrestricted(a, end, other) -> null
        else -> restrictedEndProblem(a, e, end, p, next, isSource)
    }

    /**
     * Ends that side restrictions do not apply to (spec section 7.7, part 1 v1.6 H12): a self loop, an edge between a
     * node and something inside it, and an edge to one of the node's own ports.
     */
    private fun isUnrestricted(a: LayoutAnalysis, end: String, other: String): Boolean {
        val otherNode = a.endNode(other) ?: return false
        return end == otherNode || end in a.ancestors(otherNode) || otherNode in a.ancestors(end)
    }

    private fun portEndProblem(a: LayoutAnalysis, e: String, end: String, other: String, p: GraphPoint, next: GraphPoint): Violation? {
        val side = a.result.nodeLayoutsById.getValue(end).borderSide ?: return Violation("H12", "$e: port $end has no side")
        // The port's direct host: its node, or for a port on a port the host port (part 1 v1.8).
        val host = a.portHost.getValue(end)
        val otherNode = a.endNode(other)
        // Inwards only when the other end is inside a node host (a node in it, or a port of such a node). The node host
        // itself, another port of the same host, the port itself for a self loop, and anything from a port on a port
        // (nothing is inside a port) are not: those leave outwards (part 1 v1.7, v1.8, v1.9, v1.10).
        val inwards = !a.isPort(host) && null != otherNode && host in a.ancestors(otherNode)
        // The end on a host port of an edge from a port on it is part of a port loop, checked by H14 (part 1 v1.10).
        val portLoopOwner = end == a.portHost[other]
        return if (portLoopOwner || leaves(side, p, next, inwards)) null else Violation("H12", "$e does not leave $end at a right angle to its $side side")
    }

    /** An end at a node that limits its sides leaves through one of the allowed sides ([leavesThrough]) (part 1 v1.6). */
    private fun restrictedEndProblem(a: LayoutAnalysis, e: String, end: String, p: GraphPoint, next: GraphPoint, isSource: Boolean): Violation? {
        val node = a.modelNodesById.getValue(end)
        val allowed = (if (isSource) node.outgoingSides else node.incomingSides) ?: return null
        val direction = a.result.graphLayoutsById[a.levelOfNode.getValue(end)]?.childLayout?.layerDirection ?: LayerDirection.TOP_DOWN
        val sides = allowed.map { it.toBorderSide(direction) }
        return if (sides.any { leavesThrough(a, end, it, p, next) }) null else Violation("H12", "$e does not leave $end through a side in $allowed")
    }

    /** Whether the segment from [p] to [next] runs along [side]'s normal, outwards (or inwards when [inwards]). */
    private fun leaves(side: BorderSide, p: GraphPoint, next: GraphPoint, inwards: Boolean): Boolean {
        val dx = next.x - p.x
        val dy = next.y - p.y
        val alongNormal = if (isHorizontal(side)) EPS > abs(dx) else EPS > abs(dy)
        val sign = (if (isHorizontal(side)) dy else dx) * outward(side) * (if (inwards) -1.0 else 1.0)
        return alongNormal && 0.0 < sign
    }

    /**
     * Whether a route that starts at [p] on the outline of node [nodeId] and runs on to [next] leaves the node through
     * [side]: the segment follows the side's outward normal, and half the router margin along it the route is outside
     * the node, not inside it or along its border. On a curved or polygon outline a point can be on two sides.
     */
    private fun leavesThrough(a: LayoutAnalysis, nodeId: String, side: BorderSide, p: GraphPoint, next: GraphPoint): Boolean {
        if (!leaves(side, p, next, inwards = false)) return false
        val step = min(hypot(next.x - p.x, next.y - p.y), a.config.edgeRouter.margin / 2.0)
        val q = if (isHorizontal(side)) GraphPoint(p.x, p.y + outward(side) * step) else GraphPoint(p.x + outward(side) * step, p.y)
        val outline = outlineOf(a, nodeId)
        val box = a.box(nodeId)
        return !insideOutline(outline, box, q) && ON_OUTLINE < distanceToOutline(outline, box, q)
    }

    /** H13: an end on an edge is the point at its fraction of the host edge's route length. */
    fun h13EndsOnEdges(a: LayoutAnalysis): List<Violation> = a.routedEdgeIds.flatMap { e ->
        val model = a.modelEdgesById.getValue(e)
        val route = a.route(e)
        listOf(Triple(model.sourceId, model.sourceAlong, route.first()), Triple(model.targetId, model.targetAlong, route.last()))
            .filter { (end, _, _) -> a.isEdge(end) && end in a.result.edgeRoutesByEdgeId }
            .mapNotNull { (end, along, p) ->
                val expected = pointAlong(a.route(end), along)
                val d = hypot(p.x - expected.x, p.y - expected.y)
                if (ON_OUTLINE < d) Violation("H13", "$e ends ${fmt(d)} from its point on $end") else null
            }
    }

    /**
     * H14: a self loop is three segments out of one side of its node and back, outside the node; the loops on one side
     * of a node are at least the edge spacing apart. Which side the loop uses (the rule of spec section 7.3) is not
     * tested here. An edge between a port and its own owner (its node, or for a port on a port its host port) is drawn
     * like a self loop too (part 1 v1.9, v1.10), and is spaced from the owner's other loops in the same way.
     */
    fun h14SelfLoops(a: LayoutAnalysis): List<Violation> {
        val loops = a.routedEdgeIds.filter { e -> a.ends(e)?.let { (s, t) -> s == t && !a.isEdge(s) } ?: false }
        val shapes = loops.associateWith { withoutCollinearPoints(a.route(it)) }
        val shapeProblems = loops.filter { e -> !isLoopShape(a, a.ends(e)!!.first, shapes.getValue(e)) }
            .map { e -> Violation("H14", "$e is not a three-segment loop out of one side of its node") }
        val loopsByNode = loops.map { e -> Triple(e, a.ends(e)!!.first, shapes.getValue(e)) } + portLoops(a)
        val nesting = loopsByNode.groupBy { it.second }.values.flatMap { group -> loopSpacingProblems(a, group) }
        return shapeProblems + nesting + portLoopProblems(a)
    }

    /**
     * H14 spacing: two loops of one node (self loops and loops from its ports back into it) whose middle segments run
     * side by side are at least the edge spacing apart. Each loop is (edge, node, route without collinear points).
     */
    private fun loopSpacingProblems(a: LayoutAnalysis, group: List<Triple<String, String, List<GraphPoint>>>): List<Violation> {
        val spacing = a.config.edgeRouter.edgeSpacing
        return pairs(group.filter { 4 == it.third.size }).mapNotNull { (x, y) ->
            val mx = Segment(x.third[1], x.third[2])
            val my = Segment(y.third[1], y.third[2])
            val parallel = (mx.isHorizontal && my.isHorizontal) || (mx.isVertical && my.isVertical)
            if (parallel && EPS < overlapAlong(mx, my) && spacing - EPS > distanceAcross(mx, my)) {
                Violation("H14", "loops ${x.first} and ${y.first} are ${fmt(distanceAcross(mx, my))} apart")
            } else {
                null
            }
        }
    }

    /**
     * The edges between a port and its own owner, its direct host node or host port (part 1 v1.9, v1.10), as (edge,
     * owner, route from the port).
     */
    private fun portLoops(a: LayoutAnalysis): List<Triple<String, String, List<GraphPoint>>> = a.routedEdgeIds.mapNotNull { e ->
        val (s, t) = a.ends(e) ?: return@mapNotNull null
        val portAtSource = a.isPort(s) && t == a.portHost[s]
        val portAtTarget = a.isPort(t) && s == a.portHost[t]
        if (!portAtSource && !portAtTarget) return@mapNotNull null
        val route = withoutCollinearPoints(a.route(e)).let { if (portAtSource) it else it.reversed() }
        Triple(e, if (portAtSource) t else s, route)
    }

    /**
     * H14 for an edge between a port and its own owner (part 1 v1.9, v1.10): drawn like a self loop, three segments out
     * of the port along its side's normal and back into the owner through that side, with its two corners outside the
     * owner. That it comes back beside the port is not tested here.
     */
    private fun portLoopProblems(a: LayoutAnalysis): List<Violation> = portLoops(a).mapNotNull { (e, owner, route) ->
        val (s, t) = a.ends(e)!!
        val port = if (owner == t) s else t
        if (isPortLoopShape(a, port, owner, route)) null else Violation("H14", "$e is not a loop from port $port back into $owner")
    }

    private fun isPortLoopShape(a: LayoutAnalysis, port: String, owner: String, route: List<GraphPoint>): Boolean {
        val side = a.result.nodeLayoutsById.getValue(port).borderSide
        val box = a.box(owner)
        fun outside() = listOf(route[1], route[2]).none { box.left + EPS < it.x && it.x < box.right - EPS && box.top + EPS < it.y && it.y < box.bottom - EPS }
        return null != side && 4 == route.size && leaves(side, route[0], route[1], inwards = false) &&
            leavesThrough(a, owner, side, route[3], route[2]) && outside()
    }

    /**
     * Whether [route] is a self loop of the node in [box]: three segments, the first leaving one side outwards and the
     * last coming back into the same side, the middle one along it, with its two corners outside the node.
     */
    private fun isLoopShape(a: LayoutAnalysis, nodeId: String, route: List<GraphPoint>): Boolean {
        val box = a.box(nodeId)
        if (4 != route.size) return false
        val (first, middle, last) = segmentsOf(route)
        val acrossThenAlong = (first.isHorizontal && middle.isVertical && last.isHorizontal) || (first.isVertical && middle.isHorizontal && last.isVertical)
        val oneSide = BorderSide.entries.any { side ->
            leavesThrough(a, nodeId, side, route[0], route[1]) && leavesThrough(a, nodeId, side, route[3], route[2])
        }
        val outside = listOf(route[1], route[2]).none { box.left + EPS < it.x && it.x < box.right - EPS && box.top + EPS < it.y && it.y < box.bottom - EPS }
        return acrossThenAlong && oneSide && outside
    }

    /**
     * H15: each edge is on at most one bus; the edges of a bus each end at the bus's node, share its group and their
     * symbol there, and leave the node through the bus's side.
     */
    fun h15Bus(a: LayoutAnalysis): List<Violation> {
        val counts = a.result.edgeBuses.flatMap { it.edgeIds }.groupingBy { it }.eachCount()
        val twice = counts.filter { 1 < it.value }.keys.sorted().map { Violation("H15", "$it is on ${counts.getValue(it)} buses") }
        val perBus = a.result.edgeBuses.flatMap { bus ->
            val members = bus.edgeIds.map { e -> e to busEnd(a, e, bus.nodeId) }
            val notAtNode = members.filter { null == it.second }.map { Violation("H15", "${it.first} is on the bus at ${bus.nodeId} but does not end there") }
            val atNode = members.mapNotNull { (e, atSource) -> atSource?.let { e to it } }
            val keys = atNode.map { (e, atSource) ->
                val content = a.state.edgeContentById[e]
                a.modelEdgesById.getValue(e).busGroup to (if (atSource) content?.startSymbol else content?.endSymbol)
            }.toSet()
            val mixed = if (1 < keys.size) listOf(Violation("H15", "bus at ${bus.nodeId} ${bus.side} mixes groups or symbols: ${bus.edgeIds}")) else emptyList()
            val wrongSide = atNode.filter { (e, atSource) -> !leavesThrough(a, e, atSource, bus.nodeId, bus.side) }
                .map { (e, _) -> Violation("H15", "$e does not leave ${bus.nodeId} through the bus side ${bus.side}") }
            notAtNode + mixed + wrongSide
        }
        return twice + perBus
    }

    /** Whether edge [e] ends at [nodeId] at its source (true) or target (false), or null when neither end is there. */
    private fun busEnd(a: LayoutAnalysis, e: String, nodeId: String): Boolean? {
        val (s, t) = a.ends(e) ?: return null
        return when (nodeId) {
            a.endNode(s) -> true
            a.endNode(t) -> false
            else -> null
        }
    }

    private fun leavesThrough(a: LayoutAnalysis, e: String, atSource: Boolean, nodeId: String, side: BorderSide): Boolean {
        val route = withoutCollinearPoints(a.route(e)).let { if (atSource) it else it.reversed() }
        return 2 <= route.size && leavesThrough(a, nodeId, side, route[0], route[1])
    }

    private fun <T> pairs(list: List<T>): List<Pair<T, T>> = list.indices.flatMap { i -> (i + 1 until list.size).map { j -> list[i] to list[j] } }
}
