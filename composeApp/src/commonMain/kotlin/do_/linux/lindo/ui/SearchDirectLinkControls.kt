package do_.linux.lindo.ui
import do_.linux.lindo.core.copy.platformCopy

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.copy.LinDoCommonCopy
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.site.PastedLinuxDoLinkTarget
import do_.linux.lindo.ui.components.LinDoIcons
import kotlinx.coroutines.CancellationException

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
