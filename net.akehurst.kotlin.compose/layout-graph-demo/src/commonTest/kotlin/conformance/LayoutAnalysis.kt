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

import net.akehurst.kotlin.compose.layout.graph.CompoundLayoutConfig
import net.akehurst.kotlin.compose.layout.graph.CompoundLayoutResult
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundEdge
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraph
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraphState
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundNode
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundPort
import net.akehurst.kotlin.compose.layout.graph.GraphPoint
import net.akehurst.kotlin.compose.layout.graph.LayerDirection
import net.akehurst.kotlin.compose.layout.graph.SugiyamaChildLayout
import net.akehurst.kotlin.compose.layout.graph.TessellateChildLayout
import net.akehurst.kotlin.compose.layout.graph.TreeChildLayout

/** The kind of layout of a graph level, as formal spec part 1, section 2.5 names them. */
internal enum class LevelStyle { LAYERED, TREE, GRID, OTHER }

/**
 * One laid-out instance, read the way the formal spec reads it: levels, containment, ports, obstacles and layers.
 * Built from the input [state] and the engine's [result]; everything is in the global coordinates of the result.
 */
internal class LayoutAnalysis(
    val state: GraphLayoutCompoundGraphState,
    val result: CompoundLayoutResult,
    val config: CompoundLayoutConfig = CompoundLayoutConfig()
) {
    /** Every model node, by id. */
    val modelNodesById: Map<String, GraphLayoutCompoundNode>

    /** Every model edge, by id. */
    val modelEdgesById: Map<String, GraphLayoutCompoundEdge>

    /** Every model graph level, by id. */
    val levelsById: Map<String, GraphLayoutCompoundGraph>

    /** The level each node is in, by node id. */
    val levelOfNode: Map<String, String>

    /** The level each level is in (for the root, null). */
    val parentLevel: Map<String, String?>

    /** Every port, by id. */
    val portsById: Map<String, GraphLayoutCompoundPort>

    /** The node or port each port sits on. */
    val portHost: Map<String, String>

    init {
        val nodes = LinkedHashMap<String, GraphLayoutCompoundNode>()
        val edges = LinkedHashMap<String, GraphLayoutCompoundEdge>()
        val levels = LinkedHashMap<String, GraphLayoutCompoundGraph>()
        val nodeLevel = mutableMapOf<String, String>()
        val parents = mutableMapOf<String, String?>()
        val ports = mutableMapOf<String, GraphLayoutCompoundPort>()
        val hosts = mutableMapOf<String, String>()
        fun addPorts(hostId: String, list: List<GraphLayoutCompoundPort>) {
            list.forEach { port ->
                ports[port.id] = port
                hosts[port.id] = hostId
                addPorts(port.id, port.ports)
            }
        }
        fun walk(level: GraphLayoutCompoundGraph, parent: String?) {
            levels[level.id] = level
            parents[level.id] = parent
            level.nodes.values.forEach { node ->
                nodes[node.id] = node
                nodeLevel[node.id] = level.id
                addPorts(node.id, node.ports)
            }
            edges.putAll(level.edges)
            level.children.values.forEach { walk(it, level.id) }
        }
        walk(state.root, null)
        modelNodesById = nodes
        modelEdgesById = edges
        levelsById = levels
        levelOfNode = nodeLevel
        parentLevel = parents
        portsById = ports
        portHost = hosts
    }

    /** The node a port is on, through any ports between them; a node is its own owner. */
    fun ownerOf(id: String): String {
        var current = id
        while (current in portHost) current = portHost.getValue(current)
        return current
    }

    /** Whether [id] names a port. */
    fun isPort(id: String): Boolean = id in portsById

    /** Whether [id] names an edge (an end of an edge on an edge). */
    fun isEdge(id: String): Boolean = id !in modelNodesById && id !in portsById && id in modelEdgesById

    /** The visible nodes (not ports), sorted by id. */
    val visibleNodeIds: List<String> by lazy { result.nodeLayoutsById.keys.filter { !isPort(it) }.sorted() }

    /** The visible ports, sorted by id. */
    val visiblePortIds: List<String> by lazy { result.nodeLayoutsById.keys.filter { isPort(it) }.sorted() }

    /** The rectangle of a visible node or port. */
    fun box(id: String): Box {
        val n = result.nodeLayoutsById.getValue(id)
        return Box.of(n.globalX, n.globalY, n.width, n.height)
    }

    /**
     * The rectangle of a visible node together with the parts of its ports and their labels that stick out of it
     * (formal spec part 1, H3).
     */
    fun extendedBox(nodeId: String): Box {
        var b = box(nodeId)
        visiblePortIds.filter { nodeId == ownerOf(it) }.forEach { portId ->
            b = b.union(box(portId))
            result.portLabelBoundsById[portId]?.let { b = b.union(Box(it.left, it.top, it.right, it.bottom)) }
        }
        return b
    }

    /** The bounds of every port label. */
    val portLabelBoxes: Map<String, Box> by lazy {
        result.portLabelBoundsById.mapValues { (_, r) -> Box(r.left, r.top, r.right, r.bottom) }
    }

    /** The containers around node [nodeId], innermost first. */
    fun ancestors(nodeId: String): List<String> {
        val list = mutableListOf<String>()
        var level = levelOfNode[nodeId]
        while (null != level && state.root.id != level) {
            list.add(level)
            level = levelOfNode[level]
        }
        return list
    }

    /** The levels from [levelId] up to the root, [levelId] first. */
    fun levelChain(levelId: String): List<String> {
        val list = mutableListOf<String>()
        var level: String? = levelId
        while (null != level) {
            list.add(level)
            level = parentLevel[level]
        }
        return list
    }

    /** How the visible level [levelId] was laid out; null when it is not visible. */
    fun styleOf(levelId: String): LevelStyle? = when (result.graphLayoutsById[levelId]?.childLayout) {
        null -> null
        is SugiyamaChildLayout -> LevelStyle.LAYERED
        is TreeChildLayout -> LevelStyle.TREE
        is TessellateChildLayout -> LevelStyle.GRID
        else -> LevelStyle.OTHER
    }

    /** The direction of the visible LAYERED level [levelId]. */
    fun directionOf(levelId: String): LayerDirection = result.graphLayoutsById.getValue(levelId).childLayout.layerDirection

    /** The visible nodes (not ports) of level [levelId], in model order. */
    fun nodesOfLevel(levelId: String): List<String> = levelsById[levelId]?.nodes?.keys?.filter { it in result.nodeLayoutsById }.orEmpty()

    /** The edges that are drawn, sorted by id. */
    val routedEdgeIds: List<String> by lazy { result.edgeRoutesByEdgeId.keys.sorted() }

    /** The route of a drawn edge. */
    fun route(edgeId: String): List<GraphPoint> = result.edgeRoutesByEdgeId.getValue(edgeId)

    /** The visible ends of a drawn edge (nodes, ports, or edges for an end on an edge). */
    fun ends(edgeId: String): Pair<String, String>? = result.edgeEndpointsByEdgeId[edgeId]

    /** The node at a visible end: the end itself, or its owner for a port; null for an end on an edge. */
    fun endNode(endId: String): String? = when {
        isEdge(endId) -> null
        else -> ownerOf(endId)
    }

    /** The indices of the buses each edge is on. */
    private val busesByEdge: Map<String, Set<Int>> by lazy {
        val map = mutableMapOf<String, MutableSet<Int>>()
        result.edgeBuses.forEachIndexed { i, bus -> bus.edgeIds.forEach { map.getOrPut(it) { mutableSetOf() }.add(i) } }
        map
    }

    /** Whether edges [a] and [b] share a bus. */
    fun shareBus(a: String, b: String): Boolean = busesByEdge[a].orEmpty().any { it in busesByEdge[b].orEmpty() }

    /**
     * The nodes edge [edgeId] must keep clear of (formal spec part 1, section 3, obs(e)): every visible node that is
     * neither an end, nor around an end, nor inside an end.
     */
    fun obstacleNodes(edgeId: String): List<String> {
        val (s, t) = ends(edgeId) ?: return emptyList()
        val endNodes = listOfNotNull(endNode(s), endNode(t)).toSet()
        val around = endNodes.flatMap { ancestors(it) }.toSet()
        return visibleNodeIds.filter { v -> v !in endNodes && v !in around && ancestors(v).none { it in endNodes } }
    }

    /**
     * The ports edge [edgeId] must keep clear of (formal spec part 1 v1.2, obs_P(e)): every visible port except the
     * edge's own end ports and the ports they sit on.
     */
    fun obstaclePorts(edgeId: String): List<String> {
        val (s, t) = ends(edgeId) ?: return emptyList()
        val own = mutableSetOf<String>()
        listOf(s, t).filter { isPort(it) }.forEach { end ->
            var current: String? = end
            while (null != current && isPort(current)) {
                own.add(current)
                current = portHost[current]
            }
        }
        return visiblePortIds.filter { it !in own }
    }

    /** All obstacle boxes of edge [edgeId] for H10 and A6: its obstacle nodes, obstacle ports and every port label. */
    fun obstacleBoxes(edgeId: String): List<Box> = obstacleNodes(edgeId).map { box(it) } + obstaclePorts(edgeId).map { box(it) } + portLabelBoxes.values

    /**
     * The layers of the visible LAYERED level [levelId]: nodes with the same flow-start of their extended box
     * (top for TOP_DOWN, left for LEFT_RIGHT) form one layer, as layers are aligned there. Layers are in flow order,
     * the nodes of a layer in across-flow order.
     */
    fun layers(levelId: String): List<List<String>> {
        val topDown = LayerDirection.TOP_DOWN == directionOf(levelId)
        val boxes = nodesOfLevel(levelId).associateWith { extendedBox(it) }
        fun flowStart(b: Box) = if (topDown) b.top else b.left
        fun acrossStart(b: Box) = if (topDown) b.left else b.top
        val sorted = boxes.entries.sortedWith(compareBy({ flowStart(it.value) }, { acrossStart(it.value) }))
        val layers = mutableListOf<MutableList<String>>()
        var lastStart = Double.NaN
        sorted.forEach { (id, b) ->
            val start = flowStart(b)
            if (layers.isEmpty() || EPS < start - lastStart) layers.add(mutableListOf())
            layers.last().add(id)
            lastStart = start
        }
        return layers
    }

    /** The visible levels, sorted by id. */
    val visibleLevelIds: List<String> by lazy { result.graphLayoutsById.keys.sorted() }

    /** The id of the edge's end at its source and target in the model (before collapsed containers redirect them). */
    fun modelEnds(edgeId: String): Pair<String, String> = modelEdgesById.getValue(edgeId).let { it.sourceId to it.targetId }
}
