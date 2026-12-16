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
            "47b83e04 147c1ff7 cd4b2077 1a3ce04b 19b64cd3 1c124cf ea3cecab 13115f3f",
            "8cc7f899 ec3e17b aa0e53e2 2084af1c b49550f7 722cd1a3 254bb03 10713d9f",
            "3915ea03 68b01679 e51a5462 5cc4cfba 188df457 480985cf a44fcc8b 6dc6073",
            "24c701e1 70c1d33a 22ca472e aacf2f84 f3758943 7be126a9 5e75aefa f89052da",
            "bb98862 6f00816f ab6d76ae 56f78428 556c9e70 29e3864b 75a3fe02 2cc8c730",
            "926336d8 a8e57aaf dffe9aa4 693366e7 f2b52b6e fcc03292 cdcaf0b0 51d776ab",
            "1ad453ce 2f1155df"
        ).joinToString(" "),
        EdgeRouting.DIRECT to listOf(
            "ac1459cd 80adc624 64956e2a dea60ef0 760df05c 4705db9c 633468a4 a80bda55",
            "75eebcbc 909c3db0 90bbd789 157e9cd2 d85330ec 31ff99ba f4563975 92250da0",
            "96c0ad63 ccd90133 9eca0dc8 f1b63120 ca6c6d56 2cd12fc9 9199bf7e 285041bd",
            "74d844db 56e9f910 5bf1a1ed 29cd59f5 cd00f596 2da2f0c9 f08505 f764e6d5",
            "a52066b0 64dafdfd e757d672 2cfcb06d 2f234c38 891541b4 a649fe6a c062eb50",
            "fb19c64a 16f271f6 9a1794fd 68455f15 658bb5ab 133d1eb9 722f5d50 ef208352",
            "8b113d75 2b62f3e5"
        ).joinToString(" "),
        EdgeRouting.BUS to listOf(
            "ca207952 7b41b3a2 f1e8e94f f9f27459 f0ad23d1 d393be99 992ad8 9a86e7ba",
            "e7ac8ad9 1d063bfb e6972337 a908785d bbf59c9e 96bc52ef 838cdfa5 2b98d5fb",
            "ca6f5bb6 afd55c48 3a66702c d15735c5 27aef2cb 9b9f08e4 eb4ecc2 bcc6bfaf",
            "4bb9933e 70f1d9ee b551bf5c 9f684746 a68becfd ed9686de f42183e7 34bb2f79",
            "f8f5fab3 2f6806b cbc832fc 2d71e229 53486797 5df393d 484477c8 795484e2",
            "45e9364 71e9d0af bd39833e d94b8132 e48701eb da1ea3b1 df48a65e b2679d5d",
            "3e0997b1 88f78098"
        ).joinToString(" ")
    )
}
