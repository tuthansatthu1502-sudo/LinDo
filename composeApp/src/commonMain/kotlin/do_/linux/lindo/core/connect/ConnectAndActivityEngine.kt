package do_.linux.lindo.core.connect

import do_.linux.lindo.core.copy.platformCopy

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import do_.linux.lindo.core.copy.LinDoCommonCopy
import do_.linux.lindo.core.copy.LinDoNetworkCopy
import do_.linux.lindo.core.runUiSafeStateWrite
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

/**
 * Discourse 在线与每日访问（`days_visited` / 连续登录）保活服务 (`UserPresenceService`)
 *
 * 核心原理解析：
 * Discourse 后端 (`ApplicationController#update_last_seen!`) 仅在以下条件满足时才会更新
 * `user.last_seen_at` 并写入 `user_visits` 表（即计入连续登录天数与 Connect 访问天数）：
 * 1. 请求未携带 `Discourse-Background: true`；
 * 2. 当请求为 XHR (`X-Requested-With: XMLHttpRequest`) 时，必须携带 `Discourse-Present: true`。
 *
 * 早期第三方客户端之所以出现“刷了半天帖子却断签/不计访问天数”，正是因为未在用户交互期间携带
 * `Discourse-Present: true` 头，或所有请求都误带了后台静默标记。
 */
object UserPresenceService {
    private const val USER_UNSEEN_TIMEOUT_MS = 60_000L
    private const val ACTIVITY_DEBOUNCE_MS = 1_000L

    @Volatile
    var isForeground: Boolean = true
        private set

    var isForegroundState by mutableStateOf(true)
        private set

    @Volatile
    var lastUserActivityEpochMs: Long = System.currentTimeMillis()
        private set

    var todayVisitConfirmed by mutableStateOf(false)
        private set

    var lastVisitSyncTimeText by mutableStateOf(LinDoNetworkCopy.SYNC_UNCONFIRMED.text)
        private set

    fun setAppForeground(foreground: Boolean, countAsActivity: Boolean = true) {
        isForeground = foreground
        runUiSafeStateWrite {
            isForegroundState = foreground
        }
        if (foreground && countAsActivity) {
            markUserActivity()
        }
    }

    fun markUserActivity(nowMs: Long = System.currentTimeMillis()) {
        if (!isForeground) return
        if (kotlin.math.abs(nowMs - lastUserActivityEpochMs) < ACTIVITY_DEBOUNCE_MS) return
        lastUserActivityEpochMs = nowMs
    }

    fun isPresent(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!isForeground) return false
        return (nowMs - lastUserActivityEpochMs) < USER_UNSEEN_TIMEOUT_MS
    }

    fun recordSuccessfulForegroundRequest() {
        runUiSafeStateWrite {
            todayVisitConfirmed = true
            lastVisitSyncTimeText = LinDoCommonCopy.JUST_NOW.text
        }
    }

    /**
     * 生成对齐 Discourse 官方前端的在岗请求头
     */
    fun buildPresenceHeaders(
        isBackgroundTimingRequest: Boolean = false,
        isLoggedIn: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
        silenceLogger: Boolean = isBackgroundTimingRequest,
        includeOrigin: Boolean = true
    ): Map<String, String> {
        val headers = LinkedHashMap<String, String>()
        headers["X-Requested-With"] = "XMLHttpRequest"
        if (includeOrigin) {
            headers["Origin"] = "https://linux.do"
        }
        headers["Referer"] = "https://linux.do/"
        headers["Sec-Fetch-Dest"] = "empty"
        headers["Sec-Fetch-Mode"] = "cors"
        headers["Sec-Fetch-Site"] = "same-origin"

        if (isLoggedIn) {
            headers["Discourse-Logged-In"] = "true"
        }

        if (isBackgroundTimingRequest) {
            // /topics/timings 属于高频阅读心跳，带静默日志头；普通后台只读请求不附加 X-SILENCE-LOGGER
            if (silenceLogger) {
                headers["X-SILENCE-LOGGER"] = "true"
            }
            headers["Discourse-Background"] = "true"
        } else if (isPresent(nowMs)) {
            // 用户前台交互请求携带 Discourse-Present: true，触发后端写入 user_visits 记录连登天数
            headers["Discourse-Present"] = "true"
        }
        return headers
    }
}

/**
 * 待上报的合并阅读时长批次
 */
data class ConsolidatedTimingBatch(
    val topicId: Int,
    var topicTimeMs: Int,
    val timingsMs: MutableMap<Int, Int>
)

/**
 * Discourse 帖子阅读时长与已读楼层追踪器 (`ScreenTrackEngine`)
 *
 * 对齐 Discourse 前端 `screen-track.js` 状态机：
 * 1. 打开话题时结合 `GET /t/{id}.json?track_visit=true` + `Discourse-Track-View: 1` 记录「浏览话题 (`topics_entered`)」；
 * 2. 阅读过程中每秒 (`tick`) 为当前视口内可见楼层 (`onscreenPostNumbers`) 累加毫秒时长；
 * 3. 当有新楼层首次进入视野达到阈值（`rush`）或离开话题时，立即合并上报 `POST /topics/timings`：
 *    `topic_id={id}&topic_time={ms}&timings[{postNumber}]={ms}`；
 * 4. 临时网络失败会合并回内存队列并指数退避重传；进程被杀时尚未持久化的队列仍可能丢失。
 */
internal enum class TimingBatchOutcome {
    CONFIRMED,
    SITE_VERIFICATION_BLOCKED,
    LOCALLY_DEFERRED,
    PERMANENT_DROP,
    RETRYABLE_FAILURE;

    companion object {
        private val retryableStatusCodes = setOf(403, 405, 429, 500, 501, 502, 503, 504)
        private val permanentDropStatusCodes = setOf(400, 401, 404, 410, 422)

        fun classify(statusCode: Int?): TimingBatchOutcome = when {
            statusCode != null && statusCode in 200..299 -> CONFIRMED
            statusCode == ScreenTrackEngine.STATUS_LOCALLY_DEFERRED -> LOCALLY_DEFERRED
            statusCode == ScreenTrackEngine.STATUS_SITE_VERIFICATION_REQUIRED -> SITE_VERIFICATION_BLOCKED
            statusCode != null && statusCode in permanentDropStatusCodes -> PERMANENT_DROP
            statusCode == null || statusCode == 0 || statusCode in retryableStatusCodes -> RETRYABLE_FAILURE
            else -> PERMANENT_DROP
        }
    }
}

internal enum class ConnectQualificationStatus {
    QUALIFIED,
    UNQUALIFIED,
    UNSPECIFIED;

    companion object {
        private val negativeMarkers = listOf("不符合", "未达标", "未达到", "不满足")

        fun classify(badgeClasses: String, badgeText: String, htmlContent: String): ConnectQualificationStatus {
            if (negativeMarkers.any { badgeText.contains(it) }) {
                return UNQUALIFIED
            }
            val explicitlyQualified = badgeClasses.contains("badge-success") ||
                badgeText.contains(LinDoNetworkCopy.CONNECT_QUALIFIED.text) ||
                badgeText.contains("符合") ||
                htmlContent.contains("符合信任等级 3")
            return if (explicitlyQualified) QUALIFIED else UNSPECIFIED
        }
    }
}

object ScreenTrackEngine {
    const val STATUS_SITE_VERIFICATION_REQUIRED = -403
    const val STATUS_LOCALLY_DEFERRED = -429
    private const val PAUSE_UNLESS_SCROLLED_MS = 3 * 60 * 1000L
    private const val MAX_TRACKING_TIME_PER_POST_MS = 6 * 60 * 1000
    // 对齐官方 Discourse screen-track.js FLUSH_INTERVAL = 60000ms（新读楼层通过 hasUnreadRush 节流上报），降低后台写请求触发 CF 风控概率
    private const val FLUSH_INTERVAL_MS = 60_000L
    private const val MIN_RUSH_FLUSH_GAP_MS = 6_000L
    private const val MAX_TOPIC_RETRIES = 3
    internal const val MAX_PENDING_TOPICS = 200
    private const val MAX_TRACKED_READ_POSTS = 2_000
    private val BACKOFF_DELAYS_MS = longArrayOf(5_000L, 10_000L, 20_000L, 40_000L)
    private val VERIFICATION_BLOCK_BACKOFF_MS = longArrayOf(90_000L, 90_000L, 90_000L, 180_000L, 360_000L, 600_000L)
    private val persistJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Serializable
    internal data class PersistedTimingBatchDto(
        val topicId: Int,
        val topicTimeMs: Int,
        val timings: Map<Int, Int>,
        val lastAccumulatedAtMs: Long = 0L
    )

