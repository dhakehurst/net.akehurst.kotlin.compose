package net.akehurst.kotlin.compose.layout.ladder

import net.akehurst.kotlin.compose.layout.graph.EdgeContentPosition
import net.akehurst.kotlin.compose.layout.graph.GraphPoint
import net.akehurst.kotlin.compose.layout.graph.scaledBy
import kotlin.math.max
import kotlin.math.min

/** A width and height, in dp. */
data class LadderSize(val width: Double, val height: Double) {
    companion object {
        /** No size. */
        val ZERO = LadderSize(0.0, 0.0)
    }
}

/** A rectangle, in dp. */
data class LadderRect(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    /** right - left. */
    val width: Double get() = right - left

    /** bottom - top. */
    val height: Double get() = bottom - top

    /** This rectangle moved by [dx] and [dy]. */
    fun translated(dx: Double, dy: Double) = LadderRect(left + dx, top + dy, right + dx, bottom + dy)

    /** This rectangle with every coordinate multiplied by [f]. */
    fun scaledBy(f: Double) = LadderRect(left * f, top * f, right * f, bottom * f)
}

/** Spacing used by [LadderLayoutEngine]. All values are in dp. */
data class LadderLayoutConfig(
    /** Smallest horizontal space between the header boxes of neighbouring rails. */
    val railGap: Double = 40.0,
    /** Space between the bottom of the headers and the first event. */
    val headerGap: Double = 16.0,
    /** Smallest vertical distance from one rung (or the top of a group part) to the next rung. */
    val rungSpacing: Double = 28.0,
    /** Space between a rung's line and its texts, and between the texts. */
    val labelGap: Double = 4.0,
    /** Horizontal space kept between a rung's texts and the rails at its ends. */
    val labelMargin: Double = 8.0,
    /** How far a self-rung loops out to the right of its rail (or bar). */
    val selfRungWidth: Double = 30.0,
    /** Vertical distance between the outgoing and returning lines of a self-rung. */
    val selfRungHeight: Double = 20.0,
    /** Width of a bar. */
    val barWidth: Double = 12.0,
    /** How far a nested bar is moved right from the bar it is in. */
    val barNestOffset: Double = 6.0,
    /** Smallest height of a bar. */
    val minBarHeight: Double = 16.0,
    /** How far a group box reaches out past its leftmost and rightmost rails. */
    val groupMargin: Double = 16.0,
    /** Extra reach for each level of groups nested inside a group, so nested boxes do not touch. */
    val groupNestStep: Double = 8.0,
    /** Space above and below a group. */
    val groupGap: Double = 8.0,
    /** Space at the bottom of each group part, below its last event. */
    val groupPartPadding: Double = 8.0,
    /** Space around a group's label inside its tab, and around group part labels. */
    val tabPadding: Double = 4.0,
    /** Size of the cut corner at the bottom right of a group's tab. */
    val tabCorner: Double = 8.0,
    /** Space below the last event, down to the end of the rail lines. */
    val bottomGap: Double = 16.0,
    /** Length of a rung with a [LadderRungEnd.Free] end (lost or found), unless its texts need more. */
    val freeRungLength: Double = 40.0,
    /** Space between the diagram frame and what is inside it: between the taller top tab and the rail headers, and above the taller bottom tab. */
    val framePadding: Double = 16.0,
)

/** Sizes of the caller's content, measured by the view, in dp. Missing entries count as zero size. */
data class LadderMeasuredSizes(
    /** Each rail's header, by rail id. */
    val railHeaders: Map<String, LadderSize> = emptyMap(),
    /** Each rung's texts at each position, stacked as the view draws them. */
    val rungLabels: Map<String, Map<EdgeContentPosition, LadderSize>> = emptyMap(),
    /** Each group's label, by group id. */
    val groupLabels: Map<String, LadderSize> = emptyMap(),
    /** Each group part's label, by part id. */
    val groupPartLabels: Map<String, LadderSize> = emptyMap(),
    /** The label of the diagram frame. Null when there is no frame. */
    val frameLabel: LadderSize? = null,
    /** The content of each information tab of the frame, by corner. Ignored when there is no frame. */
    val frameInfo: Map<LadderFrameCorner, LadderSize> = emptyMap(),
)

/** Where the layout put a rail, in dp. */
data class LadderRailLayout(
    /** The rail's id. */
    val railId: String,
    /** Centre of the rail. */
    val x: Double,
    /** Where the rail's header goes. */
    val header: LadderRect,
    /** The dashed line runs from [lineTop] to [lineBottom] at [x]. */
    val lineTop: Double,
    /** See [lineTop]. */
    val lineBottom: Double,
)

/** Where the layout put a rung, in dp. */
data class LadderRungLayout(
    /** The rung's id. */
    val rungId: String,
    /** Where the rung starts. */
    val from: LadderRungEnd,
    /** Where the rung ends (the same as [from] for a self-rung). */
    val to: LadderRungEnd,
    /** The line, from start to end: four points for a self-rung, otherwise two. */
    val points: List<GraphPoint>,
    /** Where each position's texts go. */
    val labels: Map<EdgeContentPosition, LadderRect>,
)

