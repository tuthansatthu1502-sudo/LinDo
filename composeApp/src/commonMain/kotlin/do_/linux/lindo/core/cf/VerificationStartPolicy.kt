// @contract
// Owned state:    AndroidVerificationEnginePolicy (coordinates verify start/cooldown/challenge policy)
// Inputs/Events:  verification start arbitration & post-verify settle policy
// Forbidden:      duplicating Rust verify_routing state transitions
// Log tag:        [cf.verify_start]
// Targeted test:  scripts/fast-verify.sh --compose-only --ui-tests CoreDomainBddContractTest

package do_.linux.lindo.core.cf
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.core.network.*
import do_.linux.lindo.core.policy.*
import do_.linux.lindo.core.diagnostics.LinDoDiagnosticLogger
import kotlinx.serialization.json.*

internal object AndroidVerificationEnginePolicy {
    const val DEFAULT_FORUM_URL: String = "https://linux.do/"

    data class ClearanceHygieneReport(
        val rawValueCount: Int,
        val infoEntryCount: Int,
        val hasDuplicates: Boolean,
        val hasChallenged: Boolean,
        val shouldPurgeStale: Boolean,
        val diagnosticSummary: String,
        val expirySpecs: List<Pair<String, String>>
    )

    private fun resolveVerificationStartUrl(verifyPageUrl: String?): String {
        val raw = verifyPageUrl?.trim().orEmpty().substringBefore('#')
        if (raw.isEmpty()) return DEFAULT_FORUM_URL
        val parsed = runCatching { java.net.URI(raw) }.getOrNull() ?: return DEFAULT_FORUM_URL
        if (!parsed.scheme.equals("https", ignoreCase = true)) return DEFAULT_FORUM_URL
        if (!parsed.host.equals("linux.do", ignoreCase = true)) return DEFAULT_FORUM_URL
        if (parsed.port != -1 && parsed.port != 443) return DEFAULT_FORUM_URL
        val path = parsed.rawPath.orEmpty().trimEnd('/')
        if (path.equals("/challenge", ignoreCase = true)) return DEFAULT_FORUM_URL
        return raw
    }

    private val canonicalTopicVerifyPath = Regex("""^/t/topic/(\d+)(?:/.*)?$""", RegexOption.IGNORE_CASE)

    /**
     * Resolves an explicit `#lindo-verify` target URL (such as `https://linux.do/t/topic/3065931#lindo-verify`)
     * into a specific non-root `https://linux.do/...` page URL, or `null` when it maps to the generic forum root.
     */
    fun resolveExplicitVerifyPageUrl(verifyUrl: String?): String? {
        val resolved = resolveVerificationStartUrl(verifyUrl)
        if (resolved == DEFAULT_FORUM_URL) return null
        val parsed = runCatching { java.net.URI(resolved) }.getOrNull() ?: return resolved
        val topicId = canonicalTopicVerifyPath.matchEntire(parsed.rawPath.orEmpty())?.groupValues?.get(1)
        return if (topicId != null) "https://linux.do/t/$topicId" else resolved
    }

    // The header and CookieInfo overlap. Count duplicate entries even if the values are equal,
    // and retain values visible only via CookieInfo (e.g. partitioned cookies).
    internal class ClearanceEntries(rawCookieHeader: String?, rawCookieInfos: List<String>) {
        private fun value(pair: String): String? {
            if (pair.substringBefore('=').trim() != "cf_clearance") return null
            return pair.substringAfter('=', "").trim().takeIf { it.isNotEmpty() }
        }

        val headerValues = rawCookieHeader.orEmpty().split(';').mapNotNull(::value)
        val infos = rawCookieInfos.filter { it.substringBefore(';').substringBefore('=').trim() == "cf_clearance" }
        val values = headerValues.toMutableSet().apply {
            infos.mapNotNullTo(this) { value(it.substringBefore(';')) }
        }
        val count = maxOf(headerValues.size, infos.size, values.size)
    }

    fun clearanceValues(rawCookieHeader: String?, rawCookieInfos: List<String>): Set<String> =
        ClearanceEntries(rawCookieHeader, rawCookieInfos).values

