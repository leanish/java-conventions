package io.github.leanish.gradleconventions

import io.github.leanish.gradleconventions.ConventionProperties.PUBLISHING_DEVELOPER_ID_ENV
import io.github.leanish.gradleconventions.ConventionProperties.PUBLISHING_DEVELOPER_NAME_ENV
import io.github.leanish.gradleconventions.ConventionProperties.PUBLISHING_DEVELOPER_URL_ENV
import org.assertj.core.api.Assertions.assertThat
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.xml.sax.InputSource
import java.io.File
import java.io.StringReader
import java.lang.module.ModuleDescriptor.Version
import java.nio.file.Path
import java.util.jar.JarFile
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.xpath.XPathFactory

class GradleConventionsPluginTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun defaultsAreApplied() {
        val projectDir = tempDir.resolve("defaults").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"test-defaults\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            $$"""
            import org.gradle.api.plugins.quality.CheckstyleExtension
            import org.gradle.api.tasks.compile.JavaCompile
            import org.gradle.testing.jacoco.tasks.JacocoCoverageVerification

            plugins {
                id("io.github.leanish.java-conventions")
            }

            tasks.register("dumpConventions") {
                doLast {
                    val compileJava = project.tasks.findByName("compileJava") as JavaCompile?
                    println("compileJavaPresent=${compileJava != null}")
                    println("compileRelease=${compileJava?.options?.release?.orNull}")

                    val jacoco = project.tasks.findByName("jacocoTestCoverageVerification") as JacocoCoverageVerification?
                    println("jacocoPresent=${jacoco != null}")
                    val minimum = jacoco?.violationRules?.rules?.firstOrNull()?.limits?.firstOrNull()?.minimum
                    println("jacocoMinimum=$minimum")

                    val checkstyle = project.extensions.getByType(CheckstyleExtension::class.java)
                    println("checkstyleToolVersion=${checkstyle.toolVersion}")
                }
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("dumpConventions")
            .withPluginClasspath()
            .build()

        assertThat(result.output)
            .contains("compileJavaPresent=true")
            .contains("jacocoPresent=true")
            .contains("compileRelease=25")
            .contains("jacocoMinimum=0.85")
            .contains("checkstyleToolVersion=${ConventionVersions.CHECKSTYLE}")
    }

    @Test
    fun checkstyleToolVersionOverrideIsResolved() {
        val projectDir = tempDir.resolve("checkstyle-version").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)
        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"checkstyle-version\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }

            checkstyle {
                toolVersion = "14.4.0"
            }

            tasks.register("dumpCheckstyleVersion") {
                doLast {
                    val tool = configurations.getByName("checkstyle").resolvedConfiguration.resolvedArtifacts
                        .single { it.moduleVersion.id.group == "com.puppycrawl.tools" && it.name == "checkstyle" }
                    println("checkstyleVersion=${'$'}{tool.moduleVersion.id.version}")
                }
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("dumpCheckstyleVersion")
            .withPluginClasspath()
            .build()

        assertThat(result.output).contains("checkstyleVersion=14.4.0")
    }

    @Test
    fun qualityToolsResolveAPatchedGuava() {
        val projectDir = tempDir.resolve("quality-tools-guava").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)
        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"quality-tools-guava\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            $$"""
            plugins {
                id("io.github.leanish.java-conventions")
            }

            tasks.register("dumpGuavaVersions") {
                doLast {
                    for (name in listOf("checkstyle", "annotationProcessor")) {
                        val guava = configurations.getByName(name).resolvedConfiguration.resolvedArtifacts
                            .single { it.moduleVersion.id.group == "com.google.guava" && it.name == "guava" }
                        println("$name=${guava.moduleVersion.id.version}")
                    }
                }
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("dumpGuavaVersions", "--quiet")
            .withPluginClasspath()
            .build()

        // The plugin's old floor against CVE-2026-102554 and GHSA-v5x9-67m3-7m56: now the tools have to bring it themselves.
        val patched = Version.parse("33.8.0-jre")
        for (configuration in listOf("checkstyle", "annotationProcessor")) {
            val guava = result.output.lines().single { it.startsWith("$configuration=") }.substringAfter("=")
            assertThat(Version.parse(guava)).describedAs(configuration).isGreaterThanOrEqualTo(patched)
        }
    }

