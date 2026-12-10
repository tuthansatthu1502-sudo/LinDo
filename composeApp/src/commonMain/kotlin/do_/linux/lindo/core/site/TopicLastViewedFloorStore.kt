package do_.linux.lindo.core.site

/**
 * Pure floor-resume plan returned by [resolveTopicOpenFloor].
 */
data class TopicOpenFloorPlan(
    val targetFloor: Int?,
    val resumedFromHistory: Boolean
)

/**
 * Lightweight geometry snapshot of a visible post row inside `TopicDetailScreen`'s `LazyColumn`.
 */
data class VisibleFloorSlice(
    val floor: Int,
    val offsetPx: Int,
    val sizePx: Int
)

/**
 * Persistent LRU store recording the exact last-viewed floor per topic (`topicId -> postNumber`),
 * so re-entering a long topic on Android (or desktop) resumes right where the reader left off
 * even after closing the topic or restarting the app (GitHub #3).
 *
 * Unlike `LinuxDoRepository.getServerConfirmedReadFloor` (which tracks the monotonic max floor
 * acknowledged by Discourse for unread-dot fading), this store preserves the exact reading anchor:
 * scrolling down from #1 to #42 saves #42, scrolling back up to #18 saves #18, and returning all
 * the way to #1 saves #1 so the reader is never yanked back down unexpectedly.
 */
object TopicLastViewedFloorStore {
    internal const val MAX_ENTRIES = 500
    private val lock = Any()
    private val floorsByTopic = LinkedHashMap<Int, Int>(64, 0.75f, true)
    private var dirty = false

    @Volatile
    var onPersist: ((String) -> Unit)? = null

    fun record(topicId: Int, floor: Int): Boolean {
        if (topicId <= 0 || floor <= 0) return false
        synchronized(lock) {
            val prev = floorsByTopic[topicId]
            if (prev == floor) return false
            floorsByTopic.remove(topicId)
            floorsByTopic[topicId] = floor
            while (floorsByTopic.size > MAX_ENTRIES) {
                val eldest = floorsByTopic.entries.iterator()
                if (!eldest.hasNext()) break
                eldest.next()
                eldest.remove()
            }
            dirty = true
            return true
        }
    }

    fun get(topicId: Int): Int? {
        if (topicId <= 0) return null
        synchronized(lock) {
            return floorsByTopic[topicId]
        }
    }

    fun remove(topicId: Int, persistNow: Boolean = false) {
        if (topicId <= 0) return
        val removed = synchronized(lock) {
            if (floorsByTopic.remove(topicId) != null) {
                dirty = true
                true
            } else {
                false
            }
        }
        if (removed && persistNow) {
            flushPendingPersist()
        }
    }

    fun clear(persist: Boolean = true) {
        val snapshot = synchronized(lock) {
            val hadData = floorsByTopic.isNotEmpty() || dirty
            floorsByTopic.clear()
            dirty = false
            if (persist && hadData) "" else null
        }
        if (snapshot != null) {
            onPersist?.invoke(snapshot)
        }
    }

    fun export(): String = synchronized(lock) {
        floorsByTopic.entries.joinToString(",") { (tid, floor) -> "$tid:$floor" }
    }

    fun restore(encoded: String?) {
        synchronized(lock) {
            floorsByTopic.clear()
            dirty = false
            val raw = encoded?.trim().orEmpty()
            if (raw.isEmpty()) return
            for (token in raw.split(',')) {
                val sep = token.indexOf(':')
                if (sep <= 0) continue
                val tid = token.substring(0, sep).trim().toIntOrNull() ?: continue
                val floor = token.substring(sep + 1).trim().toIntOrNull() ?: continue
                if (tid <= 0 || floor <= 0) continue
                floorsByTopic.remove(tid)
                floorsByTopic[tid] = floor
                while (floorsByTopic.size > MAX_ENTRIES) {
                    val eldest = floorsByTopic.entries.iterator()
                    if (!eldest.hasNext()) break
                    eldest.next()
                    eldest.remove()
                }
            }
        }
    }

    fun flushPendingPersist() {
        val snapshot = synchronized(lock) {
            if (!dirty) return
            dirty = false
            floorsByTopic.entries.joinToString(",") { (tid, floor) -> "$tid:$floor" }
        }
        onPersist?.invoke(snapshot)
    }

    internal fun resetForTest() {
        synchronized(lock) {
            floorsByTopic.clear()
            dirty = false
        }
        onPersist = null
    }
}

