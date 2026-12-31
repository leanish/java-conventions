package io.github.leanish.gradleconventions

import org.assertj.core.api.Assertions.assertThat
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.io.File
import java.nio.file.Path

/**
 * Runs real builds of a small consumer project, so the tool versions the conventions inject (Error Prone, NullAway,
 * Lombok, JSpecify, Checkstyle, JaCoCo, JUnit, AssertJ) are exercised together rather than only configured.
 */
class ConsumerBuildTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun sampleConsumerBuildPasses() {
        val projectDir = sampleConsumer("consumer-build")

        val result = runner(projectDir, "build").build()

        assertThat(
            listOf(
                ":compileJava",
                ":compileTestJava",
                ":checkstyleMain",
                ":checkstyleTest",
                ":spotlessCheck",
                ":test",
                ":jacocoTestCoverageVerification",
                ":jar",
                ":sourcesJar",
                ":javadocJar",
            ).associateWith { result.task(it)?.outcome },
        ).allSatisfy { _, outcome -> assertThat(outcome).isEqualTo(TaskOutcome.SUCCESS) }
        assertThat(projectDir.resolve("build/test-results/test/TEST-io.github.leanish.sample.GreetingTest.xml").readText())
            .contains("tests=\"2\"")
            .contains("failures=\"0\"")
            .contains("errors=\"0\"")
        assertThat(projectDir.resolve("build/libs/consumer-build-1.0.0.jar")).exists()
        assertThat(projectDir.resolve("build/libs/consumer-build-1.0.0-sources.jar")).exists()
        assertThat(projectDir.resolve("build/libs/consumer-build-1.0.0-javadoc.jar")).exists()
    }

    @Test
    fun nullAwayFailsCompilationOnNullabilityViolation() {
        val projectDir = sampleConsumer("consumer-nullaway")
        writeSource(
            projectDir,
            "src/main/java/io/github/leanish/sample/Lookup.java",
            """
            package io.github.leanish.sample;

            public final class Lookup {
                public String find() {
                    return null;
                }
            }
            """.trimIndent(),
        )

        val result = runner(projectDir, "compileJava").buildAndFail()

        assertThat(result.task(":compileJava")?.outcome).isEqualTo(TaskOutcome.FAILED)
        assertThat(result.output).contains("[NullAway] returning @Nullable expression from method with @NonNull return type")
    }

    @Test
    fun nullAwayChecksEveryPackageOfASpacedList() {
        val projectDir = sampleConsumer("consumer-spaced-packages")
        writeFile(projectDir, "gradle.properties", "leanish.conventions.basePackage=com.other, io.github.leanish")
        writeSource(
            projectDir,
            "src/main/java/io/github/leanish/sample/Lookup.java",
            """
            package io.github.leanish.sample;

            public final class Lookup {
                public String find() {
                    return null;
                }
            }
            """.trimIndent(),
        )

        val result = runner(projectDir, "compileJava").buildAndFail()

        assertThat(result.output).contains("[NullAway] returning @Nullable expression from method with @NonNull return type")
    }

    @Test
    fun jacocoVerificationFailsBelowMinimum() {
        val projectDir = sampleConsumer("consumer-coverage")
        writeUntestedSource(projectDir)

        val result = runner(projectDir, "check").buildAndFail()

        assertThat(result.task(":test")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        assertThat(result.task(":jacocoTestCoverageVerification")?.outcome).isEqualTo(TaskOutcome.FAILED)
        assertThat(result.output).contains("Rule violated for bundle consumer-coverage: instructions covered ratio is")
    }

    @Test
    fun jacocoVerificationFailsBelowMinimumForClassesGivenAsAdditionalClassDirs() {
        val projectDir = sampleConsumer("consumer-additional-classes")
        writeUntestedSource(projectDir)
        projectDir.resolve("build.gradle.kts").appendText(
            """

            val classesToVerify = sourceSets.main.get().output.classesDirs
            tasks.named<JacocoCoverageVerification>("jacocoTestCoverageVerification") {
                classDirectories.setFrom(emptyList<File>())
                additionalClassDirs.from(classesToVerify)
            }
            """.trimIndent(),
        )

        val result = runner(projectDir, "check").buildAndFail()

        assertThat(result.task(":test")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        assertThat(result.task(":jacocoTestCoverageVerification")?.outcome).isEqualTo(TaskOutcome.FAILED)
        assertThat(result.output)
            .contains("Rule violated for bundle consumer-additional-classes: instructions covered ratio is")
    }

    @Test
    fun jacocoVerificationFailsWhenCodeHasNoTests() {
        val projectDir = sampleConsumer("consumer-no-tests")
        projectDir.resolve("src/test").deleteRecursively()

        val result = runner(projectDir, "check").buildAndFail()

        assertThat(result.task(":test")?.outcome).isEqualTo(TaskOutcome.NO_SOURCE)
        assertThat(result.task(":jacocoTestCoverageVerification")?.outcome).isEqualTo(TaskOutcome.FAILED)
        assertThat(result.output)
            .contains("Rule violated for bundle consumer-no-tests: instructions covered ratio is 0.00, but expected minimum is 0.85")
    }

    @Test
    fun jacocoVerificationFailsWhenClassesGivenAsAdditionalClassDirsHaveNoTests() {
        val projectDir = sampleConsumer("consumer-additional-no-tests")
        projectDir.resolve("src/test").deleteRecursively()
        projectDir.resolve("build.gradle.kts").appendText(
            """

            val classesToVerify = sourceSets.main.get().output.classesDirs
            tasks.named<JacocoCoverageVerification>("jacocoTestCoverageVerification") {
                classDirectories.setFrom(emptyList<File>())
                additionalClassDirs.from(classesToVerify)
            }
            """.trimIndent(),
        )

        val result = runner(projectDir, "check").buildAndFail()

        assertThat(result.task(":test")?.outcome).isEqualTo(TaskOutcome.NO_SOURCE)
        assertThat(result.task(":jacocoTestCoverageVerification")?.outcome).isEqualTo(TaskOutcome.FAILED)
        assertThat(result.output)
            .contains("Rule violated for bundle consumer-additional-no-tests: instructions covered ratio is 0.00")
    }

    @Test
    fun jacocoVerificationIsSkippedWithoutClasses() {
        val projectDir = sampleConsumer("consumer-no-classes")
        projectDir.resolve("src").deleteRecursively()
        writeFile(projectDir, "src/main/resources/application.properties", "name=sample\n")

        val result = runner(projectDir, "check").build()

        assertThat(result.task(":jacocoTestCoverageVerification")?.outcome).isEqualTo(TaskOutcome.SKIPPED)
    }

    @Test
    fun checkstyleFailsOnViolation() {
        val projectDir = sampleConsumer("consumer-checkstyle")
        writeSource(
            projectDir,
            "src/main/java/io/github/leanish/sample/Names.java",
            """
            package io.github.leanish.sample;

            import java.util.*;

            public final class Names {
                public List<String> all() {
                    return List.of("Ada");
                }
            }
            """.trimIndent(),
        )

        val result = runner(projectDir, "checkstyleMain").buildAndFail()

        assertThat(result.task(":checkstyleMain")?.outcome).isEqualTo(TaskOutcome.FAILED)
        assertThat(result.output).contains("[AvoidStarImport]")
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "configFile = file(\"own/checkstyle.xml\")",
            "configDirectory.set(file(\"own\"))",
            "config = resources.text.fromFile(\"own/checkstyle.xml\")",
        ],
    )
    fun checkstyleUsesTheRulesSetInTheBuildScript(setting: String) {
        val projectDir = sampleConsumer("consumer-own-checkstyle")
        projectDir.resolve("build.gradle.kts").appendText("\n\ncheckstyle {\n    $setting\n}\n")
        writeOwnCheckstyleRules(projectDir)

        val result = runner(projectDir, "checkstyleMain").buildAndFail()

        assertThat(result.output).contains("rule of our own")
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "configFile = file(\"own/checkstyle.xml\")",
            "configDirectory.set(file(\"own\"))",
            "config = resources.text.fromFile(\"own/checkstyle.xml\")",
        ],
    )
    fun checkstyleUsesTheRulesSetBeforeThePluginConfiguresIt(setting: String) {
        val projectDir = sampleConsumer("consumer-early-checkstyle")
        // As a root build does for its subprojects: this runs as soon as the conventions apply Checkstyle.
        projectDir.resolve("settings.gradle.kts").appendText(
            "\n\ngradle.beforeProject {\n    plugins.withId(\"checkstyle\") {\n" +
                "        extensions.configure<CheckstyleExtension> { $setting }\n    }\n}\n",
        )
        writeOwnCheckstyleRules(projectDir)

        val result = runner(projectDir, "checkstyleMain").buildAndFail()

        assertThat(result.output).contains("rule of our own")
    }

    @ParameterizedTest
    @ValueSource(
        strings = ["configFile = file(\"own/checkstyle.xml\")", "config = resources.text.fromFile(\"own/checkstyle.xml\")"],
    )
    fun checkstyleUsesTheRulesSetOnItsTasksBeforeThePlugin(setting: String) {
        val projectDir = sampleConsumer("consumer-early-checkstyle-task")
        projectDir.resolve("settings.gradle.kts").appendText(
            "\n\ngradle.beforeProject {\n    tasks.withType<Checkstyle>().configureEach {\n" +
                "        $setting\n    }\n}\n",
        )
        writeOwnCheckstyleRules(projectDir)

        val result = runner(projectDir, "checkstyleMain").buildAndFail()

        assertThat(result.output).contains("rule of our own")
    }

    private fun writeOwnCheckstyleRules(projectDir: File) {
        writeFile(
            projectDir,
            "own/checkstyle.xml",
            """
            <?xml version="1.0"?>
            <!DOCTYPE module PUBLIC "-//Checkstyle//DTD Checkstyle Configuration 1.3//EN" "https://checkstyle.org/dtds/configuration_1_3.dtd">
            <module name="Checker">
              <module name="RegexpSingleline">
                <property name="format" value="class Greeting"/>
                <property name="message" value="rule of our own"/>
              </module>
            </module>
            """.trimIndent(),
        )
    }

    @Test
    fun checkstyleFollowsABuildDirectorySetAfterThePlugin() {
        val projectDir = sampleConsumer("consumer-moved-build")
        projectDir.resolve("build.gradle.kts").appendText("\n\nlayout.buildDirectory.set(file(\"moved\"))\n")

        val first = runner(projectDir, "checkstyleMain", "--configuration-cache").build()
        val second = runner(projectDir, "checkstyleMain", "--configuration-cache").build()

        assertThat(first.task(":checkstyleMain")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        assertThat(projectDir.resolve("moved/generated/checkstyle/checkstyle.xml")).exists()
        assertThat(second.output).contains("Configuration cache entry reused.")
    }

    @Test
    fun checkstyleRejectsJacksonCoreAndDatabindImportsOnly() {
        val projectDir = sampleConsumer("consumer-jackson-imports")
        val sources = mapOf(
            "Plain" to "import com.fasterxml.jackson.databind.ObjectMapper;",
            "Static" to "import static com.fasterxml.jackson.databind.SerializationFeature.INDENT_OUTPUT;",
            "Core" to "import com.fasterxml.jackson.core.JsonParser;",
            "Indented" to "    import com.fasterxml.jackson.databind.JsonNode;",
            "Split" to "import com.fasterxml.jackson\n    .databind.ObjectReader;",
            "Annotation" to "import com.fasterxml.jackson.annotation.JsonProperty;",
            "JacksonThree" to "import tools.jackson.databind.ObjectMapper;",
            "Commented" to "// import com.fasterxml.jackson.databind.ObjectMapper;",
        )
        sources.forEach { (name, importLine) ->
            writeSource(
                projectDir,
                "src/main/java/io/github/leanish/sample/$name.java",
                """
                package io.github.leanish.sample;

                $importLine

                public final class $name {
                }
                """.trimIndent(),
            )
        }

        // Checkstyle reads sources only; the imported classes aren't on the classpath, so compilation is skipped.
        val result = runner(projectDir, "checkstyleMain", "-x", "compileJava").buildAndFail()

        val violations = result.output.lines().filter { "Use tools.jackson.* instead" in it }
        assertThat(violations.map { line -> sources.keys.single { "/$it.java:" in line } }.distinct())
            .containsExactlyInAnyOrder("Plain", "Static", "Core", "Indented", "Split")
    }

    @Test
    fun keepsAMavenGithubPackagesRepositoryTheConsumerConfigured() {
        val projectDir = sampleConsumer("own-github-packages")
        projectDir.resolve("build.gradle.kts").appendText(
            "\n" + """
            group = "io.github.acme"

            tasks.register("printRepositories") {
                val repositories = provider {
                    publishing.repositories.withType<MavenArtifactRepository>().map { it.name + " " + it.url }
                }
                doLast { println("Repositories: " + repositories.get()) }
            }
            """.trimIndent(),
        )

        fun printedRepositories(): String =
            runner(projectDir, "printRepositories")
                .withEnvironment(environmentWithoutConventionsOverrides())
                .build()
                .output

        assertThat(printedRepositories())
            .contains("Repositories: [GitHubPackages https://maven.pkg.github.com/acme/own-github-packages]")

        projectDir.resolve("build.gradle.kts").appendText(
            "\n" + """
            publishing.repositories.maven {
                name = "GitHubPackages"
                url = uri("https://maven.example/own")
            }
            """.trimIndent(),
        )

        assertThat(printedRepositories()).contains("Repositories: [GitHubPackages https://maven.example/own]")
    }

    @Test
    fun errorProneWarnsAboutWrittenCodeButNotAboutGeneratedCode() {
        val projectDir = sampleConsumer("consumer-generated")
        fun writeClassUsingTheDefaultCharset(name: String, annotation: String) = writeSource(
            projectDir,
            "src/main/java/io/github/leanish/sample/$name.java",
            """
            package io.github.leanish.sample;

            $annotation
            public final class $name {
                public byte[] bytes(String text) {
                    return text.getBytes();
                }
            }
            """.trimIndent(),
        )
        writeClassUsingTheDefaultCharset("Written", "")
        writeClassUsingTheDefaultCharset("Generated", "@javax.annotation.processing.Generated(\"sample\")")

        val result = runner(projectDir, "compileJava").build()

        val warnings = result.output.lines().filter { "[DefaultCharset]" in it }
        assertThat(warnings).singleElement().asString().contains("Written.java")
    }

    private fun runner(projectDir: File, vararg arguments: String): GradleRunner =
        GradleRunner.create()
            .withProjectDir(projectDir)
            .withArguments(*arguments)
            .withPluginClasspath()

    // Spotless requires a trailing newline, which trimIndent() drops.
    private fun writeSource(projectDir: File, name: String, content: String) {
        writeFile(projectDir, name, content + "\n")
    }

    /** A class the sample's tests don't reach, enough to bring coverage below the minimum. */
    private fun writeUntestedSource(projectDir: File) {
        writeSource(
            projectDir,
            "src/main/java/io/github/leanish/sample/Untested.java",
            """
            package io.github.leanish.sample;

            public final class Untested {
                public int sum(int first, int second) {
                    int total = first;
                    for (int i = 0; i < second; i++) {
                        total++;
                    }
                    return total;
                }

                public String describe(int value) {
                    if (value > 0) {
                        return "positive " + value;
                    }
                    if (value < 0) {
                        return "negative " + value;
                    }
                    return "zero";
                }
            }
            """.trimIndent(),
        )
    }

    private fun sampleConsumer(name: String): File {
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

            version = "1.0.0"
            """.trimIndent(),
        )
        writeSource(
            projectDir,
            "src/main/java/io/github/leanish/sample/package-info.java",
            """
            @NullMarked
            package io.github.leanish.sample;

            import org.jspecify.annotations.NullMarked;
            """.trimIndent(),
        )
        writeSource(
            projectDir,
            "src/main/java/io/github/leanish/sample/Greeting.java",
            """
            package io.github.leanish.sample;

            import org.jspecify.annotations.Nullable;

            import lombok.Builder;
            import lombok.Value;

            /** A greeting with an optional title. */
            @Value
            @Builder
            public class Greeting {
                private final String name;
                private final @Nullable String title;

                /** Renders the greeting, with the title when there is one. */
                public String render() {
                    String title = this.title;
                    if (title == null) {
                        return "Hello, " + name;
                    }
                    return "Hello, " + title + " " + name;
                }
            }
            """.trimIndent(),
        )
        writeSource(
            projectDir,
            "src/test/java/io/github/leanish/sample/GreetingTest.java",
            """
            package io.github.leanish.sample;

            import static org.assertj.core.api.Assertions.assertThat;

            import org.junit.jupiter.api.Test;

            import lombok.Value;

            class GreetingTest {
                @Test
                void rendersWithoutTitle() {
                    Expectation expectation = new Expectation("Ada", "Hello, Ada");

                    Greeting greeting = Greeting.builder().name(expectation.getName()).build();

                    assertThat(greeting.render()).isEqualTo(expectation.getRendered());
                }

                @Test
                void rendersWithTitle() {
                    Greeting greeting = Greeting.builder().name("Lovelace").title("Countess").build();

                    assertThat(greeting.render()).isEqualTo("Hello, Countess Lovelace");
                    assertThat(greeting.getTitle()).isEqualTo("Countess");
                }

                @Value
                static class Expectation {
                    private final String name;
                    private final String rendered;
                }
            }
            """.trimIndent(),
        )
        return projectDir
    }
}
