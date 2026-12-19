package do_.linux.lindo.ui
import do_.linux.lindo.core.copy.platformCopy

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import do_.linux.lindo.core.copy.LinDoCommonCopy
import do_.linux.lindo.core.model.CommunitySearchResult
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.network.UserApiKeyAuthManager
import do_.linux.lindo.core.render.DiscourseAstParser
import do_.linux.lindo.core.site.PastedLinuxDoLinkTarget
import do_.linux.lindo.ui.components.LinDoIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private const val LAST_FLOOR_SENTINEL = 999_999

/** 预览未就绪 / 加载失败时，与普通搜索结果同版式的占位标题。 */
internal fun formatSearchDirectTopicLinkTitle(target: PastedLinuxDoLinkTarget): String = when (target) {
    is PastedLinuxDoLinkTarget.Topic -> {
        val floorSuffix = when {
            target.postNumber == 999_999 -> platformCopy(" · 末楼", " · tầng cuối")
            target.postNumber != null && target.postNumber > 1 -> platformCopy(" · 第 ${target.postNumber} 楼", " · tầng ${target.postNumber}")
            else -> ""
        }
        platformCopy("直达帖子 #${target.topicId}$floorSuffix", "Truy cập thẳng bài #${target.topicId}$floorSuffix")
    }
    is PastedLinuxDoLinkTarget.Post -> platformCopy("直达楼层短链 #${target.postId}", "Truy cập thẳng link ngắn tầng #${target.postId}")
}

private fun PastedLinuxDoLinkTarget.previewKey(ownerScope: String): String = when (this) {
    is PastedLinuxDoLinkTarget.Topic -> "$ownerScope|t:$topicId:${postNumber ?: 1}"
    is PastedLinuxDoLinkTarget.Post -> "$ownerScope|p:$postId"
}

/**
 * 粘贴帖子链接的后台预览缓存：仅以 `Discourse-Background: true` 静默读取，失败不弹验证、不提示，
 * 同一链接在本次进程内只请求一次。
 */
internal object SearchDirectLinkPreviewCache {
    private const val MAX_ENTRIES = 48
    private val entries = object : LinkedHashMap<String, CommunitySearchResult>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CommunitySearchResult>?): Boolean =
            size > MAX_ENTRIES
    }

    @Synchronized
    fun get(key: String): CommunitySearchResult? = entries[key]

    @Synchronized
    fun put(key: String, value: CommunitySearchResult) {
        entries[key] = value
    }

    @Synchronized
    fun clear() = entries.clear()
}

private fun cookedToSearchBlurb(cooked: String): String =
    runCatching { DiscourseAstParser.stripHtmlTags(cooked) }.getOrDefault("")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(220)

