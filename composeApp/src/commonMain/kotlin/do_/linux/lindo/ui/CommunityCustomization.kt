package do_.linux.lindo.ui
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.components.*
import do_.linux.lindo.ui.navigation.*
import do_.linux.lindo.ui.theme.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import do_.linux.lindo.core.copy.LinDoFeedCopy
import do_.linux.lindo.core.links.PlatformAndroidSystemSettings
import do_.linux.lindo.core.model.TopicDetailModel
import do_.linux.lindo.core.model.TopicRepliesFilterMode
import do_.linux.lindo.core.model.TopicSummary
import do_.linux.lindo.ui.components.LinDoIcons
import kotlin.math.roundToInt

internal enum class NavigationItem(val tab: MainTab?) {
    HOME(MainTab.HOME), DISCOVER(MainTab.DISCOVER), PUBLISH(null), MESSAGES(MainTab.MESSAGES), PROFILE(MainTab.PROFILE);

    val label: String get() = tab?.title ?: platformCopy("发布", "Đăng bài")

    companion object {
        fun restore(raw: String?): List<NavigationItem> {
            val saved = raw.orEmpty().split(',').mapNotNull { id -> entries.find { it.name == id } }
            return (saved + entries).distinct()
        }
    }
}

internal enum class DiscoverSection(val key: String, val label: String) {
    HOT_TOPICS("hot-topics", platformCopy("热门话题", "Chủ đề nổi bật")),
    CATEGORIES("categories", LinDoFeedCopy.SECTION_COMMUNITY_CATEGORIES.text),
    TAGS("tags", LinDoFeedCopy.SECTION_POPULAR_TAGS.text),
    ECOSYSTEM("ecosystem", LinDoFeedCopy.SECTION_OFFICIAL_ECOSYSTEM.text);

    val icon: ImageVector
        get() = when (this) {
            HOT_TOPICS -> LinDoIcons.Flame
            CATEGORIES -> LinDoIcons.AppsGrid
            TAGS -> LinDoIcons.FaTag
            ECOSYSTEM -> LinDoIcons.Sparkles
        }

    companion object {
        fun restore(raw: String?): List<DiscoverSection> {
            val saved = raw.orEmpty()
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .mapNotNull { id ->
                    entries.find {
                        it.name.equals(id, ignoreCase = true) || it.key.equals(id, ignoreCase = true)
                    }
                }
            return (saved + entries).distinct()
        }

        fun serialize(order: List<DiscoverSection>): String =
            (order + entries).distinct().joinToString(",") { it.name }
    }
}

internal fun normalizeReaderFontFamily(raw: String?): String = when (raw?.trim()?.lowercase()) {
    "serif" -> "serif"
    "mono" -> "mono"
    else -> "sans"
}

internal fun normalizeReaderFontStep(step: Int): Int = step.coerceIn(-2, 6)

internal fun normalizeReaderWidthMode(raw: String?): String = when (raw?.trim()?.lowercase()) {
    "narrow" -> "narrow"
    "wide" -> "wide"
    "full" -> "full"
    else -> "standard"
}

enum class LinDoColorSchemePreset(
    val key: String,
    val label: String,
    val description: String,
    val lightSwatch: Color,
    val darkSwatch: Color
) {
    LINDO_DEFAULT(
        key = "lindo_default",
        label = platformCopy("Lindo 默认", "Mặc định Lindo"),
        description = platformCopy("温润白瓷浅色与沉静深蓝黑夜色（默认）", "Trắng sứ dịu nhẹ ban ngày và xanh đêm sâu lắng (mặc định)"),
        lightSwatch = Color(0xFFF4F6F8),
        darkSwatch = Color(0xFF101217)
    ),
    LINUXDO_WEB(
        key = "linuxdo_web",
        label = platformCopy("官方网页版", "Bản web chính thức"),
        description = platformCopy("严格对标 Linux.do 官网亮白与柔和炭灰阶（不死黑、不刺眼）", "Theo sát tông trắng sáng và xám than dịu của Linux.do (không đen gắt, không chói mắt)"),
        lightSwatch = Color(0xFFFFFFFF),
        darkSwatch = Color(0xFF222222)
    ),
    SOFT_CHARCOAL(
        key = "soft_charcoal",
        label = platformCopy("柔和深灰", "Xám đậm dịu"),
        description = platformCopy("低眩光温和蓝灰层级（对标 GitHub Dark Dimmed 长时间护眼阅读）", "Phân tầng xanh xám dịu, chống chói (theo GitHub Dark Dimmed, tốt cho đọc lâu)"),
        lightSwatch = Color(0xFFF2F4F7),
        darkSwatch = Color(0xFF1C2128)
    );

    companion object {
        fun fromKey(raw: String?): LinDoColorSchemePreset = when (raw?.trim()?.lowercase()) {
            "linuxdo_web" -> LINUXDO_WEB
            "soft_charcoal" -> SOFT_CHARCOAL
            else -> LINDO_DEFAULT
        }
    }
}

