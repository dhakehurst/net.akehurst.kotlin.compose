/**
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

package net.akehurst.kotlin.compose.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.dp
import net.akehurst.kotlin.compose.editor.api.simple.EditorSegmentStyleSimple
import net.akehurst.kotlin.compose.viewer.CodeViewerStateHolder
import net.akehurst.kotlin.compose.viewer.CodeViewerView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The editor and viewer keep one output transformation (so that a keystroke lays the text out once);
 * these check that line styles set or changed after the first layout, and after an edit, still reach the screen.
 */
@OptIn(ExperimentalTestApi::class)
class test_LineStylesUpdate {

    companion object {
        const val TEXT = "first line\nsome styled words here\nlast line"
        val RED = Color(0xFFFF0000)
        val BLUE = Color(0xFF0000FF)
    }

    private fun ImageBitmap.countPixels(color: Color): Int {
        val pixels = this.toPixelMap()
        var count = 0
        for (x in 0 until pixels.width) for (y in 0 until pixels.height) {
            if (pixels[x, y] == color) count++
        }
        return count
    }

    private fun style(color: Color) = listOf(EditorSegmentStyleSimple(0, 4, SpanStyle(color = color, background = color)))

    @Test
    fun editor_line_style_changes_reach_the_screen() = runComposeUiTest {
        val state = CodeEditorStateHolder(initialText = TEXT)
        setContent {
            Box(Modifier.size(400.dp, 200.dp).background(Color.White).testTag("editor")) {
                CodeEditorView(editorState = state)
            }
        }
        waitForIdle()
        assertEquals(0, onNodeWithTag("editor").captureToImage().countPixels(RED))

        runOnUiThread { state.setLineStyles(1, style(RED)) }
        waitForIdle()
        assertTrue(onNodeWithTag("editor").captureToImage().countPixels(RED) > 20, "red style not drawn")

        runOnUiThread { state.setLineStyles(1, style(BLUE)) }
        waitForIdle()
        val image = onNodeWithTag("editor").captureToImage()
        assertEquals(0, image.countPixels(RED), "old red style still drawn")
        assertTrue(image.countPixels(BLUE) > 20, "blue style not drawn")

        // typing keeps the styling (inserted at the cursor, which is at the end)
        runOnUiThread { state._autocompleteState.insertText(0, "x") }
        waitForIdle()
        assertEquals("${TEXT}x", state.rawText)
        assertTrue(onNodeWithTag("editor").captureToImage().countPixels(BLUE) > 20, "style lost after an edit")
    }

    @Test
    fun viewer_line_style_changes_reach_the_screen() = runComposeUiTest {
        val state = CodeViewerStateHolder(initialText = TEXT)
        setContent {
            Box(Modifier.size(400.dp, 200.dp).background(Color.White).testTag("viewer")) {
                CodeViewerView(editorState = state)
            }
        }
        waitForIdle()
        runOnUiThread { state.setLineStyles(1, style(RED)) }
        waitForIdle()
        assertTrue(onNodeWithTag("viewer").captureToImage().countPixels(RED) > 20, "red style not drawn")

        runOnUiThread { state.setLineStyles(1, style(BLUE)) }
        waitForIdle()
        val image = onNodeWithTag("viewer").captureToImage()
        assertEquals(0, image.countPixels(RED), "old red style still drawn")
        assertTrue(image.countPixels(BLUE) > 20, "blue style not drawn")
    }
}
