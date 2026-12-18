package do_.linux.lindo.core.site

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import do_.linux.lindo.core.copy.platformCopy
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class PinnedTopicEntry(
    val topicId: Int,
    val title: String,
    val categoryName: String = "",
    val pinnedAtMs: Long = 0L,
    val categoryColorHex: String = "",
    val categoryRestricted: Boolean = false,
    val tags: List<String> = emptyList(),
    val authorUsername: String = "",
    val authorAvatarTemplate: String = "",
    val opVerified: Boolean = false
)

/**
 * Per-account local Pinned Topics store (built-in standard feature, zero network calls):
 * - Capped at [MAX_ITEMS] entries, deduplicated by `topicId`.
 * - Reactive Compose [entries] snapshot for instant UI updates in Reader, SideRail, and Drawer.
 * - Persisted safely via [onPersist] and isolated across account switches / logout alongside
 *   `TopicLastViewedFloorStore` and `readTopics`.
 */
object PinnedTopicsStore {
    internal const val MAX_ITEMS = 20
    private const val MAX_TITLE_LENGTH = 160
    private const val MAX_CATEGORY_LENGTH = 48
    private const val MAX_COLOR_HEX_LENGTH = 16
    private const val MAX_TAG_LENGTH = 36
    private const val MAX_TAGS_PER_TOPIC = 5
    private const val MAX_USERNAME_LENGTH = 64
    private const val MAX_AVATAR_TEMPLATE_LENGTH = 300

    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()
    private val linuxDoTopicUrlRegex = Regex(
        """^(?:https?://(?:www\.)?linux\.do)?/t/(?:[^/?#]+/)?(\d+)(?:[/?#].*)?$""",
        RegexOption.IGNORE_CASE
    )
    private val digitsOnlyRegex = Regex("""^\d+$""")

    var entries by mutableStateOf<List<PinnedTopicEntry>>(emptyList())
        private set

    @Volatile
    var onPersist: ((String) -> Unit)? = null

    private fun sanitizeField(raw: String, maxLen: Int): String {
        val sb = StringBuilder(minOf(raw.length, maxLen))
        var prevSpace = true
        for (ch in raw) {
            if (ch < ' ' || ch == '\u007F') {
                if (!prevSpace && sb.length < maxLen) {
                    sb.append(' ')
                    prevSpace = true
                }
                continue
            }
            if (ch.isWhitespace()) {
                if (!prevSpace && sb.length < maxLen) {
                    sb.append(' ')
                    prevSpace = true
                }
            } else {
                if (sb.length >= maxLen) break
                sb.append(ch)
                prevSpace = false
            }
        }
        return sb.toString().trim()
    }

    private fun sanitizeTags(raw: List<String>): List<String> {
        if (raw.isEmpty()) return emptyList()
        val seen = HashSet<String>()
        val out = ArrayList<String>(minOf(raw.size, MAX_TAGS_PER_TOPIC))
        for (item in raw) {
            val clean = sanitizeField(item, MAX_TAG_LENGTH)
            if (clean.isEmpty()) continue
            if (seen.add(clean.lowercase())) {
                out.add(clean)
                if (out.size >= MAX_TAGS_PER_TOPIC) break
            }
        }
        return out
    }

    private fun normalizeList(raw: List<PinnedTopicEntry>): List<PinnedTopicEntry> {
        val seen = LinkedHashSet<Int>()
        val result = ArrayList<PinnedTopicEntry>(minOf(raw.size, MAX_ITEMS))
        for (item in raw) {
            if (item.topicId <= 0 || !seen.add(item.topicId)) continue
            val cleanTitle = sanitizeField(item.title, MAX_TITLE_LENGTH)
                .ifBlank { platformCopy("话题 #${item.topicId}", "Chủ đề #${item.topicId}") }
            val cleanCat = sanitizeField(item.categoryName, MAX_CATEGORY_LENGTH)
            val cleanAuthor = sanitizeField(item.authorUsername, MAX_USERNAME_LENGTH)
            val cleanAvatar = sanitizeField(item.authorAvatarTemplate, MAX_AVATAR_TEMPLATE_LENGTH)
            result.add(
                PinnedTopicEntry(
                    topicId = item.topicId,
                    title = cleanTitle,
                    categoryName = cleanCat,
                    pinnedAtMs = item.pinnedAtMs.coerceAtLeast(0L),
                    categoryColorHex = sanitizeField(item.categoryColorHex, MAX_COLOR_HEX_LENGTH),
                    categoryRestricted = item.categoryRestricted,
                    tags = sanitizeTags(item.tags),
                    authorUsername = cleanAuthor,
                    authorAvatarTemplate = cleanAvatar,
                    opVerified = item.opVerified && cleanAuthor.isNotEmpty()
                )
            )
            if (result.size >= MAX_ITEMS) break
        }
        return result
    }

    private fun encodeList(list: List<PinnedTopicEntry>): String =
        if (list.isEmpty()) "" else runCatching { json.encodeToString(list) }.getOrDefault("")

    private fun persistSafe(encoded: String) {
        runCatching { onPersist?.invoke(encoded) }
    }

