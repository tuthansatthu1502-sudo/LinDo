package do_.linux.lindo.ui
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.auth.*
import do_.linux.lindo.ui.components.*
import do_.linux.lindo.ui.theme.*
import do_.linux.lindo.core.links.NativeFeature
import do_.linux.lindo.core.network.EchRoutingMode
import do_.linux.lindo.core.network.EchRoutingPolicy
import do_.linux.lindo.core.network.LinuxDoRepository
import kotlinx.coroutines.launch

import androidx.compose.animation.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.luminance
import do_.linux.lindo.ui.components.LinDoIcons
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.animation.core.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.copy.ReaderFontScalePreset
import kotlin.math.roundToInt

/**
 * Formats verbose preview version strings (e.g. `1.1.77-beta.4-preview.20261225.1857`)
 * into a concise row badge (`v1.1.77-beta.4 内测`) so trailing version text never squeezes the menu title.
 */
internal fun compactSettingVersionLabel(versionName: String): String {
    val trimmed = versionName.trim().removePrefix("v").removePrefix("V")
    if (trimmed.isEmpty()) return ""
    val previewIdx = trimmed.indexOf("-preview.")
    return if (previewIdx > 0) {
        platformCopy("v${trimmed.substring(0, previewIdx)} 内测", "v${trimmed.substring(0, previewIdx)} thử nghiệm nội bộ")
    } else {
        "v$trimmed"
    }
}

/**
 * Top-level settings group navigation row on Profile main screen (iOS / WeChat / Telegram pattern).
 * Tapping pushes a dedicated secondary settings sub-page so Level-1 and Level-2 menus never mix.
 */
