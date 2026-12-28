// @contract
// Owned state:    UI-scoped Compose remember/state (LinDoTokens, headers, badges, chips, PlatformWebLoginHost, GoogleAccountRingAvatar)
// Inputs/Events:  same package do_.linux.lindo.ui
// Forbidden:      adding business/network policy logic inside UI composables; keep <60KB bytecode per @Composable
// Log tag:        [ui.layout_primitives]
// Targeted test:  scripts/fast-verify.sh --compose-only

package do_.linux.lindo.ui.components
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.*
import do_.linux.lindo.ui.navigation.*
import do_.linux.lindo.ui.theme.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.connect.ScreenTrackEngine
import do_.linux.lindo.core.connect.UserPresenceService
import do_.linux.lindo.core.copy.*
import do_.linux.lindo.core.model.FlairInfo
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.compose.*
import do_.linux.lindo.core.site.LinuxDoEmojiCatalog
import do_.linux.lindo.ui.components.LinDoIcons
import lindo.composeapp.generated.resources.*
import do_.linux.lindo.ui.components.SmartAvatar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first

object LinDoTokens {
    val Display = 22.sp
    val Title = 18.sp
    val Headline = 17.sp
    val CompactHeadline = 15.5.sp
    val Body = 16.sp
    val Sub = 14.sp
    val Meta get() = 12.5.sp
    val Caption get() = 12.sp

    val RadiusXS = 6.dp
    val RadiusS = 10.dp
    val RadiusM = 14.dp
    val ShapeXS = RoundedCornerShape(RadiusXS)
    val ShapeS = RoundedCornerShape(RadiusS)
    val ShapeM = RoundedCornerShape(RadiusM)
    val ShapeFull = CircleShape

    val IconXS = 14.dp
    val IconS = 16.dp
    val IconM = 20.dp
    val IconL = 22.dp

    val PageHorizontalPadding = 16.dp
    val PageHeaderHeight = 48.dp
    val SettingRowHeight = 46.dp
}

@Composable
internal fun LinDoPageHeader(
    title: String,
    modifier: Modifier = Modifier,
    transparentBackground: Boolean = false,
    trailingContent: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {}
) {
    val palette = LocalPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(LinDoTokens.PageHeaderHeight)
            .then(if (transparentBackground) Modifier else Modifier.background(palette.cardSurface))
            .padding(horizontal = LinDoTokens.PageHorizontalPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontSize = LinDoTokens.Display,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.4).sp,
            color = palette.inkPrimary,
            modifier = Modifier.weight(1f)
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            content = trailingContent
        )
    }
    HorizontalDivider(
        thickness = 0.5.dp,
        color = if (transparentBackground) {
            palette.hairline.copy(alpha = if (palette.isDark) 0.78f else 0.85f)
        } else {
            palette.hairline
        }
    )
}

@Composable
internal fun LinDoSectionHeader(
    title: String,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = LinDoTokens.PageHorizontalPadding,
                end = LinDoTokens.PageHorizontalPadding,
                top = 18.dp,
                bottom = 8.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontSize = LinDoTokens.Title,
            fontWeight = FontWeight.Bold,
            color = palette.inkPrimary,
            modifier = Modifier.weight(1f)
        )
        if (!actionLabel.isNullOrBlank()) {
            Row(
                modifier = if (onActionClick != null) Modifier.clickable(onClick = onActionClick) else Modifier,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = actionLabel,
                    fontSize = LinDoTokens.Meta,
                    color = palette.inkTertiary
                )
                Icon(
                    imageVector = LinDoIcons.ChevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(LinDoTokens.IconXS),
                    tint = palette.inkTertiary
                )
            }
        }
    }
}