    fun shouldAllowModalNavigation(
        isForMainFrame: Boolean,
        scheme: String?,
        fullUrl: String?,
        allowHttp: Boolean = false
    ): Boolean {
        if (!isForMainFrame) return true
        if (scheme.equals("https", ignoreCase = true)) return true
        if (allowHttp && scheme.equals("http", ignoreCase = true)) return true
        val normalizedUrl = fullUrl?.trim().orEmpty()
        return normalizedUrl.equals("about:blank", ignoreCase = true)
    }

    fun inspectClearanceCookieHygiene(
        rawCookieHeader: String?,
        rawCookieInfos: List<String>,
        isChallenged: (String) -> Boolean,
        purgeIfOnlyChallenged: Boolean = false,
        forcePurgeAll: Boolean = false
    ): ClearanceHygieneReport {
        val entries = ClearanceEntries(rawCookieHeader, rawCookieInfos)
        val headerValues = entries.headerValues
        val cfInfos = entries.infos
        val allValues = entries.values
        val hasDuplicates = entries.count > 1
        val hasChallenged = allValues.any(isChallenged)
        val shouldPurgeStale = forcePurgeAll || hasDuplicates ||
            (purgeIfOnlyChallenged && allValues.isNotEmpty() && allValues.all(isChallenged))

        val attrSummaries = cfInfos.map { raw ->
            val attrs = raw.substringAfter(';', "")
                .split(';')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            val domain = attrs.firstOrNull { it.substringBefore('=').trim().equals("domain", ignoreCase = true) }
                ?.substringAfter('=', "")?.trim().orEmpty().ifEmpty { "host-only" }
            val path = attrs.firstOrNull { it.substringBefore('=').trim().equals("path", ignoreCase = true) }
                ?.substringAfter('=', "")?.trim().orEmpty().ifEmpty { "/" }
            val sameSite = attrs.firstOrNull { it.substringBefore('=').trim().equals("samesite", ignoreCase = true) }
                ?.substringAfter('=', "")?.trim().orEmpty().ifEmpty { "unspecified" }
            val partitioned = attrs.any { it.equals("partitioned", ignoreCase = true) }
            "domain=$domain;path=$path;sameSite=$sameSite;partitioned=$partitioned"
        }
        val summary = "cfCount=${headerValues.size}, infoCount=${cfInfos.size}, dup=$hasDuplicates, challenged=$hasChallenged" +
            if (attrSummaries.isNotEmpty()) ", attrs=[${attrSummaries.joinToString(" | ")}]" else ""

        val expirySpecs = if (!shouldPurgeStale) {
            emptyList()
        } else {
            val specs = LinkedHashSet<Pair<String, String>>()
            for (raw in cfInfos) {
                val attrs = raw.substringAfter(';', "").trim()
                val expired = ManualForceRefreshPolicy.buildExpiredSetCookieSpec("cf_clearance", attrs)
                specs += "https://linux.do" to expired
                if (attrs.contains("www.linux.do", ignoreCase = true)) {
                    specs += "https://www.linux.do" to expired
                }
            }
            for (origin in listOf("https://linux.do", "https://www.linux.do")) {
                for (domainAttr in listOf("", "; Domain=linux.do", "; Domain=.linux.do")) {
                    for (httpOnlyAttr in listOf("; HttpOnly", "")) {
                        for (partitionAttr in listOf("", "; SameSite=None", "; SameSite=None; Partitioned")) {
                            specs += origin to "cf_clearance=; Path=/$domainAttr; Secure$httpOnlyAttr$partitionAttr; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT"
                        }
                    }
                }
            }
            specs.toList()
        }

        return ClearanceHygieneReport(
            rawValueCount = headerValues.size,
            infoEntryCount = cfInfos.size,
            hasDuplicates = hasDuplicates,
            hasChallenged = hasChallenged,
            shouldPurgeStale = shouldPurgeStale,
            diagnosticSummary = summary,
            expirySpecs = expirySpecs
        )
    }

    const val AUTO_RESET_COOLDOWN_MS: Long = 10L * 60_000L

    @Volatile
    private var lastAutoResetAtMs: Long = 0L

    fun recordAutoReset(nowMs: Long = System.currentTimeMillis()) {
        lastAutoResetAtMs = nowMs
    }

    fun isInAutoResetCooldown(nowMs: Long = System.currentTimeMillis()): Boolean {
        val last = lastAutoResetAtMs
        return last > 0L && nowMs >= last && (nowMs - last) < AUTO_RESET_COOLDOWN_MS
    }

