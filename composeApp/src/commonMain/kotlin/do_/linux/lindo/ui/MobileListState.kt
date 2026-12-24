package do_.linux.lindo.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.TextFieldValue
import do_.linux.lindo.core.copy.FollowNetworkTab
import do_.linux.lindo.core.copy.NotificationCategoryFilter
import do_.linux.lindo.core.copy.NotificationSheetFilterTab
import do_.linux.lindo.core.copy.PrivateMessagesViewMode
import do_.linux.lindo.core.copy.PublicUserCardTab
import do_.linux.lindo.core.copy.UserActionFilterTab
import do_.linux.lindo.core.model.GrantedBadge
import do_.linux.lindo.core.model.PendingPostItem
import do_.linux.lindo.core.model.TopicSummary
import do_.linux.lindo.core.model.UserActivityItem
import do_.linux.lindo.core.model.UserFullProfileSummary
import do_.linux.lindo.core.network.FollowUserEntry
import do_.linux.lindo.core.network.LinuxDoRepository
import kotlin.time.TimeMark
import kotlin.time.TimeSource

internal fun LazyListState.isAtStart() = firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0

// Only the current session owns these lists. Keep rows, continuation and position together:
// measuring a saved position against an empty list or just the first page loses the anchor.
internal open class MobileList(private val clock: TimeSource = TimeSource.Monotonic) {
    val list = LazyListState()
    private var loadedAt: TimeMark? = null
    var loaded: Boolean
        get() = loadedAt != null
        set(value) { loadedAt = if (value) clock.markNow() else null }

    fun isFresh(maxAgeMs: Long = UNREAD_RESUME_SYNC_MIN_AGE_MS): Boolean {
        val age = loadedAt?.elapsedNow() ?: return false
        return age.inWholeMilliseconds < maxAgeMs
    }

    // Detail-back and in-page sub-tab switches always retain loaded pages and scroll anchor.
    // Cross-tab re-entries only retain a scrolled list during a quick (<30s) peek; once stale,
    // re-entering Messages refreshes page 0 and resets to the top.
    fun canResumeMessages(crossTabStale: Boolean = false): Boolean {
        if (!loaded) return false
        return !crossTabStale
    }
}

internal class MobilePage<T>(
    initial: List<T> = emptyList(),
    page: Int = 0,
    hasMore: Boolean = true,
    clock: TimeSource = TimeSource.Monotonic
) : MobileList(clock) {
    val items = mutableStateOf(initial)
    val page = mutableIntStateOf(page)
    val hasMore = mutableStateOf(hasMore)
}

internal class NotificationList(
    initial: LinuxDoRepository.NotificationFeedPage,
    clock: TimeSource = TimeSource.Monotonic
) : MobileList(clock) {
    val items = mutableStateOf(initial.items)
    val next = mutableStateOf(initial.nextPageUrl)
    val more = mutableStateOf(initial.hasMore)
    val tab = mutableStateOf(NotificationSheetFilterTab.ALL)

    fun canResumeNotifications(
        globalUnreadCount: Int,
        fromCrossTab: Boolean = false,
        crossTabStale: Boolean = false
    ): Boolean {
        if (!canResumeMessages(crossTabStale)) return false
        if (!fromCrossTab && !list.isAtStart()) return true
        if (globalUnreadCount <= 0) return true
        return items.value.count { !it.read && !it.isPrivateMessage } >= globalUnreadCount
    }
}

// The first tap must navigate immediately, including when entering from another tab.
internal class MessageTabTaps(private val clock: TimeSource = TimeSource.Monotonic) {
    private var first: TimeMark? = null

    fun record(tab: MainTab): Boolean {
        val previous = first
        first = null
        if (tab != MainTab.MESSAGES) return false
        if (previous != null && previous.elapsedNow().inWholeMilliseconds <= MAIN_TAB_DOUBLE_TAP_WINDOW_MS) return true
        first = clock.markNow()
        return false
    }
}

