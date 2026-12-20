package do_.linux.lindo.core.network

import do_.linux.lindo.core.model.TopicSummary
import do_.linux.lindo.core.model.UserNotificationItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class ForumCounts(val notifications: Int, val privateMessages: Int) {
    val total: Int get() = (notifications.toLong() + privateMessages).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}

/** A PM thread can appear in both the inbox and several forum notifications. Chat has its own receipts. */
internal class ForumUnread(private val onChange: (Int) -> Unit = {}) {
    private val state = MutableStateFlow<ForumCounts?>(null)
    val counts = state.asStateFlow()
    private val notices = mutableMapOf<Int, Int>()
    private val inbox = mutableMapOf<Int, Int>()
    private var summaryPm = 0
    private var hasInbox = false
    private var hasPage = false
    @Volatile var version = 0L
        private set

    @Synchronized fun reset() {
        version++
        notices.clear()
        inbox.clear()
        summaryPm = 0
        hasInbox = false
        hasPage = false
        state.value = null
    }

    private fun publish(notifications: Int): Int {
        val next = ForumCounts(notifications.coerceAtLeast(0), maxOf(summaryPm, (notices.keys + inbox.keys).size))
        if (state.value != next) {
            state.value = next
            onChange(next.total)
        }
        return next.total
    }

    // A profile can finish after a newer first page or a local read. Only use its
    // aggregate for categories without row-level evidence.
    @Synchronized fun session(total: Int, privateMessages: Int?): Int {
        if (!hasInbox && privateMessages != null) summaryPm = privateMessages.coerceAtLeast(0)
        val regular = if (hasPage) state.value?.notifications ?: 0 else total - summaryPm
        return publish(regular)
    }

    @Synchronized fun page(items: List<UserNotificationItem>, previous: Int): Int {
        version++
        hasPage = true
        notices.clear()
        for (item in items) {
            if (item.read) continue
            if (item.isPrivateMessage) {
                val key = item.topicId.takeIf { it > 0 } ?: -item.id
                notices[key] = maxOf(notices[key] ?: 0, item.postNumber.coerceAtLeast(1))
            }
        }
        val previousRegular = previous - maxOf(summaryPm, notices.size)
        return publish(NotificationReadCoordinator.resolveAuthoritativeUnreadCount(items, previousRegular))
    }

    @Synchronized fun markNotificationsRead() {
        // A dismissed notification does not imply a read receipt for its private thread.
        for ((id, floor) in notices) {
            if (id > 0) inbox[id] = maxOf(inbox[id] ?: 0, floor)
        }
        page(emptyList(), 0)
    }

    @Synchronized fun inboxPage(rows: List<TopicSummary>, complete: Boolean, fallback: Int) {
        version++
        hasInbox = true
        if (complete) {
            inbox.clear()
            summaryPm = 0
        }
        for (row in rows) {
            if (row.unseen || row.unreadPosts > 0) {
                // Match the row indicator: a first visit clears unseen, but unread replies
                // remain until the last reply has actually been reached.
                inbox[row.id] = if (row.unreadPosts > 0) maxOf(row.highestPostNumber, row.postsCount, 1) else 1
            } else {
                inbox.remove(row.id)
                if ((notices[row.id] ?: 0) <= row.highestPostNumber) notices.remove(row.id)
            }
        }
        publish(state.value?.notifications ?: fallback)
    }

    @Synchronized fun readThrough(topicId: Int, floor: Int) {
        val latest = maxOf(notices[topicId] ?: 0, inbox[topicId] ?: 0)
        if (latest <= 0 || floor < latest) return
        version++
        hasInbox = true
        notices.remove(topicId)
        inbox.remove(topicId)
        summaryPm = (summaryPm - 1).coerceAtLeast(0)
        publish(state.value?.notifications ?: 0)
    }

    @Synchronized fun readOne(fallback: Int) {
        version++
        hasPage = true
        publish((state.value?.notifications ?: fallback) - 1)
    }
}

internal val forumUnread = ForumUnread { UserApiKeyAuthManager.updateCachedUnreadNotifications(it) }
