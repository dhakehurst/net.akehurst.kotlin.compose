package net.akehurst.kotlin.compose.layout.graph.demo

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import net.akehurst.kotlin.compose.layout.graph.EdgeContentPosition
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutEdgeContent
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutEdgeSymbol
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutEdgeText
import net.akehurst.kotlin.compose.layout.ladder.*

/** A ladder diagram for the demo: the model plus how to fill in its content. */
data class LadderDemoScenario(
    val id: String,
    val title: String,
    val model: LadderModel,
    val rungKinds: Map<String, RungKind> = emptyMap(),
    val rungTexts: Map<String, String> = emptyMap(),
    val groupLabels: Map<String, String> = emptyMap(),
    val partLabels: Map<String, String> = emptyMap(),
    /** Short texts at the START and END of rungs (for example gate names), by rung id. */
    val rungEndTexts: Map<String, Map<EdgeContentPosition, String>> = emptyMap(),
    /** When given, the diagram has a frame with this label. */
    val frameLabel: String? = null,
    /** Texts in information tabs in the corners of the frame, by corner. */
    val frameInfo: Map<LadderFrameCorner, String> = emptyMap(),
) {
    fun toState(): LadderLayoutState = LadderLayoutState(id, model).also { s ->
        addFrame(s)
        model.rails.forEach { rail -> s.addRailHeader(rail.id) { RailHeader(rail.id) } }
        fun walk(events: List<LadderEvent>) {
            events.forEach { e ->
                when (e) {
                    is LadderRung -> s.addRungContent(
                        e.id,
                        rungContent(rungKinds[e.id] ?: RungKind.CALL, rungTexts[e.id] ?: e.id, rungEndTexts[e.id].orEmpty())
                    )
                    is LadderGroup -> {
                        s.addGroupLabel(e.id) { Text(groupLabels[e.id] ?: e.id, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold) }
                        e.parts.forEach { p ->
                            partLabels[p.id]?.let { label -> s.addGroupPartLabel(p.id) { Text("[$label]", style = MaterialTheme.typography.labelMedium) } }
                            walk(p.events)
                        }
                    }
                    else -> Unit
                }
            }
        }
        walk(model.events)
    }
}

/** Adds the scenario's frame label and information tabs to [s]. */
private fun LadderDemoScenario.addFrame(s: LadderLayoutState) {
    frameLabel?.let { label -> s.addFrameLabel { Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold) } }
    frameInfo.forEach { (corner, text) -> s.addFrameInfo(corner) { Text(text, style = MaterialTheme.typography.labelMedium) } }
}

enum class RungKind {
    CALL,
    SIGNAL,
    REPLY,

    /** A call that is lost: a filled dot at its end. */
    LOST,

    /** A call from an unknown sender: a filled dot at its start. */
    FOUND
}

private val filledArrow = GraphLayoutEdgeSymbol(
    pathPoints = listOf(Offset(0f, 0f), Offset(-10f, -5f), Offset(-10f, 5f)),
    fillColor = Color(0xFF444444)
)
private val openArrow = GraphLayoutEdgeSymbol(
    pathPoints = listOf(Offset(-10f, -5f), Offset(0f, 0f), Offset(-10f, 5f)),
    isClosed = false
)

/** A filled dot centred on the end of the line. */
private val dot = GraphLayoutEdgeSymbol(
    pathPoints = (0 until 16).map { k ->
        val a = 2 * kotlin.math.PI * k / 16
        Offset((4 * kotlin.math.cos(a)).toFloat(), (4 * kotlin.math.sin(a)).toFloat())
    },
    fillColor = Color(0xFF444444)
)

