package do_.linux.lindo.ui

import androidx.compose.ui.test.*
import do_.linux.lindo.core.compose.LocalComposerDrafts
import do_.linux.lindo.core.connect.ScreenTrackEngine
import do_.linux.lindo.core.connect.UserPresenceService
import do_.linux.lindo.core.network.AuthenticatedUserProfile
import do_.linux.lindo.core.network.CookieSentinel
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.network.SavedAccounts
import do_.linux.lindo.core.network.UserApiKeyAuthManager
import do_.linux.lindo.core.site.TopicLastViewedFloorStore
import java.net.URI
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.SwingUtilities
import kotlin.test.*
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * End-to-end UI regression tests for GitHub #3 ("增加一个历史查看楼层的功能吧"):
 * runs real `LinDoApp` in Android phone layout (`isAndroidRuntimeOverrideForTest = true`)
 * to verify persistent floor recording, cold-restart auto-resume, one-tap "回主楼",
 * settings toggle disabling auto-resume, and graceful 404 fallback when a remembered floor was deleted.
 */
@OptIn(ExperimentalTestApi::class)
class TopicResumeFloorUiRegressionTest {

    private val requestedPaths = CopyOnWriteArrayList<String>()
    private val failTopic9902Floor88 = AtomicBoolean(true)
    private var originalCustomization: CustomizationPreferences = CustomizationPreferences()
    private var originalPlatformOverride: Boolean? = null

    @BeforeTest
    fun setUp() {
        originalCustomization = CommunityCustomization.preferences
        originalPlatformOverride = isAndroidRuntimeOverrideForTest
        isAndroidRuntimeOverrideForTest = true
        requestedPaths.clear()
        failTopic9902Floor88.set(true)
        resetGlobals()
        CommunityCustomization.onPersist = null
        CommunityCustomization.update(CustomizationPreferences(rememberReadingFloor = true))
        UserApiKeyAuthManager.requireBrowserTransportOnly = true
        UserApiKeyAuthManager.webViewHttpExecutor = { url, _, _, _ -> handleHttp(url) }
    }

    @AfterTest
    fun tearDown() {
        resetGlobals()
        CommunityCustomization.onPersist = null
        CommunityCustomization.update(originalCustomization)
        isAndroidRuntimeOverrideForTest = originalPlatformOverride
    }

    private fun resetGlobals() {
        SavedAccounts.resetForTest()
        TopicLastViewedFloorStore.resetForTest()
        UserApiKeyAuthManager.webViewHttpExecutor = null
        UserApiKeyAuthManager.webViewBinaryFetcher = null
        UserApiKeyAuthManager.requireBrowserTransportOnly = false
        UserApiKeyAuthManager.onAuthStateChanged = null
        UserApiKeyAuthManager.clearExpiredSessionNotice()
        UserApiKeyAuthManager.logout()
        CookieSentinel.clearAll()
        LocalComposerDrafts.clearAll()
        LinuxDoRepository.clearUserSessionCaches()
        LinuxDoRepository.clearAllLocalCaches()
        ScreenTrackEngine.resetSessionState()
        UserPresenceService.setAppForeground(true)
    }

