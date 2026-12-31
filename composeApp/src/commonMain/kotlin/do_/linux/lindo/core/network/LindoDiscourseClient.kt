package do_.linux.lindo.core.network
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.core.NativeLindoCoreBridge
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Unified Android thin client for `crates/lindo-core/src/discourse/` (`LindoDiscourseClient`).
 *
 * Mirrors Desktop `LindoDiscourseClient.ts`, HarmonyOS `LindoDiscourseClient.ets`, and future
 * iOS `LindoDiscourseClient.swift` 1:1. Supports both:
 * 1. Native async execution inside Rust `BridgeEngine` (`LindoHttpTransport`) when `LindoWebViewHost`
 *    is active (`invokeAsync("discourse_call", ...)`).
 * 2. Pure zero-handle Sans-IO stepping (`ug_discourse_step`) over any host HTTP executor for pure
 *    parser ops and host-driven tests.
 */
object LindoDiscourseClient {
    const val SCOPE: String = "android"
    private const val MAX_SANS_IO_STEPS: Int = 32
    private val jsonCodec = Json { ignoreUnknownKeys = true }

    data class DiscourseHttpSpec(
        val method: String,
        val url: String,
        val form: Map<String, String>?,
        val jsonBody: String?,
        val headers: Map<String, String>,
        val isBackground: Boolean,
        val isWrite: Boolean,
        val preserveFailure: Boolean,
        val operationTag: String,
        val formEntries: List<Pair<String, String>> = normalizeFormEntries(form)
    )

    data class DiscourseHttpReply(
        val status: Int,
        val body: String,
        val isChallenge: Boolean = false,
        val isChallenge429: Boolean = false,
        val isUnauthenticated: Boolean = false,
        val localCooldown: Boolean = false,
        val rateLimitedMs: Long? = null,
        val preSendAbort: Boolean = false,
        val targetDispatched: Boolean? = null
    )

    data class DiscourseCallFailure(
        val code: String,
        val messageZh: String,
        val status: Int,
        val retryable: Boolean,
        val isChallenge: Boolean,
        val isUnauthenticated: Boolean,
        val rateLimitedMs: Long? = null,
        val rawError: String? = null,
        val isChallenge429: Boolean = false,
        val localCooldown: Boolean = false
    ) : Exception(messageZh)

    /**
     * Execute a pure (zero-HTTP) Discourse op synchronously via `ug_discourse_step`.
     */
    fun callPure(op: String, params: JsonObject = JsonObject(emptyMap())): Result<JsonElement> {
        if (!NativeLindoCoreBridge.loaded) {
            return Result.failure(
                DiscourseCallFailure(
                    code = "native_unavailable",
                    messageZh = platformCopy("原生核心库未加载，请重启应用后重试", "Thư viện lõi gốc chưa được tải, vui lòng khởi động lại ứng dụng và thử lại."),
                    status = 0,
                    retryable = false,
                    isChallenge = false,
                    isUnauthenticated = false
                )
            )
        }
        val res = NativeLindoCoreBridge.callSyncObject(
            "ug_discourse_step",
            buildJsonObject {
                put("scope", SCOPE)
                put("op", op)
                put("params", params)
            }
        )
        return when (res["action"]?.jsonPrimitive?.contentOrNull) {
            "done" -> Result.success(res["data"] ?: JsonNull)
            "error" -> Result.failure(parseError(res["error"] as? JsonObject))
            else -> Result.failure(
                DiscourseCallFailure(
                    code = "unexpected_step",
                    messageZh = platformCopy("业务接口需要网络执行通道 ($op)", "Giao diện doanh nghiệp yêu cầu kênh thực thi mạng ($op)"),
                    status = 0,
                    retryable = false,
                    isChallenge = false,
                    isUnauthenticated = false
                )
            )
        }
    }

