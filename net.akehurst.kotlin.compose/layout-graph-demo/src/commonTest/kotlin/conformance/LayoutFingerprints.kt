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
            "14464c06 54d9c591 c0afe8f5 3577dc71 eb1cda34 df604ef6 150be561 bb6b86b6",
            "48e17a5a d848723b d15dfdbb 4fe38dfe d7022188 d4d3515f 2b736112 a6ca1d4a",
            "eabef359 4ed73e19 9a787a ada7f370 1750b7c7 7267f8de 8e4e2a9b d3bc3b40",
            "cb1ea46 70c1d33a 7f51cbb4 141ddb07 f3758943 7b3209d fede6a dd705b09",
            "2ea0574f a1241b5c c7d47bc2 bd88d640 e1317fe2 667f6a33 32f9fb78 820e338",
            "3b5535ea 4d730edc fd9abe61 36a81bac e347d8a7 6a7fda8e 479c32e4 3187b217",
            "c93204d4 1544ba76"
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
            "4bcc0446 d8992c11 a2cbbd37 136bb06 c04d41f7 1b997a47 a73bd219 9d826aba",
            "b9e2739c bd203d1b 67ede987 e21159a1 34dff366 d0813f1f aaedb00d dbcd531",
            "e59352ac eeaa3149 2e04b641 165f1ee6 9939acfc 8e7fc30c eb4ecc2 41d18712",
            "d6073b9c 70f1d9ee 65af1af b7d7e79d a68becfd d74392f8 84d376a4 b62e03bd",
            "1af65def 18ac3bea 74c1cf96 b66ab89a 7a869fd5 562f67f6 59bc9e7d ffa20222",
            "7722e0ac df5149c0 f21f3bf3 253db0f2 bd6a6164 8ed466ad 66fde36c ea45a6bd",
            "52d7a85 43ee7c57"
        ).joinToString(" ")
    )
}
