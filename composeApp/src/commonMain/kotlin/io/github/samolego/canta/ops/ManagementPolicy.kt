package io.github.samolego.canta.ops

import io.github.samolego.canta.data.proto.OperationRecord
import io.github.samolego.canta.data.proto.PlannedBatch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject

data class PackageInventory(val userId: Int, val installed: Set<String>, val system: Set<String>)
data class OtaChange(val userId: Int, val packageName: String, val returned: Boolean)

object ManagementPolicy {
    private val undoable = setOf("uninstall", "uninstall_keep_data", "reinstall", "remove_updates", "disable", "enable",
        "suspend", "unsuspend", "component", "permissions", "background", "metered", "network", "system")
    /** Actions of removed features that old history records may still hold: the Device settings page
     * ("system"), the WRITE_SECURE_SETTINGS self-grant, the per-component toggles ("component") and the
     * privacy controls (permissions, background, metered data and network access, with the records that
     * reapplied or forgot a saved restriction). Such a batch is still the last batch, so undoing it is
     * refused with a message instead of reaching past it; History offers no Undo for it, and the restore
     * script still restores it. */
    val privacyActions = setOf("permissions", "background", "metered", "network", "network_reapply", "metered_reapply",
        "network_forget", "metered_forget", "network_desired_restore", "metered_desired_restore")
    val retiredActions = setOf("system", "self_grant_secure_settings", "component") + privacyActions
    /** Undo is refused for these, as for [retiredActions]. Unsuspend is still an action, but undoing it would
     * suspend the app again, which Cana no longer offers. Startup still settles a pending one like any
     * package change, so it is not in [retiredActions]. */
    val undoRefused = retiredActions + "unsuspend"
    internal fun candidates(records: List<OperationRecord>): List<OperationRecord> {
        val undone = records.filter { it.undoOf.isNotEmpty() && it.completed && (it.success || it.recoveryComplete) }.map { it.undoOf }.toSet()
        return records.filter { it.undoOf.isEmpty() && it.id !in undone && it.action in undoable &&
            (it.changed || !it.completed && it.previousState.isNotBlank() && it.previousState != "{}") }
    }
    fun lastBatch(records: List<OperationRecord>): List<OperationRecord> {
        val candidates = candidates(records)
        val batch = candidates.lastOrNull()?.batchId ?: return emptyList()
        return candidates.filter { it.batchId == batch }.asReversed()
    }
    fun undoableBatchIds(records: List<OperationRecord>, batches: List<PlannedBatch>, activeBatchId: String?): Set<String> {
        if (activeBatchId != null) return emptySet()
        val candidates = candidates(records)
        val plans = batches.associateBy { it.id }
        val lastIndex = candidates.withIndex().associate { it.value.batchId to it.index }
        fun key(record: OperationRecord): String = if (record.action == "system")
            "system:" + ((snapshot(record.previousState)?.get("control") as? JsonPrimitive)?.takeIf { it.isString }?.content ?: "")
        else "package:${record.userId}:${record.packageName}"
        return lastIndex.keys.filterTo(mutableSetOf()) { batchId ->
            plans[batchId]?.completed != false && candidates.any { it.batchId == batchId } &&
                candidates.none { it.batchId == batchId && it.action in undoRefused } &&
                candidates.filter { it.batchId == batchId }.none { candidate ->
                    candidates.withIndex().any { (index, later) ->
                        index > lastIndex.getValue(batchId) && later.batchId != batchId && key(later) == key(candidate)
                    }
                }
        }
    }
    fun otaChanges(previousFingerprint: String, fingerprint: String, previous: List<PackageInventory>,
        current: List<PackageInventory>, records: List<OperationRecord>): List<OtaChange> {
        if (previousFingerprint.isBlank() || previousFingerprint == fingerprint) return emptyList()
        val removals = mutableMapOf<Pair<Int, String>, Boolean>()
        for (record in records) {
            if (record.action !in setOf("uninstall", "uninstall_keep_data", "reinstall", "remove_updates") || !record.completed) continue
            val installed = (snapshot(record.afterState)?.get("installed") as? JsonPrimitive)?.booleanOrNull ?: continue
            if (record.changed || installed) removals[record.userId to record.packageName] = !installed
        }
        return current.flatMap { inventory ->
            val before = previous.find { it.userId == inventory.userId } ?: return@flatMap emptyList()
            val returned = inventory.installed.filter { removals[inventory.userId to it] == true }.toSet()
            returned.map { OtaChange(inventory.userId, it, true) } +
                (inventory.system - before.system - returned).map { OtaChange(inventory.userId, it, false) }
        }
    }
    /** A journaled package or system snapshot, or null when it isn't a JSON object. */
    private fun snapshot(value: String): JsonObject? =
        runCatching { Json.parseToJsonElement(value).jsonObject }.getOrNull()

    fun unused90Days(lastUsed: Long?, installedAt: Long, now: Long): Boolean =
        lastUsed != null && installedAt > 0 && now - maxOf(lastUsed, installedAt) >= 90L * 86_400_000L
}
