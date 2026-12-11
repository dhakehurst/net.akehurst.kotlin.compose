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

import androidx.compose.ui.geometry.Offset
import kotlin.test.Test
import kotlin.test.assertEquals

/** The path of a line with hops. On the JVM only: a Compose [androidx.compose.ui.graphics.Path] needs Skia, which JS tests do not load. */
class test_LineCrossingPath {

    @Test
    fun path_with_hops_rises_above_the_line() {
        listOf(LineCrossingStyle.ARC, LineCrossingStyle.V).forEach { style ->
            val path = lineWithHops(listOf(Offset(0f, 50f), Offset(100f, 50f)), listOf(LineHop(0, 36.0, 44.0)), style, 4f)
            val bounds = path.getBounds()
            assertEquals(46f, bounds.top, 0.01f, "$style top")
            assertEquals(50f, bounds.bottom, 0.01f, "$style bottom")
            val none = lineWithHops(listOf(Offset(0f, 50f), Offset(100f, 50f)), listOf(LineHop(0, 36.0, 44.0)), LineCrossingStyle.NONE, 4f)
            assertEquals(50f, none.getBounds().top, 0.01f, "NONE top")
        }
    }

    @Test
    fun path_on_a_vertical_line_hops_to_the_left() {
        val path = lineWithHops(listOf(Offset(50f, 0f), Offset(50f, 100f)), listOf(LineHop(0, 36.0, 44.0)), LineCrossingStyle.ARC, 4f)
        val bounds = path.getBounds()
        assertEquals(46f, bounds.left, 0.01f)
        assertEquals(50f, bounds.right, 0.01f)
    }
}
