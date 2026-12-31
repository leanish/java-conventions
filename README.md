# java-conventions

**One line of Gradle. A Java build that catches null bugs, weak tests and style drift.**

```kotlin
plugins {
    id("io.github.leanish.java-conventions") version "0.7.3"
}
```

It's on the [Gradle Plugin Portal](https://plugins.gradle.org/plugin/io.github.leanish.java-conventions).

**Why it exists:** to raise the quality bar across all our projects with one shared build setup that catches mistakes early and guides whoever writes the code, developers and AI coding agents alike. It's what powers our own Java projects.

## What that line gives you

| You want | You get |
| --- | --- |
| Fewer null pointer surprises | Error Prone and NullAway on your main code, at compile time |
| No style debates | Checkstyle, plus Spotless to fix imports and whitespace |
| Tests that run | JUnit and AssertJ, ready to use |
| Tests that cover | JaCoCo: `check` fails below 85 % of instructions |
| Tests that *detect* | PIT: `./gradlew pitest` fails below a 95 % mutation score |
| Less boilerplate | Lombok, JSpecify and JetBrains annotations |
| Something to publish | Sources and Javadoc jars, a POM, and GitHub Packages when the owner is known |

Coverage says your code ran. Mutation testing plants small bugs in it and asks whether a test noticed. It's slower, so it stays out of `check`.

## Before you apply it

- It compiles with **JDK 25** and targets Java 25. You can [lower both](docs/reference.md#jdk-toolchain); the toolchain must be 21 or newer.
- In the root project, if it's the folder with `.git`, `build` installs a **Git pre-commit hook**, unless you set `core.hooksPath`. The bundled one formats and checks your code, and refuses a commit with part of a file staged. The plugin keeps a hook of yours, with [one exception](docs/reference.md#git-hook).
- **Your POM's license is yours to [declare](docs/reference.md#license):** after 0.7.1 the plugin adds none. With publishing conventions enabled, version 0.7.1 adds MIT even if you declare your own license.
- Your main code needs a package it can detect. Otherwise, as in a multi-project root, set [`leanish.conventions.basePackage`](docs/reference.md#base-package).
- With several projects, declare the version once and [apply the plugin](docs/reference.md#multi-project-build) in each Java project, and in the root if you want the hook.

## Disagree with a default?

Change it in your build script, or switch it off in `gradle.properties`:

```properties
leanish.conventions.pitest.enabled=false
leanish.conventions.publishing.enabled=false
```

## Go deeper

[Reference](docs/reference.md): [every property](docs/reference.md#convention-properties), [overrides](docs/reference.md#override-patterns), [coverage](docs/reference.md#coverage-behavior), [mutation testing](docs/reference.md#mutation-testing), [publishing](docs/reference.md#maven-publish-conventions) and [the Git hook](docs/reference.md#git-hook). See also the [changelog](CHANGELOG.md).

## Plugin project CI (maintainers)

[How CI and the reusable publishing workflow work](docs/reference.md#plugin-project-ci-maintainers). Before a change goes in, run `./gradlew check` and read [AGENTS.md](AGENTS.md).

[MIT](LICENSE)
