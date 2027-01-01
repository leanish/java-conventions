# Changelog

## Unreleased

## 0.8.0 - 2026-12-31

### Changed
- By default, tests, `JavaExec` tasks and PIT now use every setting of your toolchain, as compilation already did. The plugin
  passed on only the version and the vendor, so with `implementation.set(JvmImplementation.J9)`, for example, tests could run
  on another JVM without saying so. Such a build now needs that JVM to run its tests. A `JavaExec` task can now also choose
  its JDK with `setExecutable(...)`.
- **The plugin no longer replaces a `javaLauncher` that your build or another plugin sets on those tasks**, whether it's set
  before this plugin is applied, as a root build may do for its subprojects, or as a default. If you have one, check it when
  you upgrade: tests fail if its JDK is older than your bytecode.
- With an older toolchain, `sourceCompatibility` and `targetCompatibility` follow it instead of staying at 25, which an IDE
  may read as the project's Java level. The bytecode level is still `options.release`, 25 by default: lower it too, as
  "JDK toolchain" in `docs/reference.md` shows.
- **Checkstyle rules that your build or another plugin sets now take effect, before or after this plugin is applied:**
  `configFile`, `configDirectory` or `config` on the `checkstyle` extension, and `configFile` or `config` on its tasks. In most
  of those cases the plugin replaced them with its own rules, or with the root's `config/checkstyle/checkstyle.xml`, without
  saying so. When you upgrade, look for those settings:
  - Rules set on the tasks after this plugin is applied already took effect: leave them as they are.
  - For the rest, a passing `check` doesn't show what the new rules leave out. Compare them, or remove the setting to keep the
    rules you had.
  - Checkstyle fails if the file doesn't exist, as when every subproject sets a path that only the root project has. Remove
    the setting, or use the root's file with `rootProject.file(...)`.
  - Spotless keeps sorting imports in the plugin's order. Only a `config/checkstyle/checkstyle.xml` in the root project turns
    that off, for every project. It also replaces the plugin's rules in the projects that don't set their own.
  - On a task, `configDirectory` doesn't choose the rules, only the folder `${config_loc}` stands for. The plugin no longer
    replaces that folder either, and the bundled rules fail without a `suppressions.xml` in it.
- The plugin no longer adds a Guava floor to consumers' Checkstyle and Error Prone classpaths: the versions it sets,
  Checkstyle `14.5.0` and Error Prone `2.54.0`, bring Guava `33.8.0-jre` themselves. A build that sets an older one may get
  a vulnerable Guava (`CVE-2026-102554`, `GHSA-v5x9-67m3-7m56`) unless it adds its own floor.

### Fixed
- `build` no longer fails when `.git` is read-only, as in some sandboxes, if the plugin already installed the right hook
  there: when the hook is identical and executable, and its record matches, it writes nothing. Such a hook also keeps its
  permissions, instead of going back to `0755`.
- With the configuration cache on and a detected base package, editing or adding a class could make Gradle configure the
  whole build again. Now such an edit does that only when it changes the detected packages.
- `leanish.conventions.basePackage` accepts spaces around its commas, as in `com.acme.app, com.acme.lib`. They made
  `compileJava` fail with an Error Prone message that didn't name the property. A value without any package, such as `,`,
  now fails and names it.

## 0.7.3 - 2026-12-27

