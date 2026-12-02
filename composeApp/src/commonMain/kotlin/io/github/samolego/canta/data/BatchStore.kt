package io.github.samolego.canta.data

import io.github.samolego.canta.data.proto.OperationRecord
import io.github.samolego.canta.data.proto.PlannedBatch
import io.github.samolego.canta.data.proto.PlannedBatchItem
import io.github.samolego.canta.data.proto.PlannedBatches
import io.github.samolego.canta.data.proto.ProtoSerializer
import io.github.samolego.canta.data.store.DurableStore
import io.github.samolego.canta.ops.BatchItem
import io.github.samolego.canta.ops.OperationResult
import io.github.samolego.canta.util.currentTimeMillis
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

val BatchSerializer = ProtoSerializer(PlannedBatches.serializer(), PlannedBatches(), "operation batches")

data class BatchReadState(val batches: List<PlannedBatch> = emptyList(), val unavailable: Boolean = false)

class BatchStore(private val store: DurableStore<PlannedBatches>) {
    val batches = store.data.map { it.batches }
    val state = batches.map { BatchReadState(it) }.catch { emit(BatchReadState(unavailable = true)) }
    suspend fun append(id: String, title: String, items: List<BatchItem>) {
        require(items.map { it.key }.distinct().size == items.size && items.isNotEmpty())
        store.updateData { state ->
            require(state.batches.none { it.id == id })
            val keep = state.batches.filter { !it.completed || it.interrupted && !it.reviewAcknowledged || it.items.any { item -> item.status == "pending" } }.map { it.id }.toSet() +
                state.batches.filter { it.completed && (!it.interrupted || it.reviewAcknowledged) }.takeLast(199).map { it.id }
            state.copy(batches = state.batches.filter { it.id in keep } + PlannedBatch(id = id, title = title,
                createdMs = currentTimeMillis(), items = items.map { item -> PlannedBatchItem(key = item.key,
                    packageName = item.packageName, userId = item.userId, action = item.action, status = "queued") }))
        }
    }
    private suspend fun update(id: String, block: (PlannedBatch) -> PlannedBatch) {
        store.updateData { state ->
            val index = state.batches.indexOfFirst { it.id == id }; require(index >= 0)
            state.copy(batches = state.batches.toMutableList().also { it[index] = block(it[index]) })
        }
    }
    private suspend fun item(id: String, key: String, block: (PlannedBatchItem) -> PlannedBatchItem) = update(id) { batch ->
        val index = batch.items.indexOfFirst { it.key == key }; require(index >= 0)
        batch.copy(items = batch.items.toMutableList().also { it[index] = block(it[index]) })
    }
    suspend fun started(id: String, key: String) = item(id, key) { it.copy(status = "running") }
    suspend fun finished(id: String, key: String, result: OperationResult, cancelled: Boolean = false) = item(id, key) {
        it.copy(status = if (cancelled) "cancelled" else if (result.outcomeUnknown) "pending" else "completed",
            message = result.message, success = result.success, skipped = result.skipped, freedBytes = result.freedBytes)
    }
    suspend fun requestStop(id: String) = update(id) { it.copy(stopRequested = true) }
    suspend fun reviewed(id: String) = update(id) { it.copy(reviewAcknowledged = true) }
    suspend fun complete(id: String) = update(id) { it.copy(completed = true) }
    suspend fun reconcilePending(records: List<OperationRecord>) {
        store.updateData { state -> state.copy(batches = state.batches.map { batch ->
            if (batch.items.none { it.status == "pending" }) batch else batch.copy(items = batch.items.map { item ->
                val record = records.lastOrNull { it.batchId == batch.id && it.packageName == item.packageName &&
                    it.userId == item.userId && it.action == item.action.removePrefix("undo_") }
                if (item.status != "pending" || record?.completed != true) item else item.copy(status = "completed",
                    success = record.success, message = record.resultMessage, freedBytes = record.freedBytes)
            })
        }) }
    }
    private fun PlannedBatch.interrupted(): PlannedBatch = copy(interrupted = true, completed = true, items = items.map { item ->
        if (item.status in setOf("queued", "running")) item.copy(status = if (item.status == "running") "interrupted" else "not_started")
        else item
    })
    suspend fun interrupt(id: String) = update(id) { it.interrupted() }
    suspend fun markInterrupted() {
        store.updateData { state -> state.copy(batches = state.batches.map { if (it.completed) it else it.interrupted() }) }
    }
}
