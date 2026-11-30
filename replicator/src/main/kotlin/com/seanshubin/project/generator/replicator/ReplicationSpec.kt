package com.seanshubin.project.generator.replicator

import java.nio.file.Path

data class ReplicationSpec(
    val sourceDirectory: Path,
    val newPrefix: List<String>,
    val generateCodeStructure: Boolean? = null,
    val verbatimPaths: List<String> = emptyList(),
    val developer: Any? = DEVELOPER_ABSENT,
    val deployTarget: Any? = DEPLOY_TARGET_ABSENT // when present, replaces deployTarget in the replica's project-specification.json
) {
    companion object {
        val DEVELOPER_ABSENT: Any = Any()
        val DEPLOY_TARGET_ABSENT: Any = Any()
    }
}
