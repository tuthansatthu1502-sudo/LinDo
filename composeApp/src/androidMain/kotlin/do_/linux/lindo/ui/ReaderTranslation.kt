package do_.linux.lindo.ui

import do_.linux.lindo.ui.components.*
import do_.linux.lindo.ui.theme.*
import do_.linux.lindo.ui.navigation.*
import do_.linux.lindo.core.copy.platformCopy

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.KeystorePreferences
import do_.linux.lindo.ui.components.LinDoIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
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
import kotlin.math.hypot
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
    TranslationLanguage("zh", "Tiếng Trung giản thể"),
    TranslationLanguage("ja", platformCopy("日本語", "tiếng Nhật")),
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
    val palette = LocalPalette.current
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

    TextButton(colors = ButtonDefaults.textButtonColors(contentColor = palette.activeChipText), onClick = {
        val settings = readTranslationSettings(context, preferences)
        selectedProvider = settings.provider.id
        selectedTarget = settings.target
        floatingEnabled = preferences.getBoolean("floating_enabled", true)
        autoTranslate = preferences.getBoolean("auto_translate", false)
        openAiApiKey = settings.openAiApiKey
        baseUrl = settings.baseUrl
        model = settings.model
        models = emptyList()
        error = null
        open = true
    }) { Text("Dịch trang") }

    if (open) {
        val fieldColors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = palette.inkPrimary,
            unfocusedTextColor = palette.inkPrimary,
            focusedBorderColor = palette.brandGold,
            unfocusedBorderColor = palette.hairline,
            focusedLabelColor = palette.activeChipText,
            unfocusedLabelColor = palette.inkSecondary,
            cursorColor = palette.brandGold
        )
        AlertDialog(
            onDismissRequest = { open = false },
            containerColor = palette.cardSurface,
            title = { LinDoScaledPopupContent { LinDoDialogTitle("Cài đặt dịch trang") } },
            text = {
                LinDoScaledPopupContent {
                    Column(
                        modifier = Modifier.heightIn(max = 540.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TranslationSectionTitle("Ngôn ngữ và nhà cung cấp")
                        Box {
                            LinDoSettingRow(
                                icon = LinDoIcons.Sparkles,
                                title = "Nhà cung cấp",
                                value = (TranslationProvider.entries.firstOrNull { it.id == selectedProvider } ?: TranslationProvider.GOOGLE).label,
                                onClick = { providerMenu = true }
                            )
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

                        Text("Ngôn ngữ nguồn: Tự động phát hiện", fontSize = 13.sp, color = palette.inkSecondary)
                        Box {
                            LinDoSettingRow(
                                icon = LinDoIcons.Globe,
                                title = "Dịch sang",
                                value = (translationLanguages.firstOrNull { it.id == selectedTarget } ?: translationLanguages.first()).label,
                                onClick = { languageMenu = true }
                            )
                            DropdownMenu(expanded = languageMenu, onDismissRequest = { languageMenu = false }) {
                                translationLanguages.forEach { language ->
                                    DropdownMenuItem(
                                        text = { Text(language.label) },
                                        onClick = { selectedTarget = language.id; languageMenu = false }
                                    )
                                }
                            }
                        }

                        TranslationSectionTitle("Tùy chọn hiển thị")
                        SettingsToggleRow(null, "Nút dịch nổi", floatingEnabled) { floatingEnabled = it }
                        SettingsToggleRow(null, "Tự động dịch toàn bộ trang", autoTranslate) { autoTranslate = it }

                        if (selectedProvider == "openai") {
                            TranslationSectionTitle("Kết nối OpenAI tương thích")
                            OutlinedTextField(
                                value = openAiApiKey,
                                onValueChange = { openAiApiKey = it },
                                label = { Text("API key") },
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth(),
                                colors = fieldColors,
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = baseUrl,
                                onValueChange = { baseUrl = it },
                                label = { Text("Base URL") },
                                modifier = Modifier.fillMaxWidth(),
                                colors = fieldColors,
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = model,
                                onValueChange = { model = it },
                                label = { Text("Model") },
                                modifier = Modifier.fillMaxWidth(),
                                colors = fieldColors,
                                singleLine = true
                            )
                            Button(
                                colors = ButtonDefaults.buttonColors(containerColor = palette.activeChipBg, contentColor = palette.activeChipText),
                                enabled = !loadingModels,
                                onClick = {
                                    loadingModels = true
                                    error = null
                                    scope.launch {
                                        try {
                                            models = fetchOpenAiModels(baseUrl, openAiApiKey)
                                            if (models.isNotEmpty() && model.trim() !in models) model = models.first()
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (failure: Exception) {
                                            error = failure.message ?: "Không tải được model."
                                        } finally {
                                            loadingModels = false
                                        }
                                    }
                                }
                            ) { Text(if (loadingModels) "Đang tải model…" else "Tải model") }
                            models.forEach { option ->
                                TextButton(colors = ButtonDefaults.textButtonColors(contentColor = palette.activeChipText), onClick = { model = option }) {
                                    Text(if (model.trim() == option) "✓  $option" else option)
                                }
                            }
                        } else {
                            Text(
                                "Dùng tính năng dịch miễn phí, không cần API key hay Base URL.",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.inkSecondary
                            )
                        }
                        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    }
                }
            },
            confirmButton = {
                Button(colors = ButtonDefaults.buttonColors(containerColor = palette.brandGold, contentColor = palette.onAccent), onClick = {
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
                        .putLong("updated_at", System.currentTimeMillis())
                        .apply()
                    open = false
                }) { Text("Lưu") }
            },
            dismissButton = { TextButton(colors = ButtonDefaults.textButtonColors(contentColor = palette.inkSecondary), onClick = { open = false }) { Text("Hủy") } }
        )
    }
}

@Composable
private fun TranslationSectionTitle(title: String) {
    Text(title, color = LocalPalette.current.inkSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
    var progressText by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var retryCount by remember { mutableIntStateOf(0) }
    val translatedCache = remember { mutableStateMapOf<String, String>() }
    // Posts translated earlier stay translated after they scroll off screen.
    val translatedPosts = remember(settings.provider, settings.target) { HashMap<Int, String>() }
    LaunchedEffect(
        settings.provider, settings.target, settings.openAiApiKey, settings.baseUrl, settings.model,
        pageHtml, translated, settings.autoTranslate, pauseAutoTranslation, retryCount
    ) {
        val shouldTranslate = translated || (settings.autoTranslate && !pauseAutoTranslation)
        if (!shouldTranslate) {
            translating = false
            progressText = null
            translatedPosts.clear()
            onTranslated(emptyMap())
            return@LaunchedEffect
        }
        if (pageHtml.isEmpty()) return@LaunchedEffect
        val configKey = settings.cacheKey()
        fun keyOf(postId: Int, html: String) = "${settings.provider.id}:${settings.target}:$configKey:$postId:${sha256(html)}"
        pageHtml.forEach { (postId, html) -> translatedCache[keyOf(postId, html)]?.let { translatedPosts[postId] = it } }
        val missing = pageHtml.filter { (postId, html) -> translatedCache[keyOf(postId, html)] == null }
        onTranslated(HashMap(translatedPosts))
        if (missing.isEmpty()) return@LaunchedEffect
        translating = true
        error = null
        progressText = "Đang dịch màn hình…"
        try {
            // Everything visible goes out as one batch so the screen switches language at once.
            val localized = translateHtmlBatch(missing.map { it.second }, settings)
            if (translatedCache.size >= 200) translatedCache.clear()
            missing.zip(localized).forEach { (post, text) ->
                translatedCache[keyOf(post.first, post.second)] = text
                translatedPosts[post.first] = text
            }
            onTranslated(HashMap(translatedPosts))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "Không thể dịch trang. Kiểm tra cài đặt và kết nối mạng."
            if (!settings.autoTranslate && !translated) onTranslated(emptyMap())
        } finally {
            translating = false
            progressText = null
        }
    }
    LaunchedEffect(settings.autoTranslate) {
        if (!settings.autoTranslate) pauseAutoTranslation = false
    }

    val isActive = translated || translating || (settings.autoTranslate && !pauseAutoTranslation)
    FloatingTranslateOverlay(
        modifier = modifier,
        preferences = preferences,
        floatingEnabled = settings.floatingEnabled,
        isActive = isActive,
        translating = translating,
        progressText = progressText,
        error = error,
        onToggle = {
            error = null
            if (translated || translating) {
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
        onRetry = {
            error = null
            if (!settings.autoTranslate) translated = true
            retryCount++
        },
        onDismissError = { error = null }
    )
}

@Composable
internal actual fun FeedTranslateButton(
    modifier: Modifier,
    topics: List<Triple<Int, String, String>>,
    onTranslated: (titles: Map<Int, String>, excerpts: Map<Int, String>) -> Unit
) {
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("translation", Context.MODE_PRIVATE) }
    val settings = rememberTranslationSettings(context, preferences)
    var translated by remember { mutableStateOf(false) }
    var pauseAutoTranslation by remember { mutableStateOf(false) }
    var translating by remember { mutableStateOf(false) }
    var progressText by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var retryCount by remember { mutableIntStateOf(0) }
    val titleCache = remember { mutableStateMapOf<String, String>() }
    val excerptCache = remember { mutableStateMapOf<String, String>() }
    val titlesOut = remember(settings.provider, settings.target) { HashMap<Int, String>() }
    val excerptsOut = remember(settings.provider, settings.target) { HashMap<Int, String>() }

    LaunchedEffect(
        settings.provider, settings.target, settings.openAiApiKey, settings.baseUrl, settings.model,
        topics, translated, settings.autoTranslate, pauseAutoTranslation, retryCount
    ) {
        val shouldTranslate = translated || (settings.autoTranslate && !pauseAutoTranslation)
        if (!shouldTranslate) {
            translating = false
            progressText = null
            titlesOut.clear()
            excerptsOut.clear()
            onTranslated(emptyMap(), emptyMap())
            return@LaunchedEffect
        }
        if (topics.isEmpty()) return@LaunchedEffect
        translating = true
        error = null
        progressText = "Đang dịch màn hình…"
        try {
            val configKey = settings.cacheKey()
            val missing = mutableListOf<Triple<Int, String, String>>()
            topics.forEach { item ->
                val (id, title, excerpt) = item
                val tKey = "${settings.provider.id}:${settings.target}:$configKey:t:$id:${sha256(title)}"
                val eKey = "${settings.provider.id}:${settings.target}:$configKey:e:$id:${sha256(excerpt)}"
                val cachedTitle = titleCache[tKey]
                val cachedExcerpt = if (excerpt.isBlank()) "" else excerptCache[eKey]
                if (cachedTitle != null && cachedExcerpt != null) {
                    titlesOut[id] = cachedTitle
                    if (cachedExcerpt.isNotEmpty()) excerptsOut[id] = cachedExcerpt
                } else {
                    missing += item
                }
            }
            onTranslated(HashMap(titlesOut), HashMap(excerptsOut))
            val batchSize = if (settings.provider == TranslationProvider.MICROSOFT) 8 else 20
            val limit = Semaphore(4)
            coroutineScope { missing.chunked(batchSize).map { group -> async { limit.withPermit {
                val stringsToTranslate = mutableListOf<String>()
                val targets = mutableListOf<Pair<Int, Boolean>>() // (topicId, isExcerpt)
                group.forEach { (id, title, excerpt) ->
                    if (title.isNotBlank()) {
                        stringsToTranslate += title
                        targets += id to false
                    }
                    if (excerpt.isNotBlank()) {
                        stringsToTranslate += excerpt
                        targets += id to true
                    }
                }
                if (stringsToTranslate.isNotEmpty()) {
                    val translatedList = withContext(Dispatchers.IO) {
                        translateBatch(stringsToTranslate, settings)
                    }
                    if (translatedList.size != stringsToTranslate.size) {
                        error("Nhà cung cấp trả về số đoạn dịch không khớp.")
                    }
                    targets.zip(translatedList).forEach { (target, value) ->
                        val (id, isExcerpt) = target
                        val original = group.first { it.first == id }
                        if (isExcerpt) {
                            val eKey = "${settings.provider.id}:${settings.target}:$configKey:e:$id:${sha256(original.third)}"
                            if (excerptCache.size >= 400) excerptCache.clear()
                            excerptCache[eKey] = value
                            excerptsOut[id] = value
                        } else {
                            val tKey = "${settings.provider.id}:${settings.target}:$configKey:t:$id:${sha256(original.second)}"
                            if (titleCache.size >= 400) titleCache.clear()
                            titleCache[tKey] = value
                            titlesOut[id] = value
                        }
                    }
                }
            } } }.awaitAll() }
            onTranslated(HashMap(titlesOut), HashMap(excerptsOut))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "Không thể dịch danh sách bài viết."
            if (!settings.autoTranslate && !translated) onTranslated(emptyMap(), emptyMap())
        } finally {
            translating = false
            progressText = null
        }
    }
    LaunchedEffect(settings.autoTranslate) {
        if (!settings.autoTranslate) pauseAutoTranslation = false
    }

    val isActive = translated || translating || (settings.autoTranslate && !pauseAutoTranslation)
    FloatingTranslateOverlay(
        modifier = modifier,
        preferences = preferences,
        floatingEnabled = settings.floatingEnabled,
        isActive = isActive,
        translating = translating,
        progressText = progressText,
        error = error,
        onToggle = {
            error = null
            if (translated || translating) {
                translated = false
                pauseAutoTranslation = settings.autoTranslate
                onTranslated(emptyMap(), emptyMap())
            } else if (settings.autoTranslate && !pauseAutoTranslation) {
                pauseAutoTranslation = true
                onTranslated(emptyMap(), emptyMap())
            } else {
                translated = true
                pauseAutoTranslation = false
            }
        },
        onRetry = {
            error = null
            if (!settings.autoTranslate) translated = true
            retryCount++
        },
        onDismissError = { error = null }
    )
}

@Composable
private fun FloatingTranslateOverlay(
    modifier: Modifier,
    preferences: SharedPreferences,
    floatingEnabled: Boolean,
    isActive: Boolean,
    translating: Boolean,
    progressText: String?,
    error: String?,
    onToggle: () -> Unit,
    onRetry: () -> Unit,
    onDismissError: () -> Unit
) {
    if (!floatingEnabled && error == null && !translating) return

    val palette = LocalPalette.current
    var xFraction by remember { mutableFloatStateOf(preferences.getFloat("button_x", .88f)) }
    var yFraction by remember { mutableFloatStateOf(preferences.getFloat("button_y", .55f)) }
    val density = LocalDensity.current
    val buttonPixels = with(density) { 48.dp.roundToPx() }
    val activeGlowAlpha = if (translating) {
        val pulseTransition = rememberInfiniteTransition(label = "translateButtonGlow")
        pulseTransition.animateFloat(
            initialValue = 0.52f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
            label = "translateGlowAlpha"
        ).value
    } else {
        0.96f
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val maxX = with(density) { maxWidth.roundToPx() - buttonPixels }.coerceAtLeast(0)
        val maxY = with(density) { maxHeight.roundToPx() - buttonPixels }.coerceAtLeast(0)

        if (error != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 60.dp, start = 16.dp, end = 16.dp),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.errorContainer,
                tonalElevation = 4.dp
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Text(error, color = MaterialTheme.colorScheme.onErrorContainer, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onRetry) { Text("Thử lại") }
                        TextButton(onClick = onDismissError) { Text("Đóng") }
                    }
                }
            }
        } else if (translating && !progressText.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 60.dp)
                    .floatingGlass(palette, CircleShape, elevation = 4.dp)
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(
                    text = progressText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.brandGold
                )
            }
        }

        if (floatingEnabled) {
            val buttonModifier = Modifier
                .offset { IntOffset((maxX * xFraction).roundToInt(), (maxY * yFraction).roundToInt()) }
                .size(48.dp)
                .then(
                    if (isActive) {
                        Modifier
                            .shadow(
                                elevation = 10.dp,
                                shape = CircleShape,
                                clip = false,
                                ambientColor = palette.brandGold,
                                spotColor = palette.brandGold
                            )
                            .floatingGlass(palette, CircleShape, elevation = 4.dp)
                            .background(
                                palette.brandGold.copy(alpha = (if (palette.isDark) 0.28f else 0.20f) * activeGlowAlpha),
                                CircleShape
                            )
                            .border(1.5.dp, palette.brandGold.copy(alpha = activeGlowAlpha), CircleShape)
                    } else {
                        Modifier.floatingGlass(palette, CircleShape, elevation = 4.dp)
                    }
                )
                .clip(CircleShape)
                .pointerHoverIcon(PointerIcon.Hand)
                .pointerInput(maxX, maxY) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var dragged = false
                        var totalDx = 0f
                        var totalDy = 0f
                        val touchSlop = viewConfiguration.touchSlop
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                            if (change == null || !change.pressed) break
                            val delta = change.positionChange()
                            totalDx += delta.x
                            totalDy += delta.y
                            if (!dragged && hypot(totalDx, totalDy) > touchSlop) {
                                dragged = true
                            }
                            if (dragged) {
                                change.consume()
                                xFraction = (xFraction + delta.x / maxX.coerceAtLeast(1)).coerceIn(0f, 1f)
                                yFraction = (yFraction + delta.y / maxY.coerceAtLeast(1)).coerceIn(0f, 1f)
                            }
                        }
                        if (dragged) {
                            preferences.edit().putFloat("button_x", xFraction).putFloat("button_y", yFraction).apply()
                        } else {
                            onToggle()
                        }
                    }
                }
            Box(
                modifier = buttonModifier,
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "\u6587A", // Translation glyph; keep out of localization.
                    maxLines = 1,
                    softWrap = false,
                    fontSize = 18.sp,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (isActive) palette.brandGold else palette.inkPrimary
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
) {
    fun cacheKey(): String = if (provider == TranslationProvider.OPENAI) {
        "${model}:${sha256(baseUrl)}:${sha256(openAiApiKey)}"
    } else {
        "free"
    }
}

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

