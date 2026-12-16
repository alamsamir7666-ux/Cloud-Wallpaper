package com.cloudimage.core.search

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * UI-audit R16: the aspect tier — the "results match the shape of the
 * screen" filter. The table mirrors [SearchSizeVariantsTest]'s size-tier
 * coverage: every tier against known ratios, the boundary ratios, and
 * the honesty rule (unknown never passes a real tier).
 */
class SearchAspectTest {
    @Test
    fun anyPassesEverything() {
        assertTrue(SearchAspect.ANY.matches(null))
        assertTrue(SearchAspect.ANY.matches(0.25f))
        assertTrue(SearchAspect.ANY.matches(1.0f))
        assertTrue(SearchAspect.ANY.matches(5.0f))
    }

    @Test
    fun portraitAcceptsTallerThanWide() {
        assertTrue(SearchAspect.PORTRAIT.matches(0.5f))
        assertTrue(SearchAspect.PORTRAIT.matches(0.5625f)) // 9:16
        assertTrue(SearchAspect.PORTRAIT.matches(0.75f))
        assertFalse(SearchAspect.PORTRAIT.matches(1.0f))
        assertFalse(SearchAspect.PORTRAIT.matches(1.78f)) // 16:9
    }

    @Test
    fun squareAcceptsExactlyOne() {
        assertTrue(SearchAspect.SQUARE.matches(1.0f))
        assertFalse(SearchAspect.SQUARE.matches(0.999f))
        assertFalse(SearchAspect.SQUARE.matches(1.001f))
    }

    @Test
    fun landscapeAcceptsWiderThanTall() {
        assertTrue(SearchAspect.LANDSCAPE.matches(1.001f))
        assertTrue(SearchAspect.LANDSCAPE.matches(1.78f)) // 16:9
        assertTrue(SearchAspect.LANDSCAPE.matches(2.4f))
        assertFalse(SearchAspect.LANDSCAPE.matches(1.0f))
        assertFalse(SearchAspect.LANDSCAPE.matches(0.5625f))
    }

    @Test
    fun unknownRatioNeverPassesARealTier() {
        // The same honesty rule as the size tiers: a ratio the engine
        // could not verify is filtered, not guessed at.
        assertFalse(SearchAspect.PORTRAIT.matches(null))
        assertFalse(SearchAspect.SQUARE.matches(null))
        assertFalse(SearchAspect.LANDSCAPE.matches(null))
    }

    @Test
    fun zeroOrNegativeRatioNeverPasses() {
        assertFalse(SearchAspect.PORTRAIT.matches(0f))
        assertFalse(SearchAspect.SQUARE.matches(-1f))
        assertFalse(SearchAspect.LANDSCAPE.matches(0f))
    }

    @Test
    fun aspectRidesTheFiltersDataClass() {
        // The filters carry the aspect beside the size — the R16 wire the
        // engines read.
        val filters = GlobalSearchFilters(aspect = SearchAspect.PORTRAIT)
        assertTrue(filters.aspect.matches(0.75f))
        assertFalse(filters.aspect.matches(2.0f))
    }
}
