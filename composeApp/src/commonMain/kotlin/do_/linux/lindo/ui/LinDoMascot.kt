package do_.linux.lindo.ui
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.theme.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.animation.core.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.copy.LinDoAuthCopy
import do_.linux.lindo.core.copy.LinDoCommonCopy
import do_.linux.lindo.core.copy.LinDoMessagesCopy
import do_.linux.lindo.core.copy.UiErrorKind
import do_.linux.lindo.core.copy.isAuthOrPermissionError
import do_.linux.lindo.core.copy.isSiteVerificationError
import do_.linux.lindo.core.copy.shouldOfferChallenge429ManualVerifyAction
import do_.linux.lindo.core.policy.ChallengeLoopNetworkEnv
import do_.linux.lindo.core.network.EchRoutingMode
import do_.linux.lindo.core.network.EchRoutingPolicy
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.network.NetworkPolicyEngine
import do_.linux.lindo.core.network.decideInPlaceNetworkSwitchFromCore
import do_.linux.lindo.core.session.UserApiKeyAuthManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import do_.linux.lindo.ui.components.LinDoIcons
import do_.linux.lindo.ui.components.LocalOpenInAppWebUrl
import do_.linux.lindo.ui.components.LocalRequestGuestLogin

val LocalLinDoAnimations = staticCompositionLocalOf { true }
val LocalLinDoHeavyEffects = staticCompositionLocalOf { false }
val LocalLinDoAllowProgressSpin = staticCompositionLocalOf { false }
val LocalLinDoDarkTheme = staticCompositionLocalOf { false }
val LocalLinDoHideMascot = staticCompositionLocalOf { false }

enum class LinDoMascotState(
    val asset: String,
    val titleCopy: LinDoCommonCopy,
    val detailCopy: LinDoCommonCopy
) {
    Loading("loading", LinDoCommonCopy.LOADING, LinDoCommonCopy.LOADING),
    Refreshing("refreshing", LinDoCommonCopy.REFRESHING, LinDoCommonCopy.REFRESHING),
    NetworkError("error", LinDoCommonCopy.NETWORK_ERROR, LinDoCommonCopy.NETWORK_CONNECTION_ERROR),
    Empty("empty", LinDoCommonCopy.EMPTY_CONTENT, LinDoCommonCopy.EMPTY_CONTENT),
    Success("success", LinDoCommonCopy.COMPLETED, LinDoCommonCopy.COMPLETED),
    End("end", LinDoCommonCopy.NO_MORE, LinDoCommonCopy.NO_MORE);

    val title: String get() = titleCopy.text
    val detail: String get() = detailCopy.text
}

/**
 * 统一品牌状态与 Logo 环形加载组件（对齐 `lindo-ui` Logo + Orbit Loading 规范）：
 * - 加载 / 刷新态展示当前 App Logo + 环形彗星光弧；其余态展示品牌图标；轻量/隐藏吉祥物模式降级为极简 Spinner / 语义图标。
 */