internal suspend fun loadSearchDirectLinkPreview(target: PastedLinuxDoLinkTarget.Topic): CommunitySearchResult? {
    val floor = target.postNumber?.takeIf { it > 1 && it != LAST_FLOOR_SENTINEL }
    val detail = try {
        LinuxDoRepository.fetchTopicDetail(
            topicId = target.topicId,
            trackVisit = false,
            targetPostNumber = floor,
            background = true
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        return null
    }
    if (detail.unavailable || detail.loadError != null || detail.title.isBlank()) return null
    val post = floor?.let { n -> detail.posts.firstOrNull { it.postNumber == n } }
        ?: detail.posts.firstOrNull { it.postNumber == 1 }
        ?: detail.posts.firstOrNull()
    val username = post?.username?.takeIf { it.isNotBlank() }
        ?: detail.originalPosterUsername.orEmpty()
    val avatar = post?.avatarTemplate?.takeIf { it.isNotBlank() }
        ?: detail.originalPosterAvatarTemplate.orEmpty()
    return CommunitySearchResult(
        topicId = target.topicId,
        postNumber = post?.postNumber ?: 1,
        title = detail.title,
        blurb = post?.cookedHtml?.let(::cookedToSearchBlurb).orEmpty(),
        username = username,
        avatarTemplate = avatar,
        createdAtText = post?.createdAtText.orEmpty(),
        categoryName = detail.categoryName,
        categoryColorHex = detail.categoryColorHex,
        likeCount = post?.likeCount ?: detail.likeCount,
        postsCount = detail.postsCount,
        visited = (detail.lastReadPostNumber ?: 0) > 0
    )
}

/**
 * 粘贴的 linux.do 帖子链接：渲染为与普通搜索结果完全一致的帖子行（头像、作者、楼层、时间、版块、标题、摘要、互动数），
 * 后台静默加载帖子信息；加载中或失败时以同版式占位，点击即直达。
 */
@Composable
internal fun SearchDirectTopicLinkCard(
    target: PastedLinuxDoLinkTarget,
    resolving: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag("search_direct_topic_link")
            .clip(shape)
            .background(palette.subtleSurface)
            .border(0.6.dp, palette.hairline, shape)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(enabled = !resolving, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(palette.activeChipBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = LinDoIcons.Link,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = palette.activeChipText
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = formatSearchDirectTopicLinkTitle(target),
                fontSize = 13.8.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = target.matchedUrl,
                fontSize = 11.5.sp,
                color = palette.inkTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(palette.cardSurface)
                .border(0.5.dp, palette.hairline, CircleShape)
                .padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = if (resolving) platformCopy("解析中…", "Đang phân tích…") else platformCopy("回车直达", "Enter để truy cập"),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = palette.activeChipText,
                maxLines = 1
            )
            Icon(
                imageVector = LinDoIcons.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
                tint = palette.activeChipText
            )
        }
    }

    val rowModifier = modifier
        .testTag("search_direct_topic_link")
        .alpha(if (resolving) 0.6f else 1f)
    val loaded = preview
    if (loaded != null) {
        GlobalSearchResultRow(
            item = loaded,
            opened = loaded.visited,
            onClick = onClick,
            enabled = !resolving,
            modifier = rowModifier
        )
        return
    }

    val fallback = CommunitySearchResult(
        topicId = (target as? PastedLinuxDoLinkTarget.Topic)?.topicId ?: 0,
        postNumber = 1,
        title = formatSearchDirectTopicLinkTitle(target),
        blurb = target.matchedUrl,
        username = "",
        categoryName = "",
        postsCount = 1
    )
    GlobalSearchResultRow(
        item = fallback,
        opened = false,
        onClick = onClick,
        enabled = !resolving,
        modifier = rowModifier,
        avatarOverride = {
            if (loading) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(palette.subtleSurface)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(palette.subtleSurface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = LinDoIcons.Link,
                        contentDescription = null,
                        modifier = Modifier.size(13.dp),
                        tint = palette.inkTertiary
                    )
                }
            }
        },
        blurbOverride = if (loading) {
            {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.72f)
                        .height(12.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(palette.subtleSurface)
                )
            }
        } else null
    )
}

internal suspend fun resolvePastedSearchPostPermalink(
    postId: Int,
    onResolved: (Int, String, Int?) -> Unit,
    onFailed: (String) -> Unit
) {
    try {
        val loc = LinuxDoRepository.fetchPostLocationById(postId)
        if (loc != null && loc.first > 0) {
            onResolved(
                loc.first,
                LinDoCommonCopy.TOPIC_NUMBER_FALLBACK.format(loc.first),
                loc.second
            )
        } else {
            onFailed(platformCopy("未能解析楼层短链 #$postId，请检查链接是否有效", "Không phân tích được link ngắn tầng #$postId, hãy kiểm tra liên kết có hợp lệ không"))
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (err: Exception) {
        onFailed(err.message ?: platformCopy("解析楼层短链 #$postId 失败，请稍后重试", "Phân tích link ngắn tầng #$postId thất bại, vui lòng thử lại sau"))
    }
}
