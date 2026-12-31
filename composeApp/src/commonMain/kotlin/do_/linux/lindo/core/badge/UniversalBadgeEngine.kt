package do_.linux.lindo.core.badge
import do_.linux.lindo.core.copy.platformCopy

import androidx.compose.ui.graphics.Color
import do_.linux.lindo.core.model.BadgeType
import do_.linux.lindo.core.model.GrantedBadge
import do_.linux.lindo.core.site.LinuxDoSiteRules

object UniversalBadgeEngine {
    const val OFFICIAL_ICON_BASE = "https://cdn.ldstatic.com/svg-sprite/linux.do/icon/"
    private val whitespace = Regex("\\s+")
    private val validIconId = Regex("[a-zA-Z0-9_-]+")

    // LinuxDo uses these same tier colors in both light and dark schemes.
    fun badgeTierColor(type: BadgeType): Color = when (type) {
        BadgeType.GOLD -> Color(0xFFE7C300)
        BadgeType.SILVER -> Color(0xFFC0C0C0)
        BadgeType.BRONZE -> Color(0xFFCD7F32)
    }

    fun artworkUrl(badge: GrantedBadge): String? =
        badge.imageUrl?.takeIf { it.isNotBlank() }?.let(LinuxDoSiteRules::resolveUrl)
            ?: iconUrl(badge.icon)

    fun defaultIconUrl(badge: GrantedBadge): String {
        val n = badge.name
        val iconName = when {
            badge.id in 45..47 || n.contains(platformCopy("全年不落", "Quanh năm")) || n.contains(platformCopy("狂热", "sự cuồng tín")) || n.contains(platformCopy("迷人", "duyên dáng")) -> "far-eye"
            n.contains(platformCopy("受欢迎", "phổ biến")) || n.contains(platformCopy("喜爱", "thích")) || n.contains(platformCopy("感激", "biết ơn")) || n.contains(platformCopy("赞", "Thích")) || n.contains(platformCopy("秋波", "Ánh mắt mùa thu")) || n.contains(platformCopy("博爱", "tình huynh đệ")) -> "heart"
            n.contains(platformCopy("善解人意", "đồng cảm")) || n.contains(platformCopy("表情", "biểu hiện")) -> "face-smile"
            badge.id == 102 || n.contains(platformCopy("种子", "hạt giống")) -> "seedling"
            n.contains(platformCopy("阅读", "đọc")) || n.contains(platformCopy("读者", "người đọc")) -> "book-open-reader"
            n.contains(platformCopy("编辑", "Chỉnh sửa")) -> "pen"
            n.contains(platformCopy("链接", "Liên kết")) || n.contains(platformCopy("分享", "Chia sẻ")) -> "share-nodes"
            n.contains(platformCopy("解决方案", "giải pháp")) || n.contains(platformCopy("解答", "Trả lời")) -> "square-check"
            else -> "certificate"
        }
        return OFFICIAL_ICON_BASE + iconName + ".svg"
    }

    fun iconUrl(rawIcon: String?): String? {
        val tokens = rawIcon.orEmpty().trim().split(whitespace)
        val name = tokens.last().removePrefix("d-icon-").removePrefix("fa-")
        val prefix = when (tokens.first()) {
            "fab", "fa-brands" -> "fab-"
            "far", "fa-regular" -> "far-"
            else -> ""
        }
        if (!name.matches(validIconId)) return null
        return "$OFFICIAL_ICON_BASE$prefix$name.svg"
    }
}