    @Serializable
    internal data class PersistedTimingQueueDto(
        val version: Int = 1,
        val owner: String,
        val batches: List<PersistedTimingBatchDto>
    )

    var ownerUsernameProvider: (() -> String?)? = null
    var onPersistPendingQueue: ((ownerKey: String, json: String?) -> Unit)? = null

    internal fun verificationBlockDelayMsForStreak(streak: Int): Long =
        VERIFICATION_BLOCK_BACKOFF_MS[(streak - 1).coerceIn(0, VERIFICATION_BLOCK_BACKOFF_MS.lastIndex)]
    private val lock = Any()
    private val flushSignal = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)

    private var currentTopicId: Int? = null
    private var lastTickEpochMs: Long = 0L
    private var lastScrolledEpochMs: Long = 0L
    private var lastTimingsFlushEpochMs: Long = 0L
    private var accumulatedSinceFlushMs: Long = 0L
    private var currentTopicTimeMs: Int = 0
    private var initialLastReadPostNumber: Int = 0

    private val currentTimingsMs = LinkedHashMap<Int, Int>()
    private val totalTimingsMs = LinkedHashMap<Int, Int>()
    private val alreadyReadPostsInCurrentTopic = HashSet<Int>()
    private val readPostsSet = LinkedHashSet<Pair<Int, Int>>()
    // Visual reading feedback is independent of network acknowledgement/retry bookkeeping.
    private val locallyViewedPosts = LinkedHashSet<Pair<Int, Int>>()
    private val locallyVisitedTopics = LinkedHashSet<Int>()
    private val localMaxViewedFloorByTopic = LinkedHashMap<Int, Int>()
    var localReadVersion by mutableLongStateOf(0L)
        private set

    fun isPostViewedLocally(topicId: Int, postNumber: Int): Boolean = synchronized(lock) {
        locallyViewedPosts.contains(topicId to postNumber)
    }

    fun isTopicVisitedLocally(topicId: Int): Boolean = synchronized(lock) {
        topicId > 0 && locallyVisitedTopics.contains(topicId)
    }

    fun getLocalViewedMaxFloor(topicId: Int): Int = synchronized(lock) {
        if (topicId > 0) localMaxViewedFloorByTopic[topicId] ?: 0 else 0
    }

    private fun recordLocalVisitedTopicLocked(topicId: Int): Boolean {
        if (topicId <= 0) return false
        if (!locallyVisitedTopics.add(topicId)) return false
        while (locallyVisitedTopics.size > MAX_TRACKED_READ_POSTS) {
            val it = locallyVisitedTopics.iterator()
            if (!it.hasNext()) break
            it.next()
            it.remove()
        }
        return true
    }

    private fun advanceLocalMaxFloorLocked(topicId: Int, floor: Int): Boolean {
        if (topicId <= 0 || floor <= 0) return false
        val prev = localMaxViewedFloorByTopic[topicId] ?: 0
        if (floor <= prev) return false
        localMaxViewedFloorByTopic.remove(topicId)
        localMaxViewedFloorByTopic[topicId] = floor
        while (localMaxViewedFloorByTopic.size > MAX_TRACKED_READ_POSTS) {
            val it = localMaxViewedFloorByTopic.entries.iterator()
            if (!it.hasNext()) break
            it.next()
            it.remove()
        }
        return true
    }

    fun markTopicVisitedLocally(topicId: Int, initialFloor: Int = 0) {
        if (topicId <= 0) return
        val mutated = synchronized(lock) {
            val visitedAdded = recordLocalVisitedTopicLocked(topicId)
            val floorAdvanced = advanceLocalMaxFloorLocked(topicId, initialFloor)
            visitedAdded || floorAdvanced
        }
        if (mutated) {
            runUiSafeStateWrite { localReadVersion += 1L }
        }
    }

    fun recordLocalTopicFloorViewed(topicId: Int, floor: Int) {
        if (topicId <= 0 || floor <= 0) return
        val mutated = synchronized(lock) {
            val visitedAdded = recordLocalVisitedTopicLocked(topicId)
            val floorAdvanced = advanceLocalMaxFloorLocked(topicId, floor)
            visitedAdded || floorAdvanced
        }
        if (mutated) {
            runUiSafeStateWrite { localReadVersion += 1L }
        }
    }

    private var sessionReadingMilliseconds = 0L
    private val consolidatedQueue = ArrayList<ConsolidatedTimingBatch>()
    private val retryCounts = HashMap<Int, Int>()

    private var onscreenPosts: Set<Int> = emptySet()
    private var consecutiveFailures: Int = 0
    private var consecutiveVerificationBlocks: Int = 0
    private var blockSendingUntilEpochMs: Long = 0L
    private var lastPacedDispatchMs: Long? = null

    // UI 可观测的实时活跃度指标（让用户直观看到每次阅读与刷帖都在实时同步）
    var sessionTopicsEntered by mutableIntStateOf(0)
        private set

    var sessionPostsRead by mutableIntStateOf(0)
        private set

    var sessionReadingSeconds by mutableLongStateOf(0L)
        private set

    var pendingBatchesCount by mutableIntStateOf(0)
        private set

    private val serverConfirmedReadPosts = LinkedHashSet<Pair<Int, Int>>()

    private fun addBoundedReadPostLocked(set: LinkedHashSet<Pair<Int, Int>>, entry: Pair<Int, Int>): Boolean {
        if (!set.add(entry)) return false
        while (set.size > MAX_TRACKED_READ_POSTS) {
            val it = set.iterator()
            if (!it.hasNext()) break
            it.next()
            it.remove()
        }
        return true
    }

    var serverConfirmedReadVersion by mutableLongStateOf(0L)
        private set

    fun isPostConfirmedReadByServer(topicId: Int, postNumber: Int): Boolean = synchronized(lock) {
        serverConfirmedReadPosts.contains(topicId to postNumber)
    }

    fun clearServerConfirmedReadPosts() = synchronized(lock) {
        if (serverConfirmedReadPosts.isNotEmpty()) {
            serverConfirmedReadPosts.clear()
            runUiSafeStateWrite {
                serverConfirmedReadVersion += 1L
            }
        }
    }

    suspend fun awaitFlushSignalOrTimeout(timeoutMs: Long) {
        kotlinx.coroutines.withTimeoutOrNull(timeoutMs) {
            flushSignal.receive()
        }
    }

    fun onTopicEntered(
        topicId: Int,
        initialVisiblePosts: Set<Int> = setOf(1),
        nowMs: Long = System.currentTimeMillis(),
        initialReadPosts: Set<Int> = emptySet(),
        initialLastReadPostNumber: Int = 0
    ) {
        synchronized(lock) {
            if (currentTopicId != null && currentTopicId != topicId) {
                onTopicExitedLocked(currentTopicId!!, nowMs)
            }
            resetCurrentTopicStateLocked(nowMs)
            currentTopicId = topicId
            onscreenPosts = initialVisiblePosts
            this.initialLastReadPostNumber = initialLastReadPostNumber.coerceAtLeast(0)
            if (initialReadPosts.isNotEmpty()) {
                alreadyReadPostsInCurrentTopic.addAll(initialReadPosts)
            }
            runUiSafeStateWrite {
                sessionTopicsEntered += 1
            }
        }
        UserPresenceService.markUserActivity(nowMs)
    }

    /**
     * Registers posts already marked read by Discourse (`post.isRead == true` or `<= lastReadPostNumber`)
     * once topic detail loads asynchronously, preventing `hasUnreadRush` from firing spurious immediate
     * `POST /topics/timings` bursts when revisiting previously read floors.
     */
    fun markAlreadyReadPosts(
        topicId: Int,
        postNumbers: Collection<Int>,
        lastReadPostNumber: Int = 0
    ) {
        if (topicId <= 0) return
        synchronized(lock) {
            if (currentTopicId != topicId) return
            if (lastReadPostNumber > initialLastReadPostNumber) {
                initialLastReadPostNumber = lastReadPostNumber
            }
            for (postNum in postNumbers) {
                if (postNum > 0) {
                    alreadyReadPostsInCurrentTopic.add(postNum)
                }
            }
        }
    }

    fun updateVisiblePosts(visiblePostNumbers: Set<Int>, nowMs: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            onscreenPosts = visiblePostNumbers
        }
    }

    fun onUserScrolled(nowMs: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            lastScrolledEpochMs = nowMs
        }
        UserPresenceService.markUserActivity(nowMs)
    }

    fun isPostRead(topicId: Int, postNumber: Int): Boolean = synchronized(lock) {
        readPostsSet.contains(topicId to postNumber)
    }

    fun markPostReadLocally(topicId: Int, postNumber: Int) {
        if (topicId > 0 && postNumber > 0) {
            synchronized(lock) {
                if (addBoundedReadPostLocked(readPostsSet, topicId to postNumber)) {
                    runUiSafeStateWrite {
                        sessionPostsRead += 1
                    }
                }
            }
        }
    }

    private fun accumulateTickAndCheckFlushLocked(nowMs: Long): Boolean {
        val topicId = currentTopicId ?: return false
        if (topicId <= 0) return false
        if (!UserPresenceService.isForeground) {
            lastTickEpochMs = nowMs
            return false
        }

        if (lastTickEpochMs == 0L) {
            lastTickEpochMs = nowMs
            lastScrolledEpochMs = nowMs
            return false
        }

        // 超过 3 分钟无滚动则暂停计时，避免被服务端判定为挂机无效时长
        if (nowMs - lastScrolledEpochMs > PAUSE_UNLESS_SCROLLED_MS) {
            lastTickEpochMs = nowMs
            return false
        }

        val diffMs = (nowMs - lastTickEpochMs).coerceIn(0L, 3_000L).toInt()
        lastTickEpochMs = nowMs
        accumulatedSinceFlushMs += diffMs
        currentTopicTimeMs += diffMs
        sessionReadingMilliseconds += diffMs
        val nextReadingSeconds = sessionReadingMilliseconds / 1000L
        if (nextReadingSeconds != sessionReadingSeconds) {
            runUiSafeStateWrite {
                sessionReadingSeconds = nextReadingSeconds
            }
        }

        var newlyViewed = false
        for (postNumber in onscreenPosts) {
            currentTimingsMs[postNumber] = (currentTimingsMs[postNumber] ?: 0) + diffMs
            val visibleTime = (totalTimingsMs[postNumber] ?: 0) + currentTimingsMs.getValue(postNumber)
            if (visibleTime >= 1_000) {
                if (addBoundedReadPostLocked(locallyViewedPosts, topicId to postNumber)) {
                    newlyViewed = true
                }
                if (recordLocalVisitedTopicLocked(topicId)) {
                    newlyViewed = true
                }
                if (advanceLocalMaxFloorLocked(topicId, postNumber)) {
                    newlyViewed = true
                }
            }
        }
        if (newlyViewed) runUiSafeStateWrite { localReadVersion += 1L }

        // 检查是否有真正未读的新楼层累积满 1 秒（rush 节流上报：跳过已读楼层，且两次 rush 至少间隔 6s，避免快速滑帖打爆 /topics/timings）
        val canRushNow = lastTimingsFlushEpochMs == 0L || (nowMs - lastTimingsFlushEpochMs) >= MIN_RUSH_FLUSH_GAP_MS
        val hasUnreadRush = canRushNow && currentTimingsMs.entries.any { (postNum, ms) ->
            ms >= 1_000 &&
                !totalTimingsMs.containsKey(postNum) &&
                postNum > initialLastReadPostNumber &&
                !alreadyReadPostsInCurrentTopic.contains(postNum) &&
                !readPostsSet.contains(topicId to postNum) &&
                !serverConfirmedReadPosts.contains(topicId to postNum)
        }

        return accumulatedSinceFlushMs >= FLUSH_INTERVAL_MS || hasUnreadRush
    }

    /**
     * 每秒调用一次，累加当前屏幕可见楼层的阅读毫秒数；若达到上报条件，直接入队唤醒发送器（不做出队再回塞）
     */
    fun tickAndEnqueue(nowMs: Long = System.currentTimeMillis()): Boolean {
        val enqueued = synchronized(lock) {
            if (accumulateTickAndCheckFlushLocked(nowMs)) {
                enqueueCurrentTopicTimingsLocked(nowMs)
            } else {
                false
            }
        }
        if (enqueued) flushPendingPersist()
        return enqueued
    }

    /**
     * 每秒调用一次，累加当前屏幕可见楼层的阅读毫秒数
     * @return 若达到上报条件，返回待发送的批次
     */
    fun tick(nowMs: Long = System.currentTimeMillis()): ConsolidatedTimingBatch? = synchronized(lock) {
        if (accumulateTickAndCheckFlushLocked(nowMs)) {
            return flushCurrentTopicLocked(nowMs)
        }
        return null
    }

    fun flushCurrentTopic(nowMs: Long = System.currentTimeMillis()): ConsolidatedTimingBatch? = synchronized(lock) {
        flushCurrentTopicLocked(nowMs)
    }

    internal fun enqueueCurrentTopic(nowMs: Long = System.currentTimeMillis()) {
        val enqueued = synchronized(lock) {
            enqueueCurrentTopicTimingsLocked(nowMs)
        }
        if (enqueued) flushPendingPersist()
    }

    private fun enqueueCurrentTopicTimingsLocked(nowMs: Long = System.currentTimeMillis()): Boolean {
        val topicId = currentTopicId ?: return false
        val newTimings = LinkedHashMap<Int, Int>()
        var newlyAddedPosts = 0

        for ((postNumber, timeMs) in currentTimingsMs) {
            val prevTotal = totalTimingsMs[postNumber] ?: 0
            if (timeMs > 0 && prevTotal < MAX_TRACKING_TIME_PER_POST_MS) {
                totalTimingsMs[postNumber] = prevTotal + timeMs
                newTimings[postNumber] = timeMs
                if (addBoundedReadPostLocked(readPostsSet, topicId to postNumber)) {
                    newlyAddedPosts += 1
                }
            }
        }
        if (newlyAddedPosts > 0) {
            runUiSafeStateWrite {
                sessionPostsRead += newlyAddedPosts
            }
        }
        currentTimingsMs.clear()

        if (newTimings.isNotEmpty() && currentTopicTimeMs > 0) {
            consolidateBatchLocked(topicId, currentTopicTimeMs, newTimings)
            currentTopicTimeMs = 0
            lastTimingsFlushEpochMs = nowMs
        }
        accumulatedSinceFlushMs = 0L
        return newTimings.isNotEmpty()
    }

    private fun flushCurrentTopicLocked(nowMs: Long): ConsolidatedTimingBatch? {
        if (!enqueueCurrentTopicTimingsLocked(nowMs)) return null
        return popNextSendableBatchLocked(nowMs)
    }

    fun onTopicExited(topicId: Int, nowMs: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            onTopicExitedLocked(topicId, nowMs)
        }
        flushPendingPersist()
    }

    private fun onTopicExitedLocked(topicId: Int, nowMs: Long) {
        if (currentTopicId != topicId) return
        var newlyViewedOnExit = false
        if (currentTimingsMs.isEmpty() && onscreenPosts.isNotEmpty() && lastTickEpochMs > 0L && nowMs > lastTickEpochMs) {
            val remainderMs = (nowMs - lastTickEpochMs).coerceIn(150L, 3_000L).toInt()
            currentTopicTimeMs += remainderMs
            for (postNumber in onscreenPosts) {
                val nextCur = (currentTimingsMs[postNumber] ?: 0) + remainderMs
                currentTimingsMs[postNumber] = nextCur
                val totalVisible = (totalTimingsMs[postNumber] ?: 0) + nextCur
                if (totalVisible >= 450) {
                    if (addBoundedReadPostLocked(locallyViewedPosts, topicId to postNumber)) {
                        newlyViewedOnExit = true
                    }
                    if (recordLocalVisitedTopicLocked(topicId)) {
                        newlyViewedOnExit = true
                    }
                    if (advanceLocalMaxFloorLocked(topicId, postNumber)) {
                        newlyViewedOnExit = true
                    }
                }
            }
            lastTickEpochMs = nowMs
        }
        if (newlyViewedOnExit) {
            runUiSafeStateWrite { localReadVersion += 1L }
        }
        // Disposal must enqueue, never launch work into a scope that Compose is cancelling.
        enqueueCurrentTopicTimingsLocked(nowMs)
        currentTopicId = null
        onscreenPosts = emptySet()
    }

    fun consolidateBatch(topicId: Int, topicTimeMs: Int, timingsMs: Map<Int, Int>) {
        synchronized(lock) {
            consolidateBatchLocked(topicId, topicTimeMs, timingsMs)
        }
        flushPendingPersist()
    }

    private fun consolidateBatchLocked(
        topicId: Int,
        topicTimeMs: Int,
        timingsMs: Map<Int, Int>,
        moveToTail: Boolean = false
    ) {
        if (timingsMs.isEmpty()) return
        val existingIdx = consolidatedQueue.indexOfFirst { it.topicId == topicId }
        if (existingIdx >= 0) {
            val existing = consolidatedQueue[existingIdx]
            existing.topicTimeMs += topicTimeMs
            for ((postNum, ms) in timingsMs) {
                existing.timingsMs[postNum] = (existing.timingsMs[postNum] ?: 0) + ms
            }
            if (moveToTail && existingIdx != consolidatedQueue.lastIndex) {
                consolidatedQueue.removeAt(existingIdx)
                consolidatedQueue.add(existing)
            }
        } else {
            if (consolidatedQueue.size >= MAX_PENDING_TOPICS) {
                val dropped = consolidatedQueue.removeAt(0)
                retryCounts.remove(dropped.topicId)
            }
            consolidatedQueue.add(
                ConsolidatedTimingBatch(
                    topicId = topicId,
                    topicTimeMs = topicTimeMs,
                    timingsMs = LinkedHashMap(timingsMs)
                )
            )
        }
        runUiSafeStateWrite {
            pendingBatchesCount = consolidatedQueue.size
        }
        flushSignal.trySend(Unit)
    }

    fun hasPendingWork(): Boolean = synchronized(lock) {
        consolidatedQueue.isNotEmpty()
    }

    fun popNextSendableBatch(
        nowMs: Long = System.currentTimeMillis(),
        minSpacingMs: Long = 0L
    ): ConsolidatedTimingBatch? = synchronized(lock) {
        // Activity pause and the Compose drain may both be awake. Reserve the slot
        // under the queue lock, only when a batch actually leaves the queue.
        if (minSpacingMs > 0L) {
            val last = lastPacedDispatchMs
            if (last != null && nowMs - last in 0L until minSpacingMs) return null
        }
        popNextSendableBatchLocked(nowMs)?.also {
            if (minSpacingMs > 0L) lastPacedDispatchMs = nowMs
        }
    }

    private fun popNextSendableBatchLocked(nowMs: Long): ConsolidatedTimingBatch? {
        if (consolidatedQueue.isEmpty()) return null
        if (nowMs < blockSendingUntilEpochMs) return null
        val batch = consolidatedQueue.removeAt(0)
        runUiSafeStateWrite {
            pendingBatchesCount = consolidatedQueue.size
        }
        return batch
    }

    private fun releaseUnconfirmedFloorTrackingLocked(batch: ConsolidatedTimingBatch) {
        if (currentTopicId != batch.topicId) return
        for (postNum in batch.timingsMs.keys) {
            if (!serverConfirmedReadPosts.contains(batch.topicId to postNum)) {
                totalTimingsMs.remove(postNum)
                readPostsSet.remove(batch.topicId to postNum)
            }
        }
    }

    fun clearSendBlock() = synchronized(lock) {
        blockSendingUntilEpochMs = 0L
        consecutiveFailures = 0
        consecutiveVerificationBlocks = 0
    }

    /**
     * Cloudflare 验证期间仅暂停发送阅读时长批次（保留并合并未确认队列，严禁丢弃 Connect 阅读数据），
     * 恢复后通过静默窗口与 `readingTimingsMinSpacingMs` 节流平滑补发，同时保留 `readPostsSet` 避免每秒 tick 触发风暴。
     */
    fun pauseAndDropForSiteVerification(nowMs: Long = System.currentTimeMillis()) {
        val enqueued = synchronized(lock) {
            val didEnqueue = enqueueCurrentTopicTimingsLocked(nowMs)
            blockSendingUntilEpochMs = maxOf(blockSendingUntilEpochMs, nowMs + 90_000L)
            didEnqueue
        }
        if (enqueued) flushPendingPersist()
    }

    fun deferSendingAfterResume(
        nowMs: Long = System.currentTimeMillis(),
        delayMs: Long = 4_000L
    ) = synchronized(lock) {
        if (consolidatedQueue.isNotEmpty()) {
            blockSendingUntilEpochMs = maxOf(blockSendingUntilEpochMs, nowMs + delayMs.coerceAtLeast(0L))
        }
    }

    private fun exportPendingQueueJsonLocked(owner: String): String? {
        val cleanOwner = owner.trim().lowercase()
        if (cleanOwner.isEmpty() || consolidatedQueue.isEmpty()) return null
        val dto = PersistedTimingQueueDto(
            version = 1,
            owner = cleanOwner,
            batches = consolidatedQueue.map { batch ->
                PersistedTimingBatchDto(
                    topicId = batch.topicId,
                    topicTimeMs = batch.topicTimeMs.coerceAtLeast(100),
                    timings = batch.timingsMs.filter { (k, v) -> k > 0 && v > 0 }
                )
            }.filter { it.topicId > 0 && it.timings.isNotEmpty() }
        )
        if (dto.batches.isEmpty()) return null
        return runCatching { persistJson.encodeToString(dto) }.getOrNull()
    }

    fun exportPendingQueueJson(owner: String): String? = synchronized(lock) {
        exportPendingQueueJsonLocked(owner)
    }

    fun restorePendingQueueJson(raw: String?, expectedOwner: String): Int {
        val cleanExpected = expectedOwner.trim().lowercase()
        if (raw.isNullOrBlank() || cleanExpected.isEmpty()) return 0
        val dto = runCatching { persistJson.decodeFromString<PersistedTimingQueueDto>(raw) }.getOrNull() ?: return 0
        if (!dto.owner.trim().equals(cleanExpected, ignoreCase = true)) return 0
        var restored = 0
        synchronized(lock) {
            for (batch in dto.batches) {
                if (batch.topicId <= 0 || batch.topicTimeMs <= 0 || batch.timings.isEmpty()) continue
                val cleanTimings = batch.timings.filter { (k, v) -> k > 0 && v > 0 }
                if (cleanTimings.isEmpty()) continue
                consolidateBatchLocked(batch.topicId, batch.topicTimeMs, cleanTimings)
                for (postNum in cleanTimings.keys) {
                    addBoundedReadPostLocked(readPostsSet, batch.topicId to postNum)
                }
                restored += 1
            }
        }
        return restored
    }

    fun flushPendingPersist() {
        val cb = onPersistPendingQueue ?: return
        val owner = ownerUsernameProvider?.invoke()?.trim()?.takeIf { it.isNotEmpty() && it != "linuxdo_user" } ?: return
        val payload = synchronized(lock) { exportPendingQueueJsonLocked(owner) }
        cb(owner.lowercase(), payload)
    }

    fun clearPersistedQueueForAccount(owner: String?) {
        val clean = owner?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it != "linuxdo_user" } ?: return
        onPersistPendingQueue?.invoke(clean, null)
    }

    fun onBatchSendResult(batch: ConsolidatedTimingBatch, statusCode: Int?, nowMs: Long = System.currentTimeMillis()) {
        val shouldPersist = synchronized(lock) {
            when (TimingBatchOutcome.classify(statusCode)) {
                TimingBatchOutcome.CONFIRMED -> {
                    consecutiveFailures = 0
                    consecutiveVerificationBlocks = 0
                    blockSendingUntilEpochMs = 0L
                    retryCounts.remove(batch.topicId)
                    var added = false
                    for (postNum in batch.timingsMs.keys) {
                        if (addBoundedReadPostLocked(serverConfirmedReadPosts, batch.topicId to postNum)) {
                            added = true
                        }
                    }
                    if (added) {
                        runUiSafeStateWrite {
                            serverConfirmedReadVersion += 1L
                        }
                    }
                    true
                }
                TimingBatchOutcome.LOCALLY_DEFERRED -> {
                    // A gate closed between dequeue and dispatch. No packet left this client.
                    blockSendingUntilEpochMs = maxOf(blockSendingUntilEpochMs, nowMs + 1_000L)
                    consolidateBatchLocked(batch.topicId, batch.topicTimeMs, batch.timingsMs, moveToTail = true)
                    false
                }
                TimingBatchOutcome.SITE_VERIFICATION_BLOCKED -> {
                    // 遭遇 Cloudflare 站点验证挑战：按指数退避（90s×3 -> 3m -> 6m -> 10m）挂起后台 timings 发送，
                    // 严禁清空 readPostsSet（否则每秒 tick 触发 hasUnreadRush 进入 1s 无限风暴）！
                    consecutiveVerificationBlocks += 1
                    val blockDelayMs = verificationBlockDelayMsForStreak(consecutiveVerificationBlocks)
                    blockSendingUntilEpochMs = maxOf(blockSendingUntilEpochMs, nowMs + blockDelayMs)
                    consolidateBatchLocked(batch.topicId, batch.topicTimeMs, batch.timingsMs, moveToTail = true)
                    true
                }
                TimingBatchOutcome.PERMANENT_DROP -> {
                    retryCounts.remove(batch.topicId)
                    releaseUnconfirmedFloorTrackingLocked(batch)
                    true
                }
                TimingBatchOutcome.RETRYABLE_FAILURE -> {
                    val isTransportOffline = statusCode == null || statusCode == 0
                    if (!UserPresenceService.isForeground || isTransportOffline) {
                        val delayMs = if (!UserPresenceService.isForeground) {
                            15_000L
                        } else {
                            val delayIdx = consecutiveFailures.coerceIn(0, BACKOFF_DELAYS_MS.lastIndex)
                            consecutiveFailures += 1
                            BACKOFF_DELAYS_MS[delayIdx]
                        }
                        blockSendingUntilEpochMs = maxOf(blockSendingUntilEpochMs, nowMs + delayMs)
                        consolidateBatchLocked(batch.topicId, batch.topicTimeMs, batch.timingsMs, moveToTail = true)
                        false
                    } else {
                        val retries = (retryCounts[batch.topicId] ?: 0) + 1
                        if (retries >= MAX_TOPIC_RETRIES) {
                            retryCounts.remove(batch.topicId)
                            if (currentTopicId == batch.topicId) {
                                blockSendingUntilEpochMs = maxOf(blockSendingUntilEpochMs, nowMs + 30_000L)
                            }
                            releaseUnconfirmedFloorTrackingLocked(batch)
                            true
                        } else {
                            retryCounts[batch.topicId] = retries
                            val delayIdx = consecutiveFailures.coerceIn(0, BACKOFF_DELAYS_MS.lastIndex)
                            consecutiveFailures += 1
                            blockSendingUntilEpochMs = nowMs + BACKOFF_DELAYS_MS[delayIdx]
                            // 失败不丢数据：重新合并回队列尾部等待退避后重发（FIFO 不阻塞其他话题）
                            consolidateBatchLocked(batch.topicId, batch.topicTimeMs, batch.timingsMs, moveToTail = true)
                            false
                        }
                    }
                }
            }
        }
        if (shouldPersist) flushPendingPersist()
    }

    private fun resetCurrentTopicStateLocked(nowMs: Long) {
        lastTickEpochMs = nowMs
        lastScrolledEpochMs = nowMs
        lastTimingsFlushEpochMs = 0L
        accumulatedSinceFlushMs = 0L
        currentTopicTimeMs = 0
        initialLastReadPostNumber = 0
        currentTimingsMs.clear()
        totalTimingsMs.clear()
        alreadyReadPostsInCurrentTopic.clear()
        onscreenPosts = emptySet()
    }

    fun resetSessionState() = synchronized(lock) {
        currentTopicId = null
        lastTickEpochMs = 0L
        lastScrolledEpochMs = 0L
        lastTimingsFlushEpochMs = 0L
        accumulatedSinceFlushMs = 0L
        currentTopicTimeMs = 0
        initialLastReadPostNumber = 0
        currentTimingsMs.clear()
        totalTimingsMs.clear()
        alreadyReadPostsInCurrentTopic.clear()
        readPostsSet.clear()
        val hadLocalReads = locallyViewedPosts.isNotEmpty() ||
            locallyVisitedTopics.isNotEmpty() ||
            localMaxViewedFloorByTopic.isNotEmpty()
        locallyViewedPosts.clear()
        locallyVisitedTopics.clear()
        localMaxViewedFloorByTopic.clear()
        val hadConfirmed = serverConfirmedReadPosts.isNotEmpty()
        serverConfirmedReadPosts.clear()
        consolidatedQueue.clear()
        retryCounts.clear()
        onscreenPosts = emptySet()
        sessionReadingMilliseconds = 0L
        consecutiveFailures = 0
        consecutiveVerificationBlocks = 0
        blockSendingUntilEpochMs = 0L
        lastPacedDispatchMs = null
        runUiSafeStateWrite {
            if (hadLocalReads) localReadVersion += 1L
            if (hadConfirmed) {
                serverConfirmedReadVersion += 1L
            }
            sessionTopicsEntered = 0
            sessionPostsRead = 0
            sessionReadingSeconds = 0L
            pendingBatchesCount = 0
        }
    }

    fun resetForTest() = synchronized(lock) {
        currentTopicId = null
        lastTickEpochMs = 0L
        lastScrolledEpochMs = 0L
        lastTimingsFlushEpochMs = 0L
        accumulatedSinceFlushMs = 0L
        currentTopicTimeMs = 0
        initialLastReadPostNumber = 0
        currentTimingsMs.clear()
        totalTimingsMs.clear()
        alreadyReadPostsInCurrentTopic.clear()
        readPostsSet.clear()
        locallyViewedPosts.clear()
        locallyVisitedTopics.clear()
        localMaxViewedFloorByTopic.clear()
        serverConfirmedReadPosts.clear()
        consolidatedQueue.clear()
        retryCounts.clear()
        onscreenPosts = emptySet()
        sessionReadingMilliseconds = 0L
        consecutiveFailures = 0
        consecutiveVerificationBlocks = 0
        blockSendingUntilEpochMs = 0L
        lastPacedDispatchMs = null
        runUiSafeStateWrite {
            localReadVersion = 0L
            serverConfirmedReadVersion = 0L
            sessionTopicsEntered = 0
            sessionPostsRead = 0
            sessionReadingSeconds = 0L
            pendingBatchesCount = 0
        }
    }
}

