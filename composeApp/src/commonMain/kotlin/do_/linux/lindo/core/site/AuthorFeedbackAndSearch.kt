package do_.linux.lindo.core.site
import do_.linux.lindo.core.copy.platformCopy

/**
 * Author feedback PM specification (@jedilus), advanced Discourse search query builder,
 * and Discourse `/p/{postId}` short permalink parser.
 */
object AuthorFeedbackSpec {
    const val AUTHOR_USERNAME = "jedilus"

    enum class Category(val label: String) {
        BUG(platformCopy("Bug 反馈", "Phản hồi lỗi")),
        FEATURE(platformCopy("功能建议", "Đề xuất tính năng")),
        UX(platformCopy("体验优化", "Tối ưu hóa trải nghiệm")),
        OTHER(platformCopy("其他反馈", "Phản hồi khác"))
    }

    private val sensitiveSecretRegex = Regex(
        """(?i)\b(_t|_forum_session|cf_clearance|user-api-key|x-csrf-token|cookie|authorization)\s*[=:]\s*[^\s;,\n]+"""
    )

    fun sanitizeLogSnippet(raw: String): String =
        sensitiveSecretRegex.replace(raw) { m -> "${m.groupValues[1]}=[REDACTED]" }

    fun buildPayload(
        category: Category,
        subject: String,
        body: String,
        appVersion: String,
        platformInfo: String,
        includeDeviceInfo: Boolean = true,
        diagnosticSnippet: String? = null
    ): Pair<String, String> {
        val cleanSubject = subject.trim().ifBlank { platformCopy("客户端使用反馈", "Phản hồi sử dụng của khách hàng") }
        val title = "[${category.label}] $cleanSubject"
        val renderedBody = buildString {
            append(body.trim())
            if (includeDeviceInfo) {
                append("\n\n---\n")
                append(platformCopy("**客户端信息**：$appVersion · $platformInfo", "**Thông tin khách hàng**: $appVersion · $platformInfo"))
            }
            val cleanDiag = diagnosticSnippet?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanDiag != null) {
                val redacted = sanitizeLogSnippet(cleanDiag).take(2200)
                append(platformCopy("\n\n[details=\"匿名化诊断摘要\"]\n```text\n", "\\n\\n[details=\"Tóm tắt chẩn đoán ẩn danh\"]\\n```text\\n"))
                append(redacted)
                append("\n```\n[/details]")
            }
        }
        return title to renderedBody
    }
}

data class AdvancedSearchFilter(
    val categorySlug: String = "",
    val tag: String = "",
    val author: String = "",
    val inTitle: Boolean = false,
    val solved: Boolean = false,
    val afterDateIso: String = ""
) {
    val hasActiveFilters: Boolean
        get() = categorySlug.isNotBlank() || tag.isNotBlank() || author.isNotBlank() ||
            inTitle || solved || afterDateIso.isNotBlank()
}

fun buildAdvancedSearchQuery(keyword: String, filter: AdvancedSearchFilter): String {
    val parts = mutableListOf<String>()
    val cleanKeyword = keyword.trim()
    if (cleanKeyword.isNotEmpty()) parts += cleanKeyword
    val cat = filter.categorySlug.trim().removePrefix("#")
    if (cat.isNotEmpty()) parts += "#$cat"
    val tag = filter.tag.trim().removePrefix("#")
    if (tag.isNotEmpty()) parts += "tags:$tag"
    val author = filter.author.trim().removePrefix("@")
    if (author.isNotEmpty()) parts += "@$author"
    if (filter.inTitle) parts += "in:title"
    if (filter.solved) parts += "status:solved"
    val after = filter.afterDateIso.trim()
    if (after.isNotEmpty()) parts += "after:$after"
    return parts.joinToString(" ").trim()
}

private val shortPostPermalinkRegex = Regex(
    """^(?:https?:)?//(?:www\.)?linux\.do/p/(\d+)(?:[/?#].*)?$""",
    RegexOption.IGNORE_CASE
)

fun parseShortPostPermalink(rawUrl: String): Int? {
    val trimmed = rawUrl.trim()
    val normalized = if (trimmed.startsWith("/p/", ignoreCase = true)) {
        "https://linux.do$trimmed"
    } else trimmed
    return shortPostPermalinkRegex.find(normalized)
        ?.groupValues?.getOrNull(1)
        ?.toIntOrNull()
        ?.takeIf { it > 0 }
}

sealed interface PastedLinuxDoLinkTarget {
    val matchedUrl: String

    data class Topic(
        val topicId: Int,
        val postNumber: Int? = null,
        override val matchedUrl: String
    ) : PastedLinuxDoLinkTarget

    data class Post(
        val postId: Int,
        override val matchedUrl: String
    ) : PastedLinuxDoLinkTarget
}

