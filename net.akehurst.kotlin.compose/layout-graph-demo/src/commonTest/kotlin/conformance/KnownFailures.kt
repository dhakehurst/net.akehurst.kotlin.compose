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
            "H2",
            "a child's ports stick out of the container's child area (spec part 2, I7)",
            generated = mapOf(
                EdgeRouting.RECTILINEAR to listOf(
                    "62, 68, 90, 101, 198, 216, 264, 342, 354, 377"
                ),
                EdgeRouting.DIRECT to listOf(
                    "62, 68, 90, 101, 198, 216, 264, 342, 354, 377"
                ),
                EdgeRouting.BUS to listOf(
                    "67-68, 98, 198, 216, 268, 342, 347, 354, 377, 490, 496"
                )
            )
        ),
        Entry(
            "H3",
            "generated spacings below the router margin (expected), and nodes overlapping in TREE levels (I8)",
            generated = mapOf(
                EdgeRouting.RECTILINEAR to listOf(
                    "9, 11, 24, 26-27, 29, 32, 36-37, 46, 56, 62, 65-67, 73, 77-78, 81, 88-91, 94-95, 106, 109, 111, 113",
                    "129, 131, 134, 136, 140, 144, 147-148, 151, 153-154, 160, 166, 171, 173-174, 178, 180, 183, 185-187",
                    "189, 191-195, 209, 211, 216, 222, 232, 235, 237-238, 243, 247, 251, 254-255, 259-261, 264-265, 268",
                    "273, 277, 280, 292-293, 295, 299, 303, 307-309, 315, 318, 321, 325, 331, 335, 347, 349, 354, 356-357",
                    "359, 367, 372-373, 378, 390, 393-395, 402, 406, 408, 411-412, 414, 420-421, 428, 431-432, 441, 444",
                    "447, 449-450, 455, 458, 463, 465, 471-472, 478-480, 484, 486, 488, 492, 494-496"
                ),
                EdgeRouting.DIRECT to listOf(
                    "9, 11, 24, 26-27, 29, 32, 36-37, 46, 56, 62, 65-67, 73, 77-78, 81, 88-91, 94-95, 106, 109, 111, 113",
                    "129, 131, 134, 136, 140, 144, 147-148, 151, 153-154, 160, 166, 171, 173-174, 178, 180, 183, 185-187",
                    "189, 191-195, 209, 211, 216, 222, 232, 235, 237-238, 243, 247, 251, 254-255, 259-261, 264-265, 268",
                    "273, 277, 280, 292-293, 295, 299, 303, 307-309, 315, 318, 321, 325, 331, 335, 347, 349, 354, 356-357",
                    "359, 367, 372-373, 378, 390, 393-395, 402, 406, 408, 411-412, 414, 420-421, 428, 431-432, 441, 444",
                    "447, 449-450, 455, 458, 463, 465, 471-472, 478-480, 484, 486, 488, 492, 494-496"
                ),
                EdgeRouting.BUS to listOf(
                    "9, 11, 24, 27, 29, 32, 36-37, 46, 56, 62, 65-67, 69, 73, 77-78, 81, 88-91, 94-95, 106, 109, 111, 113",
                    "129, 131, 134, 136, 140, 144, 147-148, 151, 153-154, 160, 166, 171, 173-174, 178, 183, 185-187",
                    "189-195, 209, 211, 216, 219, 222, 232, 235, 238, 243, 247, 254-255, 259-261, 264-265, 268, 273, 277",
                    "280, 292-293, 295, 303, 307-309, 315, 318, 321, 325, 331, 335, 349, 354, 356-357, 359, 363, 367",
                    "372-373, 378, 390, 393-395, 402, 406, 411-412, 414, 420-421, 428, 430-432, 441, 444, 447, 449-450",
                    "455, 458, 463, 465, 471-472, 478-480, 484, 486, 488, 492, 494-496"
                )
            )
        ),
        Entry(
            "H4",
            "some edges that end on edges are not drawn at all (I17)",
            generated = mapOf(
                EdgeRouting.RECTILINEAR to listOf(
                    "15, 22, 83, 89, 180, 206, 210, 362, 446, 452, 477"
                ),
                EdgeRouting.DIRECT to listOf(
                    "15, 22, 83, 89, 108, 180, 206, 210, 269, 333, 340, 362, 446, 452, 477"
                ),
                EdgeRouting.BUS to listOf(
                    "22, 52, 68, 105, 108, 122, 213, 269, 397, 460"
                )
            )
        ),
        Entry(
            "H8",
            "routes that reach an end from inside its node, about half of them the router's no-path fallback (I4), the rest not yet classified",
            generated = mapOf(
                EdgeRouting.RECTILINEAR to listOf(
                    "19, 36, 48, 69, 117, 138, 162, 226, 252, 256, 318, 332, 345, 363, 401, 420, 431, 452, 490"
                ),
                EdgeRouting.BUS to listOf(
                    "7, 10, 179, 181, 188, 213, 218, 284, 327, 360, 366, 370, 379, 383, 403"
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
                    "0-5, 7-10, 12-14, 16-21, 23-24, 26-27, 29-49, 51-54, 56-62, 64-74, 76-87, 89-98, 100-105, 107-113",
                    "117, 119-127, 129, 131, 133-156, 158-162, 164, 166, 169-175, 177-195, 197-200, 202, 205-207, 209-219",
                    "221-224, 226-227, 229-230, 232, 234-235, 237, 239-244, 246-249, 251-252, 254-257, 259-273, 275-280",
                    "282, 284-285, 287-294, 296-299, 301-329, 331-338, 340-342, 344-357, 359-380, 382-383, 385-388",
                    "390-397, 400-408, 411-416, 419-421, 423, 425, 428-433, 435-437, 439, 441, 443-444, 446, 448-452, 454",
                    "456-466, 468-469, 471-491, 494-498"
                ),
                EdgeRouting.BUS to listOf(
                    "0-5, 7-10, 12, 14, 16-24, 26-27, 29-44, 46, 48-49, 51-52, 56-62, 64-74, 76-98, 100-105, 107-113, 115",
                    "117-118, 120-127, 129, 131-162, 164, 166, 169, 171-175, 177-183, 185-193, 195, 197-200, 202-208",
                    "210-219, 221-224, 226-227, 229-230, 232, 235, 237, 239-240, 242-252, 254-257, 259-262, 264-268",
                    "270-273, 275-282, 284-285, 288-294, 296-299, 301-303, 306-338, 340, 342, 344-357, 359-367, 369-380",
                    "382-388, 390-391, 393-398, 400-404, 407-408, 411-417, 419-421, 423-425, 427-436, 438-441, 443-444",
                    "446, 448-454, 456-466, 468-469, 471-475, 477-491, 494-498"
                )
            )
        ),
        Entry(
            "H11",
            "the router's no-path fallback (I4), and self loops placed outside their container (I11)",
            generated = mapOf(
                EdgeRouting.RECTILINEAR to listOf(
                    "0-2, 4, 8, 10, 12-13, 16-18, 20-21, 26, 29-30, 32-35, 37-39, 42, 49, 51-52, 56, 58-60, 62, 65-71, 73",
                    "76-79, 81-83, 85, 90-95, 97-98, 101-105, 107, 109-111, 114, 117, 121-123, 125-127, 129, 131, 134-139",
                    "141, 144-147, 149-150, 152-154, 156, 158, 161-162, 164-166, 169, 172, 174, 178-179, 181, 183, 186",
                    "188-190, 192-193, 195, 197-198, 202, 204, 206-211, 213, 215-218, 221, 226, 229-232, 235, 237, 239",
                    "243-244, 247, 254-257, 260, 262-264, 268, 270-272, 276-278, 280, 284-285, 287-288, 290-292, 294, 297",
                    "299, 302-304, 307-310, 312, 316-317, 319-323, 326-327, 329, 332, 334-335, 337, 341-342, 344, 347-348",
                    "350, 353, 356-357, 359-360, 362-364, 366-367, 369, 371-373, 376-377, 380, 382-383, 385, 387-388",
                    "390-391, 393, 395, 397-404, 407-408, 411-412, 414-416, 419, 421, 423-425, 428-429, 435, 438-439, 441",
                    "449, 451-454, 457-458, 463, 465-469, 471, 473, 475, 478-479, 481-482, 484-485, 487-488, 490, 496-497"
                ),
                EdgeRouting.DIRECT to listOf(
                    "0-4, 7-8, 12-14, 16-18, 20-21, 27, 29-32, 34-35, 37-39, 42, 48-49, 52, 56, 58-61, 65, 67-73, 76-77",
                    "79-82, 85-86, 90-94, 97, 99, 101-105, 107, 109-112, 117, 120-127, 129, 131, 134-135, 137-138",
                    "143-145, 147-150, 152-154, 156, 161-162, 165, 169, 174, 178-181, 183, 186, 189-193, 195, 197-199",
                    "202, 204, 206-207, 209-211, 213-214, 216-219, 221, 223, 226-227, 229-232, 235, 237, 239-241, 243-244",
                    "247, 254-257, 259-260, 262-265, 268, 270-272, 276-278, 280, 284-285, 287, 289-292, 304, 307-310, 312",
                    "314, 316-317, 319-324, 326-327, 332, 334-335, 338, 341-342, 344, 349, 353, 355-357, 359-360, 362",
                    "364, 367, 369, 371, 376-377, 379, 383, 385, 387-388, 391, 393, 395, 397-404, 407-408, 411-412",
                    "414-416, 418-419, 421, 423-425, 428-429, 432, 435-436, 438-439, 441, 444, 449-450, 452-454, 458",
                    "462-463, 465-469, 471, 473, 475, 479, 481-488, 490, 496-497"
                ),
                EdgeRouting.BUS to listOf(
                    "0-4, 8-10, 13-14, 17-19, 27, 29, 31-32, 38-40, 42-43, 46-47, 49, 52, 56-60, 62, 64-66, 68-69, 71",
                    "73-74, 80-81, 84, 89, 94-99, 101-104, 107, 109-110, 112, 114, 117, 121-123, 125-127, 129, 131",
                    "133-134, 137-138, 147-149, 151-152, 154, 157-162, 164, 169, 171-174, 177-180, 186-191, 193, 195, 198",
                    "207-210, 212-214, 216-217, 219, 226-227, 231-232, 235, 239-240, 242-243, 247-249, 255-256, 258",
                    "260-265, 267-268, 270, 272-273, 278, 280, 282-283, 285, 287-288, 290-293, 299, 302-303, 307, 309",
                    "315-318, 320-323, 325, 327, 331-335, 340-342, 344, 346-347, 349, 354-357, 359, 361, 364-367, 371-373",
                    "376-377, 379, 382, 385, 388, 390-391, 394, 397-404, 411-412, 414, 419-421, 424, 429, 432-434, 436",
                    "438, 441, 444, 454, 456-457, 461, 465-469, 471, 473, 475, 477-482, 484-486, 488-490, 496"
                )
            )
        ),
        Entry(
            "H12",
            "side restrictions not always met (I13); port ends leaving the wrong way",
            generated = mapOf(
                EdgeRouting.RECTILINEAR to listOf(
                    "0, 2-3, 6-7, 10, 17-18, 20-21, 27, 29, 31, 33-39, 41, 48-49, 52, 56-60, 62, 66-69, 72, 74, 77-83",
                    "85-86, 89-90, 94-95, 97-98, 100-105, 110-112, 117, 123-125, 129, 131, 134, 136-139, 142-144, 146-148",
                    "151-154, 158-160, 165-166, 169-171, 174, 177-181, 184, 186, 189, 191-193, 195, 198-200, 205-206",
                    "210-213, 215-216, 218-219, 222-223, 226, 229, 232, 237, 239, 243-244, 247-250, 257, 259, 261-262",
                    "264-265, 267, 269, 272-273, 275, 277-278, 284, 288-289, 292-294, 296-299, 303-305, 308-310, 312-313",
                    "318-319, 321-322, 325, 327-328, 330, 332-336, 342, 344-346, 348, 353-354, 360-363, 366-368, 370",
                    "372-373, 377-378, 381, 385-386, 388, 390-394, 397-398, 400-404, 406, 413-416, 419-421, 423-425, 428",
                    "432-433, 435, 437-438, 444, 446, 449, 452-454, 456-458, 461-466, 469, 471-472, 475, 480, 482-483",
                    "486-491, 494-496"
                ),
                EdgeRouting.BUS to listOf(
                    "0-2, 4-8, 10, 14, 16-17, 19, 21, 24, 26-27, 29, 31-33, 35-36, 39-41, 43-44, 48-49, 52, 56-57, 59, 61",
                    "64, 67-69, 77-80, 82-83, 86, 89-92, 94-95, 97-98, 104, 112-113, 117, 119, 122, 125-126, 129, 131-135",
                    "139, 141, 143-144, 147-148, 151, 154, 157-159, 161-162, 170-171, 173-175, 177-181, 183, 186-188, 195",
                    "198-199, 205-206, 210, 213, 215-218, 221-224, 226-227, 232, 235, 237, 239-240, 244, 246-247, 249",
                    "256, 260, 262, 268, 270-271, 273, 275, 277-280, 284-285, 288, 292-294, 298-299, 305, 307-308",
                    "312-313, 316, 318-322, 325-327, 329-330, 332, 334-335, 337-338, 340, 342, 344-345, 347-350, 353-356",
                    "359, 362-364, 366-367, 376-378, 380, 382-383, 385, 387-388, 393-394, 397, 399-400, 402-404, 407",
                    "410-413, 415-416, 419-421, 423, 428, 431-433, 435-436, 441, 443, 446, 449, 451-453, 457-461, 463",
                    "466, 468-469, 471-472, 475, 478-480, 482-484, 486-490, 495-498"
                )
            )
        ),
        Entry(
            "H14",
            "self loops with other than three segments, or not out of and back into one side (I14)",
            generated = mapOf(
                EdgeRouting.RECTILINEAR to listOf(
                    "62, 280, 399, 416"
                ),
                EdgeRouting.BUS to listOf(
                    "26, 72, 179, 379, 403"
                )
            )
        ),
        Entry(
            "H15",
            "bus members that do not leave the bus node through the bus side (I20)",
            generated = mapOf(
                EdgeRouting.BUS to listOf(
                    "30, 107, 117, 127, 149, 152-153, 193, 271, 291, 335, 350, 480, 497"
                )
            )
        )
    )
}
