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

import net.akehurst.kotlin.compose.layout.graph.EdgeContentPosition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The diagram frame, and rungs that end on the frame, on a group or at a free point. */
class test_LadderRungEnds {

    private val config = LadderLayoutConfig()
    private val engine = LadderLayoutEngine(config)
    private val header = LadderSize(80.0, 30.0)
    private val frameLabel = LadderSize(60.0, 16.0)

    private fun rails(vararg ids: String) = ids.map { LadderRail(it) }

    private fun sizes(
        rails: List<String>,
        rungLabels: Map<String, Map<EdgeContentPosition, LadderSize>> = emptyMap(),
        groupLabels: Map<String, LadderSize> = emptyMap(),
        frame: LadderSize? = null,
    ) = LadderMeasuredSizes(rails.associateWith { header }, rungLabels, groupLabels, emptyMap(), frame)

    private fun label(width: Double) = mapOf(EdgeContentPosition.MIDDLE to LadderSize(width, 16.0))

    private fun LadderRect.contains(o: LadderRect) = left <= o.left + 1e-9 && o.right <= right + 1e-9 && top <= o.top + 1e-9 && o.bottom <= bottom + 1e-9

    private fun LadderLayoutResult.allRects(): List<LadderRect> = rails.map { it.header } + bars.map { it.rect } + groups.map { it.rect } +
        rungs.flatMap { r -> r.labels.values + r.points.map { LadderRect(it.x, it.y, it.x, it.y) } }

    private val left = LadderRungEnd.Frame(LadderSide.LEFT)
    private val right = LadderRungEnd.Frame(LadderSide.RIGHT)
    private fun rail(id: String) = LadderRungEnd.Rail(id)

    // ── Frame ───────────────────────────────────────────────────────────────

    @Test
    fun string_constructor_is_a_rung_between_rails() {
        val r = LadderRung("m", "a", "b")
        assertEquals(LadderRungEnd.Rail("a"), r.from)
        assertEquals(LadderRungEnd.Rail("b"), r.to)
        assertTrue(LadderRung("s", "a", "a").isSelf)
        assertTrue(!LadderRung("f", LadderRungEnd.Free(LadderSide.RIGHT), LadderRungEnd.Free(LadderSide.RIGHT)).isSelf)
    }

    @Test
    fun no_frame_label_means_no_frame() {
        val model = LadderModel(rails("a", "b"), listOf(LadderRung("m", "a", "b")))
        val result = engine.layout(model, sizes(listOf("a", "b")))
        assertNull(result.frame)
        assertEquals(0.0, result.rails[0].header.left, 1e-9)
        assertEquals(0.0, result.rails[0].header.top, 1e-9)
    }

    @Test
    fun frame_is_round_everything_with_its_tab_at_the_top_left() {
        val model = LadderModel(
            rails("a", "b"),
            listOf(
                LadderRung("m", "a", "b"),
                LadderGroup("g", listOf("a", "b"), listOf(LadderGroupPart("p", listOf(LadderRung("s", "b", "b"))))),
            )
        )
        val result = engine.layout(model, sizes(listOf("a", "b"), rungLabels = mapOf("m" to label(50.0)), frame = frameLabel))
        val f = result.frame!!
        // The frame is the whole diagram.
        assertEquals(0.0, f.rect.left, 1e-9)
        assertEquals(0.0, f.rect.top, 1e-9)
        assertEquals(result.width, f.rect.right, 1e-9)
        assertEquals(result.height, f.rect.bottom, 1e-9)
        result.allRects().forEach { assertTrue(f.rect.contains(it), "$it not inside the frame ${f.rect}") }
        // Space between the frame and what is in it.
        assertTrue(result.rails[0].header.left - f.rect.left >= config.framePadding - 1e-9)
        assertTrue(f.rect.bottom - result.rails[0].lineBottom >= config.framePadding - 1e-9)
        // Tab at the top left, label inside it, rail headers below it.
        assertEquals(f.rect.left, f.tab.left, 1e-9)
        assertEquals(f.rect.top, f.tab.top, 1e-9)
        assertTrue(f.tab.contains(f.label))
        assertEquals(frameLabel.width, f.label.width, 1e-9)
        assertEquals(frameLabel.width + 2 * config.tabPadding + config.tabCorner, f.tab.width, 1e-9)
        result.rails.forEach { assertTrue(it.header.top >= f.tab.bottom + config.framePadding - 1e-9, "header ${it.header} not below tab ${f.tab}") }
    }

