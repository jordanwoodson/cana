package io.github.samolego.canta.ui.dialog.preset

import io.github.samolego.canta.generated.resources.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.pluralStringResource
import androidx.compose.ui.unit.dp
import io.github.samolego.canta.ops.CanaServices
import io.github.samolego.canta.ui.viewmodel.AppListViewModel
import io.github.samolego.canta.ui.viewmodel.PresetsViewModel
import io.github.samolego.canta.data.preset.CantaPresetData

@Composable
private fun PresetDialog(
    title: String,
    initialName: String,
    initialDescription: String,
    captureApps: List<Pair<String, String>>? = null,
    busy: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (name: String, description: String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var description by remember { mutableStateOf(initialDescription) }
    var nameError by remember { mutableStateOf(false) }
    var showCapturedApps by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    text = stringResource(if (captureApps == null) Res.string.preset_edit_description else Res.string.create_preset_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                captureApps?.let { apps ->
                    Text(pluralStringResource(Res.plurals.preset_capture_summary, apps.size, apps.size),
                        style = MaterialTheme.typography.bodyMedium)
                    if (apps.isNotEmpty()) {
                        TextButton(onClick = { showCapturedApps = !showCapturedApps }) {
                            Text(stringResource(if (showCapturedApps) Res.string.preset_hide_captured else Res.string.preset_show_captured))
                        }
                        if (showCapturedApps) apps.forEach { (name, pkg) ->
                            Text(name, style = MaterialTheme.typography.bodySmall)
                            if (name != pkg) Text(pkg, style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        nameError = it.isBlank()
                    },
                    label = { Text(stringResource(Res.string.preset_name)) },
                    placeholder = { Text(stringResource(Res.string.preset_name_placeholder)) },
                    isError = nameError,
                    supportingText =
                    if (nameError) {
                        { Text(stringResource(Res.string.preset_name_missing_error)) }
                    } else null,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(stringResource(Res.string.optional_description)) },
                    placeholder = { Text(stringResource(Res.string.preset_description_placeholder)) },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3
                )
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onConfirm(name.trim(), description.trim())
                    } else {
                        nameError = true
                    }
                },
                enabled = name.isNotBlank() && !busy
            ) { Text(stringResource(Res.string.save)) }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) {
                Text(stringResource(Res.string.cancel))
            }
        }
    )
}

@Composable
fun PresetCreateDialog(
    appListViewModel: AppListViewModel,
    presetViewModel: PresetsViewModel,
    closeDialog: () -> Unit,
) {
    val uiMessages = remember { CanaServices.getInstance().uiMessages }
    val presetSaveErrorText = stringResource(Res.string.preset_save_error)
    val capturedApps = appListViewModel.allApps.filter { it.isUninstalled }
    PresetDialog(
        title = stringResource(Res.string.create_preset),
        initialName = "",
        initialDescription = "",
        captureApps = capturedApps.map { it.name to it.packageName },
        busy = presetViewModel.isLoading,
        onDismiss = closeDialog,
        onConfirm = { name, description ->
            presetViewModel.savePreset(
                name = name,
                description = description,
                apps = capturedApps.map { it.packageName }.toSet(),
                onSuccess = { closeDialog() },
                onError = {
                    uiMessages.post(presetSaveErrorText)
                },
            )
        }
    )
}

@Composable
fun PresetEditDialog(
    preset: CantaPresetData,
    presetViewModel: PresetsViewModel,
    closeDialog: () -> Unit,
) {
    val uiMessages = remember { CanaServices.getInstance().uiMessages }
    val presetSaveErrorText = stringResource(Res.string.preset_save_error)
    PresetDialog(
        title = stringResource(Res.string.edit),
        initialName = preset.name,
        initialDescription = preset.description,
        onDismiss = closeDialog,
        onConfirm = { name, description ->
            presetViewModel.updatePreset(
                oldPreset = preset,
                newName = name,
                newDescription = description,
                onSuccess = { closeDialog() },
                onError = {
                    uiMessages.post(presetSaveErrorText)
                },
            )
        }
    )
}
