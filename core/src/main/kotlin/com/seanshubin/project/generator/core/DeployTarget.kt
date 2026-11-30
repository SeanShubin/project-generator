package com.seanshubin.project.generator.core

/**
 * Where `mvn deploy` publishes the project's artifacts.
 *
 * The two targets are mutually exclusive at the pom level: Maven Central is
 * reached through Sonatype's central-publishing plugin, which installs itself
 * as a build extension and disables maven-deploy-plugin in every module, so a
 * pom that carries it can never deploy anywhere else.
 */
sealed interface DeployTarget {
    /**
     * Publish to Maven Central through the central-publishing plugin, with the
     * `stage` profile for signing and javadoc.  The default.
     */
    data object MavenCentral : DeployTarget

    /**
     * Publish to a Maven repository (Nexus, Artifactory, ...) with plain
     * maven-deploy-plugin, configured by `distributionManagement`.
     */
    data class Repository(
        val id: String,           // server id, matched against <server><id> in settings.xml for credentials
        val releasesUrl: String,  // where release versions are deployed
        val snapshotsUrl: String  // where -SNAPSHOT versions are deployed
    ) : DeployTarget
}
