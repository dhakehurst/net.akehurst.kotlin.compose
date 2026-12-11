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
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import net.akehurst.kotlin.compose.layout.graph.CompoundGraphLayoutView
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutViewState
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Compartments of a class are plain Compose inside a leaf node: a click collapses one, the class gets smaller and
 * the view lays the diagram out again, so the class below moves up by the same amount.
 */
@OptIn(ExperimentalTestApi::class) // captureToImage, as in the other render tests of this module
class test_ClassCompartmentsCollapse {

    private val outDir = File("../.gradle-build/layout-graph-demo/class-compartments").also { it.mkdirs() }

    private fun ComposeUiTest.top(tag: String): Dp = onNodeWithTag(tag, useUnmergedTree = true).getBoundsInRoot().top

    private fun ComposeUiTest.save(file: String) = ImageIO.write(onNodeWithTag("root").captureToImage().toAwtImage(), "png", File(outDir, file))

    @Test
    fun collapsing_a_compartment_moves_the_class_below_up() = runComposeUiTest {
        val s = DemoScenarios.umlClassCompartments.toCompoundGraphState()
        setContent {
            Box(Modifier.testTag("root").fillMaxSize().background(Color.White)) {
                CompoundGraphLayoutView(s, GraphLayoutViewState(zoom = 1f, offset = Offset(20f, 20f)), { _, _ -> }, Modifier.fillMaxSize())
            }
        }
        waitForGraphLayout()
        save("1_expanded.png")
        val carHeight = top("Car.operations") - top("Car.attributes")
        val engineTop = top("Engine.attributes")

        onNodeWithTag("Car.attributes", useUnmergedTree = true).performClick()
        waitForIdle()
        waitForGraphLayout()
        save("2_car_attributes_collapsed.png")
        val shrunk = carHeight - (top("Car.operations") - top("Car.attributes"))
        val moved = engineTop - top("Engine.attributes")
        assertTrue(50 < shrunk.value, "Car's attributes did not collapse (Car ${shrunk.value} dp smaller)")
        assertTrue(2 >= abs(shrunk.value - moved.value), "Engine moved up ${moved.value} dp, Car got ${shrunk.value} dp smaller")

        onNodeWithTag("Car.attributes", useUnmergedTree = true).performClick()
        waitForIdle()
        waitForGraphLayout()
        assertTrue(1 >= abs((engineTop - top("Engine.attributes")).value), "Engine did not move back when Car's attributes opened again")
    }
}
