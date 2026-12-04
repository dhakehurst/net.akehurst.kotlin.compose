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

println("===============================================")
println("Gradle: ${GradleVersion.current()}")
println("JVM: ${org.gradle.internal.jvm.Jvm.current()} '${org.gradle.internal.jvm.Jvm.current().javaHome}'")
println("===============================================")

pluginManagement {
    repositories {
        // Local snapshots of net.akehurst.* only, and only when the developer sets useMavenLocal=true
        // in their own ~/.gradle/gradle.properties. Never in CI or release builds (KMP-03).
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
    includeBuild("./0_build-logic")
}

// All repositories are declared here; a project that declares its own fails the build (KMP-03).
dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        // Local snapshots of net.akehurst.* only, and only when the developer sets useMavenLocal=true
        // in their own ~/.gradle/gradle.properties. Never in CI or release builds (KMP-03).
        if (providers.gradleProperty("useMavenLocal").orNull == "true") {
            mavenLocal {
                content { includeGroupByRegex("net\\.akehurst.+") }
                mavenContent { snapshotsOnly() }
            }
        }
        mavenCentral()
        google()
        gradlePluginPortal()
        // Tools that the Kotlin Gradle plug-in downloads for the JS and wasm targets. The plug-in's
        // own repositories are turned off in build.gradle.kts (downloadBaseUrl = null).
        exclusiveContent {
            forRepository {
                ivy("https://nodejs.org/dist") {
                    name = "Node.js"
                    patternLayout { artifact("v[revision]/[artifact](-v[revision]-[classifier]).[ext]") }
                    metadataSources { artifact() }
                }
            }
            filter { includeModule("org.nodejs", "node") }
        }
        exclusiveContent {
            forRepository {
                ivy("https://github.com/yarnpkg/yarn/releases/download") {
                    name = "Yarn"
                    patternLayout { artifact("v[revision]/[artifact](-v[revision]).[ext]") }
                    metadataSources { artifact() }
                }
            }
            filter { includeModule("com.yarnpkg", "yarn") }
        }
        exclusiveContent {
            forRepository {
                ivy("https://github.com/WebAssembly/binaryen/releases/download") {
                    name = "Binaryen"
                    patternLayout { artifact("version_[revision]/binaryen-version_[revision]-[classifier].[ext]") }
                    metadataSources { artifact() }
                }
            }
            filter { includeModule("com.github.webassembly", "binaryen") }
        }
    }
}

rootProject.name = file(".").name

fileTree(".") {
    exclude("build.gradle.kts")
    exclude("_buildSrc")
    exclude("0_build-logic")
    exclude(".gradle-build")
    exclude(".kotlin")
    exclude("kotlin-js-store")
    exclude("**/temp/**")
    include("**/build.gradle.kts")
}.forEach {
    val prjName = it.parentFile.name
    val prjPath = relativePath(it.parent)
    println("including $prjName at $prjPath")
    include(prjName)
    // project(":$prjName").name = prjName
    project(":$prjName").projectDir = File(prjPath)
}
