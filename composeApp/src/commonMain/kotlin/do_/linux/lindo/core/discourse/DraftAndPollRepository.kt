// @contract
// Owned state:    none (LinuxDoRepository extension functions; state/locks remain on LinuxDoRepository)
// Inputs/Events:  fetchCloudDrafts, deleteCloudDraft, toggleFollowUser, voteInPoll, votePoll, removePollVote, acceptPostSolution, flagPost, searchMentionCandidates, uploadMediaToLinuxDo, fetchTopicAiSummary
// Forbidden:      changing lock/mutex acquisition order or introducing shadow state
// Log tag:        [discourse.drafts_polls]
// Targeted test:  scripts/fast-verify.sh --compose-only

package do_.linux.lindo.core.discourse
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.core.cf.*
import do_.linux.lindo.core.network.*
import do_.linux.lindo.core.policy.*
import do_.linux.lindo.core.session.*
import do_.linux.lindo.core.network.LinuxDoRepository.PollVoteSnapshot
import do_.linux.lindo.core.copy.CloudDraftKind
import do_.linux.lindo.core.copy.LinDoNetworkCopy
import do_.linux.lindo.core.site.LinuxDoSiteRules
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import java.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*


/**
 * 拉取云端草稿箱列表 (`GET /drafts.json`)
 */
suspend fun LinuxDoRepository.fetchCloudDraftsImpl(): List<CloudDraftItem> = withContext(Dispatchers.IO) {
    val res = callDiscourse("fetch_cloud_drafts")
    val root = res.getOrElse { throw discourseFailureToApiReadException(it) } as? JsonObject
        ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
    val arr = root["drafts"] as? JsonArray ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
    arr.mapNotNull { (it as? JsonObject)?.let(::mapDiscourseCloudDraft) }
}

/**
 * 删除指定云端草稿 (`DELETE /drafts/{draft_key}.json`)
 */
suspend fun LinuxDoRepository.deleteCloudDraftImpl(
    draftKey: String,
    sequence: Int,
    background: Boolean = false,
    preserveNewerVersion: Boolean = false
): Boolean = withContext(Dispatchers.IO) {
    val res = callDiscourse(
        "delete_cloud_draft",
        buildJsonObject {
            put("draftKey", draftKey)
            put("sequence", sequence)
            put("background", background)
            put("preserveNewerVersion", preserveNewerVersion)
        }
    )
    val obj = res.getOrElse { err ->
        val f = err as? LindoDiscourseClient.DiscourseCallFailure
        if (f != null && (f.isChallenge || f.isUnauthenticated || f.status == 0)) {
            throw discourseFailureToApiReadException(f, isBackground = background)
        }
        throw ApiMutationException(f?.messageZh?.ifBlank { platformCopy("删除云端草稿失败", "Không xóa được bản nháp trên đám mây") } ?: (err.message ?: platformCopy("删除云端草稿失败", "Không xóa được bản nháp trên đám mây")))
    } as? JsonObject ?: return@withContext false
    obj["deleted"]?.jsonPrimitive?.booleanOrNull == true
}

/**
 * 关注 / 取消关注指定社区用户 (`PUT /follow/{username}.json` / `DELETE /follow/{username}.json`)
 */
