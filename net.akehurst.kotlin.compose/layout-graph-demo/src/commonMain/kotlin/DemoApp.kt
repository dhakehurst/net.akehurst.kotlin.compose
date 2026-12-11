package net.akehurst.kotlin.compose.layout.graph.demo

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import net.akehurst.kotlin.compose.layout.graph.CompoundGraphLayoutOptions
import net.akehurst.kotlin.compose.layout.graph.CompoundGraphLayoutView
import net.akehurst.kotlin.compose.layout.graph.CompoundLayoutEngine
import net.akehurst.kotlin.compose.layout.graph.EdgeRouting
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutCompoundGraphState
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutViewState
import net.akehurst.kotlin.compose.layout.graph.InitialViewPlacement
import net.akehurst.kotlin.compose.layout.graph.LineCrossingStyle
import net.akehurst.kotlin.compose.layout.graph.collapsibleChildGraphs
import net.akehurst.kotlin.compose.layout.ladder.LadderLayoutView
import kotlin.time.Duration
import kotlin.time.TimeSource

@Composable
fun DemoApp() {
    val scenarios = DemoScenarios.all
    var selectedScenarioId by remember { mutableStateOf(scenarios.first().id) }
    var overlay by remember { mutableStateOf(DebugOverlaySettings()) }
    var selectedLadderId by remember { mutableStateOf<String?>(null) }
    val selectedScenario = scenarios.first { it.id == selectedScenarioId }
    val selectedLadder = LadderDemoScenarios.all.firstOrNull { it.id == selectedLadderId }

    // Layout presets (Implementation Plan step 6): A is the main view; B is shown beside it when comparing.
    var presetA by remember { mutableStateOf(DemoLayoutPresets.scenario) }
    var routingA by remember { mutableStateOf<EdgeRouting?>(null) }
    var compare by remember { mutableStateOf(false) }
    var presetB by remember { mutableStateOf(DemoLayoutPresets.compact) }
    var routingB by remember { mutableStateOf<EdgeRouting?>(null) }
    // Marks at line crossings and bus junctions, for both views.
    var viewOptions by remember { mutableStateOf(CompoundGraphLayoutOptions()) }

    // Collapse choices made in the sidebar, kept per scenario, so that view A, view B and a newly chosen preset
    // all show the same containers collapsed.
    var collapsedById by remember(selectedScenarioId) { mutableStateOf(emptyMap<String, Boolean>()) }

    // Compound state lives here so the sidebar can toggle collapse on it.
    val compoundState = remember(selectedScenarioId, presetA, routingA) {
        selectedScenario.withPreset(presetA, routingA).toCompoundGraphState().withCollapsed(collapsedById)
    }
    val compoundStateB = remember(selectedScenarioId, presetB, routingB) {
        selectedScenario.withPreset(presetB, routingB).toCompoundGraphState().withCollapsed(collapsedById)
    }

    Row(modifier = Modifier.fillMaxSize().background(Color(0xFFF6F6F6))) {
        Column(
            modifier = Modifier
                .width(320.dp)
                .fillMaxSize()
                .background(Color.White)
                .border(width = 1.dp, color = Color(0xFFD8D8D8))
                .padding(12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Scenario", style = MaterialTheme.typography.titleMedium)
            scenarios.forEach { scenario ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = selectedLadder == null && selectedScenarioId == scenario.id,
                        onClick = { selectedScenarioId = scenario.id; selectedLadderId = null }
                    )
                    Text(scenario.title)
                }
            }

            Text("Ladder", style = MaterialTheme.typography.titleMedium)
            LadderDemoScenarios.all.forEach { scenario ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = selectedLadderId == scenario.id,
                        onClick = { selectedLadderId = scenario.id }
                    )
                    Text(scenario.title)
                }
            }

            Text(if (compare) "Preset A" else "Layout preset", style = MaterialTheme.typography.titleMedium)
            PresetChooser(presetA, routingA, { presetA = it }, { routingA = it })
            DebugToggle("Compare with a second preset (A/B)", compare) { compare = it }
            if (compare) {
                Text("Preset B", style = MaterialTheme.typography.titleMedium)
                PresetChooser(presetB, routingB, { presetB = it }, { routingB = it })
            }

            Text("Line crossings", style = MaterialTheme.typography.titleMedium)
            LineCrossingStyle.entries.forEach { style ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = style == viewOptions.lineCrossings, onClick = { viewOptions = viewOptions.copy(lineCrossings = style) })
                    Text(style.name.lowercase(), style = MaterialTheme.typography.bodySmall)
                }
            }
            DebugToggle("Junction dots (bus routing)", viewOptions.junctionDots) { viewOptions = viewOptions.copy(junctionDots = it) }

            Text("Debug overlay", style = MaterialTheme.typography.titleMedium)
            DebugToggle("Rendered bounds + endpoints", overlay.showBounds) { overlay = overlay.copy(showBounds = it) }
            DebugToggle("Ports", overlay.showPorts) { overlay = overlay.copy(showPorts = it) }
            DebugToggle("Edge IDs", overlay.showEdgeIds) { overlay = overlay.copy(showEdgeIds = it) }
            DebugToggle("Content origins", overlay.showContentOrigins) { overlay = overlay.copy(showContentOrigins = it) }

            // Collapse/expand toggles. isCollapsed is Compose state, so the sidebar and the view follow each toggle.
            val collapsibleGraphs = compoundState.collapsibleChildGraphs().sortedBy { it.id }

            if (collapsibleGraphs.isNotEmpty()) {
                Text("Containers", style = MaterialTheme.typography.titleMedium)
                collapsibleGraphs.forEach { childGraph ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = childGraph.isCollapsed,
                            onCheckedChange = { collapsed ->
                                collapsedById = collapsedById + (childGraph.id to collapsed)
                                compoundState.withCollapsed(collapsedById)
                                compoundStateB.withCollapsed(collapsedById)
                            }
                        )
                        Text(childGraph.id, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp)
                .background(Color.White)
                .border(width = 1.dp, color = Color(0xFFD8D8D8))
                .padding(8.dp)
        ) {
            if (selectedLadder != null) {
                LiveLadderCanvas(selectedLadder)
            } else if (compare) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxSize()) {
                        LiveLayoutCanvas(
                            title = "A: ${presetA.title}, ${routingTitle(routingA)}",
                            scenarioId = selectedScenario.id,
                            compoundState = compoundState,
                            overlay = overlay,
                            options = viewOptions
                        )
                    }
                    Box(Modifier.weight(1f).fillMaxSize()) {
                        LiveLayoutCanvas(
                            title = "B: ${presetB.title}, ${routingTitle(routingB)}",
                            scenarioId = selectedScenario.id,
                            compoundState = compoundStateB,
                            overlay = overlay,
                            options = viewOptions
                        )
                    }
                }
            } else {
                LiveLayoutCanvas(
                    title = selectedScenario.title,
                    scenarioId = selectedScenario.id,
                    compoundState = compoundState,
                    overlay = overlay,
                    options = viewOptions
                )
            }
        }
    }
}