private val pastedLinuxDoTokenRegex = Regex(
    """(?:^|[^A-Za-z0-9.-])((?:https?://|//)?(?:www\.)?linux\.do/(?:t|p)/[^\s<>"'()\[\]{}，。！？；：、）》】」』”’]+)""",
    RegexOption.IGNORE_CASE
)
private val trailingPastedPunctuationChars = charArrayOf(
    '.', ',', ';', ':', '!', '?', '\'', '"',
    '，', '。', '！', '？', '；', '：', '、', '）', '】', '》', '」', '』', '”', '’'
)
private val doubleLinuxDoPrefixRegex = Regex("""^https?://linux\.do//linux\.do/""", RegexOption.IGNORE_CASE)
private val bareTopicPathRegex = Regex("""^/t/(\d+)(?:/(\d+|last))?/?$""", RegexOption.IGNORE_CASE)
private val slugTopicPathRegex = Regex("""^/t/(?!\d+(?:/|$))[^/]+/(\d+)(?:/(\d+|last))?/?$""", RegexOption.IGNORE_CASE)
private val postPermalinkPathRegex = Regex("""^/p/(\d+)/?$""", RegexOption.IGNORE_CASE)
private val postHashFragmentRegex = Regex("""^#post_(\d+)$""", RegexOption.IGNORE_CASE)

/**
 * Extracts a `linux.do` / `www.linux.do` topic URL (`/t/...`) or short post permalink (`/p/{postId}`)
 * pasted or typed into a search input — tolerating scheme-less `linux.do/t/...`, `#post_N`, `/last`,
 * raw or percent-encoded Chinese slugs, and mixed WeChat / Telegram / Feishu / Markdown share copy.
 */
fun extractPastedLinuxDoTopicLink(rawInput: String): PastedLinuxDoLinkTarget? {
    if (!rawInput.contains("linux.do/", ignoreCase = true)) return null
    for (match in pastedLinuxDoTokenRegex.findAll(rawInput)) {
        val rawCandidate = match.groupValues.getOrNull(1).orEmpty()
            .trimEnd(*trailingPastedPunctuationChars)
            .trim()
        if (rawCandidate.isEmpty()) continue
        val normalized = when {
            rawCandidate.startsWith("//") -> "https:$rawCandidate"
            doubleLinuxDoPrefixRegex.containsMatchIn(rawCandidate) ->
                rawCandidate.replaceFirst(doubleLinuxDoPrefixRegex, "https://linux.do/")
            rawCandidate.startsWith("linux.do/", ignoreCase = true) ||
                rawCandidate.startsWith("www.linux.do/", ignoreCase = true) -> "https://$rawCandidate"
            rawCandidate.startsWith("https://", ignoreCase = true) ||
                rawCandidate.startsWith("http://", ignoreCase = true) -> rawCandidate
            else -> continue
        }
        val schemeSep = normalized.indexOf("://")
        if (schemeSep <= 0) continue
        val afterScheme = normalized.substring(schemeSep + 3)
        val hashIdx = afterScheme.indexOf('#')
        val beforeHash = if (hashIdx >= 0) afterScheme.substring(0, hashIdx) else afterScheme
        val fragment = if (hashIdx >= 0) afterScheme.substring(hashIdx) else ""
        val queryIdx = beforeHash.indexOf('?')
        val beforeQuery = if (queryIdx >= 0) beforeHash.substring(0, queryIdx) else beforeHash
        val slashIdx = beforeQuery.indexOf('/')
        if (slashIdx <= 0) continue
        val authority = beforeQuery.substring(0, slashIdx).lowercase()
        val host = authority.substringBefore(':')
        val port = authority.substringAfter(':', "")
        if (host != "linux.do" && host != "www.linux.do") continue
        if (port.isNotEmpty() && port != "443" && port != "80") continue

        val cleanPath = beforeQuery.substring(slashIdx).replace(Regex("/{2,}"), "/")
        val topicMatch = bareTopicPathRegex.matchEntire(cleanPath)
            ?: slugTopicPathRegex.matchEntire(cleanPath)
        if (topicMatch != null) {
            val topicId = topicMatch.groupValues[1].toIntOrNull()?.takeIf { it > 0 } ?: continue
            val seg2 = topicMatch.groupValues.getOrNull(2).orEmpty()
            val pathFloor = when {
                seg2.equals("last", ignoreCase = true) -> 999_999
                seg2.isNotEmpty() -> seg2.toIntOrNull()?.takeIf { it > 0 }
                else -> null
            }
            val hashFloor = if (pathFloor == null && fragment.isNotEmpty()) {
                postHashFragmentRegex.matchEntire(fragment)?.groupValues?.getOrNull(1)
                    ?.toIntOrNull()?.takeIf { it > 0 }
            } else null
            return PastedLinuxDoLinkTarget.Topic(
                topicId = topicId,
                postNumber = pathFloor ?: hashFloor,
                matchedUrl = normalized
            )
        }
        val postMatch = postPermalinkPathRegex.matchEntire(cleanPath)
        if (postMatch != null) {
            val postId = postMatch.groupValues[1].toIntOrNull()?.takeIf { it > 0 } ?: continue
            return PastedLinuxDoLinkTarget.Post(
                postId = postId,
                matchedUrl = normalized
            )
        }
    }
    return null
}