    @Test
    fun frame_is_at_least_as_wide_as_its_tab() {
        val model = LadderModel(rails("a"), emptyList())
        val result = engine.layout(model, sizes(listOf("a"), frame = LadderSize(400.0, 16.0)))
        val f = result.frame!!
        assertTrue(f.rect.width >= f.tab.width - 1e-9)
        assertEquals(result.width, f.rect.width, 1e-9)
    }

    @Test
    fun frame_moves_the_diagram_but_not_its_shape() {
        val model = LadderModel(rails("a", "b"), listOf(LadderRung("m", "a", "b"), LadderRung("n", "b", "a")))
        val plain = engine.layout(model, sizes(listOf("a", "b")))
        val framed = engine.layout(model, sizes(listOf("a", "b"), frame = frameLabel))
        val dx = framed.rails[0].x - plain.rails[0].x
        val dy = framed.rails[0].lineTop - plain.rails[0].lineTop
        assertEquals(plain.rails.map { it.x + dx }, framed.rails.map { it.x })
        assertEquals(plain.rungs.map { r -> r.points.map { it.y + dy } }, framed.rungs.map { r -> r.points.map { it.y } })
    }

    // ── Frame ends (gates of the diagram) ───────────────────────────────────

    @Test
    fun rungs_to_the_frame_meet_its_left_and_right_edges() {
        val model = LadderModel(
            rails("a", "b"),
            listOf(LadderRung("in", left, rail("a")), LadderRung("call", "a", "b"), LadderRung("out", rail("b"), right))
        )
        val result = engine.layout(model, sizes(listOf("a", "b"), frame = frameLabel))
        val f = result.frame!!.rect
        val r = result.rungs.associateBy { it.rungId }
        assertEquals(listOf("in", "call", "out"), result.rungs.map { it.rungId })
        val inLine = r.getValue("in").points
        assertEquals(f.left, inLine.first().x, 1e-9)
        assertEquals(result.rails[0].x, inLine.last().x, 1e-9)
        val outLine = r.getValue("out").points
        assertEquals(result.rails[1].x, outLine.first().x, 1e-9)
        assertEquals(f.right, outLine.last().x, 1e-9)
        assertEquals(inLine.first().y, inLine.last().y, 1e-9)
    }

    @Test
    fun rung_from_the_frame_leaves_room_for_its_texts() {
        val model = LadderModel(rails("a", "b"), listOf(LadderRung("in", left, rail("b"))))
        val texts = mapOf(EdgeContentPosition.START to LadderSize(30.0, 14.0), EdgeContentPosition.MIDDLE to LadderSize(300.0, 16.0))
        val result = engine.layout(model, sizes(listOf("a", "b"), rungLabels = mapOf("in" to texts), frame = frameLabel))
        val rung = result.rungs.single()
        val (start, end) = rung.points
        assertEquals(result.frame!!.rect.left, start.x, 1e-9)
        assertTrue(end.x - start.x >= 30.0 + 300.0 + 2 * config.labelMargin - 1e-9, "line too short: ${rung.points}")
        // The gate's name (a START text) is beside the frame end, the MIDDLE text is centred.
        val gateName = rung.labels.getValue(EdgeContentPosition.START)
        assertEquals(start.x + config.labelMargin, gateName.left, 1e-9)
        assertEquals(start.y - config.labelGap, gateName.bottom, 1e-9)
        result.rungs.single().labels.values.forEach { assertTrue(it.left >= start.x - 1e-9 && it.right <= end.x + 1e-9, "$it outside the line") }
    }

