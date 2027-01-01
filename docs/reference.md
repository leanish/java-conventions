# java-conventions reference

What the plugin sets up, and how to change it. New here? Start with the [README](../README.md).

## What it provides

| Area | Default | More |
| --- | --- | --- |
| Java | Toolchain and bytecode 25, any vendor | [JDK toolchain](#jdk-toolchain) |
| Repositories | `mavenCentral()`; `mavenLocal()` is optional | [Properties](#convention-properties) |
| Null safety and bugs | Error Prone on every source set's Java but `test`'s; NullAway on your [base package](#base-package) | [Error Prone](#error-prone) |
| Style | Checkstyle, where one warning fails the build, and Spotless | [Checkstyle and formatting](#checkstyle-and-formatting) |
| Tests | The JUnit Platform for every `Test` task; JUnit Jupiter and AssertJ for the `test` source set | [Dependencies](#dependency-conventions) |
| Coverage | `check` needs 85 % of instructions covered | [Coverage](#coverage-behavior) |
| Mutation testing | `pitest` needs a score of 95 %; `check` doesn't run it | [Mutation testing](#mutation-testing) |
| Artifacts | Main, sources and Javadoc jars | [Publishing](#maven-publish-conventions) |
| Publishing | A `mavenJava` publication, and GitHub Packages when the owner is known | [Publishing](#maven-publish-conventions) |
| Git | A pre-commit hook, installed by the root project's `build` | [Git hook](#git-hook) |

Gradle itself must run on JDK 17 or newer. The configuration cache is supported; isolated projects aren't declared as supported.

The exact version of every injected tool and dependency is in [`gradle/libs.versions.toml`](../gradle/libs.versions.toml). For a release, read that file at its tag.

## Multi-project build

Declare the version once, in `settings.gradle.kts`:

```kotlin
pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
    plugins {
        id("io.github.leanish.java-conventions") version "0.8.0"
    }
}
```

Then apply it, without a version, in the `build.gradle.kts` of each Java project:

```kotlin
plugins {
    id("io.github.leanish.java-conventions")
}
```

Apply it in the root too if you want the [Git hook](#git-hook). A root without Java code can't detect its base package, so [set one](#base-package).

## Convention properties

Set them in `gradle.properties` or with `-P`. An environment variable, when set, wins over both.

| Property, after `leanish.conventions.` | Default | Environment variable, after `JAVA_CONVENTIONS_` |
| --- | --- | --- |
| `basePackage` | detected | `BASE_PACKAGE` |
| `pitest.enabled` | `true` | `PITEST_ENABLED` |
| `repositories.mavenCentral.enabled` | `true` | `MAVEN_CENTRAL_ENABLED` |
| `repositories.mavenLocal.enabled` | `false` | `MAVEN_LOCAL_ENABLED` |
| `publishing.enabled` | `true` | `PUBLISHING_ENABLED` |
| `publishing.githubPackages.enabled` | `true` | `PUBLISHING_GITHUB_PACKAGES_ENABLED` |
| `publishing.githubOwner` | [inferred](#owner-and-developer) | `PUBLISHING_GITHUB_OWNER` |
| `publishing.developer.id` | the owner | `PUBLISHING_DEVELOPER_ID` |
| `publishing.developer.name` | the owner | `PUBLISHING_DEVELOPER_NAME` |
| `publishing.developer.url` | `https://github.com/<owner>` | `PUBLISHING_DEVELOPER_URL` |

For example, `leanish.conventions.pitest.enabled=false` and `JAVA_CONVENTIONS_PITEST_ENABLED=false` do the same. A blank value fails the build when it's the one used.

Writing a plugin on top of this one? Import the names from `io.github.leanish.gradleconventions.ConventionProperties`.

### Base package

NullAway checks this package and its subpackages, and PIT mutates them. To give several, separate them with commas; spaces around them don't matter, and a value without any package, such as `,`, fails the build. When it isn't set, each project detects its own from the `package` lines in `src/main/java`, and logs it. Subprojects don't inherit a detected one. If there are none, the build fails.

A value in the root's `gradle.properties` reaches every subproject. Do that only when all their packages share it, such as `com.acme` for `com.acme.app` and `com.acme.lib`. Otherwise, give each project, root included, its own `gradle.properties`: it takes precedence over the root's. A made-up common prefix would point NullAway and PIT at the wrong code.

## Override patterns

Your build script runs after the plugin, so it can change the tasks and extensions that the plugin set up. Change a value:

```kotlin
tasks.withType<JacocoCoverageVerification>().configureEach {
    violationRules {
        rules.forEach { rule ->
            rule.limits.forEach { limit ->
                limit.minimum = "0.83".toBigDecimal()
            }
        }
    }
}
```

Add to the defaults:

```kotlin
import net.ltgt.gradle.errorprone.errorprone

tasks.withType<JavaCompile>().configureEach {
    options.errorprone {
        errorproneArgs.add("-Xep:MissingOverride:WARN")
    }
}
```

Or clear them and start again (google-java-format `1.37.0` needs Gradle on JDK 21 or newer):

```kotlin
spotless {
    java {
        clearSteps()
        googleJavaFormat("1.37.0")
        endWithNewline()
    }
}
```

## JDK toolchain

The toolchain compiles, tests and runs your code. It must be JDK 21 or newer, since Checkstyle and Error Prone need it, and configuration fails below that. The bytecode level is a separate setting.

To target older Java while compiling with JDK 25, lower only the bytecode:

```kotlin
tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
}
```

To use an older toolchain, lower both. JDK 21 can't produce Java 25 bytecode, so it fails with `release version 25 not supported` otherwise:

```kotlin
java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
}
```

For one vendor's JDK, add `vendor.set(JvmVendorSpec.ADOPTIUM)` inside `toolchain`. The plugin doesn't download JDKs: install the one you ask for, or add a toolchain resolver to your build.

## Error Prone

NullAway findings are errors, and they cover the [base package](#base-package). Error Prone suppresses warnings in classes marked with a `@Generated` annotation it recognizes. By default, Error Prone doesn't run on `compileTestJava`, or on a `JavaCompile` task you register yourself.

## Checkstyle and formatting

**Checkstyle** reads `checkstyle.xml` and `suppressions.xml` from the root project's `config/checkstyle/`, for every subproject. Whichever file is missing comes from the plugin. You can still set your own `toolVersion`, or a `configFile` for one project:

```kotlin
checkstyle {
    configFile = file("my-checkstyle.xml")
}
```

That file replaces the plugin's rules. With `configFile` alone, `${config_loc}` is the generated folder, by default `build/generated/checkstyle`, which has only the `checkstyle.xml` and `suppressions.xml` described above. If your rules load other files, set the folder instead, with a `checkstyle.xml` in it: `configDirectory.set(file("my-checkstyle"))`.

The bundled rules reject Jackson 2 imports (`com.fasterxml.jackson.core` and `.databind`) in favor of Jackson 3's `tools.jackson.*`; `com.fasterxml.jackson.annotation` is allowed. To keep Jackson 2, suppress that one rule in `suppressions.xml`: `<suppress id="jacksonTwoImport" files=".*"/>`.

**Spotless** removes unused imports and trailing whitespace, ends files with a newline and sorts imports: static ones first, then `java`, `javax`, `org`, `com` and the rest. That's the order the bundled Checkstyle rules expect, so `./gradlew spotlessApply` fixes it whatever your IDE does. With a `checkstyle.xml` of your own in the root project's `config/checkstyle/`, the plugin doesn't sort imports: add `importOrder(...)` to match it. Only that file turns the sorting off: a `configFile`, `configDirectory` or `config` set on the `checkstyle` extension doesn't.

When `clean` runs in the same command, as in `./gradlew clean check`, Spotless' check, apply and diagnose in the projects with this plugin wait for the `clean` of every project in the build that uses Spotless. Otherwise they could fail at random in a parallel build. Two cases aren't covered:

- A project that uses Spotless without this plugin doesn't wait for the others. Run `clean` in its own command first.
- With `--configure-on-demand`, a `clean` that runs only because another task depends on it may not be waited for. Leave that option off.

In a project that uses Spotless, `clean` can't be set to run after the Spotless tasks of another project with this plugin, directly or through `check`: each would wait for the other, and Gradle fails with a circular dependency. That goes for any fixed order, such as one set with `dependsOn`, `mustRunAfter` or `finalizedBy`.

**License headers:** if the root project has a `LICENSE_HEADER` file, Spotless puts it at the top of the Java files it formats, except `package-info.java` and `module-info.java`. No file, no header.

## Coverage behavior

`check` runs every `JacocoCoverageVerification` task. The minimum is `0.85` of instructions; [lower it](#override-patterns) if you need to.

- **Classes but no tests?** That's 0 %, and it fails. Set the minimum to `0` to accept it. Classes without instructions, such as plain interfaces, pass.
- **Skipping tagged tests:** `-DexcludeTags=integration` leaves them out of tests and mutation testing, and turns coverage verification off. The mutation threshold still applies.
- **Run conditions:** `jacocoTestCoverageVerification` runs when there is execution data or there are loose `.class` files. The plugin replaces any condition set before it; one you add later still applies. Other verification tasks skip without execution data, as JaCoCo does by default.

## Mutation testing

`./gradlew pitest` changes your code in small ways and checks that a test fails each time. It fails below a score of 95 %, as PIT rounds it, and writes HTML and XML to `build/reports/pitest`. It takes much longer than the tests, so give it its own CI job.

```kotlin
pitest {
    targetClasses = listOf("com.example.core.*")
    mutationThreshold = 90
}
```

- **What it mutates:** `<basePackage>.*`, in the project's own classes. Narrowing `targetClasses` doesn't narrow the tests: it can still use any under the base package.
- **A score without a failure:** set `mutationThreshold = 0`.
- **A project without code to mutate** fails. Set `failWhenNoMutations = false` there.
- **Processors:** it uses all of them. Set `threads` to use fewer.
- **JVM arguments** of `Test` tasks aren't copied. Pass them with `jvmArgs = listOf(...)`.
- **Several projects:** each has its own task and report. Mutating across projects, or one combined report, needs [gradle-pitest-plugin](https://github.com/szpak/gradle-pitest-plugin)'s own setup.
- **Turning it off:** `leanish.conventions.pitest.enabled=false` turns off this setup. Unless something else applies `info.solidsoft.pitest`, the task is gone too, so delete any `pitest { }` block.
- **Known warning:** gradle-pitest-plugin 1.19.0 uses an API that Gradle 9.1 deprecated and Gradle 11 is due to remove. It only fails a build that uses `--warning-mode fail`. The fix is [merged upstream](https://github.com/szpak/gradle-pitest-plugin/pull/398), and we'll adopt the first release that has it.

## Dependency conventions

| Added to your build | Where |
| --- | --- |
| JSpecify, JetBrains and Error Prone annotations | `compileOnly`, `testCompileOnly` |
| Lombok | `compileOnly`, `testCompileOnly` and both annotation processors |
| JUnit Jupiter, AssertJ | `testImplementation` |
| JUnit Platform launcher | `testRuntimeOnly` |

None of them becomes a dependency of whoever uses your library. Yours stay as they are.

## Maven Publish conventions

The plugin applies `maven-publish` and creates a `mavenJava` publication with your code, sources and Javadoc. `leanish.conventions.publishing.enabled=false` turns this setup off; the jars are still built.

| In the POM | Comes from |
| --- | --- |
| Name | `project.name` |
| Description | `project.description`, or else the name |
| URL and SCM | `https://github.com/<owner>/<rootProject.name>`, when the owner is known |
| Developer | The [developer properties](#owner-and-developer), when all three have a value |
| License | You |

Every project of a multi-project build uses the root project's name as its GitHub repository. Does a subproject have a repository of its own? [Override it](#overriding-publishing).

### License

The plugin doesn't choose a license for you. **From 0.3.0 to 0.7.1 it adds MIT**, even next to the one you declare; to publish under another license with those versions, [replace the publishing conventions](#overriding-publishing). With later versions, add yours after `plugins {}` in each project that publishes:

```kotlin
publishing.publications.named<MavenPublication>("mavenJava") {
    pom {
        licenses {
            license {
                name = "Apache-2.0"
                url = "https://www.apache.org/licenses/LICENSE-2.0"
            }
        }
    }
}
```

If you use `apply(plugin = ...)`, for example in a root `subprojects` block, put it right after that call, inside `configure<PublishingExtension> { ... }`, and start it with `publications.named`.

### Owner and developer

The GitHub owner is the first of these that is set: `GITHUB_REPOSITORY_OWNER`, `JAVA_CONVENTIONS_PUBLISHING_GITHUB_OWNER`, `leanish.conventions.publishing.githubOwner`, and the `<owner>` in a `group` such as `io.github.<owner>`.

It fills in any developer field you leave out. With an owner, the plugin adds a `GitHubPackages` Maven repository, at `https://maven.pkg.github.com/<owner>/<rootProject.name>`, by default if that name is free when it configures publishing. For the repository it adds, `GITHUB_ACTOR` and `GITHUB_TOKEN` fall back to `gpr.user` and `gpr.key`, respectively. To leave it out, or to declare your own with that name and its own credentials, set `leanish.conventions.publishing.githubPackages.enabled=false`.

A blank `GITHUB_*` variable counts as not set.

### Overriding publishing

**Adjust it.** `mavenJava` already exists, so use `named`, not `create`. The repository is `repositories.named<MavenArtifactRepository>("GitHubPackages")`.

One catch: when the owner comes only from a `group` set in the build script, the URL, SCM, developer and repository are added after your script runs. So `named("GitHubPackages")` doesn't find it yet. Set the owner property, or write:

```kotlin
publishing.repositories.withType<MavenArtifactRepository>()
    .matching { it.name == "GitHubPackages" }
    .configureEach { /* ... */ }
```

In that case, change the POM's URL or SCM with `.set(...)`, because a `.convention(...)` would be overwritten.

**A subproject with its own GitHub repository** must override all of these: the POM's `url`, the `url`, `connection` and `developerConnection` of its `scm`, and the `url` of `GitHubPackages`.

**Replace it.** Set `leanish.conventions.publishing.enabled=false` and configure `maven-publish` yourself.

### Without sources or Javadoc

Disable the task and leave its variant out of the publication. For sources (for Javadoc, `javadocJar` and `javadocElements`):

```kotlin
tasks.named("sourcesJar") { enabled = false }

components.named<AdhocComponentWithVariants>("java") {
    withVariantsFromConfiguration(configurations["sourcesElements"]) { skip() }
}
```

## Git hook

In the root project, `build` runs `installGitHooks`, and so does `setupProject`. The root project must be the folder that has `.git`: with the build in a subfolder of the repository, no hook is installed. To turn it off, add `tasks.named("installGitHooks") { enabled = false }`; a hook that is already installed stays active until you delete it.

Before each commit, the bundled hook runs `spotlessApply` on your working copy, then Checkstyle on its `main` and `test` source sets. Then it refuses the commit if a staged file differs from it, because formatting changed the file or part of it is unstaged. It never stages anything: review, `git add`, commit again.

To commit only part of a file, stash the rest or use `git commit --no-verify`.

**Which hook:** your `scripts/git-hooks/pre-commit` if there is one, or else the bundled one.

**Your own hook is safe.** The plugin keeps a hook that it didn't install, or that you edited, and warns you. The exception is a hook identical to the one it would install, or to an old one of the plugin's: it may take that one over, making it executable and replacing it, now or later. To switch to the plugin's, delete `pre-commit` from the hooks directory and run `./gradlew installGitHooks`. `pre-commit.java-conventions.sha256`, next to the hook, records what was installed.

**Where:** the directory Git uses, so `git` must be on the `PATH`; if the lookup fails, you get a warning and no hook. Linked worktrees share the main repository's hooks. If `core.hooksPath` is set, even globally, nothing is installed. Set your own if worktrees need separate hooks.

## Plugin project CI (maintainers)

| Workflow | What it does |
| --- | --- |
| `ci.yml` | Builds with a JDK 17 toolchain; Gradle and the tests run on JDK 25 |
| `testing-legacy-jdk.yml` | Runs the tests on JDK 17 and 21, with `-PjavaConventions.runtimeJdkVersion=<version>` (only for this project): on PRs that aren't drafts, by hand, and before `publishing-github.yml` publishes |
| `supply-chain.yml` | Runs the [leanish-development](https://github.com/leanish/leanish-development) gate. It checks PRs for new vulnerabilities, enforces the release-age policy and cooldown, and requires new or changed GitHub action references to be pinned: a full commit, and a comment with the full release tag that points at it, such as `# v7.0.1`. It scans `main` on every push and daily |
| `publishing-github.yml` | Runs the first two, and if they pass, publishes the plugin with the reusable workflow below |

Packages and actions trusted in `.github/supply-chain.json` skip the wait for recent versions. An open PR is only checked by the gate when it's opened, updated, edited, reopened or re-run.

The `convention*` configurations, such as `conventionCheckstyle`, repeat what the plugin adds to a consumer's build, so that scanning this repository covers it. Nothing compiles against them. `ConventionMirrorsTest` fails when they differ.

### Publishing this plugin

- **Gradle Plugin Portal:** `./gradlew publishPlugins`, with `gradle.publish.key` and `gradle.publish.secret` in `~/.gradle/gradle.properties`, or `GRADLE_PUBLISH_KEY` and `GRADLE_PUBLISH_SECRET`.
- **GitHub Packages:** `publishing-github.yml`, run from the release's tag. `./gradlew publishAllPublicationsToGitHubPackagesRepository` does it locally, with your own credentials.
- **Trying it before a release:** run `./gradlew publishToMavenLocal`. In the consumer, put `mavenLocal()` first in `pluginManagement.repositories` and ask for the exact version in this project's `build.gradle.kts`. Don't use `includeBuild`. Remove `mavenLocal()` afterwards, or you may keep getting the local copy.

### Reusable publishing workflow

`publishing-github-packages.yml` publishes a Gradle build to the calling repository's GitHub Packages, and optionally to [Maven Central](#maven-central), and Gradle never holds a write token. One job builds with read-only access; others, which run no repository code, upload the result.

```yaml
uses: leanish/java-conventions/.github/workflows/publishing-github-packages.yml@<full commit SHA>
```

| Input | Value |
| --- | --- |
| `coordinates` (required) | Repository paths such as `io/github/leanish/sqs-codec`, separated by spaces or lines. One that ends in `.gradle.plugin` is a plugin marker, with only a POM |
| `java-versions` | JDKs to install, one per line; the last one runs Gradle. Default `25` |
| `maven-central` | `true` also sends a release to [Maven Central](#maven-central). Default `false` |

**The caller must:**
- run its own checks first;
- grant `contents: read` and `packages: write`;
- set `concurrency`, so that one publish runs at a time;
- set the version on the root project;
- declare a Maven repository called `Staging` at `build/publication-staging`.

**What to expect:**
- A release publishes only from its own `vX.Y.Z` tag.
- It uploads exactly the expected files with their checksums: `.jar`, `-sources.jar`, `-javadoc.jar`, `.pom` and `.module` for a library.
- If an upload stops halfway, re-run the `publish` job. It skips identical files and fails on different ones. The built files are kept for 30 days.
- An older SNAPSHOT build doesn't replace a newer one, as long as one publish runs at a time.
- Code in the build job can read any package its token can.
- Green means the files are in GitHub Packages and, with `maven-central`, validated in Maven Central and waiting for a person to publish them. It doesn't check that a consumer can resolve them.

#### Maven Central

With `maven-central: true`, the `central` job takes the same built files, signs them, uploads them as one deployment and waits until Maven Central has validated it. **A person then publishes it from the [Portal](https://central.sonatype.com/publishing/deployments), which can't be undone.**

The job runs only on a dispatch from a tag, so a SNAPSHOT is never sent, and it refuses plugin markers.

**Set it up in this order**, in the calling repository:

1. **Limit who can use the secrets.** Add a tag ruleset where only whoever may publish creates, moves or deletes `v*` tags, and a `maven-central` environment limited to those tags. A workflow in any commit that such a tag names can use the key and the token, and the token can also publish.
2. **Fill in the environment:**

   | Kind | Name | Value |
   | --- | --- | --- |
   | Secret | `MAVEN_CENTRAL_USERNAME` | The user name of a Portal user token |
   | Secret | `MAVEN_CENTRAL_PASSWORD` | That token's password |
   | Secret | `MAVEN_SIGNING_KEY` | The armored secret key |
   | Secret | `MAVEN_SIGNING_PASSPHRASE` | The key's passphrase |
   | Variable | `MAVEN_SIGNING_FINGERPRINT` | The key's 40 hexadecimal digits, in uppercase |

   The primary key itself signs, so it must be able to: Maven Central doesn't accept a subkey's signature.
3. **Pass the four secrets by name.** Without that, the job gets them empty and fails:

   ```yaml
   with:
     maven-central: true
   secrets:
     MAVEN_CENTRAL_USERNAME: ${{ secrets.MAVEN_CENTRAL_USERNAME }}
     MAVEN_CENTRAL_PASSWORD: ${{ secrets.MAVEN_CENTRAL_PASSWORD }}
     MAVEN_SIGNING_KEY: ${{ secrets.MAVEN_SIGNING_KEY }}
     MAVEN_SIGNING_PASSPHRASE: ${{ secrets.MAVEN_SIGNING_PASSPHRASE }}
   ```

**If it fails,** look for the deployment in the Portal before you run the job again, by its id or its name (`widget-1.2.3` for `acme/widget`). Each run uploads once and never retries, but running it again uploads again.
