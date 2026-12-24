package do_.linux.lindo.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import do_.linux.lindo.core.model.PostItemModel
import do_.linux.lindo.core.model.TopicDetailModel
import do_.linux.lindo.core.model.TopicSummary
import do_.linux.lindo.core.model.TopicUser
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class Issue45NestedReplyDedupUiTest {

    private fun makePost(
        id: Int,
        postNumber: Int,
        replyTo: Int? = null,
        replyCount: Int = 0,
        cookedHtml: String = "<p>Body $postNumber</p>"
    ) = PostItemModel(
        id = id,
        topicId = 9045,
        postNumber = postNumber,
        userId = postNumber,
        username = "user_$postNumber",
        displayName = "User $postNumber",
        avatarTemplate = "/user_avatar/linux.do/user_$postNumber/{size}/1.png",
        createdAtText = "1m",
        cookedHtml = cookedHtml,
        replyToPostNumber = replyTo,
        replyCount = replyCount,
        likeCount = 0,
        likedByMe = false
    )

    private val summary = TopicSummary(
        id = 9045,
        title = "Issue 45 Nested Reply Dedup",
        slug = "issue-45-dedup",
        postsCount = 4,
        highestPostNumber = 4,
        replyCount = 3,
        views = 100,
        likeCount = 2,
        categoryId = 4,
        categoryName = "开发调优",
        categoryColorHex = "2563EB",
        originalPoster = TopicUser(id = 1, username = "user_1", name = "User 1")
    )

    @Test
    fun expandingInlineRepliesHidesLeafReplyFromTopLevelStreamAndRendersFullMultilineText() =
        runDesktopComposeUiTest(width = 720, height = 900) {
            val prevPrefs = CommunityCustomization.preferences
            try {
                CommunityCustomization.update(
                    prevPrefs.copy(flatPostStreamLayout = false, expandFloorRepliesByDefault = false)
                )
                val sixLineHtml = (1..6).joinToString("") { "<p>第${it}行完整回复文本用于验证不再被三行截断</p>" }
                val posts = listOf(
                    makePost(4501, 1),
                    makePost(4502, 2, replyCount = 1),
                    makePost(4503, 3, replyTo = 2, replyCount = 0, cookedHtml = sixLineHtml),
                    makePost(4504, 4)
                )
                var detailState by mutableStateOf(
                    TopicDetailModel(
                        id = 9045,
                        title = summary.title,
                        categoryId = 4,
                        categoryName = "开发调优",
                        categoryColorHex = "2563EB",
                        postsCount = 4,
                        highestPostNumber = 4,
                        streamIds = posts.map { it.id },
                        posts = posts,
                        originalPosterUsername = "user_1"
                    )
                )

                setContent {
                    val palette = buildLinDoPalette(isDark = false, option = BrandThemeOption.OFFICIAL_GOLD)
                    CompositionLocalProvider(
                        LocalPalette provides palette,
                        LocalLinDoDarkTheme provides false,
                        LocalLinDoAnimations provides false,
                        LocalCurrentAccountUsername provides "jedilus"
                    ) {
                        MaterialTheme {
                            CommunityTopicReaderPane(
                                summary = summary,
                                detail = detailState,
                                isLoading = false,
                                enableAnimations = false,
                                showBackButton = false,
                                onBack = {},
                                onRefresh = {},
                                onDetailUpdated = { detailState = it },
                                onInspectBadge = {},
                                onInspectUser = {},
                                onRequestLogin = {},
                                pauseLiveUpdates = true
                            )
                        }
                    }
                }

                waitForIdle()
                // Collapsed: top-level #3 shown once, inline #3 absent.
                onNodeWithTag("post_floor_card_3").assertIsDisplayed()
                onAllNodesWithTag("inline_reply_item_4503").assertCountEquals(0)

                // Expand #2 inline replies.
                onNodeWithTag("post_child_replies_toggle_2").performClick()
                waitForIdle()

                // Inline #3 MUST be displayed and top-level #3 MUST disappear (no duplication).
                onNodeWithTag("inline_reply_item_4503").assertIsDisplayed()
                onAllNodesWithTag("post_floor_card_3").assertCountEquals(0)

                // Full multiline text must be visible (not truncated to 3 lines).
                val line6Nodes = onAllNodesWithTag("inline_reply_item_4503").fetchSemanticsNodes()
                assertTrue(line6Nodes.isNotEmpty())
                onNodeWithText("第6行完整回复文本", substring = true, useUnmergedTree = true).assertIsDisplayed()

                // Collapse #2 again -> #3 reappears in top-level stream.
                onNodeWithTag("post_child_replies_toggle_2").performClick()
                waitForIdle()
                onAllNodesWithTag("inline_reply_item_4503").assertCountEquals(0)
                onNodeWithTag("post_floor_card_3").assertIsDisplayed()
            } finally {
                CommunityCustomization.update(prevPrefs)
            }
        }
}
