package com.seanshubin.project.generator.source

import com.seanshubin.project.generator.core.BuildSystem
import com.seanshubin.project.generator.core.DependencySpec
import com.seanshubin.project.generator.core.Developer
import com.seanshubin.project.generator.core.GradlePluginSpec
import com.seanshubin.project.generator.core.GroupArtifactVersion
import com.seanshubin.project.generator.core.Preset
import com.seanshubin.project.generator.core.Project
import com.seanshubin.project.generator.core.SourceDependency
import com.seanshubin.project.generator.di.contract.FilesContract
import com.seanshubin.project.generator.dynamic.core.KeyValueStore
import com.seanshubin.project.generator.dynamic.json.JsonFileKeyValueStore
import com.seanshubin.project.generator.dynamic.json.loadBooleanOrDefault
import com.seanshubin.project.generator.dynamic.json.loadListOrEmpty
import com.seanshubin.project.generator.dynamic.json.loadMapOrEmpty
import com.seanshubin.project.generator.dynamic.json.loadStringOrDefault
import java.nio.file.Path

/**
 * Loads project metadata from an external source project.
 *
 * Reads the project-specification.json file from an external project to extract
 * its package structure, module configuration, and other metadata needed for
 * source code transformation.
 */
interface SourceProjectLoader {
    /**
     * Loads a Project from the specified project directory.
     *
     * @param projectPath The absolute path to the external project's root directory
     * @return The Project metadata loaded from the external project
     * @throws IllegalArgumentException if the project path doesn't exist, is not a directory,
     *         or doesn't contain a project-specification.json file
     */
    fun loadProject(projectPath: Path): Project
}