### Fixed
- In a parallel multi-project build, `clean` and `check` in one command (`./gradlew clean check`) could fail at random with
  `NoClassDefFoundError` lint errors on valid Java files: one project's `clean` closed the class loaders another project's
  Spotless was using ([diffplug/spotless#3067](https://github.com/diffplug/spotless/issues/3067)). Now, when they run in
  the same command, Spotless' check, apply and diagnose in the projects with this plugin wait for the `clean` of every
  project in the build that uses Spotless. "Checkstyle and formatting" in `docs/reference.md` names the two cases it doesn't cover.
  If a build sets `clean`, in a project that uses Spotless, to run after the Spotless tasks of another project with this
  plugin, directly or through `check`, it now fails with a circular dependency. That goes for any fixed order,
  such as one set with `dependsOn`, `mustRunAfter` or `finalizedBy`: remove that rule.

## 0.7.2 - 2026-12-24

### Upgrading from 0.7.1
- The `mavenJava` POM no longer names the MIT license by default. If your project relied on that, declare its license in
  the build script before publishing with this version, or the POM will name none (see "Maven Publish conventions" in
  `docs/reference.md`).
- In a multi-project build with a GitHub owner, a subproject's default POM URL and SCM, and the `GitHubPackages`
  repository that the plugin adds, now use the root project's name as the GitHub repository. Check that
  `rootProject.name` is that repository's name. **If a subproject has a GitHub repository of its own, set every value it
  relied on in its build script before publishing with this version** ("Overriding publishing" in `docs/reference.md`): its POM's
  `url`, the `url`, `connection` and `developerConnection` of its `scm`, and the `url` of `GitHubPackages`. If it
  already set only some of them, the others now point to the root project's repository.

### Fixed
- The conventions added the MIT license to the `mavenJava` POM, whatever the project's real license, and a license the
  project declared was added next to it. Now the POM has only the licenses the project declares.
- In a multi-project build, a subproject's POM URL and SCM and its `GitHubPackages` repository used the subproject's name
  as the GitHub repository (`github.com/acme/sample-core`), which may not exist. They now use the root project's name.

### Added
- The reusable publishing workflow can also send a release to Maven Central, with `maven-central: true`: it signs the
  files it built, uploads them as one deployment and waits until Maven Central has validated it. A person publishes it
  from Maven Central's portal. It needs a `maven-central` environment in the calling repository (see "Plugin project CI"
  in `docs/reference.md`).

## 0.7.1

### Changed
- Upgraded the tools injected into consumer builds: Checkstyle from `14.4.0` to `14.5.0`, Error Prone
  (`error_prone_core` and `error_prone_annotations`) from `2.52.0` to `2.54.0`, NullAway from `0.14.3` to `0.14.4`, PIT
  from `1.30.2` to `1.31.0`, and the Spotless Gradle plugin from `8.11.0` to `8.12.0`. Builds that passed on 0.7.0 may
  get new Checkstyle, Error Prone or NullAway findings, or different mutation results.
- The plugin no longer declares `commonmark-ext-gfm-tables` on consumers' Error Prone classpath: Error Prone `2.54.0`
  brings commonmark `0.33.0` itself, above the `0.31.0` floor. A build that forces an older Error Prone needs its own
  floor.

### Fixed
- The plugin's own POMs name its GitHub repository, so tools that read them can find the release notes.

### Build and verification
- The tests no longer inherit the environment variables that could point their git commands at another repository, index
  or object store (`GIT_DIR`, `GIT_WORK_TREE`, `GIT_COMMON_DIR`, `GIT_INDEX_FILE`, `GIT_OBJECT_DIRECTORY` and
  `GIT_ALTERNATE_OBJECT_DIRECTORIES`).
- Upgraded the Gradle wrapper from `9.9.1` to `9.9.4`, and `gradle/actions` from `6.4.1` to `6.5.0`, also in the reusable
  publishing workflow.

## 0.7.0

### Upgrading from 0.6.x
This release changes what tasks consumers already run, so builds that passed on 0.6.5 can fail or behave differently.
Each point is detailed in the entries below.
- In a project with loose `.class` files with measurable instructions and no test execution data (no tests, or tests
  that don't run),
  `jacocoTestCoverageVerification` now runs, so `check` fails at 0 % coverage while the verification is enabled (a
  non-empty list of tags in `-DexcludeTags`, such as `-DexcludeTags=integration`, turns it off) and the minimum is
  above zero: add
  tests, lower the minimum to `0`, or disable that task there. A condition a build put on that task before the
  conventions applied is replaced: register an `onlyIf` after them to keep a conditional skip, or set `enabled = false`.
- With the bundled Checkstyle configuration, `checkstyleMain` and `checkstyleTest` fail on `com.fasterxml.jackson.core`
  and `com.fasterxml.jackson.databind` imports: move to `tools.jackson.*` or suppress `jacksonTwoImport`. A build
  whose root project has its own `config/checkstyle/checkstyle.xml` doesn't get the rule (a subproject's own file
  doesn't count).
- A build whose GitHub owner comes from a `group` set after the `plugins { … }` block now gets the `GitHubPackages`
  repository, so a plain `publish` also tries to publish there (with GitHub Packages publishing enabled, the default)
  and needs credentials: set `leanish.conventions.publishing.githubPackages.enabled=false` or run a
  repository-specific task. Its POM also gains the GitHub URL and SCM, which replace values the
  build set with `.convention(...)` (use `.set(...)` to keep them), and an owner-inferred developer next to any the
  build declares.
- A blank `GITHUB_ACTOR`, `GITHUB_TOKEN` or `GITHUB_REPOSITORY_OWNER` now counts as unset, so a build that failed on
  it now takes the owner or credentials from the next configured source, if there is one.
- In a multi-project build, each subproject infers its own `leanish.conventions.basePackage` instead of taking its
  parent's inferred one, so NullAway and PIT there can cover other packages than before. A subproject with no package
  declarations under `src/main/java` needs `leanish.conventions.basePackage` set.
- A build that excludes `commonmark-ext-gfm-tables` from `errorprone` now needs its own commonmark core floor.
- `installGitHooks` installs nothing when `core.hooksPath` is set, writes to the main repository's hooks directory from
  a linked worktree (so a build in one worktree can update the hook all of them run), and keeps a pre-commit hook it
  didn't install or that was edited locally, which keeps its own behavior. In a project with a
  `.git` it needs `git` on the `PATH`; if git can't run, it warns and skips. The bundled hook refuses a commit when a
  staged file differs from its working copy after formatting, including partial commits it used to accept; a kept
  hand-edited hook doesn't get this until `pre-commit` is deleted from the hooks directory (`.git/hooks` in a normal
  checkout, the main repository's in a linked worktree) and `installGitHooks` installs the bundled hook (a project's
  own `scripts/git-hooks/pre-commit` is installed instead when present). A project hook a 0.6.x version installed can
  be kept the same way once `scripts/git-hooks/pre-commit` has changed (see the decision order under Changed).
- `installGitHooks` is no longer a `Copy` task: `tasks.named<Copy>("installGitHooks")` fails its type check and
  `withType<Copy>()` no longer matches it. Untyped `tasks.named("installGitHooks")` still works for general task
  settings.
- Upgraded tools can report new findings or format differently: Checkstyle `14.4.0`, Error Prone `2.52.0` (and its
  Gradle plugin `5.2.0`), Spotless `8.11.0`, and PIT `1.30.2`, whose mutation results can change against a
  `pitest` threshold.

### Changed
- The bundled pre-commit hook could commit unformatted code: it formatted and checked the working copy, but Git
  committed the staged bytes. It now refuses the commit when a staged file differs from its working copy after
  formatting, listing the files, and never restages anything. Committing part of a file's changes is refused too while
  the rest is unstaged (stash it, or `--no-verify`). Existing installs pick it up as described for `installGitHooks`.
- `jacocoTestCoverageVerification` now also runs without execution data when its class directories
  (`additionalClassDirs` included) contain loose `.class` files; JARs given as class input don't count for this.
  JaCoCo skipped it when there was no execution data, so a project with classes and no tests passed `check` without
  its coverage being checked; it now fails at 0 % coverage. To keep such a project passing, add tests, lower its
  minimum to `0` (see "Override patterns" in `docs/reference.md`), or set `enabled = false` on the
  `jacocoTestCoverageVerification` task. Classes with no measurable instructions (interfaces with only abstract
  methods, for example) have nothing to measure and pass.
  With execution data it runs as before; without it, projects without loose classes still skip it, and so do other
  `JacocoCoverageVerification` tasks. The conventions replace the
  task's run condition, so a condition another plugin or the build put on it earlier no longer applies; one added
  after the conventions still does.
- The bundled Checkstyle rule against `com.fasterxml.jackson.core` and `com.fasterxml.jackson.databind` imports
  matched nothing: its pattern had doubled backslashes. It is now an import-aware `IllegalImport` check (id
  `jacksonTwoImport`) that flags ordinary and static imports of them, indented or split over lines included
  (`com.fasterxml.jackson.annotation` stays allowed). Builds that passed with such imports fail `checkstyleMain` or
  `checkstyleTest` until they move to `tools.jackson.*`, or suppress the rule (see "Checkstyle and formatting" in
  `docs/reference.md`).
- The plugin no longer declares commonmark core on consumers' Error Prone classpath next to
  `commonmark-ext-gfm-tables`. The tables extension `0.31.0` depends on core `0.31.0`, so core still resolves to
  `0.31.0` by default; the separate declaration was redundant, and this repository had already stopped mirroring it.
  Consumers that exclude the tables extension from `errorprone` now need their own core floor.
- `installGitHooks` asks Git where it runs hooks (`git rev-parse --git-common-dir --git-path hooks`) instead of reading
  `.git` itself, with `GIT_DIR`, `GIT_WORK_TREE` and `GIT_COMMON_DIR` removed from git's environment so an inherited
  value can't point the lookup at another repository. In a linked worktree it used to write the hook into the
  worktree's private git directory, where Git never runs it; now it goes to the main repository's hooks directory,
  which all linked worktrees share. When
  `core.hooksPath` is set (in the repository or globally, even to an empty value) it now installs nothing and leaves
  those hooks alone. It needs `git` on the `PATH` when the project has a `.git`; if git can't run or the lookup fails,
  it warns and skips instead of falling back to `.git/hooks`. The record of what it installed lives next to the hook.
- `installGitHooks` (which `build` runs) no longer overwrites a pre-commit hook it didn't install: a hook from another
  tool, a hand-written one, a symbolic link, or an installed hook edited locally is kept, with a warning. It records
  the SHA-256 of what it installs next to the hook (`pre-commit.java-conventions.sha256`) and decides by the hook's
  bytes: a hook identical to the one it would install is adopted; otherwise one that matches its record is updated;
  while there is no record, the exact bytes of any previously bundled hook are adopted and updated. Anything else is
  kept with the warning, so a project hook a 0.6.x version installed from `scripts/git-hooks/pre-commit` can be kept
  once that file has changed: there is no record for it, and it's updated only if its bytes are a previously bundled
  hook's (delete `pre-commit` from the hooks directory and run `installGitHooks` once to take the
  current hook). An installed hook that isn't executable is made executable, and nothing is written through a hook or
  record that is a symbolic link or not a regular file.
