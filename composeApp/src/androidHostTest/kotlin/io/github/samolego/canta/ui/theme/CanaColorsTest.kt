package io.github.samolego.canta.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class CanaColorsTest {
    @Test fun everyRiskPairMeetsNormalTextContrast() {
        val palette = CanaColors.dracula()
        for ((name, pair) in listOf(
            "Recommended" to palette.recommended,
            "Advanced" to palette.advanced,
            "Expert" to palette.expert,
            "Unsafe" to palette.unsafe,
        )) {
            assertTextContrast(name, pair.container, pair.onContainer)
        }
    }

    @Test fun materialTextRolesRemainReadableOnDraculaSurfaces() {
        with(DraculaColorScheme) {
            listOf(
                "Primary button" to (primary to onPrimary),
                "Secondary button" to (secondary to onSecondary),
                "Tertiary button" to (tertiary to onTertiary),
                "Header" to (primaryContainer to onPrimaryContainer),
                "Secondary container" to (secondaryContainer to onSecondaryContainer),
                "Tertiary container" to (tertiaryContainer to onTertiaryContainer),
                "Header search label" to (primaryContainer to primary),
                "Secondary container label" to (secondaryContainer to primary),
                "Tertiary container label" to (tertiaryContainer to primary),
                "Page" to (background to onBackground),
                "Surface" to (surface to onSurface),
                "Secondary text" to (surfaceVariant to onSurfaceVariant),
                "Dialog" to (surfaceContainerHigh to onSurface),
                "Snackbar" to (inverseSurface to inverseOnSurface),
                "Snackbar action" to (inverseSurface to inversePrimary),
                "Destructive button" to (error to onError),
                "Error banner" to (errorContainer to onErrorContainer),
                "Error banner nested error" to (errorContainer to error),
                "Error banner action" to (errorContainer to primary),
                "Error banner secondary action" to (errorContainer to secondary),
                "Warning banner action" to (CanaColors.dracula().advanced.container to primary),
                "Neutral banner action" to (secondaryContainer to primary),
                "Inline error" to (surface to error),
            ).forEach { (name, pair) -> assertTextContrast(name, pair.first, pair.second) }
        }
    }

    @Test fun secondaryTextAndControlsRemainReadableAtEverySurfaceLevel() {
        with(DraculaColorScheme) {
            listOf(surface, surfaceContainerLow, surfaceContainer, surfaceContainerHigh,
                surfaceContainerHighest, primaryContainer, secondaryContainer, tertiaryContainer).forEach { container ->
                assertTextContrast("Secondary text", container, onSurfaceVariant)
                assertTextContrast("Inline error", container, error)
                assertTrue("Control outline must contrast against its surface", contrastRatio(container, outline) >= 3.0)
            }
        }
    }

    private fun assertTextContrast(name: String, background: Color, foreground: Color) {
        val contrast = contrastRatio(background, foreground)
        assertTrue("$name contrast is $contrast", contrast >= 4.5)
    }

    private fun contrastRatio(first: Color, second: Color): Double {
        val light = maxOf(first.luminance(), second.luminance()).toDouble()
        val dark = minOf(first.luminance(), second.luminance()).toDouble()
        return (light + 0.05) / (dark + 0.05)
    }
}
