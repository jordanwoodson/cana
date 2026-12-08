package io.github.samolego.canta.data.bloat

/** Canta's default list: Universal Android Debloater Next Generation's uad_lists.json. */
const val DEFAULT_BLOAT_URL =
    "https://raw.githubusercontent.com/Universal-Debloater-Alliance/universal-android-debloater-next-generation/main/resources/assets/uad_lists.json"
/** Canta's update check for [DEFAULT_BLOAT_URL]; Cana uses HTTP ETags instead but keeps the setting. */
const val DEFAULT_BLOAT_COMMITS_URL =
    "https://api.github.com/repos/Universal-Debloater-Alliance/universal-android-debloater-next-generation/commits?path=resources%2Fassets%2Fuad_lists.json"

/** The Android Debloat List archive, an earlier Cana default. Cana reads JSON lists only and no longer reads it. */
const val ANDROID_DEBLOAT_LIST_URL =
    "https://codeload.github.com/MuntashirAkon/android-debloat-list/zip/refs/heads/master"

object BloatListSource {
    /** Earlier Cana defaults: the retired tailnet debloat server and the Android Debloat List archive. */
    private val legacyUrls = setOf(
        "https://ubuntu-server.taila70e29.ts.net:3090/uad_lists.json",
        "https://ubuntu-server.taila70e29.ts.net:3090/devices/moto-edge-2025/uad_lists.json",
        ANDROID_DEBLOAT_LIST_URL,
    )

    fun effectiveUrl(savedUrl: String): String = savedUrl.trim().ifEmpty { DEFAULT_BLOAT_URL }

    /** Switch former defaults once while preserving other custom lists. */
    fun migrateLegacyUrl(savedUrl: String): String = savedUrl.trim().let {
        if (it.isEmpty() || it in legacyUrls) DEFAULT_BLOAT_URL else it
    }
}