internal class MessageLists(
    owner: String?,
    private val clock: TimeSource = TimeSource.Monotonic
) {
    val taps = MessageTabTaps(clock)
    var reselectNonce by mutableIntStateOf(0)
    val notifications = NotificationList(LinuxDoRepository.getCachedRecentNotificationsPage(owner), clock)
    val inbox = MobilePage<TopicSummary>(clock = clock)
    val filters = ScrollState(0)
    var filter = NotificationCategoryFilter.ALL

    private var leftNotificationsAt: TimeMark? = null
    private var leftInboxAt: TimeMark? = null

    fun markLeftMessagesTab() {
        val now = clock.markNow()
        leftNotificationsAt = now
        leftInboxAt = now
    }

    fun consumeCrossTabEntry(
        isPrivateMessages: Boolean,
        maxAwayMs: Long = UNREAD_RESUME_SYNC_MIN_AGE_MS
    ): Pair<Boolean, Boolean> {
        val mark = if (isPrivateMessages) {
            leftInboxAt.also { leftInboxAt = null }
        } else {
            leftNotificationsAt.also { leftNotificationsAt = null }
        } ?: return false to false
        val stale = mark.elapsedNow().inWholeMilliseconds >= maxAwayMs ||
            !(if (isPrivateMessages) inbox.isFresh(maxAwayMs) else notifications.isFresh(maxAwayMs))
        return true to stale
    }
}

internal class DiscoverList {
    val list = LazyListState()
    val hotPeriod = mutableStateOf("daily")
    val weekly = mutableStateOf<List<TopicSummary>>(emptyList())
    val expandedParentId = mutableStateOf<Int?>(null)
}

// These are owned by the sheet and its reader return route only. Closing the sheet
// drops the data. Jobs, dialogs, errors and in-flight actions stay local to the UI.
internal class ActivityList(initial: UserActionFilterTab) {
    val filter = mutableStateOf(initial)
    val actions = MobilePage<UserActivityItem>()
    val pending = mutableStateOf<List<PendingPostItem>>(emptyList())
    val expanded = mutableStateOf<Long?>(null)
}

internal class HistoryList {
    val topics = MobilePage<TopicSummary>()
    val field = mutableStateOf(TextFieldValue(""))
    val query = mutableStateOf("")
    val results = mutableStateOf<List<TopicSummary>>(emptyList())
    var searched: String? = null
}

internal class FollowList {
    val tab = mutableStateOf(FollowNetworkTab.FOLLOWING)
    val users = mutableStateOf<List<FollowUserEntry>>(emptyList())
    val feed = MobilePage<UserActivityItem>(hasMore = false)
}

internal class ProfileActivityList {
    val list = LazyListState()
    val cardProfile = mutableStateOf<UserFullProfileSummary?>(null)
    val allActions = mutableStateOf<List<UserActivityItem>>(emptyList())
    val topicActions = mutableStateOf<List<UserActivityItem>?>(null)
    val replyActions = mutableStateOf<List<UserActivityItem>?>(null)
    val hasMoreAll = mutableStateOf(true)
    val hasMoreTopics = mutableStateOf(true)
    val hasMoreReplies = mutableStateOf(true)
    val profileBadges = mutableStateOf<List<GrantedBadge>?>(null)
    val activeTab = mutableStateOf(PublicUserCardTab.ALL_ACTIVITY)
    val showProfileStats = mutableStateOf(false)
    val isFollowingUser = mutableStateOf(false)
    var followCheckedForUser: String? = null
    var loaded = false
}

internal class MailboxList(start: PrivateMailboxStart?) {
    private val seed = start?.takeIf { it.mode == PrivateMessagesViewMode.INBOX && it.inbox != null }
    val data = MobilePage(seed?.inbox.orEmpty(), seed?.page ?: 0, seed?.hasMore ?: false)
    val loadedBox = mutableStateOf(seed?.mode)
    val onMoved = start?.onMoved
}
