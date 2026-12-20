package do_.linux.lindo.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
class JumpToFirstCommentUiTest {
    @Test
    fun floatingActionsShowSingleLineJumpPillOnMultiPostAndHideOnSinglePostAt360dp() =
        runDesktopComposeUiTest(width = 360, height = 740) {
            val palette = buildLinDoPalette(isDark = false)
            var showJump by mutableStateOf(true)
            var returnFloor by mutableStateOf<Int?>(null)
            var jumped = 0
            setContent {
                CompositionLocalProvider(
                    LocalPalette provides palette,
                    LocalLinDoAnimations provides false
                ) {
                    MaterialTheme(colorScheme = buildMaterialSchemeFromPalette(palette)) {
                        Box(Modifier.fillMaxSize()) {
                            TopicReaderFloatingBottomActions(
                                modifier = Modifier.align(Alignment.BottomEnd),
                                controlsBottom = 16.dp,
                                navigationPillHeight = 48.dp,
                                resumedFloorBanner = null,
                                replyReturnFloor = returnFloor,
                                showJumpToFirstComment = showJump,
                                canQuickEditMainPost = false,
                                isDetailInitialLoading = false,
                                loadingOpEdit = false,
                                isReplyLocked = false,
                                isTopicArchived = false,
                                readerAuthorized = true,
                                lotteryReplyLabel = null,
                                jumpControlsEnabled = true,
                                onFloatingActionsWidth = null,
                                onFloatingActionsHeight = {},
                                onBackToTopClick = {},
                                onReturnFloorClick = { returnFloor = null; showJump = true },
                                onJumpToFirstCommentClick = {
                                    jumped++
                                    showJump = false
                                    returnFloor = 1
                                },
                                onQuickEditMainPost = {},
                                onOpenTopicReply = {},
                                floorCounter = { mod ->
                                    TopicFloorCounterButton(
                                        enabled = true,
                                        fetchingJumpWindow = false,
                                        visibleFloorProvider = { if (showJump) 1 else 2 },
                                        totalFloorCount = 12,
                                        onClick = {},
                                        onQuickJumpFloor = {},
                                        onJumpToTop = {},
                                        onJumpToBottom = {},
                                        floatingGlassStyle = true,
                                        modifier = mod
                                    )
                                }
                            )
                        }
                    }
                }
            }
            waitForIdle()

            // Multi-post topic on #1 displays `↓ 直达评论` above the bottom 3-segment floor capsule without overlapping
            val pill = onNodeWithTag("jump_to_first_comment_pill")
            pill.assertIsDisplayed()
            onNodeWithText("↓ 直达评论").assertIsDisplayed()
            val pillBounds = pill.fetchSemanticsNode().boundsInRoot
            val firstFloorBounds = onNodeWithContentDescription("回到首楼顶部").fetchSemanticsNode().boundsInRoot
            val lastFloorBounds = onNodeWithContentDescription("直达末楼底部").fetchSemanticsNode().boundsInRoot
            assertTrue(pillBounds.height <= 40f, "Pill must stay single-line: ${pillBounds.height}")
            assertTrue(pillBounds.bottom <= firstFloorBounds.top + 2f, "Pill must sit above 首楼/末楼 row")
            assertTrue(pillBounds.bottom <= lastFloorBounds.top + 2f, "Pill must not overlap 末楼")

            // Clicking `↓ 直达评论` jumps to first reply and exposes `返回 1 楼`
            pill.performClick()
            waitForIdle()
            assertEquals(1, jumped)
            onNodeWithTag("jump_to_first_comment_pill").assertDoesNotExist()
            onNodeWithText("返回 1 楼").assertIsDisplayed()

            // Clicking `返回 1 楼` returns cleanly
            onNodeWithText("返回 1 楼").performClick()
            waitForIdle()
            onNodeWithTag("jump_to_first_comment_pill").assertIsDisplayed()

            // Single-post topic hides pill
            runOnIdle {
                showJump = false
                returnFloor = null
            }
            waitForIdle()
            onNodeWithTag("jump_to_first_comment_pill").assertDoesNotExist()
        }
}
