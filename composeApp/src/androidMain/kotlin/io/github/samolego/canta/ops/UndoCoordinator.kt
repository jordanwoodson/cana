package io.github.samolego.canta.ops

import io.github.samolego.canta.generated.resources.*
import org.jetbrains.compose.resources.getString
import io.github.samolego.canta.data.HistoryStore
import io.github.samolego.canta.data.proto.OperationRecord
import kotlinx.coroutines.flow.first
import java.util.UUID

class UndoCoordinator(private val history: HistoryStore, private val packages: PackageOps,
    private val batches: BatchCoordinator? = null) {
    suspend fun lastBatch(): List<OperationRecord> = ManagementPolicy.lastBatch(history.records.first())
    suspend fun undo(records: List<OperationRecord>, approved: Map<Int, Set<String>> = emptyMap()): BatchResult {
        val captured = records.toList()
        val approvals = approved.mapValues { it.value.toSet() }
        val execute: suspend (OperationRecord, String) -> OperationResult = { record, batch ->
            // Changes made by removed features, and unsuspends, are no longer undone in Cana; the restore script still restores them.
            val result = if (record.action in ManagementPolicy.undoRefused) OperationResult(false, getString(Res.string.undo_unsupported))
                else packages.undo(record, batch, approvals[record.userId].orEmpty())
            result.copy(message = "${record.packageName} · user ${record.userId}: ${result.message}")
        }
        return if (batches != null) batches.run("Undo", captured.mapIndexed { index, record ->
            BatchItem(index.toString(), record.packageName, record.userId, "undo_${record.action}")
        }) { item, batch -> execute(captured[item.key.toInt()], batch) }
        else {
            val batch = UUID.randomUUID().toString()
            BatchResult(captured.map { execute(it, batch) }, batch)
        }
    }
}
