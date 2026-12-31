// @contract
// Owned state:    UI-scoped Compose remember/state (BrandThemeOption, LinDoVisualStyle, LinDoThemePalette, color resolvers)
// Inputs/Events:  same package do_.linux.lindo.ui
// Forbidden:      adding business/network policy logic inside UI composables; keep <60KB bytecode per @Composable
// Log tag:        [ui.theme]
// Targeted test:  scripts/fast-verify.sh --compose-only

package do_.linux.lindo.ui.theme
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.*
import androidx.compose.foundation.background
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.key
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.copy.*
import do_.linux.lindo.core.compose.*
import lindo.composeapp.generated.resources.*

enum class BrandThemeOption(
    val key: String,
    val label: String,
    val swatchColor: Color,
    val logoDoColor: Color,
    val tabIndicatorColor: Color,
    val lightChipBg: Color,
    val lightChipText: Color,
    val darkChipBg: Color,
    val darkChipText: Color,
    val publishBtnBg: Color,
    val publishBtnContent: Color
) {
    WARM_ORANGE("WARM_ORANGE", LinDoFeedCopy.THEME_WARM_ORANGE.text,
        Color(0xFFF97316), Color(0xFFF97316), Color(0xFFF97316),
        Color(0xFFFFEDD5), Color(0xFF9A3412), Color(0xFF482913), Color(0xFFFDBA74),
        Color(0xFF9A3412), Color.White),
    OFFICIAL_GOLD(
        key = "OFFICIAL_GOLD",
        label = LinDoFeedCopy.THEME_OFFICIAL_GOLD.text,
        swatchColor = Color(0xFFF59E0B),
        logoDoColor = Color(0xFFF59E0B),
        tabIndicatorColor = Color(0xFFF59E0B),
        lightChipBg = Color(0xFFFEF3C7),
        lightChipText = Color(0xFFB45309),
        darkChipBg = Color(0xFF3F2E05),
        darkChipText = Color(0xFFFCD34D),
        publishBtnBg = Color(0xFF18181B),
        publishBtnContent = Color(0xFFFFB003)
    ),
    IDEAL_RED(
        key = "IDEAL_RED",
        label = LinDoFeedCopy.THEME_IDEAL_RED.text,
        swatchColor = Color(0xFFE03E3E),
        logoDoColor = Color(0xFFE03E3E),
        tabIndicatorColor = Color(0xFFE03E3E),
        lightChipBg = Color(0xFFFDF2F2),
        lightChipText = Color(0xFFB91C1C),
        darkChipBg = Color(0xFF3F1515),
        darkChipText = Color(0xFFF87171),
        publishBtnBg = Color(0xFFE03E3E),
        publishBtnContent = Color(0xFFFFFFFF)
    ),
    GEEK_BLUE(
        key = "GEEK_BLUE",
        label = LinDoFeedCopy.THEME_GEEK_BLUE.text,
        swatchColor = Color(0xFF2563EB),
        logoDoColor = Color(0xFF2563EB),
        tabIndicatorColor = Color(0xFF2563EB),
        lightChipBg = Color(0xFFEFF6FF),
        lightChipText = Color(0xFF1D4ED8),
        darkChipBg = Color(0xFF172554),
        darkChipText = Color(0xFF60A5FA),
        publishBtnBg = Color(0xFF2563EB),
        publishBtnContent = Color(0xFFFFFFFF)
    ),
    BAMBOO_GREEN(
        key = "BAMBOO_GREEN",
        label = LinDoFeedCopy.THEME_BAMBOO_GREEN.text,
        swatchColor = Color(0xFF059669),
        logoDoColor = Color(0xFF059669),
        tabIndicatorColor = Color(0xFF059669),
        lightChipBg = Color(0xFFECFDF5),
        lightChipText = Color(0xFF047857),
        darkChipBg = Color(0xFF064E3B),
        darkChipText = Color(0xFF34D399),
        publishBtnBg = Color(0xFF059669),
        publishBtnContent = Color(0xFFFFFFFF)
    ),
    SOFT_PURPLE("SOFT_PURPLE", LinDoFeedCopy.THEME_SOFT_PURPLE.text,
        Color(0xFF8B5CF6), Color(0xFF8B5CF6), Color(0xFF8B5CF6),
        Color(0xFFF3E8FF), Color(0xFF6D28D9), Color(0xFF30204B), Color(0xFFC4B5FD),
        Color(0xFF6D28D9), Color.White),
    CLEAR_TEAL("CLEAR_TEAL", LinDoFeedCopy.THEME_CLEAR_TEAL.text,
        Color(0xFF0891B2), Color(0xFF0891B2), Color(0xFF0891B2),
        Color(0xFFCFFAFE), Color(0xFF0E7490), Color(0xFF153C46), Color(0xFF67E8F9),
        Color(0xFF0E7490), Color.White);

    companion object {
        val displayOrder = listOf(WARM_ORANGE, OFFICIAL_GOLD, GEEK_BLUE, BAMBOO_GREEN, IDEAL_RED, SOFT_PURPLE, CLEAR_TEAL)
        fun fromKey(key: String?): BrandThemeOption {
            return entries.firstOrNull { it.key == key } ?: WARM_ORANGE
        }
    }
}

