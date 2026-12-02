package io.github.samolego.canta.data

import io.github.samolego.canta.data.proto.OperationHistory
import io.github.samolego.canta.data.proto.OperationRecord
import io.github.samolego.canta.data.proto.ProtoSerializer
import io.github.samolego.canta.data.store.DurableStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

val HistorySerializer = ProtoSerializer(OperationHistory.serializer(), OperationHistory(), "operation history")

/** Cold history segments, kept apart from the frequently rewritten journal. */
interface HistoryArchive {
    fun append(records: List<OperationRecord>)
    fun read(): List<OperationRecord>
}

data class HistoryReadState(val records: List<OperationRecord> = emptyList(),
    val quarantinedRecords: List<OperationRecord> = emptyList(), val unavailable: Boolean = false,
    val activeOperationIds: Set<String> = emptySet()) {
    val needsRecoveryReview: Boolean get() = records.any { !it.completed && it.id !in activeOperationIds }
}

class HistoryStore(private val dataStore: DurableStore<OperationHistory>, private val archive: HistoryArchive? = null,
    private val completedLimit: Int = 500,
    private val installationId: String? = null,
) {
    init { require(completedLimit > 0) }
    /** One platform transaction at a time across package, privacy and system journals. */
    val mutationMutex = Mutex()
    private val presentationMutex = Mutex()
    private val activeOperations = MutableStateFlow<Set<String>>(emptySet())

    /** Only presentation distinguishes live work; recovery still sees every durable record. */
    suspend fun <T> withActiveOperation(id: String, block: suspend () -> T): T {
        presentationMutex.withLock {
            check(id !in activeOperations.value)
            activeOperations.value += id
        }
        try { return block() }
        finally { withContext(NonCancellable) {
            presentationMutex.withLock { activeOperations.value -= id }
        } }
    }
    val records = dataStore.data.map {
        if (installationId != null && it.installationId != installationId) emptyList() else it.records
    }
    val quarantinedRecords = dataStore.data.map { it.quarantinedRecords }
    /** Presentation may show unavailable; privileged callers keep using the throwing records flow. */
    val state = combine(dataStore.data, activeOperations) { _, _ ->
        presentationMutex.withLock {
            // Read the latest durable snapshot while ownership is stable. Combining an old
            // queued snapshot with newly released ownership would briefly report false recovery.
            val current = dataStore.data.first()
            HistoryReadState(if (installationId != null && current.installationId != installationId) emptyList() else current.records,
                current.quarantinedRecords, activeOperationIds = activeOperations.value)
        }
    }.catch { emit(HistoryReadState(unavailable = true)) }

    suspend fun bindInstallation(id: String) {
        require(id.isNotBlank())
        dataStore.updateData { current ->
            if (current.installationId == id) current else current.copy(installationId = id,
                quarantinedRecords = current.quarantinedRecords + current.records, records = emptyList())
        }
    }

    private suspend fun ensureInstallation() { installationId?.let { bindInstallation(it) } }

    /** Includes cold records for complete recovery export; quarantined records require explicit review. */
    suspend fun allRecords(): List<OperationRecord> = withContext(Dispatchers.IO) {
        ensureInstallation()
        (archive?.read().orEmpty() + records.first()).distinctBy { it.id }.sortedBy { it.sequenceNumber }
    }

    suspend fun append(record: OperationRecord) {
        ensureInstallation()
        require(record.id.isNotBlank())
        dataStore.updateData {
            require(it.records.none { existing -> existing.id == record.id }) { "Duplicate history id" }
            val sequence = maxOf(it.nextSequence, it.records.maxOfOrNull { existing -> existing.sequenceNumber } ?: 0) + 1
            it.copy(nextSequence = sequence, records = it.records + record.copy(sequenceNumber = sequence))
        }
    }

    suspend fun complete(id: String, success: Boolean, message: String, afterState: String, changed: Boolean, freedBytes: Long = 0, recoveryComplete: Boolean = false) {
        ensureInstallation()
        dataStore.updateData { history ->
            val index = history.records.indexOfFirst { it.id == id }
            require(index >= 0) { "Unknown history id: $id" }
            val updated = history.records[index].copy(completed = true, outcomeUnknown = false, success = success,
                resultMessage = message.take(4096), afterState = afterState, changed = changed, freedBytes = freedBytes,
                recoveryComplete = recoveryComplete)
            retain(history.copy(records = history.records.toMutableList().also { it[index] = updated }))
        }
    }

    suspend fun markPending(id: String, message: String, afterState: String, changed: Boolean = true, installerRequestId: String = "") {
        ensureInstallation()
        dataStore.updateData { history ->
            val index = history.records.indexOfFirst { it.id == id }
            require(index >= 0) { "Unknown history id: $id" }
            val updated = history.records[index].copy(completed = false, success = false, outcomeUnknown = true,
                changed = changed, installerRequestId = installerRequestId, resultMessage = message.take(4096),
                afterState = afterState)
            history.copy(records = history.records.toMutableList().also { it[index] = updated })
        }
    }

    private fun retain(history: OperationHistory): OperationHistory {
        val records = history.records
        val recovered = records.filter { it.undoOf.isNotEmpty() && it.completed && (it.success || it.recoveryComplete) }.map { it.undoOf }.toSet()
        val unresolved = records.filter { !it.completed || it.outcomeUnknown || (!it.success && it.changed && !it.recoveryComplete && it.id !in recovered) }
        val retained = (unresolved + records.filterNot { it in unresolved }.takeLast(completedLimit)).map { it.id }.toMutableSet()
        // A live record must retain its successful undo marker, otherwise it becomes undoable again.
        retained += records.filter { it.undoOf in retained }.map { it.id }
        val cold = records.filter { it.id !in retained }
        // Without an archive, never discard an operation that is needed to reconstruct state.
        val removed = if (archive == null) cold.filter { !it.changed && it.undoOf.isBlank() } else cold
        archive?.append(removed)
        val removedIds = removed.map { it.id }.toSet()
        return history.copy(records = records.filter { it.id !in removedIds },
            archivedCount = history.archivedCount + if (archive != null) removed.size else 0)
    }
}
