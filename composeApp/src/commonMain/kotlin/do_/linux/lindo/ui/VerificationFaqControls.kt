package do_.linux.lindo.ui
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.theme.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import do_.linux.lindo.core.copy.LinDoCommonCopy
import do_.linux.lindo.ui.components.LinDoIcons

internal data class VerificationFaqItem(
    val question: String,
    val answer: String
)

internal val VERIFICATION_FAQ_ITEMS: List<VerificationFaqItem> = listOf(
    VerificationFaqItem(
        question = platformCopy("用 Lindo 需要开梯子/代理吗？", "Dùng Lindo có cần bật VPN/proxy không?"),
        answer = platformCopy("不用，国内网络推荐直接裸连。Lindo 内置了免代理直连通道（DoH + ECH），使用自己的宽带/5G 独享 IP，比共用代理节点更稳、更少弹验证。", "Không cần, mạng nội địa nên kết nối trực tiếp. Lindo tích hợp kênh kết nối trực tiếp không cần proxy (DoH + ECH), dùng IP riêng của đường truyền/5G, ổn định hơn và ít bị xác minh hơn so với nút proxy dùng chung.")
    ),
    VerificationFaqItem(
        question = platformCopy("验证框一直转圈刷不出来，或浏览器点完“允许”回 Lindo 还是登不上？", "Hộp xác minh quay mãi không hiện, hoặc đã bấm “Cho phép” trên trình duyệt về Lindo vẫn không đăng nhập được?"),
        answer = platformCopy("当前代理的“分流规则”把 L 站和验证码拆到了不同线路。任选一种即可解决：① 点弹窗里的「切换内置直连」，让 Lindo 自动绕开代理直连；② 若仍想走代理，把代理软件从“规则模式”临时切到「全局模式（Global）」，过完验证即可。", "Quy tắc phân luồng của proxy hiện tại tách L站 và mã xác minh sang tuyến khác nhau. Chọn một cách là xong: ① bấm 「Chuyển sang kết nối trực tiếp tích hợp」 trong hộp thoại để Lindo tự vòng qua proxy; ② nếu vẫn muốn dùng proxy, tạm chuyển proxy từ “Chế độ quy tắc” sang 「Chế độ toàn cục (Global)」, xác minh xong là vào được.")
    ),
    VerificationFaqItem(
        question = platformCopy("刚过完验证，刷几下又弹验证或提示请求频繁（429）？", "Vừa xác minh xong, làm mới vài lần lại bật xác minh hoặc báo yêu cầu quá thường xuyên (429)?"),
        answer = platformCopy("说明当前代理节点共用人数太多，或开启了“自动测速换节点”（中途变 IP 会让刚过的验证失效）。建议切到「内部默认」，或固定一个干净单节点。", "Chứng tỏ nút proxy hiện tại có quá nhiều người dùng chung, hoặc đang bật “tự động đo tốc độ đổi nút” (đổi IP giữa chừng sẽ làm xác minh vừa qua mất hiệu lực). Nên chuyển sang 「Mặc định tích hợp」, hoặc cố định một nút sạch đơn lẻ.")
    ),
    VerificationFaqItem(
        question = platformCopy("安卓端验证界面文字全变成小圆圈 ○○○○ 怎么办？", "Chữ trên giao diện xác minh Android biến thành các vòng tròn nhỏ ○○○○ thì làm sao?"),
        answer = platformCopy("部分手机自定义字体与测试版系统 WebView 的兼容问题：① 先切到「内部默认」（干净 IP 大多免弹验证直接进站）；② 若仍需验证，恢复手机默认系统字体，或卸载 Android System WebView Beta 更新。", "Do một số điện thoại dùng font tùy chỉnh không tương thích với WebView hệ thống bản thử nghiệm: ① trước tiên chuyển sang 「Mặc định tích hợp」 (IP sạch phần lớn vào thẳng không cần xác minh); ② nếu vẫn cần xác minh, khôi phục font mặc định của máy hoặc gỡ bản cập nhật Android System WebView Beta.")
    ),
    VerificationFaqItem(
        question = platformCopy("校园网 / 公司内网直连也连不上怎么办？", "Mạng trường học / mạng nội bộ công ty kết nối trực tiếp cũng không vào được thì sao?"),
        answer = platformCopy("部分内网屏蔽了公共加密 DNS（223.5.5.5 / 1.12.12.12），可先切换手机热点完成登录。", "Một số mạng nội bộ chặn DNS mã hóa công cộng (223.5.5.5 / 1.12.12.12), có thể chuyển sang dùng hotspot điện thoại để đăng nhập trước.")
    )
)

