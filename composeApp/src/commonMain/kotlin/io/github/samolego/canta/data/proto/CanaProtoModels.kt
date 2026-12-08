@file:OptIn(ExperimentalSerializationApi::class)

package io.github.samolego.canta.data.proto

import io.github.samolego.canta.data.store.CorruptionException
import io.github.samolego.canta.data.store.StoreSerializer
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber

/*
 * Cana's persisted state, encoded with kotlinx-serialization-protobuf. These
 * mirror the proto3 schemas of Cana's 3.2.2-based releases (history.proto,
 * batches.proto, management.proto, privacy.proto) and must stay
 * byte-compatible with the files those releases wrote: never renumber or
 * reuse a field. Defaults are proto3 zero values, see ProtoModels.kt.
 */

/** One journaled change (or attempted change) to a package, privacy setting or system setting. */
@Serializable
data class OperationRecord(
    @ProtoNumber(1) val id: String = "",
    @ProtoNumber(2) val batchId: String = "",
    @ProtoNumber(3) val timestampMs: Long = 0,
    @ProtoNumber(4) val userId: Int = 0,
    @ProtoNumber(5) val packageName: String = "",
    @ProtoNumber(6) val action: String = "",
    @ProtoNumber(7) val previousState: String = "",
    @ProtoNumber(8) val completed: Boolean = false,
    @ProtoNumber(9) val success: Boolean = false,
    @ProtoNumber(10) val resultMessage: String = "",
    @ProtoNumber(11) val afterState: String = "",
    @ProtoNumber(12) val changed: Boolean = false,
    @ProtoNumber(13) val undoOf: String = "",
    @ProtoNumber(14) val freedBytes: Long = 0,
    /** Reversible recovery finished; manual data/APK obligations may still remain. */
    @ProtoNumber(15) val recoveryComplete: Boolean = false,
    /** The platform accepted a request but has not reported a terminal result. */
    @ProtoNumber(16) val outcomeUnknown: Boolean = false,
    @ProtoNumber(17) val installerRequestId: String = "",
    /** Journal insertion order is independent of wall clock changes. */
    @ProtoNumber(18) val sequenceNumber: Long = 0,
    /** Minimal expected post-state, persisted before mutation for interrupted verification. */
    @ProtoNumber(19) val intendedState: String = "",
)

@Serializable
data class OperationHistory(
    @ProtoNumber(1) val records: List<OperationRecord> = emptyList(),
    @ProtoNumber(2) val installationId: String = "",
    /** Restored/legacy operational records remain available for review, never live undo. */
    @ProtoNumber(3) val quarantinedRecords: List<OperationRecord> = emptyList(),
    @ProtoNumber(4) val archivedCount: Long = 0,
    @ProtoNumber(5) val nextSequence: Long = 0,
)

@Serializable
data class PlannedBatchItem(
    @ProtoNumber(1) val key: String = "",
    @ProtoNumber(2) val packageName: String = "",
    @ProtoNumber(3) val userId: Int = 0,
    @ProtoNumber(4) val action: String = "",
    @ProtoNumber(5) val status: String = "",
    @ProtoNumber(6) val message: String = "",
    @ProtoNumber(7) val success: Boolean = false,
    @ProtoNumber(8) val skipped: Boolean = false,
    @ProtoNumber(9) val freedBytes: Long = 0,
)

@Serializable
data class PlannedBatch(
    @ProtoNumber(1) val id: String = "",
    @ProtoNumber(2) val title: String = "",
    @ProtoNumber(3) val createdMs: Long = 0,
    @ProtoNumber(4) val items: List<PlannedBatchItem> = emptyList(),
    @ProtoNumber(5) val completed: Boolean = false,
    @ProtoNumber(6) val stopRequested: Boolean = false,
    @ProtoNumber(7) val interrupted: Boolean = false,
    @ProtoNumber(8) val reviewAcknowledged: Boolean = false,
)

@Serializable
data class PlannedBatches(
    @ProtoNumber(1) val batches: List<PlannedBatch> = emptyList(),
)

/** Reserved: the review of system-update changes was removed and Cana no longer reads `management.pb`.
 * These models stay declared so the field numbers are never reused. */
@Serializable
data class ProfileInventory(
    @ProtoNumber(1) val userId: Int = 0,
    @ProtoNumber(2) val fingerprint: String = "",
    @ProtoNumber(3) val installed: List<String> = emptyList(),
    @ProtoNumber(4) val systemPackages: List<String> = emptyList(),
)

