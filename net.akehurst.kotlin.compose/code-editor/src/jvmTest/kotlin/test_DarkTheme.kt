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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import net.akehurst.kotlin.compose.viewer.CodeViewerStateHolder
import net.akehurst.kotlin.compose.viewer.CodeViewerView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * In a dark Material theme, text with no colour set is drawn in onSurface (light), not black;
 * a colour set in the text style is kept.
 */
@OptIn(ExperimentalTestApi::class)
class test_DarkTheme {

    companion object {
        const val TEXT = "MMMMMMMMMMMMMMMMMMMM\nWWWWWWWWWWWWWWWWWWWW"
    }

    private fun PixelMap.count(test: (Color) -> Boolean): Int {
        var n = 0
        for (x in 0 until width) for (y in 0 until height) if (test(this[x, y])) n++
        return n
    }

    private fun light(c: Color) = c.red + c.green + c.blue > 2.4f

    private fun render(content: @Composable () -> Unit): PixelMap {
        var image: PixelMap? = null
        runComposeUiTest {
            setContent {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    Box(Modifier.size(300.dp, 100.dp).background(MaterialTheme.colorScheme.background).testTag("view")) { content() }
                }
            }
            waitForIdle()
            image = onNodeWithTag("view").captureToImage().toPixelMap()
        }
        return image!!
    }

    @Test
    fun editor_text_is_light_on_a_dark_theme() {
        val image = render { CodeEditorView(editorState = CodeEditorStateHolder(initialText = TEXT)) }
        assertTrue(image.count(::light) > 100, "editor text is not drawn in a light colour")
    }

    @Test
    fun viewer_text_is_light_on_a_dark_theme() {
        val image = render { CodeViewerView(editorState = CodeViewerStateHolder(initialText = TEXT)) }
        assertTrue(image.count(::light) > 100, "viewer text is not drawn in a light colour")
    }

    @Test
    fun text_style_colour_is_kept() {
        val red = Color(0xFFFF0000)
        val image = render { CodeEditorView(editorState = CodeEditorStateHolder(initialText = TEXT), textStyle = TextStyle(color = red)) }
        assertTrue(image.count { it == red } > 100, "the text style's colour is not used")
        assertEquals(0, image.count(::light), "text drawn in the theme colour instead of the text style's")
    }
}
