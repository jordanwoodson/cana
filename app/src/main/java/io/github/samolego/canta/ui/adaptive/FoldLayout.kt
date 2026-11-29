package io.github.samolego.canta.ui.adaptive

/** How Cana arranges itself for the two physical modes of a book-style foldable. */
enum class FoldMode {
    /** One pane: the cover display, a regular phone, or a window too small to split. */
    FOLDED,

    /** Two panes side by side, split on the fold: the app list and whatever it opened. */
    UNFOLDED,
}

/** A fold or hinge crossing the app window, in window pixels. */
data class WindowFold(val left: Int, val right: Int, val vertical: Boolean)

/**
 * The arrangement for one window. In [FoldMode.UNFOLDED] the left pane spans `0 until leftPaneEnd`
 * and the right pane spans `rightPaneStart until window width`; the gap between them is the hinge.
 */
data class PaneLayout(val mode: FoldMode, val leftPaneEnd: Int = 0, val rightPaneStart: Int = 0) {
    val twoPane: Boolean get() = mode == FoldMode.UNFOLDED

    companion object {
        val Folded = PaneLayout(FoldMode.FOLDED)
    }
}

/**
 * Tuned for the Pixel 11 Pro Fold at Android's default display size (390 dpi):
 *
 * - Cover display, 1080 x 2342 px = 443 x 961 dp. One pane, the phone layout.
 * - Inner display, 2076 x 2152 px = 852 x 883 dp, folding down the middle at x = 1038 px. Two
 *   panes of 426 dp, each within 17 dp of the cover display's width, so every screen designed for
 *   the cover fits a half of the inner display unchanged.
 *
 * The rules are written in dp and fold geometry rather than a device check, so other display-size
 * settings, rotation and split-screen windows resolve to whichever mode actually fits.
 */
object FoldLayoutPolicy {
    /** Material's expanded width. The inner display is 852 dp wide, or 883 dp turned sideways. */
    const val UNFOLDED_MIN_WIDTH_DP = 840f

    /**
     * With a fold to split on, each half only has to fit a phone layout. This keeps the inner
     * display in two panes at larger display sizes, where its width drops below 840 dp.
     */
    const val FOLD_SPLIT_MIN_PANE_DP = 320f

    /** The cover display turned sideways is 961 x 443 dp: wide, but too short for two panes. */
    const val UNFOLDED_MIN_HEIGHT_DP = 480f

    fun resolve(widthPx: Int, heightPx: Int, density: Float, fold: WindowFold?): PaneLayout {
        if (widthPx <= 0 || heightPx <= 0 || density <= 0f) return PaneLayout.Folded
        if (heightPx / density < UNFOLDED_MIN_HEIGHT_DP) return PaneLayout.Folded
        val split = fold?.takeIf {
            it.vertical && it.left > 0 && it.right < widthPx && it.left <= it.right &&
                minOf(it.left, widthPx - it.right) / density >= FOLD_SPLIT_MIN_PANE_DP
        }
        return when {
            split != null -> PaneLayout(FoldMode.UNFOLDED, split.left, split.right)
            widthPx / density >= UNFOLDED_MIN_WIDTH_DP -> PaneLayout(FoldMode.UNFOLDED, widthPx / 2, widthPx / 2)
            else -> PaneLayout.Folded
        }
    }
}
