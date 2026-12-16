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
            "47b83e04 ebcc9bca cd4b2077 1a3ce04b 4400dd85 1c124cf ea3cecab 13115f3f",
            "8cc7f899 ec3e17b 897d088b 2084af1c af18b11d 722cd1a3 254bb03 10713d9f",
            "3915ea03 68b01679 814df5a4 5cc4cfba 188df457 480985cf a44fcc8b 6dc6073",
            "24c701e1 70c1d33a 22ca472e 42078118 f3758943 f8c1cdc7 5e75aefa f89052da",
            "bb98862 cc328eca 55560bba 56f78428 9f019b23 29e3864b 75a3fe02 2cc8c730",
            "926336d8 a8e57aaf e5328c83 693366e7 f2b52b6e fcc03292 cdcaf0b0 51d776ab",
            "1ad453ce 12d0be32"
        ).joinToString(" "),
        EdgeRouting.DIRECT to listOf(
            "b39bafd6 f5046ce5 be136571 437f0d26 2d545ef7 4c46131e cc788258 aaaf1c81",
            "a890d94e db650804 70d00b43 157e9cd2 62c50380 3d4ecdf8 992f0214 92250da0",
            "b41e7e55 1b9b5586 4b40768c 794514c1 e469fb98 7d67198b cfc9eb81 9506ca01",
            "506be563 56e9f910 3bd2ebd1 1ee7b9f3 cd00f596 a5c7d894 f08505 aaa53012",
            "45369479 3ab275c9 480a586b 2cfcb06d e26c7eed 3311cd25 68d9a56b 63829325",
            "86a5cc5d dc4775a ef03bfcc e36d1601 658bb5ab e0b430b5 81dda27b 99581fba",
            "91f717a9 52b39256"
        ).joinToString(" "),
        EdgeRouting.BUS to listOf(
            "ca207952 f123fcfb c728f772 f9f27459 f0ad23d1 d393be99 992ad8 b5f83a77",
            "7890ac5c d5574725 11a8622c a908785d bbf59c9e 96bc52ef 753904b2 2b98d5fb",
            "ca6f5bb6 762f8d17 b0d81142 d15735c5 27aef2cb 9b9f08e4 eb4ecc2 bcc6bfaf",
            "4bb9933e 70f1d9ee b551bf5c 394dce4f a68becfd ed9686de f42183e7 34bb2f79",
            "f8f5fab3 43caab41 cbc832fc 2d71e229 53486797 5df393d 484477c8 795484e2",
            "45e9364 c28bbf20 bd39833e d94b8132 e48701eb da1ea3b1 277ef4c9 b2679d5d",
            "5755784d 88f78098"
        ).joinToString(" ")
    )
}
