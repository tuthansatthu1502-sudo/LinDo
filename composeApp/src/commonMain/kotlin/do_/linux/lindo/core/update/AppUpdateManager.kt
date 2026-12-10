package do_.linux.lindo.core.update

import do_.linux.lindo.core.copy.platformCopy

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import do_.linux.lindo.core.diagnostics.DiagnosticCategory
import do_.linux.lindo.core.diagnostics.LinDoDiagnosticLogger
import do_.linux.lindo.core.runUiSafeStateWrite
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class MobileUpdateInfo(
    val hasUpdate: Boolean,
    val currentVersionName: String,
    val currentVersionCode: Int,
    val latestVersionName: String,
    val latestVersionCode: Int,
    val apkUrl: String,
    val sha256: String,
    val sizeBytes: Long,
    val notes: List<String>,
    val updatedAt: String
)

data class UpdateDownloadProgress(
    val stage: String,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val percent: Int,
    val message: String
)

/**
 * 纯 GitHub Releases 跨端检查更新与包体下载校验引擎 (`https://api.github.com/repos/lucaslus/LinDo/releases/latest`)：
 * 1. 全链路纯 HTTPS 直连 GitHub 官方接口与 Release Assets，绝不触碰社区会话；
 * 2. 当仓库尚未发布 Release (`HTTP 404`) 时平滑视为当前已是最新版本，零报错；
 * 3. 原生兼容两种发布形态：直接上传 `.apk` 到 GitHub Release（自动提取 `digest` SHA-256 与 Markdown 日志）或附带 `latest.json`；
 * 4. 支持已下载包秒级复用、SHA-256 完整性校验与调起系统 `FileProvider` PackageInstaller 覆盖升级。
 */
object AppUpdateManager {
    const val GITHUB_LATEST_RELEASE_API: String =
        "https://api.github.com/repos/lucaslus/LinDo/releases/latest"
    const val DOWNLOAD_PAGE_URL: String =
        "https://github.com/lucaslus/LinDo/releases"

    private val json = Json { ignoreUnknownKeys = true }
    private val buildNumberRegex = Regex("""build[-_.]?(\d+)""", RegexOption.IGNORE_CASE)
    private val semverInNameRegex =
        Regex("""v?(\d+\.\d+\.\d+(?:-(?!build\d)[0-9A-Za-z]+(?:\.[0-9A-Za-z]+)*)?)""", RegexOption.IGNORE_CASE)

    var latestInfo by mutableStateOf<MobileUpdateInfo?>(null)
        private set

    var checking by mutableStateOf(false)
        private set

    var downloading by mutableStateOf(false)
        private set

    var progress by mutableStateOf<UpdateDownloadProgress?>(null)
        private set

    var errorMessage by mutableStateOf<String?>(null)
        private set

    var dialogVisible by mutableStateOf(false)
        private set

    internal var lastPromptedRelease by mutableStateOf("")
    internal var persistPromptedRelease: (String) -> Unit = {}

    var cachedApkReady by mutableStateOf(false)
        private set

    private data class CompletedCheck(val result: Result<MobileUpdateInfo>, val finishedAt: Long)
    private val checkMutex = Mutex()
    @Volatile private var completedCheck: CompletedCheck? = null

    @Volatile
    var cacheDirProvider: (() -> File)? = null

    @Volatile
    var apkInstaller: ((File, String) -> Result<Unit>)? = null

    private val sha256Hex = Regex("[0-9A-Fa-f]{64}")

    private fun expectedApkFileName(info: MobileUpdateInfo): String =
        "Lindo-v${info.latestVersionName}-build${info.latestVersionCode}.apk"

    /**
     * 启动时与检查更新后自动回收已过期的本地安装包缓存：
     * - 若当前已是最新版本（或缓存中的 build <= 当前已安装 build），立即删除回收存储空间；
     * - 若远端发布了更高版本（如 1.1.1 取代 1.1.0），立即淘汰旧的 1.1.0.apk，绝不锁定旧包。
     */
    fun cleanupObsoleteCache(keepLatest: MobileUpdateInfo? = latestInfo) {
        runCatching {
            val baseDir = cacheDirProvider?.invoke() ?: return
            if (!baseDir.exists()) {
                runUiSafeStateWrite { cachedApkReady = false }
                return
            }
            val keepFileName = keepLatest
                ?.takeIf { it.hasUpdate && it.latestVersionCode > LinDoDiagnosticLogger.APP_BUILD }
                ?.let(::expectedApkFileName)

            var ready = false
            baseDir.listFiles()?.forEach { f ->
                if (!f.name.endsWith(".apk") && !f.name.endsWith(".part")) return@forEach
                if (keepFileName != null && f.name == keepFileName && f.length() > 100_000L) {
                    val expectedSha = keepLatest.sha256.trim()
                    val valid = cachedFileMatches(f, expectedSha)
                    if (valid) {
                        ready = true
                    } else {
                        runCatching { f.delete() }
                    }
                } else {
                    runCatching { f.delete() }
                }
            }
            runUiSafeStateWrite { cachedApkReady = ready }
        }
    }

