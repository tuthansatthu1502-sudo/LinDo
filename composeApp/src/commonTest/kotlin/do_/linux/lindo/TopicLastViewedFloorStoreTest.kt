package do_.linux.lindo

import do_.linux.lindo.core.network.AuthenticatedUserProfile
import do_.linux.lindo.core.network.CookieSentinel
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.network.SavedAccounts
import do_.linux.lindo.core.network.UserApiKeyAuthManager
import do_.linux.lindo.core.site.TopicLastViewedFloorStore
import do_.linux.lindo.core.site.TopicOpenFloorPlan
import do_.linux.lindo.core.site.VisibleFloorSlice
import do_.linux.lindo.core.site.resolveAnchorVisibleFloor
import do_.linux.lindo.core.site.resolveTopicOpenFloor
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TopicLastViewedFloorStoreTest {

    @BeforeTest
    fun setUp() {
        TopicLastViewedFloorStore.resetForTest()
        SavedAccounts.resetForTest()
        UserApiKeyAuthManager.logout()
        CookieSentinel.clearAll()
        LinuxDoRepository.clearAllLocalCaches()
    }

    @AfterTest
    fun tearDown() {
        TopicLastViewedFloorStore.resetForTest()
        SavedAccounts.resetForTest()
        UserApiKeyAuthManager.logout()
        CookieSentinel.clearAll()
        LinuxDoRepository.clearAllLocalCaches()
    }

    @Test
    fun recordsUpdatesUpAndDownIncludingReturnToFloorOneAndSurvivesExportRestore() {
        val persisted = mutableListOf<String>()
        TopicLastViewedFloorStore.onPersist = { persisted.add(it) }

        assertFalse(TopicLastViewedFloorStore.record(0, 10))
        assertFalse(TopicLastViewedFloorStore.record(101, 0))
        assertTrue(TopicLastViewedFloorStore.record(101, 15))
        assertFalse(TopicLastViewedFloorStore.record(101, 15)) // unchanged -> no dirty write
        assertEquals(15, TopicLastViewedFloorStore.get(101))

        // Scrolling upward to #8 and all the way back to #1 must overwrite higher floors
        assertTrue(TopicLastViewedFloorStore.record(101, 8))
        assertEquals(8, TopicLastViewedFloorStore.get(101))
        assertTrue(TopicLastViewedFloorStore.record(101, 1))
        assertEquals(1, TopicLastViewedFloorStore.get(101))

        assertTrue(TopicLastViewedFloorStore.record(202, 42))
        assertTrue(persisted.isEmpty(), "Debounced writes must wait until flushPendingPersist")

        TopicLastViewedFloorStore.flushPendingPersist()
        assertEquals(1, persisted.size)
        val snapshot = persisted.single()
        assertEquals(snapshot, TopicLastViewedFloorStore.export())

        // Flush again when clean should be a no-op
        TopicLastViewedFloorStore.flushPendingPersist()
        assertEquals(1, persisted.size)

        // Simulate cold restart
        TopicLastViewedFloorStore.resetForTest()
        assertNull(TopicLastViewedFloorStore.get(101))
        assertNull(TopicLastViewedFloorStore.get(202))

        TopicLastViewedFloorStore.restore(snapshot)
        assertEquals(1, TopicLastViewedFloorStore.get(101))
        assertEquals(42, TopicLastViewedFloorStore.get(202))
    }

    @Test
    fun lruEvictsOldestBeyondMaxEntriesAndToleratesMalformedEncodedInput() {
        for (tid in 1..(TopicLastViewedFloorStore.MAX_ENTRIES + 25)) {
            TopicLastViewedFloorStore.record(tid, 5)
        }
        // Oldest 25 topics were evicted; newest MAX_ENTRIES survive
        assertNull(TopicLastViewedFloorStore.get(1))
        assertNull(TopicLastViewedFloorStore.get(25))
        assertEquals(5, TopicLastViewedFloorStore.get(26))
        assertEquals(5, TopicLastViewedFloorStore.get(TopicLastViewedFloorStore.MAX_ENTRIES + 25))

        // Malformed tokens are skipped gracefully without dropping valid entries
        TopicLastViewedFloorStore.restore("bad,0:5,10:-1,10:abc, 88 : 19 ,,99:3,88:27")
        assertEquals(27, TopicLastViewedFloorStore.get(88))
        assertEquals(3, TopicLastViewedFloorStore.get(99))
        assertNull(TopicLastViewedFloorStore.get(10))
    }

    @Test
    fun removeAndClearPersistCleanly() {
        val persisted = mutableListOf<String>()
        TopicLastViewedFloorStore.onPersist = { persisted.add(it) }
        TopicLastViewedFloorStore.record(11, 7)
        TopicLastViewedFloorStore.record(22, 14)
        TopicLastViewedFloorStore.flushPendingPersist()

        TopicLastViewedFloorStore.remove(11, persistNow = true)
        assertNull(TopicLastViewedFloorStore.get(11))
        assertEquals(14, TopicLastViewedFloorStore.get(22))
        assertEquals("22:14", persisted.last())

        TopicLastViewedFloorStore.clear(persist = true)
        assertNull(TopicLastViewedFloorStore.get(22))
        assertEquals("", persisted.last())
    }

    @Test
    fun resolveTopicOpenFloorPriorityMatrixCoversAllCases() {
        // 1. Explicit target floor (notification / deep-link) always overrides history & tab
        assertEquals(
            TopicOpenFloorPlan(targetFloor = 9, resumedFromHistory = false),
            resolveTopicOpenFloor(
                explicitTargetFloor = 9,
                isManualRetry = false,
                bypassCache = false,
                openTabFloor = 30,
                rememberReadingFloor = true,
                localLastViewedFloor = 42,
                serverLastReadFloor = 50,
                topicHighestPostNumber = 100
            )
        )

        // 2. Manual retry / bypassCache never hijacks floor
        assertEquals(
            TopicOpenFloorPlan(targetFloor = null, resumedFromHistory = false),
            resolveTopicOpenFloor(
                explicitTargetFloor = null,
                isManualRetry = true,
                bypassCache = false,
                openTabFloor = null,
                rememberReadingFloor = true,
                localLastViewedFloor = 42,
                serverLastReadFloor = 50,
                topicHighestPostNumber = 100
            )
        )

        // 3. Active multi-tab floor takes precedence over persistent history without showing resume banner
        assertEquals(
            TopicOpenFloorPlan(targetFloor = 30, resumedFromHistory = false),
            resolveTopicOpenFloor(
                explicitTargetFloor = null,
                isManualRetry = false,
                bypassCache = false,
                openTabFloor = 30,
                rememberReadingFloor = true,
                localLastViewedFloor = 42,
                serverLastReadFloor = 50,
                topicHighestPostNumber = 100
            )
        )

        // 4. Setting disabled ignores both local and server history
        assertEquals(
            TopicOpenFloorPlan(targetFloor = null, resumedFromHistory = false),
            resolveTopicOpenFloor(
                explicitTargetFloor = null,
                isManualRetry = false,
                bypassCache = false,
                openTabFloor = null,
                rememberReadingFloor = false,
                localLastViewedFloor = 42,
                serverLastReadFloor = 50,
                topicHighestPostNumber = 100
            )
        )

        // 5. Local saved floor > 1 resumes and flags resumedFromHistory = true (clamped to highestPostNumber)
        assertEquals(
            TopicOpenFloorPlan(targetFloor = 42, resumedFromHistory = true),
            resolveTopicOpenFloor(
                explicitTargetFloor = null,
                isManualRetry = false,
                bypassCache = false,
                openTabFloor = null,
                rememberReadingFloor = true,
                localLastViewedFloor = 42,
                serverLastReadFloor = 10,
                topicHighestPostNumber = 100
            )
        )
        assertEquals(
            TopicOpenFloorPlan(targetFloor = 80, resumedFromHistory = true),
            resolveTopicOpenFloor(
                explicitTargetFloor = null,
                isManualRetry = false,
                bypassCache = false,
                openTabFloor = null,
                rememberReadingFloor = true,
                localLastViewedFloor = 120,
                serverLastReadFloor = null,
                topicHighestPostNumber = 80
            )
        )

        // 6. Explicitly returning to floor #1 locally must NOT be overridden by a higher server floor
        assertEquals(
            TopicOpenFloorPlan(targetFloor = null, resumedFromHistory = false),
            resolveTopicOpenFloor(
                explicitTargetFloor = null,
                isManualRetry = false,
                bypassCache = false,
                openTabFloor = null,
                rememberReadingFloor = true,
                localLastViewedFloor = 1,
                serverLastReadFloor = 65,
                topicHighestPostNumber = 100
            )
        )

        // 7. When no local entry exists yet (e.g. first open on a new device), fall back to server last_read_post_number
        assertEquals(
            TopicOpenFloorPlan(targetFloor = 24, resumedFromHistory = true),
            resolveTopicOpenFloor(
                explicitTargetFloor = null,
                isManualRetry = false,
                bypassCache = false,
                openTabFloor = null,
                rememberReadingFloor = true,
                localLastViewedFloor = null,
                serverLastReadFloor = 24,
                topicHighestPostNumber = 100
            )
        )
    }

    @Test
    fun resolveAnchorVisibleFloorSkipsTopSliverAndNeverFalselyRecordsFloorOneOnWindowedSlice() {
        // Windowed post stream starting at #40 with header at index 0 must NOT falsely record floor #1
        assertNull(
            resolveAnchorVisibleFloor(
                firstVisibleItemIndex = 0,
                firstVisibleItemScrollOffset = 0,
                firstLoadedFloor = 40,
                visiblePostSlices = emptyList(),
                viewportStartOffset = 0
            )
        )

        // When floor #1 is genuinely loaded and scrolled to very top -> record floor #1
        assertEquals(
            1,
            resolveAnchorVisibleFloor(
                firstVisibleItemIndex = 0,
                firstVisibleItemScrollOffset = 0,
                firstLoadedFloor = 1,
                visiblePostSlices = listOf(VisibleFloorSlice(floor = 1, offsetPx = 120, sizePx = 300)),
                viewportStartOffset = 0
            )
        )

        // When only a 12px sliver of floor #14 peeks at top edge (< min(300/3, 48) = 48), anchor is floor #15
        assertEquals(
            15,
            resolveAnchorVisibleFloor(
                firstVisibleItemIndex = 14,
                firstVisibleItemScrollOffset = 288,
                firstLoadedFloor = 1,
                visiblePostSlices = listOf(
                    VisibleFloorSlice(floor = 14, offsetPx = -288, sizePx = 300),
                    VisibleFloorSlice(floor = 15, offsetPx = 12, sizePx = 320)
                ),
                viewportStartOffset = 0
            )
        )

        // When 120px of floor #14 is still visible (>= 48px threshold), anchor stays floor #14
        assertEquals(
            14,
            resolveAnchorVisibleFloor(
                firstVisibleItemIndex = 14,
                firstVisibleItemScrollOffset = 180,
                firstLoadedFloor = 1,
                visiblePostSlices = listOf(
                    VisibleFloorSlice(floor = 14, offsetPx = -180, sizePx = 300),
                    VisibleFloorSlice(floor = 15, offsetPx = 120, sizePx = 320)
                ),
                viewportStartOffset = 0
            )
        )

        // When floor #12 is completely tucked behind top contentPadding (offset + size == 0)
        // after scrollToItem(floor 42), anchor must be floor #42 (NOT floor #12)
        assertEquals(
            42,
            resolveAnchorVisibleFloor(
                firstVisibleItemIndex = 13,
                firstVisibleItemScrollOffset = 0,
                firstLoadedFloor = 1,
                visiblePostSlices = listOf(
                    VisibleFloorSlice(floor = 12, offsetPx = -240, sizePx = 240),
                    VisibleFloorSlice(floor = 42, offsetPx = 0, sizePx = 260),
                    VisibleFloorSlice(floor = 43, offsetPx = 260, sizePx = 260)
                ),
                viewportStartOffset = 0
            )
        )
    }

    @Test
    fun savedAccountsIsolatesAndRestoresLastViewedFloorsAcrossAccountSwitches() = runTest {
        var encodedVault: String? = null
        SavedAccounts.configure(null) { encodedVault = it }

        // Account A reads Topic 501 to Floor #42 and Topic 502 to Floor #9
        UserApiKeyAuthManager.onSessionAuthenticated(
            AuthenticatedUserProfile(userId = 1, username = "alice", displayName = "Alice", trustLevel = 3),
            rawCookies = "_t=alice_token"
        )
        TopicLastViewedFloorStore.record(501, 42)
        TopicLastViewedFloorStore.record(502, 9)
        SavedAccounts.captureCurrent()

        // Begin adding Account B -> active store clears; Account B reads Topic 501 to Floor #12
        assertTrue(SavedAccounts.beginAdd())
        assertNull(TopicLastViewedFloorStore.get(501))
        UserApiKeyAuthManager.onSessionAuthenticated(
            AuthenticatedUserProfile(userId = 2, username = "bob", displayName = "Bob", trustLevel = 2),
            rawCookies = "_t=bob_token"
        )
        TopicLastViewedFloorStore.record(501, 12)
        SavedAccounts.captureCurrent()

        // Switch back to Alice -> Alice's floors restored, Bob's floor does not leak
        assertTrue(SavedAccounts.switchTo("alice"))
        assertEquals(42, TopicLastViewedFloorStore.get(501))
        assertEquals(9, TopicLastViewedFloorStore.get(502))

        // Switch back to Bob -> Bob's floors restored, Alice's Topic 502 does not leak
        assertTrue(SavedAccounts.switchTo("bob"))
        assertEquals(12, TopicLastViewedFloorStore.get(501))
        assertNull(TopicLastViewedFloorStore.get(502))

        // Reload vault from serialized JSON and switch to Alice to verify persistence
        assertTrue(!encodedVault.isNullOrBlank())
        SavedAccounts.resetForTest()
        SavedAccounts.configure(encodedVault) { encodedVault = it }
        assertTrue(SavedAccounts.switchTo("alice"))
        assertEquals(42, TopicLastViewedFloorStore.get(501))
        assertEquals(9, TopicLastViewedFloorStore.get(502))
    }
}