private suspend fun translateHtmlBatch(htmls: List<String>, settings: LiveTranslationSettings): List<String> = withContext(Dispatchers.Default) {
    val excludedTags = setOf("code", "pre", "script", "style", "textarea", "svg")
    val bodies = htmls.map { Jsoup.parseBodyFragment(it).body() }
    val nodes = bodies.flatMap { body ->
        body.getAllElements().flatMap { element ->
            if (element.normalName() in excludedTags || element.parents().any { it.normalName() in excludedTags }) emptyList()
            else element.textNodes().filter { it.text().isNotBlank() }
        }.distinct()
    }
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
        if (segment.text.isNotEmpty() && segment.text.any(Char::isLetter)) {
            if (chunk.size >= 15 || (length + segment.text.length > 3000 && chunk.isNotEmpty())) {
                chunks += chunk
                chunk = mutableListOf()
                length = 0
            }
            chunk += index
            length += segment.text.length
        }
    }
    if (chunk.isNotEmpty()) chunks += chunk
    val limit = Semaphore(4)
    coroutineScope {
        chunks.map { group ->
            async {
                val translated = limit.withPermit { translateBatch(group.map { segments[it].text }, settings) }
                if (translated.size != group.size) error("Nhà cung cấp trả về số đoạn dịch không khớp.")
                group.zip(translated).forEach { (segmentIndex, text) -> segments[segmentIndex].translation = text }
            }
        }.awaitAll()
    }
    val segmentsByNode = segments.groupBy { it.postTextNode }
    nodes.forEachIndexed { index, node ->
        node.text(segmentsByNode[index].orEmpty().joinToString("") { it.leadingSpace + it.translation + it.trailingSpace })
    }
    bodies.map { it.html() }
}

