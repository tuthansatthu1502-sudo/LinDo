package do_.linux.lindo

import androidx.compose.runtime.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import do_.linux.lindo.core.site.LinuxDoEmojiCatalog
import do_.linux.lindo.ui.PostInlineBoostComposerPanel
import do_.linux.lindo.ui.PostReactionPicker
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PostEmojiPickerTest {
    @get:Rule val ui = createComposeRule()

    @Before fun loadCatalog() {
        LinuxDoEmojiCatalog.resetEnabledReactionsForTesting()
        val image = "http://127.0.0.1:9/emoji.png"
        LinuxDoEmojiCatalog.registerDynamicServerEmojis(mapOf(
            "custom" to listOf("lark_016" to image, "lark_068" to image, "bili_057" to image)
        ))
    }

    @After fun tearDownCatalog() {
        LinuxDoEmojiCatalog.resetEnabledReactionsForTesting()
    }

    @Test fun reactionPickerOnlyExposesEnabledReactionsNotPostOnlySiteEmojis() {
        var selected: String? = null
        ui.setContent { PostReactionPicker(null, {}) { shortcode, _ -> selected = shortcode } }
        ui.onNodeWithText("更多表情").assertDoesNotExist()
        ui.onNodeWithText("飞书").assertDoesNotExist()
        ui.onNodeWithContentDescription(":lark_016:").assertDoesNotExist()
        ui.onNodeWithContentDescription(":lark_068:").assertDoesNotExist()
        ui.onNodeWithContentDescription("赞").performClick()
        ui.runOnIdle { assertEquals("+1", selected) }

        ui.runOnIdle {
            LinuxDoEmojiCatalog.updateEnabledReactions("clap|hugs", reactionForLike = "heart")
        }
        ui.onNodeWithText("👏").performClick()
        ui.runOnIdle { assertEquals("clap", selected) }
    }

    @Test fun boostSearchInsertsBrandEmojiAndWaitsForSend() {
        var sent: String? = null
        ui.setContent {
            var text by remember { mutableStateOf("") }
            var open by remember { mutableStateOf(false) }
            var group by remember { mutableStateOf("official_reactions") }
            PostInlineBoostComposerPanel(
                postId = 12, visible = true, boostInputText = text, onBoostInputChange = { text = it },
                showBoostEmojiPicker = open, onToggleEmojiPicker = { open = !open },
                selectedBoostEmojiGroupKey = group, onSelectEmojiGroupKey = { group = it },
                isSubmittingBoost = false, floorActionError = null,
                onOpenWebUrl = {}, onClose = {}, onSubmitBoost = { sent = it }, onAppendEmoji = { text += it }
            )
        }
        ui.onNodeWithContentDescription("选择表情").performClick()
        ui.onNodeWithText("飞书").performClick()
        ui.onNodeWithContentDescription("搜索站内表情").performTextInput("bilibili")
        ui.onNodeWithContentDescription(":bili_057:").performClick()
        ui.onNodeWithText(":bili_057:").assertExists()
        ui.runOnIdle { assertEquals(null, sent) }
        ui.onNodeWithContentDescription("发送短评").performClick()
        ui.runOnIdle { assertEquals(":bili_057:", sent) }
    }
}