@Composable
internal fun SettingsGroupEntryRow(
    groupKey: String,
    icon: ImageVector,
    title: String,
    summary: String = "",
    showDivider: Boolean = true,
    onClick: () -> Unit
) {
    val palette = LocalPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .background(palette.cardSurface)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .testTag("settings_group_$groupKey")
                .pointerHoverIcon(PointerIcon.Hand)
                .rowClickable(role = Role.Button, onClickLabel = platformCopy("进入$title", "Nhập $tiêu đề")) { onClick() }
                .padding(horizontal = LinDoTokens.PageHorizontalPadding, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, Modifier.size(20.dp), tint = palette.inkSecondary)
            Spacer(Modifier.width(14.dp))
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (summary.isNotBlank()) {
                Spacer(Modifier.width(10.dp))
                Text(
                    text = summary,
                    modifier = Modifier.widthIn(max = 136.dp),
                    fontSize = 12.5.sp,
                    color = palette.inkTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = LinDoIcons.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(14.5.dp),
                tint = palette.inkTertiary
            )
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

/** Inline choices start collapsed; optional description is disclosed via an (i) info icon on the right. */
@Composable
internal fun ExpandableSetting(
    icon: ImageVector,
    title: String,
    value: String,
    expandedValue: String? = null,
    valueMaxWidth: Dp = 124.dp,
    valueVisual: (@Composable () -> Unit)? = null,
    info: String? = null,
    fullWidth: Boolean = false,
    initialExpanded: Boolean = false,
    showDivider: Boolean = true,
    share: NativeFeature? = null,
    rowModifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalPalette.current
    val animations = !palette.isLightweight && LocalLinDoAnimations.current
    var expanded by remember { mutableStateOf(initialExpanded) }
    var infoOpen by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(
            rowModifier.fillMaxWidth().heightIn(min = LinDoTokens.SettingRowHeight)
                .semantics { stateDescription = if (expanded) platformCopy("已展开", "Đã mở rộng") else platformCopy("已收起", "Đã thu gọn") }
                .pointerHoverIcon(PointerIcon.Hand)
                .rowClickable(role = Role.Button, onClickLabel = if (expanded) platformCopy("收起", "Thu gọn") else platformCopy("展开", "Mở rộng")) { expanded = !expanded }
                .padding(horizontal = LinDoTokens.PageHorizontalPadding, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, Modifier.size(20.dp), tint = palette.inkSecondary)
            Spacer(Modifier.width(14.dp))
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                fontSize = 15.sp,
                fontWeight = FontWeight.Normal,
                color = palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val displayedValue = if (expanded) expandedValue else value
            if (!displayedValue.isNullOrBlank()) {
                Spacer(Modifier.width(8.dp))
                if (!expanded && valueVisual != null) {
                    valueVisual()
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    displayedValue,
                    modifier = if (valueMaxWidth != Dp.Unspecified) Modifier.widthIn(max = valueMaxWidth) else Modifier,
                    fontSize = 13.sp,
                    color = palette.inkTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!info.isNullOrBlank()) {
                Spacer(Modifier.width(6.dp))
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
            Spacer(Modifier.width(6.dp))
            if (expanded && share != null && !initialExpanded) CopyFeatureLink(share)
            Icon(if (expanded) LinDoIcons.ChevronUp else LinDoIcons.ChevronDown,
                null, Modifier.size(14.dp), tint = palette.inkTertiary)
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
        AnimatedVisibility(
            visible = expanded,
            enter = if (animations) expandVertically(expandFrom = Alignment.Top) + fadeIn() else EnterTransition.None,
            exit = if (animations) shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut() else ExitTransition.None
        ) {
            Column(
                Modifier.padding(horizontal = LinDoTokens.PageHorizontalPadding)
                    .padding(top = 4.dp, bottom = 12.dp)
                    .then(if (fullWidth) Modifier else Modifier.widthIn(max = 600.dp))
                    .fillMaxWidth(),
                content = content
            )
        }
        if (showDivider) {
            HorizontalDivider(Modifier.padding(start = 50.dp, end = LinDoTokens.PageHorizontalPadding),
                thickness = 0.5.dp, color = palette.hairline)
        }
    }
}

@Composable
internal fun <T> SettingsChoices(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    optionVisual: (@Composable (T, Color) -> Unit)? = null,
    optionTestTag: ((T) -> String)? = null,
    fillRow: Boolean = false,
    onSelect: (T) -> Unit
) {
    val palette = LocalPalette.current
    BoxWithConstraints(Modifier.widthIn(max = if (fillRow) androidx.compose.ui.unit.Dp.Infinity else (options.size * 112 * LocalDensity.current.fontScale).dp)
        .fillMaxWidth().selectableGroup()) {
        // Keep five text sizes on one line when they fit; retain usable targets at larger system text sizes.
        val columns = if (options.size > 3 && maxWidth / options.size < (48 * LocalDensity.current.fontScale).dp) 3 else options.size
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            options.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    row.forEach { option ->
                        val active = option == selected
                        val tag = optionTestTag?.invoke(option)
                        // Keep a 48 dp hit target while the visible segment stays compact.
                        val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                        Box(Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp)
                            .then(if (!tag.isNullOrBlank()) Modifier.testTag(tag) else Modifier)
                            .selectable(selected = active, interactionSource = interaction, indication = null,
                                role = Role.RadioButton, onClick = { onSelect(option) })
                            .padding(horizontal = 2.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                            val tint = if (active) palette.activeChipText else palette.inkSecondary
                            val segShape = if (palette.isLightweight) RectangleShape else RoundedCornerShape(7.dp)
                            Row(Modifier.fillMaxSize().clip(segShape)
                                .background(if (active) palette.activeChipBg else palette.subtleSurface.copy(alpha = 0.65f))
                                .then(if (palette.isLightweight) Modifier.border(0.75.dp, if (active) palette.accent.copy(alpha = 0.32f) else palette.hairline, segShape) else Modifier)
                                .rowStateLayer(interaction, radius = if (palette.isLightweight) 0.dp else 7.dp)
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center) {
                                if (optionVisual != null) {
                                    optionVisual(option, tint)
                                    Spacer(Modifier.width(5.dp))
                                }
                                Text(label(option), fontSize = 13.sp, lineHeight = 18.sp,
                                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                                    color = tint, textAlign = TextAlign.Center)
                            }
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
internal fun SettingsThemeChoices(selected: BrandThemeOption, onSelect: (BrandThemeOption) -> Unit) {
    val palette = LocalPalette.current
    Row(Modifier.widthIn(max = 392.dp).fillMaxWidth()
        .horizontalScroll(rememberScrollState()).selectableGroup()) {
        BrandThemeOption.displayOrder.forEach { option ->
            val active = selected == option
            val swatchShape = if (palette.isLightweight) RectangleShape else CircleShape
            Box(Modifier.size(48.dp).clip(swatchShape)
                .semantics { contentDescription = option.label }
                .selectable(selected = active, role = Role.RadioButton, onClick = { onSelect(option) }),
                contentAlignment = Alignment.Center) {
                Box(Modifier.size(30.dp).border(if (active) 1.dp else 0.dp,
                    if (active) palette.activeChipText else Color.Transparent, swatchShape),
                    contentAlignment = Alignment.Center) {
                    Box(Modifier.size(22.dp).background(option.swatchColor, swatchShape), contentAlignment = Alignment.Center) {
                        if (active) Icon(LinDoIcons.Check, null, Modifier.size(13.dp),
                            tint = if (option.swatchColor.luminance() > 0.4f) Color(0xFF101217) else Color.White)
                    }
                }
            }
        }
    }
}

/** Small previews describe the choice rather than repeating the setting's leading icon. */
@Composable
internal fun SettingsAppearanceVisual(value: String, tint: Color) {
    if (value != "system") {
        Icon(if (value == "light") LinDoIcons.Sun else LinDoIcons.Moon, null,
            Modifier.size(16.dp), tint = tint)
    } else {
        val shape = CircleShape
        Canvas(Modifier.size(16.dp).clip(shape).border(0.8.dp, tint.copy(alpha = 0.6f), shape)) {
            drawRect(if (value == "dark") Color(0xFF17191E) else Color(0xFFF4F6F8))
            if (value == "system") drawRect(Color(0xFF17191E),
                topLeft = androidx.compose.ui.geometry.Offset(size.width / 2, 0f),
                size = androidx.compose.ui.geometry.Size(size.width / 2, size.height))
        }
    }
}

@Composable
internal fun SettingsThemeSwatch(theme: BrandThemeOption) {
    val palette = LocalPalette.current
    val shape = if (palette.isLightweight) RectangleShape else CircleShape
    Box(Modifier.size(18.dp).background(theme.swatchColor, shape)
        .border(0.5.dp, palette.hairline, shape))
}

@Composable
internal fun SettingsFontPreview(scale: Float, tint: Color) {
    Box(Modifier.widthIn(min = 24.dp).heightIn(min = 20.dp), contentAlignment = Alignment.Center) {
        Text("Aa", fontSize = (14 * scale).sp, lineHeight = 20.sp, color = tint,
            maxLines = 1, modifier = Modifier.clearAndSetSemantics {})
    }
}


@Composable
internal fun SettingsToggleRow(
    icon: ImageVector?,
    title: String,
    checked: Boolean,
    hint: String? = null,
    info: String? = null,
    statusNote: String? = null,
    enabled: Boolean = true,
    showDivider: Boolean = true,
    onChange: (Boolean) -> Unit
) {
    val palette = LocalPalette.current
    val animations = !palette.isLightweight && LocalLinDoAnimations.current
    var infoOpen by remember { mutableStateOf(false) }
    val baseExplanation = info ?: hint
    val explanation = when {
        !statusNote.isNullOrBlank() && !baseExplanation.isNullOrBlank() -> "$statusNote。$baseExplanation"
        !statusNote.isNullOrBlank() -> statusNote
        else -> baseExplanation
    }
    val inset = if (icon == null) 0.dp else LinDoTokens.PageHorizontalPadding
    val dividerStart = if (icon == null) 0.dp else 50.dp

    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = LinDoTokens.SettingRowHeight)
                .then(
                    if (enabled) {
                        Modifier.pointerHoverIcon(PointerIcon.Hand)
                            .rowToggleable(value = checked, onValueChange = onChange)
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = inset),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(icon, null, Modifier.size(20.dp), tint = palette.inkSecondary)
                Spacer(Modifier.width(14.dp))
            }
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Normal,
                color = if (enabled) palette.inkPrimary else palette.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (!explanation.isNullOrBlank()) {
                Spacer(Modifier.width(6.dp))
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
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = checked,
                enabled = enabled,
                onCheckedChange = null,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = palette.onAccent,
                    checkedTrackColor = palette.brandGold,
                    disabledCheckedThumbColor = palette.onAccent.copy(alpha = 0.85f),
                    disabledCheckedTrackColor = palette.brandGold.copy(alpha = 0.65f)
                )
            )
        }
        if (!explanation.isNullOrBlank()) {
            AnimatedVisibility(
                visible = infoOpen,
                enter = if (animations) expandVertically(expandFrom = Alignment.Top) + fadeIn() else EnterTransition.None,
                exit = if (animations) shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut() else ExitTransition.None
            ) {
                Text(
                    text = explanation,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = palette.inkSecondary,
                    modifier = Modifier.padding(
                        start = dividerStart,
                        end = inset,
                        bottom = 10.dp
                    )
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(
                Modifier.padding(start = dividerStart, end = inset),
                thickness = 0.5.dp,
                color = palette.hairline
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsFontSlider(selected: ReaderFontScalePreset, onSelect: (ReaderFontScalePreset) -> Unit) {
    val palette = LocalPalette.current
    var position by remember(selected) { mutableFloatStateOf(selected.ordinal.toFloat()) }
    val preview = ReaderFontScalePreset.entries[position.roundToInt().coerceIn(ReaderFontScalePreset.entries.indices)]
    val sliderColors = SliderDefaults.colors(thumbColor = palette.brandGold, activeTrackColor = palette.brandGold,
        inactiveTrackColor = palette.hairline)
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(platformCopy("最小", "Nhỏ nhất"), fontSize = 12.sp, color = palette.inkSecondary)
            Spacer(Modifier.weight(1f))
            Text(preview.labelCopy.text, fontSize = 13.sp, color = palette.activeChipText)
            Spacer(Modifier.weight(1f))
            Text(platformCopy("最大", "Lớn nhất"), fontSize = 12.sp, color = palette.inkSecondary)
        }
        Slider(
            value = position,
            onValueChange = { position = it },
            onValueChangeFinished = {
                val chosen = ReaderFontScalePreset.entries[position.roundToInt().coerceIn(ReaderFontScalePreset.entries.indices)]
                if (chosen != selected) onSelect(chosen)
            },
            valueRange = 0f..ReaderFontScalePreset.entries.lastIndex.toFloat(),
            steps = ReaderFontScalePreset.entries.size - 2,
            modifier = Modifier.fillMaxWidth().semantics {
                contentDescription = platformCopy("阅读字号滑块", "Thanh chỉnh cỡ chữ")
                stateDescription = preview.labelCopy.text
                // Accessibility changes are complete actions, with no pointer-release event.
                setProgress { requested ->
                    if (!requested.isFinite()) false else {
                        val chosen = ReaderFontScalePreset.entries[requested.roundToInt().coerceIn(ReaderFontScalePreset.entries.indices)]
                        position = chosen.ordinal.toFloat()
                        if (chosen != selected) onSelect(chosen)
                        true
                    }
                }
            },
            colors = sliderColors,
            thumb = { Box(Modifier.size(18.dp).background(palette.brandGold, CircleShape)) },
            track = { state -> SliderDefaults.Track(sliderState = state, modifier = Modifier.height(4.dp),
                colors = sliderColors, thumbTrackGapSize = 0.dp, drawStopIndicator = null) }
        )
        // Preview locally while dragging; apply the global scale only when interaction finishes.
        // The surrounding density already includes the selected app scale.
        Text(platformCopy("恰好的字号，让阅读更舒服。", "Chọn cỡ chữ vừa mắt để đọc thoải mái hơn."), fontSize = (16 * preview.scale / selected.scale).sp,
            lineHeight = (24 * preview.scale / selected.scale).sp, color = palette.inkSecondary)
    }
}

private enum class RouteAction(val label: String) {
    IDLE(platformCopy("测试连接", "Kiểm tra kết nối")), TESTING(platformCopy("测试中", "Đang kiểm tra")), OK(platformCopy("连接正常", "Kết nối ổn")), VERIFY(platformCopy("需要验证", "Cần xác minh")),
    LIMITED(platformCopy("请求受限", "Yêu cầu bị giới hạn")), FAILED(platformCopy("未能连接", "Không kết nối được")), CONFIRM(platformCopy("清除记忆", "Xóa bộ nhớ")), CLEARING(platformCopy("清除中", "Đang xóa")),
    CLEARED(platformCopy("已清除记忆", "Đã xóa bộ nhớ")), CLEAR_FAILED(platformCopy("清除失败", "Xóa thất bại"))
}

@Composable
internal fun NetworkRoutingSetting(
    initialExpanded: Boolean = false,
    probe: suspend () -> LinuxDoRepository.ForumProbeResult = { LinuxDoRepository.testForumConnection() }
) {
    if (!EchRoutingPolicy.snapshot.supported) return
    val selected = EchRoutingPolicy.mode
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var state by remember(selected) { mutableStateOf(RouteAction.IDLE) }
    var showForceDirectConfirm by remember { mutableStateOf(false) }
    val clear = EchRoutingPolicy.clearNetworkMemory
    LaunchedEffect(state) {
        if (state !in listOf(RouteAction.IDLE, RouteAction.TESTING, RouteAction.CLEARING)) {
            kotlinx.coroutines.delay(if (state == RouteAction.CONFIRM) 6000 else 3200)
            state = RouteAction.IDLE
        }
    }
    fun runAction(erase: Boolean) {
        if (working || (!erase && EchRoutingPolicy.snapshot.mode != selected)) return
        working = true
        state = if (erase) RouteAction.CLEARING else RouteAction.TESTING
        scope.launch {
            try {
                state = if (erase) {
                    val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { clear?.invoke() == true }
                    if (ok) RouteAction.CLEARED else RouteAction.CLEAR_FAILED
                } else {
                    val response = probe()
                    when {
                        response.challenge -> RouteAction.VERIFY
                        response.deferred || response.status == 429 -> RouteAction.LIMITED
                        response.status in 200..299 -> RouteAction.OK
                        else -> RouteAction.FAILED
                    }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                state = if (erase) RouteAction.CLEAR_FAILED else RouteAction.FAILED
            } finally {
                working = false
            }
        }
    }
    val controls: @Composable () -> Unit = {
        Column(Modifier.widthIn(max = 360.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SettingsChoices(
                options = listOf(EchRoutingMode.SMART_AUTO, EchRoutingMode.FORCE_DIRECT, EchRoutingMode.SYSTEM_DEFAULT),
                selected = selected, label = { it.labelZh }, fillRow = true,
                onSelect = { next ->
                    if (next != selected) {
                        if (next == EchRoutingMode.FORCE_DIRECT) {
                            showForceDirectConfirm = true
                        } else {
                            EchRoutingPolicy.selectMode(next)
                        }
                    }
                }
            )
            if (selected == EchRoutingMode.FORCE_DIRECT) {
                ForceDirectInlineNotice()
            }
            if (showForceDirectConfirm) {
                ForceDirectConfirmDialog(
                    currentMode = selected,
                    onDismiss = { showForceDirectConfirm = false },
                    onConfirm = {
                        showForceDirectConfirm = false
                        EchRoutingPolicy.selectMode(EchRoutingMode.FORCE_DIRECT)
                    }
                )
            }
            RouteActionRow(
                state, !working && EchRoutingPolicy.snapshot.mode == selected, clear != null && !working,
                showClear = clear != null,
                test = { if (state == RouteAction.CONFIRM) state = RouteAction.IDLE else runAction(false) },
                erase = { if (state == RouteAction.CONFIRM) runAction(true) else state = RouteAction.CONFIRM }
            )
            VpnBypassAssistantCard()
            VerificationFaqCollapsibleCard()
        }
    }
    if (initialExpanded) controls() else {
        ExpandableSetting(LinDoIcons.Globe, platformCopy("网络设置", "Cài đặt mạng"), selected.labelZh, share = NativeFeature.NETWORK) {
            controls()
        }
    }
}

@Composable
private fun RouteActionRow(
    state: RouteAction, canProbe: Boolean, canClear: Boolean, showClear: Boolean,
    test: () -> Unit, erase: () -> Unit
) {
    val p = LocalPalette.current
    val confirm = state == RouteAction.CONFIRM
    val success = state == RouteAction.OK || state == RouteAction.CLEARED
    val failure = state == RouteAction.FAILED || state == RouteAction.CLEAR_FAILED
    val color = when {
        success -> p.onSuccessContainer
        failure -> if (p.isDark) Color(0xFFFF9090) else Color(0xFFB33838)
        confirm -> p.inkSecondary
        else -> p.accent
    }
    val shape = if (p.isLightweight) RectangleShape else RoundedCornerShape(10.dp)
    Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        val enabled = confirm || canProbe
        val busy = state == RouteAction.TESTING || state == RouteAction.CLEARING
        val animate = LocalLinDoAnimations.current && !p.isLightweight
        Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(shape)
            .background(if (success) p.successContainer else p.subtleSurface, shape)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .clickable(enabled = enabled, role = Role.Button, onClick = test).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            val tint = if (!enabled && !busy) p.inkTertiary else color
            Crossfade(state, animationSpec = tween(if (animate) 150 else 0)) { current ->
                val icon = when (current) {
                    RouteAction.OK, RouteAction.CLEARED -> LinDoIcons.Check
                    RouteAction.VERIFY, RouteAction.LIMITED, RouteAction.FAILED, RouteAction.CLEAR_FAILED -> LinDoIcons.AlertTriangle
                    RouteAction.CLEARING -> LinDoIcons.Trash
                    RouteAction.CONFIRM -> LinDoIcons.Close
                    else -> LinDoIcons.WifiSpeed
                }
                if (animate && (current == RouteAction.TESTING || current == RouteAction.CLEARING)) {
                    val spin = rememberInfiniteTransition()
                    val degrees by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(820, easing = LinearEasing)))
                    Canvas(Modifier.size(16.dp).rotate(degrees)) {
                        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
                            width = 1.7.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                        drawCircle(tint.copy(alpha = 0.18f), style = stroke)
                        drawArc(tint, -90f, 242f, false, style = stroke)
                    }
                } else Icon(icon, null, Modifier.size(16.dp), tint = tint)
            }
            Spacer(Modifier.width(7.dp))
            Text(if (confirm) platformCopy("取消", "Hủy bỏ") else state.label, fontSize = 13.sp, color = tint, fontWeight = FontWeight.Medium)
        }
        if (showClear) {
            val tint = if (confirm) { if (p.isDark) Color(0xFFFF9090) else Color(0xFFB33838) } else p.inkSecondary
            Row(Modifier.heightIn(min = 48.dp).clip(shape)
                .border(1.dp, if (confirm) tint.copy(alpha = 0.42f) else p.hairline, shape)
                .clickable(enabled = canClear, role = Role.Button, onClick = erase)
                .padding(horizontal = if (confirm) 12.dp else 16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Icon(LinDoIcons.Trash, if (confirm) null else platformCopy("清除网络记忆", "Xóa bộ nhớ mạng"), Modifier.size(16.dp),
                    tint = if (canClear) tint else p.inkTertiary)
                if (confirm) {
                    Spacer(Modifier.width(6.dp))
                    Text(RouteAction.CONFIRM.label, fontSize = 13.sp, color = tint)
                }
            }
        }
    }
}
