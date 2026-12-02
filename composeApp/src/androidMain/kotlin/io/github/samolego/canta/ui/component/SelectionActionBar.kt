package io.github.samolego.canta.ui.component

import io.github.samolego.canta.generated.resources.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.samolego.canta.ops.ActionChoices
import io.github.samolego.canta.ops.SelectionSummary
import io.github.samolego.canta.ui.AppsType
import io.github.samolego.canta.ui.viewmodel.AppListViewModel
import io.github.samolego.canta.ui.viewmodel.PackageAction
import io.github.samolego.canta.ui.menu.profileName

@Composable
fun profileLabel(model: AppListViewModel): String = profileName(model.selectedUserId)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SelectionActionBar(model: AppListViewModel, appType: AppsType) {
    if (model.selectedApps.isEmpty()) return
    var review by remember { mutableStateOf(false) }
    val visible = model.appList.filter { it.isUninstalled == (appType == AppsType.UNINSTALLED) }.map { it.packageName }.toSet()
    val summary = SelectionSummary.of(model.selectedApps.keys.toSet(), visible)
    val removedTab = appType == AppsType.UNINSTALLED
    val selected = model.allApps.filter { it.packageName in model.selectedApps && it.isUninstalled == removedTab }
    val choices = ActionChoices.forSelection(selected, removedTab)
    val selectionLabel = if (summary.hidden > 0) stringResource(Res.string.selection_hidden_short, summary.total, summary.hidden)
        else pluralStringResource(Res.plurals.selection_selected_count, summary.total, summary.total)
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val selectionWidth = textMeasurer.measure(selectionLabel, MaterialTheme.typography.labelLarge, softWrap = false).size.width
    val actionWidth = textMeasurer.measure(stringResource(choices.primary.label), MaterialTheme.typography.labelLarge, softWrap = false).size.width
    // Include the clear/menu targets and both buttons' horizontal content padding.
    val compactWidth = with(density) { (selectionWidth + actionWidth).toDp() } + 170.dp
    val selectionControls: @Composable RowScope.() -> Unit = {
        IconButton(enabled = !model.isOperating, onClick = { model.selectedApps.clear() }) {
            Icon(Icons.Default.Close, contentDescription = stringResource(Res.string.clear_selection))
        }
        TextButton(modifier = Modifier.weight(1f), onClick = { review = true }) { Text(selectionLabel) }
    }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), shadowElevation = 4.dp) {
        BoxWithConstraints(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp)) {
            if (compactWidth <= maxWidth) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    selectionControls()
                    SelectionActionButtons(model, choices)
                }
            } else {
                Column {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, content = selectionControls)
                    SelectionActionButtons(model, choices, expand = true)
                }
            }
        }
    }
    if (review) AlertDialog(onDismissRequest = { review = false }, title = { Text(stringResource(Res.string.review_selection)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 440.dp)) {
                items(model.selectedApps.keys.toList(), key = { it }) { name ->
                    val app = model.allApps.find { it.packageName == name }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(app?.name ?: name)
                            Text(app?.packageName ?: stringResource(Res.string.selected_unavailable), style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(enabled = !model.isOperating, onClick = { model.selectedApps.remove(name) }) {
                            Icon(Icons.Default.Close, stringResource(Res.string.app_deselect_description, app?.name ?: name))
                        }
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { review = false }) { Text(stringResource(Res.string.close)) } })
}