private fun routingTitle(routing: EdgeRouting?) = routing?.name?.lowercase() ?: "scenario's routing"

@Composable
private fun PresetChooser(
    preset: DemoLayoutPreset,
    routing: EdgeRouting?,
    onPreset: (DemoLayoutPreset) -> Unit,
    onRouting: (EdgeRouting?) -> Unit
) {
    DemoLayoutPresets.all.forEach { p ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = p == preset, onClick = { onPreset(p) })
            Column {
                Text(p.title)
                Text(p.description, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    Text("Routing", style = MaterialTheme.typography.labelLarge)
    demoRoutings.forEach { r ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = r == routing, onClick = { onRouting(r) })
            Text(r?.name?.lowercase() ?: "scenario's own", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun DebugToggle(label: String, value: Boolean, update: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = value, onCheckedChange = update)
        Text(label)
    }
}

@Composable
private fun LiveLayoutCanvas(
    title: String,
    scenarioId: String,
    compoundState: GraphLayoutCompoundGraphState,
    overlay: DebugOverlaySettings,
    options: CompoundGraphLayoutOptions
) {
    var viewState by remember(scenarioId, compoundState) { mutableStateOf(GraphLayoutViewState()) }
    compoundState.showContentOrigins.value = overlay.showContentOrigins
    compoundState.showDebugOverlay.value = overlay.showBounds

    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        Text(
            text = "id=$scenarioId  mode=compound_layout",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        RerunLayoutBar(scenarioId, compoundState)

        CompoundGraphLayoutView(
            state = compoundState,
            viewState = viewState,
            updateView = { offset: Offset, zoom: Float ->
                viewState = GraphLayoutViewState(zoom = zoom, offset = offset)
            },
            modifier = Modifier.weight(1f).fillMaxSize(),
            options = options
        )
    }
}

@Composable
private fun LiveLadderCanvas(scenario: LadderDemoScenario) {
    val state = remember(scenario.id) { scenario.toState() }
    var viewState by remember(scenario.id) { mutableStateOf(GraphLayoutViewState()) }
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = scenario.title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        Text(
            text = "id=${scenario.id}  mode=ladder",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        LadderLayoutView(
            state = state,
            viewState = viewState,
            updateView = { offset: Offset, zoom: Float -> viewState = GraphLayoutViewState(zoom = zoom, offset = offset) },
            modifier = Modifier.weight(1f).fillMaxSize(),
            initialView = InitialViewPlacement.CENTRE
        )
    }
}

/**
 * Lays the graph out [RERUN_COUNT] times with the layout engine alone (using the size hints, not the measured
 * sizes the view uses) and shows whether every run gave the same layout and how long a layout took.
 */
@Composable
private fun RerunLayoutBar(scenarioId: String, compoundState: GraphLayoutCompoundGraphState) {
    var status by remember(scenarioId) { mutableStateOf<RerunStatus?>(null) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 4.dp)) {
        Button(onClick = { status = rerunLayout(compoundState) }) {
            Text("Re-run layout x$RERUN_COUNT")
        }
        status?.let {
            Text(
                text = it.text,
                color = if (it.identical) Color(0xFF1B5E20) else Color(0xFFB71C1C),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}

private const val RERUN_COUNT = 5

internal class RerunStatus(val identical: Boolean, val text: String)

internal fun rerunLayout(state: GraphLayoutCompoundGraphState): RerunStatus {
    val times = mutableListOf<Duration>()
    val results = (1..RERUN_COUNT).map {
        val mark = TimeSource.Monotonic.markNow()
        val result = CompoundLayoutEngine().layout(state)
        times += mark.elapsedNow()
        result
    }
    val differing = results.indices.filter { results[it] != results.first() }.map { it + 1 }
    val median = times.sorted()[times.size / 2]
    return if (differing.isEmpty()) {
        RerunStatus(true, "$RERUN_COUNT runs identical, median ${median.inWholeMilliseconds} ms per layout")
    } else {
        RerunStatus(false, "runs ${differing.joinToString()} differ from run 1, median ${median.inWholeMilliseconds} ms per layout")
    }
}


/** Sets `isCollapsed` on each child graph named in [collapsedById]; others keep theirs. */
internal fun GraphLayoutCompoundGraphState.withCollapsed(collapsedById: Map<String, Boolean>): GraphLayoutCompoundGraphState {
    collapsibleChildGraphs().forEach { graph -> collapsedById[graph.id]?.let { graph.isCollapsed = it } }
    return this
}