/**
 * `connect.linux.do` 单个指标项视觉分类（对齐 Desktop `ConnectMetricItem.kind`）
 */
@Serializable
enum class ConnectMetricKind {
    RING,
    BAR,
    QUOTA,
    STATUS,
    STAT
}

/**
 * `connect.linux.do` 单个指标项模型
 */
@Serializable
data class ConnectMetricItem(
    val label: String,
    val currentValue: Int,
    val targetValue: Int,
    val displayCurrent: String,
    val displayTarget: String,
    val isMet: Boolean,
    val kind: ConnectMetricKind = ConnectMetricKind.BAR,
    val sublabel: String? = null
) {
    val progress: Float
        get() = if (targetValue > 0) {
            (currentValue.toFloat() / targetValue.toFloat()).coerceIn(0f, 1f)
        } else {
            if (isMet) 1f else 0f
        }
}

/**
 * `connect.linux.do` 信任等级与活跃度完整报告
 */
@Serializable
data class ConnectTrustLevelReport(
    val title: String,
    val subtitle: String,
    val statusBadgeText: String,
    val isQualified: Boolean,
    val timePeriodDays: Int,
    val daysVisited: Int,
    val topicsEntered: Int,
    val postsRead: Int,
    val topicsRepliedTo: Int,
    val likesGiven: Int,
    val likesReceived: Int,
    val likesReceivedDays: Int,
    val likesReceivedUsers: Int,
    val metrics: List<ConnectMetricItem>,
    val isLiveConnectData: Boolean,
    val footerSummary: String? = null
)