private suspend fun translateBatch(texts: List<String>, settings: LiveTranslationSettings): List<String> = withContext(Dispatchers.IO) {
    when (settings.provider) {
        TranslationProvider.GOOGLE -> translateGoogleFree(texts, settings.target)
        TranslationProvider.MICROSOFT -> translateMicrosoftFree(texts, settings.target)
        TranslationProvider.BAIDU -> translateBaiduFree(texts, settings.target)
        TranslationProvider.OPENAI -> translateOpenAiBatch(texts, settings)
    }
}

private fun translateOpenAiBatch(texts: List<String>, settings: LiveTranslationSettings): List<String> {
    require(settings.openAiApiKey.isNotBlank()) { "Nhập API key trong Cá nhân." }
    require(settings.model.isNotBlank() && settings.model.length <= 200) { "Chọn model OpenAI hợp lệ trong Cá nhân." }
    val endpoint = buildOpenAiEndpoint(validateOpenAiBaseUrl(settings.baseUrl), "chat/completions")
    val targetLabel = translationLanguages.firstOrNull { it.id == settings.target }?.label ?: "Tiếng Việt"
    val authHeader = mapOf("Authorization" to "Bearer ${settings.openAiApiKey.trim()}")

    if (texts.size > 1) {
        val response = httpJson(
            endpoint,
            JSONObject()
                .put("model", settings.model.trim())
                .put("messages", JSONArray()
                    .put(JSONObject().put("role", "system").put("content", "Auto-detect the source language of every string in the JSON array and translate it into $targetLabel. Return only a JSON object {\"translations\":[...]} with the exact same item count. Preserve order, meaning, names, and markup-like text."))
                    .put(JSONObject().put("role", "user").put("content", JSONObject().put("texts", JSONArray(texts)).toString()))),
            authHeader
        )
        val content = extractOpenAiMessageContent(response)
        val extracted = extractOpenAiTranslations(content)
        if (extracted != null && extracted.size == texts.size) return extracted
    }

    return texts.map { item ->
        val response = httpJson(
            endpoint,
            JSONObject()
                .put("model", settings.model.trim())
                .put("messages", JSONArray()
                    .put(JSONObject().put("role", "system").put("content", "Auto-detect the source language of the user's text and translate it into $targetLabel. Output only the translated text with no explanation."))
                    .put(JSONObject().put("role", "user").put("content", item))),
            authHeader
        )
        val content = extractOpenAiMessageContent(response)
        val extracted = extractOpenAiTranslations(content)
        if (extracted != null && extracted.size == 1) extracted.first()
        else stripThinkAndCodeFences(content)
    }
}

