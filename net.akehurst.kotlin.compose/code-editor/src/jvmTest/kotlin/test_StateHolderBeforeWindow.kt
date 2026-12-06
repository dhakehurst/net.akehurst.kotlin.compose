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

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import net.akehurst.kotlin.compose.editor.api.TextDecorationStyle
import net.akehurst.kotlin.compose.viewer.CodeViewerStateHolder
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Applications may create the state holders before any window or ComposeViewport exists.
 * Since Compose Multiplatform 1.13 the graphics backend is only registered when the window starts,
 * so nothing graphics related (Path, PathEffect, Paint, Shader, ...) may be built when the
 * state holders or [ComposeEditorUtils] are created.
 *
 * Runs in a fresh JVM, because other tests in this JVM may already have started Compose.
 */
class test_StateHolderBeforeWindow {

    object CreateStateHoldersMain {
        @JvmStatic
        fun main(args: Array<String>) {
            val editor = CodeEditorStateHolder("hello world")
            editor.addTextMarker(0, 5, SpanStyle(color = Color.Red), TextDecorationStyle.SQUIGGLY)
            editor.addTextMarker(6, 5, SpanStyle(color = Color.Blue), TextDecorationStyle.STRAIGHT)
            val viewer = CodeViewerStateHolder("hello world")
            viewer.addTextMarker(0, 5, SpanStyle(color = Color.Red), TextDecorationStyle.SQUIGGLY)
            // touch the shared painters too
            ComposeEditorUtils.STRAIGHT
            ComposeEditorUtils.SQUIGGLY
            println("STATE_HOLDERS_CREATED")
        }
    }

    @Test
    fun create_state_holders_before_any_window() {
        val java = File(System.getProperty("java.home"), "bin/java").path
        val process = ProcessBuilder(
            java, "-Djava.awt.headless=true", "-cp", System.getProperty("java.class.path"),
            CreateStateHoldersMain::class.java.name
        ).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        assertTrue(process.waitFor(60, TimeUnit.SECONDS), "process did not finish")
        assertEquals(0, process.exitValue(), "creating the state holders failed:\n$output")
        assertTrue(output.contains("STATE_HOLDERS_CREATED"), output)
    }
}