/**
 * 当 `connect.linux.do` 返回 `<div class="card empty-state">`（Lv.0 / Lv.1 尚未进入 TL3 周期表）时，
 * 用于拼装真实晋升门槛进度条的个人统计快照。
 */
data class ConnectProfileBaselineSummary(
    val trustLevel: Int,
    val daysVisited: Int,
    val topicsEntered: Int,
    val postsReadCount: Int,
    val postCount: Int,
    val likesGiven: Int,
    val likesReceived: Int,
    val timeReadSeconds: Int
)

/**
 * 按账号隔离持久化的 Connect 周期数据缓存：
 * - 仅缓存 `isLiveConnectData == true` 的真实 Connect 周期报告，绝不缓存 `/summary.json` 累计兜底数据；
 * - 支持打开页面时 0ms 首屏秒开，后台单飞刷新完成后静默覆盖并持久化；
 * - 按 `username.lowercase()` 严格隔离，登出移除账号时同步清理对应条目，杜绝跨账号串数据。
 */
object ConnectReportCache {
    private val jsonCodec = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val lock = Any()
    private val reportsByUser = LinkedHashMap<String, ConnectTrustLevelReport>()

    var onPersist: ((String) -> Unit)? = null

    private fun normalizeKey(username: String?): String =
        username?.trim()?.removePrefix("@")?.lowercase().orEmpty()

