package io.github.samolego.canta.ops

import io.github.samolego.canta.generated.resources.*
import org.jetbrains.compose.resources.getString
import io.github.samolego.canta.data.HistoryStore
import io.github.samolego.canta.data.proto.OperationRecord
import io.github.samolego.canta.util.LogUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Closes history records that an interrupted Cana left without a result. */
class OperationJournal(private val history: HistoryStore) {
    private val mutex = history.mutationMutex
    /** An interrupted synchronous transaction has no success receipt. Preserve its observable
     * changes for Undo without replaying it or guessing which commands finished. */
    suspend fun reconcileInterrupted(supports: (String) -> Boolean, readState: suspend (OperationRecord) -> JSONObject) =
        withContext(Dispatchers.IO) { mutex.withLock {
            for (record in history.records.first().filter { !it.completed && supports(it.action) }) {
                val after = try { SnapshotState.version(readState(record)).toString() }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    LogUtils.w("OperationJournal", "Cannot read interrupted ${record.action}: ${e.message}")
                    null
                }
                val changed = record.previousState != "{}" && (after == null || !SnapshotState.equal(record.previousState, after))
                history.complete(record.id, false, getString(Res.string.journal_interrupted), after ?: "{}", changed)
            }
        } }
}
