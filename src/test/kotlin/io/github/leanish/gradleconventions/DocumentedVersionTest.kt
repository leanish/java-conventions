package io.github.leanish.gradleconventions

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.io.File

class DocumentedVersionTest {
    @ParameterizedTest
    @ValueSource(strings = ["README.md", "docs/reference.md"])
    fun snippetsNameTheNewestRelease(path: String) {
        val snippetVersion = Regex("""io\.github\.leanish\.java-conventions["']\)?\s*version\s*\(?\s*["']([^"']*)""")
        val versions = snippetVersion.findAll(File(path).readText()).map { it.groupValues[1] }.toList()

        assertThat(versions).isNotEmpty().containsOnly(newestReleasedVersion())
    }

    private fun newestReleasedVersion(): String {
        val heading = File("CHANGELOG.md").readLines().first { it.startsWith("## ") && it != "## Unreleased" }
        // Releases before 0.7.2 have no date.
        val release = Regex("""## (\d+\.\d+\.\d+)( - \d{4}-\d{2}-\d{2})?""").matchEntire(heading)
        return checkNotNull(release) { "Not a release heading: $heading" }.groupValues[1]
    }
}
