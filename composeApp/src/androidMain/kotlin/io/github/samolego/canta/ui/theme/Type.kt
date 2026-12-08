package io.github.samolego.canta.ui.theme

import io.github.samolego.canta.compose.R
import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

/**
 * JetBrains Mono 2.304, only for the "(can)a" wordmark, which draws Regular with a Bold "can".
 * Both files hold only those glyphs. To add a character, subset the upstream TTF again
 * (JetBrainsMono-2.304.zip, fonts/ttf/JetBrainsMono-Regular.ttf and -Bold.ttf, fonttools 4.69.1):
 *
 *     uvx --from fonttools pyftsubset JetBrainsMono-Regular.ttf --text='(can)a' \
 *         --layout-features='*' --name-IDs='*' --name-languages='*' --name-legacy \
 *         --notdef-outline --no-prune-unicode-ranges --output-file=jetbrains_mono_regular.ttf
 *
 * and the same for Bold into jetbrains_mono_bold.ttf, then update the hashes in
 * androidApp/src/main/assets/JETBRAINS-MONO-NOTICE.txt.
 */
internal val JetBrainsMono = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
)

// Material's native Android sans-serif, weights, tracking and line heights.
// Keep the bundled lettering above exclusively for the Cana wordmark.
val Typography = Typography()
