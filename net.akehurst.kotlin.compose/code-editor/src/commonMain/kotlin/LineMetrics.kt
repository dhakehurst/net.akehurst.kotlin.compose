/**
 * Copyright (C) 2024 Dr. David H. Akehurst (http://dr.david.h.akehurst.net)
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

/**
 * Where the lines (split on '\n') of a text start and finish.
 * Built in one pass over the text (a String is searched with indexOf, which is much faster than going
 * through a regular expression or a CharSequence one character at a time); lookups are binary searches.
 */
class LineMetrics(
    initialText: CharSequence
) {
    companion object {
        /**
         * Matches a line end ('
         * '). Not used by this class.
         */
        val eol = Regex("\n")

        private fun eolPositions(text: CharSequence): IntArray {
            var result = IntArray(64)
            var count = 0
            fun add(p: Int) {
                if (count == result.size) result = result.copyOf(result.size * 2)
                result[count++] = p
            }
            if (text is String) {
                var p = text.indexOf('\n')
                while (p >= 0) {
                    add(p)
                    p = text.indexOf('\n', p + 1)
                }
            } else {
                for (p in 0 until text.length) if (text[p] == '\n') add(p)
            }
            return result.copyOf(count)
        }
    }

    /** Positions of the '\n' characters, in order. */
    private val lineEndsAt: IntArray = eolPositions(initialText)

    /**
     * The number of lines (one more than the number of '
     * ').
     */
    val lineCount get() = lineEndsAt.size + 1

    /** The first position in the text, always 0. */
    val firstPosition = 0

    /** The position after the last character of the text. */
    var lastPosition = initialText.length; private set

    /**
     * The line (counted from 0) that [position] is on; a '
     * ' belongs to the line it ends.
     */
    fun lineForPosition(position: Int): Int {
        // the number of line ends before position (a '\n' at position itself ends the line position is on)
        var lo = 0
        var hi = lineEndsAt.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (lineEndsAt[mid] < position) lo = mid + 1 else hi = mid
        }
        return lo
    }

    /**
     * start of firstLine
     * finish of lastLine
     */
    fun viewEnds(firstLine: Int, lastLine: Int): Pair<Int, Int> = Pair(lineStart(firstLine), lineFinish(lastLine))

    /**
     * line start and finish
     */
    fun lineEnds(lineNumber: Int): Pair<Int, Int> = Pair(lineStart(lineNumber), lineFinish(lineNumber))

    /**
     * index/position in text where lineNumber starts (after previous line EOL)
     */
    private fun lineStart(lineNumber: Int) = when {
        0 == lineNumber -> 0
        lineNumber >= (lineCount) -> lastPosition
        else -> lineEndsAt[lineNumber - 1] + 1
    }

    /**
     * index/position in text where lineNumber finishes (before EOL)
     */
    private fun lineFinish(lineNumber: Int) = when {
        lineNumber >= (lineCount - 1) -> lastPosition
        else -> lineEndsAt[lineNumber]
    }
}