    fun parseTopicIdFromInput(raw: String): Int? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (digitsOnlyRegex.matches(trimmed)) {
            return trimmed.toIntOrNull()?.takeIf { it > 0 }
        }
        val match = linuxDoTopicUrlRegex.find(trimmed) ?: return null
        return match.groupValues.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }
    }

    fun isPinned(topicId: Int): Boolean {
        if (topicId <= 0) return false
        return entries.any { it.topicId == topicId }
    }

    /**
     * Toggles pinned state for [topicId]. Returns `true` if now pinned, `false` if unpinned.
     */
    fun toggle(
        topicId: Int,
        title: String,
        categoryName: String = "",
        nowMs: Long = System.currentTimeMillis(),
        categoryColorHex: String = "",
        categoryRestricted: Boolean = false,
        tags: List<String> = emptyList(),
        authorUsername: String = "",
        authorAvatarTemplate: String = "",
        opVerified: Boolean = false
    ): Boolean {
        if (topicId <= 0) return false
        val (nowPinned, encoded) = synchronized(lock) {
            val current = entries
            if (current.any { it.topicId == topicId }) {
                val updated = current.filterNot { it.topicId == topicId }
                entries = updated
                false to encodeList(updated)
            } else {
                val cleanAuthor = sanitizeField(authorUsername, MAX_USERNAME_LENGTH)
                val cleanAvatar = sanitizeField(authorAvatarTemplate, MAX_AVATAR_TEMPLATE_LENGTH)
                val entry = PinnedTopicEntry(
                    topicId = topicId,
                    title = sanitizeField(title, MAX_TITLE_LENGTH).ifBlank { platformCopy("话题 #$topicId", "Chủ đề #$topicId") },
                    categoryName = sanitizeField(categoryName, MAX_CATEGORY_LENGTH),
                    pinnedAtMs = nowMs.coerceAtLeast(0L),
                    categoryColorHex = sanitizeField(categoryColorHex, MAX_COLOR_HEX_LENGTH),
                    categoryRestricted = categoryRestricted,
                    tags = sanitizeTags(tags),
                    authorUsername = cleanAuthor,
                    authorAvatarTemplate = cleanAvatar,
                    opVerified = opVerified && cleanAuthor.isNotEmpty()
                )
                val updated = normalizeList(listOf(entry) + current)
                entries = updated
                true to encodeList(updated)
            }
        }
        persistSafe(encoded)
        return nowPinned
    }

    /**
     * Pins [topicId] (or refreshes its metadata and moves it to the top if already pinned).
     */
    fun pin(
        topicId: Int,
        title: String,
        categoryName: String = "",
        nowMs: Long = System.currentTimeMillis(),
        categoryColorHex: String = "",
        categoryRestricted: Boolean = false,
        tags: List<String> = emptyList(),
        authorUsername: String = "",
        authorAvatarTemplate: String = "",
        opVerified: Boolean = false
    ): Boolean {
        if (topicId <= 0) return false
        val encoded = synchronized(lock) {
            val existing = entries.firstOrNull { it.topicId == topicId }
            val resolvedTitle = sanitizeField(title, MAX_TITLE_LENGTH)
                .ifBlank { existing?.title.orEmpty() }
                .ifBlank { platformCopy("话题 #$topicId", "Chủ đề #$topicId") }
            val resolvedCategory = sanitizeField(categoryName, MAX_CATEGORY_LENGTH)
                .ifBlank { existing?.categoryName.orEmpty() }
            val resolvedColor = sanitizeField(categoryColorHex, MAX_COLOR_HEX_LENGTH)
                .ifBlank { existing?.categoryColorHex.orEmpty() }
            val resolvedTags = sanitizeTags(tags).ifEmpty { existing?.tags.orEmpty() }
            val cleanAuthor = sanitizeField(authorUsername, MAX_USERNAME_LENGTH)
            val cleanAvatar = sanitizeField(authorAvatarTemplate, MAX_AVATAR_TEMPLATE_LENGTH)
            val authorChanged = cleanAuthor.isNotEmpty() &&
                !existing?.authorUsername.isNullOrEmpty() &&
                !cleanAuthor.equals(existing?.authorUsername, ignoreCase = true)
            val resolvedAuthor = cleanAuthor.ifBlank { existing?.authorUsername.orEmpty() }
            val resolvedAvatar = cleanAvatar.ifBlank {
                if (authorChanged) "" else existing?.authorAvatarTemplate.orEmpty()
            }
            val resolvedOpVerified = if (authorChanged) {
                opVerified && resolvedAuthor.isNotEmpty()
            } else {
                (opVerified || (existing?.opVerified == true)) && resolvedAuthor.isNotEmpty()
            }
            val entry = PinnedTopicEntry(
                topicId = topicId,
                title = resolvedTitle,
                categoryName = resolvedCategory,
                pinnedAtMs = existing?.pinnedAtMs?.takeIf { it > 0L } ?: nowMs.coerceAtLeast(0L),
                categoryColorHex = resolvedColor,
                categoryRestricted = categoryRestricted || (existing?.categoryRestricted == true),
                tags = resolvedTags,
                authorUsername = resolvedAuthor,
                authorAvatarTemplate = resolvedAvatar,
                opVerified = resolvedOpVerified
            )
            val updated = normalizeList(listOf(entry) + entries.filterNot { it.topicId == topicId })
            entries = updated
            encodeList(updated)
        }
        persistSafe(encoded)
        return true
    }

    /**
     * Refreshes metadata for an already-pinned topic in place without changing its order.
     */
    fun updateMetadataIfPinned(
        topicId: Int,
        title: String,
        categoryName: String = "",
        categoryColorHex: String = "",
        categoryRestricted: Boolean = false,
        tags: List<String> = emptyList(),
        authorUsername: String = "",
        authorAvatarTemplate: String = "",
        opVerified: Boolean = false
    ): Boolean {
        if (topicId <= 0) return false
        val cleanTitle = sanitizeField(title, MAX_TITLE_LENGTH)
        val cleanCategory = sanitizeField(categoryName, MAX_CATEGORY_LENGTH)
        val cleanColor = sanitizeField(categoryColorHex, MAX_COLOR_HEX_LENGTH)
        val cleanTags = sanitizeTags(tags)
        val cleanAuthor = sanitizeField(authorUsername, MAX_USERNAME_LENGTH)
        val cleanAvatar = sanitizeField(authorAvatarTemplate, MAX_AVATAR_TEMPLATE_LENGTH)
        if (cleanTitle.isEmpty() && cleanCategory.isEmpty() && cleanColor.isEmpty() &&
            !categoryRestricted && cleanTags.isEmpty() && cleanAuthor.isEmpty() &&
            cleanAvatar.isEmpty() && !opVerified
        ) return false
        val encoded = synchronized(lock) {
            val current = entries
            val index = current.indexOfFirst { it.topicId == topicId }
            if (index < 0) return false
            val existing = current[index]
            val authorChanged = cleanAuthor.isNotEmpty() &&
                existing.authorUsername.isNotEmpty() &&
                !cleanAuthor.equals(existing.authorUsername, ignoreCase = true)
            val resolvedAuthor = cleanAuthor.ifBlank { existing.authorUsername }
            val resolvedAvatar = cleanAvatar.ifBlank {
                if (authorChanged) "" else existing.authorAvatarTemplate
            }
            val resolvedOpVerified = if (authorChanged) {
                opVerified && resolvedAuthor.isNotEmpty()
            } else {
                (existing.opVerified || opVerified) && resolvedAuthor.isNotEmpty()
            }
            val nextEntry = existing.copy(
                title = cleanTitle.ifBlank { existing.title },
                categoryName = cleanCategory.ifBlank { existing.categoryName },
                categoryColorHex = cleanColor.ifBlank { existing.categoryColorHex },
                categoryRestricted = categoryRestricted || existing.categoryRestricted,
                tags = cleanTags.ifEmpty { existing.tags },
                authorUsername = resolvedAuthor,
                authorAvatarTemplate = resolvedAvatar,
                opVerified = resolvedOpVerified
            )
            if (nextEntry == existing) return false
            val mutable = current.toMutableList()
            mutable[index] = nextEntry
            entries = mutable
            encodeList(mutable)
        }
        persistSafe(encoded)
        return true
    }

    fun unpin(topicId: Int): Boolean {
        if (topicId <= 0) return false
        val encoded = synchronized(lock) {
            val current = entries
            if (current.none { it.topicId == topicId }) return false
            val updated = current.filterNot { it.topicId == topicId }
            entries = updated
            encodeList(updated)
        }
        persistSafe(encoded)
        return true
    }

    fun move(topicId: Int, moveUp: Boolean): Boolean {
        if (topicId <= 0) return false
        val encoded = synchronized(lock) {
            val current = entries
            val index = current.indexOfFirst { it.topicId == topicId }
            if (index < 0) return false
            val targetIndex = if (moveUp) index - 1 else index + 1
            if (targetIndex !in current.indices) return false
            val mutable = current.toMutableList()
            val moved = mutable.removeAt(index)
            mutable.add(targetIndex, moved)
            entries = mutable
            encodeList(mutable)
        }
        persistSafe(encoded)
        return true
    }

    fun export(): String = synchronized(lock) {
        encodeList(entries)
    }

    fun restore(encoded: String?) {
        synchronized(lock) {
            val raw = encoded?.trim().orEmpty()
            if (raw.isEmpty()) {
                entries = emptyList()
                return
            }
            val parsed = runCatching { json.decodeFromString<List<PinnedTopicEntry>>(raw) }.getOrNull().orEmpty()
            entries = normalizeList(parsed)
        }
    }

    fun clear(persist: Boolean = true) {
        val shouldPersist = synchronized(lock) {
            val hadData = entries.isNotEmpty()
            entries = emptyList()
            persist && hadData
        }
        if (shouldPersist) {
            persistSafe("")
        }
    }

    internal fun resetForTest() {
        synchronized(lock) {
            entries = emptyList()
        }
        onPersist = null
    }
}