    const val CHECK_INTERVAL_MS = 30L * 60_000L

    internal fun timeUntilNextCheck(): Long {
        val last = completedCheck ?: return 0
        val interval = if (last.result.isSuccess) CHECK_INTERVAL_MS else 5 * 60_000L
        return (last.finishedAt + interval - System.currentTimeMillis()).coerceIn(0L, interval)
    }

    suspend fun refreshIfStale() {
        if (apkInstaller == null || downloading || dialogVisible || timeUntilNextCheck() > 0) return
        checkForUpdates()
    }

    private val MobileUpdateInfo.releaseKey get() = "${latestVersionName}:${latestVersionCode}"

    val hasPendingNotice: Boolean
        get() = latestInfo?.let { it.hasUpdate && it.releaseKey != lastPromptedRelease } == true

    fun acknowledgeNotice(info: MobileUpdateInfo) {
        if (info.releaseKey == lastPromptedRelease || info != latestInfo) return
        lastPromptedRelease = info.releaseKey
        persistPromptedRelease(info.releaseKey)
    }

    fun openDialog() {
        val info = latestInfo?.takeIf { it.hasUpdate } ?: return
        acknowledgeNotice(info)
        runUiSafeStateWrite {
            errorMessage = null
            dialogVisible = true
        }
    }

    fun dismissDialog() {
        if (downloading) return
        runUiSafeStateWrite {
            dialogVisible = false
            errorMessage = null
        }
    }

    suspend fun checkForUpdates(
        openDialogWhenAvailable: Boolean = false,
        apiEndpointOverride: String? = null
    ): Result<MobileUpdateInfo> {
        val previous = completedCheck
        val result = checkMutex.withLock {
            val newest = completedCheck
            if (newest != null && newest !== previous) return@withLock newest.result
            fetchUpdate(apiEndpointOverride).also {
                completedCheck = CompletedCheck(it, System.currentTimeMillis())
            }
        }
        if (openDialogWhenAvailable) openDialog()
        return result
    }

