package do_.linux.lindo.core.render

import org.jsoup.Jsoup
import org.jsoup.nodes.TextNode
import do_.linux.lindo.core.copy.platformCopy

private val namedImagePlaceholder = Regex("\\[(?:IMG|PXL|DSC|Screenshot)[-_ ][^\\]\\r\\n]+\\]", RegexOption.IGNORE_CASE)
private val closingQuote = Regex("\\[/quote]", RegexOption.IGNORE_CASE)

internal fun postPreviewText(cookedHtml: String): String {
    val body = Jsoup.parseBodyFragment(cookedHtml).body()
    body.select("aside.quote, blockquote").remove()
    body.select(".spoiler, .spoilered").forEach { it.text(platformCopy("［剧透内容］", "［Nội dung ẩn］")) }
    body.select(".lightbox-wrapper, a.lightbox").forEach { it.replaceWith(TextNode(platformCopy(" 图片 ", " Hình ảnh "))) }
    body.select("img:not(.emoji):not(.avatar)").forEach { it.replaceWith(TextNode(platformCopy(" 图片 ", " Hình ảnh "))) }
    return body.text().replace(namedImagePlaceholder, platformCopy("图片", "Hình ảnh"))
}

internal fun postQuoteMarkup(username: String, floor: Int, topicId: Int, selectedText: String): String {
    val text = selectedText.trim().replace(closingQuote, "&#91;/quote]")
    return "[quote=\"$username, post:$floor, topic:$topicId\"]\n$text\n[/quote]\n\n"
}

internal enum class ReplyMediaKind { IMAGE, VIDEO, AUDIO, FILE, EMBED }
internal data class ReplyMedia(val kind: ReplyMediaKind, val label: String, val poster: String? = null)
internal data class InlineReplyPreview(val text: String, val media: List<ReplyMedia>, val more: Int) {
    val referenceText: String get() = text.ifBlank {
        media.firstOrNull()?.takeIf { it.kind == ReplyMediaKind.FILE || it.kind == ReplyMediaKind.EMBED }?.label.orEmpty()
    }
}

private val attachmentPath = Regex("""\.(pdf|docx?|xlsx?|pptx?|zip|rar|7z|tar|gz|txt|log|apk|dmg|mp4|webm|mov|mp3|wav|m4a|ogg|flac)$""", RegexOption.IGNORE_CASE)
private val rasterPath = Regex("""\.(png|jpe?g|webp|avif|gif|bmp|heic)$""", RegexOption.IGNORE_CASE)

// Inline summaries never fetch a link target, media stream or third-party embed.
private fun trustedPoster(raw: String): String? {
    val url = DiscourseAstParser.safeUrl(raw, allowMailto = false) ?: return null
    val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return null
    val host = uri.host?.lowercase() ?: return null
    if (uri.scheme != "https" || uri.userInfo != null || uri.port !in listOf(-1, 443)) return null
    if (host != "linux.do" && host != "ldstatic.com" && !host.endsWith(".ldstatic.com")) return null
    return url.takeIf { rasterPath.containsMatchIn(uri.path.orEmpty()) }
}

private fun thumbnail(img: org.jsoup.nodes.Element): String? {
    val sources = img.attr("srcset").ifBlank { img.attr("data-srcset") }.split(',')
        .map { it.trim() }.filter { it.isNotBlank() }.sortedBy {
            it.substringAfterLast(' ', "1").dropLastWhile { c -> c == 'x' || c == 'w' }.toFloatOrNull() ?: Float.MAX_VALUE
        }
    return (sources.map { it.substringBefore(' ') } + listOf(img.attr("data-src"), img.attr("src")))
        .firstNotNullOfOrNull(::trustedPoster)
}

internal fun inlineReplyPreview(cookedHtml: String): InlineReplyPreview {
    val body = Jsoup.parseBodyFragment(cookedHtml).body()
    body.select("aside.quote, blockquote, script, style, [hidden], .meta, .lightbox-wrapper .informations").remove()
    body.select(".spoiler, .spoilered, [data-spoiler], details").forEach { it.text(platformCopy("［折叠内容］", "［Nội dung thu gọn］")) }
    body.select("img.emoji").forEach { it.replaceWith(TextNode(" " + it.attr("alt") + " ")) }
    body.select("img.avatar, img.site-icon, img.favicon, img.onebox-avatar, img[src*=/user_avatar/], img[src*=/images/emoji/]").remove()
    val items = mutableListOf<ReplyMedia>()
    var total = 0
    fun add(item: ReplyMedia) {
        total++
        if (items.size < 3) items.add(item)
    }
    for (node in body.select(".lightbox-wrapper, a, img, video, audio, iframe, embed, object, [data-video-src]")) {
        if (node.root() != body.root()) continue // Already handled by a media wrapper.
        val tag = node.normalName()
        val href = node.attr("href")
        val path = href.substringBefore('?').substringBefore('#')
        when {
            tag == "video" || node.hasAttr("data-video-src") -> {
                val parent = node.parent()?.takeIf { it.hasClass("video-container") }
                val poster = listOf(node.attr("poster"), node.attr("data-poster"), node.attr("data-thumbnail-src"),
                    parent?.attr("data-thumbnail-src").orEmpty(), parent?.attr("data-poster").orEmpty())
                    .firstNotNullOfOrNull(::trustedPoster)
                add(ReplyMedia(ReplyMediaKind.VIDEO, platformCopy("视频", "Video"), poster))
            }
            tag == "audio" -> add(ReplyMedia(ReplyMediaKind.AUDIO, platformCopy("音频", "Âm thanh")))
            tag == "iframe" || tag == "embed" || tag == "object" -> {
                val url = DiscourseAstParser.safeUrl(node.attr("src").ifBlank { node.attr("data") }, false)
                add(ReplyMedia(ReplyMediaKind.EMBED, url?.let { runCatching { java.net.URI(it).host }.getOrNull() } ?: platformCopy("嵌入内容", "Nội dung nhúng")))
            }
            node.hasClass("lightbox-wrapper") || node.hasClass("lightbox") || tag == "img" -> {
                val images = if (tag == "img") listOf(node) else node.select("img")
                if (images.isEmpty()) add(ReplyMedia(ReplyMediaKind.IMAGE, platformCopy("查看原图", "Xem ảnh gốc")))
                for (img in images) add(ReplyMedia(ReplyMediaKind.IMAGE, platformCopy("查看原图", "Xem ảnh gốc"), thumbnail(img)))
            }
            tag == "a" && (node.hasClass("attachment") || node.hasAttr("download") || attachmentPath.containsMatchIn(path)) -> {
                val kind = when (path.substringAfterLast('.').lowercase()) {
                    "mp3", "wav", "m4a", "ogg", "flac" -> ReplyMediaKind.AUDIO
                    "mp4", "mov", "webm" -> ReplyMediaKind.VIDEO
                    else -> ReplyMediaKind.FILE
                }
                val name = node.text().takeUnless { it.isBlank() || it.contains("://") }
                    ?: path.substringAfterLast('/').ifBlank { platformCopy("附件", "Tệp đính kèm") }
                add(ReplyMedia(kind, name.take(72)))
            }
            else -> continue
        }
        node.replaceWith(TextNode(" "))
    }
    val text = body.text().replace(namedImagePlaceholder) {
        add(ReplyMedia(ReplyMediaKind.IMAGE, it.value.removeSurrounding("[", "]")))
        ""
    }.trim()
    return InlineReplyPreview(text, items, total - items.size)
}