internal object VerificationFaqTestTags {
    const val TOGGLE = "verification_faq_toggle"
    const val CONTENT = "verification_faq_content"
    const val DIALOG = "verification_faq_dialog"
}

@Composable
internal fun VerificationFaqCollapsibleCard(
    modifier: Modifier = Modifier,
    initialExpanded: Boolean = false
) {
    val p = LocalPalette.current
    val animations = LocalLinDoAnimations.current && !p.isLightweight
    var expanded by remember(initialExpanded) { mutableStateOf(initialExpanded) }
    val shape = if (p.isLightweight) RectangleShape else RoundedCornerShape(10.dp)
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
                .testTag(VerificationFaqTestTags.TOGGLE)
                .clickable(role = Role.Button) { expanded = !expanded }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = LinDoIcons.InfoCircle,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = p.inkSecondary
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = platformCopy("登录与验证常见问题", "Câu hỏi thường gặp về đăng nhập và xác minh"),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = p.inkPrimary,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (expanded) platformCopy("收起", "Thu gọn") else platformCopy("展开", "Mở rộng"),
                fontSize = 11.5.sp,
                color = p.inkTertiary
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = if (animations) expandVertically() + fadeIn() else EnterTransition.None,
            exit = if (animations) shrinkVertically() + fadeOut() else ExitTransition.None
        ) {
            VerificationFaqListBody(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(VerificationFaqTestTags.CONTENT)
                    .padding(start = 10.dp, end = 10.dp, bottom = 10.dp)
            )
        }
    }
}

@Composable
internal fun VerificationFaqSheetDialog(
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    val shape = if (p.isLightweight) RectangleShape else RoundedCornerShape(16.dp)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .padding(vertical = 24.dp)
                .testTag(VerificationFaqTestTags.DIALOG),
            shape = shape,
            color = p.elevatedCardSurface,
            tonalElevation = 0.dp,
            border = androidx.compose.foundation.BorderStroke(0.5.dp, p.hairline)
        ) {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .padding(start = 16.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = LinDoIcons.InfoCircle,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = p.brandGold
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = platformCopy("登录与验证常见问题", "Câu hỏi thường gặp về đăng nhập và xác minh"),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = p.inkPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                        Icon(
                            imageVector = LinDoIcons.Close,
                            contentDescription = LinDoCommonCopy.CLOSE.text,
                            modifier = Modifier.size(17.dp),
                            tint = p.inkSecondary
                        )
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = p.hairline)
                VerificationFaqListBody(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState())
                        .testTag(VerificationFaqTestTags.CONTENT)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun VerificationFaqListBody(modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        VERIFICATION_FAQ_ITEMS.forEachIndexed { idx, item ->
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "${idx + 1}. ${item.question}",
                    fontSize = 12.2.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.inkPrimary,
                    lineHeight = 17.sp
                )
                Text(
                    text = item.answer,
                    fontSize = 11.8.sp,
                    color = p.inkSecondary,
                    lineHeight = 17.sp
                )
            }
            if (idx != VERIFICATION_FAQ_ITEMS.lastIndex) {
                HorizontalDivider(thickness = 0.5.dp, color = p.hairline.copy(alpha = 0.7f))
            }
        }
    }
}