enum class LinDoVisualStyle(val key: String, val label: String) {
    STANDARD("STANDARD", platformCopy("标准", "Chuẩn")),
    LIGHTWEIGHT("LIGHTWEIGHT", platformCopy("轻量", "Nhẹ"));

    companion object {
        fun fromKey(key: String?): LinDoVisualStyle =
            if (key?.trim().equals("LIGHTWEIGHT", ignoreCase = true)) LIGHTWEIGHT else STANDARD
    }
}

/**
 * 理想型社区设计规范调色盘（温润白底 · 莫兰迪柔色 · 可选主题色，默认 Linux.do 官方黑白黄）
 */
data class LinDoThemePalette(
    val isDark: Boolean,
    val themeOption: BrandThemeOption,
    val canvas: Color,
    val groupedCanvas: Color,
    val cardSurface: Color,
    val feedSurface: Color,
    val elevatedCardSurface: Color,
    val subtleSurface: Color,
    val navBarSurface: Color,
    val tonalPill: Color,
    val onTonalPill: Color,
    val inkPrimary: Color,
    val inkBody: Color,
    val inkSecondary: Color,
    val inkTertiary: Color,
    val hairline: Color,
    val accent: Color,
    val brandGold: Color,
    val logoDoColor: Color,
    val tabIndicatorColor: Color,
    val activeChipBg: Color,
    val activeChipText: Color,
    val publishBtnBg: Color,
    val publishBtnContent: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val visualStyle: LinDoVisualStyle = LinDoVisualStyle.STANDARD,
    val colorSchemePreset: LinDoColorSchemePreset = LinDoColorSchemePreset.LINDO_DEFAULT
) {
    /** Foreground for selected controls filled with the accessible accent tone. */
    val onAccent: Color get() = if (isDark) canvas else Color.White
    val isLightweight: Boolean get() = visualStyle == LinDoVisualStyle.LIGHTWEIGHT
}

