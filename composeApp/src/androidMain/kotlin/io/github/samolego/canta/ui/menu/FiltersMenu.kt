package io.github.samolego.canta.ui.menu

import io.github.samolego.canta.generated.resources.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.pluralStringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.samolego.canta.ui.AppsType
import io.github.samolego.canta.ui.component.ChoiceOption
import io.github.samolego.canta.ui.component.ChoiceRow
import io.github.samolego.canta.ui.dialog.ExplainBadgesDialog
import io.github.samolego.canta.ui.viewmodel.AppListViewModel
import io.github.samolego.canta.ui.viewmodel.AppSort
import io.github.samolego.canta.util.apps.Filter
import io.github.samolego.canta.util.apps.FilterGroup
import io.github.samolego.canta.util.apps.AppScope

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FiltersMenu(showMenu: Boolean, onDismiss: () -> Unit, appListViewModel: AppListViewModel, appType: AppsType) {
    if (!showMenu) return
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        FiltersContent(appListViewModel, appType, onDismiss, Modifier.fillMaxWidth().fillMaxHeight(0.88f))
    }
}

/**
 * The filters as a page. Unfolded it opens beside the list, which then updates as filters change
 * instead of sitting behind a sheet.
 */
@Composable
fun FiltersPage(appListViewModel: AppListViewModel, appType: AppsType, onNavigateBack: () -> Unit) {
    Scaffold(
        snackbarHost = { SnackbarHost(io.github.samolego.canta.ui.LocalCanaSnackbar.current) },
        topBar = { io.github.samolego.canta.ui.component.ScreenTopBar(onNavigateBack, { Text(stringResource(Res.string.filters_title)) }) },
    ) { padding ->
        FiltersContent(appListViewModel, appType, onNavigateBack, Modifier.fillMaxSize().padding(padding), showTitle = false)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FiltersContent(
    model: AppListViewModel,
    appType: AppsType,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    showTitle: Boolean = true,
) {
    var explainBadges by remember { mutableStateOf(false) }
    run {
        Column(modifier) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            .padding(top = if (showTitle) 0.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (showTitle) Text(stringResource(Res.string.filters_title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(Res.string.filter_scope), style = MaterialTheme.typography.titleSmall)
            ChoiceRow(
                options = listOf(
                    ChoiceOption(AppScope.ALL, stringResource(Res.string.scope_all), "scope-all"),
                    ChoiceOption(AppScope.SYSTEM, stringResource(Res.string.scope_system), "scope-system"),
                    ChoiceOption(AppScope.USER, stringResource(Res.string.scope_user), "scope-user"),
                ), selected = model.scope, onSelect = model::setScope,
            )
            Text(stringResource(Res.string.filter_sort), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppSort.entries.filter { it != AppSort.LAST_USED || model.usageAvailable }.forEach { sort ->
                    val shortTitle = when (sort) {
                        AppSort.NAME -> Res.string.sort_short_name
                        AppSort.SIZE -> Res.string.sort_short_size
                        AppSort.LAST_USED -> Res.string.sort_short_last_used
                        AppSort.TRACKERS -> Res.string.sort_short_trackers
                    }
                    FilterChip(selected = model.sortOrder == sort, onClick = { model.sortOrder = sort }, label = { Text(stringResource(shortTitle)) })
                }
            }
            FilterGroup.entries.filter { it != FilterGroup.SCOPE }.forEach { group ->
                Text(stringResource(when (group) {
                    FilterGroup.SCOPE -> Res.string.filter_scope
                    FilterGroup.STATE -> Res.string.filter_state
                    FilterGroup.RISK -> Res.string.filter_risk
                    FilterGroup.CATEGORY -> Res.string.filter_category
                    FilterGroup.PRIVACY -> Res.string.filter_privacy
                }), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Filter.availableFilters.filter { it != Filter.any && it.group == group &&
                        (it != Filter.unused || model.usageAvailable) &&
                        (it != Filter.leftoverUpdates || appType == AppsType.UNINSTALLED || it.id in model.activeFilterIds) }.forEach { filter ->
                        FilterChip(selected = filter.id in model.activeFilterIds, onClick = { model.toggleFilter(filter) },
                            label = { Text(filter.nameRes?.let { stringResource(it) } ?: filter.name) })
                    }
                }
                if (group == FilterGroup.PRIVACY) io.github.samolego.canta.ui.component.TrackerScanControls(model)
            }
            TextButton(onClick = { explainBadges = true }) { Text(stringResource(Res.string.risk_levels_explain)) }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = model::clearFilters) { Text(stringResource(Res.string.clear)) }
            val count = model.appList.count { it.isUninstalled == (appType == AppsType.UNINSTALLED) }
            Button(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                Text(pluralStringResource(Res.plurals.show_app_count, count, count))
            }
        }
        }
    }
    if (explainBadges) ExplainBadgesDialog { explainBadges = false }
}
