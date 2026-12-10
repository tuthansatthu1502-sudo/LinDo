package do_.linux.lindo.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.KeystorePreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import kotlin.math.roundToInt

private const val MOBILE_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
private const val DESKTOP_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

private enum class TranslationProvider(val id: String, val label: String) {
    GOOGLE("google", "Google Dịch (Miễn phí)"),
    MICROSOFT("microsoft", "Microsoft Dịch (Miễn phí)"),
    BAIDU("baidu", "Baidu Dịch (Miễn phí)"),
    OPENAI("openai", "OpenAI tương thích")
}

private data class TranslationLanguage(val id: String, val label: String)

private val translationLanguages = listOf(
    TranslationLanguage("vi", "Tiếng Việt"),
    TranslationLanguage("en", "English"),
    TranslationLanguage("zh", "简体中文"),
    TranslationLanguage("ja", "日本語"),
    TranslationLanguage("ko", "한국어")
)

private data class TranslationSettings(
    val provider: TranslationProvider,
    val target: String,
    val openAiApiKey: String,
    val baseUrl: String,
    val model: String
)

private fun readTranslationSettings(context: Context, preferences: SharedPreferences): TranslationSettings {
    val secure = KeystorePreferences(context)
    return TranslationSettings(
        provider = TranslationProvider.entries.firstOrNull { it.id == preferences.getString("provider", null) }
            ?: TranslationProvider.GOOGLE,
        target = preferences.getString("target", "vi") ?: "vi",
        openAiApiKey = secure.getString("translation_openai_key", "").orEmpty(),
        baseUrl = preferences.getString("openai_base_url", "https://api.openai.com/v1") ?: "https://api.openai.com/v1",
        model = preferences.getString("openai_model", "gpt-4o-mini") ?: "gpt-4o-mini"
    )
}

private fun saveTranslationSecret(context: Context, key: String, value: String) {
    check(KeystorePreferences(context).edit().putString(key, value.trim()).commit()) {
        "Không thể lưu khóa dịch an toàn."
    }
}

