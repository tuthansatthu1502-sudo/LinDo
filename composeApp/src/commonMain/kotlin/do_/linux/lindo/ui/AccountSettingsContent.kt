package do_.linux.lindo.ui
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.theme.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import do_.linux.lindo.core.network.SavedAccountSummary
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.copy.LinDoAuthCopy
import do_.linux.lindo.core.session.AuthenticatedUserProfile
import do_.linux.lindo.core.discourse.UserAccountPreferencesSnapshot
import do_.linux.lindo.ui.components.LinDoIcons
import do_.linux.lindo.ui.components.SmartAvatar

/** Shared account layout: long values wrap below labels instead of competing for row width. */
@Composable
internal fun AccountSettingsColumn(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 4.dp, vertical = 8.dp), content = content)
    }
}

@Composable
internal fun AccountSection(title: String) {
    Text(title, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = LocalPalette.current.inkTertiary,
        modifier = Modifier.padding(horizontal = 16.dp).padding(top = 24.dp, bottom = 6.dp))
}

@Composable
internal fun AccountDetailRow(
    title: String,
    detail: String? = null,
    web: Boolean = false,
    destructive: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
        .then(if (onClick != null) Modifier.rowClickable(onClick = onClick) else Modifier)
        .padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium,
                color = if (destructive) Color(0xFFEF4444) else p.inkPrimary)
            if (!detail.isNullOrBlank()) Text(detail, fontSize = 13.sp, lineHeight = 19.sp,
                color = p.inkSecondary, modifier = Modifier.padding(top = 4.dp))
        }
        if (onClick != null && !destructive) {
            Spacer(Modifier.width(12.dp))
            if (web) {
                Text(platformCopy("网页", "Trang web"), fontSize = 11.sp, color = p.inkTertiary)
                Spacer(Modifier.width(5.dp))
            }
            Icon(LinDoIcons.ChevronRight, null, Modifier.size(15.dp), tint = p.inkTertiary)
        }
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = p.hairline)
}

@Composable
internal fun AccountIdentity(user: AuthenticatedUserProfile) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        SmartAvatar(username = user.username, avatarTemplate = user.avatarTemplate,
            animatedAvatar = user.animatedAvatar, size = 44.dp, enableAnimations = false)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(user.displayName.ifBlank { user.username }, fontSize = 18.sp, lineHeight = 24.sp,
                fontWeight = FontWeight.SemiBold, color = p.inkPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("@${user.username} · Lv.${user.trustLevel}", fontSize = 13.sp, lineHeight = 19.sp,
                color = p.inkSecondary, modifier = Modifier.padding(top = 4.dp))
        }
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = p.hairline)
}

@Composable
private fun AccountPrivacySwitch(title: String, detail: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().rowToggleable(checked, enabled = enabled, onValueChange = onChange)
        .padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, lineHeight = 21.sp, color = p.inkPrimary)
            Text(detail, fontSize = 12.sp, lineHeight = 18.sp, color = p.inkSecondary,
                modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.width(16.dp))
        Switch(checked = checked, enabled = enabled, onCheckedChange = null,
            colors = SwitchDefaults.colors(checkedTrackColor = p.brandGold, checkedThumbColor = p.onAccent))
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = p.hairline)
}

internal fun associatedAccountLabel(raw: String): Pair<String, String?> {
    val provider = raw.substringBefore(" (")
    val detail = raw.substringAfter(" (", "").removeSuffix(")").takeIf { it.isNotBlank() }
    val title = when (provider.lowercase()) {
        "google_oauth2" -> platformCopy("Google 账号", "Tài khoản Google")
        "google_one_tap" -> platformCopy("Google 快捷登录", "Đăng nhập nhanh Google")
        "github" -> "GitHub"
        "apple" -> "Apple"
        "facebook" -> "Facebook"
        "twitter", "twitter2" -> "X"
        "discord" -> "Discord"
        else -> platformCopy("其他关联账号", "Tài khoản liên kết khác")
    }
    return title to detail
}