- The reusable publishing workflow validates the publication version against the dispatched ref in the upload job too,
  reading the ref from the workflow context, with the same rule as the build job.
- Upgraded the tools injected into consumer builds: Checkstyle from `14.3.0` to `14.4.0`, Error Prone
  (`error_prone_core` and `error_prone_annotations`) from `2.51.0` to `2.52.0`, PIT from `1.30.1` to `1.30.2`, and
  the Gradle plugins Spotless from `8.10.4` to `8.11.0` and Error Prone from `5.1.1` to `5.2.0`. Builds that passed on
  0.6.5 may get new Checkstyle or Error Prone findings, or different mutation results.

### Fixed
- The check that this repository mirrors what the plugin injects into consumers compared version strings only, so a
  removed module sharing another's version (or still pulled transitively) went unnoticed. `checkConventionMirrors` is
  replaced by `ConventionMirrorsTest`, which takes the consumer configurations from a real consumer build (so a removed
  mirror fails too) and compares coordinates one configuration at a time. The test dependencies' mirror is split into
  `conventionTestImplementation` and `conventionTestRuntimeOnly`, since those two configurations declare different
  modules.
- A blank `GITHUB_TOKEN`, `GITHUB_ACTOR` or `GITHUB_REPOSITORY_OWNER` (for example a secret a workflow run can't read)
  failed the build while the publishing conventions were configured, with a message about `gpr.key`, `gpr.user` or
  the owner property. They now count as unset, so the next source is used. A blank `JAVA_CONVENTIONS_*` variable that
  is the value used still fails; for a string setting the message now names the variable, while a boolean one still
  names the Gradle property.
- In a multi-project build, a subproject could take its parent's inferred `leanish.conventions.basePackage` (extra
  properties are inherited) instead of inferring its own, so NullAway and PIT covered the parent's package there. Each
  project now infers its own; the inferred value is still stored in the project's extra properties, and values
  configured in a parent still apply to subprojects.
