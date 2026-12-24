package do_.linux.lindo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

internal fun verticalScrubberFractionForFloor(floor: Int, totalFloors: Int): Float {
    if (totalFloors <= 1) return 0f
    return ((floor - 1).toFloat() / (totalFloors - 1).toFloat()).coerceIn(0f, 1f)
}

internal fun floorForVerticalScrubberFraction(fraction: Float, totalFloors: Int): Int {
    if (totalFloors <= 1) return 1
    val clamped = fraction.coerceIn(0f, 1f)
    return (1 + (clamped * (totalFloors - 1)).roundToInt()).coerceIn(1, totalFloors)
}

@Composable
internal fun VerticalFloorScrubber(
    enabled: Boolean,
    currentFloor: Int,
    totalFloors: Int,
    onJump: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!enabled || totalFloors <= 1) return

    val palette = LocalPalette.current
    val density = LocalDensity.current
    val trackHeight = 172.dp
    val thumbHeight = 22.dp
    var trackHeightPx by remember { mutableStateOf(with(density) { trackHeight.toPx() }) }
    var scrubFloor by remember(totalFloors) { mutableStateOf<Int?>(null) }

    val displayFloor = scrubFloor ?: currentFloor.coerceIn(1, totalFloors)
    val activeFraction = verticalScrubberFractionForFloor(displayFloor, totalFloors)
    val thumbHeightPx = with(density) { thumbHeight.toPx() }
    val usableRangePx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
    val thumbOffsetY = (activeFraction * usableRangePx).roundToInt()

    Row(
        modifier = modifier.padding(end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val preview = scrubFloor
        if (preview != null) {
            Box(
                modifier = Modifier
                    .testTag("vertical_floor_scrubber_bubble")
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.cardSurface.copy(alpha = 0.96f))
                    .border(0.6.dp, palette.brandGold.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "#$preview / $totalFloors",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.brandGold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        Box(
            modifier = Modifier
                .testTag("vertical_floor_scrubber")
                .width(24.dp)
                .height(trackHeight)
                .onSizeChanged { size ->
                    if (size.height > 0) trackHeightPx = size.height.toFloat()
                }
                .pointerInput(totalFloors) {
                    detectVerticalDragGestures(
                        onDragStart = { startOffset ->
                            val height = size.height.coerceAtLeast(1).toFloat()
                            scrubFloor = floorForVerticalScrubberFraction(startOffset.y / height, totalFloors)
                        },
                        onDragEnd = {
                            val target = scrubFloor
                            scrubFloor = null
                            if (target != null) onJump(target)
                        },
                        onDragCancel = {
                            scrubFloor = null
                        },
                        onVerticalDrag = { change, _ ->
                            change.consume()
                            val height = size.height.coerceAtLeast(1).toFloat()
                            scrubFloor = floorForVerticalScrubberFraction(change.position.y / height, totalFloors)
                        }
                    )
                },
            contentAlignment = Alignment.TopCenter
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(trackHeight)
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.inkTertiary.copy(alpha = if (scrubFloor != null) 0.28f else 0.16f))
            )
            Box(
                modifier = Modifier
                    .offset { IntOffset(0, thumbOffsetY) }
                    .width(10.dp)
                    .height(thumbHeight)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (scrubFloor != null) palette.brandGold
                        else palette.inkSecondary.copy(alpha = 0.62f)
                    )
                    .border(
                        0.5.dp,
                        palette.cardSurface.copy(alpha = 0.65f),
                        RoundedCornerShape(999.dp)
                    )
            )
        }
    }
}