    data class CloudflareCookieEntrySummary(
        val name: String,
        val valueTag: String,
        val domain: String,
        val path: String,
        val sameSite: String,
        val partitioned: Boolean
    )

    data class CloudflareCookieSnapshot(
        val clearanceTag: String?,
        val clearanceCount: Int,
        val bmCount: Int,
        val cfuvidCount: Int,
        val chlCount: Int,
        val entries: List<CloudflareCookieEntrySummary>,
        val diagnosticSummary: String
    )

    private fun isTrackedCloudflareCookie(name: String): Boolean =
        name == "cf_clearance" || name == "__cf_bm" || name == "_cfuvid" || name.startsWith("cf_chl_")

    private fun cookieTagPrefix(name: String): String = when {
        name == "cf_clearance" -> "cf"
        name == "__cf_bm" -> "bm"
        name == "_cfuvid" -> "uv"
        name.startsWith("cf_chl_") -> "chl"
        else -> "ck"
    }

    /**
     * Builds a secret-free diagnostic summary of Cloudflare-related cookies (`cf_clearance`, `__cf_bm`,
     * `_cfuvid`, `cf_chl_*`) combining Chromium `CookieManager.getCookie` and `CookieManagerCompat.getCookieInfo`.
     * Raw cookie values are NEVER included in the output — only hashed tags and cookie attributes.
     */
    fun inspectCloudflareCookieSnapshot(
        rawCookieHeader: String?,
        rawCookieInfos: List<String>,
        secretTag: (prefix: String, rawSecret: String?) -> String = LinDoDiagnosticLogger::secretTag
    ): CloudflareCookieSnapshot {
        val headerByName = LinkedHashMap<String, MutableList<String>>()
        rawCookieHeader.orEmpty().split(';').forEach { segment ->
            val trimmed = segment.trim()
            val eq = trimmed.indexOf('=')
            if (eq > 0) {
                val name = trimmed.substring(0, eq).trim()
                val value = trimmed.substring(eq + 1).trim()
                if (value.isNotEmpty() && isTrackedCloudflareCookie(name)) {
                    headerByName.getOrPut(name) { mutableListOf() }.add(value)
                }
            }
        }

        val entries = mutableListOf<CloudflareCookieEntrySummary>()
        val infoNamesSeen = HashSet<String>()
        for (raw in rawCookieInfos) {
            val pair = raw.substringBefore(';')
            val eq = pair.indexOf('=')
            if (eq <= 0) continue
            val name = pair.substring(0, eq).trim()
            val value = pair.substring(eq + 1).trim()
            if (value.isEmpty() || !isTrackedCloudflareCookie(name)) continue
            infoNamesSeen += name
            val attrs = raw.substringAfter(';', "")
                .split(';')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            val domain = attrs.firstOrNull { it.substringBefore('=').trim().equals("domain", ignoreCase = true) }
                ?.substringAfter('=', "")?.trim().orEmpty().ifEmpty { "host-only" }
            val path = attrs.firstOrNull { it.substringBefore('=').trim().equals("path", ignoreCase = true) }
                ?.substringAfter('=', "")?.trim().orEmpty().ifEmpty { "/" }
            val sameSite = attrs.firstOrNull { it.substringBefore('=').trim().equals("samesite", ignoreCase = true) }
                ?.substringAfter('=', "")?.trim().orEmpty().ifEmpty { "unspecified" }
            val partitioned = attrs.any { it.equals("partitioned", ignoreCase = true) }
            entries += CloudflareCookieEntrySummary(
                name = name,
                valueTag = secretTag(cookieTagPrefix(name), value),
                domain = domain,
                path = path,
                sameSite = sameSite,
                partitioned = partitioned
            )
        }
        // Fallback for any tracked cookie present in header when getCookieInfo is unsupported or omits it.
        for ((name, values) in headerByName) {
            if (name !in infoNamesSeen) {
                for (value in values) {
                    entries += CloudflareCookieEntrySummary(
                        name = name,
                        valueTag = secretTag(cookieTagPrefix(name), value),
                        domain = "unknown",
                        path = "unknown",
                        sameSite = "unknown",
                        partitioned = false
                    )
                }
            }
        }

        val cfEntries = entries.filter { it.name == "cf_clearance" }
        val bmEntries = entries.filter { it.name == "__cf_bm" }
        val cfuvidEntries = entries.filter { it.name == "_cfuvid" }
        val chlEntries = entries.filter { it.name.startsWith("cf_chl_") }

        val cfHeaderVals = headerByName["cf_clearance"].orEmpty()
        val clearanceCount = maxOf(cfHeaderVals.size, cfEntries.size)
        val bmCount = maxOf(headerByName["__cf_bm"]?.size ?: 0, bmEntries.size)
        val cfuvidCount = maxOf(headerByName["_cfuvid"]?.size ?: 0, cfuvidEntries.size)
        val chlCount = maxOf(
            headerByName.entries.filter { it.key.startsWith("cf_chl_") }.sumOf { it.value.size },
            chlEntries.size
        )

        val winningClearanceTag = cfHeaderVals.lastOrNull()?.let { secretTag("cf", it) }
            ?: cfEntries.lastOrNull()?.valueTag

        fun formatGroup(label: String, count: Int, groupEntries: List<CloudflareCookieEntrySummary>): String {
            if (count == 0) return "$label=0"
            val details = groupEntries.joinToString("|") { e ->
                val namePart = if (label == "chl") "${e.name}:" else ""
                "$namePart${e.valueTag}(d=${e.domain};p=${e.path};ss=${e.sameSite};part=${e.partitioned})"
            }
            return "$label=$count[$details]"
        }

        val summary = listOf(
            formatGroup("cf", clearanceCount, cfEntries),
            formatGroup("bm", bmCount, bmEntries),
            formatGroup("cfuvid", cfuvidCount, cfuvidEntries),
            formatGroup("chl", chlCount, chlEntries)
        ).joinToString(" ")

        return CloudflareCookieSnapshot(
            clearanceTag = winningClearanceTag,
            clearanceCount = clearanceCount,
            bmCount = bmCount,
            cfuvidCount = cfuvidCount,
            chlCount = chlCount,
            entries = entries,
            diagnosticSummary = summary
        )
    }

