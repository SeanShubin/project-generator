package com.seanshubin.project.generator.source

import com.seanshubin.project.generator.core.DeployTarget
import com.seanshubin.project.generator.dynamic.core.KeyValueStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DeployTargetLoaderTest {
    @Test
    fun absentMeansMavenCentral() {
        val store = MapKeyValueStore(emptyMap())
        assertEquals(DeployTarget.MavenCentral, DeployTargetLoader.load(store))
    }

    @Test
    fun nullMeansMavenCentral() {
        val store = MapKeyValueStore(mapOf("deployTarget" to null))
        assertEquals(DeployTarget.MavenCentral, DeployTargetLoader.load(store))
    }

    @Test
    fun objectMeansRepository() {
        val store = MapKeyValueStore(
            mapOf(
                "deployTarget" to mapOf(
                    "id" to "nexus.example.com",
                    "releasesUrl" to "https://nexus.example.com/releases",
                    "snapshotsUrl" to "https://nexus.example.com/snapshots"
                )
            )
        )
        val expected = DeployTarget.Repository(
            id = "nexus.example.com",
            releasesUrl = "https://nexus.example.com/releases",
            snapshotsUrl = "https://nexus.example.com/snapshots"
        )
        assertEquals(expected, DeployTargetLoader.load(store))
    }

    @Test
    fun missingFieldsAreNamed() {
        val store = MapKeyValueStore(mapOf("deployTarget" to mapOf("id" to "nexus.example.com")))
        val error = assertFailsWith<IllegalArgumentException> { DeployTargetLoader.load(store) }
        assertTrue(error.message!!.contains("releasesUrl"), error.message)
        assertTrue(error.message!!.contains("snapshotsUrl"), error.message)
    }

    @Test
    fun nonObjectIsRejected() {
        val store = MapKeyValueStore(mapOf("deployTarget" to "nexus"))
        assertFailsWith<IllegalArgumentException> { DeployTargetLoader.load(store) }
    }

    @Test
    fun loadingDoesNotWriteDefaults() {
        val store = MapKeyValueStore(emptyMap())
        DeployTargetLoader.load(store)
        assertEquals(emptyList(), store.stored)
    }

    private class MapKeyValueStore(private val values: Map<String, Any?>) : KeyValueStore {
        val stored = mutableListOf<List<Any>>()
        override fun load(key: List<Any>): Any? = values[key.single()]
        override fun store(key: List<Any>, value: Any?) {
            stored.add(key)
        }

        override fun exists(key: List<Any>): Boolean = values.containsKey(key.single())
        override fun arraySize(key: List<Any>): Int = throw UnsupportedOperationException()
    }
}
