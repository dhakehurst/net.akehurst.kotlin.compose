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
            "9d718cbf 54d9c591 61fbdb0a 3577dc71 efaea838 df604ef6 150be561 cedaa783",
            "48e17a5a f2db661c ead8ed42 4fe38dfe d7022188 d4d3515f 1c83b21a 9036c46b",
            "3346d974 1c37c3e 6e9c157f 582af52c 1750b7c7 333d1b14 ff4a6dee d3bc3b40",
            "cb1ea46 70c1d33a 7f51cbb4 b1cb2c6c f3758943 c8823cac fede6a dee55c97",
            "dce48238 9a5404d2 c7d47bc2 bd88d640 6378b3ec 667f6a33 da1d500 e8bac130",
            "3b5535ea 33c9c501 c3534bdf 36a81bac 48c3fcbe 6a7fda8e 479c32e4 3187b217",
            "be6b6a68 1544ba76"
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
            "dd6f1653 d8992c11 dd6bfff0 136bb06 d3648a36 1b997a47 a73bd219 e967362",
            "b9e2739c 3d197a85 c960efc e21159a1 34dff366 d0813f1f e7e75efe 333a3829",
            "27a94fd7 df3eef06 7fdd58f5 e75362e1 9939acfc 22b5d163 a9d32ed9 41d18712",
            "d6073b9c 70f1d9ee 65af1af 7e79ca43 a68becfd 7ac6f144 84d376a4 38482774",
            "88ed0570 6989c7e9 73308a9 b66ab89a 3edae8e3 562f67f6 ec656aec 11317059",
            "7722e0ac 10ffd41b d0e8fbb8 253db0f2 d878dab5 8ed466ad 66fde36c ea45a6bd",
            "99a78350 43ee7c57"
        ).joinToString(" ")
    )
}