private fun clampResumeFloor(floor: Int, topicHighestPostNumber: Int): Int? {
    val clamped = if (topicHighestPostNumber > 1) {
        floor.coerceIn(1, topicHighestPostNumber)
    } else {
        floor.coerceAtLeast(1)
    }
    return clamped.takeIf { it > 1 }
}

/**
 * Resolves the target floor when opening a topic:
 * 1. Explicit target floor (notifications, quote jumps, deep links, drafts) ALWAYS wins.
 * 2. Manual retry / cache bypass refreshes cleanly without hijacking floor.
 * 3. Active multi-tab in-memory floor (`openTabFloor`) wins when `keepOpenTopics` is active.
 * 4. If `rememberReadingFloor` is enabled:
 *    - Prefer local exact last-viewed floor (`localLastViewedFloor`); note that a recorded `1`
 *      explicitly means the reader scrolled back to OP and must NOT be overridden by a higher
 *      server `last_read_post_number`.
 *    - Otherwise (first open on this device), fall back to `serverLastReadFloor` if `> 1`.
 */
internal fun resolveTopicOpenFloor(
    explicitTargetFloor: Int?,
    isManualRetry: Boolean,
    bypassCache: Boolean,
    openTabFloor: Int?,
    rememberReadingFloor: Boolean,
    localLastViewedFloor: Int?,
    serverLastReadFloor: Int?,
    topicHighestPostNumber: Int
): TopicOpenFloorPlan {
    val explicit = explicitTargetFloor?.takeIf { it > 0 }
    if (explicit != null) {
        return TopicOpenFloorPlan(targetFloor = explicit, resumedFromHistory = false)
    }
    if (isManualRetry || bypassCache) {
        return TopicOpenFloorPlan(targetFloor = null, resumedFromHistory = false)
    }
    val tabFloor = openTabFloor?.takeIf { it > 1 }
    if (tabFloor != null) {
        return TopicOpenFloorPlan(
            targetFloor = clampResumeFloor(tabFloor, topicHighestPostNumber),
            resumedFromHistory = false
        )
    }
    if (!rememberReadingFloor) {
        return TopicOpenFloorPlan(targetFloor = null, resumedFromHistory = false)
    }
    if (localLastViewedFloor != null) {
        if (localLastViewedFloor <= 1) {
            return TopicOpenFloorPlan(targetFloor = null, resumedFromHistory = false)
        }
        val target = clampResumeFloor(localLastViewedFloor, topicHighestPostNumber)
        return TopicOpenFloorPlan(targetFloor = target, resumedFromHistory = target != null)
    }
    val serverFloor = serverLastReadFloor?.takeIf { it > 1 }
    if (serverFloor != null) {
        val target = clampResumeFloor(serverFloor, topicHighestPostNumber)
        return TopicOpenFloorPlan(targetFloor = target, resumedFromHistory = target != null)
    }
    return TopicOpenFloorPlan(targetFloor = null, resumedFromHistory = false)
}

/**
 * Computes the reader's visual anchor floor from the visible `LazyColumn` post rows.
 * Skips a tiny trailing sliver of a previous post peeking at the top edge so re-entering
 * lands directly on the post that actually occupied the viewport.
 */
internal fun resolveAnchorVisibleFloor(
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    firstLoadedFloor: Int?,
    visiblePostSlices: List<VisibleFloorSlice>,
    viewportStartOffset: Int = 0
): Int? {
    if (firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0 && firstLoadedFloor == 1) {
        return 1
    }
    if (visiblePostSlices.isEmpty()) {
        return if (firstVisibleItemIndex == 0 && firstLoadedFloor == 1) 1 else null
    }
    // Skip items that are completely above `viewportStartOffset` (e.g. tucked behind top
    // `contentPadding` / floating header bar) or only show a tiny trailing sliver at the top edge.
    for (i in visiblePostSlices.indices) {
        val slice = visiblePostSlices[i]
        val visiblePx = (slice.offsetPx + slice.sizePx) - viewportStartOffset
        val hasNext = i < visiblePostSlices.lastIndex
        if (!hasNext) return slice.floor
        if (visiblePx <= 0) continue
        val sliverThresholdPx = if (slice.sizePx > 0) minOf(slice.sizePx / 3, 48) else 0
        if (visiblePx >= sliverThresholdPx) {
            return slice.floor
        }
    }
    return visiblePostSlices.last().floor
}
