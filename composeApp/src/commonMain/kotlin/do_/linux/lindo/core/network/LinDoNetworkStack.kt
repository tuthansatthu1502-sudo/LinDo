// DO NOT ADD LOGIC: LinuxDoRepository forwarding shell; models/session/cf split to core/{cf,session,discourse}/*.kt.
package do_.linux.lindo.core.network
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.core.cf.*
import do_.linux.lindo.core.discourse.*
import do_.linux.lindo.core.policy.*
import do_.linux.lindo.core.session.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import do_.linux.lindo.core.runUiSafeStateWrite
import do_.linux.lindo.core.copy.CloudDraftKind
import do_.linux.lindo.core.copy.PrivateMessagesViewMode
import do_.linux.lindo.core.copy.DiscourseNotificationKind
import do_.linux.lindo.core.copy.DiscourseUserActionKind
import do_.linux.lindo.core.copy.LinDoAuthCopy
import do_.linux.lindo.core.copy.LinDoCommonCopy
import do_.linux.lindo.core.copy.LinDoNetworkCopy
import do_.linux.lindo.core.copy.SmallActionKind
import do_.linux.lindo.core.copy.TopicNotificationLevel
import do_.linux.lindo.core.diagnostics.DiagnosticCategory
import do_.linux.lindo.core.diagnostics.LinDoDiagnosticLogger
import do_.linux.lindo.core.connect.ConnectStatsParser
import do_.linux.lindo.core.connect.ConnectTrustLevelReport
import do_.linux.lindo.core.connect.ConsolidatedTimingBatch
import do_.linux.lindo.core.connect.ScreenTrackEngine
import do_.linux.lindo.core.connect.UserPresenceService
import do_.linux.lindo.core.model.BadgeInjector
import do_.linux.lindo.core.model.BoostInputStats
import do_.linux.lindo.core.model.CommunitySearchResult
import do_.linux.lindo.core.model.CommunitySearchTagHit
import do_.linux.lindo.core.model.CommunitySearchUserHit
import do_.linux.lindo.core.model.FlairInfo
import do_.linux.lindo.core.model.GrantedBadge
import do_.linux.lindo.core.model.PollVoterEntry
import do_.linux.lindo.core.model.PostBoostItem
import do_.linux.lindo.core.model.PostItemModel
import do_.linux.lindo.core.model.PostLinkCountItem
import do_.linux.lindo.core.model.PostReactionItem
import do_.linux.lindo.core.model.PostRevisionDetail
import do_.linux.lindo.core.model.PrivateMessageSendResult
import do_.linux.lindo.core.model.ReactionUserEntry
import do_.linux.lindo.core.model.ReactionUserGroup
import do_.linux.lindo.core.model.SearchPageResult
import do_.linux.lindo.core.model.TopicDetailModel
import do_.linux.lindo.core.model.TopicSummary
import do_.linux.lindo.core.model.TopicUser
import do_.linux.lindo.core.model.PendingPostItem
import do_.linux.lindo.core.model.UserActivityItem
import do_.linux.lindo.core.model.UserFullProfileSummary
import do_.linux.lindo.core.model.UserNotificationItem
import do_.linux.lindo.core.model.UserStatus
import do_.linux.lindo.core.model.decodeDiscourseHtmlSnippet
import do_.linux.lindo.core.site.AuthorFeedbackSpec
import do_.linux.lindo.core.site.LinuxDoEmojiCatalog
import do_.linux.lindo.core.site.LinuxDoSiteRules
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.ResponseBody.Companion.toResponseBody
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import kotlinx.coroutines.CancellationException
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.Parameters
import java.security.KeyPairGenerator
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.*

// DO NOT ADD LOGIC to facade wrappers: cohesive domain repositories live in core/discourse/* and core/network/ConnectTrustLevelDiagnostics.kt.
object LinuxDoRepository {
    // Only set on local responses to Coil. Never send this header to the server.
    internal const val MEDIA_DISCONNECTED = "X-LinDo-Image-Disconnected"

    internal fun canResumePostImage(url: String): Boolean =
        !shouldPauseForSiteVerification(url) && !isRateLimitedNow() &&
            !hasActiveServerRateLimitWait() && !isBackgroundChallengeCooldownActive() &&
            !isBackgroundReadWaiting(System.currentTimeMillis())

    internal val sessionReseedGuard = SessionReseedGuard()
    internal val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val serverConfirmedReadFloor = java.util.concurrent.ConcurrentHashMap<Int, Int>()
    private val readTopicOrder = java.util.concurrent.ConcurrentLinkedQueue<Int>()
    private val readTopicsStateLock = Any()
    private val detachedDraftJob = SupervisorJob()
    internal val detachedDraftScope = CoroutineScope(detachedDraftJob + Dispatchers.IO)
    private val followFeedCursors = java.util.concurrent.ConcurrentHashMap<String, String>()
    internal val userFollowFeedActivityCursors = java.util.concurrent.ConcurrentHashMap<String, String>()
    internal val recentNotificationsLock = Any()
    private var lastNotificationsPage: AuthCheck? = null

    @Volatile
    private var recentNotificationsOwner: String = ""

    @Volatile
    internal var recentNotificationsItems: List<UserNotificationItem> = emptyList()

    @Volatile
    private var recentNotificationsNextPageUrl: String? = null
    private var recentNotificationsHeadSize = 0
    @Volatile internal var markAllNotificationsVersion = 0L

    data class NotificationFeedPage(
        val items: List<UserNotificationItem>,
        val nextPageUrl: String? = null
    ) {
        val hasMore: Boolean get() = !nextPageUrl.isNullOrBlank()
    }

    internal val pendingNotificationReadDrainActive = java.util.concurrent.atomic.AtomicBoolean(false)
    internal val pendingChatReadDrainActive = java.util.concurrent.atomic.AtomicBoolean(false)

    var notificationsStateVersion by mutableIntStateOf(0)
        private set

    internal fun bumpNotificationsStateVersion() {
        runUiSafeStateWrite {
            notificationsStateVersion++
        }
    }

    private fun resolveOverlayedNotifications(
        username: String?,
        items: List<UserNotificationItem>,
        fromAuthoritativeServerPayload: Boolean = true,
        isAuthoritativePageZero: Boolean = false
    ): List<UserNotificationItem> {
        val cleanOwner = username?.trim()?.takeIf { it.isNotEmpty() && it != "linuxdo_user" }
            ?: UserApiKeyAuthManager.currentUser?.username?.trim()?.takeIf { it.isNotEmpty() && it != "linuxdo_user" }
        NotificationReadCoordinator.ensureOwner(cleanOwner)
        return NotificationReadCoordinator.overlayNotifications(
            items = items,
            fromAuthoritativeServerPayload = fromAuthoritativeServerPayload,
            isAuthoritativePageZero = isAuthoritativePageZero
        ) { topicId ->
            getServerConfirmedReadFloor(topicId) ?: 0
        }
    }

    private fun applyNotificationOverlayToCacheLocked(topicId: Int, confirmedFloor: Int) {
        if (topicId <= 0 || confirmedFloor <= 0) return
        val activeUser = UserApiKeyAuthManager.currentUser?.username?.trim()
            ?.takeIf { it.isNotEmpty() && it != "linuxdo_user" }
            ?: return
        NotificationReadCoordinator.ensureOwner(activeUser)
        forumUnread.readThrough(topicId, confirmedFloor)
        var newlyMarked = 0
        val idsToQueue = mutableListOf<Int>()
        synchronized(recentNotificationsLock) {
            if (!recentNotificationsOwner.equals(activeUser, ignoreCase = true) || recentNotificationsItems.isEmpty()) {
                return
            }
            val updated = recentNotificationsItems.map { item ->
                if (!item.read &&
                    NotificationReadCoordinator.isAutoReadableByTopicFloor(item) &&
                    item.topicId == topicId &&
                    confirmedFloor >= item.postNumber
                ) {
                    newlyMarked++
                    idsToQueue += item.id
                    item.copy(read = true)
                } else {
                    item
                }
            }
            if (newlyMarked > 0) {
                recentNotificationsItems = updated
            }
        }
        if (idsToQueue.isNotEmpty()) {
            idsToQueue.forEach { NotificationReadCoordinator.acknowledgeSingleRead(it) }
            val nextUnread = (UserApiKeyAuthManager.cachedUnreadNotificationCount - newlyMarked).coerceAtLeast(0)
            forumUnread.page(recentNotificationsItems, nextUnread)
            bumpNotificationsStateVersion()
            drainPendingNotificationReadsAsync()
        }
    }

    internal fun recordLocalNotificationReadLocked(notificationId: Int): Boolean {
        if (notificationId <= 0) return false
        val activeOwner = UserApiKeyAuthManager.currentUser?.username?.trim()
            ?.takeIf { it.isNotEmpty() && it != "linuxdo_user" }
        NotificationReadCoordinator.ensureOwner(activeOwner)
        val alreadyLocallyRead = NotificationReadCoordinator.isLocallyRead(notificationId)
        var cacheChanged = false
        var matched = false
        var transitioned = false
        synchronized(recentNotificationsLock) {
            val matchesOwner = activeOwner == null || recentNotificationsOwner.equals(activeOwner, ignoreCase = true)
            if (matchesOwner && recentNotificationsItems.isNotEmpty()) {
                recentNotificationsItems = recentNotificationsItems.map { item ->
                    if (item.id == notificationId) {
                        matched = true
                        if (!item.read) {
                            transitioned = true
                            cacheChanged = true
                            item.copy(read = true)
                        } else {
                            item
                        }
                    } else {
                        item
                    }
                }
            }
        }
        val wasUnreadOnServer = if (matched) transitioned else !alreadyLocallyRead
        val addedToLedger = NotificationReadCoordinator.acknowledgeSingleRead(
            id = notificationId,
            wasUnreadOnServer = wasUnreadOnServer
        )
        val shouldDecrement = if (matched) transitioned else addedToLedger
        if (cacheChanged) {
            bumpNotificationsStateVersion()
        }
        if (shouldDecrement && UserApiKeyAuthManager.cachedUnreadNotificationCount > 0) {
            val previous = UserApiKeyAuthManager.cachedUnreadNotificationCount
            if (matched) forumUnread.page(recentNotificationsItems, previous - 1)
            else forumUnread.readOne(previous)
        }
        return cacheChanged || shouldDecrement
    }

    private fun storeRecentNotificationsCache(
        username: String?,
        items: List<UserNotificationItem>,
        nextPageUrl: String? = null
    ): NotificationFeedPage {
        if (!UserApiKeyAuthManager.isAuthorized()) return NotificationFeedPage(items, nextPageUrl)
        val resolvedOwner = username?.trim()?.takeIf { it.isNotEmpty() && it != "linuxdo_user" }
            ?: UserApiKeyAuthManager.currentUser?.username?.trim()?.takeIf { it.isNotEmpty() && it != "linuxdo_user" }
            ?: return NotificationFeedPage(items, nextPageUrl)
        val overlayed = resolveOverlayedNotifications(
            username = resolvedOwner,
            items = items,
            fromAuthoritativeServerPayload = true,
            isAuthoritativePageZero = nextPageUrl == null
        )
        val pageProof = AuthCheck(authCheckKey())
        val changed: Boolean
        val page = synchronized(recentNotificationsLock) {
            // A poll can prepend new rows while the user is on page two. Keep a
            // previously fetched suffix only if the fresh head still joins it.
            val sameOwner = recentNotificationsOwner.equals(resolvedOwner, ignoreCase = true)
            val old = recentNotificationsItems
            val anchor = if (sameOwner && nextPageUrl != null && overlayed.isNotEmpty() && old.size > recentNotificationsHeadSize) {
                old.indexOfFirst { it.id == overlayed.last().id }
            } else -1
            val keepTail = anchor >= 0 && anchor < old.lastIndex
            val rawMerged = if (keepTail) (overlayed + old.drop(anchor + 1)).distinctBy { it.id } else overlayed
            // Re-apply locally-read IDs under `recentNotificationsLock` so a concurrent
            // `acknowledgeSingleRead` / `acknowledgeAllRead` between `overlayNotifications`
            // and this lock acquisition cannot be overwritten back to unread.
            val locallyReadIds = NotificationReadCoordinator.filterLocallyReadIds(rawMerged.map { it.id })
            val merged = if (locallyReadIds.isEmpty()) {
                rawMerged
            } else {
                rawMerged.map { item -> if (!item.read && item.id in locallyReadIds) item.copy(read = true) else item }
            }
            changed = !sameOwner || old != merged
            recentNotificationsOwner = resolvedOwner
            lastNotificationsPage = pageProof
            recentNotificationsHeadSize = overlayed.size
            recentNotificationsItems = merged
            if (!keepTail) recentNotificationsNextPageUrl = nextPageUrl
            forumUnread.page(merged, UserApiKeyAuthManager.cachedUnreadNotificationCount)
            NotificationFeedPage(merged, recentNotificationsNextPageUrl)
        }
        if (changed) {
            bumpNotificationsStateVersion()
        }
        if (NotificationReadCoordinator.snapshotPendingIds().isNotEmpty()) {
            drainPendingNotificationReadsAsync()
        }
        return page
    }

    private fun appendNotificationPage(
        username: String?, cursor: String, fetched: NotificationFeedPage, readAllAtDispatch: Long
    ): NotificationFeedPage = synchronized(recentNotificationsLock) {
        // A late history response must not re-light badges after a successful mark-all.
        val page = if (readAllAtDispatch == markAllNotificationsVersion) fetched
            else fetched.copy(items = fetched.items.map { it.copy(read = true) })
        if (username.isNullOrBlank() || !recentNotificationsOwner.equals(username, ignoreCase = true) ||
            cursor != recentNotificationsNextPageUrl) return@synchronized page
        val merged = (recentNotificationsItems + page.items).distinctBy { it.id }
        recentNotificationsNextPageUrl = page.nextPageUrl.takeIf { merged.size > recentNotificationsItems.size }
        recentNotificationsItems = merged
        forumUnread.page(merged, UserApiKeyAuthManager.cachedUnreadNotificationCount)
        page
    }

    fun getCachedRecentNotificationsPage(
        username: String? = UserApiKeyAuthManager.currentUser?.username
    ): NotificationFeedPage {
        val clean = username?.trim()?.takeIf { it.isNotEmpty() && it != "linuxdo_user" }
            ?: return NotificationFeedPage(emptyList(), null)
        val (cached, cachedNextUrl) = synchronized(recentNotificationsLock) {
            if (recentNotificationsOwner.isNotEmpty() && clean.equals(recentNotificationsOwner, ignoreCase = true)) {
                recentNotificationsItems to recentNotificationsNextPageUrl
            } else {
                emptyList<UserNotificationItem>() to null
            }
        }
        val overlayed = if (cached.isEmpty()) cached else resolveOverlayedNotifications(
            username = clean,
            items = cached,
            fromAuthoritativeServerPayload = false,
            isAuthoritativePageZero = false
        )
        return NotificationFeedPage(items = overlayed, nextPageUrl = cachedNextUrl)
    }

    fun getCachedRecentNotifications(
        username: String? = UserApiKeyAuthManager.currentUser?.username
    ): List<UserNotificationItem> = getCachedRecentNotificationsPage(username).items

    var readTopicsVersion by mutableIntStateOf(0)
        private set

    private fun bumpReadTopicsVersion() {
        synchronized(readTopicsStateLock) {
            runUiSafeStateWrite {
                readTopicsVersion++
            }
        }
    }

    internal class DetachedSessionGenerationContext(
        val generation: Long
    ) : kotlin.coroutines.AbstractCoroutineContextElement(DetachedSessionGenerationContext) {
        companion object Key : kotlin.coroutines.CoroutineContext.Key<DetachedSessionGenerationContext>
    }

    fun launchDetachedDraftOp(
        expectedSessionGen: Long = UserApiKeyAuthManager.sessionGeneration,
        block: suspend () -> Unit
    ) {
        detachedDraftScope.launch(DetachedSessionGenerationContext(expectedSessionGen)) {
            if (UserApiKeyAuthManager.sessionGeneration != expectedSessionGen) return@launch
            runCatching { block() }
        }
    }

    internal suspend fun awaitDetachedDraftOpsForTest() {
        while (true) {
            val active = detachedDraftScope.coroutineContext[kotlinx.coroutines.Job]
                ?.children
                ?.filter { it.isActive }
                ?.toList()
                .orEmpty()
            if (active.isEmpty()) break
            active.forEach { it.join() }
        }
    }

    /**
     * 当且仅当服务端真实确认某话题已读楼层推进（如 `POST /topics/timings` 返回 2xx，或 `/t/{id}.json` 返回 `last_read_post_number`）时回调 UI，
     * 绝不提前在客户端本地伪造消除未读小圆点。
     */
    var onTopicReadFloorConfirmed: ((topicId: Int, confirmedFloor: Int) -> Unit)? = null

    internal fun <K, V> putBounded(map: java.util.concurrent.ConcurrentHashMap<K, V>, key: K, value: V, maxEntries: Int = 600) {
        if (map.size >= maxEntries && !map.containsKey(key)) {
            val trimCount = (maxEntries / 6).coerceAtLeast(1)
            val iter = map.keys.iterator()
            var removed = 0
            while (iter.hasNext() && removed < trimCount) {
                runCatching {
                    iter.next()
                    iter.remove()
                }
                removed++
            }
        }
        map[key] = value
    }

    fun recordServerConfirmedReadFloor(
        topicId: Int,
        floor: Int,
        notify: Boolean = true,
        persist: Boolean = true
    ) {
        if (topicId <= 0 || floor <= 0) return
        var prevFloor = 0
        var updatedFloor = 0
        var insertedNew = false
        serverConfirmedReadFloor.compute(topicId) { _, existing ->
            prevFloor = existing ?: 0
            if (existing == null) insertedNew = true
            updatedFloor = maxOf(prevFloor, floor)
            updatedFloor
        }
        if (insertedNew || updatedFloor > prevFloor) {
            synchronized(readTopicsStateLock) {
                readTopicOrder.remove(topicId)
                readTopicOrder.add(topicId)
                while (readTopicOrder.size > 1500) {
                    val oldest = readTopicOrder.poll() ?: break
                    if (oldest != topicId) {
                        serverConfirmedReadFloor.remove(oldest)
                    }
                }
            }
        }
        if (updatedFloor > prevFloor) {
            applyNotificationOverlayToCacheLocked(topicId, updatedFloor)
            bumpReadTopicsVersion()
            if (persist) {
                UserApiKeyAuthManager.onPersistReadTopics?.invoke(exportReadTopics())
            }
            if (notify) {
                onTopicReadFloorConfirmed?.invoke(topicId, updatedFloor)
            }
        }
    }

    fun getServerConfirmedReadFloor(topicId: Int): Int? =
        if (topicId > 0) serverConfirmedReadFloor[topicId] else null

    fun markTopicRead(topicId: Int, postsCount: Int = 1) {
        recordServerConfirmedReadFloor(topicId, postsCount, notify = true, persist = true)
    }

    fun isTopicRead(topicId: Int, highestPostNumber: Int = 1): Boolean {
        @Suppress("UNUSED_VARIABLE")
        val observedVersion = readTopicsVersion
        if (topicId <= 0) return false
        val confirmed = serverConfirmedReadFloor[topicId] ?: return false
        return confirmed >= highestPostNumber.coerceAtLeast(1)
    }

    fun isTopicConfirmedReadReactive(topicId: Int, highestPostNumber: Int = 1): Boolean =
        isTopicRead(topicId, highestPostNumber)

    fun getReadTopicSnapshot(): Map<Int, Int> = HashMap(serverConfirmedReadFloor)

    fun restoreReadTopics(serialized: String?) {
        if (serialized.isNullOrBlank()) return
        var changed = false
        synchronized(readTopicsStateLock) {
            serialized.split(',').forEach { entry ->
                val parts = entry.split(':')
                val id = parts.getOrNull(0)?.toIntOrNull() ?: return@forEach
                val count = parts.getOrNull(1)?.toIntOrNull() ?: 1
                if (id > 0 && count > 0) {
                    val prev = serverConfirmedReadFloor.put(id, count)
                    readTopicOrder.remove(id)
                    readTopicOrder.add(id)
                    if (prev != count) {
                        changed = true
                    }
                }
            }
            while (readTopicOrder.size > 1500) {
                val oldest = readTopicOrder.poll() ?: break
                serverConfirmedReadFloor.remove(oldest)
            }
        }
        if (changed) {
            bumpReadTopicsVersion()
        }
    }

    fun clearReadTopics() {
        val hadAny = serverConfirmedReadFloor.isNotEmpty()
        synchronized(readTopicsStateLock) {
            serverConfirmedReadFloor.clear()
            readTopicOrder.clear()
        }
        if (hadAny) {
            bumpReadTopicsVersion()
        }
    }

    fun clearUserSessionCaches() {
        activeAuthVerifyJob?.cancel()
        activeAuthVerifyJob = null
        sessionReseedGuard.reset()
        clearAuthFailureCooldown()
        detachedDraftJob.cancelChildren()
        excerptPrefetchJob.cancelChildren()
        binaryFetchJob.cancelChildren()
        inFlightExcerptJobs.clear()
        inFlightAvatarJobs.clear()
        synchronized(noAvatarUntil) { noAvatarUntil.clear() }
        inFlightNotificationActorJobs.clear()
        inFlightBinaryFetches.clear()
        inFlightShortUrlLookups.clear()
        uploadShortUrlCache.clear()
        LindoDiscourseClient.clearCache(all = false)
        lastAuthLaunch.set(null)
        lastBackgroundConfirmation = null
        recentHomeProof = null
        latestPrivateRead.set(null)
        passiveMiss.set(null)
        NetworkPolicyEngine.resetReadingSyncChallengeState()
        ScreenTrackEngine.resetSessionState()
        clearPollVoteState()
        topicExcerptCache.clear()
        topicBookmarkIdCache.clear()
        singlePostByFloorCache.clear()
        synchronized(customRangeTopCacheLock) {
            customRangeTopCache.clear()
        }
        clearReadHistoryPage0Cache()
        topicOpCache.clear()
        postAuthorCache.clear()
        postReactionSnapshots.clear()
        postBoostSnapshots.clear()
        lastForegroundRequestFinishedAtMs.set(0L)
        synchronized(recentNotificationsLock) {
            lastNotificationsPage = null
            recentNotificationsOwner = ""
            recentNotificationsItems = emptyList()
            recentNotificationsHeadSize = 0
            recentNotificationsNextPageUrl = null
        }
        NotificationReadCoordinator.clear()
        ChatReadCoordinator.clear()
        bumpNotificationsStateVersion()
        updateCsrfToken(null)
        clearReadTopics()
        followFeedCursors.clear()
        userFollowFeedActivityCursors.clear()
        synchronized(badgeCacheLock) {
            cachedUserBadgesByUsername = emptyMap()
        }
        synchronized(browseTagCacheLock) {
            browseTagCache.clear()
        }
        cachedCategoryTemplates = null
        canCreateTag = false
        synchronized(categoryCatalogLock) {
            categories = defaultCategories
            subCategoriesByParentId = defaultSubCategories.groupBy { it.parentId ?: 0 }
            syncedCategoriesSessionGen = -1L
            syncedCategoriesTrustLevel = -1
            categoriesLastSyncedAtMs = 0L
            runUiSafeStateWrite {
                categoryCatalogVersion++
            }
        }
        synchronized(imageByteCache) {
            imageByteCache.clear()
            imageByteCacheTotalBytes = 0L
        }
        bumpReadTopicsVersion()
    }

    fun clearAllLocalCaches() {
        synchronized(imageByteCache) {
            imageByteCache.clear()
            imageByteCacheTotalBytes = 0L
        }
        do_.linux.lindo.core.render.DiscourseAstParser.clearCache()
        topicExcerptCache.clear()
        topicBookmarkIdCache.clear()
        singlePostByFloorCache.clear()
        synchronized(customRangeTopCacheLock) {
            customRangeTopCache.clear()
        }
        clearReadHistoryPage0Cache()
        topicOpCache.clear()
        postAuthorCache.clear()
        postReactionSnapshots.clear()
        postBoostSnapshots.clear()
        lastForegroundRequestFinishedAtMs.set(0L)
        synchronized(recentNotificationsLock) {
            lastNotificationsPage = null
            recentNotificationsOwner = ""
            recentNotificationsItems = emptyList()
            recentNotificationsHeadSize = 0
            recentNotificationsNextPageUrl = null
        }
        NotificationReadCoordinator.clear()
        ChatReadCoordinator.clear()
        bumpNotificationsStateVersion()
        synchronized(badgeCacheLock) {
            cachedUserBadgesByUsername = emptyMap()
        }
        synchronized(browseTagCacheLock) {
            browseTagCache.clear()
        }
        cachedCategoryTemplates = null
        detachedDraftJob.cancelChildren()
        inFlightAvatarJobs.values.forEach { it.cancel() }
        inFlightAvatarJobs.clear()
        synchronized(noAvatarUntil) { noAvatarUntil.clear() }
        // 重置自适应令牌桶与策略引擎测试态，避免同一测试进程内前序 429 用例把后续 UI 巡检拖慢成慢速退避
        NetworkPolicyEngine.resetForTesting()
    }

    private fun syncCookieHeaderPairsToPlatform(cookieHeader: String) {
        val syncFn = UserApiKeyAuthManager.onSyncCookieToPlatform ?: return
        val hostOnlyNames = setOf("_t", "_forum_session")
        cookieHeader.split(';').forEach { segment ->
            val trimmed = segment.trim()
            val eqIdx = trimmed.indexOf('=')
            if (eqIdx > 0) {
                val name = trimmed.substring(0, eqIdx).trim()
                val value = trimmed.substring(eqIdx + 1).trim()
                if (name.isNotEmpty() && value.isNotEmpty()) {
                    val formatted = if (name in hostOnlyNames) {
                        "$name=$value; Path=/; Secure; HttpOnly; SameSite=Lax"
                    } else {
                        "$name=$value; Domain=.linux.do; Path=/; Secure"
                    }
                    syncFn.invoke(formatted)
                }
            }
        }
    }

    suspend fun importManualAuthInput(rawInput: String): Result<AuthenticatedUserProfile> = withContext(Dispatchers.IO) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException(LinDoAuthCopy.INPUT_CALLBACK_OR_COOKIE_PROMPT.text))
        }
        val parsed = parsePastedAuthOrCurlInput(trimmed)
        if (parsed.callbackUrl != null) {
            var directOtp = ""
            val accepted = UserApiKeyAuthManager.consumeAuthRedirectUriForManualImport(
                parsed.callbackUrl
            ) { directOtp = it }
            if (!accepted) {
                return@withContext Result.failure(IllegalArgumentException(LinDoAuthCopy.INVALID_OR_EXPIRED_CALLBACK.text))
            }
            val otp = directOtp.ifBlank { UserApiKeyAuthManager.consumePendingOtpToken().orEmpty() }
            val ok = redeemOtpSilently(otp)
            val authed = UserApiKeyAuthManager.currentUser
            return@withContext if (ok && authed != null) {
                Result.success(authed)
            } else if (ok) {
                Result.failure(IllegalStateException(LinDoAuthCopy.SESSION_REDEEMED_PROFILE_FAILED.text))
            } else {
                Result.failure(IllegalStateException(LinDoAuthCopy.OTP_REDEEM_BLOCKED_USE_COOKIE.text))
            }
        }

        AccountSessionGate.replace { importCookieSession(parsed) }
    }

    // An explicit import may intentionally switch accounts. Hold the account gate
    // until the new credential is verified or the old snapshot is restored.
    private suspend fun importCookieSession(parsed: ParsedManualAuthInput): Result<AuthenticatedUserProfile> {
        val prevCookies = CookieSentinel.buildCookieHeader(targetHost = "linux.do", includeCloudflareCookies = true)
        val prevUa = UserApiKeyAuthManager.customUserAgent
        val prevProfileCache = UserApiKeyAuthManager.fullProfileCache

        fun rollbackState() {
            CookieSentinel.clearAuthCookiesOnly()
            CookieSentinel.clearAll()
            if (prevCookies.isNotBlank()) {
                CookieSentinel.ingestRawCookieString(prevCookies, domain = "linux.do", hostOnly = false)
            }
            UserApiKeyAuthManager.customUserAgent = prevUa
            if (UserApiKeyAuthManager.fullProfileCache == null && prevProfileCache != null && UserApiKeyAuthManager.isAuthorized()) {
                UserApiKeyAuthManager.fullProfileCache = prevProfileCache
            }
        }

        val allowCustomUaOverride = !UserApiKeyAuthManager.requireBrowserTransportOnly
        if (!parsed.userAgent.isNullOrBlank() && allowCustomUaOverride) {
            UserApiKeyAuthManager.customUserAgent = parsed.userAgent
        }
        CookieSentinel.clearAuthCookiesOnly()
        if (!parsed.cookieHeader.isNullOrBlank()) {
            CookieSentinel.ingestRawCookieString(parsed.cookieHeader, domain = "linux.do", hostOnly = false)
        }
        if (!UserApiKeyAuthManager.hasValidWebSessionCookie()) {
            rollbackState()
            return Result.failure(IllegalArgumentException(LinDoAuthCopy.MISSING_VALID_T_COOKIE.text))
        }

        if (!parsed.cookieHeader.isNullOrBlank()) {
            val suspendSync = UserApiKeyAuthManager.onSyncCookieHeaderToPlatformSuspend
            if (suspendSync != null) {
                suspendSync.invoke(parsed.cookieHeader, true)
            } else {
                syncCookieHeaderPairsToPlatform(parsed.cookieHeader)
            }
        }
        if (!NetworkRecoveryPolicy.enabled) clearTransientRateLimit()
        clearChallengeCooldown()
        UserApiKeyAuthManager.fullProfileCache = null

        val summary = try {
            confirmAuthenticatedSessionQuietly(manualImport = true)
        } catch (ce: CancellationException) {
            rollbackState()
            val suspendSync = UserApiKeyAuthManager.onSyncCookieHeaderToPlatformSuspend
            if (suspendSync != null) {
                runCatching { suspendSync.invoke(prevCookies, false) }
            } else if (prevCookies.isNotBlank()) {
                syncCookieHeaderPairsToPlatform(prevCookies)
            }
            throw ce
        } catch (_: Throwable) {
            null
        }

        val currentAuthed = UserApiKeyAuthManager.currentUser
        return if (summary != null && currentAuthed != null && currentAuthed.username.equals(summary.username, ignoreCase = true)) {
            UserApiKeyAuthManager.clearApiKeyQuietly()
            UserApiKeyAuthManager.persistSessionQuietly()
            UserApiKeyAuthManager.onAuthStateChanged?.invoke()
            Result.success(currentAuthed)
        } else {
            rollbackState()
            val suspendSync = UserApiKeyAuthManager.onSyncCookieHeaderToPlatformSuspend
            if (suspendSync != null) {
                suspendSync.invoke(prevCookies, false)
            } else if (prevCookies.isNotBlank()) {
                syncCookieHeaderPairsToPlatform(prevCookies)
            }
            Result.failure(IllegalStateException(LinDoAuthCopy.COOKIE_VERIFY_REJECTED.text))
        }
    }

    fun importCloudflareClearanceInput(rawInput: String): Boolean {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return false
        val parsed = parsePastedAuthOrCurlInput(trimmed)
        var ingestedAny = false
        val allowCustomUaOverride = !UserApiKeyAuthManager.requireBrowserTransportOnly
        if (!parsed.userAgent.isNullOrBlank()) {
            if (allowCustomUaOverride) {
                UserApiKeyAuthManager.customUserAgent = parsed.userAgent
            }
            ingestedAny = true
        }
        val effectiveCookieHeader = when {
            !parsed.bareToken.isNullOrBlank() -> "cf_clearance=${parsed.bareToken}"
            !parsed.cookieHeader.isNullOrBlank() -> parsed.cookieHeader
            else -> null
        }
        if (effectiveCookieHeader != null) {
            val hasValidPair = effectiveCookieHeader.split(';').any { seg ->
                val eq = seg.indexOf('=')
                eq > 0 && seg.substring(0, eq).trim().isNotEmpty() && seg.substring(eq + 1).trim().isNotEmpty()
            }
            if (hasValidPair) {
                CookieSentinel.ingestRawCookieString(effectiveCookieHeader, domain = "linux.do", hostOnly = false)
                syncCookieHeaderPairsToPlatform(effectiveCookieHeader)
                ingestedAny = true
            }
        }
        if (ingestedAny) {
            UserApiKeyAuthManager.persistSessionQuietly()
            if (!NetworkRecoveryPolicy.enabled) clearTransientRateLimit()
            clearChallengeCooldown()
        }
        return ingestedAny
    }

    internal fun exportReadTopics(): String = synchronized(readTopicsStateLock) {
        val orderedIds = LinkedHashSet<Int>()
        for (id in readTopicOrder) {
            if (serverConfirmedReadFloor.containsKey(id)) {
                orderedIds.add(id)
            }
        }
        for (id in serverConfirmedReadFloor.keys) {
            orderedIds.add(id)
        }
        val tailIds = if (orderedIds.size > 1500) {
            orderedIds.toList().takeLast(1500)
        } else {
            orderedIds.toList()
        }
        tailIds.mapNotNull { id ->
            serverConfirmedReadFloor[id]?.let { floor -> "$id:$floor" }
        }.joinToString(",")
    }

    val defaultCategories: List<LinuxDoCategoryMeta> = listOf(
        LinuxDoCategoryMeta(4, platformCopy("开发调优", "Phát triển và điều chỉnh"), "develop", "32C3C3", platformCopy("软件开发与开源实践", "Phát triển phần mềm và thực hành nguồn mở"), icon = "code"),
        LinuxDoCategoryMeta(14, platformCopy("资源荟萃", "Thu thập tài nguyên"), "resource", "12A89D", platformCopy("软件工具与数字资源", "Công cụ phần mềm và tài nguyên kỹ thuật số"), icon = "square-share-nodes"),
        LinuxDoCategoryMeta(42, platformCopy("文档共建", "Đồng xây dựng tài liệu"), "wiki", "9CB6C4", platformCopy("技术沉淀与教程指南", "Hướng dẫn kỹ thuật và lượng mưa"), icon = "book"),
        LinuxDoCategoryMeta(11, platformCopy("搞七捻三", "Thực hiện bảy vòng xoắn và ba"), "gossip", "3AB54A", platformCopy("日常交流与职场故事", "Câu chuyện giao tiếp hàng ngày và nơi làm việc"), icon = "droplet"),
        LinuxDoCategoryMeta(36, platformCopy("福利羊毛", "len phúc lợi"), "welfare", "E45735", platformCopy("社区福利与公益接口", "Giao diện phúc lợi cộng đồng và phúc lợi công cộng"), icon = "piggy-bank"),
        LinuxDoCategoryMeta(34, platformCopy("前沿快讯", "Tin tức biên giới"), "news", "BB8FCE", platformCopy("AI 动态与前沿科技", "Động lực AI và công nghệ tiên tiến"), icon = "newspaper"),
        LinuxDoCategoryMeta(27, platformCopy("非我莫属", "Đó phải là tôi"), "job", "A8C6FE", platformCopy("人才对接与远程协作", "Kết nối nhân tài và cộng tác từ xa"), icon = "briefcase"),
        LinuxDoCategoryMeta(10, platformCopy("跳蚤市场", "chợ trời"), "market", "ED207B", platformCopy("闲置数码与算力流转", "Lưu thông năng lượng điện toán và kỹ thuật số nhàn rỗi"), icon = "store", readRestricted = true),
        LinuxDoCategoryMeta(32, platformCopy("读书成诗", "Đọc trở thành thơ"), "reading", "E0D900", platformCopy("书评笔记与阅读推荐", "Ghi chú đánh giá sách và khuyến nghị đọc"), icon = "book-open-reader"),
        LinuxDoCategoryMeta(46, platformCopy("扬帆起航", "Ra khơi"), "startup", "F7941D", platformCopy("独立开发与产品出海", "Phát triển độc lập và xuất khẩu sản phẩm ra nước ngoài"), icon = "rocket", readRestricted = true),
        LinuxDoCategoryMeta(2, platformCopy("运营反馈", "Phản hồi hoạt động"), "feedback", "808281", platformCopy("社区站务与功能建议", "Trang web cộng đồng và gợi ý chức năng"), icon = "comments"),
        LinuxDoCategoryMeta(98, platformCopy("国产替代", "Thay thế trong nước"), "domestic", "D12C25", platformCopy("软硬件国产化与信创", "Bản địa hóa phần mềm và phần cứng và Xinchuang"), icon = "seedling"),
        LinuxDoCategoryMeta(95, platformCopy("积分乐园", "Điểm thiên đường"), "playground", "E0D900", platformCopy("社区活动与积分互动", "Hoạt động cộng đồng và tương tác điểm"), icon = "coins", readRestricted = true),
        LinuxDoCategoryMeta(92, platformCopy("网络记忆", "bộ nhớ mạng"), "feeds", "F7941D", platformCopy("互联网记忆与归档", "Bộ nhớ và lưu trữ Internet"), icon = "rss"),
        LinuxDoCategoryMeta(102, platformCopy("社区孵化", "Vườn ươm cộng đồng"), "incubation", "F7941D", platformCopy("社区共创与项目孵化", "Đồng sáng tạo cộng đồng và ươm tạo dự án"), icon = "lightbulb", readRestricted = true),
        LinuxDoCategoryMeta(110, platformCopy("虫洞广场", "Quảng trường Wormhole"), "square", "FF00F7", platformCopy("跨界视野与奇思妙想", "Tầm nhìn xuyên biên giới và những ý tưởng hay thay đổi"), icon = "hurricane"),
        LinuxDoCategoryMeta(108, platformCopy("深海幽域", "vương quốc biển sâu"), "abyss", "12A89D", platformCopy("深度讨论与高阶专区", "Thảo luận chuyên sâu và lĩnh vực nâng cao"), icon = "water", readRestricted = true)
    )

    val defaultSubCategories: List<LinuxDoCategoryMeta> = listOf(
        // 开发调优 (4)
        LinuxDoCategoryMeta(20, platformCopy("开发调优, Lv1", "Phát triển và Điều chỉnh, Lv1"), "develop-lv1", "32C3C3", platformCopy("开发调优 Lv1 专区", "Phát triển và điều chỉnh Vùng Lv1"), icon = "code", readRestricted = true, parentId = 4, parentSlug = "develop", trustLevel = 1, subLabel = "Lv1", isVerifiedFromServer = false),
        LinuxDoCategoryMeta(64, platformCopy("开发调优, Lv2", "Phát triển và Điều chỉnh, Lv2"), "develop-lv2", "32C3C3", platformCopy("开发调优 Lv2 专区", "Phát triển và điều chỉnh vùng Lv2"), icon = "code", readRestricted = true, parentId = 4, parentSlug = "develop", trustLevel = 2, subLabel = "Lv2", isVerifiedFromServer = false),
        LinuxDoCategoryMeta(65, platformCopy("开发调优, Lv3", "Phát triển và Điều chỉnh, Lv3"), "develop-lv3", "32C3C3", platformCopy("开发调优 Lv3 专区", "Phát triển và điều chỉnh Vùng Lv3"), icon = "code", readRestricted = true, parentId = 4, parentSlug = "develop", trustLevel = 3, subLabel = "Lv3", isVerifiedFromServer = false),
        // 资源荟萃 (14)
        LinuxDoCategoryMeta(21, platformCopy("资源荟萃, Lv1", "Thu thập tài nguyên, Lv1"), "resource-lv1", "12A89D", platformCopy("资源荟萃 Lv1 专区", "Khu thu thập tài nguyên Lv1"), icon = "square-share-nodes", readRestricted = true, parentId = 14, parentSlug = "resource", trustLevel = 1, subLabel = "Lv1", isVerifiedFromServer = false),
        LinuxDoCategoryMeta(88, platformCopy("资源荟萃, Lv2", "Thu thập tài nguyên, Lv2"), "resource-lv2", "12A89D", platformCopy("资源荟萃 Lv2 专区", "Khu thu thập tài nguyên Lv2"), icon = "square-share-nodes", readRestricted = true, parentId = 14, parentSlug = "resource", trustLevel = 2, subLabel = "Lv2", isVerifiedFromServer = false),
        LinuxDoCategoryMeta(89, platformCopy("资源荟萃, Lv3", "Thu thập tài nguyên, Lv3"), "resource-lv3", "12A89D", platformCopy("资源荟萃 Lv3 专区", "Khu thu thập tài nguyên Lv3"), icon = "square-share-nodes", readRestricted = true, parentId = 14, parentSlug = "resource", trustLevel = 3, subLabel = "Lv3", isVerifiedFromServer = false),
        LinuxDoCategoryMeta(94, platformCopy("网盘资源", "Tài nguyên đĩa mạng"), "cloud-asset", "16B176", platformCopy("网盘资源分享专区", "Khu vực chia sẻ tài nguyên đĩa mạng"), icon = "hard-drive", readRestricted = false, parentId = 14, parentSlug = "resource", trustLevel = null, subLabel = platformCopy("网盘", "Kho đám mây"), isVerifiedFromServer = true),
        // 文档共建 (42)
        LinuxDoCategoryMeta(75, platformCopy("文档共建, Lv1", "Đồng xây dựng tài liệu, Lv1"), "wiki-lv1", "9CB6C4", platformCopy("文档共建 Lv1 专区", "Tài liệu đồng xây dựng khu vực Lv1"), icon = "book", readRestricted = true, parentId = 42, parentSlug = "wiki", trustLevel = 1, subLabel = "Lv1", isVerifiedFromServer = false),
        LinuxDoCategoryMeta(76, platformCopy("文档共建, Lv2", "Đồng xây dựng tài liệu, Lv2"), "wiki-lv2", "9CB6C4", platformCopy("文档共建 Lv2 专区", "Tài Liệu Đồng Xây Dựng Khu Lv2"), icon = "book", readRestricted = true, parentId = 42, parentSlug = "wiki", trustLevel = 2, subLabel = "Lv2", isVerifiedFromServer = false),
        LinuxDoCategoryMeta(77, platformCopy("文档共建, Lv3", "Đồng xây dựng tài liệu, Lv3"), "wiki-lv3", "9CB6C4", platformCopy("文档共建 Lv3 专区", "Tài liệu đồng xây dựng khu vực Lv3"), icon = "book", readRestricted = true, parentId = 42, parentSlug = "wiki", trustLevel = 3, subLabel = "Lv3", isVerifiedFromServer = false),
        // 搞七捻三 (11)
        LinuxDoCategoryMeta(35, platformCopy("搞七捻三, Lv1", "Thực hiện bảy vòng xoắn và ba, Lv1"), "gossip-lv1", "3AB54A", platformCopy("搞七捻三 Lv1 专区", "Tham gia vào khu vực Seven Twist Three Lv1"), icon = "droplet", readRestricted = true, parentId = 11, parentSlug = "gossip", trustLevel = 1, subLabel = "Lv1", isVerifiedFromServer = false),
        LinuxDoCategoryMeta(79, platformCopy("搞七捻三, Lv2", "Thực hiện bảy vòng xoắn và ba, Lv2"), "gossip-lv2", "3AB54A", platformCopy("搞七捻三 Lv2 专区", "Tham gia vào khu vực Seven Twist Three Lv2"), icon = "droplet", readRestricted = true, parentId = 11, parentSlug = "gossip", trustLevel = 2, subLabel = "Lv2", isVerifiedFromServer = false),
        LinuxDoCategoryMeta(80, platformCopy("搞七捻三, Lv3", "Thực hiện bảy vòng xoắn và ba, Lv3"), "gossip-lv3", "3AB54A", platformCopy("搞七捻三 Lv3 专区", "Tham gia khu vực Seven Twist Three Lv3"), icon = "droplet", readRestricted = true, parentId = 11, parentSlug = "gossip", trustLevel = 3, subLabel = "Lv3", isVerifiedFromServer = false),
        // 福利羊毛 (36)
        LinuxDoCategoryMeta(45, platformCopy("福利羊毛, Lv1", "Len phúc lợi, Lv1"), "welfare-lv1", "E45735", platformCopy("福利羊毛 Lv1 专区", "Khu Phúc lợi Len Lv1"), icon = "piggy-bank", readRestricted = true, parentId = 36, parentSlug = "welfare", trustLevel = 1, subLabel = "Lv1", isVerifiedFromServer = false),
        LinuxDoCategoryMeta(68, platformCopy("福利羊毛, Lv2", "Len phúc lợi, Lv2"), "welfare-lv2", "E45735", platformCopy("福利羊毛 Lv2 专区", "Khu Phúc lợi Len Lv2"), icon = "piggy-bank", readRestricted = true, parentId = 36, parentSlug = "welfare", trustLevel = 2, subLabel = "Lv2", isVerifiedFromServer = false),
        LinuxDoCategoryMeta(69, platformCopy("福利羊毛, Lv3", "Len phúc lợi, Lv3"), "welfare-lv3", "E45735", platformCopy("福利羊毛 Lv3 专区", "Khu Phúc lợi Len Lv3"), icon = "piggy-bank", readRestricted = true, parentId = 36, parentSlug = "welfare", trustLevel = 3, subLabel = "Lv3", isVerifiedFromServer = false),
        // 前沿快讯 (34)
        LinuxDoCategoryMeta(52, platformCopy("前沿快讯, Lv1", "Tin tức biên giới, Lv1"), "news-lv1", "BB8FCE", platformCopy("前沿快讯 Lv1 专区", "Tin tức biên giới Khu vực Lv1"), icon = "newspaper", readRestricted = true, parentId = 34, parentSlug = "news", trustLevel = 1, subLabel = "Lv1", isVerifiedFromServer = false),
        LinuxDoCategoryMeta(72, platformCopy("前沿快讯, Lv2", "Tin tức biên giới, Lv2"), "news-lv2", "BB8FCE", platformCopy("前沿快讯 Lv2 专区", "Khu vực Tin tức Biên giới Lv2"), icon = "newspaper", readRestricted = true, parentId = 34, parentSlug = "news", trustLevel = 2, subLabel = "Lv2", isVerifiedFromServer = false),
        LinuxDoCategoryMeta(73, platformCopy("前沿快讯, Lv3", "Tin biên giới, Lv3"), "news-lv3", "BB8FCE", platformCopy("前沿快讯 Lv3 专区", "Khu vực Tin tức Biên giới Lv3"), icon = "newspaper", readRestricted = true, parentId = 34, parentSlug = "news", trustLevel = 3, subLabel = "Lv3", isVerifiedFromServer = false),
        // 非我莫属 (27)
        LinuxDoCategoryMeta(55, platformCopy("非我莫属, Lv1", "Là tôi, Lv1"), "job-lv1", "A8C6FE", platformCopy("非我莫属 Lv1 专区", "Tôi là người duy nhất thuộc khu vực Lv1"), icon = "briefcase", readRestricted = true, parentId = 27, parentSlug = "job", trustLevel = 1, subLabel = "Lv1", isVerifiedFromServer = false),
        LinuxDoCategoryMeta(56, platformCopy("非我莫属, Lv2", "Chắc chắn là tôi, Lv2"), "job-lv2", "A8C6FE", platformCopy("非我莫属 Lv2 专区", "Tôi là người duy nhất thuộc khu vực Lv2"), icon = "briefcase", readRestricted = true, parentId = 27, parentSlug = "job", trustLevel = 2, subLabel = "Lv2", isVerifiedFromServer = false),
        LinuxDoCategoryMeta(57, platformCopy("非我莫属, Lv3", "Chắc chắn là tôi, Lv3"), "job-lv3", "A8C6FE", platformCopy("非我莫属 Lv3 专区", "Chỉ có tôi thuộc về khu vực Lv3"), icon = "briefcase", readRestricted = true, parentId = 27, parentSlug = "job", trustLevel = 3, subLabel = "Lv3", isVerifiedFromServer = false),
        // 跳蚤市场 (10)
        LinuxDoCategoryMeta(58, platformCopy("跳蚤市场, Lv1", "Chợ trời, tầng 1"), "market-lv1", "ED207B", platformCopy("跳蚤市场 Lv1 专区", "Khu chợ trời Lv1"), icon = "store", readRestricted = true, parentId = 10, parentSlug = "market", trustLevel = 1, subLabel = "Lv1", isVerifiedFromServer = false),
        LinuxDoCategoryMeta(59, platformCopy("跳蚤市场, Lv2", "Chợ trời, tầng 2"), "market-lv2", "ED207B", platformCopy("跳蚤市场 Lv2 专区", "Khu chợ trời Lv2"), icon = "store", readRestricted = true, parentId = 10, parentSlug = "market", trustLevel = 2, subLabel = "Lv2", isVerifiedFromServer = false),
        LinuxDoCategoryMeta(60, platformCopy("跳蚤市场, Lv3", "Chợ trời, tầng 3"), "market-lv3", "ED207B", platformCopy("跳蚤市场 Lv3 专区", "Khu chợ trời Lv3"), icon = "store", readRestricted = true, parentId = 10, parentSlug = "market", trustLevel = 3, subLabel = "Lv3", isVerifiedFromServer = false),
        // 读书成诗 (32)
        LinuxDoCategoryMeta(61, platformCopy("读书成诗, Lv1", "Đọc trở thành thơ, Cấp độ 1"), "reading-lv1", "E0D900", platformCopy("读书成诗 Lv1 专区", "Đọc thơ cấp độ 1"), icon = "book-open-reader", readRestricted = true, parentId = 32, parentSlug = "reading", trustLevel = 1, subLabel = "Lv1", isVerifiedFromServer = false),
        LinuxDoCategoryMeta(62, platformCopy("读书成诗, Lv2", "Đọc trở thành thơ, Cấp độ 2"), "reading-lv2", "E0D900", platformCopy("读书成诗 Lv2 专区", "Đọc thơ cấp độ 2"), icon = "book-open-reader", readRestricted = true, parentId = 32, parentSlug = "reading", trustLevel = 2, subLabel = "Lv2", isVerifiedFromServer = false),
        LinuxDoCategoryMeta(63, platformCopy("读书成诗, Lv3", "Đọc trở thành thơ, Cấp độ 3"), "reading-lv3", "E0D900", platformCopy("读书成诗 Lv3 专区", "Đọc thơ cấp độ 3"), icon = "book-open-reader", readRestricted = true, parentId = 32, parentSlug = "reading", trustLevel = 3, subLabel = "Lv3", isVerifiedFromServer = false),
        // 积分乐园 (95)
        LinuxDoCategoryMeta(96, platformCopy("积分乐园, Lv1", "Điểm thiên đường, Lv1"), "playground-lv1", "E0D900", platformCopy("积分乐园 Lv1 专区", "Khu thiên đường điểm Lv1"), icon = "coins", readRestricted = true, parentId = 95, parentSlug = "playground", trustLevel = 1, subLabel = "Lv1", isVerifiedFromServer = false),
        LinuxDoCategoryMeta(97, platformCopy("积分乐园, Lv2", "Thiên đường điểm, Lv2"), "playground-lv2", "E0D900", platformCopy("积分乐园 Lv2 专区", "Khu vực thiên đường điểm Lv2"), icon = "coins", readRestricted = true, parentId = 95, parentSlug = "playground", trustLevel = 2, subLabel = "Lv2", isVerifiedFromServer = false),
        LinuxDoCategoryMeta(99, platformCopy("积分乐园, Lv3", "Điểm thiên đường, cấp 3"), "playground-lv3", "E0D900", platformCopy("积分乐园 Lv3 专区", "Khu Paradise L3"), icon = "coins", readRestricted = true, parentId = 95, parentSlug = "playground", trustLevel = 3, subLabel = "Lv3", isVerifiedFromServer = false)
    )

    @Volatile
    var categories: List<LinuxDoCategoryMeta> = defaultCategories
        private set

    @Volatile
    var subCategoriesByParentId: Map<Int, List<LinuxDoCategoryMeta>> =
        defaultSubCategories.groupBy { it.parentId ?: 0 }
        private set

    private val categoryCatalogLock = Any()

    var categoryCatalogVersion by mutableIntStateOf(0)
        private set

    @Volatile
    private var syncedCategoriesSessionGen: Long = -1L
    private var syncedCategoriesTrustLevel: Int = -1

    @Volatile
    private var categoriesLastSyncedAtMs: Long = 0L

    private val siteCategoriesSyncMutex = Mutex()
    internal val siteBadgesSyncMutex = Mutex()
    internal val siteEmojisSyncMutex = Mutex()

    @Volatile
    internal var badgesLastSyncedAtMs: Long = 0L

    @Volatile
    internal var emojisLastSyncedAtMs: Long = 0L

    internal fun encodeUrlSegment(raw: String): String =
        java.net.URLEncoder.encode(raw.trim(), "UTF-8").replace("+", "%20")

    fun findCategoryById(id: Int?): LinuxDoCategoryMeta? {
        if (id == null) return null
        categories.firstOrNull { it.id == id }?.let { return it }
        subCategoriesByParentId.values.forEach { subs ->
            subs.firstOrNull { it.id == id }?.let { return it }
        }
        return null
    }

    fun resolveParentCategoryId(categoryId: Int?): Int? {
        if (categoryId == null) return null
        val cat = findCategoryById(categoryId) ?: return categoryId
        return cat.parentId ?: cat.id
    }

    fun getSubCategoriesForParent(parentId: Int): List<LinuxDoCategoryMeta> {
        return subCategoriesByParentId[parentId].orEmpty().filter { it.id > 0 }
    }

    fun getPostableSubCategoriesForParent(parentId: Int): List<LinuxDoCategoryMeta> {
        return subCategoriesByParentId[parentId].orEmpty().filter { it.isVerifiedFromServer && it.id > 0 }
    }

    @Volatile
    var canCreateTag: Boolean = false
        internal set

    private val categoryLookup = java.util.concurrent.ConcurrentHashMap<Int, Pair<String, String>>().apply {
        defaultCategories.forEach { put(it.id, it.name to it.colorHex) }
        defaultSubCategories.filter { it.isVerifiedFromServer }.forEach { put(it.id, it.name to it.colorHex) }
        put(49, platformCopy("公告", "Thông báo") to "F1592A")
        put(123, platformCopy("悬赏", "Tiền thưởng") to "C4B512")
        put(30, platformCopy("活动", "Hoạt động") to "38571A")
        put(124, platformCopy("模板", "mẫu") to "04A407")
    }

    private val categoryIconLookup = java.util.concurrent.ConcurrentHashMap<String, String>().apply {
        (defaultCategories + defaultSubCategories).forEach { meta ->
            meta.icon?.let { put(meta.name, it) }
        }
        put(platformCopy("网盘资源", "Tài nguyên đĩa mạng"), "hard-drive")
        put(platformCopy("公告", "Thông báo"), "bullhorn")
        put(platformCopy("悬赏", "Tiền thưởng"), "award")
        put(platformCopy("活动", "Hoạt động"), "users")
        put(platformCopy("模板", "mẫu"), "clone")
    }

    private val categoryRestrictedLookup = java.util.concurrent.ConcurrentHashMap<String, Boolean>().apply {
        (defaultCategories + defaultSubCategories).forEach { meta ->
            put(meta.name, meta.readRestricted)
        }
    }

    fun resolveCategoryMeta(categoryId: Int): Pair<String, String> {
        return categoryLookup[categoryId] ?: (LinDoNetworkCopy.DEFAULT_DEV_CATEGORY.text to "32C3C3")
    }

    fun resolveCategoryIconName(categoryName: String): String? {
        val trimmed = categoryName.trim()
        categoryIconLookup[trimmed]?.let { return it }
        val normalizedComma = trimmed.replace(" · ", ", ")
        categoryIconLookup[normalizedComma]?.let { return it }
        val base = normalizedComma.substringBefore(",").trim()
        return categoryIconLookup[base]
    }

    fun isCategoryRestricted(categoryName: String): Boolean {
        val trimmed = categoryName.trim()
        if (trimmed.contains(", Lv", ignoreCase = true) ||
            trimmed.contains("· Lv", ignoreCase = true) ||
            Regex("\\bLv[1-4]\\b", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)
        ) {
            return true
        }
        val normalizedComma = trimmed.replace(" · ", ", ")
        categoryRestrictedLookup[trimmed]?.let { if (it) return true }
        categoryRestrictedLookup[normalizedComma]?.let { if (it) return true }
        val base = normalizedComma.substringBefore(",").trim()
        return categoryRestrictedLookup[base] == true ||
            base in setOf(platformCopy("跳蚤市场", "chợ trời"), platformCopy("深海幽域", "vương quốc biển sâu"), platformCopy("积分乐园", "Điểm thiên đường"), platformCopy("扬帆起航", "Ra khơi"), platformCopy("社区孵化", "Vườn ươm cộng đồng"))
    }

    internal fun mergeCategoriesFromSiteRoot(root: JsonObject) {
        (root["can_create_tag"] as? JsonPrimitive)?.booleanOrNull?.let {
            canCreateTag = it
        }
        val catArr = root["categories"] as? JsonArray ?: return
        val mergedById = LinkedHashMap<Int, LinuxDoCategoryMeta>()
        defaultCategories.forEach { mergedById[it.id] = it }

        val subById = LinkedHashMap<Int, LinuxDoCategoryMeta>()
        defaultSubCategories.forEach { subById[it.id] = it }

        val rawById = LinkedHashMap<Int, JsonObject>()
        catArr.forEach { elem ->
            val cObj = elem as? JsonObject ?: return@forEach
            val id = cObj["id"]?.jsonPrimitive?.intOrNull ?: return@forEach
            rawById[id] = cObj
        }

        fun relocateUnverifiedIfPresent(collidingId: Int) {
            val displaced = subById[collidingId]
            if (displaced != null && !displaced.isVerifiedFromServer) {
                subById.remove(collidingId)
            }
        }

        data class PendingSubEntry(
            val id: Int,
            val cObj: JsonObject,
            val preferredName: String,
            val slug: String,
            val rawParentId: Int?,
            val detectedLv: Int?,
            val basePrefix: String
        )
        val pendingSubs = mutableListOf<PendingSubEntry>()

        // Pass 1: 处理所有一级主版块，确保子版块推断时能引用最新真实主版块名称与 slug，且绝不发生 ID 碰撞
        for ((id, cObj) in rawById) {
            val name = cObj["name"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val slug = cObj["slug"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: "cat-$id"
            val rawParentId = cObj["parent_category_id"]?.jsonPrimitive?.intOrNull
            val existingTop = mergedById[id]
            val preferredName = if (existingTop != null && existingTop.name.any { it.code > 127 } && name.all { it.code < 128 }) {
                existingTop.name
            } else {
                name
            }
            val lvMatch = Regex("Lv\\s*([1-4])", RegexOption.IGNORE_CASE).find(preferredName)
            val detectedLv = lvMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
            val basePrefix = preferredName.substringBefore(",").trim()

            val isSubCandidate = rawParentId != null ||
                preferredName.startsWith(platformCopy("网盘资源", "Tài nguyên đĩa mạng")) ||
                (detectedLv != null && basePrefix != preferredName)

            if (isSubCandidate) {
                pendingSubs += PendingSubEntry(id, cObj, preferredName, slug, rawParentId, detectedLv, basePrefix)
                continue
            }

            relocateUnverifiedIfPresent(id)
            val color = cObj["color"]?.jsonPrimitive?.contentOrNull?.trim()?.removePrefix("#")?.takeIf { it.isNotEmpty() }
                ?: existingTop?.colorHex ?: "32C3C3"
            val icon = cObj["icon"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                ?: existingTop?.icon
            val readRestricted = cObj["read_restricted"]?.jsonPrimitive?.booleanOrNull
                ?: existingTop?.readRestricted ?: false
            val desc = cObj["description_text"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                ?: cObj["description_excerpt"]?.jsonPrimitive?.contentOrNull?.let { decodeDiscourseHtmlSnippet(it) }?.takeIf { it.isNotEmpty() }
                ?: existingTop?.description ?: preferredName

            categoryLookup[id] = preferredName to color
            if (icon != null) categoryIconLookup[preferredName] = icon
            categoryRestrictedLookup[preferredName] = readRestricted

            mergedById[id] = LinuxDoCategoryMeta(
                id = id,
                name = preferredName,
                slug = slug,
                colorHex = color,
                description = desc.take(28),
                icon = icon,
                readRestricted = readRestricted,
                isVerifiedFromServer = true,
                hasServerParent = false
            )
        }

        // Pass 2: 处理二级与三级子版块（如 `资源荟萃 -> 网盘资源 -> 网盘资源, Lv1` 自动归拢至顶层主版块）
        for (sub in pendingSubs) {
            val id = sub.id
            val cObj = sub.cObj
            var rootParentId = when {
                sub.rawParentId != null -> sub.rawParentId
                sub.preferredName.startsWith(platformCopy("网盘资源", "Tài nguyên đĩa mạng")) -> 14
                sub.detectedLv != null -> mergedById.values.firstOrNull { it.name == sub.basePrefix }?.id
                else -> null
            }
            // 若父分类本身也是子分类（如三级 `网盘资源, Lv1` 的 rawParentId=94），沿树向上追溯到一级主版块
            var guard = 0
            while (rootParentId != null && !mergedById.containsKey(rootParentId) && guard++ < 5) {
                val parentRaw = rawById[rootParentId]
                val upperId = parentRaw?.get("parent_category_id")?.jsonPrimitive?.intOrNull
                if (upperId != null && upperId != rootParentId) {
                    rootParentId = upperId
                } else if (sub.preferredName.startsWith(platformCopy("网盘资源", "Tài nguyên đĩa mạng"))) {
                    rootParentId = 14
                    break
                } else {
                    break
                }
            }

            if (rootParentId == null || rootParentId == id) {
                relocateUnverifiedIfPresent(id)
                val existingTop = mergedById[id]
                val color = cObj["color"]?.jsonPrimitive?.contentOrNull?.trim()?.removePrefix("#")?.takeIf { it.isNotEmpty() }
                    ?: existingTop?.colorHex ?: "32C3C3"
                val icon = cObj["icon"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: existingTop?.icon
                val readRestricted = cObj["read_restricted"]?.jsonPrimitive?.booleanOrNull
                    ?: if (sub.detectedLv != null) true else (existingTop?.readRestricted ?: false)
                val desc = cObj["description_text"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                    ?: cObj["description_excerpt"]?.jsonPrimitive?.contentOrNull?.let { decodeDiscourseHtmlSnippet(it) }?.takeIf { it.isNotEmpty() }
                    ?: existingTop?.description ?: sub.preferredName
                categoryLookup[id] = sub.preferredName to color
                if (icon != null) categoryIconLookup[sub.preferredName] = icon
                categoryRestrictedLookup[sub.preferredName] = readRestricted
                mergedById[id] = LinuxDoCategoryMeta(
                    id = id,
                    name = sub.preferredName,
                    slug = sub.slug,
                    colorHex = color,
                    description = desc.take(28),
                    icon = icon,
                    readRestricted = readRestricted,
                    isVerifiedFromServer = true,
                    hasServerParent = false
                )
                continue
            }

            val parentMeta = mergedById[rootParentId]
            val directParentObj = sub.rawParentId?.let { rawById[it] }
            val existingSub = subById[id]?.takeIf { it.isVerifiedFromServer }
            val rawColor = cObj["color"]?.jsonPrimitive?.contentOrNull?.trim()?.removePrefix("#")?.takeIf { it.isNotEmpty() }
            val parentColor = directParentObj?.get("color")?.jsonPrimitive?.contentOrNull?.trim()?.removePrefix("#")?.takeIf { it.isNotEmpty() }
                ?: parentMeta?.colorHex
            val color = when {
                rawColor != null && !(parentColor != null && rawColor.equals("0088CC", ignoreCase = true)) -> rawColor
                parentColor != null -> parentColor
                else -> existingSub?.colorHex ?: "32C3C3"
            }
            val icon = cObj["icon"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                ?: (if (sub.preferredName.startsWith(platformCopy("网盘资源", "Tài nguyên đĩa mạng"))) "hard-drive" else null)
                ?: directParentObj?.get("icon")?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                ?: parentMeta?.icon
                ?: existingSub?.icon
            val readRestricted = cObj["read_restricted"]?.jsonPrimitive?.booleanOrNull
                ?: if (sub.detectedLv != null) true else (existingSub?.readRestricted ?: false)
            val desc = cObj["description_text"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                ?: cObj["description_excerpt"]?.jsonPrimitive?.contentOrNull?.let { decodeDiscourseHtmlSnippet(it) }?.takeIf { it.isNotEmpty() }
                ?: existingSub?.description ?: sub.preferredName

            categoryLookup[id] = sub.preferredName to color
            if (icon != null) categoryIconLookup[sub.preferredName] = icon
            categoryRestrictedLookup[sub.preferredName] = readRestricted

            val computedSubLabel = when {
                sub.preferredName.startsWith(platformCopy("网盘资源", "Tài nguyên đĩa mạng")) && sub.detectedLv != null -> platformCopy("网盘 Lv${sub.detectedLv}", "Kho đám mây Lv${sub.detectedLv}")
                sub.preferredName.startsWith(platformCopy("网盘资源", "Tài nguyên đĩa mạng")) -> platformCopy("网盘", "Kho đám mây")
                sub.detectedLv != null -> "Lv${sub.detectedLv}"
                else -> sub.preferredName.substringAfter(",", sub.preferredName).trim()
            }

            // 仅当服务端真实配置了 parent_category_id 且直接父级是一级主版块时，才允许拼接两段式 `c/{parentSlug}/{slug}/{id}.json`
            val directParentIsTopLevel = sub.rawParentId != null &&
                rawById[sub.rawParentId]?.get("parent_category_id")?.jsonPrimitive?.intOrNull == null
            val serverParentSlug = if (directParentIsTopLevel) {
                directParentObj?.get("slug")?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                    ?: parentMeta?.slug
            } else {
                null
            }

            // 移除同父级 + 同子标签的未验证默认占位项
            val duplicateDefaultKey = subById.entries.firstOrNull { (_, v) ->
                !v.isVerifiedFromServer && v.parentId == rootParentId && v.subLabel.equals(computedSubLabel, ignoreCase = true)
            }?.key
            if (duplicateDefaultKey != null) {
                subById.remove(duplicateDefaultKey)
            }
            // 若当前真实 ID 恰好与另一个子版块的未验证占位 ID 冲突，将该未验证占位迁移至安全负数 ID，避免误覆盖
            relocateUnverifiedIfPresent(id)
            mergedById.remove(id)

            subById[id] = LinuxDoCategoryMeta(
                id = id,
                name = sub.preferredName,
                slug = sub.slug,
                colorHex = color,
                description = desc.take(28),
                icon = icon,
                readRestricted = readRestricted,
                parentId = rootParentId,
                parentSlug = serverParentSlug,
                trustLevel = sub.detectedLv,
                subLabel = computedSubLabel,
                isVerifiedFromServer = true,
                hasServerParent = directParentIsTopLevel
            )
        }

        synchronized(categoryCatalogLock) {
            if (mergedById.isNotEmpty()) {
                categories = mergedById.values.toList()
            }
            if (subById.isNotEmpty()) {
                subCategoriesByParentId = subById.values
                    .groupBy { it.parentId ?: 0 }
                    .mapValues { (_, list) ->
                        list.sortedWith(compareBy({ it.trustLevel ?: 99 }, { it.name }))
                    }
            }
            syncedCategoriesSessionGen = UserApiKeyAuthManager.sessionGeneration
            syncedCategoriesTrustLevel = UserApiKeyAuthManager.currentUser?.trustLevel ?: -1
            runUiSafeStateWrite {
                categoryCatalogVersion++
            }
        }
    }

    private val sharedConnectionPool = okhttp3.ConnectionPool(8, 2, TimeUnit.MINUTES)
    private val longReadConnectionPool = okhttp3.ConnectionPool(4, 2, TimeUnit.MINUTES)
    private val imageConnectionPool = okhttp3.ConnectionPool(16, 2, TimeUnit.MINUTES)
    private val uploadConnectionPool = okhttp3.ConnectionPool(4, 2, TimeUnit.MINUTES)

    fun evictHttpConnectionPools() {
        runCatching { sharedConnectionPool.evictAll() }
        runCatching { longReadConnectionPool.evictAll() }
        runCatching { imageConnectionPool.evictAll() }
        runCatching { uploadConnectionPool.evictAll() }
    }

    private val otpExchangeClient: HttpClient by lazy { createOtpExchangeClient() }

    private val sharedClient: HttpClient by lazy {
        HttpClient(OkHttp) {
            engine {
                config {
                    dns(SmartDohDns)
                    connectionPool(sharedConnectionPool)
                    connectTimeout(6, TimeUnit.SECONDS)
                    readTimeout(15, TimeUnit.SECONDS)
                    retryOnConnectionFailure(true)
                }
            }
        }
    }

    private val longReadClient: HttpClient by lazy {
        HttpClient(OkHttp) {
            engine {
                config {
                    dns(SmartDohDns)
                    connectionPool(longReadConnectionPool)
                    connectTimeout(10, TimeUnit.SECONDS)
                    readTimeout(35, TimeUnit.SECONDS)
                    retryOnConnectionFailure(true)
                }
            }
        }
    }

    internal val uploadHttpClient: HttpClient by lazy {
        HttpClient(OkHttp) {
            engine {
                config {
                    dns(SmartDohDns)
                    connectionPool(uploadConnectionPool)
                    connectTimeout(15, TimeUnit.SECONDS)
                    writeTimeout(90, TimeUnit.SECONDS)
                    readTimeout(90, TimeUnit.SECONDS)
                    callTimeout(120, TimeUnit.SECONDS)
                    retryOnConnectionFailure(false)
                }
            }
        }
    }

    internal const val MAX_IMAGE_CACHE_ENTRIES = 256
    internal const val MAX_IMAGE_CACHE_SINGLE_BYTES = 512 * 1024
    internal const val MAX_IMAGE_CACHE_TOTAL_BYTES = 24L * 1024L * 1024L

    internal val imageByteCache = LinkedHashMap<String, UserApiKeyAuthManager.BinaryHttpPayload>(128, 0.75f, true)
    internal var imageByteCacheTotalBytes: Long = 0L
    internal val inFlightBinaryFetches = java.util.concurrent.ConcurrentHashMap<String, Deferred<UserApiKeyAuthManager.BinaryHttpPayload?>>()
    private val binaryFetchJob = SupervisorJob()
    internal val binaryFetchScope = CoroutineScope(binaryFetchJob + Dispatchers.IO)
    private val authVerifyScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile
    private var activeAuthVerifyJob: kotlinx.coroutines.Job? = null
    private var authVerificationWake: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    internal const val SHORT_SNAPSHOT_NS = 8_000_000_000L
    internal class AuthCheck(val key: String, val at: Long = System.nanoTime()) {
        val revision = sessionReseedGuard.revision
        fun current() = revision == sessionReseedGuard.revision
        fun recentFor(other: String) = current() && key == other && System.nanoTime() - at in 0 until SHORT_SNAPSHOT_NS
    }
    private val lastAuthLaunch = java.util.concurrent.atomic.AtomicReference<AuthCheck?>(null)
    private val backgroundProfileMutex = Mutex()
    @Volatile private var lastBackgroundConfirmation: AuthCheck? = null
    @Volatile private var recentHomeProof: AuthCheck? = null

    private val passiveMiss = java.util.concurrent.atomic.AtomicReference<String?>(null)
    private val latestPrivateRead = java.util.concurrent.atomic.AtomicReference<AuthCheck?>(null)

    internal fun noteConfirmedLogin(explicit: Boolean = false) {
        if (explicit) {
            sessionReseedGuard.reset()
            activeAuthVerifyJob?.cancel()
            lastAuthLaunch.set(null)
            lastBackgroundConfirmation = null
            clearAuthFailureCooldown()
        }
        passiveMiss.set(null)
        recentHomeProof = AuthCheck(authCheckKey())
    }

    // Only parsed, account-only data can supersede an older negative probe.
    // Record dispatch time so a delayed response from before that probe cannot win.
    private fun notePrivateRead(read: AuthCheck): Boolean = synchronized(sessionReseedGuard) {
        if (!read.current() || hasAccountMismatch()) return false
        val generation = UserApiKeyAuthManager.sessionGeneration
        val token = CookieSentinel.resolveWinningCookies(targetHost = "linux.do")["_t"]?.value
        val currentKey = authCheckKey(token)
        val allowPassiveOrigin = passiveMiss.get() == read.key
        if (NetworkRecoveryPolicy.androidSigningIn || !UserApiKeyAuthManager.isAuthorized() ||
            !matchesCurrentOrRotatedAuthKey(
                read.key,
                generation,
                token,
                allowPassiveMissOrigin = allowPassiveOrigin
            )
        ) return false
        val rotatedFrom = if (read.key != currentKey) {
            CookieSentinel.peekSameSessionRotatedFromToken(generation, token)
        } else null
        val effectiveRead = if (read.key == currentKey) read else AuthCheck(currentKey, read.at)
        latestPrivateRead.updateAndGet { old ->
            if (old != null && old.key == currentKey && old.at > effectiveRead.at) old else effectiveRead
        }
        passiveMiss.set(null)
        // A delayed success from before an auth denial cannot lift its hold.
        authFailure.updateAndGet { if ((it?.key == read.key || it?.key == currentKey) && it.at <= read.at) null else it }
        uncertainSession.updateAndGet { if ((it?.key == read.key || it?.key == currentKey) && it.at <= read.at) null else it }
        if (token != null && authFailure.get()?.key != currentKey && uncertainSession.get()?.key != currentKey) {
            sessionReseedGuard.noteConfirmed(token, generation, rotatedFrom = rotatedFrom)
        }
        true
    }

    // Use a process-local digest rather than retaining cookie or API-key values in a cooldown.
    private fun authCheckKey(
        tokenOverride: String? = CookieSentinel.resolveWinningCookies(targetHost = "linux.do")["_t"]?.value
    ): String {
        val auth = UserApiKeyAuthManager
        val fields = listOf(auth.sessionGeneration.toString(), auth.currentUser?.username, tokenOverride, auth.getApiKey())
        val bytes = fields.joinToString("") { "${it?.length ?: -1}:$it" }.toByteArray(Charsets.UTF_8)
        return java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
    }

    private fun matchesCurrentOrRotatedAuthKey(
        dispatchKey: String,
        generation: Long = UserApiKeyAuthManager.sessionGeneration,
        currentToken: String? = CookieSentinel.resolveWinningCookies(targetHost = "linux.do")["_t"]?.value,
        forSessionProbe: Boolean = false,
        allowPassiveMissOrigin: Boolean = false
    ): Boolean {
        val currentKey = authCheckKey(currentToken)
        if (dispatchKey == currentKey) return true
        if (currentToken.isNullOrBlank() || currentToken == "demo_session_token") return false
        val currentAllowed = if (forSessionProbe) {
            sessionReseedGuard.canAcceptRotatedTokenForProbe(currentToken, generation, allowMismatch = true)
        } else {
            sessionReseedGuard.canRestore(currentToken, generation)
        }
        if (!currentAllowed) return false
        val rotatedFrom = CookieSentinel.peekSameSessionRotatedFromToken(generation, currentToken) ?: return false
        val originAllowed = if (forSessionProbe || allowPassiveMissOrigin) {
            sessionReseedGuard.canAcceptRotatedTokenForProbe(rotatedFrom, generation, allowMismatch = forSessionProbe)
        } else {
            sessionReseedGuard.canRestore(rotatedFrom, generation)
        }
        if (!originAllowed) return false
        return dispatchKey == authCheckKey(rotatedFrom)
    }

    // Bind to credentials as well as account generation. A re-login/rotation is a new identity.
    private val authFailure = java.util.concurrent.atomic.AtomicReference<AuthCheck?>(null)
    internal val uncertainSession = java.util.concurrent.atomic.AtomicReference<AuthCheck?>(null)
    internal fun AuthCheck.active() = System.nanoTime() - at in 0 until 30_000_000_000L && key == authCheckKey()

    internal fun requireBrowserWriteCredential(hasToken: Boolean, hasApiKeyHeader: Boolean) {
        requireConfirmedWriteSession()
        if (!hasToken && !hasApiKeyHeader && UserApiKeyAuthManager.currentUser != null) {
            LinDoDiagnosticLogger.warn(DiagnosticCategory.AUTH, "WriteSession",
                "local=true sent=false reason=browser_session_missing hasT=false hasApiKeyHeader=false")
            throw ApiMutationException(platformCopy("浏览器登录状态已丢失，本次操作未发送。请重新登录后重试", "Trạng thái đăng nhập trình duyệt đã mất, thao tác này chưa được gửi. Hãy đăng nhập lại rồi thử lại"))
        }
    }

    internal fun requireConfirmedWriteSession() {
        if (hasAccountMismatch()) {
            throw ApiMutationException(platformCopy("当前登录账号与本地账号不一致，本次操作未发送。请在账号管理中重新登录", "Tài khoản đăng nhập hiện tại không khớp với tài khoản trên máy, thao tác này chưa được gửi. Hãy đăng nhập lại trong quản lý tài khoản"))
        }
        if (isBrowserSessionPending()) {
            scheduleAuthVerificationIfNeeded()
            throw ApiMutationException(platformCopy("正在核实登录状态，本次操作未发送，请稍后重试", "Đang xác minh trạng thái đăng nhập, thao tác này chưa được gửi, vui lòng thử lại sau"))
        }
        if (NetworkRecoveryPolicy.enabled && uncertainSession.get()?.active() == true) {
            throw ApiMutationException(platformCopy("登录状态暂时无法确认，本次操作未发送。请检查登录状态后重试", "Tạm thời chưa xác nhận được trạng thái đăng nhập, thao tác này chưa được gửi. Hãy kiểm tra trạng thái đăng nhập rồi thử lại"))
        }
    }
    private val inFlightForegroundApiCount = java.util.concurrent.atomic.AtomicInteger(0)
    internal val lastForegroundRequestFinishedAtMs = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile
    internal var postForegroundBgGateMs: Long = 3_000L
    @Volatile
    internal var readingTimingsMinSpacingMs: Long = 15_000L
    @Volatile
    internal var postVerifyBackgroundQuietWindowMs: Long = 20_000L
    private val postVerifyBackgroundQuietUntilMs = java.util.concurrent.atomic.AtomicLong(0L)

    internal fun sinceLastForegroundApiFinishedMs(nowMs: Long = System.currentTimeMillis()): Long {
        val last = lastForegroundRequestFinishedAtMs.get()
        return if (last > 0L) (nowMs - last).coerceAtLeast(0L) else Long.MAX_VALUE
    }

    internal fun armPostVerifyBackgroundQuietWindow(nowMs: Long = System.currentTimeMillis()) {
        val quietMs = postVerifyBackgroundQuietWindowMs.coerceAtLeast(0L)
        if (quietMs <= 0L) return
        postVerifyBackgroundQuietUntilMs.updateAndGet { prev -> maxOf(prev, nowMs + quietMs) }
    }

    internal fun isPostVerifyBackgroundQuietActive(nowMs: Long = System.currentTimeMillis()): Boolean =
        nowMs < postVerifyBackgroundQuietUntilMs.get()

    internal fun isPassiveBackgroundPollUrl(method: String, url: String): Boolean =
        do_.linux.lindo.core.NativeLindoCoreBridge.callSyncBool(
            "ug_is_passive_background_poll_url",
            buildJsonObject {
                put("method", method)
                put("url", url)
            }
        )

    internal fun isInteractiveSearchTarget(method: String, url: String): Boolean =
        do_.linux.lindo.core.NativeLindoCoreBridge.callSyncBool(
            "ug_is_interactive_search_target",
            buildJsonObject {
                put("method", method)
                put("url", url)
            }
        )

    // Jobs waiting for the foreground quiet period can wake in the same frame.
    // Space optional background reads and Android reading reports before acquiring a permit.
    private val homeReadMutex = Mutex()
    private var lastHomeReadGeneration = -1L
    private var lastHomeReadNs = 0L
    private const val HOME_READ_SPACING_MS = 350L
    private suspend fun spaceHomeRead(url: String, generation: Long) {
        val path = url.removePrefix("https://linux.do").substringBefore('?')
        if (path != "/notifications.json" && path != "/chat/api/me/channels" && path != "/site.json" && path != "/drafts.json" &&
            !path.startsWith("/posts/by_number/") && path != "/topics/timings" &&
            !(path.startsWith("/u/") && path.endsWith("/card.json"))) return
        homeReadMutex.withLock {
            if (generation != UserApiKeyAuthManager.sessionGeneration) return
            if (generation == lastHomeReadGeneration) {
                val elapsedMs = (System.nanoTime() - lastHomeReadNs) / 1_000_000L
                if (elapsedMs < HOME_READ_SPACING_MS) kotlinx.coroutines.delay(HOME_READ_SPACING_MS - elapsedMs)
            }
            lastHomeReadGeneration = generation
            lastHomeReadNs = System.nanoTime()
        }
    }

    internal fun isAuthFailureCooldownActive(): Boolean =
        authFailure.get()?.active() == true

    private fun clearAuthFailureCooldown() {
        authFailure.set(null)
        uncertainSession.set(null)
    }

    internal fun hasAccountMismatch() = sessionReseedGuard.hasMismatch(UserApiKeyAuthManager.sessionGeneration)

    internal fun isBrowserSessionPending(): Boolean {
        if (hasAccountMismatch()) return true
        if (!NetworkRecoveryPolicy.androidEnabled || !sessionReseedGuard.checking.value) return false
        val token = CookieSentinel.resolveWinningCookies()["_t"]?.value ?: return false
        return !sessionReseedGuard.canRestore(token, UserApiKeyAuthManager.sessionGeneration)
    }

    // Only observations of the current browser credential may quarantine a snapshot.
    // A delayed response for the previous token or account must never block the new one.
    internal fun noteBrowserSessionLoss(token: String?, generation: Long, sessionDenied: Boolean): Boolean = synchronized(sessionReseedGuard) {
        if (token.isNullOrBlank() || token == "demo_session_token" ||
            generation != UserApiKeyAuthManager.sessionGeneration || SavedAccounts.busy ||
            NetworkRecoveryPolicy.androidSigningIn || CookieSentinel.resolveWinningCookies()["_t"]?.value != token
        ) return false
        passiveMiss.set(null)
        sessionReseedGuard.noteSuspect(token, generation, sessionDenied)
        return true
    }

    // An isolated home miss may still be superseded by a successful private read.
    // A browser cookie loss or a real private denial suspends those reads as well.
    private fun holdPrivateReads() = isBrowserSessionPending() && passiveMiss.get() != authCheckKey()

    internal fun resumePendingSessionCheck(afterVerification: Boolean = false) {
        if (isBrowserSessionPending()) scheduleAuthVerificationIfNeeded(afterVerification = afterVerification)
    }

    internal var rustBridgeOwnsSessionExpiryOverrideForTest: Boolean? = null

    /**
     * Returns `true` when Rust `BridgeEngine` is active AND owns cookie-session expiry confirmation
     * (`confirm_passive_expiry` -> `expire_confirmed_session` -> `lindo://state-updated`).
     * Pure `User-Api-Key` sessions (`!hasValidWebSessionCookie()`) intentionally bypass Rust's
     * cookie-based `observe_guest_session` and continue using Kotlin's `/session/current.json` check.
     */
    internal fun rustBridgeOwnsSessionExpiry(): Boolean {
        if (!UserApiKeyAuthManager.hasValidWebSessionCookie()) return false
        rustBridgeOwnsSessionExpiryOverrideForTest?.let { return it }
        return UserApiKeyAuthManager.webViewHttpExecutor != null &&
            do_.linux.lindo.core.NativeLindoCoreBridge.isAsyncCoreStarted() &&
            do_.linux.lindo.core.NativeLindoCoreBridge.isWebViewHostRegistered()
    }

    @Synchronized
    internal fun scheduleAuthVerificationIfNeeded(passive: Boolean = false, afterVerification: Boolean = false) {
        if (rustBridgeOwnsSessionExpiry()) return
        if (!UserApiKeyAuthManager.isAuthorized() || NetworkRecoveryPolicy.androidSigningIn ||
            (NetworkRecoveryPolicy.enabled && NetworkRecoveryPolicy.verifying)) return
        val expectedGen = UserApiKeyAuthManager.sessionGeneration
        val key = authCheckKey()
        val pending = isBrowserSessionPending()
        if (!pending && uncertainSession.get()?.active() == true) return
        val prev = lastAuthLaunch.get()
        val lastCheck = lastBackgroundConfirmation
        if (prev?.key == key && activeAuthVerifyJob?.isActive == true) {
            if (afterVerification) authVerificationWake?.complete(Unit)
            return
        }
        if (!pending && (prev?.recentFor(key) == true || lastCheck?.recentFor(key) == true)) return
        if (!lastAuthLaunch.compareAndSet(prev, AuthCheck(key))) return
        synchronized(sessionReseedGuard) { authFailure.set(AuthCheck(key)) }
        val wake = if (pending) kotlinx.coroutines.CompletableDeferred<Unit>() else null
        authVerificationWake = wake
        activeAuthVerifyJob?.cancel()
        activeAuthVerifyJob = authVerifyScope.launch(DetachedSessionGenerationContext(expectedGen)) {
            // A new cookie loss inside the debounce window must eventually be checked.
            // A completed verification may resume a blocked check, never bypass Retry-After.
            if (wake != null) {
                if (!afterVerification) {
                    val nowNs = System.nanoTime()
                    // Home probes run directly, outside lastAuthLaunch. An unread poll that
                    // follows a home miss must share its quiet period before taking the mutex.
                    fun remaining(check: AuthCheck?) = if (check?.key == key)
                        (SHORT_SNAPSHOT_NS - (nowNs - check.at)) / 1_000_000 else 0L
                    val debounce = maxOf(remaining(prev), if (passive) remaining(lastCheck) else 0L)
                    val hold = uncertainSession.get()
                    val uncertain = if (hold?.key == key) 30_000L - (nowNs - hold.at) / 1_000_000 else 0L
                    val wait = maxOf(debounce, uncertain, getBackgroundChallengeRemainingMs())
                    if (wait > 0) withTimeoutOrNull(wait) { wake.await() }
                }
                val now = System.currentTimeMillis()
                kotlinx.coroutines.delay(maxOf(backgroundReadWaitUntilMs.get() - now, getServerWaitRemainingMs(now)))
                if (!isBrowserSessionPending()) return@launch
            }
            if (UserApiKeyAuthManager.sessionGeneration != expectedGen || key != authCheckKey()) return@launch
            runCatching { checkBackgroundSession(includeProfile = false, authFailure = true, passive = passive && !pending) }
        }
    }

    internal val echProxySelector: java.net.ProxySelector = object : java.net.ProxySelector() {
        override fun select(uri: java.net.URI?): List<java.net.Proxy> {
            val snap = EchRoutingPolicy.snapshot
            val host = uri?.host
            val isHttps443 = uri?.scheme.equals("https", ignoreCase = true) &&
                (uri?.port == -1 || uri?.port == 443)
            val gatewayPort = EchRoutingPolicy.activeOkHttpGatewayPort(snap)
            if (isHttps443 && gatewayPort > 0 && EchRoutingPolicy.shouldMitmHost(host)) {
                return listOf(
                    java.net.Proxy(
                        java.net.Proxy.Type.HTTP,
                        java.net.InetSocketAddress("127.0.0.1", gatewayPort)
                    )
                )
            }
            val sysProxies = runCatching {
                if (uri != null) java.net.ProxySelector.getDefault()?.select(uri) else null
            }.getOrNull()
            return if (sysProxies.isNullOrEmpty()) listOf(java.net.Proxy.NO_PROXY) else sysProxies
        }

        override fun connectFailed(
            uri: java.net.URI?,
            sa: java.net.SocketAddress?,
            ioe: java.io.IOException?
        ) {
            runCatching { java.net.ProxySelector.getDefault()?.connectFailed(uri, sa, ioe) }
        }
    }

    fun applyLinDoEchAndDoh(builder: okhttp3.OkHttpClient.Builder): okhttp3.OkHttpClient.Builder {
        builder.dns(SmartDohDns)
        builder.proxySelector(echProxySelector)
        val tm = echFallbackTrustManager
        if (tm != null) {
            val sslCtx = javax.net.ssl.SSLContext.getInstance("TLS").apply {
                init(null, arrayOf<javax.net.ssl.TrustManager>(tm), null)
            }
            builder.sslSocketFactory(sslCtx.socketFactory, tm)
        }
        return builder
    }

    val imageHttpClient: HttpClient by lazy {
        HttpClient(OkHttp) {
            engine {
                config {
                    applyLinDoEchAndDoh(this)
                    connectionPool(imageConnectionPool)
                    retryOnConnectionFailure(true)
                    dispatcher(
                        okhttp3.Dispatcher().apply {
                            maxRequests = 18
                            maxRequestsPerHost = 6
                        }
                    )
                    connectTimeout(8, TimeUnit.SECONDS)
                    readTimeout(12, TimeUnit.SECONDS)
                    addInterceptor { chain ->
                        val orig = chain.request()
                        val rawUrl = orig.url.toString()
                        val strippedUrl = rawUrl
                            .replace(Regex("([?&])_r=\\d+(&?)")) { match ->
                                val prefix = match.groupValues[1]
                                val suffix = match.groupValues[2]
                                when {
                                    prefix == "?" && suffix == "&" -> "?"
                                    prefix == "&" && suffix == "&" -> "&"
                                    else -> ""
                                }
                            }
                            .trimEnd('?', '&')
                        val isManualRetry = rawUrl != strippedUrl
                        // 将遗留落入主站域名的静态头像与标准表情请求统一分流至官方静态边缘 CDN (`cdn.ldstatic.com` / `avatars.discourse-cdn.com`)，
                        // 既免除 WebView Base64 桥接开销，又大幅降低主站高并发子资源触发 Cloudflare WAF 速率挑战的概率；GIF 动图保持原主站路径走同源桥接
                        val isGifAvatar = strippedUrl.substringBefore('?').endsWith(".gif", ignoreCase = true)
                        var cleanUrl = when {
                            strippedUrl.startsWith("https://linux.do/images/emoji/") ->
                                strippedUrl.replaceFirst("https://linux.do", do_.linux.lindo.core.site.LinuxDoSiteRules.CDN_BASE_URL)
                            strippedUrl.startsWith("http://linux.do/images/emoji/") ->
                                strippedUrl.replaceFirst("http://linux.do", do_.linux.lindo.core.site.LinuxDoSiteRules.CDN_BASE_URL)
                            !isGifAvatar && (
                                strippedUrl.startsWith("https://linux.do/user_avatar/linux.do/") ||
                                    strippedUrl.startsWith("http://linux.do/user_avatar/linux.do/") ||
                                    strippedUrl.startsWith("https://linux.do/letter_avatar_proxy/") ||
                                    strippedUrl.startsWith("http://linux.do/letter_avatar_proxy/")
                                ) ->
                                do_.linux.lindo.core.site.LinuxDoSiteRules.resolveStaticAvatarUrl(strippedUrl, 144)
                            else -> strippedUrl
                        }
                        var host = runCatching { java.net.URI(cleanUrl).host?.lowercase() }
                            .getOrNull()
                            ?.takeIf { it.isNotBlank() }
                            ?: orig.url.host.lowercase()

                        if (host == "linux.do" || host.endsWith(".linux.do")) {
                            getCachedImagePayload(cleanUrl)?.let { cached ->
                                val mediaType = cached.contentType.ifBlank { "image/png" }.toMediaTypeOrNull()
                                return@addInterceptor okhttp3.Response.Builder()
                                    .request(orig)
                                    .protocol(okhttp3.Protocol.HTTP_2)
                                    .code(200)
                                    .message("OK")
                                    .header("Content-Type", cached.contentType.ifBlank { "image/png" })
                                    .header("Cache-Control", "public, max-age=604800, immutable")
                                    .body(cached.bytes.toResponseBody(mediaType))
                                    .build()
                            }
                            // Discourse `/uploads/short-url/<token>` 302-redirects to cross-origin edge S3/CDN (`*.ldstatic.com`),
                            // which aborts Chromium `fetch()` inside `webViewBinaryFetcher` due to missing CORS headers.
                            // Resolve via official `POST /uploads/lookup-urls` first so CDN URLs flow natively through OkHttp.
                            val shortKey = normalizeShortUploadKey(cleanUrl)
                            if (shortKey != null && UserApiKeyAuthManager.webViewHttpExecutor != null) {
                                val resolvedShort = kotlinx.coroutines.runBlocking {
                                    resolveUploadShortUrlSingleFlight(shortKey, bypassCache = isManualRetry)
                                }
                                if (!resolvedShort.isNullOrBlank() && !resolvedShort.contains("/uploads/short-url/", ignoreCase = true)) {
                                    cleanUrl = resolvedShort
                                    host = runCatching { java.net.URI(cleanUrl).host?.lowercase() }
                                        .getOrNull()
                                        ?.takeIf { it.isNotBlank() }
                                        ?: host
                                }
                            }
                        }

                        if (host == "linux.do" || host.endsWith(".linux.do")) {
                            val binaryFetcher = UserApiKeyAuthManager.webViewBinaryFetcher
                            if (binaryFetcher != null) {
                                val payload = kotlinx.coroutines.runBlocking {
                                    fetchLinuxDoBinarySingleFlight(cleanUrl, binaryFetcher)
                                }
                                if (payload != null && payload.status in 200..299 && payload.bytes.isNotEmpty()) {
                                    val mediaType = payload.contentType.ifBlank { "image/png" }.toMediaTypeOrNull()
                                    return@addInterceptor okhttp3.Response.Builder()
                                        .request(orig)
                                        .protocol(okhttp3.Protocol.HTTP_2)
                                        .code(payload.status)
                                        .message("OK")
                                        .header("Content-Type", payload.contentType.ifBlank { "image/png" })
                                        .header("Cache-Control", "public, max-age=604800, immutable")
                                        .body(payload.bytes.toResponseBody(mediaType))
                                        .build()
                                }
                                // 100% 单栈指纹隔离：在已挂载 Chromium WebView 的平台上，任何 linux.do 主站及子域请求严禁回落至 Java TLS 指纹的 OkHttp，
                                // 彻底杜绝「同一出口 IP 同时出现 BoringSSL 与 Java TLS + Chrome UA」触发 Cloudflare 站点验证！
                                val failCode = payload?.status?.takeIf { it >= 400 } ?: 504
                                val emptyType = "text/plain".toMediaTypeOrNull()
                                return@addInterceptor okhttp3.Response.Builder()
                                    .request(orig)
                                    .protocol(okhttp3.Protocol.HTTP_2)
                                    .code(failCode)
                                    .message("Image bridge fetch failed")
                                    .apply { if (payload == null) header(MEDIA_DISCONNECTED, "1") }
                                    .body(ByteArray(0).toResponseBody(emptyType))
                                    .build()
                            }
                            if (UserApiKeyAuthManager.requireBrowserTransportOnly) {
                                val emptyType = "text/plain".toMediaTypeOrNull()
                                return@addInterceptor okhttp3.Response.Builder()
                                    .request(orig)
                                    .protocol(okhttp3.Protocol.HTTP_2)
                                    .code(503)
                                    .message("Browser image bridge unavailable")
                                    .header(MEDIA_DISCONNECTED, "1")
                                    .body(ByteArray(0).toResponseBody(emptyType))
                                    .build()
                            }
                        }

                        val isLinuxDoHost = host == "linux.do" || host.endsWith(".linux.do")
                        val isLdStaticHost = host == "ldstatic.com" || host.endsWith(".ldstatic.com")
                        val builder = orig.newBuilder().url(cleanUrl)
                        UserApiKeyAuthManager.customUserAgent?.takeIf { it.isNotBlank() }?.let { rawUa ->
                            val safeUa = if (isLinuxDoHost) {
                                rawUa
                            } else {
                                rawUa.replace("; wv)", ")").replace(" wv)", ")")
                            }
                            builder.header("User-Agent", safeUa)
                            ClientHints.fromUserAgent(
                                safeUa,
                                productBrandOverride = if (isLinuxDoHost || isLdStaticHost) {
                                    UserApiKeyAuthManager.androidWebViewClientHintsBrand
                                } else {
                                    null
                                }
                            ).forEach { (chKey, chVal) ->
                                builder.header(chKey, chVal)
                            }
                        }
                        if (isLinuxDoHost || isLdStaticHost) {
                            builder.header("Referer", "https://linux.do/")
                            builder.header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                            builder.header("Sec-Fetch-Dest", "image")
                            builder.header("Sec-Fetch-Mode", "no-cors")
                            builder.header("Sec-Fetch-Site", if (isLinuxDoHost) "same-origin" else "cross-site")
                        }
                        if (host == "linux.do" || host.endsWith(".linux.do")) {
                            val subPath = runCatching { java.net.URI(cleanUrl).rawPath }.getOrNull() ?: orig.url.encodedPath
                            val imgCookie = CookieSentinel.buildSubresourceCookieHeader(
                                urlPath = subPath,
                                targetHost = host
                            )
                            if (imgCookie.isNotEmpty()) {
                                builder.header("Cookie", imgCookie)
                            }
                            if (!CookieSentinel.isPublicAnonymousSubresourcePath(subPath) &&
                                !UserApiKeyAuthManager.hasValidWebSessionCookie()
                            ) {
                                UserApiKeyAuthManager.getApiKey()?.takeIf { it.isNotBlank() }?.let { key ->
                                    builder.header("User-Api-Key", key)
                                    builder.header("User-Api-Client-Id", UserApiKeyAuthManager.getClientId())
                                }
                            }
                        }
                        val mediaStartNs = System.nanoTime()
                        val echSnap = EchRoutingPolicy.snapshot
                        val mediaRoute = when {
                            echSnap.active -> "okhttp_ech"
                            echSnap.tlsBridgeOnly && echSnap.okhttpBridgePort > 0 -> "okhttp_tlsbridge"
                            else -> "okhttp_direct"
                        }
                        val resp = try {
                            chain.proceed(builder.build())
                        } catch (ioe: Throwable) {
                            LinDoDiagnosticLogger.recordMediaObservation(
                                statusCode = 0,
                                elapsedMs = (System.nanoTime() - mediaStartNs) / 1_000_000L,
                                route = mediaRoute
                            )
                            throw ioe
                        }
                        LinDoDiagnosticLogger.recordMediaObservation(
                            statusCode = resp.code,
                            elapsedMs = (System.nanoTime() - mediaStartNs) / 1_000_000L,
                            route = mediaRoute
                        )
                        if ((host == "linux.do" || host.endsWith(".linux.do")) && resp.isSuccessful) {
                            val ct = resp.header("Content-Type").orEmpty()
                            val bytes = resp.body?.bytes() ?: ByteArray(0)
                            if (bytes.isNotEmpty() && !ct.contains("text/html", ignoreCase = true)) {
                                putCachedImagePayload(cleanUrl, UserApiKeyAuthManager.BinaryHttpPayload(resp.code, ct, bytes))
                            }
                            val mediaType = ct.ifBlank { "image/png" }.toMediaTypeOrNull()
                            return@addInterceptor resp.newBuilder()
                                .header("Cache-Control", "public, max-age=604800, immutable")
                                .body(bytes.toResponseBody(mediaType))
                                .build()
                        }
                        resp
                    }
                }
            }
        }
    }

    @Volatile
    internal var cachedCsrfToken: String? = null

    fun getCachedCsrfToken(): String? = cachedCsrfToken?.takeIf { it.isNotBlank() }

    fun updateCsrfToken(token: String?) {
        val clean = token?.trim()?.takeIf { it.isNotBlank() }
        cachedCsrfToken = clean
        if (clean != null) {
            NetworkPolicyEngine.clearCsrfCooldown()
        }
    }

    private suspend fun fetchCsrfTokenViaSharedClient(forceRefresh: Boolean = false): String? {
        if (!forceRefresh) {
            cachedCsrfToken?.takeIf { it.isNotBlank() }?.let { return it }
            if (NetworkPolicyEngine.isCsrfInCooldown()) return null
        }
        return try {
            val cookieHeader = CookieSentinel.buildCookieHeader(targetHost = "linux.do")
            val csrfResp = sharedClient.get("https://linux.do/session/csrf.json") {
                header("Accept", "application/json")
                header("X-Requested-With", "XMLHttpRequest")
                UserApiKeyAuthManager.customUserAgent?.let { header("User-Agent", it) }
                if (cookieHeader.isNotEmpty()) header("Cookie", cookieHeader)
            }
            csrfResp.headers.getAll("Set-Cookie")?.forEach { setCookie ->
                ingestSetCookieHeader(setCookie, domain = "linux.do")
                UserApiKeyAuthManager.onSyncCookieToPlatform?.invoke(setCookie)
            }
            val body = csrfResp.bodyAsText()
            val token = runCatching {
                json.parseToJsonElement(body).jsonObject["csrf"]?.jsonPrimitive?.contentOrNull
            }.getOrNull()?.takeIf { it.isNotBlank() }
            if (token != null) {
                cachedCsrfToken = token
                NetworkPolicyEngine.clearCsrfCooldown()
            } else {
                NetworkPolicyEngine.noteCsrfRefreshFailed()
            }
            token
        } catch (_: Throwable) {
            NetworkPolicyEngine.noteCsrfRefreshFailed()
            null
        }
    }

    internal val serverWaitDeadline = MutableStateFlow(0L)
    internal val serverRateLimitUntilMs: StateFlow<Long> = serverWaitDeadline
    private val readHistoryWaitDeadline = MutableStateFlow(0L)
    internal val readHistoryRateLimitUntilMs: StateFlow<Long> = readHistoryWaitDeadline
    internal val rateLimitedUntilMs = java.util.concurrent.atomic.AtomicLong(0L)
    internal val rateLimitEpoch = java.util.concurrent.atomic.AtomicLong(0L)
    private val challengeBlockedUntilMs = java.util.concurrent.atomic.AtomicLong(0L)
    private val challenge429Streak = java.util.concurrent.atomic.AtomicInteger(0)
    private val foregroundPriorityUntilMs = java.util.concurrent.atomic.AtomicLong(0L)
    private val readRateLimitRecovery = ReadRateLimitRecovery(
        remainingMillis = { (rateLimitedUntilMs.get() - System.currentTimeMillis()).coerceAtLeast(0L) },
        interruptedResponse = {
            if (NetworkRecoveryPolicy.enabled && (isChallengeCooldownActive() || NetworkRecoveryPolicy.verifying))
                403 to platformCopy("${CF_MITIGATED_CHALLENGE_PREFIX}<html>需要完成站点验证</html>", "${CF_MITIGATED_CHALLENGE_PREFIX}<html>Yêu cầu xác minh trang web</html>")
            else null
        }
    )

    private val backgroundReadWaitUntilMs = java.util.concurrent.atomic.AtomicLong(0L)
    private val backgroundChallengeUntilMs = java.util.concurrent.atomic.AtomicLong(0L)

    internal fun isBackgroundReadWaiting(nowMs: Long): Boolean = nowMs < backgroundReadWaitUntilMs.get()

    internal val Headers.rateLimitReset: String?
        get() = this["X-RateLimit-Reset"]?.takeIf { it.isNotBlank() }
            ?: this["RateLimit-Reset"]?.takeIf { it.isNotBlank() }
            ?: this["X-Rate-Limit-Reset"]

    internal fun recordHttpRateLimit(headers: Headers, body: String, isRead: Boolean, isBackground: Boolean) {
        val challenge = headers["cf-mitigated"]?.contains("challenge", ignoreCase = true) == true
        val retry = NetworkPolicyEngine.effectiveRetryAfter(
            429, headers["Retry-After"].orEmpty(), headers.rateLimitReset.orEmpty()
        ).ifBlank { null }
        if (isBackground) recordBackgroundReadRateLimit(retry, if (challenge) null else body)
        if (!shouldRecordGlobalServerRateLimit(isRead, isBackground, challenge, body)) return
        if (challenge) noteChallengeRateLimitHit(retry) else recordServerRateLimit(retry, body)
    }

    private val timingBackoff = ReadingTimingBackoff()

    internal fun deferReadingTimings(source: String) {
        val ms = timingBackoff.record(UserApiKeyAuthManager.sessionGeneration, System.currentTimeMillis())
        LinDoDiagnosticLogger.info(DiagnosticCategory.NETWORK, "BackgroundPause",
            "operation=timings reason=$source remainingMs=$ms foregroundBlocked=false")
    }

    internal fun recordBackgroundReadRateLimit(retryAfter: String?, body: String?) {
        val now = System.currentTimeMillis()
        // Even if a non-challenge 429 omits Retry-After / wait_seconds, arm a short 4s background
        // backoff so queued background reads do not immediately stampede into another 429.
        val wait = NetworkPolicyEngine.serverRetryAfterMillis(retryAfter, bodyText = body, nowMs = now)
            ?: 4_000L
        backgroundReadWaitUntilMs.updateAndGet { maxOf(it, now + wait) }
    }

    /**
     * 对齐桌面 `bg_challenge_until`：后台请求撞到 Cloudflare 挑战（403 / 429）时暂缓非关键后台轮询，
     * 首条写挑战 10s，其余 30s；任意前台健康 2xx（无未决写挑战）或验证通过后立即清零。
     */
    internal fun noteBackgroundChallengeCooldown(
        isWrite: Boolean,
        writeStreak: Int = 0,
        escalated: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val coolMs = if (isWrite && writeStreak == 1 && !escalated) 10_000L else 30_000L
        backgroundChallengeUntilMs.updateAndGet { maxOf(it, nowMs + coolMs) }
    }

    internal fun isActiveSessionInvalidationProbe(sessionCheck: String?): Boolean =
        sessionCheck == "auth-denial" || sessionCheck == "confirm" || sessionCheck == "fallback"

    // Called after waiting for WebView navigation/permits and again just before writes.
    // Read the same probe intent used by the repository without putting it on the wire.
    internal suspend fun backgroundBridgePause(method: String, url: String): Pair<Int, String>? =
        backgroundDispatchPause(method, url, kotlin.coroutines.coroutineContext[ActiveCallDeadlineContext]?.sessionCheck)

    internal fun backgroundDispatchPause(
        method: String,
        url: String,
        sessionCheck: String? = null
    ): Pair<Int, String>? {
        if (!NetworkRecoveryPolicy.enabled || !url.startsWith("https://linux.do/") ||
            NetworkPolicyEngine.isLogoutExemptFromSessionRecovery(method, url)) return null
        val now = System.currentTimeMillis()
        val isTopicTimingsPost = method == "POST" && url.substringBefore('?') == "https://linux.do/topics/timings"
        val reason = when {
            isTopicTimingsPost &&
                timingBackoff.remaining(UserApiKeyAuthManager.sessionGeneration, now) > 0L -> "timings_backoff"
            isBackgroundReadWaiting(now) -> "server_wait"
            isBackgroundChallengeCooldownActive(now) &&
                !isInteractiveSearchTarget(method, url) &&
                !isTopicTimingsPost -> "challenge"
            isPostVerifyBackgroundQuietActive(now) &&
                !isActiveSessionInvalidationProbe(sessionCheck) &&
                isPassiveBackgroundPollUrl(method, url) -> "post_verify_quiet"
            !url.startsWith("https://linux.do/session/") && url.substringBefore('?') != "https://linux.do/" &&
                (isAuthFailureCooldownActive() || uncertainSession.get()?.active() == true || holdPrivateReads()) &&
                (method !in setOf("GET", "HEAD") || isAuthOnlyReadUrl(url)) -> "session_check"
            else -> return null
        }
        LinDoDiagnosticLogger.info(DiagnosticCategory.NETWORK, "BackgroundPause",
            "local=true sent=false reason=$reason operation=$method ${LinDoDiagnosticLogger.normalizePathForTelemetry(url)}")
        return when (reason) {
            "challenge" -> 403 to "${CF_MITIGATED_CHALLENGE_PREFIX}cooldown"
            "server_wait", "post_verify_quiet", "timings_backoff" -> localRateLimitResponse()
            else -> localSessionCheck
        }
    }

    internal val localSessionCheck = 0 to "[BRIDGE_DIAG:session_check]"

    internal fun isBackgroundChallengeCooldownActive(nowMs: Long = System.currentTimeMillis()): Boolean =
        nowMs < backgroundChallengeUntilMs.get()

    internal fun clearBackgroundChallengeCooldown(force: Boolean = false) {
        if (force || !NetworkPolicyEngine.backgroundChallengeTracker.hasUnresolvedWriteChallenges()) {
            backgroundChallengeUntilMs.set(0L)
        }
    }

    internal fun currentRateLimitEpoch(): Long = rateLimitEpoch.get()

    internal fun shouldRecordGlobalServerRateLimit(
        isRead: Boolean,
        isBackground: Boolean,
        isChallengeMitigated: Boolean,
        body: String?
    ): Boolean {
        if (isBackground) return false
        val isJsonBody = body?.trimStart()?.startsWith("{") == true
        // Action-specific Discourse JSON 429s on writes (e.g. daily like/post/boost/PM cooldowns
        // with 1800s-86400s Retry-After) stay scoped to that write action and must NEVER poison
        // the global home-feed countdown banner or suppress verification escape hatches.
        val isActionOnlyWrite429 = !isRead && !isChallengeMitigated && isJsonBody
        return !isActionOnlyWrite429
    }

    /**
     * 仅当某次在最近一次 429 之后发出的前台只读请求实际拿回健康 2xx 时，立即清除已失效的全局
     * `serverWaitDeadline` 与 `rateLimitedUntilMs`（如验证通过后的探针/列表刷新或用户点击「立即重试」成功），
     * 防止旧的 1800s+ 限流倒计时横幅在列表已正常加载后仍长期滞留；
     * 若请求早于最新 429 发出（`dispatchedRateLimitEpoch != rateLimitEpoch.get()`），则严格保留新限流窗。
     */
    @Synchronized
    internal fun clearServerRateLimitOnHealthyRead(dispatchedRateLimitEpoch: Long) {
        clearBackgroundChallengeCooldown(force = false)
        if (rateLimitEpoch.get() != dispatchedRateLimitEpoch) return
        if (serverWaitDeadline.value <= 0L && rateLimitedUntilMs.get() <= 0L) return
        rateLimitEpoch.incrementAndGet()
        serverWaitDeadline.value = 0L
        rateLimitedUntilMs.set(0L)
        challenge429Streak.set(0)
        readRateLimitRecovery.reset()
    }

    @Synchronized
    internal fun noteRateLimitHit(cooldownMs: Long = if (NetworkRecoveryPolicy.enabled) 2_000L else 8_000L) {
        val now = System.currentTimeMillis()
        val until = now + cooldownMs.coerceIn(0L, Long.MAX_VALUE - now)
        if (until > now) {
            rateLimitEpoch.incrementAndGet()
        }
        rateLimitedUntilMs.updateAndGet { prev -> maxOf(prev, until) }
    }

    @Synchronized
    internal fun recordServerRateLimit(retryAfter: String?, body: String? = null, reset: String? = null) {
        val now = System.currentTimeMillis()
        val waitMs = NetworkPolicyEngine.serverRetryAfterMillis(retryAfter, reset, bodyText = body, nowMs = now)
        if (waitMs == null) {
            // Bare non-challenge 429 without Retry-After/wait_seconds: arm a short local cooldown
            // to stop 0ms retry storms without fabricating a long server countdown banner.
            noteRateLimitHit(4_000L)
            return
        }
        if (waitMs <= 0L) return
        val deadline = now + waitMs
        serverWaitDeadline.update { maxOf(it, deadline) }
        noteRateLimitHit(waitMs)
    }

    fun noteRetryAfter(value: String?) {
        if (!NetworkRecoveryPolicy.enabled) return
        recordServerRateLimit(value)
        noteRateLimitHit(NetworkRecoveryPolicy.retryAfterMillis(value))
    }

    /**
     * 两段式自适应 `HTTP 429 + cf-mitigated: challenge` 退让：
     * - 持有健康 `cf_clearance` 且首次突发：短冷却（默认 1.8s 或服务端 `Retry-After` 上限 8s），保护健康票据不被误杀；
     * - 12s 内连续第 2 次命中或无健康票据：由上游 `Cf429AdaptiveClassifier` 直接升舱进入单飞过盾轮换，不再傻等 12s→24s→40s。
     */
    fun noteChallengeRateLimitHit(retryAfterHeader: String? = null, shortCooldownMs: Long? = null) {
        NetworkPolicyEngine.apiTokenBucket.onTrue429()
        val streak = challenge429Streak.incrementAndGet()
        val baseMs = shortCooldownMs ?: when {
            streak <= 1 -> 2_200L
            streak == 2 -> 6_000L
            else -> 12_000L
        }
        recordServerRateLimit(retryAfterHeader)
        val headerMs = if (!retryAfterHeader.isNullOrBlank()) {
            NetworkRecoveryPolicy.retryAfterMillis(retryAfterHeader)
        } else 0L
        noteRateLimitHit(maxOf(baseMs.coerceAtMost(15_000L), headerMs))
    }

    private fun noteChallengeHit(
        cooldownMs: Long = 12_000L,
        status: Int = 403,
        dispatchedCf: String? = null,
        verifyRoundAtDispatch: Long? = null
    ) {
        if (status != 429) {
            val liveCf = CookieSentinel.resolveWinningCookies(targetHost = "linux.do")["cf_clearance"]?.value
            val roundMatches = verifyRoundAtDispatch == null ||
                NetworkPolicyEngine.verifyCoordinator.lastPassedRound() == verifyRoundAtDispatch
            val cleanDispatchedCf = dispatchedCf?.trim()?.takeIf { it.isNotEmpty() }
            // Align with bridge.rs `(None, Some(_)) => false`: a ticketless request launched before
            // a fresh cf_clearance landed must NEVER poison the newly minted live clearance.
            val ticketMatches = cleanDispatchedCf != null && (liveCf.isNullOrBlank() || liveCf == cleanDispatchedCf)
            if (roundMatches && ticketMatches) {
                CfClearanceAuthority.noteChallenged(cleanDispatchedCf)
            }
        }
        ScreenTrackEngine.pauseAndDropForSiteVerification()
        val until = System.currentTimeMillis() + cooldownMs
        challengeBlockedUntilMs.updateAndGet { prev -> maxOf(prev, until) }
    }

    private val lastBackgroundChallengeLogAtMs = java.util.concurrent.atomic.AtomicLong(0L)

    /**
     * 后台请求撞盾：绝不拉起全局 `challengeBlockedUntilMs` 熔断（不阻断前台操作）；
     * - 首次偶发撞盾且持有健康票据时：静默忽略（防瞬时毛刺死循环）；
     * - 无健康票据、或连续 >= 2 次后台 403/503 硬挑战撞盾（如 VPN 出口切换后 `POST /topics/timings`、`PUT /notifications/mark-read.json` 持续 403）：
     *   按实测证伪淘汰失效票据并触发单飞零 UI 预热，破除持续数小时的静默死锁；
     * - `HTTP 429` 速率限流绝不毒化在位健康 `cf_clearance`。
     */
    private fun extractSafeRefererPath(headers: Map<String, String>): String {
        val rawRef = headers.entries.firstOrNull { it.key.equals("Referer", ignoreCase = true) }?.value.orEmpty()
        if (rawRef.isBlank()) return "/"
        return LinDoDiagnosticLogger.sanitizeUrl(rawRef)
            .removePrefix("https://linux.do")
            .ifBlank { "/" }
    }

    internal fun noteBackgroundChallenge(
        method: String,
        url: String,
        status: Int,
        diagSink: BridgeCallDiagSink? = null,
        headers: Map<String, String> = emptyMap(),
        dispatchedCf: String? = null,
        verifyRoundAtDispatch: Long? = null
    ) {
        val now = System.currentTimeMillis()
        val isWrite = method.uppercase() !in setOf("GET", "HEAD", "OPTIONS")
        val winCookies = CookieSentinel.resolveWinningCookies(targetHost = "linux.do")
        val carriedCf = winCookies["cf_clearance"]?.value
        val hasHealthyCf = !carriedCf.isNullOrBlank() && !CfClearanceAuthority.isChallenged(carriedCf)
        val decision = NetworkPolicyEngine.backgroundChallengeTracker.onBackgroundChallenge(
            isWrite = isWrite,
            hasHealthyClearance = hasHealthyCf,
            nowMs = now,
            url = url
        )
        // Single-track Core decision: telemetry polls (`/topics/timings`, `/message-bus/*`)
        // return `cooldownMs = 0` and `rotateEchStickyIp = false` inside Rust Core.
        if (decision.cooldownMs > 0L) {
            backgroundChallengeUntilMs.updateAndGet { maxOf(it, now + decision.cooldownMs) }
        }
        if (status == 429) {
            NetworkPolicyEngine.noteChallenge429ForLoop(now, background = true)
        }
        if (decision.rotateEchStickyIp) {
            val echSnap = EchRoutingPolicy.snapshot
            if (NetworkPolicyEngine.challengeLoopDetector.tryAcquireBackgroundStickyRotate(
                    echActive = echSnap.active,
                    verifying = NetworkRecoveryPolicy.verifying,
                    nowMs = now
                )
            ) {
                LinDoDiagnosticLogger.info(
                    DiagnosticCategory.NETWORK,
                    "EchGateway",
                    "Rotating sticky IP (30m penalty) after repeated background challenges (stickyIp=${echSnap.stickyIp.ifBlank { "auto" }}, op=${method.uppercase()} ${LinDoDiagnosticLogger.normalizePathForTelemetry(url)})"
                )
                runCatching { EchRoutingPolicy.onRotateStickyIpForChallenge?.invoke() }
            }
        }
        if (decision.invalidateClearance && status != 429) {
            val roundMatches = verifyRoundAtDispatch == null ||
                NetworkPolicyEngine.verifyCoordinator.lastPassedRound() == verifyRoundAtDispatch
            val cleanDispatchedCf = dispatchedCf?.trim()?.takeIf { it.isNotEmpty() }
            val ticketMatches = cleanDispatchedCf != null && (carriedCf.isNullOrBlank() || carriedCf == cleanDispatchedCf)
            if (roundMatches && ticketMatches) {
                CfClearanceAuthority.noteChallenged(cleanDispatchedCf)
            }
        }
        val last = lastBackgroundChallengeLogAtMs.get()
        if (now - last >= 30_000L && lastBackgroundChallengeLogAtMs.compareAndSet(last, now)) {
            val cfTag = diagSink?.cfTag?.takeIf { it.isNotBlank() }
                ?: LinDoDiagnosticLogger.secretTag("cf", carriedCf)
            val tTag = diagSink?.tTag?.takeIf { it.isNotBlank() }
                ?: LinDoDiagnosticLogger.secretTag("t", winCookies["_t"]?.value?.takeUnless { it == "demo_session_token" })
            val hasRt = diagSink?.hasRt ?: (winCookies["_rt"]?.value?.isNotBlank() == true)
            val csrfMode = diagSink?.csrfMode?.takeIf { it.isNotBlank() }
                ?: if (!cachedCsrfToken.isNullOrBlank()) "cached" else "none"
            val refPath = diagSink?.refPath?.takeIf { it.isNotBlank() } ?: extractSafeRefererPath(headers)
            val evidence = diagSink?.challengeEvidence() ?: "challengeSource=client"
            val ref = LinDoDiagnosticLogger.normalizePathForTelemetry(refPath)
            val request = diagSink?.requestTag ?: "unknown"
            // This is a policy decision for the response logged above, not another HTTP exchange.
            LinDoDiagnosticLogger.warn(
                DiagnosticCategory.NETWORK,
                "BackgroundChallenge",
                "request=$request operation=${method.uppercase()} ${LinDoDiagnosticLogger.normalizePathForTelemetry(url)} " +
                    "status=$status $evidence bg=true cf=$cfTag t=$tTag rt=$hasRt csrf=$csrfMode ref=$ref " +
                    "hasCf=$hasHealthyCf streak=${decision.streak} writeStreak=${decision.writeStreak} " +
                    "prewarmRequested=${decision.requestPrewarm && status != 429}"
            )
        }
        if (decision.requestPrewarm && status != 429) {
            runCatching { UserApiKeyAuthManager.onRequestClearancePrewarm?.invoke("background_challenge") }
        }
    }

    internal fun hasInFlightForegroundApi(): Boolean =
        inFlightForegroundApiCount.get() > 0

    internal fun inFlightForegroundCount(): Int =
        inFlightForegroundApiCount.get()

    internal fun isRateLimitedNow(): Boolean =
        System.currentTimeMillis() < rateLimitedUntilMs.get()

    internal fun getTransientRateLimitRemainingMs(nowMs: Long = System.currentTimeMillis()): Long =
        (rateLimitedUntilMs.get() - nowMs).coerceAtLeast(0L)

    internal fun getServerWaitRemainingMs(nowMs: Long = System.currentTimeMillis()): Long =
        (serverWaitDeadline.value - nowMs).coerceAtLeast(0L)

    internal fun getBackgroundChallengeRemainingMs(nowMs: Long = System.currentTimeMillis()): Long =
        (backgroundChallengeUntilMs.get() - nowMs).coerceAtLeast(0L)

    private val localGuardLogLastAtMs = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private fun logForegroundLocalGuardBlock(
        method: String,
        url: String,
        reason: String,
        remainMs: Long,
        sameChallengedOp: Boolean? = null
    ) {
        val normPath = LinDoDiagnosticLogger.normalizePathForTelemetry(url)
        val dedupeKey = "${method.uppercase()}|$normPath|$reason"
        val now = System.currentTimeMillis()
        val prev = localGuardLogLastAtMs[dedupeKey] ?: 0L
        if (now - prev < 1_500L) return
        if (localGuardLogLastAtMs.size >= 48) {
            localGuardLogLastAtMs.clear()
        }
        localGuardLogLastAtMs[dedupeKey] = now
        val cls = NetworkPolicyEngine.cf429Classifier
        LinDoDiagnosticLogger.info(
            DiagnosticCategory.NETWORK,
            "LocalGuard",
            "${method.uppercase()} $normPath -> blocked locally (reason=$reason, remainMs=${remainMs.coerceAtLeast(0L)}" +
                (sameChallengedOp?.let { ", sameChallengedOp=$it" }.orEmpty()) +
                ", cf429Hits=${cls.currentConsecutiveHits()}, cf429SessionHits=${cls.totalHitsSinceReset()}, verifyAttention=${NetworkPolicyEngine.verifyAttentionNeeded})"
        )
    }

    // Identity is local to this process. A server JSON field must not create a verification action.
    internal val pausedChallengeRead = 429 to """{"localCooldown":true,"challengeRead":true}"""

    private fun pausedReadResponse(method: String, url: String, foregroundRead: Boolean): Pair<Int, String> {
        val now = System.currentTimeMillis()
        if (foregroundRead && !hasActiveServerRateLimitWait(now)) {
            val key = challengeReadKey(UserApiKeyAuthManager.sessionGeneration, method, url)
            if (NetworkPolicyEngine.cf429Classifier.isPausedRead(key, now)) return pausedChallengeRead
        }
        return localRateLimitResponse()
    }

    internal fun localRateLimitResponse(): Pair<Int, String> = localCooldownResponse
    private val localCooldownResponse = 429 to """{"errors":["请求较频繁，请稍后再试"],"localCooldown":true}"""

    internal data class ForumProbeResult(val status: Int, val challenge: Boolean = false, val deferred: Boolean = false)

    internal suspend fun testForumConnection(): ForumProbeResult {
        val response = kotlinx.coroutines.withTimeoutOrNull(15_000L) {
            AccountSessionGate.read {
                executeHttpUncoalesced(
                    url = "https://linux.do/about.json",
                    extraHeaders = mapOf("Cache-Control" to "no-cache"),
                    preserveFailure = true,
                    connectionProbe = true
                )
            }
        } ?: return ForumProbeResult(0)
        val (status, body) = response
        val deferred = status == 429 && body.contains("\"localCooldown\":true")
        return ForumProbeResult(status, status > 0 && !deferred && looksLikeCloudflareChallenge(body), deferred)
    }

    /**
     * 克制的 Discourse MessageBus 长轮询：
     * - 生产态统一经 Rust `BridgeEngine::poll_message_bus_isolated` 执行（独立单飞通道，不占 `nav_lock` / `priority_gate`，
     *   自动从真实 Discourse HTML 动态发现 `long_polling_base_url` 与 `X-Shared-Session-Key`，404 秒熔断，3 次 CF 挑战静默暂停）。
     * - 纯 JVM 单测未启动异步 Rust Core 时保留原受控回落。
     */
    suspend fun pollMessageBus(clientId: String, cursors: Map<String, Long>): Pair<Int, String>? = withContext(Dispatchers.IO) {
        if (clientId.isBlank() || cursors.isEmpty()) return@withContext null
        if (do_.linux.lindo.core.NativeLindoCoreBridge.isAsyncCoreStarted() &&
            do_.linux.lindo.core.NativeLindoCoreBridge.isWebViewHostRegistered()
        ) {
            val channelsJson = buildJsonObject {
                cursors.forEach { (ch, cur) -> put(ch, cur) }
            }
            val args = buildJsonObject {
                put("op", "poll_message_bus")
                put(
                    "params",
                    buildJsonObject {
                        put("clientId", clientId)
                        put("channels", channelsJson)
                        put("foreground", UserPresenceService.isPresent())
                    }
                )
            }
            val coreRes = do_.linux.lindo.core.NativeLindoCoreBridge.invokeAsync(
                cmd = "discourse_call",
                args = args,
                isBackground = true,
                isRead = false
            )
            return@withContext coreRes.fold(
                onSuccess = { elem -> 200 to elem.toString() },
                onFailure = { null }
            )
        }
        if (isBackgroundChallengeCooldownActive()) {
            return@withContext 403 to "${CF_MITIGATED_CHALLENGE_PREFIX}cooldown"
        }
        val form = cursors.mapValues { it.value.toString() }
        try {
            executeHttp(
                url = "https://linux.do/message-bus/${encodeUrlSegment(clientId)}/poll?dlp=t",
                method = "POST",
                formParams = form,
                extraHeaders = mapOf(
                    "X-SILENCE-LOGGER" to "true",
                    "Discourse-Background" to "true"
                ),
                preserveFailure = true
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: ApiMutationException) {
            null
        }
    }

    internal fun shouldPauseForSiteVerification(url: String): Boolean {
        if (!NetworkRecoveryPolicy.enabled) return false
        return NetworkRecoveryPolicy.verifying || isChallengeCooldownActive()
    }

    internal fun isLocalPausedVerificationResponse(body: String?): Boolean {
        if (body.isNullOrBlank()) return false
        return body == "${CF_MITIGATED_CHALLENGE_PREFIX}cooldown" ||
            body == "${CF_MITIGATED_CHALLENGE_PREFIX}verifying" ||
            body.contains("\"localCooldown\":true") ||
            body.removePrefix(CF_MITIGATED_CHALLENGE_PREFIX).trim() == platformCopy("<html>需要完成站点验证</html>", "<html>Yêu cầu xác minh trang web</html>")
    }

    internal fun isChallengeCooldownActive(): Boolean =
        System.currentTimeMillis() < challengeBlockedUntilMs.get()

    internal fun shouldPauseBackgroundSideTraffic(): Boolean =
        isChallengeCooldownActive() ||
            NetworkRecoveryPolicy.verifying ||
            NetworkPolicyEngine.verifyAttentionNeeded ||
            NetworkPolicyEngine.verifyCoordinator.isActive() ||
            NetworkPolicyEngine.verifyCoordinator.isInCooldown() ||
            NetworkPolicyEngine.cf429Classifier.isBackingOff()

    internal fun shouldDeferBackgroundNotificationDrain(): Boolean =
        shouldPauseBackgroundSideTraffic() ||
            isAuthFailureCooldownActive() ||
            (NetworkPolicyEngine.backgroundChallengeTracker.hasUnresolvedWriteChallenges() &&
                !CfClearanceAuthority.hasHealthyIncumbent())

    internal fun hasActiveServerRateLimitWait(nowMs: Long = System.currentTimeMillis()): Boolean =
        serverWaitDeadline.value > nowMs

    internal fun noteForegroundChallenge429Cooldown(cooldownMs: Long) {
        deferReadingTimings("foreground_challenge_429")
        challenge429Streak.incrementAndGet()
        noteRateLimitHit(cooldownMs.coerceIn(0L, 60_000L))
    }

    /**
     * 验证完成后清除无服务端 `Retry-After` 的本地短挑战退让窗（严格保留真实服务端 `serverWaitDeadline`），
     * 确保过盾后被挑战 429 阻塞的话题与信息流能够立刻自动重载。
     */
    @Synchronized
    internal fun clearLocalChallengeRateLimitCooldown() {
        challenge429Streak.set(0)
        backgroundChallengeUntilMs.set(0L)
        NetworkPolicyEngine.clearMediaCooldown()
        val serverDeadline = serverWaitDeadline.value
        val now = System.currentTimeMillis()
        if (serverDeadline <= now) {
            rateLimitedUntilMs.set(0L)
        } else {
            rateLimitedUntilMs.updateAndGet { prev -> minOf(prev, serverDeadline) }
        }
    }

    @Synchronized
    internal fun clearTransientRateLimit() {
        timingBackoff.reset()
        ScreenTrackEngine.clearSendBlock()
        backgroundReadWaitUntilMs.set(0L)
        backgroundChallengeUntilMs.set(0L)
        postVerifyBackgroundQuietUntilMs.set(0L)
        lastForegroundRequestFinishedAtMs.set(0L)
        rateLimitEpoch.incrementAndGet()
        rateLimitedUntilMs.set(0L)
        serverWaitDeadline.value = 0L
        readHistoryWaitDeadline.value = 0L
        challenge429Streak.set(0)
        readRateLimitRecovery.reset()
        NetworkPolicyEngine.slidingWindowPacer.reset()
        NetworkPolicyEngine.echDirectMicroPacer.reset()
        NetworkPolicyEngine.backgroundPacer.reset()
        NetworkPolicyEngine.apiTokenBucket.reset()
        NetworkPolicyEngine.mediaTokenBucket.reset()
        NetworkPolicyEngine.clearMediaCooldown()
        NetworkPolicyEngine.cf429Classifier.reset()
    }

    internal fun clearChallengeCooldown(clearTimingsSendBlock: Boolean = true) {
        challengeBlockedUntilMs.set(0L)
        if (clearTimingsSendBlock) {
            ScreenTrackEngine.clearSendBlock()
        }
    }

    internal fun clearReadingTimingsBackoff() {
        timingBackoff.reset()
        ScreenTrackEngine.clearSendBlock()
    }

    /**
     * 用户主动下拉刷新或点击「重试」前的自愈预备：
     * 1. macOS / Android 保留服务器限流窗口；Android 继续检查原有 WebView 的健康状态；
     * 2. 触发底层传输通道活性自检与坏死连接池重建（如 Android 常驻 WebView 桥接挂起或 VPN 切网后 H2/QUIC 僵尸连接）。
     */
    suspend fun prepareForManualRecovery(explicitRetry: Boolean = true) {
        if (explicitRetry) NetworkPolicyEngine.cf429Classifier.markManualRetry()
        if (!NetworkRecoveryPolicy.enabled) clearTransientRateLimit()
        if (!NetworkRecoveryPolicy.enabled) {
            clearChallengeCooldown()
            evictHttpConnectionPools()
        }
        try {
            UserApiKeyAuthManager.onPrepareManualRecovery?.invoke()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Throwable) {
            LinDoDiagnosticLogger.warn(
                DiagnosticCategory.NETWORK,
                "ManualRecovery",
                "onPrepareManualRecovery failed",
                throwable = err
            )
        }
    }

    internal fun markForegroundPriority(durationMs: Long = 2_200L) {
        val until = System.currentTimeMillis() + durationMs
        foregroundPriorityUntilMs.updateAndGet { prev -> maxOf(prev, until) }
    }

    internal fun isForegroundPriorityActive(): Boolean =
        System.currentTimeMillis() < foregroundPriorityUntilMs.get()

    /**
     * 统一 HTTP 执行器：
     * 1. 若平台已挂载 Chromium WebView 通道 (`webViewHttpExecutor`) 或 `webViewJsonFetcher`，优先走共享 TLS 指纹通道，天然携带 `cf_clearance`、`_t` 与 CSRF Token；
     * 2. 注意：当存在 `_t` 会话 Cookie 或走同源 WebView 时，绝不附加仅含 `one_time_password` 权限的 `User-Api-Key` 标头，避免 Discourse 因 Scope 限制返回 403 Forbidden！
     */
    internal suspend fun executeHttp(
        url: String, method: String = "GET", formParams: Map<String, String>? = null,
        extraHeaders: Map<String, String> = emptyMap(), preserveFailure: Boolean = false,
        clientOverride: HttpClient = sharedClient,
        explicitAuthExchange: Boolean = false,
        sessionCheck: String? = null,
        onPreSendFailure: ((String) -> Unit)? = null
    ): Pair<Int, String>? = AccountSessionGate.read {
        if (!do_.linux.lindo.core.NativeLindoCoreBridge.loaded && !explicitAuthExchange) {
            return@read if (preserveFailure) {
                0 to platformCopy("[BRIDGE_DIAG:native_unavailable] 原生核心库未加载，请重启应用后重试", "[BRIDGE_DIAG:native_unavailable] Thư viện lõi gốc chưa được tải, vui lòng khởi động lại ứng dụng và thử lại")
            } else {
                null
            }
        }
        if (!NetworkRecoveryPolicy.enabled || method.uppercase() !in setOf("GET", "HEAD")) {
            return@read executeHttpUncoalesced(url, method, formParams, extraHeaders, preserveFailure, clientOverride, explicitAuthExchange, onPreSendFailure, sessionCheck = sessionCheck)
        }
        if (!explicitAuthExchange && extraHeaders["Discourse-Background"] == "true") {
            backgroundDispatchPause(method, url, sessionCheck = sessionCheck)?.let { return@read if (preserveFailure) it else null }
        }
        // Repeated taps on Messages during recovery must not send anonymous private
        // requests, compete with the session probe, or count as further edge failures.
        if (holdPrivateReads() && (url.substringBefore('?') == "https://linux.do/notifications.json" ||
                url.startsWith("https://linux.do/chat/api/"))) {
            resumePendingSessionCheck()
            return@read if (preserveFailure) localSessionCheck else null
        }
        // A passive poll waiting in the WebView queue must not own an active confirmation.
        val probe = sessionCheck?.takeIf { isActiveSessionInvalidationProbe(it) }.orEmpty()
        // A fresh verification must never join a request launched before a denial.
        val revision = sessionReseedGuard.revision
        val key = "${UserApiKeyAuthManager.sessionGeneration}|$revision|$method|$url|$probe|${extraHeaders.toSortedMap()}|${System.identityHashCode(clientOverride)}"
        val generation = UserApiKeyAuthManager.sessionGeneration
        NetworkRecoveryPolicy.shareRead(key) {
            val sendBlock: suspend () -> Pair<Int, String>? = {
                if (generation != UserApiKeyAuthManager.sessionGeneration) throw CancellationException("Session changed while waiting")
                executeHttpUncoalesced(url, method, formParams, extraHeaders, true, clientOverride, onPreSendFailure = onPreSendFailure, sessionCheck = sessionCheck)
            }
            val result = if (UserApiKeyAuthManager.platformHandlesChallengeAndRateLimit) {
                sendBlock()
            } else {
                readRateLimitRecovery.read(foreground = extraHeaders["Discourse-Background"] != "true", send = sendBlock)
            }
            if (hasAccountMismatch() && !isIdentityCheck(url) && !explicitAuthExchange) {
                if (preserveFailure) localSessionCheck else null
            } else result?.takeIf { preserveFailure || isSuccessfulApiResponse(it.first, it.second) }
        }
    }

    private fun isIdentityCheck(url: String): Boolean {
        val path = url.substringBefore('?')
        return path == "https://linux.do/session/current.json" || path == "https://linux.do/"
    }

    private suspend fun executeHttpUncoalesced(
        url: String,
        method: String = "GET",
        formParams: Map<String, String>? = null,
        extraHeaders: Map<String, String> = emptyMap(),
        preserveFailure: Boolean = false,
        clientOverride: HttpClient = sharedClient,
        explicitAuthExchange: Boolean = false,
        onPreSendFailure: ((String) -> Unit)? = null,
        connectionProbe: Boolean = false,
        sessionCheck: String? = null
    ): Pair<Int, String>? = withContext(Dispatchers.IO) {
        if (!do_.linux.lindo.core.NativeLindoCoreBridge.loaded && !explicitAuthExchange) {
            return@withContext if (preserveFailure) {
                0 to platformCopy("[BRIDGE_DIAG:native_unavailable] 原生核心库未加载，请重启应用后重试", "[BRIDGE_DIAG:native_unavailable] Thư viện lõi gốc chưa được tải, vui lòng khởi động lại ứng dụng và thử lại")
            } else {
                null
            }
        }
        // A fresh user-authorized OTP gets one attempt; explicit foreground writes (publish/reply/boost)
        // when no verification modal is open also proceed so they can trigger interactive verification on demand.
        val isReadMethod = method.equals("GET", true) || method.equals("HEAD", true)
        val isExplicitForegroundWrite = !isReadMethod &&
            extraHeaders["Discourse-Background"] != "true" &&
            !NetworkRecoveryPolicy.verifying
        if (!UserApiKeyAuthManager.platformHandlesChallengeAndRateLimit) {
            if (!explicitAuthExchange && !isExplicitForegroundWrite && shouldPauseForSiteVerification(url)) {
                if (extraHeaders["Discourse-Background"] != "true") {
                    val now = System.currentTimeMillis()
                    logForegroundLocalGuardBlock(
                        method = method,
                        url = url,
                        reason = if (NetworkRecoveryPolicy.verifying) "verifying_in_progress" else "verify_cooldown",
                        remainMs = (challengeBlockedUntilMs.get() - now).coerceAtLeast(0L)
                    )
                }
                return@withContext if (preserveFailure) 403 to "${CF_MITIGATED_CHALLENGE_PREFIX}<html>cf-browser-verification</html>" else null
            }
        }
        val foregroundRead = isReadMethod && !connectionProbe && extraHeaders["Discourse-Background"] != "true"
        // Claim the user's retry once inside shareRead. Other reads, writes and background work
        // cannot borrow the permission. Recheck the server deadline after the pacer as well.
        val classifier = NetworkPolicyEngine.cf429Classifier
        val retryEpoch = currentRateLimitEpoch()
        val targetReadKey = if (foregroundRead && NetworkRecoveryPolicy.enabled) {
            challengeReadKey(UserApiKeyAuthManager.sessionGeneration, method, url)
        } else null
        val manualKey = if (targetReadKey != null && !hasActiveServerRateLimitWait() && classifier.hasPendingRead()) {
            targetReadKey.takeIf { classifier.consumeRetry(it) }
        } else null
        fun readBlocked(): Boolean {
            if (!NetworkRecoveryPolicy.enabled) return false
            val now = System.currentTimeMillis()
            val sameOpPaused = targetReadKey != null && classifier.isPausedRead(targetReadKey, now)
            if (!isRateLimitedNow() && !sameOpPaused) return false
            return manualKey == null || hasActiveServerRateLimitWait(now) ||
                !classifier.isPausedRead(manualKey, now) || retryEpoch != currentRateLimitEpoch()
        }
        if (!explicitAuthExchange && readBlocked()) {
            if (extraHeaders["Discourse-Background"] != "true") {
                val now = System.currentTimeMillis()
                val sameOp = targetReadKey != null && !hasActiveServerRateLimitWait(now) &&
                    classifier.isPausedRead(targetReadKey, now)
                val blockReason = when {
                    hasActiveServerRateLimitWait(now) -> "server_rate_limit"
                    sameOp -> "challenge429_same_op"
                    classifier.isBackingOff(now) -> "challenge429_other_op"
                    else -> "local_rate_limit"
                }
                val remainMs = if (sameOp) {
                    maxOf(getTransientRateLimitRemainingMs(now), classifier.backoffRemainingMs(now))
                } else {
                    getTransientRateLimitRemainingMs(now)
                }
                logForegroundLocalGuardBlock(
                    method = method,
                    url = url,
                    reason = blockReason,
                    remainMs = remainMs,
                    sameChallengedOp = sameOp
                )
            }
            return@withContext if (preserveFailure) pausedReadResponse(method, url, foregroundRead) else null
        }
        val winningCookies = CookieSentinel.resolveWinningCookies()
        val cfAtDispatch = winningCookies["cf_clearance"]?.value
        val verifyRoundAtDispatch = NetworkPolicyEngine.verifyCoordinator.lastPassedRound()
        val rawT = winningCookies["_t"]?.value.orEmpty()
        val hasWebCookie = rawT.isNotBlank() && rawT != "demo_session_token"
        val apiKey = UserApiKeyAuthManager.getApiKey()?.takeIf { it.isNotBlank() }
        val hasApiKey = apiKey != null
        val isLoggedIn = hasWebCookie || hasApiKey
        val presenceHeaders = UserPresenceService.buildPresenceHeaders(
            isBackgroundTimingRequest = extraHeaders["Discourse-Background"] == "true",
            isLoggedIn = isLoggedIn,
            silenceLogger = url.contains("/topics/timings"),
            includeOrigin = !isReadMethod
        )
        val expectsHtml = extraHeaders.entries.any {
            it.key.equals("Accept", ignoreCase = true) && it.value.startsWith("text/html", ignoreCase = true)
        }
        fun isExpectedResponse(status: Int, body: String): Boolean =
            // F2: a 2xx HTML page is never a CF challenge by body text alone (only a cf-mitigated tag counts).
            if (expectsHtml) status in 200..299 && !looksLikeCloudflareChallengeResponse(status, body) && body.trimStart().startsWith("<")
            else isSuccessfulApiResponse(status, body)
        val mergedHeaders = buildMap {
            put("Accept", "application/json, text/javascript, */*; q=0.01")
            if (!expectsHtml) put("X-Requested-With", "XMLHttpRequest")
            presenceHeaders.forEach { (k, v) -> put(k, v) }
            // 当不存在 Web 会话 Cookie 且持有有效 User-Api-Key 时，附带 User-Api-Key 与 User-Api-Client-Id（含 WebView 通道）
            if (!hasWebCookie && apiKey != null) {
                put("User-Api-Key", apiKey)
                put("User-Api-Client-Id", UserApiKeyAuthManager.getClientId())
            }
            extraHeaders.forEach { (k, v) -> put(k, v) }
        }

        val isForegroundRequest = mergedHeaders["Discourse-Background"] != "true"
        val isSilentTiming = url.contains("/topics/timings")
        val isLogoutExempt = NetworkPolicyEngine.isLogoutExemptFromSessionRecovery(method, url)
        fun backgroundPause(): Pair<Int, String>? {
            if (explicitAuthExchange || isLogoutExempt || !url.startsWith("https://linux.do/")) return null
            if (hasAccountMismatch() && (!isReadMethod || !isIdentityCheck(url))) {
                if (!isReadMethod) requireConfirmedWriteSession()
                return localSessionCheck
            }
            if (!NetworkRecoveryPolicy.enabled) return null
            if (!isForegroundRequest) {
                backgroundDispatchPause(method, url, sessionCheck = sessionCheck)?.let { return it }
            }
            if (!isReadMethod) requireConfirmedWriteSession()
            return null
        }
        backgroundPause()?.let { return@withContext if (preserveFailure) it else null }
        val deadline = CallDeadline.forRequest(isRead = isReadMethod, isBackground = !isForegroundRequest)
        val attemptBudget = AttemptBudget(method = method)
        val isInteractiveSearchRead = isReadMethod && (
            url.startsWith("https://linux.do/search.json") ||
                url.startsWith("https://linux.do/search/query.json") ||
                url.startsWith("https://linux.do/u/search/users.json")
            )
        val reqPriority = when {
            !isReadMethod && isForegroundRequest -> RequestPriority.HIGH
            isForegroundRequest || isInteractiveSearchRead -> RequestPriority.NORMAL
            else -> RequestPriority.LOW
        }
        val entrySessionGen = kotlin.coroutines.coroutineContext[DetachedSessionGenerationContext]?.generation
            ?: UserApiKeyAuthManager.sessionGeneration
        var incrementedForeground = false
        var foregroundEnteredNetwork = false
        var attemptNumber = 1
        var lastPaceWaitMs = 0L

        fun isExemptDirectLinkPreviewUrl(rawUrl: String): Boolean {
            val base = rawUrl.substringBefore('?')
            val rest = base.removePrefix("https://linux.do/t/")
            if (rest == base || !rest.endsWith(".json")) return false
            val idPart = rest.removeSuffix(".json")
            return idPart.isNotEmpty() && idPart.all(Char::isDigit)
        }

        suspend fun waitForApiSlot(): Boolean {
            val nowMs = System.currentTimeMillis()
            if (NetworkRecoveryPolicy.enabled && isForegroundRequest && isReadMethod && !connectionProbe) {
                NetworkPolicyEngine.backgroundPacer.noteForegroundNavigation(nowMs)
            }
            val window = NetworkPolicyEngine.slidingWindowPacer.reserveDelayMs(nowMs)
            val bucket = NetworkPolicyEngine.apiTokenBucket.reserveDelayMs(nowMs = nowMs, cost = 1.0)
            val echMicro = NetworkPolicyEngine.echDirectMicroPacer.reserveDelayMs(
                echActive = EchRoutingPolicy.snapshot.active,
                nowMs = nowMs
            )
            val bgLane = if (NetworkRecoveryPolicy.enabled &&
                !isForegroundRequest &&
                (isReadMethod || isSilentTiming) &&
                !explicitAuthExchange &&
                !isLogoutExempt &&
                !isActiveSessionInvalidationProbe(sessionCheck)
            ) {
                NetworkPolicyEngine.backgroundPacer.reserveDelayMs(
                    nowMs = nowMs,
                    isExemptInteractiveBg = isExemptDirectLinkPreviewUrl(url)
                )
            } else {
                0L
            }
            val waitMs = maxOf(window, bucket, echMicro, bgLane)
            if (waitMs >= deadline.remainingMs()) return false
            val before = System.nanoTime()
            if (waitMs > 0L) kotlinx.coroutines.delay(waitMs)
            lastPaceWaitMs = (System.nanoTime() - before) / 1_000_000L
            return !deadline.isExpired()
        }

        // An idempotent retry still occupies a new HTTP slot. A sibling may
        // have learned about a server wait while this request was backing off.
        suspend fun allowReadRetry(): Boolean {
            if (!isReadMethod || deadline.isExpired()) return false
            if (explicitAuthExchange || !NetworkRecoveryPolicy.enabled) {
                attemptNumber++
                lastPaceWaitMs = 0L
                return true
            }
            fun paused() = entrySessionGen != UserApiKeyAuthManager.sessionGeneration ||
                NetworkRecoveryPolicy.verifying || isRateLimitedNow() || hasActiveServerRateLimitWait() ||
                isChallengeCooldownActive() || backgroundPause() != null
            kotlin.coroutines.coroutineContext.ensureActive()
            if (paused() || !waitForApiSlot() || paused()) return false
            attemptNumber++
            return true
        }

        fun dispatchTiming() = LinDoDiagnosticLogger.DispatchTiming(
            attemptNumber, deadline.elapsedActiveMs(), lastPaceWaitMs
        )
        val rustBridgeOwnsPolicy = UserApiKeyAuthManager.webViewHttpExecutor != null &&
            do_.linux.lindo.core.NativeLindoCoreBridge.isAsyncCoreStarted() &&
            do_.linux.lindo.core.NativeLindoCoreBridge.isWebViewHostRegistered()
        var gatePermit: PriorityGate.Permit? = null
        try {
            if (isForegroundRequest) {
                inFlightForegroundApiCount.incrementAndGet()
                incrementedForeground = true
            } else if (!explicitAuthExchange && !isLogoutExempt && !rustBridgeOwnsPolicy) {
                if (NetworkRecoveryPolicy.enabled) {
                    val quietWindowMs = postForegroundBgGateMs.coerceAtLeast(0L)
                    val maxYieldMs = minOf(quietWindowMs + 500L, deadline.remainingMs().coerceAtLeast(0L))
                    val gateStartMs = System.currentTimeMillis()
                    while (System.currentTimeMillis() - gateStartMs < maxYieldMs) {
                        val fgActive = inFlightForegroundApiCount.get() > 0
                        val lastFgFinished = lastForegroundRequestFinishedAtMs.get()
                        val sinceLastFgMs = if (lastFgFinished > 0L) {
                            System.currentTimeMillis() - lastFgFinished
                        } else {
                            Long.MAX_VALUE
                        }
                        val remainQuietMs = if (fgActive) 150L else (quietWindowMs - sinceLastFgMs)
                        if (!fgActive && remainQuietMs <= 0L) break
                        val budgetLeft = maxYieldMs - (System.currentTimeMillis() - gateStartMs)
                        if (budgetLeft <= 0L) break
                        kotlinx.coroutines.delay(minOf(remainQuietMs.coerceIn(50L, 150L), budgetLeft))
                    }
                    if (isReadMethod || NetworkRecoveryPolicy.androidEnabled) {
                        spaceHomeRead(url, entrySessionGen)
                    }
                } else if (method.equals("GET", ignoreCase = true)) {
                    var waited = 0L
                    while (waited < 600L && inFlightForegroundApiCount.get() > 0) {
                        kotlinx.coroutines.delay(150L)
                        waited += 150L
                    }
                }
            }
            if (!explicitAuthExchange && !isLogoutExempt && UserApiKeyAuthManager.sessionGeneration != entrySessionGen) {
                return@withContext null
            }
            // C2: When unified Rust BridgeEngine owns transport, let Rust be the SINGLE PriorityGate,
            // pacer, and retry owner (eliminating double throttling and 4x retry storms).
            gatePermit = if (!explicitAuthExchange && !rustBridgeOwnsPolicy) {
                NetworkPolicyEngine.priorityGate.acquire(if (isSilentTiming) RequestPriority.LOW else reqPriority)
            } else null
            if (!explicitAuthExchange && !isLogoutExempt && UserApiKeyAuthManager.sessionGeneration != entrySessionGen) {
                return@withContext null
            }
            if (!explicitAuthExchange) {
                // A cooldown may have started while queued. Don't spend a shared slot on a skipped poll.
                backgroundPause()?.let { return@withContext if (preserveFailure) it else null }
                if (!rustBridgeOwnsPolicy && !waitForApiSlot()) return@withContext null
                if (!isLogoutExempt && UserApiKeyAuthManager.sessionGeneration != entrySessionGen) {
                    return@withContext null
                }
                if (readBlocked()) {
                    return@withContext if (preserveFailure) pausedReadResponse(method, url, foregroundRead) else null
                }
            }
            if (isForegroundRequest) {
                foregroundEnteredNetwork = true
            }
            // Recheck after pacing as well, before the WebView or HTTP client can send.
            backgroundPause()?.let { return@withContext if (preserveFailure) it else null }
            if (UserApiKeyAuthManager.requireBrowserTransportOnly && UserApiKeyAuthManager.webViewHttpExecutor == null) {
                return@withContext null
            }
            var lastWebViewDiagReason: String? = null
            var lastWebViewDiagSink: BridgeCallDiagSink? = null
            suspend fun callWebView(overrideHeaders: Map<String, String> = mergedHeaders): Pair<Int, String>? {
                val executor = UserApiKeyAuthManager.webViewHttpExecutor ?: return null
                val startMs = System.currentTimeMillis()
                lastWebViewDiagReason = null
                val routeAtStart = EchRoutingPolicy.snapshot
                val diagSink = BridgeCallDiagSink()
                val dispatch = dispatchTiming()
                lastWebViewDiagSink = diagSink
                return try {
                    val rawResult = withContext(ActiveCallDeadlineContext(deadline, manualKey, sessionCheck) + diagSink) {
                        executor(url, method, formParams, overrideHeaders)
                    }
                    val result = rawResult?.takeIf { it.first != 0 }
                    val elapsedMs = System.currentTimeMillis() - startMs
                    var diagReason: String? = null
                    var diagMeta: String? = null
                    val zeroBody = if (rawResult != null && rawResult.first == 0) rawResult.second else null
                    if (!zeroBody.isNullOrBlank() && zeroBody.startsWith("[BRIDGE_DIAG:")) {
                        val closeIdx = zeroBody.indexOf(']')
                        if (closeIdx > 13) {
                            diagReason = zeroBody.substring(13, closeIdx).trim().takeIf { it.isNotEmpty() }
                            diagMeta = zeroBody.substring(closeIdx + 1).trim().takeIf { it.isNotEmpty() }
                        } else {
                            diagMeta = zeroBody
                        }
                    }
                    lastWebViewDiagReason = diagReason
                    if (!UserApiKeyAuthManager.platformHandlesChallengeAndRateLimit &&
                        diagReason in setOf("csrf_timeout", "csrf_net_err", "csrf_failed")
                    ) {
                        NetworkPolicyEngine.noteCsrfRefreshFailed()
                    }
                    // A renderer loss may follow a committed POST. Only a known pre-dispatch
                    // failure, with no contradicting bridge evidence, permits a second attempt.
                    if (result == null && diagSink.targetDispatched != true && diagReason != null && diagReason in setOf(
                            "csrf_timeout",
                            "csrf_net_err",
                            "csrf_failed",
                            "origin_lost",
                            "webview_not_ready",
                            "webview_not_ready_pre",
                            "webview_null",
                            "webview_null_pre",
                            "silent_blocked_during_verify",
                            "reply_session_sync_timeout",
                            "app_paused"
                        )
                    ) {
                        onPreSendFailure?.invoke(diagReason)
                    }
                    val isLocalSyntheticPause = (result != null && isLocalPausedVerificationResponse(result.second)) ||
                        (diagSink.targetDispatched != true && result === localCooldownResponse) ||
                        diagReason == "session_check" ||
                        diagReason == "silent_blocked_during_verify" ||
                        diagReason == "app_paused"
                    val isExpectedOtpRedirect = result?.first == 302 && url.contains("/session/otp/", ignoreCase = true)
                    val isExpectedUnsupportedMessageBus = result?.first == 404 &&
                        url.contains("/message-bus/", ignoreCase = true) &&
                        !looksLikeCloudflareChallenge(result.second)
                    val rejectedTiming = isSilentTiming && (result?.first == 403 || result?.first == 429)
                    if (diagSink.csrfMode == "shared" && diagSink.targetDispatched == false) {
                        // One wire sample belongs to the refresh owner. Still report
                        // each blocked operation without counting the same HTTP failure twice.
                        LinDoDiagnosticLogger.info(
                            DiagnosticCategory.NETWORK, "SharedCsrf",
                            platformCopy("会话凭证预请求失败，未发出操作", "Yêu cầu chuẩn bị thông tin phiên thất bại, chưa gửi thao tác"),
                            "operation=$method ${LinDoDiagnosticLogger.normalizePathForTelemetry(url)} " +
                                "sharedStatus=${result?.first ?: 0} ${diagSink.formatCompactMeta()}"
                        )
                    } else if ((!isSilentTiming || rejectedTiming) && !isLocalSyntheticPause && !isExpectedOtpRedirect &&
                        !isExpectedUnsupportedMessageBus && (result == null || !isExpectedResponse(result.first, result.second))) {
                        val cleanSnippet = when {
                            result != null -> result.second.removePrefix(CF_MITIGATED_CHALLENGE_PREFIX)
                            zeroBody != null && !zeroBody.startsWith("[BRIDGE_DIAG:") -> zeroBody
                            else -> null
                        }
                        val latestWin = CookieSentinel.resolveWinningCookies(targetHost = "linux.do")
                        if (diagSink.cfTag.isNullOrBlank()) {
                            diagSink.cfTag = LinDoDiagnosticLogger.secretTag("cf", latestWin["cf_clearance"]?.value)
                        }
                        if (diagSink.tTag.isNullOrBlank()) {
                            diagSink.tTag = LinDoDiagnosticLogger.secretTag(
                                "t",
                                latestWin["_t"]?.value?.takeUnless { it == "demo_session_token" }
                            )
                        }
                        if (diagSink.hasRt == null) {
                            diagSink.hasRt = latestWin["_rt"]?.value?.isNotBlank() == true
                        }
                        if (diagSink.csrfMode.isNullOrBlank()) {
                            diagSink.csrfMode = if (!cachedCsrfToken.isNullOrBlank()) "cached" else "none"
                        }
                        if (diagSink.refPath.isNullOrBlank()) {
                            diagSink.refPath = LinDoDiagnosticLogger.normalizePathForTelemetry(extractSafeRefererPath(overrideHeaders))
                        }
                        if (diagSink.isBackground == null) {
                            diagSink.isBackground = overrideHeaders["Discourse-Background"].equals("true", ignoreCase = true)
                        }
                        val preflight = diagSink.responseSource == "csrf"
                        val discourseErrTag = run {
                            val code = result?.first ?: 0
                            val snippet = cleanSnippet?.trim().orEmpty()
                            when {
                                code !in setOf(401, 403, 404, 422) || snippet.isEmpty() || looksLikeCloudflareChallenge(snippet) -> null
                                snippet.contains("BAD CSRF", ignoreCase = true) ||
                                    snippet.contains("Invalid Authenticity Token", ignoreCase = true) -> "discourseErr=bad_csrf"
                                snippet.startsWith("{") -> {
                                    val et = runCatching {
                                        (json.parseToJsonElement(snippet) as? JsonObject)?.get("error_type")?.jsonPrimitive?.contentOrNull
                                    }.getOrNull()?.trim()?.takeIf { it.matches(Regex("[A-Za-z0-9_.-]{1,40}")) }
                                    et?.let { "discourseErr=$it" }
                                }
                                else -> null
                            }
                        }
                        val combinedMeta = listOfNotNull(
                            if (preflight) "operation=$method ${LinDoDiagnosticLogger.normalizePathForTelemetry(url)}" else null,
                            sessionCheck?.let { "sessionCheck=$it" },
                            diagSink.formatCompactMeta().takeIf { it.isNotBlank() },
                            discourseErrTag,
                            "challengeBody=true".takeIf { looksLikeCloudflareChallenge(cleanSnippet) },
                            diagMeta
                        ).joinToString(" | ").takeIf { it.isNotBlank() }
                        LinDoDiagnosticLogger.recordHttpFailure(
                            method = if (preflight) "GET" else method,
                            url = if (preflight) "https://linux.do/session/csrf.json" else url,
                            statusCode = result?.first ?: 0,
                            transport = "WebView",
                            routeAtStart = routeAtStart,
                            dispatch = dispatch,
                            inferredChallenge = looksLikeCloudflareChallenge(result?.second),
                            rateLimitReset = diagSink.rateLimitReset,
                            elapsedMs = elapsedMs,
                            cfMitigated = if (diagSink.challengeHeader) "challenge" else null,
                            cfRay = diagSink.cfRay,
                            responseSnippet = cleanSnippet,
                            failureReason = diagReason,
                            diagnosticMeta = combinedMeta,
                            retryAfter = diagSink.retryAfter,
                            server = diagSink.server
                        )
                    } else if (!isLocalSyntheticPause && result != null && (!isSilentTiming || result.first in 200..299)) {
                        LinDoDiagnosticLogger.recordHttpObservation(
                            method = method,
                            url = url,
                            statusCode = result.first,
                            elapsedMs = elapsedMs,
                            transport = "WebView",
                            isChallenge = diagSink.challengeHeader,
                            dispatch = dispatch,
                            background = overrideHeaders["Discourse-Background"].equals("true", ignoreCase = true)
                        )
                    }
                    result
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (err: ApiMutationException) {
                    // Rejected before dispatch. Never convert it to an uncertain write.
                    throw err
                } catch (err: Exception) {
                    if (!isSilentTiming) {
                        LinDoDiagnosticLogger.recordHttpFailure(
                            method = method,
                            url = url,
                            statusCode = 0,
                            transport = "WebView",
                            elapsedMs = System.currentTimeMillis() - startMs,
                            routeAtStart = routeAtStart,
                            dispatch = dispatch,
                            diagnosticMeta = diagSink.formatCompactMeta(),
                            error = err
                        )
                    }
                    null
                }
            }
            val isSessionProbeUrl = url.contains("/session/current.json", ignoreCase = true)
            // Mutations need the browser session's CSRF token. Never retry a write through a second transport.
            if (!isReadMethod && UserApiKeyAuthManager.webViewHttpExecutor != null) {
                val writeResult = callWebView()
                // F2: status-aware — a 2xx write whose body mentions Turnstile must not falsify cf_clearance.
                val writeIsCfChallenge = writeResult != null && looksLikeCloudflareChallengeResponse(writeResult.first, writeResult.second)
                if (!UserApiKeyAuthManager.platformHandlesChallengeAndRateLimit) {
                    if (!isSilentTiming && writeResult?.first == 429) {
                        NetworkPolicyEngine.apiTokenBucket.onTrue429()
                        if (!writeIsCfChallenge && (!NetworkRecoveryPolicy.enabled || !isRateLimitedNow())) noteRateLimitHit()
                    }
                    if (writeIsCfChallenge && !isLocalPausedVerificationResponse(writeResult?.second)) {
                        if (isForegroundRequest) {
                            if (writeResult.first != 429) {
                                NetworkPolicyEngine.noteForegroundWriteChallenge()
                            }
                            noteChallengeHit(
                                status = writeResult.first,
                                dispatchedCf = cfAtDispatch,
                                verifyRoundAtDispatch = verifyRoundAtDispatch
                            )
                        } else {
                            noteBackgroundChallenge(
                                method,
                                url,
                                writeResult.first,
                                lastWebViewDiagSink,
                                mergedHeaders,
                                dispatchedCf = cfAtDispatch,
                                verifyRoundAtDispatch = verifyRoundAtDispatch
                            )
                        }
                    }
                } else if (writeIsCfChallenge && !isLocalPausedVerificationResponse(writeResult?.second)) {
                    if (!isForegroundRequest) {
                        // Android platform bridge intentionally skips background challenges; track them here so stale
                        // clearances are falsified and background notification drains pause instead of looping every ~4.6s.
                        noteBackgroundChallenge(
                            method,
                            url,
                            writeResult.first,
                            lastWebViewDiagSink,
                            mergedHeaders,
                            dispatchedCf = cfAtDispatch,
                            verifyRoundAtDispatch = verifyRoundAtDispatch
                        )
                    } else if (writeResult.first != 429 &&
                        NetworkPolicyEngine.verifyCoordinator.lastPassedRound() == verifyRoundAtDispatch
                    ) {
                        val currentCf = CookieSentinel.resolveWinningCookies(targetHost = "linux.do")["cf_clearance"]?.value
                        if (cfAtDispatch != null && (currentCf == null || currentCf == cfAtDispatch)) {
                            CfClearanceAuthority.noteChallenged(cfAtDispatch)
                        }
                        NetworkPolicyEngine.noteForegroundWriteChallenge()
                        ScreenTrackEngine.pauseAndDropForSiteVerification()
                    }
                }
                if (!writeIsCfChallenge && writeResult != null && isSuccessfulApiResponse(writeResult.first, writeResult.second)) {
                    if (!UserApiKeyAuthManager.platformHandlesChallengeAndRateLimit && !isSilentTiming) {
                        NetworkPolicyEngine.apiTokenBucket.onSuccess2xx()
                    }
                    challengeBlockedUntilMs.set(0L)
                    challenge429Streak.set(0)
                    NetworkPolicyEngine.timeoutBlackholeDetector.noteHealthyResponse()
                    if (!NetworkPolicyEngine.cf429Classifier.isBackingOffOrHasPendingRead() &&
                        (!isSilentTiming || !NetworkPolicyEngine.verifyCoordinator.hasUnresolvedIneffectiveClearance())
                    ) {
                        val currentCf = CookieSentinel.resolveWinningCookies(targetHost = "linux.do")["cf_clearance"]?.value
                        if (!isSilentTiming && isForegroundRequest) {
                            NetworkPolicyEngine.cf429Classifier.reset()
                            CfClearanceAuthority.rehabilitateSoft429IfConfirmed(currentCf ?: cfAtDispatch)
                        }
                        NetworkPolicyEngine.verifyCoordinator.resetOnHealthyResponse()
                        NetworkPolicyEngine.clearVerifyAttentionAndSnooze()
                        CfClearanceAuthority.confirmHealthy(currentCf)
                    }
                    NetworkPolicyEngine.backgroundChallengeTracker.noteHealthyResponse(isWrite = true)
                    clearBackgroundChallengeCooldown(force = true)
                } else if (!isSessionProbeUrl &&
                    !NetworkPolicyEngine.isLogoutExemptFromSessionRecovery(method, url) &&
                    writeResult != null &&
                    isDiscourseNotLoggedInResponse(writeResult.first, writeResult.second)
                ) {
                    if (entrySessionGen == UserApiKeyAuthManager.sessionGeneration) {
                        scheduleAuthVerificationIfNeeded()
                    }
                }
                return@withContext writeResult?.takeIf {
                    preserveFailure || isSuccessfulApiResponse(it.first, it.second)
                }
            }

            // 只要平台已挂载同源 WebView 通道（Android / macOS），所有请求一律走 WebView 通道；
            // 当 Rust BridgeEngine 已托管单轨策略与 AttemptBudget 时外层不再叠加二次重试（防 2x2=4x 重试风暴）。
            val maxReadAttempts = if (isReadMethod && isForegroundRequest && !connectionProbe && !rustBridgeOwnsPolicy) 2 else 1
            var firstBrowserResult: Pair<Int, String>? = null
            if (UserApiKeyAuthManager.webViewHttpExecutor != null) {
                for (attempt in 0 until maxReadAttempts) {
                    if (attempt > 0 && !allowReadRetry()) break
                    val rateLimitEpochAtDispatch = rateLimitEpoch.get()
                    var candidate = callWebView()
                    if (candidate != null && !isSessionProbeUrl && isDiscourseNotLoggedInResponse(candidate.first, candidate.second)) {
                        if (entrySessionGen != UserApiKeyAuthManager.sessionGeneration) return@withContext null
                        scheduleAuthVerificationIfNeeded(passive = !isForegroundRequest && isAuthOnlyReadUrl(url))
                        if (!rustBridgeOwnsPolicy && !connectionProbe && isReadMethod &&
                            mergedHeaders.containsKey("Discourse-Logged-In") &&
                            !isAuthOnlyReadUrl(url) && allowReadRetry()
                        ) {
                            val guestHeaders = mergedHeaders.toMutableMap().apply { remove("Discourse-Logged-In") }
                            val strippedRetry = callWebView(guestHeaders)
                            // Keep the original auth error for restricted topics, but never discard
                            // a real 429 from the second request or retry it as a login failure.
                            if (strippedRetry != null && (isExpectedResponse(strippedRetry.first, strippedRetry.second) ||
                                    (NetworkRecoveryPolicy.enabled && strippedRetry.first == 429))) {
                                candidate = strippedRetry
                            }
                        }
                    }
                    // F2: status-aware — only 403/429/503 (or a cf-mitigated tagged body) is a challenge, never a 2xx.
                    val candidateIsCfChallenge = candidate != null && looksLikeCloudflareChallengeResponse(candidate.first, candidate.second)
                    if (!UserApiKeyAuthManager.platformHandlesChallengeAndRateLimit) {
                        if (candidate?.first == 429) {
                            NetworkPolicyEngine.apiTokenBucket.onTrue429()
                            if (!candidateIsCfChallenge && !isLocalPausedVerificationResponse(candidate.second)) {
                                val explicitWaitMs = NetworkPolicyEngine.serverRetryAfterMillis(null, bodyText = candidate.second)
                                if (explicitWaitMs != null &&
                                    shouldRecordGlobalServerRateLimit(isReadMethod, !isForegroundRequest, false, candidate.second)
                                ) {
                                    recordServerRateLimit(null, candidate.second)
                                } else if (!NetworkRecoveryPolicy.enabled || !isRateLimitedNow()) {
                                    noteRateLimitHit()
                                }
                            } else if (!candidateIsCfChallenge && (!NetworkRecoveryPolicy.enabled || !isRateLimitedNow())) {
                                noteRateLimitHit()
                            }
                        }
                        if (candidateIsCfChallenge && !isLocalPausedVerificationResponse(candidate?.second)) {
                            if (isForegroundRequest) {
                                noteChallengeHit(
                                    status = candidate.first,
                                    dispatchedCf = cfAtDispatch,
                                    verifyRoundAtDispatch = verifyRoundAtDispatch
                                )
                            } else {
                                noteBackgroundChallenge(
                                    method,
                                    url,
                                    candidate.first,
                                    lastWebViewDiagSink,
                                    mergedHeaders,
                                    dispatchedCf = cfAtDispatch,
                                    verifyRoundAtDispatch = verifyRoundAtDispatch
                                )
                            }
                        }
                    } else {
                        if (candidate?.first == 429 && !candidateIsCfChallenge && !isLocalPausedVerificationResponse(candidate.second)) {
                            val explicitWaitMs = NetworkPolicyEngine.serverRetryAfterMillis(null, bodyText = candidate.second)
                            if (explicitWaitMs != null &&
                                shouldRecordGlobalServerRateLimit(isReadMethod, !isForegroundRequest, false, candidate.second)
                            ) {
                                recordServerRateLimit(null, candidate.second)
                            }
                        }
                        if (candidateIsCfChallenge && !isLocalPausedVerificationResponse(candidate?.second)) {
                            if (!isForegroundRequest) {
                                noteBackgroundChallenge(
                                    method,
                                    url,
                                    candidate.first,
                                    lastWebViewDiagSink,
                                    mergedHeaders,
                                    dispatchedCf = cfAtDispatch,
                                    verifyRoundAtDispatch = verifyRoundAtDispatch
                                )
                            } else if (candidate.first != 429 &&
                                NetworkPolicyEngine.verifyCoordinator.lastPassedRound() == verifyRoundAtDispatch
                            ) {
                                val currentCf = CookieSentinel.resolveWinningCookies(targetHost = "linux.do")["cf_clearance"]?.value
                                if (cfAtDispatch != null && (currentCf == null || currentCf == cfAtDispatch)) {
                                    CfClearanceAuthority.noteChallenged(cfAtDispatch)
                                }
                                ScreenTrackEngine.pauseAndDropForSiteVerification()
                            }
                        }
                    }
                    if (candidate != null && isExpectedResponse(candidate.first, candidate.second)) {
                        if (!UserApiKeyAuthManager.platformHandlesChallengeAndRateLimit) {
                            NetworkPolicyEngine.apiTokenBucket.onSuccess2xx()
                        }
                        challenge429Streak.set(0)
                        val hadPending429Read = isForegroundRequest && isReadMethod && classifier.hasPendingRead()
                        val confirmed429Read = if (isForegroundRequest && isReadMethod &&
                            entrySessionGen == UserApiKeyAuthManager.sessionGeneration &&
                            rateLimitEpochAtDispatch == currentRateLimitEpoch()
                        ) {
                            classifier.confirm(challengeReadKey(entrySessionGen, method, url), manualRetry = manualKey != null)
                        } else {
                            false
                        }
                        if (hadPending429Read && confirmed429Read && !NetworkPolicyEngine.hasUnresolvedForegroundWriteChallenge()) {
                            val liveCf = CookieSentinel.resolveWinningCookies(targetHost = "linux.do")["cf_clearance"]?.value
                            CfClearanceAuthority.rehabilitateSoft429IfConfirmed(liveCf ?: cfAtDispatch)
                        }
                        NetworkPolicyEngine.timeoutBlackholeDetector.noteHealthyResponse()
                        val hasIneffectiveBreaker =
                            NetworkPolicyEngine.verifyCoordinator.hasUnresolvedIneffectiveClearance()
                        val cfSnap = CfClearanceAuthority.snapshot()
                        val hasChallengedClearance =
                            (cfSnap.challenged != null && !cfSnap.hasHealthyIncumbent) ||
                                NetworkPolicyEngine.hasUnresolvedForegroundWriteChallenge()
                        if (!hasIneffectiveBreaker && !hasChallengedClearance &&
                            !NetworkPolicyEngine.cf429Classifier.isBackingOffOrHasPendingRead()) {
                            NetworkPolicyEngine.verifyCoordinator.resetOnHealthyResponse()
                            if (!NetworkPolicyEngine.isProactiveVerifySnoozed() &&
                                (cfSnap.hasHealthyIncumbent || isForegroundRequest)
                            ) {
                                NetworkPolicyEngine.clearVerifyAttentionAndSnooze()
                            } else if (isForegroundRequest) {
                                NetworkPolicyEngine.clearVerifyAttentionUiPreservingSnooze()
                            }
                        }
                        NetworkPolicyEngine.backgroundChallengeTracker.noteHealthyResponse(isWrite = false)
                        if (isForegroundRequest) {
                            clearBackgroundChallengeCooldown(force = false)
                            if (isReadMethod) {
                                clearServerRateLimitOnHealthyRead(rateLimitEpochAtDispatch)
                            } else if (!NetworkRecoveryPolicy.enabled) {
                                rateLimitedUntilMs.set(0L)
                            }
                            UserPresenceService.recordSuccessfulForegroundRequest()
                        }
                        return@withContext candidate
                    }
                    if (candidate != null) {
                        firstBrowserResult = candidate
                    }
                    val retryable = (candidate == null && lastWebViewDiagReason != "app_paused") || (
                        candidate != null &&
                        candidate.first in setOf(429, 502, 503, 504) &&
                            !looksLikeCloudflareChallenge(candidate.second)
                    )
                    if (!retryable ||
                        attempt >= maxReadAttempts - 1 ||
                        !attemptBudget.canRetryTransient() ||
                        deadline.isExpired() ||
                        (NetworkRecoveryPolicy.enabled && candidate?.first == 429)
                    ) break
                    attemptBudget.consumeTransient()
                    if (candidate == null) {
                        try {
                            UserApiKeyAuthManager.onPrepareManualRecovery?.invoke()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Throwable) {
                        }
                    }
                    val backoffMs = if (candidate?.first == 429) 1_200L else (320L shl attempt.coerceAtMost(2))
                    if (backoffMs > 0L && !deadline.isExpired()) {
                        kotlinx.coroutines.delay(backoffMs.coerceAtMost(deadline.remainingMs()))
                    }
                }
                return@withContext if (preserveFailure) firstBrowserResult else null
            }

            fun decorateOkHttpChallengeBody(
                status: Int,
                headers: Headers,
                rawBody: String
            ): Triple<String, String?, String?> {
                val cfMitigated = headers["cf-mitigated"]
                val cfRay = headers["cf-ray"]
                val taggedBody = if (
                    status != 429 &&
                    cfMitigated?.contains("challenge", ignoreCase = true) == true &&
                    !rawBody.startsWith(CF_MITIGATED_CHALLENGE_PREFIX)
                ) {
                    "$CF_MITIGATED_CHALLENGE_PREFIX$rawBody"
                } else {
                    rawBody
                }
                return Triple(taggedBody, cfMitigated, cfRay)
            }

            var lastResponse: Pair<Int, String>? = null
            for (attempt in 0 until maxReadAttempts) {
                if (attempt > 0 && !allowReadRetry()) break
                val attemptStartMs = System.currentTimeMillis()
                val attemptRoute = EchRoutingPolicy.snapshot
                val rateLimitEpochAtDispatch = rateLimitEpoch.get()
                try {
                    val cfTlsBoundCookies = setOf("cf_clearance", "__cf_bm", "_cfuvid", "cf_chl_rc_i", "cf_chl_rc_ni")
                    fun currentSafeCookieHeader(): String = CookieSentinel.resolveWinningCookies(targetHost = "linux.do")
                        .entries
                        .filterNot { it.key == "_t" && it.value.value == "demo_session_token" }
                        // 若当前平台存在 WebView，禁止将绑定了 Chromium TLS 指纹的 cf_clearance 放到 OkHttp 请求上发送，防止被 Cloudflare 判定指纹劫持而吊销
                        .filterNot { (UserApiKeyAuthManager.webViewHttpExecutor != null || UserApiKeyAuthManager.requireBrowserTransportOnly) && it.key in cfTlsBoundCookies }
                        .joinToString("; ") { "${it.key}=${it.value.value}" }
                    val requestHeaders = mergedHeaders.toMutableMap()
                    if (!hasWebCookie && !hasApiKey) {
                        requestHeaders.remove("Discourse-Logged-In")
                    }
                    UserApiKeyAuthManager.customUserAgent?.takeIf { it.isNotBlank() }?.let { ua ->
                        requestHeaders["User-Agent"] = ua
                        ClientHints.fromUserAgent(
                            ua,
                            productBrandOverride = UserApiKeyAuthManager.androidWebViewClientHintsBrand
                        ).forEach { (chKey, chVal) ->
                            requestHeaders.putIfAbsent(chKey, chVal)
                        }
                    }
                    val isMutation = !isReadMethod
                    if (isMutation && hasWebCookie && !requestHeaders.containsKey("X-CSRF-Token")) {
                        fetchCsrfTokenViaSharedClient(forceRefresh = false)?.let { requestHeaders["X-CSRF-Token"] = it }
                    }
                    val cookieHeader = currentSafeCookieHeader()
                    if (cookieHeader.isNotEmpty()) requestHeaders["Cookie"] = cookieHeader
                    var response = executeApiRequest(clientOverride, url, method, formParams, requestHeaders)
                    response.headers.getAll("Set-Cookie")?.forEach { setCookie ->
                        ingestSetCookieHeader(setCookie, domain = "linux.do")
                    }
                    var status = response.status.value
                    var (text, cfMitigated, cfRay) = decorateOkHttpChallengeBody(status, response.headers, response.bodyAsText())
                    if (!isSilentTiming && status == 429 && !NetworkRecoveryPolicy.enabled) noteRateLimitHit()
                    if (isForegroundRequest && status != 429 && looksLikeCloudflareChallengeResponse(status, text)) {
                        noteChallengeHit(
                            status = status,
                            dispatchedCf = cfAtDispatch,
                            verifyRoundAtDispatch = verifyRoundAtDispatch
                        )
                    }
                    if (isMutation && status in setOf(403, 422) && !looksLikeCloudflareChallenge(text) && text.contains("CSRF", ignoreCase = true) && hasWebCookie) {
                        val freshCsrf = fetchCsrfTokenViaSharedClient(forceRefresh = true)
                        if (!freshCsrf.isNullOrBlank()) {
                            requestHeaders["X-CSRF-Token"] = freshCsrf
                            val updatedCookieHeader = currentSafeCookieHeader()
                            if (updatedCookieHeader.isNotEmpty()) requestHeaders["Cookie"] = updatedCookieHeader
                            response = executeApiRequest(clientOverride, url, method, formParams, requestHeaders)
                            response.headers.getAll("Set-Cookie")?.forEach { setCookie ->
                                ingestSetCookieHeader(setCookie, domain = "linux.do")
                            }
                            status = response.status.value
                            val decorated = decorateOkHttpChallengeBody(status, response.headers, response.bodyAsText())
                            text = decorated.first
                            cfMitigated = decorated.second
                            cfRay = decorated.third
                            if (isForegroundRequest && status != 429 && looksLikeCloudflareChallengeResponse(status, text)) {
                                noteChallengeHit(
                                    status = status,
                                    dispatchedCf = cfAtDispatch,
                                    verifyRoundAtDispatch = verifyRoundAtDispatch
                                )
                            }
                        }
                    }
                    // 若携带 Discourse-Logged-In 头遭遇非 Cloudflare 403（例如 Cookie 过期被 Discourse check_xhr 拦截），
                    // 仅对允许游客访问的公开只读接口剥离该头重试一次，避免对鉴权接口（如 /notifications.json）连发必败请求触发 Cloudflare 429。
                    if (status == 403 && !looksLikeCloudflareChallenge(text) &&
                        requestHeaders.containsKey("Discourse-Logged-In") &&
                        method.equals("GET", true) &&
                        !connectionProbe && !isAuthOnlyReadUrl(url) && allowReadRetry()
                    ) {
                        if (!isSessionProbeUrl && isDiscourseNotLoggedInResponse(status, text)) {
                            scheduleAuthVerificationIfNeeded()
                        }
                        val guestHeaders = requestHeaders.toMutableMap().apply { remove("Discourse-Logged-In") }
                        val retryResponse = executeApiRequest(clientOverride, url, method, formParams, guestHeaders)
                        retryResponse.headers.getAll("Set-Cookie")?.forEach { setCookie ->
                            ingestSetCookieHeader(setCookie, domain = "linux.do")
                        }
                        val retryStatus = retryResponse.status.value
                        val retryDecorated = decorateOkHttpChallengeBody(retryStatus, retryResponse.headers, retryResponse.bodyAsText())
                        if (isForegroundRequest && retryStatus != 429 && looksLikeCloudflareChallengeResponse(retryStatus, retryDecorated.first)) {
                            noteChallengeHit(
                                status = retryStatus,
                                dispatchedCf = cfAtDispatch,
                                verifyRoundAtDispatch = verifyRoundAtDispatch
                            )
                        }
                        if (isExpectedResponse(retryStatus, retryDecorated.first) ||
                            (NetworkRecoveryPolicy.enabled && retryStatus == 429)) {
                            response = retryResponse
                            status = retryStatus
                            text = retryDecorated.first
                            cfMitigated = retryDecorated.second
                            cfRay = retryDecorated.third
                        }
                    }
                    if (!isSessionProbeUrl && isDiscourseNotLoggedInResponse(status, text)) {
                        scheduleAuthVerificationIfNeeded()
                    }
                    // Include a 429 returned by an authentication/CSRF recovery request as well (excluding background /topics/timings
                    // and action-only Discourse JSON write 429s that carry per-action 30m-24h cooldowns).
                    if (!isSilentTiming && status == 429 && NetworkRecoveryPolicy.enabled) {
                        recordHttpRateLimit(response.headers, text, isReadMethod, isBackground = !isForegroundRequest)
                    }
                    // 避免在已挂载 WebView 的平台上，用 OkHttp 缺少 cf_clearance 触发的 Cloudflare HTML 403 覆盖真实响应
                    val trimmedBody = text.removePrefix(CF_MITIGATED_CHALLENGE_PREFIX).trimStart()
                    val isHtmlChallenge403 = status == 403 &&
                        UserApiKeyAuthManager.webViewHttpExecutor != null &&
                        !trimmedBody.startsWith("{") && !trimmedBody.startsWith("[")
                    if (!isHtmlChallenge403) {
                        lastResponse = status to text
                    }
                    if (isSuccessfulApiResponse(status, text)) {
                        if (!isSilentTiming) {
                            LinDoDiagnosticLogger.recordHttpObservation(
                                method = method,
                                url = url,
                                statusCode = status,
                                elapsedMs = System.currentTimeMillis() - attemptStartMs,
                                transport = "OkHttp#${attempt + 1}",
                                isChallenge = false,
                                background = !isForegroundRequest
                            )
                        }
                        challenge429Streak.set(0)
                        val hadPending429Read = isForegroundRequest && isReadMethod && classifier.hasPendingRead()
                        val confirmed429Read = if (isForegroundRequest && isReadMethod &&
                            entrySessionGen == UserApiKeyAuthManager.sessionGeneration &&
                            rateLimitEpochAtDispatch == currentRateLimitEpoch()
                        ) {
                            classifier.confirm(challengeReadKey(entrySessionGen, method, url), manualRetry = manualKey != null)
                        } else {
                            false
                        }
                        if (hadPending429Read && confirmed429Read && !NetworkPolicyEngine.hasUnresolvedForegroundWriteChallenge()) {
                            val liveCf = CookieSentinel.resolveWinningCookies(targetHost = "linux.do")["cf_clearance"]?.value
                            CfClearanceAuthority.rehabilitateSoft429IfConfirmed(liveCf ?: cfAtDispatch)
                        }
                        if (isForegroundRequest) {
                            if (isReadMethod) {
                                clearServerRateLimitOnHealthyRead(rateLimitEpochAtDispatch)
                            } else if (!NetworkRecoveryPolicy.enabled) {
                                rateLimitedUntilMs.set(0L)
                            }
                            challengeBlockedUntilMs.set(0L)
                            UserPresenceService.recordSuccessfulForegroundRequest()
                        }
                        return@withContext status to text
                    }
                    if (!isSilentTiming || status == 403 || status == 429) {
                        val okWin = CookieSentinel.resolveWinningCookies(targetHost = "linux.do")
                        val okCfTag = LinDoDiagnosticLogger.secretTag("cf", okWin["cf_clearance"]?.value)
                        val okHasRt = okWin["_rt"]?.value?.isNotBlank() == true
                        val okCsrfMode = when {
                            requestHeaders.containsKey("X-CSRF-Token") -> "fetched"
                            !cachedCsrfToken.isNullOrBlank() -> "cached"
                            else -> "none"
                        }
                        val okRef = LinDoDiagnosticLogger.normalizePathForTelemetry(extractSafeRefererPath(requestHeaders))
                        val okRetryAfter = response.headers["Retry-After"]
                        val okServer = response.headers["Server"]
                        val okMeta = "cf=$okCfTag rt=$okHasRt csrf=$okCsrfMode retryAfter=${okRetryAfter?.ifBlank { null } ?: "none"} ref=$okRef bg=${!isForegroundRequest}"
                        LinDoDiagnosticLogger.recordHttpFailure(
                            method = method,
                            url = url,
                            statusCode = status,
                            transport = "OkHttp#${attempt + 1}",
                            elapsedMs = System.currentTimeMillis() - attemptStartMs,
                            cfMitigated = cfMitigated,
                            inferredChallenge = looksLikeCloudflareChallenge(text),
                            routeAtStart = attemptRoute,
                            rateLimitReset = response.headers.rateLimitReset,
                            cfRay = cfRay,
                            responseSnippet = trimmedBody,
                            diagnosticMeta = okMeta,
                            retryAfter = okRetryAfter,
                            server = okServer
                        )
                    }
                    if (NetworkRecoveryPolicy.enabled && status == 429) return@withContext if (preserveFailure) status to text else null
                    if (looksLikeCloudflareChallenge(text) || status in listOf(404, 410) || (status == 403 && !isHtmlChallenge403)) {
                        break
                    }
                    if (status in 500..599 && attempt < maxReadAttempts - 1) {
                        evictHttpConnectionPools()
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (err: Exception) {
                    if (!isSilentTiming) {
                        LinDoDiagnosticLogger.recordHttpFailure(
                            method = method,
                            url = url,
                            statusCode = 0,
                            transport = "OkHttp#${attempt + 1}",
                            elapsedMs = System.currentTimeMillis() - attemptStartMs,
                            error = err
                        )
                    }
                    evictHttpConnectionPools()
                }
                if (attempt < maxReadAttempts - 1) {
                    val backoffMs = if (lastResponse?.first == 429) 1200L else 350L * (attempt + 1)
                    kotlinx.coroutines.delay(backoffMs)
                }
            }
            val browserResult = firstBrowserResult ?: callWebView()
            if (browserResult != null && isSuccessfulApiResponse(browserResult.first, browserResult.second)) {
                if (isForegroundRequest) UserPresenceService.recordSuccessfulForegroundRequest()
                return@withContext browserResult
            }

            if (preserveFailure) {
                val candidates = listOfNotNull(browserResult, lastResponse)
                candidates.firstOrNull { looksLikeCloudflareChallengeResponse(it.first, it.second) }
                    ?: candidates.firstOrNull {
                        val stripped = it.second.removePrefix(CF_MITIGATED_CHALLENGE_PREFIX).trimStart()
                        stripped.startsWith("{") || stripped.startsWith("[")
                    }
                    ?: candidates.firstOrNull()
            } else {
                null
            }
        } finally {
            gatePermit?.release()
            if (incrementedForeground) {
                if (foregroundEnteredNetwork) {
                    lastForegroundRequestFinishedAtMs.set(System.currentTimeMillis())
                }
                inFlightForegroundApiCount.decrementAndGet()
            }
        }
    }

    /**
     * 静默无感兑换系统浏览器回调的 OTP 令牌（免打开 WebView 页面，从而规避整页 HTML 导航的 Cloudflare Turnstile 验证）：
     * - 先通过不跟随重定向的专用客户端获取 `/session/csrf.json` 与 `_forum_session`；
     * - 再 POST `/session/otp/$otp` 直接捕获服务端下发的 `_t` 会话 Cookie 并同步至系统 `CookieManager`；
     * - 若直连兑换成功返回 `true`（直接完成登录），若被拦截则返回 `false` 交由 WebView 兜底。
     */
    internal fun isOtpRejectedByServerHtml(body: String?): Boolean {
        if (body.isNullOrBlank()) return false
        return body.contains("Missing, invalid or expired token", ignoreCase = true) ||
            body.contains("incorrect_otp", ignoreCase = true) ||
            body.contains("page doesn't exist or is private", ignoreCase = true) ||
            body.contains("page doesn’t exist or is private", ignoreCase = true)
    }

    internal fun isOtpRejectedByDiscourse(statusCode: Int, body: String?): Boolean {
        if (looksLikeCloudflareChallenge(body.orEmpty())) return false
        if (isOtpRejectedByServerHtml(body)) return true
        if (statusCode in setOf(400, 404, 410, 422)) {
            if (body.orEmpty().contains("BAD CSRF", ignoreCase = true)) return false
            return true
        }
        return false
    }

    /**
     * 主动导入凭证或 OTP 兑换后的轻量会话确认：只探测 `/session/current.json`，不在登录瞬间并发拉取 `/u/{username}.json`、
     * `/u/{username}/summary.json` 与 `/notifications.json`，从根源消除“刚登录即触发 Cloudflare 突发盾”的问题。
     */
    private suspend fun confirmAuthenticatedSessionQuietly(manualImport: Boolean = false): UserFullProfileSummary? = withContext(Dispatchers.IO) {
        val headers = emptyMap<String, String>()
        val proof = AuthCheck(authCheckKey())
        val cachedAccount = UserApiKeyAuthManager.currentUser
        val existingProfile = UserApiKeyAuthManager.fullProfileCache

        var sessionRes = executeHttp(
            url = "https://linux.do/session/current.json",
            sessionCheck = if (manualImport) "manual" else "otp",
            extraHeaders = headers,
            preserveFailure = true
        ) ?: return@withContext null

        if (isConfirmedDiscourseUnauthenticatedSessionResponse(sessionRes.first, sessionRes.second)) {
            if (manualImport) return@withContext null
            kotlinx.coroutines.delay(350L)
            runCatching { SavedAccounts.refreshBrowserCookies?.invoke() }
            sessionRes = executeHttp(
                url = "https://linux.do/session/current.json",
                sessionCheck = "otp-confirm",
                extraHeaders = headers,
                preserveFailure = true
            ) ?: return@withContext null
        }

        val sessionStatus = sessionRes.first
        val sessionBody = sessionRes.second.removePrefix(CF_MITIGATED_CHALLENGE_PREFIX)
        val sessionTrimmed = sessionBody.trimStart()
        if (sessionStatus !in 200..299 ||
            looksLikeCloudflareChallenge(sessionRes.second) ||
            !sessionTrimmed.startsWith("{")
        ) {
            return@withContext null
        }

        val sessionRoot = runCatching { json.parseToJsonElement(sessionTrimmed).jsonObject }.getOrNull()
            ?: return@withContext null
        val cu = sessionRoot["current_user"] as? JsonObject ?: return@withContext null

        val uname = cu["username"]?.jsonPrimitive?.contentOrNull?.takeIf {
            it.isNotBlank() && it != "linuxdo_user"
        } ?: return@withContext null

        val serverId = cu["id"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 }
        val sameCachedUser = cachedAccount?.matchesIdentity(serverId, uname) == true
        val sameProfile = existingProfile?.takeIf {
            it.username.equals(uname, ignoreCase = true) && (serverId == null || it.id == serverId)
        }

        val userId = serverId
            ?: sameProfile?.id
            ?: (if (sameCachedUser) cachedAccount?.userId else null)
            ?: 0
        val displayName = if ("name" in cu) {
            LinuxDoSiteRules.sanitizeNullableJsonText(cu["name"]?.jsonPrimitive?.contentOrNull) ?: uname
        } else {
            LinuxDoSiteRules.sanitizeNullableJsonText(sameProfile?.displayName)
                ?: (if (sameCachedUser) LinuxDoSiteRules.sanitizeNullableJsonText(cachedAccount?.displayName) else null)
                ?: uname
        }
        val rawSessionTpl = LinuxDoSiteRules.sanitizeNullableJsonText(cu["avatar_template"]?.jsonPrimitive?.contentOrNull).orEmpty()
        val avatarUrl = when {
            rawSessionTpl.isNotBlank() -> LinuxDoSiteRules.resolveUrl(rawSessionTpl)
            !sameProfile?.avatarTemplate.isNullOrBlank() -> sameProfile?.avatarTemplate.orEmpty()
            sameCachedUser -> cachedAccount?.avatarTemplate.orEmpty()
            else -> ""
        }
        val animatedAvatar = if ("animated_avatar" in cu) {
            LinuxDoSiteRules.resolveAnimatedAvatarUrl(cu["animated_avatar"]?.jsonPrimitive?.contentOrNull)
        } else {
            LinuxDoSiteRules.resolveAnimatedAvatarUrl(sameProfile?.animatedAvatar)
                ?: if (sameCachedUser) LinuxDoSiteRules.resolveAnimatedAvatarUrl(cachedAccount?.animatedAvatar) else null
        }
        val trustLevel = cu["trust_level"]?.jsonPrimitive?.intOrNull
            ?: sameProfile?.trustLevel
            ?: (if (sameCachedUser) cachedAccount?.trustLevel else null)
            ?: 1
        val title = if ("title" in cu) {
            LinuxDoSiteRules.sanitizeNullableJsonText(cu["title"]?.jsonPrimitive?.contentOrNull).orEmpty()
        } else {
            LinuxDoSiteRules.sanitizeNullableJsonText(sameProfile?.title)
                ?: (if (sameCachedUser) LinuxDoSiteRules.sanitizeNullableJsonText(cachedAccount?.userTitle) else null).orEmpty()
        }
        synchronized(sessionReseedGuard) {
            if (!proof.current() || (manualImport && !matchesCurrentOrRotatedAuthKey(proof.key, forSessionProbe = true))) return@withContext null
            noteConfirmedLogin(explicit = true)
        }
        NotificationReadCoordinator.ensureOwner(uname)
        UserApiKeyAuthManager.recordWebSessionLogin(
            username = uname,
            displayName = displayName.ifBlank { uname },
            avatarUrl = avatarUrl,
            trustLevel = trustLevel,
            userId = userId,
            animatedAvatar = animatedAvatar,
            userTitle = title,
            canUseTemplates = cu["can_use_templates"]?.jsonPrimitive?.booleanOrNull
        )

        val sessionUnread = resolveSessionBadges(cu)
        val cachedDistinctCount = getCachedUserBadges(uname)?.distinctBy { it.id }?.size ?: 0
        val summary = UserFullProfileSummary(
            id = userId,
            username = uname,
            displayName = displayName.ifBlank { uname },
            avatarTemplate = avatarUrl,
            animatedAvatar = animatedAvatar,
            trustLevel = trustLevel,
            title = title,
            bioExcerpt = sameProfile?.bioExcerpt.orEmpty(),
            primaryGroupName = sameProfile?.primaryGroupName,
            admin = sameProfile?.admin ?: false,
            moderator = sameProfile?.moderator ?: false,
            createdAtText = sameProfile?.createdAtText.orEmpty(),
            daysVisited = sameProfile?.daysVisited ?: 0,
            reportedDaysVisited = sameProfile?.reportedDaysVisited,
            communityScore = sameProfile?.communityScore,
            timeReadSeconds = sameProfile?.timeReadSeconds ?: 0,
            recentTimeReadSeconds = sameProfile?.recentTimeReadSeconds ?: 0,
            topicsEntered = sameProfile?.topicsEntered ?: 0,
            postsReadCount = sameProfile?.postsReadCount ?: 0,
            likesReceived = sameProfile?.likesReceived ?: 0,
            likesGiven = sameProfile?.likesGiven ?: 0,
            topicCount = sameProfile?.topicCount ?: 0,
            postCount = sameProfile?.postCount ?: 0,
            badgeCount = maxOf(sameProfile?.badgeCount ?: 0, cachedDistinctCount),
            unreadNotifications = sessionUnread,
            location = sameProfile?.location.orEmpty(),
            websiteName = sameProfile?.websiteName.orEmpty(),
            websiteUrl = sameProfile?.websiteUrl.orEmpty(),
            statusText = sameProfile?.statusText.orEmpty(),
            badges = sameProfile?.badges ?: emptyList(),
            flair = sameProfile?.flair ?: FlairInfo()
        )
        UserApiKeyAuthManager.fullProfileCache = summary
        noteConfirmedLogin()
        summary
    }

    suspend fun redeemOtpSilently(
        otp: String,
        onSessionAccepted: (() -> Unit)? = null,
        onOtpRejected: (() -> Unit)? = null,
        onSiteChallenge: (() -> Unit)? = null
    ): Boolean = withContext(Dispatchers.IO) {
        if (NetworkRecoveryPolicy.enabled && isRateLimitedNow()) {
            LinDoDiagnosticLogger.warn(DiagnosticCategory.AUTH, "BrowserAuth", "OTP exchange deferred during rate limit")
            return@withContext false
        }
        if (otp.isBlank()) {
            if (!UserApiKeyAuthManager.getApiKey().isNullOrBlank()) {
                val epochBefore = UserApiKeyAuthManager.authStateNotifyEpoch
                val profile = fetchCurrentUserProfile()
                if (profile != null || UserApiKeyAuthManager.isAuthorized()) {
                    UserApiKeyAuthManager.persistSessionQuietly()
                    if (UserApiKeyAuthManager.authStateNotifyEpoch == epochBefore) {
                        UserApiKeyAuthManager.onAuthStateChanged?.invoke()
                    }
                    return@withContext true
                }
            }
            return@withContext false
        }

        val otpStartPassedRound = NetworkPolicyEngine.verifyCoordinator.lastPassedRound()
        val previousCookiesBeforeOtp = CookieSentinel.buildCookieHeader(targetHost = "linux.do", includeCloudflareCookies = true)
        suspend fun verifyAndFinalizeOtpSession(
            previousT: String,
            requireNewToken: Boolean = false,
            onConfirmedAccepted: (() -> Unit)? = null
        ): Boolean {
            fun readT() = CookieSentinel.resolveWinningCookies(targetHost = "linux.do")["_t"]?.value.orEmpty()
                .takeUnless { it == "demo_session_token" }.orEmpty()
            // 兑换响应后的 Cookie 同步是异步投递到 CookieIo 线程的：先同步拉取一次浏览器 Cookie 罐，
            // 仍未见 _t（或 opaque redirect 尚未看到新 _t）时短暂重试，杜绝“服务端已登录、App 却读不到 _t”的竞态。
            var currentT = readT()
            var syncAttempt = 0
            while ((currentT.isBlank() || (requireNewToken && currentT == previousT)) && syncAttempt < 4) {
                if (syncAttempt > 0) kotlinx.coroutines.delay(250L)
                runCatching { SavedAccounts.refreshBrowserCookies?.invoke() }
                currentT = readT()
                syncAttempt++
            }
            if (currentT.isBlank() || (requireNewToken && currentT == previousT)) {
                LinDoDiagnosticLogger.warn(
                    DiagnosticCategory.AUTH,
                    "BrowserAuth",
                    if (requireNewToken) "OTP opaque redirect did not produce a new _t after cookie sync"
                    else "OTP accepted by server but _t not visible after cookie sync"
                )
                return false
            }
            onConfirmedAccepted?.invoke()
            // C4: Sync the newly minted `_t` into Rust with `deferBrowserTSweep = true` BEFORE
            // `confirmAuthenticatedSessionQuietly()` (`GET /session/current.json`) so Rust never
            // sweeps the brand-new browser `_t` when starting from logged-out state.
            val liveCookieHeader = CookieSentinel.buildCookieHeader(targetHost = "linux.do", includeCloudflareCookies = true)
                .ifBlank { "_t=$currentT" }
            UserApiKeyAuthManager.onSyncCookieHeaderToPlatformSuspend?.invoke(liveCookieHeader, true)
            // Successful explicit redemption permits one new session check, even if the
            // browser kept the same valid token. A new challenge immediately pauses again.
            clearChallengeCooldown()
            // 新会话：清掉登录前（如切去系统浏览器授权期间）遗留的静默退避与循环熔断
            NetworkPolicyEngine.verifyCoordinator.resetOnSessionChange(otpStartPassedRound)
            val epochBefore = UserApiKeyAuthManager.authStateNotifyEpoch
            if (currentT == previousT) {
                val preservedApiKey = UserApiKeyAuthManager.getApiKey()
                val preservedCachedProfile = UserApiKeyAuthManager.fullProfileCache
                UserApiKeyAuthManager.fullProfileCache = null
                val profile = UserApiKeyAuthManager.withServerAuthInvalidationSuppressed {
                    confirmAuthenticatedSessionQuietly()
                }
                if (profile == null) {
                    if (!preservedApiKey.isNullOrBlank() && UserApiKeyAuthManager.getApiKey() != preservedApiKey) {
                        UserApiKeyAuthManager.restoreApiKeyQuietly(preservedApiKey)
                    }
                    if (UserApiKeyAuthManager.fullProfileCache == null && preservedCachedProfile != null && UserApiKeyAuthManager.isAuthorized()) {
                        UserApiKeyAuthManager.fullProfileCache = preservedCachedProfile
                    }
                    UserApiKeyAuthManager.onSyncCookieHeaderToPlatformSuspend?.invoke(previousCookiesBeforeOtp, false)
                    return false
                }
                UserApiKeyAuthManager.clearApiKeyQuietly()
                SavedAccounts.captureCurrent()
                UserApiKeyAuthManager.persistSessionQuietly()
                if (UserApiKeyAuthManager.authStateNotifyEpoch == epochBefore) {
                    UserApiKeyAuthManager.onAuthStateChanged?.invoke()
                }
                return true
            }
            UserApiKeyAuthManager.clearApiKeyQuietly()
            // A rotated session is a new login, not another retry of the blocked request.
            // Do not mistake the previous account's cached profile for confirmation, and never allow
            // a transient probe during OTP finalization to evict the newly minted session.
            UserApiKeyAuthManager.fullProfileCache = null
            val profile = UserApiKeyAuthManager.withServerAuthInvalidationSuppressed {
                confirmAuthenticatedSessionQuietly()
            }
            if (profile != null) {
                UserApiKeyAuthManager.lastAuthenticatedAtEpochMs = System.currentTimeMillis()
                SavedAccounts.captureCurrent()
            } else {
                UserApiKeyAuthManager.onSyncCookieHeaderToPlatformSuspend?.invoke(previousCookiesBeforeOtp, false)
            }
            UserApiKeyAuthManager.persistSessionQuietly()
            if (UserApiKeyAuthManager.authStateNotifyEpoch == epochBefore) {
                UserApiKeyAuthManager.onAuthStateChanged?.invoke()
            }
            return profile != null
        }

        try {
            val previousT = CookieSentinel.resolveWinningCookies(targetHost = "linux.do")["_t"]?.value
                ?.takeUnless { it == "demo_session_token" }
                .orEmpty()
            updateCsrfToken(null)
            runCatching { UserApiKeyAuthManager.onPrepareFreshAuthExchange?.invoke() }
            if (UserApiKeyAuthManager.webViewHttpExecutor != null) {
                val otpRes = executeHttp(
                    url = "https://linux.do/session/otp/${otp.trim()}",
                    method = "POST",
                    formParams = emptyMap(),
                    preserveFailure = true,
                    explicitAuthExchange = true
                )
                if (otpRes != null && isOtpRejectedByDiscourse(otpRes.first, otpRes.second)) {
                    onOtpRejected?.invoke()
                    LinDoDiagnosticLogger.warn(
                        DiagnosticCategory.AUTH,
                        "BrowserAuth",
                        "OTP rejected by server as invalid or expired (HTTP ${otpRes.first})"
                    )
                    return@withContext false
                }
                if (otpRes != null && otpRes.first in 200..399 && !looksLikeCloudflareChallenge(otpRes.second)) {
                    val isOpaqueRedirect = otpRes.first == 302 && otpRes.second.isEmpty()
                    if (!isOpaqueRedirect) {
                        // Non-opaque 2xx/3xx from Discourse: lock against OTP replay immediately.
                        onSessionAccepted?.invoke()
                        LinDoDiagnosticLogger.info(DiagnosticCategory.AUTH, "BrowserAuth", "OTP exchange accepted (HTTP ${otpRes.first})")
                    }
                    val finalized = verifyAndFinalizeOtpSession(
                        previousT = previousT,
                        requireNewToken = isOpaqueRedirect && previousT.isNotBlank(),
                        onConfirmedAccepted = if (isOpaqueRedirect) {
                            {
                                onSessionAccepted?.invoke()
                                LinDoDiagnosticLogger.info(DiagnosticCategory.AUTH, "BrowserAuth", "OTP opaque redirect confirmed with new _t")
                            }
                        } else null
                    )
                    if (finalized) completeQrLogin(otp)
                    return@withContext finalized
                }
                if (otpRes != null && looksLikeCloudflareChallenge(otpRes.second) &&
                    !isLocalPausedVerificationResponse(otpRes.second)) onSiteChallenge?.invoke()
                LinDoDiagnosticLogger.warn(
                    DiagnosticCategory.AUTH,
                    "BrowserAuth",
                    "OTP exchange not accepted (HTTP ${otpRes?.first ?: 0}, challenge=${otpRes != null && looksLikeCloudflareChallenge(otpRes.second)})"
                )
                return@withContext false
            }
            if (UserApiKeyAuthManager.requireBrowserTransportOnly) {
                return@withContext false
            }

            if (exchangeOtpSessionCookies(otp, otpExchangeClient, onOtpRejected, onSiteChallenge)) {
                onSessionAccepted?.invoke()
                val finalized = verifyAndFinalizeOtpSession(previousT)
                if (finalized) completeQrLogin(otp)
                return@withContext finalized
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            LinDoDiagnosticLogger.warn(DiagnosticCategory.AUTH, "BrowserAuth", "OTP exchange interrupted (${t.javaClass.simpleName})")
        }
        false
    }

    /**
     * 拉取线上话题列表：
     * - 支持 `latest.json`、`top.json`（含 `period=daily|weekly|monthly|yearly|all`）、`new.json`、`unread.json`、`read.json`
     * - 支持板块筛选 `/c/{slug}/{id}.json` 与标签筛选 `/tag/{tag}.json`
     * - 支持标准 Discourse 分页 `no_definitions=true&page={page}`
     */
    suspend fun fetchTopics(
        path: String = "latest.json",
        categoryId: Int? = null,
        page: Int = 0,
        tag: String? = null,
        topPeriod: String? = null,
        order: String? = null,
        background: Boolean = false
    ): List<TopicSummary> = fetchTopicsPage(path, categoryId, page, tag, topPeriod, order, background).topics

    data class TopicFeedPage(val topics: List<TopicSummary>, val hasMore: Boolean)

    internal val singlePostByFloorCache = java.util.concurrent.ConcurrentHashMap<String, PostItemModel>()
    private val customRangeTopCacheLock = Any()
    private val customRangeTopCache = LinkedHashMap<String, Pair<Long, TopicFeedPage>>()
    private const val CUSTOM_TOP_RANGE_CACHE_TTL_MS = 5 * 60_000L
    private val isoDateRegex = Regex("""^\d{4}-\d{2}-\d{2}$""")

    internal fun buildCustomRangeTopSearchQuery(
        afterDate: String,
        beforeDate: String,
        orderBy: String = "likes",
        categorySlug: String? = null,
        tag: String? = null
    ): String = LindoDiscourseClient.buildCustomRangeQuery(
        afterDate = afterDate,
        beforeDate = beforeDate,
        orderBy = orderBy,
        categorySlug = categorySlug,
        tag = tag
    ).getOrElse { throw IllegalArgumentException(it.message ?: "Invalid custom range date") }

    internal fun resolveCategorySearchSlug(categoryId: Int?): String? {
        if (categoryId == null || categoryId <= 0) return null
        val cat = findCategoryById(categoryId) ?: return categoryId.toString()
        return when {
            cat.hasServerParent && !cat.parentSlug.isNullOrBlank() && !cat.slug.contains("/") ->
                "${cat.parentSlug}:${cat.slug}"
            cat.slug.isNotBlank() -> cat.slug.replace('/', ':')
            else -> cat.id.toString()
        }
    }

    /**
     * `LD-091` 自定义日期区间热榜：基于 `/search.json?q=in:first+after:...+before:...+order:...` 聚合，
     * 强制携带 `Discourse-Background: true`、5 分钟内存缓存、429/挑战静默降级、游客态拦截零请求。
     */
    suspend fun fetchCustomRangeTopTopics(
        afterDate: String,
        beforeDate: String,
        orderBy: String = "likes",
        categorySlug: String? = null,
        tag: String? = null,
        page: Int = 1,
        nowMs: Long = System.currentTimeMillis(),
        forceRefresh: Boolean = false
    ): TopicFeedPage = withContext(Dispatchers.IO) {
        if (!UserApiKeyAuthManager.isAuthorized()) {
            throw ApiReadException(
                ApiFailureKind.Authentication,
                customMessage = LinDoNetworkCopy.GUEST_TOPIC_LOGIN_REQUIRED.text
            )
        }
        val query = runCatching {
            buildCustomRangeTopSearchQuery(
                afterDate = afterDate,
                beforeDate = beforeDate,
                orderBy = orderBy,
                categorySlug = categorySlug,
                tag = tag
            )
        }.getOrElse { return@withContext TopicFeedPage(emptyList(), false) }
        val safePage = page.coerceAtLeast(1)
        val cacheKey = "${UserApiKeyAuthManager.sessionGeneration}|$query|$safePage"
        if (!forceRefresh) {
            synchronized(customRangeTopCacheLock) {
                val cached = customRangeTopCache[cacheKey]
                if (cached != null && nowMs - cached.first <= CUSTOM_TOP_RANGE_CACHE_TTL_MS) {
                    return@withContext cached.second
                }
            }
        }

        val res = try {
            callDiscourse(
                "fetch_custom_range_top_topics",
                buildJsonObject {
                    put("afterDate", afterDate)
                    put("beforeDate", beforeDate)
                    put("orderBy", orderBy)
                    put("page", safePage)
                    put("background", true)
                    categorySlug?.takeIf { it.isNotBlank() }?.let { put("categorySlug", it) }
                    tag?.takeIf { it.isNotBlank() }?.let { put("tag", it) }
                }
            ).getOrNull() as? JsonObject
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } ?: return@withContext TopicFeedPage(emptyList(), false)

        val arr = res["topics"] as? JsonArray ?: return@withContext TopicFeedPage(emptyList(), false)
        val parsedPage = TopicFeedPage(
            topics = arr.mapNotNull { (it as? JsonObject)?.let(::mapDiscourseTopicSummary) },
            hasMore = res["hasMore"]?.jsonPrimitive?.booleanOrNull == true
        )

        synchronized(customRangeTopCacheLock) {
            customRangeTopCache[cacheKey] = nowMs to parsedPage
            while (customRangeTopCache.size > 60) {
                val eldest = customRangeTopCache.keys.firstOrNull() ?: break
                customRangeTopCache.remove(eldest)
            }
        }
        parsedPage
    }

    suspend fun fetchTopicsPage(
        path: String = "latest.json",
        categoryId: Int? = null,
        page: Int = 0,
        tag: String? = null,
        topPeriod: String? = null,
        order: String? = null,
        background: Boolean = false
    ): TopicFeedPage = withContext(Dispatchers.IO) {
        val sortMode = path.trimStart('/').substringBefore('?').removeSuffix(".json").lowercase()
        val cleanPage = page.coerceAtLeast(0)
        if (sortMode == "follow") {
            if (!UserApiKeyAuthManager.isAuthorized()) {
                throw ApiReadException(ApiFailureKind.Authentication)
            }
            val uname = UserApiKeyAuthManager.currentUser?.username?.takeIf {
                it.isNotBlank() && it != "linuxdo_user"
            } ?: fetchCurrentUserProfile(background = background)?.username?.takeIf {
                it.isNotBlank() && it != "linuxdo_user"
            } ?: throw ApiReadException(ApiFailureKind.Authentication)

            val cursorPrefix = "${uname.trim().lowercase()}:"
            val createdBefore = if (cleanPage == 0) {
                if (!background) {
                    followFeedCursors.keys.removeIf { it.startsWith(cursorPrefix) }
                }
                null
            } else {
                val cursor = followFeedCursors["$cursorPrefix$cleanPage"] ?: return@withContext TopicFeedPage(emptyList(), false)
                cursor.takeIf { it.isNotEmpty() }
            }
            if (!background) {
                markForegroundPriority(2_200L)
            }
            val res = callDiscourse(
                "fetch_topic_feed",
                buildJsonObject {
                    put("sort", "follow")
                    put("username", uname)
                    put("page", cleanPage)
                    put("background", background)
                    createdBefore?.let { put("createdBefore", it) }
                }
            )
            val root = res.getOrElse { throw discourseFailureToApiReadException(it, isBackground = background) } as? JsonObject
                ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
            val hasMore = root["hasMore"]?.jsonPrimitive?.booleanOrNull == true
            val nextCursor = root["nextCursor"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull
            val nextKey = "$cursorPrefix${cleanPage + 1}"
            if (!background) {
                if (hasMore && nextCursor != null) {
                    followFeedCursors[nextKey] = nextCursor
                } else {
                    followFeedCursors.remove(nextKey)
                }
            }
            val arr = root["topics"] as? JsonArray ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
            val topics = arr.mapNotNull { (it as? JsonObject)?.let(::mapDiscourseTopicSummary) }.filter { item ->
                val catOk = categoryId == null || item.categoryId == categoryId ||
                    findCategoryById(item.categoryId)?.parentId == categoryId
                val tagOk = tag.isNullOrBlank() || item.tags.any { it.equals(tag.trim(), ignoreCase = true) }
                catOk && tagOk
            }
            return@withContext TopicFeedPage(topics, hasMore)
        }

        var resolvedCategoryId = categoryId
        var resolvedCategorySlug: String? = null
        var resolvedParentSlug: String? = null
        if (categoryId != null) {
            var cat = findCategoryById(categoryId)
            if (cat != null && !cat.isVerifiedFromServer && syncedCategoriesSessionGen != UserApiKeyAuthManager.sessionGeneration) {
                val origParent = cat.parentId
                val origSubLabel = cat.subLabel
                runCatching { syncSiteCategories(background = false) }
                cat = findCategoryById(categoryId)
                    ?: origParent?.let { pid ->
                        subCategoriesByParentId[pid]?.firstOrNull { it.subLabel == origSubLabel }
                    }
            }
            if (cat != null && !cat.isVerifiedFromServer && cat.readRestricted) {
                val deniedReason = if (!UserApiKeyAuthManager.isAuthorized()) {
                    LinDoNetworkCopy.GUEST_CATEGORY_LOGIN_REQUIRED.text
                } else {
                    LinDoNetworkCopy.CATEGORY_TRUST_LEVEL_DENIED.text
                }
                throw ApiReadException(ApiFailureKind.PermissionDenied, customMessage = deniedReason)
            }
            if (cat != null) {
                resolvedCategoryId = cat.id
                if (cat.hasServerParent && !cat.parentSlug.isNullOrBlank() && !cat.slug.contains("/")) {
                    resolvedParentSlug = cat.parentSlug
                    resolvedCategorySlug = cat.slug
                } else if (cat.isVerifiedFromServer) {
                    resolvedCategorySlug = cat.slug
                }
            }
        }
        if (!background) {
            markForegroundPriority(2_200L)
        }
        val res = callDiscourse(
            "fetch_topic_feed",
            buildJsonObject {
                put("sort", sortMode.ifBlank { "latest" })
                put("page", cleanPage)
                put("background", background)
                resolvedCategoryId?.let { put("categoryId", it) }
                resolvedCategorySlug?.takeIf { it.isNotBlank() }?.let { put("categorySlug", it) }
                resolvedParentSlug?.takeIf { it.isNotBlank() }?.let { put("parentCategorySlug", it) }
                tag?.trim()?.takeIf { it.isNotEmpty() }?.let { put("tag", it) }
                topPeriod?.takeIf { it.isNotBlank() }?.let { put("topPeriod", it) }
                order?.trim()?.takeIf { it.isNotEmpty() }?.let { put("order", it) }
            }
        )
        val root = res.getOrElse { throw discourseFailureToApiReadException(it, isBackground = background) } as? JsonObject
            ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        val arr = root["topics"] as? JsonArray ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        val topics = arr.mapNotNull { (it as? JsonObject)?.let(::mapDiscourseTopicSummary) }
        val hasMore = root["hasMore"]?.jsonPrimitive?.booleanOrNull == true
        TopicFeedPage(topics, hasMore)
    }

    private fun hasNextTopicListPage(root: JsonObject, count: Int): Boolean {
        val list = root["topic_list"] as? JsonObject ?: return false
        if ("more_topics_url" in list) return !list["more_topics_url"]?.jsonPrimitive?.contentOrNull.isNullOrBlank()
        return count >= (list["per_page"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 } ?: 15)
    }

    /**
     * 实时拉取指定话题详情 (`/t/{id}.json?track_visit=true`)，支持 `filterUsername` (只看楼主)
     *
     * 对齐 Discourse 官方前端：
     * - 携带 `track_visit=true`、`Discourse-Track-View: 1`、`Discourse-Track-View-Topic-Id: {id}`
     *   以确保后端递增 `UserStat.topics_entered`（即 Connect 中的「浏览话题」指标）！
     */
    suspend fun fetchTopicDetail(
        topicId: Int,
        summaryFallback: TopicSummary? = null,
        trackVisit: Boolean = true,
        filterUsername: String? = null,
        targetPostNumber: Int? = null,
        filterSummary: Boolean = false,
        background: Boolean = false
    ): TopicDetailModel = withContext(Dispatchers.IO) {
        if (!background) markForegroundPriority(2_600L)
        val s = summaryFallback
        if (topicId <= 0) {
            return@withContext TopicDetailModel(
                id = 0,
                title = s?.title ?: LinDoNetworkCopy.INTERACTION_DETAIL_TITLE.text,
                categoryName = s?.categoryName ?: LinDoNetworkCopy.COMMUNITY_NOTIFICATION_CATEGORY.text,
                categoryColorHex = s?.categoryColorHex ?: "0E76BD",
                tags = s?.tags.orEmpty(),
                views = s?.views ?: 0,
                likeCount = s?.likeCount ?: 0,
                postsCount = 1,
                posts = emptyList(),
                loadError = LinDoNetworkCopy.NOTIFICATION_NO_TOPIC_BODY.text
            )
        }
        val effectiveFilterSummary = filterSummary && filterUsername.isNullOrBlank()
        val reqParams = buildJsonObject {
            put("topicId", topicId)
            put("trackVisit", trackVisit)
            put("background", background)
            put("retryTransientWithoutTrack", !background && trackVisit)
            if (targetPostNumber != null && targetPostNumber > 1) {
                put("targetPostNumber", targetPostNumber)
            }
            if (!filterUsername.isNullOrBlank()) {
                put("filterUsername", filterUsername.trim())
            }
            if (effectiveFilterSummary) {
                put("summaryFilter", true)
            }
        }

        var result = callDiscourse("fetch_topic_detail", reqParams)
        val firstFailure = result.exceptionOrNull() as? LindoDiscourseClient.DiscourseCallFailure
        if (!background && firstFailure != null && firstFailure.status == 404 && !firstFailure.isChallenge && UserApiKeyAuthManager.isAuthorized()) {
            // Private messages & restricted categories return 404 when WebView transiently misses `_t`.
            // Only replay if `_t` was genuinely missing/restored (or in test environments without a platform cookie probe),
            // never firing duplicate back-to-back 404s on genuinely deleted topics when `_t` was already present.
            val recoveryProbe = UserApiKeyAuthManager.canRecoverMissingBrowserSession
            val shouldReplayAfterCookieHeal = if (recoveryProbe != null) {
                runCatching { recoveryProbe.invoke() }.getOrDefault(false)
            } else {
                runCatching { UserApiKeyAuthManager.onPrepareManualRecovery?.invoke() }
                true
            }
            if (shouldReplayAfterCookieHeal) {
                result = callDiscourse("fetch_topic_detail", reqParams)
            }
        }

        val root = result.getOrNull() as? JsonObject
        if (root != null) {
            try {
                val detail = mapDiscourseTopicDetail(root, summaryFallback)
                if (detail.posts.isNotEmpty()) {
                    val serverLastRead = detail.lastReadPostNumber
                    if (serverLastRead != null && serverLastRead > 0) {
                        recordServerConfirmedReadFloor(topicId, serverLastRead, notify = true)
                    }
                    return@withContext detail
                }
            } catch (parseErr: Throwable) {
                LinDoDiagnosticLogger.warn(
                    DiagnosticCategory.NETWORK,
                    "TopicDetailParse",
                    "Failed mapping /t/$topicId detail",
                    throwable = parseErr
                )
            }
        }

        val failure = result.exceptionOrNull() as? LindoDiscourseClient.DiscourseCallFailure
        val statusCode = failure?.status ?: 0
        val isCfChallenge = failure?.isChallenge == true
        val isChallenge429 = statusCode == 429 &&
            !hasActiveServerRateLimitWait() &&
            isCfChallenge &&
            (failure?.rateLimitedMs == null || failure.rateLimitedMs <= 0L)
        val isAuthorizedNow = UserApiKeyAuthManager.isAuthorized()
        val specificError = when {
            statusCode in listOf(404, 410) && !isCfChallenge -> LinDoNetworkCopy.TOPIC_UNAVAILABLE.text
            isChallenge429 -> LinDoNetworkCopy.SITE_CHECK_READ_RETRY.text
            statusCode == 429 && isCfChallenge -> LinDoNetworkCopy.SITE_CHECK_RATE_LIMITED.text
            isCfChallenge -> LinDoNetworkCopy.SITE_VERIFICATION_REQUIRED.text
            statusCode == 401 -> if (isAuthorizedNow) {
                LinDoNetworkCopy.AUTH_EXPIRED_SHORT.text
            } else {
                LinDoNetworkCopy.GUEST_TOPIC_LOGIN_REQUIRED.text
            }
            statusCode == 403 -> when {
                !isAuthorizedNow -> LinDoNetworkCopy.GUEST_TOPIC_LOGIN_REQUIRED.text
                failure?.isUnauthenticated == true -> LinDoNetworkCopy.AUTH_EXPIRED_SHORT.text
                else -> failure?.messageZh?.takeIf { it.isNotBlank() } ?: LinDoNetworkCopy.TOPIC_PERMISSION_DENIED.text
            }
            statusCode == 429 -> LinDoNetworkCopy.RATE_LIMITED_SHORT.text
            statusCode in 500..599 -> LinDoNetworkCopy.SERVER_UNAVAILABLE_SHORT.text
            else -> LinDoNetworkCopy.CONNECTION_FAILED.text
        }

        // Preserve the real summary, but never fabricate a first post from an excerpt on failure.
        TopicDetailModel(
            id = s?.id ?: topicId,
            title = s?.title ?: LinDoCommonCopy.TOPIC_NUMBER_FALLBACK.format(topicId),
            categoryName = s?.categoryName ?: LinDoNetworkCopy.DEFAULT_TECH_CATEGORY.text,
            categoryColorHex = s?.categoryColorHex ?: "0E76BD",
            tags = s?.tags.orEmpty(),
            views = s?.views ?: 0,
            likeCount = s?.likeCount ?: 0,
            postsCount = s?.postsCount ?: 1,
            posts = emptyList(),
            loadError = specificError,
            loadErrorIsChallenge429 = isChallenge429,
            unavailable = statusCode == 404 || statusCode == 410
        )
    }

    /**
     * 按 `post_stream.stream` 中的帖子 ID 列表分批拉取后续全部评论楼层（经统一 Rust `fetch_posts_by_ids`）
     */
    suspend fun fetchMoreTopicPosts(
        topicId: Int,
        postIds: List<Int>,
        knownAuthorBadges: Map<Int, List<GrantedBadge>> = emptyMap(),
        lastReadPostNumber: Int? = getServerConfirmedReadFloor(topicId),
        background: Boolean = false
    ): List<PostItemModel> = withContext(Dispatchers.IO) {
        if (postIds.isEmpty()) return@withContext emptyList()
        if (!background) markForegroundPriority(2_200L)
        val result = callDiscourse(
            "fetch_posts_by_ids",
            buildJsonObject {
                put("topicId", topicId)
                put("postIds", buildJsonArray { postIds.take(20).forEach { add(it) } })
                put("background", background)
                if (lastReadPostNumber != null) put("lastReadPostNumber", lastReadPostNumber)
            }
        )
        if (result.isFailure) throw discourseFailureToApiReadException(result.exceptionOrNull(), isBackground = background)
        val root = result.getOrNull() as? JsonObject ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        val postsArr = root["posts"] as? JsonArray ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        postsArr.mapIndexedNotNull { idx, elem ->
            mapDiscoursePostItem(
                pObj = elem as? JsonObject ?: return@mapIndexedNotNull null,
                fallbackIdx = idx,
                topicId = topicId,
                lastReadPostNumber = lastReadPostNumber,
                fallbackAuthorBadges = knownAuthorBadges
            )
        }
    }

    suspend fun fetchNewTopicReplies(
        topicId: Int,
        afterFloor: Int,
        knownAuthorBadges: Map<Int, List<GrantedBadge>>,
        lastReadPostNumber: Int?
    ): List<PostItemModel> = withContext(Dispatchers.IO) {
        val result = callDiscourse(
            "fetch_new_topic_replies",
            buildJsonObject {
                put("topicId", topicId)
                put("afterPostNumber", afterFloor)
                put("background", true)
                if (lastReadPostNumber != null) put("lastReadPostNumber", lastReadPostNumber)
            }
        )
        if (result.isFailure) throw discourseFailureToApiReadException(result.exceptionOrNull(), isBackground = true)
        val root = result.getOrNull() as? JsonObject ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        val postsArr = root["posts"] as? JsonArray ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        postsArr.mapIndexedNotNull { idx, elem ->
            mapDiscoursePostItem(
                pObj = elem as? JsonObject ?: return@mapIndexedNotNull null,
                fallbackIdx = idx,
                topicId = topicId,
                lastReadPostNumber = lastReadPostNumber,
                fallbackAuthorBadges = knownAuthorBadges
            )
        }
    }

    suspend fun fetchMoreTopicPosts(
        topicId: Int,
        postIds: List<Int>,
        knownAuthorBadges: List<GrantedBadge>,
        lastReadPostNumber: Int? = getServerConfirmedReadFloor(topicId)
    ): List<PostItemModel> = fetchMoreTopicPosts(
        topicId = topicId,
        postIds = postIds,
        knownAuthorBadges = emptyMap<Int, List<GrantedBadge>>(),
        lastReadPostNumber = lastReadPostNumber
    )

    /**
     * 增量刷新话题尾部新评论（经统一 Rust `fetch_topic_tail_new_posts` Sans-IO 状态机）：
     * 优先请求轻量 `/t/{id}/post_ids.json`，失败自动回退 `/t/{id}/{last}.json?track_visit=false` 并按 20 条分批并发补拉。
     */
    suspend fun fetchTopicTailNewPosts(
        topicId: Int,
        afterPostNumber: Int,
        loadedPosts: List<PostItemModel>,
        knownAuthorBadges: Map<Int, List<GrantedBadge>> = emptyMap()
    ): Pair<List<Int>, List<PostItemModel>> = withContext(Dispatchers.IO) {
        markForegroundPriority(2_200L)
        val safeFloor = afterPostNumber.coerceAtLeast(1)
        val result = callDiscourse(
            "fetch_topic_tail_new_posts",
            buildJsonObject {
                put("topicId", topicId)
                put("afterPostNumber", safeFloor)
                put("loadedPostIds", buildJsonArray { loadedPosts.forEach { add(it.id) } })
                put("maxFetch", 40)
            }
        )
        if (result.isFailure) throw discourseFailureToApiReadException(result.exceptionOrNull(), isBackground = false)
        val root = result.getOrNull() as? JsonObject ?: return@withContext emptyList<Int>() to emptyList()
        val newIds = (root["newIds"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.intOrNull }.orEmpty()
        val lastRead = getServerConfirmedReadFloor(topicId)
        val fetched = (root["posts"] as? JsonArray)?.mapIndexedNotNull { idx, elem ->
            mapDiscoursePostItem(
                pObj = elem as? JsonObject ?: return@mapIndexedNotNull null,
                fallbackIdx = idx,
                topicId = topicId,
                lastReadPostNumber = lastRead,
                fallbackAuthorBadges = knownAuthorBadges
            )
        }.orEmpty()
        newIds to fetched
    }

    internal fun isAuthOnlyReadUrl(url: String): Boolean {
        val afterScheme = if ("://" in url) url.substringAfter("://") else url
        val pathStart = afterScheme.indexOf('/')
        val rawPath = if ("://" in url) {
            if (pathStart >= 0) afterScheme.substring(pathStart) else "/"
        } else {
            if (url.startsWith("/")) url else "/$url"
        }
        val path = rawPath.substringBefore('?').substringBefore('#').lowercase()
        return path == "/notifications" ||
            path == "/notifications.json" ||
            path.startsWith("/notifications/") ||
            path == "/drafts" ||
            path == "/drafts.json" ||
            path.startsWith("/drafts/") ||
            path == "/bookmarks" ||
            path == "/bookmarks.json" ||
            path.startsWith("/bookmarks/") ||
            path.startsWith("/topics/private-messages") ||
            path == "/chat" ||
            path == "/chat.json" ||
            path.startsWith("/chat/") ||
            path.startsWith("/my/") ||
            path == "/unread.json" ||
            path == "/new.json" ||
            path == "/read.json" ||
            path == "/posted.json" ||
            path == "/search.json" ||
            path == "/search/query.json" ||
            path == "/session/current.json" ||
            (path.startsWith("/u/") && (
                path.endsWith("/bookmarks.json") ||
                    path.contains("/preferences/") ||
                    path.endsWith("/emails.json")
                ))
    }

    internal fun isDiscourseNotLoggedInResponse(status: Int, rawBody: String?): Boolean {
        if (rawBody.isNullOrBlank() || looksLikeCloudflareChallenge(rawBody)) return false
        if (status == 401) return true
        if (status != 403) return false
        val trimmed = rawBody.removePrefix(CF_MITIGATED_CHALLENGE_PREFIX).trimStart()
        if (!trimmed.startsWith("{")) return false
        val root = runCatching { json.parseToJsonElement(trimmed) as? JsonObject }.getOrNull() ?: return false
        val rawErrorType = root["error_type"]?.jsonPrimitive?.contentOrNull?.lowercase().orEmpty()
        return DiscourseErrorType.fromRaw(rawErrorType) == DiscourseErrorType.NOT_LOGGED_IN
    }

    internal fun isConfirmedDiscourseUnauthenticatedSessionResponse(status: Int, rawBody: String): Boolean {
        if (looksLikeCloudflareChallenge(rawBody)) return false
        val trimmed = rawBody.removePrefix(CF_MITIGATED_CHALLENGE_PREFIX).trimStart()
        // Discourse SessionController.current returns an EMPTY 404 for guests.
        // This is only a candidate: the caller also checks an independent forum document before logout.
        if (status == 404 && trimmed.isBlank()) return true
        if (!trimmed.startsWith("{")) return false
        val root = runCatching { json.parseToJsonElement(trimmed) as? JsonObject }.getOrNull() ?: return false
        val rawErrorType = root["error_type"]?.jsonPrimitive?.contentOrNull?.lowercase().orEmpty()
        val errorType = DiscourseErrorType.fromRaw(rawErrorType)
        return when {
            status == 401 -> root.containsKey("errors") ||
                errorType == DiscourseErrorType.NOT_LOGGED_IN ||
                errorType == DiscourseErrorType.INVALID_ACCESS
            status == 404 -> root.containsKey("errors") || rawErrorType.isNotEmpty()
            status == 403 -> errorType == DiscourseErrorType.NOT_LOGGED_IN ||
                errorType == DiscourseErrorType.INVALID_ACCESS
            status in 200..299 -> {
                if (!root.containsKey("current_user")) false
                else {
                    val cu = root["current_user"]
                    cu == null || cu is JsonNull ||
                        (cu as? JsonObject)?.get("username")?.jsonPrimitive?.contentOrNull
                            ?.let { it.isBlank() || it == "linuxdo_user" } == true
                }
            }
            else -> false
        }
    }

    private fun resolveSessionBadges(cu: JsonObject): Int {
        val total = NotificationReadCoordinator.adjustExternalServerUnreadCount(parseSessionUnreadCount(cu))
        return forumUnread.session(total, cu["unread_private_messages"]?.jsonPrimitive?.intOrNull)
    }

    internal fun parseSessionUnreadCount(cu: JsonObject): Int {
        val allUnread = cu["all_unread_notifications_count"]?.jsonPrimitive?.intOrNull ?: 0
        val regularUnread = cu["unread_notifications"]?.jsonPrimitive?.intOrNull ?: 0
        val highPriorityUnread = cu["unread_high_priority_notifications"]?.jsonPrimitive?.intOrNull ?: 0
        val unreadPrivateMessages = cu["unread_private_messages"]?.jsonPrimitive?.intOrNull ?: 0
        return maxOf(
            allUnread,
            regularUnread + highPriorityUnread,
            highPriorityUnread,
            unreadPrivateMessages
        ).coerceAtLeast(0)
    }

    /**
     * 实时同步当前登录用户的完整资料、真实信任等级 (`Lv.0` ~ `Lv.4`)、真实头像、简介与互动统计
     * 依次请求：
     * 1. `/session/current.json`（确认真实 username、trust_level、avatar_template、unread_notifications）
     * 2. `/u/{username}.json`（获取 bio_excerpt、title、custom_fields、badge_count）
     * 3. `/u/{username}/summary.json`（获取 days_visited、time_read、posts_read_count、likes_received、likes_given、topic_count、post_count、badges）
     */
    suspend fun fetchCurrentUserProfile(background: Boolean = false): UserFullProfileSummary? {
        if (!background || !UserApiKeyAuthManager.isAuthorized()) return loadCurrentUserProfile(background)
        return checkBackgroundSession(includeProfile = true)
    }

    // A restored session needs confirmation. A just-authenticated browser does not.
    // A real denial always goes through the independent auth recovery path.
    internal suspend fun confirmHomeSession() {
        if (!UserApiKeyAuthManager.isAuthorized()) return
        if (holdPrivateReads()) {
            scheduleAuthVerificationIfNeeded(passive = true)
            return
        }
        checkBackgroundSession(includeProfile = false, passive = true)
    }

    private suspend fun checkBackgroundSession(
        includeProfile: Boolean, authFailure: Boolean = false, passive: Boolean = false
    ): UserFullProfileSummary? {
        // The delayed home sync can arrive after both GETs from an auth failure have finished.
        // Share the complete check. Never suppress an explicit foreground refresh or a new credential.
        val key = authCheckKey()
        val started = System.nanoTime()
        return backgroundProfileMutex.withLock {
            if (!matchesCurrentOrRotatedAuthKey(key)) return@withLock null
            val activeKey = authCheckKey()
            if (!includeProfile && !authFailure) {
                if (recentHomeProof?.recentFor(activeKey) == true) return@withLock null
                // The home job joins unread sync. A parsed, private response for these
                // credentials is enough for this passive check, never for a real denial.
                if (passive && NetworkRecoveryPolicy.androidEnabled && !isAuthFailureCooldownActive() &&
                    UserApiKeyAuthManager.hasValidWebSessionCookie() && (UserApiKeyAuthManager.currentUser?.userId ?: 0) > 0 &&
                    passiveMiss.get() != activeKey && latestPrivateRead.get()?.recentFor(activeKey) == true
                ) return@withLock null
            }
            val prior = lastBackgroundConfirmation
            if (prior != null && prior.key == activeKey && (prior.at >= started || prior.recentFor(activeKey)) &&
                !(authFailure && isBrowserSessionPending())) {
                return@withLock UserApiKeyAuthManager.fullProfileCache
            }
            var confirmedKey: String? = null
            var sessionOnlySuccess = false
            val firstPassive = passive && NetworkRecoveryPolicy.androidEnabled && passiveMiss.get() != activeKey
            val result = loadCurrentUserProfile(true, includeProfile, firstPassive = firstPassive, authFailure = authFailure) { success ->
                confirmedKey = authCheckKey()
                sessionOnlySuccess = success && !includeProfile
            }
            if (!matchesCurrentOrRotatedAuthKey(confirmedKey ?: activeKey)) return@withLock null
            val current = authCheckKey()
            if (confirmedKey != null) {
                if (sessionOnlySuccess) recentHomeProof = AuthCheck(current)
                // A home-only success cannot satisfy a subsequent profile request.
                if (!sessionOnlySuccess) lastBackgroundConfirmation = AuthCheck(current)
            }
            result
        }
    }

    private suspend fun loadCurrentUserProfile(
        background: Boolean, includeProfile: Boolean = true, firstPassive: Boolean = false,
        authFailure: Boolean = false,
        onConfirmation: (Boolean) -> Unit = {}
    ): UserFullProfileSummary? = withContext(Dispatchers.IO) {
        // The dedicated browser owns session recovery until it finishes. An old
        // transport's background 404 must not log out and cancel that recovery.
        if (NetworkRecoveryPolicy.androidSigningIn || (NetworkRecoveryPolicy.enabled && NetworkRecoveryPolicy.verifying)) {
            return@withContext UserApiKeyAuthManager.fullProfileCache
        }
        if (!background) {
            activeAuthVerifyJob?.cancel()
            activeAuthVerifyJob = null
        }
        val generation = UserApiKeyAuthManager.sessionGeneration
        val initialToken = CookieSentinel.resolveWinningCookies(targetHost = "linux.do")["_t"]?.value
        val initialApiKey = UserApiKeyAuthManager.getApiKey()
        var checkedToken = initialToken
        var probe = AuthCheck(authCheckKey())
        var rotatedFromToken: String? = null
        fun adoptSameSessionRotationLocked() {
            val liveToken = CookieSentinel.resolveWinningCookies(targetHost = "linux.do")["_t"]?.value
            if (checkedToken != liveToken && probe.current() &&
                generation == UserApiKeyAuthManager.sessionGeneration &&
                initialApiKey == UserApiKeyAuthManager.getApiKey() &&
                matchesCurrentOrRotatedAuthKey(probe.key, generation, liveToken, forSessionProbe = true)
            ) {
                if (rotatedFromToken == null) rotatedFromToken = checkedToken
                checkedToken = liveToken
                probe = AuthCheck(authCheckKey(liveToken), probe.at)
            }
        }
        fun sameCredential() = generation == UserApiKeyAuthManager.sessionGeneration &&
            checkedToken == CookieSentinel.resolveWinningCookies(targetHost = "linux.do")["_t"]?.value &&
            initialApiKey == UserApiKeyAuthManager.getApiKey()
        fun sameSession() = probe.current() && sameCredential()
        fun canContinueCheck() = sameCredential() && !NetworkRecoveryPolicy.androidSigningIn &&
            !(NetworkRecoveryPolicy.enabled && NetworkRecoveryPolicy.verifying) &&
            latestPrivateRead.get()?.let { it.key == probe.key && it.at > probe.at } != true
        fun denialStillCurrent() = probe.current() && canContinueCheck()

        // A concurrent topic response can report the same cookie loss while we wait.
        // Its signal invalidates older responses, but the queued check has not been sent
        // yet. Take a fresh revision only before dispatch, never when accepting a result.
        fun beginNextProbe(): Boolean = synchronized(sessionReseedGuard) {
            if (!canContinueCheck() || probe.key != authCheckKey()) return false
            if (!probe.current() && (!isBrowserSessionPending() || hasAccountMismatch())) return false
            probe = AuthCheck(probe.key)
            true
        }
        val headers = if (background) mapOf("Discourse-Background" to "true") else emptyMap()
        // 所有网络模式（直连 ECH、VPN、系统代理、智能推荐）下的后台会话核验统一启用节流间隔，
        // 避免刚收到后台 403 时在 2 秒内连发 `403 -> /session/current.json -> confirm -> GET /` 4 连发触发 Cloudflare 边缘节点按 IP 突发质询（HTTP 429 challenge）。
        val pacedBackgroundCheck = background
        val cachedAccount = UserApiKeyAuthManager.currentUser

        val checkType = when {
            authFailure -> "auth-denial"
            !includeProfile -> "home"
            background -> "profile-bg"
            else -> "profile"
        }
        fun traceCheck(outcome: String, response: Pair<Int, String>) {
            // A locally deferred request carries a synthetic status for its caller only.
            val local = response === localCooldownResponse || response === localSessionCheck ||
                isLocalPausedVerificationResponse(response.second)
            val result = if (local) "outcome=local-pause sent=false" else "status=${response.first} outcome=$outcome"
            LinDoDiagnosticLogger.info(DiagnosticCategory.AUTH, "SessionCheck",
                "check=$checkType gen=$generation account=${LinDoDiagnosticLogger.accountTag(cachedAccount?.username)} " +
                    "$result pending=${isBrowserSessionPending()}")
        }
        fun sessionPage(response: Pair<Int, String>, stage: String): DiscourseSessionPage {
            val identity = readDiscourseSessionPage(response.first, response.second)
            val result = when (identity) {
                is DiscourseSessionPage.Authenticated -> "authenticated"
                DiscourseSessionPage.Guest -> "guest"
                DiscourseSessionPage.Unknown -> "unknown"
            }
            traceCheck("$stage-$result", response)
            return identity
        }

        if (pacedBackgroundCheck && authFailure) {
            kotlinx.coroutines.delay(1_200L)
            if (!beginNextProbe()) return@withContext UserApiKeyAuthManager.fullProfileCache
        }

        // 1. 探测 /session/current.json 获取最权威的当前登录态：
        //    - 遇到网关 HTML 错误、Cloudflare 页面、429 限流或瞬时网络失败时保留现有登录态，绝不误踢用户；
        //    - 未登录响应先等待平台恢复，再确认；仅在独立论坛页面也明确为游客时才清除会话。
        //      失败期间凭证轮换或重新登录，旧请求不得清除新会话。
        var sessionRes = executeHttp(
            url = "https://linux.do/session/current.json",
            sessionCheck = checkType,
            extraHeaders = headers,
            preserveFailure = true
        ) ?: return@withContext UserApiKeyAuthManager.fullProfileCache

        // Legacy poisoned `one_time_password`-only API key (no `_t` cookie) returning 403 `invalid_access`
        // on `/session/current.json` cannot access any authenticated endpoint — clear it cleanly to self-heal.
        if (initialToken.isNullOrBlank() &&
            !initialApiKey.isNullOrBlank() &&
            sessionRes.first == 403 &&
            !looksLikeCloudflareChallenge(sessionRes.second) &&
            sessionRes.second.contains("invalid_access", ignoreCase = true) &&
            sameSession()
        ) {
            UserApiKeyAuthManager.handleServerAuthInvalidated(generation)
            return@withContext null
        }

        if (isConfirmedDiscourseUnauthenticatedSessionResponse(sessionRes.first, sessionRes.second)) {
            val defer = synchronized(sessionReseedGuard) {
                if (!denialStillCurrent()) return@withContext UserApiKeyAuthManager.fullProfileCache
                val firstMiss = firstPassive && !isBrowserSessionPending() && !initialToken.isNullOrBlank()
                initialToken?.let { sessionReseedGuard.noteSuspect(it, generation, sessionDenied = true) }
                passiveMiss.set(if (firstMiss) probe.key else null)
                // Only the subsequent confirmation can use this new revision.
                probe = AuthCheck(probe.key)
                firstMiss
            }
            // An isolated passive miss may be superseded by a later private read.
            if (defer) {
                traceCheck("passive-denial-deferred", sessionRes)
                onConfirmation(false)
                return@withContext UserApiKeyAuthManager.fullProfileCache
            }
            // A platform restore must finish before a second probe. A timed sleep is not a cookie-write barrier.
            try {
                UserApiKeyAuthManager.onPrepareManualRecovery?.invoke()
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { return@withContext UserApiKeyAuthManager.fullProfileCache }
            if (!canContinueCheck()) return@withContext UserApiKeyAuthManager.fullProfileCache
            kotlinx.coroutines.delay(if (pacedBackgroundCheck) 1_600L else 1_000L)
            if (!beginNextProbe()) return@withContext UserApiKeyAuthManager.fullProfileCache
            val confirmRes = executeHttp(
                url = "https://linux.do/session/current.json",
                sessionCheck = "confirm",
                extraHeaders = headers,
                preserveFailure = true
            ) ?: return@withContext UserApiKeyAuthManager.fullProfileCache
            if (!denialStillCurrent()) return@withContext UserApiKeyAuthManager.fullProfileCache
            if (isConfirmedDiscourseUnauthenticatedSessionResponse(confirmRes.first, confirmRes.second)) {
                // Two denials do not establish logout. Pause writes while the independent
                // HTML check is unresolved, including when it times out or meets a challenge.
                synchronized(sessionReseedGuard) {
                    if (!denialStillCurrent()) return@withContext UserApiKeyAuthManager.fullProfileCache
                    initialToken?.let { sessionReseedGuard.noteSuspect(it, generation, sessionDenied = true) }
                    probe = AuthCheck(probe.key)
                    uncertainSession.set(probe)
                }
                traceCheck("denied-twice first=${sessionRes.first} writeHoldMs=30000", confirmRes)
                onConfirmation(false)
                if (pacedBackgroundCheck) kotlinx.coroutines.delay(1_800L)
                if (!beginNextProbe()) return@withContext UserApiKeyAuthManager.fullProfileCache
                // An endpoint 404/403 can be a gateway or route restriction, not an expired account.
                // Confirm with a real forum document; never use a public /u/{name} profile as auth evidence.
                val page = executeHttp("https://linux.do/", extraHeaders = headers + mapOf(
                    "Accept" to "text/html", "Cache-Control" to "no-cache"), preserveFailure = true)
                    ?: return@withContext UserApiKeyAuthManager.fullProfileCache
                if (!denialStillCurrent()) return@withContext UserApiKeyAuthManager.fullProfileCache
                when (val identity = sessionPage(page, "document")) {
                    is DiscourseSessionPage.Authenticated -> sessionRes = 200 to buildJsonObject {
                        put("current_user", identity.user)
                    }.toString()
                    DiscourseSessionPage.Guest -> {
                        // A forum HTML guest page cannot disprove an API-key-only session.
                        if (initialToken.isNullOrBlank() && !initialApiKey.isNullOrBlank()) {
                            return@withContext UserApiKeyAuthManager.fullProfileCache
                        }
                        initialToken?.let { sessionReseedGuard.noteRevoked(it, generation) }
                        // 若会话刚刚发生过 _t 轮换但新令牌未生效，消费上一枚已知有效 _t 兜底复核一次，杜绝瞬态轮换分叉导致误退登
                        val fallbackT = CookieSentinel.consumeFallbackTToken(
                            expectedGeneration = generation,
                            failedCurrentT = initialToken
                        )
                        if (!fallbackT.isNullOrBlank() && generation == UserApiKeyAuthManager.sessionGeneration &&
                            sessionReseedGuard.canRestore(fallbackT, generation)
                        ) {
                            CookieSentinel.ingestRawCookieString("_t=$fallbackT", domain = "linux.do", hostOnly = true)
                            synchronized(sessionReseedGuard) {
                                sessionReseedGuard.noteSuspect(fallbackT, generation)
                                probe = AuthCheck(authCheckKey())
                            }
                            syncCookieHeaderPairsToPlatform("_t=$fallbackT")
                            fun fallbackCurrent() = probe.current() && generation == UserApiKeyAuthManager.sessionGeneration &&
                                !NetworkRecoveryPolicy.androidSigningIn && !NetworkRecoveryPolicy.verifying &&
                                CookieSentinel.resolveWinningCookies(targetHost = "linux.do")["_t"]?.value == fallbackT
                            try {
                                UserApiKeyAuthManager.onPrepareManualRecovery?.invoke()
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { return@withContext UserApiKeyAuthManager.fullProfileCache }
                            if (!fallbackCurrent()) return@withContext UserApiKeyAuthManager.fullProfileCache
                            // The fallback is an internal credential check, even when the
                            // original profile read was foreground. Do not auto-retry a
                            // timeout/5xx, join a foreground read or prompt for verification.
                            val fallbackHeaders = headers + ("Discourse-Background" to "true")
                            val fallbackRes = executeHttp(
                                url = "https://linux.do/session/current.json",
                                sessionCheck = "fallback",
                                extraHeaders = fallbackHeaders,
                                preserveFailure = true
                            )
                            // The preceding guest document only describes the rotated credential.
                            // A transport failure or challenge cannot disprove the fallback session.
                            if (!fallbackCurrent() || fallbackRes == null ||
                                looksLikeCloudflareChallenge(fallbackRes.second)
                            ) return@withContext UserApiKeyAuthManager.fullProfileCache
                            if (isConfirmedDiscourseUnauthenticatedSessionResponse(fallbackRes.first, fallbackRes.second)) {
                                synchronized(sessionReseedGuard) {
                                    if (!fallbackCurrent()) return@withContext UserApiKeyAuthManager.fullProfileCache
                                    sessionReseedGuard.noteSuspect(fallbackT, generation, sessionDenied = true)
                                    probe = AuthCheck(probe.key)
                                }
                                val fallbackPage = executeHttp("https://linux.do/", extraHeaders = fallbackHeaders + mapOf(
                                    "Accept" to "text/html", "Cache-Control" to "no-cache"), preserveFailure = true)
                                    ?: return@withContext UserApiKeyAuthManager.fullProfileCache
                                if (fallbackCurrent() && sessionPage(fallbackPage, "fallback-document") == DiscourseSessionPage.Guest) {
                                    sessionReseedGuard.noteRevoked(fallbackT, generation)
                                    UserApiKeyAuthManager.handleServerAuthInvalidated(
                                        generation,
                                        reason = "confirmed_guest_after_fallback_t(home=${fallbackPage.first})"
                                    )
                                    return@withContext null
                                }
                                return@withContext UserApiKeyAuthManager.fullProfileCache
                            }
                            // Only this explicitly verified fallback can replace the initial credential.
                            checkedToken = fallbackT
                            sessionRes = fallbackRes
                        } else {
                            UserApiKeyAuthManager.handleServerAuthInvalidated(
                                generation,
                                reason = "confirmed_guest(session=${confirmRes.first},home=${page.first},hadFallback=${!fallbackT.isNullOrBlank()})"
                            )
                            return@withContext null
                        }
                    }
                    DiscourseSessionPage.Unknown -> return@withContext UserApiKeyAuthManager.fullProfileCache
                }
            } else sessionRes = confirmRes
        }

        val sessionStatus = sessionRes.first
        val sessionBody = sessionRes.second.removePrefix(CF_MITIGATED_CHALLENGE_PREFIX)
        val sessionTrimmed = sessionBody.trimStart()
        val isCfChallenge = looksLikeCloudflareChallenge(sessionRes.second)

        if (sessionStatus !in 200..299 || isCfChallenge || !sessionTrimmed.startsWith("{")) {
            traceCheck(if (isCfChallenge) "challenge" else "unconfirmed", sessionRes)
            return@withContext UserApiKeyAuthManager.fullProfileCache
        }

        val sessionRoot = runCatching { json.parseToJsonElement(sessionTrimmed).jsonObject }.getOrNull()
        val cu = sessionRoot?.get("current_user") as? JsonObject
        if (cu == null) {
            traceCheck(if (sessionRoot == null) "invalid-json" else "no-current-user", sessionRes)
            return@withContext UserApiKeyAuthManager.fullProfileCache
        }

        val serverId = cu["id"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 }
        var userId = serverId ?: cachedAccount?.userId ?: 0
        val currentUsername = cu["username"]?.jsonPrimitive?.contentOrNull?.takeIf {
            it.isNotBlank() && it != "linuxdo_user"
        } ?: return@withContext UserApiKeyAuthManager.fullProfileCache
        val sameCachedUser = cachedAccount?.matchesIdentity(serverId, currentUsername) == true
        val confirmedAccount = LinDoDiagnosticLogger.accountTag(currentUsername)
        synchronized(sessionReseedGuard) {
            adoptSameSessionRotationLocked()
            // A successful old probe must not clear a newer loss, denial or account conflict.
            if (!sameSession() || probe.key != authCheckKey() || NetworkRecoveryPolicy.androidSigningIn ||
                LinuxDoRepository.authFailure.get()?.let { it.key == probe.key && it.at > probe.at } == true) {
                traceCheck("stale", sessionRes)
                return@withContext null
            }
            if (cachedAccount != null && !sameCachedUser) {
                passiveMiss.set(null)
                sessionReseedGuard.noteMismatch(generation)
                UserApiKeyAuthManager.bumpAuthStateTick()
                traceCheck("account-mismatch received=$confirmedAccount", sessionRes)
                return@withContext null
            }
            sessionReseedGuard.noteConfirmed(
                checkedToken,
                generation,
                identityConfirmed = true,
                rotatedFrom = rotatedFromToken
            )
            if (sameCachedUser) notePrivateRead(probe)
            passiveMiss.set(null)
            clearAuthFailureCooldown()
        }
        onConfirmation(true)
        traceCheck("confirmed received=$confirmedAccount fallback=${checkedToken != initialToken}", sessionRes)
        var displayName = if ("name" in cu) {
            LinuxDoSiteRules.sanitizeNullableJsonText(cu["name"]?.jsonPrimitive?.contentOrNull) ?: currentUsername
        } else {
            (if (sameCachedUser) LinuxDoSiteRules.sanitizeNullableJsonText(cachedAccount?.displayName) else null)
                ?: currentUsername
        }
        val rawSessionTpl = LinuxDoSiteRules.sanitizeNullableJsonText(cu["avatar_template"]?.jsonPrimitive?.contentOrNull).orEmpty()
        var avatarUrl = if (rawSessionTpl.isNotBlank()) {
            LinuxDoSiteRules.resolveUrl(rawSessionTpl)
        } else if (sameCachedUser) {
            cachedAccount?.avatarTemplate.orEmpty()
        } else {
            ""
        }
        var animatedAvatar = if ("animated_avatar" in cu) {
            LinuxDoSiteRules.resolveAnimatedAvatarUrl(cu["animated_avatar"]?.jsonPrimitive?.contentOrNull)
        } else if (sameCachedUser) {
            LinuxDoSiteRules.resolveAnimatedAvatarUrl(cachedAccount?.animatedAvatar)
        } else null
        var trustLevel = cu["trust_level"]?.jsonPrimitive?.intOrNull
            ?: (if (sameCachedUser) cachedAccount?.trustLevel else null)
            ?: 1
        var title = if ("title" in cu) {
            LinuxDoSiteRules.sanitizeNullableJsonText(cu["title"]?.jsonPrimitive?.contentOrNull).orEmpty()
        } else {
            (if (sameCachedUser) LinuxDoSiteRules.sanitizeNullableJsonText(cachedAccount?.userTitle) else null).orEmpty()
        }
        if (!sameSession()) return@withContext null
        NotificationReadCoordinator.ensureOwner(currentUsername)
        if (!includeProfile) {
            UserApiKeyAuthManager.recordWebSessionLogin(
                currentUsername, displayName, avatarUrl, trustLevel, userId, animatedAvatar, title,
                cu["can_use_templates"]?.jsonPrimitive?.booleanOrNull
            )
            return@withContext UserApiKeyAuthManager.fullProfileCache
        }

        val sessionUnread = resolveSessionBadges(cu)
        val uname = currentUsername

        var bioExcerpt = ""
        var primaryGroupName: String? = null
        var admin = false
        var moderator = false
        var createdAtText = ""
        var location = ""
        var websiteName = ""
        var websiteUrl = ""
        var statusText = ""
        var statusEmoji: String? = null
        var badgeCount = 0
        var topBadges = emptyList<GrantedBadge>()
        var flair = FlairInfo()

        var daysVisited = 0
        var reportedDaysVisited: Int? = null
        var communityScore: Long? = null
        var timeReadSeconds = 0
        var recentTimeReadSeconds = 0
        var topicsEntered = 0
        var postsReadCount = 0
        var likesReceived = 0
        var likesGiven = 0
        var topicCount = 0
        var postCount = 0
        var canChatUser = true


        // 2 & 3. 并发拉取 /u/{username}.json、/u/{username}/summary.json 与近期通知快照
        val encodedUname = encodeUrlSegment(uname)
        val (userRes, summaryRes) = coroutineScope {
            val dUser = async { executeHttp("https://linux.do/u/$encodedUname.json", extraHeaders = headers) }
            val dSummary = async { executeHttp("https://linux.do/u/$encodedUname/summary.json", extraHeaders = headers) }
            val dNotifs = async {
                runCatching {
                    val key = authCheckKey()
                    val recent = synchronized(recentNotificationsLock) {
                        recentNotificationsItems.takeIf {
                            background && recentNotificationsOwner.equals(uname, true) &&
                                lastNotificationsPage?.recentFor(key) == true
                        }
                    }
                    recent ?: probeRecentNotificationsQuietly(uname, headers + ("Discourse-Background" to "true"), generation)
                }.getOrNull()
            }
            dNotifs.await()
            dUser.await() to dSummary.await()
        }
        val unreadNotifs = forumUnread.counts.value?.total ?: sessionUnread

        if (userRes != null && userRes.second.trimStart().startsWith("{")) {
            try {
                val root = json.parseToJsonElement(userRes.second).jsonObject
                val uObj = root["user"] as? JsonObject
                if (uObj != null) {
                    communityScore = (uObj["gamification_score"] as? JsonPrimitive)?.longOrNull
                    if (userId <= 0) userId = uObj["id"]?.jsonPrimitive?.intOrNull ?: userId
                    if ("name" in uObj) {
                        displayName = LinuxDoSiteRules.sanitizeNullableJsonText(uObj["name"]?.jsonPrimitive?.contentOrNull) ?: uname
                    } else {
                        displayName = displayName.ifBlank { uname }
                    }
                    val rawTpl = LinuxDoSiteRules.sanitizeNullableJsonText(uObj["avatar_template"]?.jsonPrimitive?.contentOrNull).orEmpty()
                    if (rawTpl.isNotBlank()) {
                        avatarUrl = LinuxDoSiteRules.resolveUrl(rawTpl)
                    }
                    if ("animated_avatar" in uObj) {
                        animatedAvatar = LinuxDoSiteRules.resolveAnimatedAvatarUrl(
                            uObj["animated_avatar"]?.jsonPrimitive?.contentOrNull
                        )
                    }
                    trustLevel = uObj["trust_level"]?.jsonPrimitive?.intOrNull ?: trustLevel
                    canChatUser = uObj["can_chat_user"]?.jsonPrimitive?.booleanOrNull ?: true
                    if ("title" in uObj) {
                        title = LinuxDoSiteRules.sanitizeNullableJsonText(uObj["title"]?.jsonPrimitive?.contentOrNull).orEmpty()
                    }
                    bioExcerpt = uObj["bio_excerpt"]?.jsonPrimitive?.contentOrNull
                        ?.let { decodeDiscourseHtmlSnippet(it) }
                        ?.takeIf { it.isNotEmpty() }
                        ?: uObj["bio_raw"]?.jsonPrimitive?.contentOrNull?.trim()
                        ?: ""
                    primaryGroupName = uObj["primary_group_name"]?.jsonPrimitive?.contentOrNull
                    admin = uObj["admin"]?.jsonPrimitive?.booleanOrNull ?: false
                    moderator = uObj["moderator"]?.jsonPrimitive?.booleanOrNull ?: false
                    badgeCount = uObj["badge_count"]?.jsonPrimitive?.intOrNull ?: 0
                    topBadges = BadgeInjector.readFeaturedBadges(root, uObj)
                    flair = parseFlair(uObj)
                    location = uObj["location"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    websiteUrl = uObj["website"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    websiteName = (uObj["website_name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: websiteUrl.takeIf { it.isNotBlank() }).orEmpty().trim()
                    val statusObj = uObj["status"] as? JsonObject
                    if (statusObj != null) {
                        statusText = statusObj["description"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        statusEmoji = statusObj["emoji"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                    }
                    val createdIso = uObj["created_at"]?.jsonPrimitive?.contentOrNull
                    if (!createdIso.isNullOrBlank() && createdIso.length >= 10) {
                        createdAtText = createdIso.substring(0, 10)
                    }
                }
            } catch (_: Throwable) {
            }
        }

        if (summaryRes != null && summaryRes.second.trimStart().startsWith("{")) {
            try {
                val root = json.parseToJsonElement(summaryRes.second).jsonObject
                val us = root["user_summary"] as? JsonObject
                if (us != null) {
                    reportedDaysVisited = (us["days_visited"] as? JsonPrimitive)?.intOrNull?.takeIf { it >= 0 }
                    daysVisited = reportedDaysVisited ?: 0
                    timeReadSeconds = us["time_read"]?.jsonPrimitive?.intOrNull ?: 0
                    recentTimeReadSeconds = us["recent_time_read"]?.jsonPrimitive?.intOrNull ?: 0
                    topicsEntered = us["topics_entered"]?.jsonPrimitive?.intOrNull ?: 0
                    postsReadCount = us["posts_read_count"]?.jsonPrimitive?.intOrNull ?: 0
                    likesReceived = us["likes_received"]?.jsonPrimitive?.intOrNull ?: 0
                    likesGiven = us["likes_given"]?.jsonPrimitive?.intOrNull ?: 0
                    topicCount = us["topic_count"]?.jsonPrimitive?.intOrNull ?: 0
                    postCount = us["post_count"]?.jsonPrimitive?.intOrNull ?: 0
                }
                val defs = BadgeInjector.readBadgeDefinitions(root["badges"]).associateBy { it.id }
                val summaryBadges = (root["user_badges"] as? JsonArray).orEmpty().mapNotNull { el ->
                    val g = el as? JsonObject ?: return@mapNotNull null
                    val bid = g["badge_id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                    val b = defs[bid] ?: BadgeInjector.lookupBadgeById(bid) ?: return@mapNotNull null
                    b.copy(
                        count = g["count"]?.jsonPrimitive?.intOrNull ?: 1,
                        grantedAtText = g["granted_at"]?.jsonPrimitive?.contentOrNull.orEmpty().take(10),
                        isEarned = true
                    )
                }.distinctBy { it.id }
                if (summaryBadges.isNotEmpty()) {
                    topBadges = (topBadges + summaryBadges).distinctBy { it.id }
                }
            } catch (_: Throwable) {
            }
        }

        // 同步更新全局登录用户状态（注意：Guest -> 登录态转换时 recordWebSessionLogin 会合法递增 sessionGeneration）
        val stillSameSession = synchronized(sessionReseedGuard) {
            adoptSameSessionRotationLocked()
            sameSession()
        }
        if (!stillSameSession) return@withContext null
        UserApiKeyAuthManager.recordWebSessionLogin(
            username = uname,
            displayName = displayName.ifBlank { uname },
            avatarUrl = avatarUrl,
            trustLevel = trustLevel,
            userId = userId,
            animatedAvatar = animatedAvatar,
            userTitle = title,
            canUseTemplates = cu["can_use_templates"]?.jsonPrimitive?.booleanOrNull
        )

        val cachedDistinctCount = getCachedUserBadges(uname)?.distinctBy { it.id }?.size ?: 0
        val fullProfile = UserFullProfileSummary(
            id = userId,
            username = uname,
            displayName = displayName.ifBlank { uname },
            avatarTemplate = avatarUrl,
            animatedAvatar = animatedAvatar,
            trustLevel = trustLevel,
            title = title,
            bioExcerpt = bioExcerpt,
            primaryGroupName = primaryGroupName,
            admin = admin,
            moderator = moderator,
            createdAtText = createdAtText,
            daysVisited = daysVisited,
            reportedDaysVisited = reportedDaysVisited,
            communityScore = communityScore,
            timeReadSeconds = timeReadSeconds,
            recentTimeReadSeconds = recentTimeReadSeconds,
            topicsEntered = topicsEntered,
            postsReadCount = postsReadCount,
            likesReceived = likesReceived,
            likesGiven = likesGiven,
            topicCount = topicCount,
            postCount = postCount,
            badgeCount = maxOf(badgeCount, topBadges.distinctBy { it.id }.size, cachedDistinctCount),
            unreadNotifications = unreadNotifs,
            location = location,
            websiteName = websiteName,
            websiteUrl = websiteUrl,
            statusText = statusText,
            badges = topBadges,
            flair = flair,
            statusEmoji = statusEmoji,
            canChatUser = canChatUser
        )
        if (!UserApiKeyAuthManager.isAuthorized() ||
            !UserApiKeyAuthManager.currentUser?.username.equals(uname, ignoreCase = true)
        ) {
            return@withContext null
        }
        // A successful page-zero probe has already stored its cursor and read overlays.
        // Do not overwrite newer reads (or extend the snapshot lifetime) here.
        UserApiKeyAuthManager.fullProfileCache = fullProfile
        fullProfile
    }

    /**
     * 发表话题回复或针对指定楼层发表评论（经统一 Rust `create_reply` 状态机）
     */
    internal suspend fun createPost(
        topicId: Int,
        raw: String,
        replyToPostNumber: Int? = null,
        draftKey: String? = null
    ): PostSubmission<PostItemModel> = withContext(Dispatchers.IO) {
        val params = buildJsonObject {
            put("topicId", topicId)
            put("raw", raw)
            if (replyToPostNumber != null && replyToPostNumber > 0) {
                put("replyToPostNumber", replyToPostNumber)
            }
            draftKey?.takeIf { it.isNotBlank() }?.let { put("draftKey", it) }
        }
        submitDiscoursePostOp("create_reply", params, isReply = true) { root ->
            val postObj = root["post"] as? JsonObject ?: return@submitDiscoursePostOp null
            mapDiscoursePostItem(postObj, 0, topicId)
        }
    }

    private suspend fun <T> submitDiscoursePostOp(
        op: String,
        params: JsonObject,
        isReply: Boolean,
        parse: (JsonObject) -> T?
    ): PostSubmission<T> {
        val submissionId = java.util.UUID.randomUUID().toString().take(8)
        val started = System.nanoTime()
        var attempts = 0
        suspend fun attemptSubmit(): Result<JsonElement> {
            attempts++
            LinDoDiagnosticLogger.info(
                DiagnosticCategory.NETWORK,
                "PostSubmit",
                "Submitting (id=$submissionId, attempt=$attempts, reply=$isReply)"
            )
            return callDiscourse(op, params)
        }
        val submissionSession = UserApiKeyAuthManager.sessionGeneration
        var result = attemptSubmit()
        val firstFailure = result.exceptionOrNull() as? LindoDiscourseClient.DiscourseCallFailure
        val firstPreSendTag = firstFailure?.rawError?.trim().orEmpty()
        if (firstFailure?.code == "pre_send_abort" &&
            firstPreSendTag !in setOf("app_paused", "reply_session_sync_timeout", "silent_blocked_during_verify") &&
            !isRateLimitedNow() &&
            !shouldPauseForSiteVerification("https://linux.do/posts.json")
        ) {
            // 100% 确认 POST 尚未离机（仅在 CSRF 预取或 WebView 就绪/轮换阶段中断），安全退避静默重试 1 次
            kotlinx.coroutines.delay(1_200L)
            try {
                UserApiKeyAuthManager.onPrepareManualRecovery?.invoke()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
            }
            if (submissionSession == UserApiKeyAuthManager.sessionGeneration &&
                !isRateLimitedNow() && !shouldPauseForSiteVerification("https://linux.do/posts.json")
            ) {
                result = attemptSubmit()
            }
        }
        val finalFailure = result.exceptionOrNull() as? LindoDiscourseClient.DiscourseCallFailure
        LinDoDiagnosticLogger.info(
            DiagnosticCategory.NETWORK,
            "PostSubmit",
            "Submission returned (id=$submissionId, status=${finalFailure?.status ?: 200}, code=${finalFailure?.code ?: "ok"}, elapsedMs=${(System.nanoTime() - started) / 1_000_000L})"
        )
        if (result.isFailure) {
            val f = finalFailure
            if (f != null) {
                if (f.code == "pre_send_abort") {
                    val tag = f.rawError?.trim().orEmpty()
                    throw when (tag) {
                        "reply_session_sync_timeout" -> ApiMutationException(platformCopy("本地登录会话仍在同步，回复尚未发送，草稿已保留", "Phiên đăng nhập trên máy vẫn đang đồng bộ, trả lời chưa được gửi, bản nháp đã được giữ"))
                        "silent_blocked_during_verify" -> ApiMutationException(platformCopy("正在进行站点验证，内容尚未发送，草稿已保留", "Đang xác minh trang, nội dung chưa được gửi, bản nháp đã được giữ"))
                        else -> ApiMutationException(platformCopy("网络超时，内容尚未发送（草稿已保留），请直接重试", "Mạng quá thời gian, nội dung chưa được gửi (bản nháp được giữ), hãy thử lại"))
                    }
                }
                if (f.code == "unconfirmed" || f.code == "stale_session") {
                    throw PostSubmissionUnconfirmed()
                }
                if (f.isUnauthenticated || f.status == 401) {
                    onAuthenticationInvalidated?.invoke()
                    throw ApiReadException(ApiFailureKind.Authentication, f)
                }
                if (f.status == 429) {
                    f.rateLimitedMs?.takeIf { it > 0L }?.let { noteRateLimitHit(it) }
                    throw ApiReadException(ApiFailureKind.RateLimited, f)
                }
                if (f.isChallenge) {
                    throw ApiReadException(ApiFailureKind.Verification, f)
                }
                if (f.status == 403) {
                    throw ApiReadException(ApiFailureKind.PermissionDenied, f)
                }
                if (f.status == 422 || f.status == 400 || f.code == "mutation_blocked") {
                    throw ApiMutationException(f.messageZh)
                }
                if (f.status == 0 || f.status == 408 || f.status in 500..599) {
                    throw PostSubmissionUnconfirmed()
                }
                throw ApiMutationException(f.messageZh)
            }
            throw PostSubmissionUnconfirmed()
        }
        val root = result.getOrNull() as? JsonObject ?: throw PostSubmissionUnconfirmed()
        if (root["enqueued"]?.jsonPrimitive?.booleanOrNull == true) {
            return PostSubmission.PendingReview
        }
        val parsed = parse(root) ?: throw PostSubmissionUnconfirmed()
        return PostSubmission.Published(parsed)
    }

    /**
     * 编辑自己发布的帖子/评论楼层（经统一 Rust `update_post` 状态机）
     */
    suspend fun updatePost(
        postId: Int,
        newRaw: String,
        editReason: String = ""
    ): PostItemModel? = withContext(Dispatchers.IO) {
        val result = callDiscourse(
            "update_post",
            buildJsonObject {
                put("postId", postId)
                put("raw", newRaw)
                if (editReason.isNotBlank()) put("editReason", editReason.trim())
            }
        )
        if (result.isFailure) {
            val f = result.exceptionOrNull() as? LindoDiscourseClient.DiscourseCallFailure
            if (f != null) {
                if (f.code == "pre_send_abort") {
                    val tag = f.rawError?.trim().orEmpty()
                    throw when (tag) {
                        "reply_session_sync_timeout" -> ApiMutationException(platformCopy("本地登录会话仍在同步，修改尚未发送，内容已保留", "Phiên đăng nhập cục bộ vẫn đang đồng bộ hóa, các sửa đổi chưa được gửi và nội dung vẫn được giữ nguyên"))
                        "silent_blocked_during_verify" -> ApiMutationException(platformCopy("正在进行站点验证，修改尚未发送，内容已保留", "Đang xác minh trang web, sửa đổi chưa được gửi, nội dung được bảo lưu"))
                        else -> ApiMutationException(platformCopy("网络超时，修改尚未发送（内容已保留），请直接重试", "Mạng đã hết thời gian chờ và nội dung sửa đổi vẫn chưa được gửi (nội dung vẫn được giữ lại). Vui lòng thử lại trực tiếp."))
                    }
                }
                if (f.code == "unconfirmed" || f.code == "stale_session") {
                    throw PostSubmissionUnconfirmed()
                }
                if (f.isUnauthenticated || f.status == 401) {
                    onAuthenticationInvalidated?.invoke()
                    throw ApiReadException(ApiFailureKind.Authentication, f)
                }
                if (f.status == 429) {
                    f.rateLimitedMs?.takeIf { it > 0L }?.let { noteRateLimitHit(it) }
                    throw ApiReadException(ApiFailureKind.RateLimited, f)
                }
                if (f.isChallenge) {
                    throw ApiReadException(ApiFailureKind.Verification, f)
                }
                throw ApiMutationException(f.messageZh)
            }
            throw PostSubmissionUnconfirmed()
        }
        val root = result.getOrNull() as? JsonObject ?: return@withContext null
        val postObj = root["post"] as? JsonObject ?: return@withContext null
        mapDiscoursePostItem(postObj, 0)
    }

    /**
     * 拉取帖子原始 Markdown 源文（经统一 Rust `fetch_post_by_id` 状态机）
     */
    suspend fun fetchPostForEditing(postId: Int): PostItemModel = withContext(Dispatchers.IO) {
        val res = callDiscourse("fetch_post_by_id", buildJsonObject { put("postId", postId) })
        if (res.isFailure) throw discourseFailureToApiReadException(res.exceptionOrNull(), isBackground = false)
        val root = res.getOrNull() as? JsonObject ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        val post = root["post"] as? JsonObject ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        val parsed = mapDiscoursePostItem(post, 0) ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        if (parsed.id <= 0 || parsed.raw == null) throw ApiMutationException(LinDoNetworkCopy.READ_RAW_POST_FAILED.text)
        parsed
    }

    private suspend fun executeDiscourseSpecFallback(
        spec: LindoDiscourseClient.DiscourseHttpSpec
    ): LindoDiscourseClient.DiscourseHttpReply {
        val extraHeaders = buildMap {
            spec.headers.forEach { (k, v) ->
                if (k.equals("X-LinDo-Referer", ignoreCase = true)) {
                    put("Referer", v)
                } else if (!k.startsWith("X-LinDo-", ignoreCase = true)) {
                    put(k, v)
                }
            }
            if (spec.isBackground && !keys.any { it.equals("Discourse-Background", ignoreCase = true) }) {
                put("Discourse-Background", "true")
            }
        }
        val formParams = when {
            spec.form != null -> spec.form
            spec.jsonBody != null -> mapOf("__lindo_json_body__" to spec.jsonBody)
            else -> null
        }
        val clientOverride = if (spec.url.contains("/discourse-ai/summarization/", ignoreCase = true)) {
            longReadClient
        } else {
            sharedClient
        }
        val diagSink = BridgeCallDiagSink()
        var preSendFailureTag: String? = null
        val res = withContext(diagSink) {
            executeHttp(
                url = spec.url,
                method = spec.method,
                formParams = formParams,
                extraHeaders = extraHeaders,
                preserveFailure = spec.preserveFailure,
                clientOverride = clientOverride,
                onPreSendFailure = { preSendFailureTag = it }
            )
        } ?: return LindoDiscourseClient.DiscourseHttpReply(
            status = 0,
            body = preSendFailureTag.orEmpty(),
            preSendAbort = preSendFailureTag != null
        )
        val isPausedChallengeRead = res === pausedChallengeRead
        val isLocalCd = res === localCooldownResponse || isPausedChallengeRead
        val isRawTextEndpoint = spec.url.contains("/raw/", ignoreCase = true)
        val is2xxChallengeHtml = !isRawTextEndpoint && res.first in 200..299 &&
            !isSuccessfulApiResponse(res.first, res.second) &&
            looksLikeCloudflareChallenge(res.second)
        val isChallenge = isPausedChallengeRead || (!isLocalCd && (looksLikeCloudflareChallengeResponse(res.first, res.second) || is2xxChallengeHtml))
        val isChallenge429 = isPausedChallengeRead || (res.first == 429 && isChallenge)
        if (!isChallenge && res.first in setOf(502, 503, 504) && spec.operationTag == "fetch_topic_detail") {
            evictHttpConnectionPools()
        }
        val cleanBody = res.second.removePrefix(CF_MITIGATED_CHALLENGE_PREFIX)
        val isUnauth = !isChallenge && (res.first == 401 || (res.first == 403 && cleanBody.contains("not_logged_in")))
        val rateLimitedMs = if (res.first == 429 && !isLocalCd) {
            NetworkPolicyEngine.serverRetryAfterMillis(
                retryAfterHeader = diagSink.retryAfter,
                rateLimitResetHeader = diagSink.rateLimitReset,
                bodyText = cleanBody
            )
        } else {
            null
        }
        return LindoDiscourseClient.DiscourseHttpReply(
            status = res.first,
            body = cleanBody,
            isChallenge = isChallenge,
            isChallenge429 = isChallenge429,
            isUnauthenticated = isUnauth,
            localCooldown = isLocalCd,
            rateLimitedMs = rateLimitedMs
        )
    }

    internal suspend fun callDiscourse(
        op: String,
        params: JsonObject = JsonObject(emptyMap())
    ): Result<JsonElement> = AccountSessionGate.read {
        val isReadOp = LindoDiscourseClient.isReadOnlyOp(op, params)
        val isBackgroundOp = (params["background"] as? JsonPrimitive)?.booleanOrNull == true ||
            op == "record_template_use" ||
            op == "send_topic_timings" ||
            (op == "save_cloud_draft" && (params["background"] as? JsonPrimitive)?.booleanOrNull != false) ||
            (op == "fetch_cloud_draft_by_key" && (params["background"] as? JsonPrimitive)?.booleanOrNull != false)
        // M6: Pause background Discourse calls while app is backgrounded instead of hitting timeout,
        // while exempting `send_topic_timings` so onPause() final reading-time flush still ships.
        if (isBackgroundOp && op != "send_topic_timings" && !UserPresenceService.isForeground) {
            return@read Result.failure(
                LindoDiscourseClient.DiscourseCallFailure(
                    code = "app_paused",
                    messageZh = platformCopy("应用处于后台，已暂停非关键请求", "Ứng dụng chạy ở chế độ nền, các yêu cầu không quan trọng đã bị tạm dừng"),
                    status = 0,
                    retryable = true,
                    isChallenge = false,
                    isUnauthenticated = false
                )
            )
        }
        if (isBackgroundOp && op != "send_topic_timings" && isBackgroundChallengeCooldownActive()) {
            val pauseReason = backgroundDispatchPause(
                method = if (isReadOp) "GET" else "POST",
                url = "https://linux.do/discourse/$op"
            )
            if (pauseReason != null) {
                LinDoDiagnosticLogger.info(
                    DiagnosticCategory.NETWORK,
                    "DiscourseCall",
                    "op=$op sent=false reason=challenge pause=$pauseReason"
                )
                return@read Result.failure(
                    LindoDiscourseClient.DiscourseCallFailure(
                        code = "local_cooldown",
                        messageZh = platformCopy("站点正在限流检查，请稍后重试", "Trang web đang kiểm tra điều tiết, vui lòng thử lại sau."),
                        status = 429,
                        retryable = false,
                        isChallenge = false,
                        isUnauthenticated = false
                    )
                )
            }
        }
        val expectedGen = UserApiKeyAuthManager.sessionGeneration
        try {
            if (!isReadOp) {
                requireConfirmedWriteSession()
            }
            val result = LindoDiscourseClient.call(
                op = op,
                params = params,
                fallbackHttpExecutor = ::executeDiscourseSpecFallback
            )
            if (!isReadOp && UserApiKeyAuthManager.sessionGeneration != expectedGen) {
                return@read Result.failure(
                    LindoDiscourseClient.DiscourseCallFailure(
                        code = "stale_session",
                        messageZh = platformCopy("账号已切换，操作结果暂未确认，请先刷新查看是否已生效", "Tài khoản đã được chuyển đổi và kết quả hoạt động vẫn chưa được xác nhận. Hãy làm mới trước để xem nó có hiệu lực hay không."),
                        status = 0,
                        retryable = false,
                        isChallenge = false,
                        isUnauthenticated = false
                    )
                )
            }
            if (result.isSuccess && isReadOp && !isBackgroundOp) {
                UserPresenceService.recordSuccessfulForegroundRequest()
                UserApiKeyAuthManager.onDirectDiscourseReadSuccess?.invoke()
            }
            result
        } catch (ce: CancellationException) {
            throw ce
        } catch (mutErr: ApiMutationException) {
            Result.failure(
                LindoDiscourseClient.DiscourseCallFailure(
                    code = "mutation_blocked",
                    messageZh = mutErr.message?.takeIf { it.isNotBlank() } ?: platformCopy("操作被阻止，请重试", "Thao tác bị chặn, vui lòng thử lại"),
                    status = 0,
                    retryable = false,
                    isChallenge = false,
                    isUnauthenticated = false,
                    rawError = mutErr.message
                )
            )
        }
    }

    internal fun discourseFailureToApiReadException(
        err: Throwable?,
        isBackground: Boolean = false
    ): ApiReadException {
        val f = err as? LindoDiscourseClient.DiscourseCallFailure
            ?: return ApiReadException(ApiFailureKind.Connection, err)
        if (f.isUnauthenticated) {
            onAuthenticationInvalidated?.invoke()
            return ApiReadException(ApiFailureKind.Authentication, f)
        }
        // M2: Check HTTP 429 BEFORE isChallenge so 429 challenge maps to RateLimited(isChallenge429 = true),
        // matching v1.1.76 and preserving server wait cooldown without forcing a /challenge loop.
        if (f.status == 429) {
            f.rateLimitedMs?.takeIf { it > 0L }?.let { waitMs ->
                if (isBackground) {
                    val now = System.currentTimeMillis()
                    backgroundReadWaitUntilMs.updateAndGet { maxOf(it, now + waitMs) }
                } else {
                    noteRateLimitHit(waitMs)
                }
            }
            return ApiReadException(
                ApiFailureKind.RateLimited,
                f,
                customMessage = f.messageZh,
                isChallenge429 = f.isChallenge || f.isChallenge429
            )
        }
        if (f.isChallenge) {
            return ApiReadException(ApiFailureKind.Verification, f, isChallenge429 = false)
        }
        return when {
            f.status == 403 -> {
                val forbiddenMsg = if (!UserApiKeyAuthManager.isAuthorized()) {
                    platformCopy("该内容需要登录后查看", "Nội dung này yêu cầu đăng nhập để xem")
                } else {
                    f.messageZh
                }
                ApiReadException(ApiFailureKind.PermissionDenied, f, customMessage = forbiddenMsg)
            }
            f.status in 500..599 -> ApiReadException(ApiFailureKind.Server, f, customMessage = f.messageZh)
            f.code == "invalid_payload" -> ApiReadException(ApiFailureKind.InvalidPayload, f)
            else -> ApiReadException(ApiFailureKind.Connection, f, customMessage = f.messageZh)
        }
    }

    internal fun recordDiscourseBooleanFailure(err: Throwable?): Boolean {
        val f = err as? LindoDiscourseClient.DiscourseCallFailure
        if (f?.isUnauthenticated == true) {
            onAuthenticationInvalidated?.invoke()
        }
        val msg = when {
            f == null -> err?.message
            f.isChallenge && f.status != 429 -> LinDoNetworkCopy.SITE_VERIFICATION_REQUIRED.text
            f.status == 0 && f.code == "transport_error" -> null
            else -> f.messageZh.takeIf { it.isNotBlank() }
        }
        recordBooleanMutationError(msg)
        return false
    }

    suspend fun fetchPostRawMarkdown(
        postId: Int,
        topicId: Int? = null,
        postNumber: Int? = null
    ): String? = withContext(Dispatchers.IO) {
        val obj = callDiscourse(
            "fetch_post_raw",
            buildJsonObject {
                put("postId", postId)
                topicId?.takeIf { it > 0 }?.let { put("topicId", it) }
                postNumber?.takeIf { it > 0 }?.let { put("postNumber", it) }
            }
        ).getOrNull() as? JsonObject ?: return@withContext null
        obj["raw"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
    }

    /**
     * 更新话题标题、所属分类与标签 (`PUT /t/-/{topicId}.json`)
     */
    suspend fun updateTopicMetadata(
        topicId: Int,
        title: String,
        categoryId: Int?,
        tags: List<String> = emptyList(),
        includeCategoryAndTags: Boolean = true,
        tagIds: Map<String, Int> = emptyMap()
    ): Boolean = withContext(Dispatchers.IO) {
        val cleanTags = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val res = callDiscourse(
            "update_topic_metadata",
            buildJsonObject {
                put("topicId", topicId)
                put("title", title.trim())
                put("includeCategoryAndTags", includeCategoryAndTags)
                if (includeCategoryAndTags) {
                    categoryId?.takeIf { it > 0 }?.let { put("categoryId", it) }
                    put("tags", buildJsonArray { cleanTags.forEach { add(JsonPrimitive(it)) } })
                    val validTagIds = tagIds.filterValues { it > 0 }
                    if (validTagIds.isNotEmpty()) {
                        put("tagIds", buildJsonObject {
                            validTagIds.forEach { (name, id) -> put(name, JsonPrimitive(id)) }
                        })
                    }
                }
            }
        )
        res.fold(
            onSuccess = { true },
            onFailure = { err ->
                val f = err as? LindoDiscourseClient.DiscourseCallFailure
                if (f != null && (f.isChallenge || f.isUnauthenticated || f.status == 0)) {
                    throw discourseFailureToApiReadException(f)
                }
                throw ApiMutationException(f?.messageZh?.ifBlank { platformCopy("更新话题失败", "Không thể cập nhật chủ đề") } ?: (err.message ?: platformCopy("更新话题失败", "Không thể cập nhật chủ đề")))
            }
        )
    }

    private val lastBooleanMutationErrorThreadLocal = ThreadLocal<String?>()

    @Volatile
    private var lastBooleanMutationErrorMessage: String? = null

    internal fun recordBooleanMutationError(message: String?) {
        lastBooleanMutationErrorThreadLocal.set(message)
        lastBooleanMutationErrorMessage = message
    }

    fun lastMutationErrorOr(defaultMsg: String): String =
        lastBooleanMutationErrorThreadLocal.get() ?: lastBooleanMutationErrorMessage ?: defaultMsg

    private fun checkBooleanMutationResponse(res: Pair<Int, String>?): Boolean {
        if (res == null) {
            recordBooleanMutationError(null)
            return false
        }
        val (status, rawBody) = res
        if (status in 200..299) {
            if (isSuccessfulApiResponse(status, rawBody)) {
                recordBooleanMutationError(null)
                return true
            }
            recordBooleanMutationError(
                if (looksLikeCloudflareChallenge(rawBody)) LinDoNetworkCopy.SITE_VERIFICATION_REQUIRED.text else null
            )
            return false
        }
        if (looksLikeCloudflareChallenge(rawBody)) {
            recordBooleanMutationError(LinDoNetworkCopy.SITE_VERIFICATION_REQUIRED.text)
            return false
        }
        val body = rawBody.removePrefix(CF_MITIGATED_CHALLENGE_PREFIX).trimStart()
        val root = if (body.startsWith("{")) {
            runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
        } else {
            null
        }
        val rawErrorType = root?.get("error_type")?.jsonPrimitive?.contentOrNull?.lowercase().orEmpty()
        val errorType = DiscourseErrorType.fromRaw(rawErrorType)
        val jsonMessages = when (val errs = root?.get("errors")) {
            is JsonArray -> errs.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank) }
            is JsonPrimitive -> listOfNotNull(errs.contentOrNull?.takeIf(String::isNotBlank))
            else -> emptyList()
        }.ifEmpty {
            listOfNotNull(
                (root?.get("error") as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank),
                (root?.get("message") as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)
            )
        }
        val extractedJsonError = if (jsonMessages.isNotEmpty()) {
            org.jsoup.Jsoup.parse(jsonMessages.joinToString("；")).text().trim()
                .takeIf { it.isNotEmpty() }
                ?.take(200)
        } else {
            null
        }
        val isKeyOnlyJson403 = status == 403 &&
            !UserApiKeyAuthManager.hasValidWebSessionCookie() &&
            !UserApiKeyAuthManager.getApiKey().isNullOrBlank() &&
            (root?.containsKey("errors") == true || rawErrorType.isNotEmpty())
        if (status == 401 || (status == 403 && errorType == DiscourseErrorType.NOT_LOGGED_IN) || isKeyOnlyJson403) {
            onAuthenticationInvalidated?.invoke()
        }
        val resolvedError = when {
            status == 401 || (status == 403 && errorType == DiscourseErrorType.NOT_LOGGED_IN) ->
                extractedJsonError ?: LinDoNetworkCopy.AUTH_EXPIRED_RELOGIN.text
            status == 429 ->
                extractedJsonError ?: LinDoNetworkCopy.ACTION_RATE_LIMITED.text
            extractedJsonError != null ->
                extractedJsonError
            else -> null
        }
        recordBooleanMutationError(resolvedError)
        return false
    }

    private suspend inline fun executeBooleanMutation(
        block: suspend () -> Pair<Int, String>?
    ): Boolean = try {
        checkBooleanMutationResponse(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (err: ApiMutationException) {
        recordBooleanMutationError(err.message)
        false
    }

    /**
     * 删除自己发布的评论楼层 (`DELETE /posts/{id}.json`)
     */
    suspend fun deletePost(postId: Int): Boolean = withContext(Dispatchers.IO) {
        val res = callDiscourse("delete_post", buildJsonObject { put("postId", postId) })
        res.fold(
            onSuccess = {
                recordBooleanMutationError(null)
                true
            },
            onFailure = { recordDiscourseBooleanFailure(it) }
        )
    }

    internal const val READ_HISTORY_PAGE0_CACHE_TTL_MS = 60_000L
    private val readHistoryCacheLock = Any()
    private val readHistoryPage0Mutex = Mutex()
    private data class ReadHistoryPage0Snapshot(
        val sessionGeneration: Long,
        val fetchedAtMs: Long,
        val topics: List<TopicSummary>
    )
    private var readHistoryPage0Snapshot: ReadHistoryPage0Snapshot? = null

    internal fun clearReadHistoryPage0Cache() {
        synchronized(readHistoryCacheLock) {
            readHistoryPage0Snapshot = null
        }
        readHistoryWaitDeadline.value = 0L
    }

    internal fun getReadHistoryRateLimitRemainingMs(nowMs: Long = System.currentTimeMillis()): Long {
        val until = maxOf(
            readHistoryWaitDeadline.value,
            serverWaitDeadline.value,
            rateLimitedUntilMs.get()
        )
        return (until - nowMs).coerceAtLeast(0L)
    }

    /**
     * 拉取用户最近已读话题历史 (`/read.json`)：
     * - 首屏 (`page == 0`) 具备 60s 短时内存缓存与单飞去重 (`readHistoryPage0Mutex`)，避免反复进出历史页重复打 `/read.json`；
     * - 手动刷新传 `forceRefresh = true` 穿透缓存；
     * - 遭遇 HTTP 429 时记录退避截止时间，供历史页错误卡片展示倒计时并拦截连点重试。
     */
    suspend fun fetchReadHistoryTopics(
        page: Int = 0,
        forceRefresh: Boolean = false
    ): List<TopicSummary> = withContext(Dispatchers.IO) {
        val cleanPage = page.coerceAtLeast(0)
        val gen = UserApiKeyAuthManager.sessionGeneration
        if (cleanPage == 0 && !forceRefresh) {
            val now = System.currentTimeMillis()
            synchronized(readHistoryCacheLock) {
                val snap = readHistoryPage0Snapshot
                if (snap != null && snap.sessionGeneration == gen && now - snap.fetchedAtMs in 0..READ_HISTORY_PAGE0_CACHE_TTL_MS) {
                    return@withContext snap.topics
                }
            }
        }
        suspend fun loadRaw(): List<TopicSummary> {
            return try {
                val res = callDiscourse(
                    "fetch_read_history_topics",
                    buildJsonObject {
                        put("page", cleanPage)
                        put("background", false)
                    }
                )
                val root = res.getOrElse { throw discourseFailureToApiReadException(it) } as? JsonObject
                    ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
                val arr = root["topics"] as? JsonArray ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
                val topics = arr.mapNotNull { (it as? JsonObject)?.let { obj -> mapDiscourseTopicSummary(obj) } }
                readHistoryWaitDeadline.value = 0L
                if (cleanPage == 0) {
                    val now = System.currentTimeMillis()
                    synchronized(readHistoryCacheLock) {
                        if (gen == UserApiKeyAuthManager.sessionGeneration) {
                            readHistoryPage0Snapshot = ReadHistoryPage0Snapshot(gen, now, topics)
                        }
                    }
                }
                topics
            } catch (error: ApiReadException) {
                if (error.kind == ApiFailureKind.RateLimited && !error.isChallenge429) {
                    val now = System.currentTimeMillis()
                    val parsedWait = NetworkPolicyEngine.serverRetryAfterMillis(null, bodyText = error.message, nowMs = now)
                    val activeWait = maxOf(
                        (serverWaitDeadline.value - now).coerceAtLeast(0L),
                        getTransientRateLimitRemainingMs(),
                        parsedWait ?: 0L,
                        6_000L
                    )
                    readHistoryWaitDeadline.update { maxOf(it, now + activeWait) }
                }
                throw error
            }
        }
        if (cleanPage == 0) {
            readHistoryPage0Mutex.withLock {
                if (!forceRefresh) {
                    val now = System.currentTimeMillis()
                    val cached = synchronized(readHistoryCacheLock) {
                        readHistoryPage0Snapshot?.takeIf {
                            it.sessionGeneration == gen && now - it.fetchedAtMs in 0..READ_HISTORY_PAGE0_CACHE_TTL_MS
                        }?.topics
                    }
                    if (cached != null) return@withLock cached
                }
                loadRaw()
            }
        } else {
            loadRaw()
        }
    }

    /**
     * 收藏 / 取消收藏指定话题到个人书签（现代 Discourse API：`POST /bookmarks.json` & `DELETE /bookmarks/{id}.json`；
     * 取消收藏时若未知书签 ID，回退 `PUT /t/{topicId}/remove_bookmarks.json`）
     */
    suspend fun setTopicBookmark(
        topicId: Int,
        bookmarked: Boolean,
        firstPostId: Int? = null,
        existingBookmarkId: Int? = null
    ): Boolean = withContext(Dispatchers.IO) {
        if (topicId <= 0) return@withContext false
        if (bookmarked) {
            val targetPostId = firstPostId?.takeIf { it > 0 }
            val saveRes = callDiscourse(
                "save_bookmark",
                buildJsonObject {
                    put("bookmarkableId", targetPostId ?: topicId)
                    put("bookmarkableType", if (targetPostId != null) "Post" else "Topic")
                    put("autoDeletePreference", 0)
                }
            )
            saveRes.fold(
                onSuccess = { data ->
                    val createdId = (data as? JsonObject)?.get("id")?.jsonPrimitive?.intOrNull?.takeIf { it > 0 }
                    if (createdId != null) {
                        putBounded(topicBookmarkIdCache, topicId, createdId, maxEntries = 300)
                    }
                    recordBooleanMutationError(null)
                    true
                },
                onFailure = { recordDiscourseBooleanFailure(it) }
            )
        } else {
            val targetBookmarkId = existingBookmarkId?.takeIf { it > 0 }
                ?: topicBookmarkIdCache[topicId]?.takeIf { it > 0 }
            val unbookmarkRes = if (targetBookmarkId != null) {
                callDiscourse("delete_bookmark", buildJsonObject { put("bookmarkId", targetBookmarkId) })
            } else {
                callDiscourse("remove_topic_bookmarks", buildJsonObject { put("topicId", topicId) })
            }
            unbookmarkRes.fold(
                onSuccess = {
                    topicBookmarkIdCache.remove(topicId)
                    recordBooleanMutationError(null)
                    true
                },
                onFailure = { recordDiscourseBooleanFailure(it) }
            )
        }
    }

    fun cachedTopicBookmarkId(topicId: Int): Int? =
        topicBookmarkIdCache[topicId]?.takeIf { it > 0 }

    /**
     * 按书签 ID 删除单条个人书签 (`DELETE /bookmarks/{bookmarkId}.json`)
     */
    suspend fun deleteBookmark(bookmarkId: Int): Boolean = withContext(Dispatchers.IO) {
        if (bookmarkId <= 0) return@withContext false
        val res = callDiscourse("delete_bookmark", buildJsonObject { put("bookmarkId", bookmarkId) })
        res.fold(
            onSuccess = {
                recordBooleanMutationError(null)
                topicBookmarkIdCache.entries.removeIf { it.value == bookmarkId }
                true
            },
            onFailure = { recordDiscourseBooleanFailure(it) }
        )
    }

    suspend fun archivePrivateMessage(topicId: Int, archived: Boolean = true): Boolean = withContext(Dispatchers.IO) {
        val res = callDiscourse(
            "archive_private_message",
            buildJsonObject {
                put("topicId", topicId)
                put("archived", archived)
            }
        )
        res.fold(
            onSuccess = { true },
            onFailure = { err ->
                val f = err as? LindoDiscourseClient.DiscourseCallFailure
                if (f?.isUnauthenticated == true) onAuthenticationInvalidated?.invoke()
                if (f?.status == 429 && f.isChallenge) f.rateLimitedMs?.takeIf { it > 0L }?.let { noteRateLimitHit(it) }
                val msg = when {
                    f?.isChallenge == true && f.status != 429 -> LinDoNetworkCopy.SITE_VERIFICATION_REQUIRED.text
                    else -> f?.messageZh?.ifBlank { platformCopy("归档私信失败", "Không thể lưu trữ tin nhắn riêng") } ?: (err.message ?: platformCopy("归档私信失败", "Không thể lưu trữ tin nhắn riêng"))
                }
                throw ApiMutationException(msg)
            }
        )
    }

    internal val consolidatedCountExtractRegex = Regex(
        ""platformCopy("^(\d+)\s*(?:个|条|位|次)?\s*(?:新)?(?:回复|消息|用户|人|发言|赞|replies|users|messages|notifications).*$", "^(\\d+)\\s*(?: Piece|article|bit|time)?\\s*(?:new)?(?:reply|message|user|person|speak|like|replies|users|messages|thông báo).*$")"",
        RegexOption.IGNORE_CASE
    )

    private val dottedI18nKeyRegex = Regex(
        """^[a-z0-9_]+(?:\.[a-z0-9_]+)+$""",
        RegexOption.IGNORE_CASE
    )

    internal fun translateNotificationCustomMessage(raw: String?): String =
        LindoDiscourseClient.translateNotificationMessage(raw)

    internal fun formatNotificationGroupSummary(nType: Int, groupName: String, count: Int): String =
        LindoDiscourseClient.formatNotificationGroupSummary(nType, groupName, count)

    private fun mapDiscourseNotificationItem(obj: JsonObject): UserNotificationItem? {
        val id = obj["id"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 } ?: return null
        val systemActor = LinDoCommonCopy.SYSTEM_ACTOR.text
        val nType = obj["notificationType"]?.jsonPrimitive?.intOrNull ?: 0
        val kind = DiscourseNotificationKind.fromCode(nType)
        val topicId = obj["topicId"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull ?: 0
        val postNumber = obj["postNumber"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 } ?: 1
        val originalPostId = obj["originalPostId"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull ?: 0
        val cachedPostAuthor = when {
            kind.needsPostAuthorLookup && originalPostId > 0 -> postAuthorCache[originalPostId]
            else -> null
        } ?: when {
            (kind == DiscourseNotificationKind.WATCHING_FIRST_POST || kind == DiscourseNotificationKind.PLUGIN_FOLLOW_TOPIC) && topicId > 0 ->
                topicOpCache[topicId]
            kind == DiscourseNotificationKind.WATCHING_CATEGORY_OR_TAG && topicId > 0 && postNumber <= 1 ->
                topicOpCache[topicId]
            else -> null
        }
        val rustPrimary = obj["primaryActor"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val primaryActor = rustPrimary
            ?: cachedPostAuthor?.username?.takeIf { it.isNotBlank() && it != "linuxdo" }
            ?: systemActor
        val rustActor = obj["actorUsername"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val actor = rustActor ?: primaryActor
        val primaryActorUsername = primaryActor.takeIf { it != systemActor }
        val cachedVisual = primaryActorUsername?.let { getCachedUserVisualMeta(it) }
        val rawTpl = obj["actorAvatarTemplate"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val actingAvatarTemplate = rawTpl
            ?: cachedPostAuthor?.avatarTemplate?.takeIf { it.isNotBlank() }
            ?: primaryActorUsername?.let { getCachedUserAvatar(it) }
        if (!primaryActorUsername.isNullOrBlank() && !actingAvatarTemplate.isNullOrBlank()) {
            cacheUserAvatar(primaryActorUsername, actingAvatarTemplate)
        }
        return UserNotificationItem(
            id = id,
            notificationType = nType,
            isPrivateMessage = obj["isPrivateMessage"]?.jsonPrimitive?.booleanOrNull == true,
            read = obj["read"]?.jsonPrimitive?.booleanOrNull ?: true,
            createdAtText = formatRelativeTime(obj["createdAt"]?.jsonPrimitive?.contentOrNull),
            topicId = topicId,
            postNumber = postNumber,
            originalPostId = originalPostId,
            slug = obj["slug"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull.orEmpty(),
            title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            actingUsername = actor,
            actingAvatarTemplate = actingAvatarTemplate,
            actingPrimaryGroupName = cachedPostAuthor?.primaryGroupName ?: cachedVisual?.primaryGroupName,
            actingAnimatedAvatar = cachedPostAuthor?.animatedAvatar ?: cachedVisual?.animatedAvatar,
            actingFlair = cachedPostAuthor?.flair?.takeIf { it.hasFlair } ?: cachedVisual?.flair ?: FlairInfo(),
            excerpt = obj["excerpt"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull.orEmpty(),
            count = obj["count"]?.jsonPrimitive?.intOrNull ?: 0,
            reactionIcon = obj["reactionIcon"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull.orEmpty(),
            badgeId = obj["badgeId"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull ?: 0,
            badgeName = obj["badgeName"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull.orEmpty(),
            chatChannelId = obj["chatChannelId"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull ?: 0,
            groupName = obj["groupName"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull.orEmpty(),
            customActionLabel = obj["customActionLabel"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull.orEmpty()
        )
    }

    private fun mapDiscourseNotificationsData(data: JsonObject): List<UserNotificationItem>? {
        (data["avatarWarmups"] as? JsonArray)?.forEach { elem ->
            val w = elem as? JsonObject ?: return@forEach
            val u = w["username"]?.jsonPrimitive?.contentOrNull
            val tpl = w["avatarTemplate"]?.jsonPrimitive?.contentOrNull
            if (!u.isNullOrBlank() && !tpl.isNullOrBlank()) {
                cacheUserAvatar(u, tpl)
            }
        }
        val arr = data["items"] as? JsonArray ?: return null
        return arr.mapNotNull { (it as? JsonObject)?.let(::mapDiscourseNotificationItem) }
    }

    internal fun parseNotificationItemsFromRoot(root: JsonObject): List<UserNotificationItem>? {
        val data = LindoDiscourseClient.callPure(
            "parse_notifications_payload",
            buildJsonObject { put("root", root) }
        ).getOrNull() as? JsonObject ?: return null
        return mapDiscourseNotificationsData(data)
    }

    internal fun normalizeNotificationsLoadMoreUrl(raw: String?): String? =
        LindoDiscourseClient.normalizeNotificationsLoadMoreUrl(raw)

    internal sealed interface UnreadRefreshOutcome {
        data class Updated(val total: Int) : UnreadRefreshOutcome
        data object LocalCooldown : UnreadRefreshOutcome
        data object Failed : UnreadRefreshOutcome
    }

    internal val pendingForcedUnreadRefresh = java.util.concurrent.atomic.AtomicBoolean(false)

    private suspend fun probeRecentNotificationsQuietlyOutcome(
        expectedUsername: String?,
        extraHeaders: Map<String, String>,
        expectedGeneration: Long = UserApiKeyAuthManager.sessionGeneration
    ): Pair<List<UserNotificationItem>?, Boolean> {
        if (isAuthFailureCooldownActive()) return null to false
        val dispatched = forumUnread.version
        val read = AuthCheck(authCheckKey())
        val isBg = extraHeaders["Discourse-Background"] == "true"
        val res = callDiscourse(
            "fetch_notifications_page",
            buildJsonObject { put("background", isBg) }
        )
        if (res.isFailure) {
            val f = res.exceptionOrNull() as? LindoDiscourseClient.DiscourseCallFailure
            val wasLocalCd = f?.localCooldown == true
            if (f != null && !f.isChallenge && (f.status == 401 || f.isUnauthenticated)) {
                if (expectedGeneration == UserApiKeyAuthManager.sessionGeneration && read.key == authCheckKey()) {
                    scheduleAuthVerificationIfNeeded(passive = isBg)
                }
            }
            return null to wasLocalCd
        }
        val data = res.getOrNull() as? JsonObject ?: return null to false
        val parsedItems = mapDiscourseNotificationsData(data) ?: return null to false
        val nextPageUrl = data["nextPageUrl"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull
        val items = if (UserApiKeyAuthManager.isAuthorized() && UserApiKeyAuthManager.sessionGeneration == expectedGeneration) {
            if (!notePrivateRead(read)) return null to false
            if (dispatched != forumUnread.version) return getCachedRecentNotifications(expectedUsername) to false
            storeRecentNotificationsCache(expectedUsername, parsedItems, nextPageUrl).items
        } else null
        return items to false
    }

    private suspend fun probeRecentNotificationsQuietly(
        expectedUsername: String?,
        extraHeaders: Map<String, String>,
        expectedGeneration: Long = UserApiKeyAuthManager.sessionGeneration
    ): List<UserNotificationItem>? =
        probeRecentNotificationsQuietlyOutcome(expectedUsername, extraHeaders, expectedGeneration).first

    private suspend fun <T> chatRequest(owner: String, channel: Int, block: suspend () -> T): T =
        withContext(Dispatchers.IO) {
            AccountSessionGate.read {
                require(channel > 0)
                if (owner.isBlank() || !UserApiKeyAuthManager.isAuthorized() || owner != UserApiKeyAuthManager.currentUser?.username)
                    throw ApiReadException(ApiFailureKind.Authentication)
                block()
            }
        }

    internal suspend fun fetchChatHistory(
        owner: String,
        channel: Int,
        before: Long?,
        background: Boolean = false
    ) = chatRequest(owner, channel) {
        val res = callDiscourse(
            "fetch_chat_history",
            buildJsonObject {
                put("channelId", channel)
                if (before != null && before > 0L) put("beforeMessageId", before)
                put("pageSize", 30)
                put("background", background)
            }
        )
        val obj = res.getOrElse { throw discourseFailureToApiReadException(it, isBackground = background) } as? JsonObject
            ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        val payload = if ("messages" in obj) obj else (obj["rawRoot"] as? JsonObject ?: throw ApiReadException(ApiFailureKind.InvalidPayload))
        parseChatMessages(payload, channel)
    }

    internal fun diagnosticSender(): String? = UserApiKeyAuthManager.currentUser?.username?.takeIf {
        UserApiKeyAuthManager.isAuthorized() && it.isNotBlank() && it != "linuxdo_user"
    }

    internal suspend fun sendDiagnosticReport(
        owner: String, generation: Long, fileName: String, report: String
    ): Int = withContext(Dispatchers.IO) {
        var messageDispatched = false
        var confirmedChannelId: Int? = null
        fun ensureSameSender() {
            if (generation != UserApiKeyAuthManager.sessionGeneration || owner != diagnosticSender()) {
                throw DiagnosticSendException(platformCopy("已导出，账号已切换", "Đã xuất, tài khoản đã thay đổi"))
            }
        }
        fun classifyFailure(error: Throwable, duringMessagePost: Boolean): DiagnosticSendException {
            if (error is DiagnosticSendException) return error
            if (generation != UserApiKeyAuthManager.sessionGeneration || owner != diagnosticSender()) {
                return DiagnosticSendException(platformCopy("已导出，账号已切换", "Đã xuất, tài khoản đã thay đổi"), error)
            }
            if (error is ApiReadException) {
                return when (error.kind) {
                    ApiFailureKind.Authentication -> DiagnosticSendException(platformCopy("已导出，账号已切换", "Đã xuất, tài khoản đã thay đổi"), error)
                    ApiFailureKind.Verification -> DiagnosticSendException(platformCopy("已导出，需完成站点验证后再发送", "Đã xuất, cần hoàn tất xác minh trang rồi mới gửi"), error)
                    ApiFailureKind.RateLimited -> DiagnosticSendException(
                        if (error.isChallenge429) platformCopy("已导出，需完成站点验证后再发送", "Đã xuất, cần hoàn tất xác minh trang rồi mới gửi") else platformCopy("已导出，请求较频繁，未发送", "Đã xuất, yêu cầu quá dày nên chưa gửi"),
                        error
                    )
                    ApiFailureKind.PermissionDenied -> DiagnosticSendException(platformCopy("已导出，未发送", "Đã xuất, chưa gửi"), error)
                    ApiFailureKind.Connection, ApiFailureKind.Server, ApiFailureKind.InvalidPayload ->
                        DiagnosticSendException(
                            if (duringMessagePost) platformCopy("已导出，发送未确认，请查看聊天", "Đã xuất, chưa xác nhận đã gửi, hãy xem trò chuyện") else platformCopy("已导出，未发送", "Đã xuất, chưa gửi"),
                            error
                        )
                }
            }
            if (error is ApiMutationException) {
                val msg = error.message.orEmpty()
                val notice = if (msg.contains(platformCopy("登录", "Đăng nhập"))) platformCopy("已导出，登录状态异常，请重新登录后再发送", "Đã xuất, phiên đăng nhập bất thường, hãy đăng nhập lại rồi gửi") else platformCopy("已导出，未发送", "Đã xuất, chưa gửi")
                return DiagnosticSendException(notice, error)
            }
            return DiagnosticSendException(
                if (duringMessagePost) platformCopy("已导出，发送未确认，请查看聊天", "Đã xuất, chưa xác nhận đã gửi, hãy xem trò chuyện") else platformCopy("已导出，未发送", "Đã xuất, chưa gửi"),
                error
            )
        }
        try {
            AccountSessionGate.read {
                ensureSameSender()
                val author = AuthorFeedbackSpec.AUTHOR_USERNAME
                val openRes = callDiscourse(
                    "open_direct_chat_channel",
                    buildJsonObject { put("targetUsername", author) }
                )
                val openObj = openRes.getOrElse { err ->
                    val f = err as? LindoDiscourseClient.DiscourseCallFailure
                    if (f?.code == "mutation_blocked") {
                        throw ApiMutationException(f.messageZh)
                    }
                    throw discourseFailureToApiReadException(err)
                } as? JsonObject
                    ?: throw DiagnosticSendException(platformCopy("已导出，未发送", "Đã xuất, chưa gửi"))
                val channel = openObj["channel"] as? JsonObject
                val id = channel?.get("id")?.jsonPrimitive?.intOrNull
                val chat = channel?.get("chatable") as? JsonObject
                val users = chat?.get("users") as? JsonArray
                val peer = users?.singleOrNull() as? JsonObject
                // Require one explicit recipient even for a self DM. Never guess from a title or cached room.
                if (id == null || id <= 0 || channel["chatable_type"]?.jsonPrimitive?.contentOrNull != "DirectMessage" ||
                    chat?.get("group") != JsonPrimitive(false) ||
                    !peer?.get("username")?.jsonPrimitive?.contentOrNull.equals(author, ignoreCase = true)
                ) {
                    throw DiagnosticSendException(platformCopy("已导出，未发送", "Đã xuất, chưa gửi"))
                }
                ensureSameSender()
                val file = uploadChatFile(owner, id, fileName.removeSuffix(".log") + ".txt", "text/plain", report.encodeToByteArray())
                ensureSameSender()
                messageDispatched = true
                sendChatMessage(owner, id, platformCopy("Lindo 诊断日志", "Nhật ký chẩn đoán Lindo"), uploadId = file.id)
                confirmedChannelId = id
                id
            }
        } catch (cancelled: CancellationException) {
            confirmedChannelId?.let { return@withContext it }
            ensureActive()
            throw classifyFailure(cancelled, duringMessagePost = messageDispatched)
        } catch (error: Throwable) {
            throw classifyFailure(error, duringMessagePost = messageDispatched)
        }
    }

    internal suspend fun uploadChatFile(owner: String, channel: Int, name: String, mime: String, bytes: ByteArray) =
        chatRequest(owner, channel) {
            require(bytes.isNotEmpty()) { platformCopy("无法上传空文件", "Không thể tải lên tệp rỗng") }
            val uploaded = uploadMediaToLinuxDo(name, mime, bytes, uploadType = "chat-composer")
            uploaded?.let {
                chatAttachment(
                    id = it.uploadId,
                    filename = it.originalFilename,
                    rawUrl = it.fullUrl,
                    width = it.width,
                    height = it.height,
                    isImageHint = it.isImage
                )
            } ?: error(platformCopy("未取得有效的附件信息，请检查后重新选择", "Không lấy được thông tin tệp đính kèm hợp lệ, hãy kiểm tra rồi chọn lại"))
        }

    internal suspend fun chatTemplates(owner: String, channel: Int) = chatRequest(owner, channel) {
        fetchForumTemplates()
    }

    internal suspend fun sendChatMessage(owner: String, channel: Int, message: String, replyTo: Long? = null,
                                         uploadId: Long? = null) = chatRequest(owner, channel) {
        require(message.isNotBlank() || uploadId != null)
        if (uploadId != null) require(uploadId > 0)
        if (replyTo != null) require(replyTo > 0)
        val res = callDiscourse(
            "send_chat_message",
            buildJsonObject {
                put("channelId", channel)
                put("message", message)
                if (replyTo != null) put("replyToId", replyTo)
                if (uploadId != null) put("uploadId", uploadId)
            }
        )
        val obj = res.getOrElse { err ->
            val f = err as? LindoDiscourseClient.DiscourseCallFailure
            if (f != null && f.isUnauthenticated) onAuthenticationInvalidated?.invoke()
            if (f != null && !f.isChallenge && !f.isUnauthenticated &&
                (f.status == 429 || f.status == 422 || f.status == 400 || f.code == "business_error" || f.code == "mutation_blocked")
            ) {
                throw ApiMutationException(f.rawError?.takeIf { it.isNotBlank() } ?: f.messageZh)
            }
            throw discourseFailureToApiReadException(err)
        } as? JsonObject
            ?: throw ApiReadException(ApiFailureKind.InvalidPayload, customMessage = platformCopy("未确认发送结果，请先刷新核对", "Chưa xác nhận kết quả gửi, hãy làm mới để kiểm tra"))
        obj["messageId"]?.jsonPrimitive?.longOrNull?.takeIf { it > 0L }
            ?: throw ApiReadException(ApiFailureKind.InvalidPayload, customMessage = platformCopy("未确认发送结果，请先刷新核对", "Chưa xác nhận kết quả gửi, hãy làm mới để kiểm tra"))
    }

    internal suspend fun markChatRead(owner: String, channel: Int, id: Long) = chatRequest(owner, channel) {
        require(id > 0)
        if (isBackgroundReadWaiting(System.currentTimeMillis()) || isBackgroundChallengeCooldownActive() ||
            shouldDeferBackgroundNotificationDrain() || hasActiveServerRateLimitWait() ||
            getTransientRateLimitRemainingMs() > 0) throw ApiReadException(ApiFailureKind.RateLimited)
        val res = callDiscourse(
            "mark_chat_read",
            buildJsonObject {
                put("channelId", channel)
                put("messageId", id)
                put("background", true)
            }
        )
        res.getOrElse { err ->
            val f = err as? LindoDiscourseClient.DiscourseCallFailure
            if (f != null && !f.isChallenge && !f.isUnauthenticated &&
                (f.status == 429 || f.status == 422 || f.status == 400 || f.code == "business_error" || f.code == "mutation_blocked")
            ) {
                throw ApiMutationException(f.rawError?.takeIf { it.isNotBlank() } ?: f.messageZh)
            }
            throw discourseFailureToApiReadException(err, isBackground = true)
        }
    }

    internal fun isDirectChatSnapshotLocallyDeferred(nowMs: Long = System.currentTimeMillis()): Boolean =
        isRateLimitedNow() ||
            isBackgroundReadWaiting(nowMs) ||
            isBackgroundChallengeCooldownActive(nowMs) ||
            isPostVerifyBackgroundQuietActive(nowMs) ||
            shouldDeferBackgroundNotificationDrain()

    internal suspend fun fetchDirectChatSnapshot(
        userId: Int,
        username: String,
        interactive: Boolean = false
    ): DirectChatSnapshot? = withContext(Dispatchers.IO) {
        fun sameAccount() = UserApiKeyAuthManager.isAuthorized() && UserApiKeyAuthManager.currentUser?.username == username
        if (!sameAccount()) return@withContext null
        if (!interactive && isDirectChatSnapshotLocallyDeferred()) return@withContext null
        val generation = UserApiKeyAuthManager.sessionGeneration
        val read = AuthCheck(authCheckKey())
        val obj = callDiscourse(
            "fetch_chat_channels",
            buildJsonObject { put("background", !interactive) }
        ).getOrNull() as? JsonObject ?: return@withContext null
        if (!sameAccount() || UserApiKeyAuthManager.sessionGeneration != generation) return@withContext null
        val data = if ("directMessageChannels" in obj || "channelTracking" in obj) obj else (obj["rawRoot"] as? JsonObject ?: return@withContext null)
        parseDirectChatSnapshot(data, userId)?.also { snap ->
            if (!notePrivateRead(read)) return@withContext null
            ChatReadCoordinator.reconcileChannelSnapshot(username, snap.channels)
            if (ChatReadCoordinator.snapshotPendingReads(username).isNotEmpty()) {
                drainPendingChatReadsAsync(username)
            }
        }
    }

    internal suspend fun refreshUnreadNotificationsOutcome(background: Boolean = true): UnreadRefreshOutcome = withContext(Dispatchers.IO) {
        if (!UserApiKeyAuthManager.isAuthorized()) {
            UserApiKeyAuthManager.updateCachedUnreadNotifications(0)
            return@withContext UnreadRefreshOutcome.Updated(0)
        }
        val startGen = UserApiKeyAuthManager.sessionGeneration
        val expectedUsername = UserApiKeyAuthManager.currentUser?.username
        val headers = if (background) mapOf("Discourse-Background" to "true") else emptyMap()
        val (items, wasLocalCd) = probeRecentNotificationsQuietlyOutcome(expectedUsername, headers, startGen)
        if (items == null) {
            return@withContext if (wasLocalCd) UnreadRefreshOutcome.LocalCooldown else UnreadRefreshOutcome.Failed
        }
        if (!UserApiKeyAuthManager.isAuthorized() || UserApiKeyAuthManager.sessionGeneration != startGen) {
            return@withContext UnreadRefreshOutcome.Failed
        }
        val total = forumUnread.counts.value?.total ?: return@withContext UnreadRefreshOutcome.Failed
        UnreadRefreshOutcome.Updated(total)
    }

    suspend fun refreshUnreadNotifications(background: Boolean = true): Int? =
        (refreshUnreadNotificationsOutcome(background) as? UnreadRefreshOutcome.Updated)?.total

    /**
     * 拉取当前登录用户的通知列表（经统一 Rust `fetch_notifications_page`）
     */
    suspend fun fetchUserNotificationsPage(nextPageUrl: String? = null): NotificationFeedPage = withContext(Dispatchers.IO) {
        markForegroundPriority(1_800L)
        val startGen = UserApiKeyAuthManager.sessionGeneration
        val expectedUsername = UserApiKeyAuthManager.currentUser?.username
        val read = AuthCheck(authCheckKey())
        val isFirstPage = nextPageUrl.isNullOrBlank()
        val readAllAtDispatch = markAllNotificationsVersion
        val normalizedNext = if (isFirstPage) null else {
            normalizeNotificationsLoadMoreUrl(nextPageUrl)
                ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        }
        val res = callDiscourse(
            "fetch_notifications_page",
            buildJsonObject {
                if (normalizedNext != null) put("nextPageUrl", normalizedNext)
                put("background", false)
            }
        )
        val data = res.getOrElse { throw discourseFailureToApiReadException(it) } as? JsonObject
            ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        val parsedItems = mapDiscourseNotificationsData(data)
            ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        val resolvedNextUrl = data["nextPageUrl"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull
        if (UserApiKeyAuthManager.sessionGeneration != startGen) throw ApiReadException(ApiFailureKind.Authentication)
        if (isFirstPage && UserApiKeyAuthManager.isAuthorized()) {
            if (!notePrivateRead(read)) throw ApiReadException(ApiFailureKind.Authentication)
            storeRecentNotificationsCache(expectedUsername, parsedItems, resolvedNextUrl)
        } else {
            val page = NotificationFeedPage(resolveOverlayedNotifications(expectedUsername, parsedItems), resolvedNextUrl)
            if (!isFirstPage && UserApiKeyAuthManager.isAuthorized() && normalizedNext != null) {
                appendNotificationPage(expectedUsername, normalizedNext, page, readAllAtDispatch)
            } else page
        }
    }

    suspend fun fetchUserNotifications(nextPageUrl: String? = null): List<UserNotificationItem> =
        fetchUserNotificationsPage(nextPageUrl).items

    /**
     * 拉取用户个人的历史发帖/回复/点赞动态（经统一 Rust `fetch_user_actions`）
     */
    suspend fun fetchUserActivities(username: String, filter: String? = null, offset: Int = 0): List<UserActivityItem> = withContext(Dispatchers.IO) {
        if (username.isBlank() || username == "linuxdo_user") throw ApiReadException(ApiFailureKind.Authentication)
        val res = callDiscourse(
            "fetch_user_actions",
            buildJsonObject {
                put("username", username)
                if (!filter.isNullOrBlank()) put("filter", filter)
                put("offset", offset.coerceAtLeast(0))
            }
        )
        val root = res.getOrElse { throw discourseFailureToApiReadException(it) } as? JsonObject
            ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        val arr = root["items"] as? JsonArray ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        arr.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val topicId = obj["topicId"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            val catId = obj["categoryId"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull ?: 4
            val (catName, _) = resolveCategoryMeta(catId)
            UserActivityItem(
                id = obj["id"]?.jsonPrimitive?.intOrNull ?: (topicId * 10),
                topicId = topicId,
                postNumber = obj["postNumber"]?.jsonPrimitive?.intOrNull ?: 1,
                title = obj["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: LinDoCommonCopy.TOPIC_NUMBER_FALLBACK.format(topicId),
                excerpt = obj["excerpt"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                createdAtText = formatRelativeTime(obj["createdAt"]?.jsonPrimitive?.contentOrNull),
                categoryName = catName,
                actionType = obj["actionType"]?.jsonPrimitive?.intOrNull ?: DiscourseUserActionKind.REPLY.code
            )
        }
    }

    /**
     * 拉取当前用户正处于社区人工审核队列中的待审核主帖/回复 (`/posts/{username}/pending.json`)
     */
    suspend fun fetchPendingPosts(username: String): List<PendingPostItem> = withContext(Dispatchers.IO) {
        if (username.isBlank() || username == "linuxdo_user") throw ApiReadException(ApiFailureKind.Authentication)
        val res = callDiscourse("fetch_pending_posts", buildJsonObject { put("username", username) })
        val obj = res.getOrElse { throw discourseFailureToApiReadException(it) } as? JsonObject
            ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        val arr = obj["items"] as? JsonArray ?: return@withContext emptyList()
        arr.mapNotNull { elem ->
            val item = elem as? JsonObject ?: return@mapNotNull null
            val id = item["id"]?.jsonPrimitive?.longOrNull ?: 0L
            val catId = item["categoryId"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull?.takeIf { it > 0 }
            val catName = item["categoryName"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: catId?.let { resolveCategoryMeta(it).first }.orEmpty()
            PendingPostItem(
                id = id,
                title = item["title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                rawText = item["rawText"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                categoryId = catId,
                categoryName = catName,
                topicId = item["topicId"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull?.takeIf { it > 0 },
                topicUrl = item["topicUrl"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull,
                username = item["username"]?.jsonPrimitive?.contentOrNull ?: username,
                createdAtText = formatRelativeTime(item["createdAt"]?.jsonPrimitive?.contentOrNull)
            )
        }
    }

    /**
     * 拉取用户个人的书签列表（经统一 Rust `fetch_user_bookmarks`）
     */
    suspend fun fetchUserBookmarks(username: String, page: Int = 0): List<UserActivityItem> = withContext(Dispatchers.IO) {
        if (username.isBlank() || username == "linuxdo_user") throw ApiReadException(ApiFailureKind.Authentication)
        val res = callDiscourse(
            "fetch_user_bookmarks",
            buildJsonObject {
                put("username", username)
                put("page", page.coerceAtLeast(0))
                put("omitPageZero", true)
            }
        )
        val root = res.getOrElse { throw discourseFailureToApiReadException(it) } as? JsonObject
            ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        val arr = root["bookmarks"] as? JsonArray ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        arr.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            val topicId = obj["topicId"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 } ?: return@mapNotNull null
            val catId = obj["categoryId"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull ?: 4
            val (catName, _) = resolveCategoryMeta(catId)
            UserActivityItem(
                id = id,
                topicId = topicId,
                postNumber = obj["postNumber"]?.jsonPrimitive?.intOrNull ?: 1,
                title = obj["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: LinDoNetworkCopy.BOOKMARK_TOPIC_FALLBACK.format(topicId),
                fancyTitle = obj["fancyTitle"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull.orEmpty(),
                excerpt = obj["excerpt"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                createdAtText = formatRelativeTime(obj["createdAt"]?.jsonPrimitive?.contentOrNull),
                categoryName = catName,
                actionType = DiscourseUserActionKind.BOOKMARK.code,
                bookmarkName = obj["name"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull,
                bookmarkReminderAt = obj["reminderAt"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull,
                bookmarkableId = obj["bookmarkableId"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull,
                bookmarkableType = obj["bookmarkableType"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull
            )
        }
    }

    @Volatile
    private var cachedCategoryTemplates: Map<Int, String>? = null

    /**
     * 从 Discourse `/site.json` 同步动态版块目录与各版块真实的 `topic_template`（服务端配置的发帖模板）
     */
    suspend fun syncSiteCategories(
        force: Boolean = false,
        background: Boolean = !force
    ): List<LinuxDoCategoryMeta> = withContext(Dispatchers.IO) {
        val currentGen = UserApiKeyAuthManager.sessionGeneration
        val currentTrustLevel = UserApiKeyAuthManager.currentUser?.trustLevel ?: -1
        val now = System.currentTimeMillis()
        val ttlMs = 24L * 60L * 60L * 1000L
        if (
            !force &&
            syncedCategoriesSessionGen == currentGen &&
            syncedCategoriesTrustLevel == currentTrustLevel &&
            now - categoriesLastSyncedAtMs in 0 until ttlMs
        ) {
            return@withContext categories
        }
        siteCategoriesSyncMutex.withLock {
            val recheckGen = UserApiKeyAuthManager.sessionGeneration
            val recheckTrustLevel = UserApiKeyAuthManager.currentUser?.trustLevel ?: -1
            val recheckNow = System.currentTimeMillis()
            if (
                !force &&
                syncedCategoriesSessionGen == recheckGen &&
                syncedCategoriesTrustLevel == recheckTrustLevel &&
                recheckNow - categoriesLastSyncedAtMs in 0 until ttlMs
            ) {
                return@withLock categories
            }
            val data = runCatching {
                callDiscourse(
                    "fetch_site_categories",
                    buildJsonObject {
                        put("background", background)
                        put("fallbackCategoriesJson", false)
                    }
                ).getOrNull() as? JsonObject
            }.getOrNull()
            val rawRoot = data?.get("rawRoot") as? JsonObject
            if (rawRoot != null) {
                try {
                    mergeCategoriesFromSiteRoot(rawRoot)
                    val map = mutableMapOf<Int, String>()
                    (data["categories"] as? JsonArray)?.forEach { cElem ->
                        val cObj = cElem as? JsonObject ?: return@forEach
                        val id = cObj["id"]?.jsonPrimitive?.intOrNull ?: return@forEach
                        val tpl = cObj["topicTemplate"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        if (tpl.isNotEmpty()) {
                            map[id] = tpl
                        }
                    }
                    cachedCategoryTemplates = map
                    categoriesLastSyncedAtMs = System.currentTimeMillis()
                } catch (_: Throwable) {
                }
            }
            categories
        }
    }

    internal suspend fun fetchForumTemplates() = withContext(Dispatchers.IO) {
        val root = callDiscourse("fetch_forum_templates")
            .getOrElse { throw discourseFailureToApiReadException(it) } as? JsonObject
            ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        val arr = root["templates"] as? JsonArray ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        arr.mapNotNull { item ->
            val row = item as? JsonObject ?: return@mapNotNull null
            val id = (row["id"] as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 } ?: return@mapNotNull null
            val title = (row["title"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            val content = (row["content"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            do_.linux.lindo.core.compose.ForumTemplate(
                id,
                title,
                content,
                (row["tags"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty(),
                (row["usages"] as? JsonPrimitive)?.intOrNull ?: 0
            )
        }
    }

    internal suspend fun recordForumTemplateUse(id: Int) = withContext(Dispatchers.IO) {
        callDiscourse("record_template_use", buildJsonObject { put("id", id) })
        Unit
    }

    suspend fun fetchCategoryTopicTemplate(categoryId: Int): String? = withContext(Dispatchers.IO) {
        val existing = cachedCategoryTemplates
        if (existing != null) {
            return@withContext existing[categoryId]?.takeIf { it.isNotBlank() }
        }
        syncSiteCategories()
        cachedCategoryTemplates?.get(categoryId)?.takeIf { it.isNotBlank() }
    }

    internal suspend fun fetchCategoryAllowedTags(
        categoryId: Int,
        query: String = "",
        selected: Map<String, Int?> = emptyMap()
    ): ComposerTagChoices = withContext(Dispatchers.IO) {
        val allIdsResolved = selected.isNotEmpty() && selected.values.all { it != null && it > 0 }
        val res = callDiscourse(
            "fetch_category_allowed_tags",
            buildJsonObject {
                put("categoryId", categoryId)
                put("query", query.trim())
                put("selectedTags", buildJsonArray { selected.keys.forEach { add(it) } })
                if (allIdsResolved) {
                    put("selectedTagIds", buildJsonArray { selected.values.filterNotNull().forEach { add(it) } })
                }
                put("prioritizeRecentWhenBlank", true)
                put("allowLimit5Fallback", true)
                put("background", true)
            }
        )
        val root = res.getOrElse { throw discourseFailureToApiReadException(it, isBackground = true) } as? JsonObject
            ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        val options = (root["options"] as? JsonArray).orEmpty().mapNotNull { element ->
            val tag = element as? JsonObject ?: return@mapNotNull null
            val name = tag["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            ComposerTagOption(
                name = name,
                id = tag["id"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull,
                count = tag["count"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull,
                disabled = tag["disabled"]?.jsonPrimitive?.booleanOrNull == true,
                reason = tag["reason"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull
            )
        }
        ComposerTagChoices(
            options = options,
            forbiddenMessage = root["forbiddenMessage"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull,
            requiredGroup = root["requiredGroup"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull,
            maxTagsPerTopic = (root["maxTagsPerTopic"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull ?: 5).coerceAtLeast(0)
        )
    }

    private const val BROWSE_TAG_CACHE_TTL_MS = 5L * 60L * 1000L
    private const val BROWSE_TAG_CACHE_MAX_ENTRIES = 40
    private val browseTagCacheLock = Any()
    private val browseTagCache = object : LinkedHashMap<String, Pair<Long, List<BrowseTagOption>>>(
        BROWSE_TAG_CACHE_MAX_ENTRIES + 1,
        0.75f,
        true
    ) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, Pair<Long, List<BrowseTagOption>>>?
        ): Boolean = size > BROWSE_TAG_CACHE_MAX_ENTRIES
    }

    /**
     * 首页标签浏览/切换联想检索（经统一 Rust `search_browse_tags`，严格防 429 / 静默容错）
     */
    internal suspend fun searchBrowseTags(
        query: String,
        nowMs: Long = System.currentTimeMillis()
    ): List<BrowseTagOption> {
        val clean = query.trim().trimStart('#').trim()
        if (clean.isEmpty()) return emptyList()
        val cacheKey = clean.lowercase()
        synchronized(browseTagCacheLock) {
            val cached = browseTagCache[cacheKey]
            if (cached != null && nowMs - cached.first <= BROWSE_TAG_CACHE_TTL_MS) {
                return cached.second
            }
        }
        return withContext(Dispatchers.IO) {
            val root = try {
                callDiscourse(
                    "search_browse_tags",
                    buildJsonObject {
                        put("query", clean)
                        put("maxResults", 100)
                        put("background", true)
                    }
                ).getOrNull() as? JsonObject
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            } ?: return@withContext emptyList()
            val parsed = (root["tags"] as? JsonArray).orEmpty().mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val name = obj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val count = (obj["count"]?.jsonPrimitive?.intOrNull ?: 0).coerceAtLeast(0)
                BrowseTagOption(name = name, count = count)
            }
            synchronized(browseTagCacheLock) {
                browseTagCache[cacheKey] = nowMs to parsed
            }
            parsed
        }
    }

    /**
     * 发布全新社区话题（经统一 Rust `create_topic` 状态机），返回新话题的 `topic_id`
     */
    internal suspend fun createTopic(
        title: String,
        raw: String,
        categoryId: Int,
        tags: List<String> = emptyList(),
        draftKey: String? = null,
        tagIds: Map<String, Int> = emptyMap()
    ): PostSubmission<Int> = withContext(Dispatchers.IO) {
        val params = buildJsonObject {
            put("title", title.trim())
            put("raw", raw)
            put("categoryId", categoryId)
            put("tags", buildJsonArray { tags.filter { it.isNotBlank() }.forEach { add(it.trim()) } })
            val validTagIds = tagIds.filterValues { it > 0 }
            if (validTagIds.isNotEmpty()) {
                put("tagIds", buildJsonObject {
                    validTagIds.forEach { (name, id) -> put(name, JsonPrimitive(id)) }
                })
            }
            draftKey?.takeIf { it.isNotBlank() }?.let { put("draftKey", it) }
        }
        submitDiscoursePostOp("create_topic", params, isReply = false) { root ->
            root["topicId"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 }
        }
    }

    private fun cleanSearchSnippet(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return decodeDiscourseHtmlSnippet(raw)
    }

    private fun mapDiscourseSearchHit(obj: JsonObject): CommunitySearchResult? {
        val tid = obj["topicId"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 } ?: return null
        val postNum = obj["postNumber"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 } ?: 1
        val fallbackTopicTitle = LinDoCommonCopy.TOPIC_NUMBER_FALLBACK.format(tid)
        val title = obj["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: fallbackTopicTitle
        val catId = obj["categoryId"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull ?: 4
        val (catName, catColor) = resolveCategoryMeta(catId)
        val rawBlurb = obj["blurb"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val blurb = if (rawBlurb.isNotBlank()) {
            rawBlurb
        } else if (obj["id"]?.jsonPrimitive?.contentOrNull?.startsWith("t_") == true) {
            (obj["tags"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf { s -> s.isNotBlank() } }
                ?.joinToString(" ") { "#$it" }
                .orEmpty()
        } else {
            ""
        }
        val pUsername = obj["username"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "linuxdo"
        val rawTpl = obj["avatarTemplate"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (rawTpl.isNotBlank()) {
            cacheUserAvatar(pUsername, rawTpl)
        }
        val avatarUrl = if (rawTpl.isNotBlank()) LinuxDoSiteRules.resolveStaticAvatarUrl(rawTpl, 120) else ""
        return CommunitySearchResult(
            topicId = tid,
            visited = obj["visited"]?.jsonPrimitive?.booleanOrNull == true,
            postNumber = postNum,
            title = title,
            blurb = blurb,
            username = pUsername,
            avatarTemplate = avatarUrl,
            createdAtText = formatRelativeTime(obj["createdAt"]?.jsonPrimitive?.contentOrNull),
            categoryName = catName,
            categoryColorHex = catColor,
            likeCount = obj["likeCount"]?.jsonPrimitive?.intOrNull ?: 0,
            postsCount = obj["postsCount"]?.jsonPrimitive?.intOrNull ?: 1
        )
    }

    private fun mapDiscourseSearchUserHit(obj: JsonObject): CommunitySearchUserHit? {
        val uname = obj["username"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val tpl = obj["avatarTemplate"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (tpl.isNotBlank()) {
            cacheUserAvatar(uname, tpl)
        }
        return CommunitySearchUserHit(
            username = uname,
            name = obj["name"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
            avatarTemplate = tpl,
            trustLevel = obj["trustLevel"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull
        )
    }

    /**
     * 提取适合与 `/search.json` 并行补查 `/u/search/users.json` 的用户检索词（经统一 Rust 规则）
     */
    internal fun extractInlineUserSearchTerm(rawQuery: String): String? =
        LindoDiscourseClient.extractInlineUserSearchTerm(rawQuery)

    internal fun mergeSearchUserHits(
        primary: List<CommunitySearchUserHit>,
        secondary: List<CommunitySearchUserHit>,
        term: String? = null,
        limit: Int = 6
    ): List<CommunitySearchUserHit> {
        val byKey = LinkedHashMap<String, CommunitySearchUserHit>()
        for (list in listOf(primary, secondary)) {
            for (u in list) {
                val uname = u.username.trim()
                if (uname.isEmpty()) continue
                val key = uname.lowercase()
                val prev = byKey[key]
                if (prev == null) {
                    byKey[key] = u.copy(
                        username = uname,
                        name = u.name?.trim()?.takeIf { it.isNotBlank() }
                    )
                } else {
                    byKey[key] = prev.copy(
                        name = prev.name ?: u.name?.trim()?.takeIf { it.isNotBlank() },
                        avatarTemplate = prev.avatarTemplate.ifBlank { u.avatarTemplate },
                        trustLevel = prev.trustLevel ?: u.trustLevel
                    )
                }
            }
        }
        val normalizedTerm = term?.trim()?.removePrefix("@")?.removePrefix("＠")?.lowercase().orEmpty()
        val sorted = if (normalizedTerm.isNotEmpty()) {
            byKey.values.sortedWith(
                compareBy<CommunitySearchUserHit>(
                    { if (it.username.lowercase() == normalizedTerm) 0 else 1 },
                    { if (it.username.lowercase().startsWith(normalizedTerm)) 0 else 1 }
                )
            )
        } else {
            byKey.values.toList()
        }
        return sorted.take(limit.coerceAtLeast(1))
    }

    /**
     * 按用户名/昵称直接检索社区用户目录（经统一 Rust `search_directory_users`）
     */
    suspend fun searchDirectoryUsers(
        term: String,
        limit: Int = 15,
        background: Boolean = true
    ): List<CommunitySearchUserHit> = withContext(Dispatchers.IO) {
        val cleanTerm = term.trim().removePrefix("@").removePrefix("＠").trim()
        if (cleanTerm.isEmpty()) return@withContext emptyList()
        val res = callDiscourse(
            "search_directory_users",
            buildJsonObject {
                put("term", cleanTerm)
                put("limit", limit.coerceIn(1, 30))
                put("background", background)
            }
        )
        val root = res.getOrElse { throw discourseFailureToApiReadException(it, isBackground = background) } as? JsonObject
            ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        (root["users"] as? JsonArray).orEmpty().mapNotNull { elem ->
            (elem as? JsonObject)?.let(::mapDiscourseSearchUserHit)
        }
    }

    /**
     * 全局社区搜索（经统一 Rust `search_community`，首页纯净词 / `@用户` 并行 `HttpBatch` 补查且静默降级）
     */
    suspend fun searchCommunityPage(
        query: String,
        order: String? = null,
        page: Int = 1
    ): SearchPageResult = withContext(Dispatchers.IO) {
        val cleanQ = query.trim()
        if (cleanQ.isBlank()) return@withContext SearchPageResult(items = emptyList(), hasMore = false)
        val safePage = page.coerceAtLeast(1)
        val res = callDiscourse(
            "search_community",
            buildJsonObject {
                put("query", cleanQ)
                if (!order.isNullOrBlank()) put("order", order.trim())
                put("page", safePage)
                put("background", true)
                put("includeInlineUsers", safePage == 1)
                put("inlineUserLimit", 6)
            }
        )
        val root = res.getOrElse { throw discourseFailureToApiReadException(it, isBackground = true) } as? JsonObject
            ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        val items = (root["posts"] as? JsonArray).orEmpty().mapNotNull { elem ->
            (elem as? JsonObject)?.let(::mapDiscourseSearchHit)
        }
        val users = (root["users"] as? JsonArray).orEmpty().mapNotNull { elem ->
            (elem as? JsonObject)?.let(::mapDiscourseSearchUserHit)
        }
        val tags = (root["tags"] as? JsonArray).orEmpty().mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val tName = obj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            CommunitySearchTagHit(
                name = tName,
                topicCount = obj["topicCount"]?.jsonPrimitive?.intOrNull ?: 0
            )
        }
        val hasMore = root["hasMore"]?.jsonPrimitive?.booleanOrNull == true
        SearchPageResult(items = items, hasMore = hasMore, users = users, tags = tags)
    }

    suspend fun searchCommunityPage(
        query: String,
        pageNumber: Int
    ): SearchPageResult = searchCommunityPage(query = query, order = null, page = pageNumber)

    suspend fun searchCommunity(
        query: String,
        order: String? = null,
        page: Int = 1
    ): List<CommunitySearchResult> = searchCommunityPage(query = query, order = order, page = page).items

    /**
     * 编辑器「插入链接 -> 引用帖子」专用轻量即时搜索（经统一 Rust `search_topics_for_link_picker`）
     */
    suspend fun searchTopicsForLinkPicker(query: String): List<CommunitySearchResult> = withContext(Dispatchers.IO) {
        val cleanQ = query.trim()
        if (cleanQ.isBlank()) return@withContext emptyList()
        val res = callDiscourse(
            "search_topics_for_link_picker",
            buildJsonObject {
                put("query", cleanQ)
                put("limit", 0)
                put("background", true)
            }
        )
        val root = res.getOrElse { throw discourseFailureToApiReadException(it, isBackground = true) } as? JsonObject
            ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        (root["posts"] as? JsonArray).orEmpty().mapNotNull { elem ->
            (elem as? JsonObject)?.let(::mapDiscourseSearchHit)
        }
    }

    /**
     * 切换话题订阅通知级别 (`POST /t/{id}/notifications.json`)
     * `level`: 3=关注(Watching), 2=跟踪(Tracking), 1=常规(Normal), 0=免扰(Muted)
     */
    suspend fun setTopicNotificationLevel(topicId: Int, level: Int): Boolean = withContext(Dispatchers.IO) {
        val res = callDiscourse(
            "set_topic_notification_level",
            buildJsonObject {
                put("topicId", topicId)
                put("level", level)
            }
        )
        res.fold(
            onSuccess = {
                recordBooleanMutationError(null)
                true
            },
            onFailure = { recordDiscourseBooleanFailure(it) }
        )
    }

    suspend fun setTopicNotificationLevel(topicId: Int, level: TopicNotificationLevel): Boolean =
        setTopicNotificationLevel(topicId, level.code)

    data class ReactionToggleResult(
        val ok: Boolean,
        val myReactionId: String? = null,
        val reactions: List<PostReactionItem>? = null,
        val errorMessage: String? = null
    )

    data class BoostMutationResult(
        val ok: Boolean,
        val boost: PostBoostItem? = null,
        val errorMessage: String? = null,
        val disableCanBoost: Boolean = false
    )

    internal fun classifyBoostSubmitFailure(rawError: String?): Pair<Boolean, String> =
        LindoDiscourseClient.classifyBoostSubmitFailure(rawError)

    data class PostReactionSnapshot(
        val myReactionId: String?,
        val reactions: List<PostReactionItem>
    )

    data class PostBoostSnapshot(
        val boosts: List<PostBoostItem>,
        val canBoost: Boolean
    )

    internal val postReactionSnapshots = java.util.concurrent.ConcurrentHashMap<Int, PostReactionSnapshot>()
    internal val postBoostSnapshots = java.util.concurrent.ConcurrentHashMap<Int, PostBoostSnapshot>()

    suspend fun fetchPrivateMessages(
        username: String, sent: Boolean = false, archived: Boolean = false, page: Int = 0
    ): List<TopicSummary> = fetchPrivateMessages(username, when {
        archived -> PrivateMessagesViewMode.ARCHIVE
        sent -> PrivateMessagesViewMode.SENT
        else -> PrivateMessagesViewMode.INBOX
    }, page)

    suspend fun fetchPrivateMessages(
        username: String, box: PrivateMessagesViewMode, page: Int = 0
    ): List<TopicSummary> = withContext(Dispatchers.IO) {
        if (username.isBlank() || username == "linuxdo_user") throw ApiReadException(ApiFailureKind.Authentication)
        val generation = UserApiKeyAuthManager.sessionGeneration
        val boxKey = when (box) {
            PrivateMessagesViewMode.INBOX -> "inbox"
            PrivateMessagesViewMode.SENT -> "sent"
            PrivateMessagesViewMode.NEW -> "new"
            PrivateMessagesViewMode.UNREAD -> "unread"
            PrivateMessagesViewMode.ARCHIVE -> "archive"
            PrivateMessagesViewMode.COMPOSER -> error("The composer is not a mailbox")
        }
        val res = callDiscourse(
            "fetch_private_messages",
            buildJsonObject {
                put("username", username)
                put("box", boxKey)
                put("page", page.coerceAtLeast(0))
                put("omitPageZero", true)
            }
        )
        val root = res.getOrElse { throw discourseFailureToApiReadException(it) } as? JsonObject
            ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        if (generation != UserApiKeyAuthManager.sessionGeneration) throw ApiReadException(ApiFailureKind.Authentication)
        val rows = (root["topics"] as? JsonArray).orEmpty().mapNotNull { elem ->
            (elem as? JsonObject)?.let(::mapDiscourseTopicSummary)
        }
        if (box == PrivateMessagesViewMode.INBOX && username.equals(UserApiKeyAuthManager.currentUser?.username, true)) {
            NotificationReadCoordinator.ensureOwner(username)
            val moreUrl = root["moreTopicsUrl"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull
            val complete = page == 0 && rows.size < 20 && moreUrl.isNullOrBlank()
            forumUnread.inboxPage(rows, complete, UserApiKeyAuthManager.cachedUnreadNotificationCount)
        }
        rows
    }

    internal fun normalizePrivateMessageRecipients(rawRecipients: String): String =
        LindoDiscourseClient.normalizePmRecipients(rawRecipients)

    private fun isIsoWithinRecentSeconds(
        iso: String?,
        nowEpochSec: Long,
        maxAgeSeconds: Long = 60L
    ): Boolean {
        val raw = iso?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        val instant = runCatching { Instant.parse(raw) }.getOrElse {
            runCatching { java.time.OffsetDateTime.parse(raw).toInstant() }.getOrNull()
        } ?: return false
        val ageSec = nowEpochSec - instant.epochSecond
        return ageSec in -15L..maxAgeSeconds
    }

    /**
     * 发送站内私信并返回完整结果（含 `enqueued` 待审队列识别与服务端 422 校验错误透传）
     */
    suspend fun sendPrivateMessageDetailed(
        targetUsernames: String,
        title: String,
        rawMarkdown: String,
        draftKey: String? = null
    ): PrivateMessageSendResult = withContext(Dispatchers.IO) {
        val normalizedRecipients = normalizePrivateMessageRecipients(targetUsernames)
        if (normalizedRecipients.isEmpty()) {
            return@withContext PrivateMessageSendResult(errorMessage = LinDoNetworkCopy.PM_MISSING_RECIPIENT.text)
        }
        val trimmedTitle = title.trim()
        try {
            val res = callDiscourse(
                "send_private_message",
                buildJsonObject {
                    put("targetUsernames", normalizedRecipients)
                    put("title", trimmedTitle)
                    put("raw", rawMarkdown)
                    if (!draftKey.isNullOrBlank()) {
                        put("draftKey", draftKey)
                    }
                }
            )
            res.fold(
                onSuccess = { el ->
                    val obj = el as? JsonObject
                    val isEnqueued = obj?.get("enqueued")?.jsonPrimitive?.booleanOrNull == true
                    if (isEnqueued) {
                        PrivateMessageSendResult(enqueued = true)
                    } else {
                        val tid = obj?.get("topicId")?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull
                        if (tid != null && tid > 0) {
                            PrivateMessageSendResult(topicId = tid)
                        } else {
                            PrivateMessageSendResult(errorMessage = LinDoNetworkCopy.PM_SENT_NO_TOPIC_ID.text)
                        }
                    }
                },
                onFailure = { err ->
                    val f = err as? LindoDiscourseClient.DiscourseCallFailure
                    if (f != null && f.isUnauthenticated) {
                        onAuthenticationInvalidated?.invoke()
                    }
                    // Preserve transport-drop reconciliation: if HTTP returned status=0, check recent sent PMs
                    // within 60s before surfacing a connection failure.
                    if (f != null && f.status == 0 && !f.isChallenge && !f.isUnauthenticated && f.code != "mutation_blocked") {
                        val currentUsername = UserApiKeyAuthManager.currentUser?.username?.takeIf {
                            it.isNotBlank() && it != "linuxdo_user"
                        }
                        if (currentUsername != null && trimmedTitle.isNotEmpty()) {
                            val nowEpochSec = Instant.now().epochSecond
                            val recentSent = runCatching {
                                fetchPrivateMessages(username = currentUsername, sent = true, page = 0)
                            }.getOrNull()
                            val matched = recentSent?.firstOrNull { pm ->
                                pm.id > 0 &&
                                    pm.title.trim() == trimmedTitle &&
                                    isIsoWithinRecentSeconds(
                                        iso = pm.createdAtIso.ifBlank { pm.lastPostedAtIso },
                                        nowEpochSec = nowEpochSec,
                                        maxAgeSeconds = 60L
                                    )
                            }
                            if (matched != null) {
                                return@withContext PrivateMessageSendResult(topicId = matched.id)
                            }
                        }
                        return@withContext PrivateMessageSendResult(
                            errorMessage = ApiReadException(ApiFailureKind.Connection).message
                                ?: LinDoNetworkCopy.CONNECTION_FAILED.text
                        )
                    }
                    PrivateMessageSendResult(
                        errorMessage = f?.messageZh?.takeIf { it.isNotBlank() }
                            ?: err.message?.takeIf { it.isNotBlank() }
                            ?: LinDoNetworkCopy.PM_SEND_FAILED_RETRY.text
                    )
                }
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            PrivateMessageSendResult(
                errorMessage = t.message?.takeIf { it.isNotBlank() } ?: LinDoNetworkCopy.PM_SEND_FAILED_RETRY.text
            )
        }
    }

    private fun isTodayDateMonthDay(dateStr: String?, requirePreviousYear: Boolean): Boolean {
        if (dateStr.isNullOrBlank() || dateStr.length < 10) return false
        return try {
            val datePart = dateStr.substring(0, 10)
            val parsed = java.time.LocalDate.parse(datePart)
            val today = java.time.LocalDate.now()
            val sameMonthDay = parsed.monthValue == today.monthValue && parsed.dayOfMonth == today.dayOfMonth
            if (!sameMonthDay) false
            else if (requirePreviousYear) parsed.year < today.year
            else true
        } catch (_: Throwable) {
            false
        }
    }

    private fun parseFlair(user: JsonObject) = FlairInfo(
        url = user["flair_url"]?.jsonPrimitive?.contentOrNull,
        name = user["flair_name"]?.jsonPrimitive?.contentOrNull,
        bgColorHex = user["flair_bg_color"]?.jsonPrimitive?.contentOrNull,
        fgColorHex = user["flair_color"]?.jsonPrimitive?.contentOrNull,
        groupId = user["flair_group_id"]?.jsonPrimitive?.intOrNull
    )

    private fun localizeSmallActionCode(actionCode: String): String =
        SmallActionKind.localize(actionCode.trim().lowercase())

    internal fun mapDiscourseBadgeItem(obj: JsonObject, isFirstGrant: Boolean = false): GrantedBadge? {
        val bid = obj["id"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 } ?: return null
        val known = BadgeInjector.lookupBadgeById(bid)
        val rawName = obj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: known?.name
            ?: LinDoCommonCopy.BADGE_NUMBER_FALLBACK.format(bid)
        return GrantedBadge(
            id = bid,
            name = rawName,
            description = obj["description"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: known?.description.orEmpty(),
            longDescription = obj["longDescription"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: known?.longDescription.orEmpty(),
            badgeTypeId = obj["badgeTypeId"]?.jsonPrimitive?.intOrNull ?: known?.badgeTypeId ?: 3,
            icon = obj["icon"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: known?.icon,
            imageUrl = obj["imageUrl"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: known?.imageUrl,
            slug = obj["slug"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: known?.slug.orEmpty(),
            grantCount = obj["grantCount"]?.jsonPrimitive?.intOrNull ?: known?.grantCount ?: 0,
            allowTitle = obj["allowTitle"]?.jsonPrimitive?.booleanOrNull ?: known?.allowTitle ?: false,
            badgeGroupingId = obj["badgeGroupingId"]?.jsonPrimitive?.intOrNull ?: known?.badgeGroupingId ?: 0,
            badgeGroupingName = obj["badgeGroupingName"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: known?.badgeGroupingName.orEmpty(),
            isEarned = obj["isEarned"]?.jsonPrimitive?.booleanOrNull ?: false,
            isFirstTimeGrant = isFirstGrant,
            count = obj["count"]?.jsonPrimitive?.intOrNull ?: 1,
            grantedAtText = obj["grantedAt"]?.jsonPrimitive?.contentOrNull.orEmpty().take(10),
            topicId = obj["topicId"]?.jsonPrimitive?.intOrNull ?: 0,
            topicTitle = obj["topicTitle"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            postNumber = obj["postNumber"]?.jsonPrimitive?.intOrNull ?: 0
        )
    }

    internal fun mapDiscoursePostItem(
        pObj: JsonObject,
        fallbackIdx: Int,
        topicId: Int = 0,
        lastReadPostNumber: Int? = null,
        forceRead: Boolean = false,
        fallbackAuthorBadges: Map<Int, List<GrantedBadge>> = emptyMap(),
        useReactionSnapshot: Boolean = true
    ): PostItemModel? {
        val pid = pObj["id"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 } ?: return null
        val postNumber = pObj["postNumber"]?.jsonPrimitive?.intOrNull ?: (fallbackIdx + 1)
        val resolvedTopicId = pObj["topicId"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 } ?: topicId
        val userId = pObj["userId"]?.jsonPrimitive?.intOrNull ?: 0
        val username = pObj["username"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "user_$userId"
        val displayName = pObj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val avatarTemplate = pObj["avatarTemplate"]?.jsonPrimitive?.contentOrNull.orEmpty()
        cacheUserAvatar(username, avatarTemplate)
        val animatedAvatar = pObj["animatedAvatar"]?.jsonPrimitive?.contentOrNull
        val primaryGroupName = pObj["primaryGroupName"]?.jsonPrimitive?.contentOrNull
        val userTitle = pObj["userTitle"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val trustLevel = pObj["trustLevel"]?.jsonPrimitive?.intOrNull
        val admin = pObj["admin"]?.jsonPrimitive?.booleanOrNull ?: false
        val moderator = pObj["moderator"]?.jsonPrimitive?.booleanOrNull ?: false
        val groupModerator = (pObj["groupModerator"]?.jsonPrimitive?.booleanOrNull == true) ||
            (pObj["categoryGroupModerator"]?.jsonPrimitive?.booleanOrNull == true)
        val iosDeviceName = pObj["iosDeviceName"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val userStatusObj = pObj["userStatus"] as? JsonObject
        val userStatus = userStatusObj?.let { sObj ->
            val desc = sObj["description"]?.jsonPrimitive?.contentOrNull
            val emoji = sObj["emoji"]?.jsonPrimitive?.contentOrNull
            if (!desc.isNullOrBlank() || !emoji.isNullOrBlank()) UserStatus(description = desc, emoji = emoji) else null
        }
        val postType = pObj["postType"]?.jsonPrimitive?.intOrNull ?: 1
        val actionCode = pObj["actionCode"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val rawCooked = pObj["cooked"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val cookedHasVisibleContent = rawCooked.isNotEmpty() && runCatching {
            val doc = org.jsoup.Jsoup.parseBodyFragment(rawCooked)
            doc.text().isNotBlank() || doc.selectFirst("img, video, audio, iframe, svg") != null
        }.getOrDefault(true)
        val cooked = when {
            !cookedHasVisibleContent && (actionCode.isNotEmpty() || postType == 3) -> {
                val label = pObj["actionCodeLabel"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: if (actionCode.isNotEmpty()) localizeSmallActionCode(actionCode) else LinDoNetworkCopy.SMALL_ACTION_GENERIC.text
                "<p><em>${org.jsoup.nodes.Entities.escape(label)}</em></p>"
            }
            rawCooked.isNotEmpty() -> rawCooked
            else -> "<p></p>"
        }
        val createdAtIso = pObj["createdAt"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val replyCount = pObj["replyCount"]?.jsonPrimitive?.intOrNull ?: 0
        val replyToPostNumber = pObj["replyToPostNumber"]?.jsonPrimitive?.intOrNull ?: 0
        val replyToUserObj = pObj["replyToUser"] as? JsonObject
        val replyToUsername = replyToUserObj?.get("username")?.jsonPrimitive?.contentOrNull
        val replyToDisplayName = replyToUserObj?.get("name")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val replyToAvatarTemplate = replyToUserObj?.get("avatarTemplate")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: replyToUsername?.let { getCachedUserAvatar(it) }
        if (!replyToUsername.isNullOrBlank() && !replyToAvatarTemplate.isNullOrBlank()) {
            cacheUserAvatar(replyToUsername, replyToAvatarTemplate)
        }
        val reads = pObj["reads"]?.jsonPrimitive?.intOrNull ?: 0

        val actionsLikeCount = pObj["actionsLikeCount"]?.jsonPrimitive?.intOrNull ?: 0
        val rawServerReactions = (pObj["reactions"] as? JsonArray)?.mapNotNull { elem ->
            val rObj = elem as? JsonObject ?: return@mapNotNull null
            val rId = rObj["id"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val cnt = rObj["count"]?.jsonPrimitive?.intOrNull ?: 0
            if (cnt <= 0) return@mapNotNull null
            PostReactionItem(
                id = rId,
                emoji = LinuxDoEmojiCatalog.shortcodeToUnicode(rId) ?: ":$rId:",
                count = cnt
            )
        }.orEmpty()
        val rawParsedReactions = if (rawServerReactions.isNotEmpty()) {
            rawServerReactions
        } else if (actionsLikeCount > 0) {
            listOf(PostReactionItem(id = "heart", emoji = "❤️", count = actionsLikeCount))
        } else {
            emptyList()
        }
        val rawMyReactionId = pObj["currentUserReactionId"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: if (pObj["likedByMe"]?.jsonPrimitive?.booleanOrNull == true) "heart" else null
        val reactionSnap = if (useReactionSnapshot) postReactionSnapshots[pid] else null
        val parsedReactions = reactionSnap?.reactions ?: rawParsedReactions
        val myReactionId = if (reactionSnap != null) reactionSnap.myReactionId else rawMyReactionId
        val reactionsCount = if (parsedReactions.isNotEmpty()) parsedReactions.sumOf { it.count } else actionsLikeCount
        val likedByMe = !myReactionId.isNullOrBlank()

        val rawRead = pObj["rawRead"]?.jsonPrimitive?.booleanOrNull
        val alreadyReadInSession = resolvedTopicId > 0 && ScreenTrackEngine.isPostRead(resolvedTopicId, postNumber)
        val account = UserApiKeyAuthManager.currentUser
        val yours = pObj["yours"]?.jsonPrimitive?.booleanOrNull == true
        val isOwnPost = yours || (
            if (userId > 0 && account != null && account.userId > 0) userId == account.userId
            else account?.username?.let { username.equals(it, ignoreCase = true) } == true
            )
        val serverCanLike = pObj["serverCanLike"]?.jsonPrimitive?.booleanOrNull
        val canLike = if (yours || isOwnPost) false else (serverCanLike ?: true)

        val rawBoosts = (pObj["boosts"] as? JsonArray)?.mapNotNull { elem ->
            val bObj = elem as? JsonObject ?: return@mapNotNull null
            val bid = bObj["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
            val bCooked = bObj["cooked"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val bRaw = bObj["raw"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val uObj = bObj["user"] as? JsonObject
            PostBoostItem(
                id = bid,
                cookedHtml = bCooked.ifBlank { bRaw },
                plainText = cookedBoostToInlineText(bCooked).ifBlank { bRaw },
                userId = uObj?.get("id")?.jsonPrimitive?.intOrNull ?: 0,
                username = uObj?.get("username")?.jsonPrimitive?.contentOrNull.orEmpty(),
                displayName = uObj?.get("name")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
                avatarTemplate = uObj?.get("avatarTemplate")?.jsonPrimitive?.contentOrNull.orEmpty(),
                canDelete = bObj["canDelete"]?.jsonPrimitive?.booleanOrNull == true,
                canFlag = bObj["canFlag"]?.jsonPrimitive?.booleanOrNull == true
            )
        }.orEmpty()
        val boostSnap = postBoostSnapshots[pid]
        val finalBoosts = if (boostSnap == null) {
            rawBoosts
        } else {
            val othersFromServer = rawBoosts.filterNot { it.isBy(account?.userId, account?.username) }
            val mineFromSnap = boostSnap.boosts.filter { it.isBy(account?.userId, account?.username) }
            (othersFromServer + mineFromSnap).distinctBy { it.id }
        }
        val rawHadMyBoost = rawBoosts.any { it.isBy(account?.userId, account?.username) }
        val alreadyBoostedByMe = finalBoosts.any { it.isBy(account?.userId, account?.username) }
        val serverCanBoost = pObj["serverCanBoost"]?.jsonPrimitive?.booleanOrNull
        val canBoost = when {
            isOwnPost || alreadyBoostedByMe -> false
            boostSnap != null && !boostSnap.canBoost -> false
            serverCanBoost != null -> {
                if (!serverCanBoost && rawHadMyBoost && boostSnap?.canBoost == true) true else serverCanBoost
            }
            boostSnap != null -> boostSnap.canBoost
            else -> false
        }
        val isRead = when {
            forceRead || alreadyReadInSession || isOwnPost -> true
            rawRead == false -> false
            lastReadPostNumber != null && postNumber > lastReadPostNumber -> false
            rawRead == true && lastReadPostNumber != null -> true
            rawRead == true && postNumber == 1 -> true
            else -> false
        }

        (pObj["polls"] as? JsonArray)?.forEach { pollElem ->
            val pollObj = pollElem as? JsonObject ?: return@forEach
            val pollName = pollObj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "poll"
            val isClosed = pollObj["status"]?.jsonPrimitive?.contentOrNull.equals("closed", ignoreCase = true)
            val votersCount = pollObj["voters"]?.jsonPrimitive?.intOrNull
            val votesByOption = (pollObj["options"] as? JsonArray)?.mapNotNull { optElem ->
                val optObj = optElem as? JsonObject ?: return@mapNotNull null
                val optId = optObj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val optVotes = optObj["votes"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                optId to optVotes
            }?.toMap().orEmpty()
            val votedIds = (pollObj["myVotes"] as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.contentOrNull?.takeIf(String::isNotBlank) }
                ?.toSet()
                .orEmpty()
            val snapKey = "$pid:$pollName"
            val existingSnap = pollVoteSnapshots[snapKey]
            val mergedIds = if (votedIds.isNotEmpty()) votedIds else existingSnap?.selectedIds.orEmpty()
            val mergedVotes = if (votesByOption.isNotEmpty()) votesByOption else existingSnap?.optionVotes.orEmpty()
            val mergedVoters = votersCount ?: existingSnap?.voters
            if (mergedIds.isNotEmpty() || mergedVotes.isNotEmpty() || isClosed || mergedVoters != null) {
                putBounded(
                    pollVoteSnapshots,
                    snapKey,
                    PollVoteSnapshot(
                        selectedIds = mergedIds,
                        optionVotes = mergedVotes,
                        voters = mergedVoters,
                        hasVoted = mergedIds.isNotEmpty(),
                        closed = isClosed
                    )
                )
            }
        }

        val grantedBadges = (pObj["badgesGranted"] as? JsonArray)?.mapNotNull { elem ->
            (elem as? JsonObject)?.let { mapDiscourseBadgeItem(it, isFirstGrant = true) }
        }.orEmpty().distinctBy { it.id }
        val parsedAuthorBadges = (pObj["authorBadges"] as? JsonArray)?.mapNotNull { elem ->
            (elem as? JsonObject)?.let { mapDiscourseBadgeItem(it, isFirstGrant = false) }
        }.orEmpty().distinctBy { it.id }
        val authorBadges = parsedAuthorBadges.ifEmpty { fallbackAuthorBadges[userId].orEmpty() }

        val flairObj = pObj["flair"] as? JsonObject
        val parsedFlair = FlairInfo(
            url = flairObj?.get("url")?.jsonPrimitive?.contentOrNull,
            name = flairObj?.get("name")?.jsonPrimitive?.contentOrNull,
            bgColorHex = flairObj?.get("bgColorHex")?.jsonPrimitive?.contentOrNull,
            fgColorHex = flairObj?.get("fgColorHex")?.jsonPrimitive?.contentOrNull,
            groupId = flairObj?.get("groupId")?.jsonPrimitive?.intOrNull
        )
        val postAuthorTopicUser = TopicUser(
            id = userId,
            username = username,
            name = displayName,
            avatarTemplate = avatarTemplate,
            animatedAvatar = animatedAvatar,
            primaryGroupName = primaryGroupName,
            flairName = parsedFlair.name,
            flairUrl = parsedFlair.url,
            flairBgColor = parsedFlair.bgColorHex,
            flairColor = parsedFlair.fgColorHex,
            flairGroupId = parsedFlair.groupId,
            trustLevel = trustLevel,
            admin = admin,
            moderator = moderator
        )
        cacheTopicUserVisuals(postAuthorTopicUser)
        if (pid > 0) putBounded(postAuthorCache, pid, postAuthorTopicUser)
        if (postNumber == 1 && resolvedTopicId > 0) putBounded(topicOpCache, resolvedTopicId, postAuthorTopicUser)

        val parsedLinkCounts = (pObj["linkCounts"] as? JsonArray)?.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val linkUrl = obj["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (linkUrl.isEmpty()) return@mapNotNull null
            PostLinkCountItem(
                url = linkUrl,
                title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                clicks = obj["clicks"]?.jsonPrimitive?.intOrNull ?: 0,
                internal = obj["internal"]?.jsonPrimitive?.booleanOrNull == true,
                reflection = obj["reflection"]?.jsonPrimitive?.booleanOrNull == true
            )
        }.orEmpty()

        return PostItemModel(
            id = pid,
            postNumber = postNumber,
            userId = userId,
            username = username,
            topicId = resolvedTopicId,
            displayName = displayName,
            avatarTemplate = avatarTemplate,
            animatedAvatar = animatedAvatar,
            primaryGroupName = primaryGroupName,
            userTitle = userTitle,
            titleIsGroup = pObj["titleIsGroup"]?.jsonPrimitive?.booleanOrNull == true,
            trustLevel = trustLevel,
            admin = admin,
            moderator = moderator,
            groupModerator = groupModerator,
            isTopicOwner = postNumber == 1 || pObj["topicOwner"]?.jsonPrimitive?.booleanOrNull == true,
            isTodayCakeday = isTodayDateMonthDay(pObj["userCakedate"]?.jsonPrimitive?.contentOrNull, requirePreviousYear = true),
            isTodayBirthday = isTodayDateMonthDay(pObj["userBirthdate"]?.jsonPrimitive?.contentOrNull, requirePreviousYear = false),
            iosDeviceName = iosDeviceName,
            userStatus = userStatus,
            flair = parsedFlair,
            badgesGranted = grantedBadges,
            authorBadges = authorBadges,
            createdAtText = formatRelativeTime(createdAtIso),
            createdAtIso = createdAtIso,
            cookedHtml = cooked,
            replyCount = replyCount,
            replyToPostNumber = replyToPostNumber,
            replyToUsername = replyToUsername,
            replyToDisplayName = replyToDisplayName,
            replyToAvatarTemplate = replyToAvatarTemplate,
            likeCount = reactionsCount,
            readsCount = reads,
            likedByMe = likedByMe,
            isRead = isRead,
            myReactionId = myReactionId,
            reactions = parsedReactions,
            boosts = finalBoosts,
            canBoost = canBoost,
            bookmarkedByMe = pObj["bookmarked"]?.jsonPrimitive?.booleanOrNull ?: false,
            isSmallAction = postType == 3 || actionCode.isNotEmpty(),
            actionCode = actionCode.takeIf { it.isNotEmpty() },
            canEdit = pObj["rawCanEdit"]?.jsonPrimitive?.booleanOrNull ?: yours,
            canDelete = pObj["rawCanDelete"]?.jsonPrimitive?.booleanOrNull ?: (postNumber > 1 && yours),
            yours = yours,
            canLike = canLike,
            raw = pObj["raw"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
            version = pObj["version"]?.jsonPrimitive?.intOrNull ?: 1,
            updatedAtIso = pObj["updatedAt"]?.jsonPrimitive?.contentOrNull,
            editReason = pObj["editReason"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
            canViewEditHistory = pObj["canViewEditHistory"]?.jsonPrimitive?.booleanOrNull == true,
            linkCounts = parsedLinkCounts,
            bookmarkId = pObj["bookmarkId"]?.jsonPrimitive?.intOrNull,
            bookmarkName = pObj["bookmarkName"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
            bookmarkReminderAt = pObj["bookmarkReminderAt"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
            acceptedAnswer = pObj["acceptedAnswer"]?.jsonPrimitive?.booleanOrNull == true,
            canAcceptAnswer = pObj["canAcceptAnswer"]?.jsonPrimitive?.booleanOrNull == true ||
                pObj["canUnacceptAnswer"]?.jsonPrimitive?.booleanOrNull == true,
            userSignature = pObj["userSignature"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        )
    }

    private fun mapDiscourseTopicDetail(root: JsonObject, summaryFallback: TopicSummary?): TopicDetailModel {
        val id = root["id"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 } ?: summaryFallback?.id ?: 0
        val title = root["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: summaryFallback?.title ?: ""
        val categoryId = root["categoryId"]?.jsonPrimitive?.intOrNull ?: summaryFallback?.categoryId ?: 4
        val (catName, catColor) = resolveCategoryMeta(categoryId)
        val tags = (root["tags"] as? JsonArray)
            ?.mapNotNull { it.jsonPrimitive.contentOrNull?.takeIf(String::isNotBlank) }
            .orEmpty()
            .ifEmpty { summaryFallback?.tags.orEmpty() }
        val views = root["views"]?.jsonPrimitive?.intOrNull ?: summaryFallback?.views ?: 0
        val likeCount = root["likeCount"]?.jsonPrimitive?.intOrNull ?: summaryFallback?.likeCount ?: 0
        val postsCount = root["postsCount"]?.jsonPrimitive?.intOrNull ?: summaryFallback?.postsCount ?: 1
        val bookmarked = root["bookmarked"]?.jsonPrimitive?.booleanOrNull ?: false
        val lastReadPostNumber = root["lastReadPostNumber"]?.jsonPrimitive?.intOrNull
        val streamIds = (root["stream"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.intOrNull }.orEmpty()

        val posts = (root["posts"] as? JsonArray)?.mapIndexedNotNull { idx, elem ->
            mapDiscoursePostItem(
                pObj = elem as? JsonObject ?: return@mapIndexedNotNull null,
                fallbackIdx = idx,
                topicId = id,
                lastReadPostNumber = lastReadPostNumber
            )
        }.orEmpty()
        if (id > 0) {
            posts.forEach { p -> putBounded(singlePostByFloorCache, "$id:${p.postNumber}", p, maxEntries = 500) }
            posts.firstOrNull()?.cookedHtml?.let { firstCooked ->
                val ex = extractPlainExcerptFromHtml(firstCooked)
                if (ex.isNotBlank()) putBounded(topicExcerptCache, id, ex)
            }
        }

        val hasDetails = root["hasDetails"]?.jsonPrimitive?.booleanOrNull == true
        val hasNotifLevel = root["hasNotificationLevel"]?.jsonPrimitive?.booleanOrNull == true
        if (hasDetails && !hasNotifLevel && UserApiKeyAuthManager.isAuthorized()) {
            scheduleAuthVerificationIfNeeded()
        }
        val notifLevel = root["notificationLevel"]?.jsonPrimitive?.intOrNull ?: 1
        val canEditTopic = root["canEdit"]?.jsonPrimitive?.booleanOrNull == true
        val closed = root["rawClosed"]?.jsonPrimitive?.booleanOrNull ?: summaryFallback?.closed ?: false
        val archived = root["rawArchived"]?.jsonPrimitive?.booleanOrNull ?: summaryFallback?.archived ?: false

        val suggestedTopics = (root["suggestedTopics"] as? JsonArray)
            ?.mapNotNull { elem ->
                val st = (elem as? JsonObject)?.let(::mapDiscourseTopicSummary) ?: return@mapNotNull null
                if (st.id > 0 && st.id != id) st else null
            }.orEmpty().take(6)

        val allowedUsers = (root["allowedUsers"] as? JsonArray)?.mapNotNull { elem ->
            val u = (elem as? JsonObject)?.let(::mapDiscourseTopicUser) ?: return@mapNotNull null
            u.takeIf { it.username.isNotBlank() }
        }.orEmpty()

        val createdByObj = root["createdBy"] as? JsonObject
        val opFloorPost = posts.firstOrNull { it.postNumber == 1 }
        val resolvedOpUsername = createdByObj?.get("username")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: opFloorPost?.username?.takeIf { it.isNotBlank() }
        val resolvedOpDisplayName = createdByObj?.get("name")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: opFloorPost?.displayName?.takeIf { it.isNotBlank() }
            ?: resolvedOpUsername
        val resolvedOpAvatarTemplate = createdByObj?.get("avatarTemplate")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: opFloorPost?.avatarTemplate?.takeIf { it.isNotBlank() }
        val resolvedOpAnimatedAvatar = createdByObj?.get("animatedAvatar")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: opFloorPost?.animatedAvatar?.takeIf { it.isNotBlank() }

        val acceptedAnswerPostNumber = root["acceptedAnswerPostNumber"]?.jsonPrimitive?.intOrNull
            ?: posts.firstOrNull { it.acceptedAnswer }?.postNumber
        val hasAcceptedAnswer = root["hasAcceptedAnswer"]?.jsonPrimitive?.booleanOrNull == true ||
            acceptedAnswerPostNumber != null

        val resolvedBookmarkId = root["topicBookmarkId"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 }
            ?: opFloorPost?.bookmarkId?.takeIf { it > 0 }
            ?: posts.firstOrNull { it.bookmarkId != null && it.bookmarkId > 0 }?.bookmarkId
        if (id > 0) {
            if (bookmarked && resolvedBookmarkId != null) {
                putBounded(topicBookmarkIdCache, id, resolvedBookmarkId, maxEntries = 300)
            } else if (!bookmarked) {
                topicBookmarkIdCache.remove(id)
            }
        }

        val resolvedReplyCost = root["replyCost"]?.jsonPrimitive?.intOrNull ?: 0
        val participantsArr = root["participants"] as? JsonArray
        val participantUsernames = participantsArr?.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val postCount = obj["postCount"]?.jsonPrimitive?.intOrNull ?: 0
            if (postCount > 0) obj["username"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } else null
        }.orEmpty()
        val resolvedViewerParticipated = do_.linux.lindo.core.model.resolveViewerParticipated(
            viewerUsername = UserApiKeyAuthManager.currentUser?.username,
            participantUsernamesWithPosts = participantUsernames,
            loadedPosts = posts
        )

        val mapCreatedAt = root["createdAt"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            .ifEmpty { opFloorPost?.createdAtIso.orEmpty() }
        val mapLastPostedAt = root["lastPostedAt"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            .ifEmpty { posts.lastOrNull()?.createdAtIso.orEmpty() }
        val mapParticipants = participantsArr?.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val uname = obj["username"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val rawTpl = obj["avatarTemplate"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (rawTpl.isNotBlank()) cacheUserAvatar(uname, rawTpl)
            do_.linux.lindo.core.model.TopicMapParticipant(
                userId = obj["userId"]?.jsonPrimitive?.intOrNull ?: obj["id"]?.jsonPrimitive?.intOrNull ?: 0,
                username = uname,
                displayName = obj["name"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: uname,
                avatarUrl = LinuxDoSiteRules.resolveStaticAvatarUrl(rawTpl, 144),
                postCount = (obj["postCount"]?.jsonPrimitive?.intOrNull ?: 1).coerceAtLeast(1)
            )
        }.orEmpty()
        val mapLinks = (root["links"] as? JsonArray)?.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val rawUrl = obj["url"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            do_.linux.lindo.core.model.TopicMapLink(
                url = rawUrl,
                title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                domain = obj["domain"]?.jsonPrimitive?.contentOrNull.orEmpty().removePrefix("www."),
                clicks = (obj["clicks"]?.jsonPrimitive?.intOrNull ?: 0).coerceAtLeast(0),
                isInternal = obj["internal"]?.jsonPrimitive?.booleanOrNull == true,
                isAttachment = obj["attachment"]?.jsonPrimitive?.booleanOrNull == true
            )
        }.orEmpty()
        val mapParticipantCount = maxOf(root["participantCount"]?.jsonPrimitive?.intOrNull ?: 0, mapParticipants.size)
        val parsedTopicMap = if (hasDetails || mapCreatedAt.isNotEmpty() || mapLastPostedAt.isNotEmpty() || mapParticipantCount > 0) {
            do_.linux.lindo.core.model.TopicMapInfo(
                createdAt = mapCreatedAt,
                lastPostedAt = mapLastPostedAt,
                participantCount = mapParticipantCount,
                participants = mapParticipants,
                links = mapLinks
            )
        } else {
            null
        }

        return TopicDetailModel(
            id = id,
            title = title,
            fancyTitle = root["fancyTitle"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull.orEmpty(),
            originalPosterUsername = resolvedOpUsername,
            lastPosterUsername = root["lastPosterUsername"]?.jsonPrimitive?.contentOrNull,
            originalPosterDisplayName = resolvedOpDisplayName,
            originalPosterAvatarTemplate = resolvedOpAvatarTemplate,
            originalPosterAnimatedAvatar = resolvedOpAnimatedAvatar,
            categoryId = categoryId,
            categoryName = catName,
            categoryColorHex = catColor,
            tags = tags,
            views = views,
            likeCount = likeCount,
            postsCount = postsCount,
            highestPostNumber = root["highestPostNumber"]?.jsonPrimitive?.intOrNull,
            lastReadPostNumber = lastReadPostNumber,
            notificationLevel = notifLevel,
            closed = closed,
            archived = archived,
            canEditTopic = canEditTopic,
            posts = posts,
            streamIds = streamIds,
            bookmarked = bookmarked,
            bookmarkId = resolvedBookmarkId,
            hasSummary = root["hasSummary"]?.jsonPrimitive?.booleanOrNull == true,
            archetype = root["archetype"]?.jsonPrimitive?.contentOrNull ?: "regular",
            suggestedTopics = suggestedTopics,
            allowedUsers = allowedUsers,
            canInviteTo = root["canInviteTo"]?.jsonPrimitive?.booleanOrNull == true,
            canRemoveAllowedUsers = root["canRemoveAllowedUsers"]?.jsonPrimitive?.booleanOrNull == true,
            acceptedAnswerPostNumber = acceptedAnswerPostNumber,
            hasAcceptedAnswer = hasAcceptedAnswer,
            replyCost = resolvedReplyCost,
            viewerParticipated = resolvedViewerParticipated,
            topicMap = parsedTopicMap
        )
    }

    data class UserVisualMeta(
        val avatarTemplate: String = "",
        val animatedAvatar: String? = null,
        val primaryGroupName: String? = null,
        val flair: FlairInfo = FlairInfo()
    )

    internal val userAvatarCache = java.util.concurrent.ConcurrentHashMap<String, String>()
    internal val userVisualCache = java.util.concurrent.ConcurrentHashMap<String, UserVisualMeta>()
    internal val topicOpCache = java.util.concurrent.ConcurrentHashMap<Int, TopicUser>()
    internal val postAuthorCache = java.util.concurrent.ConcurrentHashMap<Int, TopicUser>()
    // A valid card can have no avatar. Bound these short negative results just like images.
    internal val noAvatarUntil = object : LinkedHashMap<String, Long>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?) = size > 256
    }
    internal val inFlightAvatarJobs = java.util.concurrent.ConcurrentHashMap<String, Deferred<String?>>()
    internal val inFlightNotificationActorJobs = java.util.concurrent.ConcurrentHashMap<String, Deferred<TopicUser?>>()
    // 独立的轻量头像/作者元数据解析并发信号量（与后台帖子摘要爬取完全隔离，限制冷缓存瞬时并发防止触发 429）
    internal val avatarResolveSemaphore = Semaphore(2)

    /** Keep pending reports mergeable while the user opens topics. A local
     * deferral must not consume a retry or masquerade as another HTTP 429. */
    internal fun pollReadingTimings(nowMs: Long = System.currentTimeMillis()): ConsolidatedTimingBatch? {
        if (!NetworkRecoveryPolicy.androidEnabled) return ScreenTrackEngine.popNextSendableBatch(nowMs)
        val last = lastForegroundRequestFinishedAtMs.get()
        if (hasInFlightForegroundApi() || (last > 0L && nowMs - last in 0L until postForegroundBgGateMs) ||
            NetworkRecoveryPolicy.androidSigningIn || shouldPauseBackgroundSideTraffic() ||
            isBackgroundReadWaiting(nowMs) ||
            isPostVerifyBackgroundQuietActive(nowMs) ||
            timingBackoff.remaining(UserApiKeyAuthManager.sessionGeneration, nowMs) > 0L ||
            hasActiveServerRateLimitWait(nowMs) || getTransientRateLimitRemainingMs(nowMs) > 0L
        ) return null
        return ScreenTrackEngine.popNextSendableBatch(
            nowMs,
            minSpacingMs = readingTimingsMinSpacingMs.coerceAtLeast(0L)
        )
    }

    /**
     * 上报帖子阅读时长与已读楼层 (`POST /topics/timings`)
     *
     * 对齐 Discourse 官方 `ScreenTrack` 协议，使服务端实时累加：
     * - `posts_read_count`（Connect 已读帖子数）
     * - `time_read` / `recent_time_read`（阅读时长）
     * - 话题阅读进度游标 (`last_read_post_number`)
     */
    suspend fun sendTopicTimings(batch: ConsolidatedTimingBatch): Int? = withContext(Dispatchers.IO) {
        val entrySessionGen = UserApiKeyAuthManager.sessionGeneration
        val winningCookies = CookieSentinel.resolveWinningCookies()
        val rawT = winningCookies["_t"]?.value.orEmpty()
        val hasWebCookie = rawT.isNotBlank() && rawT != "demo_session_token"
        val hasApiKey = !UserApiKeyAuthManager.getApiKey().isNullOrBlank()
        val isLoggedIn = UserApiKeyAuthManager.isAuthorized() || hasWebCookie || hasApiKey
        if (!isLoggedIn) {
            return@withContext null
        }
        if (shouldPauseBackgroundSideTraffic()) {
            return@withContext ScreenTrackEngine.STATUS_SITE_VERIFICATION_REQUIRED
        }
        if (hasAccountMismatch() || isAuthFailureCooldownActive() ||
            uncertainSession.get()?.active() == true ||
            (hasWebCookie && !hasApiKey && !sessionReseedGuard.canRestore(rawT, entrySessionGen))
        ) {
            return@withContext null
        }

        val timingsObj = buildJsonObject {
            batch.timingsMs.forEach { (number, milliseconds) ->
                if (number > 0 && milliseconds > 0) {
                    put(number.toString(), milliseconds)
                }
            }
        }
        val res = try {
            callDiscourse(
                "send_topic_timings",
                buildJsonObject {
                    put("topicId", batch.topicId)
                    put("topicTimeMs", batch.topicTimeMs)
                    put("timings", timingsObj)
                    put("isPresent", UserPresenceService.isPresent())
                    put("background", true)
                }
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: ApiMutationException) {
            return@withContext null
        }
        // D5 (M14): Drop late timing response after account switch/logout so account A floors or
        // challenge hints NEVER leak into account B.
        if (UserApiKeyAuthManager.sessionGeneration != entrySessionGen ||
            batch.queueEpoch != ScreenTrackEngine.currentQueueEpoch()
        ) {
            return@withContext null
        }
        val asyncCoreRunning = do_.linux.lindo.core.NativeLindoCoreBridge.isAsyncCoreStarted()
        val outcomeObj = res.getOrNull() as? JsonObject ?: run {
            val f = res.exceptionOrNull() as? LindoDiscourseClient.DiscourseCallFailure
                ?: run {
                    if (!asyncCoreRunning) NetworkPolicyEngine.recordTimingsOutcome("netErr", 0, "net_0")
                    return@withContext null
                }
            if (f.code == "local_cooldown" || f.code == "app_paused") {
                if (!asyncCoreRunning) NetworkPolicyEngine.recordTimingsOutcome("backoffSkip")
                return@withContext ScreenTrackEngine.STATUS_LOCALLY_DEFERRED
            }
            if (f.isChallenge) {
                if (f.status == 403 && !f.isUnauthenticated) {
                    LinDoDiagnosticLogger.warn(
                        DiagnosticCategory.NETWORK,
                        "TimingsSync",
                        "send_topic_timings HTTP 403 (CF) topicId=${batch.topicId} code=${f.code}"
                    )
                }
                if (!asyncCoreRunning) {
                    if (f.status == 403 && !f.isUnauthenticated) {
                        NetworkPolicyEngine.recordTimingsOutcome("cf403", 403)
                        val latestCf = CookieSentinel.resolveWinningCookies(targetHost = "linux.do")["cf_clearance"]?.value
                        NetworkPolicyEngine.noteTimingsHardChallenge(latestCf)
                    } else if (f.status == 429) {
                        NetworkPolicyEngine.recordTimingsOutcome("rl429", 429)
                    } else {
                        NetworkPolicyEngine.recordTimingsOutcome("other", f.status)
                    }
                }
                return@withContext ScreenTrackEngine.STATUS_SITE_VERIFICATION_REQUIRED
            }
            if (f.isUnauthenticated) {
                if (!asyncCoreRunning) NetworkPolicyEngine.recordTimingsOutcome("other", 401)
                return@withContext 401
            }
            if (f.status == 422 && f.retryable) {
                if (!asyncCoreRunning) NetworkPolicyEngine.recordTimingsOutcome("other", 422)
                return@withContext ScreenTrackEngine.STATUS_TRANSIENT_RETRY
            }
            if (f.status == 403) {
                if (!asyncCoreRunning) NetworkPolicyEngine.recordTimingsOutcome("other", 403)
                return@withContext 403
            }
            if (f.status == 429) {
                if (!asyncCoreRunning) NetworkPolicyEngine.recordTimingsOutcome("rl429", 429)
                return@withContext 429
            }
            if (!asyncCoreRunning) NetworkPolicyEngine.recordTimingsOutcome("netErr", f.status, if (f.status == 0) "net_0" else "http_${f.status}")
            return@withContext null
        }
        if (outcomeObj["locallyDeferred"]?.jsonPrimitive?.booleanOrNull == true) {
            if (!asyncCoreRunning) NetworkPolicyEngine.recordTimingsOutcome("backoffSkip")
            return@withContext ScreenTrackEngine.STATUS_LOCALLY_DEFERRED
        }
        val statusCode = outcomeObj["status"]?.jsonPrimitive?.intOrNull
        val isUnauth = outcomeObj["isUnauthenticated"]?.jsonPrimitive?.booleanOrNull == true
        if (outcomeObj["isChallenge"]?.jsonPrimitive?.booleanOrNull == true) {
            // 后台阅读时长上报撞盾：ScreenTrackEngine 自身挂起并退避，绝不 noteChallengeHit() 或暂停后台 GET；
            // 仅确认为远端 CF 403 质询（排除 429 及 not_logged_in 等业务 403）才累计 3 次手动验证提示。
            if (statusCode == 403 && !isUnauth) {
                val cfRay = outcomeObj["cfRay"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "-"
                val cfMit = outcomeObj["cfMitigated"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "-"
                val ct = outcomeObj["contentType"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "-"
                LinDoDiagnosticLogger.warn(
                    DiagnosticCategory.NETWORK,
                    "TimingsSync",
                    "send_topic_timings HTTP 403 (CF) topicId=${batch.topicId} cfRay=$cfRay cfMit=$cfMit ct=$ct"
                )
            }
            if (!asyncCoreRunning) {
                if (statusCode == 403 && !isUnauth) {
                    NetworkPolicyEngine.recordTimingsOutcome("cf403", 403)
                    val latestCf = CookieSentinel.resolveWinningCookies(targetHost = "linux.do")["cf_clearance"]?.value
                    NetworkPolicyEngine.noteTimingsHardChallenge(latestCf)
                } else if (statusCode == 429) {
                    NetworkPolicyEngine.recordTimingsOutcome("rl429", 429)
                } else {
                    NetworkPolicyEngine.recordTimingsOutcome("other", statusCode ?: 0)
                }
            }
            return@withContext ScreenTrackEngine.STATUS_SITE_VERIFICATION_REQUIRED
        }
        if (isUnauth) {
            if (!asyncCoreRunning) NetworkPolicyEngine.recordTimingsOutcome("other", statusCode ?: 401)
            return@withContext 401
        }
        if (outcomeObj["transientError"]?.jsonPrimitive?.booleanOrNull == true &&
            (statusCode == 403 || statusCode == 422)
        ) {
            if (!asyncCoreRunning) NetworkPolicyEngine.recordTimingsOutcome("other", statusCode)
            // Core-confirmed non-challenge CSRF 403/422: retry boundedly instead of dropping.
            return@withContext ScreenTrackEngine.STATUS_TRANSIENT_RETRY
        }
        if (statusCode != null && statusCode in 200..299 &&
            outcomeObj["ok"]?.jsonPrimitive?.booleanOrNull == true
        ) {
            if (UserApiKeyAuthManager.sessionGeneration != entrySessionGen ||
                batch.queueEpoch != ScreenTrackEngine.currentQueueEpoch()
            ) {
                return@withContext null
            }
            if (!asyncCoreRunning) {
                NetworkPolicyEngine.recordTimingsOutcome("ok", statusCode)
                NetworkPolicyEngine.noteTimingsHealthy()
            }
            val maxConfirmedFloor = batch.timingsMs.keys.maxOrNull() ?: 0
            if (maxConfirmedFloor > 0) {
                recordServerConfirmedReadFloor(batch.topicId, maxConfirmedFloor, notify = true)
            }
        } else if (!asyncCoreRunning) {
            when (statusCode) {
                429 -> NetworkPolicyEngine.recordTimingsOutcome("rl429", 429)
                0, null -> NetworkPolicyEngine.recordTimingsOutcome("netErr", 0, "net_0")
                else -> NetworkPolicyEngine.recordTimingsOutcome("other", statusCode)
            }
        }
        statusCode
    }

    internal data class ConnectRequest(val generation: Long, val username: String?, val interactive: Boolean)
    internal val connectRequests = java.util.concurrent.ConcurrentHashMap<ConnectRequest, kotlinx.coroutines.CompletableDeferred<ConnectTrustLevelReport>>()

    private fun mapDiscourseTopicUser(uObj: JsonObject): TopicUser {
        val id = uObj["id"]?.jsonPrimitive?.intOrNull
            ?: uObj["userId"]?.jsonPrimitive?.intOrNull
            ?: 0
        val uname = uObj["username"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: if (id > 0) "user_$id" else "linuxdo"
        val flairObj = uObj["flair"] as? JsonObject
        val user = TopicUser(
            id = id,
            username = uname,
            name = uObj["name"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
            avatarTemplate = uObj["avatarTemplate"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            animatedAvatar = uObj["animatedAvatar"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull,
            primaryGroupName = uObj["primaryGroupName"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull,
            flairName = uObj["flairName"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull
                ?: flairObj?.get("name")?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull,
            flairUrl = uObj["flairUrl"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull
                ?: flairObj?.get("url")?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull,
            flairBgColor = uObj["flairBgColor"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull
                ?: flairObj?.get("bgColorHex")?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull,
            flairColor = uObj["flairColor"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull
                ?: flairObj?.get("fgColorHex")?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull,
            flairGroupId = uObj["flairGroupId"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull
                ?: flairObj?.get("groupId")?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull,
            trustLevel = uObj["trustLevel"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull,
            admin = uObj["admin"]?.jsonPrimitive?.booleanOrNull ?: false,
            moderator = uObj["moderator"]?.jsonPrimitive?.booleanOrNull ?: false
        )
        if (uname != "linuxdo") {
            cacheTopicUserVisuals(user)
        }
        return user
    }

    private fun mapDiscourseTopicSummary(tObj: JsonObject): TopicSummary? {
        val id = tObj["id"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 } ?: return null
        val title = tObj["title"]?.jsonPrimitive?.contentOrNull ?: return null
        val op = (tObj["originalPoster"] as? JsonObject)?.let(::mapDiscourseTopicUser)
            ?: TopicUser(id = 0, username = "linuxdo")
        if (op.username != "linuxdo") {
            putBounded(topicOpCache, id, op)
        }
        val participants = (tObj["participantAvatars"] as? JsonArray)
            ?.mapNotNull { (it as? JsonObject)?.let(::mapDiscourseTopicUser) }
            .orEmpty()
        val categoryId = tObj["categoryId"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull ?: 4
        val (catName, catColor) = resolveCategoryMeta(categoryId)
        val tags = (tObj["tags"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
        val createdIso = tObj["createdAtIso"]?.jsonPrimitive?.contentOrNull
            ?: tObj["createdAt"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val lastPostedIso = tObj["lastPostedAtIso"]?.jsonPrimitive?.contentOrNull
            ?: tObj["lastPostedAt"]?.jsonPrimitive?.contentOrNull
            ?: createdIso
        val rawPostsCount = (tObj["postsCount"]?.jsonPrimitive?.intOrNull ?: 1).coerceAtLeast(1)
        val rawHighest = maxOf(
            tObj["highestPostNumber"]?.jsonPrimitive?.intOrNull ?: rawPostsCount,
            rawPostsCount
        )
        val rawUnseen = tObj["unseen"]?.jsonPrimitive?.booleanOrNull ?: false
        val rawUnreadPosts = (tObj["unreadPosts"]?.jsonPrimitive?.intOrNull ?: 0).coerceAtLeast(0)
        val serverLastRead = tObj["lastReadPostNumber"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull
        if (!rawUnseen && serverLastRead != null && serverLastRead > 0) {
            val localConfirmed = serverConfirmedReadFloor[id] ?: 0
            if (serverLastRead >= localConfirmed) {
                recordServerConfirmedReadFloor(id, serverLastRead, notify = false, persist = false)
            }
        }
        val confirmedFloor = serverConfirmedReadFloor[id] ?: 0
        val localFloor = ScreenTrackEngine.getLocalViewedMaxFloor(id)
        val effectiveFloor = maxOf(confirmedFloor, localFloor, serverLastRead ?: 0)
        val hasVisited = effectiveFloor >= 1 || ScreenTrackEngine.isTopicVisitedLocally(id)
        val effectiveUnseen = rawUnseen && !hasVisited
        val effectiveUnreadPosts = if (rawUnreadPosts > 0 && effectiveFloor > (serverLastRead ?: 0)) {
            minOf(rawUnreadPosts, (rawHighest - effectiveFloor).coerceAtLeast(0))
        } else {
            rawUnreadPosts
        }
        val cleanedExcerpt = tObj["excerpt"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() }
            ?.also { putBounded(topicExcerptCache, id, it) }
        return TopicSummary(
            id = id,
            title = title,
            fancyTitle = tObj["fancyTitle"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            slug = tObj["slug"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            postsCount = rawPostsCount,
            highestPostNumber = rawHighest,
            replyCount = tObj["replyCount"]?.jsonPrimitive?.intOrNull ?: (rawPostsCount - 1).coerceAtLeast(0),
            views = tObj["views"]?.jsonPrimitive?.intOrNull ?: 0,
            likeCount = tObj["likeCount"]?.jsonPrimitive?.intOrNull ?: 0,
            categoryId = categoryId,
            categoryName = catName,
            categoryColorHex = catColor,
            tags = tags,
            lastPostedAt = formatRelativeTime(lastPostedIso),
            createdAtIso = createdIso,
            lastPostedAtIso = lastPostedIso,
            excerpt = cleanedExcerpt,
            pinned = tObj["pinned"]?.jsonPrimitive?.booleanOrNull ?: false,
            closed = tObj["closed"]?.jsonPrimitive?.booleanOrNull ?: false,
            archived = tObj["archived"]?.jsonPrimitive?.booleanOrNull ?: false,
            unseen = effectiveUnseen,
            unreadPosts = effectiveUnreadPosts,
            hasAcceptedAnswer = tObj["hasAcceptedAnswer"]?.jsonPrimitive?.booleanOrNull ?: false,
            originalPoster = op,
            participantAvatars = if (participants.isNotEmpty()) participants else listOf(op)
        )
    }

    internal fun mapDiscourseCloudDraft(obj: JsonObject): CloudDraftItem? {
        val draftKey = obj["draftKey"]?.jsonPrimitive?.contentOrNull ?: return null
        return CloudDraftItem(
            draftKey = draftKey,
            sequence = obj["sequence"]?.jsonPrimitive?.intOrNull ?: 0,
            title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            excerpt = obj["excerpt"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            topicId = obj["topicId"]?.jsonPrimitive?.intOrNull ?: 0,
            createdAtText = formatRelativeTime(obj["createdAt"]?.jsonPrimitive?.contentOrNull),
            raw = obj["raw"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            categoryId = obj["categoryId"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull,
            tags = (obj["tags"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
            replyToPostNumber = obj["replyToPostNumber"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull,
            action = obj["action"]?.jsonPrimitive?.contentOrNull ?: CloudDraftKind.TOPIC_REPLY.wireAction,
            postId = obj["postId"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull,
            sequenceKnown = obj["sequenceKnown"]?.jsonPrimitive?.booleanOrNull ?: true,
            recipients = obj["recipients"]?.jsonPrimitive?.contentOrNull.orEmpty()
        )
    }


    // DO NOT ADD LOGIC: pure 1-line forwarding facade to core/discourse/* and core/network/ConnectTrustLevelDiagnostics.kt

    data class PollVoteSnapshot(
        val selectedIds: Set<String>,
        val optionVotes: Map<String, Int> = emptyMap(),
        val voters: Int? = null,
        val hasVoted: Boolean = selectedIds.isNotEmpty(),
        val closed: Boolean = false
    ) {
        val myVotes: Set<String>
            get() = selectedIds
    }

    internal val pollVoteSnapshots = java.util.concurrent.ConcurrentHashMap<String, PollVoteSnapshot>()
    fun getPollVoteSnapshot(postId: Int, pollName: String): PollVoteSnapshot? = pollVoteSnapshots["$postId:$pollName"]
    fun clearPollVoteState() {
        pollVoteSnapshots.clear()
        postReactionSnapshots.clear()
        postBoostSnapshots.clear()
        lastForegroundRequestFinishedAtMs.set(0L)
        cachedCsrfToken = null
    }


    internal val echFallbackTrustManager: javax.net.ssl.X509ExtendedTrustManager? by lazy {
        val defaultTm = javax.net.ssl.TrustManagerFactory
            .getInstance(javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm())
            .apply { init(null as java.security.KeyStore?) }
            .trustManagers
            .filterIsInstance<javax.net.ssl.X509TrustManager>()
            .firstOrNull()
        defaultTm?.let { platformTm ->
            object : javax.net.ssl.X509ExtendedTrustManager() {
                private fun verifyEchFallback(
                    chain: Array<out java.security.cert.X509Certificate>?,
                    host: String?,
                    origErr: java.security.cert.CertificateException
                ) {
                    val leaf = chain?.firstOrNull() ?: throw origErr
                    val peerHost = host?.trim()?.takeIf { it.isNotEmpty() } ?: throw origErr
                    val der = runCatching { leaf.encoded }.getOrNull() ?: throw origErr
                    if (!EchRoutingPolicy.verifyGatewayLeaf(der, peerHost)) {
                        throw origErr
                    }
                }

                override fun checkClientTrusted(
                    chain: Array<out java.security.cert.X509Certificate>?,
                    authType: String?
                ) = platformTm.checkClientTrusted(chain, authType)

                override fun checkClientTrusted(
                    chain: Array<out java.security.cert.X509Certificate>?,
                    authType: String?,
                    socket: java.net.Socket?
                ) {
                    val ext = platformTm as? javax.net.ssl.X509ExtendedTrustManager
                    if (ext != null) ext.checkClientTrusted(chain, authType, socket)
                    else platformTm.checkClientTrusted(chain, authType)
                }

                override fun checkClientTrusted(
                    chain: Array<out java.security.cert.X509Certificate>?,
                    authType: String?,
                    engine: javax.net.ssl.SSLEngine?
                ) {
                    val ext = platformTm as? javax.net.ssl.X509ExtendedTrustManager
                    if (ext != null) ext.checkClientTrusted(chain, authType, engine)
                    else platformTm.checkClientTrusted(chain, authType)
                }

                override fun checkServerTrusted(
                    chain: Array<out java.security.cert.X509Certificate>?,
                    authType: String?
                ) = platformTm.checkServerTrusted(chain, authType)

                override fun checkServerTrusted(
                    chain: Array<out java.security.cert.X509Certificate>?,
                    authType: String?,
                    socket: java.net.Socket?
                ) {
                    try {
                        val ext = platformTm as? javax.net.ssl.X509ExtendedTrustManager
                        if (ext != null) ext.checkServerTrusted(chain, authType, socket)
                        else platformTm.checkServerTrusted(chain, authType)
                    } catch (certEx: java.security.cert.CertificateException) {
                        val host = (socket as? javax.net.ssl.SSLSocket)?.handshakeSession?.peerHost
                        verifyEchFallback(chain, host, certEx)
                    }
                }

                override fun checkServerTrusted(
                    chain: Array<out java.security.cert.X509Certificate>?,
                    authType: String?,
                    engine: javax.net.ssl.SSLEngine?
                ) {
                    try {
                        val ext = platformTm as? javax.net.ssl.X509ExtendedTrustManager
                        if (ext != null) ext.checkServerTrusted(chain, authType, engine)
                        else platformTm.checkServerTrusted(chain, authType)
                    } catch (certEx: java.security.cert.CertificateException) {
                        verifyEchFallback(chain, engine?.peerHost, certEx)
                    }
                }

                override fun getAcceptedIssuers(): Array<java.security.cert.X509Certificate> =
                    platformTm.acceptedIssuers
            }
        }
    }


    @Volatile
    var cachedSiteBadges: List<GrantedBadge> = emptyList()
        internal set


    suspend fun voteInPoll(postId: Int, pollName: String, options: List<String>): Boolean = voteInPollImpl(postId, pollName, options)

    internal fun getCachedImagePayload(url: String): UserApiKeyAuthManager.BinaryHttpPayload? = getCachedImagePayloadImpl(url)
    internal fun putCachedImagePayload(url: String, payload: UserApiKeyAuthManager.BinaryHttpPayload) = putCachedImagePayloadImpl(url, payload)
    internal fun normalizeShortUploadKey(rawUrl: String): String? = normalizeShortUploadKeyImpl(rawUrl)
    internal suspend fun resolveUploadShortUrlSingleFlight(
    shortKey: String,
    bypassCache: Boolean = false
): String? = resolveUploadShortUrlSingleFlightImpl(shortKey, bypassCache)
    internal suspend fun fetchLinuxDoBinarySingleFlight(
    cleanUrl: String,
    fetcher: suspend (String) -> UserApiKeyAuthManager.BinaryHttpPayload?
): UserApiKeyAuthManager.BinaryHttpPayload? = fetchLinuxDoBinarySingleFlightImpl(cleanUrl, fetcher)
    suspend fun markNotificationsRead(): Boolean = markNotificationsReadImpl()
    internal fun isPermanentDiscourseReadFailure(err: Throwable?): Boolean = isPermanentDiscourseReadFailureImpl(err)
    fun acknowledgeNotificationRead(notificationId: Int) = acknowledgeNotificationReadImpl(notificationId)
    internal fun isPermanentPerItemNotificationReadError(res: Pair<Int, String>?): Boolean = isPermanentPerItemNotificationReadErrorImpl(res)
    fun drainPendingNotificationReadsAsync() = drainPendingNotificationReadsAsyncImpl()
    fun drainPendingChatReadsAsync(owner: String? = UserApiKeyAuthManager.currentUser?.username) = drainPendingChatReadsAsyncImpl(owner)
    suspend fun markSingleNotificationRead(notificationId: Int): Boolean = markSingleNotificationReadImpl(notificationId)
    fun getPostReactionSnapshot(postId: Int): PostReactionSnapshot? = getPostReactionSnapshotImpl(postId)
    fun getPostBoostSnapshot(postId: Int): PostBoostSnapshot? = getPostBoostSnapshotImpl(postId)
    internal fun extractActionErrorMessage(res: Pair<Int, String>?, defaultMsg: String): String = extractActionErrorMessageImpl(res, defaultMsg)
    internal fun cookedBoostToInlineText(cookedHtml: String): String = cookedBoostToInlineTextImpl(cookedHtml)
    suspend fun togglePostReactionDetailed(
    postId: Int,
    reactionId: String = "heart"
): ReactionToggleResult = togglePostReactionDetailedImpl(postId, reactionId)
    suspend fun createPostBoost(
    postId: Int,
    raw: String,
    refererUrl: String? = null
): BoostMutationResult = createPostBoostImpl(postId, raw, refererUrl)
    suspend fun deletePostBoost(postId: Int, boostId: Long): BoostMutationResult = deletePostBoostImpl(postId, boostId)
    suspend fun fetchPublicUserCard(username: String): UserFullProfileSummary? = fetchPublicUserCardImpl(username)
    suspend fun updateUserTitleResult(
    username: String,
    title: String
): Result<Unit> = updateUserTitleResultImpl(username, title)
    fun getCachedUserBadges(username: String): List<GrantedBadge>? = getCachedUserBadgesImpl(username)
    suspend fun fetchUserBadges(
    username: String,
    background: Boolean = false
): List<GrantedBadge> = fetchUserBadgesImpl(username, background)
    suspend fun fetchBadgeDefinition(badgeId: Int): GrantedBadge? = fetchBadgeDefinitionImpl(badgeId)
    suspend fun fetchAllSiteBadges(
    force: Boolean = false,
    background: Boolean = false
): List<GrantedBadge> = fetchAllSiteBadgesImpl(force, background)
    internal fun clearAvatarAndActorCachesForTest() = clearAvatarAndActorCachesForTestImpl()
    fun cacheUserAvatar(username: String?, avatarTemplate: String?) = cacheUserAvatarImpl(username, avatarTemplate)
    fun cacheUserVisualMeta(
    username: String?,
    avatarTemplate: String? = null,
    animatedAvatar: String? = null,
    primaryGroupName: String? = null,
    flair: FlairInfo = FlairInfo()
) = cacheUserVisualMetaImpl(username, avatarTemplate, animatedAvatar, primaryGroupName, flair)
    internal fun cacheTopicUserVisuals(user: TopicUser) = cacheTopicUserVisualsImpl(user)
    fun getCachedUserAvatar(username: String): String? = getCachedUserAvatarImpl(username)
    fun getCachedUserVisualMeta(username: String): UserVisualMeta? = getCachedUserVisualMetaImpl(username)
    suspend fun resolveUserAvatarTemplate(username: String): String? = resolveUserAvatarTemplateImpl(username)
    suspend fun resolveNotificationActor(item: UserNotificationItem): TopicUser? = resolveNotificationActorImpl(item)
    fun hasCachedTopicExcerpt(topicId: Int): Boolean = hasCachedTopicExcerptImpl(topicId)
    fun getCachedTopicExcerpt(topicId: Int): String? = getCachedTopicExcerptImpl(topicId)
    fun cacheTopicExcerpt(topicId: Int, excerpt: String) = cacheTopicExcerptImpl(topicId, excerpt)
    internal suspend fun hydrateFirstScreenExcerptsAndPrefetchRest(topics: List<TopicSummary>): List<TopicSummary> = hydrateFirstScreenExcerptsAndPrefetchRestImpl(topics)
    internal fun startExcerptFetchAsync(topicId: Int): Deferred<String?> = startExcerptFetchAsyncImpl(topicId)
    internal fun extractPlainExcerptFromHtml(cookedHtml: String?): String = extractPlainExcerptFromHtmlImpl(cookedHtml)
    suspend fun fetchTopicExcerpt(topicId: Int): String? = fetchTopicExcerptImpl(topicId)
    internal suspend fun performTopicExcerptFetch(topicId: Int): String? = performTopicExcerptFetchImpl(topicId)
    internal fun formatRelativeTime(isoString: String?): String = formatRelativeTimeImpl(isoString)
    suspend fun fetchConnectTrustLevelReport(
    allowInteractiveEscalation: Boolean = false
): ConnectTrustLevelReport = fetchConnectTrustLevelReportImpl(allowInteractiveEscalation)
    internal suspend fun fetchConnectTrustLevelReportInternal(request: ConnectRequest): ConnectTrustLevelReport = fetchConnectTrustLevelReportInternalImpl(request)
    suspend fun fetchCloudDrafts(): List<CloudDraftItem> = fetchCloudDraftsImpl()
    suspend fun deleteCloudDraft(
    draftKey: String,
    sequence: Int,
    background: Boolean = false,
    preserveNewerVersion: Boolean = false
): Boolean = deleteCloudDraftImpl(draftKey, sequence, background, preserveNewerVersion)
    suspend fun toggleFollowUser(username: String, follow: Boolean = true): Boolean = toggleFollowUserImpl(username, follow)
    suspend fun votePoll(postId: Int, pollName: String, options: List<String>): PollVoteSnapshot? = votePollImpl(postId, pollName, options)
    suspend fun removePollVote(postId: Int, pollName: String): PollVoteSnapshot? = removePollVoteImpl(postId, pollName)
    suspend fun acceptPostSolution(postId: Int): Boolean = acceptPostSolutionImpl(postId)
    suspend fun unacceptPostSolution(postId: Int): Boolean = unacceptPostSolutionImpl(postId)
    suspend fun flagPost(postId: Int, flagTypeId: Int = 4, message: String = ""): Boolean = flagPostImpl(postId, flagTypeId, message)
    suspend fun searchMentionCandidates(term: String): List<MentionCandidate> = searchMentionCandidatesImpl(term)
    suspend fun fetchCloudDraftByKey(draftKey: String): RemoteDraftLookup = fetchCloudDraftByKeyImpl(draftKey)
    suspend fun fetchDraftSequence(draftKey: String): Int = fetchDraftSequenceImpl(draftKey)
    suspend fun saveCloudDraft(
    draftKey: String,
    sequence: Int,
    replyRaw: String,
    title: String = "",
    categoryId: Int? = null,
    tags: List<String> = emptyList(),
    replyToPostNumber: Int? = null,
    action: String = CloudDraftKind.resolve(action = "", draftKey = draftKey).wireAction,
    topicId: Int? = null,
    postId: Int? = null,
    recipients: String = ""
): Int? = saveCloudDraftImpl(draftKey, sequence, replyRaw, title, categoryId, tags, replyToPostNumber, action, topicId, postId, recipients)
    suspend fun uploadMediaToLinuxDo(
    fileName: String,
    mimeType: String,
    bytes: ByteArray,
    uploadType: String = "composer"
): UploadedMediaResult? = uploadMediaToLinuxDoImpl(fileName, mimeType, bytes, uploadType)
    suspend fun fetchTopicAiSummary(topicId: Int): String? = fetchTopicAiSummaryImpl(topicId)
    suspend fun syncSiteEmojis(
    force: Boolean = false,
    background: Boolean = !force
): Boolean = syncSiteEmojisImpl(force, background)
    suspend fun fetchDiscoverHotTopics(limit: Int = 10, period: String = "daily"): List<TopicSummary> = fetchDiscoverHotTopicsImpl(limit, period)
    suspend fun updateUserProfileInfoResult(
    username: String,
    displayName: String? = null,
    bioRaw: String? = null,
    title: String? = null,
    location: String? = null,
    website: String? = null,
    hidePresence: Boolean? = null,
    allowPrivateMessages: Boolean? = null,
    options: Map<String, Int> = emptyMap()
): Result<Unit> = updateUserProfileInfoResultImpl(username, displayName, bioRaw, title, location, website, hidePresence, allowPrivateMessages, options)
    suspend fun updateUserProfileInfo(
    username: String,
    displayName: String? = null,
    bioRaw: String? = null,
    title: String? = null,
    location: String? = null,
    website: String? = null,
    hidePresence: Boolean? = null,
    allowPrivateMessages: Boolean? = null
): Boolean = updateUserProfileInfoImpl(username, displayName, bioRaw, title, location, website, hidePresence, allowPrivateMessages)
    suspend fun requestUserArchive(): Unit = requestUserArchiveImpl()
    internal suspend fun fetchProfileBadgeTitles(username: String): List<String> = fetchProfileBadgeTitlesImpl(username)
    suspend fun fetchUserAccountPreferences(
    username: String,
    includeBadgeTitles: Boolean = true
): UserAccountPreferencesSnapshot? = fetchUserAccountPreferencesImpl(username, includeBadgeTitles)
    suspend fun fetchUserFollowList(
    username: String,
    followers: Boolean = false
): List<FollowUserEntry> = fetchUserFollowListImpl(username, followers)
    suspend fun fetchUserFollowFeed(username: String, page: Int = 0): List<UserActivityItem> = fetchUserFollowFeedImpl(username, page)
    suspend fun fetchCommunityAboutInfo(): CommunityAboutData? = fetchCommunityAboutInfoImpl()
    suspend fun fetchPostByNumber(topicId: Int, postNumber: Int, background: Boolean = false): PostItemModel? = fetchPostByNumberImpl(topicId, postNumber, background)
    suspend fun fetchSinglePostByNumber(
    topicId: Int,
    postNumber: Int,
    streamIds: List<Int> = emptyList()
): PostItemModel? = fetchSinglePostByNumberImpl(topicId, postNumber, streamIds)
    suspend fun fetchPostReplies(
    postId: Int,
    topicId: Int = 0,
    background: Boolean = false
): List<PostItemModel> = fetchPostRepliesImpl(postId, topicId, background)
    suspend fun fetchPostLocationById(postId: Int): Pair<Int, Int>? = fetchPostLocationByIdImpl(postId)
    suspend fun fetchPostRevisions(postId: Int, revision: Int? = null): PostRevisionDetail? = fetchPostRevisionsImpl(postId, revision)
    suspend fun fetchReactionUsers(postId: Int, reactionId: String? = null): List<ReactionUserGroup> = fetchReactionUsersImpl(postId, reactionId)
    suspend fun fetchPollVoters(
    postId: Int,
    pollName: String,
    optionId: String,
    page: Int = 1
): List<PollVoterEntry> = fetchPollVotersImpl(postId, pollName, optionId, page)
    internal suspend fun openOrCreateDirectChatChannel(targetUsername: String): ChatChannel = openOrCreateDirectChatChannelImpl(targetUsername)
    suspend fun saveBookmarkWithReminder(
    postId: Int,
    name: String? = null,
    reminderAtIso: String? = null,
    existingBookmarkId: Int? = null,
    bookmarkableType: String = "Post",
    topicIdForCache: Int? = null
): Int? = saveBookmarkWithReminderImpl(postId, name, reminderAtIso, existingBookmarkId, bookmarkableType, topicIdForCache)
    suspend fun deleteBookmarkById(bookmarkId: Int): Boolean = deleteBookmarkByIdImpl(bookmarkId)
    suspend fun inviteUserToPm(topicId: Int, username: String): Boolean = inviteUserToPmImpl(topicId, username)
    suspend fun removeUserFromPm(topicId: Int, username: String): Boolean = removeUserFromPmImpl(topicId, username)
    internal fun completeQrLogin(otp: String) = completeQrLoginImpl(otp)
    suspend fun revokeUserApiKeySilently(apiKey: String): Boolean = revokeUserApiKeySilentlyImpl(apiKey)
    suspend fun createCrossDeviceQrLoginUri(): Result<Pair<String, QrLoginPayload>> = createCrossDeviceQrLoginUriImpl()
}