    @Test
    fun without_a_frame_frame_ends_are_on_the_outer_boundary() {
        val model = LadderModel(
            rails("a", "b"),
            listOf(
                LadderRung("in", left, rail("b")),
                LadderRung("s", "b", "b"),
                LadderRung("out", rail("a"), right),
            )
        )
        val result = engine.layout(model, sizes(listOf("a", "b")))
        assertNull(result.frame)
        val r = result.rungs.associateBy { it.rungId }
        assertEquals(0.0, r.getValue("in").points.first().x, 1e-9)
        assertEquals(result.width, r.getValue("out").points.last().x, 1e-9)
        // The outer boundary is outside everything else, including the self-rung.
        val selfRight = r.getValue("s").points.maxOf { it.x }
        assertTrue(r.getValue("out").points.last().x >= selfRight)
        assertTrue(r.getValue("in").points.first().x <= result.rails[0].header.left)
    }

    @Test
    fun frame_ends_meet_a_bar_edge_at_the_rail() {
        val model = LadderModel(
            rails("a"),
            listOf(LadderRung("in", left, rail("a")), LadderBarStart("busy", "a"), LadderRung("out", rail("a"), right), LadderBarEnd("busy"))
        )
        val result = engine.layout(model, sizes(listOf("a"), frame = frameLabel))
        val bar = result.bars.single().rect
        val r = result.rungs.associateBy { it.rungId }
        assertEquals(bar.left, r.getValue("in").points.last().x, 1e-9)
        assertEquals(bar.right, r.getValue("out").points.first().x, 1e-9)
    }

    // ── Group ends (gates of a group) ───────────────────────────────────────

    @Test
    fun rungs_from_inside_a_group_meet_its_edges() {
        val g = LadderGroup(
            "g",
            listOf("b", "c"),
            listOf(
                LadderGroupPart(
                    "p",
                    listOf(
                        LadderRung("inL", LadderRungEnd.Group("g", LadderSide.LEFT), rail("b")),
                        LadderRung("outR", rail("c"), LadderRungEnd.Group("g", LadderSide.RIGHT)),
                        LadderRung("outL", rail("c"), LadderRungEnd.Group("g", LadderSide.LEFT)),
                    )
                )
            )
        )
        val model = LadderModel(rails("a", "b", "c", "d"), listOf(g))
        val result = engine.layout(model, sizes(listOf("a", "b", "c", "d")))
        assertEquals(emptyList(), model.validate())
        val box = result.groups.single().rect
        val r = result.rungs.associateBy { it.rungId }
        assertEquals(box.left, r.getValue("inL").points.first().x, 1e-9)
        assertEquals(result.rails[1].x, r.getValue("inL").points.last().x, 1e-9)
        assertEquals(box.right, r.getValue("outR").points.last().x, 1e-9)
        assertEquals(box.left, r.getValue("outL").points.last().x, 1e-9)
        assertEquals(result.rails[2].x, r.getValue("outL").points.first().x, 1e-9)
        r.values.forEach { assertTrue(it.points.first().y in box.top..box.bottom) }
    }

    @Test
    fun rungs_from_outside_a_group_meet_its_edges() {
        val g = LadderGroup(
            "g",
            listOf("b"),
            listOf(
                LadderGroupPart(
                    "p",
                    listOf(
                        LadderRung("fromA", rail("a"), LadderRungEnd.Group("g", LadderSide.LEFT)),
                        LadderRung("toC", LadderRungEnd.Group("g", LadderSide.RIGHT), rail("c")),
                    )
                )
            )
        )
        val model = LadderModel(rails("a", "b", "c"), listOf(g))
        val result = engine.layout(model, sizes(listOf("a", "b", "c")))
        val box = result.groups.single().rect
        val r = result.rungs.associateBy { it.rungId }
        assertEquals(listOf(result.rails[0].x, box.left), r.getValue("fromA").points.map { it.x })
        assertEquals(listOf(box.right, result.rails[2].x), r.getValue("toC").points.map { it.x })
    }

