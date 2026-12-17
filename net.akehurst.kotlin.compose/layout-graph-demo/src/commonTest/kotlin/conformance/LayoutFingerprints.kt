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
            "b491803f f3a1be7a c0afe8f5 24bda667 eb1cda34 6e280972 11ea90b4 a31cdb6f",
            "390c39d2 a8a9daab a570ce8b 932c6203 8fe83f26 d4d3515f 5c00b412 a6ca1d4a",
            "4d91a2ca 480380bf 51aef2fc b1319729 951670d5 4acc7976 2f14eeb7 1e764644",
            "707650be 70c1d33a 155a1e17 bbcf5d3b f3758943 2b2ca0a8 2390e3d6 ca772721",
            "eb2c96d3 188ffffc e4085235 9b45460 c3afb16f 6f816444 30ad9e97 ae7bf5cc",
            "888c095f f81cd7d5 4407e19b 2678e0f4 af4523c7 b0772fba 41a52d3a 4d0cb9d9",
            "378ea126 41ad0f0f"
        ).joinToString(" "),
        EdgeRouting.DIRECT to listOf(
            "798361c1 19453286 d416482b 791209b 4cff0afc a09592d8 cb696f23 66599fb8",
            "6f7fbb4a e4585feb c458c638 293e8091 7f793875 a4c58884 946dd424 bcffd8a5",
            "bd84c84 2b947927 d27a8627 a86bf736 a04e0fb2 33ade0d4 4c5af818 938ac693",
            "5b6d4eee 56e9f910 5b682c4 5542cd3a cd00f596 553705e8 810bd5ae 8364a256",
            "38cd4c4c 938583af bbc5b257 8b55a669 9169062f b1d4ac18 e3d70447 711fd0b0",
            "2be4ff58 a41aba0c bbacfbec d170938d 2cbdf78d 4322eed0 e3af06dc 6c0a929",
            "4c31177 f81aef6a"
        ).joinToString(" "),
        EdgeRouting.BUS to listOf(
            "aa0eb6e5 bcb9c9fe e7e2a46 661ad21b 57447f20 aec62e21 a73bd219 e27c9424",
            "ccb9e923 8b05467f 8336447 a2196bb1 34dff366 f7c4e1e8 3c12a405 dbcd531",
            "4e2d7d1 b3074d06 9c3f4e63 5a2b0dcb f53ff2c7 62a68804 eb4ecc2 3051e388",
            "afeaed78 70f1d9ee 3f52183f 168e33b0 a68becfd 1ed9063f 9699123a 5cc3110d",
            "ab112bd6 ccd3ad85 75d038a8 df09cb68 f9c648fa 1c55bda5 b77d8226 16fa0004",
            "10c7d9d9 c831829d f948efc8 854943af a33b316e 8ed466ad 1afb29c2 ea45a6bd",
            "414b4ddd aa840a08"
        ).joinToString(" ")
    )
}