    private suspend fun fetchUpdate(apiEndpointOverride: String?): Result<MobileUpdateInfo> {
        runUiSafeStateWrite { checking = true }
        return try {
            val info = withContext(Dispatchers.IO) {
                val baseEndpoint = apiEndpointOverride ?: GITHUB_LATEST_RELEASE_API
                val sep = if (baseEndpoint.contains('?')) '&' else '?'
                val targetEndpoint = "$baseEndpoint${sep}_t=${System.currentTimeMillis()}"
                val conn = (URI.create(targetEndpoint).toURL().openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = true
                    connectTimeout = 10000
                    readTimeout = 12000
                    useCaches = false
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("Cache-Control", "no-cache")
                    setRequestProperty("User-Agent", "Lindo-Android/${LinDoDiagnosticLogger.APP_VERSION_NAME}")
                }
                try {
                    val status = conn.responseCode
                    // HTTP 404 on `/releases/latest` means GitHub has no published Release yet -> cleanly report up-to-date!
                    if (status == 404) {
                        return@withContext MobileUpdateInfo(
                            hasUpdate = false,
                            currentVersionName = LinDoDiagnosticLogger.APP_VERSION_NAME,
                            currentVersionCode = LinDoDiagnosticLogger.APP_BUILD,
                            latestVersionName = LinDoDiagnosticLogger.APP_VERSION_NAME,
                            latestVersionCode = LinDoDiagnosticLogger.APP_BUILD,
                            apkUrl = "",
                            sha256 = "",
                            sizeBytes = 0L,
                            notes = emptyList(),
                            updatedAt = ""
                        )
                    }
                    if (status !in 200..299) {
                        throw IllegalStateException("GitHub Release 接口响应异常 (HTTP $status)")
                    }
                    val releaseRaw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val releaseObj = json.parseToJsonElement(releaseRaw).jsonObject

                    // Optional `latest.json` asset inside GitHub Release assets
                    val assetsArr = releaseObj["assets"]?.jsonArray
                        ?.mapNotNull { it as? JsonObject }
                        .orEmpty()

                    val manifestUrl = assetsArr
                        .firstOrNull {
                            it["name"]?.jsonPrimitive?.content.equals("latest.json", ignoreCase = true)
                        }
                        ?.get("browser_download_url")?.jsonPrimitive?.content
                        ?.takeIf { it.isNotBlank() }

                    val manifestRaw = manifestUrl?.let { fetchOptionalText(it) }
                    var parsed = parseGithubRelease(releaseRaw, manifestRaw)
                    if (parsed.apkUrl.isNotBlank() && parsed.sha256.isBlank()) {
                        val sumsUrl = assetsArr
                            .firstOrNull {
                                it["name"]?.jsonPrimitive?.content.equals("SHA256SUMS.txt", ignoreCase = true)
                            }
                            ?.get("browser_download_url")?.jsonPrimitive?.content
                            ?.takeIf { it.isNotBlank() }
                        val sumsRaw = sumsUrl?.let { fetchOptionalText(it) }
                        if (!sumsRaw.isNullOrBlank()) {
                            parsed = parseGithubRelease(releaseRaw, manifestRaw, sumsRaw)
                        }
                    }
                    parsed
                } finally {
                    conn.disconnect()
                }
            }
            withContext(Dispatchers.IO) {
                cleanupObsoleteCache(keepLatest = info)
            }
            runUiSafeStateWrite {
                latestInfo = info
                if (!info.hasUpdate) dialogVisible = false
            }
            Result.success(info)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (t: Throwable) {
            LinDoDiagnosticLogger.warn(
                category = DiagnosticCategory.SYSTEM,
                tag = "AppUpdate",
                message = "GitHub Release 检查更新未成功: ${t.message ?: t::class.simpleName}"
            )
            Result.failure(t)
        } finally {
            runUiSafeStateWrite {
                checking = false
            }
        }
    }

    private fun fetchOptionalText(url: String): String? = runCatching {
        val c = (URI.create(url).toURL().openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = 8000
            readTimeout = 10000
            setRequestProperty("User-Agent", "Lindo-Android/${LinDoDiagnosticLogger.APP_VERSION_NAME}")
        }
        try {
            if (c.responseCode in 200..299) {
                c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else null
        } finally {
            c.disconnect()
        }
    }.getOrNull()

    suspend fun downloadAndInstall(
        info: MobileUpdateInfo,
        onFallbackOpenBrowser: (String) -> Unit
    ) {
        if (downloading) return
        val installer = apkInstaller
        if (installer == null) {
            onFallbackOpenBrowser(info.apkUrl.ifBlank { DOWNLOAD_PAGE_URL })
            return
        }
        if (info.apkUrl.isBlank()) {
            runUiSafeStateWrite { errorMessage = "未找到可用的安装包地址" }
            return
        }

        runUiSafeStateWrite {
            downloading = true
            errorMessage = null
            progress = UpdateDownloadProgress(
                stage = "downloading",
                downloadedBytes = 0L,
                totalBytes = info.sizeBytes,
                percent = 1,
                message = platformCopy("正在连接 GitHub Release 下载节点...", "Đang kết nối tới máy chủ tải GitHub Release…")
            )
        }

        try {
            val verifiedApk = downloadAndVerifyApkToCache(info)
            val installRes = withContext(Dispatchers.IO) {
                installer(verifiedApk, info.sha256.trim())
            }
            installRes.onFailure { err ->
                runUiSafeStateWrite {
                    errorMessage = err.message ?: "无法调起系统安装器，请点击左下角前往 GitHub 下载"
                }
            }
            if (installRes.isSuccess) {
                runUiSafeStateWrite {
                    downloading = false
                    dialogVisible = false
                }
                return
            }
        } catch (t: Throwable) {
            runUiSafeStateWrite {
                errorMessage = t.message ?: "下载更新失败，请稍后重试或前往 GitHub 下载"
            }
        } finally {
            runUiSafeStateWrite {
                downloading = false
            }
        }
    }

    internal suspend fun downloadAndVerifyApkToCache(info: MobileUpdateInfo): File =
        withContext(Dispatchers.IO) {
            val expectedSha = info.sha256.trim()
            if (!sha256Hex.matches(expectedSha)) {
                runUiSafeStateWrite { cachedApkReady = false }
                error("更新包缺少有效的 SHA-256 校验值，请重新检查更新")
            }
            val baseDir = cacheDirProvider?.invoke()
                ?: File(System.getProperty("java.io.tmpdir"), "lindo_updates")
            if (!baseDir.exists()) baseDir.mkdirs()

            val fileName = expectedApkFileName(info)
            val targetFile = File(baseDir, fileName)

            baseDir.listFiles()?.forEach { f ->
                if (f.name != fileName && (f.name.endsWith(".apk") || f.name.endsWith(".part"))) {
                    runCatching { f.delete() }
                }
            }

            if (targetFile.exists() && targetFile.length() > 100_000L) {
                val cachedValid = cachedFileMatches(targetFile, expectedSha)
                if (cachedValid) {
                    runUiSafeStateWrite {
                        cachedApkReady = true
                        progress = UpdateDownloadProgress(
                            stage = "installing",
                            downloadedBytes = targetFile.length(),
                            totalBytes = targetFile.length(),
                            percent = 100,
                            message = platformCopy("安装包已就绪，正在打开系统安装器...", "Bộ cài đã sẵn sàng. Đang mở trình cài đặt…")
                        )
                    }
                    return@withContext targetFile
                } else {
                    runCatching { targetFile.delete() }
                    runUiSafeStateWrite { cachedApkReady = false }
                }
            }

            val partFile = File(baseDir, "$fileName.part")
            runCatching { partFile.delete() }

            val conn = (URI.create(info.apkUrl).toURL().openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = 15000
                readTimeout = 45000
                useCaches = false
                setRequestProperty("User-Agent", "Lindo-Android/${LinDoDiagnosticLogger.APP_VERSION_NAME}")
            }

            val digest = MessageDigest.getInstance("SHA-256")
            try {
                val status = conn.responseCode
                if (status !in 200..299) {
                    throw IllegalStateException("下载安装包失败 (HTTP $status)")
                }
                val total = conn.contentLengthLong.takeIf { it > 0L } ?: info.sizeBytes
                var downloaded = 0L
                var lastEmitMs = 0L
                val buf = ByteArray(32 * 1024)

                conn.inputStream.use { input ->
                    FileOutputStream(partFile).use { output ->
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            digest.update(buf, 0, n)
                            downloaded += n
                            val now = System.currentTimeMillis()
                            if (now - lastEmitMs >= 90L) {
                                lastEmitMs = now
                                val pct = if (total > 0L) {
                                    ((downloaded.toDouble() / total.toDouble()) * 95.0).toInt().coerceIn(1, 95)
                                } else {
                                    45
                                }
                                runUiSafeStateWrite {
                                    progress = UpdateDownloadProgress(
                                        stage = "downloading",
                                        downloadedBytes = downloaded,
                                        totalBytes = total,
                                        percent = pct,
                                        message = platformCopy("正在从 GitHub 下载新版本安装包...", "Đang tải bộ cài mới từ GitHub…")
                                    )
                                }
                            }
                        }
                        output.fd.sync()
                    }
                }

                runUiSafeStateWrite {
                    progress = UpdateDownloadProgress(
                        stage = "verifying",
                        downloadedBytes = downloaded,
                        totalBytes = total,
                        percent = 97,
                        message = platformCopy("正在校验安装包 SHA-256...", "Đang kiểm tra SHA-256 của bộ cài…")
                    )
                }

                val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                    runCatching { partFile.delete() }
                    throw IllegalStateException("安装包完整性校验不一致，请重试")
                }

                if (targetFile.exists()) targetFile.delete()
                if (!partFile.renameTo(targetFile)) {
                    partFile.copyTo(targetFile, overwrite = true)
                    partFile.delete()
                }

                runUiSafeStateWrite {
                    cachedApkReady = true
                    progress = UpdateDownloadProgress(
                        stage = "installing",
                        downloadedBytes = targetFile.length(),
                        totalBytes = targetFile.length(),
                        percent = 100,
                        message = platformCopy("校验通过，正在调起系统安装程序...", "Kiểm tra thành công. Đang mở trình cài đặt…")
                    )
                }
                targetFile
            } finally {
                conn.disconnect()
            }
        }

