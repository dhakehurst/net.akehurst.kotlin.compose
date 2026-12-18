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

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import net.akehurst.kotlin.compose.layout.graph.BorderPlacement
import net.akehurst.kotlin.compose.layout.graph.BorderSide
import net.akehurst.kotlin.compose.layout.graph.ChildLayoutAlgorithm
import net.akehurst.kotlin.compose.layout.graph.CompoundLayoutConfig
import net.akehurst.kotlin.compose.layout.graph.CompoundLayoutEngine
import net.akehurst.kotlin.compose.layout.graph.CompoundLayoutResult
import net.akehurst.kotlin.compose.layout.graph.EdgeContentPosition
import net.akehurst.kotlin.compose.layout.graph.EdgeEndLabelSizes
import net.akehurst.kotlin.compose.layout.graph.EdgeLabelPlacement
import net.akehurst.kotlin.compose.layout.graph.EdgeRouting
import net.akehurst.kotlin.compose.layout.graph.FlowSide
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundEdge
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraph
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraphState
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundNode
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundPort
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutEdgeContent
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutEdgeSymbol
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutEdgeText
import net.akehurst.kotlin.compose.layout.graph.GraphSize
import net.akehurst.kotlin.compose.layout.graph.LayerDirection
import net.akehurst.kotlin.compose.layout.graph.NodeOutline
import net.akehurst.kotlin.compose.layout.graph.PortLabelPlacement
import net.akehurst.kotlin.compose.layout.graph.SugiyamaChildLayout
import net.akehurst.kotlin.compose.layout.graph.TessellateChildLayout
import net.akehurst.kotlin.compose.layout.graph.TreeChildLayout
import net.akehurst.kotlin.compose.layout.graph.TreeParentEnd
import net.akehurst.kotlin.compose.layout.graph.TreeTrunkSide
import kotlin.random.Random

/**
 * One instance of the conformance corpus (formal spec part 3, section 2): the graph and the measured sizes the view
 * would pass to the engine.
 */
internal class ConformanceInstance(
    /** Names the instance in reports and failures; for a generated one it includes the seed that rebuilds it. */
    val id: String,
    val state: GraphLayoutCompoundGraphState,
    val portLabelSizesById: Map<String, GraphSize> = emptyMap(),
    val config: CompoundLayoutConfig = CompoundLayoutConfig(),
    /** How the view places the START and END edge labels; beside their line they get room in the layout. */
    val endLabelPlacement: EdgeLabelPlacement = EdgeLabelPlacement.ON_LINE,
    /** The sizes of the START and END edge labels, as the view measures them. */
    val endLabelSizesById: Map<String, EdgeEndLabelSizes> = emptyMap(),
    /**
     * The sizes of the MIDDLE edge labels, as the view measures them and passes them to the engine (they go on their
     * line, the view's default; self loops are left out, as the view does).
     */
    val edgeMiddleLabelSizesById: Map<String, GraphSize> = emptyMap()
) {
    /** The end label sizes the view passes to the engine: only those of labels beside their line. */
    val edgeEndLabelSizesById: Map<String, EdgeEndLabelSizes>
        get() = if (EdgeLabelPlacement.BESIDE_LINE == endLabelPlacement) endLabelSizesById else emptyMap()

    /** Lays the instance out, as the view would, optionally against the layout it replaces. */
    fun layout(previous: CompoundLayoutResult? = null): CompoundLayoutResult = CompoundLayoutEngine(config).layout(
        state,
        portLabelSizesById = portLabelSizesById,
        previous = previous,
        edgeEndLabelSizesById = edgeEndLabelSizesById,
        edgeMiddleLabelSizesById = edgeMiddleLabelSizesById
    )

    /** Lays the instance out and reads the result. */
    fun analyse(): LayoutAnalysis = LayoutAnalysis(state, layout(), config)
}

/**
 * Seeded random compound graphs, corpus C3 of formal spec part 3: up to three levels of containers, 2-30 nodes per
 * level, ports (pinned and free, nested, labelled), outlines, side restrictions, self loops, edges across levels,
 * edges on edges, end symbols, LAYERED (both directions), TREE and GRID levels. The same seed and routing always give
 * the same instance, on every platform, so a failure names the seed that reproduces it.
 */
internal object GraphGenerator {

    /** How many seeds the corpus has per routing (formal spec part 3, section 2). */
    const val SEEDS_PER_ROUTING = 500

    /** Most levels below the root (formal spec part 3: depth at most 3). */
    private const val MAX_DEPTH = 3