suspend fun LinuxDoRepository.toggleFollowUserImpl(username: String, follow: Boolean = true): Boolean = withContext(Dispatchers.IO) {
    if (username.isBlank()) return@withContext false
    val res = callDiscourse(
        "toggle_follow_user",
        buildJsonObject {
            put("username", username)
            put("follow", follow)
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

suspend fun LinuxDoRepository.voteInPollImpl(postId: Int, pollName: String, options: List<String>): Boolean = withContext(Dispatchers.IO) {
    val res = callDiscourse(
        "vote_in_poll",
        buildJsonObject {
            put("postId", postId)
            put("pollName", pollName)
            put("options", buildJsonArray { options.forEach { add(it) } })
        }
    )
    if (res.isFailure) {
        val f = res.exceptionOrNull() as? LindoDiscourseClient.DiscourseCallFailure
        if (f != null) {
            if (f.isUnauthenticated || f.status == 401) {
                onAuthenticationInvalidated?.invoke()
                throw ApiReadException(ApiFailureKind.Authentication, f)
            }
            if (f.status == 429) {
                f.rateLimitedMs?.takeIf { it > 0L }?.let { noteRateLimitHit(it) }
                throw ApiReadException(ApiFailureKind.RateLimited, f)
            }
            if (f.isChallenge) throw ApiReadException(ApiFailureKind.Verification, f)
            recordBooleanMutationError(f.messageZh)
        }
        return@withContext false
    }
    val root = res.getOrNull() as? JsonObject ?: return@withContext false
    val pollObj = root["poll"] as? JsonObject
    val hasVote = root["hasVoteField"]?.jsonPrimitive?.booleanOrNull == true
    val ok = pollObj != null && hasVote
    if (ok) {
        val confirmedIds = (root["vote"] as? JsonArray)
            ?.mapNotNull { it.jsonPrimitive.contentOrNull?.takeIf(String::isNotBlank) }
            ?.toSet()
            .orEmpty()
            .ifEmpty { options.toSet() }
        val votesByOption = (pollObj!!["options"] as? JsonArray)?.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val count = obj["votes"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            id to count
        }?.toMap().orEmpty()
        val votersCount = pollObj["voters"]?.jsonPrimitive?.intOrNull
        val isClosed = pollObj["status"]?.jsonPrimitive?.contentOrNull.equals("closed", ignoreCase = true)
        putBounded(
            pollVoteSnapshots,
            "$postId:$pollName",
            PollVoteSnapshot(
                selectedIds = confirmedIds,
                optionVotes = votesByOption,
                voters = votersCount,
                hasVoted = true,
                closed = isClosed
            )
        )
        recordBooleanMutationError(null)
    }
    ok
}

suspend fun LinuxDoRepository.votePollImpl(postId: Int, pollName: String, options: List<String>): PollVoteSnapshot? {
    val ok = voteInPoll(postId = postId, pollName = pollName, options = options)
    return if (ok) getPollVoteSnapshot(postId, pollName) else null
}

/**
 * 撤回帖内投票（经统一 Rust `remove_poll_vote` 状态机）
 */
suspend fun LinuxDoRepository.removePollVoteImpl(postId: Int, pollName: String): PollVoteSnapshot? = withContext(Dispatchers.IO) {
    val res = callDiscourse(
        "remove_poll_vote",
        buildJsonObject {
            put("postId", postId)
            put("pollName", pollName)
        }
    )
    if (res.isFailure) {
        val f = res.exceptionOrNull() as? LindoDiscourseClient.DiscourseCallFailure
        if (f != null) {
            if (f.isUnauthenticated || f.status == 401) {
                onAuthenticationInvalidated?.invoke()
                throw ApiReadException(ApiFailureKind.Authentication, f)
            }
            if (f.status == 429) {
                f.rateLimitedMs?.takeIf { it > 0L }?.let { noteRateLimitHit(it) }
                throw ApiReadException(ApiFailureKind.RateLimited, f)
            }
            if (f.isChallenge) throw ApiReadException(ApiFailureKind.Verification, f)
            recordBooleanMutationError(f.messageZh)
        }
        return@withContext null
    }
    val pollObj = (res.getOrNull() as? JsonObject)?.get("poll") as? JsonObject
    val votesByOption = (pollObj?.get("options") as? JsonArray)?.mapNotNull { item ->
        val obj = item as? JsonObject ?: return@mapNotNull null
        val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        val count = obj["votes"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
        id to count
    }?.toMap().orEmpty()
    val votersCount = pollObj?.get("voters")?.jsonPrimitive?.intOrNull
    val isClosed = pollObj?.get("status")?.jsonPrimitive?.contentOrNull.equals("closed", ignoreCase = true)
    val snapshot = PollVoteSnapshot(
        selectedIds = emptySet(),
        optionVotes = votesByOption,
        voters = votersCount,
        hasVoted = false,
        closed = isClosed
    )
    putBounded(pollVoteSnapshots, "$postId:$pollName", snapshot)
    recordBooleanMutationError(null)
    snapshot
}

/**
 * 采纳指定楼层为最佳解答 (`POST /solution/accept.json`)
 */
suspend fun LinuxDoRepository.acceptPostSolutionImpl(postId: Int): Boolean = withContext(Dispatchers.IO) {
    val res = callDiscourse("accept_solution", buildJsonObject { put("postId", postId) })
    res.fold(
        onSuccess = {
            recordBooleanMutationError(null)
            true
        },
        onFailure = { recordDiscourseBooleanFailure(it) }
    )
}

/**
 * 取消采纳最佳解答 (`POST /solution/unaccept.json`)
 */
suspend fun LinuxDoRepository.unacceptPostSolutionImpl(postId: Int): Boolean = withContext(Dispatchers.IO) {
    val res = callDiscourse("unaccept_solution", buildJsonObject { put("postId", postId) })
    res.fold(
        onSuccess = {
            recordBooleanMutationError(null)
            true
        },
        onFailure = { recordDiscourseBooleanFailure(it) }
    )
}

/**
 * 举报违规楼层 (`POST /post_actions.json`)
 * `flagTypeId`: 3=偏离主题(Off-Topic), 4=不当内容(Inappropriate), 8=垃圾广告(Spam)
 */
suspend fun LinuxDoRepository.flagPostImpl(postId: Int, flagTypeId: Int = 4, message: String = ""): Boolean = withContext(Dispatchers.IO) {
    val res = callDiscourse(
        "flag_post",
        buildJsonObject {
            put("postId", postId)
            put("flagTypeId", flagTypeId)
            if (message.isNotBlank()) put("message", message.trim())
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
 * 编辑器 `@用户 / @群组` 实时搜索自动补全（经统一 Rust `search_mention_users`）
 */
suspend fun LinuxDoRepository.searchMentionCandidatesImpl(term: String): List<MentionCandidate> = withContext(Dispatchers.IO) {
    val cleanTerm = term.trim().removePrefix("@").removePrefix("＠")
    val res = callDiscourse(
        "search_mention_users",
        buildJsonObject {
            put("term", cleanTerm)
            put("limit", 8)
            put("background", true)
        }
    )
    val root = res.getOrElse { throw discourseFailureToApiReadException(it, isBackground = true) } as? JsonObject
        ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
    val results = mutableListOf<MentionCandidate>()
    (root["users"] as? JsonArray).orEmpty().forEach { elem ->
        val obj = elem as? JsonObject ?: return@forEach
        val username = obj["username"]?.jsonPrimitive?.contentOrNull ?: return@forEach
        val name = obj["name"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull.orEmpty()
        val rawTpl = obj["avatarTemplate"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (rawTpl.isNotBlank()) {
            cacheUserAvatar(username, rawTpl)
        }
        val avatarUrl = if (rawTpl.isNotBlank()) LinuxDoSiteRules.resolveStaticAvatarUrl(rawTpl, 120) else ""
        results.add(
            MentionCandidate(
                handle = username,
                displayName = name.ifBlank { username },
                avatarUrl = avatarUrl,
                isGroup = false
            )
        )
    }
    (root["groups"] as? JsonArray).orEmpty().forEach { elem ->
        val obj = elem as? JsonObject ?: return@forEach
        val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@forEach
        val fullName = obj["fullName"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull.orEmpty()
        results.add(
            MentionCandidate(
                handle = name,
                displayName = fullName.ifBlank { LinDoNetworkCopy.GROUP_MENTION_DISPLAY.format(name) },
                avatarUrl = "",
                isGroup = true
            )
        )
    }
    results
}

/**
 * 编辑器自动保存云端草稿 (`POST /drafts.json`)
 * 对齐 Discourse `DRAFT-001~009`：
 * - 新建话题：`draftKey = "new_topic"`
 * - 话题回复：`draftKey = "topic_$topicId"`
 * 返回更新后的 `draft_sequence`
 */
/**
 * 按 `draft_key` 查询单条云端草稿与权威 `draft_sequence` (`GET /drafts/{draftKey}.json`)
 */
suspend fun LinuxDoRepository.fetchCloudDraftByKeyImpl(draftKey: String): RemoteDraftLookup = withContext(Dispatchers.IO) {
    val res = callDiscourse(
        "fetch_cloud_draft_by_key",
        buildJsonObject {
            put("draftKey", draftKey)
            put("background", true)
        }
    )
    val root = res.getOrElse { throw discourseFailureToApiReadException(it, isBackground = true) } as? JsonObject
        ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
    val sequence = root["sequence"]?.jsonPrimitive?.intOrNull
        ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
    val parsedDraft = (root["draft"] as? JsonObject)?.let(::mapDiscourseCloudDraft)
    RemoteDraftLookup(sequence = sequence, draft = parsedDraft)
}

suspend fun LinuxDoRepository.fetchDraftSequenceImpl(draftKey: String): Int =
    fetchCloudDraftByKey(draftKey).sequence

suspend fun LinuxDoRepository.saveCloudDraftImpl(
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
): Int? = withContext(Dispatchers.IO) {
    val res = callDiscourse(
        "save_cloud_draft",
        buildJsonObject {
            put("draftKey", draftKey)
            put("sequence", sequence)
            put("replyRaw", replyRaw)
            put("action", action)
            put("background", true)
            if (title.isNotBlank()) put("title", title)
            categoryId?.let { put("categoryId", it) }
            put("tags", buildJsonArray { tags.forEach { add(JsonPrimitive(it)) } })
            topicId?.let { put("topicId", it) }
            postId?.let { put("postId", it) }
            replyToPostNumber?.let { put("replyToPostNumber", it) }
            if (recipients.isNotBlank()) put("recipients", recipients)
        }
    )
    val root = res.getOrElse { err ->
        val f = err as? LindoDiscourseClient.DiscourseCallFailure
        if (f != null && (f.isChallenge || f.isUnauthenticated || f.code == "invalid_payload" || f.status == 0)) {
            throw discourseFailureToApiReadException(f, isBackground = true)
        }
        throw ApiMutationException(f?.messageZh?.ifBlank { platformCopy("保存云端草稿失败", "Không lưu được bản nháp trên đám mây") } ?: (err.message ?: platformCopy("保存云端草稿失败", "Không lưu được bản nháp trên đám mây")))
    } as? JsonObject ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
    root["draftSequence"]?.jsonPrimitive?.intOrNull ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
}

/**
 * 编辑器原生上传图片与附件 (`POST /uploads.json`)
 * 对齐 Discourse `MEDIA-001~014`：
 * - 自动生成标准 Discourse 图片 Markdown `![filename|WxH](short_url)` 或附件 `[filename|attachment](short_url) (size)`
 */
suspend fun LinuxDoRepository.uploadMediaToLinuxDoImpl(
    fileName: String,
    mimeType: String,
    bytes: ByteArray,
    uploadType: String = "composer"
): UploadedMediaResult? = withContext(Dispatchers.IO + ActiveUploadTypeContext(uploadType)) {
    if (bytes.isEmpty()) return@withContext null
    requireConfirmedWriteSession()
    val binaryUploadExecutor = PlatformMediaPicker.webViewBinaryUploadExecutor
    val webUploadExecutor = PlatformMediaPicker.webViewUploadExecutor
    val obj: JsonObject = when {
        binaryUploadExecutor != null -> {
            val uploadRes = binaryUploadExecutor(fileName, mimeType, bytes)
            requireMutationObject(uploadRes)
        }
        webUploadExecutor != null -> {
            val b64 = Base64.getEncoder().encodeToString(bytes)
            val uploadRes = webUploadExecutor(fileName, mimeType, b64)
            requireMutationObject(uploadRes)
        }
        else -> {
            if (UserApiKeyAuthManager.requireBrowserTransportOnly) {
                throw ApiReadException(ApiFailureKind.Connection)
            }
            val fallbackRes: Pair<Int, String>? = try {
                val csrfBody = executeHttp("https://linux.do/session/csrf.json", method = "GET")?.second.orEmpty()
                val csrf = if (csrfBody.trimStart().startsWith("{")) {
                    runCatching { json.parseToJsonElement(csrfBody).jsonObject["csrf"]?.jsonPrimitive?.contentOrNull }.getOrNull()
                } else null
                val cookieHeader = CookieSentinel.buildCookieHeader(targetHost = "linux.do")
                val resp = uploadHttpClient.submitFormWithBinaryData(
                    url = "https://linux.do/uploads.json",
                    formData = formData {
                        append("upload_type", uploadType)
                        append("type", uploadType)
                        append("synchronous", "true")
                        append(
                            "files[]",
                            bytes,
                            Headers.build {
                                append(HttpHeaders.ContentType, mimeType)
                                append(HttpHeaders.ContentDisposition, "filename=\"${fileName.replace("\"", "")}\"")
                            }
                        )
                    }
                ) {
                    header("Accept", "application/json")
                    header("X-Requested-With", "XMLHttpRequest")
                    UserApiKeyAuthManager.customUserAgent?.takeIf { it.isNotBlank() }?.let { header("User-Agent", it) }
                    if (!UserApiKeyAuthManager.hasValidWebSessionCookie()) {
                        UserApiKeyAuthManager.getApiKey()?.takeIf { it.isNotBlank() }?.let {
                            header("User-Api-Key", it)
                            header("User-Api-Client-Id", UserApiKeyAuthManager.getClientId())
                        }
                    }
                    if (!csrf.isNullOrBlank()) header("X-CSRF-Token", csrf)
                    if (cookieHeader.isNotEmpty()) header("Cookie", cookieHeader)
                }
                resp.headers.getAll("Set-Cookie")?.forEach { setCookie ->
                    ingestSetCookieHeader(setCookie, domain = "linux.do")
                }
                resp.status.value to resp.bodyAsText()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                null
            }
            requireMutationObject(fallbackRes)
        }
    }
    try {
        val shortUrl = obj["short_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val shortPath = obj["short_path"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val rawFullUrl = obj["url"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val resolvedFullUrl = when {
            rawFullUrl.isNotBlank() && !rawFullUrl.startsWith("upload://", ignoreCase = true) -> rawFullUrl
            shortPath.startsWith("/") -> shortPath
            shortUrl.startsWith("upload://", ignoreCase = true) ->
                "/uploads/short-url/${shortUrl.substring("upload://".length).trimStart('/')}"
            else -> rawFullUrl.ifBlank { shortUrl }
        }
        val targetUrl = shortUrl.ifBlank { resolvedFullUrl }
        if (targetUrl.isBlank()) return@withContext null
        val origName = obj["original_filename"]?.jsonPrimitive?.contentOrNull?.ifBlank { fileName } ?: fileName
        val safeName = origName
            .replace("\r", "")
            .replace("\n", " ")
            .replace("[", "(")
            .replace("]", ")")
            .replace("|", "-")
            .trim()
            .ifBlank { "upload" }
        val width = obj["width"]?.jsonPrimitive?.intOrNull ?: 0
        val height = obj["height"]?.jsonPrimitive?.intOrNull ?: 0
        val humanSize = obj["human_filesize"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val isImage = mimeType.startsWith("image/", ignoreCase = true) || (width > 0 && height > 0)
        val markdown = if (isImage) {
            if (width > 0 && height > 0) {
                "![${safeName}|${width}x${height}]($targetUrl)"
            } else {
                "![${safeName}]($targetUrl)"
            }
        } else {
            val sizeSuffix = if (humanSize.isNotBlank()) " ($humanSize)" else ""
            "[${safeName}|attachment]($targetUrl)$sizeSuffix"
        }
        UploadedMediaResult(
            originalFilename = origName,
            shortUrl = targetUrl,
            fullUrl = resolvedFullUrl.ifBlank { targetUrl },
            width = width,
            height = height,
            humanFilesize = humanSize,
            isImage = isImage,
            markdownSnippet = markdown,
            uploadId = (obj["id"] as? JsonPrimitive)?.longOrNull
        )
    } catch (_: Throwable) {
        null
    }
}

/**
 * 获取 Discourse AI 官方话题智能总结 (`GET /discourse-ai/summarization/t/{id}.json`)
 */
suspend fun LinuxDoRepository.fetchTopicAiSummaryImpl(topicId: Int): String? = withContext(Dispatchers.IO) {
    if (topicId <= 0) return@withContext null
    val obj = callDiscourse(
        "fetch_topic_ai_summary",
        buildJsonObject {
            put("topicId", topicId)
            put("allowGenerate", false)
        }
    ).getOrNull() as? JsonObject ?: return@withContext null
    obj["summary"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }
}