    internal fun parseGithubRelease(
        releaseRawJson: String,
        manifestRawJson: String? = null,
        sha256SumsRaw: String? = null,
        currentVersionName: String = LinDoDiagnosticLogger.APP_VERSION_NAME,
        currentVersionCode: Int = LinDoDiagnosticLogger.APP_BUILD
    ): MobileUpdateInfo {
        val root = json.parseToJsonElement(releaseRawJson).jsonObject
        val tagName = root["tag_name"]?.jsonPrimitive?.content.orEmpty().trim()
        val isPrerelease = root["prerelease"]?.jsonPrimitive?.content?.toBooleanStrictOrNull() == true ||
            root["draft"]?.jsonPrimitive?.content?.toBooleanStrictOrNull() == true
        val publishedAt = root["published_at"]?.jsonPrimitive?.content.orEmpty().take(10)
        val bodyMd = root["body"]?.jsonPrimitive?.content.orEmpty()

        val apkAsset = root["assets"]?.jsonArray
            ?.mapNotNull { it as? JsonObject }
            ?.firstOrNull {
                it["name"]?.jsonPrimitive?.content?.endsWith(".apk", ignoreCase = true) == true
            }

        val apkName = apkAsset?.get("name")?.jsonPrimitive?.content.orEmpty()
        var apkUrl = apkAsset?.get("browser_download_url")?.jsonPrimitive?.content.orEmpty()
        var sizeBytes = apkAsset?.get("size")?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
        var sha256 = apkAsset?.get("digest")?.jsonPrimitive?.content.orEmpty()
            .removePrefix("sha256:").trim().takeIf(sha256Hex::matches).orEmpty()

        val buildInAssetName = buildNumberRegex.find(apkName)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val versionInAssetName = semverInNameRegex.find(apkName)?.groupValues?.getOrNull(1)
        val cleanTagVersion = tagName.trimStart('v', 'V')

        var latestVersionName = versionInAssetName
            ?: cleanTagVersion.ifBlank { currentVersionName }
        var latestVersionCode = buildInAssetName ?: currentVersionCode
        var updatedAt = publishedAt
        var notes = extractNotesFromMarkdown(bodyMd)

        // If an optional `latest.json` asset is attached to the GitHub Release, merge its exact fields
        if (!manifestRawJson.isNullOrBlank()) {
            runCatching {
                val mRoot = json.parseToJsonElement(manifestRawJson).jsonObject
                mRoot["updatedAt"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }?.let {
                    updatedAt = it
                }
                val androidObj = mRoot["android"]?.jsonObject
                if (androidObj != null) {
                    androidObj["versionName"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }?.let {
                        latestVersionName = it
                    }
                    androidObj["versionCode"]?.jsonPrimitive?.content?.toIntOrNull()?.let {
                        latestVersionCode = it
                    }
                    if (apkUrl.isBlank()) {
                        androidObj["apkUrl"]?.jsonPrimitive?.content
                            ?.takeIf { it.startsWith("https://github.com/") }
                            ?.let { apkUrl = it }
                    }
                    androidObj["sha256"]?.jsonPrimitive?.content?.trim()?.takeIf(sha256Hex::matches)?.let {
                        sha256 = it.trim()
                    }
                    androidObj["sizeBytes"]?.jsonPrimitive?.content?.toLongOrNull()?.takeIf { it > 0L }?.let {
                        sizeBytes = it
                    }
                    val mNotes = androidObj["notes"]?.jsonArray
                        ?.mapNotNull { it.jsonPrimitive.content.trim().takeIf(String::isNotEmpty) }
                        .orEmpty()
                    if (mNotes.isNotEmpty()) notes = mNotes
                }
            }
        }

        if (sha256.isBlank() && apkName.isNotBlank() && !sha256SumsRaw.isNullOrBlank()) {
            sha256 = extractSha256FromSums(sha256SumsRaw, apkName)
        }

        val isNewerByCode = latestVersionCode > currentVersionCode
        val isNewerBySemver = buildInAssetName == null && manifestRawJson.isNullOrBlank() &&
            compareSemver(latestVersionName, currentVersionName) > 0

        if (isNewerBySemver && latestVersionCode <= currentVersionCode) {
            latestVersionCode = currentVersionCode + 1
        }

        val hasUpdate = !isPrerelease && apkUrl.isNotBlank() && (isNewerByCode || isNewerBySemver)

        return MobileUpdateInfo(
            hasUpdate = hasUpdate,
            currentVersionName = currentVersionName,
            currentVersionCode = currentVersionCode,
            latestVersionName = latestVersionName,
            latestVersionCode = latestVersionCode,
            apkUrl = apkUrl,
            sha256 = sha256,
            sizeBytes = sizeBytes,
            notes = notes,
            updatedAt = updatedAt
        )
    }

