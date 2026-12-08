package io.github.samolego.canta.ui.screen

import io.github.samolego.canta.generated.resources.*
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.samolego.canta.SHIZUKU_PACKAGE_NAME
import io.github.samolego.canta.ui.adaptive.FoldSplit
import io.github.samolego.canta.ui.adaptive.LocalPaneLayout
import io.github.samolego.canta.ui.dialog.ShizukuRequirementContent
import io.github.samolego.canta.ui.component.CanaBrandLockup
import io.github.samolego.canta.util.shizuku.AuthorizationState
import io.github.samolego.canta.util.shizuku.ShizukuPermission
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WelcomePage(onExit: () -> Unit, onFinished: suspend () -> Unit) {
    val context = LocalContext.current
    val saveFailed = stringResource(Res.string.welcome_save_failed)
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val authorization by ShizukuPermission.state.collectAsStateWithLifecycle()
    var step by rememberSaveable { mutableIntStateOf(1) }
    var acknowledged by rememberSaveable { mutableStateOf(false) }
    var status by remember { mutableStateOf(ShizukuPermission.checkShizukuActive(context.packageManager)) }
    var usbDebugging by remember { mutableStateOf(false) }
    var launchFailed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(lifecycleOwner) {
        fun refresh() {
            ShizukuPermission.refresh()
            status = ShizukuPermission.checkShizukuActive(context.packageManager)
            usbDebugging = runCatching {
                Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
            }.getOrDefault(false)
        }
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh() }
        lifecycleOwner.lifecycle.addObserver(observer)
        refresh()
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun launch(intent: Intent?) {
        launchFailed = intent == null || runCatching { context.startActivity(intent) }.isFailure
    }
    suspend fun complete() {
        try { onFinished() } catch (e: Exception) { error = e.message ?: saveFailed }
    }
    fun finish() {
        busy = true
        scope.launch { try { complete() } finally { busy = false } }
    }

    fun previousStep() {
        if (!busy && step > 1) {
            step--
            error = null
        }
    }
    BackHandler(enabled = step > 1 || busy) { previousStep() }
    val stepScroll = rememberScrollState()
    LaunchedEffect(step) { stepScroll.scrollTo(0) }

    // Unfolded, the introduction stays on the left of the fold while the steps advance on the right.
    val panes = LocalPaneLayout.current
    FoldSplit(panes, showList = true, list = { WelcomeIntroPane() }) {
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(Res.string.welcome_title)) },
            navigationIcon = {
                if (step > 1) IconButton(onClick = ::previousStep, enabled = !busy) {
                    Icon(Icons.AutoMirrored.Default.ArrowBack, contentDescription = stringResource(Res.string.back))
                }
            },
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            LinearProgressIndicator(progress = { step / 2f }, modifier = Modifier.fillMaxWidth())
            Text(stringResource(if (step == 1) Res.string.welcome_step_one else Res.string.welcome_step_two), style = MaterialTheme.typography.headlineSmall)
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(stepScroll),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (step) {
                    1 -> {
                        if (!panes.twoPane) {
                            CanaBrandLockup(Modifier.padding(bottom = 8.dp))
                            WelcomeBullets()
                            HorizontalDivider()
                        }
                        Text(stringResource(Res.string.no_warranty_content))
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .toggleable(value = acknowledged, role = Role.Checkbox) { acknowledged = it },
                            verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(acknowledged, onCheckedChange = null)
                            Text(stringResource(Res.string.welcome_acknowledge), Modifier.padding(start = 8.dp))
                        }
                    }
                    else -> ShizukuRequirementContent(
                        authorization = authorization, status = status, usbDebugging = usbDebugging,
                        launchFailed = launchFailed, inline = true,
                        onAuthorize = { launchFailed = false; ShizukuPermission.requestShizukuPermission() },
                        onOpenManager = { launch(context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE_NAME)) },
                        onInstall = { launch(Intent(Intent.ACTION_VIEW, "https://shizuku.rikka.app/download/".toUri())) },
                        onOpenDeveloperSettings = { launch(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) },
                        onClose = {},
                    )
                }
            }
            FlowRow(Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (step) {
                    1 -> {
                        TextButton(onClick = onExit) { Text(stringResource(Res.string.welcome_exit)) }
                        Button(enabled = acknowledged, onClick = { step = 2 }) { Text(stringResource(Res.string.welcome_continue)) }
                    }
                    else -> {
                        TextButton(enabled = !busy, onClick = ::finish) { Text(stringResource(Res.string.welcome_skip)) }
                        Button(enabled = !busy && authorization == AuthorizationState.GRANTED, onClick = ::finish) {
                            Text(stringResource(Res.string.welcome_continue))
                        }
                    }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
    }
}

@Composable
private fun WelcomeBullets() {
    Text(stringResource(Res.string.welcome_bullet_one))
    Text(stringResource(Res.string.welcome_bullet_two))
    Text(stringResource(Res.string.welcome_bullet_three))
}

/** The left half of an unfolded device during setup: what Cana is, constant across the steps. */
@Composable
private fun WelcomeIntroPane() {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            CanaBrandLockup(Modifier.padding(bottom = 16.dp))
            WelcomeBullets()
        }
    }
}
