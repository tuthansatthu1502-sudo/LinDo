package do_.linux.lindo

import do_.linux.lindo.core.compose.LocalComposerDrafts
import do_.linux.lindo.core.network.AuthenticatedUserProfile
import do_.linux.lindo.core.network.CookieSentinel
import do_.linux.lindo.core.network.SavedAccounts
import do_.linux.lindo.core.network.UserApiKeyAuthManager
import do_.linux.lindo.core.site.PinnedTopicsStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PinnedTopicsStoreTest {
    private var savedAccountsBlob = ""
    private var browserCookies = ""

    @BeforeTest
    fun setUp() {
        PinnedTopicsStore.resetForTest()
        SavedAccounts.resetForTest()
        UserApiKeyAuthManager.onPersistSession = null
        UserApiKeyAuthManager.onAuthStateChanged = null
        UserApiKeyAuthManager.onLogoutPlatformClear = null
        UserApiKeyAuthManager.onPersistReadTopics = null
        LocalComposerDrafts.onPersist = null
        UserApiKeyAuthManager.logout()
        CookieSentinel.clearAll()
        savedAccountsBlob = ""
        browserCookies = ""
    }

    @AfterTest
    fun tearDown() {
        PinnedTopicsStore.resetForTest()
        SavedAccounts.resetForTest()
        UserApiKeyAuthManager.logout()
        CookieSentinel.clearAll()
    }

    @Test
    fun parseTopicIdFromInputAcceptsValidIdsAndLinuxDoUrlsOnly() {
        assertEquals(3328943, PinnedTopicsStore.parseTopicIdFromInput("3328943"))
        assertEquals(3328943, PinnedTopicsStore.parseTopicIdFromInput("  3328943  "))
        assertEquals(
            3328943,
            PinnedTopicsStore.parseTopicIdFromInput("https://linux.do/t/topic/3328943")
        )
        assertEquals(
            3328943,
            PinnedTopicsStore.parseTopicIdFromInput("https://www.linux.do/t/lindo-release-notes/3328943/15?u=jedilus#top")
        )
        assertEquals(
            98765,
            PinnedTopicsStore.parseTopicIdFromInput("http://linux.do/t/98765")
        )
        assertEquals(
            4200,
            PinnedTopicsStore.parseTopicIdFromInput("/t/some-slug/4200/3")
        )

        assertNull(PinnedTopicsStore.parseTopicIdFromInput(""))
        assertNull(PinnedTopicsStore.parseTopicIdFromInput("   "))
        assertNull(PinnedTopicsStore.parseTopicIdFromInput("0"))
        assertNull(PinnedTopicsStore.parseTopicIdFromInput("-12"))
        assertNull(PinnedTopicsStore.parseTopicIdFromInput("https://example.com/t/slug/3328943"))
        assertNull(PinnedTopicsStore.parseTopicIdFromInput("https://evil-linux.do/t/slug/3328943"))
        assertNull(PinnedTopicsStore.parseTopicIdFromInput("not-a-topic"))
    }

    @Test
    fun togglePinUnpinDedupAndMaxCapEnforced() {
        val persisted = mutableListOf<String>()
        PinnedTopicsStore.onPersist = { persisted += it }

        assertTrue(PinnedTopicsStore.toggle(101, "第一帖", "开发调优", nowMs = 1000L))
        assertTrue(PinnedTopicsStore.isPinned(101))
        assertEquals(1, PinnedTopicsStore.entries.size)
        assertEquals("第一帖", PinnedTopicsStore.entries.first().title)
        assertEquals("开发调优", PinnedTopicsStore.entries.first().categoryName)

        // Toggle again unpins
        assertFalse(PinnedTopicsStore.toggle(101, "第一帖", "开发调优", nowMs = 2000L))
        assertFalse(PinnedTopicsStore.isPinned(101))
        assertTrue(PinnedTopicsStore.entries.isEmpty())
        assertEquals("", persisted.last())

        // Pin 25 unique topics -> capped cleanly at MAX_ITEMS (20), newest first
        for (id in 1..25) {
            assertTrue(PinnedTopicsStore.pin(id, "Topic $id", "Cat $id", nowMs = id * 100L))
        }
        assertEquals(PinnedTopicsStore.MAX_ITEMS, PinnedTopicsStore.entries.size)
        assertEquals(25, PinnedTopicsStore.entries.first().topicId)
        assertEquals(6, PinnedTopicsStore.entries.last().topicId)
        assertFalse(PinnedTopicsStore.isPinned(1))

        // Re-pinning an existing topic deduplicates and promotes to top without growing size
        assertTrue(PinnedTopicsStore.pin(10, "Topic 10 Updated", "NewCat", nowMs = 9999L))
        assertEquals(PinnedTopicsStore.MAX_ITEMS, PinnedTopicsStore.entries.size)
        assertEquals(10, PinnedTopicsStore.entries.first().topicId)
        assertEquals("Topic 10 Updated", PinnedTopicsStore.entries.first().title)
        assertEquals(1, PinnedTopicsStore.entries.count { it.topicId == 10 })

        // Unpin removes target cleanly
        assertTrue(PinnedTopicsStore.unpin(10))
        assertFalse(PinnedTopicsStore.isPinned(10))
        assertFalse(PinnedTopicsStore.unpin(999999))
    }

    @Test
    fun moveReordersEntriesAndRespectsBoundaries() {
        PinnedTopicsStore.pin(1, "One", nowMs = 1L)
        PinnedTopicsStore.pin(2, "Two", nowMs = 2L)
        PinnedTopicsStore.pin(3, "Three", nowMs = 3L)
        // Order: [3, 2, 1]
        assertEquals(listOf(3, 2, 1), PinnedTopicsStore.entries.map { it.topicId })

        assertFalse(PinnedTopicsStore.move(3, moveUp = true))
        assertFalse(PinnedTopicsStore.move(1, moveUp = false))
        assertFalse(PinnedTopicsStore.move(999, moveUp = true))

        assertTrue(PinnedTopicsStore.move(1, moveUp = true))
        assertEquals(listOf(3, 1, 2), PinnedTopicsStore.entries.map { it.topicId })

        assertTrue(PinnedTopicsStore.move(3, moveUp = false))
        assertEquals(listOf(1, 3, 2), PinnedTopicsStore.entries.map { it.topicId })
    }

    @Test
    fun updateMetadataIfPinnedPreservesOrderAndIgnoresUnpinned() {
        PinnedTopicsStore.pin(10, "话题 #10", nowMs = 10L)
        PinnedTopicsStore.pin(20, "顶部帖子", "公告", nowMs = 20L)
        // Order: [20, 10]
        assertFalse(PinnedTopicsStore.updateMetadataIfPinned(999, "Ghost", "None"))
        assertTrue(PinnedTopicsStore.updateMetadataIfPinned(10, "真实标题", "搞七捻三"))

        assertEquals(listOf(20, 10), PinnedTopicsStore.entries.map { it.topicId })
        assertEquals("真实标题", PinnedTopicsStore.entries[1].title)
        assertEquals("搞七捻三", PinnedTopicsStore.entries[1].categoryName)
        // Second call with identical metadata is a no-op
        assertFalse(PinnedTopicsStore.updateMetadataIfPinned(10, "真实标题", "搞七捻三"))
    }

    @Test
    fun exportRestoreSanitizesControlCharsAndHandlesCorruptPayload() {
        PinnedTopicsStore.pin(3328943, "  Lindo\t\n主贴\u0007\u0000  ", "  公告\r\n区 ", nowMs = 5000L)
        PinnedTopicsStore.pin(42, "   \n\t  ", "", nowMs = 6000L)
        val encoded = PinnedTopicsStore.export()
        assertTrue(encoded.isNotBlank())

        PinnedTopicsStore.resetForTest()
        assertTrue(PinnedTopicsStore.entries.isEmpty())

        PinnedTopicsStore.restore(encoded)
        assertEquals(2, PinnedTopicsStore.entries.size)
        assertEquals("话题 #42", PinnedTopicsStore.entries[0].title)
        assertEquals("Lindo 主贴", PinnedTopicsStore.entries[1].title)
        assertEquals("公告 区", PinnedTopicsStore.entries[1].categoryName)

        // Corrupt JSON resets cleanly without crashing
        PinnedTopicsStore.restore("{not valid json")
        assertTrue(PinnedTopicsStore.entries.isEmpty())
    }

    @Test
    fun persistCallbackFailureDoesNotBreakStateUpdates() {
        PinnedTopicsStore.onPersist = { throw IllegalStateException("disk full") }
        assertTrue(PinnedTopicsStore.toggle(555, "Safe Title"))
        assertTrue(PinnedTopicsStore.isPinned(555))
        assertTrue(PinnedTopicsStore.unpin(555))
        assertFalse(PinnedTopicsStore.isPinned(555))
    }

    @Test
    fun pinnedTopicsAreIsolatedPerAccountAndClearedOnLogout() = runTest {
        SavedAccounts.configure(null) { savedAccountsBlob = it }
        SavedAccounts.replaceBrowserCookies = { browserCookies = it }

        val persistedSnapshots = mutableListOf<String>()
        PinnedTopicsStore.onPersist = { persistedSnapshots += it }

        fun authenticate(name: String, id: Int) {
            browserCookies = "_t=token-$name; _forum_session=sess-$name"
            UserApiKeyAuthManager.onSessionAuthenticated(
                AuthenticatedUserProfile(userId = id, username = name, displayName = name),
                browserCookies
            )
        }

        authenticate("alice", 1)
        PinnedTopicsStore.pin(1001, "Alice Pinned", "开发调优")
        assertEquals(listOf(1001), PinnedTopicsStore.entries.map { it.topicId })

        SavedAccounts.beginAdd()
        assertTrue(PinnedTopicsStore.entries.isEmpty())

        authenticate("bob", 2)
        PinnedTopicsStore.pin(2002, "Bob Pinned", "福利羊毛")
        assertEquals(listOf(2002), PinnedTopicsStore.entries.map { it.topicId })

        assertTrue(SavedAccounts.switchTo("alice"))
        assertEquals(listOf(1001), PinnedTopicsStore.entries.map { it.topicId })
        assertEquals("Alice Pinned", PinnedTopicsStore.entries.single().title)

        assertTrue(SavedAccounts.switchTo("bob"))
        assertEquals(listOf(2002), PinnedTopicsStore.entries.map { it.topicId })
        assertEquals("Bob Pinned", PinnedTopicsStore.entries.single().title)

        // Logout clears active pinned topics and persists empty string
        UserApiKeyAuthManager.logout()
        assertTrue(PinnedTopicsStore.entries.isEmpty())
        assertEquals("", persistedSnapshots.last())
    }

    @Test
    fun healingAuthorReplacesCorruptedCommenterAvatarAndPersistsOpVerified() {
        PinnedTopicsStore.pin(
            topicId = 990011,
            title = "【开源推广 Lindo】",
            categoryName = "资源荟萃",
            authorUsername = "wrong_commenter",
            authorAvatarTemplate = "/user_avatar/linux.do/wrong_commenter/{size}/9.png",
            opVerified = false
        )
        assertFalse(PinnedTopicsStore.entries.single().opVerified)

        // Updating with true OP heals username & avatar and marks opVerified = true
        assertTrue(
            PinnedTopicsStore.updateMetadataIfPinned(
                topicId = 990011,
                title = "【开源推广 Lindo】",
                authorUsername = "jedilus",
                authorAvatarTemplate = "/user_avatar/linux.do/jedilus/{size}/777.png",
                opVerified = true
            )
        )
        val healed = PinnedTopicsStore.entries.single()
        assertEquals("jedilus", healed.authorUsername)
        assertEquals("/user_avatar/linux.do/jedilus/{size}/777.png", healed.authorAvatarTemplate)
        assertTrue(healed.opVerified)

        // Export & restore preserves opVerified = true
        val encoded = PinnedTopicsStore.export()
        PinnedTopicsStore.resetForTest()
        PinnedTopicsStore.restore(encoded)
        assertTrue(PinnedTopicsStore.entries.single().opVerified)
        assertEquals("jedilus", PinnedTopicsStore.entries.single().authorUsername)
    }
}