    internal fun extractSha256FromSums(sumsRaw: String, assetFileName: String): String {
        val target = assetFileName.trim().substringAfterLast('/')
        if (target.isEmpty()) return ""
        for (rawLine in sumsRaw.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val wsIdx = line.indexOfFirst { it.isWhitespace() }
            if (wsIdx != 64) continue
            val hash = line.substring(0, 64)
            if (!hash.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) continue
            val fileToken = line.substring(wsIdx)
                .trim()
                .removePrefix("*")
                .removePrefix("./")
                .substringAfterLast('/')
            if (fileToken.equals(target, ignoreCase = true)) {
                return hash.lowercase()
            }
        }
        return ""
    }

    private val markdownLinkRegex = Regex("""\[([^\]]+)]\((https?://[^)\s]+)\)""")
    private val prAuthorSuffixRegex = Regex("""\s+by\s+@\S+\s+in\s+https?://\S+""", RegexOption.IGNORE_CASE)
    private val bareUrlRegex = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
    private val numberedBulletRegex = Regex("""^\d+\.\s+""")

    internal fun extractNotesFromMarkdown(body: String): List<String> =
        body.lineSequence()
            .map { it.trim() }
            .takeWhile { line ->
                !line.contains("Download based on your OS", ignoreCase = true) &&
                    !line.contains("按系统选择下载")
            }
            .filter { line ->
                line.isNotEmpty() &&
                    !line.startsWith("#") &&
                    !line.startsWith("|") &&
                    !line.startsWith("<") &&
                    !line.startsWith("![") &&
                    !line.startsWith("[![") &&
                    !line.startsWith("```") &&
                    !line.startsWith("---") &&
                    !line.startsWith("***") &&
                    !line.contains("Full Changelog", ignoreCase = true) &&
                    !line.contains("完整变更记录") &&
                    !line.contains("What's Changed", ignoreCase = true) &&
                    !line.contains("New Contributors", ignoreCase = true) &&
                    !line.contains("made their first contribution", ignoreCase = true)
            }
            .mapNotNull { raw ->
                val cleaned = raw
                    .removePrefix("- ")
                    .removePrefix("* ")
                    .removePrefix("• ")
                    .replace(numberedBulletRegex, "")
                    .replace(markdownLinkRegex, "$1")
                    .replace(prAuthorSuffixRegex, "")
                    .replace(bareUrlRegex, "")
                    .replace("**", "")
                    .replace("__", "")
                    .replace("`", "")
                    .trim()
                    .trimEnd(':', '：', '-', '·')
                    .trim()
                cleaned.takeIf {
                    it.isNotEmpty() && !it.startsWith("chore(release)", ignoreCase = true)
                }
            }
            .distinct()
            .take(6)
            .toList()

