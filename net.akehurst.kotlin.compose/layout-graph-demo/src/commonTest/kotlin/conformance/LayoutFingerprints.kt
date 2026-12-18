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
            "26454768 9720b0e4 bb539dab f056ab0f e308dba0 76ac60fc 150be561 b399eead",
            "48e17a5a f2db661c a9289770 4fe38dfe d7022188 d4d3515f fb67b4b6 9036c46b",
            "36276987 1c37c3e 20f8d6df e675ec7a 1750b7c7 2a757f49 5081f99b d3bc3b40",
            "cb1ea46 70c1d33a 6854af89 4e428420 f3758943 fef603fd 5178653e c6057831",
            "dce48238 d394a6f1 d7e49868 b805bf50 f17daba5 667f6a33 da1d500 e8bac130",
            "1fc0ecfa 33c9c501 16355ea3 8dd9c9b1 9c59b65d 6a7fda8e 479c32e4 3187b217",
            "36bfb34 fa6210dd"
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
            "2f47e0e9 7008d3e7 dd6bfff0 2a6e1e42 d3648a36 a49c352d a73bd219 e156bebd",
            "d203a215 57e4031f 11be1004 e21159a1 34dff366 d0813f1f 8276845a 333a3829",
            "27a94fd7 1bfaa947 c8d4afaa de3642f8 9939acfc bfac37bd a9d32ed9 41d18712",
            "d6073b9c 70f1d9ee e51ab58a 9c841b5c a68becfd cf408404 84d376a4 6414ac90",
            "b0b5a723 9e3d0ea1 1a1bb0e1 b66ab89a e87d62e0 562f67f6 c8de7324 11317059",
            "7722e0ac 10ffd41b d0e8fbb8 253db0f2 7dab4955 8ed466ad 66fde36c ea45a6bd",
            "fbf11801 e5fec142"
        ).joinToString(" ")
    )
}
