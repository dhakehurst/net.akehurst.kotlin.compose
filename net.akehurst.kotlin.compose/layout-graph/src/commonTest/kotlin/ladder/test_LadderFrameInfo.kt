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

package net.akehurst.kotlin.compose.layout.ladder

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Information tabs in the corners of the diagram frame. */
class test_LadderFrameInfo {

    private val config = LadderLayoutConfig()
    private val engine = LadderLayoutEngine(config)
    private val header = LadderSize(80.0, 30.0)
    private val frameLabel = LadderSize(60.0, 16.0)
    private val eps = 1e-9

    private val left = LadderRungEnd.Frame(LadderSide.LEFT)
    private val right = LadderRungEnd.Frame(LadderSide.RIGHT)

    private fun model() = LadderModel(
        listOf(LadderRail("a"), LadderRail("b")),
        listOf(LadderRung("in", left, LadderRungEnd.Rail("a")), LadderRung("m", "a", "b"), LadderRung("out", LadderRungEnd.Rail("b"), right))
    )

    private fun sizes(frame: LadderSize? = frameLabel, info: Map<LadderFrameCorner, LadderSize> = emptyMap()) =
        LadderMeasuredSizes(railHeaders = mapOf("a" to header, "b" to header), frameLabel = frame, frameInfo = info)

    private fun tabSize(content: LadderSize) = LadderSize(content.width + 2 * config.tabPadding + config.tabCorner, content.height + 2 * config.tabPadding)

    private fun LadderRect.contains(o: LadderRect) = left <= o.left + eps && o.right <= right + eps && top <= o.top + eps && o.bottom <= bottom + eps

    private fun LadderRect.overlaps(o: LadderRect) = left < o.right - eps && o.left < right - eps && top < o.bottom - eps && o.top < bottom - eps

    @Test
    fun no_info_tabs_by_default() {
        val f = engine.layout(model(), sizes()).frame!!
        assertTrue(f.info.isEmpty())
    }

    @Test
    fun info_is_ignored_without_a_frame() {
        val plain = engine.layout(model(), sizes(frame = null))
        val withInfo = engine.layout(model(), sizes(frame = null, info = mapOf(LadderFrameCorner.BOTTOM_RIGHT to LadderSize(50.0, 40.0))))
        assertEquals(plain, withInfo)
    }

    @Test
    fun each_tab_is_in_its_corner_with_its_content_inside_it() {
        val info = mapOf(
            LadderFrameCorner.TOP_RIGHT to LadderSize(40.0, 16.0),
            LadderFrameCorner.BOTTOM_LEFT to LadderSize(30.0, 12.0),
            LadderFrameCorner.BOTTOM_RIGHT to LadderSize(50.0, 20.0),
        )
        val f = engine.layout(model(), sizes(info = info)).frame!!
        assertEquals(info.keys, f.info.keys)
        info.forEach { (corner, content) ->
            val t = f.info.getValue(corner)
            assertEquals(tabSize(content).width, t.tab.width, eps)
            assertEquals(tabSize(content).height, t.tab.height, eps)
            assertEquals(content.width, t.label.width, eps)
            assertEquals(content.height, t.label.height, eps)
            assertTrue(t.tab.contains(t.label), "$corner label ${t.label} not in tab ${t.tab}")
            assertTrue(f.rect.contains(t.tab), "$corner tab ${t.tab} not in frame ${f.rect}")
            assertTrue(!t.tab.overlaps(f.tab), "$corner tab ${t.tab} overlaps the name tab ${f.tab}")
        }
        val tr = f.info.getValue(LadderFrameCorner.TOP_RIGHT)
        val bl = f.info.getValue(LadderFrameCorner.BOTTOM_LEFT)
        val br = f.info.getValue(LadderFrameCorner.BOTTOM_RIGHT)
        assertEquals(f.rect.right, tr.tab.right, eps)
        assertEquals(f.rect.top, tr.tab.top, eps)
        assertEquals(f.rect.left, bl.tab.left, eps)
        assertEquals(f.rect.bottom, bl.tab.bottom, eps)
        assertEquals(f.rect.right, br.tab.right, eps)
        assertEquals(f.rect.bottom, br.tab.bottom, eps)
        // The content is on the side away from the cut corner.
        assertEquals(tr.tab.right - config.tabPadding, tr.label.right, eps)
        assertEquals(bl.tab.left + config.tabPadding, bl.label.left, eps)
        assertEquals(br.tab.right - config.tabPadding, br.label.right, eps)
        assertTrue(!bl.tab.overlaps(br.tab))
    }

