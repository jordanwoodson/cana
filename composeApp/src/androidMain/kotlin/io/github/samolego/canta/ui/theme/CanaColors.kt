package io.github.samolego.canta.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

data class RiskColors(val container: Color, val onContainer: Color)

/** Fixed Dracula risk colors, independent of Android's wallpaper. */
data class CanaColors(
    val recommended: RiskColors,
    val advanced: RiskColors,
    val expert: RiskColors,
    val unsafe: RiskColors,
) {
    companion object {
        fun dracula() = CanaColors(
            recommended = RiskColors(DraculaSelection, DraculaGreen),
            // Warning banners also contain purple text-button actions.
            advanced = RiskColors(DraculaDeepBackground, DraculaYellow),
            expert = RiskColors(DraculaSelection, DraculaOrange),
            unsafe = RiskColors(DraculaRed, DraculaBackground),
        )
    }
}

val LocalCanaColors = staticCompositionLocalOf { CanaColors.dracula() }
