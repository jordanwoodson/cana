package io.github.samolego.canta.data.preset

/**
 * A saved set of apps to remove, plus optional privacy lockdown for apps
 * that stay. [profileKind] names the kind of profile it was made for
 * (e.g. `WORK`), or null when it fits any.
 */
data class CantaPresetData(
    val name: String,
    val description: String,
    val createdDate: Long,
    val apps: Set<String>,
    val version: String = "1.0",
    val uuid: String = "",
    val lockdown: List<LockdownSettings> = emptyList(),
    val profileKind: String? = null,
)

/** Privacy restrictions a preset applies to an app it keeps installed. */
data class LockdownSettings(
    val packageName: String,
    val revokePermissions: Boolean = false,
    val restrictBackground: Boolean = false,
    val denyMetered: Boolean = false,
    val blockNetwork: Boolean = false,
)
