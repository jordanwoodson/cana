package io.github.samolego.canta.util.apps

import io.github.samolego.canta.generated.resources.*
import io.github.samolego.canta.util.RemovalRecommendation
import io.github.samolego.canta.util.InstallData
import java.util.Locale
import org.jetbrains.compose.resources.StringResource

/**
 * Filter for the app list.
 * @param name Name of the filter.
 * @param shouldShow Function to determine if the app should be shown.
 */
class Filter(
    val name: String,
    val shouldShow: (AppInfo) -> Boolean,
    val removalRecommendation: RemovalRecommendation? = null,
    val nameRes: StringResource? = null,
    val id: String = name.lowercase(Locale.ROOT).replace(' ', '_'),
) {
    val group: FilterGroup get() = when {
        this == user -> FilterGroup.SCOPE
        removalRecommendation != null -> FilterGroup.RISK
        id.startsWith("privacy_") -> FilterGroup.PRIVACY
        id.startsWith("category_") -> FilterGroup.CATEGORY
        else -> FilterGroup.STATE
    }
    companion object {
        /**
         * Filter to show all apps.
         */
        val any: Filter = Filter(name = "Any", shouldShow = { true }, nameRes = Res.string.filter_any)

        val user = Filter(name = "User", shouldShow = { app -> !app.isSystemApp || !app.appTypeKnown }, nameRes = Res.string.filter_user)
        val leftoverUpdates = Filter("Leftover updates", { it.isUninstalled && it.isUpdatedSystemApp },
            nameRes = Res.string.leftover_updates)
        /** Apps whose APK code matched at least one tracker signature in a Cana scan. */
        val trackers = Filter("With trackers", { app -> (io.github.samolego.canta.ops.CanaServices.getInstance().trackerScans.count(app) ?: 0) > 0 },
            nameRes = Res.string.filter_trackers, id = "privacy_trackers")
        val unused = Filter("Unused for 90 days", { !it.isUninstalled && io.github.samolego.canta.ops.ManagementPolicy.unused90Days(it.lastUsed, it.firstInstallTime, System.currentTimeMillis()) }, nameRes = Res.string.unused_90_days)

        /**
         * List of available filters.
         */
        val availableFilters: List<Filter>

        init {
            // Filters are generated from the RemovalRecommendation enum.
            val removalFilters =
                RemovalRecommendation.entries.filter { RemovalRecommendation.SYSTEM != it }
                    .map { entry ->
                        Filter(
                            name = entry.toString().lowercase(Locale.ROOT)
                                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() },
                            shouldShow = { app -> app.removalInfo == entry },
                            removalRecommendation = entry
                            , nameRes = when (entry) {
                                RemovalRecommendation.RECOMMENDED -> Res.string.risk_recommended
                                RemovalRecommendation.ADVANCED -> Res.string.risk_advanced
                                RemovalRecommendation.EXPERT -> Res.string.risk_expert
                                RemovalRecommendation.UNSAFE -> Res.string.risk_unsafe
                                else -> Res.string.filter_any
                            }, id = "risk_${entry.name.lowercase(Locale.ROOT)}"
                        )
                    }.toMutableList()
            removalFilters.add(0, any)

            // Apps that are not system apps.
            removalFilters.add(1, user)

            val unclassified =
                Filter(name = "Unclassified", shouldShow = { app -> app.removalInfo == null }, nameRes = Res.string.filter_unclassified)
            removalFilters.add(2, unclassified)

            // Apps that are disabled
            val disabled = Filter(name = "Disabled", shouldShow = { app -> app.isDisabled }, nameRes = Res.string.filter_disabled)
            removalFilters.add(3, disabled)
            removalFilters.add(4, leftoverUpdates)
            removalFilters.add(5, unused)
            removalFilters.add(6, trackers)

            val categoryNames = mapOf(
                InstallData.GOOGLE to Res.string.category_google,
                InstallData.OEM to Res.string.category_oem,
                InstallData.CARRIER to Res.string.category_carrier,
                InstallData.AOSP to Res.string.category_aosp,
                InstallData.MISC to Res.string.category_misc,
            )
            categoryNames.forEach { (category, label) ->
                removalFilters.add(Filter(
                    name = category.name,
                    nameRes = label,
                    shouldShow = { app -> app.bloatData?.installData == category },
                    id = "category_${category.name.lowercase(Locale.ROOT)}",
                ))
            }

            availableFilters = removalFilters
        }
        fun fromId(id: String): Filter? = availableFilters.find { it.id == id }
    }
}

enum class FilterGroup { SCOPE, STATE, RISK, CATEGORY, PRIVACY }