/** Where the layout put a bar, in dp. */
data class LadderBarLayout(
    /** The bar's id. */
    val barId: String,
    /** The rail the bar is on. */
    val railId: String,
    /** 0 for a bar directly on the rail, 1 for a bar inside it, and so on. */
    val depth: Int,
    /** The bar's rectangle. */
    val rect: LadderRect,
)

/** Where the layout put one part of a group, in dp. */
data class LadderGroupPartLayout(
    /** The part's id. */
    val partId: String,
    /** The part's area inside the group. */
    val rect: LadderRect,
    /** Where the part's label goes, if it has one. */
    val label: LadderRect?,
)

/** Where the layout put a group, in dp. */
data class LadderGroupLayout(
    /** The group's id. */
    val groupId: String,
    /** 0 for a top level group, 1 for a group inside a group, and so on. */
    val depth: Int,
    /** The group's box. */
    val rect: LadderRect,
    /** The tab at the top left, with a cut bottom right corner. */
    val tab: LadderRect,
    /** Where the group's label goes, inside [tab]. */
    val label: LadderRect,
    /** Its parts, top to bottom. */
    val parts: List<LadderGroupPartLayout>,
)

/** Where the layout put an information tab of the diagram frame, in dp. */
data class LadderFrameInfoLayout(
    /** The tab, in its corner of the frame, with its corner nearest the inside of the frame cut off. */
    val tab: LadderRect,
    /** Where the tab's content goes, inside [tab]. */
    val label: LadderRect,
) {
    /** This tab with every coordinate multiplied by [f]. */
    fun scaledBy(f: Double) = LadderFrameInfoLayout(tab.scaledBy(f), label.scaledBy(f))

    /** This tab moved by [dx] and [dy]. */
    fun translated(dx: Double, dy: Double) = LadderFrameInfoLayout(tab.translated(dx, dy), label.translated(dx, dy))
}

/** Where the layout put the diagram frame, in dp. */
data class LadderFrameLayout(
    /** The frame's rectangle, round everything else. */
    val rect: LadderRect,
    /** The tab at the top left, with a cut bottom right corner. */
    val tab: LadderRect,
    /** Where the frame's label goes, inside [tab]. */
    val label: LadderRect,
    /** The information tabs, by corner: only the corners that have one. */
    val info: Map<LadderFrameCorner, LadderFrameInfoLayout> = emptyMap(),
) {
    /** This frame with every coordinate multiplied by [f]. */
    fun scaledBy(f: Double) = LadderFrameLayout(rect.scaledBy(f), tab.scaledBy(f), label.scaledBy(f), info.mapValues { it.value.scaledBy(f) })

    /** This frame moved by [dx] and [dy]. */
    fun translated(dx: Double, dy: Double) =
        LadderFrameLayout(rect.translated(dx, dy), tab.translated(dx, dy), label.translated(dx, dy), info.mapValues { it.value.translated(dx, dy) })
}

/** The laid out diagram. Its top left corner is at (0, 0). */
data class LadderLayoutResult(
    /** Width of the whole diagram. */
    val width: Double,
    /** Height of the whole diagram. */
    val height: Double,
    /** The rails, left to right. */
    val rails: List<LadderRailLayout>,
    /** The rungs, in the order of the model's events. */
    val rungs: List<LadderRungLayout>,
    /** The bars. */
    val bars: List<LadderBarLayout>,
    /** Outer groups first, so drawing in order puts inner groups on top. */
    val groups: List<LadderGroupLayout>,
    /** The diagram frame, round everything else; null when there is none. */
    val frame: LadderFrameLayout? = null,
) {
    /** This result with every coordinate and length multiplied by [f] (the view uses it to convert dp to pixels). */
    fun scaledBy(f: Double) = LadderLayoutResult(
        width = width * f,
        height = height * f,
        rails = rails.map { it.copy(x = it.x * f, header = it.header.scaledBy(f), lineTop = it.lineTop * f, lineBottom = it.lineBottom * f) },
        rungs = rungs.map { r -> r.copy(points = r.points.map { it.scaledBy(f) }, labels = r.labels.mapValues { it.value.scaledBy(f) }) },
        bars = bars.map { it.copy(rect = it.rect.scaledBy(f)) },
        groups = groups.map { g ->
            g.copy(
                rect = g.rect.scaledBy(f), tab = g.tab.scaledBy(f), label = g.label.scaledBy(f),
                parts = g.parts.map { p -> p.copy(rect = p.rect.scaledBy(f), label = p.label?.scaledBy(f)) }
            )
        },
        frame = frame?.scaledBy(f),
    )
}

/**
 * Lays out a [LadderModel]: rails as columns spaced so headers and rung texts fit,
 * and events from top to bottom in the order given. Works in dp.
 */
