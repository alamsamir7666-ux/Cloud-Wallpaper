package com.cloudimage.core.designsystem

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * UI-audit R14: the adaptive-column table pinned by test — the setting is
 * exact at the 360 dp phone, a wider window keeps adding reference cells,
 * and nothing ever falls below the setting or grows past the cap.
 */
class AdaptiveGridColumnsTest {
    @Test
    fun `the setting is exact at and below the reference phone`() {
        // 320 dp (narrow phones) through 360 dp (the reference): the user's
        // setting is the count, never reduced.
        assertEquals(1, AdaptiveGridColumns.columnsFor(widthDp = 320f, setting = 1))
        assertEquals(2, AdaptiveGridColumns.columnsFor(widthDp = 360f, setting = 2))
        assertEquals(3, AdaptiveGridColumns.columnsFor(widthDp = 340f, setting = 3))
        assertEquals(4, AdaptiveGridColumns.columnsFor(widthDp = 320f, setting = 4))
    }

    @Test
    fun `a wider window adds reference cells`() {
        // 640 dp landscape: a 2-setting keeps its 158 dp cells and gains a
        // third column; the tablet widths grow every setting.
        assertEquals(3, AdaptiveGridColumns.columnsFor(widthDp = 640f, setting = 2))
        assertEquals(4, AdaptiveGridColumns.columnsFor(widthDp = 800f, setting = 2))
        assertEquals(5, AdaptiveGridColumns.columnsFor(widthDp = 640f, setting = 3))
        assertEquals(8, AdaptiveGridColumns.columnsFor(widthDp = 800f, setting = 4))
    }

    @Test
    fun `the cap holds on desktop-width windows`() {
        assertEquals(7, AdaptiveGridColumns.columnsFor(widthDp = 1280f, setting = 2))
        assertEquals(8, AdaptiveGridColumns.columnsFor(widthDp = 2560f, setting = 4))
    }

    @Test
    fun `an out-of-range setting degrades to the storable bounds`() {
        // DataStore clamps to 1..4 on write; the rule clamps again on read
        // so a stale value from an older install cannot produce zero
        // columns (a crash) or a negative width.
        assertEquals(1, AdaptiveGridColumns.columnsFor(widthDp = 360f, setting = 0))
        assertEquals(4, AdaptiveGridColumns.columnsFor(widthDp = 360f, setting = 99))
        // Clamped to 4 first, so the stale 99 reads as the 4-setting's
        // 73 dp cell — never a 360/99 sliver.
        assertEquals(73f, AdaptiveGridColumns.referenceCellDp(setting = 99), 0.001f)
    }

    @Test
    fun `the reference cell is the phone cell`() {
        // setting 2 at 360 dp: (360 - 32 - 12) / 2 = 158 dp — the cell every
        // wider window keeps adding.
        assertEquals(158f, AdaptiveGridColumns.referenceCellDp(setting = 2), 0.001f)
        assertEquals(328f, AdaptiveGridColumns.referenceCellDp(setting = 1), 0.001f)
        assertEquals(101.333f, AdaptiveGridColumns.referenceCellDp(setting = 3), 0.001f)
        assertEquals(73f, AdaptiveGridColumns.referenceCellDp(setting = 4), 0.001f)
    }
}
