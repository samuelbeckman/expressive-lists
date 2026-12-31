package com.expressivelists

import org.junit.Assert.*
import org.junit.Test

class AdaptiveLayoutTest {
    @Test fun compactWindowsKeepOnePaneEvenAtLargeFontSizes() {
        for (fontScale in listOf(1f, 1.3f, 2f)) {
            val layout = AdaptiveLayout(440f, fontScale)
            assertEquals(1, layout.overviewColumns)
            assertFalse(layout.split)
            assertFalse(layout.settings)
        }
    }

    @Test fun overviewAndSplitHaveIndependentBreakpoints() {
        assertEquals(1, AdaptiveLayout(583f, 1f).overviewColumns)
        assertEquals(2, AdaptiveLayout(584f, 1f).overviewColumns)
        assertFalse(AdaptiveLayout(606f, 1f).split)
        assertTrue(AdaptiveLayout(607f, 1f).split)
    }

    @Test fun panesRespectBothMinimumWidthsAndTargetProportions() {
        val fold = AdaptiveLayout(607f, 1f)
        assertEquals(222f, fold.sidebar, .01f)
        assertEquals(360f, fold.width - AdaptiveLayout.PaneGap - fold.sidebar, .01f)
        val tablet = AdaptiveLayout(1000f, 1f)
        assertEquals(975f * .35f, tablet.sidebar, .01f)
        assertTrue(tablet.settings)
    }

    @Test fun managementUsesDetailWidthAndReservesRoomForLargeText() {
        assertEquals(1, AdaptiveLayout(585f, 1f).syncManagementColumns)
        assertEquals(2, AdaptiveLayout(586f, 1f).syncManagementColumns)
        assertEquals(1, AdaptiveLayout(690f, 1.5f).syncManagementColumns)
        assertEquals(2, AdaptiveLayout(750f, 1.5f).syncManagementColumns)
    }

    @Test fun largerTypeNeedsMoreAvailableWidthBeforeEnablingExtraPanes() {
        assertTrue(AdaptiveLayout(680f, 1f).split)
        assertFalse(AdaptiveLayout(680f, 1.5f).split)
        assertEquals(1, AdaptiveLayout(680f, 2f).overviewColumns)
        assertTrue(AdaptiveLayout(880f, 2f).split)
    }
}
