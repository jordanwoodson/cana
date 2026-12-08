package io.github.samolego.canta.data.preset

/**
 * A saved set of apps to remove. [profileKind] names the kind of profile it
 * was made for (e.g. `WORK`), or null when it fits any.
 */
data class CantaPresetData(
    val name: String,
    val description: String,
    val createdDate: Long,
    val apps: Set<String>,
    val version: String = "1.0",
    val uuid: String = "",
    val profileKind: String? = null,
)