    fun isCriticalChallengeWidgetSubresourceFailure(
        host: String?,
        description: String? = null,
        path: String? = null,
        errorCode: Int? = null
    ): Boolean = do_.linux.lindo.core.NativeLindoCoreBridge.callSyncBool(
        "ug_is_critical_challenge_widget_failure",
        buildJsonObject {
            put("host", host.orEmpty())
            put("description", description.orEmpty())
            put("path", path.orEmpty())
            put("errorCode", errorCode?.let(::JsonPrimitive) ?: JsonNull)
        }
    )

    fun isChallengeFramePageLoopingConsoleMessage(message: String?): Boolean =
        do_.linux.lindo.core.NativeLindoCoreBridge.callSyncBool(
            "ug_is_challenge_frame_looping_console",
            buildJsonObject { put("message", message.orEmpty()) }
        )

    private val cookieExpiresFormatters: List<java.time.format.DateTimeFormatter> by lazy {
        listOf(
            java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME,
            java.time.format.DateTimeFormatter.ofPattern("EEE, dd-MMM-yyyy HH:mm:ss zzz", java.util.Locale.US),
            java.time.format.DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss zzz", java.util.Locale.US),
            java.time.format.DateTimeFormatter.ofPattern("EEE, d-MMM-yyyy HH:mm:ss zzz", java.util.Locale.US),
            java.time.format.DateTimeFormatter.ofPattern("EEE, d MMM yyyy HH:mm:ss zzz", java.util.Locale.US),
            java.time.format.DateTimeFormatter.ofPattern("EEE, dd-MMM-yy HH:mm:ss zzz", java.util.Locale.US),
            java.time.format.DateTimeFormatter.ofPattern("EEE, d-MMM-yy HH:mm:ss zzz", java.util.Locale.US)
        )
    }

    /**
     * Converts an HTTP Cookie `Expires` attribute into a secret-free relative TTL tag (e.g. `"5183998s"` or `"expired"`).
     */
    fun formatCookieExpiresTtlTag(
        rawExpires: String?,
        nowEpochMs: Long = System.currentTimeMillis()
    ): String {
        val clean = rawExpires?.trim()?.trim('"').orEmpty()
        if (clean.isEmpty()) return "none"
        for (fmt in cookieExpiresFormatters) {
            val epochMs = runCatching {
                java.time.ZonedDateTime.parse(clean, fmt).toInstant().toEpochMilli()
            }.getOrNull()
            if (epochMs != null) {
                val deltaSec = (epochMs - nowEpochMs) / 1_000L
                return if (deltaSec <= 0L) "expired" else "${deltaSec}s"
            }
        }
        return "unparsed"
    }

