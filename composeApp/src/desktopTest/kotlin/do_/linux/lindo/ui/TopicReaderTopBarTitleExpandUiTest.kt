package do_.linux.lindo.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import do_.linux.lindo.core.compose.LocalComposerDrafts
import do_.linux.lindo.core.copy.LinDoReaderCopy
import do_.linux.lindo.core.model.TopicRepliesFilterMode
import do_.linux.lindo.core.network.AuthenticatedUserProfile
import do_.linux.lindo.core.network.CookieSentinel
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.network.UserApiKeyAuthManager
import do_.linux.lindo.core.site.PinnedTopicEntry
import do_.linux.lindo.core.site.PinnedTopicsStore
import java.net.URI
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

@OptIn(ExperimentalTestApi::class)
class TopicReaderTopBarTitleExpandUiTest {

    private val longTitle = "为啥用上了甲骨文的小鸡，还不如我原来的破梯子，套上美国家宽之后速度直接归零了"
    private val mediumTitle = "甲骨文小鸡测速体验报告汇总"
    private val nowIso = "2026-12-21T06:00:00.000Z"

    @BeforeTest
    fun setUp() {
        resetGlobals()
    }

    @AfterTest
    fun tearDown() {
        resetGlobals()
    }

    private fun resetGlobals() {
        isAndroidRuntimeOverrideForTest = null
        UserApiKeyAuthManager.webViewHttpExecutor = null
        UserApiKeyAuthManager.webViewJsonFetcher = null
        UserApiKeyAuthManager.webViewBinaryFetcher = null
        UserApiKeyAuthManager.requireBrowserTransportOnly = false
        UserApiKeyAuthManager.uiWideSplitEnabled = false
        UserApiKeyAuthManager.uiDarkTheme = true
        UserApiKeyAuthManager.uiEnableAnimations = false
        UserApiKeyAuthManager.logout()
        CookieSentinel.clearAll()
        LocalComposerDrafts.clearAll()
        LinuxDoRepository.clearUserSessionCaches()
        LinuxDoRepository.clearAllLocalCaches()
        LinuxDoRepository.clearChallengeCooldown()
        LinuxDoRepository.clearTransientRateLimit()
        PinnedTopicsStore.resetForTest()
    }

    private fun samplePinMetadata(title: String) = PinnedTopicEntry(
        topicId = 901,
        title = title,
        categoryName = "搞七捻三",
        categoryColorHex = "3AB54A",
        categoryRestricted = false,
        tags = emptyList(),
        authorUsername = "neo",
        authorAvatarTemplate = "",
        opVerified = false
    )

    @Test
    fun floatingTopBarTitleExpandsFullWidthWrapsAndCollapsesBackExactly() =
        runDesktopComposeUiTest(width = 390, height = 840) {
            var expanded by mutableStateOf(false)
            var closeCalls by mutableIntStateOf(0)

            setContent {
                val palette = buildLinDoPalette(isDark = true, visualStyle = LinDoVisualStyle.STANDARD)
                CompositionLocalProvider(
                    LocalPalette provides palette,
                    LocalLinDoAnimations provides false
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        TopicReaderFloatingTopBar(
                            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
                            topicId = 901,
                            horizontalCenterInset = 0.dp,
                            showBackButton = true,
                            isFeedPaneCollapsed = false,
                            showCollapsedTitleInTopBar = true,
                            expandTopBarTitle = expanded,
                            resolvedTitle = longTitle,
                            pinMetadata = samplePinMetadata(longTitle),
                            filterMode = TopicRepliesFilterMode.ALL,
                            hasLoadedDetail = true,
                            hasLoadError = false,
                            isReaderRefreshing = false,
                            readerLastRefreshFailed = false,
                            isBookmarked = false,
                            showTopMoreMenu = false,
                            onTopOverlayHeightsPx = { _, _ -> },
                            onBack = {},
                            onToggleFeedPaneCollapse = null,
                            onTitlePillClick = { expanded = !expanded },
                            onCloseTopic = { closeCalls++ },
                            onRefreshClick = {},
                            onBookmarkClick = {},
                            onToggleMoreMenu = {},
                            secondaryStrips = {}
                        )
                    }
                }
            }

