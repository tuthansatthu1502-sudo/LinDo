package do_.linux.lindo.ui

import do_.linux.lindo.core.copy.platformCopy

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.diagnostics.LinDoDiagnosticLogger
import do_.linux.lindo.core.site.AuthorFeedbackSpec
import do_.linux.lindo.ui.components.LinDoIcons
import lindo.composeapp.generated.resources.Res
import lindo.composeapp.generated.resources.lindo_brand_mark
import lindo.composeapp.generated.resources.lindo_linuxdo_mark
import org.jetbrains.compose.resources.painterResource

private const val LINDO_PROJECT_URL = "https://github.com/lucaslus/LinDo"

/** Local app information: opening About never requires a forum session or network request. */
@Composable
internal fun LindoAboutPage(
    onDismiss: () -> Unit,
    onOpenLink: (String) -> Unit,
    onOpenDebugDiagnostics: () -> Unit = {},
    onOpenAuthorFeedback: (() -> Unit)? = null
) {
    val palette = LocalPalette.current
    var showLicenses by remember { mutableStateOf(false) }
    val (debugHint, onVersionTap) = rememberDebugUnlockTapState(onUnlocked = onOpenDebugDiagnostics)
    LinDoFullScreenPage(onBack = onDismiss) {
        LinDoPageTopBar(title = platformCopy("关于 Lindo", "Giới thiệu LinDo"), onBack = onDismiss)
        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = 600.dp).fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 36.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val hideMascot = LocalLinDoHideMascot.current
                        val monochromeFilter = remember(palette.isLightweight) {
                            if (palette.isLightweight) {
                                ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
                            } else null
                        }
                        Image(
                            painterResource(if (hideMascot) Res.drawable.lindo_linuxdo_mark else Res.drawable.lindo_brand_mark),
                            if (hideMascot) "Lindo LOGO" else platformCopy("Lindo 零度娘 LOGO", "Logo Lindo và linh vật"),
                            Modifier.size(if (hideMascot) 64.dp else 76.dp),
                            colorFilter = monochromeFilter
                        )
                        Spacer(Modifier.height(14.dp))
                        Text("Lindo", fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = palette.inkPrimary)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            LinDoDiagnosticLogger.APP_VERSION_DISPLAY.removePrefix("Lindo "),
                            fontSize = 12.sp,
                            color = palette.inkTertiary,
                            modifier = Modifier
                                .testTag("about_version_debug_trigger")
                                .clickable(onClick = onVersionTap)
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                        if (debugHint != null) {
                            Text(debugHint, fontSize = 12.sp, color = palette.activeChipText)
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = platformCopy("问题与建议反馈：请站内搜索 @${AuthorFeedbackSpec.AUTHOR_USERNAME} 进行私信，或在 GitHub 提交 Issue", "Góp ý và báo lỗi: tìm @${AuthorFeedbackSpec.AUTHOR_USERNAME} trên trang để gửi tin nhắn riêng, hoặc tạo Issue trên GitHub"),
                            fontSize = 12.5.sp,
                            lineHeight = 19.sp,
                            color = palette.inkSecondary,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.widthIn(max = 360.dp)
                        )
                    }
                }
                item { LinDoSettingRow(LinDoIcons.Globe, platformCopy("项目主页", "Trang dự án"), onClick = { onOpenLink(LINDO_PROJECT_URL) }) }
                item { LinDoSettingRow(LinDoIcons.MessageCircle, "GitHub Issues", onClick = { onOpenLink("$LINDO_PROJECT_URL/issues") }) }
                item { LinDoSettingRow(LinDoIcons.Code, platformCopy("开源许可", "Giấy phép mã nguồn mở"), showDivider = false, onClick = { showLicenses = true }) }
            }
        }
    }
    if (showLicenses) {
        LindoLicensesPage(onBack = { showLicenses = false }, onOpenLink = onOpenLink)
    }
}

private data class ComponentLicense(val name: String, val license: String, val url: String)
private val componentLicenses = listOf(
    ComponentLicense("Kotlin", "Apache 2.0", "https://github.com/JetBrains/kotlin/blob/master/license/LICENSE.txt"),
    ComponentLicense("Compose Multiplatform", "Apache 2.0", "https://github.com/JetBrains/compose-multiplatform/blob/master/LICENSE.txt"),
    ComponentLicense("AndroidX", "Apache 2.0", "https://android.googlesource.com/platform/frameworks/support/+/androidx-main/LICENSE.txt"),
    ComponentLicense("Kotlin Coroutines", "Apache 2.0", "https://github.com/Kotlin/kotlinx.coroutines/blob/master/LICENSE.txt"),
    ComponentLicense("Kotlin Serialization", "Apache 2.0", "https://github.com/Kotlin/kotlinx.serialization/blob/master/LICENSE.txt"),
    ComponentLicense("Ktor", "Apache 2.0", "https://github.com/ktorio/ktor/blob/main/LICENSE"),
    ComponentLicense("Coil", "Apache 2.0", "https://github.com/coil-kt/coil/blob/main/LICENSE.txt"),
    ComponentLicense("jsoup", "MIT", "https://github.com/jhy/jsoup/blob/master/LICENSE"),
    ComponentLicense("commonmark-java", "BSD 2-Clause", "https://github.com/commonmark/commonmark-java/blob/main/LICENSE.txt"),
    ComponentLicense(platformCopy("Font Awesome Free 图标", "Biểu tượng Font Awesome Free"), "CC BY 4.0", "https://fontawesome.com/license/free")
)

@Composable
private fun LindoLicensesPage(onBack: () -> Unit, onOpenLink: (String) -> Unit) {
    val palette = LocalPalette.current
    LinDoFullScreenPage(onBack = onBack) {
        LinDoPageTopBar(title = platformCopy("开源许可", "Giấy phép nguồn mở"), onBack = onBack)
        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = 600.dp).fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                item {
                    Text(platformCopy("感谢这些开源项目。以下列出主要组件及其许可原文。", "Cảm ơn các dự án nguồn mở sau. Dưới đây là các thành phần chính và giấy phép gốc."), fontSize = 13.sp,
                        lineHeight = 20.sp, color = palette.inkSecondary, modifier = Modifier.padding(16.dp))
                }
                items(componentLicenses, key = { it.name }) { entry ->
                    LinDoSettingRow(LinDoIcons.Code, entry.name, value = entry.license,
                        onClick = { onOpenLink(entry.url) })
                }
                item {
                    Text(platformCopy("Font Awesome 图标 © Fonticons, Inc.；社区徽章矢量由原始图标转换。", "Biểu tượng Font Awesome © Fonticons, Inc.; huy hiệu cộng đồng được chuyển từ biểu tượng gốc sang dạng vectơ."), fontSize = 12.sp,
                        lineHeight = 18.sp, color = palette.inkTertiary, modifier = Modifier.padding(16.dp))
                }
            }
        }
    }
}