@Composable
internal actual fun TranslationLanguagePicker() {
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("translation", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var selectedProvider by remember { mutableStateOf(preferences.getString("provider", "google") ?: "google") }
    var selectedTarget by remember { mutableStateOf(preferences.getString("target", "vi") ?: "vi") }
    var floatingEnabled by remember { mutableStateOf(preferences.getBoolean("floating_enabled", true)) }
    var autoTranslate by remember { mutableStateOf(preferences.getBoolean("auto_translate", false)) }
    var openAiApiKey by remember { mutableStateOf("") }
    var baseUrl by remember { mutableStateOf(preferences.getString("openai_base_url", "https://api.openai.com/v1") ?: "https://api.openai.com/v1") }
    var model by remember { mutableStateOf(preferences.getString("openai_model", "gpt-4o-mini") ?: "gpt-4o-mini") }
    var models by remember { mutableStateOf(emptyList<String>()) }
    var loadingModels by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var providerMenu by remember { mutableStateOf(false) }
    var languageMenu by remember { mutableStateOf(false) }

    TextButton(onClick = {
        val settings = readTranslationSettings(context, preferences)
        selectedProvider = settings.provider.id
        selectedTarget = settings.target
        floatingEnabled = preferences.getBoolean("floating_enabled", true)
        autoTranslate = preferences.getBoolean("auto_translate", false)
        openAiApiKey = settings.openAiApiKey
        baseUrl = settings.baseUrl
        model = settings.model
        error = null
        open = true
    }) { Text("Dịch trang") }

    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("Cài đặt dịch trang") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 540.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Nhà cung cấp", style = MaterialTheme.typography.labelLarge)
                    Box {
                        TextButton(onClick = { providerMenu = true }) {
                            Text(TranslationProvider.entries.firstOrNull { it.id == selectedProvider }?.label ?: TranslationProvider.GOOGLE.label)
                        }
                        DropdownMenu(expanded = providerMenu, onDismissRequest = { providerMenu = false }) {
                            TranslationProvider.entries.forEach { provider ->
                                DropdownMenuItem(
                                    text = { Text(provider.label) },
                                    onClick = {
                                        selectedProvider = provider.id
                                        error = null
                                        providerMenu = false
                                    }
                                )
                            }
                        }
                    }

                    Text("Ngôn ngữ đích", style = MaterialTheme.typography.labelLarge)
                    Box {
                        TextButton(onClick = { languageMenu = true }) {
                            Text(translationLanguages.firstOrNull { it.id == selectedTarget }?.label ?: translationLanguages.first().label)
                        }
                        DropdownMenu(expanded = languageMenu, onDismissRequest = { languageMenu = false }) {
                            translationLanguages.forEach { language ->
                                DropdownMenuItem(
                                    text = { Text(language.label) },
                                    onClick = { selectedTarget = language.id; languageMenu = false }
                                )
                            }
                        }
                    }

                    PreferenceSwitch("Nút dịch nổi", floatingEnabled) { floatingEnabled = it }
                    PreferenceSwitch("Tự động dịch toàn bộ trang", autoTranslate) { autoTranslate = it }

                    if (selectedProvider == "openai") {
                        OutlinedTextField(
                            value = openAiApiKey,
                            onValueChange = { openAiApiKey = it },
                            label = { Text("API key") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = baseUrl,
                            onValueChange = { baseUrl = it },
                            label = { Text("Base URL") },
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = model,
                            onValueChange = { model = it },
                            label = { Text("Model") },
                            singleLine = true
                        )
                        Button(
                            enabled = !loadingModels,
                            onClick = {
                                loadingModels = true
                                error = null
                                scope.launch {
                                    try {
                                        models = fetchOpenAiModels(baseUrl, openAiApiKey)
                                        if (models.isNotEmpty() && model !in models) model = models.first()
                                    } catch (failure: Exception) {
                                        error = failure.message ?: "Không tải được model."
                                    } finally {
                                        loadingModels = false
                                    }
                                }
                            }
                        ) { Text(if (loadingModels) "Đang tải model…" else "Tải model") }
                        models.forEach { option ->
                            TextButton(onClick = { model = option }) {
                                Text(if (model == option) "✓  $option" else option)
                            }
                        }
                    } else {
                        Text(
                            "Dùng tính năng dịch miễn phí, không cần API key hay Base URL.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (selectedProvider == "openai") {
                        saveTranslationSecret(context, "translation_openai_key", openAiApiKey)
                    }
                    preferences.edit()
                        .putString("provider", selectedProvider)
                        .putString("target", selectedTarget)
                        .putBoolean("floating_enabled", floatingEnabled)
                        .putBoolean("auto_translate", autoTranslate)
                        .putString("openai_base_url", baseUrl.trim())
                        .putString("openai_model", model.trim())
                        .apply()
                    open = false
                }) { Text("Lưu") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Hủy") } }
        )
    }
}

