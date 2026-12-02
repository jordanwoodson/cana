package io.github.samolego.canta.data

import io.github.samolego.canta.data.proto.NetworkBlock
import io.github.samolego.canta.data.proto.PrivacyDesiredState
import io.github.samolego.canta.data.proto.ProtoSerializer
import io.github.samolego.canta.data.store.DurableStore
import io.github.samolego.canta.util.currentTimeMillis
import kotlinx.coroutines.flow.map

val PrivacySerializer = ProtoSerializer(PrivacyDesiredState.serializer(), PrivacyDesiredState(), "desired privacy state")

/** The network and metered-data blocks the user asked for, reapplied after reboots and updates. */
class PrivacyStore(private val store: DurableStore<PrivacyDesiredState>) {
    val state = store.data
    suspend fun bindInstallation(installationId: String) {
        require(installationId.isNotBlank())
        store.updateData { current ->
            if (current.installationId == installationId) current else {
                fun quarantine(block: NetworkBlock) = block.copy(identity = "", safetyConditions = "",
                    approvals = emptyList(), status = "needs_review", statusMessage = "", checkedAtMs = 0)
                current.copy(installationId = installationId,
                    networkBlocks = current.networkBlocks.map(::quarantine),
                    meteredBlocks = current.meteredBlocks.map(::quarantine))
            }
        }
    }
    private fun PrivacyDesiredState.with(metered: Boolean, entries: List<NetworkBlock>) =
        if (metered) copy(meteredBlocks = entries) else copy(networkBlocks = entries)
    private fun PrivacyDesiredState.entries(metered: Boolean) = if (metered) meteredBlocks else networkBlocks

    suspend fun saveReviewed(block: NetworkBlock, metered: Boolean) {
        store.updateData { current ->
            current.with(metered, current.entries(metered).filterNot {
                it.packageName == block.packageName && it.userId == block.userId
            } + block)
        }
    }
    suspend fun status(packageName: String, userId: Int, metered: Boolean, status: String, message: String = "") {
        require(status in setOf("pending", "verified", "needs_review", "failed", "disconnected"))
        store.updateData { current ->
            current.with(metered, current.entries(metered).map {
                if (it.packageName == packageName && it.userId == userId)
                    it.copy(status = status, statusMessage = message.take(4096), checkedAtMs = currentTimeMillis()) else it
            })
        }
    }
    suspend fun forget(packageName: String, userId: Int, metered: Boolean) {
        if (metered) setMetered(packageName, userId, 0, false) else setBlock(packageName, userId, 0, false)
    }
    suspend fun restoreIntent(packageName: String, userId: Int, appId: Int, blocked: Boolean, metered: Boolean,
        prior: NetworkBlock? = null) {
        if (!blocked) { forget(packageName, userId, metered); return }
        require(prior == null || prior.packageName == packageName && prior.userId == userId && prior.appId == appId) {
            "Saved consent belongs to another package or profile"
        }
        val restored = prior ?: NetworkBlock(packageName = packageName, userId = userId, appId = appId)
        saveReviewed(restored.copy(status = if (restored.identity.isEmpty()) "needs_review" else "pending",
            statusMessage = "", checkedAtMs = 0), metered)
    }
    val blocks = store.data.map { it.networkBlocks }
    val meteredBlocks = store.data.map { it.meteredBlocks }
    suspend fun setMetered(packageName: String, userId: Int, appId: Int, blocked: Boolean) = set(true, packageName, userId, appId, blocked)
    suspend fun setBlock(packageName: String, userId: Int, appId: Int, blocked: Boolean) = set(false, packageName, userId, appId, blocked)

    private suspend fun set(metered: Boolean, packageName: String, userId: Int, appId: Int, blocked: Boolean) {
        store.updateData { current ->
            val entries = current.entries(metered)
            val others = entries.filterNot { it.packageName == packageName && it.userId == userId }
            current.with(metered, if (!blocked) others else others + (entries.firstOrNull {
                it.packageName == packageName && it.userId == userId && it.appId == appId
            } ?: NetworkBlock(packageName = packageName, userId = userId, appId = appId, status = "needs_review")))
        }
    }
}