internal fun buildLinDoPalette(
    isDark: Boolean,
    option: BrandThemeOption = BrandThemeOption.WARM_ORANGE,
    visualStyle: LinDoVisualStyle = LinDoVisualStyle.STANDARD,
    colorSchemePreset: LinDoColorSchemePreset = LinDoColorSchemePreset.LINDO_DEFAULT
): LinDoThemePalette {
    val base = if (visualStyle == LinDoVisualStyle.LIGHTWEIGHT) {
        if (!isDark) {
            LinDoThemePalette(
                isDark = false,
                themeOption = option,
                canvas = Color(0xFFFFFFFF),
                groupedCanvas = Color(0xFFFAFAFB),
                cardSurface = Color(0xFFFFFFFF),
                feedSurface = Color(0xFFFAFAFB),
                elevatedCardSurface = Color(0xFFFFFFFF),
                subtleSurface = Color(0xFFF3F4F6),
                navBarSurface = Color(0xFFF7F8FA),
                tonalPill = Color(0xFFEEF0F4),
                onTonalPill = Color(0xFF111827),
                inkPrimary = Color(0xFF111827),
                inkBody = Color(0xFF1F2937),
                inkSecondary = Color(0xFF525866),
                inkTertiary = Color(0xFF687080),
                hairline = Color(0xFFE9ECF0),
                accent = option.lightChipText,
                brandGold = option.lightChipText,
                logoDoColor = option.swatchColor,
                tabIndicatorColor = option.lightChipText,
                activeChipBg = androidx.compose.ui.graphics.lerp(Color.White, option.lightChipText, 0.08f),
                activeChipText = option.lightChipText,
                publishBtnBg = option.lightChipText,
                publishBtnContent = Color(0xFFFFFFFF),
                successContainer = Color(0xFFE6F5ED),
                onSuccessContainer = Color(0xFF166343),
                visualStyle = LinDoVisualStyle.LIGHTWEIGHT,
                colorSchemePreset = colorSchemePreset
            )
        } else {
            LinDoThemePalette(
                isDark = true,
                themeOption = option,
                canvas = Color(0xFF111214),
                groupedCanvas = Color(0xFF111214),
                cardSurface = Color(0xFF111214),
                feedSurface = Color(0xFF141619),
                elevatedCardSurface = Color(0xFF1A1D22),
                subtleSurface = Color(0xFF1A1D22),
                navBarSurface = Color(0xFF141619),
                tonalPill = Color(0xFF22252C),
                onTonalPill = Color(0xFFECEEF2),
                inkPrimary = Color(0xFFECEEF2),
                inkBody = Color(0xFFD4D7DD),
                inkSecondary = Color(0xFF949BA8),
                inkTertiary = Color(0xFF7D8492),
                hairline = Color(0xFF23262E),
                accent = option.darkChipText,
                brandGold = option.darkChipText,
                logoDoColor = option.swatchColor,
                tabIndicatorColor = option.darkChipText,
                activeChipBg = androidx.compose.ui.graphics.lerp(Color(0xFF111214), option.darkChipText, 0.13f),
                activeChipText = option.darkChipText,
                publishBtnBg = option.darkChipText,
                publishBtnContent = Color(0xFF111214),
                successContainer = Color(0xFF15352D),
                onSuccessContainer = Color(0xFF77DAB1),
                visualStyle = LinDoVisualStyle.LIGHTWEIGHT,
                colorSchemePreset = colorSchemePreset
            )
        }
    } else if (!isDark) {
        LinDoThemePalette(
            isDark = false,
            themeOption = option,
            canvas = Color(0xFFF4F6F8),
            groupedCanvas = Color(0xFFECEEF2),
            cardSurface = Color(0xFFF4F6F8),
            feedSurface = Color(0xFFECEEF2),
            elevatedCardSurface = Color(0xFFFAFBFD),
            subtleSurface = Color(0xFFE7E9ED),
            navBarSurface = Color(0xFFE5E7EB),
            tonalPill = Color(0xFFDFE1E5),
            onTonalPill = Color(0xFF161A22),
            inkPrimary = Color(0xFF161A22),
            inkBody = Color(0xFF242933),
            inkSecondary = Color(0xFF4F5665),
            inkTertiary = Color(0xFF5F6776),
            hairline = Color(0xFFD9DCE2),
            accent = option.lightChipText,
            brandGold = if (option == BrandThemeOption.OFFICIAL_GOLD) Color(0xFF936000) else option.lightChipText,
            logoDoColor = Color(0xFFF59E0B),
            tabIndicatorColor = option.lightChipText,
            activeChipBg = option.lightChipBg,
            activeChipText = option.lightChipText,
            publishBtnBg = if (option == BrandThemeOption.OFFICIAL_GOLD) option.swatchColor else option.lightChipText,
            publishBtnContent = if (option == BrandThemeOption.OFFICIAL_GOLD) Color(0xFF111827) else Color.White,
            successContainer = Color(0xFFDCFCE7),
            onSuccessContainer = Color(0xFF166534),
            colorSchemePreset = colorSchemePreset
        )
    } else {
        LinDoThemePalette(
            isDark = true,
            themeOption = option,
            canvas = Color(0xFF101217),
            groupedCanvas = Color(0xFF101217),
            cardSurface = Color(0xFF101217),
            feedSurface = Color(0xFF101217),
            elevatedCardSurface = Color(0xFF181B22),
            subtleSurface = Color(0xFF181B22),
            navBarSurface = Color(0xFF11141B),
            tonalPill = Color(0xFF212631),
            onTonalPill = Color(0xFFDADBDF),
            inkPrimary = Color(0xFFDADBDF),
            inkBody = Color(0xFFC9CBCF),
            inkSecondary = Color(0xFF969CA8),
            inkTertiary = Color(0xFF767E8D),
            hairline = Color(0xFF1E222B),
            accent = option.darkChipText,
            brandGold = option.darkChipText,
            logoDoColor = Color(0xFFF59E0B),
            tabIndicatorColor = option.darkChipText,
            activeChipBg = option.darkChipBg,
            activeChipText = option.darkChipText,
            publishBtnBg = option.darkChipText,
            publishBtnContent = Color(0xFF111827),
            successContainer = Color(0xFF143327),
            onSuccessContainer = Color(0xFF86EFAC),
            colorSchemePreset = colorSchemePreset
        )
    }

    return when (colorSchemePreset) {
        LinDoColorSchemePreset.LINDO_DEFAULT -> base
        LinDoColorSchemePreset.LINUXDO_WEB -> if (isDark) {
            base.copy(
                canvas = Color(0xFF222222),
                groupedCanvas = Color(0xFF1E1E1E),
                cardSurface = if (base.isLightweight) Color(0xFF222222) else Color(0xFF2A2A2A),
                feedSurface = Color(0xFF222222),
                elevatedCardSurface = Color(0xFF303030),
                subtleSurface = Color(0xFF1C1C1C),
                navBarSurface = Color(0xFF1C1C1C),
                tonalPill = Color(0xFF363636),
                onTonalPill = Color(0xFFDDDDDD),
                inkPrimary = Color(0xFFDDDDDD),
                inkBody = Color(0xFFD2D2D2),
                inkSecondary = Color(0xFF9A9A9A),
                inkTertiary = Color(0xFF7E7E7E),
                hairline = Color(0xFF383838)
            )
        } else {
            base.copy(
                canvas = Color(0xFFFFFFFF),
                groupedCanvas = Color(0xFFF5F6F7),
                cardSurface = Color(0xFFFFFFFF),
                feedSurface = Color(0xFFF5F6F7),
                elevatedCardSurface = Color(0xFFFFFFFF),
                subtleSurface = Color(0xFFF5F6F7),
                navBarSurface = Color(0xFFFFFFFF),
                tonalPill = Color(0xFFEAECEF),
                onTonalPill = Color(0xFF222222),
                inkPrimary = Color(0xFF222222),
                inkBody = Color(0xFF222222),
                inkSecondary = Color(0xFF646464),
                inkTertiary = Color(0xFF7A7A7A),
                hairline = Color(0xFFE5E7EB)
            )
        }
        LinDoColorSchemePreset.SOFT_CHARCOAL -> if (isDark) {
            base.copy(
                canvas = Color(0xFF1C2128),
                groupedCanvas = Color(0xFF191E24),
                cardSurface = if (base.isLightweight) Color(0xFF1C2128) else Color(0xFF22272E),
                feedSurface = Color(0xFF1C2128),
                elevatedCardSurface = Color(0xFF272D36),
                subtleSurface = Color(0xFF272D36),
                navBarSurface = Color(0xFF171B21),
                tonalPill = Color(0xFF2D333B),
                onTonalPill = Color(0xFFDCE3EA),
                inkPrimary = Color(0xFFDCE3EA),
                inkBody = Color(0xFFCDD5DF),
                inkSecondary = Color(0xFF909DAB),
                inkTertiary = Color(0xFF768390),
                hairline = Color(0xFF373E47)
            )
        } else {
            base.copy(
                canvas = Color(0xFFF2F4F7),
                groupedCanvas = Color(0xFFEAECEF),
                cardSurface = Color(0xFFF7F8FA),
                feedSurface = Color(0xFFEAECEF),
                elevatedCardSurface = Color(0xFFFFFFFF),
                subtleSurface = Color(0xFFE4E7EC),
                navBarSurface = Color(0xFFE9ECF1),
                tonalPill = Color(0xFFDCE0E6),
                onTonalPill = Color(0xFF1D242E),
                inkPrimary = Color(0xFF1D242E),
                inkBody = Color(0xFF2A323F),
                inkSecondary = Color(0xFF545E6D),
                inkTertiary = Color(0xFF6B7585),
                hairline = Color(0xFFD5DAE2)
            )
        }
    }
}

