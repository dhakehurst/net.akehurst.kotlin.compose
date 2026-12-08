[![Maven Central](https://img.shields.io/maven-central/v/net.akehurst.kotlin.compose/code-editor.svg)](https://search.maven.org/artifact/net.akehurst.kotlin.compose/code-editor)
![Kotlin Version](https://img.shields.io/badge/dynamic/regex?url=https%3A%2F%2Fraw.githubusercontent.com%2Fdhakehurst%2Fnet.akehurst.kotlin.compose%2Frefs%2Fheads%2Fmain%2Fnet.akehurst.kotlin.compose%2Fgradle%2Flibs.versions.toml&search=kotlin%20%3D%20%22(%5B%5E%22%5D%2B)%22&replace=%241&label=Kotlin&color=green&link=https%3A%2F%2Fkotlinlang.org%2F)

A selection of Kotlin Multiplatform Compose components, for JVM (desktop), JS and Wasm.

## Modules

| Module | Contents |
|---|---|
| `code-editor-api` | API for the code editor and viewer: editor interfaces, segment styles, margin items, autocomplete, find/replace state, text decorations |
| `code-editor` | DSL code editor and read-only code viewer, with autocomplete and find/replace |
| `components` | Splitter, Table, Tree, Vertical Tabs, Combo, Titled Box, Text Input dialog, alert dialog with issues, mutable state-flow holders |
| `layout-multipane` | Multipane layout: tabbed panes in nested splits, with drag-and-drop between panes |
| `layout-graph` | Graph layout: Sugiyama layout and compound (nested) graph layout with a pluggable child layout algorithm. Also ladder diagrams (package `...layout.ladder`): rails, rungs, bars and groups, for sequence-diagram-like pictures |

These modules are demos only and are not published: `code-editor-demo-js` and `layout-graph-demo`.

## What the libraries do on your system

None of the libraries makes a network connection, reads or writes files, reads environment variables or system
properties, starts processes, collects usage data or sends anything anywhere. They draw Compose UI and act only on
the data and callbacks your code gives them:

- **code-editor** shows and edits the text your code gives it. The user can copy, cut and paste with the system
  clipboard, as in any Compose text field. Autocomplete calls the suggestion function your code supplies, on a
  background coroutine (`Dispatchers.Default`); a newer request cancels the older one.
- **layout-graph** computes graph layouts on a background coroutine (`Dispatchers.Default`) and draws the result.
- **layout-multipane** logs failed drag-and-drop operations through `net.akehurst.kotlinx` logging, which writes to
  the console or to the logging back end that your application configures.
- **components** and **code-editor-api** have no effects beyond drawing and calling your callbacks.

## Building

The Gradle project is in the `net.akehurst.kotlin.compose/` folder, so run Gradle from there.

It depends on `net.akehurst.kotlinx` (`nak-kotlinx` in `gradle/libs.versions.toml`). When that is a `-SNAPSHOT` version
(for example `2.4.10-SNAPSHOT`), build it first from the matching `inwork-<version>` branch (`inwork-2.4.10`) of
[dhakehurst/net.akehurst.kotlinx](https://github.com/dhakehurst/net.akehurst.kotlinx) with `publishToMavenLocal`, and set
`useMavenLocal=true` in your own `~/.gradle/gradle.properties`. Without that property the build never reads the local
Maven repository. CI does the same when kotlinx is a SNAPSHOT (it builds it from that branch into the runner's Maven
local); release builds never read it.

```sh
cd net.akehurst.kotlin.compose
./gradlew assemble
./gradlew jvmTest      # JVM tests (use jvmTest, not test)
```

The exact resolved versions of every dependency, including transitive ones, are locked in the committed
`gradle.lockfile` and `buildscript-gradle.lockfile` files (of each module and of `0_build-logic`); a build whose resolved
versions differ fails. The vulnerability scan in CI reads these files. After changing a version in
`gradle/libs.versions.toml`, update the lock files first:

```sh
./gradlew resolveAndLockAll :0_build-logic:resolveAndLockAll --write-locks
```

Dependencies are checked against `gradle/verification-metadata.xml` (checksums and signing keys, with the keys in
`gradle/verification-keyring.keys`). When you add or update a dependency, update both files in the same change:

```sh
GRADLE_USER_HOME=$(mktemp -d) ./gradlew --write-verification-metadata sha256,pgp --export-keys allTests dokkaGenerate assemble
```

Use an empty Gradle user home as shown: with a filled cache Gradle does not record imported BOMs and parent POMs, and
CI then fails. Check the new entries before you commit them. Delete the `verification-keyring.gpg` file that Gradle also
writes; only the text `.keys` file is used. Gradle only records the Node.js and Binaryen downloads for the computer it
runs on; when their versions change, add the other platforms' checksums from nodejs.org (`SHASUMS256.txt`) and the
Binaryen GitHub release (`.sha256` files). In the same way, the macOS (arm64 and x64) entries of
`org.jetbrains.compose.desktop:desktop-jvm-macos-*` and `org.jetbrains.skiko:skiko-awt-runtime-macos-*`, which tests and
demos load on a Mac, are added by hand from the `.sha256` files on Maven Central (origin "Added by hand for macOS"); update
them when the Compose or Skiko version changes.

`./gradlew check` (and `build`) also runs detekt (static analysis and formatting; CI runs it by name) with the
configuration in `config/detekt/detekt.yml`: detekt's defaults, ktlint's formatting rules in the IntelliJ IDEA (Kotlin
coding conventions) style, a few changes to follow the owner's style, and this build's own rules from the `detekt-rules`
project (such as `ConstantFirstComparison`: `null == x`, not `x == null`). The configuration and the rules are the same
as in net.akehurst.kotlinx, except that `@Composable` functions may be named in PascalCase and the licence header may
use `http` in the owner's URL. Findings that were there when detekt was added are listed in each project's
`detekt-baseline.xml`; a new finding fails the build. `./gradlew detekt --auto-correct` fixes most formatting findings.
CodeQL analyses the JVM code in CI.

Compiler warnings fail the build in every Kotlin compilation of every project (main, test and demo code).

## Releasing

Releases are built and published only by the `Release` workflow (`.github/workflows/release.yml`), which
the owner starts by hand from `main`, once the version and every `net.akehurst` dependency in
`gradle/libs.versions.toml` are release versions. It refuses a version that already has a tag, a GitHub
release or draft, or a POM on Maven Central. It runs the tests, signs every publication with the key held
in the `release` environment, and uploads one deployment to the Central Portal, which is not released
until the owner publishes it there. Each library is published with its CycloneDX SBOM, which names the
owner as both manufacturer and supplier. The workflow then creates a draft GitHub release; publishing that
draft creates the tag `v<version>`. The SHA-256 checksums
of exactly what was published are attested (GitHub build provenance); check a file with
`gh attestation verify <file> --repo dhakehurst/net.akehurst.kotlin.compose`. The builds are
reproducible: the artefacts record the commit they were built from, not the time, so rebuilding a release
commit with the same JDK (21) gives the same bytes, apart from the signatures. The protection comes from
the settings of the `release` environment, which only the owner changes: the owner as required reviewer,
deployment from `main` only, and the signing key and the Central Portal token as secrets of that
environment.

Between releases, the CI job "release dry run" runs the same build with a throwaway key (and the SNAPSHOT
version): it publishes everything to `.gradle-build/release-repo` only, checks that every file is signed,
that every jar and klib carries `LICENSE.txt` and `NOTICE.txt` and that every library has its SBOM, and
checks that a second clean build gives the same bytes.

Publishing to your own Maven local repository (`publishToMavenLocal`) does not sign, so it needs no key.

## Demos

The JVM window demos live in each module's `src/jvmDemo` source set and run with a `run<Name>Demo` task:

```sh
./gradlew :code-editor:runCodeEditorDemo
./gradlew :components:runTableViewDemo
./gradlew :components:runTreeViewDemo
./gradlew :layout-multipane:runMultiPaneLayoutDemo
./gradlew :layout-graph-demo:run                     # compound graph layout and ladder scenarios
./gradlew :code-editor-demo-js:jsBrowserDevelopmentRun   # code editor in the browser, then open the printed URL
```

## Documentation

Design notes for the graph layout are in `net.akehurst.kotlin.compose/5_Documentation/graph-layout`. The options of
`CompoundGraphLayoutView` are listed in its "Compound Layout Specification", §5.9. Ladder diagrams are described in
`net.akehurst.kotlin.compose/5_Documentation/ladder-layout`.

## Reporting defects and issues

Report a defect, or ask a question or for a feature, in the
[issue tracker](https://github.com/dhakehurst/net.akehurst.kotlin.compose/issues), which is also the place to
discuss proposed changes and problems with using the libraries. Say which module and version you use, on which
target (JVM, JS or Wasm), what you did, what you expected and what happened; a small piece of code that shows it
helps most.

The libraries are maintained voluntarily, so issues are handled on a best-effort basis: there is no guaranteed time
for an answer or a fix. Do not report a vulnerability in a public issue; see [SECURITY.md](SECURITY.md).
Contributions: see [CONTRIBUTING.md](CONTRIBUTING.md) (public pull requests are not accepted at the moment).