@Composable
fun LinDoMascot(
    state: LinDoMascotState = LinDoMascotState.Loading,
    size: Dp = 80.dp,
    compact: Boolean = false,
    animate: Boolean = true,
    modifier: Modifier = Modifier
) {
    val hideMascot = LocalLinDoHideMascot.current
    val selectedArtwork = LocalLinDoAppIcon.current?.artwork
    val useOfficeIconForState = selectedArtwork?.isOfficeRemix == true
    if (hideMascot && !useOfficeIconForState) {
        val palette = LocalPalette.current
        val indicatorSize = size.coerceIn(16.dp, 32.dp)
        Box(
            modifier = modifier
                .size(if (compact) size else size.coerceAtMost(38.dp))
                .testTag("standard_mascot_fallback_${state.asset}"),
            contentAlignment = Alignment.Center
        ) {
            when (state) {
                LinDoMascotState.Loading, LinDoMascotState.Refreshing -> {
                    val stroke = if (indicatorSize <= 20.dp) 2.dp else 2.4.dp
                    val spinSpinner = animate && !palette.isLightweight &&
                        (LocalLinDoAnimations.current || LocalLinDoAllowProgressSpin.current)
                    if (spinSpinner) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(indicatorSize),
                            strokeWidth = stroke,
                            color = palette.brandGold,
                            trackColor = palette.hairline
                        )
                    } else {
                        CircularProgressIndicator(
                            progress = { 0.72f },
                            modifier = Modifier.size(indicatorSize),
                            strokeWidth = stroke,
                            color = palette.brandGold,
                            trackColor = palette.hairline
                        )
                    }
                }
                LinDoMascotState.NetworkError -> Icon(
                    imageVector = LinDoIcons.AlertTriangle,
                    contentDescription = null,
                    modifier = Modifier.size((indicatorSize * 0.85f).coerceAtLeast(15.dp)),
                    tint = palette.inkSecondary
                )
                LinDoMascotState.Success -> Icon(
                    imageVector = LinDoIcons.Check,
                    contentDescription = null,
                    modifier = Modifier.size((indicatorSize * 0.85f).coerceAtLeast(15.dp)),
                    tint = palette.onSuccessContainer
                )
                LinDoMascotState.Empty -> Icon(
                    imageVector = LinDoIcons.Inbox,
                    contentDescription = null,
                    modifier = Modifier.size((indicatorSize * 0.85f).coerceAtLeast(16.dp)),
                    tint = palette.inkTertiary
                )
                LinDoMascotState.End -> Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(palette.inkTertiary)
                )
            }
        }
        return
    }

    val isActivelyLoading = state in setOf(LinDoMascotState.Loading, LinDoMascotState.Refreshing)
    val moving = !LocalPalette.current.isLightweight && LocalLinDoAnimations.current && animate && isActivelyLoading
    val effectiveArtwork = selectedArtwork ?: LinDoIconArtwork.EmblemAuto

    if (isActivelyLoading) {
        LinDoLogoOrbitLoader(
            artwork = effectiveArtwork,
            size = size,
            compact = compact,
            animate = moving,
            modifier = modifier
        )
    } else {
        Box(
            modifier = modifier.size(size),
            contentAlignment = Alignment.Center
        ) {
            LinDoIconArtworkImage(
                artwork = effectiveArtwork,
                modifier = Modifier.fillMaxSize(),
                respectHideMascot = false
            )
        }
    }
}

@Composable
private fun LinDoLogoOrbitLoader(
    artwork: LinDoIconArtwork,
    size: Dp,
    compact: Boolean,
    animate: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = LocalPalette.current
    val ringSize = if (compact) (size + 8.dp).coerceAtLeast(28.dp) else (size + 16.dp)
    val logoSize = if (compact) (ringSize * 0.64f).coerceAtLeast(16.dp) else (size * 0.72f).coerceAtLeast(24.dp)

    val transition = if (animate) rememberInfiniteTransition(label = "lindo_logo_orbit") else null
    val angle = if (transition != null) {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(1350, easing = LinearEasing)),
            label = "orbit_deg"
        )
    } else rememberUpdatedState(0f)
    val sweep = if (transition != null) {
        transition.animateFloat(
            initialValue = 54f,
            targetValue = 148f,
            animationSpec = infiniteRepeatable(
                animation = tween(675, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "orbit_sweep"
        )
    } else rememberUpdatedState(92f)
    val coreScale = if (transition != null) {
        transition.animateFloat(
            initialValue = 0.96f,
            targetValue = 1.03f,
            animationSpec = infiniteRepeatable(
                animation = tween(1400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "core_scale"
        )
    } else rememberUpdatedState(1f)

    Box(
        modifier = modifier.size(ringSize),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val trackW = (if (compact) 1.8f else 2.0f).dp.toPx()
            val arcW = (if (compact) 2.2f else 2.4f).dp.toPx()
            drawCircle(color = palette.hairline, style = Stroke(width = trackW, cap = StrokeCap.Round))
            drawArc(
                color = palette.brandGold,
                startAngle = angle.value - 90f,
                sweepAngle = sweep.value,
                useCenter = false,
                style = Stroke(width = arcW, cap = StrokeCap.Round)
            )
        }
        LinDoIconArtworkImage(
            artwork = artwork,
            modifier = Modifier
                .size(logoSize)
                .graphicsLayer {
                    scaleX = coreScale.value
                    scaleY = coreScale.value
                },
            respectHideMascot = false
        )
    }
}

/**
 * 灵动三点跳动波浪动效（`• • •`）
 */
@Composable
fun LinDoWaveDots(
    color: Color = LocalPalette.current.inkSecondary,
    dotSize: Dp = 4.dp,
    modifier: Modifier = Modifier
) {
    val moving = !LocalPalette.current.isLightweight && LocalLinDoAnimations.current
    val transition = if (moving) rememberInfiniteTransition(label = "wave_dots") else null
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.5.dp)
    ) {
        repeat(3) { idx ->
            val phaseShift = idx * 150
            val animProgress = if (transition != null) {
                transition.animateFloat(
                    initialValue = 0.25f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 480, delayMillis = 0, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse,
                        initialStartOffset = StartOffset(phaseShift)
                    ),
                    label = "dot_$idx"
                )
            } else rememberUpdatedState(0.625f)
            val p = animProgress.value
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .graphicsLayer {
                        // 以水平中线（0dp）为基准上下对称微幅跳动（±0.82dp），消除原先单向负偏移导致的整体偏上
                        translationY = (0.625f - p) * 2.2f * density
                        alpha = p
                    }
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }
}

