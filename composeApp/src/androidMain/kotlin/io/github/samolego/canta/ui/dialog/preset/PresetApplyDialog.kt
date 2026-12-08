package io.github.samolego.canta.ui.dialog.preset

import io.github.samolego.canta.generated.resources.*

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import io.github.samolego.canta.util.withPackageAuthentication
import io.github.samolego.canta.ops.*
import io.github.samolego.canta.ui.component.CheckboxRow
import io.github.samolego.canta.data.preset.CantaPresetData
import io.github.samolego.canta.data.preset.savedForOtherProfileKind
import io.github.samolego.canta.util.shizuku.ShizukuUserUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.github.samolego.canta.util.shizuku.ShizukuPermission
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun PresetApplyDialog(preset: CantaPresetData, userId: Int, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val services = CanaServices.getInstance()
    val scope = rememberCoroutineScope()
    var authorized by remember { mutableStateOf(ShizukuPermission.isCantaAuthorized()) }
    if (!authorized) {
        io.github.samolego.canta.ui.dialog.ShizukuRequirementDialog({ if (it) authorized = true else onDismiss() })
        return
    }
    val targets = listOf(userId)
    var previews by remember { mutableStateOf<List<PresetProfilePreview>?>(null) }
    var warnings by remember { mutableStateOf<Map<Int, Map<String, SafetyAssessment>>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var accepted by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<BatchResult?>(null) }
    var otherProfileKind by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(preset, userId) {
        warnings = null; previews = null; error = null; accepted = false; otherProfileKind = null
        if (preset.savedProfileKind != null) {
            val currentKind = withContext(Dispatchers.IO) {
                runCatching { ShizukuUserUtils.getUsers().firstOrNull { it.id == userId }?.kind?.name }.getOrNull()
            }
            otherProfileKind = preset.savedForOtherProfileKind(currentKind)
        }
        try {
            previews = PresetPreview.forProfiles(preset, targets.map { user ->
                val inventory = services.inventory.snapshot(user)
                val available = inventory.loaded && !inventory.stale && inventory.error == null
                PresetProfileInventory(user,
                    if (available) inventory.apps.filterNot { it.isUninstalled }.map { it.packageName }.toSet() else null,
                    if (available) inventory.apps.map { it.packageName }.toSet() else null)
            })
            warnings = targets.associateWith { user -> services.safety.inspect(preset.apps.toList(), user, removing = true) }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: e.toString() }
    }
    val needsConsent = warnings?.values?.any { reports -> reports.values.any { it.warnings.isNotEmpty() } } == true
    AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Text(stringResource(Res.string.apply_preset)) },
        text = { Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(preset.name)
            otherProfileKind?.let { kind ->
                Text(stringResource(if (kind.equals("WORK", ignoreCase = true)) Res.string.preset_saved_in_work_profile
                    else Res.string.preset_saved_in_other_profile), color = MaterialTheme.colorScheme.error)
            }
            PresetActionsContent(preset)
            previews?.let { PresetProfilePreviewContent(it) }
            if (preset.apps.isNotEmpty()) Text(stringResource(Res.string.plan_remove_data))
            Text(stringResource(Res.string.plan_reversible))
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (busy || warnings == null && error == null) LinearProgressIndicator()
            warnings?.forEach { (_, reports) ->
                val actionable = reports.filterValues { it.protected || it.error != null || it.warnings.isNotEmpty() }
                if (actionable.isNotEmpty()) {
                    actionable.forEach { (name, assessment) ->
                        if (assessment.protected) Text(stringResource(Res.string.safety_protected, name))
                        assessment.error?.let { Text(it) }
                        assessment.warnings.forEach { Text("$name: ${it.kind} · ${it.detail}") }
                    }
                }
            }
            if (needsConsent && result == null) CheckboxRow(accepted, { accepted = it }, enabled = !busy) {
                Text(stringResource(Res.string.safety_acknowledge))
            }
            result?.let { batch ->
                Text(stringResource(Res.string.batch_outcome_counts, batch.successCount, batch.failureCount, batch.skippedCount, batch.unknownCount))
                batch.results.forEach { Text(it.message, style = MaterialTheme.typography.bodySmall) }
            }
        } }, confirmButton = {
            if (result != null) TextButton(onClick = onDismiss) { Text(stringResource(Res.string.close)) }
            else TextButton(enabled = !busy && targets.isNotEmpty() && preset.apps.isNotEmpty() &&
                previews?.all { it.inventoryAvailable } == true && warnings != null && error == null && (!needsConsent || accepted), onClick = {
                busy = true
                val capturedUsers = targets.toList()
                val approved = warnings!!.mapValues { (user, reports) -> reports.values.flatMap { it.warnings }.map { it.key }.toSet() }
                scope.launch {
                    try { withPackageAuthentication(context) { result = services.presets.apply(preset, capturedUsers, approved) } }
                    finally { busy = false }
                }
            }) { Text(stringResource(Res.string.apply_preset)) }
        }, dismissButton = { if (result == null) TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } })
}