internal fun normalizeReaderPaperMode(raw: String?): String = when (raw?.trim()?.lowercase()) {
    "light" -> "light"
    "sepia" -> "sepia"
    "dark" -> "dark"
    else -> "theme"
}

internal enum class DefaultFeedSortOption(
    val prefKey: String,
    val label: String,
    val requiresAuth: Boolean = false
) {
    LATEST("latest", platformCopy("动态", "năng động")),
    HOT("hot", platformCopy("热门", "phổ biến")),
    NEW("new", platformCopy("新帖", "bài đăng mới"), requiresAuth = true),
    UNREAD("unread", platformCopy("未读", "Chưa đọc"), requiresAuth = true),
    FOLLOW("follow", platformCopy("关注", "Theo dõi"), requiresAuth = true);

    companion object {
        fun fromKey(raw: String?): DefaultFeedSortOption {
            val clean = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.prefKey == clean } ?: LATEST
        }

        fun normalizeKey(raw: String?): String = fromKey(raw).prefKey
    }
}

internal fun resolveInitialFeedSortKey(prefKey: String?, isAuthorized: Boolean): String {
    val opt = DefaultFeedSortOption.fromKey(prefKey)
    return if (opt.requiresAuth && !isAuthorized) DefaultFeedSortOption.LATEST.prefKey else opt.prefKey
}

internal data class CustomizationPreferences(
    val showHomeMotto: Boolean = false,
    val keepOpenTopics: Boolean = false,
    val navOrder: List<NavigationItem> = NavigationItem.entries.toList(),
    val autoOpenFirstTopic: Boolean = false,
    val rememberReadingFloor: Boolean = true,
    val discoverSectionOrder: List<DiscoverSection> = DiscoverSection.entries.toList(),
    val hideMascot: Boolean = false,
    val expandFloorRepliesByDefault: Boolean = false,
    val compactAdjacentReplyQuote: Boolean = true,
    val floatingRefreshButton: Boolean = false,
    val floatingRefreshOnRight: Boolean = true,
    val floatingRefreshYRatio: Float = FLOATING_REFRESH_DEFAULT_Y_RATIO,
    val verticalFloorScrubber: Boolean = false,
    val showExactPostTime: Boolean = false,
    val flatPostStreamLayout: Boolean = false,
    val quickSilentBookmark: Boolean = false,
    val showPostSignatures: Boolean = true,
    val playAnimatedSignatures: Boolean = true,
    val readerFontFamily: String = "sans",
    val readerFontStep: Int = 0,
    val readerWidthMode: String = "standard",
    val readerPaperMode: String = "theme",
    val openExternalLinksInAppTab: Boolean = true,
    val lockPhonePortrait: Boolean = false,
    val pendingFeedNewTopicsOnly: Boolean = false,
    val colorSchemePreset: LinDoColorSchemePreset = LinDoColorSchemePreset.LINDO_DEFAULT,
    val defaultFeedSort: String = DefaultFeedSortOption.LATEST.prefKey,
    val quickImmersiveReader: Boolean = true,
    val defaultImmersiveReader: Boolean = false
)

internal object CommunityCustomization {
    var preferences by mutableStateOf(CustomizationPreferences())
        private set
    var onPersist: ((CustomizationPreferences) -> Unit)? = null

