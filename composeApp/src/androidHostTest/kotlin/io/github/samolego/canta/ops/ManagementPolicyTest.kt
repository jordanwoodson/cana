package io.github.samolego.canta.ops

import io.github.samolego.canta.data.proto.OperationRecord
import io.github.samolego.canta.data.proto.PlannedBatch
import org.junit.Assert.*
import org.junit.Test

class ManagementPolicyTest {
    private fun batch(id: String, completed: Boolean = true) = PlannedBatch(id = id, completed = completed)
    private fun record(id: String, batch: String, action: String = "disable", user: Int = 10,
        pkg: String = "test.app", after: String = "{}") = OperationRecord(id = id, batchId = batch, action = action, userId = user, packageName = pkg, previousState = "{\"installed\":true}", afterState = after, completed = true, changed = true)

    @Test fun undoableBatchesIncludeLatestAndOlderDisjointButExcludeOverlap() {
        val older = record("a", "one", pkg = "same")
        val disjoint = record("b", "two", pkg = "other")
        val latest = record("c", "three", pkg = "same")
        val records = listOf(older, disjoint, latest)
        val plans = listOf(batch("one"), batch("two"), batch("three"))
        assertEquals(setOf("two", "three"), ManagementPolicy.undoableBatchIds(records, plans, null))
        assertEquals(emptySet<String>(), ManagementPolicy.undoableBatchIds(records, plans, "three"))
        assertEquals(setOf("two", "three"), ManagementPolicy.undoableBatchIds(records, plans, null))
    }

    @Test fun undoingLaterOverlapMakesOlderBatchUndoableAgain() {
        val older = record("a", "one", pkg = "same")
        val later = record("b", "two", pkg = "same")
        val undo = record("u", "undo", pkg = "same").copy(undoOf = "b", success = true)
        assertEquals(setOf("one"), ManagementPolicy.undoableBatchIds(listOf(older, later, undo),
            listOf(batch("one"), batch("two")), null))
    }

    @Test fun incompleteBatchCannotBeUndone() {
        val records = listOf(record("a", "one"))
        assertEquals(emptySet<String>(), ManagementPolicy.undoableBatchIds(records, listOf(batch("one", false)), null))
    }

    @Test fun lastBatchReversesPartialChangesAndSkipsAutomationAndUnchanged() {
        val first = record("a", "one")
        val partial = record("b", "one").copy(success = false)
        val unchanged = record("c", "two").copy(changed = false)
        val automatic = record("d", "three", "network_reapply")
        assertEquals(listOf(partial, first), ManagementPolicy.lastBatch(listOf(first, partial, unchanged, automatic)))
    }
    @Test fun successfulUndoIsExcludedButFailedUndoLeavesOriginalRetryable() {
        val a = record("a", "one")
        val b = record("b", "one")
        val undoA = record("ua", "undo").copy(undoOf = "a", success = true)
        val undoB = record("ub", "undo").copy(undoOf = "b", success = false)
        assertEquals(listOf(b), ManagementPolicy.lastBatch(listOf(a, b, undoA, undoB)))
    }
    @Test fun pendingIntentWithPriorStateRemainsRecoverable() {
        val pending = record("p", "pending").copy(completed = false, changed = false)
        assertEquals(listOf(pending), ManagementPolicy.lastBatch(listOf(pending)))
    }
    @Test fun otaFindsReturnedRemovalAndNewSystemOnlyInKnownProfiles() {
        val before = listOf(PackageInventory(0, setOf("old.app"), setOf("old.app")), PackageInventory(10, emptySet(), setOf("old.app")))
        val after = listOf(PackageInventory(0, setOf("old.app"), setOf("old.app")),
            PackageInventory(10, setOf("old.app", "new.system", "new.user"), setOf("old.app", "new.system")),
            PackageInventory(11, setOf("fresh.profile"), setOf("fresh.profile")))
        val records = listOf(record("r", "batch", "uninstall", after = "{\"installed\":false}", pkg = "old.app"))
        assertEquals(setOf(OtaChange(10, "old.app", true), OtaChange(10, "new.system", false)),
            ManagementPolicy.otaChanges("old", "new", before, after, records).toSet())
        assertTrue(ManagementPolicy.otaChanges("new", "new", before, after, records).isEmpty())
        assertTrue(ManagementPolicy.otaChanges("", "new", before, after, records).isEmpty())
    }
    @Test fun laterReinstallCancelsRemovalIntentAndFailedUnchangedRemovalDoesNotCreateOne() {
        val inventory = listOf(PackageInventory(10, setOf("test.app"), setOf("test.app")))
        val removed = record("r", "b", "uninstall", after = "{\"installed\":false}")
        val restored = record("u", "undo", "uninstall", after = "{\"installed\":true}").copy(undoOf = "r")
        assertTrue(ManagementPolicy.otaChanges("a", "b", inventory, inventory, listOf(removed, restored)).isEmpty())
        val failed = removed.copy(changed = false, afterState = "{\"installed\":true}")
        assertTrue(ManagementPolicy.otaChanges("a", "b", inventory, inventory, listOf(failed)).isEmpty())
    }
    @Test fun unusedFilterDistinguishesUnavailableAndNewInstallsFromNeverUsed() {
        val day = 86_400_000L
        val now = 200 * day
        assertFalse(ManagementPolicy.unused90Days(null, day, now))
        assertFalse(ManagementPolicy.unused90Days(0, 180 * day, now))
        assertFalse(ManagementPolicy.unused90Days(150 * day, day, now))
        assertTrue(ManagementPolicy.unused90Days(0, day, now))
        assertTrue(ManagementPolicy.unused90Days(110 * day, day, now))
    }
    @Test fun failedRepeatRemovalDoesNotEraseAnEarlierRemovalIntent() {
        val inventory = listOf(PackageInventory(10, setOf("test.app"), setOf("test.app")))
        val removed = record("r", "b", "uninstall", after = "{\"installed\":false}")
        val repeat = removed.copy(id = "again", changed = false, success = false)
        assertEquals(listOf(OtaChange(10, "test.app", true)), ManagementPolicy.otaChanges("a", "b", inventory, inventory, listOf(removed, repeat)))
    }
}
