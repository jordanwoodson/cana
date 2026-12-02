package io.github.samolego.canta.ops

import io.github.samolego.canta.data.proto.OperationRecord
import io.github.samolego.canta.data.proto.PlannedBatch
import org.junit.Assert.*
import org.junit.Test

class HistoryTimelineTest {
    @Test fun groupsActualChangesWithPlannedButUnstartedItems() {
        val plan = PlannedBatch(id = "batch", createdMs = 2)
        val record = OperationRecord(id = "one", batchId = "batch")
        val emptyPlan = PlannedBatch(id = "empty", createdMs = 3)
        val result = HistoryTimeline.group(listOf(record), listOf(plan, emptyPlan))
        assertEquals(listOf("empty", "batch"), result.map { it.id })
        assertEquals(listOf(record), result.last().records)
        assertTrue(result.first().records.isEmpty())
    }
    @Test fun legacyRecordsWithoutBatchIdRemainSeparate() {
        val records = listOf("one", "two").map { OperationRecord(id = it) }
        assertEquals(2, HistoryTimeline.group(records, emptyList()).size)
    }
}
