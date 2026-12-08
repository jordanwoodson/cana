@file:OptIn(ExperimentalSerializationApi::class)

package io.github.samolego.canta.data.proto

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber

/*
 * Protobuf schema for persisted settings and presets, encoded with
 * kotlinx-serialization-protobuf. These mirror the former `settings.proto`
 * and `presets.proto` (proto3) and must stay byte-compatible with the
 * `app_settings.pb` / `presets.pb` files written by earlier Android releases:
 * never renumber or reuse a field number.
 *
 * All defaults are proto3 zero values on purpose: proto3 omits zero-valued
 * fields when encoding, so any other default would change the meaning of
 * a stored `false` / `""`.
 */

@Serializable
data class AppSettingsProto(
    @ProtoNumber(1) val autoUpdateBloatList: Boolean = false,
    @ProtoNumber(2) val confirmBeforeUninstall: Boolean = false,
    @ProtoNumber(3) val disableRiskDialog: Boolean = false,
    @ProtoNumber(4) val latestBloatCommitHash: String = "",
    @ProtoNumber(5) val bloatListUrl: String = "",
    @ProtoNumber(6) val commitsUrl: String = "",
    @ProtoNumber(7) val allowUnsafeUninstalls: Boolean = false,
    @ProtoNumber(8) val hideSuccessDialog: Boolean = false,
    @ProtoNumber(9) val authEnabled: Boolean = false,
    // Cana's fields. Upstream used 10 for disable_adb_helper in development
    // builds of its own app id; Cana's numbering comes from its 3.2.2 releases.
    @ProtoNumber(10) val bloatEtag: String = "",
    @ProtoNumber(11) val bloatLastCheckedMs: Long = 0,
    @ProtoNumber(12) val bloatUnmeteredOnly: Boolean = false,
    @ProtoNumber(13) val bloatCacheUrl: String = "",
    /** Reserved: the custom tracker-list URL of the removed tracker scanner. Kept so stored settings still read. */
    @ProtoNumber(14) val trackerListUrl: String = "",
    /** Legacy preference kept for data compatibility; Cana always uses Dracula. */
    @ProtoNumber(15) val useDynamicColor: Boolean = false,
    @ProtoNumber(16) val listSourceMigrated: Boolean = false,
    @ProtoNumber(17) val settingsRecoveryRequired: Boolean = false,
)

@Serializable
data class CantaPresetProto(
    @ProtoNumber(1) val name: String = "",
    @ProtoNumber(2) val description: String = "",
    @ProtoNumber(3) val createdDate: Long = 0,
    @ProtoNumber(4) val apps: List<String> = emptyList(),
    @ProtoNumber(5) val version: String = "",
    @ProtoNumber(6) val uuid: String = "",
    /** Reserved: privacy lockdown was removed. Older presets still carry it; Cana ignores it and never writes it. */
    @ProtoNumber(7) val lockdown: List<PresetLockdownProto> = emptyList(),
    /**
     * proto3 `optional`: the kind of profile older Cana versions made the preset for. No longer
     * read or written; kept so stored presets that carry it still decode.
     */
    @ProtoNumber(8) val profileKind: String? = null,
)

/** Reserved, see [CantaPresetProto.lockdown]. */
@Serializable
data class PresetLockdownProto(
    @ProtoNumber(1) val packageName: String = "",
    @ProtoNumber(2) val revokePermissions: Boolean = false,
    @ProtoNumber(3) val restrictBackground: Boolean = false,
    @ProtoNumber(4) val denyMetered: Boolean = false,
    @ProtoNumber(5) val blockNetwork: Boolean = false,
)

@Serializable
data class PresetsListProto(
    @ProtoNumber(1) val presets: List<CantaPresetProto> = emptyList(),
)
