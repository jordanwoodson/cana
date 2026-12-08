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
    @Test fun unusedFilterDistinguishesUnavailableAndNewInstallsFromNeverUsed() {
        val day = 86_400_000L
        val now = 200 * day
        assertFalse(ManagementPolicy.unused90Days(null, day, now))
        assertFalse(ManagementPolicy.unused90Days(0, 180 * day, now))
        assertFalse(ManagementPolicy.unused90Days(150 * day, day, now))
        assertTrue(ManagementPolicy.unused90Days(0, day, now))
        assertTrue(ManagementPolicy.unused90Days(110 * day, day, now))
    }
}
