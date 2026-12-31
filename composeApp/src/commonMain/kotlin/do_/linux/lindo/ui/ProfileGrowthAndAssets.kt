package do_.linux.lindo.ui
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.theme.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.ui.components.LinDoIcons

internal const val PROFILE_CONNECT_URL = "https://connect.linux.do/"
internal const val PROFILE_CREDIT_URL = "https://credit.linux.do/"
internal const val PROFILE_CDK_URL = "https://cdk.linux.do/"

/**
 * Compact Profile quick-chip label for Connect (`LD-127` / `#43`).
 * Surfaces upgrade progress for `Lv.0` and `Lv.1` members while keeping `Connect`
 * for `Lv.2+` and unknown/guest states.
 */
internal fun resolveConnectQuickChipLabel(trustLevel: Int?): String =
    if (trustLevel != null && trustLevel in 0..1) {
        platformCopy("Connect 进度", "Tiến độ Connect")
    } else {
        "Connect"
    }

@Composable
internal fun ProfileAssetQuickRow(
    onOpenConnect: () -> Unit,
    onOpenCredit: () -> Unit,
    onOpenCdk: () -> Unit,
    modifier: Modifier = Modifier,
    connectLabel: String = "Connect"
) {
    val palette = LocalPalette.current
    val chipShape = if (palette.isLightweight) RectangleShape else RoundedCornerShape(10.dp)
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val stackLabels = maxWidth < 320.dp * fontScale
        val compactRow = !stackLabels && maxWidth < 345.dp * fontScale
        val chipFontSize = when {
            stackLabels -> 11.sp
            compactRow -> 11.2.sp
            else -> 12.sp
        }
        val iconSize = if (stackLabels || compactRow) 13.5.dp else 14.5.dp
        val chipHPadding = if (stackLabels) 4.dp else if (compactRow) 6.dp else 8.dp
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (stackLabels || compactRow) 6.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val items = listOf(
                Triple(connectLabel, "profile_asset_connect", Triple(LinDoIcons.ShieldCheck, Color(0xFF3B82F6), onOpenConnect)),
                Triple(platformCopy("Credit 积分", "Điểm Credit"), "profile_asset_credit", Triple(LinDoIcons.Coins, Color(0xFFF59E0B), onOpenCredit)),
                Triple("CDK", "profile_asset_cdk", Triple(LinDoIcons.Gift, Color(0xFFEC4899), onOpenCdk))
            )
            items.forEach { (label, tag, meta) ->
                val (iconVec, tint, onClick) = meta
                val chipModifier = Modifier
                    .weight(1f)
                    .heightIn(min = if (stackLabels) 52.dp else 42.dp)
                    .testTag(tag)
                    .clip(chipShape)
                    .background(palette.subtleSurface)
                    .border(0.5.dp, palette.hairline, chipShape)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable(role = Role.Button, onClick = onClick)
                    .padding(horizontal = chipHPadding, vertical = 8.dp)
                val chipContent: @Composable () -> Unit = {
                    Icon(
                        imageVector = iconVec,
                        contentDescription = null,
                        modifier = Modifier.size(iconSize),
                        tint = tint
                    )
                    Text(
                        text = label,
                        fontSize = chipFontSize,
                        lineHeight = (chipFontSize.value + 3f).sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.inkPrimary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (stackLabels) {
                    Column(
                        modifier = chipModifier,
                        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) { chipContent() }
                } else {
                    Row(
                        modifier = chipModifier,
                        horizontalArrangement = Arrangement.spacedBy(if (compactRow) 4.dp else 5.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) { chipContent() }
                }
            }
        }
    }
}