private fun rungContent(kind: RungKind, text: String, endTexts: Map<EdgeContentPosition, String>) = GraphLayoutEdgeContent(
    startSymbol = if (RungKind.FOUND == kind) dot else null,
    endSymbol = when (kind) {
        RungKind.CALL, RungKind.FOUND -> filledArrow
        RungKind.LOST -> dot
        RungKind.SIGNAL, RungKind.REPLY -> openArrow
    },
    texts = listOf(GraphLayoutEdgeText(EdgeContentPosition.MIDDLE) { Text(text, style = MaterialTheme.typography.labelMedium) }) +
        endTexts.map { (position, t) -> GraphLayoutEdgeText(position) { Text(t, style = MaterialTheme.typography.labelSmall) } },
    lineWidth = 1f,
    lineDash = if (kind == RungKind.REPLY) listOf(6f, 4f) else null
)

@Composable
private fun RailHeader(name: String) {
    Box(
        Modifier
            .background(Color(0xFFFFF8E1))
            .border(1.dp, Color(0xFF444444))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(name, style = MaterialTheme.typography.bodyMedium)
    }
}

object LadderDemoScenarios {

    val simpleCalls = LadderDemoScenario(
        id = "ladder_01_simple_calls",
        title = "Ladder: calls and replies with bars",
        model = LadderModel(
            rails = listOf(LadderRail("user"), LadderRail("shop"), LadderRail("stock")),
            events = listOf(
                LadderRung("order", "user", "shop"),
                LadderBarStart("shopBusy", "shop"),
                LadderRung("check", "shop", "stock"),
                LadderBarStart("stockBusy", "stock"),
                LadderRung("available", "stock", "shop"),
                LadderBarEnd("stockBusy"),
                LadderRung("confirm", "shop", "user"),
                LadderBarEnd("shopBusy"),
            )
        ),
        rungKinds = mapOf("available" to RungKind.REPLY, "confirm" to RungKind.REPLY),
        rungTexts = mapOf("order" to "order(item)", "check" to "inStock(item)", "available" to "true", "confirm" to "orderId")
    )

    val selfAndNested = LadderDemoScenario(
        id = "ladder_02_self_rungs",
        title = "Ladder: self-rungs and nested bars",
        model = LadderModel(
            rails = listOf(LadderRail("client"), LadderRail("server")),
            events = listOf(
                LadderRung("request", "client", "server"),
                LadderBarStart("handle", "server"),
                LadderRung("validate", "server", "server"),
                LadderBarStart("validating", "server"),
                LadderRung("log", "server", "server"),
                LadderBarEnd("validating"),
                LadderRung("response", "server", "client"),
                LadderBarEnd("handle"),
                LadderRung("notify", "client", "server"),
            )
        ),
        rungKinds = mapOf("response" to RungKind.REPLY, "log" to RungKind.SIGNAL, "notify" to RungKind.SIGNAL),
        rungTexts = mapOf("validate" to "validate()", "log" to "log(msg)")
    )

    val groups = LadderDemoScenario(
        id = "ladder_03_groups",
        title = "Ladder: groups with parts, nested",
        model = LadderModel(
            rails = listOf(LadderRail("app"), LadderRail("cache"), LadderRail("database")),
            events = listOf(
                LadderRung("get", "app", "cache"),
                LadderGroup(
                    "alt",
                    listOf("app", "cache", "database"),
                    listOf(
                        LadderGroupPart("hit", listOf(LadderRung("value", "cache", "app"))),
                        LadderGroupPart(
                            "miss",
                            listOf(
                                LadderRung("query", "cache", "database"),
                                LadderGroup(
                                    "loop",
                                    listOf("database"),
                                    listOf(
                                        LadderGroupPart("eachRow", listOf(LadderRung("read", "database", "database")))
                                    )
                                ),
                                LadderRung("rows", "database", "cache"),
                                LadderRung("valueFromDb", "cache", "app"),
                            )
                        ),
                    )
                ),
                LadderRung("done", "app", "app"),
            )
        ),
        rungKinds = mapOf("value" to RungKind.REPLY, "rows" to RungKind.REPLY, "valueFromDb" to RungKind.REPLY),
        rungTexts = mapOf("valueFromDb" to "value from db", "read" to "readRow()"),
        groupLabels = mapOf("alt" to "alt", "loop" to "loop"),
        partLabels = mapOf("hit" to "in cache", "miss" to "else", "eachRow" to "for each row")
    )