/**
 * 莫兰迪低饱和版块色彩映射（雾霾蓝 / 鼠尾草绿 / 暖琥珀金 / 浅绯粉）
 */
internal fun resolveMorandiCategoryColors(categoryName: String, isDark: Boolean): Pair<Color, Color> {
    return when {
        categoryName.contains(platformCopy("开发", "phát triển")) || categoryName.contains(platformCopy("快讯", "Tin tức")) || categoryName.contains(platformCopy("读书", "đọc sách")) -> {
            if (isDark) Color(0xFF1E293B) to Color(0xFF93C5FD)
            else Color(0xFFEEF3F8) to Color(0xFF3B6E9C)
        }
        categoryName.contains(platformCopy("资源", "Tài nguyên")) || categoryName.contains(platformCopy("文档", "Tài liệu")) || categoryName.contains(platformCopy("扬帆", "cánh buồm")) -> {
            if (isDark) Color(0xFF143327) to Color(0xFF6EE7B7)
            else Color(0xFFEDF6F0) to Color(0xFF2E7D5B)
        }
        categoryName.contains(platformCopy("搞七", "Làm bảy")) || categoryName.contains(platformCopy("福利", "phúc lợi")) || categoryName.contains(platformCopy("市场", "thị trường")) -> {
            if (isDark) Color(0xFF3B2A10) to Color(0xFFFCD34D)
            else Color(0xFFFDF6E9) to Color(0xFFB7791F)
        }
        else -> {
            if (isDark) Color(0xFF3B1A1F) to Color(0xFFFCA5A5)
            else Color(0xFFFCEFF0) to Color(0xFFC53030)
        }
    }
}

