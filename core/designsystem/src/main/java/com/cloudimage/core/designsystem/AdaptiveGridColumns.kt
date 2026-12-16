package com.cloudimage.core.designsystem

import androidx.compose.ui.unit.Dp

/**
 * UI-audit R14: the one grid-density rule every grid follows.
 *
 * The user's grid-column setting (Settings, 1–4, default 2) was honored by
 * the browse, search and library grids but ignored by the section and
 * album home pages — and every grid kept the phone's column count on a
 * tablet or foldable, leaving a 360 dp cell stretched to 800+ dp.
 *
 * One rule fixes both. The setting is the exact column count **at the
 * 360 dp-wide reference phone**: the cell a phone shows is what a wider
 * window keeps adding, so the card never changes shape — it just gets
 * company. [widthDp] is the grid's available width; the count is
 *
 *     columns = max(setting, min(fit, MAX_COLUMNS))
 *
 * where `fit` is how many reference cells (plus the 12 dp gap between
 * them) squeeze into the wider window. The setting stays the floor, the
 * cap keeps a 4-column setting from becoming a filmstrip on a desktop
 * display, and a narrow window can never drop below what the user chose.
 */
object AdaptiveGridColumns {
    /** The width the user's setting is exact at: a 360 dp phone (v1.3's modelled device). */
    const val REFERENCE_WIDTH_DP = 360

    /** The grid's horizontal content padding — 16 dp a side, every grid in the app. */
    const val HORIZONTAL_PADDING_DP = 32

    /** The gap between columns — 12 dp, every grid in the app. */
    const val SPACING_DP = 12

    /** The widest any setting may grow to on large windows. */
    const val MAX_COLUMNS = 8

    /** The cell width the setting means at the reference phone, in dp. */
    fun referenceCellDp(setting: Int): Float {
        val bounded = setting.coerceIn(minimumValue = 1, maximumValue = 4)
        return (REFERENCE_WIDTH_DP - HORIZONTAL_PADDING_DP - (bounded - 1) * SPACING_DP) / bounded.toFloat()
    }

    /**
     * The column count for a grid [widthDp] wide at the user's [setting].
     * Pure and total — the unit test pins the table, and the screens call
     * it once at their root with the real window width.
     */
    fun columnsFor(
        widthDp: Float,
        setting: Int,
    ): Int {
        val bounded = setting.coerceIn(minimumValue = 1, maximumValue = 4)
        if (widthDp <= REFERENCE_WIDTH_DP) return bounded
        val cell = referenceCellDp(bounded)
        val fitted = ((widthDp - HORIZONTAL_PADDING_DP + SPACING_DP) / (cell + SPACING_DP)).toInt()
        return bounded.coerceAtLeast(fitted.coerceAtMost(MAX_COLUMNS))
    }

    /** The column count for a grid [widthDp] wide at the user's [setting]. */
    fun columnsFor(
        widthDp: Dp,
        setting: Int,
    ): Int = columnsFor(widthDp.value, setting)
}
