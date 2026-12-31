package io.github.leanish.gradleconventions

import io.github.leanish.gradleconventions.ConventionProperties.BASE_PACKAGE
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path

class JavaConventionsProvidersTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun resolvesDefaultsAndInfersBasePackage() {
        val projectDir = tempDir.resolve("defaults").toFile()
        writeFile(
            projectDir,
            "src/main/java/com/example/app/Sample.java",
            """
            package com.example.app;
            public class Sample {}
            """.trimIndent(),
        )
        val project = newJavaProject(projectDir, "defaults")
        project.group = "io.github.acme.lib"

        val providers = project.javaConventionsProviders()

        assertThat(providers.mavenLocalEnabled.get()).isFalse()
        assertThat(providers.mavenCentralEnabled.get()).isTrue()
        assertThat(providers.publishingConventionsEnabled.get()).isTrue()
        assertThat(providers.publishingGithubPackagesEnabled.get()).isTrue()
        assertThat(providers.publishingGithubOwner.get()).isEqualTo("acme")
        assertThat(providers.publishingGithubRepository.get()).isEqualTo("defaults")
        assertThat(providers.publishingPomName.get()).isEqualTo("defaults")
        assertThat(providers.publishingPomDescription.get()).isEqualTo("defaults")
        assertThat(providers.nullAwayAnnotatedPackages.get()).isEqualTo("com.example.app")
        assertThat(providers.pitestEnabled.get()).isTrue()
        assertThat(providers.pitestTargetClasses.get()).containsExactly("com.example.app.*")
        assertThat(project.extensions.extraProperties[BASE_PACKAGE]).isEqualTo("com.example.app")
        assertThat(providers.checkstyleConfigDir.get().asFile.path).endsWith("build/generated/checkstyle")
        assertThat(providers.checkstyleConfigFile.get().path).endsWith("build/generated/checkstyle/checkstyle.xml")
        assertThat(providers.runtimeLauncher).isNotNull
    }

    @Test
    fun nullAwayAnnotatedPackagesUsesConfiguredProperty() {
        val project = newJavaProject(tempDir.resolve("configured").toFile(), "configured")
        project.extensions.extraProperties.set(BASE_PACKAGE, "com.configured")

        val providers = project.javaConventionsProviders()

        assertThat(providers.nullAwayAnnotatedPackages.get()).isEqualTo("com.configured")
    }

    @Test
    fun nullAwayAndPitestCoverEveryConfiguredBasePackage() {
        val project = newJavaProject(tempDir.resolve("pitest-targets").toFile(), "pitest-targets")
        project.extensions.extraProperties.set(BASE_PACKAGE, "com.first, com.second,")

        val providers = project.javaConventionsProviders()

        assertThat(providers.nullAwayAnnotatedPackages.get()).isEqualTo("com.first,com.second")
        assertThat(providers.pitestTargetClasses.get()).containsExactly("com.first.*", "com.second.*")
    }

    @Test
    fun failsWhenTheConfiguredBasePackageNamesNone() {
        val project = newJavaProject(tempDir.resolve("only-commas").toFile(), "only-commas")
        project.extensions.extraProperties.set(BASE_PACKAGE, " , ")

        val providers = project.javaConventionsProviders()

        assertThatThrownBy { providers.nullAwayAnnotatedPackages.get() }
            .isInstanceOf(GradleException::class.java)
            .hasMessageContaining("Property '$BASE_PACKAGE' names no package")
    }

    @Test
    fun subprojectDoesNotTakeTheParentsInferredBasePackage() {
        val root = newJavaProject(tempDir.resolve("root").toFile(), "root")
        writeFile(root.projectDir, "src/main/java/com/acme/app/App.java", "package com.acme.app;\npublic class App {}")
        val lib = newJavaProject(tempDir.resolve("root/lib").toFile(), "lib", parent = root)
        writeFile(lib.projectDir, "src/main/java/com/acme/lib/Lib.java", "package com.acme.lib;\npublic class Lib {}")

        assertThat(root.javaConventionsProviders().nullAwayAnnotatedPackages.get()).isEqualTo("com.acme.app")
        val libProviders = lib.javaConventionsProviders()

        assertThat(libProviders.nullAwayAnnotatedPackages.get()).isEqualTo("com.acme.lib")
        assertThat(libProviders.pitestTargetClasses.get()).containsExactly("com.acme.lib.*")
        assertThat(lib.extensions.extraProperties[BASE_PACKAGE]).isEqualTo("com.acme.lib")
        assertThat(root.extensions.extraProperties[BASE_PACKAGE]).isEqualTo("com.acme.app")
    }

    @Test
    fun subprojectUsesABasePackageConfiguredInTheParent() {
        val root = newJavaProject(tempDir.resolve("configured-root").toFile(), "configured-root")
        root.extensions.extraProperties.set(BASE_PACKAGE, "com.acme")
        val lib = newJavaProject(tempDir.resolve("configured-root/lib").toFile(), "lib", parent = root)
        writeFile(lib.projectDir, "src/main/java/com/acme/lib/Lib.java", "package com.acme.lib;\npublic class Lib {}")

        assertThat(root.javaConventionsProviders().nullAwayAnnotatedPackages.get()).isEqualTo("com.acme")
        assertThat(lib.javaConventionsProviders().nullAwayAnnotatedPackages.get()).isEqualTo("com.acme")
    }

    @Test
    fun subprojectUsesAValueSetOverTheParentsInferredOne() {
        val root = newJavaProject(tempDir.resolve("overwritten-root").toFile(), "overwritten-root")
        writeFile(root.projectDir, "src/main/java/com/acme/app/App.java", "package com.acme.app;\npublic class App {}")
        val lib = newJavaProject(tempDir.resolve("overwritten-root/lib").toFile(), "lib", parent = root)
        writeFile(lib.projectDir, "src/main/java/com/acme/lib/Lib.java", "package com.acme.lib;\npublic class Lib {}")

        assertThat(root.javaConventionsProviders().nullAwayAnnotatedPackages.get()).isEqualTo("com.acme.app")
        // A build script sets the root's value after the root inferred one: that is configuration again.
        root.extensions.extraProperties.set(BASE_PACKAGE, "com.acme")

        assertThat(lib.javaConventionsProviders().nullAwayAnnotatedPackages.get()).isEqualTo("com.acme")
    }

    @Test
    fun nullAwayAnnotatedPackagesFailsWhenPropertyAndSourcesAreMissing() {
        val project = newJavaProject(tempDir.resolve("missing").toFile(), "missing")

        val providers = project.javaConventionsProviders()

        assertThatThrownBy { providers.nullAwayAnnotatedPackages.get() }
            .isInstanceOf(GradleException::class.java)
            .hasMessageContaining("Property '$BASE_PACKAGE' must be configured")
    }

    @Test
    fun publishingPomDescriptionUsesProjectDescriptionWhenPresent() {
        val project = newJavaProject(tempDir.resolve("description").toFile(), "description")
        project.description = "project-description"

        val providers = project.javaConventionsProviders()

        assertThat(providers.publishingPomDescription.get()).isEqualTo("project-description")
    }

    @Test
    fun publishingGithubOwnerIsEmptyWhenNotConfiguredOrInferable() {
        val project = newJavaProject(tempDir.resolve("owner-missing").toFile(), "owner-missing")

        val providers = project.javaConventionsProviders()

        assertThat(providers.publishingGithubOwner.get()).isEmpty()
    }

    @Test
    fun publishingGithubPackagesEnabledCanBeDisabledWithProperty() {
        val project = newJavaProject(tempDir.resolve("github-packages-disabled").toFile(), "github-packages-disabled")
        project.extensions.extraProperties.set("leanish.conventions.publishing.githubPackages.enabled", "false")

        val providers = project.javaConventionsProviders()

        assertThat(providers.publishingGithubPackagesEnabled.get()).isFalse()
        assertThat(providers.publishingConventionsEnabled.get()).isTrue()
    }

    @Test
    fun pitestEnabledCanBeDisabledWithProperty() {
        val project = newJavaProject(tempDir.resolve("pitest-disabled").toFile(), "pitest-disabled")
        project.extensions.extraProperties.set("leanish.conventions.pitest.enabled", "false")

        val providers = project.javaConventionsProviders()

        assertThat(providers.pitestEnabled.get()).isFalse()
    }

    @Test
    fun mavenLocalEnabledCanBeEnabledWithProperty() {
        val project = newJavaProject(tempDir.resolve("maven-local-enabled").toFile(), "maven-local-enabled")
        project.extensions.extraProperties.set("leanish.conventions.repositories.mavenLocal.enabled", "true")

        val providers = project.javaConventionsProviders()

        assertThat(providers.mavenLocalEnabled.get()).isTrue()
        assertThat(providers.mavenCentralEnabled.get()).isTrue()
    }

    private fun newJavaProject(projectDir: File, name: String, parent: Project? = null): Project {
        projectDir.mkdirs()
        val project = ProjectBuilder.builder()
            .withProjectDir(projectDir)
            .withName(name)
            .withParent(parent)
            .build()
        project.pluginManager.apply("java")
        project.extensions
            .getByType(JavaPluginExtension::class.java)
            .toolchain
            .languageVersion
            .set(JavaLanguageVersion.of(21))
        return project
    }
}
