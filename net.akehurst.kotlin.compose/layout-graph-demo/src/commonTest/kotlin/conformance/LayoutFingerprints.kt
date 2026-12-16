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
            "47b83e04 147c1ff7 e06eab5f 1a3ce04b c868c6ef 1c124cf ea3cecab 264b250d",
            "a43285be ec3e17b 94f635fc 2084af1c b49550f7 722cd1a3 fc9c2107 10713d9f",
            "3915ea03 89426dd6 e51a5462 5cc4cfba 188df457 e848167d a44fcc8b 6dc6073",
            "24c701e1 70c1d33a 2bad064e aacf2f84 f3758943 49fddf93 5e75aefa bfc0c1df",
            "bb98862 6f00816f 37d36285 586f8efe 3268ff8d 29e3864b a81e92ca 2cc8c730",
            "926336d8 a8e57aaf dffe9aa4 57ac6702 4fc21540 fcc03292 cdcaf0b0 51d776ab",
            "c6bb8cf8 b67fb9e3"
        ).joinToString(" "),
        EdgeRouting.DIRECT to listOf(
            "ac1459cd 80adc624 67e4b82 dea60ef0 ad32fe97 4705db9c 633468a4 376b742",
            "5af0467e 909c3db0 ccf77be9 157e9cd2 d85330ec 31ff99ba 9c078631 92250da0",
            "96c0ad63 494cc4bd 9eca0dc8 f1b63120 ca6c6d56 779d218b 9199bf7e 285041bd",
            "74d844db 56e9f910 209d98da 29cd59f5 cd00f596 cc6bea44 f08505 182bd898",
            "a52066b0 64dafdfd 4cdb0a44 500663f 3fb4b17 891541b4 867e2b47 c062eb50",
            "fb19c64a 16f271f6 9a1794fd 43ac8bb3 d465994d 133d1eb9 722f5d50 ef208352",
            "1a9e9d15 aa4fa83f"
        ).joinToString(" "),
        EdgeRouting.BUS to listOf(
            "ca207952 7b41b3a2 5c72a8e f9f27459 64698df4 d393be99 992ad8 5fd7bc7d",
            "a8d4e95a 1d063bfb 2b2c850d a908785d bbf59c9e 96bc52ef f261da7f 2b98d5fb",
            "ca6f5bb6 fce5cc1d 3a66702c d15735c5 27aef2cb 96ffbea9 eb4ecc2 bcc6bfaf",
            "4bb9933e 70f1d9ee b551bf5c 9f684746 a68becfd 5b3883fe f42183e7 1bd60d43",
            "f8f5fab3 2f6806b fea79e71 2d5f7cac a9722ca7 5df393d 77705a44 795484e2",
            "45e9364 71e9d0af bd39833e 32cab3e9 a70f0ea9 da1ea3b1 df48a65e b2679d5d",
            "6ebd78f2 bf4899cb"
        ).joinToString(" ")
    )
}