- `setupProject` always printed "Git hooks installed in .git/hooks/", even when `installGitHooks` installed nothing
  or installed elsewhere. It no longer prints it. `installGitHooks` logs where it installed or updated the hook, and
  warns when it kept a hook it can't manage; expected skips, such as a set `core.hooksPath`, show with `--info`.
- The GitHub owner fallback from `group` (for example `io.github.acme` → `acme`) only worked when `group` was set
  before the plugin was applied. With the usual `plugins { … }` followed by `group = "io.github.acme"`, the POM got no
  GitHub URL, owner-inferred developer or SCM, and no `GitHubPackages` repository was added. When no owner is known at application,
  those owner-dependent parts are now added after the project is evaluated; an owner from a property or the
  environment is still applied immediately, and `mavenJava` is still created immediately. Such builds now get the
  `GitHubPackages` repository (GitHub Packages publishing is on by default), so a plain `publish` also attempts to
  publish there, which needs credentials; set `leanish.conventions.publishing.githubPackages.enabled=false` or run a
  repository-specific task to publish elsewhere only.

### Documentation
- The README says that Checkstyle override files come from the root project only, how to use a JDK 21 toolchain (lower
  `options.release` with it), and what an aggregator root without Java sources needs.
- The reusable publishing workflow's comment and the README say that build code in its `prepare` job can use that
  job's read token.