@Composable
internal fun AccountPreferencesContent(
    snapshot: UserAccountPreferencesSnapshot,
    hidePresence: Boolean,
    allowPm: Boolean,
    saving: Boolean,
    onPrivacyChange: (Boolean, Boolean) -> Unit,
    onEditProfile: () -> Unit,
    onOpenWeb: (String) -> Unit,
    onOptionChange: (String, Int) -> Unit = { _, _ -> }
) {
    AccountSettingsColumn {
        AccountSection(platformCopy("个人资料", "Hồ sơ"))
        AccountDetailRow(platformCopy("昵称与个人资料", "Biệt danh và hồ sơ"), "${snapshot.displayName.ifBlank { snapshot.username }} · @${snapshot.username}", onClick = onEditProfile)
        AccountDetailRow(platformCopy("个人头衔", "Danh hiệu cá nhân"), snapshot.title.ifBlank { platformCopy("未设置", "Chưa đặt") }, onClick = onEditProfile)
        AccountDetailRow(platformCopy("绑定邮箱", "Email liên kết"), snapshot.email.ifBlank { platformCopy("在网页查看与管理", "Xem và quản lý trên web") }, web = true,
            onClick = { onOpenWeb("https://linux.do/my/preferences/account") })
        AccountSection(platformCopy("隐私与互动", "Quyền riêng tư và tương tác"))
        AccountPrivacySwitch(platformCopy("隐藏公开资料与在线状态", "Ẩn hồ sơ công khai và trạng thái trực tuyến"), platformCopy("其他成员无法查看你的公开资料与在线状态", "Thành viên khác không thể xem hồ sơ công khai và trạng thái trực tuyến của bạn"), hidePresence, !saving) {
            onPrivacyChange(it, allowPm)
        }
        AccountPrivacySwitch(platformCopy("允许站内私信", "Cho phép tin nhắn riêng"), platformCopy("关闭后仅管理员可向你发送私信", "Khi tắt, chỉ quản trị viên có thể gửi tin nhắn riêng cho bạn"), allowPm, !saving) {
            onPrivacyChange(hidePresence, it)
        }
        AccountSection(platformCopy("账号安全", "Bảo mật tài khoản"))
        AccountDetailRow(platformCopy("两步验证", "Xác minh hai bước"), when (snapshot.twoFactorEnabled) {
            true -> platformCopy("已开启", "Đã bật"); false -> platformCopy("未开启", "Chưa bật"); null -> platformCopy("在网页查看与管理", "Xem và quản lý trên web")
        }, web = true, onClick = { onOpenWeb("https://linux.do/my/preferences/security") })
        AccountDetailRow(platformCopy("登录设备", "Thiết bị đăng nhập"), snapshot.activeDeviceCount?.let { platformCopy("$it 个登录会话", "$it phiên đăng nhập") } ?: platformCopy("查看设备与登录记录", "Xem thiết bị và lịch sử đăng nhập"), web = true,
            onClick = { onOpenWeb("https://linux.do/my/preferences/security") })
        if (snapshot.associatedAccounts.isNotEmpty()) {
            AccountSection(platformCopy("关联账号", "Tài khoản liên kết"))
            snapshot.associatedAccounts.forEach { raw ->
                val (name, detail) = associatedAccountLabel(raw)
                AccountDetailRow(name, detail, web = true, onClick = { onOpenWeb("https://linux.do/my/preferences/account") })
            }
        }
        if (snapshot.options.isNotEmpty()) AccountSection(platformCopy("通知与邮件", "Thông báo và email"))
        snapshot.options.forEach { (key, value) ->
            val labels = do_.linux.lindo.core.network.communityOptionLabels.getValue(key)
            var expanded by remember(key) { mutableStateOf(false) }
            Box {
                AccountDetailRow(labels.first(), labels[value + 1]) { if (!saving) expanded = true }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    labels.drop(1).forEachIndexed { index, label ->
                        DropdownMenuItem(text = { Text(label) }, onClick = {
                            expanded = false
                            if (index != value) onOptionChange(key, index)
                        })
                    }
                }
            }
        }
        AccountSection(platformCopy("更多网站偏好", "Tùy chọn trang khác"))
        AccountDetailRow(platformCopy("通知", "Thông báo"), platformCopy("回复、提及与互动提醒", "Nhắc trả lời, nhắc đến và tương tác"), web = true,
            onClick = { onOpenWeb("https://linux.do/my/preferences/notifications") })
        AccountDetailRow(platformCopy("邮件", "Email"), platformCopy("邮件通知与社区摘要", "Thông báo email và tóm tắt cộng đồng"), web = true,
            onClick = { onOpenWeb("https://linux.do/my/preferences/emails") })
        AccountDetailRow(platformCopy("全部网站设置", "Tất cả cài đặt trang"), platformCopy("分类、标签、用户屏蔽等偏好", "Danh mục, thẻ, chặn người dùng và tùy chọn khác"), web = true,
            onClick = { onOpenWeb("https://linux.do/my/preferences") })
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
internal fun AccountSessionContent(
    user: AuthenticatedUserProfile?,
    status: String?,
    onLogin: () -> Unit,
    onBrowserAuth: () -> Unit,
    onLogout: () -> Unit,
    accounts: List<SavedAccountSummary> = emptyList(),
    managing: Boolean = false,
    onAddAccount: () -> Unit = onLogin,
    onSelectAccount: (String) -> Unit = {},
    onRemoveAccount: (String) -> Unit = {},
    onScanQrLogin: (() -> Unit)? = null,
    onGenerateQrLogin: (() -> Unit)? = null
) {
    var removing by remember { mutableStateOf<String?>(null) }
    removing?.let { username ->
        LinDoConfirmDialog(title = platformCopy("移除 @$username？", "Xóa @$username?"), confirmLabel = platformCopy("移除", "Gỡ"),
            detail = platformCopy("仅移除此设备保存的账号，不会删除社区账号。", "Chỉ gỡ tài khoản đã lưu trên thiết bị này. Tài khoản cộng đồng vẫn được giữ lại."), destructive = true,
            onDismiss = { removing = null }, onConfirm = { onRemoveAccount(username); removing = null })
    }
    AccountSettingsColumn {
        if (accounts.isNotEmpty()) {
            Column(Modifier.selectableGroup()) { accounts.forEach { account ->
                val current = user?.username.equals(account.profile.username, true)
                Row(Modifier.fillMaxWidth().heightIn(min = 76.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).rowSelectable(selected = current) { if (!current || account.needsLogin) onSelectAccount(account.profile.username) }
                        .padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        SmartAvatar(username = account.profile.username, avatarTemplate = account.profile.avatarTemplate,
                            animatedAvatar = account.profile.animatedAvatar, size = 40.dp, enableAnimations = false)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(account.profile.displayName.ifBlank { account.profile.username }, fontSize = 16.sp,
                                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Medium, color = if (current) LocalPalette.current.brandGold else LocalPalette.current.inkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("@${account.profile.username}", fontSize = 12.sp, color = LocalPalette.current.inkSecondary)
                            if (account.needsLogin) Text(platformCopy("需登录", "Cần đăng nhập"), fontSize = 12.sp, color = LocalPalette.current.inkSecondary)
                        }
                        if (current) {
                            Spacer(Modifier.width(12.dp))
                            Icon(LinDoIcons.Check, platformCopy("当前账号", "Tài khoản hiện tại"), Modifier.size(20.dp), tint = LocalPalette.current.brandGold)
                        }
                    }
                    if (!current && managing) TextButton(onClick = { removing = account.profile.username }) { Text(platformCopy("移除", "Gỡ"), color = LocalPalette.current.inkTertiary, fontSize = 12.sp) }
                }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = LocalPalette.current.hairline)
            } }
        } else if (user != null) AccountIdentity(user)
        if (!status.isNullOrBlank()) Text(status, color = LocalPalette.current.inkSecondary,
            fontSize = 13.sp, lineHeight = 20.sp, modifier = Modifier.padding(16.dp))
        if (accounts.isNotEmpty()) {
            AccountDetailRow(platformCopy("添加账号", "Thêm tài khoản"), onClick = onAddAccount)
        } else {
            AccountDetailRow(
                if (user != null) platformCopy("重新登录", "Đăng nhập lại") else LinDoAuthCopy.IN_APP_WEB_LOGIN.text,
                onClick = onLogin
            )
            AccountDetailRow(platformCopy("浏览器授权", "Ủy quyền qua trình duyệt"), onClick = onBrowserAuth)
        }
        if (user != null && onGenerateQrLogin != null) {
            AccountDetailRow(
                title = platformCopy("登录二维码", "Mã QR đăng nhập"),
                detail = platformCopy("扫码或复制口令登录其他设备", "Quét mã QR hoặc sao chép mã để đăng nhập trên thiết bị khác"),
                onClick = onGenerateQrLogin
            )
        }
        if (user != null) {
            Spacer(Modifier.height(24.dp))
            AccountDetailRow(platformCopy("退出登录", "Đăng xuất"), destructive = true, onClick = onLogout)
        }
        Spacer(Modifier.height(24.dp))
    }
}
