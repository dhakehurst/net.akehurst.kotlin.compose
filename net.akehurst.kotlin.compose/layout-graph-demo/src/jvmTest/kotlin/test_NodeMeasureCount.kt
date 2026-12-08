package net.akehurst.kotlin.compose.layout.graph.demo

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.LayoutModifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import net.akehurst.kotlin.compose.layout.graph.*
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Review item 14: node content was asked for its intrinsic size four times per measure pass
 * (natural width and height, then width and height for the laid-out size). Once the layout has
 * the content's size, two queries are enough.
 */
@OptIn(ExperimentalTestApi::class)
class test_NodeMeasureCount {

    private class Counter {
        var intrinsics = 0
        var measures = 0
    }

    private class CountingModifier(val counter: Counter) : LayoutModifier {
        override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
            counter.measures++
            val p = measurable.measure(constraints)
            return layout(p.width, p.height) { p.place(0, 0) }
        }
        override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int {
            counter.intrinsics++
            return measurable.maxIntrinsicWidth(height)
        }
        override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int): Int {
            counter.intrinsics++
            return measurable.maxIntrinsicHeight(width)
        }
        override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int {
            counter.intrinsics++
            return measurable.minIntrinsicWidth(height)
        }
        override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int): Int {
            counter.intrinsics++
            return measurable.minIntrinsicHeight(width)
        }
    }

    @Test
    fun node_content_is_queried_at_most_twice_per_measure_once_laid_out() = runComposeUiTest {
        val ids = listOf("a", "b", "c")
        val counters = ids.associateWith { Counter() }
        val root = GraphLayoutCompoundGraph("root")
        ids.forEach { root.nodes[it] = GraphLayoutCompoundNode(it) }
        root.edges["a-b"] = GraphLayoutCompoundEdge("a-b", "a", "b")
        root.edges["b-c"] = GraphLayoutCompoundEdge("b-c", "b", "c")
        val state = GraphLayoutCompoundGraphState(id = "measure-count", root = root).also { s ->
            ids.forEach { id ->
                s.addNodeContent(id) { _ -> Text("node $id", Modifier.then(CountingModifier(counters.getValue(id))).padding(8.dp)) }
            }
        }
        var width by mutableStateOf(600.dp)
        setContent {
            Box(Modifier.size(width, 400.dp)) {
                CompoundGraphLayoutView(state, GraphLayoutViewState(), { _, _ -> }, Modifier.fillMaxSize())
            }
        }
        waitForGraphLayout()
        repeat(3) { i ->
            val before = counters.mapValues { (_, c) -> c.intrinsics to c.measures }
            width = (620 + 20 * i).dp // a new measure pass with the layout unchanged
            waitForIdle()
            counters.forEach { (id, c) ->
                val (i0, m0) = before.getValue(id)
                val intrinsics = c.intrinsics - i0
                val measures = c.measures - m0
                assertTrue(measures >= 1, "$id was not measured again")
                assertTrue(intrinsics <= 2 * measures, "$id: $intrinsics intrinsic queries for $measures measure passes")
            }
        }
    }
}