    private val frameLeft = LadderRungEnd.Frame(LadderSide.LEFT)
    private val frameRight = LadderRungEnd.Frame(LadderSide.RIGHT)
    private fun rail(id: String) = LadderRungEnd.Rail(id)

    val frameAndGates = LadderDemoScenario(
        id = "ladder_04_frame_and_gates",
        title = "Ladder: frame, frame gates and group gates",
        model = LadderModel(
            rails = listOf(LadderRail("shop"), LadderRail("payment"), LadderRail("bank")),
            events = listOf(
                LadderRung("pay", frameLeft, rail("shop")),
                LadderRung("charge", "shop", "payment"),
                LadderGroup(
                    "crit",
                    listOf("payment", "bank"),
                    listOf(
                        LadderGroupPart(
                            "cp",
                            listOf(
                                LadderRung("authorise", rail("shop"), LadderRungEnd.Group("crit", LadderSide.LEFT)),
                                LadderRung("ask", LadderRungEnd.Group("crit", LadderSide.LEFT), rail("bank")),
                                LadderRung("audit", rail("bank"), LadderRungEnd.Group("crit", LadderSide.RIGHT)),
                            )
                        )
                    )
                ),
                LadderRung("receipt", rail("payment"), frameRight),
                LadderRung("paid", rail("shop"), frameLeft),
            )
        ),
        rungKinds = mapOf("audit" to RungKind.SIGNAL, "paid" to RungKind.REPLY),
        rungTexts = mapOf("pay" to "pay(order)", "authorise" to "authorise()", "ask" to "check(card)", "audit" to "log", "receipt" to "receipt"),
        rungEndTexts = mapOf(
            "pay" to mapOf(EdgeContentPosition.START to "in"),
            "paid" to mapOf(EdgeContentPosition.END to "in"),
            "receipt" to mapOf(EdgeContentPosition.END to "out"),
            "authorise" to mapOf(EdgeContentPosition.END to "g1"),
            "ask" to mapOf(EdgeContentPosition.START to "g1"),
            "audit" to mapOf(EdgeContentPosition.END to "g2"),
        ),
        groupLabels = mapOf("crit" to "critical"),
        frameLabel = "sd checkout",
        frameInfo = mapOf(
            LadderFrameCorner.TOP_RIGHT to "view: payment flow",
            LadderFrameCorner.BOTTOM_LEFT to "version 1",
            LadderFrameCorner.BOTTOM_RIGHT to "status: draft",
        ),
    )

    val lostAndFound = LadderDemoScenario(
        id = "ladder_05_lost_and_found",
        title = "Ladder: lost and found rungs",
        model = LadderModel(
            rails = listOf(LadderRail("sensor"), LadderRail("monitor")),
            events = listOf(
                LadderRung("tick", LadderRungEnd.Free(LadderSide.LEFT), rail("sensor")),
                LadderRung("reading", "sensor", "monitor"),
                LadderGroup(
                    "opt",
                    listOf("monitor"),
                    listOf(
                        LadderGroupPart("high", listOf(LadderRung("alarm", rail("monitor"), LadderRungEnd.Free(LadderSide.RIGHT))))
                    )
                ),
                LadderRung("ping", rail("sensor"), LadderRungEnd.Free(LadderSide.RIGHT)),
            )
        ),
        rungKinds = mapOf("tick" to RungKind.FOUND, "alarm" to RungKind.LOST, "ping" to RungKind.LOST),
        rungTexts = mapOf("reading" to "reading(v)", "alarm" to "raiseAlarm()"),
        groupLabels = mapOf("opt" to "opt"),
        partLabels = mapOf("high" to "v > max"),
        frameLabel = "sd monitoring",
    )

    val all = listOf(simpleCalls, selfAndNested, groups, frameAndGates, lostAndFound)
}