    /** Most nodes in one instance, so the whole corpus lays out in reasonable time. */
    private const val MAX_NODES = 60

    private const val MIN_NODES_PER_LEVEL = 2
    private const val MAX_NODES_PER_LEVEL = 30
    private const val MAX_CHILD_NODES = 12

    /**
     * Edge labels are drawn from a random sequence of their own, seeded from the seed and this salt, so that adding
     * them left the graphs of the corpus as they were.
     */
    private const val LABEL_SALT = 0x1abe1

    private const val LABEL_CHANCE = 0.2
    private const val MIN_LABEL_WIDTH = 20
    private const val MAX_LABEL_WIDTH = 80
    private const val MIN_LABEL_HEIGHT = 10
    private const val MAX_LABEL_HEIGHT = 20

    /** The routings of the corpus. */
    val routings = listOf(EdgeRouting.RECTILINEAR, EdgeRouting.DIRECT, EdgeRouting.BUS)

    /** The corpus instance for [seed] and [routing]. */
    fun generate(seed: Int, routing: EdgeRouting): ConformanceInstance =
        Builder(Random(seed), Random(seed xor LABEL_SALT), routing).build("gen_${routing.name.lowercase()}_$seed")

    /** The first [seedsPerRouting] instances of each routing. */
    fun corpus(seedsPerRouting: Int = SEEDS_PER_ROUTING): Sequence<ConformanceInstance> =
        routings.asSequence().flatMap { routing -> (0 until seedsPerRouting).asSequence().map { generate(it, routing) } }

    private class Builder(val random: Random, val labelRandom: Random, val routing: EdgeRouting) {
        val levels = mutableListOf<GraphLayoutCompoundGraph>()
        val nodeLevel = mutableMapOf<String, GraphLayoutCompoundGraph>()
        val parentOf = mutableMapOf<String, String?>()
        val portIdsByNode = mutableMapOf<String, MutableList<String>>()
        val portLabelSizes = mutableMapOf<String, GraphSize>()
        val endLabelSizes = mutableMapOf<String, EdgeEndLabelSizes>()
        val middleLabelSizes = mutableMapOf<String, GraphSize>()
        var nodeCount = 0
        var portCount = 0

        fun chance(p: Double) = random.nextDouble() < p

        fun build(id: String): ConformanceInstance {
            val root = GraphLayoutCompoundGraph("root", childLayout = randomLayout())
            parentOf[root.id] = null
            fill(root, depth = 0, count = random.nextInt(MIN_NODES_PER_LEVEL, MAX_NODES_PER_LEVEL + 1))
            val state = GraphLayoutCompoundGraphState(id = id, routing = routing, root = root)
            addEdges(state)
            // The view measures port labels from their content: a box of the size the engine is given.
            portLabelSizes.forEach { (portId, size) -> state.addPortLabelContent(portId) { Box(Modifier.size(size.width.dp, size.height.dp)) } }
            val endLabelPlacement = if (labelRandom.nextBoolean()) EdgeLabelPlacement.BESIDE_LINE else EdgeLabelPlacement.ON_LINE
            fun edgesOf(g: GraphLayoutCompoundGraph): List<GraphLayoutCompoundEdge> = g.edges.values + g.children.values.flatMap(::edgesOf)
            val selfLoops = edgesOf(root).filter { it.sourceId == it.targetId }.map { it.id }.toSet()
            return ConformanceInstance(
                id, state, portLabelSizes.toMap(),
                endLabelPlacement = endLabelPlacement,
                endLabelSizesById = endLabelSizes.toMap(),
                edgeMiddleLabelSizesById = middleLabelSizes.filterKeys { it !in selfLoops }
            )
        }

        fun randomLayout(): ChildLayoutAlgorithm {
            val roll = random.nextDouble()
            return when {
                0.6 > roll -> SugiyamaChildLayout(
                    layerSpacing = spacing(),
                    nodeSpacing = spacing(),
                    edgeRouting = routing,
                    direction = if (chance(0.5)) LayerDirection.TOP_DOWN else LayerDirection.LEFT_RIGHT
                )
                0.8 > roll -> TreeChildLayout(
                    parentEnd = if (chance(0.5)) TreeParentEnd.SOURCE else TreeParentEnd.TARGET,
                    trunkSide = if (chance(0.5)) TreeTrunkSide.SIDE else TreeTrunkSide.BOTTOM
                )
                else -> TessellateChildLayout
            }
        }