/**
 * 全局统一加载组件：
 * - 默认屏幕/容器居中展示：App Logo 环形轨道加载器 + 极简文案（`加载中`）+ 跳动点点点（`•••`）；
 * - `compactInline = true` 时提供紧凑行内模式（用于顶栏胶囊或底部加载条）。
 */
@Composable
fun LinDoLoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color = LocalPalette.current.inkSecondary,
    trackColor: Color = Color.Transparent,
    progress: (() -> Float)? = null,
    label: String = LinDoCommonCopy.LOADING.text,
    state: LinDoMascotState = LinDoMascotState.Loading,
    compactInline: Boolean = false
) {
    val cleanLabel = remember(label) {
        val stripped = label
            .replace(LinDoCommonCopy.MASCOT_PREFIX_FULL.text, "")
            .replace(LinDoCommonCopy.MASCOT_PREFIX_SHORT.text, "")
            .removeSuffix("...")
            .removeSuffix("…")
            .trim()
        when {
            stripped.isEmpty() -> LinDoCommonCopy.LOADING.text
            stripped.length > 16 -> stripped.take(16) + "…"
            else -> stripped
        }
    }

    if (compactInline) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .background(trackColor)
                .semantics(mergeDescendants = true) {
                    liveRegion = LiveRegionMode.Polite
                    progressBarRangeInfo = progress?.invoke()?.takeIf { it.isFinite() }?.let {
                        ProgressBarRangeInfo(it.coerceIn(0f, 1f), 0f..1f)
                    } ?: ProgressBarRangeInfo.Indeterminate
                },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LinDoMascot(state = state, compact = true, size = 24.dp, animate = true)
            Spacer(Modifier.width(7.dp))
            Text(cleanLabel, fontSize = 12.sp, lineHeight = 16.sp, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.width(4.dp))
            LinDoWaveDots(color = color, dotSize = 3.5.dp)
        }
    } else {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 180.dp)
                .background(trackColor)
                .padding(vertical = 24.dp)
                .semantics(mergeDescendants = true) {
                    liveRegion = LiveRegionMode.Polite
                    progressBarRangeInfo = progress?.invoke()?.takeIf { it.isFinite() }?.let {
                        ProgressBarRangeInfo(it.coerceIn(0f, 1f), 0f..1f)
                    } ?: ProgressBarRangeInfo.Indeterminate
                },
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                LinDoMascot(
                    state = state,
                    compact = false,
                    size = 56.dp,
                    animate = true
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = cleanLabel,
                        fontSize = 12.5.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = color,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.width(5.dp))
                    LinDoWaveDots(color = color, dotSize = 4.dp)
                    progress?.invoke()?.takeIf { it.isFinite() }?.let { value ->
                        Spacer(Modifier.width(6.dp))
                        Text("${(value.coerceIn(0f, 1f) * 100).toInt()}%", fontSize = 11.sp, color = color)
                    }
                }
            }
        }
    }
}

@Composable
internal fun rememberHasActiveRateLimitCountdown(): Boolean {
    val serverRateLimitUntil by LinuxDoRepository.serverRateLimitUntilMs.collectAsState()
    var nowMs by remember(serverRateLimitUntil) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(serverRateLimitUntil) {
        val remain = serverRateLimitUntil - System.currentTimeMillis()
        if (remain > 0L) {
            kotlinx.coroutines.delay(remain.coerceAtMost(604_800_000L) + 50L)
            nowMs = System.currentTimeMillis()
        }
    }
    return serverRateLimitUntil > nowMs
}

/**
 * 全局统一极简状态提示组件（无权限 / 需登录 / 空状态 / 异常）：
 * 仅保留「单个无背景矢量图标 + 一行灰色小字 + 可选无背景简洁文字动作」，全站视觉严丝合缝统一。
 */