### Build and verification
- `test` declares `.github/workflows` as an input, so a workflow change runs the publishing workflow's ref guard test
  again instead of leaving `test` up to date.
- The dependency graph's submit job skips pull requests from forks, whose token can't submit, instead of failing them.
- Upgraded the Gradle wrapper from `9.8.2` to `9.9.1`.
- The workflows use `gradle/actions` `v6.4.1`, which fixes
  [GHSA-chpw-2mqm-95cc](https://github.com/gradle/actions/security/advisories/GHSA-chpw-2mqm-95cc): the dependency
  graph's submit job, which holds a write token, trusted the graph file handed over by the job that runs the build.
- Simplified the plugin's own build and workflows without changing their build, test or publishing results: one
  `setup-java` step per job, one JaCoCo class-directory setting for the report and the verification, and no Java
  toolchain block or `JavaExec` launcher setting that had no effect (the Kotlin toolchain `17` already set the Java
  toolchain, and there are no `JavaExec` tasks). The publishing workflow no longer writes the hand-over's artifact id
  to the run summary.

## 0.6.5

### Changed
- Upgraded Error Prone from `2.50.0` to `2.51.0` in consumer builds (`error_prone_core`, and the
  `error_prone_annotations` the conventions put on `compileOnly`). `CompareToZero` is now an error, and it also flags
  unary negation, non-relational operations and `switch` on `compareTo`/`compare` results, so builds that passed on
  0.6.4 may need `Integer.signum(...)` there. `IfChainToSwitch` is now on as a warning.

### Fixed
- Raised the Guava version floor on consumer Checkstyle and Error Prone classpaths from `33.7.2-jre` to `33.8.0-jre`,
  which fixes hash flooding in `HashBiMap` and `LinkedHashMultimap` (`GHSA-v5x9-67m3-7m56`); it brings
  `error_prone_annotations` `2.52.0` into those classpaths. The gate's exception for that advisory is gone. Both were
  taken before the 7-day release-age wait ended, by the maintainer's decision, trusting Guava's maintainers.
- Added a commonmark `0.31.0` version floor (`commonmark` and `commonmark-ext-gfm-tables`) to consumer Error Prone
  classpaths. Error Prone `2.51.0` brings commonmark `0.29.0` through google-java-format `1.37.0`, which parses
  Markdown javadoc with it; `0.29.0` has seven denial-of-service advisories in commonmark-java's repository (for
  example `GHSA-mg3c-47fx-jhgf` and `GHSA-cx98-gqcg-rp8q`), fixed by `0.31.0`.

## 0.6.4

### Changed
- Upgraded JaCoCo from `0.8.15` to `0.8.16` in the plugin build and consumer builds, and the consumer defaults of
  NullAway from `0.14.2` to `0.14.3` and PIT from `1.30.0` to `1.30.1`. Error Prone stays at `2.50.0`: `2.51.0` brings
  commonmark `0.29.0` (through google-java-format `1.37.0`), which has open denial-of-service advisories in
  commonmark-java's repository, fixed only in `0.30.0`/`0.31.0`.
- NullAway `0.14.3` fixes bugs that can report new nullability errors, even outside JSpecify mode, and the conventions
  run NullAway as an error, so builds that passed on 0.6.3 may need nullability fixes.
- Upgraded the Gradle wrapper from `9.8.1` to `9.8.2`.

### Build and verification
- Checkouts no longer persist the job token, actions are pinned by commit SHA (setup-java moved to `v6.1.0`), and only
  the publishing job gets `packages: write`.
- Pinned the supply-chain gate to `leanish/leanish-development` `v0.10.1`. The gate trusts GitHub's and AWS's actions,
  and Guava's hash-flooding advisory (`GHSA-v5x9-67m3-7m56`) is excepted until 2026-11-16: its fix, Guava
  `33.8.0-jre` (2026-11-02), is still inside the 7-day release-age wait, so the `33.7.2-jre` floor stays for now.
