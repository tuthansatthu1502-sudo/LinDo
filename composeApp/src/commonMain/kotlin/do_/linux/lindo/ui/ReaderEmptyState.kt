package do_.linux.lindo.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.copy.LinDoReaderCopy
import do_.linux.lindo.ui.components.LinDoIcons
import lindo.composeapp.generated.resources.Res
import lindo.composeapp.generated.resources.lindo_mascot_reading
import org.jetbrains.compose.resources.painterResource

@Composable
internal fun ReaderEmptyState() {
    val palette = LocalPalette.current
    val useStandardMinimal = LocalLinDoHideMascot.current || palette.isLightweight
    if (useStandardMinimal) {
        Box(
            Modifier.fillMaxSize().clipToBounds().testTag("standard_reader_empty"),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val shape = if (palette.isLightweight) RectangleShape else RoundedCornerShape(16.dp)
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(shape)
                        .background(palette.subtleSurface, shape)
                        .border(0.5.dp, palette.hairline, shape)
                        .clearAndSetSemantics {},
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = LinDoIcons.BookOpen,
                        contentDescription = null,
                        modifier = Modifier.size(26.dp),
                        tint = palette.inkSecondary
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    LinDoReaderCopy.EMPTY_READER_PLACEHOLDER.text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.inkSecondary
                )
            }
        }
        return
    }
    Box(Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.sizeIn(maxWidth = 560.dp, maxHeight = 400.dp).fillMaxSize()) {
            val radius = size.minDimension * .5f
            if (radius <= 0f) return@Canvas
            drawCircle(Brush.radialGradient(listOf(palette.brandGold.copy(alpha = .07f), Color.Transparent),
                center, radius), radius)
            val step = 18.dp.toPx()
            val n = (radius / step).toInt()
            for (x in -n..n) for (y in -n..n) {
                val offset = Offset(x * step, y * step)
                val strength = 1f - offset.getDistance() / radius
                if (strength > 0f) drawCircle(palette.inkSecondary.copy(alpha = .20f * strength),
                    1.dp.toPx(), center + offset)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.width(220.dp).height(133.dp).clearAndSetSemantics {},
                contentAlignment = Alignment.Center) {
                Canvas(Modifier.matchParentSize()) {
                    val page = Size(76.dp.toPx(), 94.dp.toPx())
                    val rounding = CornerRadius(7.dp.toPx())
                    fun sheet(x: Float, y: Float, tilt: Float, bookmark: Boolean) {
                        val top = Offset(center.x + x.dp.toPx(), y.dp.toPx())
                        rotate(tilt, top + Offset(page.width / 2, page.height / 2)) {
                            drawRoundRect(lerp(palette.canvas, palette.brandGold, .08f), top, page, rounding)
                            drawRoundRect(palette.inkSecondary.copy(alpha = .25f), top, page, rounding, style = Stroke(1.dp.toPx()))
                            repeat(3) { line ->
                                val start = top + Offset(12.dp.toPx(), (19 + 9 * line).dp.toPx())
                                drawLine(palette.inkSecondary.copy(alpha = .25f - .05f * line), start,
                                    start + Offset(42.dp.toPx(), 0f), 2.dp.toPx())
                            }
                            if (bookmark) {
                                val ribbon = Path().apply {
                                    moveTo(top.x + 54.dp.toPx(), top.y)
                                    relativeLineTo(10.dp.toPx(), 0f)
                                    relativeLineTo(0f, 20.dp.toPx())
                                    relativeLineTo(-5.dp.toPx(), -4.dp.toPx())
                                    relativeLineTo(-5.dp.toPx(), 4.dp.toPx())
                                    close()
                                }
                                drawPath(ribbon, lerp(palette.canvas, palette.brandGold, .64f))
                            }
                        }
                    }
                    sheet(-84f, 16f, -17f, false)
                    sheet(5f, 12f, 13f, true)
                }
                Image(painterResource(Res.drawable.lindo_mascot_reading), contentDescription = null,
                    modifier = Modifier.size(132.dp))
            }
            Spacer(Modifier.height(12.dp))
            Text(LinDoReaderCopy.EMPTY_READER_PLACEHOLDER.text, fontSize = 16.sp,
                fontWeight = FontWeight.Medium, color = palette.inkSecondary)
        }
    }
}
