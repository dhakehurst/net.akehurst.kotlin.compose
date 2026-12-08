/**
 * Copyright (C) 2024 Dr. David H. Akehurst (http://dr.david.h.akehurst.net)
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


// Lock the plug-in class path of this build script too (buildscript-gradle.lockfile).
buildscript {
    configurations.classpath {
        resolutionStrategy.activateDependencyLocking()
    }
}

plugins {
    alias(libs.plugins.kotlin) apply false
    alias(libs.plugins.compose) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.dokka) apply false
    alias(libs.plugins.buildconfig) apply false
    alias(libs.plugins.vanniktech.maven.publish) apply false
    alias(libs.plugins.detekt) apply false
}
project.layout.buildDirectory = File(rootProject.projectDir, ".gradle-build/${project.name}")

// Newer webpack-dev-server than the Kotlin Gradle plug-in's default, to pick up security fixes in
// the JS/wasm dev-server tooling (DEP-05). Remove when the plug-in's default is at least this.
// webpack itself stays at the plug-in's default: 5.104 breaks the wasm test bundle
// ("Cannot use 'import.meta' outside a module"); its findings are assessed in osv-scanner.toml.
plugins.withType<org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsRootPlugin> {
    the<org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsRootExtension>().versions.apply {
        webpackDevServer.version = "5.2.6"
    }
}
// websocket-driver 0.7.x (via sockjs and faye-websocket in webpack-dev-server) has known
// vulnerabilities fixed in 0.8.x; 0.8 only turns off the old draft-75/76 protocols by default.
plugins.withType<org.jetbrains.kotlin.gradle.targets.js.yarn.YarnPlugin> {
    the<org.jetbrains.kotlin.gradle.targets.js.yarn.YarnRootExtension>().resolution("websocket-driver", "0.8.3")
}
plugins.withType<org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsRootPlugin> {
    the<org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsRootExtension>().versions.apply {
        webpackDevServer.version = "5.2.6"
    }
}

// The Kotlin Gradle plug-in would add its own download repositories for Node.js, Yarn and
// Binaryen to the projects; they are declared in settings.gradle.kts instead (KMP-03).
allprojects {
    plugins.withType<org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsPlugin> {
        the<org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsEnvSpec>().downloadBaseUrl.set(null as String?)
    }
    plugins.withType<org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsPlugin> {
        the<org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsEnvSpec>().downloadBaseUrl.set(null as String?)
    }
    plugins.withType<org.jetbrains.kotlin.gradle.targets.js.yarn.YarnPlugin> {
        the<org.jetbrains.kotlin.gradle.targets.js.yarn.YarnRootEnvSpec>().downloadBaseUrl.set(null as String?)
    }
    plugins.withType<org.jetbrains.kotlin.gradle.targets.wasm.yarn.WasmYarnPlugin> {
        the<org.jetbrains.kotlin.gradle.targets.wasm.yarn.WasmYarnRootEnvSpec>().downloadBaseUrl.set(null as String?)
    }
    plugins.withType<org.jetbrains.kotlin.gradle.targets.wasm.binaryen.BinaryenPlugin> {
        the<org.jetbrains.kotlin.gradle.targets.wasm.binaryen.BinaryenEnvSpec>().downloadBaseUrl.set(null as String?)
    }
}

// Every resolved configuration is locked; the lock files (gradle.lockfile) are committed, so the exact
// versions, including transitive ones, are in the repository and the OSV scan checks them (DEP-02,
// DEP-05 / KMP-05). After changing a version in gradle/libs.versions.toml, run
// `./gradlew resolveAndLockAll --write-locks` (here and in 0_build-logic) and commit the changed lock files.
// Configurations that this build never uses, added by plug-ins (Compose hot reload, and the Kotlin plug-in's
// ABI validation tools): not locked and not resolved by resolveAndLockAll, so their files (which bring other
// Kotlin versions) are not downloaded or listed.
val notLockedConfigurationPrefixes = listOf("composeHotReload", "kotlinAbiValidationCompatClasspath", "kotlinInternalAbiValidation")
fun isNotLocked(configuration: Configuration) = notLockedConfigurationPrefixes.any { configuration.name.startsWith(it) }

allprojects {
    dependencyLocking {
        lockAllConfigurations()
        // A configuration with no lock state fails instead of resolving unlocked.
        lockMode.set(LockMode.STRICT)
        // The Compose desktop runtime for tests and demos (compose.desktop.currentOs) is chosen by the OS
        // of the computer that builds, so it is not locked. Its version comes from the Compose version,
        // and its files are verified like every other dependency.
        ignoredDependencies.add("org.jetbrains.compose.desktop:desktop-jvm-*")
        ignoredDependencies.add("org.jetbrains.skiko:skiko-awt-runtime-*")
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
}

// This build's own detekt rules (KMP-14): a JVM project used only by detekt here, not published.
val detektRulesModule = "detekt-rules"

subprojects {
    // Static analysis (KMP-14): detekt runs as part of `check`, with the committed configuration
    // config/detekt/detekt.yml on top of detekt's defaults (the same as in net.akehurst.kotlinx).
    // Findings that were there when detekt was added are in each project's detekt-baseline.xml; any new
    // finding fails the build. To accept a finding on purpose, suppress it in the code with a comment
    // saying why, rather than adding it to the baseline. `./gradlew detektBaseline` rewrites the baselines.
    listOf("org.jetbrains.kotlin.multiplatform", "org.jetbrains.kotlin.jvm").forEach { kotlinPluginId ->
        pluginManager.withPlugin(kotlinPluginId) {
            apply(plugin = "dev.detekt")
            configure<dev.detekt.gradle.extensions.DetektExtension> {
                buildUponDefaultConfig.set(true)
                config.setFrom(rootProject.layout.projectDirectory.file("config/detekt/detekt.yml"))
                baseline.set(layout.projectDirectory.file("detekt-baseline.xml"))
                parallel.set(true)
                // The `detekt` task (the one `check` runs) analyses src/main and src/test by default, which a
                // multiplatform project does not have: give it every source set (commonMain, jvmTest, ...).
                if ("org.jetbrains.kotlin.multiplatform" == kotlinPluginId) source.setFrom(layout.projectDirectory.dir("src"))
            }
            dependencies {
                // Formatting rules (ktlint) and this build's own rules (detekt-rules).
                "detektPlugins"(rootProject.libs.detekt.ktlint)
                if (project.name != detektRulesModule) "detektPlugins"(project(":$detektRulesModule"))
            }
            // Generated sources (BuildConfig) are not analysed.
            tasks.withType<dev.detekt.gradle.Detekt>().configureEach { exclude { it.file.startsWith(layout.buildDirectory.get().asFile) } }
        }
    }
}

// Compiler warnings fail the build (KMP-10), in every Kotlin compilation of every project: main, test and demo
// code. Fix the cause of a warning; do not hide it (an opt-in or a suppression needs the owner's approval).
subprojects {
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask<*>>().configureEach {
        compilerOptions.allWarningsAsErrors.set(true)
    }
}