- The "Publishing GitHub Packages" workflow no longer runs Gradle with the write token. It calls the new reusable
  `publishing-github-packages.yml`, which other repositories can call too: a `prepare` job builds and stages the
  publications with read-only access, and a `publish` job (no checkout, no Gradle) uploads exactly the expected
  artifacts and checksums, refusing to replace a published file with other bytes or an older SNAPSHOT build over a
  newer one. Releases are dispatched from their `vX.Y.Z` tag, which must match the build's version. Publishing to the
  Gradle Plugin Portal is unchanged.

## 0.6.3

### Changed
- Spotless now orders imports like the bundled Checkstyle `ImportOrder` rule (static imports, then `java`, `javax`,
  `org`, `com` and everything else), so `spotlessApply` and the pre-commit hook fix import order instead of leaving it to
  the IDE. Projects with their own `config/checkstyle/checkstyle.xml` get no import-order step. Existing files with a
  different order now fail `spotlessCheck` until `spotlessApply` runs once.
- Upgraded Spotless from `8.10.3` to `8.10.4` in the plugin build and consumer builds.
- Upgraded the Gradle wrapper from `9.8.0` to `9.8.1` and pinned the distribution SHA-256 checksum.
- Explicitly pinned the Kotlin DSL plugin to `6.7.13`, replacing the version bundled with Gradle.
- Centralized applied plugin and consumer-injected dependency versions in `gradle/libs.versions.toml`, with generated
  constants and checks that keep the catalog and consumer conventions aligned.
- Kept the generic `mutation-testing` tag in publication metadata and removed the separate `pitest` tag.

### Fixed
- Added a Guava `33.7.2-jre` version floor to consumer Checkstyle and Error Prone classpaths for `CVE-2026-102554`.
  Consumer overrides of Checkstyle's `toolVersion` remain supported.

### Build and verification
- Added real consumer builds that exercise compilation with Error Prone, NullAway and Lombok, Checkstyle, Spotless,
  tests, JaCoCo verification and published JAR variants, including expected failures for invalid code and low coverage.
- Added resolvable configurations mirroring consumer-injected dependencies so the repository's supply-chain gate scans
  those versions too, and wired mirror completeness checks into `check`.
- Adopted the supply-chain gate, replacing Dependabot version updates and dependency-review enforcement; pinned the
  gate to `leanish/leanish-development` `v0.6.0`, updated dependency submission to `v6.4.0`, and moved CI to Ubuntu 26.04.

## 0.6.2

### Added
- Declares configuration cache support on the Gradle Plugin Portal (isolated projects are not declared).

### Documentation
- Documented the Gradle deprecation warning that gradle-pitest-plugin `1.19.0` triggers (`Configuration.setVisible`): it is
  non-fatal under the default warning mode (`--warning-mode fail` fails the build) and fixed upstream, pending a plugin release.

## 0.6.1

### Added
- Added `leanish.conventions.pitest.enabled` (and `JAVA_CONVENTIONS_PITEST_ENABLED`), `true` by default; `false` skips
  applying and configuring PIT.

### Changed
- PIT now defaults to a `95` mutation threshold, so `./gradlew pitest` fails below 95 % unless the project overrides
  `mutationThreshold` (`0` reports without failing). `pitest` is still not part of `check`.

## 0.6.0

### Added
- Applies `info.solidsoft.pitest` `1.19.0` and configures PIT `1.30.0` mutation testing with the JUnit 5 plugin `1.2.3`:
  `targetClasses` and `targetTests` from the resolved `leanish.conventions.basePackage`, `-DexcludeTags` as excluded groups,
  one thread per available processor, and non-timestamped HTML and XML reports.
  `pitest` is not part of `check` and has no default mutation threshold.

### Changed
- Upgraded the Gradle wrapper from `9.5.1` to `9.8.0`.
- Upgraded plugin build dependencies:
  - `com.gradle.plugin-publish` from `2.1.1` to `2.2.1`
  - `com.diffplug.spotless` from `8.6.0` to `8.10.3`
  - `net.ltgt.gradle:gradle-errorprone-plugin` from `5.1.0` to `5.1.1`
- Upgraded GitHub Actions setup from `actions/checkout@v6` to `actions/checkout@v7`
  and from `actions/setup-java@v5` to `actions/setup-java@v6`.