@Composable
private fun SelectionActionButtons(model: AppListViewModel, choices: ActionChoices, expand: Boolean = false) {
    var actions by remember { mutableStateOf(false) }
    val destructive = choices.primary in setOf(PackageAction.UNINSTALL, PackageAction.REMOVE_UPDATES, PackageAction.UNINSTALL_KEEP_DATA)
    val actionColor = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val onActionColor = if (destructive) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary
    val menuEnabled = !model.isOperating && (choices.reversible.isNotEmpty() || choices.removing.isNotEmpty())
    Box {
        Row(if (expand) Modifier.fillMaxWidth() else Modifier,
            horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(enabled = !model.isOperating, onClick = { model.requestAction(choices.primary) },
                modifier = (if (expand) Modifier.weight(1f) else Modifier).heightIn(min = 48.dp),
                shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp, topEnd = 4.dp, bottomEnd = 4.dp),
                colors = ButtonDefaults.buttonColors(containerColor = actionColor, contentColor = onActionColor)) {
                Text(stringResource(choices.primary.label))
            }
            IconButton(enabled = menuEnabled,
                onClick = { actions = true },
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 24.dp, bottomEnd = 24.dp))
                    .background(if (menuEnabled) actionColor else ButtonDefaults.buttonColors().disabledContainerColor),
                colors = IconButtonDefaults.iconButtonColors(contentColor = onActionColor)) {
                Icon(Icons.Default.ArrowDropDown, contentDescription = stringResource(Res.string.selection_more_actions))
            }
        }
        DropdownMenu(actions, { actions = false }) {
            if (choices.reversible.isNotEmpty()) {
                Text(stringResource(Res.string.selection_reversible), modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                choices.reversible.forEach { action -> ActionMenuItem(action) { actions = false; model.requestAction(action) } }
            }
            if (choices.removing.isNotEmpty()) {
                if (choices.reversible.isNotEmpty()) HorizontalDivider()
                Text(stringResource(Res.string.selection_removes_app), modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                choices.removing.forEach { action -> ActionMenuItem(action) { actions = false; model.requestAction(action) } }
            }
        }
    }
}

@Composable
private fun ActionMenuItem(action: PackageAction, onClick: () -> Unit) {
    val destructive = action in setOf(PackageAction.UNINSTALL, PackageAction.REMOVE_UPDATES, PackageAction.UNINSTALL_KEEP_DATA)
    val color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    DropdownMenuItem(text = { Text(stringResource(action.label)) }, onClick = onClick,
        leadingIcon = { Icon(actionIcon(action), contentDescription = null) },
        colors = MenuDefaults.itemColors(textColor = color, leadingIconColor = color))
}

private fun actionIcon(action: PackageAction): ImageVector = when (action) {
    PackageAction.DISABLE -> Icons.Default.Block
    PackageAction.ENABLE -> Icons.Default.CheckCircle
    PackageAction.SUSPEND -> Icons.Default.PauseCircle
    PackageAction.UNSUSPEND -> Icons.Default.PlayCircle
    PackageAction.UNINSTALL_KEEP_DATA -> Icons.Default.Inventory2
    PackageAction.UNINSTALL -> Icons.Default.Delete
    PackageAction.REINSTALL -> Icons.Default.Restore
    PackageAction.REMOVE_UPDATES -> Icons.Default.SystemUpdateAlt
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ActiveFilterChips(model: AppListViewModel) {
    if (model.activeFilterIds.isEmpty() && model.collectionPackages.isEmpty() && !model.onlySystem) return
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        model.activeFilterIds.mapNotNull(io.github.samolego.canta.util.apps.Filter::fromId).forEach { filter ->
            val label = if (filter == io.github.samolego.canta.util.apps.Filter.user) stringResource(Res.string.scope_user_apps)
                else filter.nameRes?.let { stringResource(it) } ?: filter.name
            InputChip(selected = true, onClick = { if (filter == io.github.samolego.canta.util.apps.Filter.user)
                    model.setScope(io.github.samolego.canta.util.apps.AppScope.ALL) else model.activeFilterIds -= filter.id },
                label = { Text(label) },
                trailingIcon = { Icon(Icons.Default.Close, stringResource(Res.string.remove_filter, label)) })
        }
        if (model.onlySystem) InputChip(selected = true, onClick = { model.setScope(io.github.samolego.canta.util.apps.AppScope.ALL) }, label = { Text(stringResource(Res.string.scope_system_apps)) },
            trailingIcon = { Icon(Icons.Default.Close, stringResource(Res.string.remove_filter, stringResource(Res.string.scope_system_apps))) })
        if (model.collectionPackages.isNotEmpty()) InputChip(selected = true, onClick = { model.collectionPackages = emptySet() }, label = { Text(stringResource(Res.string.collection_filter)) },
            trailingIcon = { Icon(Icons.Default.Close, stringResource(Res.string.remove_filter, stringResource(Res.string.collection_filter))) })
    }
}
