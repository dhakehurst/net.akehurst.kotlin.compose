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

plugins {
    alias(libs.plugins.kotlin)
    alias(libs.plugins.dokka)
    alias(libs.plugins.buildconfig)
    signing
    alias(libs.plugins.vanniktech.maven.publish)
    alias(libs.plugins.cyclonedx)
}
val kotlin_languageVersion = org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_4
val kotlin_apiVersion = org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_4
val jvmTargetVersion = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17

// Repositories are declared only in settings.gradle.kts (KMP-03).

group = "net.akehurst.kotlin.compose"
version = libs.versions.project.get()
project.layout.buildDirectory = File(rootProject.projectDir, ".gradle-build/${project.name}")

fun getProjectProperty(s: String) = project.findProperty(s) as String?

// Build information baked into the artefacts is the commit they were built from, never the clock of
// the machine that built them, so that rebuilding a release commit gives the same artefacts (KMP-11).
fun git(vararg args: String): String = try {
    providers.exec {
        commandLine("git", *args)
        workingDir = rootProject.projectDir
        environment("TZ", "UTC")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim()
} catch (e: Exception) {
    "" // no git, for example a build from a source archive
}
val gitCommit = git("rev-parse", "HEAD").ifEmpty { "unknown" }
val gitCommitTime = git("log", "-1", "--format=%cd", "--date=format-local:%Y-%m-%dT%H:%M:%SZ").ifEmpty { "unknown" }

buildConfig {
    useKotlinOutput {
        this.internalVisibility = false
    }
    packageName("${project.group}.${project.name.replace("-", ".")}")
    buildConfigField("String", "version", "\"${project.version}\"")
    buildConfigField("String", "gitCommit", "\"$gitCommit\"")
    buildConfigField("String", "gitCommitTime", "\"$gitCommitTime\"")
}

kotlin {
    applyDefaultHierarchyTemplate()
    compilerOptions {
        optIn.add("kotlin.time.ExperimentalTime")
    }
    jvm {
        // one set of compiler options for every JVM compilation (main, test, demo)
        compilerOptions {
            languageVersion.set(kotlin_languageVersion)
            apiVersion.set(kotlin_apiVersion)
            jvmTarget.set(jvmTargetVersion)
        }
        val main by compilations.getting
        // Window demos live in src/jvmDemo/kotlin: not in main (so not published) and not tests.
        // Each module registers its own run<Name>Demo tasks.
        if (project.file("src/jvmDemo").exists()) {
            compilations.create("demo") {
                associateWith(main)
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

// Every jar (classes, sources, javadoc) carries the licence and notice files (DEP-08). The jar's own
// metaInf spec reaches the Kotlin sources jars and the Dokka javadoc jars too.
tasks.withType<org.gradle.jvm.tasks.Jar>().configureEach {
    metaInf {
        from(rootProject.layout.projectDirectory.file("../LICENSE.txt"))
        from(rootProject.layout.projectDirectory.file("../NOTICE.txt"))
    }
}

// Reproducible archives (KMP-11): no file times, and a fixed file order.
tasks.withType<AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

// Publications, signing and the javadoc jar are configured by the vanniktech plug-in. It signs every
// publication with an in-memory key, given as the Gradle properties signingInMemoryKey and
// signingInMemoryKeyPassword: in CI from the secrets of the "release" environment (Release workflow), or a
// throwaway key (release dry run). Never from a file in this repository (KMP-12, KMP-21).
// A build that publishes only to the local Maven repository (publishToMavenLocal) does not sign, so it
// needs no key; any publication to a repository (Maven Central, or the release directory of the release
// workflow and its dry run) is signed.
gradle.taskGraph.whenReady {
    val publishesToRepository = allTasks.any { it is PublishToMavenRepository }
    tasks.withType<Sign>().forEach { it.enabled = publishesToRepository }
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
                url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                distribution.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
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

// Software bill of materials (DEP-09, KMP-08): `cyclonedxDirectBom` writes
// reports/cyclonedx-direct/bom.{json,xml} for the module, listing what it brings to a user at runtime on
// every target. It is published with the library, signed, with the classifier "cyclonedx". The
// libraries declare no npm dependencies, so there are none to list. As in net.akehurst.kotlinx.
tasks.withType<org.cyclonedx.gradle.CyclonedxDirectTask>().configureEach {
    includeConfigs.set(listOf("jvmRuntimeClasspath", "jsRuntimeClasspath", "wasmJsRuntimeClasspath"))
    projectType.set(org.cyclonedx.model.Component.Type.LIBRARY)
    failOnUnresolvedDependencies.set(true) // never publish an SBOM with components missing
    // Manufacturer (creator) of the libraries, as metadata.manufacturer (DEP-09). The owner also supplies
    // them (publishes them on Maven Central), so metadata.supplier is the same (KMP-08): plug-in 3.6.1 has
    // no setting for it, so it is added below. Suppliers of dependencies come from their POMs.
    organizationalEntity.set(org.cyclonedx.model.OrganizationalEntity().apply {
        name = "Dr. David H. Akehurst"
        urls = listOf("https://github.com/dhakehurst/net.akehurst.kotlin.compose")
    })
    // Reproducible SBOM (KMP-11): no random serial number, no CI run reference, and the commit time in
    // place of the time the SBOM was written.
    includeBomSerialNumber.set(false)
    includeBuildSystem.set(false)
    doLast {
        // metadata.supplier, a copy of metadata.manufacturer (in the XML, directly after it, as the schema
        // orders them). Fails if the plug-in's output format changes, rather than silently leaving it out.
        fun java.io.File.addSupplier(regex: Regex, supplier: (MatchResult) -> String) {
            val text = readText()
            val match = checkNotNull(regex.find(text)) { "No SBOM manufacturer found in $this" }
            writeText(text.replaceRange(match.range, supplier(match)))
        }
        jsonOutput.get().asFile.addSupplier(Regex(""""manufacturer"(\s*:\s*\{[^{}]*\})""")) { "${it.value},\n    \"supplier\"${it.groupValues[1]}" }
        xmlOutput.get().asFile.addSupplier(Regex("<manufacturer>([^<]*(?:<(?!/manufacturer>)[^<]*)*)</manufacturer>")) { "${it.value}\n    <supplier>${it.groupValues[1]}</supplier>" }
    }
    val sbomTime = gitCommitTime
    if ("unknown" != sbomTime) doLast {
        // Fails if the plug-in's output format changes, rather than silently losing reproducibility.
        fun java.io.File.replaceOnce(regex: Regex, replacement: String) {
            val text = readText()
            check(regex.containsMatchIn(text)) { "No SBOM timestamp found in $this" }
            writeText(text.replaceFirst(regex, replacement))
        }
        jsonOutput.get().asFile.replaceOnce(Regex(""""timestamp"\s*:\s*"[^"]*""""), "\"timestamp\" : \"$sbomTime\"")
        xmlOutput.get().asFile.replaceOnce(Regex("<timestamp>[^<]*</timestamp>"), "<timestamp>$sbomTime</timestamp>")
    }
}
// Published with the multiplatform root publication.
val bomTask = tasks.named<org.cyclonedx.gradle.CyclonedxDirectTask>("cyclonedxDirectBom")
publishing {
    repositories {
        // The Release workflow publishes here in the same run as to Maven Central, to record the
        // checksums of exactly what was published and attest them; the release dry run publishes only here.
        maven {
            name = "releaseDir"
            url = uri(rootProject.layout.projectDirectory.dir(".gradle-build/release-repo"))
        }
    }
    publications.withType<MavenPublication>().matching { "kotlinMultiplatform" == it.name }.configureEach {
        artifact(bomTask.flatMap { it.jsonOutput }) { classifier = "cyclonedx"; extension = "json"; builtBy(bomTask) }
        artifact(bomTask.flatMap { it.xmlOutput }) { classifier = "cyclonedx"; extension = "xml"; builtBy(bomTask) }
    }
}