- Upgraded Checkstyle from `13.5.0` to `14.3.0`. It still needs a JDK 21+ toolchain, but it reports some
  violations earlier versions missed (for example, `InnerTypeLast` inside enums), and custom configurations written
  for 13.x may need adjusting; `checkstyle { toolVersion = "13.5.0" }` keeps the previous version.
- Upgraded JaCoCo from `0.8.14` to `0.8.15`.
- Upgraded consumer-injected dependencies:
  - `org.jspecify:jspecify` from `1.0.0` to `1.0.1`
  - `org.projectlombok:lombok` from `1.18.46` to `1.18.48` (no longer ships the long-deprecated
    `lombok.experimental.Wither` and `lombok.Delegate`, and renames the `@SuperBuilder` configuration keys)
  - `org.junit.jupiter:junit-jupiter` from `6.1.0` to `6.1.3`
  - `org.junit.platform:junit-platform-launcher` from `6.1.0` to `6.1.3`
  - `com.google.errorprone:error_prone_annotations` from `2.49.0` to `2.50.0`
  - `com.google.errorprone:error_prone_core` from `2.49.0` to `2.50.0`
  - `com.uber.nullaway:nullaway` from `0.13.4` to `0.14.2` (removes the `LegacyAnnotationLocations` flag,
    so type-use annotations must be placed correctly, and reports some new diagnostics)

## 0.5.5

### Changed
- Upgraded the Gradle wrapper from `9.4.1` to `9.5.1`.
- Upgraded Spotless from `8.4.0` to `8.6.0`.
- Upgraded Checkstyle from `13.4.0` to `13.5.0`.
- Upgraded consumer-injected dependencies:
  - `org.projectlombok:lombok` from `1.18.44` to `1.18.46`
  - `org.junit.jupiter:junit-jupiter` from `6.0.3` to `6.1.0`
  - `org.junit.platform:junit-platform-launcher` from `6.0.3` to `6.1.0`
  - `com.uber.nullaway:nullaway` from `0.13.3` to `0.13.4`
- Simplified internal helper wiring for bundled resources, Git hooks, and convention providers.

## 0.5.4

### Changed
- Prepared the `0.5.4` release after `0.5.3`.
- Upgraded the Gradle wrapper from `9.4.0` to `9.4.1`.
- Upgraded plugin build dependencies:
  - `com.gradle.plugin-publish` from `2.1.0` to `2.1.1`
  - `com.diffplug.spotless` from `8.3.0` to `8.4.0`
- Upgraded GitHub Actions Gradle setup from `gradle/actions/setup-gradle@v5` to `gradle/actions/setup-gradle@v6`.
- Upgraded Checkstyle from `13.3.0` to `13.4.0`.
- Upgraded consumer-injected dependencies:
  - `org.projectlombok:lombok` from `1.18.42` to `1.18.44`
  - `com.google.errorprone:error_prone_annotations` from `2.48.0` to `2.49.0`
  - `com.google.errorprone:error_prone_core` from `2.48.0` to `2.49.0`
  - `com.uber.nullaway:nullaway` from `0.13.1` to `0.13.3`

## 0.5.3

### Changed
- Upgraded the Gradle wrapper from `9.3.1` to `9.4.0`.

### Fixed
- Fixed plugin validation failure on Gradle `9.4.0` by making the generated Checkstyle config task explicitly cacheable.
- Added a regression test that applies the plugin to a consumer project and runs `checkstyleMain` on the current Gradle baseline.

## 0.5.2

### Added
- Added `org.projectlombok:lombok:1.18.42` to consumer `testCompileOnly` dependencies,
  aligning test compile classpath behavior with existing Lombok test annotation processing.

### Changed
- Upgraded Spotless from `8.2.1` to `8.3.0`.

## 0.5.1

### Changed
- Renamed plugin-project runtime override property from `javaConventions.testRuntimeJdkVersion`
  to `javaConventions.runtimeJdkVersion` in build logic, legacy JDK workflow, and maintainer docs.

## 0.5.0

### Changed
- Lowered plugin JAR bytecode target from JVM 21 to JVM 17;
  the plugin can now be loaded by Gradle running on JDK 17+.
- Added fail-fast validation that rejects consumer Java toolchains below JDK 21 with a clear error message.
- Upgraded Checkstyle from `12.1.2` to `13.3.0`. Consumers with a custom
  `config/checkstyle/checkstyle.xml` should verify compatibility.
