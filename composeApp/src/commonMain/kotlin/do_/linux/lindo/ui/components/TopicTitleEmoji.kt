// @contract
// Owned state:    stateless topic-title emoji parser & inline Compose text renderer
// Inputs/Events:  raw title + optional Discourse fancy_title HTML + LinuxDoEmojiCatalog
// Forbidden:      loading non-https/untrusted URLs or blocking UI thread with heavy DOM parsing
// Log tag:        [ui.topic_title_emoji]
// Targeted test:  scripts/fast-verify.sh --compose-only --ui-tests TopicTitleEmojiTest

package do_.linux.lindo.ui.components
import do_.linux.lindo.core.copy.platformCopy

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import coil3.compose.AsyncImage
import do_.linux.lindo.core.site.LinuxDoEmojiCatalog

internal data class TopicTitleSegment(
    val text: String,
    val emojiUrl: String? = null,
    val emojiAlt: String = ""
)

private val titleShortcodeRegex =
    Regex("""(?<![a-zA-Z0-9:]):([a-zA-Z0-9_+-]{2,36}(?::t[2-6])?):(?![a-zA-Z0-9:])""")
private val fancyImgTagRegex = Regex("""<img\b[^>]*>""", RegexOption.IGNORE_CASE)
private val htmlTagStripRegex = Regex("""<[^>]+>""")
private val attrSrcRegex = Regex("""\bsrc\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""", RegexOption.IGNORE_CASE)
private val attrAltRegex = Regex("""\balt\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""", RegexOption.IGNORE_CASE)
private val attrTitleRegex = Regex("""\btitle\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""", RegexOption.IGNORE_CASE)
private val attrClassRegex = Regex("""\bclass\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""", RegexOption.IGNORE_CASE)

private fun extractAttr(tag: String, regex: Regex): String {
    val m = regex.find(tag) ?: return ""
    return (m.groupValues[1].ifEmpty { m.groupValues[2].ifEmpty { m.groupValues[3] } }).trim()
}

private fun decodeBasicTitleEntities(raw: String): String {
    if ('&' !in raw) return raw
    return org.jsoup.parser.Parser.unescapeEntities(raw, false)
}

private fun normalizeTrustedEmojiUrl(rawUrl: String): String? {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) return null
    return when {
        trimmed.startsWith("https://", ignoreCase = true) -> trimmed
        trimmed.startsWith("//") -> "https:$trimmed"
        trimmed.startsWith("/") -> "https://linux.do$trimmed"
        else -> null
    }
}

private fun appendShortcodeSegments(rawText: String, out: MutableList<TopicTitleSegment>) {
    if (rawText.isEmpty()) return
    if (':' !in rawText) {
        out.add(TopicTitleSegment(rawText))
        return
    }
    var cursor = 0
    for (match in titleShortcodeRegex.findAll(rawText)) {
        if (match.range.first > cursor) {
            out.add(TopicTitleSegment(rawText.substring(cursor, match.range.first)))
        }
        val full = match.value
        val code = match.groupValues[1]
        val isCustom = LinuxDoEmojiCatalog.isCustomImageEmoji(code)
        val unicode = if (!isCustom) LinuxDoEmojiCatalog.shortcodeToUnicode(code) else null
        if (unicode != null) {
            out.add(TopicTitleSegment(unicode))
        } else {
            val dynamicUrl = LinuxDoEmojiCatalog.resolveRegisteredCustomUrl(code)
                ?: if (isCustom) LinuxDoEmojiCatalog.resolveReactionImageUrl(code).takeIf { it.isNotBlank() } else null
            if (!dynamicUrl.isNullOrBlank()) {
                out.add(TopicTitleSegment(text = full, emojiUrl = dynamicUrl, emojiAlt = full))
            } else {
                out.add(TopicTitleSegment(full))
            }
        }
        cursor = match.range.last + 1
    }
    if (cursor < rawText.length) {
        out.add(TopicTitleSegment(rawText.substring(cursor)))
    }
}

/**
 * Parses Discourse topic `title` + optional `fancyTitle` HTML into plain text and inline emoji segments.
 * Fast path avoids regex work entirely when neither `:` nor `<img` is present.
 */
internal fun parseTopicTitleSegments(title: String, fancyTitle: String = ""): List<TopicTitleSegment> {
    val hasFancyImg = fancyTitle.isNotEmpty() && fancyTitle.contains("<img", ignoreCase = true)
    if (!hasFancyImg) {
        if (':' !in title) return listOf(TopicTitleSegment(title))
        val out = mutableListOf<TopicTitleSegment>()
        appendShortcodeSegments(title, out)
        return if (out.isEmpty()) listOf(TopicTitleSegment(title)) else out
    }
    val out = mutableListOf<TopicTitleSegment>()
    var cursor = 0
    var matchedEmojiImg = false
    for (match in fancyImgTagRegex.findAll(fancyTitle)) {
        if (match.range.first > cursor) {
            val chunk = decodeBasicTitleEntities(
                fancyTitle.substring(cursor, match.range.first).replace(htmlTagStripRegex, "")
            )
            appendShortcodeSegments(chunk, out)
        }
        val tag = match.value
        val cls = extractAttr(tag, attrClassRegex).lowercase()
        val altRaw = extractAttr(tag, attrAltRegex).ifEmpty { extractAttr(tag, attrTitleRegex) }
        val alt = decodeBasicTitleEntities(altRaw)
        val isEmojiImg = cls.contains("emoji") || (alt.startsWith(":") && alt.endsWith(":") && alt.length >= 3)
        if (isEmojiImg) {
            matchedEmojiImg = true
            val code = alt.removeSurrounding(":")
            val isCustom = cls.contains("emoji-custom") || LinuxDoEmojiCatalog.isCustomImageEmoji(code)
            val unicode = if (!isCustom && code.isNotEmpty()) LinuxDoEmojiCatalog.shortcodeToUnicode(code) else null
            if (unicode != null) {
                out.add(TopicTitleSegment(unicode))
            } else {
                val srcUrl = normalizeTrustedEmojiUrl(decodeBasicTitleEntities(extractAttr(tag, attrSrcRegex)))
                    ?: code.takeIf { it.isNotEmpty() }?.let { LinuxDoEmojiCatalog.resolveReactionImageUrl(it) }
                if (!srcUrl.isNullOrBlank()) {
                    out.add(TopicTitleSegment(text = alt.ifEmpty { " " }, emojiUrl = srcUrl, emojiAlt = alt))
                } else if (alt.isNotEmpty()) {
                    out.add(TopicTitleSegment(alt))
                }
            }
        }
        cursor = match.range.last + 1
    }
    if (cursor < fancyTitle.length) {
        val tail = decodeBasicTitleEntities(
            fancyTitle.substring(cursor).replace(htmlTagStripRegex, "")
        )
        appendShortcodeSegments(tail, out)
    }
    if (!matchedEmojiImg || out.isEmpty()) {
        val fallback = mutableListOf<TopicTitleSegment>()
        appendShortcodeSegments(title, fallback)
        return if (fallback.isEmpty()) listOf(TopicTitleSegment(title)) else fallback
    }
    return out
}