    @Test
    fun overridesAreApplied() {
        val projectDir = tempDir.resolve("overrides").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"test-overrides\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            $$"""
            import org.gradle.api.tasks.compile.JavaCompile
            import org.gradle.testing.jacoco.tasks.JacocoCoverageVerification

            plugins {
                id("io.github.leanish.java-conventions")
            }

            tasks.withType<JavaCompile>().configureEach {
                options.release.set(17)
            }

            tasks.withType<JacocoCoverageVerification>().configureEach {
                violationRules {
                    rules.forEach { rule ->
                        rule.limits.forEach { limit ->
                            limit.minimum = "0.91".toBigDecimal()
                        }
                    }
                }
            }

            tasks.register("dumpConventions") {
                doLast {
                    val compileJava = project.tasks.findByName("compileJava") as JavaCompile?
                    println("compileJavaPresent=${compileJava != null}")
                    println("compileRelease=${compileJava?.options?.release?.orNull}")

                    val jacoco = project.tasks.findByName("jacocoTestCoverageVerification") as JacocoCoverageVerification?
                    println("jacocoPresent=${jacoco != null}")
                    val minimum = jacoco?.violationRules?.rules?.firstOrNull()?.limits?.firstOrNull()?.minimum
                    println("jacocoMinimum=$minimum")
                }
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("dumpConventions")
            .withPluginClasspath()
            .build()

        assertThat(result.output)
            .contains("compileJavaPresent=true")
            .contains("jacocoPresent=true")
            .contains("compileRelease=17")
            .contains("jacocoMinimum=0.91")
    }

    @Test
    fun coverageVerificationRunsForClassesWithoutTests() {
        val projectDir = untestedClassProject("coverage-untested-class", "")

        val result = coverageRunner(projectDir, "jacocoTestCoverageVerification").buildAndFail()

        assertThat(result.task(":jacocoTestCoverageVerification")?.outcome).isEqualTo(TaskOutcome.FAILED)
        assertThat(result.output).contains("instructions covered ratio is 0.00, but expected minimum is 0.85")
    }

    @Test
    fun coverageVerificationWithoutTestsPassesWithAZeroMinimumAndReusesTheConfigurationCache() {
        val projectDir = untestedClassProject(
            "coverage-untested-class-zero-minimum",
            """
            tasks.withType<JacocoCoverageVerification>().configureEach {
                violationRules {
                    rules.forEach { rule ->
                        rule.limits.forEach { limit ->
                            limit.minimum = "0".toBigDecimal()
                        }
                    }
                }
            }
            """.trimIndent(),
        )

        // --rerun makes the second run verify again instead of finding the task up to date.
        val arguments = arrayOf("jacocoTestCoverageVerification", "--rerun", "--configuration-cache")
        val firstRun = coverageRunner(projectDir, *arguments).build()
        val secondRun = coverageRunner(projectDir, *arguments).build()

        assertThat(firstRun.task(":jacocoTestCoverageVerification")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        assertThat(firstRun.output).contains("Configuration cache entry stored.")
        assertThat(secondRun.task(":jacocoTestCoverageVerification")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        assertThat(secondRun.output).contains("Reusing configuration cache.")
    }

    @Test
    fun coverageVerificationWithoutTestsStaysOffWhenTagsAreExcluded() {
        val projectDir = untestedClassProject("coverage-untested-class-excluded-tags", "")

        val result = coverageRunner(projectDir, "-DexcludeTags=integration", "check", "-x", "checkstyleMain").build()

        assertThat(result.task(":jacocoTestCoverageVerification")?.outcome).isEqualTo(TaskOutcome.SKIPPED)
    }

    @Test
    fun coverageVerificationWithoutTestsStaysOffWhenDisabled() {
        val projectDir = untestedClassProject(
            "coverage-untested-class-disabled",
            "tasks.named(\"jacocoTestCoverageVerification\") {\n    enabled = false\n}",
        )

        val result = coverageRunner(projectDir, "check", "-x", "checkstyleMain").build()

        assertThat(result.task(":jacocoTestCoverageVerification")?.outcome).isEqualTo(TaskOutcome.SKIPPED)
    }

    @Test
    fun coverageVerificationKeepsConditionsTheBuildScriptAdds() {
        val projectDir = untestedClassProject(
            "coverage-untested-class-build-script-condition",
            "tasks.named(\"jacocoTestCoverageVerification\") {\n    onlyIf(\"not this time\") { false }\n}",
        )

        val result = coverageRunner(projectDir, "jacocoTestCoverageVerification", "--info").build()

        assertThat(result.task(":jacocoTestCoverageVerification")?.outcome).isEqualTo(TaskOutcome.SKIPPED)
        assertThat(result.output).contains("as task onlyIf 'not this time' is false")
    }

    @Test
    fun otherCoverageVerificationTasksKeepJacocosConditionWithoutExecutionData() {
        val projectDir = untestedClassProject(
            "coverage-untested-class-custom-verification",
            """
            tasks.register<JacocoCoverageVerification>("customCoverageVerification") {
                executionData.setFrom(layout.buildDirectory.file("jacoco/custom.exec"))
                sourceSets(sourceSets.main.get())
            }
            """.trimIndent(),
        )

        val result = coverageRunner(projectDir, "customCoverageVerification").build()

        assertThat(result.task(":customCoverageVerification")?.outcome).isEqualTo(TaskOutcome.SKIPPED)
    }

    /** A project with one main class and no tests, plus [extraBuildScript] after the plugins block. */
    private fun untestedClassProject(name: String, extraBuildScript: String): File {
        val projectDir = tempDir.resolve(name).toFile()
        writeRequiredConventionsProperties(projectDir)
        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"$name\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            "import org.gradle.testing.jacoco.tasks.JacocoCoverageVerification\n\n" +
                "plugins {\n    id(\"io.github.leanish.java-conventions\")\n}\n\n" +
                extraBuildScript + "\n",
        )
        writeFile(
            projectDir,
            "src/main/java/io/github/leanish/sample/Untested.java",
            "package io.github.leanish.sample;\n\npublic class Untested {\n    public int one() {\n        return 1;\n    }\n}\n",
        )
        return projectDir
    }

    private fun coverageRunner(projectDir: File, vararg arguments: String): GradleRunner {
        return GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments(*arguments)
            .withEnvironment(environmentWithoutConventionsOverrides())
            .withPluginClasspath()
    }

    @Test
    fun excludeTagsSystemPropertyFiltersTaggedTestsAndDisablesCoverageVerification() {
        val projectDir = tempDir.resolve("exclude-tags-filtering").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"exclude-tags-filtering\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            $$"""
            import org.gradle.testing.jacoco.tasks.JacocoCoverageVerification

            plugins {
                id("io.github.leanish.java-conventions")
            }

            tasks.register("dumpCoverageState") {
                doLast {
                    val verificationTask = tasks
                        .named("jacocoTestCoverageVerification", JacocoCoverageVerification::class.java)
                        .get()
                    println("jacocoVerificationEnabled=${verificationTask.enabled}")
                }
            }
            """.trimIndent(),
        )
        writeFile(
            projectDir,
            "src/test/java/io/github/leanish/sample/TagFilteringTest.java",
            """
            package io.github.leanish.sample;

            import org.junit.jupiter.api.Tag;
            import org.junit.jupiter.api.Test;

            class TagFilteringTest {
                @Test
                void unitTest() {
                }

                @Test
                @Tag("integration")
                void integrationTaggedTest() {
                }
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments(
                "-DexcludeTags=integration",
                "test",
                "dumpCoverageState",
            )
            .withPluginClasspath()
            .build()

        val testReport = projectDir.resolve("build/test-results/test/TEST-io.github.leanish.sample.TagFilteringTest.xml")
        assertThat(testReport).exists()
        val testReportXml = testReport.readText()

        assertThat(testReportXml)
            .contains("name=\"unitTest()\"")
            .doesNotContain("integrationTaggedTest")
        assertThat(result.output)
            .contains("jacocoVerificationEnabled=false")
    }

    @Test
    fun compileTestJavaDisablesErrorProne() {
        val projectDir = tempDir.resolve("compile-test-java-errorprone").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"compile-test-java-errorprone\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            $$"""
            import net.ltgt.gradle.errorprone.errorprone
            import org.gradle.api.tasks.compile.JavaCompile

            plugins {
                id("io.github.leanish.java-conventions")
            }

            tasks.register("dumpErrorProneState") {
                doLast {
                    val compileJava = tasks.named("compileJava", JavaCompile::class.java).get()
                    val compileTestJava = tasks.named("compileTestJava", JavaCompile::class.java).get()
                    println("compileJavaErrorProneEnabled=${compileJava.options.errorprone.enabled.get()}")
                    println("compileTestJavaErrorProneEnabled=${compileTestJava.options.errorprone.enabled.get()}")
                }
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("dumpErrorProneState")
            .withPluginClasspath()
            .build()

        assertThat(result.output)
            .contains("compileJavaErrorProneEnabled=true")
            .contains("compileTestJavaErrorProneEnabled=false")
    }

    @Test
    fun addsTestDependenciesAndMavenCentralRepository() {
        val projectDir = tempDir.resolve("dependency-behavior").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"test-dependency-behavior\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            $$"""
            import net.ltgt.gradle.errorprone.errorprone
            import org.gradle.api.artifacts.repositories.MavenArtifactRepository
            import org.gradle.api.tasks.compile.JavaCompile

            plugins {
                id("io.github.leanish.java-conventions")
            }

            tasks.register("dumpConventions") {
                doLast {
                    val hasMavenLocal = project.repositories
                        .withType(MavenArtifactRepository::class.java)
                        .any { repository -> repository.name == "MavenLocal" }
                    val hasMavenCentral = project.repositories
                        .withType(MavenArtifactRepository::class.java)
                        .any { repository ->
                            val url = repository.url.toString().removeSuffix("/")
                            url == "https://repo.maven.apache.org/maven2"
                        }
                    println("hasMavenLocal=$hasMavenLocal")
                    println("hasMavenCentral=$hasMavenCentral")

                    val runtimeOnlyDependencies = configurations.getByName("testRuntimeOnly").dependencies
                    val launcherDependency = runtimeOnlyDependencies.firstOrNull {
                        it.group == "org.junit.platform" && it.name == "junit-platform-launcher"
                    }
                    println("hasLauncherDependency=${launcherDependency != null}")
                    println("launcherVersion=${launcherDependency?.version}")

                    val testImplementationDependencies = configurations.getByName("testImplementation").dependencies
                    val junitJupiterDependency = testImplementationDependencies.firstOrNull {
                        it.group == "org.junit.jupiter" && it.name == "junit-jupiter"
                    }
                    println("hasJunitJupiterDependency=${junitJupiterDependency != null}")
                    println("junitJupiterVersion=${junitJupiterDependency?.version}")

                    val assertjDependency = testImplementationDependencies.firstOrNull {
                        it.group == "org.assertj" && it.name == "assertj-core"
                    }
                    println("hasAssertjDependency=${assertjDependency != null}")
                    println("assertjVersion=${assertjDependency?.version}")

                    val compileOnlyDependencies = configurations.getByName("compileOnly").dependencies
                    val errorProneAnnotationsDependency = compileOnlyDependencies.firstOrNull {
                        it.group == "com.google.errorprone" && it.name == "error_prone_annotations"
                    }
                    println("hasErrorProneAnnotationsDependency=${errorProneAnnotationsDependency != null}")
                    println("errorProneAnnotationsVersion=${errorProneAnnotationsDependency?.version}")

                    val lombokCompileOnlyDependency = compileOnlyDependencies.firstOrNull {
                        it.group == "org.projectlombok" && it.name == "lombok"
                    }
                    println("hasLombokCompileOnlyDependency=${lombokCompileOnlyDependency != null}")
                    println("lombokCompileOnlyVersion=${lombokCompileOnlyDependency?.version}")

                    val testCompileOnlyDependencies = configurations.getByName("testCompileOnly").dependencies
                    val lombokTestCompileOnlyDependency = testCompileOnlyDependencies.firstOrNull {
                        it.group == "org.projectlombok" && it.name == "lombok"
                    }
                    println("hasLombokTestCompileOnlyDependency=${lombokTestCompileOnlyDependency != null}")
                    println("lombokTestCompileOnlyVersion=${lombokTestCompileOnlyDependency?.version}")

                    val testAnnotationProcessorDependencies = configurations.getByName("testAnnotationProcessor").dependencies
                    val lombokTestAnnotationProcessorDependency = testAnnotationProcessorDependencies.firstOrNull {
                        it.group == "org.projectlombok" && it.name == "lombok"
                    }
                    println("hasLombokTestAnnotationProcessorDependency=${lombokTestAnnotationProcessorDependency != null}")
                    println("lombokTestAnnotationProcessorVersion=${lombokTestAnnotationProcessorDependency?.version}")

                    val errorProneDependencies = configurations.getByName("errorprone").dependencies
                    val errorProneCoreDependency = errorProneDependencies.firstOrNull {
                        it.group == "com.google.errorprone" && it.name == "error_prone_core"
                    }
                    println("hasErrorProneCoreDependency=${errorProneCoreDependency != null}")
                    println("errorProneCoreVersion=${errorProneCoreDependency?.version}")

                    val nullAwayDependency = errorProneDependencies.firstOrNull {
                        it.group == "com.uber.nullaway" && it.name == "nullaway"
                    }
                    println("hasNullAwayDependency=${nullAwayDependency != null}")
                    println("nullAwayVersion=${nullAwayDependency?.version}")

                    println("hasSourcesJarTask=${project.tasks.findByName("sourcesJar") != null}")
                    println("hasJavadocJarTask=${project.tasks.findByName("javadocJar") != null}")

                    val compileJava = project.tasks.findByName("compileJava") as JavaCompile?
                    val nullAwayConfigured = compileJava?.options?.errorprone?.errorproneArgs?.get()?.contains(
                        "-XepOpt:NullAway:AnnotatedPackages=io.github.leanish",
                    ) ?: false
                    println("nullAwayConfigured=$nullAwayConfigured")
                }
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("dumpConventions")
            .withPluginClasspath()
            .build()

        assertThat(result.output)
            .contains("hasMavenLocal=false")
            .contains("hasMavenCentral=true")
            .contains("hasLauncherDependency=true")
            .contains("launcherVersion=${ConventionVersions.JUNIT}")
            .contains("hasJunitJupiterDependency=true")
            .contains("junitJupiterVersion=${ConventionVersions.JUNIT}")
            .contains("hasAssertjDependency=true")
            .contains("assertjVersion=${ConventionVersions.ASSERTJ}")
            .contains("hasErrorProneAnnotationsDependency=true")
            .contains("errorProneAnnotationsVersion=${ConventionVersions.ERROR_PRONE}")
            .contains("hasLombokCompileOnlyDependency=true")
            .contains("lombokCompileOnlyVersion=${ConventionVersions.LOMBOK}")
            .contains("hasLombokTestCompileOnlyDependency=true")
            .contains("lombokTestCompileOnlyVersion=${ConventionVersions.LOMBOK}")
            .contains("hasLombokTestAnnotationProcessorDependency=true")
            .contains("lombokTestAnnotationProcessorVersion=${ConventionVersions.LOMBOK}")
            .contains("hasErrorProneCoreDependency=true")
            .contains("errorProneCoreVersion=${ConventionVersions.ERROR_PRONE}")
            .contains("hasNullAwayDependency=true")
            .contains("nullAwayVersion=${ConventionVersions.NULLAWAY}")
            .contains("hasSourcesJarTask=true")
            .contains("hasJavadocJarTask=true")
            .contains("nullAwayConfigured=true")
    }

    @Test
    fun sourcesAndJavadocsArtifactsCanBeDisabledByConsumer() {
        val projectDir = tempDir.resolve("disable-sources-javadocs").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"disable-sources-javadocs\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            $$"""
            plugins {
                id("io.github.leanish.java-conventions")
            }

            tasks.named("sourcesJar") {
                enabled = false
            }

            tasks.named("javadocJar") {
                enabled = false
            }

            tasks.register("dumpConventions") {
                doLast {
                    println("sourcesJarEnabled=${project.tasks.named("sourcesJar").get().enabled}")
                    println("javadocJarEnabled=${project.tasks.named("javadocJar").get().enabled}")
                }
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("dumpConventions")
            .withPluginClasspath()
            .build()

        assertThat(result.output)
            .contains("sourcesJarEnabled=false")
            .contains("javadocJarEnabled=false")
    }

    @Test
    fun canDisableMavenCentralWithProperty() {
        val projectDir = tempDir.resolve("repository-toggle").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"test-repository-toggle\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            $$"""
            import org.gradle.api.artifacts.repositories.MavenArtifactRepository

            plugins {
                id("io.github.leanish.java-conventions")
            }

            tasks.register("dumpConventions") {
                doLast {
                    val hasMavenCentral = project.repositories
                        .withType(MavenArtifactRepository::class.java)
                        .any { repository ->
                            val url = repository.url.toString().removeSuffix("/")
                            url == "https://repo.maven.apache.org/maven2"
                        }
                    println("hasMavenCentral=$hasMavenCentral")
                }
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments(
                "-Pleanish.conventions.repositories.mavenCentral.enabled=false",
                "dumpConventions",
            )
            .withPluginClasspath()
            .build()

        assertThat(result.output)
            .contains("hasMavenCentral=false")
    }

    @Test
    fun mavenCentralEnvironmentOverridesProperty() {
        val projectDir = tempDir.resolve("repository-toggle-env").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"test-repository-toggle-env\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            $$"""
            import org.gradle.api.artifacts.repositories.MavenArtifactRepository

            plugins {
                id("io.github.leanish.java-conventions")
            }

            tasks.register("dumpConventions") {
                doLast {
                    val hasMavenCentral = project.repositories
                        .withType(MavenArtifactRepository::class.java)
                        .any { repository ->
                            val url = repository.url.toString().removeSuffix("/")
                            url == "https://repo.maven.apache.org/maven2"
                        }
                    println("hasMavenCentral=$hasMavenCentral")
                }
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments(
                "-Pleanish.conventions.repositories.mavenCentral.enabled=true",
                "dumpConventions",
            )
            .withEnvironment(environmentWithoutConventionsOverrides(
                mapOf(
                    "JAVA_CONVENTIONS_MAVEN_CENTRAL_ENABLED" to "false",
                ),
            ))
            .withPluginClasspath()
            .build()

        assertThat(result.output)
            .contains("hasMavenCentral=false")
    }

    @Test
    fun exposesConventionPropertyNamesForWrapperPlugins() {
        val projectDir = tempDir.resolve("convention-property-names").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"convention-property-names\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            $$"""
            import io.github.leanish.gradleconventions.ConventionProperties

            plugins {
                id("io.github.leanish.java-conventions")
            }

            tasks.register("dumpConventionPropertyNames") {
                doLast {
                    println("mavenCentralPropertyName=${ConventionProperties.MAVEN_CENTRAL_ENABLED}")
                    println("mavenCentralEnvName=${ConventionProperties.MAVEN_CENTRAL_ENABLED_ENV}")
                    println("basePackagePropertyName=${ConventionProperties.BASE_PACKAGE}")
                    println("basePackageEnvName=${ConventionProperties.BASE_PACKAGE_ENV}")
                }
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("dumpConventionPropertyNames")
            .withPluginClasspath()
            .build()

        assertThat(result.output)
            .contains("mavenCentralPropertyName=leanish.conventions.repositories.mavenCentral.enabled")
            .contains("mavenCentralEnvName=JAVA_CONVENTIONS_MAVEN_CENTRAL_ENABLED")
            .contains("basePackagePropertyName=leanish.conventions.basePackage")
            .contains("basePackageEnvName=JAVA_CONVENTIONS_BASE_PACKAGE")
    }

    @Test
    fun canEnableMavenLocalRepositoryWithProperty() {
        val projectDir = tempDir.resolve("maven-local-toggle").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"test-maven-local-toggle\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            $$"""
            import org.gradle.api.artifacts.repositories.MavenArtifactRepository

            plugins {
                id("io.github.leanish.java-conventions")
            }

            tasks.register("dumpConventions") {
                doLast {
                    val hasMavenLocal = project.repositories
                        .withType(MavenArtifactRepository::class.java)
                        .any { repository -> repository.name == "MavenLocal" }
                    println("hasMavenLocal=$hasMavenLocal")
                }
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments(
                "-Pleanish.conventions.repositories.mavenLocal.enabled=true",
                "dumpConventions",
            )
            .withPluginClasspath()
            .build()

        assertThat(result.output)
            .contains("hasMavenLocal=true")
    }

    @Test
    fun mavenLocalEnvironmentOverridesProperty() {
        val projectDir = tempDir.resolve("maven-local-toggle-env").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"test-maven-local-toggle-env\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            $$"""
            import org.gradle.api.artifacts.repositories.MavenArtifactRepository

            plugins {
                id("io.github.leanish.java-conventions")
            }

            tasks.register("dumpConventions") {
                doLast {
                    val hasMavenLocal = project.repositories
                        .withType(MavenArtifactRepository::class.java)
                        .any { repository -> repository.name == "MavenLocal" }
                    println("hasMavenLocal=$hasMavenLocal")
                }
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments(
                "-Pleanish.conventions.repositories.mavenLocal.enabled=false",
                "dumpConventions",
            )
            .withEnvironment(environmentWithoutConventionsOverrides(
                mapOf("JAVA_CONVENTIONS_MAVEN_LOCAL_ENABLED" to "true"),
            ))
            .withPluginClasspath()
            .build()

        assertThat(result.output)
            .contains("hasMavenLocal=true")
    }

    @Test
    fun canOverrideBasePackageWithProperty() {
        val projectDir = tempDir.resolve("base-package-override").toFile()
        projectDir.mkdirs()

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"base-package-override\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            $$"""
            import net.ltgt.gradle.errorprone.errorprone
            import org.gradle.api.tasks.compile.JavaCompile

            plugins {
                id("io.github.leanish.java-conventions")
            }

            tasks.register("dumpConventions") {
                doLast {
                    val compileJava = project.tasks.findByName("compileJava") as JavaCompile?
                    val annotatedPackagesArg = compileJava?.options?.errorprone?.errorproneArgs?.get()?.firstOrNull {
                        it.startsWith("-XepOpt:NullAway:AnnotatedPackages=")
                    }
                    println("annotatedPackagesArg=$annotatedPackagesArg")
                }
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments(
                "-Pleanish.conventions.basePackage=com.example",
                "dumpConventions",
            )
            .withPluginClasspath()
            .build()

        assertThat(result.output)
            .contains("annotatedPackagesArg=-XepOpt:NullAway:AnnotatedPackages=com.example")
    }

    @Test
    fun basePackageEnvironmentOverridesProperty() {
        val projectDir = tempDir.resolve("base-package-override-env").toFile()
        projectDir.mkdirs()
        writeFile(
            projectDir,
            "gradle.properties",
            "leanish.conventions.basePackage=com.property.base",
        )

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"base-package-override-env\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            $$"""
            import net.ltgt.gradle.errorprone.errorprone
            import org.gradle.api.tasks.compile.JavaCompile

            plugins {
                id("io.github.leanish.java-conventions")
            }

            tasks.register("dumpConventions") {
                doLast {
                    val compileJava = project.tasks.findByName("compileJava") as JavaCompile?
                    val annotatedPackagesArg = compileJava?.options?.errorprone?.errorproneArgs?.get()?.firstOrNull {
                        it.startsWith("-XepOpt:NullAway:AnnotatedPackages=")
                    }
                    println("annotatedPackagesArg=$annotatedPackagesArg")
                }
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("dumpConventions")
            .withEnvironment(environmentWithoutConventionsOverrides(
                mapOf(
                    "JAVA_CONVENTIONS_BASE_PACKAGE" to "com.env.base",
                ),
            ))
            .withPluginClasspath()
            .build()

        assertThat(result.output)
            .contains("annotatedPackagesArg=-XepOpt:NullAway:AnnotatedPackages=com.env.base")
            .doesNotContain("com.property.base")
    }

    @Test
    fun infersBasePackageFromSourcePackagesWhenPropertyIsMissing() {
        val projectDir = tempDir.resolve("base-package-inferred").toFile()
        projectDir.mkdirs()

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"base-package-inferred\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            $$"""
            import net.ltgt.gradle.errorprone.errorprone
            import org.gradle.api.tasks.compile.JavaCompile

            plugins {
                id("io.github.leanish.java-conventions")
            }

            tasks.register("dumpConventions") {
                doLast {
                    val compileJava = project.tasks.findByName("compileJava") as JavaCompile?
                    val annotatedPackagesArg = compileJava?.options?.errorprone?.errorproneArgs?.get()?.firstOrNull {
                        it.startsWith("-XepOpt:NullAway:AnnotatedPackages=")
                    }
                    val inferredBasePackage = if (project.extensions.extraProperties.has("leanish.conventions.basePackage")) {
                        project.extensions.extraProperties["leanish.conventions.basePackage"]
                    } else {
                        null
                    }
                    println("annotatedPackagesArg=$annotatedPackagesArg")
                    println("inferredBasePackage=$inferredBasePackage")
                }
            }
            """.trimIndent(),
        )
        writeFile(
            projectDir,
            "src/main/java/com/example/app/Sample.java",
            """
            package com.example.app;

            public class Sample {
                public String value() {
                    return "ok";
                }
            }
            """.trimIndent(),
        )
        writeFile(
            projectDir,
            "src/main/java/com/example/app/internal/Nested.java",
            """
            package com.example.app.internal;

            public class Nested {}
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("dumpConventions")
            .withPluginClasspath()
            .build()

        assertThat(result.output)
            .contains("Inferred 'leanish.conventions.basePackage=com.example.app' from source packages under src/main/java")
            .contains("annotatedPackagesArg=-XepOpt:NullAway:AnnotatedPackages=com.example.app")
            .contains("inferredBasePackage=com.example.app")
    }

    @Test
    fun subprojectInfersItsOwnBasePackageAfterTheRootInferredOne() {
        val projectDir = tempDir.resolve("base-package-per-project").toFile()
        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"base-package-per-project\"\ninclude(\"lib\")")
        writeBasePackageDumpBuild(projectDir.resolve("build.gradle.kts"))
        writeBasePackageDumpBuild(projectDir.resolve("lib/build.gradle.kts"))
        writeFile(projectDir, "src/main/java/com/acme/app/App.java", "package com.acme.app;\n\npublic class App {}\n")
        writeFile(projectDir, "lib/src/main/java/com/acme/lib/Lib.java", "package com.acme.lib;\n\npublic class Lib {}\n")

        val runner = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("dumpBasePackage", "--configuration-cache")
            .withEnvironment(environmentWithoutConventionsOverrides())
            .withPluginClasspath()
        val firstRun = runner.build()
        val secondRun = runner.build()

        // The root is configured first and resolves its base package while its build script runs, so the subproject
        // sees the root's inferred value before resolving its own.
        assertThat(firstRun.output)
            .contains("basePackage : -XepOpt:NullAway:AnnotatedPackages=com.acme.app pitest=[com.acme.app.*]")
            .contains("basePackage :lib -XepOpt:NullAway:AnnotatedPackages=com.acme.lib pitest=[com.acme.lib.*]")
            .contains("Configuration cache entry stored.")
        assertThat(firstRun.output.lines().filter { it.startsWith("Inferred 'leanish.conventions.basePackage=") })
            .containsExactlyInAnyOrder(
                "Inferred 'leanish.conventions.basePackage=com.acme.app' from source packages under src/main/java",
                "Inferred 'leanish.conventions.basePackage=com.acme.lib' from source packages under src/main/java",
            )
        assertThat(secondRun.output)
            .contains("Reusing configuration cache.")
            .contains("basePackage : -XepOpt:NullAway:AnnotatedPackages=com.acme.app pitest=[com.acme.app.*]")
            .contains("basePackage :lib -XepOpt:NullAway:AnnotatedPackages=com.acme.lib pitest=[com.acme.lib.*]")
            .doesNotContain("Inferred 'leanish.conventions.basePackage=")
    }

    @Test
    fun subprojectKeepsAConfiguredValueEqualToTheRootsInferredOne() {
        val projectDir = tempDir.resolve("base-package-configured-same-as-inferred").toFile()
        writeFile(
            projectDir,
            "settings.gradle.kts",
            "rootProject.name = \"base-package-configured-same-as-inferred\"\ninclude(\"lib\")",
        )
        writeBasePackageDumpBuild(projectDir.resolve("build.gradle.kts"))
        writeBasePackageDumpBuild(projectDir.resolve("lib/build.gradle.kts"))
        // lib configures exactly the package the root infers, although its own sources are elsewhere.
        writeFile(projectDir, "lib/gradle.properties", "leanish.conventions.basePackage=com.acme.app")
        writeFile(projectDir, "src/main/java/com/acme/app/App.java", "package com.acme.app;\n\npublic class App {}\n")
        writeFile(projectDir, "lib/src/main/java/com/acme/lib/Lib.java", "package com.acme.lib;\n\npublic class Lib {}\n")

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("dumpBasePackage")
            .withEnvironment(environmentWithoutConventionsOverrides())
            .withPluginClasspath()
            .build()

        assertThat(result.output)
            .contains("basePackage : -XepOpt:NullAway:AnnotatedPackages=com.acme.app pitest=[com.acme.app.*]")
            .contains("basePackage :lib -XepOpt:NullAway:AnnotatedPackages=com.acme.app pitest=[com.acme.app.*]")
            .doesNotContain("Inferred 'leanish.conventions.basePackage=com.acme.lib'")
    }

    @Test
    fun subprojectsKeepConfiguredBasePackages() {
        val projectDir = tempDir.resolve("base-package-configured-per-project").toFile()
        writeFile(
            projectDir,
            "settings.gradle.kts",
            "rootProject.name = \"base-package-configured-per-project\"\ninclude(\"lib\", \"other\")",
        )
        // Configured in the root build script: the root and `lib`, which has no value of its own, both use it.
        writeBasePackageDumpBuild(
            projectDir.resolve("build.gradle.kts"),
            beforeResolution = "extra[\"leanish.conventions.basePackage\"] = \"com.acme\"",
        )
        writeBasePackageDumpBuild(projectDir.resolve("lib/build.gradle.kts"))
        writeBasePackageDumpBuild(projectDir.resolve("other/build.gradle.kts"))
        writeFile(projectDir, "other/gradle.properties", "leanish.conventions.basePackage=org.other")
        writeFile(projectDir, "src/main/java/com/acme/app/App.java", "package com.acme.app;\n\npublic class App {}\n")
        writeFile(projectDir, "lib/src/main/java/com/acme/lib/Lib.java", "package com.acme.lib;\n\npublic class Lib {}\n")
        writeFile(projectDir, "other/src/main/java/org/other/x/X.java", "package org.other.x;\n\npublic class X {}\n")

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("dumpBasePackage")
            .withEnvironment(environmentWithoutConventionsOverrides())
            .withPluginClasspath()
            .build()

        assertThat(result.output)
            .contains("basePackage : -XepOpt:NullAway:AnnotatedPackages=com.acme pitest=[com.acme.*]")
            .contains("basePackage :lib -XepOpt:NullAway:AnnotatedPackages=com.acme pitest=[com.acme.*]")
            .contains("basePackage :other -XepOpt:NullAway:AnnotatedPackages=org.other pitest=[org.other.*]")
            .doesNotContain("Inferred 'leanish.conventions.basePackage=")
    }

    /** A build script that resolves the project's base package while it runs, and a task that prints the result. */
    private fun writeBasePackageDumpBuild(buildFile: File, beforeResolution: String = "") {
        buildFile.parentFile.mkdirs()
        buildFile.writeText(
            $$"""
            import info.solidsoft.gradle.pitest.PitestPluginExtension
            import net.ltgt.gradle.errorprone.errorprone

            plugins {
                id("io.github.leanish.java-conventions")
            }

            $${beforeResolution}

            val annotatedPackages = tasks.named<JavaCompile>("compileJava").get().options.errorprone.errorproneArgs.get()
                .single { it.startsWith("-XepOpt:NullAway:AnnotatedPackages=") }
            val pitestTargets = extensions.getByType<PitestPluginExtension>().targetClasses.get()
            val projectPath = path

            tasks.register("dumpBasePackage") {
                // Only this string reaches the action, so the configuration cache can store it.
                val line = "basePackage $projectPath $annotatedPackages pitest=$pitestTargets"
                doLast {
                    println(line)
                }
            }
            """.trimIndent(),
        )
    }

    @Test
    fun failsWhenBasePackagePropertyIsBlank() {
        val projectDir = tempDir.resolve("base-package-blank").toFile()
        projectDir.mkdirs()

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"base-package-blank\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments(
                "-Pleanish.conventions.basePackage=",
                "tasks",
                "--all",
            )
            .withPluginClasspath()
            .buildAndFail()

        assertThat(result.output)
            .contains("Property 'leanish.conventions.basePackage' must not be blank")
    }

    @Test
    fun failsWhenBasePackagePropertyIsMissing() {
        val projectDir = tempDir.resolve("base-package-missing").toFile()
        projectDir.mkdirs()

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"base-package-missing\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments(
                "tasks",
                "--all",
            )
            .withPluginClasspath()
            .buildAndFail()

        assertThat(result.output)
            .contains("Property 'leanish.conventions.basePackage' must be configured")
    }

    @Test
    fun compilesTestsAndRunsWithTheDefaultToolchain() {
        val projectDir = writeJavaVersionsBuild("toolchain-default", buildScript = "")

        val result = javaVersionsRunner(projectDir).build()

        assertThat(result.output.lines())
            .contains("source=25", "target=25", "release=25", "test=25", "run=25", "pitest=25")
    }

    @Test
    fun testsAndRunsWithEverySettingOfAToolchainSetAfterThePlugin() {
        val projectDir = writeJavaVersionsBuild(
            "toolchain-after-plugin",
            // No such JDK: what fails to resolve it shows which settings it was asked for.
            buildScript = """
                java.toolchain {
                    languageVersion.set(JavaLanguageVersion.of(21))
                    vendor.set(JvmVendorSpec.matching("no-such-vendor"))
                    implementation.set(JvmImplementation.J9)
                }
            """.trimIndent(),
        )

        val result = javaVersionsRunner(projectDir).buildAndFail()

        assertThat(result.output.lines()).contains("source=21", "target=21", "release=25")
        for (launcher in listOf("test", "run", "pitest")) {
            assertThat(result.output.substringAfter("Execution failed for task ':${launcher}Version'").lines().take(5))
                .describedAs(launcher)
                .anyMatch {
                    it.contains("languageVersion=21") && it.contains("no-such-vendor") && it.contains("implementation=J9")
                }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["set", "convention"])
    fun keepsALauncherSetBeforeThePluginConfiguresTheTasks(setter: String) {
        val projectDir = writeJavaVersionsBuild("toolchain-earlier-launcher", "")
        // As a root build does for its subprojects.
        projectDir.resolve("settings.gradle.kts").appendText(
            """


            gradle.beforeProject {
                plugins.withId("java") {
                    val otherJdk = extensions.getByType<JavaToolchainService>()
                        .launcherFor { languageVersion.set(JavaLanguageVersion.of(17)) }
                    tasks.withType<Test>().configureEach { javaLauncher.$setter(otherJdk) }
                    tasks.withType<JavaExec>().configureEach { javaLauncher.$setter(otherJdk) }
                }
            }
            """.trimIndent(),
        )

        val result = javaVersionsRunner(projectDir).build()

        assertThat(result.output).contains("test=17", "run=17")
    }

    @Test
    fun runsAJavaExecWithTheExecutableItSets() {
        val projectDir = tempDir.resolve("toolchain-executable").toFile()
        writeRequiredConventionsProperties(projectDir)
        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"toolchain-executable\"")
        writeFile(
            projectDir,
            "src/main/java/io/github/leanish/Main.java",
            """
            package io.github.leanish;

            public final class Main {
                public static void main(String[] args) {
                    System.out.println("ran on " + System.getProperty("java.specification.version"));
                }
            }
            """.trimIndent(),
        )
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }

            val otherJdk = javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(17)) }
            tasks.compileJava { options.release.set(17) }
            tasks.register<JavaExec>("run") {
                classpath = sourceSets.main.get().runtimeClasspath
                mainClass.set("io.github.leanish.Main")
                setExecutable(otherJdk.get().executablePath.asFile.path)
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("run")
            .withEnvironment(environmentWithoutConventionsOverrides())
            .withPluginClasspath()
            .build()

        assertThat(result.output).contains("ran on 17")
    }

    private fun javaVersionsRunner(projectDir: File): GradleRunner =
        GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("compilerVersions", "testVersion", "runVersion", "pitestVersion", "--continue", "--quiet")
            .withEnvironment(environmentWithoutConventionsOverrides())
            .withPluginClasspath()

    private fun writeJavaVersionsBuild(name: String, buildScript: String): File {
        val projectDir = tempDir.resolve(name).toFile()
        writeRequiredConventionsProperties(projectDir)
        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"$name\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            import info.solidsoft.gradle.pitest.PitestTask
            import org.gradle.jvm.toolchain.JvmImplementation

            plugins {
                id("io.github.leanish.java-conventions")
            }

            """.trimIndent() + "\n" + buildScript + "\n" + """
            tasks.register("compilerVersions") {
                doLast {
                    println("source=" + java.sourceCompatibility.majorVersion)
                    println("target=" + java.targetCompatibility.majorVersion)
                    println("release=" + tasks.compileJava.get().options.release.get())
                }
            }
            fun printVersion(name: String, launcher: () -> Provider<JavaLauncher>) = tasks.register(name + "Version") {
                doLast { println(name + "=" + launcher().get().metadata.languageVersion) }
            }
            val run = tasks.register<JavaExec>("run")
            printVersion("test") { tasks.test.get().javaLauncher }
            printVersion("run") { run.get().javaLauncher }
            printVersion("pitest") { tasks.named<PitestTask>("pitest").get().javaLauncher }
            """.trimIndent(),
        )
        return projectDir
    }

    @Test
    fun failsFastWhenJavaToolchainIsBelow21() {
        val projectDir = tempDir.resolve("toolchain-below-21").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"toolchain-below-21\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            import org.gradle.jvm.toolchain.JavaLanguageVersion

            plugins {
                id("io.github.leanish.java-conventions")
            }

            java {
                toolchain {
                    languageVersion.set(JavaLanguageVersion.of(17))
                }
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("tasks", "--all")
            .withPluginClasspath()
            .buildAndFail()

        assertThat(result.output)
            .contains("Java toolchain languageVersion must be >= 21")
            .contains("Configured: 17")
    }

    @Test
    fun appliesPublishingConventionsByDefault() {
        val projectDir = tempDir.resolve("publishing-conventions").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)
        writeFile(
            projectDir,
            "gradle.properties",
            """
            leanish.conventions.basePackage=io.github.leanish
            leanish.conventions.publishing.githubOwner=acme
            """.trimIndent(),
        )

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"publishing-sample\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }

            group = "io.github.acme"
            version = "1.2.3"
            description = "Publishing sample library"
            """.trimIndent(),
        )

        val tasksResult = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments(
                "tasks",
                "--all",
            )
            .withEnvironment(environmentWithoutConventionsOverrides())
            .withPluginClasspath()
            .build()

        assertThat(tasksResult.output)
            .contains("publishMavenJavaPublicationToMavenLocal")
            .contains("publishMavenJavaPublicationToGitHubPackagesRepository")

        GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments(
                "generatePomFileForMavenJavaPublication",
            )
            .withEnvironment(environmentWithoutConventionsOverrides())
            .withPluginClasspath()
            .build()

        val generatedPom = projectDir.resolve("build/publications/mavenJava/pom-default.xml").readText()
        assertThat(generatedPom)
            .contains("<name>publishing-sample</name>")
            .contains("<description>Publishing sample library</description>")
            .contains("<url>https://github.com/acme/publishing-sample</url>")
            .contains("<connection>scm:git:https://github.com/acme/publishing-sample.git</connection>")
            .contains(
                "<developerConnection>scm:git:ssh://git@github.com/acme/publishing-sample.git</developerConnection>",
            )
            .contains("<id>acme</id>")
            .contains("<url>https://github.com/acme</url>")
    }

    @Test
    fun aSubprojectPublishesUnderTheRootProjectsRepository() {
        val projectDir = multiProjectBuild("multi-project", githubOwner = "acme")

        val (pom, output) = generateSubprojectPomAndOutput(projectDir)

        assertThat(projectUrl(pom)).isEqualTo("https://github.com/acme/sample")
        assertThat(scmUrl(pom)).isEqualTo("https://github.com/acme/sample")
        assertThat(pom)
            .contains("<name>sample-core</name>")
            .contains("<connection>scm:git:https://github.com/acme/sample.git</connection>")
            .contains("<developerConnection>scm:git:ssh://git@github.com/acme/sample.git</developerConnection>")
        assertThat(output).contains("GitHubPackages URL: https://maven.pkg.github.com/acme/sample\n")
    }

    @Test
    fun aSubprojectKeepsARepositoryOfItsOwn() {
        val projectDir = multiProjectBuild(
            "multi-project-own-repository",
            githubOwner = "acme",
            subprojectScriptTail = """
                publishing {
                    publications.named("mavenJava", MavenPublication::class.java) {
                        pom {
                            url.set("https://github.com/acme/sample-core")
                            scm {
                                url.set("https://github.com/acme/sample-core")
                                connection.set("scm:git:https://github.com/acme/sample-core.git")
                                developerConnection.set("scm:git:ssh://git@github.com/acme/sample-core.git")
                            }
                        }
                    }
                    repositories.named("GitHubPackages", MavenArtifactRepository::class.java) {
                        setUrl("https://maven.pkg.github.com/acme/sample-core")
                    }
                }
            """.trimIndent(),
        )

        val (pom, output) = generateSubprojectPomAndOutput(projectDir)

        assertThat(projectUrl(pom)).isEqualTo("https://github.com/acme/sample-core")
        assertThat(scmUrl(pom)).isEqualTo("https://github.com/acme/sample-core")
        assertThat(pom)
            .contains("<connection>scm:git:https://github.com/acme/sample-core.git</connection>")
            .contains("<developerConnection>scm:git:ssh://git@github.com/acme/sample-core.git</developerConnection>")
        assertThat(output).contains("GitHubPackages URL: https://maven.pkg.github.com/acme/sample-core\n")
    }

    @Test
    fun aSubprojectWithAGroupOwnerPublishesUnderTheRootProjectsRepository() {
        val projectDir = multiProjectBuild(
            "multi-project-group-owner",
            subprojectScriptTail = "group = \"io.github.group-owner\"",
        )

        val (_, output) = generateSubprojectPomAndOutput(projectDir, "--configuration-cache")
        projectDir.resolve("sample-core/build/publications").deleteRecursively()
        val (pom, reusedOutput) = generateSubprojectPomAndOutput(projectDir, "--configuration-cache")

        assertThat(output).contains("GitHubPackages URL: https://maven.pkg.github.com/group-owner/sample\n")
        assertThat(reusedOutput).contains("Reusing configuration cache.")
        assertThat(projectUrl(pom)).isEqualTo("https://github.com/group-owner/sample")
        assertThat(scmUrl(pom)).isEqualTo("https://github.com/group-owner/sample")
    }

    /** A root project called "sample" whose "sample-core" subproject applies the conventions. */
    private fun multiProjectBuild(directory: String, githubOwner: String? = null, subprojectScriptTail: String = ""): File {
        val projectDir = tempDir.resolve(directory).toFile()
        val owner = githubOwner?.let { "leanish.conventions.publishing.githubOwner=$it\n" }.orEmpty()
        writeFile(projectDir, "gradle.properties", "leanish.conventions.basePackage=io.github.leanish\n" + owner)
        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"sample\"\ninclude(\"sample-core\")")
        writeFile(
            projectDir,
            "sample-core/build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }

            version = "1.0.0"

            // Registered after the conventions' own afterEvaluate, so it also sees a repository they add there.
            afterEvaluate {
                val repository = publishing.repositories.getByName("GitHubPackages") as MavenArtifactRepository
                println("GitHubPackages URL: " + repository.url)
            }
            """.trimIndent() + "\n\n" + subprojectScriptTail,
        )
        return projectDir
    }

    /** The subproject's generated POM and the build output, with no owner in the environment. */
    private fun generateSubprojectPomAndOutput(projectDir: File, vararg extraArguments: String): Pair<String, String> {
        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments(":sample-core:generatePomFileForMavenJavaPublication", *extraArguments)
            .withEnvironment(environmentWithoutConventionsOverrides(emptyMap()))
            .withPluginClasspath()
            .build()
        return projectDir.resolve("sample-core/build/publications/mavenJava/pom-default.xml").readText() to result.output
    }

    @Test
    fun publishingGithubOwnerEnvironmentOverridesProperty() {
        val projectDir = tempDir.resolve("publishing-owner-env-precedence").toFile()
        projectDir.mkdirs()
        writeFile(
            projectDir,
            "gradle.properties",
            """
            leanish.conventions.basePackage=io.github.leanish
            leanish.conventions.publishing.githubOwner=property-owner
            """.trimIndent(),
        )

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"publishing-owner-env-precedence\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }

            group = "io.github.group-owner"
            version = "1.0.0"
            description = "publishing owner env precedence"
            """.trimIndent(),
        )

        GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("generatePomFileForMavenJavaPublication")
            .withEnvironment(environmentWithoutConventionsOverrides(
                mapOf("GITHUB_REPOSITORY_OWNER" to "env-owner"),
            ))
            .withPluginClasspath()
            .build()

        val generatedPom = projectDir.resolve("build/publications/mavenJava/pom-default.xml").readText()
        assertThat(generatedPom)
            .contains("<url>https://github.com/env-owner/publishing-owner-env-precedence</url>")
            .contains("<id>env-owner</id>")
            .doesNotContain("property-owner")
    }

    @Test
    fun publishingOwnerFallsBackToAGroupSetAfterThePluginsBlock() {
        val projectDir = projectWithGroup("group-after-plugins", "io.github.group-owner")

        val (pom, output) = generatePomAndOutput(projectDir, "tasks", "--all")

        assertThat(projectUrl(pom)).isEqualTo("https://github.com/group-owner/group-after-plugins")
        assertThat(pom)
            .contains("<id>group-owner</id>")
            .contains("<connection>scm:git:https://github.com/group-owner/group-after-plugins.git</connection>")
        assertThat(output).contains("publishMavenJavaPublicationToGitHubPackagesRepository")
    }

    @Test
    fun publishingWithoutAnyOwnerHasNoGithubMetadataOrRepository() {
        val projectDir = projectWithGroup("no-owner", "com.example")

        val (pom, output) = generatePomAndOutput(projectDir, "tasks", "--all")

        assertThat(pom).doesNotContain("github.com").contains("<name>no-owner</name>")
        assertThat(output).doesNotContain("GitHubPackagesRepository")
    }

    @Test
    fun publishesNoLicenseUnlessTheProjectDeclaresOne() {
        val projectDir = projectWithGroup("no-license", "io.github.group-owner")

        val (pom, _) = generatePomAndOutput(projectDir)

        assertThat(pom).doesNotContain("<license")
    }

    @Test
    fun publishesOnlyTheLicenseTheProjectDeclares() {
        val projectDir = projectWithGroup(
            "own-license",
            "io.github.group-owner",
            buildScriptTail = """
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
            """.trimIndent(),
        )

        val (pom, _) = generatePomAndOutput(projectDir)

        assertThat(pom)
            .containsOnlyOnce("<license>")
            .contains("<name>Apache-2.0</name>")
            .contains("<url>https://www.apache.org/licenses/LICENSE-2.0</url>")
    }

    @Test
    fun configuredDeveloperIsPublishedWithoutAnyOwner() {
        val projectDir = projectWithGroup("developer-without-owner", "com.example")
        projectDir.resolve("gradle.properties").appendText(
            "\n" + """
            leanish.conventions.publishing.developer.id=dev-id
            leanish.conventions.publishing.developer.name=Dev Name
            leanish.conventions.publishing.developer.url=https://example.com/dev
            """.trimIndent(),
        )

        val (pom, _) = generatePomAndOutput(projectDir)

        assertThat(pom)
            .contains("<id>dev-id</id>")
            .contains("<name>Dev Name</name>")
            .contains("<url>https://example.com/dev</url>")
            .doesNotContain("github.com")
    }

    @Test
    fun theGroupOwnerPathReusesTheConfigurationCache() {
        val projectDir = projectWithGroup("group-owner-configuration-cache", "io.github.group-owner")

        generatePomAndOutput(projectDir, "--configuration-cache")
        projectDir.resolve("build/publications").deleteRecursively()
        val (pom, output) = generatePomAndOutput(projectDir, "--configuration-cache")

        assertThat(output).contains("Reusing configuration cache.")
        assertThat(pom).contains("<id>group-owner</id>")
        assertThat(projectUrl(pom)).isEqualTo("https://github.com/group-owner/group-owner-configuration-cache")
    }

    @Test
    fun aGroupOwnersRepositoryCanBeReconfiguredWithConfigureEach() {
        val projectDir = projectWithGroup(
            "group-owner-repository-override",
            "io.github.group-owner",
            buildScriptTail = """
                publishing.repositories.withType<MavenArtifactRepository>()
                    .matching { it.name == "GitHubPackages" }
                    .configureEach { url = uri("https://maven.example/override") }

                // Registered after the conventions' own afterEvaluate, so it sees the repository they add.
                afterEvaluate {
                    val repository = publishing.repositories.getByName("GitHubPackages") as MavenArtifactRepository
                    println("GitHubPackages URL: " + repository.url)
                }
            """.trimIndent(),
        )

        val (_, output) = generatePomAndOutput(projectDir)

        assertThat(output).contains("GitHubPackages URL: https://maven.example/override")
    }

    /** A project whose build script sets `group` after `plugins {}`, as build scripts usually do. */
    private fun projectWithGroup(name: String, group: String, buildScriptTail: String = ""): File {
        val projectDir = tempDir.resolve(name).toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)
        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"$name\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }

            group = "$group"
            version = "1.0.0"
            """.trimIndent() + "\n\n" + buildScriptTail,
        )
        return projectDir
    }

    /** The generated POM and the build output, with no owner in the environment. */
    private fun generatePomAndOutput(projectDir: File, vararg extraArguments: String): Pair<String, String> {
        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("generatePomFileForMavenJavaPublication", *extraArguments)
            .withEnvironment(environmentWithoutConventionsOverrides(emptyMap()))
            .withPluginClasspath()
            .build()
        return projectDir.resolve("build/publications/mavenJava/pom-default.xml").readText() to result.output
    }

    /** The POM's top-level `project/url`; the SCM URL carries the same value, so a text search can't tell them apart. */
    private fun projectUrl(pom: String): String =
        evaluate(pom, "/*[local-name()='project']/*[local-name()='url']")

    private fun scmUrl(pom: String): String =
        evaluate(pom, "/*[local-name()='project']/*[local-name()='scm']/*[local-name()='url']")

    private fun evaluate(pom: String, xpath: String): String {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(InputSource(StringReader(pom)))
        return XPathFactory.newInstance().newXPath().evaluate(xpath, document)
    }

    @Test
    fun publishingOwnerConventionEnvironmentOverridesProperty() {
        val projectDir = tempDir.resolve("publishing-owner-convention-env-precedence").toFile()
        projectDir.mkdirs()
        writeFile(
            projectDir,
            "gradle.properties",
            """
            leanish.conventions.basePackage=io.github.leanish
            leanish.conventions.publishing.githubOwner=property-owner
            """.trimIndent(),
        )

        writeFile(
            projectDir,
            "settings.gradle.kts",
            "rootProject.name = \"publishing-owner-convention-env-precedence\"",
        )
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }

            group = "io.github.group-owner"
            version = "1.0.0"
            description = "publishing owner convention env precedence"
            """.trimIndent(),
        )

        GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("generatePomFileForMavenJavaPublication")
            .withEnvironment(environmentWithoutConventionsOverrides(
                mapOf(
                    "JAVA_CONVENTIONS_PUBLISHING_GITHUB_OWNER" to "env-owner",
                ),
            ))
            .withPluginClasspath()
            .build()

        val generatedPom = projectDir.resolve("build/publications/mavenJava/pom-default.xml").readText()
        assertThat(generatedPom)
            .contains("<url>https://github.com/env-owner/publishing-owner-convention-env-precedence</url>")
            .contains("<id>env-owner</id>")
            .doesNotContain("property-owner")
    }

    @Test
    fun publishingDeveloperEnvironmentOverridesProperties() {
        val projectDir = tempDir.resolve("publishing-developer-env-precedence").toFile()
        projectDir.mkdirs()
        writeFile(
            projectDir,
            "gradle.properties",
            """
            leanish.conventions.basePackage=io.github.leanish
            leanish.conventions.publishing.githubOwner=acme
            leanish.conventions.publishing.developer.id=property-id
            leanish.conventions.publishing.developer.name=Property Name
            leanish.conventions.publishing.developer.url=https://example.com/property
            """.trimIndent(),
        )

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"publishing-developer-env-precedence\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }

            group = "io.github.acme"
            version = "1.2.3"
            description = "Publishing developer env precedence"
            """.trimIndent(),
        )

        GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("generatePomFileForMavenJavaPublication")
            .withEnvironment(environmentWithoutConventionsOverrides(
                mapOf(
                    PUBLISHING_DEVELOPER_ID_ENV to "env-id",
                    PUBLISHING_DEVELOPER_NAME_ENV to "Env Name",
                    PUBLISHING_DEVELOPER_URL_ENV to "https://example.com/env",
                ),
            ))
            .withPluginClasspath()
            .build()

        val generatedPom = projectDir.resolve("build/publications/mavenJava/pom-default.xml").readText()
        assertThat(generatedPom)
            .contains("<id>env-id</id>")
            .contains("<name>Env Name</name>")
            .contains("<url>https://example.com/env</url>")
            .doesNotContain("property-id")
            .doesNotContain("Property Name")
            .doesNotContain("https://example.com/property")
    }

    @Test
    fun fillsMissingPublishingDeveloperFieldsFromResolvedGithubOwner() {
        val projectDir = tempDir.resolve("publishing-developer-partial").toFile()
        projectDir.mkdirs()
        writeFile(
            projectDir,
            "gradle.properties",
            """
            leanish.conventions.basePackage=io.github.leanish
            leanish.conventions.publishing.githubOwner=acme
            leanish.conventions.publishing.developer.id=partial-id
            """.trimIndent(),
        )

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"publishing-developer-partial\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }

            group = "io.github.acme"
            version = "1.0.0"
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments(
                "generatePomFileForMavenJavaPublication",
            )
            .withEnvironment(environmentWithoutConventionsOverrides())
            .withPluginClasspath()
            .build()

        assertThat(result.output).contains("BUILD SUCCESSFUL")

        val generatedPom = projectDir.resolve("build/publications/mavenJava/pom-default.xml").readText()
        assertThat(generatedPom)
            .contains("<id>partial-id</id>")
            .contains("<name>acme</name>")
            .contains("<url>https://github.com/acme</url>")
    }

    @Test
    fun composesPublishingDeveloperFieldsFromEnvPropertyAndInference() {
        val projectDir = tempDir.resolve("publishing-developer-composed").toFile()
        projectDir.mkdirs()
        writeFile(
            projectDir,
            "gradle.properties",
            """
            leanish.conventions.basePackage=io.github.leanish
            leanish.conventions.publishing.githubOwner=acme
            leanish.conventions.publishing.developer.id=property-id
            """.trimIndent(),
        )

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"publishing-developer-composed\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }

            group = "io.github.acme"
            version = "1.0.0"
            """.trimIndent(),
        )

        val environment = environmentWithoutConventionsOverrides(
            mapOf(PUBLISHING_DEVELOPER_NAME_ENV to "Env Name"),
        )

        GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("generatePomFileForMavenJavaPublication")
            .withEnvironment(environment)
            .withPluginClasspath()
            .build()

        val generatedPom = projectDir.resolve("build/publications/mavenJava/pom-default.xml").readText()
        assertThat(generatedPom)
            .contains("<id>property-id</id>")
            .contains("<name>Env Name</name>")
            .contains("<url>https://github.com/acme</url>")
            .doesNotContain("must be configured together")
    }

    @Test
    fun githubPackagesCredentialsEnvironmentOverridesProperties() {
        val projectDir = tempDir.resolve("publishing-credentials-env-precedence").toFile()
        projectDir.mkdirs()
        writeFile(
            projectDir,
            "gradle.properties",
            """
            leanish.conventions.basePackage=io.github.leanish
            leanish.conventions.publishing.githubOwner=acme
            gpr.user=property-user
            gpr.key=property-token
            """.trimIndent(),
        )

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"publishing-credentials-env-precedence\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            $$"""
            import org.gradle.api.artifacts.repositories.MavenArtifactRepository
            import org.gradle.api.credentials.PasswordCredentials
            import org.gradle.api.publish.PublishingExtension

            plugins {
                id("io.github.leanish.java-conventions")
            }

            tasks.register("dumpGithubPackagesCredentials") {
                doLast {
                    val publishing = project.extensions.getByType(PublishingExtension::class.java)
                    val repository = publishing.repositories.findByName("GitHubPackages") as MavenArtifactRepository?
                    val credentials = repository?.credentials as PasswordCredentials?
                    println("githubPackagesUsername=${credentials?.username}")
                    println("githubPackagesPassword=${credentials?.password}")
                }
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("dumpGithubPackagesCredentials")
            .withEnvironment(environmentWithoutConventionsOverrides(
                mapOf(
                    "GITHUB_ACTOR" to "env-user",
                    "GITHUB_TOKEN" to "env-token",
                ),
            ))
            .withPluginClasspath()
            .build()

        assertThat(result.output)
            .contains("githubPackagesUsername=env-user")
            .contains("githubPackagesPassword=env-token")
            .doesNotContain("property-user")
            .doesNotContain("property-token")
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "   "])
    fun blankGithubCredentialVariablesFallBackToProperties(blank: String) {
        val projectDir = tempDir.resolve("publishing-credentials-blank-env").toFile()
        writeCredentialsDumpBuild(projectDir, "gpr.user=property-user\ngpr.key=property-token")

        val result = credentialsDumpRunner(projectDir, mapOf("GITHUB_ACTOR" to blank, "GITHUB_TOKEN" to blank)).build()

        assertThat(result.output)
            .contains("githubPackagesUsername=property-user")
            .contains("githubPackagesPassword=property-token")
    }

    @Test
    fun blankGithubCredentialVariablesWithoutPropertiesLeaveCredentialsUnset() {
        val projectDir = tempDir.resolve("publishing-credentials-blank-env-no-properties").toFile()
        writeCredentialsDumpBuild(projectDir, "")

        val result = credentialsDumpRunner(projectDir, mapOf("GITHUB_ACTOR" to "", "GITHUB_TOKEN" to " ")).build()

        assertThat(result.output)
            .contains("githubPackagesUsername=null")
            .contains("githubPackagesPassword=null")
    }

    @Test
    fun blankCredentialPropertiesStillFail() {
        val projectDir = tempDir.resolve("publishing-credentials-blank-property").toFile()
        writeCredentialsDumpBuild(projectDir, "gpr.key=   ")

        val result = credentialsDumpRunner(projectDir, mapOf("GITHUB_TOKEN" to "")).buildAndFail()

        assertThat(result.output).contains("Property 'gpr.key' must not be blank")
    }

    @Test
    fun blankGithubRepositoryOwnerFallsThroughToTheConventionsOwnerVariable() {
        val projectDir = tempDir.resolve("publishing-owner-blank-env").toFile()
        writePublishingOwnerBuild(projectDir, ownerProperty = "property-owner")

        generatePom(projectDir, mapOf("GITHUB_REPOSITORY_OWNER" to "", "JAVA_CONVENTIONS_PUBLISHING_GITHUB_OWNER" to "env-owner"))

        assertThat(projectDir.resolve("build/publications/mavenJava/pom-default.xml").readText())
            .contains("<url>https://github.com/env-owner/publishing-owner-blank-env</url>")
            .doesNotContain("property-owner")
    }

    @Test
    fun blankGithubRepositoryOwnerFallsThroughToTheOwnerProperty() {
        val projectDir = tempDir.resolve("publishing-owner-blank-env-property").toFile()
        writePublishingOwnerBuild(projectDir, ownerProperty = "property-owner")

        generatePom(projectDir, mapOf("GITHUB_REPOSITORY_OWNER" to " "))

        assertThat(projectDir.resolve("build/publications/mavenJava/pom-default.xml").readText())
            .contains("<url>https://github.com/property-owner/publishing-owner-blank-env-property</url>")
    }

    @Test
    fun blankGithubRepositoryOwnerFallsThroughToTheGroup() {
        val projectDir = tempDir.resolve("publishing-owner-blank-env-group").toFile()
        writePublishingOwnerBuild(projectDir, ownerProperty = null)

        generatePom(projectDir, mapOf("GITHUB_REPOSITORY_OWNER" to ""))

        assertThat(projectDir.resolve("build/publications/mavenJava/pom-default.xml").readText())
            .contains("<url>https://github.com/group-owner/publishing-owner-blank-env-group</url>")
    }

    @Test
    fun blankConventionsVariableFailsNamingTheVariable() {
        val projectDir = tempDir.resolve("base-package-blank-env").toFile()
        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"base-package-blank-env\"")
        writeFile(projectDir, "build.gradle.kts", "plugins {\n    id(\"io.github.leanish.java-conventions\")\n}\n")
        writeFile(projectDir, "src/main/java/com/acme/app/App.java", "package com.acme.app;\n\npublic class App {}\n")

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("compileJava", "--dry-run")
            .withEnvironment(environmentWithoutConventionsOverrides(mapOf("JAVA_CONVENTIONS_BASE_PACKAGE" to " ")))
            .withPluginClasspath()
            .buildAndFail()

        assertThat(result.output).contains(
            "Environment variable 'JAVA_CONVENTIONS_BASE_PACKAGE' (for property 'leanish.conventions.basePackage') " +
                "must not be blank",
        )
    }

    /** A project whose GitHub Packages repository is configured (owner `acme`), with a task printing its credentials. */
    private fun writeCredentialsDumpBuild(projectDir: File, credentialProperties: String) {
        writeFile(
            projectDir,
            "gradle.properties",
            "leanish.conventions.basePackage=io.github.leanish\nleanish.conventions.publishing.githubOwner=acme\n" +
                credentialProperties,
        )
        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"${projectDir.name}\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            $$"""
            import org.gradle.api.artifacts.repositories.MavenArtifactRepository
            import org.gradle.api.credentials.PasswordCredentials
            import org.gradle.api.publish.PublishingExtension

            plugins {
                id("io.github.leanish.java-conventions")
            }

            tasks.register("dumpGithubPackagesCredentials") {
                doLast {
                    val publishing = project.extensions.getByType(PublishingExtension::class.java)
                    val repository = publishing.repositories.findByName("GitHubPackages") as MavenArtifactRepository?
                    val credentials = repository?.credentials as PasswordCredentials?
                    println("githubPackagesUsername=${credentials?.username}")
                    println("githubPackagesPassword=${credentials?.password}")
                }
            }
            """.trimIndent(),
        )
    }

    private fun credentialsDumpRunner(projectDir: File, environment: Map<String, String>): GradleRunner {
        return GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("dumpGithubPackagesCredentials")
            .withEnvironment(environmentWithoutConventionsOverrides(environment))
            .withPluginClasspath()
    }

    private fun writePublishingOwnerBuild(projectDir: File, ownerProperty: String?) {
        // The group comes from gradle.properties, so it is set before the plugin reads it.
        writeFile(
            projectDir,
            "gradle.properties",
            "leanish.conventions.basePackage=io.github.leanish\ngroup=io.github.group-owner\nversion=1.0.0\n" +
                (ownerProperty?.let { "leanish.conventions.publishing.githubOwner=$it\n" } ?: ""),
        )
        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"${projectDir.name}\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }
            """.trimIndent(),
        )
    }

    private fun generatePom(projectDir: File, environment: Map<String, String>) {
        GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("generatePomFileForMavenJavaPublication")
            .withEnvironment(environmentWithoutConventionsOverrides(environment))
            .withPluginClasspath()
            .build()
    }

    @Test
    fun canDisablePublishingConventionsWithProperty() {
        val projectDir = tempDir.resolve("publishing-conventions-disabled").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"publishing-disabled\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }
            """.trimIndent(),
        )

        val tasksResult = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments(
                "-Pleanish.conventions.publishing.enabled=false",
                "tasks",
                "--all",
            )
            .withPluginClasspath()
            .build()

        assertThat(tasksResult.output)
            .doesNotContain("publishMavenJavaPublicationToMavenLocal")
            .doesNotContain("publishMavenJavaPublicationToGitHubPackagesRepository")
    }

    @Test
    fun publishingEnabledEnvironmentOverridesProperty() {
        val projectDir = tempDir.resolve("publishing-conventions-disabled-env").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"publishing-disabled-env\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }
            """.trimIndent(),
        )

        val tasksResult = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments(
                "-Pleanish.conventions.publishing.enabled=true",
                "tasks",
                "--all",
            )
            .withEnvironment(environmentWithoutConventionsOverrides(
                mapOf(
                    "JAVA_CONVENTIONS_PUBLISHING_ENABLED" to "false",
                ),
            ))
            .withPluginClasspath()
            .build()

        assertThat(tasksResult.output)
            .doesNotContain("publishMavenJavaPublicationToMavenLocal")
            .doesNotContain("publishMavenJavaPublicationToGitHubPackagesRepository")
    }