- Upgraded plugin build dependency:
  - `net.ltgt.gradle:gradle-errorprone-plugin` from `5.0.0` to `5.1.0`
- Upgraded consumer-injected annotation dependencies:
  - `org.jetbrains:annotations` from `26.0.2-1` to `26.1.0`
  - `com.google.errorprone:error_prone_annotations` from `2.47.0` to `2.48.0`
  - `com.google.errorprone:error_prone_core` from `2.47.0` to `2.48.0`

## 0.4.0

### Added
- Optional `mavenLocal()` dependency repository toggle (disabled by default):
  - `leanish.conventions.repositories.mavenLocal.enabled`
  - `JAVA_CONVENTIONS_MAVEN_LOCAL_ENABLED`
- Fine-grained publishing toggle for GitHub Packages:
  - `leanish.conventions.publishing.githubPackages.enabled`
  - `JAVA_CONVENTIONS_PUBLISHING_GITHUB_PACKAGES_ENABLED`
- Exposed `io.github.leanish.gradleconventions.ConventionProperties` for wrapper plugins so shared property/env names can be imported instead of duplicated.
- Explicit fail-fast validation when a repository named `GitHubPackages` already exists but is not a Maven repository.

### Changed
- Publishing conventions no longer auto-add `mavenLocal()` as a publishing repository.
- GitHub Packages publishing is now independently toggled from overall publishing conventions.

## 0.3.1

### Changed
- Upgraded consumer-injected test dependencies:
  - `org.junit.jupiter:junit-jupiter` from `6.0.2` to `6.0.3`
  - `org.junit.platform:junit-platform-launcher` from `6.0.2` to `6.0.3`

## 0.3.0

### Breaking changes
- Renamed plugin id from `io.github.leanish.gradle-conventions` to `io.github.leanish.java-conventions`.
- Renamed project/repository from `gradle-conventions` to `java-conventions`.
- Removed compatibility alias; consumers must use the new plugin id.

### Added
- Publishing conventions:
  - automatic `maven-publish` setup (toggleable via `leanish.conventions.publishing.enabled` /
    `JAVA_CONVENTIONS_PUBLISHING_ENABLED`)
  - `mavenJava` publication defaults
  - POM license metadata (MIT)
- Generic publishing metadata resolution:
  - owner resolution via `GITHUB_REPOSITORY_OWNER`, `JAVA_CONVENTIONS_PUBLISHING_GITHUB_OWNER`,
    `leanish.conventions.publishing.githubOwner`, or `group` (`io.github.<owner>`)
  - developer id/name/url can be configured independently and are inferred from owner when missing
- Configurable repositories:
  - `mavenCentral()` can now be disabled via
    `leanish.conventions.repositories.mavenCentral.enabled` /
    `JAVA_CONVENTIONS_MAVEN_CENTRAL_ENABLED`
- NullAway base package behavior:
  - `leanish.conventions.basePackage` / `JAVA_CONVENTIONS_BASE_PACKAGE` is optional
  - when missing, base package(s) are inferred from `src/main/java` package declarations and logged
- Spotless license header support:
  - applies `LICENSE_HEADER` automatically when present
- Java artifact conventions:
  - enables `withSourcesJar()` and `withJavadocJar()`
- Test dependency conventions:
  - adds `org.junit.jupiter:junit-jupiter:6.0.2`
  - adds `org.assertj:assertj-core:3.27.7`
  - keeps JUnit Platform launcher (`org.junit.platform:junit-platform-launcher:6.0.2`) as `testRuntimeOnly`
- Plugin self-publishing support to GitHub Packages (`leanish/java-conventions`).

### Changed
- Upgraded Error Prone Gradle plugin to `5.0.0`.
- Upgraded Error Prone core/annotations to `2.47.0`.
- Refactored conventions logic into focused support classes:
  - `ConventionProperties`
  - `JavaConventionsProviders`
  - `PropertyParser`
  - `BasePackageDetector`
  - `GithubOwnerResolver`
- Replaced script-closure Checkstyle file generation with typed task:
  - `WriteCheckstyleConfigTask`

### Fixed
- Checkstyle conventions now respect consumer project files when provided:
  - `config/checkstyle/checkstyle.xml`
  - `config/checkstyle/suppressions.xml`
- Improved root git hook installation to support `.git` pointer/worktree setups.
- Expanded configuration-cache compatibility coverage and improved CI stability.
- Increased and enforced plugin test coverage with JaCoCo instruction checks.
