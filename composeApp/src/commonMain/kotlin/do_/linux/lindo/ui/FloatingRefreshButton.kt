package do_.linux.lindo.ui
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.navigation.*
import do_.linux.lindo.ui.theme.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

internal const val FLOATING_REFRESH_DEFAULT_Y_RATIO = 0.82f
internal const val FLOATING_REFRESH_MIN_Y_RATIO = 0.08f
internal const val FLOATING_REFRESH_MAX_Y_RATIO = 0.92f

internal data class FloatingRefreshPxPosition(
    val x: Float,
    val y: Float
)

internal data class FloatingRefreshSnapResult(
    val onRight: Boolean,
    val yRatio: Float
)

private data class FloatingRefreshDragBounds(
    val minX: Float,
    val maxX: Float,
    val minY: Float,
    val maxY: Float,
    val containerWidthPx: Float,
    val containerHeightPx: Float,
    val buttonSizePx: Float,
    val leftInsetPx: Float,
    val rightInsetPx: Float,
    val topInsetPx: Float,
    val bottomInsetPx: Float
)

internal data class FloatingRefreshTargetState(
    val label: String,
    val refreshing: Boolean,
    val failed: Boolean,
    val resetKey: Any
)

internal fun clampFloatingRefreshYRatio(raw: Float): Float {
    if (raw.isNaN() || raw.isInfinite()) return FLOATING_REFRESH_DEFAULT_Y_RATIO
    return raw.coerceIn(FLOATING_REFRESH_MIN_Y_RATIO, FLOATING_REFRESH_MAX_Y_RATIO)
}

internal fun resolveFloatingRefreshPxPosition(
    containerWidthPx: Float,
    containerHeightPx: Float,
    buttonSizePx: Float,
    onRight: Boolean,
    yRatio: Float,
    leftInsetPx: Float,
    rightInsetPx: Float,
    topInsetPx: Float,
    bottomInsetPx: Float
): FloatingRefreshPxPosition {
    val minX = leftInsetPx.coerceAtLeast(0f)
    val maxX = (containerWidthPx - rightInsetPx - buttonSizePx).coerceAtLeast(minX)
    val x = if (onRight) maxX else minX

    val minY = topInsetPx.coerceAtLeast(0f)
    val maxY = (containerHeightPx - bottomInsetPx - buttonSizePx).coerceAtLeast(minY)
    val ratio = clampFloatingRefreshYRatio(yRatio)
    val y = minY + ratio * (maxY - minY)

    return FloatingRefreshPxPosition(x = x, y = y)
}

internal fun snapFloatingRefreshDrag(
    x: Float,
    y: Float,
    containerWidthPx: Float,
    containerHeightPx: Float,
    buttonSizePx: Float,
    leftInsetPx: Float,
    rightInsetPx: Float,
    topInsetPx: Float,
    bottomInsetPx: Float
): FloatingRefreshSnapResult {
    val minX = leftInsetPx.coerceAtLeast(0f)
    val maxX = (containerWidthPx - rightInsetPx - buttonSizePx).coerceAtLeast(minX)
    val playableMidX = minX + (maxX - minX + buttonSizePx) / 2f
    val centerX = x + buttonSizePx / 2f
    val onRight = centerX >= playableMidX

    val minY = topInsetPx.coerceAtLeast(0f)
    val maxY = (containerHeightPx - bottomInsetPx - buttonSizePx).coerceAtLeast(minY)
    val spanY = maxY - minY
    val rawRatio = if (spanY > 0.5f) (y - minY) / spanY else FLOATING_REFRESH_DEFAULT_Y_RATIO

    return FloatingRefreshSnapResult(
        onRight = onRight,
        yRatio = clampFloatingRefreshYRatio(rawRatio)
    )
}

