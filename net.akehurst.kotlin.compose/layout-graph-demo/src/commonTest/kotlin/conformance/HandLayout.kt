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

import net.akehurst.kotlin.compose.layout.graph.BorderSide
import net.akehurst.kotlin.compose.layout.graph.ChildLayoutAlgorithm
import net.akehurst.kotlin.compose.layout.graph.CompoundGraphLayout
import net.akehurst.kotlin.compose.layout.graph.CompoundLayoutResult
import net.akehurst.kotlin.compose.layout.graph.CompoundNodeLayout
import net.akehurst.kotlin.compose.layout.graph.CompoundRect
import net.akehurst.kotlin.compose.layout.graph.EdgeBus
import net.akehurst.kotlin.compose.layout.graph.EdgeRouting
import net.akehurst.kotlin.compose.layout.graph.FlowSide
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundEdge
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraph
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraphState
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundNode
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundPort
import net.akehurst.kotlin.compose.layout.graph.GraphPoint
import net.akehurst.kotlin.compose.layout.graph.SugiyamaChildLayout

/**
 * Builds a layout by hand, for testing the measures on layouts whose values are known: levels, nodes with their
 * boxes, ports and edges with their routes. Every position is global; levels have no offset of their own.
 */
internal class HandLayout(private val routing: EdgeRouting = EdgeRouting.RECTILINEAR, rootLayout: ChildLayoutAlgorithm = SugiyamaChildLayout()) {
    private val root = GraphLayoutCompoundGraph("root", childLayout = rootLayout)
    private val levels = mutableMapOf(root.id to root)
    private val layoutsByLevel = mutableMapOf(root.id to rootLayout)
    private val nodeLayouts = mutableMapOf<String, CompoundNodeLayout>()
    private val routes = mutableMapOf<String, List<GraphPoint>>()
    private val endpoints = mutableMapOf<String, Pair<String, String>>()
    private val buses = mutableListOf<EdgeBus>()
    private val portLabels = mutableMapOf<String, CompoundRect>()

    /** Adds node [id] in [level] at the box ([x], [y], [w], [h]), with the sides its edges may leave by, [outgoingSides]. */
    fun node(
        id: String,
        x: Double,
        y: Double,
        w: Double = 20.0,
        h: Double = 20.0,
        level: String = "root",
        ports: List<GraphLayoutCompoundPort> = emptyList(),
        outgoingSides: Set<FlowSide>? = null
    ) {
        levels.getValue(level).nodes[id] = GraphLayoutCompoundNode(id, ports = ports, outgoingSides = outgoingSides)
        nodeLayouts[id] = CompoundNodeLayout(id, level, x, y, x, y, w, h, isContainer = false)
    }

    /** Makes node [id] a container whose level is laid out with [layout]. */
    fun container(id: String, layout: ChildLayoutAlgorithm = SugiyamaChildLayout()) {
        val parent = levels.values.first { id in it.nodes }
        val child = GraphLayoutCompoundGraph(id, childLayout = layout)
        parent.children[id] = child
        levels[id] = child
        layoutsByLevel[id] = layout
        nodeLayouts[id] = nodeLayouts.getValue(id).copy(isContainer = true)
    }

    /** Places port [id] of [owner] at the box ([x], [y], [w], [h]) on [side], with an optional label box. */
    fun port(id: String, owner: String, x: Double, y: Double, w: Double = 6.0, h: Double = 6.0, label: CompoundRect? = null, side: BorderSide? = null) {
        val ownerGraphId = nodeLayouts.getValue(owner).ownerGraphId
        nodeLayouts[id] = CompoundNodeLayout(id, ownerGraphId, x, y, x, y, w, h, isContainer = false, borderHostId = owner, borderSide = side)
        label?.let { portLabels[id] = it }
    }

    /** Adds edge [id] from [source] to [target] in [level], drawn along [route]. */
    fun edge(id: String, source: String, target: String, vararg route: Pair<Double, Double>, level: String = "root") {
        levels.getValue(level).edges[id] = GraphLayoutCompoundEdge(id, source, target)
        routes[id] = route.map { GraphPoint(it.first, it.second) }
        endpoints[id] = source to target
    }

    /** Puts the edges [edgeIds] on one bus at [nodeId]. */
    fun bus(nodeId: String, vararg edgeIds: String) {
        buses.add(EdgeBus(nodeId, BorderSide.BOTTOM, edgeIds.toList()))
    }

    /** The input state of the layout. */
    fun state(): GraphLayoutCompoundGraphState = GraphLayoutCompoundGraphState(id = "hand", routing = routing, root = root)

    /** The layout as the engine would return it. */
    fun result(): CompoundLayoutResult = CompoundLayoutResult(
        nodeLayoutsById = nodeLayouts.toMap(),
        graphLayoutsById = levels.keys.associateWith { levelId ->
            val parent = levels.values.firstOrNull { levelId in it.children }?.id
            CompoundGraphLayout(levelId, parent, parent?.let { levelId }, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, layoutsByLevel.getValue(levelId))
        },
        edgeRoutesByEdgeId = routes.toMap(),
        edgeEndpointsByEdgeId = endpoints.toMap(),
        edgeBuses = buses.toList(),
        portLabelBoundsById = portLabels.toMap()
    )

    /** The analysis of the layout. */
    fun analysis(): LayoutAnalysis = LayoutAnalysis(state(), result())
}
