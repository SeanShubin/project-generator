package com.seanshubin.project.generator.source

import com.seanshubin.project.generator.core.DeployTarget
import com.seanshubin.project.generator.dynamic.core.KeyValueStore

/**
 * Reads the optional `deployTarget` field of a project specification.
 *
 * Absent (or null) means Maven Central.  Otherwise it must be an object naming a
 * Maven repository:
 *
 * ```json
 * "deployTarget": {
 *   "id": "nexus.example.com",
 *   "releasesUrl": "https://nexus.example.com/repository/maven-releases",
 *   "snapshotsUrl": "https://nexus.example.com/repository/maven-snapshots"
 * }
 * ```
 *
 * Unlike most fields, missing parts are an error rather than a default written
 * back to the file: a made-up repository URL would only fail later, at deploy time.
 */
object DeployTargetLoader {
    private val KEY = listOf("deployTarget")
    private val FIELDS = listOf("id", "releasesUrl", "snapshotsUrl")

    fun load(keyStore: KeyValueStore): DeployTarget {
        if (!keyStore.exists(KEY)) return DeployTarget.MavenCentral
        val value = keyStore.load(KEY) ?: return DeployTarget.MavenCentral
        val map = value as? Map<*, *>
            ?: throw IllegalArgumentException("deployTarget must be an object with fields ${FIELDS.joinToString(", ")}")
        val missing = FIELDS.filter { (map[it] as? String).isNullOrBlank() }
        if (missing.isNotEmpty()) {
            throw IllegalArgumentException("deployTarget is missing ${missing.joinToString(", ")}")
        }
        return DeployTarget.Repository(
            id = map["id"] as String,
            releasesUrl = map["releasesUrl"] as String,
            snapshotsUrl = map["snapshotsUrl"] as String
        )
    }
}
