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

/** History written by the removed Device settings page and WRITE_SECURE_SETTINGS self-grant. */
class RetiredActionsTest {
    // Exactly what the Device settings page stored for a captive-portal change and a Data Saver change.
    private val captivePortal = OperationRecord(id = "portal", batchId = "portal-batch", timestampMs = 2L, userId = 0,
        action = "system", completed = true, success = true, changed = true, resultMessage = "Applied",
        previousState = "{\"control\":\"CAPTIVE_PORTAL\",\"settings\":{\"captive_portal_mode\":null,\"captive_portal_http_url\":null," +
            "\"captive_portal_https_url\":\"https://example.com/204\",\"captive_portal_fallback_url\":null," +
            "\"captive_portal_other_fallback_urls\":null,\"captive_portal_use_https\":null},\"snapshotSchema\":1}",
        afterState = "{\"control\":\"CAPTIVE_PORTAL\",\"settings\":{\"captive_portal_mode\":\"0\"},\"snapshotSchema\":1}")
    private val dataSaver = OperationRecord(id = "saver", batchId = "saver-batch", timestampMs = 3L, userId = 0,
        action = "system", completed = true, success = true, changed = true, resultMessage = "Applied",
        previousState = "{\"control\":\"DATA_SAVER\",\"dataSaver\":false,\"snapshotSchema\":1}",
        afterState = "{\"control\":\"DATA_SAVER\",\"dataSaver\":true,\"snapshotSchema\":1}")
    private val secureGrant = OperationRecord(id = "grant", batchId = "grant-batch", timestampMs = 1L, userId = 0,
        packageName = "io.github.jordanwoodson.cana", action = "self_grant_secure_settings", completed = true, success = true,
        changed = true, previousState = "{\"granted\":false}", afterState = "{\"granted\":true}")

    @Test fun oldDeviceSettingsRecordsStillLoadAndProduceTheirRestoreCommands() = runBlocking {
        val dir = Files.createTempDirectory("cana-retired").toFile()
        try {
            val file = dir.resolve("history.pb")
            val store = HistoryStore(testStore(HistorySerializer, produceFile = { file }))
            listOf(secureGrant, captivePortal, dataSaver).forEach { store.append(it) }
            val records = HistoryStore(testStore(HistorySerializer, produceFile = { file })).records.first()
            assertEquals(listOf("grant", "portal", "saver"), records.map { it.id })

            val portal = RestoreScript.plan(records[1])
            assertTrue(portal.notes.toString(), portal.notes.isEmpty())
            assertTrue(portal.commands.contains(listOf("settings", "delete", "global", "captive_portal_mode")))
            assertTrue(portal.commands.contains(listOf("settings", "put", "global", "captive_portal_https_url", "https://example.com/204")))
            assertEquals(listOf(listOf("cmd", "netpolicy", "set", "restrict-background", "false")), RestoreScript.plan(records[2]).commands)

            val script = RestoreScript.generate(records)
            assertTrue(script.contains("run 'cmd' 'netpolicy' 'set' 'restrict-background' 'false'"))
            assertTrue(script.contains("run 'settings' 'delete' 'global' 'captive_portal_use_https'"))
            assertTrue(script.contains("manual_steps=0"))
        } finally { dir.deleteRecursively() }
    }

    @Test fun secureSettingsGrantNeedsNoRestoreNowThatCanaDoesNotRequestIt() {
        val plan = RestoreScript.plan(secureGrant)
        assertTrue(plan.commands.isEmpty())
        assertTrue(plan.notes.isEmpty())
    }

    @Test fun lastDeviceSettingsBatchIsNotOfferedForUndoButStillCountsAsTheLastBatch() {
        val disable = OperationRecord(id = "disable", batchId = "package-batch", userId = 0, packageName = "test.app",
            action = "disable", previousState = "{\"enabledSetting\":0}", completed = true, success = true, changed = true)
        val records = listOf(disable, captivePortal)
        val plans = listOf(PlannedBatch(id = "package-batch", completed = true), PlannedBatch(id = "portal-batch", completed = true))
        // Undo of the last batch reaches the retired record (and is refused), never the batch before it.
        assertEquals(listOf(captivePortal), ManagementPolicy.lastBatch(records))
        assertEquals(setOf("package-batch"), ManagementPolicy.undoableBatchIds(records, plans, null))
        assertTrue("system" in ManagementPolicy.retiredActions)
    }
}
