package do_.linux.lindo.core.network

import do_.linux.lindo.core.model.UserNotificationItem

/**
 * 通知已读状态权威协调器：
 * - 维护当前登录会话内的本地已读账本 (`locallyReadIds`)、待确认回写队列 (`pendingMarkReadIds`)
 *   与服务端尚未核销的本地已读集合 (`unconfirmedOverlaidIds`)，支持跨进程持久化，
 *   防止进入帖子跳转时序竞争、后台 `/notifications.json` / `/session/current.json` / `MessageBus`
 *   轮询或重启 App 把已点开的通知与底部红点回滚为未读；
 * - 严格区分“原始服务端回包覆盖”与“本地缓存二次读取覆盖”，杜绝本地已覆盖的 `read=true` 误删 `pendingMarkReadIds`；
 * - 将话题实测已读楼层 (`confirmedFloorForTopic`) 自动映射到同一话题下楼层已覆盖的通知；
 * - 修正 60 条分页导致的 `maxOf` 未读数粘滞缺陷：只要第 0 页存在任何已读通知 (`pageUnread < items.size`)
 *   或总数不足一页，即以当前页精确未读数为准。
 */
object NotificationReadCoordinator {
    private const val FORMAT_VERSION = "v1"
    private const val MAX_TRACKED_IDS = 1_000
    private const val MAX_PENDING_IDS = 500
    private const val PERSIST_TRACKED_CAP = 300
    private const val PERSIST_PENDING_CAP = 150
    private val POST_FLOOR_READABLE_TYPES = setOf(1, 2, 3, 6, 7, 9, 15, 17, 36, 37, 38, 801, 802)

    @Volatile
    var onPersist: ((String) -> Unit)? = null

    fun isAutoReadableByTopicFloor(item: UserNotificationItem): Boolean =
        item.topicId > 0 &&
            item.postNumber > 0 &&
            item.count <= 1 &&
            item.notificationType in POST_FLOOR_READABLE_TYPES

    private var ownerUsername: String = ""
    private val locallyReadIds = LinkedHashSet<Int>()
    private val pendingMarkReadIds = LinkedHashSet<Int>()
    private val unconfirmedOverlaidIds = LinkedHashSet<Int>()

