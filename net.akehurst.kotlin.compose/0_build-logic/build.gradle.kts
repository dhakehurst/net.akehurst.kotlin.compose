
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
    `kotlin-dsl`
}

// Repositories are declared only in settings.gradle.kts (KMP-03).

dependencies {
    constraints {
        // The CycloneDX plug-in brings in an older Guava; see gradle/libs.versions.toml.
        implementation(libs.guava)
    }
}

// Locked like the main build (KMP-05): see resolveAndLockAll in ../build.gradle.kts.
buildscript {
    configurations.classpath {
        resolutionStrategy.activateDependencyLocking()
    }
}
// The Kotlin plug-in's ABI validation tools are never used here: not locked and not resolved (as in ../build.gradle.kts).
fun isNotLocked(configuration: Configuration) =
    listOf("kotlinAbiValidationCompatClasspath", "kotlinInternalAbiValidation").any { configuration.name.startsWith(it) }
dependencyLocking {
    lockAllConfigurations()
    lockMode.set(LockMode.STRICT)
}
// After lockAllConfigurations(), whose own configureEach action would otherwise turn locking back on.
configurations.matching { isNotLocked(it) }.configureEach { resolutionStrategy.deactivateDependencyLocking() }
tasks.register("resolveAndLockAll") {
    description = "Resolves every resolvable configuration, so that --write-locks updates all lock files."
    notCompatibleWithConfigurationCache("Resolves configurations at execution time")
    doFirst {
        require(gradle.startParameter.isWriteDependencyLocks) { "Run with --write-locks" }
    }
    doLast {
        configurations.filter { it.isCanBeResolved && !isNotLocked(it) }.forEach { it.resolve() }
    }
}

project.layout.buildDirectory = File(rootProject.projectDir, ".gradle-build/${project.name}")


// Compiler warnings fail the build (KMP-10), as in the projects that use these conventions.
kotlin {
    compilerOptions {
        allWarningsAsErrors.set(true)
        // The wasmJs target of the Kotlin Gradle plug-in is still marked experimental.
        optIn.add("org.jetbrains.kotlin.gradle.ExperimentalWasmDsl")
    }
}