            waitForIdle()
            val collapsedPill = onNodeWithTag("reader_top_title_pill").fetchSemanticsNode().boundsInRoot
            val collapsedActions = onNodeWithTag("reader_top_actions_capsule").fetchSemanticsNode().boundsInRoot
            val collapsedRefresh = onNodeWithTag("reader_refresh_btn").fetchSemanticsNode().boundsInRoot
            val collapsedClose = onNodeWithContentDescription("关闭当前帖子").fetchSemanticsNode().boundsInRoot

            onNodeWithTag("reader_refresh_btn").assertIsDisplayed()
            onNodeWithContentDescription("关闭当前帖子").assertIsDisplayed()
            assertTrue(collapsedPill.width < 180f, "Collapsed pill should leave room for actions, got ${collapsedPill.width}")
            assertEquals(42f, collapsedPill.height, 1f, "Collapsed pill height should be 42dp")

            // Expand
            onNodeWithTag("reader_top_title_pill").performClick()
            waitForIdle()

            val expandedPill = onNodeWithTag("reader_top_title_pill").fetchSemanticsNode().boundsInRoot
            assertEquals(378f, expandedPill.right, 1f, "Expanded pill should fill up to right margin (390 - 12 = 378)")
            assertEquals(316f, expandedPill.width, 2f, "Expanded pill width should span entire right side")
            assertTrue(expandedPill.height > 55f, "Long title should wrap onto multiple lines when expanded, got ${expandedPill.height}")
            assertEquals(0, onAllNodesWithTag("reader_refresh_btn").fetchSemanticsNodes().size, "Trailing actions should be gone when fully expanded")
            assertEquals(0, onAllNodesWithContentDescription("关闭当前帖子").fetchSemanticsNodes().size, "Close button should be gone when fully expanded")

            // Collapse back
            onNodeWithTag("reader_top_title_pill").performClick()
            waitForIdle()

            assertEquals(0, closeCalls, "Expanding and collapsing must never trigger onCloseTopic")
            val restoredPill = onNodeWithTag("reader_top_title_pill").fetchSemanticsNode().boundsInRoot
            val restoredActions = onNodeWithTag("reader_top_actions_capsule").fetchSemanticsNode().boundsInRoot
            val restoredRefresh = onNodeWithTag("reader_refresh_btn").fetchSemanticsNode().boundsInRoot
            val restoredClose = onNodeWithContentDescription("关闭当前帖子").fetchSemanticsNode().boundsInRoot

