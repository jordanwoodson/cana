package io.github.samolego.canta.data

import io.github.samolego.canta.testing.testStore
import io.github.samolego.canta.data.proto.AppSettingsProto
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.protobuf.ProtoBuf
import io.github.samolego.canta.data.bloat.ANDROID_DEBLOAT_LIST_URL
import io.github.samolego.canta.data.bloat.DEFAULT_BLOAT_URL
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalSerializationApi::class)
class SettingsRecoveryTest {
    @get:Rule val folder = TemporaryFolder()

    private suspend fun open(file: File, block: suspend (CantaSettings) -> Unit) {
        val job = SupervisorJob()
        val store = testStore(AppSettingsSerializer, corruptionHandler = { settingsRecoveryDefaults },
            migrations = listOf(ListSourceMigration)) { file }
        try { block(CantaSettings(store)) } finally { job.cancelAndJoin() }
    }

    @Test fun missingFileStartsNormallyButCorruptFilesStayLockedAcrossRestarts() = runBlocking {
        open(File(folder.root, "fresh.pb")) { assertFalse(it.snapshot().settingsRecoveryRequired) }
        for ((i, bytes) in listOf(byteArrayOf(), byteArrayOf(0x80.toByte())).withIndex()) {
            val file = folder.newFile("corrupt-$i.pb").apply { writeBytes(bytes) }
            open(file) { assertTrue(it.snapshot().settingsRecoveryRequired && it.snapshot().authEnabled) }
            open(file) {
                assertTrue(it.snapshot().settingsRecoveryRequired)
                it.acknowledgeSettingsRecovery()
            }
            open(file) { assertTrue(!it.snapshot().settingsRecoveryRequired && it.snapshot().authEnabled) }
        }
    }

    @Test fun explicitArchiveSelectionSurvivesAfterLegacyDefaultMigratesOnce() = runBlocking {
        val file = folder.newFile("legacy.pb")
        file.writeBytes(ProtoBuf.encodeToByteArray(AppSettingsProto.serializer(), AppSettingsProto(
            bloatListUrl = ANDROID_DEBLOAT_LIST_URL, bloatCacheUrl = ANDROID_DEBLOAT_LIST_URL, bloatEtag = "old", authEnabled = true)))
        open(file) {
            val migrated = it.snapshot()
            assertEquals(DEFAULT_BLOAT_URL, migrated.bloatListUrl)
            assertTrue(migrated.listSourceMigrated && migrated.authEnabled && migrated.bloatEtag.isEmpty())
            it.setBloatListUrl(ANDROID_DEBLOAT_LIST_URL)
        }
        open(file) { assertEquals(ANDROID_DEBLOAT_LIST_URL, it.snapshot().bloatListUrl) }
    }
}
