package do_.linux.lindo.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runDesktopComposeUiTest
import do_.linux.lindo.core.copy.LinDoReaderCopy
import do_.linux.lindo.core.model.PostItemModel
import do_.linux.lindo.core.model.PostReactionItem
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class RefreshAndSelfLikeGuardUiTest {

    @Test
    fun refreshActionIconShowsBriefCheckmarkAfterSuccessAndSkipsOnFailure() =
        runDesktopComposeUiTest(width = 480, height = 320) {
            var refreshing by mutableStateOf(false)
            var failed by mutableStateOf(false)
            var resetKey by mutableStateOf(1)

            setContent {
                val palette = buildLinDoPalette(isDark = false, visualStyle = LinDoVisualStyle.STANDARD)
                CompositionLocalProvider(
                    LocalPalette provides palette,
                    LocalLinDoAnimations provides false
                ) {
                    LinDoRefreshActionIcon(
                        isRefreshing = refreshing,
                        failed = failed,
                        resetKey = resetKey,
                        doneDurationMs = 500L,
                        contentDescription = "刷新",
                        modifier = Modifier.testTag("test_refresh_icon")
                    )
                }
            }

            fun assertState(expected: String) {
                onNodeWithTag("test_refresh_icon").assert(
                    SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, expected)
                )
            }

            assertState("idle")

            // 1. Successful refresh -> refreshing -> done -> idle
            refreshing = true
            waitForIdle()
            assertState("refreshing")

            refreshing = false
            waitForIdle()
            assertState("done")

            mainClock.advanceTimeBy(600L)
            waitForIdle()
            assertState("idle")

            // 2. Failed refresh -> refreshing -> idle (no checkmark)
            refreshing = true
            failed = false
            waitForIdle()
            assertState("refreshing")

            failed = true
            refreshing = false
            waitForIdle()
            assertState("idle")

            // 3. Reset key clears an active done state immediately
            failed = false
            refreshing = true
            waitForIdle()
            refreshing = false
            waitForIdle()
            assertState("done")

            resetKey = 2
            waitForIdle()
            assertState("idle")
        }

    @Test
    fun ownPostAndOwnChildReplyDisableLikeAndReactionChipsWhileOtherPostStaysEnabled() =
        runDesktopComposeUiTest(width = 760, height = 820) {
            val ownFloor = PostItemModel(
                id = 301,
                postNumber = 1,
                userId = 100,
                username = "alice",
                displayName = "Alice",
                yours = true,
                cookedHtml = "<p>我发布的帖子</p>",
                likeCount = 3,
                reactions = listOf(PostReactionItem(id = "heart", emoji = "❤️", count = 3))
            )
            val otherFloor = PostItemModel(
                id = 302,
                postNumber = 2,
                userId = 200,
                username = "bob",
                displayName = "Bob",
                yours = false,
                canLike = true,
                cookedHtml = "<p>佬友的回复</p>",
                replyCount = 1,
                likeCount = 1,
                reactions = listOf(PostReactionItem(id = "heart", emoji = "❤️", count = 1))
            )
            val ownChildReply = PostItemModel(
                id = 303,
                postNumber = 3,
                userId = 100,
                username = "alice",
                displayName = "Alice",
                yours = true,
                replyToPostNumber = 2,
                cookedHtml = "<p>我自己的子回复</p>",
                likeCount = 0
            )

            setContent {
                val palette = buildLinDoPalette(isDark = false, visualStyle = LinDoVisualStyle.STANDARD)
                CompositionLocalProvider(
                    LocalPalette provides palette,
                    LocalLinDoAnimations provides false,
                    LocalCurrentAccountUsername provides "alice"
                ) {
                    androidx.compose.foundation.layout.Column {
                        CommunityPostFloor(
                            post = ownFloor,
                            opUsername = "alice",
                            fontScale = 1.0f,
                            enableAnimations = false,
                            onInspectBadge = {},
                            onInspectUser = {},
                            onReplyFloor = {},
                            onQuoteFloor = { _, _ -> },
                            onRequestLogin = {}
                        )
                        CommunityPostFloor(
                            post = otherFloor,
                            childReplies = listOf(ownChildReply),
                            initiallyExpandInlineReplies = true,
                            includeRemoteReplies = false,
                            opUsername = "alice",
                            fontScale = 1.0f,
                            enableAnimations = false,
                            onInspectBadge = {},
                            onInspectUser = {},
                            onReplyFloor = {},
                            onQuoteFloor = { _, _ -> },
                            onRequestLogin = {}
                        )
                    }
                }
            }

            waitForIdle()

            // Own post floor heart & existing reaction chip are disabled upfront
            onNodeWithTag("post_like_btn_1").assertIsNotEnabled()
            onNodeWithTag("post_reaction_chip_1_heart").assertIsNotEnabled()
            onNodeWithText(LinDoReaderCopy.CANNOT_REACT_OWN_POST.text).assertDoesNotExist()

            // Other user's post floor heart & reaction chip stay enabled
            onNodeWithTag("post_like_btn_2").assertIsEnabled()
            onNodeWithTag("post_reaction_chip_2_heart").assertIsEnabled()

            // Own inline child reply heart is also disabled upfront
            onNodeWithTag("child_reply_like_btn_303").assertIsNotEnabled()
        }
}
