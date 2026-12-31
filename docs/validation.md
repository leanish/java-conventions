# Release validation

One section per release: its candidates, what each reviewer added, the rough cost per model, and the evidence of the
real runs. Known limitations are in [coverage-gaps.md](coverage-gaps.md).

## 0.8.0 (2026-12-31)

Released from `v0.8.0-rc.1` (ef11589) as `v0.8.0` (79e54a4), compared with the deployed `v0.7.3`. Published to the
Gradle Plugin Portal and, from the tag, to GitHub Packages.

### Candidates

One, **rc.1** (ef11589). It has the Guava floor's removal (#182), five fixes from a quality review of the whole project
(#184 to #188), and what the release reviews corrected (#189 to #194). Seven commits were reviewed before it was tagged.
After #191, only texts, tests and one code comment changed: the plugin's JAR is the same.

### Reviews per commit

Every commit had three Haiku reviewers and an unprimed Sol. Astra joined, in Sol's thread, from the third one on, except on
58855ae. These are the blockers that stood:

- **d581eaf.** Sol: the upgrade note could make a passing `check` look like proof that no rule was lost. Fixed in #189.
- **0ced7c6.** Sol: a Checkstyle file that doesn't exist now fails the build. Announced in #190.
- **59ee306.** Astra: `configDirectory`, set before the plugin configures Checkstyle, was still replaced. Fixed in code in
  #191, along with the hook's unreadable record.
- **c4ae932.** Astra: `config` takes effect too, and the note didn't name it. Fixed in #192. That PR was merged with an
  objection of Astra's unread, because the command that printed its reply cut the first lines. The next review raised it again.
- **c4a40ac.** Astra: the same goes for rules and launchers set on the tasks before the plugin. Reproduced with tests that
  fail on 0.7.3, and announced in general terms in #193.
- **58855ae.** Sol: on a task, `configDirectory` doesn't choose the rules, as #193 said. Fixed in #194.
- **ef11589.** None. Astra approved the candidate.

Every Sol first held its commit for other points too, and withdrew them: mainly the missing Guava floor with an older tool,
the rules and launchers that now take effect, and a hook that keeps the permissions its owner gave it. The CHANGELOG
announces the three.

### Rough cost

- Haiku: about 900K tokens (three reviewers, seven commits, and two of the fixes).
- Sol and Astra, medium effort: about 10M input tokens in seven threads, more than 90% of them cached.

### Real runs

- `./gradlew check` on every reviewed commit and on the release PR, 213 tests at the end, none skipped, and the full CI on
  each, with the tests on JDK 17 and 21 too.
- `clean build` of three adopters on rc.1, from Maven local: 464, 261 and 360 tests, none skipped. The last one also passed
  its mutation tests, and its tests with Gradle on JDK 17.
- A new repository on rc.1: `build` installed the hook, which let a good commit through and stopped one with a star import.
  With a read-only hooks folder, `build` passed.
- The eight tests of Checkstyle rules and launchers that a build sets, against 0.7.3's code: all fail there.
- One adopter's `clean check` with exactly 0.8.0, before publishing from Maven local and after it from the Portal. The
  Portal's JAR is the one tested.
- The "Publishing GitHub Packages" run from `v0.8.0` (Actions run 53040564042) passed on its second attempt. The first
  uploaded the JAR and stopped because GitHub still answered 404 for it; rerunning only that job completed the version.

Not run: a toolchain with a real J9.

## 0.7.3 (2026-12-27)

Released from `v0.7.3-rc.3` (8b894d4) as `v0.7.3` (3083672), compared with the deployed `v0.7.2`. Published to the
Gradle Plugin Portal and, from the tag, to GitHub Packages.

### Candidates

- **rc.1** (130a933): #168, which makes Spotless, in the projects with this plugin, wait for any scheduled `clean` of the
  build's projects that use Spotless, plus small doc and task description corrections.
- **rc.2** (f4e251b): rc.1 plus #176, which warns about the circular dependency that the new ordering can cause and
  corrects the advice for `--configure-on-demand`.
- **rc.3** (8b894d4): rc.2 plus #177, which widens that warning to any fixed order, such as `mustRunAfter` or
  `finalizedBy`.

The code is the same in the three.

### Reviews per candidate

Astra wasn't used: with the owner's OK, Sol did the last review too, in the thread of its unprimed review.

- **rc.1.** Three Haiku reviewers: no blocker. Sol, unprimed: the CHANGELOG didn't warn about the circular dependency,
  and with `--configure-on-demand` running `clean` first isn't enough when another task brings it back. Fixed in #176.
- **rc.2.** Haiku: no blocker. Sol, unprimed: the warning named `dependsOn` and missed `mustRunAfter` and `finalizedBy`.
  Fixed in #177. It also reported that checking one project now configures another's `clean`, and withdrew it: 0.7.2
  does it too.
- **rc.3.** Haiku: no blocker; two reviewers expected a passing test to fail. Sol, unprimed, reported that same
  `clean` point again and withdrew it on seeing the 0.7.2 output. It approved the release once an
  adopter passed `clean check` with exactly 0.7.3, from Maven local, and two release texts were corrected.

### Rough cost

- Haiku: about 360K tokens (three reviewers, three candidates).
- Sol, medium effort: about 10M input tokens in four threads, mostly cached.

### Real runs

- `./gradlew check` on every candidate and on the release PR, 195 tests, none skipped, and the full CI on each.
- `clean check` in one command in three adopters on rc.3, from Maven local: 467, 261 and 360 tests, none skipped. Each
  of their POMs names one license and the right repository.
- The failure itself, in an adopter with four modules: 30 runs per version of
  `clean check -x test -x jacocoTestCoverageVerification`. With 0.7.2, 28 failed with `NoClassDefFoundError`; with
  rc.1, whose code is the released one, none.
- Two-project builds with `clean` ordered after another project's Spotless check, with `dependsOn`, `mustRunAfter` and
  `finalizedBy`: all pass with 0.7.2 and fail with the candidate, as the CHANGELOG warns.
- `clean check` in that adopter with exactly 0.7.3, before publishing from Maven local and after it from the Portal. The Portal's JAR is the one tested.
- The "Publishing GitHub Packages" run from `v0.7.3` (Actions run 52085650008) passed all its jobs.

## 0.7.2 (2026-12-24)

Released from `v0.7.2-rc.4` (fd2c566) as `v0.7.2` (dc6d1c1), compared with the deployed `v0.7.1`. Published to the
Gradle Plugin Portal and, from the tag, to GitHub Packages.

### Candidates

- **rc.1** (93a7b81): the POM no longer names the MIT license by default, plus shorter docs.
- **rc.2** (6508ccb): rc.1 plus #166, which narrows three promises the shorter docs made too broad.
- **rc.3** (ce57884): rc.2 plus #167, which corrects what #166 said about your own `GitHubPackages` repository.
- **rc.4** (fd2c566): rc.3 plus #158, which makes every project of a build use the root project's GitHub repository.

### Reviews per candidate

Astra wasn't used: with the owner's OK, Sol did the last review too, in the thread of its unprimed review.

- **rc.1.** Three Haiku reviewers: no blocker. Sol, unprimed: the docs promised too much about Error Prone, turning PIT
  off and the Git hook. Fixed in #166.
- **rc.2.** Haiku: no blocker. Sol, unprimed: the sentence #166 added about `GitHubPackages` was false in GitHub
  Actions, and two others were imprecise. Fixed in #167.
- **rc.3.** Haiku: no blocker. Sol, in both reviews: this repository's newer supply-chain gate is weaker in two cases
  (below). It agreed to keep it after seeing that the older gate had missed a real advisory here.
- **rc.4.** Haiku: no blocker; one reviewer reported a failing test that passes. Sol, unprimed: one sentence on
  generated code is too broad. It called that a blocker, then minor in the last review, which approved the release.

### The supply-chain gate

This repository's CI moved from gate v0.11.1 to v0.12.2. Nothing published by the plugin includes it. When only a
dependency's own repository publishes an advisory, the new gate warns instead of failing in two cases:

- a full scan (pushes to `main` and the daily run);
- a PR that leaves the affected version where it was, when the advisory is tagged as malware.

A PR that adds the affected version still fails. The new gate also matches advisories that name an action's
subdirectory, such as GHSA-chpw-2mqm-95cc, which v0.11.1 missed and #144 fixed by hand.

### Rough cost

- Haiku: about 640K tokens (three reviewers, four candidates).
- Sol, high effort: about 21M input tokens in four threads, mostly cached.

### Real runs

- `./gradlew check` on every candidate and on the release PR, and the full CI on rc.4 and the release PR.
- `check` in three adopters on rc.4, from Maven local: 467, 203 and 356 tests, none skipped. Each of their POMs names one
  license and the right repository.
- A small consumer without a declared license, and with Apache-2.0. The 0.7.1 POM names MIT, and both; the 0.7.2 POM
  names none, and only Apache-2.0. Repeated after publishing, with the plugin from the Portal.
- The "Publishing GitHub Packages" run from `v0.7.2` (Actions run 51685476550) passed all its jobs.

## 0.7.1 (2026-12-22)

Released from `v0.7.1-rc.1` (1a7eb6a) as `v0.7.1` (8318ee7), compared with the deployed `v0.7.0`. Published to the
Gradle Plugin Portal and, from the tag, to GitHub Packages.

### Candidates

- **rc.1** (1a7eb6a): newer injected tools and Gradle, the repository in the plugin's own POMs, and tests isolated from
  git's repository variables.

### Reviews per candidate

rc.1:

- Three Haiku reviewers (claims, checklist, gap-hunter): no blocker.
- Sol, unprimed: four findings it first marked blocking, none blocking after settling. Two are changes in the upgraded
  tools that reach only uncommon builds: the order of Error Prone's blanket flags and PIT's Unix socket. Building real
  consumers with both versions showed that the conventions' own NullAway check keeps failing builds as before. Another
  asked for the CommonMark consumer tests back, and was withdrawn: Error Prone now brings that pair of versions itself.
  The last corrected two sentences in 0.7.0's known limitations.
- Astra, last review: no blocker. It found that mixing a property with a raw argument also triggers the flag-order
  change, and that Error Prone removed public methods that custom checkers may use. Both are in the release's notes.

### Rough cost

- Haiku: about 134K tokens (three reviewers).
- Sol, high effort: about 7.3M input tokens (unprimed review and two rounds of settling), 97% cached.
- Astra, medium effort: about 3.1M input tokens, mostly cached.

### Real runs

- `./gradlew check publishToMavenLocal` on the release branch, and the full CI on the candidate and the release PR.
- `check` in four adopters on the candidate, from Maven local. Three passed as they were. The fourth needed one line
  changed for NullAway 0.14.4, which now reports unboxing a `Map.get`.
- PIT in two of them: 98% in one, and 99% or 100% in the other's modules.
- The "Publishing GitHub Packages" run from `v0.7.1` (Actions run 50994869339) passed all its jobs.
- After publishing, `clean check` in the four adopters with the plugin from the Portal, by id and version.

## 0.7.0 (2026-11-19)

Released from `v0.7.0-rc.2` (8fd0248) as `v0.7.0` (06c2534), compared with the deployed `v0.6.5`. Published to GitHub
Packages from the tag; the Gradle Plugin Portal publish is done separately by the owner.

### Candidates

- **rc.1** (19fac81): everything merged since 0.6.5, mostly fixes from a code audit, plus tool upgrades.
- **rc.2** (8fd0248): rc.1 plus #147, which fixes the blocker the last review of rc.1 found and several of the rc.1
  reviews' minor findings. The others were accepted as known limitations or deferred.

### Reviews per candidate

rc.1:

- Three Haiku reviewers (claims, checklist, gap-hunter): no blocker. They found two inaccuracies in the release text:
  the bare `-DexcludeTags` flag, and the hook path in linked worktrees. Both were fixed in rc.2. Their other findings
  were intended, already documented changes, verification gaps, and stale wording in merged PR descriptions.
- Sol, unprimed: eight findings it first marked blocking. After settling, none blocked, because each needs an
  uncommon setup or affects only this repository's own tests. Two were fixed in rc.2: the hook lookup now ignores an
  inherited `GIT_DIR`, and the tests ignore a developer's global git config. The rest became known limitations or
  accepted changes. Sol also added several minor text findings and two pre-existing limitations, and independently
  ran the publishing ref guard on all nine cases.
- Astra, last review: found the blocker everyone else missed. The new run condition of
  `jacocoTestCoverageVerification` looked only at loose classes in `classDirectories`. A build that supplied classes
  through `additionalClassDirs` (or as a JAR) therefore skipped verification even with execution data, where 0.6.5
  verified. Astra also found further minor gaps, including the `installGitHooks` task-type change and the
  interface-only coverage case.

The #147 fix PR, before merging:

- Haiku (three reviewers): a missing test for the no-data branch through `additionalClassDirs`, which was added. They
  also corrected the hook-ownership and blank-variable wording.
- Sol: confirmed the fix and asked for three wording corrections.
- The new `GIT_DIR` regression test caught a first attempt that removed variables from the exec environment in place,
  which didn't reach git.

rc.2:

- Haiku (three reviewers): no blocker and no new confirmed defect.
- Sol, unprimed in a fresh thread: three findings it first marked blocking. The Windows `setExecutable` one was
  withdrawn, since the JDK returns `true` there. The other two, test fixtures inheriting git's repository variables
  and a possible hang with a forwarding git shim, affect only this repository's own test suite and go to 0.7.1. Sol
  also found new minor limitations, listed in coverage-gaps.
- Astra, last review: no blocker. It added another way per-project base-package inference can narrow NullAway and
  PIT, and three hook edge cases: a directory at `scripts/git-hooks/pre-commit`, an ownership record with invalid
  UTF-8, and CRLF checkouts of the test fixtures.

### Rough cost

- Haiku: about 90K tokens for rc.1, 79K for the #147 fix and 166K for rc.2 (three reviewers each time).
- Sol, high effort: about 5.0M input tokens on the rc.1 thread (unprimed review, settling, fix plan, fix review) and
  3.1M on the rc.2 thread. Over 90% of input was cached.
- Astra, medium effort: about 2.35M input tokens for rc.1 and 2.16M for rc.2, mostly cached.
- Astra's rc.1 pass was the most valuable review of this release: it found the only blocker.

### Real runs

- The plugin on JDK 25: `./gradlew check publishToMavenLocal` on rc.1 (182 tests) and
  `./gradlew clean check publishToMavenLocal` on rc.2 (185 tests). Both had 0 skipped and 0 failures, plus the full CI
  on each PR.
- Two adopter builds on each candidate. Each changed only the plugin version and put Maven local first in its plugin
  repositories:
  - one ran `check publishToMavenLocal` on rc.1 and `clean check publishToMavenLocal` on rc.2. It had 312 tests each
    time, including a LocalStack integration test. On rc.1 the generated POM had the expected coordinates,
    developer, SCM and runtime dependencies;
  - the other ran `check` on rc.1 and `clean check` on rc.2, where coverage verification ran. Error Prone 2.52.0
    printed new warnings, none failing.
- `installGitHooks` in a throwaway clone of an adopter:
  - it kept the project's own `scripts/git-hooks/pre-commit`;
  - without that file, it replaced the hook 0.6.5 had installed with the new bundled hook;
  - the new hook refused a commit with an unstaged change to a staged file, and accepted it once fully staged;
  - on rc.2, with `GIT_DIR` set to another throwaway repository, it updated the clone's hook and left the other
    repository untouched.
- The release operator ran two local checks, both of which passed:
  - `./gradlew check publishToMavenLocal publishPlugins --validate-only` on the release branch;
  - an adopter's `clean check` against `0.7.0` from Maven local.
- The "Publishing GitHub Packages" run from `v0.7.0` (Actions run 44433572480) passed all its jobs: legacy JDK 17 and
  21 tests, the JDK 25 check, the build and stage step, and the upload.
