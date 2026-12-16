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

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalDensity

/** Reports to [onLabelsPlaced] once per layout that it has no labels, so a caller does not keep those of an earlier one. */
@Composable
internal fun NoLabelsPlaced(layoutResult: CompoundLayoutResult, onLabelsPlaced: ((CompoundLayoutResult, List<PlacedEdgeLabel>) -> Unit)?, placementKey: Any?) {
    if (null == onLabelsPlaced) return
    val density = LocalDensity.current.density
    // Keyed like the placed labels, so the end of a transition is reported too.
    LaunchedEffect(layoutResult, density, placementKey) { onLabelsPlaced(layoutResult.scaledBy(1.0 / density), emptyList()) }
}
