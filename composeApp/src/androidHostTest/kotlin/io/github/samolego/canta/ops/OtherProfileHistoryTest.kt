package io.github.samolego.canta.ops

import io.github.samolego.canta.data.HistorySerializer
import io.github.samolego.canta.data.HistoryStore
import io.github.samolego.canta.data.proto.OperationRecord
import io.github.samolego.canta.data.proto.PlannedBatch
import io.github.samolego.canta.testing.testStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

/**
 * Cana manages only the profile it runs in, but older Cana versions could act in another profile (user 10).
 * Their history records still load, still restore in that user, and Undo still runs them in that user.
 */
class OtherProfileHistoryTest {
    private val ownDisable = OperationRecord(id = "own", batchId = "own-batch", timestampMs = 1L, userId = 0,
        packageName = "own.app", action = "disable", previousState = "{\"enabledSetting\":0}",
        completed = true, success = true, changed = true)
    private val workDisable = OperationRecord(id = "work", batchId = "work-batch", timestampMs = 2L, userId = 10,
        packageName = "test.app", action = "disable", previousState = "{\"enabledSetting\":0}",
        completed = true, success = true, changed = true)
    private val workUninstall = OperationRecord(id = "work-uninstall", batchId = "work-batch", timestampMs = 3L, userId = 10,
        packageName = "other.app", action = "uninstall", previousState = "{\"installed\":true,\"enabledSetting\":0}",
        completed = true, success = true, changed = true)

    @Test fun otherProfileRecordsLoadAndRestoreInTheirOwnUser() = runBlocking {
        val dir = Files.createTempDirectory("cana-other-profile").toFile()
        try {
            val file = dir.resolve("history.pb")
            val store = HistoryStore(testStore(HistorySerializer, produceFile = { file }))
            listOf(ownDisable, workDisable, workUninstall).forEach { store.append(it) }
            val records = HistoryStore(testStore(HistorySerializer, produceFile = { file })).records.first()
            assertEquals(listOf(0, 10, 10), records.map { it.userId })

            val commands = records.drop(1).flatMap { RestoreScript.plan(it).commands }
            assertTrue(commands.isNotEmpty())
            commands.forEach { assertEquals(it.toString(), "10", it[it.indexOf("--user") + 1]) }
            assertTrue(RestoreScript.generate(records).contains("'--user' '10' 'test.app'"))
            assertTrue(RestoreScript.generate(records).contains("'--user' '0' 'own.app'"))
        } finally { dir.deleteRecursively() }
    }

    @Test fun undoOfAnOtherProfileBatchRunsInTheRecordedUser() = runBlocking {
        val dir = Files.createTempDirectory("cana-other-profile-undo").toFile()
        try {
            val store = HistoryStore(testStore(HistorySerializer, produceFile = { dir.resolve("history.pb") }))
            listOf(ownDisable, workDisable, workUninstall).forEach { store.append(it) }
            val records = store.records.first()
            val plans = listOf(PlannedBatch(id = "own-batch", completed = true), PlannedBatch(id = "work-batch", completed = true))
            assertEquals(setOf("own-batch", "work-batch"), ManagementPolicy.undoableBatchIds(records, plans, null))

            val calls = mutableListOf<Pair<OperationRecord, Set<String>>>()
            val undo = UndoCoordinator(store, null) { record, _, approved ->
                calls += record to approved
                OperationResult(true, "done")
            }
            val batch = undo.lastBatch()
            assertEquals(setOf("work", "work-uninstall"), batch.map { it.id }.toSet())
            val result = undo.undo(batch, approved = mapOf(10 to setOf("warning"), 0 to setOf("other-warning")))
            assertEquals(0, result.failureCount)
            assertEquals(listOf(10, 10), calls.map { it.first.userId })
            assertTrue(calls.all { it.second == setOf("warning") })
            assertTrue(result.results.all { it.message.contains("user 10") })
        } finally { dir.deleteRecursively() }
    }
}