internal fun resolveOfficialCategoryVisual(
    categoryName: String,
    fallbackColor: Color? = null,
    iconNameOverride: String? = null,
    restrictedOverride: Boolean? = null
): Triple<ImageVector, Color, Boolean> {
    val trimmed = categoryName.trim()
    val base = trimmed.substringBefore(",").trim()
    val iconKey = (iconNameOverride ?: LinuxDoRepository.resolveCategoryIconName(trimmed)).orEmpty().lowercase()

    val iconAndOfficialColor: Pair<ImageVector, Color> = when {
        iconKey == "code" || base.contains(platformCopy("开发", "phát triển")) -> LinDoIcons.FaCode to Color(0xFF32C3C3)
        iconKey == "droplet" || base.contains(platformCopy("搞七", "Làm bảy")) || base.contains(platformCopy("日常", "hàng ngày")) -> LinDoIcons.FaDroplet to Color(0xFF3AB54A)
        iconKey == "piggy-bank" || base.contains(platformCopy("福利", "phúc lợi")) || base.contains(platformCopy("羊毛", "len")) -> LinDoIcons.FaPiggyBank to Color(0xFFE45735)
        iconKey == "square-share-nodes" || base.contains(platformCopy("资源荟萃", "Thu thập tài nguyên")) -> LinDoIcons.FaShareNodes to Color(0xFF12A89D)
        iconKey == "hard-drive" || base.contains(platformCopy("网盘", "Kho đám mây")) -> LinDoIcons.FaHardDrive to Color(0xFF16B176)
        iconKey == "book" || base.contains(platformCopy("文档", "Tài liệu")) -> LinDoIcons.FaBook to Color(0xFF9CB6C4)
        iconKey == "briefcase" || base.contains(platformCopy("非我", "Không phải tôi")) || base.contains(platformCopy("招聘", "tuyển dụng")) -> LinDoIcons.FaBriefcase to Color(0xFFA8C6FE)
        iconKey == "book-open-reader" || base.contains(platformCopy("读书", "đọc sách")) -> LinDoIcons.FaBookOpenReader to Color(0xFFE0D900)
        iconKey == "newspaper" || base.contains(platformCopy("快讯", "Tin tức")) || base.contains(platformCopy("前沿", "biên giới")) -> LinDoIcons.FaNewspaper to Color(0xFFBB8FCE)
        iconKey == "rss" || base.contains(platformCopy("记忆", "ký ức")) -> LinDoIcons.FaRss to Color(0xFFF7941D)
        iconKey == "seedling" || base.contains(platformCopy("国产", "Trong nước")) -> LinDoIcons.FaSeedling to Color(0xFFD12C25)
        iconKey == "hurricane" || base.contains(platformCopy("虫洞", "lỗ sâu đục")) || base.contains(platformCopy("广场", "Kho")) -> LinDoIcons.FaHurricane to Color(0xFFFF00F7)
        iconKey == "comments" || base.contains(platformCopy("运营", "hoạt động")) || base.contains(platformCopy("反馈", "phản hồi")) -> LinDoIcons.FaComments to Color(0xFF808281)
        iconKey == "bullhorn" || base.contains(platformCopy("公告", "Thông báo")) -> LinDoIcons.FaBullhorn to Color(0xFFF1592A)
        iconKey == "award" || base.contains(platformCopy("悬赏", "Tiền thưởng")) -> LinDoIcons.FaAward to Color(0xFFC4B512)
        iconKey == "users" || base.contains(platformCopy("活动", "Hoạt động")) -> LinDoIcons.FaUsers to Color(0xFF38571A)
        iconKey == "clone" || base.contains(platformCopy("模板", "mẫu")) -> LinDoIcons.FaClone to Color(0xFF04A407)
        iconKey == "store" || base.contains(platformCopy("跳蚤", "bọ chét")) || base.contains(platformCopy("市场", "thị trường")) -> LinDoIcons.FaStore to Color(0xFFED207B)
        iconKey == "rocket" || base.contains(platformCopy("扬帆", "cánh buồm")) || base.contains(platformCopy("起航", "ra khơi")) -> LinDoIcons.FaRocket to Color(0xFFF7941D)
        iconKey == "coins" || base.contains(platformCopy("积分", "Điểm")) || base.contains(platformCopy("乐园", "thiên đường")) -> LinDoIcons.FaCoins to Color(0xFFE0D900)
        iconKey == "lightbulb" || base.contains(platformCopy("孵化", "nở")) -> LinDoIcons.FaLightbulb to Color(0xFFF7941D)
        iconKey == "water" || base.contains(platformCopy("深海", "biển sâu")) || base.contains(platformCopy("幽域", "thế giới địa ngục")) -> LinDoIcons.FaWater to Color(0xFF12A89D)
        else -> LinDoIcons.FaCode to (fallbackColor ?: Color(0xFF32C3C3))
    }

    val isRestricted = restrictedOverride ?: LinuxDoRepository.isCategoryRestricted(trimmed)
    return Triple(iconAndOfficialColor.first, iconAndOfficialColor.second, isRestricted)
}

