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

/**
 * The score of one layout (formal spec part 3, section 5): one total per tier of goals. Tier 1 beats tier 2 and tier 2
 * beats tier 3, whatever the sizes, so scores compare tier by tier; lower is better.
 */
internal data class Score(val tier1: Double, val tier2: Double, val tier3: Double) : Comparable<Score> {

    override fun compareTo(other: Score): Int = compareValuesBy(this, other, { it.tier1 }, { it.tier2 }, { it.tier3 })
}

/**
 * The weights of formal spec part 3, section 5, in one place, because they are provisional: they are to be calibrated
 * from side-by-side picks of rendered layouts. Tier 1 counts; tier 2 in dp of edge length; tier 3 in dp².
 */
internal object ScoreWeights {

    // Tier 1: a line where it should not be. A12 and A13 stand in for A2 on TREE and GRID levels.
    const val CROSSING = 1.0
    const val REVERSED_EDGE = 1.0
    const val EDGE_THROUGH_NODE = 1.0
    const val TREE_SHAPE = 1.0
    const val GRID_SHAPE = 1.0

    // Tier 2, in dp of edge length.
    const val LENGTH_PER_DP = 1.0
    const val BEND = 40.0
    const val JOG = 40.0
    const val LANE_CONFLICT = 80.0
    const val CLEARANCE_SHORTFALL = 20.0
    const val LABEL_OVERLAP = 80.0
    const val BALANCE_PER_DP = 0.25
    const val STABILITY_CHANGE = 40.0
    const val STABILITY_PER_DP = 0.5
    const val SPACING_SHORTFALL_PER_DP = 1.0
    const val CROSS_CONTAINER_REVERSAL = 200.0

    // Tier 3.
    const val AREA_PER_DP2 = 1.0

    /** The score of [m]; a measure that was not taken (A7 until it is measured, A11 without a previous layout) adds 0. */
    fun scoreOf(m: GoalMeasures): Score {
        val tier1 = CROSSING * m.a1Crossings + REVERSED_EDGE * m.a2ReversedEdges + EDGE_THROUGH_NODE * m.a16EdgesThroughNodes +
            TREE_SHAPE * m.a12TreeShape + GRID_SHAPE * m.a13GridShape
        val stability = m.a11Stability?.let { STABILITY_CHANGE * (it.layerChanges + it.reversedPairs) + STABILITY_PER_DP * it.displacement } ?: 0.0
        val tier2 = LENGTH_PER_DP * m.a4Length + BEND * m.a3Bends + JOG * m.a8Jogs + LANE_CONFLICT * m.a5LaneConflicts +
            CLEARANCE_SHORTFALL * m.a6ClearanceShortfalls + LABEL_OVERLAP * (m.a7LabelOverlaps ?: 0) + BALANCE_PER_DP * m.a9Balance +
            stability + SPACING_SHORTFALL_PER_DP * m.a14SpacingShortfall + CROSS_CONTAINER_REVERSAL * m.a15CrossContainerReversals
        return Score(tier1, tier2, AREA_PER_DP2 * m.a10Area)
    }
}
