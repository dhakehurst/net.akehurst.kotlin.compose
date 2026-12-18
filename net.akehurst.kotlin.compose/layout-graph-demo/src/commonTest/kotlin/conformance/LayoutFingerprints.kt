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
            "14464c06 54d9c591 c0afe8f5 3577dc71 eb1cda34 df604ef6 11ea90b4 56e753b4",
            "48e17a5a d848723b d15dfdbb 4fe38dfe d7022188 d4d3515f 2b736112 a6ca1d4a",
            "eabef359 4ed73e19 debbd91 ada7f370 1750b7c7 edad2030 2f14eeb7 d3bc3b40",
            "cb1ea46 70c1d33a 7f51cbb4 a6df7558 f3758943 7b3209d 5ed54073 dd705b09",
            "2ea0574f 3f865e0e c7d47bc2 bd88d640 84513bbb 667f6a33 c419e87b 820e338",
            "473d9195 4d730edc fd9abe61 36a81bac e347d8a7 6a7fda8e 479c32e4 3187b217",
            "e6302edf 1544ba76"
        ).joinToString(" "),
        EdgeRouting.DIRECT to listOf(
            "798361c1 19453286 d416482b 791209b 4cff0afc a09592d8 cb696f23 66599fb8",
            "6f7fbb4a df5904a3 c458c638 f15e2883 7f793875 a4c58884 946dd424 bcffd8a5",
            "bd84c84 2b947927 d27a8627 a86bf736 a04e0fb2 33ade0d4 4c5af818 938ac693",
            "1be388ab 56e9f910 fe5d58c6 6b8a2f2d cd00f596 f409d9a0 810bd5ae 8364a256",
            "c1f1eb23 938583af bbc5b257 b9e57781 1a9eea0d eaee4c75 e3d70447 c97b9fc5",
            "2be4ff58 a41aba0c bbacfbec d170938d 2cbdf78d 4322eed0 e94cfe27 6c0a929",
            "4c31177 f81aef6a"
        ).joinToString(" "),
        EdgeRouting.BUS to listOf(
            "4bcc0446 d8992c11 a2cbbd37 136bb06 c04d41f7 1b997a47 a73bd219 fe44870b",
            "b9e2739c ebda9a48 e5cc48b5 e21159a1 34dff366 d0813f1f aaedb00d dbcd531",
            "caaf74eb d721d550 2e04b641 165f1ee6 20edd43f 6304d184 eb4ecc2 41d18712",
            "fbf957bd 70f1d9ee 71d6fcab 8f9e01bd a68becfd d74392f8 18487e2 b62e03bd",
            "4cfd187f 18ac3bea 74c1cf96 b66ab89a 7a869fd5 562f67f6 7711dc73 f3a5c26f",
            "598567f6 df5149c0 f21f3bf3 253db0f2 bd6a6164 8ed466ad 66fde36c ea45a6bd",
            "52d7a85 43ee7c57"
        ).joinToString(" ")
    )
}
