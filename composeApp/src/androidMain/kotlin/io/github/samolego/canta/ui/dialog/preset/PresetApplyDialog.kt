package io.github.samolego.canta.ui.dialog.preset

import io.github.samolego.canta.generated.resources.*
import io.github.samolego.canta.ui.menu.profileName

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import io.github.samolego.canta.util.withPackageAuthentication
import io.github.samolego.canta.ops.*
import io.github.samolego.canta.ui.component.CheckboxRow
import io.github.samolego.canta.data.preset.CantaPresetData
import io.github.samolego.canta.util.shizuku.ShizukuPermission
import io.github.samolego.canta.util.apps.UserProfile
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
    var profiles by remember { mutableStateOf<List<UserProfile>>(emptyList()) }
    var allProfiles by remember { mutableStateOf(false) }
    val targets = if (allProfiles) profiles.map { it.id } else listOf(userId)
    var previews by remember { mutableStateOf<List<PresetProfilePreview>?>(null) }
    var warnings by remember { mutableStateOf<Map<Int, Map<String, SafetyAssessment>>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var accepted by remember { mutableStateOf(false) }
    var shared by remember { mutableStateOf(false) }
    var reviewedPrivacyKeys by remember { mutableStateOf<Map<Int, Set<String>>>(emptyMap()) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<BatchResult?>(null) }
    LaunchedEffect(Unit) {
        try {
            if (!services.profiles.refresh()) throw IllegalStateException("Profile list unavailable")
            profiles = services.profiles.profiles.value
        }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: e.toString() }
    }
    LaunchedEffect(preset, targets, profiles) {
        warnings = null; previews = null; error = null; accepted = false; shared = false; reviewedPrivacyKeys = emptyMap()
        try {
            previews = PresetPreview.forProfiles(preset, targets.map { user ->
                val profile = profiles.find { it.id == user }
                val inventory = services.inventory.snapshot(user)
                val available = inventory.loaded && !inventory.stale && inventory.error == null
                PresetProfileInventory(user, profile?.name, profile?.kind?.name,
                    if (available) inventory.apps.filterNot { it.isUninstalled }.map { it.packageName }.toSet() else null,
                    if (available) inventory.apps.map { it.packageName }.toSet() else null)
            })
            var sharedFound = false
            val privacyKeys = mutableMapOf<Int, MutableSet<String>>()
            val reportsByUser = targets.associateWith { user ->
                val reports = services.safety.inspect(preset.apps.toList(), user, removing = true).toMutableMap()
                for (entry in preset.lockdown) {
                    val privacy = services.privacy.assess(entry.packageName, user)
                    if (privacy.size > 1) sharedFound = true
                    privacyKeys.getOrPut(user) { mutableSetOf() }.addAll(PrivacyOps.approvalKeys(entry.packageName, user, privacy))
                    privacy.forEach { (pkg, report) ->
                        val existing = reports[pkg]
                        reports[pkg] = SafetyAssessment(existing?.protected == true || report.protected,
                            (existing?.warnings.orEmpty() + report.warnings).distinctBy { it.key }, existing?.error ?: report.error)
                    }
                }
                reports
            }
            reviewedPrivacyKeys = privacyKeys.mapValues { it.value.toSet() }
            warnings = reportsByUser
            shared = sharedFound
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: e.toString() }
    }
    val kindMismatch = preset.profileKind != null && targets.any { user -> profiles.find { it.id == user }?.kind?.name != preset.profileKind }
    val needsConsent = warnings?.values?.any { reports -> reports.values.any { it.warnings.isNotEmpty() } } == true || shared || kindMismatch
    AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Text(stringResource(Res.string.apply_preset)) },
        text = { Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(preset.name)
            val targetNames = targets.map { profileName(it) }.joinToString()
            Text(stringResource(Res.string.preset_apply_profiles, targetNames))
            if (result == null && profiles.size > 1) CheckboxRow(allProfiles, { allProfiles = it }, enabled = !busy) {
                Text(stringResource(Res.string.preset_all_profiles))
            }
            PresetActionsContent(preset)
            previews?.let { PresetProfilePreviewContent(it) }
            if (preset.apps.isNotEmpty()) Text(stringResource(Res.string.plan_remove_data))
            Text(stringResource(Res.string.plan_reversible))
            if (preset.lockdown.any { it.blockNetwork }) Text(stringResource(Res.string.privacy_network_description))
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (busy || warnings == null && error == null) LinearProgressIndicator()
            warnings?.forEach { (user, reports) ->
                val actionable = reports.filterValues { it.protected || it.error != null || it.warnings.isNotEmpty() }
                if (actionable.isNotEmpty()) {
                    Text(profileName(user), style = MaterialTheme.typography.titleSmall)
                    actionable.forEach { (name, assessment) ->
                        if (assessment.protected) Text(stringResource(Res.string.safety_protected, name))
                        assessment.error?.let { Text(it) }
                        assessment.warnings.forEach { Text("$name: ${it.kind} · ${it.detail}") }
                    }
                }
            }
            if (shared) Text(stringResource(Res.string.privacy_shared_uid, warnings.orEmpty().values.flatMap { it.keys }.distinct().joinToString()))
            if (needsConsent && result == null) CheckboxRow(accepted, { accepted = it }, enabled = !busy) {
                Text(stringResource(Res.string.safety_acknowledge))
            }
            result?.let { batch ->
                Text(stringResource(Res.string.batch_outcome_counts, batch.successCount, batch.failureCount, batch.skippedCount, batch.unknownCount))
                batch.results.forEach { Text(it.message, style = MaterialTheme.typography.bodySmall) }
            }
        } }, confirmButton = {
            if (result != null) TextButton(onClick = onDismiss) { Text(stringResource(Res.string.close)) }
            else TextButton(enabled = !busy && targets.isNotEmpty() && (preset.apps.isNotEmpty() || preset.lockdown.isNotEmpty()) &&
                previews?.all { it.inventoryAvailable } == true && warnings != null && error == null && (!needsConsent || accepted), onClick = {
                busy = true
                val capturedUsers = targets.toList()
                val approved = warnings!!.mapValues { (user, reports) -> reports.values.flatMap { it.warnings }.map { it.key }.toSet() + if (accepted) reviewedPrivacyKeys[user].orEmpty() else emptySet() }
                scope.launch {
                    try { withPackageAuthentication(context) { result = services.presets.apply(preset, capturedUsers, approved) } }
                    finally { busy = false }
                }
            }) { Text(stringResource(Res.string.apply_preset)) }
        }, dismissButton = { if (result == null) TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } })
}
