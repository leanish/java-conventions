# AGENTS.md

Scope: this repository (`leanish/java-conventions`) only.

This file defines the minimum bar for any change made by agents or humans.

## Purpose

This repository publishes `io.github.leanish.java-conventions`.
It is a shared build contract. Treat behavior changes as user-facing API changes.

## Public Contract (must stay documented)

Any change that affects plugin consumers must be treated as a contract change.
This includes:

- Plugin id and version usage (`io.github.leanish.java-conventions`).
- Applied plugins and task wiring.
- Defaults for toolchains, repositories, quality tools, and publishing.
- Added dependencies and their scopes. Their versions (and every applied tool or plugin version) live in
  `gradle/libs.versions.toml`; the plugin reads them through the generated `ConventionVersions` object, never as
  literals in `src/main` (`ConventionVersionsTest` enforces it).
- Convention properties and defaults under `leanish.conventions.*`.
- Task behavior that impacts developer workflow (`installGitHooks`, `setupProject`, `build` and `check` dependencies).
- Tag-based test filtering and coverage behavior (`-DexcludeTags=...`).

If contract behavior changes, update tests, README and `docs/reference.md` in the same change.

## Compatibility Policy

Current baseline:

- Gradle baseline: wrapper version from `gradle/wrapper/gradle-wrapper.properties`.
- CI baseline: JDK `25` (`.github/workflows/ci.yml`).
- Plugin build toolchains: Kotlin/JVM toolchain `17` (it also sets the Java toolchain); the plugin's tests run on JDK
  `25` unless `-PjavaConventions.runtimeJdkVersion` says otherwise.
- Consumer default conventions: Java toolchain/release `25` unless overridden by the consumer build.
- Minimum supported consumer Java toolchain language version: `21` (the plugin fails fast below this).

Rules:

- Do not change Gradle/JDK baselines silently.
- If a baseline changes, update tests, CI, README and `docs/reference.md` in the same PR.
- Keep compatibility statements concrete and versioned.

## Required Documentation Update Checklist

When behavior changes, check `README.md` (the front page) and `docs/reference.md` (every detail) before merging, and update
each place the change affects. The named sections are in the reference.

- `What it provides` reflects the real defaults and toggles.
- All versioned snippets, in both files, name the latest published version. Only the release PR moves them (`DocumentedVersionTest`
  compares them with the newest release in `CHANGELOG.md`).
- `Convention properties` includes every supported property and default.
- Publishing section matches actual repositories, credentials, and defaults.
- Coverage/test behavior reflects real `excludeTags` and verification rules.
- Spotless, Checkstyle, and Error Prone details match real configuration, wherever they appear.
- Side effects and opt-out paths are documented where they apply, the `Git hook` section included.

If no documentation change is needed, explicitly confirm why in the PR description.

## Test Expectations

Any behavior change requires tests in `src/test/kotlin/io/github/leanish/gradleconventions/GradleConventionsPluginTest.kt`.

- Add or update tests for default behavior.
- Add or update tests for override/opt-out behavior.
- For regressions, add a failing-case test first, then fix behavior.
- Validate externally visible outcomes (task presence/wiring, generated POM/config, applied conventions).
- Keep tests deterministic and avoid assertions on incidental ordering.
- `ConsumerBuildTest.kt` runs real builds of a sample consumer (compile with Error Prone/NullAway and Lombok,
  Checkstyle, Spotless, tests, JaCoCo, jars). Keep it passing when bumping an injected tool or dependency, and extend
  it when a change affects what a consumer build compiles or checks.

Before finishing work, run:

- `./gradlew check` (the publishing workflow's tests need bash 4 or later, GnuPG, zip, curl, python3 and `md5sum`, `sha1sum`, `sha256sum` and `sha512sum` on the `PATH`)

## Release Checklist

For each release:

- Before the release PR, make sure `CHANGELOG.md` lists the `gradle/libs.versions.toml` changes since the last tag
  (dependency-update PRs don't add entries), with migration notes where a bump changes what consumers see.
- Before tagging the first candidate, compare `README.md` and `docs/reference.md` with what changed since the previous
  release, and fix them in their own PR. Repeat it for what a later candidate changes.
- The release PR changes only the version: drop `-SNAPSHOT` from `version` in `build.gradle.kts`, turn the CHANGELOG's
  `## Unreleased` into `## X.Y.Z - YYYY-MM-DD`, and move the versioned snippets in the README and `docs/reference.md` to `X.Y.Z`,
  the version about to be published.
- Run `./gradlew check`.
- Run `./gradlew publishToMavenLocal` and smoke-test consumption by plugin id + version.
- Publish with `./gradlew publishPlugins` from the release PR's merge commit (with required credentials configured).
- Create and push the `vX.Y.Z` tag at that commit, and a GitHub pre-release for it.
- Dispatch "Publishing GitHub Packages" from the tag (`gh workflow run publishing-github.yml --ref vX.Y.Z`). A release
  publishes only from its own tag, so the tag must exist first; release-candidate tags can't be published (their
  version is a `-SNAPSHOT`).
- Ensure the published behavior matches README, `docs/reference.md` and tests at release commit.
- Right after publishing, open a PR that only starts the next development version: `version` becomes
  `X.Y.(Z+1)-SNAPSHOT`, and the CHANGELOG gets a new `## Unreleased` heading. The README and `docs/reference.md` keep naming the
  published version. `main` always carries the next `-SNAPSHOT`, and other PRs never change `version` or the documented
  version (the release can still pick a higher number if a feature or breaking change lands first).

## Change Style

- Keep changes small and focused.
- Preserve backward compatibility unless an intentional breaking change is approved.
- Prefer explicit defaults and explicit failure messages over implicit behavior.