    private fun <T> edt(block: () -> T): T {
        if (SwingUtilities.isEventDispatchThread()) return block()
        var result: Result<T>? = null
        SwingUtilities.invokeAndWait { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    private fun signInTestUser() {
        SavedAccounts.configure(null) {}
        UserApiKeyAuthManager.onSessionAuthenticated(
            AuthenticatedUserProfile(
                userId = 88,
                username = "jedilus",
                displayName = "Jedilus",
                trustLevel = 3
            ),
            rawCookies = "_t=valid_resume_test_session"
        )
    }

    @Test
    fun reEnteringTopicAfterColdRestartResumesLastViewedFloorAndBackToTopResetsToFloorOne() {
        var persistedFloors = ""
        TopicLastViewedFloorStore.onPersist = { persistedFloors = it }

        // Session 1: Open Topic #9901, jump to Floor #42, confirm it is recorded and persisted
        runDesktopComposeUiTest(width = 412, height = 915) {
            signInTestUser()
            setContent { LinDoApp(systemAnimationsEnabled = false) }

            waitUntil(timeoutMillis = 10_000L) {
                edt { onAllNodesWithText("历史楼层恢复验证长帖", substring = true).fetchSemanticsNodes().isNotEmpty() }
            }
            edt { onNodeWithText("历史楼层恢复验证长帖").performClick() }
            waitUntil(timeoutMillis = 10_000L) {
                edt { onAllNodesWithText("第 1 楼主楼正文内容", substring = true).fetchSemanticsNodes().isNotEmpty() }
            }

            // Use the right-side vertical liquid-glass floor rail to jump directly to Floor #42
            edt { onNodeWithText("1 / 60 楼").performClick() }
            waitUntil(timeoutMillis = 5_000L) {
                edt { onAllNodesWithTag("vertical_floor_nav_input").fetchSemanticsNodes().isNotEmpty() }
            }
            edt { onNodeWithTag("vertical_floor_nav_input").performTextReplacement("42") }
            waitUntil(timeoutMillis = 5_000L) {
                edt { onAllNodesWithTag("vertical_floor_nav_go_btn").fetchSemanticsNodes().isNotEmpty() }
            }
            edt { onNodeWithTag("vertical_floor_nav_go_btn").performClick() }

            waitUntil(timeoutMillis = 10_000L) {
                edt { onAllNodesWithText("第 42 楼核心讨论回复", substring = true).fetchSemanticsNodes().isNotEmpty() }
            }
            // Wait until the debounced reader floor tracker records and flushes Floor #42
            waitUntil(timeoutMillis = 5_000L) {
                TopicLastViewedFloorStore.get(9901) == 42
            }
            TopicLastViewedFloorStore.flushPendingPersist()
            assertTrue(
                persistedFloors.contains("9901:42"),
                "Expected persisted floor snapshot to contain 9901:42, got '$persistedFloors'"
            )
        }

        // Simulate full cold app restart: clear all in-memory caches and restore ONLY the persisted floor string
        LinuxDoRepository.clearAllLocalCaches()
        ScreenTrackEngine.resetSessionState()
        TopicLastViewedFloorStore.resetForTest()
        TopicLastViewedFloorStore.restore(persistedFloors)
        TopicLastViewedFloorStore.onPersist = { persistedFloors = it }
        requestedPaths.clear()

        // Session 2: Fresh LinDoApp opens Topic #9901 -> automatically loads /t/9901/42.json and shows resume pill
        runDesktopComposeUiTest(width = 412, height = 915) {
            signInTestUser()
            setContent { LinDoApp(systemAnimationsEnabled = false) }

            waitUntil(timeoutMillis = 10_000L) {
                edt { onAllNodesWithText("历史楼层恢复验证长帖", substring = true).fetchSemanticsNodes().isNotEmpty() }
            }
            edt { onNodeWithText("历史楼层恢复验证长帖").performClick() }

            waitUntil(timeoutMillis = 10_000L) {
                edt { onAllNodesWithText("第 42 楼核心讨论回复", substring = true).fetchSemanticsNodes().isNotEmpty() }
            }
            assertTrue(
                requestedPaths.any { it == "/t/9901/42.json" },
                "Expected cold-restart open to fetch /t/9901/42.json, actual requests: $requestedPaths"
            )
            edt {
                onNodeWithTag("topic_resume_floor_pill").assertIsDisplayed()
                onNodeWithText("已定位到上次查看的第 42 楼").assertIsDisplayed()
                onNodeWithText("42 / 60 楼").assertIsDisplayed()
            }
            captureVerificationScreenshot("mobile-issue3-resume-floor-42")

            // Re-entering the same topic at Floor #42 within 90s must hit topicDetailUiCache
            // with ZERO extra HTTP fetches (preventing 429 regression from repeat opens).
            val fetchesBeforeBack = requestedPaths.count { it.startsWith("/t/9901") }
            edt { onNodeWithContentDescription("返回").performClick() }
            waitUntil(timeoutMillis = 5_000L) {
                edt { onAllNodesWithText("历史楼层恢复验证长帖", substring = true).fetchSemanticsNodes().isNotEmpty() }
            }
            edt { onNodeWithText("历史楼层恢复验证长帖").performClick() }
            waitUntil(timeoutMillis = 5_000L) {
                edt { onAllNodesWithText("第 42 楼核心讨论回复", substring = true).fetchSemanticsNodes().isNotEmpty() }
            }
            assertEquals(
                fetchesBeforeBack,
                requestedPaths.count { it.startsWith("/t/9901") },
                "Re-opening topic at remembered floor #42 within 90s must reuse topicDetailUiCache without extra HTTP requests"
            )

            edt {
                onNodeWithTag("topic_resume_floor_pill").assertIsDisplayed()
                onNodeWithTag("topic_resume_back_to_top_btn").assertIsDisplayed().performClick()
            }

            // Tapping "回主楼" jumps back to Floor #1, dismisses pill, and records Floor #1
            waitUntil(timeoutMillis = 10_000L) {
                edt { onAllNodesWithText("第 1 楼主楼正文内容", substring = true).fetchSemanticsNodes().isNotEmpty() }
            }
            edt {
                onAllNodesWithTag("topic_resume_floor_pill").assertCountEquals(0)
                onNodeWithText("1 / 60 楼").assertIsDisplayed()
            }
            captureVerificationScreenshot("mobile-issue3-back-to-top-floor-1")
            waitUntil(timeoutMillis = 5_000L) {
                TopicLastViewedFloorStore.get(9901) == 1
            }
        }
    }

    @Test
    fun disablingRememberReadingFloorOpensAtFloorOneWithoutResumePill() {
        TopicLastViewedFloorStore.record(9901, 42)
        CommunityCustomization.update(CustomizationPreferences(rememberReadingFloor = false))

        runDesktopComposeUiTest(width = 412, height = 915) {
            signInTestUser()
            setContent { LinDoApp(systemAnimationsEnabled = false) }

            waitUntil(timeoutMillis = 10_000L) {
                edt { onAllNodesWithText("历史楼层恢复验证长帖", substring = true).fetchSemanticsNodes().isNotEmpty() }
            }
            edt { onNodeWithText("历史楼层恢复验证长帖").performClick() }

            waitUntil(timeoutMillis = 10_000L) {
                edt { onAllNodesWithText("第 1 楼主楼正文内容", substring = true).fetchSemanticsNodes().isNotEmpty() }
            }
            assertFalse(
                requestedPaths.any { it == "/t/9901/42.json" },
                "Must not request remembered floor when rememberReadingFloor=false, actual: $requestedPaths"
            )
            edt { onAllNodesWithTag("topic_resume_floor_pill").assertCountEquals(0) }
        }
    }

    @Test
    fun deletedRememberedFloorFallsBackCleanlyToFloorOneAndPurgesStaleHistory() {
        TopicLastViewedFloorStore.record(9902, 88)

        runDesktopComposeUiTest(width = 412, height = 915) {
            signInTestUser()
            setContent { LinDoApp(systemAnimationsEnabled = false) }

            waitUntil(timeoutMillis = 10_000L) {
                edt { onAllNodesWithText("旧楼层已删除容错帖", substring = true).fetchSemanticsNodes().isNotEmpty() }
            }
            edt { onNodeWithText("旧楼层已删除容错帖").performClick() }

            waitUntil(timeoutMillis = 10_000L) {
                edt { onAllNodesWithText("容错帖第 1 楼正常显示", substring = true).fetchSemanticsNodes().isNotEmpty() }
            }
            assertTrue(
                requestedPaths.any { it == "/t/9902/88.json" },
                "Expected initial attempt on remembered floor /t/9902/88.json, actual: $requestedPaths"
            )
            assertTrue(
                requestedPaths.any { it == "/t/9902.json" },
                "Expected graceful fallback to /t/9902.json after 404, actual: $requestedPaths"
            )
            // Stale deleted floor 88 must be removed (or replaced by 1 once viewport settles)
            assertNotEquals(88, TopicLastViewedFloorStore.get(9902))
        }
    }

    private fun handleHttp(rawUrl: String): Pair<Int, String> {
        val path = URI(rawUrl).path ?: "/"
        requestedPaths.add(path)
        val nowIso = "2026-12-10T04:00:00.000Z"
        return when {
            path == "/session/current.json" -> 200 to buildJsonObject {
                putJsonObject("current_user") {
                    put("id", 88); put("username", "jedilus"); put("name", "Jedilus")
                    put("trust_level", 3); put("unread_notifications", 0)
                }
            }.toString()

            path == "/categories.json" || path == "/site.json" -> 200 to buildJsonObject {
                putJsonObject("category_list") {
                    putJsonArray("categories") {
                        add(buildJsonObject {
                            put("id", 11); put("name", "开发调优"); put("slug", "develop")
                            put("color", "22C55E"); put("read_restricted", false)
                        })
                    }
                }
            }.toString()

            path == "/latest.json" -> 200 to buildJsonObject {
                putJsonArray("users") {
                    add(buildJsonObject {
                        put("id", 10); put("username", "author_op"); put("name", "楼主")
                        put("avatar_template", "/letter_avatar_proxy/v4/letter/a/3b82f6/{size}.png")
                    })
                }
                putJsonObject("topic_list") {
                    putJsonArray("topics") {
                        add(buildJsonObject {
                            put("id", 9901); put("title", "历史楼层恢复验证长帖"); put("fancy_title", "历史楼层恢复验证长帖")
                            put("category_id", 11); put("posts_count", 60); put("highest_post_number", 60)
                            put("reply_count", 59); put("views", 1200); put("like_count", 88)
                            put("created_at", nowIso); put("last_posted_at", nowIso)
                            putJsonArray("posters") { add(buildJsonObject { put("extras", "latest"); put("user_id", 10) }) }
                        })
                        add(buildJsonObject {
                            put("id", 9902); put("title", "旧楼层已删除容错帖"); put("fancy_title", "旧楼层已删除容错帖")
                            put("category_id", 11); put("posts_count", 10); put("highest_post_number", 100)
                            put("reply_count", 9); put("views", 320); put("like_count", 12)
                            put("created_at", nowIso); put("last_posted_at", nowIso)
                            putJsonArray("posters") { add(buildJsonObject { put("extras", "latest"); put("user_id", 10) }) }
                        })
                    }
                }
            }.toString()

            path == "/t/9901/42.json" -> 200 to buildTopic9901Json(nowIso, windowFloors = (42..52).toList())
            path == "/t/9901/1.json" || path == "/t/9901.json" ->
                200 to buildTopic9901Json(nowIso, windowFloors = (1..12).toList())

            path == "/t/9902/88.json" && failTopic9902Floor88.get() ->
                404 to """{"errors":["该页面不存在或为私有页面。"],"error_type":"not_found"}"""

            path == "/t/9902.json" || path == "/t/9902/1.json" -> 200 to buildJsonObject {
                put("id", 9902); put("title", "旧楼层已删除容错帖"); put("category_id", 11)
                put("posts_count", 10); put("highest_post_number", 10); put("views", 320); put("like_count", 12)
                putJsonObject("details") {
                    put("notification_level", 1)
                    putJsonObject("created_by") { put("id", 10); put("username", "author_op") }
                }
                putJsonObject("post_stream") {
                    putJsonArray("stream") { add(JsonPrimitive(990201)) }
                    putJsonArray("posts") {
                        add(buildJsonObject {
                            put("id", 990201); put("topic_id", 9902); put("post_number", 1); put("user_id", 10)
                            put("username", "author_op"); put("name", "楼主")
                            put("cooked", "<p>容错帖第 1 楼正常显示</p>")
                            put("post_type", 1); put("created_at", nowIso)
                        })
                    }
                }
            }.toString()

            else -> 200 to "{}"
        }
    }

    private fun buildTopic9901Json(nowIso: String, windowFloors: List<Int>): String = buildJsonObject {
        put("id", 9901); put("title", "历史楼层恢复验证长帖"); put("category_id", 11)
        put("posts_count", 60); put("highest_post_number", 60); put("views", 1200); put("like_count", 88)
        putJsonObject("details") {
            put("notification_level", 1)
            putJsonObject("created_by") { put("id", 10); put("username", "author_op") }
        }
        putJsonObject("post_stream") {
            putJsonArray("stream") { for (i in 1..60) add(JsonPrimitive(990100 + i)) }
            putJsonArray("posts") {
                for (floor in windowFloors) {
                    val body = when (floor) {
                        1 -> "<p>第 1 楼主楼正文内容：记录上次查看楼层测试。</p>"
                        42 -> "<p>第 42 楼核心讨论回复：重新进入话题应自动定位到这里。</p>"
                        else -> "<p>第 $floor 楼普通讨论回复内容。</p>"
                    }
                    add(buildJsonObject {
                        put("id", 990100 + floor); put("topic_id", 9901); put("post_number", floor)
                        put("user_id", if (floor == 1) 10 else 100 + floor)
                        put("username", if (floor == 1) "author_op" else "user_$floor")
                        put("name", if (floor == 1) "楼主" else "User $floor")
                        put("cooked", body)
                        put("post_type", 1); put("created_at", nowIso)
                    })
                }
            }
        }
    }.toString()
}
