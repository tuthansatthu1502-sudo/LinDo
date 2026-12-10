package do_.linux.lindo.ui

import android.text.Html
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

private val languages = mapOf("vi" to "Tiếng Việt", "en" to "English", "zh" to "中文", "ja" to "日本語", "ko" to "한국어")

@Composable
internal actual fun TranslationLanguagePicker() {
    val prefs = LocalContext.current.getSharedPreferences("translation", 0)
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = true }) { Text("Ngôn ngữ dịch") }
    if (open) AlertDialog(onDismissRequest = { open = false }, title = { Text("Ngôn ngữ dịch") },
        text = { androidx.compose.foundation.layout.Column {
            for ((code, name) in languages) TextButton(onClick = {
                prefs.edit().putString("target", code).apply()
                open = false
            }) { Text(if (code == prefs.getString("target", "vi")) "✓  $name" else name) }
        } }, confirmButton = { TextButton(onClick = { open = false }) { Text("Đóng") } })
}

@Composable
internal actual fun ReaderTranslateButton(modifier: Modifier, currentHtml: () -> String) {
    val prefs = LocalContext.current.getSharedPreferences("translation", 0)
    var source by remember { mutableStateOf<String?>(null) }
    SmallFloatingActionButton(onClick = {
        source = Html.fromHtml(currentHtml(), Html.FROM_HTML_MODE_COMPACT).toString().trim()
    }, modifier = modifier) { Text("Dịch") }
    val input = source ?: return
    val target = prefs.getString("target", "vi") ?: "vi"
    var result by remember(input, target) { mutableStateOf("Đang nhận diện ngôn ngữ và chuẩn bị bản dịch…") }
    LaunchedEffect(input, target) {
        try {
            result = if (input.isBlank()) "Bài này chưa có văn bản để dịch." else {
                val detector = LanguageIdentification.getClient()
                val code = try { detector.identifyLanguage(input).await() } finally { detector.close() }
                val from = TranslateLanguage.fromLanguageTag(code)
                when (from) {
                    null -> "Không nhận diện được ngôn ngữ được hỗ trợ."
                    target -> input
                    else -> {
                        val translator = Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(from).setTargetLanguage(target).build())
                        try {
                            result = "Đang chuẩn bị mô hình dịch. Lần đầu cần kết nối mạng…"
                            translator.downloadModelIfNeeded().await()
                            translator.translate(input).await()
                        } finally { translator.close() }
                    }
                }
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { result = "Không thể dịch. Hãy kiểm tra kết nối và thử lại." }
    }
    AlertDialog(onDismissRequest = { source = null }, title = { Text("Bản dịch · "+languages[target]) },
        text = { Text(result, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = { source = null }) { Text("Đóng") } })
}