private fun extractOpenAiMessageContent(response: JSONObject): String {
    val message = response.getJSONArray("choices").getJSONObject(0).getJSONObject("message")
    val raw = message.opt("content")
    return when (raw) {
        is String -> raw
        is JSONArray -> buildString {
            for (i in 0 until raw.length()) {
                val part = raw.optJSONObject(i)
                val text = part?.optString("text").orEmpty()
                if (text.isNotEmpty()) append(text)
            }
        }
        else -> message.optString("content", "")
    }
}

private fun translateGoogleFree(texts: List<String>, target: String): List<String> {
    if (texts.isEmpty()) return emptyList()
    val tl = encode(googleLanguage(target))
    val batchEndpoints = listOf(
        "https://translate.googleapis.com/translate_a/t?client=dict-chrome-ex&sl=auto&tl=$tl",
        "https://translate.google.com/translate_a/t?client=dict-chrome-ex&sl=auto&tl=$tl"
    )
    var lastError: Exception? = null
    val batchBody = texts.joinToString("&") { "q=${encode(it)}" }
    for (endpoint in batchEndpoints) {
        try {
            val raw = httpText(
                url = endpoint,
                method = "POST",
                body = batchBody,
                headers = mapOf(
                    "User-Agent" to MOBILE_USER_AGENT,
                    "Content-Type" to "application/x-www-form-urlencoded; charset=utf-8"
                )
            )
            val parsed = parseGoogleBatchResponse(raw.body, texts.size)
            if (parsed != null) return parsed
        } catch (e: Exception) {
            lastError = e
        }
    }

    val singleEndpoints = listOf(
        "https://translate.googleapis.com/translate_a/single?client=dict-chrome-ex&sl=auto&tl=$tl&dt=t",
        "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$tl&dt=t"
    )
    return texts.map { text ->
        var translated: String? = null
        for (endpoint in singleEndpoints) {
            try {
                val raw = httpText(
                    url = endpoint,
                    method = "POST",
                    body = "q=${encode(text)}",
                    headers = mapOf(
                        "User-Agent" to MOBILE_USER_AGENT,
                        "Content-Type" to "application/x-www-form-urlencoded; charset=utf-8"
                    )
                )
                val sentences = JSONArray(raw.body).getJSONArray(0)
                translated = buildString {
                    for (i in 0 until sentences.length()) {
                        append(sentences.optJSONArray(i)?.optString(0).orEmpty())
                    }
                }
                break
            } catch (e: Exception) {
                lastError = e
            }
        }
        translated ?: throw (lastError ?: IllegalStateException("Google Dịch thất bại."))
    }
}

