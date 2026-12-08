package io.github.samolego.canta.ops

import io.github.samolego.canta.data.proto.OperationRecord

enum class BatchFeedbackPresentation { SUCCESS_SNACKBAR, FAILURE_DIALOG, VERIFICATION_DIALOG }

data class BatchFeedbackDecision(val presentation: BatchFeedbackPresentation, val canUndo: Boolean)

object BatchFeedbackPolicy {
    fun decide(batch: BatchResult, hasChangedRecords: Boolean): BatchFeedbackDecision = BatchFeedbackDecision(
        presentation = when {
            batch.failureCount > 0 -> BatchFeedbackPresentation.FAILURE_DIALOG
            batch.unknownCount > 0 -> BatchFeedbackPresentation.VERIFICATION_DIALOG
            else -> BatchFeedbackPresentation.SUCCESS_SNACKBAR
        },
        canUndo = batch.batchId != null && hasChangedRecords,
    )

    /** The records of a finished batch that its Undo can take back: changed ones whose undo is not refused. */
    fun undoable(records: List<OperationRecord>): List<OperationRecord> =
        records.filter { it.changed && it.action !in ManagementPolicy.undoRefused }
}