    @Test
    fun canDisableGithubPackagesPublishingWithPropertyWhileKeepingMavenPublishEnabled() {
        val projectDir = tempDir.resolve("publishing-github-packages-disabled").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"publishing-github-packages-disabled\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }
            """.trimIndent(),
        )

        val tasksResult = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments(
                "-Pleanish.conventions.publishing.githubPackages.enabled=false",
                "tasks",
                "--all",
            )
            .withPluginClasspath()
            .build()

        assertThat(tasksResult.output)
            .contains("publishMavenJavaPublicationToMavenLocal")
            .doesNotContain("publishMavenJavaPublicationToGitHubPackagesRepository")
    }

    @Test
    fun failsFastWhenGithubPackagesRepositoryIsNotMaven() {
        val projectDir = tempDir.resolve("publishing-github-packages-non-maven").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"publishing-github-packages-non-maven\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            $$"""
            plugins {
                id("io.github.leanish.java-conventions") apply false
                id("maven-publish")
            }

            group = "io.github.acme"
            version = "1.0.0"

            publishing {
                repositories {
                    ivy {
                        name = "GitHubPackages"
                        url = uri(layout.buildDirectory.dir("fake-ivy-repo"))
                    }
                }
            }

            apply(plugin = "io.github.leanish.java-conventions")
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("tasks", "--all")
            .withEnvironment(environmentWithoutConventionsOverrides())
            .withPluginClasspath()
            .buildAndFail()

        assertThat(result.output)
            .contains("Repository 'GitHubPackages' exists but is not a MavenArtifactRepository")
    }