        /** A spacing; sometimes below the router margin, where H3 may fail. */
        fun spacing(): Double = if (chance(0.1)) random.nextInt(2, 12).toDouble() else random.nextInt(20, 141).toDouble()

        fun fill(level: GraphLayoutCompoundGraph, depth: Int, count: Int) {
            levels.add(level)
            val ids = List(minOf(count, MAX_NODES - nodeCount)) { "n${nodeCount++}" }
            ids.forEach { nodeId ->
                level.nodes[nodeId] = randomNode(nodeId)
                nodeLevel[nodeId] = level
            }
            ids.forEach { nodeId ->
                if (MAX_DEPTH > depth && MAX_NODES - MIN_NODES_PER_LEVEL > nodeCount && chance(0.15)) {
                    val child = GraphLayoutCompoundGraph(nodeId, childLayout = if (chance(0.5)) null else randomLayout())
                    level.children[nodeId] = child
                    parentOf[nodeId] = level.id
                    fill(child, depth + 1, random.nextInt(MIN_NODES_PER_LEVEL, MAX_CHILD_NODES + 1))
                }
            }
        }

        fun randomNode(id: String): GraphLayoutCompoundNode {
            val ports = if (chance(0.2)) List(random.nextInt(1, 5)) { randomPort(id, nested = chance(0.1)) } else emptyList()
            val outline = random.nextDouble().let {
                when {
                    0.6 > it -> NodeOutline.Rectangle
                    0.75 > it -> NodeOutline.RoundedRectangle(random.nextInt(4, 16).toDouble())
                    0.9 > it -> NodeOutline.Ellipse
                    else -> NodeOutline.Polygon.DIAMOND
                }
            }
            return GraphLayoutCompoundNode(
                id = id,
                widthHint = random.nextInt(30, 161).toDouble(),
                heightHint = random.nextInt(20, 91).toDouble(),
                ports = ports,
                outline = outline,
                incomingSides = if (chance(0.1)) randomSides() else null,
                outgoingSides = if (chance(0.1)) randomSides() else null
            )
        }

        fun randomSides(): Set<FlowSide> {
            val sides = FlowSide.entries.filter { chance(0.5) }.toSet()
            return sides.ifEmpty { setOf(FlowSide.entries[random.nextInt(FlowSide.entries.size)]) }
        }

        fun randomPort(ownerId: String, nested: Boolean): GraphLayoutCompoundPort {
            val id = "p${portCount++}"
            portIdsByNode.getOrPut(ownerId) { mutableListOf() }.add(id)
            val labelPlacement = if (chance(0.5)) PortLabelPlacement.OUTSIDE else PortLabelPlacement.INSIDE
            if (chance(0.3)) portLabelSizes[id] = GraphSize(random.nextInt(20, 61).toDouble(), random.nextInt(10, 17).toDouble())
            val size = random.nextInt(8, 21).toDouble()
            return GraphLayoutCompoundPort(
                id = id,
                side = if (chance(0.5)) BorderSide.entries[random.nextInt(BorderSide.entries.size)] else null,
                placement = BorderPlacement.entries[random.nextInt(BorderPlacement.entries.size)],
                widthHint = size,
                heightHint = size,
                ports = if (nested) listOf(randomPort(ownerId, nested = false)) else emptyList(),
                outline = if (chance(0.3)) NodeOutline.Ellipse else NodeOutline.Rectangle,
                labelPlacement = labelPlacement
            )
        }

        /** The lowest level holding both levels, as edges across levels are owned there. */
        fun commonLevel(a: String, b: String): GraphLayoutCompoundGraph {
            val chainA = generateSequence(a) { parentOf[it] }.toList()
            val common = generateSequence(b) { parentOf[it] }.first { it in chainA }
            return levels.first { common == it.id }
        }

        /** A node or one of its ports, as an edge end. */
        fun endAt(nodeId: String): String {
            val ports = portIdsByNode[nodeId].orEmpty()
            return if (ports.isNotEmpty() && chance(0.4)) ports[random.nextInt(ports.size)] else nodeId
        }