private val detectedDalvikRuntime: Boolean by lazy {
    System.getProperty("java.vm.name")?.contains("Dalvik", ignoreCase = true) == true
}

/** 测试可覆盖钩子：允许无头 JVM UI 测试模拟真实 Dalvik/ART 分支。 */
@Volatile
internal var isDalvikRuntimeOverrideForTests: Boolean? = null

/** 真实 Android Dalvik/ART 运行时（供需要 Android 平台能力的组件区分 headless JVM 测试环境）。 */
internal val isDalvikRuntime: Boolean
    get() = isDalvikRuntimeOverrideForTests ?: detectedDalvikRuntime

/** 悬浮底栏占用高度（不含系统导航区）：外边距 10dp + 胶囊 58dp，再留 12dp 间距。 */
internal val FloatingNavClearance = 80.dp
internal val NavigationTopGap = 6.dp
internal val NavigationBottomGap = 10.dp
internal val ReaderActionMargin = 12.dp

internal val LightPalette = buildLinDoPalette(isDark = false, option = BrandThemeOption.WARM_ORANGE)
internal val DarkPalette = buildLinDoPalette(isDark = true, option = BrandThemeOption.WARM_ORANGE)

internal val LocalPalette = staticCompositionLocalOf { LightPalette }

internal fun buildMaterialSchemeFromPalette(palette: LinDoThemePalette) = if (palette.isDark) {
    darkColorScheme(
        primary = palette.brandGold,
        onPrimary = Color(0xFF101217),
        primaryContainer = palette.activeChipBg,
        onPrimaryContainer = palette.activeChipText,
        secondary = palette.brandGold,
        onSecondary = palette.onAccent,
        secondaryContainer = palette.activeChipBg,
        onSecondaryContainer = palette.activeChipText,
        tertiary = palette.brandGold,
        onTertiary = palette.onAccent,
        tertiaryContainer = palette.activeChipBg,
        onTertiaryContainer = palette.activeChipText,
        surfaceTint = palette.brandGold,
        inversePrimary = if (palette.isDark) palette.themeOption.lightChipText else palette.themeOption.darkChipText,
        background = palette.canvas,
        onBackground = palette.inkPrimary,
        surface = palette.cardSurface,
        onSurface = palette.inkPrimary,
        surfaceVariant = palette.subtleSurface,
        onSurfaceVariant = palette.inkSecondary,
        outlineVariant = palette.hairline
    )
} else {
    lightColorScheme(
        primary = palette.brandGold,
        onPrimary = Color.White,
        primaryContainer = palette.activeChipBg,
        onPrimaryContainer = palette.activeChipText,
        secondary = palette.brandGold,
        onSecondary = palette.onAccent,
        secondaryContainer = palette.activeChipBg,
        onSecondaryContainer = palette.activeChipText,
        tertiary = palette.brandGold,
        onTertiary = palette.onAccent,
        tertiaryContainer = palette.activeChipBg,
        onTertiaryContainer = palette.activeChipText,
        surfaceTint = palette.brandGold,
        inversePrimary = if (palette.isDark) palette.themeOption.lightChipText else palette.themeOption.darkChipText,
        background = palette.canvas,
        onBackground = palette.inkPrimary,
        surface = palette.cardSurface,
        onSurface = palette.inkPrimary,
        surfaceVariant = palette.subtleSurface,
        onSurfaceVariant = palette.inkSecondary,
        outlineVariant = palette.hairline
    )
}

internal val DarkMaterialScheme = buildMaterialSchemeFromPalette(DarkPalette)

internal val LocalFontScale = staticCompositionLocalOf { 0.92f }
internal val LocalTargetFontScale = staticCompositionLocalOf { 0.92f }