    fun restore(
        showMotto: Boolean,
        keepTopics: Boolean,
        order: String?,
        autoOpenFirstTopic: Boolean = false,
        rememberReadingFloor: Boolean = true,
        discoverSectionOrder: String? = null,
        hideMascot: Boolean = false,
        floatingRefreshButton: Boolean = false,
        floatingRefreshOnRight: Boolean = true,
        floatingRefreshYRatio: Float = FLOATING_REFRESH_DEFAULT_Y_RATIO,
        verticalFloorScrubber: Boolean = false,
        expandFloorRepliesByDefault: Boolean = false,
        compactAdjacentReplyQuote: Boolean = true,
        showExactPostTime: Boolean = false,
        flatPostStreamLayout: Boolean = false,
        quickSilentBookmark: Boolean = false,
        showPostSignatures: Boolean = true,
        playAnimatedSignatures: Boolean = true,
        readerFontFamily: String = "sans",
        readerFontStep: Int = 0,
        readerWidthMode: String = "standard",
        readerPaperMode: String = "theme",
        openExternalLinksInAppTab: Boolean = true,
        lockPhonePortrait: Boolean = false,
        pendingFeedNewTopicsOnly: Boolean = false,
        colorSchemePreset: String? = null,
        defaultFeedSort: String? = null,
        quickImmersiveReader: Boolean = true,
        defaultImmersiveReader: Boolean = false
    ) {
        preferences = CustomizationPreferences(
            showHomeMotto = showMotto,
            keepOpenTopics = false,
            navOrder = NavigationItem.restore(order),
            autoOpenFirstTopic = autoOpenFirstTopic,
            rememberReadingFloor = rememberReadingFloor,
            discoverSectionOrder = DiscoverSection.restore(discoverSectionOrder),
            hideMascot = false,
            showExactPostTime = showExactPostTime,
            expandFloorRepliesByDefault = expandFloorRepliesByDefault,
            compactAdjacentReplyQuote = compactAdjacentReplyQuote,
            floatingRefreshButton = floatingRefreshButton,
            floatingRefreshOnRight = floatingRefreshOnRight,
            floatingRefreshYRatio = clampFloatingRefreshYRatio(floatingRefreshYRatio),
            verticalFloorScrubber = verticalFloorScrubber,
            flatPostStreamLayout = flatPostStreamLayout,
            quickSilentBookmark = quickSilentBookmark,
            showPostSignatures = showPostSignatures,
            playAnimatedSignatures = playAnimatedSignatures,
            readerFontFamily = normalizeReaderFontFamily(readerFontFamily),
            readerFontStep = normalizeReaderFontStep(readerFontStep),
            readerWidthMode = normalizeReaderWidthMode(readerWidthMode),
            readerPaperMode = normalizeReaderPaperMode(readerPaperMode),
            openExternalLinksInAppTab = openExternalLinksInAppTab,
            lockPhonePortrait = lockPhonePortrait,
            pendingFeedNewTopicsOnly = pendingFeedNewTopicsOnly,
            colorSchemePreset = LinDoColorSchemePreset.fromKey(colorSchemePreset),
            defaultFeedSort = DefaultFeedSortOption.normalizeKey(defaultFeedSort),
            quickImmersiveReader = quickImmersiveReader,
            defaultImmersiveReader = defaultImmersiveReader
        )
    }

    fun update(next: CustomizationPreferences) {
        val sanitized = next.copy(
            keepOpenTopics = false,
            readerFontFamily = normalizeReaderFontFamily(next.readerFontFamily),
            readerFontStep = normalizeReaderFontStep(next.readerFontStep),
            readerWidthMode = normalizeReaderWidthMode(next.readerWidthMode),
            readerPaperMode = normalizeReaderPaperMode(next.readerPaperMode),
            defaultFeedSort = DefaultFeedSortOption.normalizeKey(next.defaultFeedSort)
        )
        preferences = sanitized
        onPersist?.invoke(sanitized)
    }
}

@Composable
internal fun PostTimeSetting(showDivider: Boolean = true) {
    SettingsToggleRow(
        icon = LinDoIcons.Calendar,
        title = platformCopy("显示具体发帖时间", "Hiển thị thời gian đăng cụ thể"),
        checked = CommunityCustomization.preferences.showExactPostTime,
        showDivider = showDivider
    ) { enabled ->
        CommunityCustomization.update(CommunityCustomization.preferences.copy(showExactPostTime = enabled))
    }
}

@Composable
internal fun AppearanceMotionSwitchesSection(
    enableAnimations: Boolean,
    onToggleAnimations: () -> Unit,
    showBottomDivider: Boolean = false
) {
    val prefs = CommunityCustomization.preferences
    val palette = LocalPalette.current

    SettingsToggleRow(
        icon = LinDoIcons.Sparkles,
        title = platformCopy("动态头像与高耗能特效", "Hình đại diện động và các hiệu ứng đặc biệt tiêu tốn nhiều năng lượng"),
        checked = if (palette.isLightweight) false else enableAnimations,
        statusNote = if (palette.isLightweight) platformCopy("轻量主题下已关闭", "Đã tắt trong giao diện nhẹ") else null,
        info = platformCopy("开启列表与个人页的动态头像（GIF/WebP）、图片加载扫光等高耗能特效（默认关闭以省电降耗）；基础界面过渡与加载动画默认保持开启。", "Kích hoạt các hiệu ứng đặc biệt tiêu tốn nhiều năng lượng như hình đại diện động (GIF/WebP) và quét tải hình ảnh cho danh sách và trang cá nhân (tắt theo mặc định để tiết kiệm năng lượng và mức tiêu thụ); chuyển đổi giao diện cơ bản và hoạt ảnh tải vẫn được bật theo mặc định."),
        enabled = !palette.isLightweight
    ) {
        if (it != enableAnimations) onToggleAnimations()
    }

    SettingsToggleRow(
        icon = LinDoIcons.Quote,
        title = platformCopy("首页顶部标语", "Khẩu hiệu đầu trang chủ"),
        checked = prefs.showHomeMotto,
        showDivider = showBottomDivider
    ) {
        CommunityCustomization.update(prefs.copy(showHomeMotto = it))
    }
}