private data class BingSession(
    val ig: String,
    val key: String,
    val token: String,
    val cookies: String,
    val hostUrl: String,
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
    val parsedFinal = URL(page.finalUrl)
    val hostBase = "${parsedFinal.protocol}://${parsedFinal.authority}"
    val fresh = BingSession(
        ig = ig,
        key = params.groupValues[1],
        token = params.groupValues[2],
        cookies = page.cookies,
        hostUrl = hostBase,
        createdAtMs = System.currentTimeMillis()
    )
    cachedBingSession = fresh
    fresh
}

private fun translateMicrosoftSingle(text: String, encodedTarget: String): String {
    var lastError: Exception? = null
    for (attempt in 0..1) {
        try {
            val session = getBingSession(forceRefresh = attempt > 0)
            val response = httpText(
                url = "${session.hostUrl}/ttranslatev3?isVertical=1&&IG=${encode(session.ig)}&IID=translator.5028",
                method = "POST",
                body = "fromLang=auto-detect&to=$encodedTarget&text=${encode(text)}&token=${encode(session.token)}&key=${encode(session.key)}",
                headers = mapOf(
                    "User-Agent" to MOBILE_USER_AGENT,
                    "Content-Type" to "application/x-www-form-urlencoded; charset=utf-8",
                    "Referer" to "${session.hostUrl}/translator",
                    "Cookie" to session.cookies
                )
            )
            val array = JSONArray(response.body)
            return array.getJSONObject(0).getJSONArray("translations").getJSONObject(0).getString("text")
        } catch (e: Exception) {
            lastError = e
            cachedBingSession = null
        }
    }
    throw (lastError ?: IllegalStateException("Microsoft Dịch thất bại."))
}

