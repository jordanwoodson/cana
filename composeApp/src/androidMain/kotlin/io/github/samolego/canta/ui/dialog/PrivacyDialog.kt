package io.github.samolego.canta.ui.dialog

import org.jetbrains.compose.resources.StringResource
import io.github.samolego.canta.generated.resources.*
import org.jetbrains.compose.resources.getString
import io.github.samolego.canta.ui.menu.profileName

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import io.github.samolego.canta.data.proto.OperationRecord
import io.github.samolego.canta.ops.*
import io.github.samolego.canta.ui.component.StatusChip
import io.github.samolego.canta.ui.component.CheckboxRow
import io.github.samolego.canta.ui.component.StatusTone
import io.github.samolego.canta.util.shizuku.ShizukuPermission
import io.github.samolego.canta.util.withPackageAuthentication
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun PrivacyDialog(packageName: String, userId: Int, onDismiss: () -> Unit) =
    PrivacyDialog(packageName, userId, embedded = false, onDismiss = onDismiss)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PrivacyDialog(packageName: String, userId: Int, embedded: Boolean, onDismiss: () -> Unit) {
    val services = CanaServices.getInstance()
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var state by remember(packageName, userId) { mutableStateOf<PrivacyState?>(null) }
    var records by remember(packageName, userId) { mutableStateOf<List<OperationRecord>>(emptyList()) }
    var revision by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<PrivacyAction?>(null) }
    var pendingUndo by remember { mutableStateOf<OperationRecord?>(null) }
    var forget by remember { mutableStateOf<PrivacyAction?>(null) }
    var authorize by rememberSaveable(packageName, userId) { mutableStateOf(false) }
    var diagnostics by remember { mutableStateOf(false) }
    var selected by remember(packageName, userId) { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(packageName, userId, revision) {
        busy = true
        try {
            state = services.privacy.load(packageName, userId)
            records = services.history.records.first()
            val entries = state?.values?.get(PrivacyAction.PERMISSIONS)?.getJSONArray("permissions")
            selected = if (entries == null) emptySet() else PrivacyUiPolicy.preselectedPermissionNames(entries)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { message = getString(Res.string.privacy_store_unavailable) }
        finally { busy = false }
    }
    fun perform(action: String, execute: suspend (String) -> OperationResult) {
        scope.launch {
            withPackageAuthentication(context) {
                busy = true
                try {
                    val result = services.batches.run(getString(Res.string.privacy),
                        listOf(BatchItem("privacy", packageName, userId, action))) { _, batch -> execute(batch) }
                    message = result.results.joinToString("\n") { it.message }
                    revision++
                } finally { busy = false }
            }
        }
    }
    val content: @Composable () -> Unit = {
        Column((if (embedded) Modifier.fillMaxWidth() else Modifier.heightIn(max = 560.dp))
            .verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!embedded) {
                Text(packageName, style = MaterialTheme.typography.labelMedium)
                Text(profileName(userId))
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            message?.let { Text(it) }
            val connected = state?.connected ?: ShizukuPermission.isCantaAuthorized()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.privacy_controls_title), modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium)
                IconButton(enabled = !busy, onClick = { revision++ }) {
                    Icon(Icons.Default.Refresh, stringResource(Res.string.privacy_refresh))
                }
            }
            if (!connected) PrivacyDisconnectedNotice(onConnect = { authorize = true }, onRetry = { revision++ })
            state?.let { current ->
                if (current.sharedPackages.size > 1) Text(stringResource(Res.string.privacy_shared_uid, current.sharedPackages.joinToString()))
                for (action in PrivacyAction.entries) {
                    HorizontalDivider()
                    val value = current.values[action]
                    val previous = records.lastOrNull { candidate -> candidate.packageName == packageName && candidate.userId == userId &&
                        candidate.action == action.key && candidate.undoOf.isEmpty() && (candidate.changed || !candidate.completed) &&
                        records.none { it.undoOf == candidate.id && it.completed && it.success } }
                    if (action == PrivacyAction.PERMISSIONS) {
                        Text(stringResource(action.title), style = MaterialTheme.typography.titleSmall)
                        if (value == null) Text(stringResource(Res.string.privacy_live_unavailable))
                        else {
                            val entries = value.getJSONArray("permissions")
                            if (entries.length() == 0) Text(stringResource(Res.string.privacy_no_permissions))
                            else Text(stringResource(Res.string.privacy_select_permissions))
                            for (index in 0 until entries.length()) {
                                val permission = entries.getJSONObject(index)
                                val name = permission.getString("name")
                                val mutable = PrivacyPolicy.mutablePermission(permission.getInt("flags"))
                                val label = remember(name) { runCatching {
                                    context.packageManager.getPermissionInfo(name, 0).loadLabel(context.packageManager).toString()
                                }.getOrDefault(name.removePrefix("android.permission.")) }
                                CheckboxRow(checked = name in selected, enabled = !busy && mutable,
                                    modifier = Modifier.testTag("privacy-permission-$name"),
                                    onCheckedChange = { selected = if (it) selected + name else selected - name }) {
                                    Text(label)
                                    Text(stringResource(if (!mutable) Res.string.privacy_permission_fixed else if (permission.getBoolean("granted"))
                                        Res.string.privacy_permission_granted else Res.string.privacy_permission_denied), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        FlowRow {
                            TextButton(enabled = !busy && connected && value != null && selected.isNotEmpty() &&
                                packageName !in services.safety.alwaysProtected, onClick = { pendingUndo = null; pending = action }) {
                                Text(stringResource(Res.string.privacy_revoke_count, selected.size))
                            }
                            if (previous != null) TextButton(enabled = !busy && connected && value != null,
                                onClick = { pendingUndo = previous; pending = action }) {
                                Text(stringResource(Res.string.privacy_revert))
                            }
                        }
                    } else {
                        val restricted = value?.let { PrivacyUiPolicy.isRestricted(action, it) } == true
                        val externalRestriction = restricted && previous == null
                        val liveLabel = when (action) {
                            PrivacyAction.BACKGROUND -> when (value?.optString("runAnyInBackground")) {
                                "allow" -> Res.string.privacy_live_unrestricted
                                "ignore", "deny" -> Res.string.privacy_live_restricted
                                "foreground" -> Res.string.privacy_live_foreground_only
                                else -> Res.string.privacy_live_system_default
                            }
                            PrivacyAction.METERED -> if (restricted) Res.string.privacy_live_restricted else Res.string.privacy_live_unrestricted
                            PrivacyAction.NETWORK -> if (restricted) Res.string.privacy_live_blocked else Res.string.privacy_live_allowed
                            PrivacyAction.PERMISSIONS -> Res.string.privacy_live_unavailable
                        }
                        val actionLabel = stringResource(action.title)
                        ListItem(headlineContent = { Text(actionLabel) },
                            supportingContent = {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (action == PrivacyAction.NETWORK) Text(stringResource(Res.string.privacy_network_description))
                                    if (action == PrivacyAction.METERED) Text(stringResource(Res.string.privacy_metered_description))
                                    Text(stringResource(if (value == null) Res.string.privacy_live_unavailable else liveLabel))
                                    if (action == PrivacyAction.BACKGROUND && value?.optInt("standbyBucket") == 5)
                                        Text(stringResource(Res.string.privacy_exempt))
                                    if (externalRestriction) Text(stringResource(Res.string.privacy_restricted_outside))
                                    current.saved[action]?.let { saved ->
                                        val status = if (!connected && saved.status != "needs_review") "disconnected" else saved.status
                                        StatusChip(stringResource(privacyStatusLabel(status)),
                                            if (status == "verified") Icons.Default.CheckCircle else Icons.Default.Warning,
                                            if (status == "failed") StatusTone.ERROR else if (status == "verified") StatusTone.NEUTRAL else StatusTone.WARNING)
                                    }
                                }
                            }, trailingContent = {
                                Switch(checked = restricted, modifier = Modifier.testTag("privacy-switch-${action.key}")
                                    .semantics { contentDescription = actionLabel },
                                    enabled = !busy && connected && value != null && packageName !in services.safety.alwaysProtected &&
                                        (!restricted || previous != null),
                                    onCheckedChange = { checked ->
                                        pendingUndo = if (checked) null else previous
                                        pending = action
                                    })
                            })
                        if (action in current.saved) TextButton(enabled = !busy, onClick = { forget = action }) {
                            Text(stringResource(Res.string.privacy_forget))
                        }
                    }
                }
                if (current.errors.isNotEmpty() || current.saved.values.any { it.statusMessage.isNotEmpty() }) {
                    TextButton(onClick = { diagnostics = !diagnostics }) {
                        Text(stringResource(if (diagnostics) Res.string.privacy_hide_diagnostics else Res.string.privacy_diagnostics))
                    }
                    if (diagnostics) {
                        current.errors.forEach { (action, error) -> Text("${stringResource(action.title)}: $error", style = MaterialTheme.typography.bodySmall) }
                        current.saved.values.filter { it.statusMessage.isNotEmpty() }.forEach { Text(it.statusMessage, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }
    }
    if (embedded) content() else AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Text(stringResource(Res.string.privacy)) },
        text = content, confirmButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(Res.string.close)) } })
    if (authorize) ShizukuRequirementDialog({ authorize = false; revision++ })
    forget?.let { action ->
        AlertDialog(onDismissRequest = { forget = null }, title = { Text(stringResource(Res.string.privacy_forget)) },
            text = { Text(stringResource(Res.string.privacy_forget_explanation),
                Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) }, confirmButton = {
                TextButton(onClick = { forget = null; perform("${action.key}_forget") { services.privacy.forgetDesired(packageName, userId, action) } }) {
                    Text(stringResource(Res.string.privacy_forget))
                }
            }, dismissButton = { TextButton(onClick = { forget = null }) { Text(stringResource(Res.string.cancel)) } })
    }
    pending?.let { action ->
        var reports by remember(action) { mutableStateOf<Map<String, SafetyAssessment>?>(null) }
        var error by remember(action) { mutableStateOf<String?>(null) }
        var accepted by remember(action) { mutableStateOf(false) }
        LaunchedEffect(action) {
            try { reports = services.privacy.assess(packageName, userId) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message }
        }
        val revertNeedsConsent = pendingUndo?.let { previous -> runCatching {
            PrivacyReviewPolicy.undoNeedsConsent(action.key, SnapshotState.read(previous.previousState),
                checkNotNull(state?.values?.get(action)))
        }.getOrDefault(true) } == true
        val warning = reports?.values?.any { it.warnings.isNotEmpty() } == true || (reports?.size ?: 0) > 1 || revertNeedsConsent
        AlertDialog(onDismissRequest = { pending = null; pendingUndo = null }, title = {
            Text(stringResource(if (pendingUndo != null) Res.string.privacy_revert else Res.string.privacy_confirm))
        }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(packageName)
                Text(profileName(userId))
                Text(stringResource(action.title))
                if (action == PrivacyAction.PERMISSIONS && pendingUndo == null) Text(stringResource(Res.string.privacy_selected_permission_count, selected.size))
                if (revertNeedsConsent) Text(stringResource(Res.string.privacy_revert_consent))
                error?.let { Text(it) }
                if (reports == null && error == null) LinearProgressIndicator()
                reports?.forEach { (name, report) ->
                    if (report.protected) Text(stringResource(Res.string.safety_protected, name))
                    report.error?.let { Text(it) }
                    report.warnings.forEach { Text("$name: ${it.kind}: ${it.detail}") }
                }
                if ((reports?.size ?: 0) > 1) Text(stringResource(Res.string.privacy_shared_uid, reports!!.keys.joinToString()))
                if (warning) CheckboxRow(accepted, { accepted = it }) {
                    Text(stringResource(Res.string.safety_acknowledge))
                }
            }
        }, confirmButton = {
            TextButton(enabled = reports != null && error == null && reports!!.values.all { !it.protected && it.error == null } && (!warning || accepted), onClick = {
                val approved = PrivacyOps.approvalKeys(packageName, userId, reports!!)
                val permissions = if (action == PrivacyAction.PERMISSIONS) selected.toSet() else null
                val undoRecord = pendingUndo
                pending = null
                pendingUndo = null
                perform(action.key) { batch -> if (undoRecord != null) services.privacy.undo(undoRecord, batch, approved)
                    else services.privacy.restrict(packageName, userId, action, approved, batch, selectedPermissions = permissions) }
            }) { Text(stringResource(Res.string.ok)) }
        }, dismissButton = { TextButton(onClick = { pending = null; pendingUndo = null }) { Text(stringResource(Res.string.cancel)) } })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PrivacyDisconnectedNotice(onConnect: () -> Unit, onRetry: () -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(Res.string.privacy_disconnected_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(Res.string.privacy_disconnected_body))
            FlowRow {
                TextButton(onClick = onConnect) { Text(stringResource(Res.string.privacy_connect)) }
                TextButton(onClick = onRetry) { Text(stringResource(Res.string.privacy_retry)) }
            }
        }
    }
}

fun privacyStatusLabel(status: String): StringResource = when (status) {
    "verified" -> Res.string.privacy_status_verified
    "failed" -> Res.string.privacy_status_failed
    "disconnected" -> Res.string.privacy_status_disconnected
    "pending" -> Res.string.privacy_status_pending
    else -> Res.string.privacy_status_review
}
