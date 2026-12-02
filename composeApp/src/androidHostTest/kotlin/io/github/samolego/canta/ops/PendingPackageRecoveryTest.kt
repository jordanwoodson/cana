package io.github.samolego.canta.ops

import io.github.samolego.canta.data.proto.OperationRecord
import io.github.samolego.canta.util.InstallerCompletion
import io.github.samolego.canta.util.PackageInstallerResult.Result
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.TimeUnit

class PendingPackageRecoveryTest {
    @Test fun conflictsFollowTheTargetProfileAndSharedInstallerState() {
        fun conflicts(previous: String, next: String, user: Int) =
            PendingPackageRecovery.conflicts(removal(previous), "test.app", user, next)
        assertFalse(conflicts("network", "uninstall", 10))
        assertTrue(conflicts("component", "disable", 10))
        assertFalse(conflicts("component", "disable", 0))
        assertTrue(conflicts("component", "remove_updates", 0))
        assertTrue(conflicts("uninstall", "disable", 0))
        assertFalse(PendingPackageRecovery.conflicts(removal(), "different.app", 10, "uninstall"))
    }

    @Test fun interruptedPieReinstallCanSettleWithoutACallback() {
        val record = removal("reinstall").copy(previousState = "{\"installed\":false}")
        assertEquals(false, PendingPackageRecovery.settle(record, record.previousState, null, false, synchronousInstall = true))
        assertNull(PendingPackageRecovery.settle(record, record.previousState, null, false, synchronousInstall = false))
    }

    @Test fun delayedRemovalCannotSucceedWithoutVerifyingThePersistedOtherProfiles() {
        for (action in listOf("uninstall", "uninstall_keep_data", "remove_updates", "reinstall")) {
            val record = removal(action).copy(previousState = "{\"installed\":true,\"otherProfiles\":{\"0\":{\"installed\":true,\"versionCode\":4}}}", intendedState = "{\"installed\":false}")
            val removedPeer = "{\"installed\":false,\"otherProfiles\":{\"0\":{\"installed\":false,\"versionCode\":0}}}"
            assertEquals(action, false, PendingPackageRecovery.settle(record, removedPeer, Result(true, null), false))
            assertNull(PendingPackageRecovery.settle(record, "{\"installed\":false}", Result(true, null), false))
            assertNull(PendingPackageRecovery.settle(record, removedPeer, null, false))
            val preserved = "{\"installed\":false,\"otherProfiles\":{\"0\":{\"installed\":true,\"versionCode\":4}}}"
            assertEquals(true, PendingPackageRecovery.settle(record, preserved, Result(true, null), false))
            assertEquals(true, PendingPackageRecovery.settle(record, preserved, null, false))
        }
    }
    private fun removal(action: String = "uninstall") = OperationRecord(id = "pending", action = action, packageName = "test.app", userId = 10, previousState = "{\"installed\":true,\"updatedSystemApp\":true}")

    @Test fun delayedCallbackCanSettlePreviouslyUnknownRequest() {
        val completion = InstallerCompletion("request")
        val timedOut = completion.await(0, TimeUnit.MILLISECONDS)
        assertTrue(timedOut.outcomeUnknown)
        assertEquals("request", timedOut.requestId)
        assertNull(PendingPackageRecovery.settle(removal(), "{\"installed\":false}", null, awaiting = true))
        completion.complete(Result(true, null))
        assertFalse(completion.await(0, TimeUnit.MILLISECONDS).outcomeUnknown)
        assertEquals(true, PendingPackageRecovery.settle(removal(), "{\"installed\":false}", completion.terminalResult(), false))
    }
    @Test fun lostCallbackAndUnchangedStateRemainPendingAfterRestart() {
        assertNull(PendingPackageRecovery.settle(removal(), "{\"installed\":true}", null, false))
        assertEquals(true, PendingPackageRecovery.settle(removal(), "{\"installed\":false}", null, false))
    }
    @Test fun completedResetCannotMasqueradeAsCompletedUninstall() {
        assertEquals(false, PendingPackageRecovery.settle(removal(), "{\"installed\":true,\"updatedSystemApp\":false}", Result(true, null), false))
    }
    @Test fun terminalFailureIsSettledEvenWhenStateIsUnchanged() {
        assertEquals(false, PendingPackageRecovery.settle(removal(), "{\"installed\":true}", Result(false, "Denied"), false))
    }
    @Test fun disappearingPackageCannotCountAsSuccessfullyUnsuspended() {
        val pending = removal("unsuspend").copy(intendedState = "{\"suspended\":false}")
        val gone = "{\"installed\":false,\"suspended\":false}"
        assertNull(PendingPackageRecovery.settle(pending, gone, null, false))
        assertEquals(false, PendingPackageRecovery.settle(pending, gone, Result(true, null), false))
        assertNull(PendingPackageRecovery.settle(pending.copy(intendedState = ""), gone, null, false))
    }
    @Test fun preflightFailureCanBeClosedWithoutClaimingSuccess() {
        val failed = removal().copy(previousState = "{}")
        assertEquals(false, PendingPackageRecovery.settle(failed, "{\"installed\":false}", null, false))
    }
    @Test fun undoReconcilesItsCapturedGoalInsteadOfOriginalActionVerb() {
        val undo = removal("enable").copy(undoOf = "original", previousState = "{\"enabledSetting\":1}", intendedState = "{\"enabledSetting\":3}")
        assertEquals(true, PendingPackageRecovery.settle(undo, "{\"enabledSetting\":3}", null, false))
    }
    @Test fun componentRecoveryChecksBothTargetAndEnabledSetting() {
        val component = removal("component").copy(intendedState = "{\"component\":\"test.app/.Tracker\",\"enabledSetting\":2}")
        assertEquals(true, PendingPackageRecovery.settle(component, "{\"installed\":true,\"component\":\"test.app/.Tracker\",\"enabledSetting\":2}", null, false))
        assertNull(PendingPackageRecovery.settle(component, "{\"installed\":true,\"component\":\"test.app/.Other\",\"enabledSetting\":2}", null, false))
    }
    @Test fun preflightSettlementDoesNotCreateARecoveryObligation() {
        val record = removal().copy(previousState = "{}")
        assertFalse(PendingPackageRecovery.finish(record, "{\"installed\":false}", false, "Preflight failed").changed)
    }
    @Test fun settlingUndoPreservesManualDataRecoveryWarning() {
        val original = removal().copy(previousState = "{\"installed\":true}")
        val undo = removal().copy(id = "undo", undoOf = original.id, previousState = "{\"installed\":false}")
        val result = PendingPackageRecovery.finish(undo, "{\"installed\":true}", true, "Applied", original)
        assertFalse(result.success)
        assertTrue(result.recoveryComplete)
        assertTrue(result.message.contains("deleted"))
    }
}