private fun translateMicrosoftFree(texts: List<String>, target: String): List<String> {
    if (texts.isEmpty()) return emptyList()
    val to = encode(microsoftLanguage(target))
    if (texts.size > 1 && texts.none { '\n' in it } && texts.sumOf { it.length + 1 } <= 950) {
        val joined = runCatching { translateMicrosoftSingle(texts.joinToString("\n"), to) }.getOrNull()
        val lines = joined?.split('\n')
        if (lines != null && lines.size == texts.size) return lines
    }
    return texts.map { translateMicrosoftSingle(it, to) }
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

private fun translateBaiduSingle(text: String, to: String): String {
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
            return parseBaiduSse(sse.body)
        } catch (e: Exception) {
            lastError = e
            cachedBaiduSession = null
        }
    }
    throw (lastError ?: IllegalStateException("Baidu Dịch thất bại."))
}

private fun translateBaiduFree(texts: List<String>, target: String): List<String> {
    if (texts.isEmpty()) return emptyList()
    val to = baiduLanguage(target)
    if (texts.size > 1 && texts.none { '\n' in it } && texts.sumOf { it.length + 1 } <= 1400) {
        val joined = runCatching { translateBaiduSingle(texts.joinToString("\n"), to) }.getOrNull()
        val lines = joined?.split('\n')
        if (lines != null && lines.size == texts.size) return lines
    }
    return texts.map { translateBaiduSingle(it, to) }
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
    val endpoint = buildOpenAiEndpoint(validateOpenAiBaseUrl(baseUrl), "models")
    val response = httpJson(
        endpoint,
        null,
        mapOf("Authorization" to "Bearer ${apiKey.trim()}")
    )
    val data = response.getJSONArray("data")
    (0 until data.length()).mapNotNull { data.optJSONObject(it)?.optString("id")?.takeIf(String::isNotBlank) }.sorted()
}

