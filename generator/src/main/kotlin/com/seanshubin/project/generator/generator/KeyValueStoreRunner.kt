package com.seanshubin.project.generator.generator

import com.seanshubin.project.generator.core.*
import com.seanshubin.project.generator.di.contract.FilesContract
import com.seanshubin.project.generator.dynamic.core.KeyValueStore
import com.seanshubin.project.generator.dynamic.json.loadBooleanOrDefault
import com.seanshubin.project.generator.dynamic.json.loadListOrEmpty
import com.seanshubin.project.generator.dynamic.json.loadMapOrEmpty
import com.seanshubin.project.generator.dynamic.json.loadStringOrDefault
import com.seanshubin.project.generator.source.DeployTargetLoader
import java.nio.file.Path
import java.nio.file.Paths

class KeyValueStoreRunner(
    private val keyValueStore: KeyValueStore,
    private val baseDirectory: Path,
    private val files: FilesContract,
    private val createRunner: (Project, Path) -> Runnable
) : Runnable {
    override fun run() {
        files.createDirectories(baseDirectory)
        val prefix: List<String> = loadStringArray(listOf("prefix"), listOf("prefix", "parts"))
        val name: List<String> = loadStringArray(listOf("name"), listOf("name", "parts"))
        val description: String = keyValueStore.loadStringOrDefault(listOf("description"), "project description")
        val version: String = keyValueStore.loadStringOrDefault(listOf("version"), "project version")
        val language: String = keyValueStore.loadStringOrDefault(listOf("language"), "kotlin")
        val developer = if (keyValueStore.exists(listOf("developer"))) {
            val developerName: String = keyValueStore.loadStringOrDefault(listOf("developer", "name"), "developer name")
            val developerGithubName: String =
                keyValueStore.loadStringOrDefault(listOf("developer", "githubName"), "developer github name")
            val developerMavenUserName: String =
                keyValueStore.loadStringOrDefault(listOf("developer", "mavenUserName"), "developer maven user name")
            val developerOrganization: String =
                keyValueStore.loadStringOrDefault(listOf("developer", "organization"), "developer organization")
            val developerUrl: String = keyValueStore.loadStringOrDefault(listOf("developer", "url"), "developer url")
            Developer(developerName, developerGithubName, developerMavenUserName, developerOrganization, developerUrl)
        } else null
        val dependencies: Map<String, DependencySpec> = loadDependencies()
        val versionOverrides: List<GroupArtifactVersion> = loadVersionOverrides()
        val global: List<String> = loadStringArray(listOf("global"), emptyList<String>())
        val modules: Map<String, List<String>> = loadMapOfListOfString(listOf("modules"), emptyMap())
        val javaVersion: String = keyValueStore.loadStringOrDefault(listOf("javaVersion"), "25")
        val entryPoints: Map<String, String> = loadEntryPoints()
        val sourceDependencies: List<SourceDependency> = loadSourceDependencies()
        val mavenPlugin: List<String> = loadStringArray(listOf("mavenPlugin"), emptyList())
        val gradlePlugin: List<GradlePluginSpec> = loadGradlePluginSpecs()
        val exports: List<String> = loadStringArray(listOf("exports"), emptyList())
        val generateCodeStructure: Boolean = keyValueStore.loadBooleanOrDefault(listOf("generateCodeStructure"), false)
        val publishToMavenCentral: Boolean = keyValueStore.loadBooleanOrDefault(listOf("publishToMavenCentral"), false)
        val buildSystem: BuildSystem =
            BuildSystem.fromString(keyValueStore.loadStringOrDefault(listOf("buildSystem"), "maven"))
        val preset: Preset = Preset.fromString(keyValueStore.loadStringOrDefault(listOf("preset"), "none"))
        val deployTarget: DeployTarget = DeployTargetLoader.load(keyValueStore)
        val project = Project(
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
        val runner = createRunner(project, baseDirectory)
        runner.run()
    }

    private fun loadMapOfListOfString(
        key: List<String>,
        default: Map<String, List<String>>
    ): Map<String, List<String>> {
        val theObject = keyValueStore.loadMapOrEmpty(key)
        if (theObject.isEmpty()) return default
        return theObject.mapKeys { entry -> (entry.key as String) }
            .mapValues { entry -> (entry.value as List<*>).map { it as String } }
    }

    private fun loadDependencies(): Map<String, DependencySpec> {
        val theObject = keyValueStore.loadMapOrEmpty(listOf("dependencies"))
        return theObject.map { (name, dependency) ->
            val dependencyName = name as String
            val dependencyMap = dependency as Map<*, *>
            dependencyName to extractDependencySpec(dependencyMap)
        }.toMap()
    }

    private fun loadVersionOverrides(): List<GroupArtifactVersion> {
        val versionOverridesList = keyValueStore.loadListOrEmpty(listOf("versionOverrides"))
        return versionOverridesList.map { versionOverrideMap ->
            val overrideMap = versionOverrideMap as Map<*, *>
            extractGroupArtifactVersion(overrideMap)
        }
    }

    private fun loadGradlePluginSpecs(): List<GradlePluginSpec> {
        val gradlePluginList = keyValueStore.loadListOrEmpty(listOf("gradlePlugin"))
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

    private fun extractDependencySpec(map: Map<*, *>): DependencySpec {
        val scope = map["scope"] as String?

        return if (map.containsKey("crate")) {
            // Crate dependency from crates.io - for cargo projects
            val crate = map["crate"] as String
            val version = map["version"] as String?
            val features = (map["features"] as? List<*>)?.map { it as String } ?: emptyList()
            val defaultFeatures = map["defaultFeatures"] as Boolean?
            DependencySpec.Crate(crate, version, features, defaultFeatures, scope)
        } else if (map.containsKey("group")) {
            // External dependency - has group and artifact
            val group = map["group"] as String
            val artifact = map["artifact"] as String
            DependencySpec.External(group, artifact, scope)
        } else {
            // Internal dependency - module name is the key, no group/artifact needed
            DependencySpec.Internal(scope)
        }
    }

    private fun extractGroupArtifactVersion(map: Map<*, *>): GroupArtifactVersion {
        val group = map["group"] as String
        val artifact = map["artifact"] as String
        val version = map["version"] as String
        return GroupArtifactVersion(group, artifact, version)
    }

    private fun loadEntryPoints(): Map<String, String> {
        val theObject = keyValueStore.loadMapOrEmpty(listOf("entryPoints"))
        return theObject.mapKeys { entry -> entry.key as String }
            .mapValues { entry -> entry.value as String }
    }

    private fun loadStringArray(key: List<String>, default: List<String>): List<String> {
        if (!keyValueStore.exists(key)) {
            keyValueStore.store(key, default)
            return default
        }
        val arraySize = keyValueStore.arraySize(key)
        return (0 until arraySize).map { index ->
            val subKey = key + index
            val value = keyValueStore.load(subKey)
            value as String
        }
    }

    private fun loadSourceDependencies(): List<SourceDependency> {
        if (!keyValueStore.exists(listOf("sourceDependencies"))) return emptyList()

        val sourceDependenciesList = keyValueStore.loadListOrEmpty(listOf("sourceDependencies"))
        return sourceDependenciesList.map { sourceDependencyMap ->
            val depMap = sourceDependencyMap as Map<*, *>
            extractSourceDependency(depMap)
        }
    }

    private fun extractSourceDependency(map: Map<*, *>): SourceDependency {
        val sourceProjectPathString = map["sourceProjectPath"] as String
        val sourceProjectPath = Paths.get(sourceProjectPathString)
        val moduleMappingMap = map["moduleMapping"] as? Map<*, *> ?: emptyMap<String, String>()
        val moduleMapping = moduleMappingMap.mapKeys { entry -> entry.key as String }
            .mapValues { entry -> entry.value as String }
        return SourceDependency(sourceProjectPath, moduleMapping)
    }

    private fun loadMapOfString(
        key: List<String>,
        default: Map<String, String>
    ): Map<String, String> {
        val theObject = keyValueStore.loadMapOrEmpty(key)
        if (theObject.isEmpty()) return default
        return theObject.mapKeys { entry -> entry.key as String }
            .mapValues { entry -> entry.value as String }
    }
}
