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
            "H3",
            "generated spacings below the router margin (expected), and nodes overlapping in TREE levels (I8)",
            generated = mapOf(
                EdgeRouting.RECTILINEAR to listOf(
                    "9, 11, 24, 27, 29, 32, 36-37, 46, 56, 62, 66-67, 73, 77, 81, 88-91, 94-95, 106, 109, 111, 113, 129",
                    "131, 134, 136, 140, 144, 147-148, 151, 153-154, 160, 166, 171, 174, 183, 186-187, 189, 191-195, 209",
                    "211, 216, 222, 232, 235, 237-238, 243, 247, 254-255, 259, 261, 264-265, 268, 273, 277, 280, 292-293",
                    "295, 299, 303, 307-309, 315, 318, 321, 331, 335, 349, 354, 356-357, 359, 367, 372-373, 378, 390",
                    "393-395, 402, 406, 411-412, 414, 420-421, 428, 431-432, 441, 444, 447, 449-450, 455, 458, 463, 465",
                    "471-472, 478-480, 484, 486, 488, 492, 494-496"
                ),
                EdgeRouting.DIRECT to listOf(
                    "9, 11, 24, 27, 29, 32, 36-37, 46, 56, 62, 66-67, 73, 77, 81, 88-91, 94-95, 106, 109, 111, 113, 129",
                    "131, 134, 136, 140, 144, 147-148, 151, 153-154, 160, 166, 171, 174, 183, 186-187, 189, 191-195, 209",
                    "211, 216, 222, 232, 235, 237-238, 243, 247, 254-255, 259, 261, 264-265, 268, 273, 277, 280, 292-293",
                    "295, 299, 303, 307-309, 315, 318, 321, 331, 335, 349, 354, 356-357, 359, 367, 372-373, 378, 390",
                    "393-395, 402, 406, 411-412, 414, 420-421, 428, 431-432, 441, 444, 447, 449-450, 455, 458, 463, 465",
                    "471-472, 478-480, 484, 486, 488, 492, 494-496"
                ),
                EdgeRouting.BUS to listOf(
                    "9, 11, 24, 29, 32, 36-37, 46, 56, 62, 65-67, 73, 77-78, 81, 88-91, 94-95, 106, 109, 111, 113, 129",
                    "131, 134, 136, 140, 144, 147-148, 151, 153-154, 160, 166, 171, 174, 178, 183, 186-187, 189-195, 209",
                    "211, 216, 219, 222, 232, 235, 238, 243, 247, 254-255, 259, 261, 264-265, 268, 273, 277, 280, 292-293",
                    "295, 303, 307-309, 315, 318, 321, 325, 331, 335, 349, 354, 356-357, 359, 363, 367, 372-373, 378, 390",
                    "393-395, 402, 406, 411-412, 414, 420-421, 428, 430-432, 441, 444, 447, 449-450, 455, 458, 463, 465",
                    "471-472, 478-480, 484, 486, 488, 492, 494-496"
                )
            )
        ),
        Entry(
            "H4",
            "some edges that end on edges are not drawn at all (I17)",
            generated = mapOf(
                EdgeRouting.RECTILINEAR to listOf(
                    "15, 83, 89, 180, 206, 210, 362, 446, 452, 477"
                ),
                EdgeRouting.DIRECT to listOf(
                    "15, 83, 89, 108, 180, 206, 210, 269, 340, 362, 446, 452, 477"
                ),
                EdgeRouting.BUS to listOf(
                    "22, 52, 68, 105, 108, 122, 213, 269, 460"
                )
            )
        ),
        Entry(
            "H8",
            "routes that reach an end from inside its node, about half of them the router's no-path fallback (I4), the rest not yet classified",
            generated = mapOf(
                EdgeRouting.RECTILINEAR to listOf(
                    "19, 36, 69, 117, 252, 256, 294, 299, 318, 345, 363, 401, 420, 452, 490"
                ),
                EdgeRouting.BUS to listOf(
                    "7, 10, 179, 181, 188, 213, 218, 284, 327, 345, 383, 457"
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
                    "0-5, 7-10, 12-14, 16-24, 26-27, 29-36, 38-49, 51-54, 56-62, 64-74, 76-87, 89-98, 100-105, 107-113",
                    "117, 119-127, 129, 131, 133-144, 146-156, 158-162, 164, 166, 169-175, 177-195, 197-200, 202, 205-207",
                    "209-219, 221-224, 226-227, 229-230, 232, 234-235, 237-244, 246-252, 254-257, 259-273, 275-280, 282",
                    "284-285, 287-294, 296-299, 301-310, 312-329, 331-338, 340-342, 344-357, 359-380, 382-383, 385-388",
                    "390-398, 400-408, 411-416, 419-421, 423, 425, 428-433, 435-437, 439, 441, 443-444, 446, 448-452, 454",
                    "456-466, 468-469, 471-491, 494-496, 498"
                ),
                EdgeRouting.BUS to listOf(
                    "0-5, 7-10, 12, 14, 16-24, 26-27, 29-44, 46, 48-49, 51-52, 54, 56-62, 64-74, 76-86, 88-98, 100-105",
                    "107-113, 115, 117-118, 120-127, 129, 131-144, 146-162, 164, 166, 169, 171-175, 177-183, 185-193, 195",
                    "197-200, 202-208, 210-219, 221-224, 226-227, 229-230, 232, 235, 237, 239-240, 242-252, 254-257",
                    "259-262, 264-268, 270-273, 275-282, 284-285, 288-294, 296-299, 301-303, 306-338, 340-342, 344-357",
                    "359-367, 369-380, 382-383, 385-388, 390-391, 393-398, 400-404, 407-408, 411-417, 419-421, 423-425",
                    "427-436, 438-441, 443-444, 446, 448-454, 456-466, 468-469, 471-475, 477-491, 494-498"
                )
            )
        ),
        Entry(
            "H11",
            "the router's no-path fallback (I4), and self loops placed outside their container (I11)",
            generated = mapOf(
                EdgeRouting.BUS to listOf(
                    "107, 127"
                )
            )
        ),
        Entry(
            "H12",
            "side restrictions not always met (I13); port ends leaving the wrong way, edges from a port to its own owner leave inwards (part 1 v1.9)",
            generated = mapOf(
                EdgeRouting.RECTILINEAR to listOf(
                    "0, 2-3, 6-7, 10, 17-18, 20, 27, 29, 31, 33-36, 38, 41, 48-49, 52, 56-58, 60, 62, 67-69, 72, 74",
                    "77-79, 81-83, 85-86, 89-90, 94-95, 98, 100-101, 103-105, 110, 112, 117, 124-125, 129, 131, 134",
                    "137-139, 142-143, 147-148, 151, 153-154, 158-160, 165-166, 169, 171, 174, 177, 179, 181, 184, 186",
                    "189, 191, 195, 198-200, 205-206, 210-212, 215-216, 218, 222-223, 226, 229, 232, 237, 239, 243-244",
                    "247-249, 257, 259, 262, 264-265, 267, 269, 272-273, 275, 277-278, 284, 288-289, 292-294, 296-299",
                    "302-303, 308-309, 312-313, 318-319, 321-322, 325, 327-328, 332, 334-336, 342, 344-346, 348, 353-354",
                    "360-363, 366-368, 370, 372-373, 378, 386, 388, 392-393, 397-398, 400-404, 406, 413-416, 419-421, 423",
                    "425, 428, 432-433, 435, 437, 449, 452, 456-458, 461-464, 466, 469, 471-472, 475, 480, 482-483",
                    "486-491, 494-496"
                ),
                EdgeRouting.BUS to listOf(
                    "0-2, 6-8, 10, 17, 19, 27, 31-33, 35-36, 39-41, 43-44, 49, 52, 54, 56, 59, 61, 64, 67-69, 77-80, 83",
                    "86, 89-92, 94-95, 97, 104, 112-113, 117, 122, 125-126, 129, 131-135, 139, 141, 144, 147-148, 151",
                    "154, 158-159, 161-162, 171, 175, 177-179, 181, 183, 186-188, 195, 199, 205-206, 210, 215-218",
                    "221-224, 226, 232, 237, 239-240, 244, 246-247, 249, 262, 268, 271, 273, 277-280, 284-285, 288",
                    "292-294, 298-299, 308, 312-313, 316, 318-319, 321, 325, 329-330, 332, 334-335, 340, 344-345, 347-350",
                    "353-356, 359-360, 363-364, 366-367, 377-378, 382-383, 385, 387-388, 393-394, 397, 400, 403-404, 407",
                    "411, 413, 415-416, 419-421, 423, 428, 431-432, 435-436, 443, 446, 449, 451-453, 457-458, 461, 463",
                    "468-469, 471, 475, 478-480, 482-484, 486-490, 495, 498"
                )
            )
        ),
        Entry(
            "H14",
            "BUS loops from a port back into its owner closer than the edge spacing to other loops of that node",
            generated = mapOf(
                EdgeRouting.BUS to listOf(
                    "43, 195, 204, 390, 465"
                )
            )
        ),
        Entry(
            "H15",
            "bus members that do not leave the bus node through the bus side (I20)",
            generated = mapOf(
                EdgeRouting.BUS to listOf(
                    "30, 107, 127, 149, 152-153, 193, 271, 291, 335, 350, 480, 497"
                )
            )
        )
    )
}
