package do_.linux.lindo.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class FloatingRefreshButtonUiTest {

    @AfterTest
    fun tearDown() {
        CommunityCustomization.onPersist = null
        CommunityCustomization.restore(showMotto = false, keepTopics = false, order = null)
    }

    @Test
    fun floatingRefreshButtonTapsToRefreshAndSnapsLeftAfterDrag() =
        runDesktopComposeUiTest(width = 480, height = 800) {
            var refreshClicks by mutableIntStateOf(0)
            var onRight by mutableStateOf(true)
            var yRatio by mutableFloatStateOf(0.82f)

            setContent {
                val palette = buildLinDoPalette(isDark = true, visualStyle = LinDoVisualStyle.STANDARD)
                CompositionLocalProvider(
                    LocalPalette provides palette,
                    LocalLinDoAnimations provides false
                ) {
                    Box(Modifier.fillMaxSize()) {
                        LinDoFloatingRefreshButton(
                            containerWidth = 480.dp,
                            containerHeight = 800.dp,
                            leftInset = 16.dp,
                            rightInset = 16.dp,
                            topInset = 64.dp,
                            bottomInset = 80.dp,
                            onRight = onRight,
                            yRatio = yRatio,
                            isRefreshing = false,
                            targetLabel = "刷新首页列表",
                            onRefresh = { refreshClicks++ },
                            onPositionChange = { nextRight, nextRatio ->
                                onRight = nextRight
                                yRatio = nextRatio
                            }
                        )
                    }
                }
            }

            onNodeWithTag("floating_refresh_btn").assertIsDisplayed()
            onNodeWithTag("floating_refresh_btn").performClick()
            waitForIdle()
            assertEquals(1, refreshClicks)
            assertTrue(onRight)

            // Drag toward left edge and release: must snap to left edge without firing another click
            onNodeWithTag("floating_refresh_btn").performTouchInput {
                down(center)
                moveBy(Offset(-320f, -200f))
                up()
            }
            waitForIdle()
            assertFalse(onRight, "Dragging across the midpoint should snap the floating refresh button to left edge")
            assertTrue(yRatio < 0.75f, "Dragging upward should persist a higher vertical ratio, got $yRatio")
        }

    @Test
    fun floatingRefreshButtonSurvivesMidDragContainerResizeAndKeepsTapWorking() =
        runDesktopComposeUiTest(width = 760, height = 800) {
            var refreshClicks by mutableIntStateOf(0)
            var onRight by mutableStateOf(true)
            var yRatio by mutableFloatStateOf(0.82f)
            var containerWidth by mutableStateOf(480.dp)
            var bottomInset by mutableStateOf(80.dp)

            setContent {
                val palette = buildLinDoPalette(isDark = true, visualStyle = LinDoVisualStyle.STANDARD)
                CompositionLocalProvider(
                    LocalPalette provides palette,
                    LocalLinDoAnimations provides false
                ) {
                    Box(Modifier.fillMaxSize()) {
                        LinDoFloatingRefreshButton(
                            containerWidth = containerWidth,
                            containerHeight = 800.dp,
                            leftInset = 16.dp,
                            rightInset = 16.dp,
                            topInset = 64.dp,
                            bottomInset = bottomInset,
                            onRight = onRight,
                            yRatio = yRatio,
                            isRefreshing = false,
                            targetLabel = "刷新首页列表",
                            onRefresh = { refreshClicks++ },
                            onPositionChange = { nextRight, nextRatio ->
                                onRight = nextRight
                                yRatio = nextRatio
                            }
                        )
                    }
                }
            }

            // Start drag on right edge, then mutate containerWidth & bottomInset mid-drag (fold/rotate/dock change)
            onNodeWithTag("floating_refresh_btn").performTouchInput {
                down(center)
                moveBy(Offset(-120f, -60f))
            }
            waitForIdle()
            containerWidth = 760.dp
            bottomInset = 32.dp
            waitForIdle()

            // Continue dragging past the new midpoint and release: gesture must stay alive and snap cleanly
            onNodeWithTag("floating_refresh_btn").performTouchInput {
                moveBy(Offset(-260f, -80f))
                up()
            }
            waitForIdle()
            assertFalse(onRight, "Drag surviving mid-drag resize must still snap to left edge")

            // Tap immediately afterward: isDragging must NOT be stuck true
            onNodeWithTag("floating_refresh_btn").performClick()
            waitForIdle()
            assertEquals(1, refreshClicks, "Tap-to-refresh must remain responsive after mid-drag resize")
        }

    @Test
    fun customizationSettingTogglesFloatingRefreshButtonPreference() =
        runDesktopComposeUiTest(width = 480, height = 800) {
            CommunityCustomization.restore(showMotto = false, keepTopics = false, order = null)
            assertFalse(CommunityCustomization.preferences.floatingRefreshButton)

            setContent {
                val palette = buildLinDoPalette(isDark = false, visualStyle = LinDoVisualStyle.STANDARD)
                CompositionLocalProvider(LocalPalette provides palette) {
                    CustomizationSetting()
                }
            }

            onNodeWithText("佬友定制").performClick()
            waitForIdle()
            onNodeWithText("悬浮刷新按钮").assertIsDisplayed()
            onNodeWithText("悬浮刷新按钮").performClick()
            waitForIdle()

            assertTrue(CommunityCustomization.preferences.floatingRefreshButton)
        }
}
