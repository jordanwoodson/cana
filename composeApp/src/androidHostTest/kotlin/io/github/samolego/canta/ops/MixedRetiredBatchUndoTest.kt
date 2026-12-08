package io.github.samolego.canta.ops

import io.github.samolego.canta.data.HistorySerializer
import io.github.samolego.canta.data.HistoryStore
import io.github.samolego.canta.data.proto.OperationRecord
import io.github.samolego.canta.data.proto.PlannedBatch
import io.github.samolego.canta.generated.resources.Res
import io.github.samolego.canta.generated.resources.undo_needs_recovery_script
import io.github.samolego.canta.testing.testStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.file.Files

/**
 * An older preset could uninstall one app and restrict another's metered data in the same batch. The
 * privacy record can no longer be undone in Cana, but it must not hide Undo for the uninstall.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MixedRetiredBatchUndoTest {
    private val uninstall = OperationRecord(id = "uninstall", batchId = "preset-batch", timestampMs = 1L, userId = 0,
        packageName = "removed.app", action = "uninstall", previousState = "{\"installed\":true,\"enabled\":true,\"enabledSetting\":0}",
        completed = true, success = true, changed = true)
    private val metered = OperationRecord(id = "metered", batchId = "preset-batch", timestampMs = 2L, userId = 0,
        packageName = "restricted.app", action = "metered", previousState = "{\"appId\":10123,\"meteredPolicy\":0}",
        completed = true, success = true, changed = true)

    @Test fun batchUndoSkipsTheRetiredRecordAndUndoesTheRest() = runBlocking {
        val dir = Files.createTempDirectory("cana-mixed-batch").toFile()
        try {
            val store = HistoryStore(testStore(HistorySerializer, produceFile = { dir.resolve("history.pb") }))
            listOf(uninstall, metered).forEach { store.append(it) }
            val records = store.records.first()
            val plans = listOf(PlannedBatch(id = "preset-batch", completed = true))
            assertEquals(setOf("preset-batch"), ManagementPolicy.undoableBatchIds(records, plans, null))

            val undone = mutableListOf<String>()
            val undo = UndoCoordinator(store, null) { record, _, _ -> undone += record.id; OperationResult(true, "done") }
            val result = undo.undo(ManagementPolicy.candidates(records).filter { it.batchId == "preset-batch" })
            assertEquals(listOf("uninstall"), undone)
            assertEquals(0, result.failureCount)
            assertEquals(1, result.successCount)
            assertEquals(1, result.skippedCount)
            val skipped = result.results.single { it.skipped }.message
            assertTrue(skipped, skipped.startsWith("restricted.app · user 0: "))
            assertTrue(skipped, skipped.endsWith(getString(Res.string.undo_needs_recovery_script)))
        } finally { dir.deleteRecursively() }
    }

    @Test fun aBatchOfOnlyRetiredRecordsIsStillNotOffered() {
        val alone = metered.copy(batchId = "privacy-batch")
        assertEquals(emptySet<String>(), ManagementPolicy.undoableBatchIds(listOf(alone),
            listOf(PlannedBatch(id = "privacy-batch", completed = true)), null))
    }
}
