# Known limitations

Limitations known at each release, with their effect and what avoids them. Newer releases first. How each release was
reviewed is in [validation.md](validation.md).

## 0.8.0

Found by the 0.8.0 release reviews and accepted.

- **Guava with an older tool.** A build that sets an older Checkstyle or Error Prone can get a Guava affected by
  `CVE-2026-102554` and `GHSA-v5x9-67m3-7m56`. Use the plugin's versions, or add your own floor.
- **A task's own `configDirectory`.** With the bundled rules, a `suppressions.xml` in that folder is used instead of the
  root project's `config/checkstyle/suppressions.xml`, so it can turn rules off. Leave the folder unset to keep the root's.
- **An installed hook keeps its permissions.** If its owner's account can run it and another account using the same checkout
  can't, Git skips it for that one, with a warning. Run `chmod 755` on it.
- **This repository's tests** don't check the Guava that Checkstyle and Error Prone resolve, turning the hook off, or a
  launcher set with `convention(...)`. The first two were tried by hand.
  Tests added after 0.8.0 cover the Guava and the launcher.

## 0.7.3

Limitations and compatibility changes found by the 0.7.3 release reviews and accepted.

- **Spotless and `clean` in the same command.** The random failure fixed in 0.7.3 can still happen in projects that use
  Spotless without java-conventions: run `clean` in its own command first. With `--configure-on-demand`, the ordering can
  miss a `clean` in a project configured later: leave that option off.
- **A circular dependency.** If, in a project that uses Spotless, a fixed order, such as `mustRunAfter`, puts `clean` after
  the Spotless tasks of another project with this plugin, the build now fails when both run in the same command. Remove
  that rule.
- **The `installGitHooks` description** says it keeps a hook it didn't install or that was edited. It can still take over
  an identical one, or replace an old bundled one. "Git hook" in the reference has the details.
- **This repository's tests.** The Spotless ordering test covers check and diagnose. `spotlessApply`, a project with Spotless
  alone and the circular dependency were only tried by hand. The two test gaps listed under 0.7.2 remain.

## 0.7.2

Found by the 0.7.2 release reviews and accepted.

- **`./gradlew clean check` in a build with several projects** can fail at random with `NoClassDefFoundError` in a
  Spotless task, when projects build in parallel. One project's `clean` closes class loaders that another's formatting
  is using. 0.7.1 has it too. Run `clean` in its own command first.
- **Error Prone warnings in generated code** are off only in code marked with a `@Generated` annotation it recognizes.
  Code without one can still get warnings. The reference says it too broadly.
- **The bundled Git hook** checks only the `main` and `test` source sets with Checkstyle. `check` covers the others.
- **This repository's tests.** The documented-version test checks only plugin declarations with a literal version. The
  test that reuses the configuration cache checks the POM, but not the `GitHubPackages` URL.

## 0.7.1

Found by the 0.7.1 release reviews and accepted. The first three come from the upgraded tools and reach only builds that
go beyond the conventions' own configuration.

- **The order of Error Prone's blanket flags.** Error Prone 2.54.0 applies severity flags in command-line order. If
  `-XepAllErrorsAsWarnings` comes before `-XepDisableAllWarnings`, what was reported as a warning can disappear, and a
  build that relies on `-Werror` can pass. Combining the `allErrorsAsWarnings` property with a raw
  `-XepDisableAllWarnings` argument does the same. With both as Gradle properties, or with `-XepAllErrorsAsWarnings`
  last, the result is as before. `-XepDisableAllChecks` with `-XepAllDisabledChecksAsWarnings` changes too, but visibly.
- **Custom Error Prone checkers.** `ErrorProneOptions` lost six public methods, such as `getSeverityMap()` and
  `isDisableAllChecks()`. Code compiled against them fails when it calls them.
- **PIT under a long temporary directory.** PIT 1.31.0 opens a Unix socket under `java.io.tmpdir` and stops with "Unix
  domain path too long" when that path is too long. A shorter one for the JVM that starts PIT avoids it.
- **This repository's tests** still inherit `GIT_CONFIG_COUNT` with its keys and values, which can set `core.hooksPath`,
  and `GIT_NAMESPACE`, for which no effect was found.
- **Not covered by a test:** the repository in the plugin's POMs, which was checked in the generated files, and the
  removal of the six git variables from the test workers.

## 0.7.0

Found by the 0.7.0 release reviews and accepted. Each needs an uncommon setup, or affects only this repository's own
tests. The defects and doc gaps are candidates for 0.7.1. Deliberate behaviors are listed too, so upgraders know them.

### Consumer builds

