# Instructions for code agents

This repository follows the Secure Development Requirements for Libraries, version 0.14 (draft).
Read these documents at that version before you change anything, and apply them to every change:

- [01 Requirements](https://github.com/dhakehurst/requirements-secure-development/blob/d10c64dd1f8b7132fe4abd268acdbf41845f794a/libraries/01-requirements.md)
- [02 Guidance for code agents](https://github.com/dhakehurst/requirements-secure-development/blob/d10c64dd1f8b7132fe4abd268acdbf41845f794a/libraries/02-agent-guidance.md)
- [A1 Kotlin and Gradle annex](https://github.com/dhakehurst/requirements-secure-development/blob/d10c64dd1f8b7132fe4abd268acdbf41845f794a/libraries/A1-kotlin-multiplatform-annex.md)

Read them there, or fetch them into your scratch area. Never commit a copy of them to this repository.
Where these instructions and the person who owns the repository differ, ask the person.

## Branches and changes

- `main` holds the latest release. Development happens on `inwork-<version>` (for example
  `inwork-2.4.10`), where the version is a SNAPSHOT. Releases are made from `main` only.
- Make every change on its own branch, with a pull request into the `inwork-<version>` branch.
  Never push to `main` or to an `inwork-<version>` branch directly.
- A separate agent session, not the one that wrote the change, reviews every pull request
  (document 02, section 3). The reviewer runs as a session of its own: a sub-agent started inside the
  author's session does not count, because it shares the author's session. The reviewer reads the
  pull request text and its comments for the reasons behind the change, reviews the current head
  commit, and then:
  1. posts the review record as a comment on the pull request, in this form:

     ```
     ## Review record

     Reviewer: <session link>, <model>
     Head commit: <full 40-character SHA of the head commit reviewed>

     <each finding, with its severity and a suggested fix; for a re-review, each earlier finding
     with the author's answer and whether the reviewer accepts it>

     Result: approve
     ```

     The last result line is `Result: approve` or `Result: changes requested`. An approval with
     conditions is `Result: changes requested`;
  2. re-runs the failed jobs of the "review" workflow run for that head commit. The "review" check
     passes only when a record from the owner's account approves the exact head commit
     (`.github/workflows/review.yml`).
- The author answers each finding on the pull request, by a fix or a reason, before asking for the
  next review.
- Only the reviewing session posts the review record and re-runs the "review" check (SRC-04,
  SRC-05). The author never does either, for its own change or on behalf of the reviewer, and never
  approves its own change. If the reviewer cannot post the record or re-run the check, it says so, and
  the author asks the owner what to do.
- A new commit on the pull request, including a merge from its base branch, fails the "review" check
  until it is reviewed. That review may refer to the earlier record and cover only the new commits.
- Merge an `inwork` pull request only when CI is green on its current head, including the "review"
  check, and it is up to date with its base. The pull request from `inwork-<version>` into `main` is
  made for a release. Like every pull request, a separate agent session reviews it, posts its review
  record and re-runs the "review" check; the owner then reviews it too and merges it. The owner
  approves every change to CI workflows, publishing or signing configuration, and these instruction
  files before it reaches `main`, on that release pull request.
- Never change the settings of the repository, the CI system or the registry (branch protection,
  access rights, secrets, signing and publishing credentials, agent permissions), start a release or
  publish anything, publish an advisory, or approve your own pull request (AGT-05). Propose them to the
  owner instead.
- A new direct dependency is checked before it is added (document 02, section 6), and the check is
  written in the pull request text. A new direct runtime dependency of a published library (one
  declared with `implementation`, `api` or `runtimeOnly`) also needs the owner's approval before it
  is merged (DEP-03). Ask the owner for that approval in your conversation with them, not in the pull
  request text. Once they approve, record it in the pull request text ("Approved by the owner on
  <date>") before merging. A new test-only or build-only dependency is approved by the review.
- Commits made by an agent say so with a `Co-Authored-By` line, and name the person who asked for the
  work.
- Never disable, skip or weaken a test, a check or the verification files to make a change pass
  (AGT-06). If a check cannot be made to pass, report it.
- Everything written here is public: code, comments, commit messages, pull request texts and issue
  comments. Never name the projects, products or organisations that use these libraries, or any
  other private context (GOV-09, GOV-10, AGT-18). Questions for the owner go to the owner in your
  conversation with them, one at a time, never in pull request or issue text.
- The owner keeps a private record (README of the set, section 5: the gap assessment, the reasons
  for open items, and decisions whose reasons are private). Never copy anything from it into this
  repository, and never write its name or location here (GOV-09).

## Building

See [README.md](README.md#building). The Gradle build is in `net.akehurst.kotlin.compose/`.

- A SNAPSHOT of `net.akehurst.kotlinx` comes from Maven local, which the build reads only with
  `-PuseMavenLocal=true`. CI builds that SNAPSHOT from kotlinx's `inwork-<version>` branch
  (annex A1, KMP-24); locally, build it the same way first.
- Dependencies are locked (`gradle.lockfile` and `buildscript-gradle.lockfile` in each module and in
  `0_build-logic`). After any change to a dependency or plug-in version, update them first with
  `./gradlew resolveAndLockAll :0_build-logic:resolveAndLockAll --write-locks`, and name new transitive
  dependencies in the pull request text.
- Dependencies are verified (`gradle/verification-metadata.xml`, keys in
  `gradle/verification-keyring.keys`). After any change to a dependency or plug-in version,
  regenerate them as the README and the adoption guide ("Kotlin: Regenerating Dependency
  Verification Data") say: from an empty Gradle user home, sha256 first, then pgp; delete entries of
  versions no longer used by hand; add the other platforms' Node.js and Binaryen checksums, and the
  macOS Compose desktop and Skiko runtime checksums, by hand; keep the hand-written comments; and check
  the diff.
- A new advisory found by the OSV scan is fixed by moving to a fixed version where one exists.
  Otherwise check whether the vulnerable code is reachable, ask the owner, and record the accepted
  assessment with its reason in `osv-scanner.toml` at the top of the repository (Gradle and npm).
  No expiry date: it is checked again when the dependency or the advisory changes (DEP-05).

## Working with the owner

- Do not guess. If a request is ambiguous, lacks context or could be implemented in more than one way,
  stop and ask the owner before writing code. Do not assume file paths, library versions or intent. If you
  are fairly sure, state your assumption and ask the owner to confirm it. Never write placeholder code for
  logic you do not understand.

## Code style

- Follow the Kotlin coding conventions, with one exception: put the constant before the variable in
  a comparison (`null == x`, `0 == count`).
- Write code in `commonMain` where possible. Reach a platform API through `expect`/`actual`, and only
  where common code cannot do the job.
- Do not add an annotation without asking the owner first.
- Compiler warnings are errors in every Kotlin compilation (KMP-10). Fix the cause of a warning; an
  opt-in or a suppression needs the owner's approval, like any annotation.
- detekt runs in `check` and in CI (KMP-14). Fix every new finding; do not add findings to a
  `detekt-baseline.xml` or turn a rule off to make a change pass. To keep code that a rule flags on
  purpose, ask the owner, then use `@Suppress` with a comment saying why. The owner's style choices are in
  `config/detekt/detekt.yml`, the same as in net.akehurst.kotlinx; change them only with the owner's approval.
- Write common tests with `kotlin.test`.
- Document the public API with KDoc, for Dokka.
