package com.seanshubin.project.generator.replicator

import com.seanshubin.project.generator.commands.*
import com.seanshubin.project.generator.source.PackageTransformation
import com.seanshubin.project.generator.source.SourceProjectLoader
import java.nio.file.FileVisitOption
import java.util.stream.Stream
import java.nio.file.Files
import java.nio.file.Path

class ReplicatorImpl(
    private val sourceProjectLoader: SourceProjectLoader,
    private val fileClassifier: FileClassifier
) : Replicator {
    override fun replicate(spec: ReplicationSpec, destination: Path): List<Command> {
        val sourceProject = sourceProjectLoader.loadProject(spec.sourceDirectory)
        val oldPkgParts = sourceProject.prefix + sourceProject.name
        val newPkgParts = spec.newPrefix + sourceProject.name
        val transformation = PackageTransformation(oldPkgParts, newPkgParts)
        val oldDot = oldPkgParts.joinToString(".")
        val newDot = newPkgParts.joinToString(".")
        val oldSlash = oldPkgParts.joinToString("/")
        val newSlash = newPkgParts.joinToString("/")
        val textReplacements = listOf(oldDot to newDot, oldSlash to newSlash)
        val generateCodeStructure = spec.generateCodeStructure ?: sourceProject.generateCodeStructure
        val developerOverride = spec.developer
        val deployTargetOverride = spec.deployTarget

        val gitIgnoreFilter = loadGitIgnoreFilter(spec.sourceDirectory)

        return Files.walk(spec.sourceDirectory, FileVisitOption.FOLLOW_LINKS)
            .filter { Files.isRegularFile(it) }
            .flatMap { sourcePath ->
                val relative = spec.sourceDirectory.relativize(sourcePath).toString().replace("\\", "/")
                if (gitIgnoreFilter.isIgnored(relative)) return@flatMap Stream.empty()
                if (spec.verbatimPaths.any { relative == it || relative.startsWith("$it/") }) {
                    val targetPath = destination.resolve(relative)
                    return@flatMap listOf(BinaryCopyFile(sourcePath, targetPath)).stream()
                }
                val transformedRelative = relative.replace(oldSlash, newSlash)
                val targetPath = destination.resolve(transformedRelative)
                commandsFor(
                    sourcePath, targetPath, relative, textReplacements,
                    listOf(transformation), spec.newPrefix, generateCodeStructure, developerOverride,
                    deployTargetOverride
                ).stream()
            }
            .toList()
    }

    private fun loadGitIgnoreFilter(sourceDirectory: Path): GitIgnoreFilter {
        val gitIgnorePath = sourceDirectory.resolve(".gitignore")
        val patterns = if (Files.exists(gitIgnorePath)) Files.readAllLines(gitIgnorePath) else emptyList()
        return GitIgnoreFilter(patterns)
    }

    private fun commandsFor(
        sourcePath: Path,
        targetPath: Path,
        relativePath: String,
        textReplacements: List<Pair<String, String>>,
        transformations: List<PackageTransformation>,
        newPrefix: List<String>,
        generateCodeStructure: Boolean,
        developerOverride: Any?,
        deployTargetOverride: Any?
    ): List<Command> {
        return when (fileClassifier.classify(relativePath)) {
            FileClass.Skip -> emptyList()
            FileClass.SourceTransform -> listOf(ReplicateSourceFile(sourcePath, targetPath, transformations))
            FileClass.TextTransform -> {
                val cmds = mutableListOf<Command>(CopyAndTransformTextFile(sourcePath, targetPath, textReplacements))
                if (sourcePath.fileName.toString() == "project-specification.json") {
                    cmds += SetJsonConfig(targetPath, newPrefix, listOf("prefix"))
                    cmds += SetJsonConfig(targetPath, generateCodeStructure, listOf("generateCodeStructure"))
                    if (developerOverride !== ReplicationSpec.DEVELOPER_ABSENT) {
                        cmds += SetJsonConfig(targetPath, developerOverride, listOf("developer"))
                    }
                    if (deployTargetOverride !== ReplicationSpec.DEPLOY_TARGET_ABSENT) {
                        cmds += SetJsonConfig(targetPath, deployTargetOverride, listOf("deployTarget"))
                    }
                    cmds += SetJsonConfig(targetPath, emptyList<Any>(), listOf("sourceDependencies"))
                }
                cmds
            }
            FileClass.BinaryCopy -> listOf(BinaryCopyFile(sourcePath, targetPath))
        }
    }
}
