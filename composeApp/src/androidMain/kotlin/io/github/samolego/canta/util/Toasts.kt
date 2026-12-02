package io.github.samolego.canta.util

import android.content.Context
import android.widget.Toast
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

private val toastScope = MainScope()

/** Shows [resource] as a toast; usable outside coroutines (the string is resolved asynchronously). */
fun Context.toast(resource: StringResource, vararg args: Any, long: Boolean = false) {
    val context = applicationContext
    toastScope.launch {
        Toast.makeText(context, getString(resource, *args), if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
    }
}
