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
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import net.akehurst.kotlin.compose.layout.graph.CompoundGraphLayoutView
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutViewState
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The view lays out the graph with the edges' end symbols (it once dropped them before layout): in the class diagram
 * of vehicles, the generalisation from Car bends far enough above Vehicle for its triangle to sit on a straight piece.
 */
@OptIn(ExperimentalTestApi::class) // captureToImage, as in the other render tests of this module
class test_EdgeEndSymbolsInView {

    private val outDir = File("../.gradle-build/layout-graph-demo/edge-end-symbols").also { it.mkdirs() }
    private val red = Color(0xFFFF1744)

    @Test
    fun last_segment_holds_the_end_symbol() = runComposeUiTest {
        val s = DemoScenarios.umlClassVehicles.toCompoundGraphState()
        // Car.g and its triangle in red, so the edge can be found in the picture.
        val carG = s.edgeContentById.getValue("Car.g")
        s.addEdgeContent("Car.g", carG.copy(lineColor = red, endSymbol = carG.endSymbol?.copy(strokeColor = red)))
        setContent {
            Box(Modifier.testTag("root").fillMaxSize().background(Color.White)) {
                CompoundGraphLayoutView(s, GraphLayoutViewState(zoom = 1f, offset = Offset(20f, 20f)), { _, _ -> }, Modifier.fillMaxSize())
            }
        }
        waitForGraphLayout()
        val img = onNodeWithTag("root").captureToImage().toAwtImage()
        ImageIO.write(img, "png", File(outDir, "uml_class_vehicles.png"))
        val argb = red.toArgb()
        fun isRed(v: Int) = listOf(16, 8, 0).all { 48 >= abs(((v shr it) and 0xFF) - ((argb shr it) and 0xFF)) }
        val rows = (0 until img.height).map { y -> (0 until img.width).count { x -> isRed(img.getRGB(x, y)) } }
        val tip = rows.indexOfLast { 0 < it }
        // The horizontal piece before the last segment: the lowest row with a long run of red (the triangle is narrower).
        val bend = rows.indexOfLast { 30 <= it }
        assertTrue(0 < tip && 0 < bend, "Car.g not found in the picture")
        // Triangle 14 dp plus its 1.5 dp stroke, plus the 4 dp gap; at density 1 a pixel is a dp.
        assertTrue(18 <= tip - bend, "Car.g bends only ${tip - bend} px above its end; its triangle needs 19.5 dp")
    }
}