    fun get(username: String?): ConnectTrustLevelReport? {
        val key = normalizeKey(username)
        if (key.isEmpty()) return null
        return synchronized(lock) { reportsByUser[key] }
    }

    fun put(username: String?, report: ConnectTrustLevelReport) {
        val key = normalizeKey(username)
        if (key.isEmpty() || !report.isLiveConnectData || report.metrics.isEmpty()) return
        val encoded = synchronized(lock) {
            reportsByUser[key] = report
            runCatching { jsonCodec.encodeToString(reportsByUser.toMap()) }.getOrNull()
        }
        if (encoded != null) {
            runCatching { onPersist?.invoke(encoded) }
        }
    }

    fun remove(username: String?) {
        val key = normalizeKey(username)
        if (key.isEmpty()) return
        val encoded = synchronized(lock) {
            if (reportsByUser.remove(key) == null) return
            runCatching { jsonCodec.encodeToString(reportsByUser.toMap()) }.getOrNull()
        }
        if (encoded != null) {
            runCatching { onPersist?.invoke(encoded) }
        }
    }

    fun restore(rawJson: String?) {
        val parsed = if (rawJson.isNullOrBlank()) {
            emptyMap()
        } else {
            runCatching {
                jsonCodec.decodeFromString<Map<String, ConnectTrustLevelReport>>(rawJson)
            }.getOrDefault(emptyMap())
        }
        synchronized(lock) {
            reportsByUser.clear()
            for ((k, v) in parsed) {
                val nk = normalizeKey(k)
                if (nk.isNotEmpty() && v.isLiveConnectData && v.metrics.isNotEmpty()) {
                    reportsByUser[nk] = v
                }
            }
        }
    }

