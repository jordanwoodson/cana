package io.github.samolego.canta.ops

/** Outcome of a privileged command run by [ShellUserService]. */
data class ShellResult(val exitCode: Int, val stdout: String, val stderr: String) {
    val success: Boolean get() = exitCode == 0
    val message: String get() = stderr.ifBlank { stdout }.trim()
}
