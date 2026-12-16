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
 * Fingerprints of the layouts of the first 50 generated instances of each routing, taken on the JVM (H16 b). They
 * change whenever a layout changes: then take them again on the JVM (all targets must agree).
 */
internal object LayoutFingerprints {
    val byRouting: Map<EdgeRouting, String> = mapOf(
        EdgeRouting.RECTILINEAR to listOf(
            "47b83e04 147c1ff7 e06eab5f 1a3ce04b 12badfa 1c124cf ea3cecab 4a7f8bc7",
            "b263bc83 ec3e17b 94f635fc 2084af1c b49550f7 722cd1a3 fa95c50e 10713d9f",
            "3915ea03 e2b18104 e51a5462 5cc4cfba 188df457 9abc11ed a44fcc8b 6dc6073",
            "24c701e1 70c1d33a 2bad064e aacf2f84 f3758943 2421ba3a 5e75aefa 8511f7fe",
            "bb98862 6f00816f fe868231 e1045ee6 959a63de 29e3864b a69be0cb 2cc8c730",
            "926336d8 a8e57aaf dffe9aa4 cbfb40ce 120ce688 fcc03292 cdcaf0b0 51d776ab",
            "4a2b446f d3cdcda1"
        ).joinToString(" "),
        EdgeRouting.DIRECT to listOf(
            "ac1459cd 80adc624 67e4b82 dea60ef0 8d95c113 4705db9c 633468a4 4ad1dced",
            "c116515 909c3db0 ccf77be9 157e9cd2 d85330ec 31ff99ba b7c343a8 92250da0",
            "96c0ad63 117905e3 9eca0dc8 f1b63120 ca6c6d56 5316e77b 9199bf7e 285041bd",
            "74d844db 56e9f910 209d98da 29cd59f5 cd00f596 2a37a78d f08505 67c061b2",
            "a52066b0 64dafdfd ca910e25 ba13f245 dfbf6d54 891541b4 ed2ce2d c062eb50",
            "fb19c64a 16f271f6 9a1794fd 9b3c44d8 cbec4275 133d1eb9 722f5d50 ef208352",
            "199f78a0 a878f5ba"
        ).joinToString(" "),
        EdgeRouting.BUS to listOf(
            "ca207952 7b41b3a2 5c72a8e f9f27459 db8e29a4 d393be99 992ad8 38c023ff",
            "6b3aea41 1d063bfb 2b2c850d a908785d bbf59c9e 96bc52ef c28e1084 2b98d5fb",
            "ca6f5bb6 1f4f5e92 3a66702c d15735c5 27aef2cb 5e027b7 eb4ecc2 bcc6bfaf",
            "4bb9933e 70f1d9ee b551bf5c 9f684746 a68becfd 5725c2ed f42183e7 df152ef5",
            "f8f5fab3 2f6806b 562bdb72 d15cd335 b231572b 5df393d a061d7f 795484e2",
            "45e9364 71e9d0af bd39833e 32cab3e9 ecfbc4fd da1ea3b1 df48a65e b2679d5d",
            "df6ca6bc c19aaa5e"
        ).joinToString(" ")
    )
}
