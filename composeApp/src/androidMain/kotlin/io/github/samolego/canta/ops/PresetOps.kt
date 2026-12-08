package io.github.samolego.canta.ops

import io.github.samolego.canta.data.preset.CantaPresetData
import java.util.UUID

class PresetOps(private val packages: PackageOps, private val batches: BatchCoordinator? = null) {
    suspend fun apply(preset: CantaPresetData, users: List<Int>, approved: Map<Int, Set<String>>): BatchResult {
        val captured = preset.copy(apps = preset.apps.toSet())
        val approvals = approved.mapValues { it.value.toSet() }
        val items = buildList {
            for (user in users.distinct()) {
                for (pkg in captured.apps.sorted()) add(BatchItem(size.toString(), pkg, user, "uninstall"))
            }
        }
        val execute: suspend (BatchItem, String) -> OperationResult = { item, batch ->
            val result = packages.uninstall(item.packageName, item.userId,
                batchId = batch, approvedWarnings = approvals[item.userId].orEmpty())
            result.copy(message = "${item.packageName} · user ${item.userId}: ${result.message}")
        }
        return if (batches != null) batches.run(captured.name, items, execute)
        else {
            val id = UUID.randomUUID().toString()
            BatchResult(items.map { execute(it, id) }, id)
        }
    }
}
