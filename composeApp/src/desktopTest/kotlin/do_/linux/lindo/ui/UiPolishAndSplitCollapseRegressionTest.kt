package do_.linux.lindo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.compose.LocalComposerDrafts
import do_.linux.lindo.core.connect.ScreenTrackEngine
import do_.linux.lindo.core.connect.UserPresenceService
import do_.linux.lindo.core.copy.LinDoFeedCopy
import do_.linux.lindo.core.model.TopicSummary
import do_.linux.lindo.core.model.TopicUser
import do_.linux.lindo.core.network.AuthenticatedUserProfile
import do_.linux.lindo.core.network.CookieSentinel
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.network.QrLoginManager
import do_.linux.lindo.core.network.SavedAccounts
import do_.linux.lindo.core.network.UserApiKeyAuthManager
import do_.linux.lindo.core.network.WebPagePurpose
import do_.linux.lindo.core.render.DiscourseAstParser
import java.net.URI
import java.util.concurrent.atomic.AtomicInteger
import javax.swing.SwingUtilities
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Targeted regression suite covering:
 * - Item 3: De-emphasized neutral pinned badge styling across dark & light themes
 * - Item 4: Wide-screen collapse-left & collapse-right controls, removal of protruding Shot-2 ear,
 *           and smooth horizontal centering with ergonomic max-width
 * - Item 5: Discover `热门话题` rendered as the FIRST section on both mobile portrait and wide-screen
 * - Item 6: Mobile Home top search streamlined (no inline box/toggle; icon opens Global Search directly)
 * - Item 7: `动态` vs `新帖` clear naming, per-sort pending banner wording, active-tab refresh
 * - #201 Vector A: `PostBlockNode.Table` with embedded `<img>` / `<iframe>` / `<embed>` / `<object>` / `<video>`
 *           never crashes Compose IntrinsicSize measurement and routes `<object>`/`<embed>` safely
 */
@OptIn(ExperimentalTestApi::class)
class UiPolishAndSplitCollapseRegressionTest {

    private val latestRequests = AtomicInteger(0)
    private val newRequests = AtomicInteger(0)

    @BeforeTest
    fun setUp() {
        resetGlobals()
        latestRequests.set(0)
        newRequests.set(0)
        UserApiKeyAuthManager.requireBrowserTransportOnly = true
        UserApiKeyAuthManager.webViewHttpExecutor = { url, _, _, _ -> handleHttp(url) }
    }

    @AfterTest
    fun tearDown() {
        resetGlobals()
    }

    private fun resetGlobals() {
        isAndroidRuntimeOverrideForTest = null
        SavedAccounts.resetForTest()
        QrLoginManager.resetForTest()
        PlatformWebLoginHost.webLoginRenderer = null
        PlatformSessionRecovery.loginSession = null
        PlatformSessionRecovery.verifySession = null
        PlatformSessionRecovery.verificationMessage = null
        PlatformSessionRecovery.verifying = false
        PlatformSessionRecovery.verifyPillVisible = false
        PlatformSessionRecovery.onExpandVerifyPill = null
        PlatformSessionRecovery.cancelVerification = null
        UserApiKeyAuthManager.webViewHttpExecutor = null
        UserApiKeyAuthManager.webViewJsonFetcher = null
        UserApiKeyAuthManager.webViewBinaryFetcher = null
        UserApiKeyAuthManager.requireBrowserTransportOnly = false
        UserApiKeyAuthManager.openExternalUrlLauncher = null
        UserApiKeyAuthManager.onAuthStateChanged = null
        UserApiKeyAuthManager.onPersistSession = null
        UserApiKeyAuthManager.onPersistWideSplit = null
        UserApiKeyAuthManager.onPersistSplitFraction = null
        UserApiKeyAuthManager.uiWideSplitEnabled = true
        UserApiKeyAuthManager.uiSplitFraction = DEFAULT_SPLIT_PANE_FRACTION
        UserApiKeyAuthManager.uiDarkTheme = false
        UserApiKeyAuthManager.uiEnableAnimations = false
        UserApiKeyAuthManager.clearExpiredSessionNotice()
        UserApiKeyAuthManager.logout()
        SavedAccounts.configure(null) {}
        do_.linux.lindo.core.network.NetworkPolicyEngine.resetForTesting()
        CookieSentinel.clearAll()
        LocalComposerDrafts.clearAll()
        LinuxDoRepository.clearUserSessionCaches()
        LinuxDoRepository.clearAllLocalCaches()
        LinuxDoRepository.clearChallengeCooldown()
        LinuxDoRepository.clearTransientRateLimit()
        ScreenTrackEngine.resetSessionState()
        UserPresenceService.setAppForeground(true)

        var safety = 0
        while (BackNavigationBridge.hasActiveInterceptors && safety++ < 20) {
            BackNavigationBridge.dispatchBack()
        }
        BackNavigationBridge.canGoBack = false
        BackNavigationBridge.onBack = null
        SplitPaneShortcutBridge.onDirectionShortcut = null
    }

