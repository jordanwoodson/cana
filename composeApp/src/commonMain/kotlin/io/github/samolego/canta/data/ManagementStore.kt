package io.github.samolego.canta.data

import io.github.samolego.canta.data.proto.ManagementState
import io.github.samolego.canta.data.proto.OperationRecord
import io.github.samolego.canta.data.proto.OtaPackageChange
import io.github.samolego.canta.data.proto.ProfileInventory
import io.github.samolego.canta.data.proto.ProtoSerializer
import io.github.samolego.canta.data.store.DurableStore
import io.github.samolego.canta.ops.ManagementPolicy
import io.github.samolego.canta.ops.PackageInventory

val ManagementSerializer = ProtoSerializer(ManagementState.serializer(), ManagementState(), "management state")

/** Per-profile package inventories and the OTA changes found between them. */
class ManagementStore(private val store: DurableStore<ManagementState>) {
    val state = store.data
    suspend fun observe(fingerprint: String, inventories: List<PackageInventory>, history: List<OperationRecord>): ManagementState =
        store.updateData { before ->
            val profiles = before.profiles.associateBy { it.userId }.toMutableMap()
            val pending = before.pending.associateBy { it.userId to it.packageName }.toMutableMap()
            for (inventory in inventories) {
                val previous = profiles[inventory.userId]
                if (previous != null) {
                    val changes = ManagementPolicy.otaChanges(previous.fingerprint, fingerprint,
                        listOf(PackageInventory(previous.userId, previous.installed.toSet(), previous.systemPackages.toSet())),
                        listOf(inventory), history)
                    for (change in changes) pending[change.userId to change.packageName] = OtaPackageChange(
                        userId = change.userId, packageName = change.packageName, returned = change.returned, fingerprint = fingerprint)
                }
                pending.entries.removeAll { (key, _) -> key.first == inventory.userId && key.second !in inventory.installed }
                profiles[inventory.userId] = ProfileInventory(userId = inventory.userId, fingerprint = fingerprint,
                    installed = inventory.installed.sorted(), systemPackages = inventory.system.sorted())
            }
            before.copy(profiles = profiles.values.sortedBy { it.userId },
                pending = pending.values.sortedWith(compareBy({ it.userId }, { it.packageName })))
        }
    suspend fun dismiss(changes: List<OtaPackageChange>) {
        store.updateData { it.copy(pending = it.pending.filterNot { change -> change in changes }) }
    }
    suspend fun notified(signature: String) { store.updateData { it.copy(notifiedChanges = signature) } }
}
