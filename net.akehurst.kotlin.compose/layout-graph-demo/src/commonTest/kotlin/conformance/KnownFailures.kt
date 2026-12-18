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

package net.akehurst.kotlin.compose.layout.graph.demo.conformance

import net.akehurst.kotlin.compose.layout.graph.EdgeRouting

/**
 * The hard-constraint failures the property tests expect today (formal spec part 3, section 6): for each constraint,
 * why it fails and exactly which instances fail it, the demo ones by id and the generated ones by seed for each
 * routing. A fix removes its instances from here; a new failure must be fixed or added here with its reason.
 */
internal object KnownFailures {

    /** The failures of one constraint, with what is known about their cause. */
    class Entry(
        val constraint: String,
        val reason: String,
        val demo: List<String> = emptyList(),
        /** Seeds, as numbers and ranges such as "3, 7-9", by routing. */
        val generated: Map<EdgeRouting, List<String>> = emptyMap()
    )

    /**
     * The kinds of invalid input (H17, as named in test_HardConstraints) that the engine lays out today instead of
     * rejecting, with why. A fix removes its kind from here.
     */
    val invalidInputAccepted: Map<String, String> = mapOf(
        "duplicate edge id" to "edge ids are not checked to be unique across levels (I18)"
    )

    /** The ids of the instances expected to fail [constraint]. */
    fun failingIds(constraint: String): Set<String> = entries.filter { constraint == it.constraint }.flatMap { entry ->
        entry.demo + entry.generated.flatMap { (routing, seeds) -> seedsOf(seeds).map { "gen_${routing.name.lowercase()}_$it" } }
    }.toSet()

    private fun seedsOf(parts: List<String>): List<Int> = parts.flatMap { it.split(",") }.map { it.trim() }.filter { it.isNotEmpty() }.flatMap { part ->
        val bounds = part.split("-").map { it.trim().toInt() }
        (bounds.first()..bounds.last()).toList()
    }