    private fun <T> edt(block: () -> T): T {
        if (SwingUtilities.isEventDispatchThread()) return block()
        var result: Result<T>? = null
        SwingUtilities.invokeAndWait { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    private fun ComposeUiTest.waitForText(text: String, substring: Boolean = false, timeoutMillis: Long = 5_000L) {
        waitUntil(timeoutMillis = timeoutMillis) {
            edt { onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty() }
        }
    }

    private fun ComposeUiTest.waitForTag(tag: String, timeoutMillis: Long = 5_000L) {
        waitUntil(timeoutMillis = timeoutMillis) {
            edt { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        }
    }

    private fun ComposeUiTest.waitForContentDescription(description: String, timeoutMillis: Long = 5_000L) {
        waitUntil(timeoutMillis = timeoutMillis) {
            edt { onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty() }
        }
    }

    private fun handleHttp(rawUrl: String): Pair<Int, String> {
        val path = URI(rawUrl).path
        return when {
            path.endsWith("/latest.json") -> {
                latestRequests.incrementAndGet()
                200 to topicListPayload(
                    listOf(
                        Triple(901, "宽屏收折与居中测试主帖", true),
                        Triple(902, "普通讨论话题 A", false)
                    )
                )
            }
            path.endsWith("/new.json") -> {
                newRequests.incrementAndGet()
                200 to topicListPayload(
                    listOf(
                        Triple(903, "全新未看新帖 B", false)
                    )
                )
            }
            path.endsWith("/top.json") -> {
                200 to topicListPayload(
                    listOf(
                        Triple(904, "今日热门排行榜第一话题", false),
                        Triple(905, "今日热门排行榜第二话题", false)
                    )
                )
            }
            path.endsWith("/unread.json") || path.endsWith("/follow.json") -> {
                200 to topicListPayload(emptyList())
            }
            path.matches(Regex(".*/t/\\d+\\.json")) -> {
                200 to buildJsonObject {
                    put("id", 902)
                    put("title", "普通讨论话题 A")
                    put("posts_count", 1)
                    put("views", 88)
                    put("category_id", 4)
                    putJsonObject("post_stream") {
                        putJsonArray("stream") { add(kotlinx.serialization.json.JsonPrimitive(1001)) }
                        putJsonArray("posts") {
                            add(buildJsonObject {
                                put("id", 1001)
                                put("post_number", 1)
                                put("username", "lucas")
                                put("name", "Lucas")
                                put("avatar_template", "/user_avatar/linux.do/lucas/{size}/1.png")
                                put("cooked", "<p>这是宽屏阅读居中测试正文内容。</p>")
                                put("created_at", "2026-12-10T09:00:00.000Z")
                            })
                        }
                    }
                }.toString()
            }
            path.endsWith("/posts/by_number/777/2.json") -> {
                200 to buildJsonObject {
                    put("id", 77702)
                    put("post_number", 2)
                    put("username", "alice")
                    put("name", "Alice")
                    put("avatar_template", "/user_avatar/linux.do/alice/{size}/1.png")
                    put(
                        "cooked",
                        """
                        <p>展开后的完整引用内容</p>
                        <p><img src="https://linux.do/uploads/default/original/1X/expanded-quote.png" alt="引用配图" /></p>
                        <iframe src="https://linux.do/apps/019a" title="表格引用内微应用"></iframe>
                        """.trimIndent()
                    )
                    put("created_at", "2026-12-10T09:05:00.000Z")
                }.toString()
            }
            path.endsWith("/notifications.json") -> 200 to """{"notifications":[]}"""
            path.endsWith("/categories.json") || path.endsWith("/site.json") -> 200 to """{"categories":[]}"""
            path.endsWith("/session/current.json") -> 200 to """{"current_user":{"id":42,"username":"lucas","name":"Lucas","trust_level":3}}"""
            else -> 200 to "{}"
        }
    }

    private fun topicListPayload(items: List<Triple<Int, String, Boolean>>): String {
        return buildJsonObject {
            putJsonArray("users") {
                add(buildJsonObject {
                    put("id", 1)
                    put("username", "lucas")
                    put("name", "Lucas")
                    put("avatar_template", "/user_avatar/linux.do/lucas/{size}/1.png")
                })
            }
            putJsonObject("topic_list") {
                putJsonArray("topics") {
                    items.forEach { (id, title, pinned) ->
                        add(buildJsonObject {
                            put("id", id)
                            put("title", title)
                            put("slug", "topic-$id")
                            put("posts_count", 3)
                            put("reply_count", 2)
                            put("views", 120)
                            put("category_id", 4)
                            put("pinned", pinned)
                            putJsonArray("posters") {
                                add(buildJsonObject {
                                    put("user_id", 1)
                                    put("description", "Original Poster")
                                })
                            }
                        })
                    }
                }
            }
        }.toString()
    }

    // -------------------------------------------------------------------------
    // Item 3: De-emphasized neutral pinned badge styling across dark & light
    // -------------------------------------------------------------------------

    @Test
    fun pinnedBadgeVisualStyleUsesCalmNeutralTokensInsteadOfLoudAccentGold() {
        for (isDark in listOf(false, true)) {
            for (option in BrandThemeOption.entries) {
                val palette = buildLinDoPalette(isDark = isDark, option = option)
                val style = resolvePinnedBadgeVisualStyle(palette)
                assertNotEquals(palette.activeChipBg, style.background, "Pinned badge must not use loud activeChipBg ($option, dark=$isDark)")
                assertNotEquals(palette.activeChipText, style.textColor, "Pinned badge text must not use loud activeChipText ($option, dark=$isDark)")
                assertNotEquals(palette.brandGold, style.iconTint, "Pinned badge icon must not use loud brandGold ($option, dark=$isDark)")
                assertEquals(palette.inkSecondary, style.textColor)
                assertEquals(palette.inkTertiary, style.iconTint)
            }
        }
    }

    // -------------------------------------------------------------------------
    // Item 4: Wide-screen collapse-left & collapse-right + smooth centering math
    // -------------------------------------------------------------------------

    @Test
    fun widePaneLayoutTargetsCenterBothFeedOnlyAndReaderOnlyWithinErgonomicMaxWidth() {
        val desktopWidth = 1208f
        val split = computeWidePaneLayoutTargets(desktopWidth, 0.42f, isFeedCollapsed = false, isReaderCollapsed = false)
        assertEquals(0f, split.feedLeadingPadDp, 0.5f)
        assertTrue(split.feedWidthDp in 350f..600f)
        assertTrue(split.readerWidthDp > 500f)
        assertEquals(0f, split.readerCenterInsetDp, 0.5f)

        val feedOnly = computeWidePaneLayoutTargets(desktopWidth, 0.42f, isFeedCollapsed = false, isReaderCollapsed = true)
        assertEquals(WIDE_FEED_ONLY_MAX_WIDTH_DP, feedOnly.feedWidthDp, 0.5f)
        assertEquals((desktopWidth - WIDE_FEED_ONLY_MAX_WIDTH_DP) / 2f, feedOnly.feedLeadingPadDp, 0.5f)
        assertEquals(0f, feedOnly.readerWidthDp, 0.5f)

        val readerOnly = computeWidePaneLayoutTargets(desktopWidth, 0.42f, isFeedCollapsed = true, isReaderCollapsed = false)
        assertEquals(0f, readerOnly.feedWidthDp, 0.5f)
        assertEquals(desktopWidth, readerOnly.readerWidthDp, 0.5f)
        assertEquals((desktopWidth - WIDE_READER_ONLY_MAX_WIDTH_DP) / 2f, readerOnly.readerCenterInsetDp, 0.5f)

        // Compact foldable narrower than ergonomic max-width fills full width with 0 inset
        val compactFeedOnly = computeWidePaneLayoutTargets(760f, 0.5f, isFeedCollapsed = false, isReaderCollapsed = true)
        assertEquals(760f, compactFeedOnly.feedWidthDp, 0.5f)
        assertEquals(0f, compactFeedOnly.feedLeadingPadDp, 0.5f)
    }

    @Test
    fun wideScreenSupportsCollapseRightFeedCenterAndCollapseLeftReaderCenterWithoutProtrudingEar() =
        runDesktopComposeUiTest(width = 1280, height = 840) {
            UserApiKeyAuthManager.onSessionAuthenticated(
                AuthenticatedUserProfile(userId = 42, username = "lucas", displayName = "Lucas", trustLevel = 3),
                rawCookies = "_t=valid_session_cookie"
            )
            setContent { LinDoApp(systemAnimationsEnabled = false) }
            waitForText("普通讨论话题 A")

            // 1. Protruding Shot-2 curved `<` ear must NEVER exist
            edt {
                onAllNodesWithContentDescription("收起侧边话题列表").assertCountEquals(0)
                onAllNodesWithContentDescription("展开侧边话题列表").assertCountEquals(0)
                onNodeWithTag("feed_toggle_reader_pane_btn").assertIsDisplayed()
            }

            // 2. 新用户首次进入宽屏、无打开帖子：右侧默认已收起 -> Feed column centers horizontally with max-width <= 820dp
            waitForContentDescription("展开阅读区")
            edt {
                val feedBounds = onNodeWithTag("wide_feed_pane_container").fetchSemanticsNode().boundsInRoot
                // Desktop side rail is 72dp on non-mac inset, so content workspace is [72, 1280], center = 676
                val workspaceCenterX = (72f + 1280f) / 2f
                assertTrue(feedBounds.width <= WIDE_FEED_ONLY_MAX_WIDTH_DP + 1f, "Centered feed width must be <= 820dp, got ${feedBounds.width}")
                assertTrue(
                    abs(feedBounds.center.x - workspaceCenterX) <= 3f,
                    "Centered feed center.x=${feedBounds.center.x} must align with workspace center $workspaceCenterX"
                )
            }

            // 3. Manually expand then manually collapse the Reader; Back press cleanly restores split pane from Feed-only
            edt { onNodeWithContentDescription("展开阅读区").performClick() }
            waitForContentDescription("收起阅读区")
            edt { onNodeWithContentDescription("收起阅读区").performClick() }
            waitForContentDescription("展开阅读区")
            assertTrue(edt { BackNavigationBridge.dispatchBack() })
            waitForContentDescription("收起阅读区")

            // 4. Collapse right again, then clicking a topic restores split view and opens Reader
            edt { onNodeWithContentDescription("收起阅读区").performClick() }
            waitForContentDescription("展开阅读区")
            edt { onNodeWithText("普通讨论话题 A").performClick() }
            waitForText("这是宽屏阅读居中测试正文内容。", substring = true)
            waitForContentDescription("收起阅读区")
            waitForContentDescription("收起话题列表")

            // 5. Collapse left Feed pane -> Reader header column centers horizontally with max-width <= 860dp
            edt { onNodeWithContentDescription("收起话题列表").performClick() }
            waitForContentDescription("展开话题列表")
            edt {
                onAllNodesWithTag("wide_feed_pane_container").assertCountEquals(0)
                val readerHeader = onNodeWithTag("topic_reader_header_column").fetchSemanticsNode().boundsInRoot
                val workspaceCenterX = (72f + 1280f) / 2f
                assertTrue(
                    readerHeader.width <= WIDE_READER_ONLY_MAX_WIDTH_DP + 1f,
                    "Centered reader column width must be <= 860dp, got ${readerHeader.width}"
                )
                assertTrue(
                    abs(readerHeader.center.x - workspaceCenterX) <= 3f,
                    "Centered reader center.x=${readerHeader.center.x} must align with workspace center $workspaceCenterX"
                )
            }

            // 6. Click expand Feed pane -> split view restored
            edt { onNodeWithContentDescription("展开话题列表").performClick() }
            waitForContentDescription("收起话题列表")
            waitForTag("wide_feed_pane_container")

            // 7. Directional Cmd+Left / Cmd+Right bridge transitions cleanly through all 3 states
            edt { assertTrue(SplitPaneShortcutBridge.dispatch(foldLeft = true)) }
            waitForContentDescription("展开话题列表")
            edt { assertTrue(SplitPaneShortcutBridge.dispatch(foldLeft = false)) }
            waitForTag("wide_feed_pane_container")
            edt { assertTrue(SplitPaneShortcutBridge.dispatch(foldLeft = false)) }
            waitForContentDescription("展开阅读区")
            edt { assertTrue(SplitPaneShortcutBridge.dispatch(foldLeft = true)) }
            waitForContentDescription("收起阅读区")

            // 8. Issue #6: Double-tapping 首页 triggers a fresh /latest.json refresh (single tap does not)
            val beforeDoubleTap = latestRequests.get()
            edt { onNodeWithText("首页").performClick() }
            waitForIdle()
            assertEquals(beforeDoubleTap, latestRequests.get(), "Single tap on active 首页 should not spuriously re-fetch")
            edt { onNodeWithText("首页").performClick() }
            waitUntil(timeoutMillis = 5_000L) { latestRequests.get() > beforeDoubleTap }
        }

    // -------------------------------------------------------------------------
    // Item 5: Discover `热门话题` is FIRST on BOTH mobile portrait AND wide-screen
    // -------------------------------------------------------------------------

    @Test
    fun discoverHotTopicsIsFirstSectionOnMobilePortraitAndWideScreen() {
        val sampleHot = listOf(
            TopicSummary(id = 1, title = "热门话题榜首", postsCount = 20, replyCount = 19, views = 900, originalPoster = TopicUser(1, "alice"))
        )
        for ((w, h, android) in listOf(Triple(390, 840, true), Triple(760, 840, true), Triple(1280, 840, false))) {
            runDesktopComposeUiTest(width = w, height = h) {
                isAndroidRuntimeOverrideForTest = android
                setContent {
                    CommunityDiscoverScreen(
                        hotTopics = sampleHot,
                        isAuthorized = true,
                        onSelectCategory = {},
                        onSelectTopic = {}
                    )
                }
                waitForTag("discover_hot_topics_section")
                waitForTag("discover_categories_section")
                edt {
                    val hotBounds = onNodeWithTag("discover_hot_topics_section").fetchSemanticsNode().boundsInRoot
                    val catBounds = onNodeWithTag("discover_categories_section").fetchSemanticsNode().boundsInRoot
                    assertTrue(
                        hotBounds.top < catBounds.top && hotBounds.bottom <= catBounds.top + 2f,
                        "热门话题 ($hotBounds) must be FIRST and above 社区版块 ($catBounds) at ${w}x${h}"
                    )
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Item 6: Mobile Home top search icon opens Search directly, no inline box
    // -------------------------------------------------------------------------

    @Test
    fun mobileHomeTopSearchOpensGlobalSearchDirectlyWithNoRedundantInlineBox() =
        runDesktopComposeUiTest(width = 390, height = 840) {
            isAndroidRuntimeOverrideForTest = true
            UserApiKeyAuthManager.onSessionAuthenticated(
                AuthenticatedUserProfile(userId = 42, username = "lucas", displayName = "Lucas", trustLevel = 3),
                rawCookies = "_t=valid_session_cookie"
            )
            setContent { LinDoApp(systemAnimationsEnabled = false) }
            waitForText("普通讨论话题 A")
            edt {
                onNodeWithTag("home_top_search_btn").assertIsDisplayed()
                onAllNodesWithContentDescription("展开搜索").assertCountEquals(0)
                onAllNodesWithContentDescription("收起搜索").assertCountEquals(0)
                onAllNodesWithText(LinDoFeedCopy.SEARCH_PLACEHOLDER.text).assertCountEquals(0)
                onNodeWithTag("home_top_search_btn").performClick()
            }
            waitForText(LinDoFeedCopy.GLOBAL_SEARCH_TITLE.text)
            waitForText(LinDoFeedCopy.SEARCH_PLACEHOLDER.text)
        }

    @Test
    fun mobileBottomNavDoubleTapHomeTriggersLiveRefresh() =
        runDesktopComposeUiTest(width = 390, height = 840) {
            isAndroidRuntimeOverrideForTest = true
            UserApiKeyAuthManager.onSessionAuthenticated(
                AuthenticatedUserProfile(userId = 42, username = "lucas", displayName = "Lucas", trustLevel = 3),
                rawCookies = "_t=valid_session_cookie"
            )
            setContent { LinDoApp(systemAnimationsEnabled = false) }
            waitForText("普通讨论话题 A")

            val beforeTap = latestRequests.get()
            edt { onNodeWithText("首页").performClick() }
            waitForIdle()
            assertEquals(beforeTap, latestRequests.get(), "Single tap on mobile bottom 首页 should only scroll to top")
            edt { onNodeWithText("首页").performClick() }
            waitUntil(timeoutMillis = 5_000L) { latestRequests.get() > beforeTap }
        }

    // -------------------------------------------------------------------------
    // Item 7: Clear `动态` vs `新帖` naming, per-sort pending banner, active-tab refresh
    // -------------------------------------------------------------------------

    @Test
    fun feedSortLabelsDistinguishLatestActivityFromNewTopicsAndRetapRefreshes() =
        runDesktopComposeUiTest(width = 412, height = 860) {
            assertEquals("动态", FeedSortFilter.LATEST.label)
            assertEquals("新帖", FeedSortFilter.NEW.label)
            assertEquals("5 条新动态", FeedSortFilter.LATEST.formatPendingBanner(5))
            assertEquals("3 篇新帖", FeedSortFilter.NEW.formatPendingBanner(3))
            assertEquals("2 条未读更新", FeedSortFilter.UNREAD.formatPendingBanner(2))

            UserApiKeyAuthManager.onSessionAuthenticated(
                AuthenticatedUserProfile(userId = 42, username = "lucas", displayName = "Lucas", trustLevel = 3),
                rawCookies = "_t=valid_session_cookie"
            )
            setContent { LinDoApp(systemAnimationsEnabled = false) }
            waitForText("普通讨论话题 A")
            edt {
                onNodeWithText("动态").assertIsDisplayed()
                onNodeWithText("新帖").assertIsDisplayed()
                onAllNodesWithText("最新").assertCountEquals(0)
            }

            // Secondary sub-filter pills stay collapsed off the feed row until the active tab is tapped
            edt {
                onAllNodesWithTag("latest_subfilter_created").assertCountEquals(0)
                onAllNodesWithTag("latest_subfilter_dropdown_menu").assertCountEquals(0)
            }

            // Tapping active `动态` opens dropdown; tapping active `按回复` triggers a live refresh
            val latestBefore = latestRequests.get()
            edt { onNodeWithText("动态").performClick() }
            waitForIdle()
            edt {
                onNodeWithTag("latest_subfilter_dropdown_menu").assertIsDisplayed()
                onNodeWithTag("latest_subfilter_activity").performClick()
            }
            waitUntil(timeoutMillis = 5_000L) { latestRequests.get() > latestBefore }
            edt { onAllNodesWithTag("latest_subfilter_dropdown_menu").assertCountEquals(0) }

            // Selecting `按发帖时间` shows compact `·发帖` badge on the active tab without a permanent second row
            edt { onNodeWithTag("feed_sort_tab_latest").performClick() }
            waitForIdle()
            edt { onNodeWithTag("latest_subfilter_created").performClick() }
            waitForIdle()
            edt {
                onNodeWithText("·发帖").assertIsDisplayed()
                onAllNodesWithTag("latest_subfilter_dropdown_menu").assertCountEquals(0)
                onAllNodesWithTag("latest_subfilter_unanswered").assertCountEquals(0)
            }

            // Switching to `新帖` loads `/new.json`, and tapping active `新帖` -> `全部新帖` refreshes `/new.json`
            edt { onNodeWithText("新帖").performClick() }
            waitForText("全新未看新帖 B")
            val newBefore = newRequests.get()
            edt { onNodeWithText("新帖").performClick() }
            waitForIdle()
            edt {
                onNodeWithTag("latest_subfilter_dropdown_menu").assertIsDisplayed()
                onNodeWithTag("latest_subfilter_activity").performClick()
            }
            waitUntil(timeoutMillis = 5_000L) { newRequests.get() > newBefore }
        }

    @Test
    fun pendingBannerShowsSortSpecificCopyForNewAndUnreadTabs() =
        runDesktopComposeUiTest(width = 412, height = 840) {
            val user = TopicUser(1, "alice")
            val topic = TopicSummary(1, "示例新帖", originalPoster = user)
            setContent {
                CommunityHomeFeedPane(
                    topics = listOf(topic),
                    listState = rememberLazyListState(),
                    selectedTopicId = null,
                    selectedCategoryId = null,
                    currentSort = FeedSortFilter.NEW,
                    searchQuery = "",
                    isLoading = false,
                    errorMessage = null,
                    pendingNewCount = 4,
                    enableAnimations = false,
                    isAuthorized = true,
                    currentUser = null,
                    onRequestLogin = {},
                    onSearchChange = {},
                    onOpenGlobalSearch = {},
                    onOpenCreateTopic = {},
                    onOpenNotifications = {},
                    onSelectCategory = {},
                    onSelectSort = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onSelectTopic = {},
                    onAvatarClick = {}
                )
            }
            waitForTag("pending_new_topics_banner")
            edt {
                onNodeWithText("4 篇新帖").assertIsDisplayed()
            }
        }

    // -------------------------------------------------------------------------
    // #201 Vector A: Table containing SubcomposeLayout blocks (img/iframe/embed/object/video)
    // -------------------------------------------------------------------------

    @Test
    fun tableContainingImagesMiniAppsEmbedsAndVideoRendersWithoutIntrinsicSizeCrash() =
        runDesktopComposeUiTest(width = 430, height = 880) {
            val opened = mutableListOf<String>()
            val cooked = """
                <table>
                  <thead>
                    <tr><th>类型</th><th>嵌入内容</th></tr>
                  </thead>
                  <tbody>
                    <tr>
                      <td>配图与小程序</td>
                      <td>
                        <img src="https://linux.do/uploads/default/original/1X/sample.png" alt="配图" />
                        <iframe src="https://linux.do/apps/019a" title="社区微应用"></iframe>
                      </td>
                    </tr>
                    <tr>
                      <td>Embed / Object / Video</td>
                      <td>
                        <embed src="https://linux.do/apps/demo-embed" />
                        <object data="https://example.com/widget"></object>
                        <video src="https://example.com/clip.mp4"></video>
                      </td>
                    </tr>
                  </tbody>
                </table>
            """.trimIndent()
            val nodes = DiscourseAstParser.parseCookedHtml(cooked)

            setContent {
                PostRichContent(
                    nodes = nodes,
                    palette = LocalPalette.current,
                    onOpenLink = { opened += it }
                )
            }
            waitForIdle()
            edt {
                // Zero IllegalStateException crash; mini-app iframe & embed route to special cards,
                // object routes to generic iframe embed card, only true <video> mounts video player card.
                onAllNodesWithTag("forum_special_embed_card_mini_app").assertCountEquals(2)
                onNodeWithTag("generic_iframe_embed_card").assertIsDisplayed()
                onAllNodesWithTag("inline_video_player_card").assertCountEquals(1)
            }
        }

    @Test
    fun tableCellDynamicQuoteExpansionWithImageAndMiniAppRendersWithoutCrash() =
        runDesktopComposeUiTest(width = 430, height = 880) {
            val cooked = """
                <table>
                  <thead>
                    <tr><th>项目</th><th>动态引用单元格</th></tr>
                  </thead>
                  <tbody>
                    <tr>
                      <td>纯文本行</td>
                      <td>
                        <aside class="quote" data-username="alice" data-post="2" data-topic="777" data-full="false">
                          <div class="title">alice:</div>
                          <blockquote><p>纯文本折叠预览</p></blockquote>
                        </aside>
                      </td>
                    </tr>
                  </tbody>
                </table>
            """.trimIndent()
            val nodes = DiscourseAstParser.parseCookedHtml(cooked)

            setContent {
                PostRichContent(
                    nodes = nodes,
                    palette = LocalPalette.current,
                    onOpenLink = {}
                )
            }
            waitForText("纯文本折叠预览")
            edt {
                onNodeWithContentDescription("展开完整引用").performClick()
            }
            waitForText("展开后的完整引用内容")
            waitForTag("forum_special_embed_card_mini_app")
            edt {
                onNodeWithTag("forum_special_embed_card_mini_app").assertIsDisplayed()
            }
        }

    @Test
    fun captureUxWaveVisualVerificationSnapshots() {
        val prevAppearance = AppAppearance.appearance
        val richLatestPayload = buildJsonObject {
            putJsonArray("users") {
                add(buildJsonObject {
                    put("id", 1)
                    put("username", "lucas")
                    put("name", "Lucas")
                    put("avatar_template", "/user_avatar/linux.do/lucas/{size}/1.png")
                })
                add(buildJsonObject {
                    put("id", 2)
                    put("username", "neo")
                    put("name", "Neo")
                    put("avatar_template", "/user_avatar/linux.do/neo/{size}/1.png")
                })
            }
            putJsonObject("topic_list") {
                putJsonArray("topics") {
                    val mockTopics = listOf(
                        Triple(101, "【微应用登场】社区官方 iOS / Android 客户端更新说明", true),
                        Triple(102, "LINUX DO 社区新成员入门指南与发帖规范", true),
                        Triple(103, "关于近期反爬策略升级与稳定访问说明", true),
                        Triple(201, "周末福利：LDC 积分红包 + 社区微应用实测体验分享", false),
                        Triple(202, "Compose Multiplatform 桌面端与折叠屏双栏丝滑居中动效方案", false),
                        Triple(203, "异地恋频繁建立 TCP 连接导致水晶头膨胀，求佬友排查硬件故障", false),
                        Triple(204, "HyperOS 4 / Android 17 内核打开网页微应用闪退根因分析与修复", false),
                        Triple(205, "2026 年开发者自建服务与 Docker Compose 最佳实践清单", false),
                        Triple(206, "今天我生日，公益站的一些模型价格调为零", false)
                    )
                    mockTopics.forEachIndexed { idx, (id, title, pinned) ->
                        add(buildJsonObject {
                            put("id", id)
                            put("title", title)
                            put("slug", "topic-$id")
                            put("posts_count", 18 + idx * 7)
                            put("reply_count", 17 + idx * 7)
                            put("views", 420 + idx * 310)
                            put("like_count", 12 + idx * 5)
                            put("category_id", if (idx % 2 == 0) 4 else 11)
                            put("pinned", pinned)
                            put("unseen", idx == 3)
                            putJsonArray("tags") {
                                add(kotlinx.serialization.json.JsonPrimitive(if (idx == 3) "福利羊毛" else "人工智能"))
                                add(kotlinx.serialization.json.JsonPrimitive(if (idx % 2 == 0) "开发调优" else "开源项目"))
                            }
                            putJsonArray("posters") {
                                add(buildJsonObject {
                                    put("user_id", if (idx % 2 == 0) 1 else 2)
                                    put("description", "Original Poster")
                                })
                            }
                        })
                    }
                }
            }
        }.toString()

        val richTopicDetailPayload = buildJsonObject {
            put("id", 201)
            put("title", "周末福利：LDC 积分红包 + 社区微应用实测体验分享")
            put("posts_count", 2)
            put("views", 1680)
            put("category_id", 4)
            putJsonArray("tags") {
                add(kotlinx.serialization.json.JsonPrimitive("福利羊毛"))
                add(kotlinx.serialization.json.JsonPrimitive("微应用"))
            }
            putJsonObject("post_stream") {
                putJsonArray("stream") {
                    add(kotlinx.serialization.json.JsonPrimitive(20101))
                    add(kotlinx.serialization.json.JsonPrimitive(20102))
                }
                putJsonArray("posts") {
                    add(buildJsonObject {
                        put("id", 20101)
                        put("post_number", 1)
                        put("username", "lucas")
                        put("name", "Lucas")
                        put("avatar_template", "/user_avatar/linux.do/lucas/{size}/1.png")
                        put(
                            "cooked",
                            """
                            <p>给社区佬友们发一波周末 LDC 积分红包，同时实测最新的原生卡片与轻量半屏 WebView 体验：</p>
                            <iframe src="https://linux.do/apps/019a" title="❄LDC 积分红包分发"></iframe>
                            <iframe src="https://linux.do/apps/020b" title="社区楼层抽奖助手"></iframe>
                            <p><a href="https://credit.linux.do/redenvelope/777">https://credit.linux.do/redenvelope/777</a></p>
                            <table>
                              <thead><tr><th>项目</th><th>渲染卡片</th></tr></thead>
                              <tbody>
                                <tr>
                                  <td>表格内嵌微应用</td>
                                  <td><iframe src="https://linux.do/apps/030c" title="表格微应用校验"></iframe></td>
                                </tr>
                              </tbody>
                            </table>
                            """.trimIndent()
                        )
                        put("created_at", "2026-12-10T09:00:00.000Z")
                    })
                    add(buildJsonObject {
                        put("id", 20102)
                        put("post_number", 2)
                        put("username", "neo")
                        put("name", "Neo")
                        put("avatar_template", "/user_avatar/linux.do/neo/{size}/1.png")
                        put("cooked", "<p>原生卡片太干净了，再也不是黑色视频播放器，半屏打开红包也很丝滑！</p>")
                        put("created_at", "2026-12-10T09:12:00.000Z")
                    })
                }
            }
        }.toString()

        val richHotPayload = buildJsonObject {
            putJsonArray("users") {
                add(buildJsonObject {
                    put("id", 1)
                    put("username", "lucas")
                    put("name", "Lucas")
                    put("avatar_template", "/user_avatar/linux.do/lucas/{size}/1.png")
                })
            }
            putJsonObject("topic_list") {
                putJsonArray("topics") {
                    val hotTitles = listOf(
                        "异地恋频繁建立 TCP 连接导致水晶头膨胀，求佬友排查硬件故障",
                        "老哥们，北漂在北京买房了。",
                        "接码平台大全分享推荐",
                        "今天我生日，公益站的一些模型价格调为零",
                        "「开源」之于「推广」里应该如何界定？"
                    )
                    hotTitles.forEachIndexed { idx, title ->
                        add(buildJsonObject {
                            put("id", 300 + idx)
                            put("title", title)
                            put("slug", "hot-$idx")
                            put("posts_count", 534 - idx * 80)
                            put("reply_count", 533 - idx * 80)
                            put("views", 16200 - idx * 2400)
                            put("category_id", 4)
                            putJsonArray("posters") {
                                add(buildJsonObject {
                                    put("user_id", 1)
                                    put("description", "Original Poster")
                                })
                            }
                        })
                    }
                }
            }
        }.toString()

        try {
            UserApiKeyAuthManager.webViewHttpExecutor = { rawUrl, _, _, _ ->
                val path = URI(rawUrl).path
                when {
                    path.endsWith("/latest.json") -> 200 to richLatestPayload
                    path.endsWith("/top.json") -> 200 to richHotPayload
                    path.matches(Regex(".*/t/\\d+\\.json")) -> 200 to richTopicDetailPayload
                    else -> handleHttp(rawUrl)
                }
            }
            UserApiKeyAuthManager.onSessionAuthenticated(
                AuthenticatedUserProfile(userId = 42, username = "lucas", displayName = "Lucas", trustLevel = 3),
                rawCookies = "_t=valid_session_cookie"
            )

            // 1. Mobile Portrait Home (Dark + Light) & Discover (Hot Topics first) & Post Detail (Red Envelope + Mini-App)
            runDesktopComposeUiTest(width = 390, height = 844) {
                isAndroidRuntimeOverrideForTest = true
                AppAppearance.selectAppearance("dark")
                setContent { LinDoApp(systemAnimationsEnabled = false) }
                waitForText("周末福利：LDC 积分红包", substring = true)
                waitForTag("pinned_badge_pill")
                captureVerificationScreenshot("mobile-home-dark")

                edt { AppAppearance.selectAppearance("light") }
                waitForIdle()
                captureVerificationScreenshot("mobile-home-light")

                edt { AppAppearance.selectAppearance("dark") }
                waitForIdle()
                edt { onNodeWithText("发现").performClick() }
                waitForTag("discover_hot_topics_section")
                waitForText("接码平台大全分享推荐", substring = true)
                captureVerificationScreenshot("mobile-discover-hot-first")

                edt { onNodeWithText("首页").performClick() }
                waitForText("周末福利：LDC 积分红包", substring = true)
                edt { onNodeWithText("周末福利：LDC 积分红包", substring = true).performClick() }
                waitForTag("forum_special_embed_card_red_envelope")
                waitForTag("forum_special_embed_card_mini_app")
                captureVerificationScreenshot("mobile-post-red-envelope-miniapp")
            }

            // 2. Mobile Compact BottomSheet WebView chrome
            runDesktopComposeUiTest(width = 390, height = 844) {
                isAndroidRuntimeOverrideForTest = true
                AppAppearance.selectAppearance("dark")
                setContent {
                    val palette = buildLinDoPalette(isDark = true)
                    androidx.compose.runtime.CompositionLocalProvider(LocalPalette provides palette) {
                        Box(Modifier.fillMaxSize().background(palette.canvas)) {
                            VerificationModalScaffold(
                                purpose = WebPagePurpose.BROWSE,
                                host = "credit.linux.do",
                                toolbarTitle = "LDC 积分红包",
                                compactSheet = true,
                                canGoBack = true,
                                onGoBack = {},
                                onOpenExternal = {},
                                onReload = {},
                                onDismiss = {}
                            ) {
                                Box(
                                    modifier = Modifier.fillMaxSize().background(palette.cardSurface).padding(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text("LDC 积分红包 · 轻量半屏页", color = palette.inkPrimary, fontSize = 16.sp)
                                        Text("credit.linux.do/redenvelope/777", color = palette.inkTertiary, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
                waitForTag(VerificationModalTestTags.COMPACT_SHEET)
                captureVerificationScreenshot("mobile-compact-bottomsheet-webview")
            }

            // 3. Wide-Screen Split View, Feed-Only Centered, Reader-Only Centered, and Wide Discover
            do_.linux.lindo.core.network.NetworkPolicyEngine.resetForTesting()
            runDesktopComposeUiTest(width = 1280, height = 840) {
                isAndroidRuntimeOverrideForTest = false
                AppAppearance.selectAppearance("dark")
                setContent { LinDoApp(systemAnimationsEnabled = false) }
                waitForText("周末福利：LDC 积分红包", substring = true)
                edt { onNodeWithText("周末福利：LDC 积分红包", substring = true).performClick() }
                waitForTag("forum_special_embed_card_red_envelope")
                captureVerificationScreenshot("wide-split-view")

                edt { onNodeWithContentDescription("收起阅读区").performClick() }
                waitForContentDescription("展开阅读区")
                captureVerificationScreenshot("wide-feed-only-centered")

                edt { onNodeWithContentDescription("展开阅读区").performClick() }
                waitForContentDescription("收起阅读区")
                edt { onNodeWithContentDescription("收起话题列表").performClick() }
                waitForContentDescription("展开话题列表")
                captureVerificationScreenshot("wide-reader-only-centered")

                edt { onNodeWithContentDescription("展开话题列表").performClick() }
                waitForContentDescription("收起话题列表")
                edt { onNodeWithText("发现").performClick() }
                waitForTag("discover_hot_topics_section")
                waitForText("接码平台大全分享推荐", substring = true, timeoutMillis = 8_000L)
                captureVerificationScreenshot("wide-discover-hot-first")
            }
        } finally {
            AppAppearance.selectAppearance(prevAppearance)
        }
    }
}