    @Test
    fun appliesLicenseHeaderWhenLicenseHeaderFileExists() {
        val projectDir = tempDir.resolve("license-header").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"license-header\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }
            """.trimIndent(),
        )
        writeFile(
            projectDir,
            "LICENSE_HEADER",
            """
            /*
             * Custom License Header
             */

            """.trimIndent(),
        )
        writeFile(
            projectDir,
            "src/main/java/io/github/leanish/sample/Sample.java",
            """
            package io.github.leanish.sample;

            public class Sample {
                public String value() {
                    return "ok";
                }
            }
            """.trimIndent(),
        )

        GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("spotlessApply")
            .withPluginClasspath()
            .build()

        val formattedSource =
            projectDir.resolve("src/main/java/io/github/leanish/sample/Sample.java").readText()
        assertThat(formattedSource)
            .contains("Custom License Header")
            .contains("package io.github.leanish.sample;")
    }

    @Test
    fun skipsLicenseHeaderWhenLicenseHeaderFileIsMissing() {
        val projectDir = tempDir.resolve("license-header-disabled").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"license-header-disabled\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }
            """.trimIndent(),
        )
        writeFile(
            projectDir,
            "src/main/java/io/github/leanish/sample/Sample.java",
            """
            package io.github.leanish.sample;

            public class Sample {
                public String value() {
                    return "ok";
                }
            }
            """.trimIndent(),
        )

        GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("spotlessApply")
            .withPluginClasspath()
            .build()

        val formattedSource =
            projectDir.resolve("src/main/java/io/github/leanish/sample/Sample.java").readText()
        assertThat(formattedSource)
            .doesNotContain("Licensed under the MIT License.")
            .contains("package io.github.leanish.sample;")
    }

    @Test
    fun pitestDefaultsAreApplied() {
        val projectDir = tempDir.resolve("pitest-defaults").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"pitest-defaults\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            $$"""
            import info.solidsoft.gradle.pitest.PitestPluginExtension

            plugins {
                id("io.github.leanish.java-conventions")
            }

            tasks.register("dumpPitestConventions") {
                doLast {
                    val pitest = project.extensions.getByType(PitestPluginExtension::class.java)
                    println("pitestTaskPresent=${project.tasks.findByName("pitest") != null}")
                    println("pitestVersion=${pitest.pitestVersion.get()}")
                    println("pitestJunit5PluginVersion=${pitest.junit5PluginVersion.get()}")
                    println("pitestTargetClasses=${pitest.targetClasses.get()}")
                    println("pitestTargetTests=${pitest.targetTests.get()}")
                    println("pitestExcludedGroups=${pitest.excludedGroups.get()}")
                    println("pitestThreads=${pitest.threads.get()}")
                    println("pitestOutputFormats=${pitest.outputFormats.get().sorted()}")
                    println("pitestTimestampedReports=${pitest.timestampedReports.get()}")
                    println("pitestMutationThreshold=${pitest.mutationThreshold.get()}")
                    println("checkDependsOnPitest=${project.tasks.getByName("check").taskDependencies.getDependencies(null).any { it.name == "pitest" }}")
                }
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("dumpPitestConventions")
            .withPluginClasspath()
            .build()

        assertThat(result.output)
            .contains("pitestTaskPresent=true")
            .contains("pitestVersion=${ConventionVersions.PITEST}")
            .contains("pitestJunit5PluginVersion=${ConventionVersions.PITEST_JUNIT5_PLUGIN}")
            .contains("pitestTargetClasses=[io.github.leanish.*]")
            .contains("pitestTargetTests=[io.github.leanish.*]")
            .contains("pitestExcludedGroups=[]")
            .contains("pitestThreads=${Runtime.getRuntime().availableProcessors()}")
            .contains("pitestOutputFormats=[HTML, XML]")
            .contains("pitestTimestampedReports=false")
            .contains("pitestMutationThreshold=95")
            .contains("checkDependsOnPitest=false")
    }

    @Test
    fun pitestOverridesAreApplied() {
        val projectDir = tempDir.resolve("pitest-overrides").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"pitest-overrides\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            $$"""
            plugins {
                id("io.github.leanish.java-conventions")
            }

            pitest {
                targetClasses = listOf("io.github.leanish.core.*")
                threads = 2
                mutationThreshold = 90
            }

            tasks.register("dumpPitestConventions") {
                doLast {
                    println("pitestTargetClasses=${pitest.targetClasses.get()}")
                    println("pitestTargetTests=${pitest.targetTests.get()}")
                    println("pitestThreads=${pitest.threads.get()}")
                    println("pitestMutationThreshold=${pitest.mutationThreshold.get()}")
                }
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("dumpPitestConventions")
            .withPluginClasspath()
            .build()

        assertThat(result.output)
            .contains("pitestTargetClasses=[io.github.leanish.core.*]")
            .contains("pitestTargetTests=[io.github.leanish.*]")
            .contains("pitestThreads=2")
            .contains("pitestMutationThreshold=90")
    }

    @Test
    fun consumerCanKeepApplyingPitestPluginWithVersion() {
        val projectDir = tempDir.resolve("pitest-explicit-plugin").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"pitest-explicit-plugin\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            $$"""
            plugins {
                id("io.github.leanish.java-conventions")
                id("info.solidsoft.pitest") version "$${ConventionVersions.PITEST_GRADLE_PLUGIN}"
            }

            pitest {
                mutationThreshold = 95
            }

            tasks.register("dumpPitestConventions") {
                doLast {
                    println("pitestVersion=${pitest.pitestVersion.get()}")
                    println("pitestTargetClasses=${pitest.targetClasses.get()}")
                    println("pitestMutationThreshold=${pitest.mutationThreshold.get()}")
                }
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("dumpPitestConventions")
            .withPluginClasspath()
            .build()

        assertThat(result.output)
            .contains("pitestVersion=${ConventionVersions.PITEST}")
            .contains("pitestTargetClasses=[io.github.leanish.*]")
            .contains("pitestMutationThreshold=95")
    }

    @Test
    fun pitestCanBeDisabledWithProperty() {
        val projectDir = tempDir.resolve("pitest-disabled").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)
        writePitestPresenceBuild(projectDir)

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments(
                "-Pleanish.conventions.pitest.enabled=false",
                "dumpPitestPresence",
            )
            .withEnvironment(environmentWithoutConventionsOverrides())
            .withPluginClasspath()
            .build()

        assertThat(result.output)
            .contains("pitestPluginApplied=false")
            .contains("pitestTaskPresent=false")
    }

    @Test
    fun pitestEnabledEnvironmentOverridesProperty() {
        val projectDir = tempDir.resolve("pitest-disabled-env").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)
        writePitestPresenceBuild(projectDir)

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments(
                "-Pleanish.conventions.pitest.enabled=true",
                "dumpPitestPresence",
            )
            .withEnvironment(environmentWithoutConventionsOverrides(
                mapOf(
                    "JAVA_CONVENTIONS_PITEST_ENABLED" to "false",
                ),
            ))
            .withPluginClasspath()
            .build()

        assertThat(result.output)
            .contains("pitestPluginApplied=false")
            .contains("pitestTaskPresent=false")
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun disabledPitestConventionsLeaveExplicitlyAppliedPluginUnconfigured(pitestPluginFirst: Boolean) {
        val projectDir = tempDir.resolve("pitest-disabled-explicit-$pitestPluginFirst").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        val pluginRequests = listOf(
            "id(\"info.solidsoft.pitest\") version \"${ConventionVersions.PITEST_GRADLE_PLUGIN}\"",
            "id(\"io.github.leanish.java-conventions\")",
        ).let { requests -> if (pitestPluginFirst) requests else requests.reversed() }
        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"pitest-disabled-explicit\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            $$"""
            plugins {
                $${pluginRequests[0]}
                $${pluginRequests[1]}
            }

            tasks.register("dumpPitestConventions") {
                doLast {
                    println("pitestTaskPresent=${project.tasks.findByName("pitest") != null}")
                    println("pitestVersion=${pitest.pitestVersion.orNull}")
                    println("pitestMutationThresholdPresent=${pitest.mutationThreshold.isPresent}")
                }
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments(
                "-Pleanish.conventions.pitest.enabled=false",
                "dumpPitestConventions",
            )
            .withEnvironment(environmentWithoutConventionsOverrides())
            .withPluginClasspath()
            .build()

        assertThat(result.output)
            .contains("pitestTaskPresent=true")
            .doesNotContain("pitestVersion=${ConventionVersions.PITEST}")
            .contains("pitestMutationThresholdPresent=false")
    }

    @Test
    fun pitestRunsMutationAnalysisAndHonorsExcludeTags() {
        val projectDir = tempDir.resolve("pitest-run").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"pitest-run\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }
            """.trimIndent(),
        )
        writeFile(
            projectDir,
            "src/main/java/io/github/leanish/sample/Signs.java",
            """
            package io.github.leanish.sample;

            public final class Signs {
                public boolean isPositive(int value) {
                    return value > 0;
                }
            }
            """.trimIndent(),
        )
        writeFile(
            projectDir,
            "src/test/java/io/github/leanish/sample/SignsTest.java",
            """
            package io.github.leanish.sample;

            import static org.assertj.core.api.Assertions.assertThat;

            import org.junit.jupiter.api.Tag;
            import org.junit.jupiter.api.Test;

            class SignsTest {
                @Test
                void detectsPositiveValues() {
                    Signs signs = new Signs();
                    assertThat(signs.isPositive(1)).isTrue();
                    assertThat(signs.isPositive(0)).isFalse();
                    assertThat(signs.isPositive(-1)).isFalse();
                }

                @Test
                @Tag("integration")
                void integrationTaggedTest() {
                    throw new IllegalStateException("integration-tagged tests must be excluded");
                }
            }
            """.trimIndent(),
        )

        GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments(
                "-DexcludeTags=integration",
                "pitest",
            )
            .withPluginClasspath()
            .build()

        val mutationsReport = projectDir.resolve("build/reports/pitest/mutations.xml")
        assertThat(mutationsReport).exists()
        assertThat(projectDir.resolve("build/reports/pitest/index.html")).exists()
        assertThat(mutationsReport.readText())
            .contains("<mutatedClass>io.github.leanish.sample.Signs</mutatedClass>")
            .contains("status='KILLED'")
            .doesNotContain("status='SURVIVED'")
            .doesNotContain("status='NO_COVERAGE'")
    }

    @Test
    fun pitestFailsBelowDefaultMutationThresholdUnlessOverridden() {
        val projectDir = tempDir.resolve("pitest-threshold").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"pitest-threshold\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }
            """.trimIndent(),
        )
        writeFile(
            projectDir,
            "src/main/java/io/github/leanish/sample/Signs.java",
            """
            package io.github.leanish.sample;

            public final class Signs {
                public boolean isPositive(int value) {
                    return value > 0;
                }
            }
            """.trimIndent(),
        )
        writeFile(
            projectDir,
            "src/test/java/io/github/leanish/sample/SignsTest.java",
            """
            package io.github.leanish.sample;

            import static org.assertj.core.api.Assertions.assertThat;

            import org.junit.jupiter.api.Test;

            class SignsTest {
                @Test
                void detectsAPositiveValue() {
                    assertThat(new Signs().isPositive(1)).isTrue();
                }
            }
            """.trimIndent(),
        )

        val failure = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("pitest")
            .withPluginClasspath()
            .buildAndFail()

        assertThat(failure.output)
            .contains("is below threshold of 95")

        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }

            pitest {
                mutationThreshold = 0
            }
            """.trimIndent(),
        )

        GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("pitest")
            .withPluginClasspath()
            .build()

        assertThat(projectDir.resolve("build/reports/pitest/mutations.xml").readText())
            .contains("status='SURVIVED'")
    }

    @Test
    fun checkstyleMainRunsOnCurrentGradleBaselineWhenPluginIsApplied() {
        val projectDir = tempDir.resolve("checkstyle-gradle-baseline").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"checkstyle-gradle-baseline\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }
            """.trimIndent(),
        )
        writeFile(
            projectDir,
            "src/main/java/io/github/leanish/sample/Sample.java",
            """
            package io.github.leanish.sample;

            /** Sample type. */
            public class Sample {
                /** Returns a stable value. */
                public String value() {
                    return "ok";
                }
            }
            """.trimIndent(),
        )

        GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("checkstyleMain")
            .withPluginClasspath()
            .build()

        assertThat(projectDir.resolve("build/generated/checkstyle/checkstyle.xml")).exists()
        assertThat(projectDir.resolve("build/generated/checkstyle/suppressions.xml")).exists()
    }

    @Test
    fun writeCheckstyleConfigUsesProjectFilesWhenPresent() {
        val projectDir = tempDir.resolve("checkstyle-project-files").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"checkstyle-project-files\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }
            """.trimIndent(),
        )

        val customCheckstyle = "<module name=\"Checker\"><module name=\"TreeWalker\"/></module>"
        val customSuppressions = "<suppressions><suppress files=\".*\"/></suppressions>"
        writeFile(projectDir, "config/checkstyle/checkstyle.xml", customCheckstyle)
        writeFile(projectDir, "config/checkstyle/suppressions.xml", customSuppressions)

        GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("writeCheckstyleConfig")
            .withPluginClasspath()
            .build()

        val generatedCheckstyle = projectDir.resolve("build/generated/checkstyle/checkstyle.xml").readText()
        val generatedSuppressions = projectDir.resolve("build/generated/checkstyle/suppressions.xml").readText()

        assertThat(generatedCheckstyle).isEqualTo(customCheckstyle)
        assertThat(generatedSuppressions).isEqualTo(customSuppressions)
    }

    @Test
    fun writeCheckstyleConfigFallsBackToBundledFilesWhenProjectFilesAreMissing() {
        val projectDir = tempDir.resolve("checkstyle-bundled-fallback").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"checkstyle-bundled-fallback\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }
            """.trimIndent(),
        )

        GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("writeCheckstyleConfig")
            .withPluginClasspath()
            .build()

        val generatedCheckstyle = projectDir.resolve("build/generated/checkstyle/checkstyle.xml").readText()
        val generatedSuppressions = projectDir.resolve("build/generated/checkstyle/suppressions.xml").readText()

        assertThat(generatedCheckstyle).contains("<module name=\"Checker\">")
        assertThat(generatedSuppressions).contains("<suppressions>")
    }

    @Test
    fun generatedCheckstyleFilesAreNotPackagedInJar() {
        val projectDir = tempDir.resolve("checkstyle-not-packaged").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"checkstyle-not-packaged\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }
            """.trimIndent(),
        )
        writeFile(
            projectDir,
            "config/checkstyle/checkstyle.xml",
            "<module name=\"Checker\"><module name=\"Regexp\"/></module>",
        )
        writeFile(
            projectDir,
            "config/checkstyle/suppressions.xml",
            "<suppressions><suppress files=\"generated\"/></suppressions>",
        )

        GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("writeCheckstyleConfig", "jar")
            .withPluginClasspath()
            .build()

        val generatedCheckstyle = projectDir.resolve("build/generated/checkstyle/checkstyle.xml")
        val generatedSuppressions = projectDir.resolve("build/generated/checkstyle/suppressions.xml")
        assertThat(generatedCheckstyle).exists()
        assertThat(generatedSuppressions).exists()

        val jarFiles = projectDir.resolve("build/libs")
            .listFiles { _, name -> name.endsWith(".jar") }
            ?.toList()
            .orEmpty()
        assertThat(jarFiles).hasSize(1)
        val jarFile = jarFiles.single()

        val jarEntries = mutableListOf<String>()
        JarFile(jarFile).use { jar ->
            val entries = jar.entries()
            while (entries.hasMoreElements()) {
                jarEntries.add(entries.nextElement().name)
            }
        }

        assertThat(jarEntries)
            .doesNotContain("generated/checkstyle/checkstyle.xml")
            .doesNotContain("generated/checkstyle/suppressions.xml")
            .doesNotContain("checkstyle.xml")
            .doesNotContain("suppressions.xml")
    }

    @Test
    fun customPreCommitHookIsUsedWhenPresent() {
        val projectDir = tempDir.resolve("hooks").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"test-hooks\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }
            """.trimIndent(),
        )

        initGitRepository(projectDir)
        val gitHooksDir = projectDir.resolve(".git/hooks")
        val customHook = projectDir.resolve("scripts/git-hooks/pre-commit")
        customHook.parentFile.mkdirs()
        customHook.writeText("custom-hook")

        GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("installGitHooks")
            .withEnvironment(environmentWithoutConventionsOverrides())
            .withPluginClasspath()
            .build()

        val installedHook = gitHooksDir.resolve("pre-commit")
        assertThat(installedHook.readText()).isEqualTo("custom-hook")
    }

    @Test
    fun bundledPreCommitHookIsUsedWhenNoCustomHookIsPresent() {
        val projectDir = tempDir.resolve("bundled-hooks").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"test-bundled-hooks\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }
            """.trimIndent(),
        )

        initGitRepository(projectDir)
        val gitHooksDir = projectDir.resolve(".git/hooks")

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("installGitHooks")
            .withEnvironment(environmentWithoutConventionsOverrides())
            .withPluginClasspath()
            .build()

        val installedHook = gitHooksDir.resolve("pre-commit")
        assertThat(installedHook.readText())
            .isEqualTo(loadBundledPreCommitHook())
        // setupProject relies on this line to report where the hook went. Compared canonically: the temp directory
        // can be reached through a symbolic link (macOS's /var).
        val installedPrefix = "Installed the pre-commit hook in "
        assertThat(result.output.lines())
            .anyMatch {
                it.startsWith(installedPrefix) &&
                    File(it.removePrefix(installedPrefix)).canonicalFile == installedHook.canonicalFile
            }
    }

    @Test
    fun installGitHooksKeepsAPreCommitHookItDidNotInstall() {
        val projectDir = tempDir.resolve("foreign-hook").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)
        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"test-foreign-hook\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }
            """.trimIndent(),
        )
        initGitRepository(projectDir)
        val foreignHook = projectDir.resolve(".git/hooks/pre-commit")
        foreignHook.writeText("#!/bin/sh\nexec another-tool\n")

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("installGitHooks")
            .withEnvironment(environmentWithoutConventionsOverrides())
            .withPluginClasspath()
            .build()

        assertThat(foreignHook).hasContent("#!/bin/sh\nexec another-tool\n")
        assertThat(result.output).contains("java-conventions didn't install it, or it was edited since")
    }

    @Test
    fun installGitHooksLeavesAConfiguredHooksPathAlone() {
        val projectDir = tempDir.resolve("configured-hooks-path").toFile()
        initGitRepository(projectDir)
        git(projectDir, "config", "core.hooksPath", ".githooks")
        writeRequiredConventionsProperties(projectDir)
        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"test-configured-hooks-path\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("installGitHooks", "--info")
            .withEnvironment(environmentWithoutConventionsOverrides())
            .withPluginClasspath()
            .build()

        assertThat(result.output).contains("Didn't install the pre-commit hook: core.hooksPath is set (\".githooks\")")
        assertThat(projectDir.resolve(".githooks")).doesNotExist()
        assertThat(projectDir.resolve(".git/hooks/pre-commit")).doesNotExist()
    }

    @Test
    fun setupProjectDoesNotClaimHooksWereInstalledWhenTheyWereNot() {
        val projectDir = tempDir.resolve("setup-with-hooks-path").toFile()
        initGitRepository(projectDir)
        git(projectDir, "config", "core.hooksPath", ".githooks")
        writeRequiredConventionsProperties(projectDir)
        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"test-setup-with-hooks-path\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("setupProject")
            .withEnvironment(environmentWithoutConventionsOverrides())
            .withPluginClasspath()
            .build()

        assertThat(projectDir.resolve(".git/hooks/pre-commit")).doesNotExist()
        assertThat(result.output)
            .contains("Project setup completed!")
            .doesNotContain("Git hooks installed in .git/hooks/")
    }

    @Test
    fun installGitHooksSkipsAHooksDirectoryLinkedToSomethingMissing() {
        val projectDir = tempDir.resolve("dangling-hooks-link").toFile()
        initGitRepository(projectDir)
        val missing = tempDir.resolve("outside/missing").toFile()
        projectDir.resolve(".git/hooks").deleteRecursively()
        java.nio.file.Files.createSymbolicLink(projectDir.resolve(".git/hooks").toPath(), missing.toPath())
        writeRequiredConventionsProperties(projectDir)
        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"test-dangling-hooks-link\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("installGitHooks")
            .withEnvironment(environmentWithoutConventionsOverrides())
            .withPluginClasspath()
            .build()

        assertThat(result.output).contains("Didn't install the pre-commit hook: the hooks directory").contains("which doesn't exist")
        assertThat(missing).doesNotExist()
    }

    @Test
    fun installGitHooksInALinkedWorktreeInstallsWhereGitRunsHooks() {
        val repository = tempDir.resolve("main-repository").toFile()
        initGitRepository(repository)
        val projectDir = tempDir.resolve("linked-worktree").toFile()
        git(repository, "worktree", "add", "-q", projectDir.path)
        writeRequiredConventionsProperties(projectDir)
        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"test-linked-worktree\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }
            """.trimIndent(),
        )
        val marker = tempDir.resolve("hook-ran").toFile()
        writeFile(projectDir, "scripts/git-hooks/pre-commit", "#!/bin/sh\ntouch '${marker.path}'\n")

        GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("installGitHooks")
            .withEnvironment(environmentWithoutConventionsOverrides())
            .withPluginClasspath()
            .build()
        git(projectDir, "commit", "-q", "--allow-empty", "-m", "runs the hook")

        assertThat(repository.resolve(".git/hooks/pre-commit")).exists()
        assertThat(marker).exists()
    }

    @Test
    fun installGitHooksIgnoresAnInheritedGitDirPointingElsewhere() {
        val foreignRepository = tempDir.resolve("foreign-repository").toFile()
        initGitRepository(foreignRepository)
        val projectDir = tempDir.resolve("inherited-git-dir").toFile()
        initGitRepository(projectDir)
        writeRequiredConventionsProperties(projectDir)
        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"test-inherited-git-dir\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("installGitHooks", "--info")
            .withEnvironment(environmentWithoutConventionsOverrides(mapOf("GIT_DIR" to foreignRepository.resolve(".git").path)))
            .withPluginClasspath()
            .build()

        assertThat(projectDir.resolve(".git/hooks/pre-commit")).describedAs(result.output).hasContent(loadBundledPreCommitHook())
        assertThat(foreignRepository.resolve(".git/hooks/pre-commit")).doesNotExist()
    }

    @Test
    fun spotlessOrdersImportsTheWayTheBundledCheckstyleConfigExpects() {
        val projectDir = tempDir.resolve("spotless-import-order").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)
        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"spotless-import-order\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }
            """.trimIndent(),
        )
        val source = projectDir.resolve("src/main/java/io/github/leanish/sample/Sample.java")
        writeFile(
            projectDir,
            "src/main/java/io/github/leanish/sample/Sample.java",
            """
            package io.github.leanish.sample;

            import lombok.Value;
            import com.google.errorprone.annotations.CheckReturnValue;
            import java.util.List;
            import static java.util.concurrent.TimeUnit.SECONDS;
            import org.jspecify.annotations.Nullable;
            import javax.annotation.processing.Generated;
            import static java.util.concurrent.TimeUnit.MINUTES;

            /** Sample type. */
            @Value
            @Generated("test")
            public class Sample {
                private final @Nullable String name;

                /** Returns the timeouts in seconds. */
                @CheckReturnValue
                public List<Long> timeouts() {
                    return List.of(SECONDS.toSeconds(1), MINUTES.toSeconds(1));
                }
            }
            """.trimIndent() + "\n",
        )

        GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("spotlessApply")
            .withPluginClasspath()
            .build()
        val ordered = source.readText()

        assertThat(ordered).contains(
            """
            import static java.util.concurrent.TimeUnit.MINUTES;
            import static java.util.concurrent.TimeUnit.SECONDS;

            import java.util.List;

            import javax.annotation.processing.Generated;

            import org.jspecify.annotations.Nullable;

            import com.google.errorprone.annotations.CheckReturnValue;

            import lombok.Value;
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("spotlessApply", "spotlessCheck", "checkstyleMain")
            .withPluginClasspath()
            .build()

        assertThat(source.readText()).isEqualTo(ordered)
        assertThat(result.task(":spotlessCheck")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        assertThat(result.task(":checkstyleMain")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
    }

    @Test
    fun projectCheckstyleConfigKeepsItsOwnImportOrder() {
        val projectDir = tempDir.resolve("spotless-import-order-project-config").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)
        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"spotless-import-order-project-config\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            """
            plugins {
                id("io.github.leanish.java-conventions")
            }
            """.trimIndent(),
        )
        writeFile(
            projectDir,
            "config/checkstyle/checkstyle.xml",
            """
            <?xml version="1.0"?>
            <!DOCTYPE module PUBLIC "-//Checkstyle//DTD Checkstyle Configuration 1.3//EN"
                "https://checkstyle.org/dtds/configuration_1_3.dtd">
            <module name="Checker">
                <module name="TreeWalker"/>
            </module>
            """.trimIndent(),
        )
        val unordered = """
            package io.github.leanish.sample;

            import lombok.Value;
            import java.util.List;

            @Value
            public class Sample {
                private final List<String> names;
            }
            """.trimIndent() + "\n"
        writeFile(projectDir, "src/main/java/io/github/leanish/sample/Sample.java", unordered)

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments("spotlessApply", "spotlessCheck")
            .withPluginClasspath()
            .build()

        assertThat(projectDir.resolve("src/main/java/io/github/leanish/sample/Sample.java").readText())
            .isEqualTo(unordered)
        assertThat(result.task(":spotlessCheck")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
    }

    @Test
    fun spotlessWaitsForTheCleanOfEveryProjectWithSpotless() {
        val projectDir = tempDir.resolve("spotless-after-clean").toFile()
        projectDir.mkdirs()
        writeRequiredConventionsProperties(projectDir)

        writeFile(
            projectDir,
            "settings.gradle.kts",
            "rootProject.name = \"spotless-after-clean\"\ninclude(\"formatted\", \"other\", \"spotless-alone\", \"without-spotless\")",
        )
        for (project in listOf("formatted", "other")) {
            writeFile(
                projectDir,
                "$project/build.gradle.kts",
                """
                plugins {
                    id("io.github.leanish.java-conventions")
                }
                """.trimIndent(),
            )
        }
        writeFile(projectDir, "spotless-alone/build.gradle.kts", "plugins { id(\"com.diffplug.spotless\") }")
        writeFile(projectDir, "without-spotless/build.gradle.kts", "")

        // One worker runs the tasks in the requested order unless something orders them.
        fun run(task: String, configurationCache: String) = GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments(":formatted:$task", ":other:clean", ":spotless-alone:clean", "--max-workers=1", configurationCache)
            .withPluginClasspath()
            .build()

        // The second run takes the order from the configuration cache.
        for (task in listOf("spotlessCheck", "spotlessApply")) {
            for (entry in listOf("stored", "reused")) {
                val result = run(task, "--configuration-cache")
                assertThat(result.output).contains("Configuration cache entry $entry.")
                assertThat(result.tasks.map { it.path }).containsSubsequence(":other:clean", ":formatted:spotlessJava")
                assertThat(result.tasks.map { it.path }).containsSubsequence(":spotless-alone:clean", ":formatted:spotlessJava")
            }
        }

        // Spotless' diagnose doesn't support the configuration cache.
        val diagnose = run("spotlessDiagnose", "--no-configuration-cache")
        assertThat(diagnose.tasks.map { it.path }).containsSubsequence(":other:clean", ":formatted:spotlessJavaDiagnose")
        assertThat(diagnose.tasks.map { it.path }).containsSubsequence(":spotless-alone:clean", ":formatted:spotlessJavaDiagnose")
    }

    private fun writePitestPresenceBuild(projectDir: File) {
        writeFile(projectDir, "settings.gradle.kts", "rootProject.name = \"${projectDir.name}\"")
        writeFile(
            projectDir,
            "build.gradle.kts",
            $$"""
            plugins {
                id("io.github.leanish.java-conventions")
            }

            tasks.register("dumpPitestPresence") {
                val pitestPluginApplied = plugins.hasPlugin("info.solidsoft.pitest")
                val pitestTaskPresent = tasks.names.contains("pitest")
                doLast {
                    println("pitestPluginApplied=$pitestPluginApplied")
                    println("pitestTaskPresent=$pitestTaskPresent")
                }
            }
            """.trimIndent(),
        )
    }

    private fun loadBundledPreCommitHook(): String {
        val resource = requireNotNull(PropertyParser::class.java.classLoader.getResource("git-hooks/pre-commit")) {
            "Missing bundled pre-commit hook resource"
        }
        return resource.readText()
    }
}
