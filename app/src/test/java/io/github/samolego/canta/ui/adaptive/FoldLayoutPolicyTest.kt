package io.github.samolego.canta.ui.adaptive

import org.junit.Assert.assertEquals
import org.junit.Test

/** Window sizes are the Pixel 11 Pro Fold's, in pixels, at the densities its display sizes use. */
class FoldLayoutPolicyTest {
    private val defaultDensity = 390 / 160f
    private val fold = WindowFold(left = 1038, right = 1038, vertical = true)

    @Test fun coverDisplayIsOnePane() {
        assertEquals(PaneLayout.Folded, FoldLayoutPolicy.resolve(1080, 2342, defaultDensity, null))
    }

    @Test fun innerDisplaySplitsOnTheFold() {
        assertEquals(PaneLayout(FoldMode.UNFOLDED, 1038, 1038), FoldLayoutPolicy.resolve(2076, 2152, defaultDensity, fold))
    }

    @Test fun innerDisplaySplitsDownTheMiddleBeforeTheFoldIsReported() {
        assertEquals(PaneLayout(FoldMode.UNFOLDED, 1038, 1038), FoldLayoutPolicy.resolve(2076, 2152, defaultDensity, null))
    }

    @Test fun innerDisplayTurnedSidewaysKeepsTwoPanesAcrossTheHorizontalFold() {
        val horizontal = WindowFold(left = 0, right = 2152, vertical = false)
        assertEquals(PaneLayout(FoldMode.UNFOLDED, 1076, 1076), FoldLayoutPolicy.resolve(2152, 2076, defaultDensity, horizontal))
    }

    @Test fun coverDisplayTurnedSidewaysStaysOnePane() {
        // 961 x 443 dp: wider than the inner display, but two panes would be three rows tall.
        assertEquals(PaneLayout.Folded, FoldLayoutPolicy.resolve(2342, 1080, defaultDensity, null))
    }

    @Test fun largerDisplaySizeStillSplitsTheInnerDisplayOnItsFold() {
        // 722 dp wide: below Material's expanded width, yet each half still fits a phone layout.
        val large = 460 / 160f
        assertEquals(PaneLayout(FoldMode.UNFOLDED, 1038, 1038), FoldLayoutPolicy.resolve(2076, 2152, large, fold))
        assertEquals(PaneLayout.Folded, FoldLayoutPolicy.resolve(2076, 2152, large, null))
    }

    @Test fun splitScreenHalfOfTheInnerDisplayIsOnePane() {
        // The fold sits on the window's edge, not inside it.
        assertEquals(PaneLayout.Folded, FoldLayoutPolicy.resolve(1038, 2152, defaultDensity, WindowFold(1038, 1038, true)))
        assertEquals(PaneLayout.Folded, FoldLayoutPolicy.resolve(1038, 2152, defaultDensity, WindowFold(0, 0, true)))
    }

    @Test fun hingeWithWidthKeepsBothPanesClearOfIt() {
        val hinge = WindowFold(left = 1000, right = 1076, vertical = true)
        assertEquals(PaneLayout(FoldMode.UNFOLDED, 1000, 1076), FoldLayoutPolicy.resolve(2076, 2152, defaultDensity, hinge))
    }

    @Test fun offCentreFoldThatLeavesANarrowPaneFallsBackToWidth() {
        val offCentre = WindowFold(left = 400, right = 400, vertical = true)
        assertEquals(PaneLayout(FoldMode.UNFOLDED, 1038, 1038), FoldLayoutPolicy.resolve(2076, 2152, defaultDensity, offCentre))
        assertEquals(PaneLayout.Folded, FoldLayoutPolicy.resolve(1600, 2152, defaultDensity, offCentre))
    }

    @Test fun unmeasuredWindowIsOnePane() {
        assertEquals(PaneLayout.Folded, FoldLayoutPolicy.resolve(0, 0, defaultDensity, fold))
        assertEquals(PaneLayout.Folded, FoldLayoutPolicy.resolve(2076, 2152, 0f, fold))
    }
}