/**
 * Resolves known emoji shortcodes to Unicode for plain-text contexts (tabs, accessibility, pins).
 */
internal fun resolvePlainTopicTitle(title: String, fancyTitle: String = ""): String {
    if (':' !in title && !fancyTitle.contains("<img", ignoreCase = true)) return title
    val segments = parseTopicTitleSegments(title, fancyTitle)
    return buildString(title.length) {
        for (seg in segments) {
            append(seg.text)
        }
    }.trim().ifEmpty { title }
}

@Composable
internal fun rememberTopicTitleInlineParts(
    title: String,
    fancyTitle: String = "",
    extraKey: Any? = null,
    extraTrailing: (AnnotatedString.Builder.() -> Unit)? = null
): Pair<AnnotatedString, Map<String, InlineTextContent>> {
    val catalogVersion = LinuxDoEmojiCatalog.catalogVersion
    val segments = remember(title, fancyTitle, catalogVersion) {
        parseTopicTitleSegments(title, fancyTitle)
    }
    val hasEmojiImage = remember(segments) { segments.any { it.emojiUrl != null } }
    val failedUrls = remember(title, fancyTitle) { mutableStateMapOf<String, Boolean>() }
    val failures = if (hasEmojiImage) failedUrls.toMap() else emptyMap()

    val annotated = remember(segments, extraKey, extraTrailing != null) {
        buildAnnotatedString {
            segments.forEachIndexed { idx, seg ->
                if (seg.emojiUrl != null) {
                    appendInlineContent("title_emoji_$idx", seg.emojiAlt.ifEmpty { " " })
                } else {
                    append(seg.text)
                }
            }
            extraTrailing?.invoke(this)
        }
    }
    val inlineMap = remember(segments, failures) {
        if (!hasEmojiImage) {
            emptyMap()
        } else {
            buildMap {
                segments.forEachIndexed { idx, seg ->
                    val url = seg.emojiUrl ?: return@forEachIndexed
                    val failed = failures[url] == true
                    val fallback = LinuxDoEmojiCatalog.shortcodeToUnicode(seg.emojiAlt) ?: seg.emojiAlt
                    val widthEm = if (failed && fallback.length > 2) {
                        fallback.length.coerceIn(2, 8).toFloat() * 0.6f
                    } else {
                        1.22f
                    }
                    put(
                        "title_emoji_$idx",
                        InlineTextContent(
                            Placeholder(
                                width = widthEm.em,
                                height = 1.22.em,
                                placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
                            )
                        ) {
                            if (failed) {
                                Text(
                                    text = fallback,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else {
                                AsyncImage(
                                    model = url,
                                    contentDescription = seg.emojiAlt.ifEmpty { platformCopy("表情", "biểu hiện") },
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize().padding(0.5.dp),
                                    onError = { failedUrls[url] = true }
                                )
                            }
                        }
                    )
                }
            }
        }
    }
    return annotated to inlineMap
}

@Composable
internal fun TopicTitleText(
    title: String,
    fancyTitle: String = "",
    color: Color,
    fontSize: TextUnit,
    lineHeight: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    modifier: Modifier = Modifier
) {
    val catalogVersion = LinuxDoEmojiCatalog.catalogVersion
    val segments = remember(title, fancyTitle, catalogVersion) {
        parseTopicTitleSegments(title, fancyTitle)
    }
    val hasEmojiImage = remember(segments) { segments.any { it.emojiUrl != null } }
    if (!hasEmojiImage) {
        val resolvedText = remember(segments) {
            if (segments.size == 1) segments[0].text else segments.joinToString("") { it.text }
        }
        Text(
            text = resolvedText,
            color = color,
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = fontWeight,
            letterSpacing = letterSpacing,
            maxLines = maxLines,
            overflow = overflow,
            modifier = modifier
        )
        return
    }
    val (annotated, inlineContent) = rememberTopicTitleInlineParts(
        title = title,
        fancyTitle = fancyTitle
    )
    Text(
        text = annotated,
        inlineContent = inlineContent,
        color = color,
        fontSize = fontSize,
        lineHeight = lineHeight,
        fontWeight = fontWeight,
        letterSpacing = letterSpacing,
        maxLines = maxLines,
        overflow = overflow,
        modifier = modifier
    )
}
