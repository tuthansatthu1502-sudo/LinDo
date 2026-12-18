package do_.linux.lindo.core.network

/**
 * 社区聊天已读水位与待补写回执协调器：
 * - 维护当前登录会话的本地已读水位 (`locallyReadThrough`)、服务端确认水位 (`serverConfirmedThrough`)
 *   与待回写队列 (`pendingMarkReads`)，支持跨进程持久化，避免切后台、重启或 Cloudflare 拦截
 *   `PUT /chat/api/channels/:id/read` / `GET /session/csrf.json` 时会话红点卡死或反复回弹；
 * - 用户在会话内看到最新消息后立即推进 `locallyReadThrough` 消除红点，同时保留 `pendingMarkReads`
 *   直至服务端 `2xx` 确认或后续 `/chat/api/me/channels` 快照证实 `memberRead` 已追平，并在过盾或网络恢复后自动静默补写。
 */
object ChatReadCoordinator {
    private const val FORMAT_VERSION = "v1"
    private const val MAX_TRACKED_CHANNELS = 160
    private const val MAX_PENDING_CHANNELS = 80
    private const val PERSIST_CHANNELS_CAP = 120

    @Volatile
    var onPersist: ((String) -> Unit)? = null

    private var ownerUsername: String = ""
    private val locallyReadThrough = LinkedHashMap<Int, Long>()
    private val serverConfirmedThrough = LinkedHashMap<Int, Long>()
    private val pendingMarkReads = LinkedHashMap<Int, Long>()

