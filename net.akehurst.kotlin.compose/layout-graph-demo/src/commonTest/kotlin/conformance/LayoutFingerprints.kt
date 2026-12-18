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
            "bfec123 54d9c591 bb539dab 3577dc71 efaea838 df604ef6 150be561 cedaa783",
            "48e17a5a f2db661c bc32c21c 4fe38dfe d7022188 d4d3515f 1c83b21a 9036c46b",
            "2272635 1c37c3e 6e9c157f e675ec7a 1750b7c7 754ebf4c 5081f99b d3bc3b40",
            "cb1ea46 70c1d33a 7f51cbb4 67bbd8b4 f3758943 fef603fd fede6a 83c49297",
            "dce48238 d394a6f1 c7d47bc2 bd88d640 f17daba5 667f6a33 da1d500 e8bac130",
            "3b5535ea 33c9c501 16355ea3 36a81bac 9c59b65d 6a7fda8e 479c32e4 3187b217",
            "36bfb34 1544ba76"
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
            "e9d20c7a d8992c11 dd6bfff0 136bb06 d3648a36 1b997a47 a73bd219 4168485b",
            "b9e2739c 57e4031f 11be1004 e21159a1 34dff366 d0813f1f e7e75efe 333a3829",
            "27a94fd7 df3eef06 ac13da0a de3642f8 9939acfc bfac37bd a9d32ed9 41d18712",
            "d6073b9c 70f1d9ee 65af1af 4bbf2611 a68becfd cf408404 84d376a4 6414ac90",
            "b0b5a723 5ab1bab5 73308a9 b66ab89a e87d62e0 562f67f6 ec656aec 11317059",
            "7722e0ac 10ffd41b d0e8fbb8 253db0f2 7dab4955 8ed466ad 66fde36c ea45a6bd",
            "fbf11801 43ee7c57"
        ).joinToString(" ")
    )
}
