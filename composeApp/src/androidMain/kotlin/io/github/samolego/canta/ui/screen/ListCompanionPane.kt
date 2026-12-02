package io.github.samolego.canta.ui.screen

import io.github.samolego.canta.generated.resources.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.samolego.canta.ui.AppsType
import io.github.samolego.canta.ui.LocalCanaSnackbar
import io.github.samolego.canta.ui.component.EmptyState
import io.github.samolego.canta.ui.component.RiskChip
import io.github.samolego.canta.ui.component.SectionHeader
import io.github.samolego.canta.ui.component.SettingsGroup
import io.github.samolego.canta.ui.component.SettingsGroupDivider
import io.github.samolego.canta.ui.viewmodel.AppListViewModel
import io.github.samolego.canta.util.RemovalRecommendation
import io.github.samolego.canta.util.apps.Filter

/**
 * The right half of an unfolded device while the list has nothing open there: where pages will
 * appear, and the list's removal levels as one-tap filters.
 */
@Composable
fun ListCompanionPane(model: AppListViewModel, appType: AppsType) {
    Scaffold(snackbarHost = { SnackbarHost(LocalCanaSnackbar.current) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(vertical = 24.dp)
                .testTag("fold-companion"),
            verticalArrangement = Arrangement.Center,
        ) {
            EmptyState(Icons.Default.TouchApp, stringResource(Res.string.fold_companion_title),
                stringResource(Res.string.fold_companion_body))
            if (model.allApps.isNotEmpty()) {
                val counts = model.removalLevelCounts(removed = appType == AppsType.UNINSTALLED)
                val levels = Filter.availableFilters.filter { it.removalRecommendation != null }
                SectionHeader(stringResource(Res.string.filter_risk))
                SettingsGroup {
                    levels.forEachIndexed { index, filter ->
                        if (index > 0) SettingsGroupDivider()
                        RemovalLevelRow(
                            level = filter.removalRecommendation!!,
                            count = counts[filter.removalRecommendation] ?: 0,
                            selected = filter.id in model.activeFilterIds,
                            onToggle = { model.toggleFilter(filter) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RemovalLevelRow(level: RemovalRecommendation, count: Int, selected: Boolean, onToggle: () -> Unit) {
    val enabled = count > 0 || selected
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .toggleable(value = selected, enabled = enabled, role = Role.Checkbox) { onToggle() }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RiskChip(level)
        Spacer(Modifier.weight(1f))
        Text(pluralStringResource(Res.plurals.visible_app_count, count, count),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.38f))
        if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp))
        else Spacer(Modifier.size(24.dp))
    }
}
