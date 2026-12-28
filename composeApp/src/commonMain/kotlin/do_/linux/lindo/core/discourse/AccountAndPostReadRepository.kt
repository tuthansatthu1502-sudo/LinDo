// @contract
// Owned state:    none (LinuxDoRepository extension functions; state/locks remain on LinuxDoRepository)
// Inputs/Events:  syncSiteEmojis, fetchDiscoverHotTopics, updateUserProfileInfo*, fetchUserAccountPreferences, fetchUserFollow*, fetchCommunityAboutInfo, fetchPostByNumber, fetchPostReplies, fetchPostRevisions, fetchReactionUsers, fetchPollVoters, openOrCreateDirectChatChannel, saveBookmarkWithReminder, invite/remove PM, createCrossDeviceQrLoginUri
// Forbidden:      changing lock/mutex acquisition order or introducing shadow state
// Log tag:        [discourse.account_reads]
// Targeted test:  scripts/fast-verify.sh --compose-only

package do_.linux.lindo.core.discourse
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.core.network.*
import do_.linux.lindo.core.session.*
import do_.linux.lindo.core.copy.DiscourseUserActionKind
import do_.linux.lindo.core.copy.LinDoCommonCopy
import do_.linux.lindo.core.copy.LinDoNetworkCopy
import do_.linux.lindo.core.diagnostics.DiagnosticCategory
import do_.linux.lindo.core.diagnostics.LinDoDiagnosticLogger
import do_.linux.lindo.core.model.BadgeInjector
import do_.linux.lindo.core.model.FlairInfo
import do_.linux.lindo.core.model.PollVoterEntry
import do_.linux.lindo.core.model.PostItemModel
import do_.linux.lindo.core.model.PostRevisionDetail
import do_.linux.lindo.core.model.ReactionUserEntry
import do_.linux.lindo.core.model.ReactionUserGroup
import do_.linux.lindo.core.model.TopicSummary
import do_.linux.lindo.core.model.UserActivityItem
import do_.linux.lindo.core.site.LinuxDoEmojiCatalog
import do_.linux.lindo.core.site.LinuxDoSiteRules
import java.security.KeyPairGenerator
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive


/**
 * 动态同步站点全量自定义表情包 (`GET /emojis.json`)，将飞书、B站、贴吧等官方分组注入 `LinuxDoEmojiCatalog`
 */
