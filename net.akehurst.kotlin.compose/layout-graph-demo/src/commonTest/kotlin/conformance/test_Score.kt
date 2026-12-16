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

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class test_Score {

    private val none = GoalMeasures(
        a1Crossings = 0, a2ReversedEdges = 0, a3Bends = 0, a4Length = 0.0, a5LaneConflicts = 0, a6ClearanceShortfalls = 0,
        a7LabelOverlaps = null, a8Jogs = 0, a9Balance = 0.0, a10Area = 0.0, a11Stability = null, a12TreeShape = 0,
        a13GridShape = 0, a14SpacingShortfall = 0.0, a15CrossContainerReversals = 0, a16EdgesThroughNodes = 0
    )

    @Test
    fun tier1_counts_crossings_reversals_edges_through_nodes_and_tree_and_grid_shape() {
        val m = none.copy(a1Crossings = 1, a2ReversedEdges = 2, a16EdgesThroughNodes = 3, a12TreeShape = 4, a13GridShape = 5)
        assertEquals(Score(15.0, 0.0, 0.0), ScoreWeights.scoreOf(m))
    }

    @Test
    fun tier2_is_in_dp_of_edge_length() {
        val m = none.copy(
            a4Length = 100.0, a3Bends = 1, a8Jogs = 1, a5LaneConflicts = 1, a6ClearanceShortfalls = 1, a7LabelOverlaps = 1,
            a9Balance = 160.0, a11Stability = Stability(1, 1, 10.0), a14SpacingShortfall = 3.0, a15CrossContainerReversals = 1
        )
        // 100 + 40 + 40 + 80 + 20 + 80 + 40 + (40 * 2 + 5) + 3 + 200
        assertEquals(Score(0.0, 688.0, 0.0), ScoreWeights.scoreOf(m))
    }

    @Test
    fun tier3_is_the_area() {
        assertEquals(Score(0.0, 0.0, 1200.0), ScoreWeights.scoreOf(none.copy(a10Area = 1200.0)))
    }

    @Test
    fun a_lower_tier_never_outweighs_a_higher_one() {
        assertTrue(Score(0.0, 1e9, 1e9) < Score(1.0, 0.0, 0.0))
        assertTrue(Score(0.0, 0.0, 1e9) < Score(0.0, 1.0, 0.0))
    }
}