    internal fun compareSemver(a: String, b: String): Int {
        fun parse(s: String): Pair<List<Int>, List<String>?> {
            val trimmed = s.trim().trimStart('v', 'V')
            val withoutBuild = trimmed.substringBefore('+')
            val dashIdx = withoutBuild.indexOf('-')
            val coreStr = if (dashIdx >= 0) withoutBuild.substring(0, dashIdx) else withoutBuild
            val preStr = if (dashIdx >= 0) withoutBuild.substring(dashIdx + 1) else ""
            val core = coreStr.split('.').map { token ->
                token.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
            }
            val pre = preStr.takeIf { it.isNotEmpty() }?.split('.')
            return core to pre
        }
        val (pa, preA) = parse(a)
        val (pb, preB) = parse(b)
        for (i in 0..2) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        if (preA == null && preB == null) return 0
        if (preA == null) return 1
        if (preB == null) return -1
        val count = minOf(preA.size, preB.size)
        for (i in 0 until count) {
            val ia = preA[i]
            val ib = preB[i]
            val na = ia.toLongOrNull()
            val nb = ib.toLongOrNull()
            val cmp = when {
                na != null && nb != null -> na.compareTo(nb)
                na != null -> -1
                nb != null -> 1
                else -> ia.compareTo(ib)
            }
            if (cmp != 0) return cmp
        }
        return preA.size.compareTo(preB.size)
    }

    internal fun cachedFileMatches(file: File, expected: String): Boolean =
        sha256Hex.matches(expected) && file.isFile && computeSha256(file).equals(expected, ignoreCase = true)

    private fun computeSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(32 * 1024)
        FileInputStream(file).use { fis ->
            while (true) {
                val n = fis.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