@Composable
internal fun ReadingPreferencesSwitchesSection() {
    val prefs = CommunityCustomization.preferences
    val palette = LocalPalette.current

    val replyModeKey = when {
        prefs.flatPostStreamLayout -> "flat"
        prefs.expandFloorRepliesByDefault -> "classic_expanded"
        else -> "classic_collapsed"
    }
    val replyModeLabel = when (replyModeKey) {
        "flat" -> platformCopy("按楼层平铺", "Ngói theo tầng")
        "classic_expanded" -> platformCopy("楼中楼（展开）", "Tòa nhà bên trong tòa nhà (mở rộng)")
        else -> platformCopy("楼中楼（按需）", "Xây dựng trong tòa nhà (theo yêu cầu)")
    }
    ExpandableSetting(
        icon = LinDoIcons.MessageCircle,
        title = platformCopy("回复展示方式", "Phương thức hiển thị trả lời"),
        value = replyModeLabel,
        info = platformCopy("楼中楼（按需/展开）保留全部主楼层完整不消失，并在父楼下方展示关联子回复串；按楼层平铺则严格按 #1 到末楼顺序展示。", "Các tòa nhà trong tòa nhà (theo yêu cầu/mở rộng) giữ nguyên tất cả các tầng chính và hiển thị các chuỗi phản hồi phụ liên quan bên dưới tòa nhà chính; ốp lát theo từng tầng theo đúng thứ tự từ tầng 1 đến tầng cuối cùng.")
    ) {
        SettingsChoices(
            options = listOf("classic_collapsed", "classic_expanded", "flat"),
            selected = replyModeKey,
            label = {
                when (it) {
                    "flat" -> platformCopy("按楼层平铺", "Ngói theo tầng")
                    "classic_expanded" -> platformCopy("楼中楼（展开）", "Tòa nhà bên trong tòa nhà (mở rộng)")
                    else -> platformCopy("楼中楼（按需）", "Xây dựng trong tòa nhà (theo yêu cầu)")
                }
            },
            fillRow = true,
            onSelect = { next ->
                CommunityCustomization.update(
                    prefs.copy(
                        flatPostStreamLayout = next == "flat",
                        expandFloorRepliesByDefault = next == "classic_expanded"
                    )
                )
            }
        )
    }

    val immersiveModeKey = when {
        prefs.defaultImmersiveReader -> "default_on"
        prefs.quickImmersiveReader -> "quick"
        else -> "menu_only"
    }
    val immersiveModeLabel = when (immersiveModeKey) {
        "default_on" -> platformCopy("默认开启", "Được bật theo mặc định")
        "quick" -> platformCopy("快捷按钮", "nút tắt")
        else -> platformCopy("菜单开启", "Thực đơn đang mở")
    }
    ExpandableSetting(
        icon = LinDoIcons.BookOpen,
        title = platformCopy("沉浸阅读模式", "Chế độ đọc nhập vai"),
        value = immersiveModeLabel,
        info = platformCopy("控制帖子详情页沉浸阅读的入口方式：默认开启将进帖自动沉浸；快捷按钮在右下角提供单手开关；菜单开启仅在顶栏更多菜单中使用。", "Kiểm soát phương thức truy cập đọc phong phú trên trang chi tiết bài đăng: được bật theo mặc định, bài đăng sẽ tự động được đắm chìm; nút tắt cung cấp công tắc bằng một tay ở góc dưới bên phải; việc mở menu chỉ khả dụng trong menu khác ở thanh trên cùng.")
    ) {
        SettingsChoices(
            options = listOf("menu_only", "quick", "default_on"),
            selected = immersiveModeKey,
            label = {
                when (it) {
                    "default_on" -> platformCopy("默认开启", "Được bật theo mặc định")
                    "quick" -> platformCopy("快捷按钮", "nút tắt")
                    else -> platformCopy("菜单开启", "Thực đơn đang mở")
                }
            },
            fillRow = true,
            onSelect = { next ->
                CommunityCustomization.update(
                    prefs.copy(
                        quickImmersiveReader = next != "menu_only",
                        defaultImmersiveReader = next == "default_on"
                    )
                )
            }
        )
    }

    SettingsToggleRow(
        icon = LinDoIcons.Bookmark,
        title = platformCopy("记住上次查看楼层", "Nhớ tầng cuối cùng đã xem"),
        checked = prefs.rememberReadingFloor
    ) {
        CommunityCustomization.update(prefs.copy(rememberReadingFloor = it))
    }

    PostTimeSetting(showDivider = true)

    val forceStaticSig = palette.isLightweight
    val sigModeKey = when {
        !prefs.showPostSignatures -> "off"
        forceStaticSig || !prefs.playAnimatedSignatures -> "static"
        else -> "animated"
    }
    val sigModeLabel = when (sigModeKey) {
        "off" -> platformCopy("关闭", "Đóng")
        "static" -> platformCopy("静态显示", "hiển thị tĩnh")
        else -> platformCopy("动态播放", "Phát lại động")
    }
    ExpandableSetting(
        icon = LinDoIcons.Edit,
        title = platformCopy("楼层个人签名", "Chữ ký cá nhân tầng"),
        value = sigModeLabel,
        info = if (forceStaticSig) {
            platformCopy("轻量主题下自动以静态方式展示签名，减少电量与资源占用。", "Chữ ký được tự động hiển thị ở dạng tĩnh theo chủ đề nhẹ, giúp giảm mức sử dụng năng lượng và tài nguyên.")
        } else {
            null
        }
    ) {
        SettingsChoices(
            options = listOf("off", "static", "animated"),
            selected = sigModeKey,
            label = {
                when (it) {
                    "off" -> platformCopy("关闭", "Đóng")
                    "static" -> platformCopy("静态显示", "hiển thị tĩnh")
                    else -> platformCopy("动态播放", "Phát lại động")
                }
            },
            fillRow = true,
            onSelect = { next ->
                CommunityCustomization.update(
                    prefs.copy(
                        showPostSignatures = next != "off",
                        playAnimatedSignatures = next == "animated"
                    )
                )
            }
        )
    }

    SettingsToggleRow(
        icon = LinDoIcons.Bell,
        title = platformCopy("仅提醒新发布的话题", "Chỉ nhắc chủ đề mới đăng"),
        checked = prefs.pendingFeedNewTopicsOnly,
        info = platformCopy("首页「动态」流顶部的新帖提示条只统计刚发布的新话题，忽略老帖子因为新增回复而被顶起的变动。", "Thanh nhắc bài mới đầu luồng \\\"Mới nhất\\\" chỉ đếm chủ đề vừa đăng, bỏ qua bài cũ được đẩy lên do có trả lời mới."),
        showDivider = false
    ) {
        CommunityCustomization.update(prefs.copy(pendingFeedNewTopicsOnly = it))
    }
}

