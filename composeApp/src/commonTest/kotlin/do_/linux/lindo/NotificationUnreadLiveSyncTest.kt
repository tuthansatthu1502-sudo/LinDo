package do_.linux.lindo

import do_.linux.lindo.core.model.UserNotificationItem
import do_.linux.lindo.core.model.TopicSummary
import do_.linux.lindo.core.model.TopicUser
import do_.linux.lindo.core.network.ForumCounts
import do_.linux.lindo.core.network.ForumUnread
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.network.NotificationReadCoordinator
import do_.linux.lindo.ui.MainTab
import do_.linux.lindo.ui.MessageTabTaps
import do_.linux.lindo.ui.NotificationList
import do_.linux.lindo.ui.UNREAD_BACKOFF_BASE_MS
import do_.linux.lindo.ui.UNREAD_BACKOFF_MAX_MS
import do_.linux.lindo.ui.UNREAD_FOREGROUND_POLL_INTERVAL_MS
import do_.linux.lindo.ui.UNREAD_RESUME_SYNC_DELAY_MS
import do_.linux.lindo.ui.UNREAD_RESUME_SYNC_MIN_AGE_MS
import do_.linux.lindo.ui.mergeLiveCachedNotifications
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

class NotificationUnreadLiveSyncTest {

    @Test
    fun firstVisitClearsUnseenButLeavesUnreadRepliesUntilTheLastFloor() {
        val unread = ForumUnread()
        val thread = TopicSummary(81, "Inbox", postsCount = 3, unseen = true, originalPoster = TopicUser(9, "sender"))
        unread.inboxPage(listOf(thread, thread.copy(id = 82, unreadPosts = 2)), complete = true, fallback = 0)
        assertEquals(ForumCounts(0, 2), unread.counts.value)
        unread.readThrough(81, 1)
        unread.readThrough(82, 1)
        assertEquals(ForumCounts(0, 1), unread.counts.value)
        unread.readThrough(82, 3)
        assertEquals(ForumCounts(0, 0), unread.counts.value)
    }

    @Test
    fun privateThreadIsCountedOnceAndLateSessionCannotUndoReads() {
        val unread = ForumUnread()
        val pm = UserNotificationItem(3, 6, false, "1m", topicId = 88, postNumber = 2, title = "Inbox")
        val topic = TopicSummary(88, "Inbox", highestPostNumber = 2, unreadPosts = 2, originalPoster = TopicUser(9, "sender"))
        unread.session(3, 1)
        unread.page(listOf(notif(1), notif(2), pm, pm.copy(id = 4, postNumber = 1)), 3)
        unread.inboxPage(listOf(topic), complete = true, fallback = 3)
        assertEquals(ForumCounts(2, 1), unread.counts.value)
        unread.markNotificationsRead()
        unread.readThrough(88, 1)
        assertEquals(ForumCounts(0, 1), unread.counts.value)
        unread.readThrough(88, 2)
        unread.session(3, 1)
        assertEquals(ForumCounts(0, 0), unread.counts.value)
        unread.page(listOf(notif(5), pm.copy(id = 6, postNumber = 3)), 0)
        assertEquals(ForumCounts(1, 1), unread.counts.value)
        unread.reset()
        assertEquals(0, unread.session(0, null))
        unread.page(listOf(pm), 0)
        unread.markNotificationsRead()
        assertEquals(ForumCounts(0, 1), unread.counts.value)
        unread.readThrough(88, 2)
        assertEquals(ForumCounts(0, 0), unread.counts.value)
    }

    @Test
    fun messagesDoubleTapConsumesOnePairAndResetsAcrossTabsOrTimeout() {
        val time = TestTimeSource()
        val taps = MessageTabTaps(time)
        assertFalse(taps.record(MainTab.MESSAGES))
        time += 451.milliseconds
        assertFalse(taps.record(MainTab.MESSAGES))
        assertFalse(taps.record(MainTab.HOME))
        assertFalse(taps.record(MainTab.MESSAGES))
        time += 450.milliseconds
        assertTrue(taps.record(MainTab.MESSAGES))
        assertFalse(taps.record(MainTab.MESSAGES))
    }

    @AfterTest
    fun tearDown() {
        NotificationReadCoordinator.clear()
    }

    private fun notif(id: Int, read: Boolean = false) = UserNotificationItem(
        id = id,
        notificationType = 2,
        read = read,
        createdAtText = "1m",
        topicId = 100 + id,
        postNumber = 1,
        title = "Topic #$id"
    )

    @Test
    fun foregroundUnreadPollingCadenceIsDisciplinedAgainst429() {
        assertTrue(
            UNREAD_FOREGROUND_POLL_INTERVAL_MS == 60_000L,
            "Foreground unread poll cadence should be 60s, got $UNREAD_FOREGROUND_POLL_INTERVAL_MS"
        )
        assertTrue(
            UNREAD_RESUME_SYNC_MIN_AGE_MS == 30_000L,
            "Resume unread sync threshold should stay >= 30s, got $UNREAD_RESUME_SYNC_MIN_AGE_MS"
        )
        assertTrue(
            UNREAD_RESUME_SYNC_DELAY_MS >= 2_000L,
            "Resume unread sync delay should stay >= 2s to avoid foreground burst collisions, got $UNREAD_RESUME_SYNC_DELAY_MS"
        )
        assertTrue(
            UNREAD_BACKOFF_BASE_MS >= 60_000L && UNREAD_BACKOFF_MAX_MS >= 180_000L,
            "Unread failure backoff must stay >= 60s base / >= 180s max"
        )
    }

    @Test
    fun mergeLiveCachedNotificationsPrependsNewUnreadAndPreservesPaginatedTailAndLocalReads() {
        NotificationReadCoordinator.ensureOwner("jedilus")
        NotificationReadCoordinator.acknowledgeSingleRead(20)

        val current = listOf(
            notif(20, read = false), // locally marked read
            notif(19, read = true),
            notif(10, read = true)   // older page-2 item
        )
        val cachedPageZero = listOf(
            notif(21, read = false), // brand-new unread arrived in background sync
            notif(20, read = false), // server hasn't caught up yet
            notif(19, read = true)
        )

        val merged = mergeLiveCachedNotifications(current, cachedPageZero)
        assertEquals(listOf(21, 20, 19, 10), merged.map { it.id })
        assertFalse(merged[0].read, "Newly arrived notification #21 must stay unread")
        assertTrue(merged[1].read, "Locally acknowledged notification #20 must stay read")
        assertTrue(merged[2].read)
        assertTrue(merged[3].read, "Older paginated notification #10 must be preserved")
    }

    @Test
    fun notificationListDoesNotResumeStaleZeroUnreadCacheWhenGlobalBadgeHasUnread() {
        val list = NotificationList(
            LinuxDoRepository.NotificationFeedPage(
                items = listOf(notif(10, read = true)),
                nextPageUrl = null
            )
        )
        list.loaded = true

        assertTrue(
            list.canResumeNotifications(globalUnreadCount = 0),
            "Should reuse fresh cache when global unread badge is 0"
        )
        assertFalse(
            list.canResumeNotifications(globalUnreadCount = 1),
            "Must bypass 90s resume cache when global unread badge reports 1 unread missing from loaded items"
        )

        list.items.value = listOf(notif(11, read = false), notif(10, read = true))
        assertTrue(
            list.canResumeNotifications(globalUnreadCount = 1),
            "Should reuse cache once visible unread count covers globalUnreadCount"
        )
        assertFalse(
            list.canResumeNotifications(globalUnreadCount = 2),
            "Must refresh again if a second unread arrives beyond currently visible unread items"
        )
    }
}