    fun isReadOnlyOp(op: String, params: JsonObject = JsonObject(emptyMap())): Boolean {
        if (!op.startsWith("fetch_") && !op.startsWith("search_")) return false
        if (op == "fetch_upload_short_urls") return false
        if (op == "fetch_topic_ai_summary" &&
            params["allowGenerate"]?.jsonPrimitive?.booleanOrNull != false
        ) {
            return false
        }
        return true
    }

    /**
     * Execute any Discourse operation natively through Rust `BridgeEngine` (`LindoHttpTransport`)
     * when the unified async core + `LindoWebViewHost` is active, otherwise run the identical
     * stateless Sans-IO step loop over the supplied HTTP executor.
     */
    suspend fun call(
        op: String,
        params: JsonObject = JsonObject(emptyMap()),
        fallbackHttpExecutor: (suspend (DiscourseHttpSpec) -> DiscourseHttpReply)? = null
    ): Result<JsonElement> {
        if (!NativeLindoCoreBridge.loaded) {
            return Result.failure(
                DiscourseCallFailure(
                    code = "native_unavailable",
                    messageZh = platformCopy("原生核心库未加载，请重启应用后重试", "Thư viện lõi gốc chưa được tải, vui lòng khởi động lại ứng dụng và thử lại."),
                    status = 0,
                    retryable = false,
                    isChallenge = false,
                    isUnauthenticated = false
                )
            )
        }
        if (NativeLindoCoreBridge.isAsyncCoreStarted() &&
            NativeLindoCoreBridge.isWebViewHostRegistered()
        ) {
            val scopedParams = buildJsonObject {
                put("scope", SCOPE)
                params.forEach { (k, v) -> put(k, v) }
            }
            val isImplicitBackgroundOp =
                op == "record_template_use" ||
                    op == "send_topic_timings" ||
                    (op == "save_cloud_draft" && params["background"]?.jsonPrimitive?.booleanOrNull != false) ||
                    (op == "fetch_cloud_draft_by_key" && params["background"]?.jsonPrimitive?.booleanOrNull != false)
            val rawRes = NativeLindoCoreBridge.invokeAsync(
                "discourse_call",
                buildJsonObject {
                    put("op", op)
                    put("params", scopedParams)
                },
                isBackground = params["background"]?.jsonPrimitive?.booleanOrNull == true || isImplicitBackgroundOp,
                isRead = isReadOnlyOp(op, params)
            )
            return rawRes.fold(
                onSuccess = { Result.success(it) },
                onFailure = { err ->
                    val failure = (err as? DiscourseCallFailure) ?: parseErrorText(err.message)
                    Result.failure(failure)
                }
            )
        }

        var stepState: JsonElement? = null
        var lastReply: DiscourseHttpReply? = null
        var lastBatchReplies: List<DiscourseHttpReply>? = null
        repeat(MAX_SANS_IO_STEPS) {
            val out = NativeLindoCoreBridge.callSyncObject(
                "ug_discourse_step",
                buildJsonObject {
                    put("scope", SCOPE)
                    put("op", op)
                    put("params", params)
                    if (stepState != null) put("stepState", stepState!!)
                    lastReply?.let { reply ->
                        put("httpResponse", buildJsonObject {
                            put("status", reply.status)
                            put("body", reply.body)
                            put("isChallenge", reply.isChallenge)
                            if (reply.isChallenge429) put("isChallenge429", true)
                            put("isUnauthenticated", reply.isUnauthenticated)
                            put("localCooldown", reply.localCooldown)
                            reply.rateLimitedMs?.let { put("rateLimitedMs", it) }
                            if (reply.preSendAbort) put("preSendAbort", true)
                            reply.targetDispatched?.let { put("targetDispatched", it) }
                        })
                    }
                    lastBatchReplies?.let { batch ->
                        put("httpResponses", buildJsonArray {
                            batch.forEach { reply ->
                                add(buildJsonObject {
                                    put("status", reply.status)
                                    put("body", reply.body)
                                    put("isChallenge", reply.isChallenge)
                                    if (reply.isChallenge429) put("isChallenge429", true)
                                    put("isUnauthenticated", reply.isUnauthenticated)
                                    put("localCooldown", reply.localCooldown)
                                    reply.rateLimitedMs?.let { put("rateLimitedMs", it) }
                                    if (reply.preSendAbort) put("preSendAbort", true)
                                    reply.targetDispatched?.let { put("targetDispatched", it) }
                                })
                            }
                        })
                    }
                }
            )
            when (out["action"]?.jsonPrimitive?.contentOrNull) {
                "done" -> return Result.success(out["data"] ?: JsonNull)
                "error" -> return Result.failure(parseError(out["error"] as? JsonObject))
                "http" -> {
                    val exec = fallbackHttpExecutor
                        ?: return Result.failure(
                            DiscourseCallFailure(
                                code = "transport_unavailable",
                                messageZh = platformCopy("网络传输通道尚未就绪", "Kênh truyền mạng vẫn chưa sẵn sàng"),
                                status = 0,
                                retryable = true,
                                isChallenge = false,
                                isUnauthenticated = false
                            )
                        )
                    val reqObj = out["request"]?.jsonObject ?: return Result.failure(
                        DiscourseCallFailure("invalid_request", platformCopy("请求参数构造异常", "Yêu cầu ngoại lệ xây dựng tham số"), 0, false, false, false)
                    )
                    stepState = out["nextState"]
                    lastBatchReplies = null
                    lastReply = exec(parseRequestSpec(reqObj))
                }
                "httpBatch" -> {
                    val exec = fallbackHttpExecutor
                        ?: return Result.failure(
                            DiscourseCallFailure(
                                code = "transport_unavailable",
                                messageZh = platformCopy("网络传输通道尚未就绪", "Kênh truyền mạng vẫn chưa sẵn sàng"),
                                status = 0,
                                retryable = true,
                                isChallenge = false,
                                isUnauthenticated = false
                            )
                        )
                    val reqArr = (out["requests"] as? JsonArray).orEmpty()
                    val specs = reqArr.mapNotNull { (it as? JsonObject)?.let(::parseRequestSpec) }
                    stepState = out["nextState"]
                    lastReply = null
                    lastBatchReplies = coroutineScope {
                        specs.map { spec -> async { exec(spec) } }.awaitAll()
                    }
                }
                else -> return Result.failure(
                    DiscourseCallFailure("protocol_error", platformCopy("原生核心返回了未知状态", "Lõi gốc trả về trạng thái không xác định"), 0, false, false, false)
                )
            }
        }
        return Result.failure(
            DiscourseCallFailure("step_limit", platformCopy("请求步骤超过上限 ($op)", "Số bước yêu cầu đã vượt quá giới hạn ($op)"), 0, false, false, false)
        )
    }