@Composable
internal fun NavigationInteractionSettingsSection() {
    val prefs = CommunityCustomization.preferences
    val palette = LocalPalette.current

    SettingsToggleRow(
        icon = LinDoIcons.BookOpen,
        title = platformCopy("启动后自动打开首帖", "Tự mở bài đầu tiên sau khi khởi động"),
        checked = prefs.autoOpenFirstTopic
    ) {
        CommunityCustomization.update(prefs.copy(autoOpenFirstTopic = it))
    }

    val bookmarkModeKey = if (prefs.quickSilentBookmark) "silent" else "modal"
    ExpandableSetting(
        icon = LinDoIcons.Bookmark,
        title = platformCopy("收藏点击行为", "Hành vi nhấp vào bộ sưu tập"),
        value = if (bookmarkModeKey == "silent") platformCopy("直接收藏", "Thu thập trực tiếp") else platformCopy("备注与提醒", "Ghi chú và nhắc nhở"),
        info = platformCopy("直接收藏点击图标后立即加入书签；备注与提醒会在收藏时弹窗设置备注与定时提醒。", "Thêm dấu trang trực tiếp sau khi nhấp vào biểu tượng; ghi chú và lời nhắc sẽ bật lên trong cửa sổ đánh dấu trang để đặt ghi chú và lời nhắc theo thời gian.")
    ) {
        SettingsChoices(
            options = listOf("modal", "silent"),
            selected = bookmarkModeKey,
            label = { if (it == "silent") platformCopy("直接收藏", "Thu thập trực tiếp") else platformCopy("备注与提醒", "Ghi chú và nhắc nhở") },
            fillRow = true,
            onSelect = { next ->
                CommunityCustomization.update(prefs.copy(quickSilentBookmark = next == "silent"))
            }
        )
    }

    SettingsToggleRow(
        icon = LinDoIcons.Refresh,
        title = platformCopy("悬浮刷新按钮", "Nút làm mới nổi"),
        checked = prefs.floatingRefreshButton
    ) {
        CommunityCustomization.update(prefs.copy(floatingRefreshButton = it))
    }

    SettingsToggleRow(
        icon = LinDoIcons.Layers,
        title = platformCopy("右侧纵向楼层滑块", "Thanh trượt sàn dọc bên phải"),
        checked = prefs.verticalFloorScrubber
    ) {
        CommunityCustomization.update(prefs.copy(verticalFloorScrubber = it))
    }

    SettingsToggleRow(
        icon = LinDoIcons.Globe,
        title = platformCopy("内置浏览器打开外链", "Mở liên kết ngoài bằng trình duyệt tích hợp"),
        checked = prefs.openExternalLinksInAppTab,
        info = "开启后点击站外网页将在应用内置浏览器中打开，可复用 Linux.do 登录态（便于公益站/福利站授权）；关闭后直接调用系统默认浏览器。"
    ) {
        CommunityCustomization.update(prefs.copy(openExternalLinksInAppTab = it))
    }
    SettingsToggleRow(
        icon = LinDoIcons.Lock,
        title = platformCopy("锁定手机竖屏浏览", "Khóa xoay dọc trên điện thoại"),
        checked = prefs.lockPhonePortrait
    ) {
        CommunityCustomization.update(prefs.copy(lockPhonePortrait = it))
    }
    if (PlatformAndroidSystemSettings.supportsAppLinkDefaultSetting) {
        val defaultOpenEnabled = PlatformAndroidSystemSettings.isLinuxDoDefaultOpenEnabled
        LinDoSettingRow(
            icon = LinDoIcons.Link,
            title = platformCopy("默认打开站内链接", "Mở liên kết trang mặc định"),
            value = if (defaultOpenEnabled) platformCopy("已开启", "Đã bật") else platformCopy("去开启", "Mở cài đặt"),
            valueColor = if (defaultOpenEnabled) palette.brandGold else palette.activeChipText,
            valueFontWeight = if (defaultOpenEnabled) FontWeight.SemiBold else FontWeight.Medium,
            info = platformCopy("在系统设置中勾选关联 linux.do 域名后，点击外部聊天或浏览器里的分享链接即可直接拉起 Lindo。", "Sau khi liên kết tên miền linux.do trong cài đặt hệ thống, bấm liên kết chia sẻ từ ứng dụng chat hoặc trình duyệt sẽ mở thẳng Lindo."),
            modifier = Modifier.testTag("customization_default_open_links_row"),
            onClick = {
                PlatformAndroidSystemSettings.openAppLinkDefaultSettings?.invoke()
            }
        )
    }

    val activeDefaultFeedSort = DefaultFeedSortOption.fromKey(prefs.defaultFeedSort)
    ExpandableSetting(
        icon = LinDoIcons.Flame,
        title = platformCopy("启动默认首页页签", "Thẻ trang chủ mặc định khi khởi động"),
        value = activeDefaultFeedSort.label,
        info = platformCopy("设置启动应用进入首页时默认打开的页签；未登录时选择「新帖 / 未读 / 关注」会自动回退到「动态」。", "Đặt tab mặc định để mở khi khởi chạy ứng dụng và vào trang chủ; khi chưa đăng nhập, chọn “Bài viết mới/Chưa đọc/Đang theo dõi” sẽ tự động quay về “Tin tức”."),
        rowModifier = Modifier.testTag("customization_default_feed_sort_toggle")
    ) {
        SettingsChoices(
            options = DefaultFeedSortOption.entries,
            selected = activeDefaultFeedSort,
            label = { it.label },
            optionTestTag = { "default_feed_sort_choice_${it.prefKey}" },
            fillRow = true,
            onSelect = { option ->
                CommunityCustomization.update(prefs.copy(defaultFeedSort = option.prefKey))
            }
        )
    }

    ExpandableSetting(
        icon = LinDoIcons.Layers,
        title = platformCopy("主导航栏排序", "Sắp xếp thanh điều hướng chính"),
        value = prefs.navOrder.joinToString(" · ") { it.label },
        expandedValue = platformCopy("拖动排序", "Kéo để sắp xếp"),
        valueMaxWidth = 164.dp,
        fullWidth = true
    ) {
        ReorderableListEditor(
            order = prefs.navOrder,
            defaultOrder = NavigationItem.entries.toList(),
            labelOf = { it.label },
            iconOf = { it.tab?.unselectedIcon ?: LinDoIcons.Plus },
            resetTag = "nav_order_reset_btn",
            onOrderChanged = { next ->
                CommunityCustomization.update(prefs.copy(navOrder = next))
            }
        )
    }

    ExpandableSetting(
        icon = LinDoIcons.Compass,
        title = platformCopy("发现页板块排序", "Sắp xếp mục ở trang Khám phá"),
        value = prefs.discoverSectionOrder.joinToString(" · ") { it.label },
        expandedValue = platformCopy("拖动排序", "Kéo để sắp xếp"),
        valueMaxWidth = 164.dp,
        fullWidth = true,
        showDivider = false,
        rowModifier = Modifier.testTag("customization_discover_order_toggle")
    ) {
        ReorderableListEditor(
            order = prefs.discoverSectionOrder,
            defaultOrder = DiscoverSection.entries.toList(),
            labelOf = { it.label },
            iconOf = { it.icon },
            resetTag = "discover_order_reset_btn",
            onOrderChanged = { next ->
                CommunityCustomization.update(prefs.copy(discoverSectionOrder = next))
            }
        )
    }
}

