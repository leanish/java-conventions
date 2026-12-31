/*
 * Copyright (c) 2026 Leandro Aguiar
 * Licensed under the MIT License.
 * See LICENSE file in the project root for full license information.
 */
package io.github.leanish.gradleconventions

import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters
import java.io.File

internal object BasePackageDetector {
    private val packageRegex = Regex("""^\s*package\s+([A-Za-z_][A-Za-z0-9_]*(?:\.[A-Za-z_][A-Za-z0-9_]*)*)\s*;""")

    fun detectBasePackages(projectDir: File): List<String> {
        val sourceRoot = projectDir.resolve("src/main/java")
        if (!sourceRoot.exists() || !sourceRoot.isDirectory) {
            return emptyList()
        }

        val detectedPackages = mutableSetOf<String>()
        detectPackagesRecursively(
            directory = sourceRoot,
            detectedPackages = detectedPackages,
        )

        return topLevelPackages(detectedPackages)
    }

    private fun topLevelPackages(detectedPackages: Set<String>): List<String> {
        val rootPackages = mutableListOf<String>()
        detectedPackages.sorted().forEach { packageName ->
            if (rootPackages.none { rootPackage -> packageName.isSamePackageOrNestedUnder(rootPackage) }) {
                rootPackages.add(packageName)
            }
        }
        return rootPackages
    }

    private fun String.isSamePackageOrNestedUnder(rootPackage: String): Boolean {
        return this == rootPackage || startsWith("$rootPackage.")
    }

    private fun detectPackagesRecursively(
        directory: File,
        detectedPackages: MutableSet<String>,
    ) {
        val directoryEntries = directory.listFiles()?.toList() ?: return
        val packageInDirectory = directoryEntries.asSequence()
            .filter { entry -> entry.isFile && entry.extension == "java" }
            .firstNotNullOfOrNull(::detectPackageNameFromSourceFile)

        if (packageInDirectory != null) {
            detectedPackages.add(packageInDirectory)
            return
        }

        directoryEntries.asSequence()
            .filter(File::isDirectory)
            .forEach { childDirectory ->
                detectPackagesRecursively(
                    directory = childDirectory,
                    detectedPackages = detectedPackages,
                )
            }
    }

    private fun detectPackageNameFromSourceFile(sourceFile: File): String? {
        sourceFile.useLines { lines ->
            return lines.firstNotNullOfOrNull { line ->
                packageRegex.find(line)?.groupValues?.get(1)
            }
        }
    }
}

/**
 * Gradle keys the configuration cache on this source's result. Reading the files directly while configuring would key it
 * on the files, and every edit to one of them would configure the build again.
 */
internal abstract class BasePackagesSource : ValueSource<List<String>, BasePackagesSource.Parameters> {
    interface Parameters : ValueSourceParameters {
        val projectDirectory: DirectoryProperty
    }

    override fun obtain(): List<String> =
        BasePackageDetector.detectBasePackages(parameters.projectDirectory.get().asFile)
}

internal fun Project.detectBasePackages(): List<String> =
    providers.of(BasePackagesSource::class.java) {
        parameters.projectDirectory.set(layout.projectDirectory)
    }.get()