private data class HttpTextResponse(val body: String, val cookies: String, val finalUrl: String)

private fun openHttpsConnectionFollowingRedirects(
    startUrl: String,
    method: String,
    bodyBytes: ByteArray?,
    headers: Map<String, String>
): Pair<HttpURLConnection, String> {
    var currentUrl = startUrl
    var currentMethod = method
    var currentBody = bodyBytes
    for (hop in 0..3) {
        val target = URL(currentUrl)
        require(target.protocol == "https") { "Dịch qua mạng chỉ được dùng HTTPS." }
        val connection = target.openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 20_000
        connection.readTimeout = 45_000
        connection.requestMethod = currentMethod
        headers.forEach { (k, v) -> if (v.isNotEmpty()) connection.setRequestProperty(k, v) }
        if (currentBody != null && currentMethod != "GET" && currentMethod != "HEAD") {
            connection.doOutput = true
            connection.outputStream.use { it.write(currentBody) }
        }
        val status = connection.responseCode
        if (status in listOf(301, 302, 303, 307, 308)) {
            val location = connection.getHeaderField("Location")?.trim().orEmpty()
            connection.disconnect()
            if (location.isEmpty()) error("Chuyển hướng HTTP $status không hợp lệ.")
            val nextUrl = URL(target, location)
            require(nextUrl.protocol == "https") { "Chuyển hướng phải giữ HTTPS." }
            currentUrl = nextUrl.toString()
            if (status == 303) {
                currentMethod = "GET"
                currentBody = null
            }
            continue
        }
        return connection to currentUrl
    }
    error("Quá nhiều chuyển hướng HTTP.")
}