    fun canOfferForceDirectRecovery(
        snapshot: EchRuntimeSnapshot,
        currentMode: EchRoutingMode = snapshot.mode
    ): Boolean = do_.linux.lindo.core.NativeLindoCoreBridge.callSyncBool(
        "ug_can_offer_force_direct_recovery",
        buildJsonObject {
            put("currentMode", currentMode.prefValue)
            put("echSupported", snapshot.supported)
            put("echActive", snapshot.active)
            put("vpnLockdownYielded", snapshot.vpnLockdownYielded)
            put("hasIpv4Route", snapshot.hasIpv4Route)
            put("lastError", snapshot.lastError)
        }
    )

    fun describeChallengeWidgetSubresourceBlocked(
        vpnOrProxyActive: Boolean,
        canEnableSmartEch: Boolean = false,
        canForceDirectEch: Boolean = false,
        vpnLockdownYielded: Boolean = false
    ): String = if (vpnLockdownYielded) {
        platformCopy("验证码加载受阻，可切换代理为全局模式重试", "Mã xác minh tải bị chặn, có thể chuyển proxy sang chế độ toàn cục rồi thử lại")
    } else {
        platformCopy("验证码加载受阻", "Mã xác minh tải bị chặn")
    }

    const val CHALLENGE_LOOP_MIN_RESPONSES = 3
    const val CHALLENGE_LOOP_IMMEDIATE_RESPONSES = 4
    const val CHALLENGE_LOOP_MIN_ELAPSED_MS = 8_000L

    fun isChallengeLooping(
        challengeResponses: Int,
        elapsedSinceFirstChallengeMs: Long
    ): Boolean = do_.linux.lindo.core.NativeLindoCoreBridge.callSyncBool(
        "ug_is_verification_challenge_looping",
        buildJsonObject {
            put("challengeResponses", challengeResponses)
            put("elapsedSinceFirstChallengeMs", elapsedSinceFirstChallengeMs)
        }
    )

    fun describeChallengeLooping(
        canSwitchForceDirect: Boolean = false,
        vpnLockdownYielded: Boolean = false
    ): String = when {
        vpnLockdownYielded -> platformCopy("验证反复跳转，可切换代理为全局模式重试", "Xác minh lặp lại liên tục, có thể chuyển proxy sang chế độ toàn cục rồi thử lại")
        else -> platformCopy("验证反复跳转，请固定代理单节点（勿自动切换 IP）后重试", "Xác minh chuyển hướng liên tục. Hãy cố định một nút proxy, tắt tự động đổi IP rồi thử lại.")
    }

    fun decideLoginChallengePivot(
        currentUrl: String?,
        requestUrl: String?,
        isMainFrame: Boolean,
        statusCode: Int,
        isCfChallenge: Boolean,
        alreadyPivotedToChallenge: Boolean
    ): String = do_.linux.lindo.core.NativeLindoCoreBridge.callSyncString(
        "ug_decide_login_challenge_pivot",
        buildJsonObject {
            put("currentUrl", currentUrl.orEmpty())
            put("requestUrl", requestUrl.orEmpty())
            put("isMainFrame", isMainFrame)
            put("statusCode", statusCode)
            put("isCfChallenge", isCfChallenge)
            put("alreadyPivotedToChallenge", alreadyPivotedToChallenge)
        },
        default = "none"
    )

    fun shouldCompleteTier2ChallengeOnSettledDom(
        alreadyPivotedToChallenge: Boolean,
        returningFromChallenge: Boolean,
        settledDomKind: String?
    ): Boolean = alreadyPivotedToChallenge &&
        !returningFromChallenge &&
        settledDomKind == "origin"

    fun shouldNavigateBackInsideModal(
        login: Boolean,
        canGoBack: Boolean,
        currentUrl: String?
    ): Boolean {
        if (!canGoBack) return false
        if (!login) return true
        val host = currentUrl
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.substringAfter("://", "")
            ?.substringBefore('/')
            ?.substringBefore('?')
            ?.substringBefore('#')
            ?.substringBefore(':')
            ?.lowercase()
            .orEmpty()
        if (host.isBlank()) return false
        return host != "linux.do" && !host.endsWith(".linux.do")
    }
}
