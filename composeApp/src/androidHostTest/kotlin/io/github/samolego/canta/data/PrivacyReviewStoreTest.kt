package io.github.samolego.canta.data

import io.github.samolego.canta.testing.testStore
import io.github.samolego.canta.data.proto.NetworkBlock
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

class PrivacyReviewStoreTest {
    @Test fun undoingRenewedConsentRestoresUnreviewedIntentInsteadOfReusingNewConsent() = runBlocking {
        val directory = Files.createTempDirectory("privacy-undo-consent").toFile()
        val job = SupervisorJob()
        try {
            val store = PrivacyStore(testStore(PrivacySerializer, produceFile = { directory.resolve("privacy.pb") }))
            store.bindInstallation("device-A")
            store.setBlock("test.app", 10, 10123, true)
            val prior = store.blocks.first().single()
            store.saveReviewed(prior.copy(identity = "reviewed-install", safetyConditions = "reviewed", status = "verified", approvals = listOf("10:test.app:role:BROWSER")), false)
            store.restoreIntent("test.app", 10, 10123, true, false, prior)
            assertTrue(store.blocks.first().single().identity.isEmpty())
            assertTrue(store.blocks.first().single().approvals.isEmpty())
            assertEquals("needs_review", store.blocks.first().single().status)
        } finally { job.cancelAndJoin(); directory.deleteRecursively() }
    }
    @Test fun restoredConsentIsQuarantinedAndFailureAndForgetSurviveReopen() = runBlocking {
        val directory = Files.createTempDirectory("privacy-review").toFile()
        val firstJob = SupervisorJob()
        val secondJob = SupervisorJob()
        try {
            val file = directory.resolve("privacy.pb")
            fun store(job: Job) = PrivacyStore(testStore(PrivacySerializer, produceFile = { file }))
            val first = store(firstJob)
            first.bindInstallation("device-A")
            first.saveReviewed(NetworkBlock(packageName = "test.app", userId = 10, appId = 10123, identity = "old-install", safetyConditions = "reviewed", status = "pending", approvals = listOf("browser:test.app")), false)
            first.status("test.app", 10, false, "failed", "Unavailable")
            firstJob.cancelAndJoin()
            val reopened = store(secondJob)
            assertEquals("failed", reopened.blocks.first().single().status)
            reopened.bindInstallation("device-B")
            assertEquals("needs_review", reopened.blocks.first().single().status)
            assertTrue(reopened.blocks.first().single().identity.isEmpty())
            assertTrue(reopened.blocks.first().single().approvals.isEmpty())
            // Forgetting saved intent must not need the package to still exist or its old appId.
            reopened.forget("test.app", 10, false)
            assertTrue(reopened.blocks.first().isEmpty())
        } finally { firstJob.cancelAndJoin(); secondJob.cancelAndJoin(); directory.deleteRecursively() }
    }
}