/** Reserved, see [ProfileInventory]. */
@Serializable
data class OtaPackageChange(
    @ProtoNumber(1) val userId: Int = 0,
    @ProtoNumber(2) val packageName: String = "",
    @ProtoNumber(3) val returned: Boolean = false,
    @ProtoNumber(4) val fingerprint: String = "",
)

/** Reserved, see [ProfileInventory]. */
@Serializable
data class ManagementState(
    @ProtoNumber(1) val profiles: List<ProfileInventory> = emptyList(),
    @ProtoNumber(2) val pending: List<OtaPackageChange> = emptyList(),
    @ProtoNumber(3) val notifiedChanges: String = "",
)

/** Reserved: the privacy controls were removed and Cana no longer reads `privacy_desired.pb`. The models
 * stay declared so the field numbers are never reused. */
@Serializable
data class NetworkBlock(
    @ProtoNumber(1) val packageName: String = "",
    @ProtoNumber(2) val userId: Int = 0,
    @ProtoNumber(3) val appId: Int = 0,
    @ProtoNumber(4) val identity: String = "",
    @ProtoNumber(5) val safetyConditions: String = "",
    @ProtoNumber(6) val approvals: List<String> = emptyList(),
    @ProtoNumber(7) val status: String = "",
    @ProtoNumber(8) val statusMessage: String = "",
    @ProtoNumber(9) val checkedAtMs: Long = 0,
)

/** Reserved, see [NetworkBlock]. */
@Serializable
data class PrivacyDesiredState(
    @ProtoNumber(1) val networkBlocks: List<NetworkBlock> = emptyList(),
    @ProtoNumber(2) val meteredBlocks: List<NetworkBlock> = emptyList(),
    @ProtoNumber(3) val installationId: String = "",
)

/**
 * Jetpack DataStore's Preferences file format (`*.preferences_pb`), which the
 * 3.2.2-based releases used for saved views. Reserved: saved views were removed
 * and Cana no longer reads or writes `saved_views.preferences_pb`. The model stays
 * so its field numbers are not reused; CanaProtoCompatibilityTest pins them.
 */
@Serializable
data class PreferenceMapProto(
    @ProtoNumber(1) val preferences: Map<String, PreferenceValueProto> = emptyMap(),
)

@Serializable
data class PreferenceValueProto(
    @ProtoNumber(1) val boolean: Boolean? = null,
    @ProtoNumber(2) val float: Float? = null,
    @ProtoNumber(3) val integer: Int? = null,
    @ProtoNumber(4) val long: Long? = null,
    @ProtoNumber(5) val string: String? = null,
    @ProtoNumber(6) val stringSet: PreferenceStringSetProto? = null,
    @ProtoNumber(7) val double: Double? = null,
    @ProtoNumber(8) val bytes: ByteArray? = null,
) {
    // ByteArray compares by identity; compare contents so unchanged maps aren't rewritten.
    override fun equals(other: Any?): Boolean = other is PreferenceValueProto && boolean == other.boolean &&
        float == other.float && integer == other.integer && long == other.long && string == other.string &&
        stringSet == other.stringSet && double == other.double && bytes.contentEquals(other.bytes)

    override fun hashCode(): Int = listOf(boolean, float, integer, long, string, stringSet, double, bytes?.contentHashCode()).hashCode()
}

@Serializable
data class PreferenceStringSetProto(
    @ProtoNumber(1) val strings: List<String> = emptyList(),
)

/** A [StoreSerializer] for a protobuf message; undecodable bytes are a [CorruptionException]. */
class ProtoSerializer<T>(
    private val serializer: KSerializer<T>,
    override val defaultValue: T,
    private val name: String,
    /** DataStore read an empty file as the default value; settings treat it as damage instead. */
    private val emptyIsCorrupt: Boolean = false,
) : StoreSerializer<T> {
    override fun decode(bytes: ByteArray): T {
        if (bytes.isEmpty()) {
            if (emptyIsCorrupt) throw CorruptionException("Empty $name file")
            return defaultValue
        }
        return try {
            ProtoBuf.decodeFromByteArray(serializer, bytes)
        } catch (e: Exception) {
            throw CorruptionException("Cannot read $name", e)
        }
    }

    override fun encode(value: T): ByteArray = ProtoBuf.encodeToByteArray(serializer, value)
}
