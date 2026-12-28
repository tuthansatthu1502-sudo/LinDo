package do_.linux.lindo.core.network
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.core.session.*
import do_.linux.lindo.core.NativeLindoCoreBridge
import do_.linux.lindo.core.copy.LinDoNetworkCopy
import kotlinx.serialization.json.*
import java.io.IOException

class ApiMutationException(message: String) : IOException(message)

internal class DiagnosticSendException(val notice: String, cause: Throwable? = null) : IllegalStateException(notice, cause)

internal sealed interface PostSubmission<out T> {
    data class Published<T>(val value: T) : PostSubmission<T>
    data object PendingReview : PostSubmission<Nothing>
}

internal class PostSubmissionUnconfirmed : IOException(LinDoNetworkCopy.POST_SUBMISSION_UNCONFIRMED.text)

internal enum class DiscourseErrorType(val wireCode: String) {
    NOT_LOGGED_IN("not_logged_in"),
    INVALID_ACCESS("invalid_access"),
    OTHER("");

    companion object {
        fun fromRaw(raw: String?): DiscourseErrorType {
            val clean = raw?.trim()?.lowercase().orEmpty()
            return when (clean) {
                NOT_LOGGED_IN.wireCode -> NOT_LOGGED_IN
                INVALID_ACCESS.wireCode -> INVALID_ACCESS
                else -> OTHER
            }
        }
    }
}

internal var onAuthenticationInvalidated: (() -> Unit)? = {
    if (UserApiKeyAuthManager.isAuthorized()) {
        LinuxDoRepository.scheduleAuthVerificationIfNeeded()
    }
}

internal fun requireMutationSuccess(response: Pair<Int, String>?) {
    if (response != null && response.first in 200..299 && response.second.isBlank()) return
    requireMutationObject(response)
}

