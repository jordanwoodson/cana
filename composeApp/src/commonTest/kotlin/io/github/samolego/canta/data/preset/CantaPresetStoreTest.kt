@file:OptIn(ExperimentalSerializationApi::class)

package io.github.samolego.canta.data.preset

import io.github.samolego.canta.data.proto.CantaPresetProto
import io.github.samolego.canta.data.proto.PresetsListProto
import io.github.samolego.canta.testing.MemoryStorage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.protobuf.ProtoBuf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CantaPresetStoreTest {

    @Test
    fun presetsFromBeforeUuidsGetOneThatSurvivesReload() = runTest {
        val legacy = PresetsListProto(
            listOf(
                CantaPresetProto(name = "A", createdDate = 1, apps = listOf("com.a")),
                CantaPresetProto(name = "B", createdDate = 2, apps = listOf("com.b")),
            )
        )
        val storage = MemoryStorage(ProtoBuf.encodeToByteArray(PresetsListProto.serializer(), legacy))

        val store = CantaPresetStore(presetsStore(storage))
        val uuids = store.presetsFlow.first().map { it.uuid }
        assertTrue(uuids.all { it.isNotEmpty() })
        assertEquals(2, uuids.toSet().size)

        // The UUIDs the UI already holds are the ones persisted with the next update.
        store.savePreset(
            newPreset(
                "C",
                "",
                setOf("com.c")
            )
        )
        val reloaded = CantaPresetStore(presetsStore(storage)).presetsFlow.first()
        assertEquals(listOf("A", "B", "C"), reloaded.map { it.name })
        assertEquals(uuids, reloaded.take(2).map { it.uuid })
    }
}