- **Late `group` and owner-dependent publishing.** These cases apply when the GitHub owner comes from a `group` set
  after the `plugins { … }` block:
  - The POM URL or SCM properties are configured after evaluation. If the build already finalized them
    (`finalizeValue()`, `disallowChanges()`), configuration fails.
  - An existing non-Maven repository named `GitHubPackages` collides with the one the conventions add.
  - A blank `gpr.user` or `gpr.key` placeholder fails configuration, even for `help` or a repository-specific task.

  Each case needs consumer configuration beyond the late `group`. An owner known when the plugin is applied (the
  owner property or environment variable, or `group` set before `plugins { … }`) avoids only the first.
  `leanish.conventions.publishing.githubPackages.enabled=false` avoids only the repository collision and the
  credentials lookup. Removing the blank placeholder avoids the third. Applying `maven-publish` only after
  evaluation, with publishing conventions on, is unverified.
- **Per-project base package inference can narrow NullAway and PIT.** These cases are covered by inference from
  `src/main/java` alone; setting `leanish.conventions.basePackage` explicitly covers every package:
  - A subproject that took its parent's inferred package now infers its own from its `src/main/java`. If it has more
    packages in another source directory, they are left out.
  - The detector can take a `package` line from a block comment before the real declaration. This is a pre-existing
    parser problem, which now reaches more subprojects.
  - A parent that assigns exactly its own inferred value in a build script is still treated as inferred.
- **Coverage verification's run condition.** The conventions replace the condition of `jacocoTestCoverageVerification`:
  - A condition another plugin or the build put on it before the conventions applied is dropped. A condition added
    after them still applies.
  - Without execution data, a JAR given as class input doesn't make it run, as in 0.6.5.
  - With tests skipped, execution data left by an earlier run can still be verified (pre-existing).
- **The Jackson import rule** covers ordinary and static imports of `com.fasterxml.jackson.core` and
  `com.fasterxml.jackson.databind`, not `import module` declarations.
- **Checkstyle files from the root project:** only `checkstyle.xml` and `suppressions.xml` are materialized. Any other
  file they reference relative to `${config_loc}` must be provided separately (pre-existing).

### Git hook installation

- **Installing from linked worktrees at the same time.** If two linked worktrees with different hook sources install
  at the same instant, the hook and its record can end up disagreeing. The next install then keeps the hook with a
  warning if its bytes differ from that worktree's source, and takes it as its own if they match. A record the
  installer can't write fails `build`. When the hook's bytes differ from the source, the installer reads the record to
  decide ownership, and a record with invalid UTF-8 then fails it instead of keeping the hook.
- **Identical hooks that aren't executable.** On POSIX filesystems, an install makes such a hook `0755`. That can reset a
  deliberate mode, or fail in a shared checkout where another user owns the hook. Up to 0.7.3 this happened to every
  identical hook, on every install.
- **A hooks directory that resolves outside the repository's git directory** (for example through a symbolic link)
  is skipped with a warning. This is deliberate, but the README doesn't mention it.
- **A directory at `scripts/git-hooks/pre-commit`** fails `build` instead of being ignored.
- **`GIT_CONFIG` pointing at another file.** The `core.hooksPath` check then reads a different config than Git uses to
  find hooks. If the configured hooks directory is inside the repository's git directory, the hook is installed there.
- **The bundled hook's comparison.** It compares the staged files with the working copy, not the whole staged tree.
  Its working-tree checks were already limited this way before 0.7.0. The new comparison also has gaps:
  - it skips staged deletions;
  - `GIT_LITERAL_PATHSPECS=1` makes it miss changed paths;
  - if creating one of its temporary files fails, the earlier ones are left behind.

### This repository's own build and tests

- Git test fixtures inherit `GIT_DIR`, `GIT_WORK_TREE`, `GIT_COMMON_DIR` and `GIT_INDEX_FILE`. Running the tests with
  those variables exported can point fixture commands at another repository. Fixed in 0.7.1.
- A git shim that forwards through `PATH` can make the pre-commit failure-injection test hang. This was seen once
  while preparing 0.7.0 and not reproduced since.
- `./gradlew check -x test` no longer runs the mirror comparison, which is now a test.
- The two historical-hook fixtures depend on LF line endings, and no Git attribute pins them. A CRLF checkout fails
  the upgrade test.
- The publishing ref-guard test checks that two identical guard blocks exist, not which job each sits in. Both
  placements were checked by hand for 0.7.0.
- Not yet verified:
  - configuration-cache reuse of the mirror writer;
  - a real git launch failure reaching the "git can't run" branch;
  - a consumer build on a JDK 21 toolchain;
  - the `jacksonTwoImport` suppression in a root `suppressions.xml`.
- This repository's own GitHub Packages publishing block still lets a blank environment credential take precedence
  over `gpr.*` (pre-existing; consumers get the blank-as-unset behavior).
