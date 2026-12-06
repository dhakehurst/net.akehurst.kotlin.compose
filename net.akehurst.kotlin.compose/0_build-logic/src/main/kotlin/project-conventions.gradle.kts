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

import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.ZoneId

plugins {
    alias(libs.plugins.kotlin)
    alias(libs.plugins.dokka)
    alias(libs.plugins.buildconfig)
    signing
    alias(libs.plugins.vanniktech.maven.publish)
}
val kotlin_languageVersion = org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_4
val kotlin_apiVersion = org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_4
val jvmTargetVersion = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17

// Repositories are declared only in settings.gradle.kts (KMP-03).

group = "net.akehurst.kotlin.compose"
version = libs.versions.project.get()
project.layout.buildDirectory = File(rootProject.projectDir, ".gradle-build/${project.name}")

fun getProjectProperty(s: String) = project.findProperty(s) as String?

buildConfig {
    useKotlinOutput {
        this.internalVisibility = false
    }
    // a real timestamp only when publishing, so normal builds stay up to date / cacheable
    val isPublishing = gradle.startParameter.taskNames.any { it.contains("publish", ignoreCase = true) }
    val now = if (isPublishing) Instant.now() else Instant.EPOCH
    fun fBbuildStamp(): String = DateTimeFormatter.ISO_DATE_TIME.withZone(ZoneId.of("UTC")).format(now)
    fun fBuildDate(): String = DateTimeFormatter.ofPattern("yyyy-MMM-dd").withZone(ZoneId.of("UTC")).format(now)
    fun fBuildTime(): String = DateTimeFormatter.ofPattern("HH:mm:ss z").withZone(ZoneId.of("UTC")).format(now)

    packageName("${project.group}.${project.name.replace("-", ".")}")
    buildConfigField("String", "version", "\"${project.version}\"")
    buildConfigField("String", "buildStamp", "\"${fBbuildStamp()}\"")
    buildConfigField("String", "buildDate", "\"${fBuildDate()}\"")
    buildConfigField("String", "buildTime", "\"${fBuildTime()}\"")
}

kotlin {
    applyDefaultHierarchyTemplate()
    compilerOptions {
        optIn.add("kotlin.time.ExperimentalTime")
    }
    jvm {
        val main by compilations.getting {
            compileTaskProvider.configure {
                compilerOptions {
                    languageVersion.set(kotlin_languageVersion)
                    apiVersion.set(kotlin_apiVersion)
                    jvmTarget.set(jvmTargetVersion)
                }
            }
        }
        val test by compilations.getting {
            compileTaskProvider.configure {
                compilerOptions {
                    languageVersion.set(kotlin_languageVersion)
                    apiVersion.set(kotlin_apiVersion)
                    jvmTarget.set(jvmTargetVersion)
                }
            }
        }
        // Window demos live in src/jvmDemo/kotlin: not in main (so not published) and not tests.
        // Each module registers its own run<Name>Demo tasks.
        if (project.file("src/jvmDemo").exists()) {
            compilations.create("demo") {
                associateWith(main)
                compileTaskProvider.configure {
                    compilerOptions {
                        languageVersion.set(kotlin_languageVersion)
                        apiVersion.set(kotlin_apiVersion)
                        jvmTarget.set(jvmTargetVersion)
                    }
                }
            }
        }
    }
    js {
        binaries.library()
        // Compose UI tests on JS and wasm need an executable binary, so that webpack bundles the
        // Skiko runtime for the tests (CMP-4906). The executable is not published.
        binaries.executable()
        // some layout tests take longer than Mocha's default 2 s timeout
        nodejs {
            testTask { useMocha { timeout = "120s" } }
        }
        browser {
            testTask {
                useKarma {
                    useChromeHeadless()
                    useConfigDirectory(rootProject.file("karma.config.d"))
                }
            }
        }
        generateTypeScriptDefinitions()
        compilerOptions {
            target.set("es2015")
            freeCompilerArgs = listOf("-Xes-long-as-bigint")
        }
    }
    wasmJs {
        binaries.library()
        binaries.executable()
        browser {
            testTask {
                useKarma {
                    useChromeHeadless()
                    useConfigDirectory(rootProject.file("karma.config.d"))
                }
            }
        }
    }
    //macosArm64()

    sourceSets {
        commonTest.dependencies {
            implementation(libs.kotlinx.coroutines.test)
            implementation(kotlin("test"))
            implementation(kotlin("test-annotations-common"))
        }
        jvmTest.dependencies {
            //implementation(libs.kotest.runner.junit5)
            // kotlin-test for JUnit 5 stated explicitly: a clean build did not infer it
            implementation(kotlin("test-junit5"))
            // versions from the JUnit BOM in the catalogue (DEP-02)
            implementation(project.dependencies.platform(libs.junit.bom))
            implementation(libs.junit.jupiter)
            runtimeOnly(libs.junit.platform.launcher)
            runtimeOnly(libs.junit.jupiter.params)
        }
    }
}


