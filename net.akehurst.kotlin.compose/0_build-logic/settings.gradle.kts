/**
 * Copyright (C) 2025 Dr. David H. Akehurst (http://dr.david.h.akehurst.net)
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

pluginManagement {
    repositories {
        // Local snapshots of net.akehurst.* only, and only when useMavenLocal=true: set by the developer
        // in their own ~/.gradle/gradle.properties, or by CI when it builds the kotlinx SNAPSHOT
        // (KMP-24). Never in release builds (KMP-03).
        if (providers.gradleProperty("useMavenLocal").orNull == "true") {
            mavenLocal {
                content { includeGroupByRegex("net\\.akehurst.+") }
                mavenContent { snapshotsOnly() }
            }
        }
        mavenCentral()
        google()
        gradlePluginPortal()
    }
}

// All repositories are declared here; a project that declares its own fails the build (KMP-03).
dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        // Local snapshots of net.akehurst.* only, and only when useMavenLocal=true: set by the developer
        // in their own ~/.gradle/gradle.properties, or by CI when it builds the kotlinx SNAPSHOT
        // (KMP-24). Never in release builds (KMP-03).
        if (providers.gradleProperty("useMavenLocal").orNull == "true") {
            mavenLocal {
                content { includeGroupByRegex("net\\.akehurst.+") }
                mavenContent { snapshotsOnly() }
            }
        }
        mavenCentral()
        google()
        gradlePluginPortal()
    }
}
plugins {
    id("dev.panuszewski.typesafe-conventions") version "0.10.0"
}

// The Dokka plug-in (2.2.0) brings jackson 2.15.3, jsoup 1.16.1 and freemarker 2.3.32, and the Kotlin
// Gradle plug-in brings bcprov 1.84 (kotlinBouncyCastleConfiguration), which have known
// vulnerabilities (DEP-05). Every build class path and configuration uses the fixed versions below
// instead; substituting the requested version means the old files are never downloaded. Same block
// in both settings files (this build and 0_build-logic). Remove each when its plug-in depends on a fixed version.
val fixedJackson = "2.18.11"
val fixedJsoup = "1.23.2"
val fixedFreemarker = "2.3.35"
val fixedBouncyCastle = "1.85"
gradle.beforeProject {
    val useFixedJackson: Action<Configuration> = Action {
        resolutionStrategy.eachDependency {
            if (requested.group.startsWith("com.fasterxml.jackson") && requested.version?.startsWith("2.15.") == true) {
                useVersion(fixedJackson)
                because("jackson 2.15.x has known vulnerabilities")
            }
            if (requested.group == "org.jsoup" && requested.name == "jsoup" && requested.version?.startsWith("1.16.") == true) {
                useVersion(fixedJsoup)
                because("jsoup 1.16.x has known vulnerabilities")
            }
            if (requested.group == "org.freemarker" && requested.name == "freemarker" && requested.version == "2.3.32") {
                useVersion(fixedFreemarker)
                because("freemarker 2.3.32 has a known vulnerability")
            }
            if (requested.group == "org.bouncycastle" && requested.name == "bcprov-jdk18on" && requested.version == "1.84") {
                useVersion(fixedBouncyCastle)
                because("bcprov 1.84 has known vulnerabilities")
            }
        }
    }
    buildscript.configurations.configureEach(useFixedJackson)
    configurations.configureEach(useFixedJackson)
}