@Composable
internal fun CustomizationSetting() {
    var localAnimations by remember { mutableStateOf(true) }
    Column(Modifier.fillMaxWidth()) {
        AppearanceMotionSwitchesSection(
            enableAnimations = localAnimations,
            onToggleAnimations = { localAnimations = !localAnimations },
            showBottomDivider = true
        )
        ReadingPreferencesSwitchesSection()
        androidx.compose.material3.HorizontalDivider(thickness = 0.5.dp, color = LocalPalette.current.hairline)
        NavigationInteractionSettingsSection()
    }
}

@Composable
private fun <T : Any> ReorderableListEditor(
    order: List<T>,
    defaultOrder: List<T>,
    labelOf: (T) -> String,
    iconOf: (T) -> ImageVector,
    resetTag: String,
    onOrderChanged: (List<T>) -> Unit
) {
    val palette = LocalPalette.current
    fun move(from: Int, to: Int): Boolean {
        if (to !in order.indices || from == to) return false
        val next = order.toMutableList().apply { add(to, removeAt(from)) }
        onOrderChanged(next)
        return true
    }
    val rowHeight = 48.dp
    val heightPx = with(LocalDensity.current) { rowHeight.toPx() }
    val animations = LocalLinDoAnimations.current
    var held by remember(order) { mutableStateOf<T?>(null) }
    var dy by remember(order) { mutableFloatStateOf(0f) }
    val from = order.indexOf(held)
    val dest = (from + (dy / heightPx).roundToInt()).coerceIn(order.indices)
    val slots = if (from < 0) order else order.toMutableList().apply { add(dest, removeAt(from)) }

    Column(Modifier.fillMaxWidth()) {
        val listShape = if (palette.isLightweight) RectangleShape else RoundedCornerShape(10.dp)
        Box(Modifier.fillMaxWidth().background(palette.subtleSurface, listShape).height(rowHeight * order.size)) {
            order.forEachIndexed { index, item -> key(item) {
                val dragging = held == item
                val target = if (dragging) index * heightPx + dy else slots.indexOf(item) * heightPx
                val position by animateFloatAsState(target,
                    animationSpec = if (dragging || !animations) snap() else tween(155))
                val shape = listShape
                val itemLabel = labelOf(item)
                Row(
                    Modifier.fillMaxWidth().height(rowHeight)
                        .offset { IntOffset(0, position.roundToInt()) }
                        .zIndex(if (dragging) 1f else 0f)
                        .graphicsLayer {
                            shadowElevation = if (dragging) 5.dp.toPx() else 0f
                            this.shape = shape
                        }
                        .background(if (dragging) palette.cardSurface else Color.Transparent, shape)
                        .then(if (dragging) Modifier.border(1.dp, palette.brandGold.copy(alpha = .65f), shape) else Modifier)
                        .semantics {
                            customActions = buildList {
                                if (index > 0) add(CustomAccessibilityAction(platformCopy("上移", "Di chuyển lên")) { move(index, index - 1) })
                                if (index < order.lastIndex) add(CustomAccessibilityAction(platformCopy("下移", "Di chuyển xuống")) { move(index, index + 1) })
                            }
                        }.padding(start = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(iconOf(item), null, Modifier.size(16.dp), tint = palette.inkSecondary)
                    Spacer(Modifier.width(10.dp))
                    Text(itemLabel, Modifier.weight(1f), color = palette.inkPrimary, fontSize = 14.sp)
                    Box(Modifier.size(rowHeight).semantics { contentDescription = platformCopy("拖动排序：", "Kéo để sắp xếp: ") + itemLabel }.pointerInput(order) {
                        detectVerticalDragGestures(
                            onDragStart = { held = item; dy = 0f },
                            onDragCancel = { held = null; dy = 0f },
                            onDragEnd = {
                                val to = index + (dy / heightPx).roundToInt()
                                held = null
                                dy = 0f
                                move(index, to)
                            }
                        ) { change, distance ->
                            change.consume()
                            dy = (dy + distance).coerceIn(-index * heightPx, (order.lastIndex - index) * heightPx)
                        }
                    }, contentAlignment = Alignment.Center) {
                        val gripColor = if (dragging) palette.brandGold else palette.inkSecondary
                        Canvas(Modifier.size(10.dp, 15.dp)) {
                            val step = 5.dp.toPx()
                            for (x in 0..1) for (y in 0..2) {
                                drawCircle(gripColor, 1.3.dp.toPx(), Offset((x + .5f) * step, (y + .5f) * step))
                            }
                        }
                    }
                }
            } }
        }
        if (order != defaultOrder) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.End
            ) {
                Row(
                    modifier = Modifier
                        .testTag(resetTag)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button) { onOrderChanged(defaultOrder) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(LinDoIcons.Refresh, null, Modifier.size(13.dp), tint = palette.inkSecondary)
                    Text(platformCopy("恢复默认", "Khôi phục mặc định"), fontSize = 12.5.sp, color = palette.inkSecondary)
                }
            }
        }
    }
}

