package do_.linux.lindo

import do_.linux.lindo.ui.CommunityCustomization
import do_.linux.lindo.ui.FLOATING_REFRESH_DEFAULT_Y_RATIO
import do_.linux.lindo.ui.clampFloatingRefreshYRatio
import do_.linux.lindo.ui.resolveFloatingRefreshPxPosition
import do_.linux.lindo.ui.snapFloatingRefreshDrag
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FloatingRefreshButtonTest {

    @AfterTest
    fun tearDown() {
        CommunityCustomization.onPersist = null
        CommunityCustomization.restore(showMotto = false, keepTopics = false, order = null)
    }

    @Test
    fun yRatioClampingAndSafeRestingCoordinatesWorkAcrossEdges() {
        assertEquals(FLOATING_REFRESH_DEFAULT_Y_RATIO, clampFloatingRefreshYRatio(Float.NaN))
        assertEquals(FLOATING_REFRESH_DEFAULT_Y_RATIO, clampFloatingRefreshYRatio(Float.POSITIVE_INFINITY))
        assertEquals(0.08f, clampFloatingRefreshYRatio(-0.3f))
        assertEquals(0.92f, clampFloatingRefreshYRatio(1.5f))
        assertEquals(0.45f, clampFloatingRefreshYRatio(0.45f))

        val rightPos = resolveFloatingRefreshPxPosition(
            containerWidthPx = 1080f,
            containerHeightPx = 2200f,
            buttonSizePx = 132f,
            onRight = true,
            yRatio = 0.82f,
            leftInsetPx = 48f,
            rightInsetPx = 48f,
            topInsetPx = 220f,
            bottomInsetPx = 280f
        )
        assertEquals(1080f - 48f - 132f, rightPos.x, 0.01f)
        assertTrue(rightPos.y in 220f..(2200f - 280f - 132f))

        val leftWidePos = resolveFloatingRefreshPxPosition(
            containerWidthPx = 1280f,
            containerHeightPx = 800f,
            buttonSizePx = 40f,
            onRight = false,
            yRatio = 0.30f,
            leftInsetPx = 86f,
            rightInsetPx = 16f,
            topInsetPx = 64f,
            bottomInsetPx = 68f
        )
        assertEquals(86f, leftWidePos.x, 0.01f)
    }

    @Test
    fun dragSnapChoosesNearestPlayableEdgeAndClampsVerticalRatio() {
        val leftSnap = snapFloatingRefreshDrag(
            x = 120f,
            y = 400f,
            containerWidthPx = 1280f,
            containerHeightPx = 800f,
            buttonSizePx = 40f,
            leftInsetPx = 86f,
            rightInsetPx = 16f,
            topInsetPx = 64f,
            bottomInsetPx = 68f
        )
        assertFalse(leftSnap.onRight)
        assertTrue(leftSnap.yRatio in 0.45f..0.60f)

        val rightSnap = snapFloatingRefreshDrag(
            x = 1100f,
            y = 1200f,
            containerWidthPx = 1280f,
            containerHeightPx = 800f,
            buttonSizePx = 40f,
            leftInsetPx = 86f,
            rightInsetPx = 16f,
            topInsetPx = 64f,
            bottomInsetPx = 68f
        )
        assertTrue(rightSnap.onRight)
        assertEquals(0.92f, rightSnap.yRatio, 0.001f)
    }

    @Test
    fun communityCustomizationDefaultsFloatingRefreshOffAndPersistsToggleAndPosition() {
        CommunityCustomization.restore(showMotto = false, keepTopics = false, order = null)
        assertFalse(CommunityCustomization.preferences.floatingRefreshButton)
        assertTrue(CommunityCustomization.preferences.floatingRefreshOnRight)
        assertEquals(FLOATING_REFRESH_DEFAULT_Y_RATIO, CommunityCustomization.preferences.floatingRefreshYRatio)

        var persistedFlag = false
        var persistedOnRight = true
        var persistedRatio = 0f
        CommunityCustomization.onPersist = { prefs ->
            persistedFlag = prefs.floatingRefreshButton
            persistedOnRight = prefs.floatingRefreshOnRight
            persistedRatio = prefs.floatingRefreshYRatio
        }
        CommunityCustomization.update(
            CommunityCustomization.preferences.copy(
                floatingRefreshButton = true,
                floatingRefreshOnRight = false,
                floatingRefreshYRatio = 0.35f
            )
        )
        assertTrue(persistedFlag)
        assertFalse(persistedOnRight)
        assertEquals(0.35f, persistedRatio, 0.001f)
    }
}