            assertEquals(collapsedPill.left, restoredPill.left, 0.5f)
            assertEquals(collapsedPill.right, restoredPill.right, 0.5f)
            assertEquals(collapsedPill.top, restoredPill.top, 0.5f)
            assertEquals(collapsedPill.height, restoredPill.height, 0.5f)
            assertEquals(collapsedActions.left, restoredActions.left, 0.5f)
            assertEquals(collapsedActions.right, restoredActions.right, 0.5f)
            assertEquals(collapsedRefresh.left, restoredRefresh.left, 0.5f)
            assertEquals(collapsedClose.left, restoredClose.left, 0.5f)
        }

    @Test
    fun floatingTopBarMediumTitleExpandsFullWidthAndStaysSingleLineHeight() =
        runDesktopComposeUiTest(width = 390, height = 840) {
            var expanded by mutableStateOf(false)

            setContent {
                val palette = buildLinDoPalette(isDark = true, visualStyle = LinDoVisualStyle.STANDARD)
                CompositionLocalProvider(
                    LocalPalette provides palette,
                    LocalLinDoAnimations provides false
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        TopicReaderFloatingTopBar(
                            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
                            topicId = 901,
                            horizontalCenterInset = 0.dp,
                            showBackButton = true,
                            isFeedPaneCollapsed = false,
                            showCollapsedTitleInTopBar = true,
                            expandTopBarTitle = expanded,
                            resolvedTitle = mediumTitle,
                            pinMetadata = samplePinMetadata(mediumTitle),
                            filterMode = TopicRepliesFilterMode.ALL,
                            hasLoadedDetail = true,
                            hasLoadError = false,
                            isReaderRefreshing = false,
                            readerLastRefreshFailed = false,
                            isBookmarked = false,
                            showTopMoreMenu = false,
                            onTopOverlayHeightsPx = { _, _ -> },
                            onBack = {},
                            onToggleFeedPaneCollapse = null,
                            onTitlePillClick = { expanded = !expanded },
                            onCloseTopic = {},
                            onRefreshClick = {},
                            onBookmarkClick = {},
                            onToggleMoreMenu = {},
                            secondaryStrips = {}
                        )
                    }
                }
            }

            waitForIdle()
            val collapsedPill = onNodeWithTag("reader_top_title_pill").fetchSemanticsNode().boundsInRoot
            assertTrue(collapsedPill.width < 180f)

            onNodeWithTag("reader_top_title_pill").performClick()
            waitForIdle()

            val expandedPill = onNodeWithTag("reader_top_title_pill").fetchSemanticsNode().boundsInRoot
            assertEquals(378f, expandedPill.right, 1f, "Medium title pill should expand to full right width")
            assertEquals(316f, expandedPill.width, 2f)
            assertEquals(42f, expandedPill.height, 1f, "Medium title that fits on one wide line must remain 42dp tall")
        }

    @Test
    fun floatingTopBarSpringExpandAndCollapseAreMonotonicWithoutReflowBounce() =
        runDesktopComposeUiTest(width = 390, height = 840) {
            mainClock.autoAdvance = false
            var expanded by mutableStateOf(false)

            setContent {
                val palette = buildLinDoPalette(isDark = true, visualStyle = LinDoVisualStyle.STANDARD)
                CompositionLocalProvider(
                    LocalPalette provides palette,
                    LocalLinDoAnimations provides true
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        TopicReaderFloatingTopBar(
                            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
                            topicId = 901,
                            horizontalCenterInset = 0.dp,
                            showBackButton = true,
                            isFeedPaneCollapsed = false,
                            showCollapsedTitleInTopBar = true,
                            expandTopBarTitle = expanded,
                            resolvedTitle = longTitle,
                            pinMetadata = samplePinMetadata(longTitle),
                            filterMode = TopicRepliesFilterMode.ALL,
                            hasLoadedDetail = true,
                            hasLoadError = false,
                            isReaderRefreshing = false,
                            readerLastRefreshFailed = false,
                            isBookmarked = false,
                            showTopMoreMenu = false,
                            onTopOverlayHeightsPx = { _, _ -> },
                            onBack = {},
                            onToggleFeedPaneCollapse = null,
                            onTitlePillClick = { expanded = !expanded },
                            onCloseTopic = {},
                            onRefreshClick = {},
                            onBookmarkClick = {},
                            onToggleMoreMenu = {},
                            secondaryStrips = {}
                        )
                    }
                }
            }

            mainClock.advanceTimeBy(32L)
            val startPill = onNodeWithTag("reader_top_title_pill").fetchSemanticsNode().boundsInRoot
            val startActions = onNodeWithTag("reader_top_actions_capsule").fetchSemanticsNode().boundsInRoot

            // Expand step-by-step
            expanded = true
            var prevW = startPill.width
            var prevH = startPill.height
            var prevActionsLeft = startActions.left
            var sawIntermediateExpand = false

            repeat(30) {
                mainClock.advanceTimeBy(16L)
                val pill = onNodeWithTag("reader_top_title_pill").fetchSemanticsNode().boundsInRoot
                assertTrue(pill.width >= prevW - 0.1f, "Pill width must expand monotonically: prev=$prevW curr=${pill.width}")
                assertTrue(pill.height >= prevH - 0.1f, "Pill height must expand monotonically without reflow bounce: prev=$prevH curr=${pill.height}")
                if (pill.width > startPill.width + 10f && pill.width < 310f) {
                    sawIntermediateExpand = true
                }
                val actionsNode = onAllNodesWithTag("reader_top_actions_capsule").fetchSemanticsNodes().firstOrNull()
                if (actionsNode != null && actionsNode.boundsInRoot.width > 0f) {
                    val actionsLeft = actionsNode.boundsInRoot.left
                    assertTrue(actionsLeft >= prevActionsLeft - 0.1f, "Trailing actions must retreat monotonically right: prev=$prevActionsLeft curr=$actionsLeft")
                    prevActionsLeft = actionsLeft
                }
                prevW = pill.width
                prevH = pill.height
            }
            assertTrue(sawIntermediateExpand, "Expected intermediate spring frames during expansion")
            assertEquals(378f, onNodeWithTag("reader_top_title_pill").fetchSemanticsNode().boundsInRoot.right, 1f)
            assertTrue(prevH > 55f)

            // Collapse step-by-step
            expanded = false
            prevW = onNodeWithTag("reader_top_title_pill").fetchSemanticsNode().boundsInRoot.width
            prevH = onNodeWithTag("reader_top_title_pill").fetchSemanticsNode().boundsInRoot.height
            var prevCollapseActionsLeft = Float.POSITIVE_INFINITY
            var sawIntermediateCollapse = false

            repeat(35) {
                mainClock.advanceTimeBy(16L)
                val pill = onNodeWithTag("reader_top_title_pill").fetchSemanticsNode().boundsInRoot
                assertTrue(pill.width <= prevW + 0.1f, "Pill width must collapse monotonically: prev=$prevW curr=${pill.width}")
                assertTrue(pill.height <= prevH + 0.1f, "Pill height must collapse monotonically without reflow bounce: prev=$prevH curr=${pill.height}")
                if (pill.width < 300f && pill.width > startPill.width + 10f) {
                    sawIntermediateCollapse = true
                }
                val actionsNode = onAllNodesWithTag("reader_top_actions_capsule").fetchSemanticsNodes().firstOrNull()
                if (actionsNode != null && actionsNode.boundsInRoot.width > 0f) {
                    val actionsLeft = actionsNode.boundsInRoot.left
                    assertTrue(actionsLeft <= prevCollapseActionsLeft + 0.1f, "Trailing actions must return monotonically left: prev=$prevCollapseActionsLeft curr=$actionsLeft")
                    prevCollapseActionsLeft = actionsLeft
                }
                prevW = pill.width
                prevH = pill.height
            }
            assertTrue(sawIntermediateCollapse, "Expected intermediate spring frames during collapse")
            val finalPill = onNodeWithTag("reader_top_title_pill").fetchSemanticsNode().boundsInRoot
            val finalActions = onNodeWithTag("reader_top_actions_capsule").fetchSemanticsNode().boundsInRoot
            assertEquals(startPill.width, finalPill.width, 1f)
            assertEquals(startPill.height, finalPill.height, 1f)
            assertEquals(startActions.left, finalActions.left, 1f)
        }

    @Test
    fun desktopTopBarTitleExpandsFullWidthRetreatsActionsAndRestoresExactly() =
        runDesktopComposeUiTest(width = 480, height = 640) {
            var expanded by mutableStateOf(false)
            var closeCalls by mutableIntStateOf(0)

            setContent {
                val palette = buildLinDoPalette(isDark = true, visualStyle = LinDoVisualStyle.STANDARD)
                CompositionLocalProvider(
                    LocalPalette provides palette,
                    LocalLinDoAnimations provides false
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        TopicReaderDesktopTopBar(
                            topicId = 901,
                            horizontalCenterInset = 0.dp,
                            showBackButton = true,
                            isFeedPaneCollapsed = false,
                            showCollapsedTitleInTopBar = true,
                            expandTopBarTitle = expanded,
                            resolvedTitle = longTitle,
                            pinMetadata = samplePinMetadata(longTitle),
                            filterMode = TopicRepliesFilterMode.ALL,
                            hasLoadedDetail = true,
                            hasLoadError = false,
                            isReaderRefreshing = false,
                            readerLastRefreshFailed = false,
                            isBookmarked = false,
                            showTopMoreMenu = false,
                            onBack = {},
                            onToggleFeedPaneCollapse = null,
                            onToggleExpandTitle = { expanded = !expanded },
                            onCloseTopic = { closeCalls++ },
                            onRefreshClick = {},
                            onBookmarkClick = {},
                            onToggleMoreMenu = {},
                            secondaryStrips = {}
                        )
                    }
                }
            }

            waitForIdle()
            val collapsedTitle = onNodeWithTag("reader_top_title_pill").fetchSemanticsNode().boundsInRoot
            val collapsedActions = onNodeWithTag("reader_top_actions_capsule").fetchSemanticsNode().boundsInRoot
            onNodeWithTag("reader_refresh_btn").assertIsDisplayed()
            onNodeWithContentDescription("关闭当前帖子").assertIsDisplayed()
            assertTrue(collapsedTitle.right < collapsedActions.left)

            onNodeWithTag("reader_top_title_pill").performClick()
            waitForIdle()

            val expandedTitle = onNodeWithTag("reader_top_title_pill").fetchSemanticsNode().boundsInRoot
            assertEquals(468f, expandedTitle.right, 1f, "Desktop expanded title should fill right up to 480 - 12 = 468")
            assertTrue(expandedTitle.width > collapsedTitle.width + 100f)
            assertEquals(0, onAllNodesWithTag("reader_refresh_btn").fetchSemanticsNodes().size)
            assertEquals(0, onAllNodesWithContentDescription("关闭当前帖子").fetchSemanticsNodes().size)

            onNodeWithTag("reader_top_title_pill").performClick()
            waitForIdle()

            assertEquals(0, closeCalls)
            val restoredTitle = onNodeWithTag("reader_top_title_pill").fetchSemanticsNode().boundsInRoot
            val restoredActions = onNodeWithTag("reader_top_actions_capsule").fetchSemanticsNode().boundsInRoot
            assertEquals(collapsedTitle.left, restoredTitle.left, 0.5f)
            assertEquals(collapsedTitle.right, restoredTitle.right, 0.5f)
            assertEquals(collapsedTitle.height, restoredTitle.height, 0.5f)
            assertEquals(collapsedActions.left, restoredActions.left, 0.5f)
            assertEquals(collapsedActions.right, restoredActions.right, 0.5f)
        }

    @Test
    fun androidFloatingReaderExpandAutoClosesMoreMenuAndKeepsPostScrollLocked() =
        runDesktopComposeUiTest(width = 390, height = 840) {
            isAndroidRuntimeOverrideForTest = true
            UserApiKeyAuthManager.requireBrowserTransportOnly = true
            UserApiKeyAuthManager.webViewHttpExecutor = { url, _, _, _ ->
                val path = URI(url).path ?: ""
                when {
                    path == "/latest.json" -> 200 to buildJsonObject {
                        putJsonArray("users") {
                            add(buildJsonObject {
                                put("id", 7)
                                put("username", "neo")
                                put("name", "Neo")
                                put("avatar_template", "/letter_avatar_proxy/v4/letter/n/3b82f6/{size}.png")
                            })
                        }
                        putJsonObject("topic_list") {
                            put("more_topics_url", JsonNull)
                            putJsonArray("topics") {
                                add(buildJsonObject {
                                    put("id", 901)
                                    put("title", longTitle)
                                    put("fancy_title", longTitle)
                                    put("category_id", 4)
                                    put("posts_count", 6)
                                    put("highest_post_number", 6)
                                    put("reply_count", 5)
                                    put("views", 120)
                                    put("like_count", 8)
                                    put("created_at", nowIso)
                                    put("last_posted_at", nowIso)
                                    putJsonArray("posters") {
                                        add(buildJsonObject {
                                            put("extras", "latest")
                                            put("user_id", 7)
                                        })
                                    }
                                })
                            }
                        }
                    }.toString()

                    path.startsWith("/t/901") -> 200 to buildJsonObject {
                        put("id", 901)
                        put("title", longTitle)
                        put("category_id", 4)
                        put("posts_count", 6)
                        put("highest_post_number", 6)
                        put("views", 120)
                        put("like_count", 8)
                        putJsonObject("details") {
                            put("notification_level", 1)
                            putJsonObject("created_by") {
                                put("id", 7)
                                put("username", "neo")
                            }
                        }
                        putJsonObject("post_stream") {
                            putJsonArray("stream") {
                                (9001..9006).forEach { add(JsonPrimitive(it)) }
                            }
                            putJsonArray("posts") {
                                (1..6).forEach { floor ->
                                    add(buildJsonObject {
                                        put("id", 9000 + floor)
                                        put("topic_id", 901)
                                        put("post_number", floor)
                                        put("user_id", 7)
                                        put("username", "neo")
                                        put("name", "Neo")
                                        put(
                                            "cooked",
                                            (1..5).joinToString("") { p ->
                                                "<p>第 $floor 楼第 $p 段测试正文内容：用来验证顶部标题展开与收起时列表位置完全不跳动。</p>"
                                            }
                                        )
                                        put("post_type", 1)
                                        put("created_at", nowIso)
                                    })
                                }
                            }
                        }
                    }.toString()

                    else -> 200 to "{}"
                }
            }
            UserApiKeyAuthManager.onSessionAuthenticated(
                AuthenticatedUserProfile(userId = 42, username = "lucas", displayName = "Lucas", trustLevel = 3),
                rawCookies = "_t=valid_session_cookie"
            )

            setContent { LinDoApp(systemAnimationsEnabled = false) }
            waitUntil(timeoutMillis = 5_000L) {
                runCatching { onNodeWithText(longTitle).fetchSemanticsNode(); true }.getOrDefault(false)
            }
            onNodeWithText(longTitle).performTouchInput { click() }
            waitUntil(timeoutMillis = 5_000L) {
                runCatching {
                    onAllNodesWithText("第 1 楼第 1 段测试正文内容", substring = true).fetchSemanticsNodes().isNotEmpty()
                }.getOrDefault(false)
            }

            // Scroll past topic header so showCollapsedTitleInTopBar becomes true
            onAllNodes(hasScrollToIndexAction()).onLast().performScrollToIndex(3)
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) {
                runCatching {
                    onAllNodesWithText("第 3 楼第 1 段测试正文内容", substring = true).fetchSemanticsNodes().isNotEmpty()
                }.getOrDefault(false)
            }

            val collapsedPill = onNodeWithTag("reader_top_title_pill").fetchSemanticsNode().boundsInRoot
            val post3BeforeTop = onNodeWithText("第 3 楼第 1 段测试正文内容", substring = true).fetchSemanticsNode().boundsInRoot.top

            // Open More menu, then expand top bar title -> More menu must auto-close
            onNodeWithContentDescription(LinDoReaderCopy.MORE_ACTIONS_DESC.text).performClick()
            waitUntil(timeoutMillis = 5_000L) {
                runCatching {
                    onNodeWithText(LinDoReaderCopy.OP_ONLY_MODE.text).fetchSemanticsNode()
                    true
                }.getOrDefault(false)
            }

            onNodeWithTag("reader_top_title_pill").performClick()
            waitForIdle()

            // Verify expanded pill fills right side, More menu auto-closed, and post 3 did not jump
            val expandedPill = onNodeWithTag("reader_top_title_pill").fetchSemanticsNode().boundsInRoot
            assertEquals(378f, expandedPill.right, 1.5f)
            assertTrue(expandedPill.height > 55f, "Expanded title in Android floating reader should wrap onto multiple lines")
            assertEquals(0, onAllNodesWithTag("reader_refresh_btn").fetchSemanticsNodes().size)
            assertTrue(
                runCatching { onNodeWithText(LinDoReaderCopy.OP_ONLY_MODE.text).fetchSemanticsNode(); false }.getOrDefault(true),
                "More menu strip should auto-close when title expands"
            )
            val post3ExpandedTop = onNodeWithText("第 3 楼第 1 段测试正文内容", substring = true).fetchSemanticsNode().boundsInRoot.top
            assertTrue(
                abs(post3ExpandedTop - post3BeforeTop) <= 1f,
                "Post list must not jump when top bar title expands (before=$post3BeforeTop, after=$post3ExpandedTop)"
            )

            // Collapse back and verify original top bar bounds restored
            onNodeWithTag("reader_top_title_pill").performClick()
            waitForIdle()

            val restoredPill = onNodeWithTag("reader_top_title_pill").fetchSemanticsNode().boundsInRoot
            assertEquals(collapsedPill.width, restoredPill.width, 1f)
            assertEquals(collapsedPill.height, restoredPill.height, 1f)
            onNodeWithTag("reader_refresh_btn").assertIsDisplayed()
        }
}