    fun clearAll(persistEmpty: Boolean = false) {
        synchronized(lock) {
            reportsByUser.clear()
        }
        if (persistEmpty) {
            runCatching { onPersist?.invoke("{}") }
        }
    }
}

/** Snapshot a rendered Connect report. Login, consent and verification remain user actions. */
object ConnectDomProbeContract {
    const val REPORT_SCRIPT = """
        (() => {
          if (location.origin !== 'https://connect.linux.do' || !document.body) return '';
          const cards = document.querySelector('.tl3-ring, .tl3-bar-item, .tl3-quota-card, .tl3-veto-item');
          const empty = document.querySelector('.card.empty-state');
          const table = Array.from(document.querySelectorAll('table'))
            .some(el => /访问天数|浏览话题|已读帖子|浏览帖子|days visited|topics entered|posts read/i.test(el.textContent));
          if (!cards && !empty && !table) return '';
          const body = document.body.cloneNode(true);
          body.querySelectorAll('script,style,form,input,textarea,iframe').forEach(el => el.remove());
          return body.innerHTML;
        })()
    """
}

/**
 * `connect.linux.do` 当前环形、条形、举报配额、合规记录、低等级空状态晋升卡及经典表格布局解析器。
 */
object ConnectStatsParser {

    private val reportedLevel = Regex("""(?:当前\s*(\d+)\s*级|当前信任(?:等级|级别)[:：]?\s*(\d+)|(\d+)\s*级用户)""")

    fun promotionLevel(html: String): Int? {
        if (!html.contains("empty-state")) return null
        val card = org.jsoup.Jsoup.parse(html).selectFirst(".card.empty-state") ?: return null
        return promotionLevel(card)
    }

    private fun promotionLevel(card: org.jsoup.nodes.Element): Int? {
        val match = reportedLevel.find(card.text()) ?: return null
        return match.groupValues.drop(1).firstNotNullOfOrNull { it.toIntOrNull() }?.takeIf { it in 0..1 }
    }

