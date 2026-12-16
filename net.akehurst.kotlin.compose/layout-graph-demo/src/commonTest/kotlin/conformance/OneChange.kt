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

import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundEdge
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraph
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundNode
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundPort
import kotlin.random.Random

/**
 * One small change to a graph, for the stable corpus C4 of formal spec part 3: one node or edge added or removed. The
 * same random source always makes the same change.
 */
internal object OneChange {

    /** The fewest nodes a level keeps when a node is removed from it. */
    private const val MIN_NODES_LEFT = 2

    /** Makes one change to the graph under [root] and says what it was. */
    fun apply(root: GraphLayoutCompoundGraph, random: Random): String {
        val levels = levelsOf(root)
        val changes = listOf(::removeNode, ::removeEdge, ::addEdge, ::addNode).shuffled(random)
        return changes.firstNotNullOf { it(levels, random) }
    }

    private fun levelsOf(graph: GraphLayoutCompoundGraph): List<GraphLayoutCompoundGraph> = listOf(graph) + graph.children.values.flatMap { levelsOf(it) }

    private fun addNode(levels: List<GraphLayoutCompoundGraph>, random: Random): String {
        val level = levels.random(random)
        val existing = level.nodes.keys.toList()
        level.nodes[ADDED_NODE] = GraphLayoutCompoundNode(ADDED_NODE)
        return if (existing.isEmpty()) {
            "added node $ADDED_NODE to ${level.id}"
        } else {
            val other = existing.random(random)
            level.edges[ADDED_EDGE] = GraphLayoutCompoundEdge(ADDED_EDGE, other, ADDED_NODE)
            "added node $ADDED_NODE to ${level.id} with an edge from $other"
        }
    }

    private fun addEdge(levels: List<GraphLayoutCompoundGraph>, random: Random): String? {
        val level = levels.filter { 2 <= it.nodes.size }.randomOrNull(random) ?: return null
        val (source, target) = level.nodes.keys.shuffled(random).take(2)
        level.edges[ADDED_EDGE] = GraphLayoutCompoundEdge(ADDED_EDGE, source, target)
        return "added edge $ADDED_EDGE from $source to $target in ${level.id}"
    }

    private fun removeEdge(levels: List<GraphLayoutCompoundGraph>, random: Random): String? {
        val hosts = levels.flatMap { level -> level.edges.values.flatMap { listOf(it.sourceId, it.targetId) } }.toSet()
        val (level, edgeId) = levels.flatMap { level -> level.edges.keys.filter { it !in hosts }.map { level to it } }.randomOrNull(random) ?: return null
        level.edges.remove(edgeId)
        return "removed edge $edgeId from ${level.id}"
    }

    /** Removes a node that holds no graph, with every edge that ends on it, on its ports or on a removed edge. */
    private fun removeNode(levels: List<GraphLayoutCompoundGraph>, random: Random): String? {
        val (level, node) = levels.filter { MIN_NODES_LEFT < it.nodes.size }
            .flatMap { level -> level.nodes.values.filter { it.id !in level.children }.map { level to it } }
            .randomOrNull(random) ?: return null
        val removedEnds = (listOf(node.id) + portIdsOf(node.ports)).toMutableSet()
        var removedEdges: List<Pair<GraphLayoutCompoundGraph, String>>
        do {
            removedEdges = levels.flatMap { l -> l.edges.values.filter { it.sourceId in removedEnds || it.targetId in removedEnds }.map { l to it.id } }
            val more = removedEdges.map { it.second }.filter { it !in removedEnds }
            removedEnds += more
        } while (more.isNotEmpty())
        removedEdges.forEach { (l, edgeId) -> l.edges.remove(edgeId) }
        level.nodes.remove(node.id)
        return "removed node ${node.id} from ${level.id} with ${removedEdges.size} edges"
    }

    private fun portIdsOf(ports: List<GraphLayoutCompoundPort>): List<String> = ports.flatMap { listOf(it.id) + portIdsOf(it.ports) }

    private const val ADDED_NODE = "added_node"
    private const val ADDED_EDGE = "added_edge"
}
