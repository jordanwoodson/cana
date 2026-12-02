package io.github.samolego.canta.ui.adaptive

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker

/** The current window's arrangement; [PaneLayout.Folded] outside [io.github.samolego.canta.ui.CantaApp]. */
val LocalPaneLayout = staticCompositionLocalOf { PaneLayout.Folded }

/** True for a page that sits directly beside the list when unfolded: it closes rather than going back. */
val LocalPaneRoot = compositionLocalOf { false }

/** Follows the window through folding, unfolding, rotation and resizing. */
@Composable
fun rememberPaneLayout(): PaneLayout {
    val activity = LocalActivity.current
    val fold by produceState<WindowFold?>(null, activity) {
        if (activity == null) return@produceState
        WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity).collect { info ->
            value = info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()?.let {
                WindowFold(it.bounds.left, it.bounds.right, it.orientation == FoldingFeature.Orientation.VERTICAL)
            }
        }
    }
    val size = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current.density
    return remember(size, density, fold) { FoldLayoutPolicy.resolve(size.width, size.height, density, fold) }
}

/**
 * Places [list] and [content] on either side of the fold when [panes] is unfolded, and gives
 * [content] the whole window otherwise. Both slots keep their place in the composition across
 * modes, so folding the device never resets what is on screen.
 */
@Composable
fun FoldSplit(
    panes: PaneLayout,
    showList: Boolean,
    modifier: Modifier = Modifier,
    list: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val split = panes.twoPane && showList
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val seam = MaterialTheme.colorScheme.outlineVariant
    Layout(
        modifier = modifier,
        content = {
            Box { if (split) list() }
            Box { content() }
            // A hairline on the fold; a hinge that separates the panes is its own divider.
            Box(Modifier.background(seam))
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        if (!split) {
            measurables[0].measure(Constraints.fixed(0, 0))
            measurables[2].measure(Constraints.fixed(0, 0))
            val page = measurables[1].measure(Constraints.fixed(width, height))
            return@Layout layout(width, height) { page.place(0, 0) }
        }
        val leftEnd = panes.leftPaneEnd.coerceIn(0, width)
        val rightStart = panes.rightPaneStart.coerceIn(leftEnd, width)
        // The list leads: left of the fold, or right of it in right-to-left locales.
        val listWidth = if (rtl) width - rightStart else leftEnd
        val pageWidth = if (rtl) leftEnd else width - rightStart
        val listPane = measurables[0].measure(Constraints.fixed(listWidth, height))
        val page = measurables[1].measure(Constraints.fixed(pageWidth, height))
        val seamWidth = if (rightStart == leftEnd) 1.dp.roundToPx() else 0
        val seamLine = measurables[2].measure(Constraints.fixed(seamWidth, height))
        layout(width, height) {
            listPane.place(if (rtl) rightStart else 0, 0)
            page.place(if (rtl) 0 else rightStart, 0)
            seamLine.place(leftEnd - seamWidth / 2, 0)
        }
    }
}
