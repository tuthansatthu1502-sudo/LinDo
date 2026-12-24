package do_.linux.lindo.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.connect.UserPresenceService
import do_.linux.lindo.core.network.EchRoutingPolicy
import do_.linux.lindo.core.network.MobileVpnBypassSnapshot
import do_.linux.lindo.core.network.VpnBypassAssistantBridge
import do_.linux.lindo.core.network.VpnBypassRouteState
import do_.linux.lindo.core.network.resolveVpnBypassRouteState
import do_.linux.lindo.ui.components.LinDoIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal object VpnBypassTestTags {
    const val TOGGLE = "vpn_bypass_toggle"
    const val CONTENT = "vpn_bypass_content"
    const val BADGE = "vpn_bypass_badge"
    const val RECHECK = "vpn_bypass_recheck"
}

@Composable
internal fun VpnBypassAssistantCard(
    modifier: Modifier = Modifier,
    initialExpanded: Boolean = false
) {
    val provider = VpnBypassAssistantBridge.scanProvider ?: return
    val p = LocalPalette.current
    val animations = LocalLinDoAnimations.current && !p.isLightweight
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val echSnap = EchRoutingPolicy.snapshot
    val isForeground = UserPresenceService.isForegroundState
    var expanded by remember(initialExpanded) { mutableStateOf(initialExpanded) }
    var snapshot by remember(provider) { mutableStateOf<MobileVpnBypassSnapshot?>(null) }
    var rechecking by remember { mutableStateOf(false) }
    var awaitingReturnRecheck by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }

    val routeState = resolveVpnBypassRouteState(echSnap, snapshot)

    fun triggerRecheck() {
        if (rechecking) return
        rechecking = true
        scope.launch {
            try {
                val updated = runCatching {
                    VpnBypassAssistantBridge.recheckHandler?.invoke() ?: provider()
                }.getOrNull()
                if (updated != null) {
                    snapshot = updated
                }
                val latestState = resolveVpnBypassRouteState(EchRoutingPolicy.snapshot, updated ?: snapshot)
                feedback = when (latestState) {
                    VpnBypassRouteState.BYPASSED -> "Đã kết nối trực tiếp"
                    VpnBypassRouteState.BLOCKED -> "Vẫn bị chặn, hãy cho phép rồi kết nối lại VPN"
                    else -> "Đã cập nhật trạng thái"
                }
            } finally {
                rechecking = false
            }
        }
    }

    LaunchedEffect(expanded, provider) {
        if (expanded) {
            snapshot = runCatching { provider() }.getOrNull()
        }
    }
    LaunchedEffect(isForeground, expanded) {
        if (expanded && isForeground && awaitingReturnRecheck) {
            awaitingReturnRecheck = false
            triggerRecheck()
        }
    }
    LaunchedEffect(feedback) {
        if (feedback != null) {
            delay(2500)
            feedback = null
        }
    }

    val shape = if (p.isLightweight) RectangleShape else RoundedCornerShape(10.dp)
    val btnShape = if (p.isLightweight) RectangleShape else RoundedCornerShape(8.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .clip(shape)
            .background(p.subtleSurface, shape)
            .border(0.5.dp, p.hairline, shape)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 38.dp)
                .testTag(VpnBypassTestTags.TOGGLE)
                .clickable(role = Role.Button) { expanded = !expanded }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = LinDoIcons.ShieldCheck,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = p.inkSecondary
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Hướng dẫn loại trừ ứng dụng khỏi VPN / proxy",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = p.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            val badgeSpec = when (routeState) {
                VpnBypassRouteState.BYPASSED -> Triple("Đã loại trừ", p.onSuccessContainer, p.successContainer)
                VpnBypassRouteState.BLOCKED -> Triple("Cần cho phép", p.accent, p.accent.copy(alpha = 0.14f))
                VpnBypassRouteState.PROXY_MODE -> Triple("Qua proxy", p.inkTertiary, p.cardSurface)
                VpnBypassRouteState.NO_VPN -> null
            }
            if (badgeSpec != null) {
                val badgeShape = if (p.isLightweight) RectangleShape else RoundedCornerShape(6.dp)
                Text(
                    text = badgeSpec.first,
                    fontSize = 10.sp,
                    color = badgeSpec.second,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .testTag(VpnBypassTestTags.BADGE)
                        .clip(badgeShape)
                        .background(badgeSpec.third, badgeShape)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            Text(
                text = if (expanded) "Thu gọn" else "Mở rộng",
                fontSize = 11.sp,
                color = p.inkTertiary
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = if (animations) fadeIn() + expandVertically() else EnterTransition.None,
            exit = if (animations) fadeOut() + shrinkVertically() else ExitTransition.None
        ) {
            val snap = snapshot
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(VpnBypassTestTags.CONTENT),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HorizontalDivider(thickness = 0.5.dp, color = p.hairline)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val pkg = snap?.appPackageName ?: "do_.linux.lindo"
                    val statusLine = when (routeState) {
                        VpnBypassRouteState.BYPASSED -> "Đã kết nối trực tiếp, không cần cấu hình"
                        VpnBypassRouteState.BLOCKED -> "Kết nối trực tiếp bị chặn. Làm theo hướng dẫn rồi nhấn “Kiểm tra lại”."
                        VpnBypassRouteState.PROXY_MODE -> "Đang dùng proxy. Chuyển về mặc định nội bộ để kết nối trực tiếp."
                        VpnBypassRouteState.NO_VPN -> "VPN chưa bật · Tên gói $pkg"
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = statusLine,
                            fontSize = 11.2.sp,
                            color = when (routeState) {
                                VpnBypassRouteState.BYPASSED -> p.onSuccessContainer
                                VpnBypassRouteState.BLOCKED -> p.accent
                                else -> p.inkSecondary
                            },
                            lineHeight = 16.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (rechecking) "Đang kiểm tra…" else "Kiểm tra lại",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = p.accent,
                            maxLines = 1,
                            modifier = Modifier
                                .testTag(VpnBypassTestTags.RECHECK)
                                .clip(btnShape)
                                .clickable(enabled = !rechecking, role = Role.Button) {
                                    triggerRecheck()
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }

                    feedback?.let { msg ->
                        val isWarn = msg.startsWith("Vẫn bị chặn")
                        Text(
                            text = msg,
                            fontSize = 11.sp,
                            color = if (isWarn) p.accent else p.onSuccessContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(btnShape)
                                .background(
                                    if (isWarn) p.accent.copy(alpha = 0.14f) else p.successContainer,
                                    btnShape
                                )
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BoxButton(
                            label = "Sao chép tên gói",
                            modifier = Modifier.weight(1f),
                            onClick = {
                                clipboard.setText(AnnotatedString(pkg))
                                feedback = "Đã sao chép tên gói: $pkg"
                            }
                        )
                        BoxButton(
                            label = "Sao chép quy tắc",
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val rule = "rules:\n  - PROCESS-NAME,$pkg,DIRECT"
                                clipboard.setText(AnnotatedString(rule))
                                feedback = "Đã sao chép quy tắc định tuyến"
                            }
                        )
                    }

                    if (snap != null && snap.installedApps.isEmpty()) {
                        Text(
                            text = "Không tìm thấy ứng dụng proxy phổ biến. Nhấn “Sao chép tên gói” rồi loại trừ Lindo trong phần proxy theo ứng dụng.",
                            fontSize = 11.sp,
                            color = p.inkTertiary,
                            lineHeight = 16.sp
                        )
                    }

                    snap?.installedApps?.forEach { app ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(btnShape)
                                .background(p.cardSurface, btnShape)
                                .border(0.5.dp, p.hairline, btnShape)
                                .padding(9.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = app.name,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = app.guideZh,
                                fontSize = 11.sp,
                                color = p.inkSecondary,
                                lineHeight = 15.5.sp
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 34.dp)
                                    .clip(btnShape)
                                    .background(p.accent.copy(alpha = 0.14f), btnShape)
                                    .clickable(role = Role.Button) {
                                        clipboard.setText(AnnotatedString(pkg))
                                        val opened = VpnBypassAssistantBridge.openAppHandler?.invoke(app.packageName) == true
                                        if (opened) {
                                            awaitingReturnRecheck = true
                                        }
                                        feedback = if (opened) {
                                            "Đã sao chép tên gói và mở ${app.name}"
                                        } else {
                                            "Đã sao chép tên gói (hãy tự mở ${app.name})"
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = LinDoIcons.ExternalLink,
                                    contentDescription = null,
                                    modifier = Modifier.size(13.dp),
                                    tint = p.accent
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "Sao chép tên gói và mở ${app.name}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = p.accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BoxButton(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    val shape = if (p.isLightweight) RectangleShape else RoundedCornerShape(8.dp)
    Row(
        modifier = modifier
            .heightIn(min = 34.dp)
            .clip(shape)
            .background(p.cardSurface, shape)
            .border(0.5.dp, p.hairline, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = p.inkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
