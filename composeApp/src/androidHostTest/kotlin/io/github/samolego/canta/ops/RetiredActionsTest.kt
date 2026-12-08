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
 * the Components tab, the Suspend action and the privacy controls.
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

    @Test fun undoingAnUnsuspendIsRefusedBecauseItWouldSuspendTheAppAgain() {
        val unsuspend = OperationRecord(id = "unsuspend", batchId = "unsuspend-batch", timestampMs = 6L, userId = 10,
            packageName = "test.app", action = "unsuspend", completed = true, success = true, changed = true, resultMessage = "Applied",
            previousState = "{\"installed\":true,\"enabledSetting\":0,\"suspended\":true}",
            intendedState = "{\"suspended\":false}", afterState = "{\"installed\":true,\"enabledSetting\":0,\"suspended\":false}")
        val disable = OperationRecord(id = "disable", batchId = "disable-batch", timestampMs = 1L, userId = 10,
            packageName = "other.app", action = "disable", previousState = "{\"enabledSetting\":0}", completed = true, success = true, changed = true)
        val records = listOf(disable, unsuspend)
        val plans = listOf(PlannedBatch(id = "disable-batch", completed = true), PlannedBatch(id = "unsuspend-batch", completed = true))
        // The unsuspend is still the last batch, so Undo last batch reaches it and is refused instead of undoing the disable.
        assertEquals(listOf(unsuspend), ManagementPolicy.lastBatch(records))
        assertEquals(setOf("disable-batch"), ManagementPolicy.undoableBatchIds(records, plans, null))
        assertTrue("unsuspend" in ManagementPolicy.undoRefused)
        assertFalse("suspend" in ManagementPolicy.undoRefused)
        // Unsuspend is still an action: a pending one is settled from the device, not closed as unsupported.
        assertFalse("unsuspend" in ManagementPolicy.retiredActions)
        assertTrue(PendingPackageRecovery.handles("unsuspend"))
        assertTrue(PackageAction.entries.any { it.name == "UNSUSPEND" })
        // A successful Unsuspend offers no Undo after it finishes, as it would only be refused.
        assertEquals(emptyList<OperationRecord>(), BatchFeedbackPolicy.undoable(listOf(unsuspend)))
        assertEquals(listOf(disable), BatchFeedbackPolicy.undoable(listOf(disable, unsuspend)))
        // The restore script does not suspend the app again; it says the app stays unsuspended.
        val plan = RestoreScript.plan(unsuspend)
        assertTrue(plan.commands.isEmpty())
        assertTrue(plan.notes.isEmpty())
        val script = RestoreScript.generate(listOf(unsuspend))
        assertFalse(script.contains("'suspend'"))
        assertTrue(script.contains("# test.app was unsuspended and is left that way."))
        assertTrue(script.contains("manual_steps=0"))
    }

    // What the privacy controls stored: a permission revoke, a background restriction, a metered data deny and
    // a network block in a work profile, then the reapply and forget records of saved restrictions.
    private fun privacy(id: String, action: String, previous: String, after: String, user: Int = 10) = OperationRecord(id = id,
        batchId = "$id-batch", timestampMs = 10L + id.length, userId = user, packageName = "test.app", action = action,
        completed = true, success = true, changed = true, resultMessage = "Applied", previousState = previous, afterState = after)
    private val permissions = privacy("permissions", "permissions",
        "{\"permissions\":[{\"name\":\"android.permission.CAMERA\",\"granted\":true,\"flags\":1}],\"snapshotSchema\":1}",
        "{\"permissions\":[{\"name\":\"android.permission.CAMERA\",\"granted\":false,\"flags\":3}],\"snapshotSchema\":1}")
    private val background = privacy("background", "background",
        "{\"runAnyInBackground\":\"allow\",\"standbyBucket\":10,\"snapshotSchema\":1}",
        "{\"runAnyInBackground\":\"ignore\",\"standbyBucket\":45,\"snapshotSchema\":1}")
    private val metered = privacy("metered", "metered",
        "{\"appId\":10123,\"meteredPolicy\":0,\"desiredMetered\":false,\"snapshotSchema\":1}",
        "{\"appId\":10123,\"meteredPolicy\":1,\"desiredMetered\":true,\"snapshotSchema\":1}")
    private val network = privacy("network", "network",
        "{\"appId\":10123,\"networkRule\":0,\"chainEnabled\":true,\"desiredBlock\":false,\"snapshotSchema\":1}",
        "{\"appId\":10123,\"networkRule\":2,\"chainEnabled\":true,\"desiredBlock\":true,\"snapshotSchema\":1}")
    private val reapply = privacy("network_reapply", "network_reapply",
        "{\"appId\":10123,\"networkRule\":0,\"chainEnabled\":true,\"snapshotSchema\":1}",
        "{\"appId\":10123,\"networkRule\":2,\"chainEnabled\":true,\"snapshotSchema\":1}", user = 0)
    private val forget = privacy("metered_forget", "metered_forget", "{\"desiredMetered\":true}", "{\"desiredMetered\":false}")

    @Test fun oldPrivacyRecordsStillLoadAndTheRestoreScriptStillRestoresThem() = runBlocking {
        val dir = Files.createTempDirectory("cana-retired").toFile()
        try {
            val file = dir.resolve("history.pb")
            val store = HistoryStore(testStore(HistorySerializer, produceFile = { file }))
            listOf(permissions, background, metered, network, reapply, forget).forEach { store.append(it) }
            val records = HistoryStore(testStore(HistorySerializer, produceFile = { file })).records.first()
            assertEquals(listOf("permissions", "background", "metered", "network", "network_reapply", "metered_forget"), records.map { it.id })

            val plans = records.associate { it.id to RestoreScript.plan(it) }
            assertTrue(plans.getValue("permissions").commands.contains(listOf("pm", "grant", "--user", "10", "test.app", "android.permission.CAMERA")))
            assertEquals(listOf("cmd", "appops", "set", "--user", "10", "test.app", "RUN_ANY_IN_BACKGROUND", "allow"),
                plans.getValue("background").commands.first())
            assertEquals(listOf(listOf("cana_metered", "1010123", "0")), plans.getValue("metered").commands)
            // Android lifts a profile's network block at the next restart, and nothing else can lift it.
            assertTrue(plans.getValue("network").commands.isEmpty())
            assertTrue(plans.getValue("network").notes.single().contains("Restart the device"))
            assertEquals(listOf(listOf("cmd", "connectivity", "set-package-networking-enabled", "true", "test.app")),
                plans.getValue("network_reapply").commands)
            assertEquals(RestorePlan(emptyList()), plans.getValue("metered_forget"))

            val script = RestoreScript.generate(records)
            assertTrue(script.contains("cana_metered() {"))
            assertTrue(script.contains("run 'cana_metered' '1010123' '0'"))
            assertFalse(script.contains("app_process"))
            assertTrue(script.contains("manual_steps=1"))
        } finally { dir.deleteRecursively() }
    }

    @Test fun lastPrivacyBatchIsRefusedForUndoAndNoLongerRecoveredAsPending() {
        val disable = OperationRecord(id = "disable", batchId = "package-batch", userId = 0, packageName = "test.app",
            action = "disable", previousState = "{\"enabledSetting\":0}", completed = true, success = true, changed = true)
        for (record in listOf(permissions, background, metered, network, reapply)) {
            val records = listOf(disable, record)
            val plans = listOf(PlannedBatch(id = "package-batch", completed = true), PlannedBatch(id = record.batchId, completed = true))
            // Undo reaches the privacy record (and is refused), never the batch before it.
            if (record.action in setOf("permissions", "background", "metered", "network"))
                assertEquals(record.action, listOf(record), ManagementPolicy.lastBatch(records))
            assertEquals(record.action, setOf("package-batch"), ManagementPolicy.undoableBatchIds(records, plans, null))
        }
        for (action in listOf("permissions", "background", "metered", "network", "network_reapply", "metered_reapply",
            "network_forget", "metered_forget", "network_desired_restore", "metered_desired_restore")) {
            assertTrue(action, action in ManagementPolicy.retiredActions)
            // One left pending by an older Cana is closed as interrupted at startup, not settled as a package change.
            assertFalse(action, PendingPackageRecovery.handles(action))
        }
    }
}