private fun httpText(
    url: String,
    method: String,
    body: String? = null,
    headers: Map<String, String> = emptyMap()
): HttpTextResponse {
    val bodyBytes = body?.toByteArray(Charsets.UTF_8)
    val (connection, finalUrl) = openHttpsConnectionFollowingRedirects(url, method, bodyBytes, headers)
    try {
        val status = connection.responseCode
        val text = readBoundedResponse(connection, status)
        if (status !in 200..299) {
            error(formatHttpTranslationError(status, text))
        }
        val cookies = connection.headerFields.entries
            .firstOrNull { it.key.equals("Set-Cookie", ignoreCase = true) }
            ?.value
            .orEmpty()
            .mapNotNull { it.substringBefore(';').trim().takeIf(String::isNotEmpty) }
            .joinToString("; ")
        return HttpTextResponse(text, cookies, finalUrl)
    } finally {
        connection.disconnect()
    }
}

private fun httpJson(url: String, body: Any?, headers: Map<String, String> = emptyMap()): JSONObject =
    httpJsonResponse(url, body, headers) as? JSONObject ?: error("Phản hồi API JSON không hợp lệ.")

private fun httpJsonResponse(url: String, body: Any?, headers: Map<String, String> = emptyMap()): Any {
    val requestHeaders = LinkedHashMap<String, String>().apply {
        put("Accept", "application/json")
        putAll(headers)
        if (body != null) put("Content-Type", "application/json; charset=utf-8")
    }
    val bytes = when (body) {
        null -> null
        is JSONObject -> body.toString().toByteArray(Charsets.UTF_8)
        is JSONArray -> body.toString().toByteArray(Charsets.UTF_8)
        else -> error("Invalid JSON request body")
    }
    val (connection, _) = openHttpsConnectionFollowingRedirects(
        startUrl = url,
        method = if (body == null) "GET" else "POST",
        bodyBytes = bytes,
        headers = requestHeaders
    )
    try {
        val status = connection.responseCode
        val response = readBoundedResponse(connection, status)
        if (status !in 200..299) {
            val apiError = runCatching {
                JSONObject(response).optJSONObject("error")?.optString("message")
            }.getOrNull()?.takeIf { it.isNotBlank() }
            if (apiError != null) error("Dịch thất bại (HTTP $status): $apiError")
            error(formatHttpTranslationError(status, response))
        }
        return if (response.trimStart().startsWith("[")) JSONArray(response) else JSONObject(response)
    } finally {
        connection.disconnect()
    }
}

private fun formatHttpTranslationError(status: Int, body: String): String {
    if (status == 429) {
        return "Dịch vụ tạm giới hạn tốc độ (HTTP 429). Hãy thử lại sau vài giây hoặc chuyển sang Microsoft / OpenAI."
    }
    val trimmed = body.trim()
    if (trimmed.startsWith("<")) return "Dịch thất bại (HTTP $status)."
    val snippet = trimmed.take(180)
    return if (snippet.isNotEmpty()) "Dịch thất bại (HTTP $status): $snippet" else "Dịch thất bại (HTTP $status)."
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

private fun validateOpenAiBaseUrl(value: String): String {
    val base = value.trim().trimEnd('/')
    require(base.isNotBlank() && !base.contains('@')) { "Base URL không hợp lệ." }
    val parsed = URL(base)
    require(parsed.protocol == "https" && parsed.userInfo == null && parsed.query == null && parsed.ref == null) {
        "Base URL phải dùng HTTPS và không được chứa thông tin xác thực, query hoặc fragment."
    }
    return base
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