internal fun resolveOfficialTagVisual(tagName: String): Pair<ImageVector, Color>? {
    val clean = tagName.trim().removePrefix("#").trim()
    val lower = clean.lowercase()
    return when {
        clean == platformCopy("纯水", "nước tinh khiết") || clean.contains(platformCopy("水", "nước")) -> LinDoIcons.FaFaucet to Color(0xFFF7941D)
        clean == platformCopy("快问快答", "Câu hỏi và câu trả lời nhanh") || clean.contains(platformCopy("问答", "Hỏi đáp")) || clean.contains(platformCopy("求助", "Yêu cầu giúp đỡ")) -> LinDoIcons.FaCircleQuestion to Color(0xFF32C3C3)
        clean == platformCopy("人工智能", "trí tuệ nhân tạo") || lower in setOf("ai", "chatgpt", "claude", "claudecode", "gemini", "openai", "deepseek", "codex", "cursor", "mcp") ->
            LinDoIcons.FaRobot to Color(0xFFA8C6FE)
        clean == platformCopy("公告", "Thông báo") || clean.contains(platformCopy("站务", "Dịch vụ nhà ga")) -> LinDoIcons.FaBullhorn to Color(0xFFF1592A)
        clean == platformCopy("原创", "Bản gốc") -> LinDoIcons.FaFeatherPointed to Color(0xFF3AB54A)
        clean == platformCopy("抽奖", "Xổ số") || clean.contains(platformCopy("福利", "phúc lợi")) || clean.contains(platformCopy("公益", "phúc lợi công cộng")) || clean.contains(platformCopy("羊毛", "len")) ->
            LinDoIcons.FaGift to Color(0xFFE45735)
        clean == platformCopy("精华神帖", "Bản chất của ghi chú của Thiên Chúa") || clean.contains(platformCopy("精华", "Tinh chất")) -> LinDoIcons.FaFire to Color(0xFFF59E0B)
        clean == platformCopy("集中帖", "Bài viết tập trung") || clean.contains(platformCopy("合集", "Bộ sưu tập")) -> LinDoIcons.FaLayerGroup to Color(0xFF12A89D)
        clean == platformCopy("树洞", "hố cây") || clean == platformCopy("情感", "cảm xúc") || clean == platformCopy("病友", "bệnh nhân") -> LinDoIcons.FaTree to Color(0xFF16B176)
        clean.contains(platformCopy("网盘", "Kho đám mây")) || clean.contains(platformCopy("夸克", "quark")) || clean.contains(platformCopy("云盘", "đĩa đám mây")) -> LinDoIcons.FaCloud to Color(0xFF38BDF8)
        clean == platformCopy("软件开发", "phát triển phần mềm") || clean == platformCopy("配置优化", "Tối ưu hóa cấu hình") || clean.contains(platformCopy("开源", "Nguồn mở")) || clean == platformCopy("教程", "Hướng dẫn") || clean == platformCopy("软件调试", "Gỡ lỗi phần mềm") || lower == "linux" ->
            LinDoIcons.FaCode to Color(0xFF32C3C3)
        clean == platformCopy("网络安全", "an ninh mạng") -> LinDoIcons.FaShieldHalved to Color(0xFF10B981)
        lower in setOf("vps", "nas", "pt", "docker") || clean.contains(platformCopy("服务", "dịch vụ")) -> LinDoIcons.FaServer to Color(0xFF60A5FA)
        clean in setOf(platformCopy("影视", "Phim và truyền hình"), platformCopy("电影", "phim"), platformCopy("动漫", "phim hoạt hình")) -> LinDoIcons.FaFilm to Color(0xFFBB8FCE)
        clean == platformCopy("游戏", "trò chơi") -> LinDoIcons.FaGamepad to Color(0xFFF472B6)
        clean in setOf(platformCopy("读书", "đọc sách"), platformCopy("书籍", "sách")) -> LinDoIcons.FaBook to Color(0xFFE0D900)
        clean in setOf(platformCopy("职场", "nơi làm việc"), platformCopy("求职", "Đang tìm kiếm một công việc")) -> LinDoIcons.FaBriefcase to Color(0xFFA8C6FE)
        clean == platformCopy("金融经济", "kinh tế tài chính") || lower == "aff" -> LinDoIcons.FaCoins to Color(0xFFFADB14)
        else -> null
    }
}

