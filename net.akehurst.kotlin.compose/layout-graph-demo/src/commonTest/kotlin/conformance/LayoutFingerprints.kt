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
            "92cff297 8d275f5a c0afe8f5 de3a77b5 eb1cda34 6e280972 11ea90b4 88c35c38",
            "bd715338 323edb0b f0f6664 4fe38dfe d7022188 5d1b07ab 84eb73e4 a6ca1d4a",
            "a9eb1847 a0e5779a 273b453f 1aaa3f43 46a9bcdc b1dc58aa 2f14eeb7 5d3c2e08",
            "d77efaaa 70c1d33a 225bb1c e66154c3 f3758943 88c8e392 5ed54073 892d9100",
            "6532f969 282c998f 7670c990 729d60b3 d408fd3e 9cad014d a538be47 d81c914e",
            "7deede64 63a2776 c08beb03 57bedcd9 d7d53f34 6a7fda8e 479c32e4 4d0cb9d9",
            "68f59946 f15162df"
        ).joinToString(" "),
        EdgeRouting.DIRECT to listOf(
            "798361c1 19453286 d416482b 791209b 4cff0afc a09592d8 cb696f23 66599fb8",
            "6f7fbb4a df5904a3 c458c638 f15e2883 7f793875 a4c58884 946dd424 bcffd8a5",
            "bd84c84 2b947927 d27a8627 a86bf736 a04e0fb2 33ade0d4 4c5af818 938ac693",
            "1be388ab 56e9f910 5b682c4 6b8a2f2d cd00f596 f409d9a0 810bd5ae 8364a256",
            "c1f1eb23 938583af bbc5b257 8b55a669 1a9eea0d eaee4c75 e3d70447 c97b9fc5",
            "2be4ff58 a41aba0c bbacfbec d170938d 2cbdf78d 4322eed0 e94cfe27 6c0a929",
            "4c31177 f81aef6a"
        ).joinToString(" "),
        EdgeRouting.BUS to listOf(
            "86b7deb2 6c9d88a5 59bdec4d 328d4bc1 168973da e8f572f3 a73bd219 55b9e624",
            "739d5781 ae19972 f9d09bbd e21159a1 b174e41a d0813f1f 7c1eb47 dbcd531",
            "6db37125 aa0fce09 4d0c2222 a1671e3 34f5d297 682ce35a eb4ecc2 cb189b9e",
            "ec624b61 70f1d9ee 7a8b26cc 8e9673e4 a68becfd 78fb0e63 9699123a e61ff59b",
            "3dc99a2 d8dc0113 18bef65c 7371729c 9a9a7d7d c0c3ec76 140b49fd 2bd1962",
            "f75ac0ce bf963b1c 88c06e6 e8c5acc1 7ecd22b 8ed466ad 66fde36c ea45a6bd",
            "77e78d24 5c78f77f"
        ).joinToString(" ")
    )
}
