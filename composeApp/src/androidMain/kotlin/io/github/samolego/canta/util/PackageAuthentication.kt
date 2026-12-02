package io.github.samolego.canta.util

import io.github.samolego.canta.generated.resources.*
import org.jetbrains.compose.resources.getString
import android.content.Context
import android.widget.Toast
import io.github.samolego.canta.ops.CanaServices
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/** Read the durable preference before every attempt; loading/error never means unlocked. */
suspend fun withPackageAuthentication(context: Context, authenticate: suspend () -> Boolean = { requestAuthentication(context) }, action: suspend () -> Unit) = withContext(Dispatchers.Main) {
    try {
        val settings = CanaServices.getInstance().settings.snapshot()
        check(!settings.settingsRecoveryRequired) { getString(Res.string.settings_recovery_message) }
        authenticatedAction(settings.authEnabled, authenticate, action)
    } catch (e: CancellationException) { throw e }
    catch (e: Exception) {
        LogUtils.e("PackageAuthentication", "Authenticated operation failed", e)
        Toast.makeText(context, e.message ?: e.toString(), Toast.LENGTH_LONG).show()
    }
    Unit
}

private suspend fun requestAuthentication(context: Context): Boolean {
    val title = getString(Res.string.auth_required)
    val subtitle = getString(Res.string.auth_required_description)
    return suspendCancellableCoroutine { continuation -> requestAuthentication(context, title, subtitle, continuation) }
}

private fun requestAuthentication(context: Context, title: String, subtitle: String,
    continuation: kotlinx.coroutines.CancellableContinuation<Boolean>) {
    val cancel = showBiometricPrompt(context, title, subtitle,
        onError = { if (continuation.isActive) continuation.resume(false) },
        onSuccess = { if (continuation.isActive) continuation.resume(true) })
    continuation.invokeOnCancellation { cancel() }
}