suspend fun LinuxDoRepository.syncSiteEmojisImpl(
    force: Boolean = false,
    background: Boolean = !force
): Boolean = withContext(Dispatchers.IO) {
    val ttlMs = 24L * 60L * 60L * 1000L
    if (!force && LinuxDoEmojiCatalog.hasSyncedServerEmojis() && System.currentTimeMillis() - emojisLastSyncedAtMs in 0 until ttlMs) {
        return@withContext true
    }
    siteEmojisSyncMutex.withLock {
        if (!force && LinuxDoEmojiCatalog.hasSyncedServerEmojis() && System.currentTimeMillis() - emojisLastSyncedAtMs in 0 until ttlMs) {
            return@withLock true
        }
        val data = runCatching {
            callDiscourse(
                "fetch_site_emojis",
                buildJsonObject { put("background", background) }
            ).getOrNull() as? JsonObject
        }.getOrNull() ?: return@withLock false
        val entries = data["entries"] as? JsonArray ?: return@withLock false
        val parsedGroups = linkedMapOf<String, MutableList<Pair<String, String>>>()
        for (item in entries) {
            val obj = item as? JsonObject ?: continue
            val name = (obj["name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val url = (obj["url"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val group = (obj["group"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty().ifBlank { "default" }
            if (name.isNotBlank() && url.isNotBlank()) {
                parsedGroups.getOrPut(group) { mutableListOf() }.add(name to url)
            }
        }
        if (parsedGroups.isNotEmpty()) {
            LinuxDoEmojiCatalog.registerDynamicServerEmojis(parsedGroups)
            emojisLastSyncedAtMs = System.currentTimeMillis()
            true
        } else {
            false
        }
    }
}

/**
 * 获取发现页「正在热议」真实全站热门话题 (`GET /top.json?period=daily`，不足时回退 `/top.json?period=weekly`)
 */
suspend fun LinuxDoRepository.fetchDiscoverHotTopicsImpl(limit: Int = 10, period: String = "daily"): List<TopicSummary> = withContext(Dispatchers.IO) {
    val targetPeriod = if (period == "weekly") "weekly" else "daily"
    val primary = runCatching {
        fetchTopics(
            path = "/top.json",
            categoryId = null,
            page = 0,
            topPeriod = targetPeriod,
            background = true
        ).filterNot { it.pinned }
    }.getOrDefault(emptyList())
    if (targetPeriod == "weekly" || primary.size >= limit) return@withContext primary.take(limit)
    val weekly = runCatching {
        fetchTopics(
            path = "/top.json",
            categoryId = null,
            page = 0,
            topPeriod = "weekly",
            background = true
        ).filterNot { it.pinned }
    }.getOrDefault(emptyList())
    (primary + weekly).distinctBy { it.id }.take(limit)
}

/**
 * 保存个人资料与偏好设置（经统一 Rust `update_user_profile`）
 */
suspend fun LinuxDoRepository.updateUserProfileInfoResultImpl(
    username: String,
    displayName: String? = null,
    bioRaw: String? = null,
    title: String? = null,
    location: String? = null,
    website: String? = null,
    hidePresence: Boolean? = null,
    allowPrivateMessages: Boolean? = null,
    options: Map<String, Int> = emptyMap()
): Result<Unit> = withContext(Dispatchers.IO) {
    val targetUsername = username.ifBlank { UserApiKeyAuthManager.currentUser?.username.orEmpty() }
    if (targetUsername.isBlank() || targetUsername == "linuxdo_user") {
        return@withContext Result.failure(ApiReadException(ApiFailureKind.Authentication))
    }
    val validatedOpts = LinkedHashMap<String, Int>().apply {
        for ((key, value) in options) {
            val labels = communityOptionLabels[key] ?: error(platformCopy("不支持的偏好", "Tùy chọn không được hỗ trợ"))
            require(value in 0 until labels.lastIndex)
            put(key, value)
        }
    }
    if (validatedOpts.isEmpty() && displayName == null && bioRaw == null && title == null &&
        location == null && website == null && hidePresence == null && allowPrivateMessages == null
    ) {
        return@withContext Result.success(Unit)
    }
    try {
        val res = AccountSessionGate.read {
            if (UserApiKeyAuthManager.currentUser?.username != targetUsername)
                throw ApiReadException(ApiFailureKind.Authentication)
            callDiscourse(
                "update_user_profile",
                buildJsonObject {
                    put("username", targetUsername)
                    if (validatedOpts.isNotEmpty()) {
                        put("options", buildJsonObject { validatedOpts.forEach { (k, v) -> put(k, v) } })
                    }
                    if (displayName != null) put("displayName", displayName)
                    if (bioRaw != null) put("bioRaw", bioRaw)
                    if (title != null) put("title", title)
                    if (location != null) put("location", location)
                    if (website != null) put("website", website)
                    if (hidePresence != null) put("hidePresence", hidePresence)
                    if (allowPrivateMessages != null) put("allowPrivateMessages", allowPrivateMessages)
                }
            )
        }
        res.getOrElse { err ->
            val f = err as? LindoDiscourseClient.DiscourseCallFailure
            if (f != null && f.isUnauthenticated) onAuthenticationInvalidated?.invoke()
            throw discourseFailureToApiReadException(err)
        }
        Result.success(Unit)
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        Result.failure(t)
    }
}

suspend fun LinuxDoRepository.updateUserProfileInfoImpl(
    username: String,
    displayName: String? = null,
    bioRaw: String? = null,
    title: String? = null,
    location: String? = null,
    website: String? = null,
    hidePresence: Boolean? = null,
    allowPrivateMessages: Boolean? = null
): Boolean = updateUserProfileInfoResult(
    username = username,
    displayName = displayName,
    bioRaw = bioRaw,
    title = title,
    location = location,
    website = website,
    hidePresence = hidePresence,
    allowPrivateMessages = allowPrivateMessages
).isSuccess

/** Official Discourse archive job. A mutation is submitted once, never polled/replayed. */
suspend fun LinuxDoRepository.requestUserArchiveImpl(): Unit = withContext(Dispatchers.IO) {
    val res = callDiscourse("request_user_archive")
    res.onFailure { err ->
        val f = err as? LindoDiscourseClient.DiscourseCallFailure
        if (f?.isUnauthenticated == true) onAuthenticationInvalidated?.invoke()
        if (f?.status == 429 && f.isChallenge) f.rateLimitedMs?.takeIf { it > 0L }?.let { noteRateLimitHit(it) }
        val msg = when {
            f?.isChallenge == true && f.status != 429 -> LinDoNetworkCopy.SITE_VERIFICATION_REQUIRED.text
            else -> f?.messageZh?.ifBlank { platformCopy("请求导出数据失败", "Yêu cầu xuất dữ liệu không thành công") } ?: (err.message ?: platformCopy("请求导出数据失败", "Yêu cầu xuất dữ liệu không thành công"))
        }
        throw ApiMutationException(msg)
    }
    Unit
}

internal suspend fun LinuxDoRepository.fetchProfileBadgeTitlesImpl(username: String): List<String> = withContext(Dispatchers.IO) {
    if (shouldPauseBackgroundSideTraffic() || isRateLimitedNow()) return@withContext emptyList()
    val data = try {
        AccountSessionGate.read {
            if (!UserApiKeyAuthManager.currentUser?.username.equals(username, ignoreCase = true)) return@read null
            callDiscourse(
                "fetch_user_badges",
                buildJsonObject {
                    put("username", username)
                    put("background", true)
                    put("allowUnderscoreFallback", false)
                }
            ).getOrNull() as? JsonObject
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    } ?: return@withContext emptyList()
    val directDefs = BadgeInjector.readBadgeDefinitions(data["rawBadges"])
        .filter { it.allowTitle }
        .map { it.name.trim() }
    val grantedDefs = (data["badges"] as? JsonArray).orEmpty().mapNotNull { elem ->
        val obj = elem as? JsonObject ?: return@mapNotNull null
        if (obj["allowTitle"]?.jsonPrimitive?.booleanOrNull == true) {
            obj["name"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        } else null
    }
    (directDefs + grantedDefs).filter { it.isNotEmpty() }.distinct()
}

suspend fun LinuxDoRepository.fetchUserAccountPreferencesImpl(
    username: String,
    includeBadgeTitles: Boolean = true
): UserAccountPreferencesSnapshot? = withContext(Dispatchers.IO) {
    val targetUsername = username.ifBlank { UserApiKeyAuthManager.currentUser?.username.orEmpty() }
    if (targetUsername.isBlank() || targetUsername == "linuxdo_user") throw ApiReadException(ApiFailureKind.Authentication)
    val allowBadgesEndpoint = includeBadgeTitles && !shouldPauseBackgroundSideTraffic() && !isRateLimitedNow()
    val res = AccountSessionGate.read {
        if (!UserApiKeyAuthManager.currentUser?.username.equals(targetUsername, ignoreCase = true))
            throw ApiReadException(ApiFailureKind.Authentication)
        callDiscourse(
            "fetch_user_preferences",
            buildJsonObject {
                put("username", targetUsername)
                put("includeBadgeTitlesEndpoint", allowBadgesEndpoint)
            }
        )
    }
    val data = res.getOrElse { throw discourseFailureToApiReadException(it) } as? JsonObject
        ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
    val optsObj = data["options"] as? JsonObject
    val options = buildMap<String, Int> {
        optsObj?.forEach { (k, v) ->
            val n = (v as? JsonPrimitive)?.intOrNull ?: return@forEach
            put(k, n)
        }
    }
    UserAccountPreferencesSnapshot(
        username = data["username"]?.jsonPrimitive?.contentOrNull ?: targetUsername,
        displayName = data["displayName"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        email = data["email"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        bioRaw = data["bioRaw"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        canEditBio = data["canEditBio"]?.jsonPrimitive?.booleanOrNull == true,
        title = data["title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        location = data["location"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        website = data["website"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        trustLevel = data["trustLevel"]?.jsonPrimitive?.intOrNull ?: 1,
        createdAtText = data["createdAtText"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        twoFactorEnabled = data["twoFactorEnabled"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.booleanOrNull,
        hideProfileAndPresence = data["hideProfileAndPresence"]?.jsonPrimitive?.booleanOrNull == true,
        allowPrivateMessages = data["allowPrivateMessages"]?.jsonPrimitive?.booleanOrNull != false,
        activeDeviceCount = data["activeDeviceCount"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull,
        associatedAccounts = (data["associatedAccounts"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank) },
        options = options,
        availableTitles = (data["availableTitles"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank) }
    )
}

/**
 * 获取关注列表或粉丝列表 (`GET /u/{username}/follow/following.json` 或 `followers.json`)
 */
suspend fun LinuxDoRepository.fetchUserFollowListImpl(
    username: String,
    followers: Boolean = false
): List<FollowUserEntry> = withContext(Dispatchers.IO) {
    val targetUsername = username.ifBlank { UserApiKeyAuthManager.currentUser?.username.orEmpty() }
    if (targetUsername.isBlank() || targetUsername == "linuxdo_user") throw ApiReadException(ApiFailureKind.Authentication)
    val myUsername = UserApiKeyAuthManager.currentUser?.username?.takeIf {
        it.isNotBlank() && it != "linuxdo_user"
    }
    val res = callDiscourse(
        "fetch_user_follow_list",
        buildJsonObject {
            put("username", targetUsername)
            put("followers", followers)
            if (UserApiKeyAuthManager.isAuthorized() && myUsername != null) {
                put("myUsername", myUsername)
                put("includeMutual", true)
            } else {
                put("includeMutual", false)
            }
        }
    )
    val root = res.getOrElse { throw discourseFailureToApiReadException(it) } as? JsonObject
        ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
    val arr = root["users"] as? JsonArray ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
    arr.mapNotNull { elem ->
        val obj = elem as? JsonObject ?: return@mapNotNull null
        val uname = obj["username"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            ?: return@mapNotNull null
        val tpl = obj["avatarTemplate"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val avatarUrl = if (tpl.isNotBlank()) LinuxDoSiteRules.resolveStaticAvatarUrl(tpl, 120) else ""
        val animRaw = obj["animatedAvatar"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() }
        val animatedAvatar = animRaw?.let { LinuxDoSiteRules.resolveAnimatedAvatarUrl(it) }
        cacheUserVisualMeta(
            username = uname,
            avatarTemplate = tpl,
            animatedAvatar = animatedAvatar,
            primaryGroupName = obj["primaryGroupName"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull,
            flair = FlairInfo(
                name = obj["flairName"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull,
                url = obj["flairUrl"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull,
                bgColorHex = obj["flairBgColor"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull,
                fgColorHex = obj["flairColor"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull,
                groupId = obj["flairGroupId"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull
            )
        )
        FollowUserEntry(
            id = obj["id"]?.jsonPrimitive?.intOrNull ?: 0,
            username = uname,
            displayName = obj["displayName"]?.jsonPrimitive?.contentOrNull?.ifBlank { uname } ?: uname,
            avatarUrl = avatarUrl,
            animatedAvatar = animatedAvatar,
            title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            trustLevel = obj["trustLevel"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull,
            isFollowing = obj["isFollowing"]?.jsonPrimitive?.booleanOrNull == true
        )
    }
}

/**
 * 获取关注用户的最新动态（经统一 Rust `fetch_user_follow_feed`）
 */
suspend fun LinuxDoRepository.fetchUserFollowFeedImpl(username: String, page: Int = 0): List<UserActivityItem> = withContext(Dispatchers.IO) {
    val targetUsername = username.ifBlank { UserApiKeyAuthManager.currentUser?.username.orEmpty() }
    if (targetUsername.isBlank() || targetUsername == "linuxdo_user") throw ApiReadException(ApiFailureKind.Authentication)
    val cleanPage = page.coerceAtLeast(0)
    val cursorPrefix = "${targetUsername.trim().lowercase()}:"
    val cursor = if (cleanPage == 0) {
        userFollowFeedActivityCursors.keys.removeIf { it.startsWith(cursorPrefix) }
        null
    } else {
        val saved = userFollowFeedActivityCursors["$cursorPrefix$cleanPage"]
        if (saved == "__EXHAUSTED__") return@withContext emptyList()
        saved?.takeIf { it.isNotBlank() }
    }
    val res = callDiscourse(
        "fetch_user_follow_feed",
        buildJsonObject {
            put("username", targetUsername)
            put("page", cleanPage)
            put("limit", 30)
            if (cursor != null) put("createdBefore", cursor)
            if (cleanPage > 0 && cursor == null) put("skipPrimaryPostsEndpoint", true)
        }
    )
    val root = res.getOrElse { err ->
        val f = err as? LindoDiscourseClient.DiscourseCallFailure
        if (f != null && (f.isChallenge || f.status in setOf(401, 403, 429) || f.status in 500..599)) {
            throw discourseFailureToApiReadException(err)
        }
        return@withContext emptyList()
    } as? JsonObject ?: return@withContext emptyList()
    val hasMore = root["hasMore"]?.jsonPrimitive?.booleanOrNull == true
    val nextCursor = root["nextCursor"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull
    val nextKey = "$cursorPrefix${cleanPage + 1}"
    if (hasMore && !nextCursor.isNullOrBlank()) {
        userFollowFeedActivityCursors[nextKey] = nextCursor
    } else if (cleanPage == 0 || cursor != null) {
        userFollowFeedActivityCursors[nextKey] = "__EXHAUSTED__"
    }
    (root["items"] as? JsonArray).orEmpty().mapNotNull { elem ->
        val obj = elem as? JsonObject ?: return@mapNotNull null
        val tid = obj["topicId"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 } ?: return@mapNotNull null
        val pnum = obj["postNumber"]?.jsonPrimitive?.intOrNull ?: 1
        val rawTitle = obj["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: LinDoCommonCopy.TOPIC_NUMBER_FALLBACK.format(tid)
        val actorName = obj["username"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val catId = obj["categoryId"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull ?: 4
        val (catName, _) = resolveCategoryMeta(catId)
        val rawCreated = obj["createdAt"]?.jsonPrimitive?.contentOrNull.orEmpty()
        UserActivityItem(
            id = obj["id"]?.jsonPrimitive?.intOrNull ?: tid,
            topicId = tid,
            postNumber = pnum,
            title = if (actorName.isNotBlank()) "[$actorName] $rawTitle" else rawTitle,
            excerpt = obj["excerpt"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            actionType = if (pnum <= 1) DiscourseUserActionKind.NEW_TOPIC.code else DiscourseUserActionKind.REPLY.code,
            createdAtText = formatRelativeTime(rawCreated).ifBlank { rawCreated.take(10) },
            categoryName = catName
        )
    }
}

/**
 * 获取关于社区及管理团队信息（经统一 Rust `fetch_community_about`）
 */
suspend fun LinuxDoRepository.fetchCommunityAboutInfoImpl(): CommunityAboutData? = withContext(Dispatchers.IO) {
    val res = callDiscourse("fetch_community_about")
    val data = res.getOrElse { throw discourseFailureToApiReadException(it) } as? JsonObject
        ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
    fun mapStaff(arr: JsonArray?): List<FollowUserEntry> = arr.orEmpty().mapNotNull { elem ->
        val u = elem as? JsonObject ?: return@mapNotNull null
        val uid = u["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
        val uname = u["username"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val tpl = u["avatarTemplate"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val animRaw = u["animatedAvatar"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        cacheUserVisualMeta(
            username = uname,
            avatarTemplate = tpl,
            animatedAvatar = animRaw,
            primaryGroupName = u["primaryGroupName"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull,
            flair = FlairInfo(
                name = u["flairName"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull,
                url = u["flairUrl"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull,
                bgColorHex = u["flairBgColor"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull,
                fgColorHex = u["flairColor"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull,
                groupId = u["flairGroupId"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull
            )
        )
        FollowUserEntry(
            id = uid,
            username = uname,
            displayName = u["displayName"]?.jsonPrimitive?.contentOrNull?.ifBlank { uname } ?: uname,
            avatarUrl = if (tpl.isNotBlank()) LinuxDoSiteRules.resolveStaticAvatarUrl(tpl, 120) else "",
            animatedAvatar = animRaw?.let { if (it.startsWith("http")) it else "https://linux.do$it" },
            title = u["title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            trustLevel = u["trustLevel"]?.jsonPrimitive?.intOrNull ?: 4
        )
    }
    CommunityAboutData(
        title = data["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: LinDoCommonCopy.LINUX_DO.text,
        description = data["description"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: LinDoCommonCopy.SLOGAN_FULL.text,
        topicCount = data["topicCount"]?.jsonPrimitive?.intOrNull ?: 0,
        postCount = data["postCount"]?.jsonPrimitive?.intOrNull ?: 0,
        userCount = data["userCount"]?.jsonPrimitive?.intOrNull ?: 0,
        activeUsers7Days = data["activeUsers7Days"]?.jsonPrimitive?.intOrNull ?: 0,
        activeUsers30Days = data["activeUsers30Days"]?.jsonPrimitive?.intOrNull ?: 0,
        likeCount = data["likeCount"]?.jsonPrimitive?.intOrNull ?: 0,
        admins = mapStaff(data["admins"] as? JsonArray),
        moderators = mapStaff(data["moderators"] as? JsonArray)
    )
}

/**
 * 按话题 ID 与楼层号拉取单楼完整内容 (`/posts/by_number/{topicId}/{postNumber}.json`)，用于跨帖/摘要引用行内展开
 */
suspend fun LinuxDoRepository.fetchPostByNumberImpl(topicId: Int, postNumber: Int, background: Boolean = false): PostItemModel? = withContext(Dispatchers.IO) {
    if (topicId <= 0 || postNumber <= 0) return@withContext null
    singlePostByFloorCache["$topicId:$postNumber"]?.let { return@withContext it }
    val root = callDiscourse(
        "fetch_post_by_number",
        buildJsonObject {
            put("topicId", topicId)
            put("postNumber", postNumber)
            put("background", background)
        }
    ).getOrNull() as? JsonObject ?: return@withContext null
    val postObj = root["post"] as? JsonObject ?: return@withContext null
    mapDiscoursePostItem(postObj, fallbackIdx = 0, topicId = topicId)?.also { parsed ->
        putBounded(singlePostByFloorCache, "$topicId:${parsed.postNumber}", parsed, maxEntries = 500)
    }
}

/**
 * `LD-023` 平铺线性流向上原地展开父楼补查（优先读每话题单楼缓存，未命中时经统一 Rust `fetch_post_by_number`
 * 含 `fallbackPostId` 回退，429/挑战静默返回 `null`）。
 */
suspend fun LinuxDoRepository.fetchSinglePostByNumberImpl(
    topicId: Int,
    postNumber: Int,
    streamIds: List<Int> = emptyList()
): PostItemModel? = withContext(Dispatchers.IO) {
    if (topicId <= 0 || postNumber <= 0) return@withContext null
    singlePostByFloorCache["$topicId:$postNumber"]?.let { return@withContext it }
    val streamCandidateId = streamIds.getOrNull(postNumber - 1)?.takeIf { it > 0 }
    val root = callDiscourse(
        "fetch_post_by_number",
        buildJsonObject {
            put("topicId", topicId)
            put("postNumber", postNumber)
            put("background", true)
            if (streamCandidateId != null) put("fallbackPostId", streamCandidateId)
        }
    ).getOrNull() as? JsonObject ?: return@withContext null
    val postObj = root["post"] as? JsonObject ?: return@withContext null
    mapDiscoursePostItem(postObj, fallbackIdx = 0, topicId = topicId)?.also { parsed ->
        putBounded(singlePostByFloorCache, "$topicId:${parsed.postNumber}", parsed, maxEntries = 500)
    }
}

// 严格串行化 /posts/{postId}/replies.json 补拉（同时最多 1 条在途），
// 防止点开话题时多楼层自动展开内联回复同时齐射多条请求触发 Cloudflare HTTP 429 突发挑战。
internal val postRepliesFetchSemaphore = Semaphore(permits = 1)

/**
 * 拉取指定楼层的远端完整子回复树（经统一 Rust `fetch_post_replies`）
 */
suspend fun LinuxDoRepository.fetchPostRepliesImpl(
    postId: Int,
    topicId: Int = 0,
    background: Boolean = false
): List<PostItemModel> = withContext(Dispatchers.IO) {
    if (postId <= 0) return@withContext emptyList()
    postRepliesFetchSemaphore.withPermit {
        val result = callDiscourse(
            "fetch_post_replies",
            buildJsonObject {
                put("postId", postId)
                put("background", background)
            }
        )
        if (result.isFailure) throw discourseFailureToApiReadException(result.exceptionOrNull(), isBackground = background)
        val root = result.getOrNull() as? JsonObject ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        val arr = root["replies"] as? JsonArray ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
        arr.mapIndexedNotNull { idx, elem ->
            val obj = elem as? JsonObject ?: return@mapIndexedNotNull null
            val resolvedTopicId = obj["topicId"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 } ?: topicId
            mapDiscoursePostItem(obj, fallbackIdx = idx, topicId = resolvedTopicId)
        }
    }
}

/**
 * 解析 `/p/{postId}` 短链到 `(topicId, postNumber)`，让短链也在 App 内原生打开
 */
suspend fun LinuxDoRepository.fetchPostLocationByIdImpl(postId: Int): Pair<Int, Int>? = withContext(Dispatchers.IO) {
    if (postId <= 0) return@withContext null
    val obj = callDiscourse(
        "fetch_post_location_by_id",
        buildJsonObject { put("postId", postId) }
    ).getOrNull() as? JsonObject ?: return@withContext null
    val tid = obj["topicId"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 } ?: return@withContext null
    val pnum = obj["postNumber"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 } ?: 1
    tid to pnum
}

/**
 * 获取楼层编辑历史（经统一 Rust `fetch_post_revisions`）
 */
suspend fun LinuxDoRepository.fetchPostRevisionsImpl(postId: Int, revision: Int? = null): PostRevisionDetail? = withContext(Dispatchers.IO) {
    if (postId <= 0) return@withContext null
    val obj = callDiscourse(
        "fetch_post_revisions",
        buildJsonObject {
            put("postId", postId)
            if (revision != null && revision > 0) put("revision", revision)
        }
    ).getOrNull() as? JsonObject ?: return@withContext null
    val curRev = obj["currentRevision"]?.jsonPrimitive?.intOrNull ?: (revision ?: 2)
    PostRevisionDetail(
        postId = postId,
        currentRevision = curRev,
        previousRevision = obj["previousRevision"]?.jsonPrimitive?.intOrNull,
        nextRevision = obj["nextRevision"]?.jsonPrimitive?.intOrNull,
        versionCount = obj["versionCount"]?.jsonPrimitive?.intOrNull ?: curRev,
        username = obj["username"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        displayName = obj["displayName"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
        avatarTemplate = obj["avatarTemplate"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        createdAtText = formatRelativeTime(obj["createdAt"]?.jsonPrimitive?.contentOrNull),
        editReason = obj["editReason"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
        bodyChangesHtml = obj["bodyChangesHtml"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
        titleChangesHtml = obj["titleChangesHtml"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
    )
}

/**
 * 查询某楼层的表情表态成员明细（经统一 Rust `fetch_reaction_users`）
 */
suspend fun LinuxDoRepository.fetchReactionUsersImpl(postId: Int, reactionId: String? = null): List<ReactionUserGroup> = withContext(Dispatchers.IO) {
    if (postId <= 0) return@withContext emptyList()
    val root = callDiscourse(
        "fetch_reaction_users",
        buildJsonObject {
            put("postId", postId)
            reactionId?.trim()?.takeIf { it.isNotEmpty() }?.let { put("reactionId", it) }
        }
    ).getOrNull() as? JsonObject ?: return@withContext emptyList()
    val arr = root["groups"] as? JsonArray ?: return@withContext emptyList()
    arr.mapNotNull { elem ->
        val g = elem as? JsonObject ?: return@mapNotNull null
        val gid = g["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val users = (g["users"] as? JsonArray)?.mapNotNull { uElem ->
            val u = uElem as? JsonObject ?: return@mapNotNull null
            val uname = u["username"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            ReactionUserEntry(
                username = uname,
                displayName = u["name"]?.jsonPrimitive?.contentOrNull,
                avatarTemplate = u["avatarTemplate"]?.jsonPrimitive?.contentOrNull.orEmpty()
            )
        }.orEmpty()
        ReactionUserGroup(
            id = gid,
            count = g["count"]?.jsonPrimitive?.intOrNull ?: users.size,
            users = users
        )
    }
}

/**
 * 查询公开投票选项的投票成员列表（经统一 Rust `fetch_poll_voters`）
 */
suspend fun LinuxDoRepository.fetchPollVotersImpl(
    postId: Int,
    pollName: String,
    optionId: String,
    page: Int = 1
): List<PollVoterEntry> = withContext(Dispatchers.IO) {
    if (postId <= 0 || pollName.isBlank() || optionId.isBlank()) return@withContext emptyList()
    val root = callDiscourse(
        "fetch_poll_voters",
        buildJsonObject {
            put("postId", postId)
            put("pollName", pollName.trim())
            put("optionId", optionId.trim())
            put("page", page.coerceAtLeast(1))
        }
    ).getOrNull() as? JsonObject ?: return@withContext emptyList()
    val arr = root["voters"] as? JsonArray ?: return@withContext emptyList()
    arr.mapNotNull { elem ->
        val u = elem as? JsonObject ?: return@mapNotNull null
        val uname = u["username"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        PollVoterEntry(
            username = uname,
            displayName = u["name"]?.jsonPrimitive?.contentOrNull,
            avatarTemplate = u["avatarTemplate"]?.jsonPrimitive?.contentOrNull.orEmpty()
        )
    }
}

/**
 * 创建或复用 1:1 聊天频道（经统一 Rust `open_direct_chat_channel`）
 */
internal suspend fun LinuxDoRepository.openOrCreateDirectChatChannelImpl(targetUsername: String): ChatChannel = withContext(Dispatchers.IO) {
    val clean = targetUsername.trim().removePrefix("@").removePrefix("＠").trim()
    if (clean.isEmpty()) throw ApiMutationException(platformCopy("目标用户名无效", "Tên người dùng đích không hợp lệ"))
    val selfUser = UserApiKeyAuthManager.currentUser
    if (selfUser != null && selfUser.username.equals(clean, ignoreCase = true)) {
        throw ApiMutationException(platformCopy("不能向自己发起一对一聊天", "Không thể tự trò chuyện riêng với chính mình"))
    }
    val res = callDiscourse(
        "open_direct_chat_channel",
        buildJsonObject {
            put("targetUsername", clean)
            selfUser?.username?.takeIf { it.isNotBlank() }?.let { put("selfUsername", it) }
        }
    )
    val root = res.getOrElse { err ->
        val f = err as? LindoDiscourseClient.DiscourseCallFailure
        if (f != null && f.isUnauthenticated) onAuthenticationInvalidated?.invoke()
        throw ApiMutationException(f?.messageZh?.ifBlank { platformCopy("无法向该用户发起聊天", "Không thể bắt đầu trò chuyện với người dùng này") } ?: (err.message ?: platformCopy("无法向该用户发起聊天", "Không thể bắt đầu trò chuyện với người dùng này")))
    } as? JsonObject ?: throw ApiMutationException(platformCopy("无法创建或打开聊天会话", "Không thể tạo hoặc mở cuộc trò chuyện"))
    val channelObj = root["channel"] as? JsonObject ?: throw ApiMutationException(platformCopy("无法创建或打开聊天会话", "Không thể tạo hoặc mở cuộc trò chuyện"))
    val id = root["id"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 }
        ?: throw ApiMutationException(platformCopy("无法获取聊天频道编号", "Không lấy được mã kênh trò chuyện"))
    val currentUserId = selfUser?.userId ?: 0
    val syntheticRoot = buildJsonObject {
        put("direct_message_channels", buildJsonArray { add(channelObj) })
        put(
            "tracking",
            buildJsonObject {
                put(
                    "channel_tracking",
                    buildJsonObject {
                        put(id.toString(), buildJsonObject { put("unread_count", 0) })
                    }
                )
            }
        )
    }
    parseDirectChatSnapshot(syntheticRoot, currentUserId)?.channels?.firstOrNull()
        ?: ChatChannel(
            id = id,
            title = clean,
            direct = true,
            unread = 0,
            peer = clean
        )
}

/**
 * 创建或更新带备注与提醒时间的楼层/话题书签 (`POST /bookmarks.json` / `PUT /bookmarks/{id}.json`)
 */
suspend fun LinuxDoRepository.saveBookmarkWithReminderImpl(
    postId: Int,
    name: String? = null,
    reminderAtIso: String? = null,
    existingBookmarkId: Int? = null,
    bookmarkableType: String = "Post",
    topicIdForCache: Int? = null
): Int? = withContext(Dispatchers.IO) {
    if (postId <= 0) return@withContext null
    val isUpdate = existingBookmarkId != null && existingBookmarkId > 0
    val resolvedType = if (bookmarkableType.equals("Topic", ignoreCase = true)) "Topic" else "Post"
    val res = callDiscourse(
        "save_bookmark",
        buildJsonObject {
            put("bookmarkableId", postId)
            put("bookmarkableType", resolvedType)
            if (isUpdate && existingBookmarkId != null) put("existingBookmarkId", existingBookmarkId)
            put("name", name?.trim().orEmpty())
            reminderAtIso?.trim()?.let { put("reminderAt", it) }
            put("autoDeletePreference", 0)
            put("includeEmptyName", isUpdate)
        }
    )
    res.fold(
        onSuccess = { el ->
            val obj = el as? JsonObject
            val savedId = obj?.get("id")?.jsonPrimitive?.intOrNull?.takeIf { it > 0 } ?: existingBookmarkId
            if (savedId != null && savedId > 0 && topicIdForCache != null && topicIdForCache > 0) {
                topicBookmarkIdCache[topicIdForCache] = savedId
            }
            savedId
        },
        onFailure = { err ->
            val f = err as? LindoDiscourseClient.DiscourseCallFailure
            if (f != null && !f.isChallenge) {
                recordBooleanMutationError(f.messageZh)
            }
            null
        }
    )
}

suspend fun LinuxDoRepository.deleteBookmarkByIdImpl(bookmarkId: Int): Boolean = withContext(Dispatchers.IO) {
    if (bookmarkId <= 0) return@withContext false
    deleteBookmark(bookmarkId)
}

/**
 * 邀请成员加入当前私信会话（经统一 Rust `invite_pm_user` 状态机）
 */
suspend fun LinuxDoRepository.inviteUserToPmImpl(topicId: Int, username: String): Boolean = withContext(Dispatchers.IO) {
    val clean = username.trim().removePrefix("@")
    if (topicId <= 0 || clean.isEmpty()) return@withContext false
    val res = callDiscourse(
        "invite_pm_user",
        buildJsonObject {
            put("topicId", topicId)
            put("username", clean)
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

/**
 * 从私信会话移除参与者（经统一 Rust `remove_pm_user` 状态机）
 */
suspend fun LinuxDoRepository.removeUserFromPmImpl(topicId: Int, username: String): Boolean = withContext(Dispatchers.IO) {
    val clean = username.trim().removePrefix("@")
    if (topicId <= 0 || clean.isEmpty()) return@withContext false
    val res = callDiscourse(
        "remove_pm_user",
        buildJsonObject {
            put("topicId", topicId)
            put("username", clean)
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

internal fun LinuxDoRepository.completeQrLoginImpl(otp: String) {
    val key = QrLoginManager.takeRevokeKey(otp) ?: return
    launchDetachedDraftOp { revokeUserApiKeySilently(key) }
}

/**
 * 用完即焚撤销临时 User API Key（`POST /user-api-key/revoke.json`，由 `is_revoke_self_request?` 豁免作用域）。
 */
suspend fun LinuxDoRepository.revokeUserApiKeySilentlyImpl(apiKey: String): Boolean = withContext(Dispatchers.IO) {
    val clean = apiKey.trim()
    if (clean.isEmpty()) return@withContext false
    val res = try {
        executeHttp(
            url = "https://linux.do/user-api-key/revoke.json",
            method = "POST",
            formParams = emptyMap(),
            extraHeaders = mapOf(
                "User-Api-Key" to clean,
                "Discourse-Background" to "true"
            ),
            preserveFailure = true
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: ApiMutationException) {
        return@withContext false
    }
    val ok = res != null && res.first in 200..299 && !looksLikeCloudflareChallenge(res.second)
    if (ok) {
        LinDoDiagnosticLogger.info(DiagnosticCategory.AUTH, "QrLogin", "Temporary QR API key self-revoked")
    } else {
        LinDoDiagnosticLogger.warn(
            DiagnosticCategory.AUTH,
            "QrLogin",
            "Temporary QR API key revoke did not complete (HTTP ${res?.first ?: 0})"
        )
    }
    ok
}

/**
 * 已登录设备生成跨设备一次性扫码登录凭证 (`POST /user-api-key.json`)。
 */
suspend fun LinuxDoRepository.createCrossDeviceQrLoginUriImpl(): Result<Pair<String, QrLoginPayload>> = withContext(Dispatchers.IO) {
    try {
        if (!UserApiKeyAuthManager.isAuthorized()) {
            return@withContext Result.failure(IllegalStateException(platformCopy("当前未登录，请先登录账号后再生成登录二维码", "Bạn chưa đăng nhập, hãy đăng nhập trước khi tạo mã QR đăng nhập")))
        }
        val kpg = java.security.KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val kp = kpg.generateKeyPair()
        val publicPem = buildString {
            appendLine("-----BEGIN PUBLIC KEY-----")
            appendLine(Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(kp.public.encoded))
            append("-----END PUBLIC KEY-----")
        }
        val nonce = UUID.randomUUID().toString().replace("-", "")
        val qrClientId = UserApiKeyAuthManager.getOrCreateQrClientId()
        val res = executeHttp(
            url = "https://linux.do/user-api-key.json",
            method = "POST",
            formParams = mapOf(
                "application_name" to QrLoginManager.QR_APPLICATION_NAME,
                "client_id" to qrClientId,
                "scopes" to "one_time_password",
                "public_key" to publicPem,
                "nonce" to nonce,
                "auth_redirect" to "discourse://auth_redirect"
            ),
            preserveFailure = true
        )
        val root = readApiObject(res)
        val redirectUrl = root["redirect_url"]?.jsonPrimitive?.contentOrNull?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return@withContext Result.failure(IllegalStateException(platformCopy("服务端未返回授权结果，请先确认登录状态", "Máy chủ không trả về kết quả ủy quyền, hãy kiểm tra trạng thái đăng nhập")))
        val redirectUri = java.net.URI(redirectUrl)
        val queryParams = redirectUri.rawQuery.orEmpty().split('&').mapNotNull { entry ->
            val eq = entry.indexOf('=')
            if (eq <= 0) null
            else {
                val k = java.net.URLDecoder.decode(entry.substring(0, eq), "UTF-8")
                val v = java.net.URLDecoder.decode(entry.substring(eq + 1), "UTF-8")
                k to v
            }
        }.toMap()
        val rawPayload = queryParams["payload"]?.takeIf { it.isNotBlank() }
            ?: return@withContext Result.failure(IllegalStateException(platformCopy("授权响应缺少加密载荷", "Phản hồi ủy quyền thiếu dữ liệu mã hóa")))
        val rawOtp = (queryParams["oneTimePassword"] ?: queryParams["one_time_password"])?.takeIf { it.isNotBlank() }
        val payloadJson = UserApiKeyAuthManager.decryptRsaBase64(rawPayload, kp.private)
            ?: return@withContext Result.failure(IllegalStateException(platformCopy("授权载荷解密失败", "Giải mã dữ liệu ủy quyền thất bại")))
        val payloadObj = json.parseToJsonElement(payloadJson).jsonObject
        val returnedNonce = payloadObj["nonce"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (!java.security.MessageDigest.isEqual(returnedNonce.toByteArray(), nonce.toByteArray())) {
            return@withContext Result.failure(IllegalStateException(platformCopy("授权校验随机数不匹配", "Số ngẫu nhiên xác minh ủy quyền không khớp")))
        }
        val apiKey = payloadObj["key"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            ?: return@withContext Result.failure(IllegalStateException(platformCopy("授权响应缺少 API Key", "Phản hồi ủy quyền thiếu API Key")))
        val otp = if (rawOtp != null) {
            UserApiKeyAuthManager.decryptRsaBase64(rawOtp, kp.private)?.trim()?.takeIf { it.isNotEmpty() }
        } else {
            payloadObj["one_time_password"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        } ?: return@withContext Result.failure(IllegalStateException(platformCopy("一次性登录令牌解密失败", "Giải mã mã đăng nhập một lần thất bại")))
        val username = UserApiKeyAuthManager.currentUser?.username
            ?.takeIf { it.isNotBlank() && it != "linuxdo_user" }
            .orEmpty()
        val expiresAtMs = System.currentTimeMillis() + 5 * 60_000L
        val uri = QrLoginManager.encodePayload(
            apiKey = apiKey,
            otp = otp,
            username = username,
            expiresAtEpochMs = expiresAtMs
        )
        val payload = QrLoginPayload(
            version = QrLoginManager.CURRENT_VERSION,
            apiKey = apiKey,
            otp = otp,
            username = username,
            expiresAtEpochMs = expiresAtMs
        )
        LinDoDiagnosticLogger.info(
            DiagnosticCategory.AUTH,
            "QrLogin",
            "Generated cross-device QR login payload (account=${LinDoDiagnosticLogger.accountTag(username)})"
        )
        Result.success(uri to payload)
    } catch (ce: CancellationException) {
        throw ce
    } catch (e: ApiReadException) {
        val msg = when {
            e.kind == ApiFailureKind.Verification || e.isChallenge429 -> platformCopy("需要先完成站点安全确认后才能生成登录二维码", "Cần hoàn tất xác minh bảo mật của trang trước khi tạo mã QR đăng nhập")
            e.kind == ApiFailureKind.Authentication -> platformCopy("登录状态已失效，请重新登录后再试", "Trạng thái đăng nhập đã hết hạn, vui lòng đăng nhập lại rồi thử lại")
            e.kind == ApiFailureKind.RateLimited -> platformCopy("操作过于频繁，请稍后再试", "Thao tác quá thường xuyên, hãy thử lại sau")
            else -> platformCopy("生成二维码失败，请检查网络连接", "Tạo mã QR thất bại, hãy kiểm tra kết nối mạng")
        }
        Result.failure(ApiReadException(e.kind, cause = e, customMessage = msg, isChallenge429 = e.isChallenge429))
    } catch (t: Throwable) {
        Result.failure(IllegalStateException(t.message ?: platformCopy("生成二维码失败，请重试", "Tạo mã QR thất bại, vui lòng thử lại"), t))
    }
}