// Compose 1.12.2 (built with Kotlin 2.3.20) asks for kotlinx-atomicfu-runtime 2.3.20 on JS.
// Keep every Kotlin artefact on the build's Kotlin version (published, so users get it too).
dependencies {
    constraints {
        add("commonMainImplementation", libs.kotlin.atomicfu.runtime)
    }
}

// The library and the executable distributions write to the same folder. Only the klib is
// published, so the library distribution is not needed.
tasks.matching { it.name.endsWith("LibraryDistribution") }.configureEach { enabled = false }
// The library compile sync copies the library output into the same package folder that the
// executable compile sync fills and the webpack tasks read, so the result would depend on task
// order (Gradle fails 'assemble' and 'build' on this). It only feeds the library distribution,
// which is disabled above, so it is disabled too.
tasks.matching { it.name.endsWith("LibraryCompileSync") }.configureEach { enabled = false }

tasks.named<Test>("jvmTest") {
    useJUnitPlatform()
    filter {
        isFailOnNoMatchingTests = false
    }
    testLogging {
        showExceptions = true
        showStandardStreams = true
        events = setOf(
            org.gradle.api.tasks.testing.logging.TestLogEvent.FAILED,
            org.gradle.api.tasks.testing.logging.TestLogEvent.PASSED
        )
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

// publications, signing and the javadoc jar are configured by the vanniktech plugin (signAllPublications below)
signing {
    useGpgCmd()
}

mavenPublishing {
    signAllPublications()
    publishToMavenCentral(automaticRelease = false)

    coordinates(group as String, project.name, version as String)
    pom {
        name.set("akehurst-kotlin-compose")
        description.set("Useful Kotlin compose components")
        url.set("https://github.com/dhakehurst/net.akehurst.kotlin.compose")

        licenses {
            license {
                name.set("The Apache License, Version 2.0")
                url.set("http://www.apache.org/licenses/LICENSE-2.0.txt")
                distribution.set("http://www.apache.org/licenses/LICENSE-2.0.txt")
            }
        }
        developers {
            developer {
                name.set("Dr. David H. Akehurst")
                email.set("dr.david.h@akehurst.net")
                url.set("https://github.com/dhakehurst")
            }
        }
        scm {
            url.set("https://github.com/dhakehurst/net.akehurst.kotlin.compose")
        }
    }
}

publishing {
    repositories {
        maven {
            name = "Other"
            url = uri(providers.gradleProperty("publishTo").orElse("other"))
            credentials {
                username = providers.environmentVariable("NEXUS_USER")
                    .orElse(providers.gradleProperty("NEXUS_USER"))
                    .orNull
                password = providers.environmentVariable("NEXUS_PASS")
                    .orElse(providers.gradleProperty("NEXUS_PASS"))
                    .orNull
            }
        }
    }
}