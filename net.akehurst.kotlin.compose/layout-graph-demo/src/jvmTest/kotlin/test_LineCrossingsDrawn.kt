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

package net.akehurst.kotlin.compose.layout.graph.demo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import net.akehurst.kotlin.compose.layout.graph.CompoundGraphLayoutOptions
import net.akehurst.kotlin.compose.layout.graph.CompoundGraphLayoutView
import net.akehurst.kotlin.compose.layout.graph.DEFAULT_LINE_CROSSING_SIZE
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutEdgeContent
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutViewState
import net.akehurst.kotlin.compose.layout.graph.InitialViewPlacement
import net.akehurst.kotlin.compose.layout.graph.LineCrossingStyle
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * [CompoundGraphLayoutOptions.lineCrossings] and [CompoundGraphLayoutOptions.junctionDots] on the
 * "line_crossings" demo scenario: the options change only the lines near crossings and junctions.
 * Writes PNGs for checking by eye.
 */
@OptIn(ExperimentalTestApi::class)
class test_LineCrossingsDrawn {

    private companion object {
        /** Pixels darker than this are lines (or node borders and text). */
        const val DARK_LUMINANCE = 128.0
    }

    private val outDir = File("../.gradle-build/layout-graph-demo/line-crossings").also { it.mkdirs() }
    private val renderDensity = 2f

    private fun render(name: String, options: CompoundGraphLayoutOptions?): BufferedImage {
        lateinit var img: BufferedImage
        runComposeUiTest {
            val state = DemoScenarios.lineCrossings.toCompoundGraphState()
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(renderDensity)) {
                    Box(Modifier.size(600.dp, 450.dp).background(Color.White).testTag("root")) {
                        CompoundGraphLayoutView(
                            state, GraphLayoutViewState(), { _, _ -> }, Modifier.fillMaxSize(),
                            initialView = InitialViewPlacement.FIT_AND_CENTRE,
                            options = options ?: CompoundGraphLayoutOptions()
                        )
                    }
                }
            }
            waitForGraphLayout()
            img = onNodeWithTag("root").captureToImage().toAwtImage()
            ImageIO.write(img, "png", File(outDir, "$name.png"))
        }
        return img
    }

    private fun BufferedImage.dark(x: Int, y: Int): Boolean {
        if (x !in 0 until width || y !in 0 until height) return false
        val rgb = getRGB(x, y)
        val luminance = ((rgb shr 16) and 0xFF) * 0.3 + ((rgb shr 8) and 0xFF) * 0.59 + (rgb and 0xFF) * 0.11
        return DARK_LUMINANCE > luminance
    }

    /** Pixels dark in [after] but not in [before]. */
    private fun added(before: BufferedImage, after: BufferedImage): List<Pair<Int, Int>> {
        val result = mutableListOf<Pair<Int, Int>>()
        for (x in 0 until after.width) for (y in 0 until after.height) if (after.dark(x, y) && !before.dark(x, y)) result += x to y
        return result
    }

    private fun identical(a: BufferedImage, b: BufferedImage): Boolean =
        a.width == b.width && a.height == b.height && (0 until a.width).all { x -> (0 until a.height).all { y -> a.getRGB(x, y) == b.getRGB(x, y) } }

    @Test
    fun no_marks_by_default() {
        val default = render("default", null)
        val none = render("none", CompoundGraphLayoutOptions(lineCrossings = LineCrossingStyle.NONE, junctionDots = false))
        assertTrue(identical(default, none), "NONE and no junction dots must draw exactly as the default options")
    }

    @Test
    fun hops_rise_above_the_lines_they_are_on() {
        val none = render("none", CompoundGraphLayoutOptions())
        listOf(LineCrossingStyle.ARC, LineCrossingStyle.V).forEach { style ->
            val hops = render(style.name.lowercase(), CompoundGraphLayoutOptions(lineCrossings = style))
            val added = added(none, hops)
            assertTrue(added.isNotEmpty(), "$style: no hop drawn")
            // Every new line pixel is a hop: a line of the render without hops runs just below it.
            val reach = (DEFAULT_LINE_CROSSING_SIZE.value * renderDensity).toInt() + 2
            val stray = added.filter { (x, y) -> (1..reach).none { none.dark(x, y + it) } }
            assertEquals(emptyList(), stray.take(10), "$style: ${stray.size} new pixels are not just above a line")
        }
    }

    @Test
    fun junction_dots_sit_on_the_bus_lines() {
        val none = render("none", CompoundGraphLayoutOptions())
        val dots = render("junction_dots", CompoundGraphLayoutOptions(junctionDots = true))
        val added = added(none, dots)
        assertTrue(added.isNotEmpty(), "no junction dot drawn")
        val reach = (GraphLayoutEdgeContent.DEFAULT_LINE_WIDTH * 2 * renderDensity).toInt() + 2
        val stray = added.filter { (x, y) -> (-reach..reach).none { dx -> (-reach..reach).any { dy -> none.dark(x + dx, y + dy) } } }
        assertEquals(emptyList(), stray.take(10), "${stray.size} dot pixels are not on a line")
        render("arc_and_junction_dots", CompoundGraphLayoutOptions(lineCrossings = LineCrossingStyle.ARC, junctionDots = true))
    }
}