    private fun cleanOwner(username: String?): String =
        username?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it != "linuxdo_user" }.orEmpty()

    @Synchronized
    fun ensureOwner(username: String?) {
        val clean = cleanOwner(username)
        if (clean.isEmpty()) return
        if (ownerUsername.isNotEmpty() && ownerUsername != clean) {
            forumUnread.reset()
            locallyReadIds.clear()
            pendingMarkReadIds.clear()
            unconfirmedOverlaidIds.clear()
            ownerUsername = clean
            persistNowLocked()
            return
        }
        ownerUsername = clean
    }

    @Synchronized
    fun acknowledgeSingleRead(id: Int, wasUnreadOnServer: Boolean = true): Boolean {
        if (id <= 0) return false
        val added = addBounded(locallyReadIds, id, MAX_TRACKED_IDS)
        val pendingChanged = addBounded(pendingMarkReadIds, id, MAX_PENDING_IDS)
        var unconfirmedChanged = false
        if (wasUnreadOnServer) {
            unconfirmedChanged = addBounded(unconfirmedOverlaidIds, id, MAX_PENDING_IDS)
        }
        if (added || pendingChanged || unconfirmedChanged) {
            persistNowLocked()
        }
        return added
    }

    @Synchronized
    fun acknowledgeAllRead(knownIds: Collection<Int> = emptyList()) {
        var changed = pendingMarkReadIds.isNotEmpty() || unconfirmedOverlaidIds.isNotEmpty()
        for (id in knownIds) {
            if (id > 0 && addBounded(locallyReadIds, id, MAX_TRACKED_IDS)) {
                changed = true
            }
        }
        pendingMarkReadIds.clear()
        unconfirmedOverlaidIds.clear()
        if (changed) {
            persistNowLocked()
        }
    }

    @Synchronized
    fun onServerMarkReadConfirmed(id: Int) {
        if (id <= 0) return
        val removedPending = pendingMarkReadIds.remove(id)
        val removedUnconfirmed = unconfirmedOverlaidIds.remove(id)
        val addedLocal = addBounded(locallyReadIds, id, MAX_TRACKED_IDS)
        if (removedPending || removedUnconfirmed || addedLocal) {
            persistNowLocked()
        }
    }

    @Synchronized
    fun discardPendingId(id: Int) {
        if (id <= 0) return
        val removedPending = pendingMarkReadIds.remove(id)
        val removedUnconfirmed = unconfirmedOverlaidIds.remove(id)
        if (removedPending || removedUnconfirmed) {
            persistNowLocked()
        }
    }

    @Synchronized
    fun overlayNotifications(
        items: List<UserNotificationItem>,
        fromAuthoritativeServerPayload: Boolean = true,
        isAuthoritativePageZero: Boolean = false,
        pageSizeLimit: Int = 60,
        confirmedFloorForTopic: (Int) -> Int
    ): List<UserNotificationItem> {
        if (items.isEmpty()) {
            if (fromAuthoritativeServerPayload && isAuthoritativePageZero && unconfirmedOverlaidIds.isNotEmpty()) {
                unconfirmedOverlaidIds.clear()
                persistNowLocked()
            }
            return items
        }
        var changed = false
        if (fromAuthoritativeServerPayload && isAuthoritativePageZero && items.size < pageSizeLimit) {
            val rawUnreadIds = items.asSequence().filter { !it.read }.map { it.id }.toHashSet()
            val beforeSize = unconfirmedOverlaidIds.size
            unconfirmedOverlaidIds.retainAll { id -> id in rawUnreadIds || id in pendingMarkReadIds }
            // Any ID present in this complete (< pageSizeLimit) server list as read=true is already settled.
            val rawReadIds = items.asSequence().filter { it.read }.map { it.id }.toHashSet()
            unconfirmedOverlaidIds.removeAll(rawReadIds)
            if (unconfirmedOverlaidIds.size != beforeSize) {
                changed = true
            }
        }
        val mapped = items.map { item ->
            if (item.read) {
                if (fromAuthoritativeServerPayload) {
                    if (pendingMarkReadIds.remove(item.id)) changed = true
                    if (unconfirmedOverlaidIds.remove(item.id)) changed = true
                }
                item
            } else {
                val readLocally = item.id in locallyReadIds
                val readByTopicFloor = isAutoReadableByTopicFloor(item) &&
                    confirmedFloorForTopic(item.topicId) >= item.postNumber
                if (readLocally || readByTopicFloor) {
                    if (addBounded(locallyReadIds, item.id, MAX_TRACKED_IDS)) changed = true
                    if (readByTopicFloor) {
                        if (addBounded(pendingMarkReadIds, item.id, MAX_PENDING_IDS)) changed = true
                    }
                    if (fromAuthoritativeServerPayload) {
                        if (addBounded(unconfirmedOverlaidIds, item.id, MAX_PENDING_IDS)) changed = true
                    }
                    item.copy(read = true)
                } else {
                    item
                }
            }
        }
        if (changed) {
            persistNowLocked()
        }
        return mapped
    }

    /**
     * 对 `/session/current.json` 或 `MessageBus /notification/:id` 推送的服务端原始未读总数扣除本地已点开但尚未在服务端核销的条目数，
     * 既彻底阻止挑战期间服务端旧计数把底部红点重新点亮，又保证真正新到达的通知（`+1`）立即准确反映。
     */
    @Synchronized
    fun adjustExternalServerUnreadCount(serverReportedUnread: Int): Int =
        (serverReportedUnread.coerceAtLeast(0) - unconfirmedOverlaidIds.size).coerceAtLeast(0)

    @Synchronized
    fun snapshotPendingIds(): List<Int> = pendingMarkReadIds.toList()

    @Synchronized
    fun isLocallyRead(id: Int): Boolean = id > 0 && id in locallyReadIds

    fun resolveAuthoritativeUnreadCount(
        pageZeroItems: List<UserNotificationItem>,
        previousCachedCount: Int,
        pageSizeLimit: Int = 60
    ): Int {
        val pageUnread = pageZeroItems.count { !it.read && !it.isPrivateMessage }
        return if (pageZeroItems.size < pageSizeLimit || pageZeroItems.any { it.read }) {
            pageUnread
        } else {
            maxOf(previousCachedCount.coerceAtLeast(0), pageUnread)
        }
    }

    @Synchronized
    fun export(): String {
        if (ownerUsername.isEmpty() ||
            (locallyReadIds.isEmpty() && pendingMarkReadIds.isEmpty() && unconfirmedOverlaidIds.isEmpty())
        ) {
            return ""
        }
        fun encodeSet(set: LinkedHashSet<Int>, cap: Int): String =
            set.toList().takeLast(cap).joinToString(",")
        return listOf(
            FORMAT_VERSION,
            ownerUsername,
            encodeSet(locallyReadIds, PERSIST_TRACKED_CAP),
            encodeSet(pendingMarkReadIds, PERSIST_PENDING_CAP),
            encodeSet(unconfirmedOverlaidIds, PERSIST_PENDING_CAP)
        ).joinToString("|")
    }

    @Synchronized
    fun restore(encoded: String?) {
        forumUnread.reset()
        locallyReadIds.clear()
        pendingMarkReadIds.clear()
        unconfirmedOverlaidIds.clear()
        ownerUsername = ""
        val raw = encoded?.trim().orEmpty()
        if (raw.isEmpty()) return
        val parts = raw.split('|')
        if (parts.size < 4 || parts[0] != FORMAT_VERSION) return
        val restoredOwner = cleanOwner(parts[1])
        if (restoredOwner.isEmpty()) return
        ownerUsername = restoredOwner
        fun decodeInto(segment: String, target: LinkedHashSet<Int>, cap: Int) {
            if (segment.isBlank()) return
            for (token in segment.split(',')) {
                val id = token.trim().toIntOrNull() ?: continue
                if (id > 0) {
                    addBounded(target, id, cap)
                }
            }
        }
        decodeInto(parts[2], locallyReadIds, MAX_TRACKED_IDS)
        decodeInto(parts[3], pendingMarkReadIds, MAX_PENDING_IDS)
        if (parts.size >= 5) {
            decodeInto(parts[4], unconfirmedOverlaidIds, MAX_PENDING_IDS)
        } else {
            pendingMarkReadIds.forEach { addBounded(unconfirmedOverlaidIds, it, MAX_PENDING_IDS) }
        }
        pendingMarkReadIds.forEach { addBounded(locallyReadIds, it, MAX_TRACKED_IDS) }
    }

    @Synchronized
    fun clear(persist: Boolean = false) {
        forumUnread.reset()
        ownerUsername = ""
        locallyReadIds.clear()
        pendingMarkReadIds.clear()
        unconfirmedOverlaidIds.clear()
        if (persist) {
            runCatching { onPersist?.invoke("") }
        }
    }

    private fun persistNowLocked() {
        val hook = onPersist ?: return
        val payload = export()
        runCatching { hook(payload) }
    }

    private fun addBounded(set: LinkedHashSet<Int>, id: Int, maxEntries: Int): Boolean {
        if (set.contains(id)) return false
        set.add(id)
        while (set.size > maxEntries) {
            val iter = set.iterator()
            if (!iter.hasNext()) break
            iter.next()
            iter.remove()
        }
        return true
    }
}
