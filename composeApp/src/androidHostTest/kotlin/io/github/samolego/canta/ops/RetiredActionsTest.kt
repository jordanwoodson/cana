package io.github.samolego.canta.ops

import io.github.samolego.canta.data.HistorySerializer
import io.github.samolego.canta.data.HistoryStore
import io.github.samolego.canta.data.proto.OperationRecord
import io.github.samolego.canta.data.proto.PlannedBatch
import io.github.samolego.canta.testing.testStore
import io.github.samolego.canta.ui.viewmodel.PackageAction
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

/**
 * History written by removed features: the Device settings page, the WRITE_SECURE_SETTINGS self-grant,
 * the Components tab and the Suspend action.
 */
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
    // Exactly what the Components tab stored when it disabled a tracker service.
    private val component = OperationRecord(id = "component", batchId = "component-batch", timestampMs = 4L, userId = 10,
        packageName = "test.app", action = "component", completed = true, success = true, changed = true, resultMessage = "Applied",
        previousState = "{\"installed\":true,\"enabledSetting\":0,\"component\":\"test.app/.Tracker\"}",
        intendedState = "{\"component\":\"test.app/.Tracker\",\"enabledSetting\":2}",
        afterState = "{\"installed\":true,\"component\":\"test.app/.Tracker\",\"enabledSetting\":2}")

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

    @Test fun oldComponentRecordsStillLoadAndRestoreTheComponent() = runBlocking {
        val dir = Files.createTempDirectory("cana-retired").toFile()
        try {
            val file = dir.resolve("history.pb")
            HistoryStore(testStore(HistorySerializer, produceFile = { file })).append(component)
            val records = HistoryStore(testStore(HistorySerializer, produceFile = { file })).records.first()
            assertEquals(listOf("component"), records.map { it.id })
            val plan = RestoreScript.plan(records.single())
            assertTrue(plan.notes.toString(), plan.notes.isEmpty())
            assertEquals(listOf(listOf("pm", "default-state", "--user", "10", "test.app/.Tracker")), plan.commands)
            assertTrue(RestoreScript.generate(records).contains("run 'pm' 'default-state' '--user' '10' 'test.app/.Tracker'"))
        } finally { dir.deleteRecursively() }
    }

    @Test fun lastComponentBatchIsRefusedForUndoAndNoLongerRecoveredAsPending() {
        val disable = OperationRecord(id = "disable", batchId = "package-batch", userId = 0, packageName = "test.app",
            action = "disable", previousState = "{\"enabledSetting\":0}", completed = true, success = true, changed = true)
        val records = listOf(disable, component)
        val plans = listOf(PlannedBatch(id = "package-batch", completed = true), PlannedBatch(id = "component-batch", completed = true))
        assertEquals(listOf(component), ManagementPolicy.lastBatch(records))
        assertEquals(setOf("package-batch"), ManagementPolicy.undoableBatchIds(records, plans, null))
        assertTrue("component" in ManagementPolicy.retiredActions)
        // A component change left pending by an older Cana is closed as interrupted, not settled as a package change.
        assertFalse(PendingPackageRecovery.handles("component"))
    }

    @Test fun oldSuspendRecordsStayUndoableByUnsuspendingAndCanaNoLongerOffersSuspend() {
        // What the removed Suspend action stored; Unsuspend still writes "unsuspend" records of the same shape.
        val suspend = OperationRecord(id = "suspend", batchId = "suspend-batch", timestampMs = 5L, userId = 10,
            packageName = "test.app", action = "suspend", completed = true, success = true, changed = true, resultMessage = "Applied",
            previousState = "{\"installed\":true,\"enabledSetting\":0,\"suspended\":false}",
            intendedState = "{\"suspended\":true}", afterState = "{\"installed\":true,\"enabledSetting\":0,\"suspended\":true}")
        assertEquals(listOf(listOf("pm", "unsuspend", "--user", "10", "test.app")), RestoreScript.plan(suspend).commands)
        assertFalse("suspend" in ManagementPolicy.retiredActions)
        assertEquals(setOf("suspend-batch"),
            ManagementPolicy.undoableBatchIds(listOf(suspend), listOf(PlannedBatch(id = "suspend-batch", completed = true)), null))
        assertTrue(PendingPackageRecovery.handles("suspend"))

        assertTrue(PackageAction.entries.none { it.name == "SUSPEND" })
    }
}