    @Test
    fun frame_is_as_wide_as_the_tabs_along_its_top_and_along_its_bottom() {
        val wide = LadderSize(300.0, 16.0)
        listOf(
            mapOf(LadderFrameCorner.TOP_RIGHT to wide),
            mapOf(LadderFrameCorner.BOTTOM_LEFT to wide, LadderFrameCorner.BOTTOM_RIGHT to wide),
        ).forEach { info ->
            val result = engine.layout(model(), sizes(info = info))
            val f = result.frame!!
            val top = f.tab.width + (f.info[LadderFrameCorner.TOP_RIGHT]?.tab?.width ?: 0.0)
            val bottom = (f.info[LadderFrameCorner.BOTTOM_LEFT]?.tab?.width ?: 0.0) + (f.info[LadderFrameCorner.BOTTOM_RIGHT]?.tab?.width ?: 0.0)
            assertEquals(maxOf(top, bottom), f.rect.width, eps, "$info")
            assertEquals(result.width, f.rect.width, eps)
            // The rungs to the right edge of the frame reach it.
            assertEquals(f.rect.right, result.rungs.first { "out" == it.rungId }.points.last().x, eps)
        }
    }

    @Test
    fun rail_headers_start_below_the_taller_top_tab() {
        val tall = LadderSize(40.0, 50.0)
        val result = engine.layout(model(), sizes(info = mapOf(LadderFrameCorner.TOP_RIGHT to tall)))
        val f = result.frame!!
        val tr = f.info.getValue(LadderFrameCorner.TOP_RIGHT)
        assertTrue(tr.tab.height > f.tab.height)
        result.rails.forEach { assertEquals(tr.tab.bottom + config.framePadding, it.header.top, eps) }
    }

    @Test
    fun frame_grows_at_the_bottom_by_the_taller_bottom_tab() {
        val plain = engine.layout(model(), sizes()).frame!!
        val bl = LadderSize(30.0, 10.0)
        val br = LadderSize(30.0, 24.0)
        val result = engine.layout(model(), sizes(info = mapOf(LadderFrameCorner.BOTTOM_LEFT to bl, LadderFrameCorner.BOTTOM_RIGHT to br)))
        val f = result.frame!!
        assertEquals(plain.rect.height + tabSize(br).height, f.rect.height, eps)
        result.rails.forEach { assertEquals(f.rect.bottom - tabSize(br).height - config.framePadding, it.lineBottom, eps) }
    }

    @Test
    fun rungs_to_the_frame_do_not_end_inside_a_tab() {
        val big = LadderSize(60.0, 40.0)
        val result = engine.layout(model(), sizes(info = LadderFrameCorner.entries.associateWith { big }))
        val f = result.frame!!
        val tabs = f.info.values.map { it.tab } + f.tab
        result.rungs.filter { it.from is LadderRungEnd.Frame || it.to is LadderRungEnd.Frame }.forEach { r ->
            val end = if (r.from is LadderRungEnd.Frame) r.points.first() else r.points.last()
            tabs.forEach { t ->
                assertTrue(end.y < t.top - eps || end.y > t.bottom + eps, "rung ${r.rungId} ends at $end inside tab $t")
            }
        }
    }

    @Test
    fun scaling_and_moving_apply_to_the_info_tabs() {
        val f = engine.layout(model(), sizes(info = mapOf(LadderFrameCorner.BOTTOM_RIGHT to LadderSize(30.0, 10.0)))).frame!!
        val t = f.info.getValue(LadderFrameCorner.BOTTOM_RIGHT)
        assertEquals(t.tab.scaledBy(2.0), f.scaledBy(2.0).info.getValue(LadderFrameCorner.BOTTOM_RIGHT).tab)
        assertEquals(t.label.translated(3.0, 4.0), f.translated(3.0, 4.0).info.getValue(LadderFrameCorner.BOTTOM_RIGHT).label)
    }
}
