package net.akehurst.kotlin.compose.layout.ladder

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutEdgeContent

/**
 * A ladder diagram: [rails] side by side, left to right, and [events] from top to bottom.
 *
 * Rails are the uprights, each with a header at the top and a dashed line below it.
 * Rungs are the horizontal arrows between rails. Bars sit on a rail between a [LadderBarStart]
 * and its [LadderBarEnd]. Groups are boxes across a range of rails, split into parts.
 *
 * The model holds only structure. What things look like is held by [LadderLayoutState], by id.
 */
data class LadderModel(
    /** The rails, left to right. */
    val rails: List<LadderRail>,
    /** The events, top to bottom. */
    val events: List<LadderEvent>
)

/** An upright of the ladder. */
data class LadderRail(
    /** Identifies the rail, for events and content. */
    val id: String
)

/** Something that happens on the ladder, in top to bottom order. */
sealed interface LadderEvent {
    /** Identifies the event, for content. */
    val id: String
}

/** Which side of the ladder, a frame or a group a rung end is on. */
enum class LadderSide {
    /** The left side. */
    LEFT,

    /** The right side. */
    RIGHT
}

/** A corner of the diagram frame that can hold an information tab (see [LadderLayoutState.addFrameInfo]). */
enum class LadderFrameCorner {
    /** The top right corner, beside the frame's name tab. */
    TOP_RIGHT,

    /** The bottom left corner. */
    BOTTOM_LEFT,

    /** The bottom right corner. */
    BOTTOM_RIGHT
}

/** Where one end of a [LadderRung] is. */
sealed interface LadderRungEnd {
    /** On the rail [railId] (or on the edge of the bar on it). */
    data class Rail(val railId: String) : LadderRungEnd

    /**
     * On the [side] edge of the diagram frame (see [LadderLayoutState.addFrameLabel]), for example a gate of the diagram.
     * Without a frame, the end is on the outer boundary of the ladder on that side.
     */
    data class Frame(val side: LadderSide) : LadderRungEnd

    /** On the [side] edge of the group [groupId], for example a gate of the group. The rung's rail may be inside or outside the group. */
    data class Group(val groupId: String, val side: LadderSide) : LadderRungEnd

    /**
     * At a point to the [side] of the rail at the rung's other end, for example a lost or found message.
     * The distance is [LadderLayoutConfig.freeRungLength], or more if the rung's texts need it.
     */
    data class Free(val side: LadderSide) : LadderRungEnd
}

/**
 * A horizontal arrow from [from] to [to].
 * When both ends are the same rail, it is a self-rung: a loop out to the right and back.
 * At least one end must be a [LadderRungEnd.Rail].
 */
data class LadderRung(
    override val id: String,
    /** Where the rung starts. */
    val from: LadderRungEnd,
    /** Where the rung ends. */
    val to: LadderRungEnd
) : LadderEvent {
    /** A rung from rail [from] to rail [to]. */
    constructor(id: String, from: String, to: String) : this(id, LadderRungEnd.Rail(from), LadderRungEnd.Rail(to))

    /** True when the rung starts and ends on the same rail. */
    val isSelf: Boolean get() = from is LadderRungEnd.Rail && from == to
}

/**
 * Starts a bar on [rail], at the current position: on the line of the rung just before it, if there is one.
 * The bar ends at the [LadderBarEnd] with the same [id]. Bars on one rail may nest; a nested bar
 * is drawn slightly to the right of the one it is in.
 */
data class LadderBarStart(
    override val id: String,
    /** The rail the bar is on. */
    val rail: String
) : LadderEvent

/** Ends the bar started by the [LadderBarStart] with the same [id]. */
data class LadderBarEnd(
    override val id: String
) : LadderEvent

/**
 * A box across the rails from the leftmost to the rightmost of [rails], split into [parts]
 * by dashed lines. Its label (for example "alt" or "loop") is drawn in a tab at the top left.
 */
data class LadderGroup(
    override val id: String,
    /** The rails the group spans; it reaches from the leftmost to the rightmost of them. */
    val rails: List<String>,
    /** The parts, top to bottom. */
    val parts: List<LadderGroupPart>
) : LadderEvent

/** One part of a [LadderGroup], holding its own [events]. It may have a label (for example a condition). */
data class LadderGroupPart(
    /** Identifies the part, for its label. */
    val id: String,
    /** The events in the part, top to bottom. */
    val events: List<LadderEvent>
)

/**
 * A ladder diagram to draw with [LadderLayoutView]: the [model], plus content for its parts, by id.
 *
 * Missing content is shown as a red placeholder, except for group part labels, which are optional.
 */