internal data class OpenTopicView(
    val detail: TopicDetailModel,
    val filter: TopicRepliesFilterMode,
    val firstIndex: Int = 0,
    val offset: Int = 0
)

/** Background tabs retain data and position. Only the foreground reader collects live updates. */
internal class OpenTopicTabs {
    val topics = mutableStateListOf<TopicSummary>()
    private val views = mutableMapOf<Int, OpenTopicView>()
    private val floors = mutableMapOf<Int, Int>()

    fun open(topic: TopicSummary) {
        val index = topics.indexOfFirst { it.id == topic.id }
        if (index < 0) topics.add(topic)
        else if (topics[index].title != topic.title) topics[index] = topic
    }

    fun rememberView(detail: TopicDetailModel, filter: TopicRepliesFilterMode) {
        if (topics.none { it.id == detail.id }) return
        if (detail.unavailable || detail.loadError != null) {
            views.remove(detail.id)
        } else if (detail.posts.isNotEmpty()) {
            val old = views[detail.id]
            if (old?.detail === detail && old.filter == filter) return
            views[detail.id] = OpenTopicView(detail, filter, old?.firstIndex ?: 0, old?.offset ?: 0)
        }
    }

    fun rememberPosition(id: Int, index: Int, offset: Int) {
        val view = views[id] ?: return
        views[id] = view.copy(firstIndex = index, offset = offset)
    }