class SourceProjectLoaderImpl(
    private val files: FilesContract
) : SourceProjectLoader {
    override fun loadProject(projectPath: Path): Project {
        if (!files.exists(projectPath)) {
            throw IllegalArgumentException("Source project path does not exist: $projectPath")
        }
        if (!files.isDirectory(projectPath)) {
            throw IllegalArgumentException("Source project path is not a directory: $projectPath")
        }

        val specPath = projectPath.resolve("project-specification.json")
        if (!files.exists(specPath)) {
            throw IllegalArgumentException("Source project specification file not found: $specPath")
        }

        val keyStore = JsonFileKeyValueStore(files, specPath)

        // Load all project fields using same logic as KeyValueStoreRunner
        val prefix = loadStringArray(keyStore, listOf("prefix"), listOf("prefix", "parts"))
        val name = loadStringArray(keyStore, listOf("name"), listOf("name", "parts"))
        val description = keyStore.loadStringOrDefault(listOf("description"), "project description")
        val version = keyStore.loadStringOrDefault(listOf("version"), "project version")
        val language = keyStore.loadStringOrDefault(listOf("language"), "kotlin")

        val developer = if (keyStore.load(listOf("developer")) is Map<*, *>) {
            val developerName = keyStore.loadStringOrDefault(listOf("developer", "name"), "developer name")
            val developerGithubName =
                keyStore.loadStringOrDefault(listOf("developer", "githubName"), "developer github name")
            val developerMavenUserName =
                keyStore.loadStringOrDefault(listOf("developer", "mavenUserName"), "developer maven user name")
            val developerOrganization =
                keyStore.loadStringOrDefault(listOf("developer", "organization"), "developer organization")
            val developerUrl = keyStore.loadStringOrDefault(listOf("developer", "url"), "developer url")
            Developer(developerName, developerGithubName, developerMavenUserName, developerOrganization, developerUrl)
        } else null

        val dependencies = loadDependencies(keyStore)
        val versionOverrides = loadVersionOverrides(keyStore)
        val global = loadStringArray(keyStore, listOf("global"), emptyList())
        val modules = loadMapOfListOfString(keyStore, listOf("modules"), emptyMap())
        val javaVersion = keyStore.loadStringOrDefault(listOf("javaVersion"), "25")
        val entryPoints = loadMapOfString(keyStore, listOf("entryPoints"), emptyMap())
        val mavenPlugin = loadStringArray(keyStore, listOf("mavenPlugin"), emptyList())
        val gradlePlugin = loadGradlePluginSpecs(keyStore)
        val exports = loadStringArray(keyStore, listOf("exports"), emptyList())
        val sourceDependencies = loadSourceDependencies(keyStore, projectPath)
        val generateCodeStructure = keyStore.loadBooleanOrDefault(listOf("generateCodeStructure"), false)
        val publishToMavenCentral = keyStore.loadBooleanOrDefault(listOf("publishToMavenCentral"), false)
        val buildSystem = BuildSystem.fromString(keyStore.loadStringOrDefault(listOf("buildSystem"), "maven"))
        val preset = Preset.fromString(keyStore.loadStringOrDefault(listOf("preset"), "none"))
        val deployTarget = DeployTargetLoader.load(keyStore)

        return Project(
            prefix,
            name,
            description,
            version,
            language,
            developer,
            dependencies,
            versionOverrides,
            global,
            modules,
            javaVersion,
            entryPoints,
            sourceDependencies,
            mavenPlugin,
            gradlePlugin,
            exports,
            generateCodeStructure,
            publishToMavenCentral,
            buildSystem,
            preset,
            deployTarget
        )
    }

    private fun loadSourceDependencies(keyStore: KeyValueStore, projectPath: Path): List<SourceDependency> {
        val sourceDependenciesList = keyStore.loadListOrEmpty(listOf("sourceDependencies"))
        return sourceDependenciesList.map { sourceDependencyMap ->
            val depMap = sourceDependencyMap as Map<*, *>
            val sourceProjectPathString = depMap["sourceProjectPath"] as String
            val absoluteSourceProjectPath = projectPath.resolve(sourceProjectPathString).normalize()
            val moduleMapping = (depMap["moduleMapping"] as Map<*, *>)
                .mapKeys { it.key as String }
                .mapValues { it.value as String }
            SourceDependency(absoluteSourceProjectPath, moduleMapping)
        }
    }

    private fun loadStringArray(keyStore: KeyValueStore, key: List<String>, default: List<String>): List<String> {
        if (!keyStore.exists(key)) return default
        val arraySize = keyStore.arraySize(key)
        return (0 until arraySize).map { index ->
            val subKey = key + index
            keyStore.load(subKey) as String
        }
    }

    private fun loadDependencies(keyStore: KeyValueStore): Map<String, DependencySpec> {
        val theObject = keyStore.loadMapOrEmpty(listOf("dependencies"))
        return theObject.map { (name, dependency) ->
            val dependencyName = name as String
            val dependencyMap = dependency as Map<*, *>
            val scope = dependencyMap["scope"] as String?

            val spec = if (dependencyMap.containsKey("crate")) {
                // Crate dependency from crates.io - for cargo projects
                val crate = dependencyMap["crate"] as String
                val version = dependencyMap["version"] as String?
                val features = (dependencyMap["features"] as? List<*>)?.map { it as String } ?: emptyList()
                val defaultFeatures = dependencyMap["defaultFeatures"] as Boolean?
                DependencySpec.Crate(crate, version, features, defaultFeatures, scope)
            } else if (dependencyMap.containsKey("group")) {
                // External dependency - has group and artifact
                val group = dependencyMap["group"] as String
                val artifact = dependencyMap["artifact"] as String
                DependencySpec.External(group, artifact, scope)
            } else {
                // Internal dependency - module name is the key, no group/artifact needed
                DependencySpec.Internal(scope)
            }

            dependencyName to spec
        }.toMap()
    }

    private fun loadVersionOverrides(keyStore: KeyValueStore): List<GroupArtifactVersion> {
        val versionOverridesList = keyStore.loadListOrEmpty(listOf("versionOverrides"))
        return versionOverridesList.map { versionOverrideMap ->
            val overrideMap = versionOverrideMap as Map<*, *>
            val group = overrideMap["group"] as String
            val artifact = overrideMap["artifact"] as String
            val version = overrideMap["version"] as String
            GroupArtifactVersion(group, artifact, version)
        }
    }

    private fun loadGradlePluginSpecs(keyStore: KeyValueStore): List<GradlePluginSpec> {
        val gradlePluginList = keyStore.loadListOrEmpty(listOf("gradlePlugin"))
        return gradlePluginList.map { gradlePluginMap ->
            val pluginMap = gradlePluginMap as Map<*, *>
            val module = pluginMap["module"] as String
            val pluginId = pluginMap["pluginId"] as String
            val implementationClass = pluginMap["implementationClass"] as String
            val displayName = pluginMap["displayName"] as String
            val description = pluginMap["description"] as String
            val tags = (pluginMap["tags"] as? List<*>)?.map { it as String } ?: emptyList()
            val dependsOn = (pluginMap["dependsOn"] as? List<*>)?.map { it as String } ?: emptyList()
            val website = pluginMap["website"] as? String
            val vcsUrl = pluginMap["vcsUrl"] as? String
            GradlePluginSpec(module, pluginId, implementationClass, displayName, description, tags, dependsOn, website, vcsUrl)
        }
    }

    private fun loadMapOfListOfString(
        keyStore: KeyValueStore,
        key: List<String>,
        default: Map<String, List<String>>
    ): Map<String, List<String>> {
        val theObject = keyStore.loadMapOrEmpty(key)
        if (theObject.isEmpty()) return default
        return theObject.mapKeys { entry -> entry.key as String }
            .mapValues { entry -> (entry.value as List<*>).map { it as String } }
    }

    private fun loadMapOfString(
        keyStore: KeyValueStore,
        key: List<String>,
        default: Map<String, String>
    ): Map<String, String> {
        val theObject = keyStore.loadMapOrEmpty(key)
        if (theObject.isEmpty()) return default
        return theObject.mapKeys { entry -> entry.key as String }
            .mapValues { entry -> entry.value as String }
    }
}
