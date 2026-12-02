package io.github.samolego.canta

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

class StringResourcesTest {

    private val resources = File("src/commonMain/composeResources")

    private fun offenders(files: Sequence<File>, bad: (String) -> Boolean): List<String> = files
        .flatMap { file ->
            file.readLines().withIndex()
                .filter { (_, line) -> bad(line) }
                .map { (index, _) -> "${file.parentFile.name}/${file.name}:${index + 1}" }
        }
        .toList()

    private fun valueFiles(): Sequence<File> {
        assertTrue(resources.isDirectory, "resources not found at ${resources.absolutePath}")
        return resources.walk().filter { it.parentFile.name.startsWith("values") && it.extension == "xml" }
    }

    /**
     * Compose resources don't unescape Android's `\'` and `\"`: they'd show up
     * literally in the UI. Guards against them creeping back in (e.g. from a
     * translation sync with the wrong escaping settings, see crowdin.yml).
     */
    @Test
    fun noAndroidStyleQuoteEscapes() {
        val found = offenders(valueFiles()) { "\\'" in it || "\\\"" in it }
        assertTrue(found.isEmpty(), "Backslash-escaped quotes (shown literally): $found")
    }

    /**
     * Compose resources only substitute positional arguments (`%1$s`, `%1$d`);
     * `%s` or `%d` would be shown as written. Checks the English strings, which
     * Cana writes; translations come from upstream's Crowdin.
     */
    @Test
    fun englishStringsUseOnlyPositionalArguments() {
        val english = valueFiles().filter { it.parentFile.name == "values" }
        val found = offenders(english) { line -> Regex("""%(?!\d+\$[sd])""").containsMatchIn(line) }
        assertTrue(found.isEmpty(), "Non-positional format arguments (shown literally): $found")
    }
}
