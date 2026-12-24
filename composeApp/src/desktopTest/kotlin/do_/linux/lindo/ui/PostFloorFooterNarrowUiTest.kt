package do_.linux.lindo.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import do_.linux.lindo.core.model.PostItemModel
import do_.linux.lindo.core.model.PostReactionItem
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class PostFloorFooterNarrowUiTest {

    private val sixReactions = listOf(
        PostReactionItem(id = "heart", emoji = "❤️", count = 42),
        PostReactionItem(id = "+1", emoji = "👍", count = 19),
        PostReactionItem(id = "laughing", emoji = "😆", count = 11),
        PostReactionItem(id = "open_mouth", emoji = "😮", count = 8),
        PostReactionItem(id = "clap", emoji = "👏", count = 6),
        PostReactionItem(id = "confetti_ball", emoji = "🎊", count = 3)
    )

    private val samplePost = PostItemModel(
        id = 2002,
        topicId = 100,
        postNumber = 2,
        userId = 2,
        username = "bob",
        displayName = "Bob",
        avatarTemplate = "/user_avatar/linux.do/bob/{size}/1.png",
        createdAtText = "10m",
        cookedHtml = "<p>测试窄屏楼层底栏</p>",
        likeCount = 42,
        replyCount = 128,
        reactions = sixReactions,
        canBoost = true
    )

    @Test
    fun narrow360dpWithSixReactionsAnd128RepliesKeepsReplyToggleUncroppedAndAllFourButtonsAccessible() =
        runDesktopComposeUiTest(width = 360, height = 640) {
            var dark by mutableStateOf(true)
            var style by mutableStateOf(LinDoVisualStyle.STANDARD)
            var expanded by mutableStateOf(false)
            val copyFeedbacks = mutableListOf<String>()

            setContent {
                val palette = buildLinDoPalette(isDark = dark, visualStyle = style)
                CompositionLocalProvider(
                    LocalPalette provides palette,
                    LocalLinDoAnimations provides false,
                    LocalInspectionMode provides true
                ) {
                    MaterialTheme(colorScheme = buildMaterialSchemeFromPalette(palette)) {
                        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                            PostFloorFooterBar(
                                post = samplePost,
                                localReactions = sixReactions,
                                myReactionId = "heart",
                                effectiveChildReplyCount = 128,
                                showInlineReplies = expanded,
                                onToggleInlineReplies = { expanded = !expanded },
                                isReactionBlocked = false,
                                isOwnPost = false,
                                isDeletedPost = false,
                                canComposeBoost = true,
                                canDeleteThisPost = false,
                                solutionBusy = false,
                                showReactionPopover = false,
                                onSetShowReactionPopover = {},
                                showBoostComposer = false,
                                onSetShowBoostComposer = {},
                                onDismissBoostEmojiPicker = {},
                                selectedQuote = null,
                                onClearSelectedQuote = {},
                                originalUrl = "https://linux.do/t/topic/100/2",
                                onToggleReaction = { _, _ -> },
                                onRequestLogin = {},
                                onOpenFlagDialog = {},
                                onReplyFloor = {},
                                onQuoteFloor = { _, _ -> },
                                onEditPost = {},
                                onDeletePost = {},
                                onCopyFeedback = { copyFeedbacks.add(it) }
                            )
                        }
                    }
                }
            }

            fun verifyAllNodesFit360Viewport() {
                waitForIdle()
                val toggleNode = onNodeWithTag("post_child_replies_toggle_2").assertIsDisplayed().fetchSemanticsNode()
                onNodeWithText("128 条回复").assertIsDisplayed()
                assertTrue(toggleNode.boundsInRoot.left >= 0f, "reply toggle left=${toggleNode.boundsInRoot.left}")
                assertTrue(toggleNode.boundsInRoot.width >= 64f, "reply toggle must not be clipped: width=${toggleNode.boundsInRoot.width}")

                for (tag in listOf("post_like_btn_2", "post_boost_btn_2", "post_copy_btn_2", "post_more_btn_2", "post_reply_btn_2")) {
                    val btn = onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode()
                    assertTrue(btn.boundsInRoot.width >= 44f && btn.boundsInRoot.height >= 44f, "$tag touch area=${btn.boundsInRoot}")
                    assertTrue(btn.boundsInRoot.right <= 360.5f, "$tag must stay inside 360dp viewport: ${btn.boundsInRoot}")
                    assertTrue(btn.boundsInRoot.left >= toggleNode.boundsInRoot.right - 1f, "$tag must not overlap reply toggle")
                }
            }

            // 1. Dark standard theme
            verifyAllNodesFit360Viewport()
            assertFalse(expanded)
            onNodeWithTag("post_child_replies_toggle_2").performClick()
            waitForIdle()
            assertTrue(expanded)

            // Quick copy menu: plain text & markdown
            onNodeWithTag("post_copy_btn_2").performClick()
            waitForIdle()
            onNodeWithTag("post_copy_menu_2").assertIsDisplayed()
            onNodeWithTag("post_copy_plain_2").performClick()
            waitForIdle()
            assertTrue(copyFeedbacks.contains("已复制本楼纯文本"))

            onNodeWithTag("post_copy_btn_2").performClick()
            waitForIdle()
            onNodeWithTag("post_copy_markdown_2").performClick()
            waitForIdle()
            assertTrue(copyFeedbacks.contains("已复制本楼 Markdown"))

            // 2. Light standard theme
            runOnIdle { dark = false }
            verifyAllNodesFit360Viewport()

            // 3. Lightweight theme
            runOnIdle {
                dark = true
                style = LinDoVisualStyle.LIGHTWEIGHT
            }
            verifyAllNodesFit360Viewport()
        }
}