@Composable
private fun PreferenceSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, modifier = Modifier.weight(1f), fontSize = 14.sp)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
internal actual fun ReaderTranslateButton(
    modifier: Modifier,
    pageHtml: List<Pair<Int, String>>,
    onTranslated: (Map<Int, String>) -> Unit
) {
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("translation", Context.MODE_PRIVATE) }
    val settings = rememberTranslationSettings(context, preferences)
    var translated by remember { mutableStateOf(false) }
    var pauseAutoTranslation by remember { mutableStateOf(false) }
    var translating by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var retryCount by remember { mutableIntStateOf(0) }
    val translatedCache = remember { mutableStateMapOf<String, String>() }

    LaunchedEffect(
        settings.provider, settings.target, settings.openAiApiKey, settings.baseUrl, settings.model,
        pageHtml, translated, settings.autoTranslate, pauseAutoTranslation, retryCount
    ) {
        val shouldTranslate = translated || (settings.autoTranslate && !pauseAutoTranslation)
        if (!shouldTranslate) {
            onTranslated(emptyMap())
            return@LaunchedEffect
        }
        translating = true
        error = null
        onTranslated(emptyMap())
        try {
            val current = LinkedHashMap<Int, String>()
            val configKey = if (settings.provider == TranslationProvider.OPENAI) {
                "${settings.model}:${sha256(settings.baseUrl)}:${sha256(settings.openAiApiKey)}"
            } else {
                "free"
            }
            pageHtml.forEach { (postId, html) ->
                val cacheKey = "${settings.provider.id}:${settings.target}:$configKey:$postId:${sha256(html)}"
                val localized = translatedCache[cacheKey] ?: translateHtml(html, settings).also {
                    if (translatedCache.size >= 200) translatedCache.clear()
                    translatedCache[cacheKey] = it
                }
                current[postId] = localized
            }
            onTranslated(current)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "Không thể dịch trang. Kiểm tra cài đặt và kết nối mạng."
            if (!settings.autoTranslate) translated = false
            onTranslated(emptyMap())
        } finally {
            translating = false
        }
    }
    LaunchedEffect(settings.autoTranslate) {
        if (!settings.autoTranslate) pauseAutoTranslation = false
    }

    if (!settings.floatingEnabled && error == null && !(translating && settings.autoTranslate)) return

    var xFraction by remember { mutableFloatStateOf(preferences.getFloat("button_x", .88f)) }
    var yFraction by remember { mutableFloatStateOf(preferences.getFloat("button_y", .55f)) }
    val density = LocalDensity.current
    val buttonPixels = with(density) { 48.dp.roundToPx() }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val maxX = with(density) { maxWidth.roundToPx() - buttonPixels }.coerceAtLeast(0)
        val maxY = with(density) { maxHeight.roundToPx() - buttonPixels }.coerceAtLeast(0)
        if (error != null) {
            Surface(
                modifier = Modifier.align(Alignment.TopCenter).padding(8.dp),
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.errorContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column {
                        Text(error.orEmpty(), color = MaterialTheme.colorScheme.onErrorContainer)
                        TextButton(onClick = {
                            error = null
                            if (!settings.autoTranslate) translated = true
                            retryCount++
                        }) { Text("Thử lại") }
                    }
                }
            }
        }
        if (translating && settings.autoTranslate) {
            Text("Đang dịch trang…", modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp), fontSize = 12.sp)
        }
        if (settings.floatingEnabled && error == null) {
            FilledTonalIconButton(
                onClick = {
                    error = null
                    if (translated) {
                        translated = false
                        pauseAutoTranslation = settings.autoTranslate
                        onTranslated(emptyMap())
                    } else if (settings.autoTranslate && !pauseAutoTranslation) {
                        pauseAutoTranslation = true
                        onTranslated(emptyMap())
                    } else {
                        translated = true
                        pauseAutoTranslation = false
                    }
                },
                modifier = Modifier
                    .offset { IntOffset((maxX * xFraction).roundToInt(), (maxY * yFraction).roundToInt()) }
                    .size(48.dp)
                    .pointerInput(maxX, maxY) {
                        detectDragGestures { change, amount ->
                            change.consume()
                            xFraction = (xFraction + amount.x / maxX.coerceAtLeast(1)).coerceIn(0f, 1f)
                            yFraction = (yFraction + amount.y / maxY.coerceAtLeast(1)).coerceIn(0f, 1f)
                            preferences.edit().putFloat("button_x", xFraction).putFloat("button_y", yFraction).apply()
                        }
                    }
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Text(
                    text = "文A",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
    }
}

private data class LiveTranslationSettings(
    val provider: TranslationProvider,
    val target: String,
    val openAiApiKey: String,
    val baseUrl: String,
    val model: String,
    val floatingEnabled: Boolean,
    val autoTranslate: Boolean
)

private data class TranslationSegment(
    val postTextNode: Int,
    val leadingSpace: String,
    val text: String,
    val trailingSpace: String,
    var translation: String = text
)

@Composable
private fun rememberTranslationSettings(context: Context, preferences: SharedPreferences): LiveTranslationSettings {
    var current by remember { mutableStateOf(readLiveSettings(context, preferences)) }
    DisposableEffect(preferences) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            current = readLiveSettings(context, preferences)
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return current
}

private fun readLiveSettings(context: Context, preferences: SharedPreferences) = readTranslationSettings(context, preferences).let {
    LiveTranslationSettings(
        it.provider, it.target, it.openAiApiKey, it.baseUrl, it.model,
        preferences.getBoolean("floating_enabled", true), preferences.getBoolean("auto_translate", false)
    )
}

private suspend fun translateHtml(html: String, settings: LiveTranslationSettings): String = withContext(Dispatchers.Default) {
    val body = Jsoup.parseBodyFragment(html).body()
    val excludedTags = setOf("code", "pre", "script", "style", "textarea", "svg")
    val nodes = body.getAllElements().flatMap { element ->
        if (element.normalName() in excludedTags || element.parents().any { it.normalName() in excludedTags }) emptyList()
        else element.textNodes().filter { it.text().isNotBlank() }
    }.distinct()
    val maxCodePoints = when (settings.provider) {
        TranslationProvider.MICROSOFT -> 900
        TranslationProvider.BAIDU -> 1400
        TranslationProvider.GOOGLE -> 2000
        TranslationProvider.OPENAI -> 3000
    }
    val segments = mutableListOf<TranslationSegment>()
    nodes.forEachIndexed { index, node ->
        splitTranslationText(node.text(), maxCodePoints = maxCodePoints).forEach { part ->
            val leading = part.takeWhile(Char::isWhitespace)
            val trailing = if (leading.length == part.length) "" else part.takeLastWhile(Char::isWhitespace)
            val textEnd = part.length - trailing.length
            segments += TranslationSegment(index, leading, part.substring(leading.length, textEnd), trailing)
        }
    }

    val chunks = mutableListOf<List<Int>>()
    var chunk = mutableListOf<Int>()
    var length = 0
    segments.forEachIndexed { index, segment ->
        if (segment.text.isNotEmpty()) {
            if (chunk.size >= 20 || (length + segment.text.length > 3500 && chunk.isNotEmpty())) {
                chunks += chunk
                chunk = mutableListOf()
                length = 0
            }
            chunk += index
            length += segment.text.length
        }
    }
    if (chunk.isNotEmpty()) chunks += chunk

    chunks.forEach { group ->
        val translated = translateBatch(group.map { segments[it].text }, settings)
        if (translated.size != group.size) error("Nhà cung cấp trả về số đoạn dịch không khớp.")
        group.zip(translated).forEach { (segmentIndex, text) -> segments[segmentIndex].translation = text }
    }
    nodes.forEachIndexed { index, node ->
        node.text(
            segments.asSequence().filter { it.postTextNode == index }
                .joinToString("") { it.leadingSpace + it.translation + it.trailingSpace }
        )
    }
    body.html()
}

private suspend fun translateBatch(texts: List<String>, settings: LiveTranslationSettings): List<String> = withContext(Dispatchers.IO) {
    when (settings.provider) {
        TranslationProvider.GOOGLE -> translateGoogleFree(texts, settings.target)
        TranslationProvider.MICROSOFT -> translateMicrosoftFree(texts, settings.target)
        TranslationProvider.BAIDU -> translateBaiduFree(texts, settings.target)
        TranslationProvider.OPENAI -> {
            require(settings.openAiApiKey.isNotBlank()) { "Nhập API key trong Cá nhân." }
            require(settings.model.isNotBlank() && settings.model.length <= 200) { "Chọn model OpenAI hợp lệ trong Cá nhân." }
            val base = normalizeOpenAiBaseUrl(settings.baseUrl)
            val targetLabel = translationLanguages.firstOrNull { it.id == settings.target }?.label ?: "Tiếng Việt"
            val response = httpJson(
                "$base/chat/completions",
                JSONObject()
                    .put("model", settings.model)
                    .put("messages", JSONArray()
                        .put(JSONObject().put("role", "system").put("content", "Translate every string in the JSON array into $targetLabel. Return only a JSON object with a translations array. Preserve order, meaning, names, and markup-like text."))
                        .put(JSONObject().put("role", "user").put("content", JSONObject().put("texts", JSONArray(texts)).toString()))),
                mapOf("Authorization" to "Bearer ${settings.openAiApiKey}")
            )
            val content = response.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
            val json = content.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            JSONObject(json).getJSONArray("translations").let { items ->
                (0 until items.length()).map { items.getString(it) }
            }
        }
    }
}

private fun translateGoogleFree(texts: List<String>, target: String): List<String> {
    val tl = encode(googleLanguage(target))
    return texts.map { text ->
        var raw = runCatching {
            httpText(
                url = "https://translate.googleapis.com/translate_a/single?client=dict-chrome-ex&sl=auto&tl=$tl&dt=t",
                method = "POST",
                body = "q=${encode(text)}",
                headers = mapOf(
                    "User-Agent" to MOBILE_USER_AGENT,
                    "Content-Type" to "application/x-www-form-urlencoded; charset=utf-8"
                )
            )
        }.getOrElse {
            httpText(
                url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$tl&dt=t",
                method = "POST",
                body = "q=${encode(text)}",
                headers = mapOf(
                    "User-Agent" to MOBILE_USER_AGENT,
                    "Content-Type" to "application/x-www-form-urlencoded; charset=utf-8"
                )
            )
        }
        val root = JSONArray(raw.body)
        val sentences = root.getJSONArray(0)
        buildString {
            for (i in 0 until sentences.length()) {
                val piece = sentences.optJSONArray(i)?.optString(0).orEmpty()
                append(piece)
            }
        }
    }
}

private data class BingSession(
    val ig: String,
    val key: String,
    val token: String,
    val cookies: String,
    val createdAtMs: Long
)

private val bingLock = Any()
@Volatile
private var cachedBingSession: BingSession? = null
private val bingIgRegex = Regex("IG:\"([^\"]+)\"")
private val bingParamsRegex = Regex("params_AbusePreventionHelper\\s*=\\s*\\[(\\d+),\"([^\"]+)\",\\d+]")

private fun getBingSession(forceRefresh: Boolean = false): BingSession = synchronized(bingLock) {
    val existing = cachedBingSession
    if (!forceRefresh && existing != null && System.currentTimeMillis() - existing.createdAtMs < 480_000L) {
        return@synchronized existing
    }
    val page = httpText(
        url = "https://www.bing.com/translator",
        method = "GET",
        headers = mapOf("User-Agent" to MOBILE_USER_AGENT)
    )
    val ig = bingIgRegex.find(page.body)?.groupValues?.get(1)
        ?: error("Không lấy được phiên Bing Translator.")
    val params = bingParamsRegex.find(page.body)
        ?: error("Không lấy được mã xác thực Bing Translator.")
    val fresh = BingSession(
        ig = ig,
        key = params.groupValues[1],
        token = params.groupValues[2],
        cookies = page.cookies,
        createdAtMs = System.currentTimeMillis()
    )
    cachedBingSession = fresh
    fresh
}

private fun translateMicrosoftFree(texts: List<String>, target: String): List<String> {
    val to = encode(microsoftLanguage(target))
    return texts.map { text ->
        var lastError: Exception? = null
        var translated: String? = null
        for (attempt in 0..1) {
            try {
                val session = getBingSession(forceRefresh = attempt > 0)
                val response = httpText(
                    url = "https://www.bing.com/ttranslatev3?isVertical=1&&IG=${encode(session.ig)}&IID=translator.5028",
                    method = "POST",
                    body = "fromLang=auto-detect&to=$to&text=${encode(text)}&token=${encode(session.token)}&key=${encode(session.key)}",
                    headers = mapOf(
                        "User-Agent" to MOBILE_USER_AGENT,
                        "Content-Type" to "application/x-www-form-urlencoded; charset=utf-8",
                        "Referer" to "https://www.bing.com/translator",
                        "Cookie" to session.cookies
                    )
                )
                val array = JSONArray(response.body)
                translated = array.getJSONObject(0).getJSONArray("translations").getJSONObject(0).getString("text")
                break
            } catch (e: Exception) {
                lastError = e
                cachedBingSession = null
            }
        }
        translated ?: throw (lastError ?: IllegalStateException("Microsoft Dịch thất bại."))
    }
}

private data class BaiduSession(val cookies: String, val createdAtMs: Long)

private val baiduLock = Any()
@Volatile
private var cachedBaiduSession: BaiduSession? = null

private fun getBaiduSession(forceRefresh: Boolean = false): BaiduSession = synchronized(baiduLock) {
    val existing = cachedBaiduSession
    if (!forceRefresh && existing != null && System.currentTimeMillis() - existing.createdAtMs < 600_000L) {
        return@synchronized existing
    }
    val page = httpText(
        url = "https://fanyi.baidu.com/",
        method = "GET",
        headers = mapOf("User-Agent" to DESKTOP_USER_AGENT)
    )
    val fresh = BaiduSession(cookies = page.cookies, createdAtMs = System.currentTimeMillis())
    cachedBaiduSession = fresh
    fresh
}

private fun translateBaiduFree(texts: List<String>, target: String): List<String> {
    val to = baiduLanguage(target)
    return texts.map { text ->
        var result: String? = null
        var lastError: Exception? = null
        for (attempt in 0..1) {
            try {
                val session = getBaiduSession(forceRefresh = attempt > 0)
                val langResp = httpText(
                    url = "https://fanyi.baidu.com/langdetect",
                    method = "POST",
                    body = "query=${encode(text.take(200))}",
                    headers = mapOf(
                        "User-Agent" to DESKTOP_USER_AGENT,
                        "Content-Type" to "application/x-www-form-urlencoded; charset=utf-8",
                        "Origin" to "https://fanyi.baidu.com",
                        "Referer" to "https://fanyi.baidu.com/",
                        "Cookie" to session.cookies
                    )
                )
                val fromLang = JSONObject(langResp.body).optString("lan", "en").ifBlank { "en" }
                val payload = JSONObject()
                    .put("query", text)
                    .put("from", fromLang)
                    .put("to", to)
                    .put("corpusIds", JSONArray())
                    .put("needPhonetic", false)
                    .put("domain", "common")
                    .put("milliTimestamp", System.currentTimeMillis())
                    .toString()
                val sse = httpText(
                    url = "https://fanyi.baidu.com/ait/text/translate",
                    method = "POST",
                    body = payload,
                    headers = mapOf(
                        "User-Agent" to DESKTOP_USER_AGENT,
                        "Content-Type" to "application/json; charset=utf-8",
                        "Accept" to "text/event-stream",
                        "Origin" to "https://fanyi.baidu.com",
                        "Referer" to "https://fanyi.baidu.com/mtpe-individual/multimodal",
                        "Cookie" to session.cookies
                    )
                )
                result = parseBaiduSse(sse.body)
                break
            } catch (e: Exception) {
                lastError = e
                cachedBaiduSession = null
            }
        }
        result ?: throw (lastError ?: IllegalStateException("Baidu Dịch thất bại."))
    }
}

private fun parseBaiduSse(sseBody: String): String {
    var latestList: JSONArray? = null
    for (line in sseBody.lineSequence()) {
        val trimmed = line.trim()
        if (!trimmed.startsWith("data:")) continue
        val jsonText = trimmed.removePrefix("data:").trim()
        if (!jsonText.startsWith("{")) continue
        val root = JSONObject(jsonText)
        val errno = root.optInt("errno", 0)
        if (errno != 0) {
            if (errno == 995) error("Baidu miễn phí tạm thời bị giới hạn (mã 995). Hãy thử Google hoặc Microsoft Dịch.")
            error("Baidu dịch lỗi ($errno): ${root.optString("errmsg", "yêu cầu thất bại")}")
        }
        val data = root.optJSONObject("data") ?: continue
        val list = data.optJSONArray("list")
        if (list != null && list.length() > 0) latestList = list
    }
    val paragraphs = latestList ?: error("Baidu không trả về nội dung dịch.")
    return (0 until paragraphs.length())
        .map { paragraphs.getJSONObject(it) }
        .sortedBy { it.optInt("paraIdx", 0) }
        .joinToString("\n") { it.optString("dst") }
}

private suspend fun fetchOpenAiModels(baseUrl: String, apiKey: String): List<String> = withContext(Dispatchers.IO) {
    require(apiKey.isNotBlank()) { "Nhập API key trước khi tải model." }
    val response = httpJson(
        "${normalizeOpenAiBaseUrl(baseUrl)}/models",
        null,
        mapOf("Authorization" to "Bearer ${apiKey.trim()}")
    )
    val data = response.getJSONArray("data")
    (0 until data.length()).mapNotNull { data.optJSONObject(it)?.optString("id")?.takeIf(String::isNotBlank) }.sorted()
}

private data class HttpTextResponse(val body: String, val cookies: String)

private fun httpText(
    url: String,
    method: String,
    body: String? = null,
    headers: Map<String, String> = emptyMap()
): HttpTextResponse {
    val target = URL(url)
    require(target.protocol == "https") { "Dịch qua mạng chỉ được dùng HTTPS." }
    val connection = target.openConnection() as HttpURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 20_000
        connection.readTimeout = 45_000
        connection.requestMethod = method
        headers.forEach { (k, v) -> if (v.isNotEmpty()) connection.setRequestProperty(k, v) }
        if (body != null) {
            connection.doOutput = true
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }
        val status = connection.responseCode
        if (status !in 200..299) error("Dịch thất bại (HTTP $status).")
        val cookies = connection.headerFields.entries
            .firstOrNull { it.key.equals("Set-Cookie", ignoreCase = true) }
            ?.value
            .orEmpty()
            .mapNotNull { it.substringBefore(';').trim().takeIf(String::isNotEmpty) }
            .joinToString("; ")
        return HttpTextResponse(readBoundedResponse(connection, status), cookies)
    } finally {
        connection.disconnect()
    }
}