@Composable
fun LinDoStatusNotice(
    message: String,
    icon: ImageVector = LinDoIcons.Inbox,
    iconSize: Dp = 21.dp,
    actionLabel: String? = null,
    actionIcon: ImageVector? = null,
    emphasizeAction: Boolean = false,
    onAction: (() -> Unit)? = null,
    secondaryActionLabel: String? = null,
    secondaryActionIcon: ImageVector? = null,
    emphasizeSecondaryAction: Boolean = false,
    onSecondaryAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalPalette.current
    val hasPrimary = onAction != null && !actionLabel.isNullOrBlank()
    val hasSecondary = onSecondaryAction != null && !secondaryActionLabel.isNullOrBlank()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 20.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(iconSize),
            tint = palette.inkTertiary
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = message,
            color = palette.inkSecondary,
            fontSize = 12.5.sp,
            lineHeight = 18.sp,
            textAlign = TextAlign.Center
        )
        if (hasPrimary || hasSecondary) {
            Spacer(Modifier.height(4.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (hasPrimary) {
                    val actionTint = if (emphasizeAction) palette.activeChipText else palette.inkSecondary
                    TextButton(
                        onClick = onAction!!,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                    ) {
                        if (actionIcon != null) {
                            Icon(
                                imageVector = actionIcon,
                                contentDescription = null,
                                modifier = Modifier.size(13.dp),
                                tint = actionTint
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            text = actionLabel!!,
                            color = actionTint,
                            fontSize = 12.5.sp,
                            fontWeight = if (emphasizeAction) FontWeight.SemiBold else FontWeight.Medium
                        )
                    }
                }
                if (hasSecondary) {
                    val secondaryTint = if (emphasizeSecondaryAction) palette.activeChipText else palette.inkSecondary
                    TextButton(
                        onClick = onSecondaryAction!!,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                    ) {
                        if (secondaryActionIcon != null) {
                            Icon(
                                imageVector = secondaryActionIcon,
                                contentDescription = null,
                                modifier = Modifier.size(13.dp),
                                tint = secondaryTint
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            text = secondaryActionLabel!!,
                            color = secondaryTint,
                            fontSize = 12.5.sp,
                            fontWeight = if (emphasizeSecondaryAction) FontWeight.SemiBold else FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LinDoStatePanel(
    state: LinDoMascotState,
    title: String = state.title,
    detail: String? = state.detail,
    onRetry: (() -> Unit)? = null,
    actionLabel: String = if (state == LinDoMascotState.NetworkError) LinDoCommonCopy.RETRY.text else LinDoCommonCopy.REFRESH.text,
    modifier: Modifier = Modifier,
    iconOverride: ImageVector? = null,
    showActionIcon: Boolean = true,
    emphasizeAction: Boolean = false,
    isChallenge429: Boolean = false,
    onVerify: (() -> Unit)? = null,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null
) {
    if (state in setOf(LinDoMascotState.Loading, LinDoMascotState.Refreshing) && onRetry == null) {
        LinDoLoadingIndicator(
            modifier = modifier,
            label = title,
            state = state
        )
        return
    }
    val displayMessage = when {
        state == LinDoMascotState.NetworkError -> detail?.takeIf { it.isNotBlank() } ?: title
        !detail.isNullOrBlank() && detail != title && detail != state.detail -> detail
        else -> title
    }
    val openWeb = LocalOpenInAppWebUrl.current
    val requestGuestLogin = LocalRequestGuestLogin.current
    val isAuthorized = UserApiKeyAuthManager.isAuthorized()
    val errorKind = UiErrorKind.classify(displayMessage, isAuthorized)
    val hasActiveCountdown = rememberHasActiveRateLimitCountdown()
    val verifyCallback: (() -> Unit)? = onVerify ?: openWeb?.let { open ->
        { open("https://linux.do/challenge#lindo-verify") }
    }
    val isSiteVerify = state == LinDoMascotState.NetworkError &&
        (errorKind == UiErrorKind.SITE_VERIFICATION || displayMessage.isSiteVerificationError()) &&
        verifyCallback != null
    val offerDualVerifyAndRetry = state == LinDoMascotState.NetworkError &&
        !isSiteVerify &&
        verifyCallback != null &&
        shouldOfferChallenge429ManualVerifyAction(
            message = displayMessage,
            isChallenge429 = isChallenge429,
            hasActiveRateLimitCountdown = hasActiveCountdown
        )
    val isPermissionOrAuth = errorKind == UiErrorKind.GUEST_LOGIN_REQUIRED ||
        errorKind == UiErrorKind.AUTH_OR_PERMISSION ||
        displayMessage.isAuthOrPermissionError()
    val isGuestLoginNeeded = !isSiteVerify &&
        !offerDualVerifyAndRetry &&
        !isAuthorized &&
        isPermissionOrAuth &&
        requestGuestLogin != null
    val resolvedIcon = iconOverride ?: when {
        isPermissionOrAuth -> LinDoIcons.FaLock
        offerDualVerifyAndRetry -> LinDoIcons.ShieldCheck
        state == LinDoMascotState.NetworkError -> LinDoIcons.InfoCircle
        state == LinDoMascotState.Success -> LinDoIcons.Check
        else -> LinDoIcons.Inbox
    }
    val resolvedIconSize = if (resolvedIcon == LinDoIcons.FaLock) 19.dp else 21.dp
    val resolvedAction: (() -> Unit)? = when {
        isSiteVerify -> verifyCallback
        offerDualVerifyAndRetry -> verifyCallback
        isGuestLoginNeeded -> ({ requestGuestLogin?.invoke(LinDoAuthCopy.GUEST_VIEW_CONTENT_TITLE.text, displayMessage) })
        else -> onRetry
    }
    val resolvedActionLabel = when {
        resolvedAction == null -> null
        offerDualVerifyAndRetry -> LinDoCommonCopy.GO_VERIFY.text
        isSiteVerify -> LinDoCommonCopy.OPEN_WEB_VERIFY.text
        isGuestLoginNeeded && actionLabel == LinDoCommonCopy.RETRY.text -> LinDoCommonCopy.GO_LOGIN.text
        else -> actionLabel
    }
    val resolvedActionIcon = when {
        resolvedAction == null -> null
        offerDualVerifyAndRetry -> LinDoIcons.ShieldCheck
        showActionIcon && !isPermissionOrAuth && !isSiteVerify -> LinDoIcons.Refresh
        else -> null
    }
    val offerRefreshAlongsideVerify = (offerDualVerifyAndRetry || isSiteVerify) && onRetry != null && onRetry !== resolvedAction
    val fallbackSecondaryLabel = if (
        actionLabel == resolvedActionLabel ||
        actionLabel == LinDoCommonCopy.OPEN_WEB_VERIFY.text ||
        actionLabel == LinDoCommonCopy.GO_VERIFY.text
    ) {
        LinDoCommonCopy.RETRY.text
    } else {
        actionLabel
    }
    val effectiveSecondaryLabel = if (offerRefreshAlongsideVerify && secondaryActionLabel == null) fallbackSecondaryLabel else secondaryActionLabel
    val effectiveSecondaryIcon = if (offerRefreshAlongsideVerify && secondaryActionLabel == null) LinDoIcons.Refresh else null
    val effectiveSecondaryAction: (() -> Unit)? = if (offerRefreshAlongsideVerify && secondaryActionLabel == null) onRetry else onSecondaryAction
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        LinDoStatusNotice(
            message = displayMessage,
            icon = resolvedIcon,
            iconSize = resolvedIconSize,
            actionLabel = resolvedActionLabel,
            actionIcon = resolvedActionIcon,
            emphasizeAction = emphasizeAction || isPermissionOrAuth || isSiteVerify || offerDualVerifyAndRetry,
            onAction = resolvedAction,
            secondaryActionLabel = effectiveSecondaryLabel,
            secondaryActionIcon = effectiveSecondaryIcon,
            emphasizeSecondaryAction = false,
            onSecondaryAction = effectiveSecondaryAction
        )
        if (state == LinDoMascotState.NetworkError && onRetry != null && !isPermissionOrAuth && !isSiteVerify) {
            InPlaceNetworkSwitchStrip(
                errorMessage = displayMessage,
                isCfChallenge = offerDualVerifyAndRetry,
                compact = false,
                onRetry = onRetry,
                modifier = Modifier.padding(top = 10.dp)
            )
        }
    }
}

/**
 * LD-186: Reusable in-place quick network mode switcher (lindo-ui StatusBanner neutral amber spec)
 * backed 100% by Rust Core `ug_decide_in_place_network_switch`.
 */
@Composable
fun InPlaceNetworkSwitchStrip(
    errorMessage: String,
    isCfChallenge: Boolean = false,
    compact: Boolean = false,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val snap = EchRoutingPolicy.snapshot
    if (!snap.supported) return
    val currentMode = EchRoutingPolicy.mode
    val rateLimitDeadline by LinuxDoRepository.serverRateLimitUntilMs.collectAsState()
    val remainSecs = ((rateLimitDeadline - System.currentTimeMillis()).coerceAtLeast(0L) + 999L) / 1000L
    val decision = remember(errorMessage, isCfChallenge, currentMode, snap.vpnActive, snap.upstreamFakeIpDetected, snap.vpnLockdownYielded, remainSecs) {
        decideInPlaceNetworkSwitchFromCore(
            isBackground = false,
            isOffline = false,
            httpStatus = if (remainSecs > 0L) 429 else 0,
            retryAfterSecs = remainSecs,
            isCfChallenge = isCfChallenge,
            errorText = errorMessage,
            echSupported = snap.supported,
            echMode = currentMode,
            proxyOrVpnActive = snap.vpnActive || snap.upstreamFakeIpDetected,
            vpnYielded = snap.vpnLockdownYielded
        )
    }
    if (!decision.show) return
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    var switching by remember { mutableStateOf(false) }
    var pendingConfirmForceDirect by remember { mutableStateOf(false) }
    val amberAccent = Color(0xFFD97706)
    val bannerBg = palette.subtleSurface
    val bannerBorder = amberAccent.copy(alpha = 0.36f)
    val tonalBg = amberAccent.copy(alpha = 0.14f)
    val shortLabel: (EchRoutingMode) -> String = { m ->
        when (m) {
            EchRoutingMode.FORCE_DIRECT -> platformCopy("内置直连", "Tích hợp kết nối trực tiếp")
            EchRoutingMode.SMART_AUTO -> platformCopy("代理优先", "Ưu tiên proxy")
            EchRoutingMode.SYSTEM_DEFAULT -> platformCopy("跟随系统", "Theo hệ thống")
        }
    }
    fun executeSwitchAndRetry(target: EchRoutingMode) {
        if (switching) return
        switching = true
        scope.launch {
            try {
                if (EchRoutingPolicy.mode != target) {
                    EchRoutingPolicy.selectMode(target)
                    delay(220L)
                }
                onRetry()
            } finally {
                switching = false
            }
        }
    }
    fun switchAndRetry(target: EchRoutingMode) {
        if (switching) return
        if (target == EchRoutingMode.FORCE_DIRECT && currentMode != EchRoutingMode.FORCE_DIRECT) {
            pendingConfirmForceDirect = true
            return
        }
        executeSwitchAndRetry(target)
    }
    if (pendingConfirmForceDirect) {
        ForceDirectConfirmDialog(
            currentMode = currentMode,
            onDismiss = { pendingConfirmForceDirect = false },
            onConfirm = {
                pendingConfirmForceDirect = false
                executeSwitchAndRetry(EchRoutingMode.FORCE_DIRECT)
            }
        )
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 400.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bannerBg)
            .border(0.5.dp, bannerBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = if (compact) 10.dp else 12.dp, vertical = if (compact) 8.dp else 10.dp)
            .testTag("in_place_network_switch_strip"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                imageVector = LinDoIcons.WifiSpeed,
                contentDescription = null,
                modifier = Modifier.size(15.dp).padding(top = 1.dp),
                tint = amberAccent
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = decision.title,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.inkPrimary
                )
                if (decision.subtitle.isNotBlank()) {
                    Text(
                        text = decision.subtitle,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = palette.inkSecondary
                    )
                }
            }
        }
        val rec = decision.recommendedMode
        if (rec != null && rec != currentMode) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                Surface(
                    onClick = { switchAndRetry(rec) },
                    enabled = !switching,
                    shape = RoundedCornerShape(6.dp),
                    color = tonalBg,
                    border = androidx.compose.foundation.BorderStroke(0.5.dp, amberAccent.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = LinDoIcons.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = palette.inkPrimary
                        )
                        Text(
                            text = if (switching) platformCopy("正在切换并重试…", "Đang chuyển đổi và thử lại...") else decision.primaryActionLabel,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.inkPrimary
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(palette.cardSurface.copy(alpha = 0.65f))
                .border(0.5.dp, palette.hairline, RoundedCornerShape(6.dp))
                .padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            decision.availableModes.forEach { modeOption ->
                val active = modeOption == currentMode
                Surface(
                    onClick = { switchAndRetry(modeOption) },
                    enabled = !switching,
                    shape = RoundedCornerShape(5.dp),
                    color = if (active) palette.cardSurface else Color.Transparent,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = shortLabel(modeOption),
                            fontSize = 11.5.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (active) palette.inkPrimary else palette.inkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LinDoEmptyState(
    message: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = LinDoIcons.Inbox,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    showMascot: Boolean = false
) {
    val isRestricted = message.isAuthOrPermissionError()
    if (showMascot && !isRestricted) {
        Column(modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            LinDoMascot(state = LinDoMascotState.Empty, size = 48.dp, animate = false)
            Spacer(Modifier.height(12.dp))
            Text(message, fontSize = 14.sp, color = LocalPalette.current.inkSecondary, textAlign = TextAlign.Center)
            if (actionLabel != null && onAction != null) TextButton(onClick = onAction) { Text(actionLabel) }
        }
        return
    }
    val resolvedIcon = if (isRestricted && icon == LinDoIcons.Inbox) LinDoIcons.FaLock else icon
    LinDoStatusNotice(
        message = message,
        icon = resolvedIcon,
        iconSize = if (resolvedIcon == LinDoIcons.FaLock) 19.dp else 21.dp,
        actionLabel = actionLabel,
        emphasizeAction = onAction != null,
        onAction = onAction,
        modifier = modifier
    )
}

@Composable
fun LinDoFeedbackRow(
    message: String,
    state: LinDoMascotState,
    modifier: Modifier = Modifier,
    onVerifyClick: (() -> Unit)? = null,
    verifyActionTestTag: String? = null
) {
    val palette = LocalPalette.current
    val secondaryText = palette.inkSecondary
    val openWeb = LocalOpenInAppWebUrl.current
    val hasActiveCountdown = rememberHasActiveRateLimitCountdown()
    val showSiteVerifyAction = state == LinDoMascotState.NetworkError &&
        (onVerifyClick != null || openWeb != null) &&
        (message.isSiteVerificationError() || shouldOfferChallenge429ManualVerifyAction(
            message = message,
            hasActiveRateLimitCountdown = hasActiveCountdown
        ))
    Row(
        modifier = modifier
            .then(if (showSiteVerifyAction) Modifier.fillMaxWidth() else Modifier)
            .heightIn(min = 22.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically
    ) {
        LinDoMascot(state = state, compact = true, size = 18.dp)
        Spacer(Modifier.width(5.dp))
        Text(
            text = message,
            modifier = Modifier.weight(1f, fill = showSiteVerifyAction),
            fontSize = 11.5.sp,
            lineHeight = 15.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            color = secondaryText
        )
        if (showSiteVerifyAction) {
            TextButton(
                onClick = {
                    if (onVerifyClick != null) {
                        onVerifyClick()
                    } else {
                        openWeb?.invoke("https://linux.do/")
                    }
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier
                    .heightIn(min = 28.dp)
                    .then(
                        if (!verifyActionTestTag.isNullOrBlank()) Modifier.testTag(verifyActionTestTag)
                        else Modifier
                    )
            ) {
                Text(
                    text = LinDoCommonCopy.GO_VERIFY.text,
                    fontSize = 11.8.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.activeChipText
                )
            }
        }
    }
}

@Composable
fun LinDoBusyButtonLabel(busy: Boolean, busyLabel: String, label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        if (busy) LinDoMascot(state = LinDoMascotState.Loading, compact = true, size = 18.dp)
        Text(
            text = if (busy) busyLabel else label,
            color = color,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Debug-only entry is guarded by FLAG_DEBUGGABLE in MainActivity. */
@Composable
fun LinDoMascotGallery(onClose: () -> Unit, onThemeChanged: (Boolean) -> Unit = {}, systemAnimationsEnabled: Boolean = true) {
    var dark by remember { mutableStateOf(false) }
    var animate by remember { mutableStateOf(true) }
    var transition by remember { mutableStateOf(false) }
    LaunchedEffect(dark) { onThemeChanged(dark) }
    CompositionLocalProvider(LocalLinDoAnimations provides (animate && systemAnimationsEnabled), LocalLinDoDarkTheme provides dark) {
        MaterialTheme(colorScheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
            primary = Color(0xFFF6B73C), onPrimary = Color(0xFF342820),
            primaryContainer = if (dark) Color(0xFF54411E) else Color(0xFFFFE8B0),
            onPrimaryContainer = if (dark) Color(0xFFFFE8B0) else Color(0xFF342820)
        )) {
            if (transition) {
                LinDoMascotLoginTransitionView(isDark = dark, progress = Float.NaN, onCancel = { transition = false })
            } else {
                Column(Modifier.fillMaxSize().background(if (dark) Color(0xFF191815) else Color(0xFFFFFCF7))
                    .windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(20.dp)) {
                    LinDoBrandWordmark(isDark = dark)
                    Spacer(Modifier.height(12.dp))
                    Text(LinDoMessagesCopy.MASCOT_GALLERY_TITLE.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(LinDoMessagesCopy.MASCOT_PLAY_ANIMATION.text, Modifier.weight(1f))
                        Switch(checked = animate, onCheckedChange = { animate = it })
                        TextButton(onClick = { dark = !dark }) {
                            Text(if (dark) LinDoMessagesCopy.MASCOT_THEME_LIGHT.text else LinDoMessagesCopy.MASCOT_THEME_DARK.text)
                        }
                    }
                    LinDoMascotState.entries.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            pair.forEach { state ->
                                Column(Modifier.weight(1f).padding(bottom = 12.dp)
                                    .border(1.dp, if (dark) Color(0xFF3E372E) else Color(0xFFE9E0D3), RoundedCornerShape(20.dp))
                                    .padding(vertical = 12.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    LinDoMascot(state = state, size = 72.dp)
                                    Text(state.title, fontSize = 11.sp, textAlign = TextAlign.Center)
                                }
                            }
                        }
                    }
                    LinDoLoadingIndicator(label = LinDoMessagesCopy.MASCOT_INLINE_PREVIEW_LABEL.text)
                    Button(onClick = { transition = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(LinDoMessagesCopy.MASCOT_VIEW_LOGIN_TRANSITION.text)
                    }
                    TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
                        Text(LinDoMessagesCopy.MASCOT_BACK_TO_WELCOME.text)
                    }
                }
            }
        }
    }
}

/** Inline failure is never represented by the successful-empty illustration. */
@Composable
fun LinDoLoadFailure(message: String, onRetry: () -> Unit) {
    LinDoLoadFailure(message = message, isChallenge429 = false, onVerify = null, onRetry = onRetry)
}

@Composable
fun LinDoLoadFailure(
    message: String,
    isChallenge429: Boolean,
    onVerify: (() -> Unit)? = null,
    onRetry: () -> Unit
) {
    val palette = LocalPalette.current
    val secondaryText = palette.inkSecondary
    val openWeb = LocalOpenInAppWebUrl.current
    val requestGuestLogin = LocalRequestGuestLogin.current
    val isAuthorized = UserApiKeyAuthManager.isAuthorized()
    val errorKind = UiErrorKind.classify(message, isAuthorized)
    val hasActiveCountdown = rememberHasActiveRateLimitCountdown()
    val verifyCallback: (() -> Unit)? = onVerify ?: openWeb?.let { open ->
        { open("https://linux.do/challenge#lindo-verify") }
    }
    val isSiteVerify = (errorKind == UiErrorKind.SITE_VERIFICATION || message.isSiteVerificationError()) && verifyCallback != null
    val offerDualVerifyAndRetry = !isSiteVerify &&
        verifyCallback != null &&
        shouldOfferChallenge429ManualVerifyAction(
            message = message,
            isChallenge429 = isChallenge429,
            hasActiveRateLimitCountdown = hasActiveCountdown
        )
    val isGuestLogin = !isSiteVerify &&
        !offerDualVerifyAndRetry &&
        requestGuestLogin != null &&
        (errorKind == UiErrorKind.GUEST_LOGIN_REQUIRED || (!isAuthorized && message.isAuthOrPermissionError()))
    val highlightAction = isSiteVerify || isGuestLogin
    val actionColor = if (highlightAction) palette.activeChipText else secondaryText
    Column(modifier = Modifier.fillMaxWidth()) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isGuestLogin) {
            Icon(
                imageVector = LinDoIcons.FaLock,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = secondaryText
            )
        } else {
            LinDoMascot(LinDoMascotState.NetworkError, size = 20.dp, compact = true, animate = false)
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = message,
            modifier = Modifier.weight(1f),
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = secondaryText
        )
        if (offerDualVerifyAndRetry || isSiteVerify) {
            TextButton(
                onClick = verifyCallback!!,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = LinDoCommonCopy.GO_VERIFY.text,
                    fontSize = 11.8.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.activeChipText,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        TextButton(
            onClick = {
                when {
                    isGuestLogin -> requestGuestLogin?.invoke(LinDoAuthCopy.GUEST_VIEW_CONTENT_TITLE.text, message)
                    else -> onRetry()
                }
            },
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
        ) {
            if (!isGuestLogin) {
                Icon(
                    imageVector = LinDoIcons.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(13.dp),
                    tint = if (isSiteVerify) palette.inkSecondary else actionColor
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = when {
                    isGuestLogin -> LinDoCommonCopy.GO_LOGIN.text
                    else -> LinDoCommonCopy.RETRY.text
                },
                fontSize = 11.8.sp,
                fontWeight = if (isGuestLogin) FontWeight.SemiBold else FontWeight.Normal,
                color = if (isSiteVerify) palette.inkSecondary else actionColor,
                maxLines = 1,
                softWrap = false
            )
        }
    }
    if (!isGuestLogin && !isSiteVerify) {
        InPlaceNetworkSwitchStrip(
            errorMessage = message,
            isCfChallenge = offerDualVerifyAndRetry,
            compact = true,
            onRetry = onRetry,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
        )
    }
    }
}