    fun clearCache(all: Boolean = false) {
        if (!NativeLindoCoreBridge.loaded) return
        NativeLindoCoreBridge.callSync(
            "ug_discourse_cache_clear",
            buildJsonObject {
                put("scope", SCOPE)
                put("all", all)
            }
        )
    }

    // ---- Wave 1 Pure Helpers delegated 100% to Rust ----
    fun translateNotificationMessage(raw: String?): String =
        (callPure("translate_notification_message", buildJsonObject {
            put("raw", raw.orEmpty())
        }).getOrNull() as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull.orEmpty()

    fun formatNotificationGroupSummary(notificationType: Int, groupName: String, count: Int): String =
        (callPure("format_notification_group_summary", buildJsonObject {
            put("notificationType", notificationType)
            put("groupName", groupName)
            put("count", count)
        }).getOrNull() as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull.orEmpty()

    fun normalizeNotificationsLoadMoreUrl(raw: String?): String? =
        (callPure("normalize_notifications_load_more", buildJsonObject {
            put("url", raw.orEmpty())
        }).getOrNull() as? JsonObject)?.get("url")?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull

    fun normalizeShortUploadKey(raw: String): String? =
        (callPure("normalize_short_upload_key", buildJsonObject {
            put("url", raw)
        }).getOrNull() as? JsonObject)?.get("key")?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull

    fun classifyBoostSubmitFailure(rawError: String?): Pair<Boolean, String> {
        val obj = callPure("classify_boost_error", buildJsonObject {
            put("rawError", rawError.orEmpty())
        }).getOrNull() as? JsonObject
        val isLimit = obj?.get("isLimitOrDuplicate")?.jsonPrimitive?.booleanOrNull == true
        val msg = obj?.get("messageZh")?.jsonPrimitive?.contentOrNull ?: platformCopy("发送短评失败，请稍后重试", "Không gửi được đánh giá ngắn, vui lòng thử lại sau.")
        return isLimit to msg
    }

    // ---- Wave 2–4 Pure Helpers delegated 100% to Rust ----
    fun buildCustomRangeQuery(
        afterDate: String,
        beforeDate: String,
        orderBy: String = "likes",
        categorySlug: String? = null,
        tag: String? = null
    ): Result<String> {
        val res = callPure("build_custom_range_query", buildJsonObject {
            put("afterDate", afterDate)
            put("beforeDate", beforeDate)
            put("orderBy", orderBy)
            categorySlug?.let { put("categorySlug", it) }
            tag?.let { put("tag", it) }
        })
        return res.mapCatching { el ->
            (el as? JsonObject)?.get("query")?.jsonPrimitive?.contentOrNull
                ?: throw IllegalArgumentException("Invalid custom range query")
        }
    }

    fun resolveTopicReplyCost(
        apiReplyCost: Int?,
        tags: List<String>,
        opPostCookedHtml: String?
    ): Int {
        val obj = callPure("resolve_topic_reply_cost", buildJsonObject {
            apiReplyCost?.let { put("apiReplyCost", it) }
            put("tags", buildJsonArray { tags.forEach { add(JsonPrimitive(it)) } })
            opPostCookedHtml?.let { put("opPostCookedHtml", it) }
        }).getOrNull() as? JsonObject
        return obj?.get("replyCost")?.jsonPrimitive?.intOrNull ?: 0
    }

    fun extractNewTailIds(
        loadedPostIds: List<Int>,
        candidatePostIds: List<Int>,
        batchLimit: Int = 20
    ): List<Int> {
        val obj = callPure("extract_new_tail_ids", buildJsonObject {
            put("loadedPostIds", buildJsonArray { loadedPostIds.forEach { add(JsonPrimitive(it)) } })
            put("candidatePostIds", buildJsonArray { candidatePostIds.forEach { add(JsonPrimitive(it)) } })
            put("batchLimit", batchLimit)
        }).getOrNull() as? JsonObject
        return (obj?.get("newIds") as? JsonArray)?.mapNotNull { it.jsonPrimitive.intOrNull }.orEmpty()
    }

    fun localizeSmallActionCode(actionCode: String): String =
        (callPure("localize_small_action_code", buildJsonObject {
            put("actionCode", actionCode)
        }).getOrNull() as? JsonObject)?.get("label")?.jsonPrimitive?.contentOrNull ?: platformCopy("系统状态变更", "Thay đổi trạng thái hệ thống")

    fun normalizePmRecipients(rawRecipients: String): String =
        (callPure("normalize_pm_recipients", buildJsonObject {
            put("recipients", rawRecipients)
        }).getOrNull() as? JsonObject)?.get("recipients")?.jsonPrimitive?.contentOrNull.orEmpty()

    fun extractInlineUserSearchTerm(rawQuery: String): String? =
        (callPure("extract_inline_user_term", buildJsonObject {
            put("query", rawQuery)
        }).getOrNull() as? JsonObject)?.get("term")?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull

    internal fun normalizeFormEntries(form: Map<String, String>?): List<Pair<String, String>> {
        if (form.isNullOrEmpty()) return emptyList()
        val arrayBases = setOf(
            "tags",
            "options",
            "post_ids",
            "short_urls",
            "target_usernames",
            "upload_ids",
            "uploads",
            "usernames"
        )
        return form.entries.map { (k, v) ->
            val bracketIdx = k.indexOf('[')
            if (bracketIdx > 0 && k.endsWith(']')) {
                val base = k.substring(0, bracketIdx)
                val idx = k.substring(bracketIdx + 1, k.length - 1).toIntOrNull()
                if (base in arrayBases && idx != null) {
                    return@map Triple("$base[]", idx, v)
                }
            }
            Triple(k, 0, v)
        }.sortedWith(compareBy<Triple<String, Int, String>>({ it.first }, { it.second }))
            .map { it.first to it.third }
    }

    private fun parseRequestSpec(obj: JsonObject): DiscourseHttpSpec {
        val formMap = (obj["form"] as? JsonObject)?.entries?.associate { (k, v) ->
            k to (v.jsonPrimitive.contentOrNull.orEmpty())
        }
        val headersMap = (obj["headers"] as? JsonObject)?.entries?.associate { (k, v) ->
            k to (v.jsonPrimitive.contentOrNull.orEmpty())
        }.orEmpty()
        return DiscourseHttpSpec(
            method = obj["method"]?.jsonPrimitive?.contentOrNull ?: "GET",
            url = obj["url"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            form = formMap,
            jsonBody = obj["jsonBody"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull,
            headers = headersMap,
            isBackground = obj["isBackground"]?.jsonPrimitive?.booleanOrNull == true,
            isWrite = obj["isWrite"]?.jsonPrimitive?.booleanOrNull == true,
            preserveFailure = obj["preserveFailure"]?.jsonPrimitive?.booleanOrNull ?: true,
            operationTag = obj["operationTag"]?.jsonPrimitive?.contentOrNull.orEmpty()
        )
    }

    internal fun parseErrorText(raw: String?): DiscourseCallFailure {
        val text = raw?.trim().orEmpty()
        if (text.startsWith("{")) {
            val parsedObj = runCatching {
                jsonCodec.parseToJsonElement(text) as? JsonObject
            }.getOrNull()
            if (parsedObj != null) {
                return parseError(parsedObj)
            }
        }
        val isChallenge = text.contains(platformCopy("站点验证", "Xác minh trang web")) || text.contains(platformCopy("安全验证", "Xác minh bảo mật"))
        val isUnauth = text.contains(platformCopy("登录", "Đăng nhập")) && text.contains(platformCopy("失效", "không hợp lệ"))
        return DiscourseCallFailure(
            code = if (isChallenge) "challenge" else if (isUnauth) "unauthenticated" else "error",
            messageZh = text.ifBlank { platformCopy("请求失败，请稍后重试", "Yêu cầu không thành công, vui lòng thử lại sau") },
            status = 0,
            retryable = isChallenge,
            isChallenge = isChallenge,
            isUnauthenticated = isUnauth,
            rawError = text.takeIf { it.isNotEmpty() }
        )
    }

    private fun parseError(obj: JsonObject?): DiscourseCallFailure = DiscourseCallFailure(
        code = obj?.get("code")?.jsonPrimitive?.contentOrNull ?: "unknown",
        messageZh = obj?.get("messageZh")?.jsonPrimitive?.contentOrNull ?: platformCopy("请求失败，请稍后重试", "Yêu cầu không thành công, vui lòng thử lại sau"),
        status = obj?.get("status")?.jsonPrimitive?.intOrNull ?: 0,
        retryable = obj?.get("retryable")?.jsonPrimitive?.booleanOrNull == true,
        isChallenge = obj?.get("isChallenge")?.jsonPrimitive?.booleanOrNull == true,
        isUnauthenticated = obj?.get("isUnauthenticated")?.jsonPrimitive?.booleanOrNull == true,
        rateLimitedMs = obj?.get("rateLimitedMs")?.takeUnless { it is JsonNull }?.jsonPrimitive?.longOrNull,
        rawError = obj?.get("rawError")?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull,
        isChallenge429 = obj?.get("isChallenge429")?.jsonPrimitive?.booleanOrNull == true,
        localCooldown = obj?.get("localCooldown")?.jsonPrimitive?.booleanOrNull == true
    )
}