private fun httpJson(url: String, body: Any?, headers: Map<String, String> = emptyMap()): JSONObject =
    httpJsonResponse(url, body, headers) as? JSONObject ?: error("Phản hồi API JSON không hợp lệ.")

private fun httpJsonResponse(url: String, body: Any?, headers: Map<String, String> = emptyMap()): Any {
    val parsedUrl = URL(url)
    require(parsedUrl.protocol == "https") { "Base URL phải dùng HTTPS." }
    val connection = parsedUrl.openConnection() as HttpURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 20_000
        connection.readTimeout = 45_000
        connection.requestMethod = if (body == null) "GET" else "POST"
        connection.setRequestProperty("Accept", "application/json")
        headers.forEach(connection::setRequestProperty)
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            val bytes = when (body) {
                is JSONObject -> body.toString().toByteArray(Charsets.UTF_8)
                is JSONArray -> body.toString().toByteArray(Charsets.UTF_8)
                else -> error("Invalid JSON request body")
            }
            connection.outputStream.use { it.write(bytes) }
        }
        val status = connection.responseCode
        if (status !in 200..299) error("Dịch thất bại (HTTP $status). Kiểm tra API key và cấu hình.")
        val response = readBoundedResponse(connection, status)
        return if (response.trimStart().startsWith("[")) JSONArray(response) else JSONObject(response)
    } finally {
        connection.disconnect()
    }
}

