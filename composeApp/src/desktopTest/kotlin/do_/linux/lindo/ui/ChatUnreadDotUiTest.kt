package do_.linux.lindo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import do_.linux.lindo.core.model.UserNotificationItem
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ChatUnreadDotUiTest {
    @Test
    fun groupedNotificationShowsOneDotUntilTheRowIsRead() = runDesktopComposeUiTest(width = 640, height = 280) {
        val row = mutableStateOf(UserNotificationItem(42, 2, false, "1m", title = "分组回复", count = 6))
        val palette = buildLinDoPalette(isDark = true)
        setContent {
            CompositionLocalProvider(LocalPalette provides palette) {
                LinDoNotificationRow(item = row.value, onClick = { row.value = row.value.copy(read = true) })
            }
        }
        onNodeWithTag("message_unread_dot", useUnmergedTree = true).assertIsDisplayed()
        onNodeWithText("分组回复").performClick()
        onNodeWithTag("message_unread_dot", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun lastTabShowsEntireUnreadDot() =
        checkChatTab(LinDoVisualStyle.STANDARD, width = 616, fontScale = 1f, initialCount = 12, expectedState = "12 条未读")

    @Test
    fun lastTabShowsEntireUnreadDotAfterScrollingWithLargeText() =
        checkChatTab(LinDoVisualStyle.LIGHTWEIGHT, width = 320, fontScale = 1.4f, initialCount = 128, expectedState = "99+ 条未读")

    private fun checkChatTab(
        style: LinDoVisualStyle,
        width: Int,
        fontScale: Float,
        initialCount: Int,
        expectedState: String
    ) =
        runDesktopComposeUiTest(width = width, height = 112) {
            val unreadCount = mutableStateOf(initialCount)
            val palette = buildLinDoPalette(isDark = true, visualStyle = style)
            setContent {
                CompositionLocalProvider(LocalPalette provides palette, LocalDensity provides Density(2f, fontScale)) {
                    Box(Modifier.fillMaxSize().background(palette.canvas).padding(horizontal = 14.dp)) {
                        LinDoSectionTabs(
                            labels = listOf("通知", "私信", "聊天"),
                            selectedIndex = 0,
                            unreadCounts = listOf(2, 1, unreadCount.value)
                        ) { if (it == 2) unreadCount.value = 0 }
                    }
                }
            }
            onNodeWithContentDescription("有未读通知", useUnmergedTree = true)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "2 条未读"))
            onNodeWithContentDescription("有未读私信", useUnmergedTree = true)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "1 条未读"))
            onNodeWithText("聊天").performScrollTo()
            captureVerificationScreenshot("chat-unread-${style.key}")
            val badge = onNodeWithContentDescription("有未读聊天", useUnmergedTree = true)
            badge.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, expectedState))
            val bounds = badge.fetchSemanticsNode().boundsInRoot
            // Check the rendered row, verifying the rounded count badge renders red pixels without right-edge clipping.
            val pixels = runOnUiThread { captureToImage().toPixelMap() }
            val y = bounds.center.y.roundToInt()
            val redXs = (0 until pixels.width).filter { x ->
                val color = pixels[x, y]
                color.red - color.green > 0.35f && color.red - color.blue > 0.35f
            }
            assertTrue(redXs.size >= 24, "Expected rounded count pill width >= 24px at 2x density, got ${redXs.size}")
            assertTrue(redXs.last() < pixels.width - 4, "Count badge must not be clipped at right viewport edge")
            val label = onNodeWithText("聊天", useUnmergedTree = true)
            val before = label.fetchSemanticsNode().positionInRoot
            onNodeWithText("聊天").performClick()
            badge.assertDoesNotExist()
            assertEquals(before, label.fetchSemanticsNode().positionInRoot)
        }
}
