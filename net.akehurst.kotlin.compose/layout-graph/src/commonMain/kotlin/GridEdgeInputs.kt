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

import net.akehurst.kotlin.compose.layout.graph.OrthogonalEdgeRouter.Rect
import kotlin.math.min

/**
 * Collects, from a finished node layout, the edges whose ends are on two different cells of one GRID (tessellated)
 * level, or on their ports, as [GridEdgeRouter] input. [childAreaInsetsOf] gives a container's child area insets
 * (left, top, right, bottom), or null.
 */
internal class GridEdgeInputs(
    private val nodeLayouts: Map<String, CompoundNodeLayout>,
    private val graphLayouts: Map<String, CompoundGraphLayout>,
    private val outlineById: Map<String, NodeOutline>,
    private val margin: Double,
    private val childAreaInsetsOf: (CompoundNodeLayout) -> List<Double>?
) {
    private val levels = mutableMapOf<String, GridEdgeRouter.Level>()
    private val ports = mutableMapOf<String, GridEdgeRouter.Port>()

    /** Every port of the layout, in id order. */
    val allPorts: List<GridEdgeRouter.Port>
        get() = nodeLayouts.values.filter { null != it.borderHostId && null != it.borderSide }.sortedBy { it.nodeId }.map { portOf(it) }

    /** The grid edges among [edges], with the end sides [sideRules] allow. */
    fun gridEdges(edges: List<RouterEdge>, sideRules: EdgeEndSideRules): List<GridEdgeRouter.Edge> = edges.mapNotNull { e ->
        val source = chainOf(e.sourceId)
        val target = chainOf(e.targetId)
        if (null == source || null == target || !isGridPair(source, target)) {
            null
        } else {
            val level = levelOf(source.last().ownerGraphId)
            GridEdgeRouter.Edge(
                e.id,
                level,
                endOf(level, source, sideRules.allowedSides(e.id, true), e.sourceEndLength),
                endOf(level, target, sideRules.allowedSides(e.id, false), e.targetEndLength)
            )
        }
    }

    private fun isGridPair(source: List<CompoundNodeLayout>, target: List<CompoundNodeLayout>): Boolean {
        val sourceCell = source.last()
        val targetCell = target.last()
        return sourceCell.nodeId != targetCell.nodeId &&
            sourceCell.ownerGraphId == targetCell.ownerGraphId &&
            (source + target).none { null != it.borderHostId && null == it.borderSide }
    }

    private fun endOf(level: GridEdgeRouter.Level, chain: List<CompoundNodeLayout>, sides: List<BorderSide>?, symbolLength: Double) = GridEdgeRouter.End(
        id = chain.first().nodeId,
        cell = level.cells.first { it.id == chain.last().nodeId },
        portChain = chain.dropLast(1).map { portOf(it) },
        allowedSides = if (1 == chain.size) sides else null,
        symbolLength = symbolLength
    )

    /** The end node, then the node its port (or port on a port) is on, down to the cell; null when that is not in a GRID level. */
    private fun chainOf(endId: String): List<CompoundNodeLayout>? {
        val chain = mutableListOf<CompoundNodeLayout>()
        var current = nodeLayouts[endId]
        while (null != current) {
            chain.add(current)
            val host = current.borderHostId ?: break
            current = nodeLayouts[host]
        }
        val complete = null != current
        return chain.takeIf { complete && TessellateChildLayout == graphLayouts[it.last().ownerGraphId]?.childLayout }
    }

    private fun levelOf(graphId: String): GridEdgeRouter.Level = levels.getOrPut(graphId) {
        val cells = nodeLayouts.values.filter { it.ownerGraphId == graphId && null == it.borderHostId }.sortedBy { it.nodeId }
            .map { GridEdgeRouter.Cell(it.nodeId, rectOf(it), outlineById[it.nodeId]) }
        GridEdgeRouter.Level(graphId, cells, regionOf(graphId, cells))
    }

    /**
     * Where a level's edges may run: the container's padding round its child area, but not its header (the top inset
     * beyond a padding as deep as the thinnest other one); round the root's cells, a margin.
     */
    private fun regionOf(graphId: String, cells: List<GridEdgeRouter.Cell>): Rect {
        val container = graphLayouts[graphId]?.containerNodeId?.let { nodeLayouts[it] }
        val insets = container?.let { childAreaInsetsOf(it) }
        return if (null == container || null == insets) {
            Rect(cells.minOf { it.rect.left }, cells.minOf { it.rect.top }, cells.maxOf { it.rect.right }, cells.maxOf { it.rect.bottom })
                .inflate(margin)
        } else {
            val box = rectOf(container)
            val childTop = box.top + insets[1]
            val padding = minOf(insets[0], insets[2], insets[OrthogonalEdgeRouter.BOTTOM_INSET])
            Rect(box.left, childTop - min(insets[1], padding), box.right, box.bottom)
        }
    }

    private fun portOf(n: CompoundNodeLayout) = ports.getOrPut(n.nodeId) {
        GridEdgeRouter.Port(n.nodeId, rectOf(n), n.borderHostId ?: n.nodeId, n.borderSide ?: BorderSide.TOP, outlineById[n.nodeId])
    }

    private fun rectOf(n: CompoundNodeLayout) = Rect(n.globalX, n.globalY, n.globalX + n.width, n.globalY + n.height)
}
