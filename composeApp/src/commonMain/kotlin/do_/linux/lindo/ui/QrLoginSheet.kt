package do_.linux.lindo.ui
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.components.*
import do_.linux.lindo.ui.navigation.*
import do_.linux.lindo.ui.theme.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.network.ApiFailureKind
import do_.linux.lindo.core.network.ApiReadException
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.network.QrLoginManager
import do_.linux.lindo.core.network.QrLoginPayload
import do_.linux.lindo.core.network.QrParseResult
import do_.linux.lindo.ui.components.LinDoIcons
import do_.linux.lindo.ui.components.LocalOpenInAppWebUrl
import do_.linux.lindo.ui.components.LocalSiteVerificationRestoreVersion
import do_.linux.lindo.ui.components.SmartAvatar
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 跨平台扫码能力桥接（Android 提供 Camera2 实时取景 + 相册图片解码；桌面端回退粘贴口令）。
 */
object PlatformQrScanner {
    @Volatile
    var scannerContent: (@Composable (
        onDecodedText: (String) -> Unit,
        onError: (String) -> Unit
    ) -> Unit)? = null

    @Volatile
    var pickImageAndDecodeQr: ((onResult: (Result<String>) -> Unit) -> Unit)? = null
}

internal enum class QrLoginMode {
    GENERATE,
    REDEEM
}

internal enum class QrRedeemTab(val label: String) {
    TOKEN(platformCopy("口令登录", "Đăng nhập bằng mã")),
    ALBUM(platformCopy("从相册识图", "Quét ảnh từ thư viện")),
    SCAN(platformCopy("扫码登录", "Quét mã đăng nhập"))
}

