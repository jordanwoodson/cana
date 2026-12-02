package io.github.samolego.canta.ui.component

import io.github.samolego.canta.generated.resources.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import io.github.samolego.canta.extension.add
import io.github.samolego.canta.ui.AppsType
import io.github.samolego.canta.ui.viewmodel.AppListViewModel
import io.github.samolego.canta.ui.viewmodel.SettingsViewModel
import io.github.samolego.canta.util.RemovalRecommendation
import io.github.samolego.canta.util.apps.AppInfo

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppList(
        appType: AppsType = AppsType.INSTALLED,
        appListModel: AppListViewModel,
        settingsViewModel: SettingsViewModel,
        enableSelectAll: Boolean = false,
        onOpenDetails: (String, Int) -> Unit = { _, _ -> },
        listState: LazyListState = rememberLazyListState(),
        openPackage: String? = null,
) {
    val context = LocalContext.current
    val appList by remember {
        derivedStateOf {
            appListModel.appList.filter {
                when (appType) {
                    AppsType.INSTALLED -> !it.isUninstalled
                    AppsType.UNINSTALLED -> it.isUninstalled
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        if (appListModel.needsReload) {
            appListModel.loadInstalled(context.packageManager, context)
        }
    }

    Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(),
    ) {
        if (appListModel.isLoading && appListModel.allApps.isEmpty()) {
            LoadingAppsInfo()
        } else {
            if (appListModel.isLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
            val trackerScans = io.github.samolego.canta.ops.CanaServices.getInstance().trackerScans
            if (appType == AppsType.UNINSTALLED && appListModel.leftoverUpdates.isNotEmpty()) {
                val updateBytes = io.github.samolego.canta.util.apps.knownApkTotal(appListModel.leftoverUpdates.map { it.updateSizeBytes })
                CanaBanner(
                    Icons.Default.DeleteSweep,
                    if (updateBytes == null) stringResource(Res.string.leftover_updates_size_unavailable, appListModel.leftoverUpdates.size)
                    else stringResource(Res.string.leftover_updates_banner, appListModel.leftoverUpdates.size,
                        android.text.format.Formatter.formatFileSize(context, updateBytes)),
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    androidx.compose.material3.TextButton(
                        enabled = !appListModel.isOperating,
                        onClick = { appListModel.requestAction(io.github.samolego.canta.ui.viewmodel.PackageAction.REMOVE_UPDATES,
                            appListModel.leftoverUpdates.map { it.packageName }) },
                    ) { Text(stringResource(Res.string.remove_updates)) }
                }
            }
            if (appListModel.loadError != null && appListModel.allApps.isNotEmpty()) {
                val scope = androidx.compose.runtime.rememberCoroutineScope()
                CanaBanner(Icons.Default.Warning, stringResource(Res.string.inventory_unavailable), StatusTone.ERROR,
                    modifier = Modifier.padding(horizontal = 16.dp)) {
                    androidx.compose.material3.TextButton(onClick = { scope.launch { appListModel.loadInstalled(context.packageManager, context) } }) {
                        Text(stringResource(Res.string.inventory_retry))
                    }
                }
            }
            if (appListModel.isLoadingBadges) {
                LoadingBadgesIndicator()
            }
            trackerScans.progress?.let { progress ->
                if (progress.userId == appListModel.selectedUserId) TrackerScanProgressRow(progress, Modifier.padding(horizontal = 16.dp), trackerScans::cancelScanAll)
            }
            if (appList.isNotEmpty()) {
                SelectAllOption(
                    summary = io.github.samolego.canta.ops.SelectionSummary.of(appListModel.selectedApps.keys.toSet(), appList.map { it.packageName }.toSet()),
                    visibleCount = appList.size,
                    enabled = !appListModel.isOperating,
                    onToggle = {
                        val next = io.github.samolego.canta.ops.SelectionSummary.toggleVisible(appListModel.selectedApps.keys.toSet(), appList.map { it.packageName }.toSet())
                        appListModel.selectedApps.clear()
                        next.forEach { appListModel.selectedApps.add(it) }
                    },
                )
            }

            if (appList.isNotEmpty()) {
                LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        state = listState,
                        contentPadding = WindowInsets.navigationBars.asPaddingValues()
                ) {
                    items(appList, key = { it.packageName }) { appInfo ->
                        AppTile(
                                modifier = Modifier,
                                appInfo = appInfo,
                                userId = appListModel.selectedUserId,
                                isSelected =
                                        appListModel.selectedApps.contains(appInfo.packageName),
                                enabled = !appListModel.isOperating,
                                onCheckChanged = { checked ->
                                    if (checked) {
                                        appListModel.selectedApps.add(appInfo.packageName)
                                    } else {
                                        appListModel.selectedApps.remove(appInfo.packageName)
                                    }
                                },
                                onShowDialog = { onOpenDetails(appInfo.packageName, appListModel.selectedUserId) },
                                trackerCount = trackerScans.count(appInfo),
                                isOpen = appInfo.packageName == openPackage,
                        )
                    }
                    item { Spacer(modifier = Modifier.height(64.dp)) }
                }
            } else {
                Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center
                ) {
                    val error = appListModel.loadError
                    val disconnected = appListModel.selectedUserId != io.github.samolego.canta.util.apps.UserProfile.currentUserId &&
                        !io.github.samolego.canta.util.shizuku.ShizukuPermission.isCantaAuthorized()
                    val noMatches = appListModel.allApps.any { it.isUninstalled == (appType == AppsType.UNINSTALLED) }
                    EmptyState(
                        icon = if (error != null || disconnected) Icons.Default.Warning else Icons.Default.Info,
                        title = stringResource(if (error != null || disconnected) Res.string.inventory_unavailable_title
                            else if (noMatches) Res.string.inventory_no_matches_title else Res.string.inventory_empty_title),
                        body = stringResource(when {
                            disconnected -> Res.string.inventory_disconnected
                            error != null -> Res.string.inventory_unavailable
                            noMatches -> Res.string.inventory_no_matches
                            appType == AppsType.UNINSTALLED -> Res.string.inventory_empty_removed
                            else -> Res.string.inventory_empty
                        }),
                    ) {
                        if (error != null || disconnected) {
                            val scope = androidx.compose.runtime.rememberCoroutineScope()
                            androidx.compose.material3.TextButton(onClick = { scope.launch { appListModel.loadInstalled(context.packageManager, context) } }) {
                                Text(stringResource(Res.string.inventory_retry))
                            }
                        } else if (noMatches && (appListModel.activeFilterIds.isNotEmpty() || appListModel.searchQuery.isNotBlank() || appListModel.onlySystem || appListModel.collectionPackages.isNotEmpty())) {
                            androidx.compose.material3.TextButton(onClick = appListModel::clearFilters) { Text(stringResource(Res.string.clear_filters)) }
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun LoadingBadgesIndicator() {
    CanaBanner(Icons.Default.Info, stringResource(Res.string.inventory_refreshing),
        modifier = Modifier.padding(horizontal = 16.dp),
        details = { LinearProgressIndicator(Modifier.fillMaxWidth()) })
}

@Composable
fun SelectAllOption(summary: io.github.samolego.canta.ops.SelectionSummary, visibleCount: Int, enabled: Boolean = true, onToggle: () -> Unit) {
    val selectedVisible = summary.total - summary.hidden
    val label = if (selectedVisible > 0) pluralStringResource(Res.plurals.selected_visible_count, selectedVisible, selectedVisible, visibleCount)
    else pluralStringResource(Res.plurals.visible_app_count, visibleCount, visibleCount)
    val state = when (summary.visibleCheck) {
        io.github.samolego.canta.ops.SelectionCheck.NONE -> androidx.compose.ui.state.ToggleableState.Off
        io.github.samolego.canta.ops.SelectionCheck.PARTIAL -> androidx.compose.ui.state.ToggleableState.Indeterminate
        io.github.samolego.canta.ops.SelectionCheck.ALL -> androidx.compose.ui.state.ToggleableState.On
    }
    Row(Modifier.fillMaxWidth().height(48.dp)
        .testTag("select-visible-row")
        .triStateToggleable(state = state, enabled = enabled, role = Role.Checkbox, onClick = onToggle)
        .semantics { contentDescription = label }
        .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.TriStateCheckbox(
            state = state, enabled = enabled, onClick = null,
            modifier = Modifier.clearAndSetSemantics {},
        )
        Spacer(Modifier.width(8.dp))
        Text(label, modifier = Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.bodyMedium)
    }
}

@Preview(showBackground = true)
@Composable
fun LoadingAppsInfo() {
    Box(modifier = Modifier
        .fillMaxWidth()
        .fillMaxHeight(), contentAlignment = Alignment.Center) {
        Column {
            CircularProgressIndicator(
                    modifier = Modifier
                        .size(48.dp)
                        .align(Alignment.CenterHorizontally),
            )
            Spacer(modifier = Modifier.size(16.dp))
            Text(stringResource(Res.string.loading_apps))
        }
    }
}
