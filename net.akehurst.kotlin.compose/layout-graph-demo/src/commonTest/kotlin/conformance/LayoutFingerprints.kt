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
            "da1fb68b 9720b0e4 c0afe8f5 f056ab0f 993765cc 76ac60fc 150be561 3853d848",
            "48e17a5a d848723b d15dfdbb 4fe38dfe d7022188 d4d3515f 28dfe7ae a6ca1d4a",
            "6ca5e581 4ed73e19 c1ed7542 ada7f370 1750b7c7 9214e17 8e4e2a9b d3bc3b40",
            "cb1ea46 70c1d33a 6854af89 7f76ea4b f3758943 7b3209d 5178653e 8247d84f",
            "2ea0574f a1241b5c d7e49868 b805bf50 e1317fe2 667f6a33 32f9fb78 820e338",
            "1fc0ecfa 4d730edc fd9abe61 8dd9c9b1 e347d8a7 6a7fda8e 479c32e4 3187b217",
            "c93204d4 fa6210dd"
        ).joinToString(" "),
        EdgeRouting.DIRECT to listOf(
            "798361c1 19453286 d416482b 791209b 4cff0afc 14b19d46 d6650566 b95fc3f4",
            "6f7fbb4a dfaee9cd c458c638 f15e2883 7f793875 a4c58884 946dd424 bcffd8a5",
            "bd84c84 9cd6f186 d27a8627 a86bf736 a04e0fb2 46386bd5 4c5af818 938ac693",
            "1be388ab 21625927 fe5d58c6 9f262d7a cd00f596 5d363f72 fb3fdb61 8364a256",
            "40b7c745 938583af bbc5b257 27f3ef2c 1fca966e eaee4c75 e3d70447 c97b9fc5",
            "18b728fd a41aba0c bbacfbec d170938d 2cbdf78d 4322eed0 e94cfe27 6c0a929",
            "4c31177 82061256"
        ).joinToString(" "),
        EdgeRouting.BUS to listOf(
            "adde5af9 7008d3e7 a2cbbd37 2a6e1e42 c04d41f7 a49c352d a73bd219 8d400e80",
            "d203a215 bd203d1b 67ede987 e21159a1 34dff366 d0813f1f dd8641 dbcd531",
            "e59352ac 3ffe6502 e7ca3be1 165f1ee6 9939acfc 8e7fc30c eb4ecc2 41d18712",
            "d6073b9c 70f1d9ee e51ab58a 715c70e4 a68becfd d74392f8 84d376a4 b62e03bd",
            "1af65def e3261252 f795dd34 b66ab89a 7a869fd5 562f67f6 b79af025 ffa20222",
            "7722e0ac df5149c0 f21f3bf3 253db0f2 bd6a6164 8ed466ad 66fde36c ea45a6bd",
            "52d7a85 e5fec142"
        ).joinToString(" ")
    )
}