    @Test
    fun group_end_leaves_room_for_the_rung_texts() {
        // From the group's own rail, and from a rail outside it.
        fun model(railOfRung: String) = LadderModel(
            rails("a", "b", "c"),
            listOf(
                LadderGroup(
                    "g", listOf("b", "c"),
                    listOf(LadderGroupPart("p", listOf(LadderRung("m", rail(railOfRung), LadderRungEnd.Group("g", LadderSide.LEFT)))))
                )
            )
        )
        listOf("a", "b", "c").forEach { railId ->
            val result = engine.layout(model(railId), sizes(listOf("a", "b", "c"), rungLabels = mapOf("m" to label(200.0))))
            val (s, e) = result.rungs.single().points
            assertTrue(kotlin.math.abs(e.x - s.x) >= 200.0 + 2 * config.labelMargin - 1e-9, "from $railId: line too short: $s $e")
            assertEquals(result.groups.single().rect.left, e.x, 1e-9)
        }
    }

    @Test
    fun outer_group_reaches_past_a_group_end_on_an_inner_group() {
        val inner = LadderGroup(
            "inner", listOf("a"),
            listOf(LadderGroupPart("ip", listOf(LadderRung("m", LadderRungEnd.Group("inner", LadderSide.LEFT), rail("a")))))
        )
        val outer = LadderGroup("outer", listOf("a", "b"), listOf(LadderGroupPart("op", listOf(inner))))
        val result = engine.layout(LadderModel(rails("a", "b"), listOf(outer)), sizes(listOf("a", "b"), rungLabels = mapOf("m" to label(150.0))))
        val g = result.groups.associateBy { it.groupId }
        assertTrue(g.getValue("outer").rect.left < g.getValue("inner").rect.left)
        assertEquals(g.getValue("inner").rect.left, result.rungs.single().points.first().x, 1e-9)
    }

    // ── Free ends (lost and found) ──────────────────────────────────────────

    @Test
    fun free_ends_are_a_fixed_distance_beside_the_rail() {
        val model = LadderModel(
            rails("a", "b"),
            listOf(
                LadderRung("lost", rail("b"), LadderRungEnd.Free(LadderSide.RIGHT)),
                LadderRung("found", LadderRungEnd.Free(LadderSide.LEFT), rail("a")),
            )
        )
        val result = engine.layout(model, sizes(listOf("a", "b")))
        val r = result.rungs.associateBy { it.rungId }
        val ax = result.rails[0].x
        val bx = result.rails[1].x
        assertEquals(listOf(bx, bx + config.freeRungLength), r.getValue("lost").points.map { it.x })
        assertEquals(listOf(ax - config.freeRungLength, ax), r.getValue("found").points.map { it.x })
        // Free ends count towards the size of the diagram.
        assertEquals(0.0, r.getValue("found").points.first().x, 1e-9)
        assertTrue(result.width >= r.getValue("lost").points.last().x - 1e-9)
    }

    @Test
    fun free_end_is_further_out_when_its_texts_need_it_and_pushes_the_next_rail_away() {
        val model = LadderModel(rails("a", "b"), listOf(LadderRung("lost", rail("a"), LadderRungEnd.Free(LadderSide.RIGHT))))
        val result = engine.layout(model, sizes(listOf("a", "b"), rungLabels = mapOf("lost" to label(200.0))))
        val (s, e) = result.rungs.single().points
        assertEquals(200.0 + 2 * config.labelMargin, e.x - s.x, 1e-9)
        assertTrue(result.rails[1].x - e.x >= config.groupGap - 1e-9, "rail b at ${result.rails[1].x} too close to the free end ${e.x}")
    }

    @Test
    fun free_end_starts_at_the_bar_edge() {
        val model = LadderModel(
            rails("a"),
            listOf(LadderBarStart("busy", "a"), LadderRung("lost", rail("a"), LadderRungEnd.Free(LadderSide.RIGHT)), LadderBarEnd("busy"))
        )
        val result = engine.layout(model, sizes(listOf("a")))
        val bar = result.bars.single().rect
        assertEquals(listOf(bar.right, bar.right + config.freeRungLength), result.rungs.single().points.map { it.x })
    }

