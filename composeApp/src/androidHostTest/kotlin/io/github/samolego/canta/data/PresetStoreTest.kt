package io.github.samolego.canta.data

import io.github.samolego.canta.testing.MemoryStorage
import io.github.samolego.canta.data.proto.CantaPresetProto
import io.github.samolego.canta.data.proto.PresetLockdownProto
import io.github.samolego.canta.data.proto.PresetsListProto
import io.github.samolego.canta.ops.PresetPreview
import io.github.samolego.canta.data.preset.savedForOtherProfileKind
import io.github.samolego.canta.data.preset.CantaPresetData
import io.github.samolego.canta.data.preset.CantaPresetStore
import io.github.samolego.canta.data.preset.PresetImportResult
import io.github.samolego.canta.data.preset.presetsStore
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.protobuf.ProtoBuf
import java.nio.file.Files

@OptIn(ExperimentalSerializationApi::class)
class PresetStoreTest {
    @Test fun repeatedInitializationMigratesOnce() = runBlocking {
        val legacy = CantaPresetProto(name = "Legacy", apps = listOf("old.app"))
        val backing = MemoryStorage(ProtoBuf.encodeToByteArray(PresetsListProto.serializer(), PresetsListProto(listOf(legacy))))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val store = CantaPresetStore(presetsStore(backing))
            val first = store.initialize(scope)
            assertSame(first, store.initialize(scope))
            val loaded = first.first { it.loaded }
            assertTrue(loaded.presets.single().uuid.isNotEmpty())
            assertEquals(setOf("old.app"), loaded.presets.single().apps)
            assertEquals(1, backing.writes)
        } finally { scope.cancel() }
    }

    @Test fun storedPrivacyLockdownIsDroppedOnTheNextWriteAndTheProfileKindIsKept() = runBlocking {
        val stored = CantaPresetProto(name = "Older", apps = listOf("remove.me"), uuid = "older-id", profileKind = "WORK",
            lockdown = listOf(PresetLockdownProto("keep.me", revokePermissions = true, blockNetwork = true)))
        val backing = MemoryStorage(ProtoBuf.encodeToByteArray(PresetsListProto.serializer(), PresetsListProto(listOf(stored))))
        val store = CantaPresetStore(presetsStore(backing))
        val loaded = store.presetsFlow.first().single()
        assertEquals(CantaPresetData("Older", "", 0, setOf("remove.me"), version = loaded.version, uuid = "older-id",
            savedProfileKind = "WORK"), loaded)
        assertTrue(store.updatePreset(loaded, loaded.copy(description = "Edited")))
        val written = ProtoBuf.decodeFromByteArray(PresetsListProto.serializer(), backing.content!!).presets.single()
        assertTrue(written.lockdown.isEmpty())
        assertEquals("WORK", written.profileKind)
        assertEquals(listOf("remove.me"), written.apps)
    }

    @Test fun storedProfileScopedPresetsLoadAsOrdinaryPresets() = runBlocking {
        val kinds = listOf("WORK", "PERSONAL", "work", "FUTURE_PROFILE")
        val stored = kinds.mapIndexed { i, kind ->
            CantaPresetProto(name = kind, apps = listOf("remove.me"), uuid = "id-$i", profileKind = kind)
        } + CantaPresetProto(name = "Plain", apps = listOf("remove.me"), uuid = "plain")
        val backing = MemoryStorage(ProtoBuf.encodeToByteArray(PresetsListProto.serializer(), PresetsListProto(stored)))
        val store = CantaPresetStore(presetsStore(backing))
        val loaded = store.presetsFlow.first()
        assertEquals(kinds + "Plain", loaded.map { it.name })
        val plain = loaded.last()
        loaded.forEachIndexed { i, preset ->
            assertEquals(plain.copy(name = preset.name, uuid = preset.uuid, savedProfileKind = kinds.getOrNull(i)), preset)
            if (i < kinds.size) assertEquals("id-$i", preset.uuid)
        }
        val review = PresetPreview.forProfiles(loaded.first(), listOf(
            io.github.samolego.canta.ops.PresetProfileInventory(0, installedPackages = setOf("remove.me"))))
        assertTrue(review.single().inventoryAvailable)
        assertTrue(review.single().missingPackages.isEmpty())
    }

    @Test fun applyingAPresetSavedForAnotherKindOfProfileSaysSo() {
        val work = CantaPresetData("Work", "", 0, setOf("remove.me"), savedProfileKind = "WORK")
        assertEquals("WORK", work.savedForOtherProfileKind("PERSONAL"))
        assertEquals("WORK", work.savedForOtherProfileKind(null))
        assertNull(work.savedForOtherProfileKind("WORK"))
        assertNull(work.copy(savedProfileKind = "work").savedForOtherProfileKind("WORK"))
        assertNull(work.copy(savedProfileKind = null).savedForOtherProfileKind("PERSONAL"))
    }

    @Test fun cancelDoesNotWriteAndConfirmationPersistsExactlyTheReviewedRevision() = runBlocking {
        val directory = Files.createTempDirectory("cana-preset").toFile()
        val job = SupervisorJob()
        val reopenedJob = SupervisorJob()
        try {
            val file = directory.resolve("presets.pb")
            val store = CantaPresetStore(presetsStore(FileAppStorage(file)))
            val original = CantaPresetData("Before", "Saved", 10, setOf("old.app"), uuid = "same-id")
            assertTrue(store.savePreset(original))
            val imported = original.copy(name = "After", apps = setOf("new.app"))
            val review = PresetPreview.reviewImport(imported, store.presetsFlow.first(), emptyList())
            assertEquals(original, store.presetsFlow.first().single())
            assertEquals(PresetImportResult.SAVED, store.saveReviewedImport(review))
            job.cancelAndJoin()
            val reopened = CantaPresetStore(presetsStore(FileAppStorage(file)))
            assertEquals(imported, reopened.presetsFlow.first().single())
        } finally { job.cancelAndJoin(); reopenedJob.cancelAndJoin(); directory.deleteRecursively() }
    }

    @Test fun changedSavedPresetRequiresAnotherReviewInsteadOfBeingOverwritten() = runBlocking {
        val store = CantaPresetStore(presetsStore(MemoryStorage()))
        val original = CantaPresetData("Original", "", 1, setOf("old.app"), uuid = "same-id")
        assertTrue(store.savePreset(original))
        val review = PresetPreview.reviewImport(original.copy(apps = setOf("new.app")), listOf(original), emptyList())
        val concurrentEdit = original.copy(description = "Edited after review")
        assertTrue(store.updatePreset(original, concurrentEdit))
        assertEquals(PresetImportResult.REVIEW_CHANGED, store.saveReviewedImport(review))
        assertEquals(concurrentEdit, store.presetsFlow.first().single())
    }

    @Test fun newIdentityCollisionAfterReviewIsNeverSilentlyDuplicated() = runBlocking {
        val store = CantaPresetStore(presetsStore(MemoryStorage()))
        val imported = CantaPresetData("Import", "", 1, setOf("new.app"), uuid = "same-id")
        val review = PresetPreview.reviewImport(imported, emptyList(), emptyList())
        val concurrent = imported.copy(name = "Other preset")
        assertTrue(store.savePreset(concurrent))
        assertEquals(PresetImportResult.REVIEW_CHANGED, store.saveReviewedImport(review))
        assertEquals(concurrent, store.presetsFlow.first().single())
    }
}