@Composable
internal fun LinDoCategoryLabel(
    name: String,
    dotColor: Color,
    dotSize: Dp = 13.dp
) {
    val palette = LocalPalette.current
    val normalizedName = remember(name) {
        name.replace(Regex(",\\s*"), " · ").trim()
    }
    val (categoryIcon, officialColor, isRestricted) = remember(name, dotColor) {
        resolveOfficialCategoryVisual(name, fallbackColor = dotColor)
    }
    val iconSize = if (dotSize < 10.dp) 12.5.dp else dotSize
    Row(
        modifier = Modifier.height(22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = categoryIcon,
            contentDescription = null,
            modifier = Modifier.size(iconSize),
            tint = officialColor
        )
        if (isRestricted) {
            Icon(
                imageVector = LinDoIcons.FaLock,
                contentDescription = LinDoFeedCopy.RESTRICTED_CATEGORY_DESC.text,
                modifier = Modifier.size(iconSize * 0.85f),
                tint = palette.inkSecondary
            )
        }
        Text(
            text = normalizedName,
            fontSize = 12.5.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Normal,
            color = if (palette.isLightweight) palette.inkTertiary else palette.inkSecondary,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
internal fun LinDoTopicTagBadge(
    tag: String,
    onClick: (() -> Unit)? = null
) {
    val palette = LocalPalette.current
    val cleanTag = remember(tag) { tag.trim().removePrefix("#").trim() }
    val tagVisual = remember(cleanTag) { resolveOfficialTagVisual(cleanTag) }
    val chipBg = if (palette.isLightweight) Color.Transparent else if (palette.isDark) Color(0xFF2B2D31) else palette.tonalPill
    val chipShape = if (palette.isLightweight) RectangleShape else RoundedCornerShape(4.dp)
    Row(
        modifier = Modifier
            .height(22.dp)
            .clip(chipShape)
            .background(chipBg)
            .then(if (palette.isLightweight) Modifier.border(0.75.dp, palette.hairline, chipShape) else Modifier)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (tagVisual != null) {
            Icon(
                imageVector = tagVisual.first,
                contentDescription = null,
                modifier = Modifier.size(11.dp),
                tint = tagVisual.second
            )
        } else {
            Icon(
                imageVector = LinDoIcons.FaTag,
                contentDescription = null,
                modifier = Modifier.size(9.5.dp),
                tint = palette.inkTertiary
            )
        }
        Text(
            text = cleanTag,
            fontSize = 11.5.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Normal,
            color = if (palette.isLightweight) palette.inkTertiary else palette.inkSecondary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun LinDoStatItem(
    icon: ImageVector,
    text: String
) {
    val palette = LocalPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(LinDoTokens.IconXS),
            tint = palette.inkTertiary
        )
        Text(
            text = text,
            fontSize = LinDoTokens.Meta,
            fontWeight = FontWeight.Normal,
            color = palette.inkTertiary,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
internal fun LinDoTagChip(
    name: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = LocalPalette.current
    val cleanTag = remember(name) { name.trim().removePrefix("#").trim() }
    val tagVisual = remember(cleanTag) { resolveOfficialTagVisual(cleanTag) }
    Row(
        modifier = modifier
            .heightIn(min = 46.dp)
            .clip(RoundedCornerShape(10.dp))
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (tagVisual != null) {
            Icon(
                imageVector = tagVisual.first,
                contentDescription = null,
                modifier = Modifier.size(13.5.dp),
                tint = tagVisual.second
            )
        } else {
            Icon(
                imageVector = LinDoIcons.FaTag,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
                tint = palette.inkTertiary
            )
        }
        Text(
            text = cleanTag,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            color = palette.inkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
internal fun LinDoGroupHeader(text: String) {
    val palette = LocalPalette.current
    Text(
        text = text,
        fontSize = LinDoTokens.Meta,
        fontWeight = FontWeight.Medium,
        color = palette.inkTertiary,
        modifier = Modifier.padding(
            start = LinDoTokens.PageHorizontalPadding,
            end = LinDoTokens.PageHorizontalPadding,
            top = 10.dp,
            bottom = 4.dp
        )
    )
}

@Composable
internal fun LinDoSettingRow(
    icon: ImageVector,
    title: String,
    value: String? = null,
    valueColor: Color? = null,
    valueFontWeight: FontWeight? = null,
    info: String? = null,
    showDivider: Boolean = true,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    val palette = LocalPalette.current
    val animations = !palette.isLightweight && LocalLinDoAnimations.current
    var infoOpen by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = LinDoTokens.SettingRowHeight)
                .let {
                    if (onClick != null) {
                        it.pointerHoverIcon(PointerIcon.Hand).rowClickable(role = Role.Button, onClick = onClick)
                    } else {
                        it
                    }
                }
                .padding(horizontal = LinDoTokens.PageHorizontalPadding, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(LinDoTokens.IconM),
                tint = palette.inkSecondary
            )
            Spacer(modifier = Modifier.width(14.dp))
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Normal,
                color = palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (trailing != null) {
                Spacer(modifier = Modifier.width(8.dp))
                Row(
                    modifier = Modifier.widthIn(max = 176.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    trailing()
                }
            } else {
                if (!value.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = value,
                        fontSize = 13.sp,
                        fontWeight = valueFontWeight ?: FontWeight.Normal,
                        color = valueColor ?: palette.inkTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 148.dp)
                    )
                }
                if (!info.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable(
                                role = Role.Button,
                                onClickLabel = if (infoOpen) platformCopy("收起说明", "Thu gọn giải thích") else platformCopy("查看说明", "Xem giải thích")
                            ) { infoOpen = !infoOpen }
                            .semantics { contentDescription = platformCopy("查看「$title」说明", "Xem giải thích \\\"$title\\\"") },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = LinDoIcons.InfoCircle,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = if (infoOpen) palette.activeChipText else palette.inkTertiary
                        )
                    }
                }
                if (!value.isNullOrBlank() || !info.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Icon(
                    imageVector = LinDoIcons.ChevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(LinDoTokens.IconXS),
                    tint = palette.inkTertiary
                )
            }
        }
        if (!info.isNullOrBlank()) {
            AnimatedVisibility(
                visible = infoOpen,
                enter = if (animations) expandVertically(expandFrom = Alignment.Top) + fadeIn() else EnterTransition.None,
                exit = if (animations) shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut() else ExitTransition.None
            ) {
                Text(
                    text = info,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = palette.inkSecondary,
                    modifier = Modifier.padding(
                        start = 50.dp,
                        end = LinDoTokens.PageHorizontalPadding,
                        bottom = 10.dp
                    )
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 50.dp, end = LinDoTokens.PageHorizontalPadding),
                thickness = 0.5.dp,
                color = palette.hairline
            )
        }
    }
}

@Composable
internal fun LinDoPageTopBar(
    title: String,
    onBack: () -> Unit,
    subtitle: String? = null,
    navigationIcon: ImageVector = LinDoIcons.ArrowLeft,
    backButtonTestTag: String? = null,
    titleLeading: (@Composable () -> Unit)? = null,
    onTitleClick: (() -> Unit)? = null,
    trailingContent: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {}
) {
    val palette = LocalPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .frostedTopBarGlass(palette)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(start = 4.dp, end = 12.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = if (backButtonTestTag != null) Modifier.testTag(backButtonTestTag) else Modifier
            ) {
                Icon(
                    imageVector = navigationIcon,
                    contentDescription = LinDoCommonCopy.BACK.text,
                    modifier = Modifier.size(20.dp),
                    tint = palette.inkPrimary
                )
            }
            Spacer(modifier = Modifier.width(2.dp))
            if (titleLeading != null) {
                titleLeading()
                Spacer(Modifier.width(10.dp))
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .then(
                        if (onTitleClick != null) {
                            Modifier.clickable(onClickLabel = platformCopy("查看 $title", "Xem $title"), onClick = onTitleClick)
                        } else {
                            Modifier
                        }
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        fontSize = 12.sp,
                        color = palette.inkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                content = trailingContent
            )
        }
        HorizontalDivider(
            thickness = 0.5.dp,
            color = palette.hairline.copy(alpha = if (palette.isDark) 0.78f else 0.85f)
        )
    }
}

/**
 * 原生平台内置 WebView 登录宿主桥接器
 */
object PlatformWebLoginHost {
    var webLoginRenderer: (@Composable (
        initialUrl: String,
        onDismiss: () -> Unit,
        onLoginSuccess: () -> Unit,
        onOriginReachedWithoutChallenge: () -> Unit
    ) -> Unit)? = null

    @Volatile
    private var pendingOneShotForceRefresh: Boolean = false

    fun armOneShotForceRefresh(allowed: Boolean) {
        pendingOneShotForceRefresh = allowed
    }

    fun consumeOneShotForceRefresh(isVerificationFlow: Boolean): Boolean {
        val armed = pendingOneShotForceRefresh
        pendingOneShotForceRefresh = false
        return isVerificationFlow && armed
    }

    fun peekOneShotForceRefreshForTest(): Boolean = pendingOneShotForceRefresh

    fun resetForTest() {
        pendingOneShotForceRefresh = false
    }
}

internal fun formatSiteVerifyStatusLabel(
    isVerifying: Boolean,
    attentionNeeded: Boolean,
    lastVerifiedAtMs: Long?,
    nowMs: Long = System.currentTimeMillis()
): String = when {
    isVerifying -> platformCopy("校验中…", "Đang xác minh…")
    attentionNeeded -> platformCopy("待验证", "Chờ xác minh")
    lastVerifiedAtMs != null -> {
        val elapsedMs = (nowMs - lastVerifiedAtMs).coerceAtLeast(0L)
        when {
            elapsedMs < 60_000L -> platformCopy("刚刚已验证", "Vừa xác minh")
            elapsedMs < 60L * 60_000L -> platformCopy("${(elapsedMs / 60_000L).coerceAtLeast(1L)} 分钟前已验证", "Đã xác minh ${(elapsedMs / 60_000L).coerceAtLeast(1L)} phút trước")
            else -> platformCopy("刷新验证票据", "Làm mới vé xác minh")
        }
    }
    else -> platformCopy("刷新验证票据", "Làm mới vé xác minh")
}

/**
 * Linux.do 标志性黑·白·琥珀金三色立体微徽章（与桌面玻璃拟态启动图标同源）
 */
@Composable
internal fun GeminiSparkleIcon(
    size: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val r = this.size.minDimension / 2f
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        // 外圈亮瓷白描边底
        drawCircle(
            color = Color(0xFFE4E4E7),
            radius = r,
            center = center
        )
        val innerR = r * 0.88f
        val clipPath = Path().apply {
            addOval(
                androidx.compose.ui.geometry.Rect(
                    left = center.x - innerR,
                    top = center.y - innerR,
                    right = center.x + innerR,
                    bottom = center.y + innerR
                )
            )
        }
        val d = innerR * 2f
        val topY = center.y - innerR
        val b1 = d * 0.32f
        val b2 = d * 0.36f
        val b3 = d - b1 - b2
        drawContext.canvas.save()
        drawContext.canvas.clipPath(clipPath)
        // 顶部曜石黑
        drawRect(
            color = Color(0xFF141417),
            topLeft = Offset(center.x - innerR, topY),
            size = Size(d, b1)
        )
        // 中部晶透白
        drawRect(
            color = Color(0xFFFFFFFF),
            topLeft = Offset(center.x - innerR, topY + b1),
            size = Size(d, b2)
        )
        // 底部琥珀金
        drawRect(
            color = Color(0xFFFFB003),
            topLeft = Offset(center.x - innerR, topY + b1 + b2),
            size = Size(d, b3)
        )
        drawContext.canvas.restore()
    }
}

/**
 * 纯净圆角用户头像（移除外围 Linux.do 双色圆环，保持清爽现代全尺寸圆形裁切与 0.5dp 微描边）
 */
@Composable
internal fun GoogleAccountRingAvatar(
    letter: String = "L",
    username: String = letter,
    avatarUrl: String? = null,
    avatarSize: Dp = 76.dp,
    strokeWidth: Dp = 0.5.dp,
    onClick: (() -> Unit)? = null,
    animatedAvatar: String? = null,
    primaryGroupName: String? = null,
    flair: FlairInfo? = null
) {
    val palette = LocalPalette.current
    val resolvedUsername = username.trim().ifBlank { letter.trim().ifBlank { "L" } }
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val isSquareAvatar = SpecialUserGroup.fromGroupName(primaryGroupName).usesMerchantBadgeStyle
    Box(
        modifier = Modifier.size(avatarSize).let { base ->
            if (onClick != null) {
                base
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick
                    )
                    .drawBehind {
                        if (isHovered || isPressed) {
                            val ringAlpha = if (isPressed) 0.34f else 0.22f
                            val ringStroke = 2.dp.toPx()
                            if (isSquareAvatar) {
                                val r = (size.minDimension * 0.22f).coerceIn(5.dp.toPx(), 12.dp.toPx())
                                drawRoundRect(
                                    color = palette.inkPrimary.copy(alpha = ringAlpha),
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r),
                                    style = Stroke(width = ringStroke)
                                )
                            } else {
                                drawCircle(
                                    color = palette.inkPrimary.copy(alpha = ringAlpha),
                                    radius = size.minDimension / 2f - ringStroke * 0.25f,
                                    style = Stroke(width = ringStroke)
                                )
                            }
                        }
                    }
            } else {
                base
            }
        },
        contentAlignment = Alignment.Center
    ) {
        SmartAvatar(
            username = resolvedUsername,
            avatarTemplate = avatarUrl,
            animatedAvatar = animatedAvatar,
            primaryGroupName = primaryGroupName,
            size = avatarSize,
            flair = flair,
            enableAnimations = LocalLinDoHeavyEffects.current
        )
    }
}

internal val lindoSingletonImageLoaderConfigured = java.util.concurrent.atomic.AtomicBoolean(false)

@Suppress("unused")
internal val lindoCoreSingletonStatesWarmedUp: Boolean = run {
    // Eagerly initialize all singleton Compose State holders in GlobalSnapshot before any UI
    // Recomposer or background Dispatchers.IO coroutine starts, preventing Snapshot.kt:2108 races
    // when a singleton object (<clinit>) would otherwise be first loaded mid-recomposition.
    LinuxDoEmojiCatalog.catalogVersion
    LinuxDoRepository.readTopicsVersion
    LinuxDoRepository.categoryCatalogVersion
    UserPresenceService.isForegroundState
    ScreenTrackEngine.sessionTopicsEntered
    androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
    true
}

