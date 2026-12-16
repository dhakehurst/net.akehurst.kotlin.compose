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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import net.akehurst.kotlin.compose.layout.graph.CompoundGraphLayoutOptions
import net.akehurst.kotlin.compose.layout.graph.CompoundGraphLayoutView
import net.akehurst.kotlin.compose.layout.graph.CompoundLayoutResult
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutViewState
import net.akehurst.kotlin.compose.layout.graph.PlacedEdgeLabel
import net.akehurst.kotlin.compose.layout.graph.demo.waitForGraphLayout

/** The edge labels of one instance as the view placed them, on the layout the view drew (both in dp). */
internal class ViewLabels(val layout: CompoundLayoutResult, val labels: List<PlacedEdgeLabel>)

/**
 * Renders [instances] one after the other in one [CompoundGraphLayoutView], with each instance's end label placement,
 * and gives, by instance id, the labels as the view placed them on its final layout. An instance whose edges have no
 * labels, or whose layout fails, is left out: the view does not report labels for it.
 */
internal fun viewLabels(instances: List<ConformanceInstance>): Map<String, ViewLabels> =
    // In chunks: one ui test has a time limit, and the whole corpus takes minutes.
    instances.chunked(CHUNK).fold(emptyMap()) { all, chunk -> all + viewLabelsOf(chunk) }

@OptIn(ExperimentalTestApi::class)
private fun viewLabelsOf(instances: List<ConformanceInstance>): Map<String, ViewLabels> {
    val result = mutableMapOf<String, ViewLabels>()
    runComposeUiTest {
        var current by mutableStateOf(instances.firstOrNull() ?: return@runComposeUiTest)
        setContent {
            val instance = current
            // A new view for each instance: one view would keep its label places for an equal layout of the next.
            key(instance.id) {
                // Big enough for every instance, so nothing depends on the view size.
                Box(Modifier.size(VIEW_SIZE.dp, VIEW_SIZE.dp)) {
                    CompoundGraphLayoutView(
                        state = instance.state,
                        viewState = GraphLayoutViewState(),
                        updateView = { _, _ -> },
                        modifier = Modifier.fillMaxSize(),
                        options = CompoundGraphLayoutOptions(endLabelPlacement = instance.endLabelPlacement),
                        onEdgeLabelsPlaced = { layout, labels -> result[instance.id] = ViewLabels(layout, labels) }
                    )
                }
            }
        }
        instances.forEach { instance ->
            current = instance
            waitForGraphLayout()
        }
    }
    return result
}

/** Instances rendered in one ui test: about 20 seconds of its one-minute limit. */
private const val CHUNK = 100

/** The size of the view, in dp. */
private const val VIEW_SIZE = 3000
