// @contract
// Owned state:    Connect report parsing & activity classification
// Inputs/Events:  parseConnectHtml, fetchConnectReport
// Forbidden:      UI rendering or auth mutation
// Log tag:        [connect.activity_engine]
// Targeted test:  scripts/fast-verify.sh --compose-only

package do_.linux.lindo.core.connect
import do_.linux.lindo.core.copy.platformCopy

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import do_.linux.lindo.core.copy.LinDoCommonCopy
import do_.linux.lindo.core.copy.LinDoNetworkCopy
import do_.linux.lindo.core.network.LindoDiscourseClient
import do_.linux.lindo.core.runUiSafeStateWrite
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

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
    val timingsMs: MutableMap<Int, Int>,
    val queueEpoch: Long = ScreenTrackEngine.currentQueueEpoch()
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
        private val negativeMarkers = listOf(platformCopy("不符合", "Không gặp"), platformCopy("未达标", "Không đạt tiêu chuẩn"), platformCopy("未达到", "Chưa đạt"), platformCopy("不满足", "không hài lòng"))

        fun classify(badgeClasses: String, badgeText: String, htmlContent: String): ConnectQualificationStatus {
            if (negativeMarkers.any { badgeText.contains(it) }) {
                return UNQUALIFIED
            }
            val explicitlyQualified = badgeClasses.contains("badge-success") ||
                badgeText.contains(LinDoNetworkCopy.CONNECT_QUALIFIED.text) ||
                badgeText.contains(platformCopy("符合", "phù hợp với")) ||
                htmlContent.contains(platformCopy("符合信任等级 3", "Tuân thủ mức độ tin cậy 3"))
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

    internal fun verificationBlockDelayMsForStreak(streak: Int): Long {
        val fallback = (90_000L shl (streak - 3).coerceIn(0, 3)).coerceAtMost(600_000L)
        return do_.linux.lindo.core.NativeLindoCoreBridge.callSyncLong(
            "ug_screentrack_verification_block_delay_ms",
            kotlinx.serialization.json.buildJsonObject {
                put("streak", kotlinx.serialization.json.JsonPrimitive(streak))
            },
            default = fallback
        )
    }
    private val lock = Any()
    private val flushSignal = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)
    // Never invoke `flushSignal.trySend(Unit)` while holding `lock`: resuming a suspended waiter
    // synchronously calls its CoroutineDispatcher (e.g. Compose's `FlushCoroutineDispatcher`),
    // which may already hold the dispatcher monitor while calling `getLocalViewedMaxFloor()` -> AB-BA deadlock.
    private val pendingFlushSignal = java.util.concurrent.atomic.AtomicBoolean(false)

    private fun drainFlushSignalOutsideLock() {
        if (pendingFlushSignal.compareAndSet(true, false)) {
            flushSignal.trySend(Unit)
        }
    }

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
    private val queueEpochCounter = java.util.concurrent.atomic.AtomicLong(1L)
    private val consolidatedQueue = ArrayList<ConsolidatedTimingBatch>()

    internal fun currentQueueEpoch(): Long = queueEpochCounter.get()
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
        drainFlushSignalOutsideLock()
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
        drainFlushSignalOutsideLock()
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
        drainFlushSignalOutsideLock()
        if (enqueued) flushPendingPersist()
        return enqueued
    }

    /**
     * 每秒调用一次，累加当前屏幕可见楼层的阅读毫秒数
     * @return 若达到上报条件，返回待发送的批次
     */
    fun tick(nowMs: Long = System.currentTimeMillis()): ConsolidatedTimingBatch? {
        val batch = synchronized(lock) {
            if (accumulateTickAndCheckFlushLocked(nowMs)) {
                flushCurrentTopicLocked(nowMs)
            } else {
                null
            }
        }
        drainFlushSignalOutsideLock()
        return batch
    }

    fun flushCurrentTopic(nowMs: Long = System.currentTimeMillis()): ConsolidatedTimingBatch? {
        val batch = synchronized(lock) {
            flushCurrentTopicLocked(nowMs)
        }
        drainFlushSignalOutsideLock()
        return batch
    }

    internal fun enqueueCurrentTopic(nowMs: Long = System.currentTimeMillis()) {
        val enqueued = synchronized(lock) {
            enqueueCurrentTopicTimingsLocked(nowMs)
        }
        drainFlushSignalOutsideLock()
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
        drainFlushSignalOutsideLock()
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
        drainFlushSignalOutsideLock()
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
        pendingFlushSignal.set(true)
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

    fun clearSendBlock() {
        val hasPending = synchronized(lock) {
            blockSendingUntilEpochMs = 0L
            consecutiveFailures = 0
            consecutiveVerificationBlocks = 0
            lastPacedDispatchMs = null
            val nonEmpty = consolidatedQueue.isNotEmpty()
            if (nonEmpty) pendingFlushSignal.set(true)
            nonEmpty
        }
        if (hasPending) drainFlushSignalOutsideLock()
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
        drainFlushSignalOutsideLock()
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
        drainFlushSignalOutsideLock()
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
            // M14: Drop stale in-flight results from a previous account/session epoch so failed or
            // delayed batches from account A never leak into account B's queue or confirmed read state.
            if (batch.queueEpoch != queueEpochCounter.get()) {
                return
            }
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
                    // Never drop queued Connect reading batches on recoverable HTTP 403 / 429 (e.g. CSRF or WAF gate).
                    val isRecoverableForbiddenOrRateLimit = statusCode == 403 || statusCode == 429
                    if (!UserPresenceService.isForeground || isTransportOffline || isRecoverableForbiddenOrRateLimit) {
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
        drainFlushSignalOutsideLock()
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
        queueEpochCounter.incrementAndGet()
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
        pendingFlushSignal.set(false)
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
        queueEpochCounter.incrementAndGet()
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
        pendingFlushSignal.set(false)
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
 * `connect.linux.do` 解析器薄门面 — 100% 委托给 `crates/lindo-core/src/discourse/connect_uploads.rs`
 * （统一四端环形、条形、举报配额、6 个月合规、低等级空状态晋升卡及经典表格解析）。
 */
object ConnectStatsParser {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    private fun summaryToJson(s: ConnectProfileBaselineSummary): JsonObject = buildJsonObject {
        put("trustLevel", s.trustLevel)
        put("daysVisited", s.daysVisited)
        put("topicsEntered", s.topicsEntered)
        put("postsReadCount", s.postsReadCount)
        put("postCount", s.postCount)
        put("likesGiven", s.likesGiven)
        put("likesReceived", s.likesReceived)
        put("timeReadSeconds", s.timeReadSeconds)
    }

    fun promotionLevel(html: String): Int? {
        if (!html.contains("empty-state")) return null
        val obj = LindoDiscourseClient.callPure(
            "parse_connect_html",
            buildJsonObject { put("html", html) }
        ).getOrNull() as? JsonObject ?: return null
        return obj["promotionLevel"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull
    }

    fun parseConnectHtml(
        htmlContent: String,
        fallbackSummary: ConnectProfileBaselineSummary? = null
    ): ConnectTrustLevelReport? {
        val obj = LindoDiscourseClient.callPure(
            "parse_connect_html",
            buildJsonObject {
                put("html", htmlContent)
                fallbackSummary?.let { put("fallbackSummary", summaryToJson(it)) }
            }
        ).getOrNull() as? JsonObject ?: return null
        val reportEl = obj["report"]?.takeUnless { it is JsonNull } ?: return null
        return runCatching { json.decodeFromJsonElement<ConnectTrustLevelReport>(reportEl) }.getOrNull()
    }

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
        val el = LindoDiscourseClient.callPure(
            "build_connect_profile_report",
            buildJsonObject {
                put("username", username)
                put("trustLevel", trustLevel)
                put("summary", buildJsonObject {
                    put("daysVisited", daysVisited)
                    put("topicsEntered", topicsEntered)
                    put("postsReadCount", postsReadCount)
                    put("topicCount", topicCount)
                    put("postCount", postCount)
                    put("likesGiven", likesGiven)
                    put("likesReceived", likesReceived)
                    put("timeReadSeconds", timeReadSeconds)
                })
            }
        ).getOrNull()
        if (el != null && el !is JsonNull) {
            runCatching { json.decodeFromJsonElement<ConnectTrustLevelReport>(el) }.getOrNull()?.let { return it }
        }
        fun statItem(label: String, value: Int, suffix: String = ""): ConnectMetricItem =
            ConnectMetricItem(
                label = label,
                currentValue = value,
                targetValue = 0,
                displayCurrent = "$value$suffix",
                displayTarget = platformCopy("未提供", "Không được cung cấp"),
                isMet = false,
                kind = ConnectMetricKind.STAT
            )
        return ConnectTrustLevelReport(
            title = platformCopy("Lv.$trustLevel 账户累计统计 (@$username)", "Thống kê tích lũy tài khoản Lv.$trustLevel (@$username)"),
            subtitle = platformCopy("Connect 周期数据暂未取得；以下为账户累计统计", "Dữ liệu chu kỳ kết nối vẫn chưa được lấy; sau đây là số liệu thống kê tích lũy của tài khoản"),
            statusBadgeText = platformCopy("累计统计，非 Connect 周期数据", "Thống kê tích lũy, dữ liệu giai đoạn không kết nối"),
            isQualified = false,
            timePeriodDays = 0,
            daysVisited = daysVisited,
            topicsEntered = topicsEntered,
            postsRead = postsReadCount,
            topicsRepliedTo = postCount,
            likesGiven = likesGiven,
            likesReceived = likesReceived,
            likesReceivedDays = 0,
            likesReceivedUsers = 0,
            metrics = listOf(
                statItem(platformCopy("累计访问天数", "Số ngày tích lũy đã truy cập"), daysVisited, platformCopy(" 天", " ngày")),
                statItem(platformCopy("累计浏览话题", "Chủ đề duyệt tích lũy"), topicsEntered),
                statItem(platformCopy("累计已读帖子", "Tổng số bài đã đọc"), postsReadCount),
                statItem(platformCopy("发布话题", "Đăng một chủ đề"), topicCount),
                statItem(platformCopy("发布回复", "Đăng câu trả lời"), postCount),
                statItem(platformCopy("送出点赞", "Gửi lượt thích"), likesGiven),
                statItem(platformCopy("获得点赞", "Nhận lượt thích"), likesReceived),
                statItem(platformCopy("累计阅读时长", "Tổng thời gian đọc"), timeReadSeconds / 60, platformCopy(" 分钟", " phút"))
            ),
            isLiveConnectData = false
        )
    }

    fun buildSessionBaselineReport(sessionTopicsEntered: Int, sessionPostsRead: Int): ConnectTrustLevelReport {
        val safeTopics = sessionTopicsEntered.coerceAtLeast(0)
        val safePosts = sessionPostsRead.coerceAtLeast(0)
        val el = LindoDiscourseClient.callPure(
            "build_connect_session_baseline",
            buildJsonObject {
                put("sessionTopicsEntered", safeTopics)
                put("sessionPostsRead", safePosts)
            }
        ).getOrNull()
        if (el != null && el !is JsonNull) {
            runCatching { json.decodeFromJsonElement<ConnectTrustLevelReport>(el) }.getOrNull()?.let { parsed ->
                return parsed.copy(
                    subtitle = LinDoNetworkCopy.CONNECT_EMPTY_TITLE.text,
                    statusBadgeText = LinDoNetworkCopy.SYNC_NOT_YET.text
                )
            }
        }
        return ConnectTrustLevelReport(
            title = "Connect",
            subtitle = LinDoNetworkCopy.CONNECT_EMPTY_TITLE.text,
            statusBadgeText = LinDoNetworkCopy.SYNC_NOT_YET.text,
            isQualified = false,
            timePeriodDays = 0,
            daysVisited = 0,
            topicsEntered = safeTopics,
            postsRead = safePosts,
            topicsRepliedTo = 0,
            likesGiven = 0,
            likesReceived = 0,
            likesReceivedDays = 0,
            likesReceivedUsers = 0,
            metrics = emptyList(),
            isLiveConnectData = false
        )
    }
}