internal fun requireMutationObject(response: Pair<Int, String>?): JsonObject {
    val status = response?.first ?: 0
    val rawBody = response?.second
    val root = rawBody?.let { runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
    val rawErrorType = root?.get("error_type")?.jsonPrimitive?.contentOrNull?.lowercase().orEmpty()
    val errorType = DiscourseErrorType.fromRaw(rawErrorType)
    // HTTP 429 属于限流信号，绝不可误判为站点验证失效而拉起验证页或拉黑健康的 cf_clearance
    val isCfChallenge = status != 429 && errorType != DiscourseErrorType.NOT_LOGGED_IN && looksLikeCloudflareChallenge(rawBody)
    val isKeyOnlyJson403 = status == 403 &&
        !isCfChallenge &&
        !UserApiKeyAuthManager.hasValidWebSessionCookie() &&
        !UserApiKeyAuthManager.getApiKey().isNullOrBlank() &&
        (root?.containsKey("errors") == true || rawErrorType.isNotEmpty())
    if (!isCfChallenge &&
        (status == 401 || (status == 403 && errorType == DiscourseErrorType.NOT_LOGGED_IN) || isKeyOnlyJson403) &&
        UserApiKeyAuthManager.isAuthorized()
    ) {
        onAuthenticationInvalidated?.invoke()
    }
    val messages = when (val errors = root?.get("errors")) {
        is JsonArray -> errors.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf { s -> s.isNotBlank() } }
        is JsonPrimitive -> listOfNotNull(errors.contentOrNull?.takeIf { it.isNotBlank() })
        else -> emptyList()
    }.ifEmpty {
        listOfNotNull(
            (root?.get("error") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() },
            (root?.get("message") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        )
    }
    if (messages.isNotEmpty()) {
        throw ApiMutationException(org.jsoup.Jsoup.parse(messages.joinToString("；")).text().take(400))
    }
    if (status == 409) throw ApiMutationException(LinDoNetworkCopy.DRAFT_CONFLICT_409.text)
    if (status == 413) throw ApiMutationException(platformCopy("文件过大，超出社区上传大小限制（HTTP 413），请压缩或更换较小的文件", "Tệp quá lớn, vượt giới hạn tải lên của cộng đồng (HTTP 413). Hãy nén hoặc chọn tệp nhỏ hơn"))
    if (status == 415) throw ApiMutationException(platformCopy("不支持该文件格式（HTTP 415），请更换社区允许的图片或附件类型", "Không hỗ trợ định dạng tệp này (HTTP 415). Hãy dùng loại ảnh hoặc tệp đính kèm mà cộng đồng cho phép"))
    return readApiObject(response)
}

enum class ApiFailureKind { Connection, Authentication, PermissionDenied, Verification, RateLimited, Server, InvalidPayload }

internal const val CF_MITIGATED_CHALLENGE_PREFIX = "<!--lindo-cf-challenge-->"

internal fun tagWebViewChallengeBody(status: Int, body: String, cfMitigated: String): String {
    if (!cfMitigated.trim().equals("challenge", ignoreCase = true)) return body
    if (status != 403 && status != 429 && status !in 500..599) return body
    val text = body.trimStart()
    if (text.startsWith("{") || text.startsWith("[")) return body
    return CF_MITIGATED_CHALLENGE_PREFIX + body
}

internal fun looksLikeCloudflareChallenge(rawBody: String?): Boolean {
    if (rawBody.isNullOrBlank()) return false
    if (rawBody.startsWith(CF_MITIGATED_CHALLENGE_PREFIX)) return true
    val firstNonWs = rawBody.firstOrNull { !it.isWhitespace() } ?: return false
    if (firstNonWs == '{' || firstNonWs == '[') return false
    val sample = if (rawBody.length > 8192) rawBody.substring(0, 8192) else rawBody
    return NativeLindoCoreBridge.callSyncBool(
        "ug_looks_like_cf_challenge",
        buildJsonObject { put("rawBody", sample) }
    )
}

/**
 * HTTP statuses Cloudflare uses for interstitial challenge pages (managed / JS challenge = 403 / 503,
 * challenge-429). A body is only ever a challenge page when it arrives with one of these.
 */
internal val CLOUDFLARE_CHALLENGE_STATUSES: Set<Int> = setOf(403, 429, 503)

/**
 * Status-aware variant of [looksLikeCloudflareChallenge] (audit F2).
 *
 * A body tagged with [CF_MITIGATED_CHALLENGE_PREFIX] (the `cf-mitigated: challenge` header was seen, or a local
 * synthetic verify pause) is always a challenge. Otherwise the text heuristic only applies to 403/429/503: a 2xx
 * (or any other status) is never a challenge just because its body mentions `challenges.cloudflare.com`,
 * `cf-turnstile`, etc. — e.g. a `/raw/{topic}/{post}` markdown post quoting a Turnstile snippet. Treating such a
 * 2xx as a challenge used to falsify a healthy cf_clearance and force a needless Turnstile.
 */
internal fun looksLikeCloudflareChallengeResponse(status: Int, rawBody: String?): Boolean {
    if (rawBody.isNullOrBlank()) return false
    if (rawBody.startsWith(CF_MITIGATED_CHALLENGE_PREFIX)) return true
    if (status !in CLOUDFLARE_CHALLENGE_STATUSES) return false
    val firstNonWs = rawBody.firstOrNull { !it.isWhitespace() } ?: return false
    if (firstNonWs == '{' || firstNonWs == '[') return false
    val sample = if (rawBody.length > 8192) rawBody.substring(0, 8192) else rawBody
    return NativeLindoCoreBridge.callSyncBool(
        "ug_looks_like_cf_challenge_response",
        buildJsonObject {
            put("status", status)
            put("rawBody", sample)
        }
    )
}

class ApiReadException(
    val kind: ApiFailureKind,
    cause: Throwable? = null,
    val customMessage: String? = null,
    val isChallenge429: Boolean = false
) : IOException(
    customMessage?.takeIf { it.isNotBlank() } ?: when (kind) {
        ApiFailureKind.Connection -> LinDoNetworkCopy.CONNECTION_FAILED.text
        ApiFailureKind.Authentication -> if (UserApiKeyAuthManager.isAuthorized()) {
            LinDoNetworkCopy.AUTH_EXPIRED_RELOGIN_RETRY.text
        } else {
            LinDoNetworkCopy.GUEST_CONTENT_LOGIN_REQUIRED.text
        }
        ApiFailureKind.PermissionDenied -> if (UserApiKeyAuthManager.isAuthorized()) {
            LinDoNetworkCopy.PERMISSION_DENIED.text
        } else {
            LinDoNetworkCopy.GUEST_CONTENT_LOGIN_REQUIRED.text
        }
        ApiFailureKind.Verification -> LinDoNetworkCopy.SITE_VERIFICATION_REQUIRED.text
        ApiFailureKind.RateLimited -> LinDoNetworkCopy.RATE_LIMITED_RETRY.text
        ApiFailureKind.Server -> LinDoNetworkCopy.SERVER_UNAVAILABLE_RETRY.text
        ApiFailureKind.InvalidPayload -> LinDoNetworkCopy.INVALID_PAYLOAD_RETRY.text
    },
    cause
)

private fun normalizeGuestAuthMessage(serverMsg: String?): String? {
    if (UserApiKeyAuthManager.isAuthorized()) return serverMsg
    val trimmed = serverMsg?.trim().orEmpty()
    if (trimmed.isEmpty()) return LinDoNetworkCopy.GUEST_CONTENT_LOGIN_REQUIRED.text
    val parsedErrorType = DiscourseErrorType.fromRaw(trimmed)
    val isGenericDiscourseDenial = trimmed.contains(platformCopy("您无权查看", "Bạn không có quyền xem")) ||
        trimmed.contains(platformCopy("您需要登录", "Bạn cần đăng nhập")) ||
        trimmed.contains(platformCopy("需要登录", "Yêu cầu đăng nhập")) ||
        trimmed.contains("you need to be logged in", ignoreCase = true) ||
        trimmed.contains("not logged in", ignoreCase = true) ||
        parsedErrorType == DiscourseErrorType.NOT_LOGGED_IN ||
        parsedErrorType == DiscourseErrorType.INVALID_ACCESS
    return if (isGenericDiscourseDenial) LinDoNetworkCopy.GUEST_CONTENT_LOGIN_REQUIRED.text else trimmed
}

private fun normalizeAuthenticationMessage(serverMsg: String?): String? {
    if (!UserApiKeyAuthManager.isAuthorized()) return normalizeGuestAuthMessage(serverMsg)
    val trimmed = serverMsg?.trim().orEmpty()
    if (trimmed.isEmpty()) return LinDoNetworkCopy.AUTH_EXPIRED_RELOGIN_RETRY.text
    val parsedErrorType = DiscourseErrorType.fromRaw(trimmed)
    val isGenericLoginRequired = trimmed.contains(platformCopy("您需要登录", "Bạn cần đăng nhập")) ||
        trimmed.contains(platformCopy("需要登录", "Yêu cầu đăng nhập")) ||
        trimmed.contains("you need to be logged in", ignoreCase = true) ||
        trimmed.contains("not logged in", ignoreCase = true) ||
        parsedErrorType == DiscourseErrorType.NOT_LOGGED_IN
    return if (isGenericLoginRequired) LinDoNetworkCopy.AUTH_EXPIRED_RELOGIN_RETRY.text else trimmed
}

internal fun isLocalGatewayTransportFailure502(status: Int, rawBody: String?): Boolean {
    if (status != 502 || rawBody.isNullOrBlank()) return false
    return NativeLindoCoreBridge.callSyncBool(
        "ug_is_local_gateway_502",
        buildJsonObject {
            put("status", status)
            put("rawBody", rawBody)
        }
    )
}

internal fun requiresExternalStickyRotateForLocal502(status: Int, rawBody: String?): Boolean {
    if (status != 502 || rawBody.isNullOrBlank()) return false
    return NativeLindoCoreBridge.callSyncBool(
        "ug_requires_external_sticky_rotate_502",
        buildJsonObject {
            put("status", status)
            put("rawBody", rawBody)
        }
    )
}

internal fun checkedApiBody(response: Pair<Int, String>?, retryAfterHeader: String? = null): String {
    if (response == LinuxDoRepository.localSessionCheck) {
        throw ApiReadException(ApiFailureKind.Authentication, customMessage = platformCopy("登录状态待确认，请稍后重试", "Trạng thái đăng nhập đang được xác nhận, vui lòng thử lại sau"))
    }
    if (response == null || response.first == 0) throw ApiReadException(ApiFailureKind.Connection)
    val (status, rawBody) = response
    // The in-app gateway wraps local DNS/TLS/ECH transport failures in HTTP 502 before reaching the site.
    if (isLocalGatewayTransportFailure502(status, rawBody)) {
        throw ApiReadException(ApiFailureKind.Connection)
    }
    val body = rawBody.removePrefix(CF_MITIGATED_CHALLENGE_PREFIX)
    if (status !in 200..299) {
        val jsonErrRoot = body.trimStart().takeIf { it.startsWith("{") }
            ?.let { runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
        val rawErrorType = jsonErrRoot?.get("error_type")?.jsonPrimitive?.contentOrNull?.lowercase().orEmpty()
        val errorType = DiscourseErrorType.fromRaw(rawErrorType)
        val serverMsg = when (val errs = jsonErrRoot?.get("errors")) {
            is JsonArray -> errs.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            is JsonPrimitive -> listOfNotNull(errs.contentOrNull)
            else -> emptyList()
        }.joinToString("；").let { if (it.isNotBlank()) org.jsoup.Jsoup.parse(it).text().take(200) else null }

        val isCfChallenge = status != 429 && errorType != DiscourseErrorType.NOT_LOGGED_IN && looksLikeCloudflareChallenge(rawBody)
        val isKeyOnlyJson403 = status == 403 &&
            !isCfChallenge &&
            !UserApiKeyAuthManager.hasValidWebSessionCookie() &&
            !UserApiKeyAuthManager.getApiKey().isNullOrBlank() &&
            (jsonErrRoot?.containsKey("errors") == true || rawErrorType.isNotEmpty())
        if (!isCfChallenge &&
            (status == 401 || (status == 403 && errorType == DiscourseErrorType.NOT_LOGGED_IN) || isKeyOnlyJson403) &&
            UserApiKeyAuthManager.isAuthorized()
        ) {
            onAuthenticationInvalidated?.invoke()
        }

        if (isCfChallenge) {
            throw ApiReadException(ApiFailureKind.Verification)
        }

        throw when (status) {
            401 -> ApiReadException(ApiFailureKind.Authentication, customMessage = normalizeAuthenticationMessage(serverMsg))
            403 -> if (errorType == DiscourseErrorType.NOT_LOGGED_IN) {
                ApiReadException(ApiFailureKind.Authentication, customMessage = normalizeAuthenticationMessage(serverMsg))
            } else {
                ApiReadException(ApiFailureKind.PermissionDenied, customMessage = normalizeGuestAuthMessage(serverMsg))
            }
            429 -> {
                val hasActiveServerWait = retryAfterHeader == null && LinuxDoRepository.hasActiveServerRateLimitWait()
                val challenge429 = serverMsg == null && !hasActiveServerWait && (
                    (response === LinuxDoRepository.pausedChallengeRead && retryAfterHeader == null) ||
                        NetworkPolicyEngine.isNoRetryAfterChallenge429(
                            status = 429, rawBody = rawBody, retryAfterHeader = retryAfterHeader
                        )
                    )
                ApiReadException(
                    kind = ApiFailureKind.RateLimited,
                    customMessage = serverMsg ?: when {
                        challenge429 -> LinDoNetworkCopy.SITE_CHECK_READ_RETRY.text
                        looksLikeCloudflareChallenge(rawBody) -> LinDoNetworkCopy.SITE_CHECK_RATE_LIMITED.text
                        else -> null
                    },
                    isChallenge429 = challenge429
                )
            }
            else -> ApiReadException(ApiFailureKind.Server, customMessage = serverMsg)
        }
    }
    if (looksLikeCloudflareChallengeResponse(status, rawBody)) {
        throw ApiReadException(ApiFailureKind.Verification)
    }
    return body
}

internal fun readApiObject(response: Pair<Int, String>?, retryAfterHeader: String? = null): JsonObject {
    try {
        val body = checkedApiBody(response, retryAfterHeader)
        val root = Json.parseToJsonElement(body) as? JsonObject ?: run {
            if (looksLikeCloudflareChallenge(response?.second)) {
                throw ApiReadException(ApiFailureKind.Verification)
            }
            throw ApiReadException(ApiFailureKind.InvalidPayload)
        }
        if ((root["errors"] as? JsonArray)?.isNotEmpty() == true ||
            (root["errors"] as? JsonPrimitive)?.contentOrNull?.isNotBlank() == true ||
            root["error_type"]?.let { it !is JsonNull } == true) throw ApiReadException(ApiFailureKind.InvalidPayload)
        return root
    } catch (error: ApiReadException) {
        throw error
    } catch (error: Exception) {
        if (looksLikeCloudflareChallenge(response?.second)) {
            throw ApiReadException(ApiFailureKind.Verification, cause = error)
        }
        throw ApiReadException(ApiFailureKind.InvalidPayload, cause = error)
    }
}
internal fun JsonObject.requireArray(key: String): JsonArray = this[key] as? JsonArray
    ?: throw ApiReadException(ApiFailureKind.InvalidPayload)
