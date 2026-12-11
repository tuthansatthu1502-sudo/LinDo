package do_.linux.lindo.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import do_.linux.lindo.core.compose.ComposerAction
import do_.linux.lindo.core.compose.LocalComposerDrafts
import do_.linux.lindo.core.connect.ScreenTrackEngine
import do_.linux.lindo.core.connect.UserPresenceService
import do_.linux.lindo.core.network.AuthenticatedUserProfile
import do_.linux.lindo.core.network.CookieSentinel
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.network.QrLoginManager
import do_.linux.lindo.core.network.SavedAccounts
import do_.linux.lindo.core.network.UserApiKeyAuthManager
import java.net.URI
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import javax.swing.SwingUtilities
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Targeted Compose UI regressions for:
 * 1. Issue #7: Foldable / wide-screen split-divider RIGHT & LEFT drag smoothness (with animations enabled!),
 *    no mid-drag unmounting, reliable persistence on drag end/cancel, cold-restart restoration,
 *    and continued collapse/expand + double-tap reset behavior.
 * 2. Compose editor performance: SOURCE mode never mounts/parses Markdown AST preview,
 *    continuous typing in ComposerSheet / LinDoMarkdownWorkbench does not recompose outer wrappers,
 *    and Undo/Redo + Markdown toolbar + Preview switch stay 100% accurate.
 */
@OptIn(ExperimentalTestApi::class)
class FoldableSplitDragAndEditorPerfUiTest {