private fun readBoundedResponse(connection: HttpURLConnection, status: Int): String {
    val stream = if (status in 200..299) connection.inputStream else connection.errorStream
    val bytes = stream?.use { input ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (output.size() + count > 1_048_576) error("Dịch vụ trả về dữ liệu vượt quá 1 MiB.")
            output.write(buffer, 0, count)
        }
        output.toByteArray()
    } ?: ByteArray(0)
    return String(bytes, Charsets.UTF_8)
}

private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())

private fun normalizeOpenAiBaseUrl(value: String): String {
    val base = value.trim().trimEnd('/')
    require(base.isNotBlank() && !base.contains('@')) { "Base URL không hợp lệ." }
    val parsed = URL(base)
    require(parsed.protocol == "https" && parsed.userInfo == null && parsed.query == null && parsed.ref == null) {
        "Base URL phải dùng HTTPS và không được chứa thông tin xác thực, query hoặc fragment."
    }
    return if (base.endsWith("/v1")) base else "$base/v1"
}

private fun googleLanguage(target: String) = if (target == "zh") "zh-CN" else target
private fun microsoftLanguage(target: String) = if (target == "zh") "zh-Hans" else target
private fun baiduLanguage(target: String) = when (target) {
    "vi" -> "vie"
    "zh" -> "zh"
    "ja" -> "jp"
    "ko" -> "kor"
    else -> target
}

private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
    .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