data class LadderLayoutState(
    /**
     * Identifies the diagram. A new id starts a new view: [LadderLayoutView] places it again (see its `initialView`).
     */
    val id: String,
    /** The diagram's structure. */
    val model: LadderModel
) {
    /** The header drawn at the top of each rail, by rail id. */
    val railHeaderById = mutableStateMapOf<String, @Composable () -> Unit>()

    /** How each rung is drawn (end symbols, texts, line colour, width and dash), by rung id. */
    val rungContentById = mutableStateMapOf<String, GraphLayoutEdgeContent>()

    /** The label drawn in the tab of each group, by group id. */
    val groupLabelById = mutableStateMapOf<String, @Composable () -> Unit>()

    /** The label in the tab of the diagram frame. Null (the default) draws no frame. */
    var frameLabel: (@Composable () -> Unit)? by mutableStateOf(null)

    /** The information tabs in the corners of the diagram frame, by corner. Drawn only when there is a frame ([frameLabel]). */
    val frameInfoByCorner = mutableStateMapOf<LadderFrameCorner, @Composable () -> Unit>()

    /** The optional label drawn at the top left of each group part, by part id. */
    val groupPartLabelById = mutableStateMapOf<String, @Composable () -> Unit>()

    /** Sets the header of the rail [railId]. The content draws the header box itself. */
    fun addRailHeader(railId: String, content: @Composable () -> Unit) {
        railHeaderById[railId] = content
    }

    /** Sets how the rung [rungId] is drawn. Its texts are drawn above the line. */
    fun addRungContent(rungId: String, content: GraphLayoutEdgeContent = GraphLayoutEdgeContent()) {
        rungContentById[rungId] = content
    }

    /** Sets the label in the tab of the group [groupId] (for example "alt" or "loop"). The view draws the tab. */
    fun addGroupLabel(groupId: String, content: @Composable () -> Unit) {
        groupLabelById[groupId] = content
    }

    /**
     * Draws a frame round the whole diagram, with [content] in a tab at its top left (for example "sd name").
     * The view draws the tab. Set [frameLabel] to null to remove the frame.
     */
    fun addFrameLabel(content: @Composable () -> Unit) {
        frameLabel = content
    }

    /**
     * Sets the information tab in the [corner] of the diagram frame, with [content] in it (for example the diagram's
     * kind or other information about it). The view draws the tab, like the frame's name tab but mirrored, so its
     * cut corner points into the frame. It is drawn only when the frame is (see [addFrameLabel]).
     * Remove it from [frameInfoByCorner] to take it away.
     */
    fun addFrameInfo(corner: LadderFrameCorner, content: @Composable () -> Unit) {
        frameInfoByCorner[corner] = content
    }

    /** Sets the optional label at the top left of the group part [partId] (for example a condition). */
    fun addGroupPartLabel(partId: String, content: @Composable () -> Unit) {
        groupPartLabelById[partId] = content
    }
}

/** Something wrong with a [LadderModel]. The layout still draws what it can. */
data class LadderProblem(val eventId: String, val message: String)

/**
 * Checks [this] model for unknown rails and groups, rungs without a rail end, rungs that end on a group they are
 * not inside, duplicate ids,
 * bars that end without a start or never end, and groups with no rails or no parts.
 */
fun LadderModel.validate(): List<LadderProblem> {
    val problems = mutableListOf<LadderProblem>()
    val railIds = rails.map { it.id }.toSet()
    val groupIds = groupIds(events)
    rails.groupingBy { it.id }.eachCount().filter { it.value > 1 }.keys.forEach {
        problems += LadderProblem(it, "rail id '$it' is used more than once")
    }
    val seen = mutableSetOf<String>()
    val openBars = mutableSetOf<String>()
    fun checkRail(eventId: String, railId: String) {
        if (railId !in railIds) problems += LadderProblem(eventId, "unknown rail '$railId'")
    }

    /** [enclosing] holds the ids of the groups that [events] are inside. */
    fun walk(events: List<LadderEvent>, enclosing: Set<String>) {
        events.forEach { e ->
            if (e !is LadderBarEnd && !seen.add(e.id)) problems += LadderProblem(e.id, "id '${e.id}' is used more than once")
            when (e) {
                is LadderRung -> problems += rungProblems(e, railIds, groupIds, enclosing)
                is LadderBarStart -> { checkRail(e.id, e.rail); openBars += e.id }
                is LadderBarEnd -> if (!openBars.remove(e.id)) problems += LadderProblem(e.id, "bar '${e.id}' ends but was not started")
                is LadderGroup -> {
                    if (e.rails.isEmpty()) problems += LadderProblem(e.id, "group '${e.id}' has no rails")
                    if (e.parts.isEmpty()) problems += LadderProblem(e.id, "group '${e.id}' has no parts")
                    e.rails.forEach { checkRail(e.id, it) }
                    e.parts.forEach { p ->
                        if (!seen.add(p.id)) problems += LadderProblem(p.id, "id '${p.id}' is used more than once")
                        walk(p.events, enclosing + e.id)
                    }
                }
            }
        }
    }
    walk(events, emptySet())
    openBars.sorted().forEach { problems += LadderProblem(it, "bar '$it' is started but never ends") }
    return problems
}

/** The ids of all groups in [events], nested ones included. */
private fun groupIds(events: List<LadderEvent>): Set<String> = events.filterIsInstance<LadderGroup>()
    .flatMap { g -> listOf(g.id) + g.parts.flatMap { groupIds(it.events) } }
    .toSet()

/**
 * Unknown rails and groups at the ends of [rung], an end on a group that is not one of the [enclosing] groups,
 * and a rung with no rail at either end.
 */
private fun rungProblems(rung: LadderRung, railIds: Set<String>, groupIds: Set<String>, enclosing: Set<String>): List<LadderProblem> {
    val problems = listOf(rung.from, rung.to).mapNotNull { end ->
        when {
            end is LadderRungEnd.Rail && end.railId !in railIds -> LadderProblem(rung.id, "unknown rail '${end.railId}'")
            end is LadderRungEnd.Group && end.groupId !in groupIds -> LadderProblem(rung.id, "unknown group '${end.groupId}'")
            end is LadderRungEnd.Group && end.groupId !in enclosing ->
                LadderProblem(rung.id, "rung '${rung.id}' ends on group '${end.groupId}' but is not inside it")
            else -> null
        }
    }
    val noRail = if (rung.from !is LadderRungEnd.Rail && rung.to !is LadderRungEnd.Rail) {
        listOf(LadderProblem(rung.id, "rung '${rung.id}' has no rail at either end"))
    } else {
        emptyList()
    }
    return problems + noRail
}