class LadderLayoutEngine(
    private val config: LadderLayoutConfig = LadderLayoutConfig()
) {

    private val positions = listOf(EdgeContentPosition.START, EdgeContentPosition.MIDDLE, EdgeContentPosition.END)

    /**
     * Lays out [model] with the measured [sizes] of the caller's content; a frame is drawn round it when
     * [LadderMeasuredSizes.frameLabel] is given, with an information tab in each corner of [LadderMeasuredSizes.frameInfo].
     * Unknown rails, unknown groups and other problems that [LadderModel.validate] reports are skipped; the rest is drawn.
     */
    fun layout(model: LadderModel, sizes: LadderMeasuredSizes = LadderMeasuredSizes()): LadderLayoutResult {
        val c = config
        val railIds = model.rails.map { it.id }.distinct()
        val railIndex = railIds.withIndex().associate { it.value to it.index }
        val n = railIds.size
        val headerSize = railIds.map { sizes.railHeaders[it] ?: LadderSize.ZERO }

        // ── Horizontal: gaps between neighbouring rail centres ──────────────
        val groupInfo = mutableMapOf<String, GroupInfo>()
        collectGroups(model.events, 0, railIndex, groupInfo)

        // How far groups and self-rungs reach out to the left and right of each rail.
        val reachLeft = DoubleArray(n)
        val reachRight = DoubleArray(n)
        val spans = mutableListOf<Triple<Int, Int, Double>>() // from rail, to rail, distance needed between their centres
        val barReach = c.barWidth / 2 + maxBarDepth(model.events, railIndex) * c.barNestOffset

        fun selfExtent(rungId: String): Double {
            val labelWidth = rowWidth(sizes.rungLabels[rungId])
            return barReach + max(c.selfRungWidth, labelWidth + c.labelGap)
        }

        /** Length of a rung with a free end, from the bar edge to the free point. */
        fun freeLength(rungId: String): Double = max(c.freeRungLength, lineTextWidth(sizes.rungLabels[rungId]) + 2 * c.labelMargin)

        /** Length a rung from a rail to a frame or group edge needs, from the rail's centre, so its texts fit. */
        fun gateNeed(rungId: String): Double = barReach + lineTextWidth(sizes.rungLabels[rungId]) + 2 * c.labelMargin

        /** How far a rung reaches out from its rail on the outside of a group, beyond the rail's centre. */
        fun outsideExtent(rung: LadderRung): Double = if (rung.isSelf) selfExtent(rung.id) else barReach + freeLength(rung.id)

        val gateRungsByGroup = mutableMapOf<String, MutableList<Pair<Int, LadderSide>>>() // group id -> rail index, side
        val gateNeedByGroupAndRail = mutableMapOf<Triple<String, Int, LadderSide>, Double>()
        forEachEvent(model.events) { e ->
            if (e !is LadderRung) return@forEachEvent
            val ends = RungEnds.of(e, railIndex) ?: return@forEachEvent
            if (null != ends.otherRail) {
                val i = ends.rail
                val j = ends.otherRail
                if (i == j) {
                    reachRight[i] = max(reachRight[i], selfExtent(e.id) + c.labelMargin)
                } else {
                    val need = lineTextWidth(sizes.rungLabels[e.id]) + 2 * c.labelMargin + 2 * barReach
                    spans += Triple(min(i, j), max(i, j), need)
                }
            } else {
                when (val other = ends.other) {
                    is LadderRungEnd.Free -> when (other.side) {
                        LadderSide.LEFT -> reachLeft[ends.rail] = max(reachLeft[ends.rail], barReach + freeLength(e.id))
                        LadderSide.RIGHT -> reachRight[ends.rail] = max(reachRight[ends.rail], barReach + freeLength(e.id))
                    }
                    is LadderRungEnd.Group -> {
                        gateRungsByGroup.getOrPut(other.groupId) { mutableListOf() } += ends.rail to other.side
                        val key = Triple(other.groupId, ends.rail, other.side)
                        gateNeedByGroupAndRail[key] = max(gateNeedByGroupAndRail[key] ?: 0.0, gateNeed(e.id))
                    }
                    else -> Unit // frame ends: the frame is placed round everything else
                }
            }
        }
        // Inner groups first: an outer group reaches past every group inside it.
        groupInfo.values.sortedByDescending { it.depth }.forEach { g ->
            if (g.firstRail < 0) return@forEach
            var left = c.groupMargin
            var right = c.groupMargin
            g.rungsOutsideLastRail.forEach { right = max(right, outsideExtent(it) + c.groupPartPadding) }
            g.rungsOutsideFirstRail.forEach { left = max(left, outsideExtent(it) + c.groupPartPadding) }
            val inner = g.children.filter { it.firstRail >= 0 }
            inner.filter { it.firstRail == g.firstRail }.forEach { left = max(left, it.reachLeft + c.groupNestStep) }
            inner.filter { it.lastRail == g.lastRail }.forEach { right = max(right, it.reachRight + c.groupNestStep) }
            // Rungs to this group's edges from the rail the edge is beside.
            val gates = gateNeedByGroupAndRail.filterKeys { it.first == g.group.id }
            gates.forEach { (key, need) ->
                if (key.second == g.firstRail && LadderSide.LEFT == key.third) left = max(left, need)
                if (key.second == g.lastRail && LadderSide.RIGHT == key.third) right = max(right, need)
            }
            val labelNeed = groupLabelWidth(g.group, sizes)
            if (g.firstRail == g.lastRail) {
                right = max(right, labelNeed - left)
            } else {
                spans += Triple(g.firstRail, g.lastRail, labelNeed - left - right)
            }
            inner.filter { it.firstRail > g.firstRail }.forEach { spans += Triple(g.firstRail, it.firstRail, it.reachLeft + c.groupNestStep - left) }
            inner.filter { it.lastRail < g.lastRail }.forEach { spans += Triple(it.lastRail, g.lastRail, it.reachRight + c.groupNestStep - right) }
            // Rungs to this group's edges from other rails: the edge is at railX[first] - left or railX[last] + right.
            gates.forEach { (key, need) ->
                val k = key.second
                when (key.third) {
                    LadderSide.LEFT -> when {
                        k > g.firstRail -> spans += Triple(g.firstRail, k, need - left)
                        k < g.firstRail -> spans += Triple(k, g.firstRail, need + left)
                        else -> Unit
                    }
                    LadderSide.RIGHT -> when {
                        k < g.lastRail -> spans += Triple(k, g.lastRail, need - right)
                        k > g.lastRail -> spans += Triple(g.lastRail, k, need + right)
                        else -> Unit
                    }
                }
            }
            reachLeft[g.firstRail] = max(reachLeft[g.firstRail], left)
            reachRight[g.lastRail] = max(reachRight[g.lastRail], right)
            g.reachLeft = left
            g.reachRight = right
        }

        val gaps = DoubleArray(max(0, n - 1)) { i ->
            max(
                headerSize[i].width / 2 + headerSize[i + 1].width / 2 + c.railGap,
                reachRight[i] + reachLeft[i + 1] + c.groupGap
            )
        }
        spans.sortedBy { it.second - it.first }.forEach { (from, to, need) ->
            val have = (from until to).sumOf { gaps[it] }
            if (have < need) {
                val extra = (need - have) / (to - from)
                (from until to).forEach { gaps[it] += extra }
            }
        }
        val railX = DoubleArray(n)
        for (i in 1 until n) railX[i] = railX[i - 1] + gaps[i - 1]

        // ── Vertical: walk the events top to bottom ─────────────────────────
        val headerBottom = headerSize.maxOfOrNull { it.height } ?: 0.0
        val walk = VerticalWalk(c, sizes, railIndex, railX, groupInfo)
        walk.cursor = headerBottom + c.headerGap
        walk.events(model.events, 0)
        val bottom = walk.cursor + c.bottomGap
        walk.openBars.values.flatten().forEach { bar -> walk.bars += bar.copy(bottom = max(walk.cursor, bar.top + c.minBarHeight)) }

        // ── Rung end points, now all bars are known ─────────────────────────
        val barsByRail = walk.bars.groupBy { it.railId }
        fun barEdge(rail: String, y: Double, direction: Int): Double {
            val x = railX[railIndex.getValue(rail)]
            val bar = barsByRail[rail].orEmpty()
                .filter { it.top - 1e-6 <= y && y <= it.bottom + 1e-6 }
                .maxByOrNull { it.depth }
                ?: return x
            return x + bar.depth * c.barNestOffset + direction * c.barWidth / 2
        }

        fun straightRung(r: PlacedRung, xs: Double, xe: Double): LadderRungLayout {
            val labelSizes = sizes.rungLabels[r.id].orEmpty()
            val dir = if (xe >= xs) 1 else -1
            val labelBottom = r.y1 - c.labelGap
            val labels = positions.mapNotNull { p ->
                val s = labelSizes[p] ?: return@mapNotNull null
                val left = when (p) {
                    EdgeContentPosition.START -> if (dir > 0) xs + c.labelMargin else xs - c.labelMargin - s.width
                    EdgeContentPosition.END -> if (dir > 0) xe - c.labelMargin - s.width else xe + c.labelMargin
                    EdgeContentPosition.MIDDLE -> (xs + xe) / 2 - s.width / 2
                }
                p to LadderRect(left, labelBottom - s.height, left + s.width, labelBottom)
            }.toMap()
            return LadderRungLayout(r.id, r.from, r.to, listOf(GraphPoint(xs, r.y1), GraphPoint(xe, r.y1)), labels)
        }

        fun groupEdge(end: LadderRungEnd.Group): Double {
            val g = groupInfo.getValue(end.groupId)
            return when (end.side) {
                LadderSide.LEFT -> railX[g.firstRail] - g.reachLeft
                LadderSide.RIGHT -> railX[g.lastRail] + g.reachRight
            }
        }

        fun LadderSide.sign() = if (LadderSide.LEFT == this) -1 else 1

        /** Lays out a rung with a rail at one end and something else at [other], given the x of that other end. */
        fun railToPoint(r: PlacedRung, railId: String, otherX: Double, railIsFrom: Boolean): LadderRungLayout {
            val railCentre = railX[railIndex.getValue(railId)]
            val railEnd = barEdge(railId, r.y1, if (otherX >= railCentre) 1 else -1)
            return if (railIsFrom) straightRung(r, railEnd, otherX) else straightRung(r, otherX, railEnd)
        }

        val frameRungs = mutableListOf<PlacedRung>()
        val placedRungs = walk.rungs.mapNotNull { r ->
            val labelSizes = sizes.rungLabels[r.id].orEmpty()
            val fromRail = (r.from as? LadderRungEnd.Rail)?.railId
            val toRail = (r.to as? LadderRungEnd.Rail)?.railId
            when {
                r.isSelf -> {
                    val rail = fromRail!!
                    val xs = barEdge(rail, r.y1, +1)
                    val xe = barEdge(rail, r.y2, +1)
                    val loopX = railX[railIndex.getValue(rail)] + barReach + c.selfRungWidth
                    // Texts in one row above the outgoing line, left to right.
                    var left = xs + c.labelGap
                    val labels = positions.mapNotNull { p ->
                        val s = labelSizes[p] ?: return@mapNotNull null
                        val rect = LadderRect(left, r.y1 - c.labelGap - s.height, left + s.width, r.y1 - c.labelGap)
                        left += s.width + c.labelGap
                        p to rect
                    }.toMap()
                    LadderRungLayout(r.id, r.from, r.to, listOf(GraphPoint(xs, r.y1), GraphPoint(loopX, r.y1), GraphPoint(loopX, r.y2), GraphPoint(xe, r.y2)), labels)
                }
                null != fromRail && null != toRail -> {
                    val fromX = railX[railIndex.getValue(fromRail)]
                    val toX = railX[railIndex.getValue(toRail)]
                    val dir = if (toX > fromX) 1 else -1
                    straightRung(r, barEdge(fromRail, r.y1, dir), barEdge(toRail, r.y1, -dir))
                }
                else -> {
                    val railIsFrom = null != fromRail
                    val rail = fromRail ?: toRail!!
                    when (val other = if (railIsFrom) r.to else r.from) {
                        is LadderRungEnd.Group -> railToPoint(r, rail, groupEdge(other), railIsFrom)
                        is LadderRungEnd.Free -> {
                            val edge = barEdge(rail, r.y1, other.side.sign())
                            railToPoint(r, rail, edge + other.side.sign() * freeLength(r.id), railIsFrom)
                        }
                        else -> {
                            frameRungs += r
                            null
                        }
                    }
                }
            }
        }

        val rails = railIds.mapIndexed { i, id ->
            val s = headerSize[i]
            LadderRailLayout(id, railX[i], LadderRect(railX[i] - s.width / 2, 0.0, railX[i] + s.width / 2, s.height), s.height, bottom)
        }

        // ── The frame, or the outer boundary, round everything but the rungs to it ──
        fun rectsOf(rungs: List<LadderRungLayout>) = rungs.flatMap { r -> r.labels.values + r.points.map { LadderRect(it.x, it.y, it.x, it.y) } }
        val inner = rails.map { it.header } + walk.bars.map { it.rect() } + walk.groups.map { it.rect } + rectsOf(placedRungs)
        val contentLeft = inner.minOfOrNull { it.left } ?: 0.0
        val contentRight = inner.maxOfOrNull { it.right } ?: 0.0
        val contentTop = min(0.0, inner.minOfOrNull { it.top } ?: 0.0)
        val contentBottom = max(bottom, inner.maxOfOrNull { it.bottom } ?: 0.0)
        val framePad = if (null == sizes.frameLabel) 0.0 else c.framePadding
        var boundaryLeft = contentLeft - framePad
        var boundaryRight = contentRight + framePad
        frameRungs.forEach { r ->
            val rail = ((r.from as? LadderRungEnd.Rail) ?: (r.to as LadderRungEnd.Rail)).railId
            val side = ((r.from as? LadderRungEnd.Frame) ?: (r.to as LadderRungEnd.Frame)).side
            val railEnd = barEdge(rail, r.y1, side.sign())
            // As long as a rung with a free end, so an end symbol has room even beside a narrow header.
            val need = max(c.freeRungLength, lineTextWidth(sizes.rungLabels[r.id]) + 2 * c.labelMargin)
            when (side) {
                LadderSide.LEFT -> boundaryLeft = min(boundaryLeft, railEnd - need)
                LadderSide.RIGHT -> boundaryRight = max(boundaryRight, railEnd + need)
            }
        }
        val frame = sizes.frameLabel?.let { label ->
            fun tabSizeOf(content: LadderSize) = LadderSize(content.width + 2 * c.tabPadding + c.tabCorner, content.height + 2 * c.tabPadding)
            val tabSize = tabSizeOf(label)
            val infoTabSizes = sizes.frameInfo.mapValues { tabSizeOf(it.value) }
            fun infoWidth(corner: LadderFrameCorner) = infoTabSizes[corner]?.width ?: 0.0
            fun infoHeight(corner: LadderFrameCorner) = infoTabSizes[corner]?.height ?: 0.0
            // Wide enough for the tabs along the top, and for those along the bottom.
            boundaryRight = max(boundaryRight, boundaryLeft + tabSize.width + infoWidth(LadderFrameCorner.TOP_RIGHT))
            boundaryRight = max(boundaryRight, boundaryLeft + infoWidth(LadderFrameCorner.BOTTOM_LEFT) + infoWidth(LadderFrameCorner.BOTTOM_RIGHT))
            // Everything inside starts below the taller top tab and ends above the taller bottom tab,
            // so rungs to the frame, which are between the rail headers and the end of the rail lines, never end in a tab.
            val top = contentTop - c.framePadding - max(tabSize.height, infoHeight(LadderFrameCorner.TOP_RIGHT))
            val bottom = contentBottom + c.framePadding + max(infoHeight(LadderFrameCorner.BOTTOM_LEFT), infoHeight(LadderFrameCorner.BOTTOM_RIGHT))
            val info = sizes.frameInfo.mapValues { (corner, content) ->
                val s = infoTabSizes.getValue(corner)
                val tabLeft = if (LadderFrameCorner.BOTTOM_LEFT == corner) boundaryLeft else boundaryRight - s.width
                val tabTop = if (LadderFrameCorner.TOP_RIGHT == corner) top else bottom - s.height
                // The content is on the side away from the cut corner, which points into the frame.
                val labelLeft = if (LadderFrameCorner.BOTTOM_LEFT == corner) tabLeft + c.tabPadding else tabLeft + s.width - c.tabPadding - content.width
                LadderFrameInfoLayout(
                    tab = LadderRect(tabLeft, tabTop, tabLeft + s.width, tabTop + s.height),
                    label = LadderRect(labelLeft, tabTop + c.tabPadding, labelLeft + content.width, tabTop + c.tabPadding + content.height),
                )
            }
            LadderFrameLayout(
                rect = LadderRect(boundaryLeft, top, boundaryRight, bottom),
                tab = LadderRect(boundaryLeft, top, boundaryLeft + tabSize.width, top + tabSize.height),
                label = LadderRect(boundaryLeft, top, boundaryLeft + label.width, top + label.height).translated(c.tabPadding, c.tabPadding),
                info = info,
            )
        }
        val laidOutFrameRungs = frameRungs.associate { r ->
            val railIsFrom = r.from is LadderRungEnd.Rail
            val rail = ((r.from as? LadderRungEnd.Rail) ?: (r.to as LadderRungEnd.Rail)).railId
            val side = ((r.from as? LadderRungEnd.Frame) ?: (r.to as LadderRungEnd.Frame)).side
            val edge = if (LadderSide.LEFT == side) boundaryLeft else boundaryRight
            r.id to railToPoint(r, rail, edge, railIsFrom)
        }
        // In the order of the model's events.
        val placedById = placedRungs.associateBy { it.rungId } + laidOutFrameRungs
        val rungs = walk.rungs.mapNotNull { placedById[it.id] }

        // ── Move the whole diagram so its top left is at (0, 0) ─────────────
        val rects = inner + rectsOf(laidOutFrameRungs.values.toList()) + listOfNotNull(frame?.rect)
        val minX = rects.minOfOrNull { it.left } ?: 0.0
        val maxX = rects.maxOfOrNull { it.right } ?: 0.0
        val minY = min(0.0, rects.minOfOrNull { it.top } ?: 0.0)
        val maxY = max(bottom, rects.maxOfOrNull { it.bottom } ?: 0.0)
        val dx = -minX
        val dy = -minY

        return LadderLayoutResult(
            width = maxX - minX,
            height = maxY - minY,
            rails = rails.map { it.copy(x = it.x + dx, header = it.header.translated(dx, dy), lineTop = it.lineTop + dy, lineBottom = it.lineBottom + dy) },
            rungs = rungs.map { r -> r.copy(points = r.points.map { GraphPoint(it.x + dx, it.y + dy) }, labels = r.labels.mapValues { it.value.translated(dx, dy) }) },
            bars = walk.bars.map { LadderBarLayout(it.id, it.railId, it.depth, it.rect().translated(dx, dy)) },
            groups = walk.groups.sortedBy { it.depth }.map { g ->
                g.copy(
                    rect = g.rect.translated(dx, dy), tab = g.tab.translated(dx, dy), label = g.label.translated(dx, dy),
                    parts = g.parts.map { p -> p.copy(rect = p.rect.translated(dx, dy), label = p.label?.translated(dx, dy)) }
                )
            },
            frame = frame?.translated(dx, dy),
        )
    }

    /**
     * Width of a straight rung's texts as they are placed along it: START and END texts at the ends, the MIDDLE text
     * centred, so the line must be long enough for the MIDDLE text plus twice the wider end text.
     */
    private fun lineTextWidth(labels: Map<EdgeContentPosition, LadderSize>?): Double {
        fun widthAt(p: EdgeContentPosition) = labels?.get(p)?.width?.takeIf { 0 < it } ?: 0.0
        val start = widthAt(EdgeContentPosition.START)
        val middle = widthAt(EdgeContentPosition.MIDDLE)
        val end = widthAt(EdgeContentPosition.END)
        fun withGap(w: Double) = if (0 < w) w + config.labelGap else 0.0
        return when {
            0 < middle -> middle + 2 * max(withGap(start), withGap(end))
            0 < start && 0 < end -> start + end + config.labelGap
            else -> start + end
        }
    }

    /** Width of a rung's texts placed side by side. */
    private fun rowWidth(labels: Map<EdgeContentPosition, LadderSize>?): Double {
        val widths = labels.orEmpty().values.map { it.width }.filter { it > 0 }
        return widths.sum() + max(0, widths.size - 1) * config.labelGap
    }

    private fun rowHeight(labels: Map<EdgeContentPosition, LadderSize>?): Double =
        labels.orEmpty().values.maxOfOrNull { it.height } ?: 0.0

    private fun tabSize(groupId: String, sizes: LadderMeasuredSizes): LadderSize {
        val label = sizes.groupLabels[groupId] ?: LadderSize.ZERO
        return LadderSize(label.width + 2 * config.tabPadding + config.tabCorner, label.height + 2 * config.tabPadding)
    }

    /** Width the group box needs so its tab and part labels fit. */
    private fun groupLabelWidth(group: LadderGroup, sizes: LadderMeasuredSizes): Double {
        val tab = tabSize(group.id, sizes).width
        return group.parts.mapIndexed { i, p ->
            val label = sizes.groupPartLabels[p.id]?.width ?: 0.0
            val labelWidth = if (label > 0) label + 2 * config.tabPadding else 0.0
            if (i == 0) tab + labelWidth else labelWidth
        }.maxOrNull() ?: tab
    }

    private class GroupInfo(val group: LadderGroup, val depth: Int, val firstRail: Int, val lastRail: Int) {
        /** The groups directly inside this one. */
        val children = mutableListOf<GroupInfo>()

        /** Self-rungs and rungs with a free end, inside this group, that reach out to the right of its last rail. */
        val rungsOutsideLastRail = mutableListOf<LadderRung>()

        /** Rungs with a free end, inside this group, that reach out to the left of its first rail. */
        val rungsOutsideFirstRail = mutableListOf<LadderRung>()
        var reachLeft = 0.0
        var reachRight = 0.0
    }

    /** Fills [into] for every group in [events], and returns the groups directly in [events]. */
    private fun collectGroups(events: List<LadderEvent>, depth: Int, railIndex: Map<String, Int>, into: MutableMap<String, GroupInfo>): List<GroupInfo> =
        events.filterIsInstance<LadderGroup>().map { e ->
            val indices = e.rails.mapNotNull { railIndex[it] }
            val info = GroupInfo(e, depth, indices.minOrNull() ?: -1, indices.maxOrNull() ?: -1)
            into[e.id] = info
            e.parts.forEach { info.children += collectGroups(it.events, depth + 1, railIndex, into) }
            if (info.lastRail >= 0) collectOutsideRungs(info, e, railIndex)
            info
        }

    /** Fills [GroupInfo.rungsOutsideLastRail] and [GroupInfo.rungsOutsideFirstRail] of [info] from the rungs in [group]. */
    private fun collectOutsideRungs(info: GroupInfo, group: LadderGroup, railIndex: Map<String, Int>) {
        forEachEvent(group.parts.flatMap { it.events }) { inside ->
            if (inside !is LadderRung) return@forEachEvent
            val ends = RungEnds.of(inside, railIndex) ?: return@forEachEvent
            val free = ends.other as? LadderRungEnd.Free
            when {
                inside.isSelf && ends.rail == info.lastRail -> info.rungsOutsideLastRail += inside
                null != free && LadderSide.RIGHT == free.side && ends.rail == info.lastRail -> info.rungsOutsideLastRail += inside
                null != free && LadderSide.LEFT == free.side && ends.rail == info.firstRail -> info.rungsOutsideFirstRail += inside
            }
        }
    }

    private fun maxBarDepth(events: List<LadderEvent>, railIndex: Map<String, Int>): Int {
        val open = mutableMapOf<String, String>() // bar id -> rail
        var deepest = 0
        forEachEvent(events) { e ->
            when (e) {
                is LadderBarStart -> {
                    if (e.rail in railIndex) {
                        deepest = max(deepest, open.values.count { it == e.rail })
                        open[e.id] = e.rail
                    }
                }
                is LadderBarEnd -> open.remove(e.id)
                else -> Unit
            }
        }
        return deepest
    }

    private fun forEachEvent(events: List<LadderEvent>, action: (LadderEvent) -> Unit) {
        events.forEach { e ->
            action(e)
            if (e is LadderGroup) e.parts.forEach { forEachEvent(it.events, action) }
        }
    }

    private data class PlacedRung(val id: String, val from: LadderRungEnd, val to: LadderRungEnd, val y1: Double, val y2: Double) {
        val isSelf get() = from is LadderRungEnd.Rail && from == to
    }

    /**
     * The ends of a rung that can be laid out: [rail] is the index of a rail end (the `from` end when both are rails),
     * [other] the other end, and [otherRail] its index when it is a rail.
     */
    private class RungEnds(val rail: Int, val other: LadderRungEnd, val otherRail: Int?) {
        companion object {
            /** Null when neither end is a known rail, or the other end is an unknown rail. */
            fun of(rung: LadderRung, railIndex: Map<String, Int>): RungEnds? {
                val fromRail = (rung.from as? LadderRungEnd.Rail)?.railId
                val toRail = (rung.to as? LadderRungEnd.Rail)?.railId
                val from = fromRail?.let { railIndex[it] }
                val to = toRail?.let { railIndex[it] }
                return when {
                    (null != fromRail && null == from) || (null != toRail && null == to) -> null
                    null != from -> RungEnds(from, rung.to, to)
                    else -> to?.let { RungEnds(it, rung.from, null) }
                }
            }
        }
    }

    private data class PlacedBar(val id: String, val railId: String, val depth: Int, val x: Double, val width: Double, val top: Double, val bottom: Double) {
        fun rect() = LadderRect(x - width / 2, top, x + width / 2, bottom)
    }

    private inner class VerticalWalk(
        val c: LadderLayoutConfig,
        val sizes: LadderMeasuredSizes,
        val railIndex: Map<String, Int>,
        val railX: DoubleArray,
        val groupInfo: Map<String, GroupInfo>,
    ) {
        var cursor = 0.0
        val rungs = mutableListOf<PlacedRung>()
        val bars = mutableListOf<PlacedBar>()
        val groups = mutableListOf<LadderGroupLayout>()
        /** Open bars on each rail, innermost last. */
        val openBars = mutableMapOf<String, MutableList<PlacedBar>>()

        fun events(events: List<LadderEvent>, groupDepth: Int) {
            events.forEach { e ->
                when (e) {
                    is LadderRung -> rung(e)
                    is LadderBarStart -> barStart(e)
                    is LadderBarEnd -> barEnd(e)
                    is LadderGroup -> group(e, groupDepth)
                }
            }
        }

        private fun rung(e: LadderRung) {
            if (null == RungEnds.of(e, railIndex)) return
            val group = (e.from as? LadderRungEnd.Group) ?: (e.to as? LadderRungEnd.Group)
            // A rung to a group that is not drawn is skipped.
            if (null != group && 0 > (groupInfo[group.groupId]?.firstRail ?: -1)) return
            val labelHeight = rowHeight(sizes.rungLabels[e.id])
            val y1 = cursor + max(c.rungSpacing, labelHeight + 2 * c.labelGap)
            val y2 = if (e.isSelf) y1 + c.selfRungHeight else y1
            rungs += PlacedRung(e.id, e.from, e.to, y1, y2)
            cursor = y2
        }

        private fun barStart(e: LadderBarStart) {
            val i = railIndex[e.rail] ?: return
            val open = openBars.getOrPut(e.rail) { mutableListOf() }
            val depth = open.size
            open += PlacedBar(e.id, e.rail, depth, railX[i] + depth * c.barNestOffset, c.barWidth, cursor, cursor)
        }

        private fun barEnd(e: LadderBarEnd) {
            val (rail, open) = openBars.entries.firstOrNull { (_, list) -> list.any { it.id == e.id } } ?: return
            val bar = open.first { it.id == e.id }
            open.remove(bar)
            if (open.isEmpty()) openBars.remove(rail)
            val bottom = max(cursor, bar.top + c.minBarHeight)
            cursor = bottom
            bars += bar.copy(bottom = bottom)
        }

        private fun group(e: LadderGroup, depth: Int) {
            val info = groupInfo[e.id]
            if (info == null || info.firstRail < 0) {
                // No known rails: lay out the contents without a box.
                e.parts.forEach { events(it.events, depth + 1) }
                return
            }
            val left = railX[info.firstRail] - info.reachLeft
            val right = railX[info.lastRail] + info.reachRight
            val top = cursor + c.groupGap
            val tabSize = tabSize(e.id, sizes)
            val labelSize = sizes.groupLabels[e.id] ?: LadderSize.ZERO
            val tab = LadderRect(left, top, left + tabSize.width, top + tabSize.height)
            val label = LadderRect(left + c.tabPadding, top + c.tabPadding, left + c.tabPadding + labelSize.width, top + c.tabPadding + labelSize.height)

            var partTop = top
            val parts = e.parts.mapIndexed { index, part ->
                val partLabelSize = sizes.groupPartLabels[part.id]
                val labelLeft = if (index == 0) tab.right + c.tabPadding else left + c.tabPadding
                val partLabel = partLabelSize?.let {
                    LadderRect(labelLeft, partTop + c.tabPadding, labelLeft + it.width, partTop + c.tabPadding + it.height)
                }
                val headerHeight = max(
                    if (index == 0) tabSize.height else 0.0,
                    partLabelSize?.let { it.height + 2 * c.tabPadding } ?: 0.0
                )
                cursor = partTop + headerHeight
                events(part.events, depth + 1)
                val partBottom = cursor + c.groupPartPadding
                val layout = LadderGroupPartLayout(part.id, LadderRect(left, partTop, right, partBottom), partLabel)
                partTop = partBottom
                layout
            }
            val bottom = if (parts.isEmpty()) tab.bottom + c.groupPartPadding else partTop
            groups += LadderGroupLayout(e.id, depth, LadderRect(left, top, right, bottom), tab, label, parts)
            cursor = bottom + c.groupGap
        }
    }
}
