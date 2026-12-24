package do_.linux.lindo.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.swipeDown
import do_.linux.lindo.core.copy.LinDoReaderCopy
import do_.linux.lindo.core.model.PostItemModel
import do_.linux.lindo.core.model.TopicDetailModel
import do_.linux.lindo.core.model.TopicSummary
import do_.linux.lindo.core.model.TopicUser
import do_.linux.lindo.core.network.UserApiKeyAuthManager
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ImmersiveQuickToggleAndVerticalFloorNavUiTest {

    private var savedCustomization = CommunityCustomization.preferences
    private var savedOnPersist = CommunityCustomization.onPersist
    private var savedAndroidOverride: Boolean? = null

    @BeforeTest
    fun setUp() {
        savedCustomization = CommunityCustomization.preferences
        savedOnPersist = CommunityCustomization.onPersist
        savedAndroidOverride = isAndroidRuntimeOverrideForTest
        CommunityCustomization.onPersist = null
        CommunityCustomization.restore(showMotto = false, keepTopics = false, order = null)
        UserApiKeyAuthManager.uiEnableAnimations = false
        isAndroidRuntimeOverrideForTest = true
    }

    @AfterTest
    fun tearDown() {
        isAndroidRuntimeOverrideForTest = savedAndroidOverride
        CommunityCustomization.onPersist = null
        CommunityCustomization.update(savedCustomization)
        CommunityCustomization.onPersist = savedOnPersist
    }

    private fun sampleTopic(topicId: Int, count: Int = 12): Pair<TopicSummary, TopicDetailModel> {
        val op = TopicUser(1, "neo", "Neo")
        val summary = TopicSummary(
            id = topicId,
            title = "沉浸快捷入口与竖向楼层条测试",
            postsCount = count,
            replyCount = (count - 1).coerceAtLeast(0),
            originalPoster = op
        )
        val posts = (1..count).map { floor ->
            PostItemModel(
                id = topicId * 100 + floor,
                postNumber = floor,
                userId = if (floor == 1) 1 else 2,
                username = if (floor == 1) "neo" else "reader_$floor",
                cookedHtml = (1..3).joinToString("") { p ->
                    "<p>第 $floor 楼第 $p 段正文内容，用于验证竖向楼层跳转与沉浸模式切换。</p>"
                }
            )
        }
        val detail = TopicDetailModel(
            id = topicId,
            title = summary.title,
            categoryName = "开发调优",
            postsCount = count,
            highestPostNumber = count,
            posts = posts,
            streamIds = posts.map { it.id }
        )
        return summary to detail
    }

    @Test
    fun quickImmersiveReaderSharesCapsuleWithReplyAndToggleSwitchOnlyControlsBottomShortcut() =
        runDesktopComposeUiTest(width = 390, height = 840) {
            assertTrue(CommunityCustomization.preferences.quickImmersiveReader)
            val (summary, detail) = sampleTopic(8801, count = 8)
            val showSettings = mutableStateOf(false)

            setContent {
                val palette = buildLinDoPalette(isDark = true, visualStyle = LinDoVisualStyle.STANDARD)
                CompositionLocalProvider(
                    LocalPalette provides palette,
                    LocalLinDoAnimations provides false
                ) {
                    if (showSettings.value) {
                        Column { ReadingPreferencesSwitchesSection() }
                    } else {
                        CommunityTopicReaderPane(
                            summary = summary,
                            detail = detail,
                            isAuthorized = false,
                            isLoading = false,
                            enableAnimations = false,
                            showBackButton = true,
                            pauseLiveUpdates = true,
                            onBack = {},
                            onRefresh = {},
                            onDetailUpdated = {},
                            onInspectBadge = {},
                            onInspectUser = {},
                            onRequestLogin = {}
                        )
                    }
                }
            }

            waitForIdle()
            val capsule = onNodeWithTag("reader_bottom_action_capsule").fetchSemanticsNode().boundsInRoot
            val immersive = onNodeWithTag("reader_quick_immersive_btn").fetchSemanticsNode().boundsInRoot
            val reply = onNodeWithTag("reader_quick_reply_btn").fetchSemanticsNode().boundsInRoot
            assertEquals(48f, capsule.height, 1f, "Shared action capsule should be 48dp tall")
            assertTrue(immersive.right <= reply.left + 1f, "Quick immersive icon must sit left of reply icon")
            assertTrue(immersive.left >= capsule.left - 0.5f && reply.right <= capsule.right + 0.5f)

            // Enter immersive mode from shared capsule, then exit from bottom-right button
            onNodeWithTag("reader_quick_immersive_btn").performClick()
            waitForIdle()
            onNodeWithTag("immersive_reader_active_bar").assertExists()
            onNodeWithContentDescription("退出沉浸阅读").assertIsDisplayed()

            onNodeWithTag("reader_quick_immersive_btn").performClick()
            waitForIdle()
            onAllNodesWithTag("immersive_reader_active_bar").assertCountEquals(0)
            onNodeWithTag("reader_quick_reply_btn").assertIsDisplayed()

            // Turn OFF "快捷沉浸阅读" in ReadingPreferencesSwitchesSection
            showSettings.value = true
            waitForIdle()
            onNodeWithText("快捷沉浸阅读").performClick()
            waitForIdle()
            assertFalse(CommunityCustomization.preferences.quickImmersiveReader)

            // Return to reader: bottom shortcut is hidden, More menu entry remains
            showSettings.value = false
            waitForIdle()
            onAllNodesWithTag("reader_quick_immersive_btn").assertCountEquals(0)
            onNodeWithTag("reader_quick_reply_btn").assertIsDisplayed()

            onNodeWithContentDescription(LinDoReaderCopy.MORE_ACTIONS_DESC.text).performClick()
            waitForIdle()
            onNodeWithTag("immersive_reader_trigger").assertExists()
        }

    @Test
    fun defaultImmersiveReaderStartsTopicsInImmersiveModeAndAllowsManualExit() =
        runDesktopComposeUiTest(width = 390, height = 840) {
            assertFalse(CommunityCustomization.preferences.defaultImmersiveReader)
            val (summary, detail) = sampleTopic(8802, count = 6)
            val showSettings = mutableStateOf(true)

            setContent {
                val palette = buildLinDoPalette(isDark = true, visualStyle = LinDoVisualStyle.STANDARD)
                CompositionLocalProvider(
                    LocalPalette provides palette,
                    LocalLinDoAnimations provides false
                ) {
                    if (showSettings.value) {
                        Column { ReadingPreferencesSwitchesSection() }
                    } else {
                        val activeSummary = remember { summary }
                        CommunityTopicReaderPane(
                            summary = activeSummary,
                            detail = detail,
                            isAuthorized = false,
                            isLoading = false,
                            enableAnimations = false,
                            showBackButton = true,
                            pauseLiveUpdates = true,
                            onBack = {},
                            onRefresh = {},
                            onDetailUpdated = {},
                            onInspectBadge = {},
                            onInspectUser = {},
                            onRequestLogin = {}
                        )
                    }
                }
            }

            waitForIdle()
            onNodeWithText("默认沉浸阅读").performClick()
            waitForIdle()
            assertTrue(CommunityCustomization.preferences.defaultImmersiveReader)

            // Open topic -> immediately starts in Immersive Reader Mode
            showSettings.value = false
            waitForIdle()
            onNodeWithTag("immersive_reader_active_bar").assertExists()

            // Manual exit still works cleanly
            onNodeWithTag("reader_quick_immersive_btn").performClick()
            waitForIdle()
            onAllNodesWithTag("immersive_reader_active_bar").assertCountEquals(0)
        }

    @Test
    fun androidFloorCounterOpensRightSideVerticalGlassRailWithStackedInputAndDragJump() =
        runDesktopComposeUiTest(width = 390, height = 840) {
            val (summary, detail) = sampleTopic(8803, count = 12)

            setContent {
                val palette = buildLinDoPalette(isDark = true, visualStyle = LinDoVisualStyle.STANDARD)
                CompositionLocalProvider(
                    LocalPalette provides palette,
                    LocalLinDoAnimations provides false
                ) {
                    CommunityTopicReaderPane(
                        summary = summary,
                        detail = detail,
                        isAuthorized = false,
                        isLoading = false,
                        enableAnimations = false,
                        showBackButton = true,
                        pauseLiveUpdates = true,
                        onBack = {},
                        onRefresh = {},
                        onDetailUpdated = {},
                        onInspectBadge = {},
                        onInspectUser = {},
                        onRequestLogin = {}
                    )
                }
            }

            waitForIdle()
            onNodeWithTag("reader_floor_counter_center").performClick()
            waitForIdle()

            val capsule = onNodeWithTag("reader_bottom_action_capsule").fetchSemanticsNode().boundsInRoot
            val rail = onNodeWithTag("vertical_floor_nav_rail").fetchSemanticsNode().boundsInRoot
            val inputBounds = onNodeWithTag("vertical_floor_nav_input").fetchSemanticsNode().boundsInRoot
            val totalBounds = onNodeWithTag("vertical_floor_nav_total").fetchSemanticsNode().boundsInRoot

            assertEquals(378f, rail.right, 1.5f, "Vertical floor rail must dock on right margin (390 - 12 = 378)")
            assertTrue(rail.width in 56f..64f, "Vertical floor rail must stay slim and readable, got ${rail.width}")
            assertTrue(inputBounds.height >= 30f, "Floor edit input must be comfortably sized, got ${inputBounds.height}")
            assertTrue(rail.bottom <= capsule.top + 1f, "Vertical floor rail must sit above bottom action capsule")
            assertTrue(inputBounds.bottom < totalBounds.top, "Current floor input must sit strictly above total floors")
            assertEquals(0, onAllNodesWithText("末楼").fetchSemanticsNodes().size, "Bottom sheet must not open on Android floating UI")

            // Vertical drag on scrubber track jumps down toward later floors
            onNodeWithTag("vertical_floor_nav_track").performTouchInput { swipeDown() }
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) {
                runCatching {
                    onAllNodesWithText("第 12 楼第 1 段正文内容", substring = true).fetchSemanticsNodes().isNotEmpty()
                }.getOrDefault(false)
            }

            // Re-open rail (or use open rail), type "5" and tap "前往" -> jumps to floor #5 and dismisses rail
            if (onAllNodesWithTag("vertical_floor_nav_rail").fetchSemanticsNodes().isEmpty()) {
                onNodeWithTag("reader_floor_counter_center").performClick()
                waitForIdle()
            }
            onNodeWithTag("vertical_floor_nav_input").performTextReplacement("5")
            waitForIdle()
            val goBtnBounds = onNodeWithTag("vertical_floor_nav_go_btn").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val goTextBounds = onNodeWithText("前往", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertTrue(goBtnBounds.height >= 26f, "Go pill height must be >= 26dp, got ${goBtnBounds.height}")
            assertTrue(
                kotlin.math.abs(goTextBounds.center.x - goBtnBounds.center.x) <= 2f,
                "前往 label must be horizontally centered (text=${goTextBounds.center.x}, btn=${goBtnBounds.center.x})"
            )
            assertTrue(
                kotlin.math.abs(goTextBounds.center.y - goBtnBounds.center.y) <= 2f,
                "前往 label must be vertically centered (text=${goTextBounds.center.y}, btn=${goBtnBounds.center.y})"
            )
            onNodeWithTag("vertical_floor_nav_go_btn").performClick()
            waitForIdle()

            onAllNodesWithTag("vertical_floor_nav_rail").assertCountEquals(0)
            waitUntil(timeoutMillis = 5_000L) {
                runCatching {
                    onAllNodesWithText("第 5 楼第 1 段正文内容", substring = true).fetchSemanticsNodes().isNotEmpty()
                }.getOrDefault(false)
            }

            // Re-open rail and tap backdrop to dismiss
            onNodeWithTag("reader_floor_counter_center").performClick()
            waitForIdle()
            onNodeWithTag("vertical_floor_nav_rail").assertIsDisplayed()
            onNodeWithTag("vertical_floor_nav_backdrop").performTouchInput { click(Offset(40f, 300f)) }
            waitForIdle()
            onAllNodesWithTag("vertical_floor_nav_rail").assertCountEquals(0)
        }
}