    val entries: List<Entry> = listOf(
        Entry(
            "H2",
            "padding hints grow the container, but its children are not moved in by the left and top hints (I19)",
            demo = listOf(
                "single_container_two_nodes_withPadding_bus",
                "single_container_two_nodes_withPadding_direct",
                "single_container_two_nodes_withPadding_rectilinear"
            )
        ),
        Entry(
            "H4",
            "some edges that end on edges are not drawn at all (I17)",
            generated = mapOf(
                EdgeRouting.DIRECT to listOf(
                    "15, 83, 89, 108, 180, 206, 210, 269, 340, 362, 446, 452, 477"
                )
            )
        ),
        Entry(
            "H8",
            "routes that reach an end from inside its node, about half of them the router's no-path fallback (I4), the rest not yet classified",
            generated = mapOf(
                EdgeRouting.BUS to listOf(
                    "213, 218, 327"
                )
            )
        ),
        Entry(
            "H10",
            "BUS route along a node border in edges_on_edges",
            demo = listOf(
                "edges_on_edges_bus",
                "edges_on_edges_direct_bus"
            )
        ),
        Entry(
            "H10",
            "routes closer than half the margin to unrelated nodes, ports and port labels (I4 and the router's spreading)",
            generated = mapOf(
                EdgeRouting.RECTILINEAR to listOf(
                    "2-5, 7-10, 13-18, 20-24, 26-27, 29-36, 38-44, 46-49, 51-52, 54, 56-62, 64-74, 76-87, 89-94, 96-98",
                    "100-105, 107-112, 117-118, 121-127, 129, 131, 133-144, 146-154, 156, 158-159, 161-162, 164, 166",
                    "169-175, 177-195, 197-200, 202, 205-207, 209-219, 222-224, 226, 229-230, 232, 234-235, 237, 239-244",
                    "247-251, 254-257, 259-267, 269-273, 276-280, 282, 284, 287-294, 296-299, 301-305, 307-310, 312-325",
                    "327-329, 331-337, 340-342, 344-351, 354-357, 359-373, 376-377, 380, 382-383, 385-386, 388, 390-395",
                    "397-398, 400-408, 411-416, 419-421, 423, 425, 428-429, 431-433, 435-436, 439, 441, 443-444, 446",
                    "448-452, 454, 456-463, 465-466, 468-469, 471-474, 476-491, 494-496, 498"
                ),
                EdgeRouting.BUS to listOf(
                    "0-4, 7-10, 12, 14, 16-24, 26-27, 29-44, 46, 48-49, 51-52, 54, 56-62, 64-74, 76-86, 88-98, 100-105",
                    "107-112, 115, 117-118, 120-127, 129, 131-141, 143-144, 146-153, 155-159, 161-162, 164, 166, 169",
                    "171-175, 177-183, 185-193, 195, 197-200, 202-208, 210-219, 221-222, 224, 226-227, 229-230, 232, 235",
                    "237, 239-240, 242-252, 254-257, 259-262, 264-273, 275-280, 282, 284-285, 288-294, 296-299, 301-303",
                    "307-310, 312-338, 341-342, 344-351, 353-356, 359-367, 369-373, 375-380, 382-383, 385-388, 390",
                    "393-398, 401-404, 407-408, 411-416, 419-421, 423-425, 427-429, 431-436, 438-441, 444, 446, 448-463",
                    "465-466, 468-469, 471, 473-475, 477-488, 490-491, 494-498"
                )
            )
        ),
        Entry(
            "H12",
            "side restrictions and port sides not always met (I13): no route found where a neighbour or the container border is too near",
            generated = mapOf(
                EdgeRouting.RECTILINEAR to listOf(
                    "2, 10, 19, 21, 33, 36, 38-39, 48, 56-57, 60, 68-70, 83, 94, 96-97, 120, 122, 129, 138, 142-143, 151",
                    "154, 171, 177, 180-181, 184-186, 195, 202, 206, 211-213, 216, 218, 222, 239, 244, 259, 261-262, 264",
                    "284, 292, 294, 308, 312, 325, 328, 334, 342, 345, 348, 360-361, 363, 372-373, 383, 388, 397, 402",
                    "414, 416, 419, 421, 423, 425, 428, 432, 449, 458, 462, 464, 466, 483, 485-487, 490-491, 494-496"
                ),
                EdgeRouting.BUS to listOf(
                    "0, 7, 9-10, 32, 39, 48, 56, 64, 69, 86, 90-91, 95, 105, 122, 125, 131, 135, 142, 159, 161, 171",
                    "177-179, 181, 188, 199, 202, 216, 218, 221-222, 229-230, 237, 244, 277, 280, 288, 292-294, 315, 319",
                    "321, 325, 329, 334, 340, 344, 349, 355, 366, 388, 397, 402, 411, 413, 428, 435, 446, 463, 471, 475",
                    "482, 484-485, 487, 490, 495"
                )
            )
        ),
        Entry(
            "H12",
            "GRID cell edges not yet as part 1 v1.12 asks: routed through cells where ports block every grid line, or leaving along a border (X15)",
            generated = mapOf(
                EdgeRouting.RECTILINEAR to listOf(
                    "0, 9, 17, 27, 29, 31, 44, 53, 61, 64, 74, 86, 91, 100, 102, 105, 117, 125-126, 131, 134, 159, 161",
                    "164, 210, 223-224, 229, 232, 237, 249, 252, 256, 293, 299, 319, 333, 336, 340, 357, 359, 362",
                    "366-367, 378, 393, 400-401, 413, 429, 431, 433, 435, 443, 452, 457, 460, 463, 469, 477, 479, 482"
                ),
                EdgeRouting.BUS to listOf(
                    "17, 19, 21, 29, 31, 33, 36, 41-42, 68, 70, 74, 79, 83, 89, 97, 102, 117, 120, 139, 151-152, 180, 183",
                    "195, 206, 210, 215, 232, 252, 256, 261-262, 264, 281, 284, 299, 307-308, 313-314, 318, 324, 328",
                    "332-333, 336, 345, 348, 359, 362, 376, 378, 383, 393, 400-401, 423, 425, 429, 431, 443, 449, 451-452",
                    "457, 469, 472, 477, 479, 486"
                )
            )
        )
    )
}