    @Test
    fun group_reaches_past_free_ends_inside_it() {
        val g = LadderGroup(
            "g", listOf("a", "b"),
            listOf(
                LadderGroupPart(
                    "p",
                    listOf(
                        LadderRung("found", LadderRungEnd.Free(LadderSide.LEFT), rail("a")),
                        LadderRung("lost", rail("b"), LadderRungEnd.Free(LadderSide.RIGHT)),
                    )
                )
            )
        )
        val result = engine.layout(LadderModel(rails("a", "b", "c"), listOf(g)), sizes(listOf("a", "b", "c")))
        val box = result.groups.single().rect
        val r = result.rungs.associateBy { it.rungId }
        assertTrue(box.left < r.getValue("found").points.first().x)
        assertTrue(box.right > r.getValue("lost").points.last().x)
        assertTrue(result.rails[2].x > box.right)
    }

    // ── validate() and bad models ───────────────────────────────────────────

    @Test
    fun validate_reports_unknown_groups_and_rungs_without_a_rail() {
        val model = LadderModel(
            rails("a"),
            listOf(
                LadderRung("g", rail("a"), LadderRungEnd.Group("nope", LadderSide.LEFT)),
                LadderRung("x", left, LadderRungEnd.Free(LadderSide.RIGHT)),
                LadderRung("ok1", left, rail("a")),
                LadderRung("ok2", rail("a"), LadderRungEnd.Free(LadderSide.LEFT)),
            )
        )
        val problems = model.validate()
        assertEquals(listOf("g", "x"), problems.map { it.eventId }, "$problems")
        assertTrue("unknown group 'nope'" in problems[0].message)
        assertTrue("no rail" in problems[1].message)
    }

    @Test
    fun validate_reports_a_group_end_on_a_rung_outside_that_group() {
        val inner = LadderGroup(
            "inner",
            listOf("a"),
            listOf(LadderGroupPart("ip", listOf(LadderRung("deep", rail("a"), LadderRungEnd.Group("outer", LadderSide.LEFT)))))
        )
        val outer = LadderGroup("outer", listOf("a"), listOf(LadderGroupPart("op", listOf(inner))))
        val other = LadderGroup("other", listOf("a"), listOf(LadderGroupPart("xp", emptyList())))
        val model = LadderModel(
            rails("a"),
            listOf(outer, other, LadderRung("after", rail("a"), LadderRungEnd.Group("outer", LadderSide.RIGHT)))
        )
        val problems = model.validate()
        assertEquals(listOf("after"), problems.map { it.eventId }, "$problems")
        assertTrue("not inside it" in problems.single().message)
    }

    @Test
    fun frame_end_without_frame_or_texts_is_at_least_the_free_length() {
        val model = LadderModel(rails("a"), listOf(LadderRung("in", left, rail("a")), LadderRung("out", rail("a"), right)))
        val result = engine.layout(model, LadderMeasuredSizes(mapOf("a" to LadderSize(20.0, 30.0))))
        result.rungs.forEach { r ->
            val (s, e) = r.points
            assertTrue(kotlin.math.abs(e.x - s.x) >= config.freeRungLength - 1e-9, "${r.rungId} too short: ${r.points}")
        }
    }

    @Test
    fun bad_rungs_are_skipped_and_the_rest_drawn() {
        val model = LadderModel(
            rails("a"),
            listOf(
                LadderRung("g", rail("a"), LadderRungEnd.Group("nope", LadderSide.LEFT)),
                LadderRung("x", left, right),
                LadderRung("u", rail("zz"), right),
                LadderRung("ok", left, rail("a")),
            )
        )
        val result = engine.layout(model, sizes(listOf("a")))
        assertEquals(listOf("ok"), result.rungs.map { it.rungId })
    }
}