    private fun cleanOwner(username: String?): String =
        username?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it != "linuxdo_user" }.orEmpty()

    @Synchronized
    fun ensureOwner(username: String?) {
        val clean = cleanOwner(username)
        if (clean.isEmpty()) return
        if (ownerUsername.isNotEmpty() && ownerUsername != clean) {
            locallyReadThrough.clear()
            serverConfirmedThrough.clear()
            pendingMarkReads.clear()
            ownerUsername = clean
            persistNowLocked()
            return
        }
        ownerUsername = clean
    }

    @Synchronized
    fun acknowledgeLocalRead(username: String?, channelId: Int, throughMessageId: Long): Boolean {
        if (channelId <= 0 || throughMessageId <= 0L) return false
        ensureOwner(username)
        var changed = false
        val prevLocal = locallyReadThrough[channelId] ?: 0L
        if (throughMessageId > prevLocal) {
            putBounded(locallyReadThrough, channelId, throughMessageId, MAX_TRACKED_CHANNELS)
            changed = true
        }
        val confirmed = serverConfirmedThrough[channelId] ?: 0L
        if (throughMessageId > confirmed) {
            val prevPending = pendingMarkReads[channelId] ?: 0L
            if (throughMessageId > prevPending) {
                putBounded(pendingMarkReads, channelId, throughMessageId, MAX_PENDING_CHANNELS)
                changed = true
            }
        }
        if (changed) {
            persistNowLocked()
        }
        return changed
    }

    @Synchronized
    fun onServerMarkReadConfirmed(username: String?, channelId: Int, throughMessageId: Long) {
        if (channelId <= 0 || throughMessageId <= 0L) return
        ensureOwner(username)
        var changed = false
        val prevLocal = locallyReadThrough[channelId] ?: 0L
        if (throughMessageId > prevLocal) {
            putBounded(locallyReadThrough, channelId, throughMessageId, MAX_TRACKED_CHANNELS)
            changed = true
        }
        val prevConfirmed = serverConfirmedThrough[channelId] ?: 0L
        if (throughMessageId > prevConfirmed) {
            putBounded(serverConfirmedThrough, channelId, throughMessageId, MAX_TRACKED_CHANNELS)
            changed = true
        }
        val pending = pendingMarkReads[channelId]
        if (pending != null && pending <= throughMessageId) {
            pendingMarkReads.remove(channelId)
            changed = true
        }
        if (changed) {
            persistNowLocked()
        }
    }

    @Synchronized
    fun discardPendingChannel(username: String?, channelId: Int) {
        if (channelId <= 0) return
        val clean = cleanOwner(username)
        if (clean.isNotEmpty() && ownerUsername.isNotEmpty() && ownerUsername != clean) return
        if (pendingMarkReads.remove(channelId) != null) {
            persistNowLocked()
        }
    }

    @Synchronized
    internal fun reconcileChannelSnapshot(username: String?, channels: List<ChatChannel>) {
        if (channels.isEmpty()) return
        ensureOwner(username)
        var changed = false
        for (ch in channels) {
            if (ch.id <= 0) continue
            val serverRead = ch.memberRead ?: 0L
            if (serverRead > 0L) {
                if (serverRead > (serverConfirmedThrough[ch.id] ?: 0L)) {
                    putBounded(serverConfirmedThrough, ch.id, serverRead, MAX_TRACKED_CHANNELS)
                    changed = true
                }
                if (serverRead > (locallyReadThrough[ch.id] ?: 0L)) {
                    putBounded(locallyReadThrough, ch.id, serverRead, MAX_TRACKED_CHANNELS)
                    changed = true
                }
            }
            val pending = pendingMarkReads[ch.id]
            if (pending != null) {
                val mainClearedOnServer = ch.unread <= ch.threadUnread &&
                    (ch.lastId == null || ch.lastId >= pending)
                if (serverRead >= pending || mainClearedOnServer) {
                    val effectiveConfirmed = maxOf(serverRead, pending)
                    if (effectiveConfirmed > (serverConfirmedThrough[ch.id] ?: 0L)) {
                        putBounded(serverConfirmedThrough, ch.id, effectiveConfirmed, MAX_TRACKED_CHANNELS)
                    }
                    pendingMarkReads.remove(ch.id)
                    changed = true
                }
            }
        }
        if (changed) {
            persistNowLocked()
        }
    }

    @Synchronized
    fun snapshotLocalReadThrough(username: String?): Map<Int, Long> {
        val clean = cleanOwner(username)
        if (clean.isEmpty() || (ownerUsername.isNotEmpty() && ownerUsername != clean)) return emptyMap()
        return LinkedHashMap(locallyReadThrough)
    }

    @Synchronized
    fun snapshotServerConfirmedThrough(username: String?): Map<Int, Long> {
        val clean = cleanOwner(username)
        if (clean.isEmpty() || (ownerUsername.isNotEmpty() && ownerUsername != clean)) return emptyMap()
        return LinkedHashMap(serverConfirmedThrough)
    }

    @Synchronized
    fun snapshotPendingReads(username: String?): List<Pair<Int, Long>> {
        val clean = cleanOwner(username)
        if (clean.isEmpty() || (ownerUsername.isNotEmpty() && ownerUsername != clean)) return emptyList()
        return pendingMarkReads.entries.map { it.key to it.value }
    }

    @Synchronized
    fun export(): String {
        if (ownerUsername.isEmpty() ||
            (locallyReadThrough.isEmpty() && serverConfirmedThrough.isEmpty() && pendingMarkReads.isEmpty())
        ) {
            return ""
        }
        fun encodeMap(map: LinkedHashMap<Int, Long>, cap: Int): String =
            map.entries.toList().takeLast(cap).joinToString(",") { "${it.key}:${it.value}" }
        return listOf(
            FORMAT_VERSION,
            ownerUsername,
            encodeMap(locallyReadThrough, PERSIST_CHANNELS_CAP),
            encodeMap(serverConfirmedThrough, PERSIST_CHANNELS_CAP),
            encodeMap(pendingMarkReads, MAX_PENDING_CHANNELS)
        ).joinToString("|")
    }

    @Synchronized
    fun restore(encoded: String?) {
        locallyReadThrough.clear()
        serverConfirmedThrough.clear()
        pendingMarkReads.clear()
        ownerUsername = ""
        val raw = encoded?.trim().orEmpty()
        if (raw.isEmpty()) return
        val parts = raw.split('|')
        if (parts.size < 5 || parts[0] != FORMAT_VERSION) return
        val restoredOwner = cleanOwner(parts[1])
        if (restoredOwner.isEmpty()) return
        ownerUsername = restoredOwner
        fun decodeInto(segment: String, target: LinkedHashMap<Int, Long>, cap: Int) {
            if (segment.isBlank()) return
            for (token in segment.split(',')) {
                val sep = token.indexOf(':')
                if (sep <= 0) continue
                val chId = token.substring(0, sep).trim().toIntOrNull() ?: continue
                val msgId = token.substring(sep + 1).trim().toLongOrNull() ?: continue
                if (chId > 0 && msgId > 0L) {
                    putBounded(target, chId, maxOf(target[chId] ?: 0L, msgId), cap)
                }
            }
        }
        decodeInto(parts[2], locallyReadThrough, MAX_TRACKED_CHANNELS)
        decodeInto(parts[3], serverConfirmedThrough, MAX_TRACKED_CHANNELS)
        decodeInto(parts[4], pendingMarkReads, MAX_PENDING_CHANNELS)
        for ((chId, confirmedId) in serverConfirmedThrough) {
            if (confirmedId > (locallyReadThrough[chId] ?: 0L)) {
                putBounded(locallyReadThrough, chId, confirmedId, MAX_TRACKED_CHANNELS)
            }
            val pending = pendingMarkReads[chId]
            if (pending != null && pending <= confirmedId) {
                pendingMarkReads.remove(chId)
            }
        }
    }

    @Synchronized
    fun clear(persist: Boolean = false) {
        ownerUsername = ""
        locallyReadThrough.clear()
        serverConfirmedThrough.clear()
        pendingMarkReads.clear()
        if (persist) {
            runCatching { onPersist?.invoke("") }
        }
    }

    private fun persistNowLocked() {
        val hook = onPersist ?: return
        val payload = export()
        runCatching { hook(payload) }
    }

    private fun putBounded(map: LinkedHashMap<Int, Long>, key: Int, value: Long, maxEntries: Int) {
        map.remove(key)
        map[key] = value
        while (map.size > maxEntries) {
            val iter = map.entries.iterator()
            if (!iter.hasNext()) break
            iter.next()
            iter.remove()
        }
    }
}
