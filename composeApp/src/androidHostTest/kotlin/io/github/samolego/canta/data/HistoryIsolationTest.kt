package io.github.samolego.canta.data

import io.github.samolego.canta.testing.testStore
import io.github.samolego.canta.data.proto.OperationRecord
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

class HistoryIsolationTest {
    @Test fun restoredHistoryIsUnavailableBeforeBindingAndRetainedForReview() = runBlocking {
        val dir = Files.createTempDirectory("history-isolation").toFile()
        val job = SupervisorJob()
        try {
            val data = testStore(HistorySerializer, produceFile = { dir.resolve("history.pb") })
            val old = HistoryStore(data, installationId = "old-installation")
            old.append(OperationRecord(id = "old-action", action = "disable", previousState = "{\"enabledSetting\":0}"))
            val restored = HistoryStore(data, installationId = "new-installation")
            assertTrue(restored.records.first().isEmpty())
            restored.bindInstallation("new-installation")
            assertTrue(restored.records.first().isEmpty())
            assertEquals("old-action", restored.quarantinedRecords.first().single().id)
            restored.append(OperationRecord(id = "new-action"))
            assertEquals(listOf("new-action"), restored.records.first().map { it.id })
        } finally { job.cancelAndJoin(); dir.deleteRecursively() }
    }

    @Test fun archivedSuccessesRemainInRecoveryExportAndPendingRemainsLive() = runBlocking {
        val dir = Files.createTempDirectory("history-archive").toFile()
        val job = SupervisorJob()
        try {
            val data = testStore(HistorySerializer, produceFile = { dir.resolve("history.pb") })
            val store = HistoryStore(data, FileHistoryArchive(dir.resolve("archive")), completedLimit = 2)
            store.append(OperationRecord(id = "pending", previousState = "{}"))
            store.markPending("pending", "Uncertain", "{}")
            for (index in 0..4) {
                store.append(OperationRecord(id = "complete-$index", timestampMs = (10 - index).toLong(), previousState = "{}"))
                store.complete("complete-$index", true, "Changed", "{}", true)
            }
            assertEquals(3, store.records.first().size)
            assertTrue(store.records.first().first { it.id == "pending" }.outcomeUnknown)
            assertEquals(6, store.allRecords().size)
            assertEquals(listOf("pending", "complete-0", "complete-1", "complete-2", "complete-3", "complete-4"), store.allRecords().map { it.id })
            assertEquals(6, HistoryStore(data, FileHistoryArchive(dir.resolve("archive")), 2).allRecords().size)
        } finally { job.cancelAndJoin(); dir.deleteRecursively() }
    }
}
