package do_.linux.lindo.ui
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.components.*
import do_.linux.lindo.ui.theme.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import do_.linux.lindo.core.copy.LinDoCommonCopy
import do_.linux.lindo.ui.components.LinDoIcons

@Composable
internal fun SettingsAction(
    label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    primary: Boolean = false, destructive: Boolean = false, busy: Boolean = false,
    enabled: Boolean = true, icon: ImageVector? = null
) {
    val p = LocalPalette.current
    val shape = if (p.isLightweight) RoundedCornerShape(4.dp) else RoundedCornerShape(8.dp)
    val surface = when {
        destructive -> Color(0xFFDC2626)
        primary -> p.publishBtnBg
        else -> if (p.isDark) p.inkPrimary.copy(alpha = 0.06f).compositeOver(p.cardSurface) else p.subtleSurface
    }
    val ink = when {
        destructive -> Color.White
        primary -> p.publishBtnContent
        else -> p.inkSecondary
    }
    Row(
        modifier.heightIn(min = 36.dp).clip(shape).background(surface)
            .then(if (primary || destructive) Modifier else Modifier.border(0.5.dp, p.hairline, shape))
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(enabled = enabled && !busy, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
    ) {
        if (busy) {
            LinDoBusyButtonLabel(true, LinDoCommonCopy.PROCESSING.text, label, ink)
        } else {
            icon?.let { Icon(it, null, Modifier.size(15.dp), tint = ink) }
            Text(label, fontSize = 13.2.sp, lineHeight = 18.sp, textAlign = TextAlign.Center,
                fontWeight = if (primary || destructive) FontWeight.SemiBold else FontWeight.Medium,
                color = ink, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
internal fun SettingsConfirmation(
    title: String, confirmLabel: String, onDismiss: () -> Unit, onConfirm: () -> Unit,
    dismissLabel: String = LinDoCommonCopy.CANCEL.text, destructive: Boolean = false,
    busy: Boolean = false, confirmModifier: Modifier = Modifier,
    subtitle: String? = null,
    showCloseIcon: Boolean = true,
    titleAction: (@Composable () -> Unit)? = null,
    content: (@Composable () -> Unit)? = null
) {
    SettingsPanel(
        title = title,
        subtitle = subtitle,
        onDismiss = onDismiss,
        busy = busy,
        showCloseIcon = showCloseIcon,
        titleAction = if (busy) null else titleAction
    ) {
        if (content != null) {
            content()
        }
        Spacer(Modifier.height(16.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsAction(dismissLabel, onDismiss, enabled = !busy)
            SettingsAction(confirmLabel, onConfirm, confirmModifier,
                primary = true, destructive = destructive, busy = busy)
        }
    }
}

@Composable
internal fun SettingsPanel(
    title: String, onDismiss: () -> Unit, busy: Boolean = false,
    subtitle: String? = null,
    showCloseIcon: Boolean = false,
    titleAction: (@Composable () -> Unit)? = null,
    body: @Composable ColumnScope.() -> Unit
) {
    val p = LocalPalette.current
    val shape = if (p.isLightweight) LinDoTokens.ShapeXS else RoundedCornerShape(14.dp)
    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        LinDoScaledPopupContent {
            Surface(
                modifier = Modifier.padding(20.dp).widthIn(max = 364.dp).fillMaxWidth(),
                color = p.cardSurface, contentColor = p.inkPrimary,
                shape = shape,
                border = BorderStroke(0.5.dp, p.hairline),
                shadowElevation = 14.dp
            ) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp)
                            .padding(start = 16.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = title,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (!subtitle.isNullOrBlank()) {
                                Text(
                                    text = subtitle,
                                    fontSize = 12.sp,
                                    color = p.inkTertiary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        titleAction?.invoke()
                        if (showCloseIcon) {
                            IconButton(
                                onClick = onDismiss,
                                enabled = !busy,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = LinDoIcons.Close,
                                    contentDescription = platformCopy("关闭", "Đóng"),
                                    modifier = Modifier.size(16.dp),
                                    tint = p.inkSecondary
                                )
                            }
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = p.hairline)
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        body()
                    }
                }
            }
        }
    }
}
