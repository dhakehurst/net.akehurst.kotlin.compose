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

import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertTrue

class test_MinimumGap {

    /** The gap between the boxes of [a] and [b]: the larger of the horizontal and vertical gaps (negative when they overlap). */
    private fun gap(a: CompoundNodeLayout, b: CompoundNodeLayout): Double = max(
        max(b.globalX - (a.globalX + a.width), a.globalX - (b.globalX + b.width)),
        max(b.globalY - (a.globalY + a.height), a.globalY - (b.globalY + b.height))
    )

    private fun assertMinimumGap(childLayout: ChildLayoutAlgorithm) {
        val root = GraphLayoutCompoundGraph(id = "root", childLayout = childLayout)
        listOf("A", "B", "C", "D").forEach { root.nodes[it] = GraphLayoutCompoundNode(id = it, widthHint = 60.0, heightHint = 30.0) }
        root.edges["ab"] = GraphLayoutCompoundEdge(id = "ab", sourceId = "A", targetId = "B")
        root.edges["ac"] = GraphLayoutCompoundEdge(id = "ac", sourceId = "A", targetId = "C")
        root.edges["cd"] = GraphLayoutCompoundEdge(id = "cd", sourceId = "C", targetId = "D")
        val result = CompoundLayoutEngine().layout(GraphLayoutCompoundGraphState(id = "s", root = root))
        val nodes = listOf("A", "B", "C", "D").map { result.nodeLayoutsById.getValue(it) }
        nodes.forEachIndexed { i, a ->
            nodes.drop(i + 1).forEach { b ->
                assertTrue(CompoundLayoutConfig().edgeRouter.margin - 1e-6 <= gap(a, b), "$childLayout: ${a.nodeId} and ${b.nodeId} are ${gap(a, b)} apart")
            }
        }
    }

    @Test
    fun a_layered_layout_with_spacing_below_the_router_margin_keeps_the_margin() {
        assertMinimumGap(SugiyamaChildLayout(layerSpacing = 2.0, nodeSpacing = 2.0))
        assertMinimumGap(SugiyamaChildLayout(layerSpacing = 2.0, nodeSpacing = 2.0, direction = LayerDirection.LEFT_RIGHT))
    }

    @Test
    fun a_tree_layout_with_row_spacing_below_the_router_margin_keeps_the_margin() {
        assertMinimumGap(TreeChildLayout(parentEnd = TreeParentEnd.SOURCE, rowSpacing = 2.0, treeSpacing = 0.0))
    }
}
