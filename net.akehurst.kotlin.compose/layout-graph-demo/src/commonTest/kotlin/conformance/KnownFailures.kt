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
        "duplicate edge id" to "edge ids are not checked to be unique across levels (not yet classified)"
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
            "padding hints grow the container, but its children are not moved in by the left and top hints (not yet classified)",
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
            "an edge from a port of a collapsed container into its hidden contents is drawn (I12)",
            demo = listOf(
                "border_placed_nodes_bus_collapsed_Controller",
                "border_placed_nodes_direct_collapsed_Controller",
                "border_placed_nodes_rectilinear_collapsed_Controller",
                "port_labels_bus_collapsed_Drivetrain",
                "port_labels_direct_collapsed_Drivetrain",
                "port_labels_rectilinear_collapsed_Drivetrain",
                "ports_with_ports_bus_collapsed_Equation",
                "ports_with_ports_direct_collapsed_Equation",
                "ports_with_ports_rectilinear_collapsed_Equation",
                "uml_composite_structure_diagram_bus_collapsed_Controller",
                "uml_composite_structure_diagram_direct_collapsed_Controller",
                "uml_composite_structure_diagram_rectilinear_collapsed_Controller"
            )
        ),
        Entry(
            "H4",
            "some edges that end on edges are not drawn at all (not yet classified)",
            generated = mapOf(
                EdgeRouting.RECTILINEAR to listOf(
                    "15, 22, 83, 89, 180, 206, 210, 362, 446, 452, 477"
                ),
                EdgeRouting.DIRECT to listOf(
                    "15, 22, 83, 89, 108, 180, 206, 210, 269, 284, 333, 340, 362, 446, 452, 477"
                ),
                EdgeRouting.BUS to listOf(
                    "22, 52, 68, 105, 108, 122, 213, 269, 397, 460"
                )
            )
        ),
        Entry(
            "H5",
            "ports on curved and polygon hosts are placed up to a few dp off the outline (part 2, I16)",
            generated = mapOf(
                EdgeRouting.RECTILINEAR to listOf(
                    "10, 16, 27, 33, 36, 52, 58, 61, 69, 74, 78, 83, 111-112, 117, 151, 154, 159, 161, 205, 218, 221-222",
                    "232, 261, 264, 271, 284, 293, 299, 308, 310, 313, 323, 325, 328, 333, 347, 360, 366, 393-394, 397",
                    "401, 413-414, 420, 425, 429, 431, 435-436, 459, 463-464, 482-483"
                ),
                EdgeRouting.DIRECT to listOf(
                    "10, 16, 27, 33, 36, 52, 58, 61, 69, 74, 78, 83, 111-112, 117, 151, 154, 159, 161, 205, 218, 221-222",
                    "232, 261, 264, 271, 284, 293, 299, 308, 310, 313, 323, 325, 328, 333, 347, 360, 366, 393-394, 397",
                    "401, 413-414, 420, 425, 429, 431, 435-436, 459, 463-464, 482-483"
                ),
                EdgeRouting.BUS to listOf(
                    "10, 16, 27, 33, 36, 58, 61, 74, 78, 83, 91, 111-112, 117, 129, 154, 159, 161, 174, 183, 205, 215",
                    "218, 222, 232, 244, 261, 264, 271, 293-294, 299, 308, 310, 313, 323-325, 328, 333, 345, 355, 359",
                    "362-363, 366, 393, 395, 400-401, 403, 420, 425, 429, 435-436, 446, 457, 459, 482-483, 485"
                )
            )
        ),
        Entry(
            "H7",
            "port labels on curved and polygon hosts end up to a few dp from the outline (part 2, I16)",
            generated = mapOf(
                EdgeRouting.RECTILINEAR to listOf(
                    "16, 33, 39, 78, 83, 91, 97, 112, 264, 299, 310, 313, 347, 394, 397, 401, 431, 436"
                ),
                EdgeRouting.DIRECT to listOf(
                    "16, 33, 39, 78, 83, 91, 97, 112, 264, 299, 310, 313, 347, 394, 397, 401, 431, 436"
                ),
                EdgeRouting.BUS to listOf(
                    "7, 16, 27, 33, 61, 74, 78, 83, 91, 112, 218, 222, 244, 299, 308, 313, 359, 436, 446, 463, 469"
                )
            )
        ),
        Entry(
            "H8",
            "DIRECT edges at ports end on the owner's border, not at the port (I9)",
            demo = listOf(
                "border_placed_nodes_direct",
                "border_placed_nodes_direct_collapsed_Controller",
                "node_outlines_direct",
                "port_labels_direct",
                "port_labels_direct_collapsed_Drivetrain"
            )
        ),
        Entry(
            "H8",
            "RECTILINEAR ends 3-5 dp off non-rectangular outlines (I10); DIRECT edges at ports end on the owner (I9)",
            generated = mapOf(
                EdgeRouting.RECTILINEAR to listOf(
                    "1, 4, 7-8, 14, 18-19, 26-27, 33-34, 36, 42, 48-49, 53, 56, 66-67, 69, 71-72, 74, 79, 83, 86, 91-92",
                    "94-95, 105, 107, 110, 117, 120, 124, 127, 129, 131, 133, 138-139, 144, 147, 156, 161-162, 172, 177",
                    "192, 195, 199-200, 205-207, 210, 213, 215-216, 218, 222-224, 226, 229-230, 232, 239, 244, 248, 252",
                    "256, 262, 264, 267, 270, 272, 276-277, 288, 292, 294, 299, 305, 310, 313, 318-319, 324-325, 328",
                    "331-332, 334, 340, 345, 348, 355-356, 362-364, 366, 370-371, 373, 378-379, 381, 385, 391, 393-395",
                    "397, 399-401, 403, 409, 413-414, 419-420, 428, 431-432, 435, 446, 452, 457, 462, 464, 466, 469, 482",
                    "486-487, 489-490"
                ),
                EdgeRouting.DIRECT to listOf(
                    "0-1, 3-4, 6-10, 12-14, 16-19, 21-24, 26-27, 29, 31-40, 42-43, 45-46, 48-49, 51-54, 56-62, 64-74",
                    "76-98, 101-105, 107, 109-115, 117-118, 120-127, 129-131, 133-135, 137-159, 161-162, 164, 166",
                    "169-174, 177-184, 186-195, 197, 199-200, 202, 205-208, 210-224, 226-230, 232-233, 235-240, 242-245",
                    "247-250, 252, 254-257, 259-268, 270-273, 275-280, 282, 284-285, 287-294, 296-299, 302-304, 306-308",
                    "310, 312-329, 331-341, 344-357, 359-364, 366-367, 369-374, 376-380, 382-386, 388, 390-391, 393-395",
                    "397-406, 409, 411-416, 419-421, 423-425, 427-436, 438-441, 444, 446-454, 456-458, 460-463, 465-469",
                    "471-473, 475-476, 478-491, 494-496, 498-499"
                ),
                EdgeRouting.BUS to listOf(
                    "1, 7-10, 14, 17-18, 26, 29, 33, 36, 46, 60, 64, 66, 73-74, 78-80, 83, 86, 89, 91, 94-95, 98, 105",
                    "110-111, 117, 120, 123, 127, 131, 134, 137, 142, 144, 151-153, 159, 179, 181, 186, 188, 192, 197",
                    "205, 213, 215, 218-219, 222, 226, 229, 232, 237, 239, 243-244, 256, 261-262, 279-280, 284, 288, 290",
                    "294, 297, 299, 302, 310, 313, 318, 325-329, 331, 334-335, 340, 345, 347-348, 359-360, 364, 366, 370",
                    "373, 383, 387, 393, 397, 400, 413, 415, 420, 423, 425, 431-432, 435, 446, 451-452, 457, 461-462, 466",
                    "469, 473, 481-482, 485-486, 490, 495"
                )
            )
        ),
        Entry(
            "H10",
            "BUS route along a node border in edges_on_edges; edges from ports into their collapsed owner (I12)",
            demo = listOf(
                "border_placed_nodes_bus_collapsed_Controller",
                "border_placed_nodes_rectilinear_collapsed_Controller",
                "edges_on_edges_bus",
                "edges_on_edges_direct_bus",
                "ports_with_ports_bus_collapsed_Equation",
                "ports_with_ports_rectilinear_collapsed_Equation"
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
                    "0-4, 7-8, 12-14, 16-18, 20-21, 27, 29-32, 34-35, 37-39, 42, 48-49, 52, 56, 58-61, 65, 67-73, 76-82",
                    "85-86, 90-94, 97, 99, 101-105, 107, 109-112, 117, 120-127, 131, 134-135, 137-138, 143-145, 147-150",
                    "152-154, 156, 161-162, 164-165, 169, 174, 178-181, 183, 186, 189-193, 195, 197-199, 202, 204",
                    "206-207, 209-211, 213, 216-219, 221, 223, 226-227, 229-232, 235, 237, 239-241, 243-244, 247, 254-257",
                    "259-260, 262-265, 268, 270-272, 276-278, 280, 284-285, 287, 289-292, 304, 307-310, 312, 314, 316-317",
                    "319-324, 326-327, 332, 334-335, 338, 341-342, 344, 349, 353, 355-357, 359-360, 362, 364, 367, 369",
                    "371, 376-377, 379, 383, 385, 387-388, 391, 393, 395, 397-404, 407-408, 411-412, 415-416, 418-419",
                    "421, 423-425, 428-429, 432, 435-436, 438-439, 441, 444, 449-450, 452-454, 458, 462-463, 465-469, 471",
                    "473, 475, 479, 481-488, 490, 496-497"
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
            "edges from a port into its own collapsed owner, which should be hidden (I12)",
            demo = listOf(
                "ports_with_ports_bus_collapsed_Equation",
                "ports_with_ports_rectilinear_collapsed_Equation",
                "uml_composite_structure_diagram_bus_collapsed_Controller",
                "uml_composite_structure_diagram_rectilinear_collapsed_Controller"
            )
        ),
        Entry(
            "H12",
            "side restrictions not always met (I13), e.g. self loops and edges into the node's own contents; port ends leaving the wrong way",
            generated = mapOf(
                EdgeRouting.RECTILINEAR to listOf(
                    "0, 2-4, 6-8, 10, 13, 16-18, 20-21, 23, 26-27, 29, 31-39, 41-42, 44-46, 48-49, 51-54, 56-62, 65-72",
                    "74, 76-83, 85-87, 89-98, 100-105, 109-112, 116-117, 120, 122-127, 129, 131, 133-134, 136-149",
                    "151-160, 163-164, 166, 169-172, 174, 177-181, 184, 186-187, 189, 191-193, 195, 197-200, 205-207",
                    "210-216, 218-219, 221-223, 226, 229-232, 235, 237, 239, 242-244, 246-250, 252, 254-257, 259-262, 264",
                    "267-271, 273, 275-280, 284, 288-289, 291-299, 302-305, 307-310, 312-314, 317-325, 327-330, 332-338",
                    "342, 344-346, 348, 350, 353-357, 359-363, 366-373, 377-378, 380-381, 385-388, 390-395, 397-404, 406",
                    "408, 411-421, 423-425, 428, 430, 432-433, 435, 437-441, 444, 446, 449-454, 456-458, 461-467, 469",
                    "471-475, 478, 480-483, 486-491, 493-498"
                ),
                EdgeRouting.BUS to listOf(
                    "0-10, 13-14, 16-17, 19-21, 23-24, 26-27, 29, 31-36, 38-46, 48-49, 51-52, 56-59, 64-69, 71, 73, 77-80",
                    "82-86, 89-98, 102, 104-105, 111-113, 117, 119, 122-127, 129, 131-135, 137, 139, 141-145, 148-149",
                    "151-154, 156-159, 161-162, 165, 170-175, 177-183, 185-191, 193, 195-199, 205-206, 208, 210, 213-218",
                    "221-224, 226-227, 232, 235, 237, 239-240, 243-244, 246-247, 249-251, 254-257, 260-265, 268, 270-271",
                    "273, 275-280, 282-285, 288, 290-294, 298-299, 302-303, 305, 307-309, 312-335, 337-338, 340-342",
                    "344-350, 353-357, 359, 362-369, 371-373, 375-378, 380, 382-383, 385-388, 391, 393-395, 397-404",
                    "407-408, 410-413, 415-416, 418-421, 423-425, 428-436, 438-441, 443, 446, 448-454, 457-461, 463",
                    "466-469, 471-473, 475, 478-479, 481-490, 493-498"
                )
            )
        ),
        Entry(
            "H14",
            "self loops with other than three segments, or not out of and back into one side (I14)",
            generated = mapOf(
                EdgeRouting.RECTILINEAR to listOf(
                    "280, 399"
                ),
                EdgeRouting.BUS to listOf(
                    "179"
                )
            )
        ),
        Entry(
            "H15",
            "bus members that do not leave the bus node through the bus side (not yet classified)",
            generated = mapOf(
                EdgeRouting.BUS to listOf(
                    "30, 107, 117, 127, 149, 152-153, 193, 271, 291, 335, 350, 480, 497"
                )
            )
        )
    )
}
