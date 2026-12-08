package io.github.samolego.canta.data.preset

/**
 * A saved set of apps to remove. [savedProfileKind] is the kind of profile (e.g. `WORK`) an older Cana
 * saved the preset for, or null; Cana keeps it only to say so when the preset is applied elsewhere.
 */
data class CantaPresetData(
    val name: String,
    val description: String,
    val createdDate: Long,
    val apps: Set<String>,
    val version: String = "1.0",
    val uuid: String = "",
    val savedProfileKind: String? = null,
)

/**
 * The kind of profile an older Cana saved this preset for, when it is not [currentKind] (the name of the
 * kind of profile it is applied in, or null when that is unknown); null when there is nothing to say.
 */
fun CantaPresetData.savedForOtherProfileKind(currentKind: String?): String? =
    savedProfileKind?.takeUnless { currentKind != null && it.equals(currentKind, ignoreCase = true) }
