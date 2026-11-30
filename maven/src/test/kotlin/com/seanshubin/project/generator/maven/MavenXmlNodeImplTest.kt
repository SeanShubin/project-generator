package com.seanshubin.project.generator.maven

import com.seanshubin.project.generator.core.DeployTarget
import com.seanshubin.project.generator.core.Developer
import com.seanshubin.project.generator.core.Project
import com.seanshubin.project.generator.core.StringUtility
import com.seanshubin.project.generator.xml.XmlRendererImpl
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MavenXmlNodeImplTest {
    private val stubVersionLookup = object : VersionLookup {
        override fun latestProductionVersion(group: String, artifact: String) = "1.0.0"
    }
    private val xmlRenderer = XmlRendererImpl(StringUtility.indent)
    private val mavenXmlNode = MavenXmlNodeImpl(stubVersionLookup)

    @Test
    fun rootPomOmitsDeveloperSectionsWhenDeveloperIsNull() {
        val project = Project(
            prefix = listOf("com", "example"),
            name = listOf("sample"),
            description = "Sample Project",
            version = "1.0.0",
            language = "kotlin",
            developer = null,
            dependencies = emptyMap(),
            versionOverrides = emptyList(),
            global = emptyList(),
            modules = emptyMap(),
            javaVersion = "21"
        )
        val xml = mavenXmlNode.generateRootXml(project)
        val content = xmlRenderer.toLines(xml).joinToString("\n")
        assertFalse(content.contains("<url>"), "url element should be absent when developer is null")
        assertFalse(content.contains("<developers>"), "developers element should be absent when developer is null")
        assertFalse(content.contains("<scm>"), "scm element should be absent when developer is null")
    }

    @Test
    fun rootPomIncludesDeveloperSectionsWhenDeveloperIsPresent() {
        val developer = Developer(
            name = "Test Dev",
            githubName = "testdev",
            mavenUserName = "testdev",
            organization = "Test Org",
            url = "https://example.com"
        )
        val project = Project(
            prefix = listOf("com", "example"),
            name = listOf("sample"),
            description = "Sample Project",
            version = "1.0.0",
            language = "kotlin",
            developer = developer,
            dependencies = emptyMap(),
            versionOverrides = emptyList(),
            global = emptyList(),
            modules = emptyMap(),
            javaVersion = "21"
        )
        val xml = mavenXmlNode.generateRootXml(project)
        val content = xmlRenderer.toLines(xml).joinToString("\n")
        assertTrue(content.contains("<url>"), "url element should be present when developer is set")
        assertTrue(content.contains("<developers>"), "developers element should be present when developer is set")
        assertTrue(content.contains("<scm>"), "scm element should be present when developer is set")
    }

    @Test
    fun rootPomPublishesToMavenCentralByDefault() {
        val content = rootPom(sampleProject())
        assertTrue(content.contains("central-publishing-maven-plugin"), "central publishing plugin expected by default")
        assertTrue(content.contains("<id>stage</id>"), "stage profile expected by default")
        assertFalse(content.contains("<distributionManagement>"), "no distributionManagement by default")
    }

    @Test
    fun rootPomDeploysToRepositoryWhenGiven() {
        val target = DeployTarget.Repository(
            id = "nexus.example.com",
            releasesUrl = "https://nexus.example.com/releases",
            snapshotsUrl = "https://nexus.example.com/snapshots"
        )
        val content = rootPom(sampleProject().copy(deployTarget = target))
        assertFalse(
            content.contains("central-publishing-maven-plugin"),
            "central publishing plugin disables maven-deploy-plugin, so it must be absent"
        )
        assertFalse(content.contains("<id>stage</id>"), "stage profile only serves Maven Central")
        assertTrue(content.contains("<distributionManagement>"), "distributionManagement expected")
        assertTrue(content.contains("<url>https://nexus.example.com/releases</url>"), "releases url expected")
        assertTrue(content.contains("<snapshotRepository>"), "snapshot repository expected")
        assertTrue(content.contains("<url>https://nexus.example.com/snapshots</url>"), "snapshots url expected")
        assertTrue(content.contains("<id>nexus.example.com</id>"), "server id expected")
    }

    private fun sampleProject() = Project(
        prefix = listOf("com", "example"),
        name = listOf("sample"),
        description = "Sample Project",
        version = "1.0.0",
        language = "kotlin",
        developer = null,
        dependencies = emptyMap(),
        versionOverrides = emptyList(),
        global = emptyList(),
        modules = emptyMap(),
        javaVersion = "21"
    )

    private fun rootPom(project: Project): String =
        xmlRenderer.toLines(mavenXmlNode.generateRootXml(project)).joinToString("\n")
}
