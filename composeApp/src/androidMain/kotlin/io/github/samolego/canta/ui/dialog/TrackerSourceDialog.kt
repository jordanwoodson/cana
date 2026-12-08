package io.github.samolego.canta.ui.dialog

import io.github.samolego.canta.generated.resources.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.unit.dp
import io.github.samolego.canta.ops.CanaServices
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
fun TrackerSourceDialog(onDismiss: () -> Unit, onSaved: () -> Unit,
    loadSource: suspend () -> String = { CanaServices.getInstance().settings.trackerListUrlFlow.first() },
    saveSource: suspend (String) -> Unit = { CanaServices.getInstance().trackers.setSource(it) },
) {
    var url by rememberSaveable { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var loadAttempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(loadAttempt) {
        if (url == null) try { url = loadSource(); error = null }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: e.toString() }
    }
    AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Text(stringResource(Res.string.tracker_source)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.tracker_source_description))
                OutlinedTextField(url.orEmpty(), { url = it }, enabled = !busy && url != null, label = { Text(stringResource(Res.string.tracker_url)) })
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (busy || url == null && error == null) LinearProgressIndicator()
                if (url == null && error != null) TextButton(onClick = { loadAttempt++ }) { Text(stringResource(Res.string.retry)) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && url != null, onClick = { scope.launch {
                busy = true
                try { saveSource(requireNotNull(url)); onSaved() }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { error = e.message }
                finally { busy = false }
            } }) { Text(stringResource(Res.string.save)) }
        }, dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } })
}