    fun view(id: Int): OpenTopicView? = views[id]

    fun rememberFloor(id: Int, floor: Int) { if (floor > 0) floors[id] = floor }
    fun floor(id: Int): Int? = floors[id]
    fun remove(id: Int) {
        topics.removeAll { it.id == id }
        floors.remove(id)
        views.remove(id)
    }

    fun clearAll() {
        topics.clear()
        floors.clear()
        views.clear()
    }

    fun retainOnly(keepIds: Set<Int>) {
        topics.removeAll { it.id !in keepIds }
        floors.keys.retainAll(keepIds)
        views.keys.retainAll(keepIds)
    }
}

internal class TopicReaderBackStack<R>(private val maxDepth: Int = 10) {
    data class Entry<R>(
        val summary: TopicSummary,
        val view: OpenTopicView?,
        val floor: Int?,
        val returnSheet: R?
    )

    val entries = mutableStateListOf<Entry<R>>()
    val isNotEmpty: Boolean get() = entries.isNotEmpty()

    fun push(entry: Entry<R>) {
        entries.removeAll { it.summary.id == entry.summary.id }
        while (entries.size >= maxDepth) {
            entries.removeAt(0)
        }
        entries.add(entry)
    }

    fun pop(): Entry<R>? = if (entries.isEmpty()) null else entries.removeAt(entries.lastIndex)

    fun clear() {
        entries.clear()
    }

    fun removeTopic(topicId: Int) {
        entries.removeAll { it.summary.id == topicId }
    }

    fun topicIds(): Set<Int> = entries.mapTo(linkedSetOf()) { it.summary.id }
}

@Composable
internal fun OpenTopicBar(
    tabs: OpenTopicTabs,
    activeId: Int?,
    select: (TopicSummary) -> Unit,
    close: (Int) -> Unit,
    closeAll: (() -> Unit)? = null
) {
    if (tabs.topics.isEmpty()) return
    val palette = LocalPalette.current
    val listState = rememberLazyListState()
    val animations = LocalLinDoAnimations.current
    val index = tabs.topics.indexOfFirst { it.id == activeId }
    LaunchedEffect(activeId, index) {
        val layout = listState.layoutInfo
        if (index < 0 || layout.visibleItemsInfo.any {
            it.index == index && it.offset >= layout.viewportStartOffset && it.offset + it.size <= layout.viewportEndOffset
        }) return@LaunchedEffect
        if (animations) listState.animateScrollToItem(index) else listState.scrollToItem(index)
    }
    val shape = RoundedCornerShape(50)
    LazyRow(state = listState, horizontalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
        items(tabs.topics, key = { it.id }) { topic ->
            val active = activeId == topic.id
            val highlight = if (active) palette.brandGold else palette.inkPrimary
            Row(Modifier.floatingGlass(palette, shape, elevation = 2.dp).clip(shape)
                .background(Brush.verticalGradient(listOf(highlight.copy(alpha = if (active) .13f else .06f), Color.Transparent)))
                .then(if (active) Modifier.border(1.dp, highlight.copy(alpha = .55f), shape) else Modifier),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.widthIn(max = 164.dp).heightIn(min = 48.dp).clickable(enabled = !active) { select(topic) }
                    .padding(start = 12.dp, end = 2.dp), contentAlignment = Alignment.CenterStart) {
                    val plainTabTitle = resolvePlainTopicTitle(topic.title, topic.fancyTitle)
                    Text(plainTabTitle, color = if (active) palette.brandGold else palette.inkPrimary,
                        fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { close(topic.id) }, modifier = Modifier.size(48.dp)) {
                    Icon(LinDoIcons.Close, platformCopy("关闭帖子：", "Đóng bài viết: ") + topic.title, Modifier.size(17.dp), tint = palette.inkSecondary)
                }
            }
        }
        if (closeAll != null && tabs.topics.size >= 2) {
            item(key = "__close_all_tabs__") {
                Box(
                    Modifier
                        .heightIn(min = 48.dp)
                        .testTag("open_topics_close_all_btn")
                        .floatingGlass(palette, shape, elevation = 2.dp)
                        .clip(shape)
                        .clickable(role = Role.Button, onClick = closeAll)
                        .padding(horizontal = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = platformCopy("关闭全部", "Đóng tất cả"),
                        color = palette.inkSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
