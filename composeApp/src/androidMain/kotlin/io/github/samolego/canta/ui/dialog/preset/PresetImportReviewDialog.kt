package io.github.samolego.canta.ui.dialog.preset

import io.github.samolego.canta.generated.resources.*

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import io.github.samolego.canta.data.preset.PresetImportResult
import io.github.samolego.canta.ops.PresetImportReview
import io.github.samolego.canta.ops.PresetProfilePreview

@Composable
fun PresetImportReviewDialog(
    review: PresetImportReview,
    checking: Boolean,
    saving: Boolean,
    error: PresetImportResult?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(Res.string.preset_review_import)) },
        text = {
            Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(review.preset.name, style = MaterialTheme.typography.titleMedium)
                if (review.preset.description.isNotBlank()) Text(review.preset.description)
                Text(stringResource(Res.string.preset_import_version, review.preset.version), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(Res.string.preset_import_review_description))
                Text(if (review.previous == null) stringResource(Res.string.preset_import_new)
                    else stringResource(Res.string.preset_import_existing, review.previous.name))
                review.previous?.let { previous ->
                    if (previous.name != review.preset.name) Text(stringResource(Res.string.preset_import_metadata_before, previous.name))
                    if (previous.description != review.preset.description && previous.description.isNotBlank())
                        Text(stringResource(Res.string.preset_import_metadata_before, previous.description))
                }
                HorizontalDivider()
                Text(stringResource(Res.string.preset_import_changes), style = MaterialTheme.typography.titleSmall)
                review.diff.addedRemovals.forEach { Text(stringResource(Res.string.preset_import_added_removal, it)) }
                review.diff.removedRemovals.forEach { Text(stringResource(Res.string.preset_import_removed_removal, it)) }
                if (review.diff.addedRemovals.isEmpty() && review.diff.removedRemovals.isEmpty())
                    Text(stringResource(Res.string.preset_import_no_action_changes))
                if (review.diff.removedRemovals.isNotEmpty())
                    Text(stringResource(Res.string.preset_import_removal_explanation), style = MaterialTheme.typography.bodySmall)
                HorizontalDivider()
                Text(stringResource(Res.string.preset_import_actions), style = MaterialTheme.typography.titleSmall)
                PresetActionsContent(review.preset)
                if (checking) {
                    LinearProgressIndicator()
                    Text(stringResource(Res.string.preset_import_checking))
                } else PresetProfilePreviewContent(review.profiles)
                if (saving) LinearProgressIndicator()
                error?.let { Text(stringResource(if (it == PresetImportResult.REVIEW_CHANGED) Res.string.preset_import_changed else Res.string.import_failed),
                    color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm, enabled = !saving && !checking) {
            Text(stringResource(if (review.previous == null) Res.string.import_button else Res.string.preset_import_update))
        } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text(stringResource(Res.string.cancel)) } },
    )
}

@Composable
fun PresetActionsContent(preset: io.github.samolego.canta.data.preset.CantaPresetData) {
    preset.apps.sorted().forEach { Text(stringResource(Res.string.preset_remove_entry, it)) }
    if (preset.apps.isEmpty()) Text(stringResource(Res.string.preset_import_empty))
}

/** Shared read-only availability section for import and apply preflight. */
@Composable
fun PresetProfilePreviewContent(profiles: List<PresetProfilePreview>) {
    profiles.forEach { profile ->
        HorizontalDivider()
        if (!profile.inventoryAvailable) Text(stringResource(Res.string.preset_import_inventory_unavailable))
        else {
            profile.missingPackages.forEach { Text(stringResource(Res.string.preset_import_missing, it)) }
            profile.alreadyRemovedPackages.forEach { Text(stringResource(Res.string.preset_import_removed, it)) }
            if (profile.missingPackages.isEmpty() && profile.alreadyRemovedPackages.isEmpty()) Text(stringResource(Res.string.preset_import_inventory_checked))
        }
    }
}
