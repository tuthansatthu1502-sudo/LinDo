package do_.linux.lindo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import do_.linux.lindo.MacBrowserTransport
import do_.linux.lindo.core.connect.ScreenTrackEngine
import do_.linux.lindo.core.connect.UserPresenceService
import do_.linux.lindo.core.model.PostItemModel
import do_.linux.lindo.core.model.TopicSummary
import do_.linux.lindo.core.model.TopicUser
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.ui.components.LocalLinDoListScrolling
import do_.linux.lindo.ui.components.SmartAvatar
import do_.linux.lindo.ui.components.UserTitleTag
import javax.swing.SwingUtilities
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class CpuOptimizationUiRegressionTest {

    private fun <T> edt(block: () -> T): T {
        if (SwingUtilities.isEventDispatchThread()) return block()
        var result: Result<T>? = null
        SwingUtilities.invokeAndWait { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    @BeforeTest
    fun reset() {
        ScreenTrackEngine.resetForTest()
        LinuxDoRepository.clearAllLocalCaches()
        UserPresenceService.setAppForeground(true)
    }

    @AfterTest
    fun cleanup() {
        reset()
    }

    @Test
    fun idleLoadingFooterHasNoContinuousRecompositionAndSupportsRefreshState() = runDesktopComposeUiTest(width = 420, height = 240) {
        var isRefreshingAtEnd by mutableStateOf(false)
        var footerWrapperRecompositions = 0

        setContent {
            val palette = buildLinDoPalette(true, BrandThemeOption.OFFICIAL_GOLD)
            CompositionLocalProvider(LocalPalette provides palette, LocalLinDoAnimations provides true) {
                MaterialTheme(colorScheme = buildMaterialSchemeFromPalette(palette)) {
                    Column(Modifier.fillMaxSize().background(palette.canvas)) {
                        SideEffect { footerWrapperRecompositions++ }
                        LinearPulseLoadingFooter(
                            isLoadingMore = false,
                            hasMore = false,
                            loadedCount = 12,
                            autoLoadWhenVisible = false,
                            doneText = "已加载全部",
                            onRefreshAtEnd = {},
                            isRefreshingAtEnd = isRefreshingAtEnd,
                            onLoadMore = {}
                        )
                    }
                }
            }
        }

        // waitForIdle() finishes promptly only when no infinite transition is ticking at rest
        waitForIdle()
        onNodeWithText("已加载全部").assertIsDisplayed()
        val baseline = footerWrapperRecompositions

        mainClock.autoAdvance = false
        mainClock.advanceTimeBy(2_000L)
        mainClock.advanceTimeByFrame()
        assertEquals(baseline, footerWrapperRecompositions, "Idle footer must not recompose over time")

        edt { isRefreshingAtEnd = true }
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeByFrame()
        onNodeWithText("正在检查新回复…").assertIsDisplayed()
    }

    @Test
    fun smartAvatarAndHolographicTitleRenderStaticallyWithoutIdleAnimation() = runDesktopComposeUiTest(width = 420, height = 280) {
        var darkTheme by mutableStateOf(true)
        var containerRecompositions = 0

        setContent {
            val palette = buildLinDoPalette(darkTheme, BrandThemeOption.OFFICIAL_GOLD)
            CompositionLocalProvider(LocalPalette provides palette, LocalLinDoAnimations provides true) {
                MaterialTheme(colorScheme = buildMaterialSchemeFromPalette(palette)) {
                    Column(Modifier.fillMaxSize().background(palette.canvas)) {
                        SideEffect { containerRecompositions++ }
                        Row {
                            SmartAvatar(
                                username = "neo",
                                avatarTemplate = null,
                                animatedAvatar = null,
                                size = 40.dp,
                                enableAnimations = true
                            )
                            SmartAvatar(
                                username = "merchant_user",
                                avatarTemplate = null,
                                animatedAvatar = null,
                                primaryGroupName = "g-merchant",
                                size = 40.dp,
                                enableAnimations = true
                            )
                            UserTitleTag(title = "种子用户", animatePostTitle = true)
                            UserTitleTag(title = "认证商家", merchantGroupTitle = true)
                        }
                    }
                }
            }
        }

        // Completes without hanging -> confirms zero idle rememberInfiniteTransition on glow / holographic title
        waitForIdle()
        onNodeWithText("种子用户").assertIsDisplayed()
        onNodeWithText("认证商家").assertIsDisplayed()
        val darkBaseline = containerRecompositions

        mainClock.autoAdvance = false
        mainClock.advanceTimeBy(2_000L)
        mainClock.advanceTimeByFrame()
        assertEquals(darkBaseline, containerRecompositions, "Static glow & holographic title must not tick idle recompositions")

        mainClock.autoAdvance = true
        edt { darkTheme = false }
        waitForIdle()
        onNodeWithText("种子用户").assertIsDisplayed()
    }

    @Test
    fun floorReadStateDerivedStateScopesRecompositionToAffectedItemsOnly() = runDesktopComposeUiTest(width = 420, height = 360) {
        val topicA = TopicSummary(
            id = 5101,
            title = "Topic A",
            originalPoster = TopicUser(id = 1, username = "alice"),
            postsCount = 2,
            highestPostNumber = 2,
            unseen = true,
            unreadPosts = 0
        )
        val topicB = TopicSummary(
            id = 5102,
            title = "Topic B",
            originalPoster = TopicUser(id = 2, username = "bob"),
            postsCount = 2,
            highestPostNumber = 2,
            unseen = true,
            unreadPosts = 0
        )
        val floor1 = PostItemModel(id = 6001, postNumber = 1, userId = 1, username = "alice", cookedHtml = "<p>1</p>", isRead = false)
        val floor2 = PostItemModel(id = 6002, postNumber = 2, userId = 2, username = "bob", cookedHtml = "<p>2</p>", isRead = false)

        var topicARecompositions = 0
        var topicBRecompositions = 0
        var floor1Recompositions = 0
        var floor2Recompositions = 0

        var topicAUnread = true
        var topicADimmed = false
        var topicBUnread = true
        var floor1Unread = true
        var floor2Unread = true

        setContent {
            val palette = buildLinDoPalette(true, BrandThemeOption.OFFICIAL_GOLD)
            CompositionLocalProvider(LocalPalette provides palette, LocalLinDoAnimations provides false) {
                MaterialTheme(colorScheme = buildMaterialSchemeFromPalette(palette)) {
                    Column(Modifier.fillMaxSize().background(palette.canvas)) {
                        ScopedTopicReadProbe(topicA) { unread, dimmed ->
                            topicAUnread = unread
                            topicADimmed = dimmed
                            topicARecompositions++
                        }
                        ScopedTopicReadProbe(topicB) { unread, _ ->
                            topicBUnread = unread
                            topicBRecompositions++
                        }
                        ScopedFloorReadProbe(topicA.id, floor1) { unread ->
                            floor1Unread = unread
                            floor1Recompositions++
                        }
                        ScopedFloorReadProbe(topicA.id, floor2) { unread ->
                            floor2Unread = unread
                            floor2Recompositions++
                        }
                    }
                }
            }
        }

        waitForIdle()
        val topicABase = topicARecompositions
        val topicBBase = topicBRecompositions
        val floor1Base = floor1Recompositions
        val floor2Base = floor2Recompositions
        assertTrue(topicAUnread)
        assertTrue(topicBUnread)
        assertTrue(floor1Unread)
        assertTrue(floor2Unread)

        edt {
            ScreenTrackEngine.onTopicEntered(topicA.id, initialVisiblePosts = setOf(1), nowMs = 1_000L)
            ScreenTrackEngine.tickAndEnqueue(nowMs = 2_200L)
        }
        waitForIdle()

        assertFalse(topicAUnread, "Topic A must become read after visiting floor 1")
        assertTrue(topicADimmed, "Topic A must become dimmed once unseen clears")
        assertFalse(floor1Unread, "Floor 1 must become locally viewed")
        assertTrue(topicBUnread, "Topic B must remain unread")
        assertTrue(floor2Unread, "Floor 2 must remain unread")

        assertTrue(topicARecompositions > topicABase, "Affected topic row must recompose")
        assertTrue(floor1Recompositions > floor1Base, "Affected floor must recompose")
        assertEquals(topicBBase, topicBRecompositions, "Unrelated topic row must NOT recompose on global localReadVersion tick")
        assertEquals(floor2Base, floor2Recompositions, "Unrelated floor must NOT recompose on global localReadVersion tick")
    }

    @Test
    fun listScrollingProviderIsolatesOuterContainerFromListScrollState() = runDesktopComposeUiTest(width = 360, height = 300) {
        var outerRecompositions = 0
        var sawScrollingTrue = false
        var observedScrolling = false
        lateinit var scrollScope: CoroutineScope
        lateinit var capturedListState: androidx.compose.foundation.lazy.LazyListState

        setContent {
            val listState = rememberLazyListState()
            capturedListState = listState
            scrollScope = rememberCoroutineScope()
            SideEffect { outerRecompositions++ }
            ListScrollingProvider(listState) {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    items(40) { idx ->
                        val scrolling = LocalLinDoListScrolling.current
                        if (scrolling) sawScrollingTrue = true
                        observedScrolling = scrolling
                        Text("row-$idx", modifier = Modifier.height(48.dp))
                    }
                }
            }
        }

        waitForIdle()
        assertEquals(1, outerRecompositions)
        assertFalse(observedScrolling)

        mainClock.autoAdvance = false
        edt { scrollScope.launch { capturedListState.animateScrollToItem(20) } }
        repeat(15) {
            mainClock.advanceTimeByFrame()
        }
        mainClock.autoAdvance = true
        waitForIdle()

        assertTrue(sawScrollingTrue, "Expected animated scroll to toggle LocalLinDoListScrolling to true")
        assertFalse(observedScrolling, "Expected LocalLinDoListScrolling to settle back to false")
        assertEquals(1, outerRecompositions, "Outer pane must NOT recompose when LazyListState.isScrollInProgress toggles")
    }

    @Test
    fun macBrowserQuietScriptGuardsLoginAndChallengePages() {
        val script = MacBrowserTransport.QUIET_HIDDEN_DOCUMENT_JS
        assertTrue(script.contains("location.origin !== 'https://linux.do'"))
        assertTrue(script.contains("/login"))
        assertTrue(script.contains("/user-api-key/new"))
        assertTrue(script.contains("cf-turnstile"))
        assertTrue(script.contains("MessageBus.stop"))
    }
}

@Composable
private fun ScopedTopicReadProbe(
    topic: TopicSummary,
    onComposed: (Boolean, Boolean) -> Unit
) {
    val unread = rememberTopicUnreadInFeed(topic)
    val dimmed = rememberTopicReadDimmedInFeed(topic)
    SideEffect { onComposed(unread, dimmed) }
    Text("${topic.id}:$unread:$dimmed")
}

@Composable
private fun ScopedFloorReadProbe(
    topicId: Int,
    post: PostItemModel,
    onComposed: (Boolean) -> Unit
) {
    val unread = rememberFloorUnread(topicId, post, isAuthorized = true)
    SideEffect { onComposed(unread) }
    Text("F${post.postNumber}:$unread")
}