        fun addEdges(state: GraphLayoutCompoundGraphState) {
            val allNodes = nodeLevel.keys.toList()
            val plainEdges = mutableListOf<Pair<String, GraphLayoutCompoundGraph>>()
            var edgeCount = 0
            fun addEdge(owner: GraphLayoutCompoundGraph, edge: GraphLayoutCompoundEdge) {
                owner.edges[edge.id] = edge
                val texts = randomTexts(edge.id)
                val content = randomContent()?.copy(texts = texts) ?: texts.takeIf { it.isNotEmpty() }?.let { GraphLayoutEdgeContent(texts = it) }
                if (null != content) state.addEdgeContent(edge.id, content)
            }
            levels.forEach { level ->
                val nodes = level.nodes.keys.toList()
                val count = (nodes.size * random.nextDouble(0.5, 1.5)).toInt()
                repeat(count) {
                    val s = nodes[random.nextInt(nodes.size)]
                    val t = if (chance(0.05)) s else nodes[random.nextInt(nodes.size)]
                    val id = "e${edgeCount++}"
                    addEdge(level, GraphLayoutCompoundEdge(id, endAt(s), endAt(t), busGroup = busGroup()))
                    plainEdges.add(id to level)
                }
            }
            // Edges across levels.
            if (1 < levels.size) {
                repeat(random.nextInt(0, allNodes.size / 4 + 1)) {
                    val s = allNodes[random.nextInt(allNodes.size)]
                    val t = allNodes[random.nextInt(allNodes.size)]
                    val ls = nodeLevel.getValue(s)
                    val lt = nodeLevel.getValue(t)
                    if (ls == lt) return@repeat
                    val id = "e${edgeCount++}"
                    addEdge(commonLevel(ls.id, lt.id), GraphLayoutCompoundEdge(id, endAt(s), endAt(t), busGroup = busGroup()))
                    plainEdges.add(id to commonLevel(ls.id, lt.id))
                }
            }
            // Edges on edges: from a node to an edge that ends on nodes, so they never form a cycle.
            if (plainEdges.isNotEmpty() && chance(0.3)) {
                repeat(random.nextInt(1, 3)) {
                    val (hostId, hostLevel) = plainEdges[random.nextInt(plainEdges.size)]
                    val host = hostLevel.edges.getValue(hostId)
                    if (host.sourceId == host.targetId) return@repeat
                    val s = allNodes[random.nextInt(allNodes.size)]
                    val id = "e${edgeCount++}"
                    val along = random.nextInt(1, 10) / 10.0
                    val owner = commonLevel(nodeLevel.getValue(s).id, hostLevel.id)
                    val edge = if (chance(0.5)) {
                        GraphLayoutCompoundEdge(id, s, hostId, targetAlong = along)
                    } else {
                        GraphLayoutCompoundEdge(id, hostId, s, sourceAlong = along)
                    }
                    addEdge(owner, edge)
                }
            }
        }

        fun busGroup(): String? = if (EdgeRouting.BUS == routing && chance(0.3)) "g${random.nextInt(2)}" else null

        fun randomContent(): GraphLayoutEdgeContent? = when {
            chance(0.3) -> GraphLayoutEdgeContent(endSymbol = arrow(random.nextInt(8, 16).toFloat()))
            chance(0.1) -> GraphLayoutEdgeContent(startSymbol = arrow(10f), endSymbol = arrow(12f))
            else -> null
        }

        /**
         * Labels of fixed sizes for edge [edgeId], from [labelRandom]: each of START, MIDDLE and END with chance 0.2,
         * a box 20-80 by 10-20 dp. The sizes are recorded for the engine.
         */
        fun randomTexts(edgeId: String): List<GraphLayoutEdgeText> {
            val texts = mutableListOf<GraphLayoutEdgeText>()
            var sizes = EdgeEndLabelSizes()
            EdgeContentPosition.entries.forEach { position ->
                if (LABEL_CHANCE > labelRandom.nextDouble()) {
                    val size = GraphSize(
                        labelRandom.nextInt(MIN_LABEL_WIDTH, MAX_LABEL_WIDTH + 1).toDouble(),
                        labelRandom.nextInt(MIN_LABEL_HEIGHT, MAX_LABEL_HEIGHT + 1).toDouble()
                    )
                    texts += GraphLayoutEdgeText(position = position, id = "${edgeId}_${position.name.lowercase()}") {
                        Box(Modifier.size(size.width.dp, size.height.dp))
                    }
                    sizes = when (position) {
                        EdgeContentPosition.START -> sizes.copy(start = size)
                        EdgeContentPosition.END -> sizes.copy(end = size)
                        EdgeContentPosition.MIDDLE -> sizes.also { middleLabelSizes[edgeId] = size }
                    }
                }
            }
            if (null != sizes.start || null != sizes.end) endLabelSizes[edgeId] = sizes
            return texts
        }

        fun arrow(size: Float) = GraphLayoutEdgeSymbol(
            pathPoints = listOf(Offset(0f, 0f), Offset(-size, size / 2f), Offset(-size, -size / 2f))
        )
    }
}
