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

import kotlin.test.Test
import kotlin.test.assertEquals

/** Checks LineMetrics against a plain reference that splits the text on '\n'. */
class test_LineMetrics {

    private fun check(text: String) {
        val lm = LineMetrics(text)
        val lines = text.split('\n')
        assertEquals(lines.size, lm.lineCount, "lineCount of '$text'")
        assertEquals(text.length, lm.lastPosition)
        var start = 0
        lines.forEachIndexed { i, line ->
            assertEquals(Pair(start, start + line.length), lm.lineEnds(i), "lineEnds($i) of '$text'")
            start += line.length + 1
        }
        // past the last line: the end of the text
        assertEquals(Pair(text.length, text.length), lm.lineEnds(lines.size))
        // a position is on the line whose start..finish (the '\n' included) holds it
        for (p in 0..text.length) {
            val expected = text.substring(0, p).count { it == '\n' }
            assertEquals(expected, lm.lineForPosition(p), "lineForPosition($p) of '$text'")
        }
        if (lines.size > 1) assertEquals(Pair(0, text.length), lm.viewEnds(0, lines.size - 1))
    }

    @Test
    fun empty() = check("")

    @Test
    fun one_line() = check("abc")

    @Test
    fun several_lines() = check("ab\ncde\n\nf")

    @Test
    fun trailing_newline() = check("ab\ncd\n")

    @Test
    fun only_newlines() = check("\n\n\n")

    @Test
    fun windows_line_ends_keep_the_cr_in_the_line() = check("ab\r\ncd\r\n")

    @Test
    fun char_sequence_is_the_same_as_string() {
        val text = "one\ntwo\n\nthree"
        val a = LineMetrics(text)
        val b = LineMetrics(StringBuilder(text))
        for (i in 0..a.lineCount) assertEquals(a.lineEnds(i), b.lineEnds(i))
        for (p in 0..text.length) assertEquals(a.lineForPosition(p), b.lineForPosition(p))
    }

    @Test
    fun large_text() {
        val text = (0 until 20_000).joinToString("\n") { "line $it" }
        val lm = LineMetrics(text)
        assertEquals(20_000, lm.lineCount)
        val start = text.indexOf("line 12345")
        assertEquals(12345, lm.lineForPosition(start))
        assertEquals(Pair(start, start + "line 12345".length), lm.lineEnds(12345))
    }
}