@Composable
internal fun LinDoFloatingRefreshButton(
    containerWidth: Dp,
    containerHeight: Dp,
    leftInset: Dp,
    rightInset: Dp,
    topInset: Dp,
    bottomInset: Dp,
    onRight: Boolean,
    yRatio: Float,
    isRefreshing: Boolean,
    failed: Boolean = false,
    resetKey: Any? = Unit,
    targetLabel: String = platformCopy("刷新当前页面", "Làm mới trang hiện tại"),
    buttonSize: Dp = 44.dp,
    onRefresh: () -> Unit,
    onPositionChange: (onRight: Boolean, yRatio: Float) -> Unit
) {
    val palette = LocalPalette.current
    val animations = LocalLinDoAnimations.current
    val density = LocalDensity.current

    val containerWidthPx = with(density) { containerWidth.toPx() }
    val containerHeightPx = with(density) { containerHeight.toPx() }
    val buttonSizePx = with(density) { buttonSize.toPx() }
    val leftInsetPx = with(density) { leftInset.toPx() }
    val rightInsetPx = with(density) { rightInset.toPx() }
    val topInsetPx = with(density) { topInset.toPx() }
    val bottomInsetPx = with(density) { bottomInset.toPx() }

    val resting = resolveFloatingRefreshPxPosition(
        containerWidthPx = containerWidthPx,
        containerHeightPx = containerHeightPx,
        buttonSizePx = buttonSizePx,
        onRight = onRight,
        yRatio = yRatio,
        leftInsetPx = leftInsetPx,
        rightInsetPx = rightInsetPx,
        topInsetPx = topInsetPx,
        bottomInsetPx = bottomInsetPx
    )

    var isDragging by remember { mutableStateOf(false) }
    var dragX by remember { mutableFloatStateOf(resting.x) }
    var dragY by remember { mutableFloatStateOf(resting.y) }

    val animatedX by animateFloatAsState(
        targetValue = if (isDragging) dragX else resting.x,
        animationSpec = if (isDragging || !animations || palette.isLightweight) {
            snap()
        } else {
            spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
        },
        label = "floating_refresh_x"
    )
    val animatedY by animateFloatAsState(
        targetValue = if (isDragging) dragY else resting.y,
        animationSpec = if (isDragging || !animations || palette.isLightweight) {
            snap()
        } else {
            spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium)
        },
        label = "floating_refresh_y"
    )

    val minX = leftInsetPx.coerceAtLeast(0f)
    val maxX = (containerWidthPx - rightInsetPx - buttonSizePx).coerceAtLeast(minX)
    val minY = topInsetPx.coerceAtLeast(0f)
    val maxY = (containerHeightPx - bottomInsetPx - buttonSizePx).coerceAtLeast(minY)

    val currentResting by rememberUpdatedState(resting)
    val currentBounds by rememberUpdatedState(
        FloatingRefreshDragBounds(
            minX = minX,
            maxX = maxX,
            minY = minY,
            maxY = maxY,
            containerWidthPx = containerWidthPx,
            containerHeightPx = containerHeightPx,
            buttonSizePx = buttonSizePx,
            leftInsetPx = leftInsetPx,
            rightInsetPx = rightInsetPx,
            topInsetPx = topInsetPx,
            bottomInsetPx = bottomInsetPx
        )
    )
    val currentOnPositionChange by rememberUpdatedState(onPositionChange)
    val currentOnRefresh by rememberUpdatedState(onRefresh)

    DisposableEffect(Unit) {
        onDispose {
            isDragging = false
        }
    }

    val containerShape = if (palette.isLightweight) RectangleShape else CircleShape
    val surfaceModifier = if (palette.isLightweight) {
        Modifier
            .background(palette.cardSurface, RectangleShape)
            .border(1.dp, palette.hairline, RectangleShape)
    } else {
        Modifier.floatingGlass(palette, CircleShape)
    }

    Box(
        modifier = Modifier
            .zIndex(20f)
            .offset { IntOffset(animatedX.roundToInt(), animatedY.roundToInt()) }
            .size(buttonSize)
            .graphicsLayer {
                val scale = if (isDragging && !palette.isLightweight) 0.95f else 1f
                scaleX = scale
                scaleY = scale
            }
            .testTag("floating_refresh_btn")
            .semantics {
                contentDescription = targetLabel
                stateDescription = if (onRight) "right" else "left"
            }
            .then(surfaceModifier)
            .clip(containerShape)
            .pointerHoverIcon(PointerIcon.Hand)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var gestureDragging = false
                    try {
                        val drag = awaitTouchSlopOrCancellation(down.id) { change, over ->
                            change.consume()
                            val bounds = currentBounds
                            val start = currentResting
                            dragX = (start.x + over.x).coerceIn(bounds.minX, bounds.maxX)
                            dragY = (start.y + over.y).coerceIn(bounds.minY, bounds.maxY)
                        }
                        if (drag != null) {
                            gestureDragging = true
                            isDragging = true
                            val completed = drag(drag.id) { change ->
                                val delta = change.positionChange()
                                if (delta != Offset.Zero) {
                                    val bounds = currentBounds
                                    dragX = (dragX + delta.x).coerceIn(bounds.minX, bounds.maxX)
                                    dragY = (dragY + delta.y).coerceIn(bounds.minY, bounds.maxY)
                                }
                                change.consume()
                            }
                            if (completed) {
                                val bounds = currentBounds
                                val snapped = snapFloatingRefreshDrag(
                                    x = dragX,
                                    y = dragY,
                                    containerWidthPx = bounds.containerWidthPx,
                                    containerHeightPx = bounds.containerHeightPx,
                                    buttonSizePx = bounds.buttonSizePx,
                                    leftInsetPx = bounds.leftInsetPx,
                                    rightInsetPx = bounds.rightInsetPx,
                                    topInsetPx = bounds.topInsetPx,
                                    bottomInsetPx = bounds.bottomInsetPx
                                )
                                gestureDragging = false
                                isDragging = false
                                currentOnPositionChange(snapped.onRight, snapped.yRatio)
                            }
                        }
                    } finally {
                        if (gestureDragging) {
                            gestureDragging = false
                            isDragging = false
                        }
                    }
                }
            }
            .clickable(role = Role.Button) {
                if (!isDragging) {
                    currentOnRefresh()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        LinDoRefreshActionIcon(
            isRefreshing = isRefreshing,
            contentDescription = null,
            size = 19.dp,
            tint = palette.inkPrimary,
            refreshingTint = palette.brandGold,
            failed = failed,
            resetKey = resetKey
        )
    }
}