    fun parseConnectHtml(
        htmlContent: String,
        fallbackSummary: ConnectProfileBaselineSummary? = null
    ): ConnectTrustLevelReport? {
        if (
            !htmlContent.contains("tl3-ring") &&
            !htmlContent.contains("tl3-bar-item") &&
            !htmlContent.contains("tl3-quota-card") &&
            !htmlContent.contains("tl3-veto-item") &&
            !htmlContent.contains("empty-state") &&
            !htmlContent.contains("card-title") &&
            !htmlContent.contains("<table", ignoreCase = true)
        ) {
            return null
        }

        val title = Regex("""<h2[^>]*class=["'][^"']*card-title[^"']*["'][^>]*>(.*?)</h2>""", RegexOption.DOT_MATCHES_ALL)
            .find(htmlContent)?.groupValues?.getOrNull(1)?.let { cleanText(it) }
            ?: Regex("""<h[123][^>]*>(.*?信任等级.*?)</h[123]>""", RegexOption.DOT_MATCHES_ALL)
                .find(htmlContent)?.groupValues?.getOrNull(1)?.let { cleanText(it) }
            ?.ifBlank { LinDoNetworkCopy.CONNECT_TL3_REQUIREMENT.text }
            ?: LinDoNetworkCopy.CONNECT_TL3_REQUIREMENT.text

        val subtitle = Regex("""<[^>]*class=["'][^"']*card-subtitle[^"']*["'][^>]*>(.*?)</[^>]+>""", RegexOption.DOT_MATCHES_ALL)
            .find(htmlContent)?.groupValues?.getOrNull(1)?.let { cleanText(it) }
            ?: LinDoNetworkCopy.CONNECT_100_DAYS_SUBTITLE.text

        val badgeMatch = Regex("""<span[^>]*class=["']([^"']*badge[^"']*)["'][^>]*>(.*?)</span>""", RegexOption.DOT_MATCHES_ALL)
            .find(htmlContent)
        val badgeClasses = badgeMatch?.groupValues?.getOrNull(1).orEmpty()
        val badgeText = badgeMatch?.groupValues?.getOrNull(2)?.let { cleanText(it) }
            ?: if (htmlContent.contains("符合信任等级") || htmlContent.contains(LinDoNetworkCopy.CONNECT_QUALIFIED.text)) {
                LinDoNetworkCopy.CONNECT_QUALIFIED.text
            } else {
                LinDoNetworkCopy.CONNECT_LIVE_DATA.text
            }
        val qualificationStatus = ConnectQualificationStatus.classify(badgeClasses, badgeText, htmlContent)

        val periodDays = Regex("""(\d+)\s*(?:天|days)""", RegexOption.IGNORE_CASE)
            .find(subtitle)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 100

        val metrics = mutableListOf<ConnectMetricItem>()

        val doc = org.jsoup.Jsoup.parse(htmlContent)
        fun number(value: String?): Int? = value?.replace(",", "")?.replace("，", "")
            ?.let { Regex("""\d+""").find(it)?.value?.toIntOrNull() }
        for (ring in doc.select(".tl3-ring")) {
            val label = ring.selectFirst(".tl3-ring-label")?.text()?.takeIf { it.isNotBlank() } ?: continue
            val circle = ring.selectFirst(".tl3-ring-circle") ?: continue
            val current = number(ring.selectFirst(".tl3-ring-current")?.text()) ?: parseCssVar(circle.attr("style"), "--val") ?: continue
            val target = number(ring.selectFirst(".tl3-ring-target")?.text()) ?: parseCssVar(circle.attr("style"), "--max") ?: continue
            if (target > 0) metrics += ConnectMetricItem(label, current, target, current.toString(), target.toString(),
                circle.hasClass("met") || current >= target, ConnectMetricKind.RING)
        }
        for (bar in doc.select(".tl3-bar-item")) {
            val label = bar.selectFirst(".tl3-bar-label")?.text()?.takeIf { it.isNotBlank() } ?: continue
            val nums = bar.selectFirst(".tl3-bar-nums")?.text().orEmpty().split('/', limit = 2)
            val fill = bar.selectFirst(".tl3-bar-fill")
            val style = fill?.attr("style").orEmpty()
            val current = number(nums.first()) ?: parseCssVar(style, "--val") ?: continue
            val target = number(nums.getOrNull(1)) ?: parseCssVar(style, "--max") ?: continue
            if (target > 0) metrics += ConnectMetricItem(label, current, target, current.toString(), target.toString(),
                fill?.hasClass("met") == true || current >= target, ConnectMetricKind.BAR)
        }

        // 3. 解析举报配额卡片 (.tl3-quota-card) — 上限类指标，超限为不达标
        val quotaRegex = Regex(
            """<div[^>]*class=["']([^"']*\btl3-quota-card\b[^"']*)["'][^>]*>(.*?)(?=<div[^>]*class=["'][^"']*\btl3-quota-card\b|$)""",
            RegexOption.DOT_MATCHES_ALL
        )
        for (match in quotaRegex.findAll(htmlContent)) {
            val block = match.groupValues[2]
            val label = Regex("""class=["'][^"']*tl3-quota-label[^"']*["'][^>]*>(.*?)<""", RegexOption.DOT_MATCHES_ALL)
                .find(block)?.groupValues?.get(1)?.let(::cleanText).orEmpty()
            val numbers = Regex("""class=["'][^"']*tl3-quota-nums[^"']*["'][^>]*>(.*?)<""", RegexOption.DOT_MATCHES_ALL)
                .find(block)?.groupValues?.get(1)?.let(::cleanText).orEmpty()
            val values = Regex("""(\d+)\s*/\s*(\d+)""").find(numbers) ?: continue
            val current = values.groupValues[1].toIntOrNull() ?: continue
            val limit = values.groupValues[2].toIntOrNull() ?: continue
            if (label.isNotBlank()) {
                metrics += ConnectMetricItem(
                    label = label,
                    currentValue = current,
                    targetValue = limit,
                    displayCurrent = current.toString(),
                    displayTarget = limit.toString(),
                    isMet = current <= limit,
                    kind = ConnectMetricKind.QUOTA
                )
            }
        }

        // 4. 解析现代布局中的 6 个月合规状态卡（优先 `.tl3-veto-item` 正反面卡片，兜底 `.tl3-status-card`）
        for (vetoEl in doc.select(".tl3-veto-item")) {
            val isMet = !vetoEl.hasClass("unmet")
            val face = (if (isMet) vetoEl.selectFirst(".tl3-veto-front") else vetoEl.selectFirst(".tl3-veto-back"))
                ?: vetoEl.selectFirst(".tl3-veto-front")
                ?: vetoEl
            val rawLabel = face.selectFirst(".tl3-veto-label")?.text()?.trim().orEmpty()
            val normalizedLabel = when {
                rawLabel.contains("禁言") -> "被禁言"
                rawLabel.contains("封禁") -> "被封禁"
                else -> rawLabel
            }
            if (normalizedLabel.isBlank() || metrics.any { it.label == normalizedLabel }) continue
            val sub = face.selectFirst(".tl3-veto-desc")?.text()?.trim()?.ifBlank { null } ?: platformCopy("过去 6 个月", "6 tháng qua")
            val valText = face.selectFirst(".tl3-veto-value")?.text()?.trim().orEmpty()
            val count = number(valText) ?: continue
            metrics += ConnectMetricItem(
                label = normalizedLabel,
                currentValue = count,
                targetValue = 0,
                displayCurrent = valText.ifBlank { count.toString() },
                displayTarget = "0",
                isMet = isMet && count == 0,
                kind = ConnectMetricKind.STATUS,
                sublabel = sub
            )
        }
        if (metrics.isNotEmpty()) {
            for (statusLabel in listOf("被禁言", "被封禁")) {
                if (!htmlContent.contains(statusLabel) || metrics.any { it.label == statusLabel }) continue
                val otherLabel = if (statusLabel == "被禁言") "被封禁" else "被禁言"
                val candidates = doc.allElements.filter { el ->
                    val tag = el.tagName().lowercase()
                    if (tag == "html" || tag == "body" || tag == "head" || tag == "script" || tag == "style") {
                        false
                    } else {
                        val txt = el.text().trim()
                        txt.contains(statusLabel) && !txt.contains(otherLabel) && txt.length <= 120
                    }
                }
                val bestCard = candidates
                    .sortedWith(compareByDescending<org.jsoup.nodes.Element> {
                        val t = it.text()
                        var score = 0
                        if (Regex("""过去\s*\d+\s*(?:个月|月|天)""").containsMatchIn(t)) score += 3
                        if (Regex("""\d+""").containsMatchIn(t.replace(Regex("""过去\s*\d+\s*(?:个月|月|天)"""), ""))) score += 2
                        if (it.className().contains("tl3", ignoreCase = true) || it.className().contains("status", ignoreCase = true)) score += 2
                        score
                    }.thenBy { it.text().length })
                    .firstOrNull()
                if (bestCard != null) {
                    val cardText = bestCard.text().trim()
                    val sublabel = Regex("""过去\s*\d+\s*(?:个月|月|天)""").find(cardText)?.value ?: platformCopy("过去 6 个月", "6 tháng qua")
                    val withoutWindow = cardText.replace(Regex("""过去\s*\d+\s*(?:个月|月|天)"""), " ")
                    val count = Regex("""(\d+)""").find(withoutWindow)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: continue
                    val cls = bestCard.className().lowercase()
                    val isUnmet = count > 0 || cls.contains("unmet") || cls.contains("fail") || cls.contains("danger") || cls.contains("red")
                    metrics += ConnectMetricItem(
                        label = statusLabel,
                        currentValue = count,
                        targetValue = 0,
                        displayCurrent = count.toString(),
                        displayTarget = "0",
                        isMet = !isUnmet,
                        kind = ConnectMetricKind.STATUS,
                        sublabel = sublabel
                    )
                }
            }
        }

        // 5. 兼容 connect.linux.do 经典 <table><tr><td>指标</td><td>当前</td><td>要求</td></tr></table> 布局
        if (metrics.isEmpty() && htmlContent.contains("<tr", ignoreCase = true)) {
            val trRegex = Regex("""<tr[^>]*>(.*?)</tr>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            val tdRegex = Regex("""<td[^>]*>(.*?)</td>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            for (trMatch in trRegex.findAll(htmlContent)) {
                val trBlock = trMatch.groupValues[1]
                val tds = tdRegex.findAll(trBlock).map { it.groupValues[1] }.toList()
                if (tds.size >= 3) {
                    val rawLabel = cleanText(tds[0])
                    val rawCurrent = cleanText(tds[1])
                    val rawTarget = cleanText(tds[2])
                    val curVal = number(rawCurrent) ?: continue
                    val targetVal = number(rawTarget) ?: continue
                    if (rawLabel.isBlank() || rawLabel.contains("项目")) continue
                    val isComplianceRow = rawLabel.contains("禁言") || rawLabel.contains("封禁")
                    val isQuotaRow = rawLabel.contains("举报")
                    val isUnmet = tds[1].contains("red", ignoreCase = true) || trBlock.contains("unmet", ignoreCase = true)
                    if (isComplianceRow) {
                        val isMet = if (tds[1].contains("green", ignoreCase = true)) true
                        else if (isUnmet) false
                        else curVal == 0
                        val normalizedLabel = when {
                            rawLabel.contains("禁言") -> "被禁言"
                            rawLabel.contains("封禁") -> "被封禁"
                            else -> rawLabel
                        }
                        val sub = Regex("""过去\s*\d+\s*(?:个月|月|天)""").find(rawLabel)?.value ?: platformCopy("过去 6 个月", "6 tháng qua")
                        metrics += ConnectMetricItem(
                            label = normalizedLabel,
                            currentValue = curVal,
                            targetValue = targetVal,
                            displayCurrent = rawCurrent.ifBlank { curVal.toString() },
                            displayTarget = rawTarget.ifBlank { targetVal.toString() },
                            isMet = isMet,
                            kind = ConnectMetricKind.STATUS,
                            sublabel = sub
                        )
                    } else if (targetVal > 0) {
                        val isMet = if (tds[1].contains("green", ignoreCase = true)) true
                        else if (isUnmet) false
                        else if (isQuotaRow) curVal <= targetVal
                        else curVal >= targetVal
                        metrics += ConnectMetricItem(
                            label = rawLabel,
                            currentValue = curVal,
                            targetValue = targetVal,
                            displayCurrent = rawCurrent.ifBlank { curVal.toString() },
                            displayTarget = rawTarget.ifBlank { targetVal.toString() },
                            isMet = isMet,
                            kind = if (isQuotaRow) ConnectMetricKind.QUOTA else ConnectMetricKind.BAR
                        )
                    }
                }
            }
        }

        // 6. 解析已登录低等级用户的 `div.card.empty-state`（如 Lv.0 / Lv.1 尚未开启 TL3 100 天表），结合个人统计生成真实晋升门槛进度条
        if (metrics.isEmpty()) {
            val emptyCard = doc.selectFirst("div.card.empty-state, .empty-state")
            val hasLoginTrigger = emptyCard?.selectFirst(
                """a[href*="/login"], a[href*="/oauth"], a[href*="/auth"], a[href*="/oidc"], form[action*="/login"]"""
            ) != null
            if (emptyCard != null && !hasLoginTrigger) {
                buildEmptyStatePromotionReport(emptyCard, title, fallbackSummary)?.let { return it }
            }
        }

        if (metrics.isEmpty()) return null

        val plainPageText = doc.text().trim()
        val footerSummary = Regex("""(?:您已|您尚未|恭喜[^。!\n]{0,30}|已|未)?(?:符合|不符合|达到|未达到)\s*信任级?别?\s*\d+[^。!\n]{0,60}[。!]?""")
            .find(plainPageText)?.value?.trim()?.takeIf { it.length >= 6 }

        val mapByLabel = metrics.associate { it.label to it.currentValue }

        return ConnectTrustLevelReport(
            title = title,
            subtitle = subtitle,
            statusBadgeText = badgeText,
            isQualified = when (qualificationStatus) {
                ConnectQualificationStatus.QUALIFIED -> true
                ConnectQualificationStatus.UNQUALIFIED -> false
                ConnectQualificationStatus.UNSPECIFIED -> metrics.all { it.isMet }
            },
            timePeriodDays = periodDays,
            daysVisited = matchMetric(mapByLabel, listOf("访问天数", "days visited")),
            topicsEntered = matchMetric(mapByLabel, listOf("浏览话题", "浏览的话题", "浏览主题", "topics viewed")),
            postsRead = matchMetric(mapByLabel, listOf("浏览帖子", "浏览的帖子", "已读帖子", "posts read")),
            topicsRepliedTo = matchMetric(mapByLabel, listOf("回复话题", "回复的话题", "回复主题", "topics replied")),
            likesGiven = matchMetricExclude(mapByLabel, listOf("点赞", "送赞", "likes given"), listOf("获", "received")),
            likesReceived = matchMetricExclude(mapByLabel, listOf("获赞", "likes received"), listOf("天数", "用户", "人数", "单日", "days", "users")),
            likesReceivedDays = matchMetric(mapByLabel, listOf("获赞天数", "单日最高", "liked days")),
            likesReceivedUsers = matchMetric(mapByLabel, listOf("获赞用户", "不同用户", "获赞人数", "liked users")),
            metrics = metrics,
            isLiveConnectData = true,
            footerSummary = footerSummary
        )
    }

    /**
     * 基于 `/u/{username}.json` + `/u/{username}/summary.json` 真实账户数据生成精准的晋升/保级进度报告
     * （当用户为 Lv.1/Lv.2 尚未展示 TL3 表格、或 connect.linux.do 尚未完成 OAuth 跳转时，100% 展示真实个人统计数据）
     */
    fun buildRealProfileConnectReport(
        username: String,
        trustLevel: Int,
        daysVisited: Int,
        topicsEntered: Int,
        postsReadCount: Int,
        topicCount: Int,
        postCount: Int,
        likesGiven: Int,
        likesReceived: Int,
        timeReadSeconds: Int
    ): ConnectTrustLevelReport {
        fun metric(label: String, value: Int, suffix: String = "") = ConnectMetricItem(
            label = label,
            currentValue = value,
            targetValue = 0,
            displayCurrent = "$value$suffix",
            displayTarget = LinDoCommonCopy.NOT_PROVIDED.text,
            isMet = false,
            kind = ConnectMetricKind.STAT
        )
        return ConnectTrustLevelReport(
            title = LinDoNetworkCopy.CONNECT_CUMULATIVE_HEADER.format(trustLevel, username),
            subtitle = LinDoNetworkCopy.CONNECT_CUMULATIVE_SUBTITLE.text,
            statusBadgeText = LinDoNetworkCopy.CONNECT_CUMULATIVE_BADGE.text,
            isQualified = false, timePeriodDays = 0,
            daysVisited = daysVisited, topicsEntered = topicsEntered, postsRead = postsReadCount,
            topicsRepliedTo = postCount, likesGiven = likesGiven, likesReceived = likesReceived,
            likesReceivedDays = 0, likesReceivedUsers = 0,
            metrics = listOf(
                metric(LinDoNetworkCopy.CONNECT_METRIC_DAYS_VISITED.text, daysVisited, LinDoNetworkCopy.CONNECT_UNIT_DAYS.text),
                metric(LinDoNetworkCopy.CONNECT_METRIC_TOPICS_ENTERED.text, topicsEntered),
                metric(LinDoNetworkCopy.CONNECT_METRIC_POSTS_READ.text, postsReadCount),
                metric(LinDoNetworkCopy.CONNECT_METRIC_TOPICS_CREATED.text, topicCount),
                metric(LinDoNetworkCopy.CONNECT_METRIC_POSTS_CREATED.text, postCount),
                metric(LinDoNetworkCopy.CONNECT_METRIC_LIKES_GIVEN.text, likesGiven),
                metric(LinDoNetworkCopy.CONNECT_METRIC_LIKES_RECEIVED.text, likesReceived),
                metric(LinDoNetworkCopy.CONNECT_METRIC_READ_TIME.text, timeReadSeconds / 60, LinDoNetworkCopy.CONNECT_UNIT_MINUTES.text)
            ),
            isLiveConnectData = false
        )
    }

    fun buildSessionBaselineReport(sessionTopicsEntered: Int, sessionPostsRead: Int): ConnectTrustLevelReport {
        return ConnectTrustLevelReport(
            title = "Connect",
            subtitle = LinDoNetworkCopy.CONNECT_EMPTY_TITLE.text,
            statusBadgeText = LinDoNetworkCopy.SYNC_NOT_YET.text,
            isQualified = false, timePeriodDays = 0, daysVisited = 0, topicsEntered = 0, postsRead = 0,
            topicsRepliedTo = 0, likesGiven = 0, likesReceived = 0, likesReceivedDays = 0, likesReceivedUsers = 0,
            metrics = emptyList(), isLiveConnectData = false
        )
    }

    private fun buildEmptyStatePromotionReport(
        emptyCard: org.jsoup.nodes.Element,
        fallbackTitle: String,
        summary: ConnectProfileBaselineSummary?
    ): ConnectTrustLevelReport? {
        val cardTitle = emptyCard.selectFirst("h2.card-title, .card-title")?.text()?.trim()?.ifBlank { null }
            ?: fallbackTitle
        val paragraphs = emptyCard.select("p").map { it.text().trim() }.filter { it.isNotEmpty() }
        if (summary == null) return null
        val parsedLevel = promotionLevel(emptyCard) ?: return null
        val readMinutes = summary.timeReadSeconds / 60
        fun reqBar(label: String, cur: Int, target: Int, suffix: String = ""): ConnectMetricItem =
            ConnectMetricItem(
                label = label,
                currentValue = cur,
                targetValue = target,
                displayCurrent = "$cur$suffix",
                displayTarget = "$target$suffix",
                isMet = cur >= target,
                kind = ConnectMetricKind.BAR
            )

        val reqMetrics = when (parsedLevel) {
            0 -> listOf(
                reqBar(platformCopy("浏览话题", "Chủ đề đã xem"), summary.topicsEntered, 5),
                reqBar(platformCopy("已读帖子", "Bài viết đã đọc"), summary.postsReadCount, 30),
                reqBar(platformCopy("阅读时间", "Thời gian đọc"), readMinutes, 10, platformCopy(" 分钟", " phút"))
            )
            1 -> listOf(
                reqBar(platformCopy("访问天数", "Số ngày truy cập"), summary.daysVisited, 15, platformCopy(" 天", " ngày")),
                reqBar(platformCopy("送出赞", "Lượt thích đã tặng"), summary.likesGiven, 1),
                reqBar(platformCopy("获赞", "Lượt thích nhận được"), summary.likesReceived, 1),
                reqBar(platformCopy("发表回复", "Trả lời đã đăng"), summary.postCount, 3),
                reqBar(platformCopy("浏览话题", "Chủ đề đã xem"), summary.topicsEntered, 20),
                reqBar(platformCopy("已读帖子", "Bài viết đã đọc"), summary.postsReadCount, 100),
                reqBar(platformCopy("阅读时间", "Thời gian đọc"), readMinutes, 60, platformCopy(" 分钟", " phút"))
            )
            else -> return null
        }
        val allMet = reqMetrics.all { it.isMet }
        val sub = paragraphs.firstOrNull() ?: platformCopy("当前 $parsedLevel 级，达到 2 级后解锁 100 天保级详情面板", "Hiện ở cấp $parsedLevel, đạt cấp 2 để mở bảng chi tiết duy trì cấp 100 ngày")
        val footer = paragraphs.drop(1).joinToString(" ").ifBlank { null }
        return ConnectTrustLevelReport(
            title = cardTitle,
            subtitle = sub,
            statusBadgeText = platformCopy("Lv.$parsedLevel → Lv.${parsedLevel + 1} 晋升进度", "Tiến độ thăng cấp Lv.$parsedLevel → Lv.${parsedLevel + 1}"),
            isQualified = allMet,
            timePeriodDays = 100,
            daysVisited = summary.daysVisited,
            topicsEntered = summary.topicsEntered,
            postsRead = summary.postsReadCount,
            topicsRepliedTo = summary.postCount,
            likesGiven = summary.likesGiven,
            likesReceived = summary.likesReceived,
            likesReceivedDays = 0,
            likesReceivedUsers = 0,
            metrics = reqMetrics,
            isLiveConnectData = true,
            footerSummary = footer
        )
    }

    private fun parseCssVar(text: String, varName: String): Int? {
        val match = Regex("""$varName\s*:\s*([0-9.]+)""").find(text) ?: return null
        return match.groupValues.getOrNull(1)?.toDoubleOrNull()?.roundToInt()
    }

    private fun cleanText(raw: String): String {
        return do_.linux.lindo.core.model.decodeDiscourseHtmlSnippet(raw)
    }

    private fun matchMetric(data: Map<String, Int>, keywords: List<String>): Int {
        for ((k, v) in data) {
            val lower = k.lowercase()
            if (keywords.any { lower.contains(it.lowercase()) }) return v
        }
        return 0
    }

    private fun matchMetricExclude(data: Map<String, Int>, keywords: List<String>, exclude: List<String>): Int {
        for ((k, v) in data) {
            val lower = k.lowercase()
            if (keywords.any { lower.contains(it.lowercase()) } && exclude.none { lower.contains(it.lowercase()) }) {
                return v
            }
        }
        return 0
    }
}
