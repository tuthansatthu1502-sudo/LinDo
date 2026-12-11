package do_.linux.lindo

import do_.linux.lindo.core.model.PostItemModel
import do_.linux.lindo.core.model.extractFallbackLotteryReplyCost
import do_.linux.lindo.core.model.isLotteryTopicTags
import do_.linux.lindo.core.model.resolveLotteryPostReplyToast
import do_.linux.lindo.core.model.resolveLotteryReplyBannerText
import do_.linux.lindo.core.model.resolveLotteryReplyButtonLabel
import do_.linux.lindo.core.model.resolveTopicReplyCost
import do_.linux.lindo.core.model.resolveViewerParticipated
import do_.linux.lindo.core.network.AuthenticatedUserProfile
import do_.linux.lindo.core.network.CookieSentinel
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.network.SavedAccounts
import do_.linux.lindo.core.network.UserApiKeyAuthManager
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class LotteryReplyCostTest {

    @AfterTest
    fun tearDown() {
        SavedAccounts.resetForTest()
        UserApiKeyAuthManager.webViewHttpExecutor = null
        UserApiKeyAuthManager.requireBrowserTransportOnly = false
        UserApiKeyAuthManager.logout()
        CookieSentinel.clearAll()
        LinuxDoRepository.clearAllLocalCaches()
    }

    @Test
    fun lotteryTagsAndReplyCostFallbackExtraction() {
        assertTrue(isLotteryTopicTags(listOf("抽奖", "福利")))
        assertTrue(isLotteryTopicTags(listOf("Lottery")))
        assertFalse(isLotteryTopicTags(listOf("开发调优", "求助")))

        // API reply_cost > 0 wins directly even without 抽奖 tag
        assertEquals(24, resolveTopicReplyCost(apiReplyCost = 24, tags = emptyList(), opPostCookedHtml = null))

        // Guest / zero reply_cost falls back to Post #1 HTML ONLY when tagged 抽奖/lottery
        val neoOpHtml = "<p>奖品：周边礼盒<br>参与：回复即可，自动扣 <strong>24</strong> 社区点数</p>"
        assertEquals(24, resolveTopicReplyCost(apiReplyCost = 0, tags = listOf("抽奖"), opPostCookedHtml = neoOpHtml))
        assertEquals(10, extractFallbackLotteryReplyCost(listOf("lottery"), "<p>回复本帖消耗 10 社区积分参与</p>"))
        assertEquals(0, resolveTopicReplyCost(apiReplyCost = 0, tags = listOf("开发调优"), opPostCookedHtml = neoOpHtml))
    }

    @Test
    fun viewerParticipationAndCopyVariants() {
        val loadedPost = PostItemModel(id = 2, postNumber = 2, userId = 88, username = "jedilus", cookedHtml = "<p>参与</p>")
        assertTrue(resolveViewerParticipated("Jedilus", listOf("neo", "jedilus"), emptyList()))
        assertTrue(resolveViewerParticipated("Jedilus", emptyList(), listOf(loadedPost)))
        assertFalse(resolveViewerParticipated("Jedilus", listOf("neo"), emptyList()))
        assertFalse(resolveViewerParticipated(null, listOf("jedilus"), listOf(loadedPost)))

        // Ordinary topic -> null everywhere
        assertNull(resolveLotteryReplyButtonLabel(listOf("开发调优"), replyCost = 0, viewerParticipated = false))
        assertNull(resolveLotteryReplyBannerText(listOf("开发调优"), replyCost = 0, viewerParticipated = false))
        assertNull(resolveLotteryPostReplyToast(listOf("开发调优"), replyCost = 0))

        // Paid lottery (replyCost = 24)
        assertEquals("回复参与 (-24 点)", resolveLotteryReplyButtonLabel(listOf("抽奖"), 24, viewerParticipated = false))
        assertEquals("✓ 已参与 · 继续回复 (-24 点)", resolveLotteryReplyButtonLabel(listOf("抽奖"), 24, viewerParticipated = true))
        assertEquals("🎁 回复本帖将自动消耗 24 社区点数", resolveLotteryReplyBannerText(listOf("抽奖"), 24, viewerParticipated = false))
        assertEquals(
            "🎁 回复本帖将自动消耗 24 社区点数 · 你已参与过本帖",
            resolveLotteryReplyBannerText(listOf("抽奖"), 24, viewerParticipated = true)
        )
        assertEquals("已回复参与（消耗 24 社区点数）", resolveLotteryPostReplyToast(listOf("抽奖"), 24))

        // Free lottery (抽奖 tag, replyCost = 0)
        assertEquals("回复参与抽奖", resolveLotteryReplyButtonLabel(listOf("抽奖"), 0, viewerParticipated = false))
        assertEquals("✓ 已参与 · 继续回复", resolveLotteryReplyButtonLabel(listOf("抽奖"), 0, viewerParticipated = true))
        assertEquals("🎁 抽奖话题 · 回复即可参与楼层抽奖", resolveLotteryReplyBannerText(listOf("抽奖"), 0, viewerParticipated = false))
        assertEquals("🎁 抽奖话题 · 回复即可参与楼层抽奖 · ✓ 已参与", resolveLotteryReplyBannerText(listOf("抽奖"), 0, viewerParticipated = true))
        assertEquals("已回复参与抽奖", resolveLotteryPostReplyToast(listOf("抽奖"), 0))
    }

    @Test
    fun fetchTopicDetailParsesReplyCostObjectTagsAndParticipantMatch() = runBlocking {
        SavedAccounts.configure(null) {}
        CookieSentinel.ingestRawCookieString("_t=lottery_session", domain = "linux.do", hostOnly = true)
        UserApiKeyAuthManager.onSessionAuthenticated(
            AuthenticatedUserProfile(userId = 88, username = "jedilus", displayName = "Jedilus", trustLevel = 3),
            rawCookies = "_t=lottery_session"
        )
        UserApiKeyAuthManager.requireBrowserTransportOnly = true
        UserApiKeyAuthManager.webViewHttpExecutor = { url, _, _, _ ->
            when {
                url.contains("/t/3341499") -> 200 to """
                    {
                      "id": 3341499,
                      "title": "社区周边抽奖活动",
                      "category_id": 4,
                      "posts_count": 12,
                      "highest_post_number": 12,
                      "reply_cost": 24,
                      "tags": [{"id": 9, "name": "抽奖", "slug": "lottery"}],
                      "details": {
                        "participants": [
                          {"id": 1, "username": "neo", "post_count": 1},
                          {"id": 88, "username": "jedilus", "post_count": 1}
                        ]
                      },
                      "post_stream": {
                        "stream": [9001],
                        "posts": [
                          {
                            "id": 9001,
                            "post_number": 1,
                            "user_id": 1,
                            "username": "neo",
                            "cooked": "<p>参与：回复即可，自动扣 24 社区点数</p>",
                            "created_at": "2026-12-11T08:00:00.000Z"
                          }
                        ]
                      }
                    }
                """.trimIndent()
                else -> 200 to "{}"
            }
        }

        val detail = LinuxDoRepository.fetchTopicDetail(topicId = 3341499, trackVisit = false)
        assertEquals(24, detail.replyCost)
        assertEquals(listOf("抽奖"), detail.tags)
        assertTrue(detail.viewerParticipated)
    }
}