// 入口决定设备角色。已登录设备提供口令，只有登录或添加账号时才接收口令。
@Suppress("DEPRECATION")
@Composable
internal fun QrLoginSheet(
    isAuthorized: Boolean,
    username: String,
    avatarTemplate: String? = null,
    animatedAvatar: String? = null,
    initialMode: QrLoginMode? = null,
    initialToken: String? = null,
    onDismiss: () -> Unit,
    onAccepted: () -> Unit
) {
    val palette = LocalPalette.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    val mode = if (isAuthorized && initialMode != QrLoginMode.REDEEM) QrLoginMode.GENERATE else QrLoginMode.REDEEM

    // Generate state (当前已登录设备 -> 生成一次性登录二维码与口令供电脑或其他手机登录)
    var generating by remember { mutableStateOf(false) }
    var generatedUri by remember { mutableStateOf<String?>(null) }
    var generatedPayload by remember { mutableStateOf<QrLoginPayload?>(null) }
    var matrix by remember { mutableStateOf<Array<BooleanArray>?>(null) }
    val openWebPage = LocalOpenInAppWebUrl.current
    val verificationVersion = LocalSiteVerificationRestoreVersion.current
    var genFailure by remember { mutableStateOf<Throwable?>(null) }
    val apiFailure = genFailure as? ApiReadException
    val needsVerification = apiFailure?.kind == ApiFailureKind.Verification || apiFailure?.isChallenge429 == true
    val offerVerification = needsVerification && openWebPage != null
    var copiedHint by remember { mutableStateOf(false) }
    var genSeq by remember { mutableIntStateOf(0) }

    // Redeem state (口令登录 [默认] / 从相册识图 / 扫码登录 — 3 Tab 共用一块内容区)
    var redeemTab by remember { mutableStateOf(QrRedeemTab.TOKEN) }
    var redeemError by remember { mutableStateOf<String?>(null) }
    var manualText by remember(initialToken) { mutableStateOf(initialToken.orEmpty()) }
    var showDeepLinkBanner by remember(initialToken) { mutableStateOf(!initialToken.isNullOrBlank()) }
    val deepLinkAccountHint = remember(initialToken) {
        val raw = initialToken?.trim().orEmpty()
        if (raw.isEmpty()) null
        else (QrLoginManager.parsePayload(raw) as? QrParseResult.Valid)?.payload?.username?.trim()
    }
    var redeeming by remember { mutableStateOf(false) }
    var handled by remember { mutableStateOf(false) }

    LaunchedEffect(copiedHint) {
        if (copiedHint) {
            delay(2200L)
            copiedHint = false
        }
    }

    fun generateQr() {
        if (!isAuthorized || generating) return
        val seq = ++genSeq
        generating = true
        generatedUri = null
        generatedPayload = null
        matrix = null
        genFailure = null
        copiedHint = false
        scope.launch {
            try {
                val res = LinuxDoRepository.createCrossDeviceQrLoginUri()
                if (seq != genSeq) return@launch
                if (res.isSuccess) {
                    val (uri, payload) = res.getOrThrow()
                    generatedUri = uri
                    generatedPayload = payload
                    try {
                        matrix = QrLoginManager.encodeQrBooleanMatrix(uri)
                    } catch (_: Exception) {
                        genFailure = IllegalStateException(platformCopy("二维码显示失败，请复制登录口令", "Hiển thị mã QR thất bại, hãy sao chép mã đăng nhập"))
                    }
                } else {
                    genFailure = res.exceptionOrNull()
                }
            } finally {
                if (seq == genSeq) {
                    generating = false
                }
            }
        }
    }

    // The generator issues a one-time credential. On verification success, restore its
    // button and let the user decide when to issue it.
    LaunchedEffect(verificationVersion) {
        if (needsVerification) genFailure = null
    }

    LaunchedEffect(mode, isAuthorized) {
        if (mode == QrLoginMode.GENERATE && isAuthorized && matrix == null && !generating && !needsVerification) {
            generateQr()
        }
    }

    fun submitRawPayload(raw: String) {
        if (handled || redeeming) return
        val trimmed = raw.trim()
        when (val parsed = QrLoginManager.parsePayload(trimmed)) {
            is QrParseResult.Invalid -> {
                redeemError = parsed.message
                return
            }
            is QrParseResult.Valid -> Unit
        }
        redeeming = true
        redeemError = null
        scope.launch {
            try {
                val res = QrLoginManager.acceptScannedQrPayload(trimmed)
                if (res.isSuccess) {
                    handled = true
                    redeemError = null
                    onAccepted()
                } else {
                    redeemError = res.exceptionOrNull()?.message ?: platformCopy("未能识别有效登录二维码", "Không nhận diện được mã QR đăng nhập hợp lệ")
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                redeemError = err.message ?: platformCopy("登录口令处理失败，请重试", "Xử lý mã đăng nhập thất bại, vui lòng thử lại")
            } finally {
                redeeming = false
            }
        }
    }

    LinDoFullScreenPage(onBack = onDismiss, containerColor = palette.cardSurface) {
        LinDoPageTopBar(
            title = if (mode == QrLoginMode.GENERATE) platformCopy("登录二维码", "Mã QR đăng nhập") else platformCopy("扫码 / 口令登录", "Đăng nhập bằng mã QR hoặc mã đăng nhập"),
            onBack = onDismiss
        )
        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (mode == QrLoginMode.GENERATE && isAuthorized) {
                val resolvedUsername = generatedPayload?.username?.takeIf { it.isNotBlank() } ?: username
                if (resolvedUsername.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SmartAvatar(
                            username = resolvedUsername,
                            avatarTemplate = avatarTemplate,
                            animatedAvatar = animatedAvatar,
                            size = 26.dp,
                            enableAnimations = false
                        )
                        Text(
                            text = "@$resolvedUsername",
                            color = palette.inkPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Text(
                    text = platformCopy("用另一台设备扫码，或复制口令登录。使用后自动失效，请勿分享给他人。", "Quét mã bằng thiết bị khác hoặc sao chép mã để đăng nhập. Mã hết hiệu lực sau khi dùng; đừng chia sẻ mã."),
                    color = palette.inkSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 360.dp)
                )

                Spacer(Modifier.height(20.dp))

                Box(
                    modifier = Modifier
                        .size(236.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White)
                        .border(1.dp, palette.hairline, RoundedCornerShape(20.dp))
                        .padding(14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val qrMatrix = matrix
                    when {
                        qrMatrix != null && !generating -> {
                            Canvas(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .semantics { contentDescription = platformCopy("Lindo 跨设备登录二维码", "Mã QR đăng nhập LinDo trên thiết bị khác") }
                            ) {
                                val rows = qrMatrix.size
                                val cols = if (rows > 0) qrMatrix[0].size else 0
                                if (rows > 0 && cols > 0) {
                                    val cellW = size.width / cols.toFloat()
                                    val cellH = size.height / rows.toFloat()
                                    for (y in 0 until rows) {
                                        val row = qrMatrix[y]
                                        for (x in 0 until cols) {
                                            if (row[x]) {
                                                drawRect(
                                                    color = Color(0xFF111827),
                                                    topLeft = Offset(x * cellW, y * cellH),
                                                    size = Size(cellW + 0.35f, cellH + 0.35f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        generating -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(26.dp),
                                    strokeWidth = 2.4.dp,
                                    color = palette.brandGold
                                )
                                Text(
                                    text = platformCopy("生成中…", "Đang tạo…"),
                                    color = Color(0xFF4B5563),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                        else -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = LinDoIcons.QrCode,
                                    contentDescription = null,
                                    tint = Color(0xFF6B7280),
                                    modifier = Modifier.size(42.dp)
                                )
                                if (!offerVerification) {
                                    Text(
                                        text = if (generatedUri != null) platformCopy("请复制下方登录口令", "Hãy sao chép mã đăng nhập bên dưới") else platformCopy("点击下方按钮生成登录码", "Nhấn nút bên dưới để tạo mã đăng nhập"),
                                        color = Color(0xFF6B7280),
                                        fontSize = 12.sp,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }

                if (matrix != null && genFailure == null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = platformCopy("约 10 分钟内有效", "Có hiệu lực khoảng 10 phút"),
                        color = palette.inkTertiary,
                        fontSize = 12.sp
                    )
                }

                if (genFailure != null) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = genFailure?.message ?: platformCopy("生成二维码失败，请重试", "Tạo mã QR thất bại, vui lòng thử lại"),
                        color = Color(0xFFEF4444),
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 360.dp)
                    )
                }

                Spacer(Modifier.height(18.dp))

                if (generatedUri != null) {
                    OutlinedButton(
                        onClick = {
                            generatedUri?.let {
                                clipboard.setText(AnnotatedString(it))
                                copiedHint = true
                            }
                        },
                        modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, palette.hairline),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = if (copiedHint) palette.brandGold else palette.inkPrimary
                        )
                    ) {
                        Icon(
                            imageVector = if (copiedHint) LinDoIcons.Check else LinDoIcons.Link,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = if (copiedHint) platformCopy("已复制口令", "Đã sao chép mã") else platformCopy("复制登录口令", "Sao chép mã đăng nhập"),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }

                LinDoPrimaryButton(
                    label = when {
                        offerVerification -> platformCopy("去验证", "để xác minh")
                        generatedUri == null -> platformCopy("生成登录码", "Tạo mã đăng nhập")
                        else -> platformCopy("重新生成", "Tạo lại")
                    },
                    onClick = {
                        if (offerVerification) openWebPage?.invoke("https://linux.do/challenge#lindo-verify")
                        else generateQr()
                    },
                    busy = generating,
                    busyLabel = platformCopy("生成中…", "Đang tạo…"),
                    leadingIcon = if (offerVerification) LinDoIcons.ShieldCheck else LinDoIcons.QrCode,
                    modifier = Modifier.widthIn(max = 360.dp)
                )
            } else {
                val nativeScanner = PlatformQrScanner.scannerContent
                val picker = PlatformQrScanner.pickImageAndDecodeQr
                val availableTabs = buildList {
                    add(QrRedeemTab.TOKEN)
                    if (picker != null) add(QrRedeemTab.ALBUM)
                    if (nativeScanner != null) add(QrRedeemTab.SCAN)
                }
                val activeTab = if (redeemTab in availableTabs) redeemTab else QrRedeemTab.TOKEN

                if (availableTabs.size > 1) {
                    Row(
                        modifier = Modifier
                            .widthIn(max = 380.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.subtleSurface)
                            .border(0.5.dp, palette.hairline, RoundedCornerShape(12.dp))
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        availableTabs.forEach { tab ->
                            val isSelected = activeTab == tab
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (isSelected) palette.cardSurface else Color.Transparent)
                                    .then(
                                        if (isSelected) {
                                            Modifier.border(0.5.dp, palette.hairline, RoundedCornerShape(9.dp))
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .semantics {
                                        role = Role.Tab
                                        selected = isSelected
                                    }
                                    .clickable {
                                        if (redeemTab != tab) {
                                            redeemTab = tab
                                            redeemError = null
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tab.label,
                                    fontSize = 13.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (isSelected) palette.inkPrimary else palette.inkTertiary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }

                // Shared fixed-height content area for all Redeem tabs (0dp height jump across 口令登录 / 从相册识图 / 扫码登录)
                Box(
                    modifier = Modifier
                        .widthIn(max = 380.dp)
                        .fillMaxWidth()
                        .height(348.dp)
                        .testTag("qr_redeem_content_card")
                        .clip(RoundedCornerShape(18.dp))
                        .background(palette.subtleSurface.copy(alpha = if (palette.isDark) 0.52f else 0.72f))
                        .border(0.5.dp, palette.hairline, RoundedCornerShape(18.dp))
                        .padding(horizontal = 18.dp, vertical = 18.dp)
                ) {
                    when (activeTab) {
                        QrRedeemTab.TOKEN -> {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.SpaceBetween,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = platformCopy("在已登录设备的「我的 → 登录二维码」复制口令，粘贴后即可登录。", "Trên thiết bị đã đăng nhập, mở Cá nhân → Mã QR đăng nhập, sao chép mã rồi dán vào đây."),
                                        color = palette.inkSecondary,
                                        fontSize = 13.sp,
                                        lineHeight = 19.sp,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    Spacer(Modifier.height(12.dp))

                                    if (showDeepLinkBanner) {
                                        val acct = deepLinkAccountHint?.takeIf { it.isNotEmpty() }?.let { "@$it" } ?: platformCopy("未知账号", "Tài khoản không xác định")
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .weight(1f)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(palette.cardSurface)
                                                .border(1.dp, palette.brandGold.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = platformCopy("收到外部链接登录请求（链接声称账号 $acct，未校验），已隐藏明文口令。请确认来源可信且为本人账号后再点击「确认登录」。", "Đã nhận được yêu cầu đăng nhập liên kết bên ngoài (liên kết xác nhận tài khoản $acct, chưa được xác minh) và mật khẩu văn bản rõ ràng đã bị ẩn. Vui lòng xác nhận rằng nguồn đáng tin cậy và đó là tài khoản của chính bạn trước khi nhấp vào \"Xác nhận đăng nhập\"."),
                                                fontSize = 12.sp,
                                                lineHeight = 18.sp,
                                                color = palette.brandGold,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            TextButton(
                                                onClick = {
                                                    showDeepLinkBanner = false
                                                    manualText = ""
                                                    redeemError = null
                                                },
                                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                                                modifier = Modifier.align(Alignment.End)
                                            ) {
                                                Text(platformCopy("切换手动粘贴", "Chuyển đổi dán thủ công"), fontSize = 12.sp, color = palette.inkSecondary)
                                            }
                                        }
                                    } else {
                                        OutlinedTextField(
                                            value = manualText,
                                            onValueChange = {
                                                manualText = it
                                                showDeepLinkBanner = false
                                                redeemError = null
                                            },
                                            placeholder = { Text(platformCopy("粘贴 lindo://qr-login?... 登录口令", "Dán mã đăng nhập lindo://qr-login?..."), fontSize = 13.sp) },
                                            singleLine = false,
                                            minLines = 4,
                                            maxLines = 5,
                                            shape = RoundedCornerShape(12.dp),
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedContainerColor = palette.cardSurface,
                                                unfocusedContainerColor = palette.cardSurface,
                                                focusedTextColor = palette.inkPrimary,
                                                unfocusedTextColor = palette.inkPrimary,
                                                focusedBorderColor = palette.brandGold,
                                                unfocusedBorderColor = palette.hairline
                                            ),
                                            modifier = Modifier.fillMaxWidth().weight(1f)
                                        )
                                    }
                                }

                                Spacer(Modifier.height(12.dp))

                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            val clip = clipboard.getText()?.text?.trim().orEmpty()
                                            showDeepLinkBanner = false
                                            if (clip.isNotEmpty() && QrLoginManager.isQrLoginUri(clip)) {
                                                manualText = clip
                                                submitRawPayload(clip)
                                            } else {
                                                if (clip.isNotEmpty()) manualText = clip
                                                redeemError = if (clip.isEmpty()) {
                                                    platformCopy("剪贴板暂无登录口令，请手动粘贴", "Bộ nhớ tạm chưa có mã đăng nhập, hãy dán thủ công")
                                                } else {
                                                    platformCopy("剪贴板内容不是有效登录口令", "Nội dung bộ nhớ tạm không phải mã đăng nhập hợp lệ")
                                                }
                                            }
                                        },
                                        enabled = !redeeming,
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, palette.hairline),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = palette.cardSurface,
                                            contentColor = palette.inkPrimary
                                        )
                                    ) {
                                        Icon(LinDoIcons.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(7.dp))
                                        Text(platformCopy("粘贴口令", "Dán mã đăng nhập"), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                    }

                                    LinDoPrimaryButton(
                                        label = platformCopy("确认登录", "Xác nhận đăng nhập"),
                                        onClick = { submitRawPayload(manualText) },
                                        enabled = manualText.isNotBlank() && !redeeming,
                                        busy = redeeming,
                                        busyLabel = platformCopy("正在登录...", "Đang đăng nhập..."),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }

                        QrRedeemTab.ALBUM -> {
                            val launchPicker = {
                                if (!redeeming && picker != null) {
                                    redeemError = null
                                    picker { res ->
                                        if (res.isSuccess) {
                                            submitRawPayload(res.getOrThrow())
                                        } else {
                                            redeemError = res.exceptionOrNull()?.message ?: platformCopy("未能从图片中识别到二维码", "Không nhận diện được mã QR trong ảnh")
                                        }
                                    }
                                }
                            }
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.SpaceBetween,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(palette.cardSurface)
                                        .border(1.dp, palette.hairline, RoundedCornerShape(14.dp))
                                        .clickable(enabled = !redeeming && picker != null) { launchPicker() }
                                        .padding(horizontal = 20.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (redeeming) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(28.dp),
                                                strokeWidth = 2.5.dp,
                                                color = palette.brandGold
                                            )
                                            Text(
                                                text = platformCopy("正在验证登录…", "Đang xác minh đăng nhập…"),
                                                color = palette.inkSecondary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    } else {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = LinDoIcons.Image,
                                                contentDescription = null,
                                                tint = palette.brandGold,
                                                modifier = Modifier.size(40.dp)
                                            )
                                            Text(
                                                text = platformCopy("从相册选择二维码截图", "Chọn ảnh chụp mã QR từ thư viện"),
                                                color = palette.inkPrimary,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                textAlign = TextAlign.Center
                                            )
                                            Text(
                                                text = platformCopy("自动识别图片中的登录二维码并完成登录", "Nhận diện mã QR trong ảnh và đăng nhập"),
                                                color = palette.inkSecondary,
                                                fontSize = 12.5.sp,
                                                lineHeight = 18.sp,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                }

                                Spacer(Modifier.height(14.dp))

                                LinDoPrimaryButton(
                                    label = platformCopy("选择二维码图片", "Chọn ảnh mã QR"),
                                    onClick = launchPicker,
                                    enabled = !redeeming && picker != null,
                                    busy = redeeming,
                                    busyLabel = platformCopy("正在登录...", "Đang đăng nhập..."),
                                    leadingIcon = LinDoIcons.Image,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        QrRedeemTab.SCAN -> {
                            // Camera2 preview & permission prompt are ONLY composed while user is on 「扫码登录」
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                if (nativeScanner != null) {
                                    Box(
                                        modifier = Modifier
                                            .widthIn(max = 240.dp)
                                            .fillMaxWidth()
                                            .aspectRatio(1f)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(palette.cardSurface)
                                            .border(1.dp, palette.hairline, RoundedCornerShape(16.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        nativeScanner(
                                            { text -> submitRawPayload(text) },
                                            { msg -> redeemError = msg }
                                        )
                                    }
                                    Spacer(Modifier.height(14.dp))
                                    Text(
                                        text = if (redeeming) platformCopy("已识别，正在登录…", "Đã nhận diện mã. Đang đăng nhập…") else platformCopy("将镜头对准已登录设备的登录二维码", "Hướng camera vào mã QR trên thiết bị đã đăng nhập"),
                                        color = palette.inkSecondary,
                                        fontSize = 13.sp,
                                        lineHeight = 19.sp,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2
                                    )
                                }
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .widthIn(max = 380.dp)
                        .fillMaxWidth()
                        .heightIn(min = 24.dp)
                        .padding(top = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (!redeemError.isNullOrBlank()) {
                        Text(
                            text = redeemError!!,
                            color = Color(0xFFEF4444),
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun QrCodeScanSheet(
    onDismiss: () -> Unit,
    onAccepted: () -> Unit
) {
    QrLoginSheet(
        isAuthorized = false,
        username = "",
        initialMode = QrLoginMode.REDEEM,
        onDismiss = onDismiss,
        onAccepted = onAccepted
    )
}

@Composable
internal fun QrCodeGenerateSheet(
    username: String,
    onDismiss: () -> Unit
) {
    QrLoginSheet(
        isAuthorized = true,
        username = username,
        initialMode = QrLoginMode.GENERATE,
        onDismiss = onDismiss,
        onAccepted = onDismiss
    )
}
