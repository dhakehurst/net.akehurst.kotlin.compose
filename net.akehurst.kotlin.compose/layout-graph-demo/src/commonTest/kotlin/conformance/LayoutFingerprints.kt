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
            "e3ea0346 5165f7a c0afe8f5 e3192a89 eb1cda34 6e280972 11ea90b4 56e753b4",
            "48e17a5a 9c16f4b d15dfdbb 4fe38dfe d7022188 d4d3515f 2b736112 a6ca1d4a",
            "e8117899 f87e2d0a 9f30420 ada7f370 1750b7c7 f8da7b0e 8e4e2a9b d3bc3b40",
            "d77efaaa 70c1d33a 7f51cbb4 f63cc974 f3758943 7b3209d 5ed54073 dd705b09",
            "e5f1cf6d d31aa1f6 827f546a bd88d640 44601a9f 667f6a33 32f9fb78 281d440c",
            "eb96abb9 3a0f62fc fd9abe61 36a81bac e347d8a7 6a7fda8e 479c32e4 3187b217",
            "c93204d4 5e23962c"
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
            "bf487054 d8992c11 a2cbbd37 136bb06 1d1c154f 1b997a47 a73bd219 3b6bcccf",
            "5dae811 832b008e f26e621e e21159a1 34dff366 d0813f1f df335f9b dbcd531",
            "7bd612d4 e8761bee 2e04b641 165f1ee6 9939acfc 1a0b2074 eb4ecc2 7335fd9a",
            "51fab41 70f1d9ee 71d6fcab b7d7e79d a68becfd d74392f8 18487e2 63166a0c",
            "50367057 4e71e6d2 5f4ed912 4ecb38e8 7a869fd5 562f67f6 ea9021d7 1bf2031e",
            "598567f6 d1655389 9ea02123 e3e3da1c bd6a6164 8ed466ad 66fde36c ea45a6bd",
            "2a01f781 43ee7c57"
        ).joinToString(" ")
    )
}