    @BeforeTest
    fun setUp() {
        resetGlobals()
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
        UserApiKeyAuthManager.uiEnableAnimations = true
        UserApiKeyAuthManager.clearExpiredSessionNotice()
        UserApiKeyAuthManager.logout()
        SavedAccounts.configure(null) {}
        do_.linux.lindo.core.network.NetworkPolicyEngine.resetForTesting()
        CookieSentinel.clearAll()
        LocalComposerDrafts.onPersist = null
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
            path.endsWith("/latest.json") -> 200 to buildJsonObject {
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
                        add(buildJsonObject {
                            put("id", 910)
                            put("title", "折叠屏分栏拖拽与持久化回归帖")
                            put("slug", "topic-910")
                            put("posts_count", 2)
                            put("reply_count", 1)
                            put("views", 99)
                            put("category_id", 4)
                            put("pinned", false)
                            putJsonArray("posters") {
                                add(buildJsonObject {
                                    put("user_id", 1)
                                    put("description", "Original Poster")
                                })
                            }
                        })
                    }
                }
            }.toString()
            path.matches(Regex(".*/t/\\d+\\.json")) -> 200 to buildJsonObject {
                put("id", 910)
                put("title", "折叠屏分栏拖拽与持久化回归帖")
                put("posts_count", 1)
                put("views", 99)
                put("category_id", 4)
                putJsonObject("post_stream") {
                    putJsonArray("stream") { add(JsonPrimitive(2001)) }
                    putJsonArray("posts") {
                        add(buildJsonObject {
                            put("id", 2001)
                            put("post_number", 1)
                            put("username", "lucas")
                            put("name", "Lucas")
                            put("avatar_template", "/user_avatar/linux.do/lucas/{size}/1.png")
                            put("cooked", "<p>折叠屏分栏拖拽验证正文内容。</p>")
                            put("created_at", "2026-12-10T09:00:00.000Z")
                        })
                    }
                }
            }.toString()
            path.contains("/drafts/") -> 200 to """{"draft":null,"draft_sequence":1}"""
            path.endsWith("/notifications.json") -> 200 to """{"notifications":[]}"""
            path.endsWith("/categories.json") || path.endsWith("/site.json") -> 200 to """{"categories":[]}"""
            path.endsWith("/session/current.json") -> 200 to """{"current_user":{"id":42,"username":"lucas","name":"Lucas","trust_level":3}}"""
            else -> 200 to "{}"
        }
    }

    @Test
    fun foldableSplitHandleDragsRightAndLeftSmoothlyWithAnimationsEnabledAndPersistsAcrossRestart() {
        val persistedFractions = CopyOnWriteArrayList<Float>()
        var restartedWidth = 0f
        var rightDraggedWidth = 0f

        runDesktopComposeUiTest(width = 840, height = 760) {
            isAndroidRuntimeOverrideForTest = true
            UserApiKeyAuthManager.uiEnableAnimations = true
            UserApiKeyAuthManager.uiSplitFraction = 0.5f
            UserApiKeyAuthManager.onPersistSplitFraction = { persistedFractions.add(it) }
            UserApiKeyAuthManager.onSessionAuthenticated(
                AuthenticatedUserProfile(userId = 42, username = "lucas", displayName = "Lucas", trustLevel = 3),
                rawCookies = "_t=valid_session_cookie"
            )

            setContent { LinDoApp(systemAnimationsEnabled = true) }
            waitForText("折叠屏分栏拖拽与持久化回归帖")
            // 新用户首次进入宽屏、无打开帖子时右侧阅读区默认收起；手动展开后才出现双栏分割把手
            waitForContentDescription("展开阅读区")
            edt { onNodeWithContentDescription("展开阅读区").performClick() }
            waitForTag("wide_split_resize_handle")

            val initialWidth = edt {
                onNodeWithTag("wide_feed_pane_container").fetchSemanticsNode().boundsInRoot.width
            }
            assertTrue(abs(initialWidth - 419.5f) <= 6f, "Expected ~50% foldable feed width, got $initialWidth")

            // 1. Continuous multi-step RIGHT drag (previously unmounted handle on first >1dp move!)
            edt {
                onNodeWithTag("wide_split_resize_handle").performTouchInput {
                    down(center)
                    repeat(12) {
                        moveBy(Offset(8f, 0f), delayMillis = 16L)
                    }
                    up()
                }
            }
            waitForIdle()

            rightDraggedWidth = edt {
                onNodeWithTag("wide_split_resize_handle").assertIsDisplayed()
                onNodeWithTag("wide_feed_pane_container").fetchSemanticsNode().boundsInRoot.width
            }
            assertTrue(
                rightDraggedWidth >= initialWidth + 50f,
                "Right drag must grow feed width continuously without unmounting (initial=$initialWidth, after=$rightDraggedWidth)"
            )
            assertTrue(
                persistedFractions.isNotEmpty() && persistedFractions.last() > 0.55f,
                "Right drag end must persist updated split fraction > 0.55, got $persistedFractions"
            )
            val persistedAfterRight = persistedFractions.last()
            assertEquals(persistedAfterRight, UserApiKeyAuthManager.uiSplitFraction, 0.001f)

            // 2. Continuous multi-step LEFT drag
            val persistCountBeforeLeft = persistedFractions.size
            edt {
                onNodeWithTag("wide_split_resize_handle").performTouchInput {
                    down(center)
                    repeat(18) {
                        moveBy(Offset(-10f, 0f), delayMillis = 16L)
                    }
                    up()
                }
            }
            waitForIdle()

            val leftDraggedWidth = edt {
                onNodeWithTag("wide_split_resize_handle").assertIsDisplayed()
                onNodeWithTag("wide_feed_pane_container").fetchSemanticsNode().boundsInRoot.width
            }
            assertTrue(
                leftDraggedWidth <= initialWidth - 40f,
                "Left drag must shrink feed width smoothly (initial=$initialWidth, after=$leftDraggedWidth)"
            )
            assertTrue(
                persistedFractions.size > persistCountBeforeLeft && persistedFractions.last() < 0.46f,
                "Left drag end must persist updated split fraction < 0.46, got $persistedFractions"
            )

            // 3. Collapse right Reader pane & expand back via UI button -> animations work cleanly and preserve dragged width
            val leftPersisted = persistedFractions.last()
            edt { onNodeWithContentDescription("收起阅读区").performClick() }
            waitForContentDescription("展开阅读区")
            edt { onNodeWithContentDescription("展开阅读区").performClick() }
            waitForContentDescription("收起阅读区")
            waitForTag("wide_split_resize_handle")
            val widthAfterExpand = edt {
                onNodeWithTag("wide_feed_pane_container").fetchSemanticsNode().boundsInRoot.width
            }
            assertTrue(
                abs(widthAfterExpand - computeSplitPaneLeftWidthDp(840f, leftPersisted)) <= 4f,
                "Expanding reader must restore persisted split width (expected=${computeSplitPaneLeftWidthDp(840f, leftPersisted)}, got=$widthAfterExpand)"
            )

            // 4. Drag RIGHT again WITHOUT lifting finger, then collapse reader pane mid-drag -> unmount/finally MUST still persist!
            val persistCountBeforeInterrupt = persistedFractions.size
            edt {
                onNodeWithTag("wide_split_resize_handle").performTouchInput {
                    down(center)
                    repeat(14) {
                        moveBy(Offset(10f, 0f), delayMillis = 16L)
                    }
                }
            }
            waitForIdle()
            edt { assertTrue(SplitPaneShortcutBridge.dispatch(foldLeft = false)) }
            waitForContentDescription("展开阅读区")
            assertTrue(
                persistedFractions.size > persistCountBeforeInterrupt && persistedFractions.last() > 0.52f,
                "Mid-drag interruption/unmount must still persist latest dragged fraction, got $persistedFractions"
            )
            val finalPersisted = persistedFractions.last()
            edt { assertTrue(SplitPaneShortcutBridge.dispatch(foldLeft = true)) }
            waitForContentDescription("收起阅读区")
            waitForTag("wide_split_resize_handle")
            val widthAfterInterruptRestore = edt {
                onNodeWithTag("wide_feed_pane_container").fetchSemanticsNode().boundsInRoot.width
            }
            assertTrue(
                abs(widthAfterInterruptRestore - computeSplitPaneLeftWidthDp(840f, finalPersisted)) <= 4f,
                "Restoring after mid-drag unmount must match persisted width (expected=${computeSplitPaneLeftWidthDp(840f, finalPersisted)}, got=$widthAfterInterruptRestore)"
            )
        }

        // 5. Simulate cold restart with persisted uiSplitFraction -> layout restores exact dragged width
        val savedFraction = persistedFractions.last()
        runDesktopComposeUiTest(width = 840, height = 760) {
            isAndroidRuntimeOverrideForTest = true
            UserApiKeyAuthManager.uiEnableAnimations = true
            UserApiKeyAuthManager.uiSplitFraction = savedFraction
            UserApiKeyAuthManager.onSessionAuthenticated(
                AuthenticatedUserProfile(userId = 42, username = "lucas", displayName = "Lucas", trustLevel = 3),
                rawCookies = "_t=valid_session_cookie"
            )

            setContent { LinDoApp(systemAnimationsEnabled = true) }
            waitForText("折叠屏分栏拖拽与持久化回归帖")
            waitForContentDescription("展开阅读区")
            edt { onNodeWithContentDescription("展开阅读区").performClick() }
            waitForTag("wide_split_resize_handle")

            restartedWidth = edt {
                onNodeWithTag("wide_feed_pane_container").fetchSemanticsNode().boundsInRoot.width
            }
            val expectedWidth = computeSplitPaneLeftWidthDp(840f, savedFraction)
            assertTrue(
                abs(restartedWidth - expectedWidth) <= 4f,
                "Cold restart must restore persisted split width $expectedWidth, got $restartedWidth (fraction=$savedFraction)"
            )

            // 6. Double-tapping split handle resets cleanly to platform default (0.5f on Android) and persists
            val resetPersisted = CopyOnWriteArrayList<Float>()
            UserApiKeyAuthManager.onPersistSplitFraction = { resetPersisted.add(it) }
            edt {
                onNodeWithTag("wide_split_resize_handle").performTouchInput {
                    doubleClick(center)
                }
            }
            waitUntil(timeoutMillis = 3_000L) {
                resetPersisted.isNotEmpty() && abs(resetPersisted.last() - 0.5f) <= 0.005f
            }
            assertEquals(0.5f, UserApiKeyAuthManager.uiSplitFraction, 0.005f)
        }
    }

    private fun loginAsLucasForWideLayout() {
        isAndroidRuntimeOverrideForTest = true
        UserApiKeyAuthManager.uiEnableAnimations = false
        UserApiKeyAuthManager.uiSplitFraction = 0.5f
        UserApiKeyAuthManager.onSessionAuthenticated(
            AuthenticatedUserProfile(userId = 42, username = "lucas", displayName = "Lucas", trustLevel = 3),
            rawCookies = "_t=valid_session_cookie"
        )
    }

    @Test
    fun wideFirstLaunchWithoutTopicDefaultsReaderCollapsedAndSupportsManualExpandCollapseAndShortcut() =
        runDesktopComposeUiTest(width = 840, height = 760) {
            loginAsLucasForWideLayout()
            setContent { LinDoApp(systemAnimationsEnabled = false) }
            waitForText("折叠屏分栏拖拽与持久化回归帖")

            // 1. 新装首次打开：右侧默认收起（只有「展开阅读区」，没有空白占位 / 分割把手），返回键不被空白右栏吞掉
            waitForContentDescription("展开阅读区")
            edt {
                onAllNodesWithContentDescription("收起阅读区").assertCountEquals(0)
                onAllNodesWithText("选一篇帖子，开始阅读").assertCountEquals(0)
                onAllNodesWithTag("wide_split_resize_handle").assertCountEquals(0)
            }
            waitForIdle()
            assertTrue(!edt { BackNavigationBridge.dispatchBack() }, "Default-collapsed empty reader must not swallow system Back")

            // 2. 手动展开 -> 显示空态占位 + 分割把手；再次手动收起
            edt { onNodeWithContentDescription("展开阅读区").performClick() }
            waitForContentDescription("收起阅读区")
            waitForTag("wide_split_resize_handle")
            waitForText("选一篇帖子，开始阅读")
            edt { onNodeWithContentDescription("收起阅读区").performClick() }
            waitForContentDescription("展开阅读区")

            // 3. 用户主动收起后，返回键恢复双栏（保留原有手动收起语义）
            waitForIdle()
            assertTrue(edt { BackNavigationBridge.dispatchBack() })
            waitForContentDescription("收起阅读区")

            // 4. Cmd/Ctrl + → 收起、Cmd/Ctrl + ← 展开
            edt { assertTrue(SplitPaneShortcutBridge.dispatch(foldLeft = false)) }
            waitForContentDescription("展开阅读区")
            edt { assertTrue(SplitPaneShortcutBridge.dispatch(foldLeft = true)) }
            waitForContentDescription("收起阅读区")
        }

    @Test
    fun collapsedDefaultReaderAutoExpandsWhenAnyTopicIsOpenedAndRecollapsesWhenLastTopicClosed() =
        runDesktopComposeUiTest(width = 840, height = 760) {
            loginAsLucasForWideLayout()
            setContent { LinDoApp(systemAnimationsEnabled = false) }
            waitForText("折叠屏分栏拖拽与持久化回归帖")
            waitForContentDescription("展开阅读区")

            edt { onNodeWithText("折叠屏分栏拖拽与持久化回归帖").performClick() }
            waitForText("折叠屏分栏拖拽验证正文内容。", substring = true)
            waitForContentDescription("收起阅读区")
            waitForTag("wide_split_resize_handle")

            // 关闭最后一个打开的帖子 -> 空右栏重新默认收起，仍可手动展开
            waitForContentDescription("关闭当前帖子")
            edt { onNodeWithContentDescription("关闭当前帖子").performClick() }
            waitForContentDescription("展开阅读区")
            edt {
                onAllNodesWithContentDescription("收起阅读区").assertCountEquals(0)
                onAllNodesWithText("选一篇帖子，开始阅读").assertCountEquals(0)
            }
            edt { onNodeWithContentDescription("展开阅读区").performClick() }
            waitForText("选一篇帖子，开始阅读")
        }

    @Test
    fun autoOpenFirstTopicStillOpensFirstTopicAndExpandsReaderOnColdStartUntilUserCollapsesManually() =
        runDesktopComposeUiTest(width = 840, height = 760) {
            val saved = CommunityCustomization.preferences
            try {
                CommunityCustomization.update(saved.copy(autoOpenFirstTopic = true))
                loginAsLucasForWideLayout()
                setContent { LinDoApp(systemAnimationsEnabled = false) }

                waitForText("折叠屏分栏拖拽验证正文内容。", substring = true)
                waitForContentDescription("收起阅读区")
                edt { onAllNodesWithContentDescription("展开阅读区").assertCountEquals(0) }

                // 用户主动手动收起后不再被「自动打开首帖」重新弹开
                edt { onNodeWithContentDescription("收起阅读区").performClick() }
                waitForContentDescription("展开阅读区")
                waitForIdle()
                edt { onAllNodesWithContentDescription("收起阅读区").assertCountEquals(0) }
            } finally {
                edt { CommunityCustomization.update(saved) }
            }
        }

    @Test
    fun composerTypingInSourceModeSkipsPreviewAndParentRecompositionsAndPreservesUndoAndPreview() =
        runDesktopComposeUiTest(width = 520, height = 760) {
            CookieSentinel.ingestRawCookieString("_t=valid_test_token", domain = "linux.do", hostOnly = true)
            UserApiKeyAuthManager.onSessionAuthenticated(
                AuthenticatedUserProfile(userId = 42, username = "lucas", displayName = "Lucas", trustLevel = 3),
                rawCookies = "_t=valid_test_token"
            )
            val parentRecomposeCount = AtomicInteger(0)
            var latestBody = ""

            setContent {
                val palette = buildLinDoPalette(isDark = false, option = BrandThemeOption.OFFICIAL_GOLD)
                CompositionLocalProvider(
                    LocalPalette provides palette,
                    LocalLinDoAnimations provides false
                ) {
                    MaterialTheme(colorScheme = buildMaterialSchemeFromPalette(palette)) {
                        SideEffect { parentRecomposeCount.incrementAndGet() }
                        LinDoMarkdownWorkbench(
                            rawValue = "",
                            externalRawSyncVersion = 0,
                            onRawValueChange = { latestBody = it },
                            placeholder = "输入正文内容",
                            fillAvailableHeight = true,
                            dockAtBottom = true
                        )
                    }
                }
            }
            waitForIdle()
            val baselineRecomposes = parentRecomposeCount.get()

            // Type 10 separate chunks in SOURCE mode -> parent host must NEVER recompose and preview never mounts
            for (i in 1..10) {
                edt { onNode(hasSetTextAction()).performTextInput("第${i}段") }
            }
            waitForIdle()

            assertEquals(
                baselineRecomposes,
                parentRecomposeCount.get(),
                "Typing in SOURCE mode must not trigger parent recompositions"
            )
            assertTrue(latestBody.contains("第1段") && latestBody.contains("第10段"))

            // Undo & Redo work cleanly after typing
            edt { onNodeWithContentDescription("撤销").performClick() }
            waitForIdle()
            assertTrue(!latestBody.contains("第10段"), "Undo must revert the last typed edit (body=$latestBody)")
            edt { onNodeWithContentDescription("重做").performClick() }
            waitForIdle()
            assertTrue(latestBody.contains("第10段"), "Redo must restore the reverted edit (body=$latestBody)")

            // Formatting insertion + switching to PREVIEW renders Markdown accurately
            edt { onNode(hasSetTextAction()).performTextReplacement("**重点预览内容**") }
            waitForIdle()
            edt { onNodeWithContentDescription("预览").performClick() }
            waitUntil(timeoutMillis = 3_000L) {
                edt { onAllNodesWithText("重点预览内容", substring = true).fetchSemanticsNodes().isNotEmpty() }
            }
            edt { onNodeWithContentDescription("继续编辑").performClick() }
            waitForIdle()
            edt { onNode(hasSetTextAction()).assertTextContains("**重点预览内容**") }
        }

    @Test
    fun composerSheetTypingUpdatesLocalDraftAndRendersPreviewOnlyOnDemand() =
        runDesktopComposeUiTest(width = 520, height = 780) {
            CookieSentinel.ingestRawCookieString("_t=valid_test_token", domain = "linux.do", hostOnly = true)
            UserApiKeyAuthManager.onSessionAuthenticated(
                AuthenticatedUserProfile(userId = 42, username = "lucas", displayName = "Lucas", trustLevel = 3),
                rawCookies = "_t=valid_test_token"
            )
            setContent {
                val palette = buildLinDoPalette(isDark = false, option = BrandThemeOption.OFFICIAL_GOLD)
                CompositionLocalProvider(
                    LocalPalette provides palette,
                    LocalLinDoAnimations provides false
                ) {
                    MaterialTheme(colorScheme = buildMaterialSchemeFromPalette(palette)) {
                        ComposerSheet(
                            action = ComposerAction.REPLY,
                            topicId = 910,
                            topicTitle = "折叠屏分栏拖拽与持久化回归帖",
                            onDismiss = {},
                            onPublished = {}
                        )
                    }
                }
            }

            waitUntil(timeoutMillis = 5_000L) {
                edt { onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
            }
            waitForIdle()

            // Continuous typing in SOURCE mode updates local draft without mounting preview UI
            val field = onNode(hasSetTextAction())
            for (token in listOf("第一句", "，第二句", "，**加粗收尾**")) {
                edt { field.performTextInput(token) }
            }
            waitForIdle()
            assertEquals("第一句，第二句，**加粗收尾**", LocalComposerDrafts.get("lucas", "topic_910")?.raw)
            edt {
                onAllNodesWithText("继续编辑").assertCountEquals(0)
                onNodeWithContentDescription("预览").performClick()
            }
            waitUntil(timeoutMillis = 3_000L) {
                edt { onAllNodesWithText("加粗收尾", substring = true).fetchSemanticsNodes().isNotEmpty() }
            }
            edt { onNodeWithContentDescription("继续编辑").performClick() }
            waitForIdle()
            edt { onNode(hasSetTextAction()).assertTextContains("第一句，第二句，**加粗收尾**") }
        }
}
