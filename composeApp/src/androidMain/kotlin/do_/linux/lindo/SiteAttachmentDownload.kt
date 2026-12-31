package do_.linux.lindo
import do_.linux.lindo.core.copy.platformCopy

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.webkit.DownloadListener
import android.webkit.URLUtil
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

internal data class SiteAttachment(val url: HttpUrl, val name: String, val mime: String) {
    companion object {
        fun from(rawUrl: String, disposition: String?, mime: String?): SiteAttachment? {
            val url = rawUrl.toHttpUrlOrNull()?.takeIf { it.isHttps && it.username.isEmpty() && it.password.isEmpty() } ?: return null
            val specificMime = mime?.takeUnless { it.equals("application/octet-stream", ignoreCase = true) }
            val filename = URLUtil.guessFileName(rawUrl, disposition, specificMime)
                .substringAfterLast('/').substringAfterLast('\\')
                .filterNot { it.isISOControl() }.trim().trimStart('.').ifEmpty { "download" }
            return SiteAttachment(url, filename, mime.orEmpty())
        }
    }
}

// Resolve first-party login cookies separately for each redirect. Storage hosts receive the signed URL alone.
internal fun attachmentSession(url: HttpUrl, readCookies: (String) -> String?): String {
    if (!url.isHttps || url.host != "linux.do" || url.port != 443) return ""
    return readCookies(url.toString()).orEmpty().split(';').map(String::trim)
        .filter { it.startsWith("_t=") || it.startsWith("_forum_session=") }.joinToString("; ")
}

internal fun attachmentClient(readCookies: (String) -> String?): OkHttpClient =
    do_.linux.lindo.core.network.LinuxDoRepository.applyLinDoEchAndDoh(OkHttpClient.Builder())
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .addNetworkInterceptor { chain ->
            val request = chain.request()
            val session = attachmentSession(request.url, readCookies)
            val builder = request.newBuilder().removeHeader("Cookie")
            if (session.isNotEmpty()) builder.header("Cookie", session)
            val isLinuxDoHost = request.url.isHttps &&
                (request.url.host.equals("linux.do", ignoreCase = true) ||
                    request.url.host.endsWith(".linux.do", ignoreCase = true))
            val isLdStaticHost = request.url.isHttps &&
                (request.url.host.equals("ldstatic.com", ignoreCase = true) ||
                    request.url.host.endsWith(".ldstatic.com", ignoreCase = true))
            if (isLinuxDoHost || isLdStaticHost) {
                builder.header("Referer", "https://linux.do/")
                builder.header("Sec-Fetch-Dest", "document")
                builder.header("Sec-Fetch-Mode", "navigate")
                builder.header("Sec-Fetch-Site", if (isLinuxDoHost) "same-origin" else "cross-site")
                do_.linux.lindo.core.session.UserApiKeyAuthManager.customUserAgent
                    ?.takeIf { it.isNotBlank() }
                    ?.let { ua ->
                        builder.header("User-Agent", ua)
                        do_.linux.lindo.core.network.ClientHints.fromUserAgent(
                            ua,
                            productBrandOverride = do_.linux.lindo.core.session.UserApiKeyAuthManager.androidWebViewClientHintsBrand
                        ).forEach { (chKey, chVal) ->
                            builder.header(chKey, chVal)
                        }
                    }
            }
            chain.proceed(builder.build())
        }.build()

internal fun SiteAttachment.fetchTo(file: File, client: OkHttpClient) {
    client.newCall(Request.Builder().url(url).build()).execute().use { response ->
        if (!response.isSuccessful) throw IOException(platformCopy("站点返回 HTTP ${response.code}", "Trang web trả về HTTP ${response.code}"))
        val body = response.body ?: throw IOException(platformCopy("站点没有返回文件", "Trang web không trả lại tập tin nào"))
        val type = body.contentType()?.let { "${it.type}/${it.subtype}" }
        if (type in setOf("text/html", "application/xhtml+xml") &&
            !response.header("Content-Disposition").orEmpty().substringBefore(';').trim().equals("attachment", true)) {
            throw IOException(platformCopy("站点返回了网页，请在浏览器中确认下载权限", "Trang web đã trả lại trang web, vui lòng xác nhận quyền tải xuống trên trình duyệt"))
        }
        val source = body.source()
        val archive = name.endsWith(".zip", true) || mime.equals("application/zip", true)
        if (archive) {
            val signature = if (source.request(4)) source.peek().readInt() else 0
            if (signature !in setOf(0x504b0304, 0x504b0506, 0x504b0708)) throw IOException(platformCopy("站点没有返回 ZIP 归档", "Trang web không trả về kho lưu trữ ZIP"))
        }
        file.outputStream().use { source.inputStream().copyTo(it) }
        if (archive) ZipFile(file).use { /* A truncated ZIP can still have a valid header. */ }
    }
}

private fun copyAttachmentToDocument(context: Context, staging: File, dest: Uri) {
    val resolver = context.contentResolver
    val wasEmpty = runCatching {
        resolver.query(dest, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
            it.moveToFirst() && !it.isNull(0) && it.getLong(0) == 0L
        }
    }.getOrNull() == true
    try {
        val output = resolver.openOutputStream(dest, "wt") ?: throw IOException(platformCopy("无法写入所选位置", "Không thể ghi vào vị trí đã chọn"))
        output.use { out -> staging.inputStream().use { it.copyTo(out) } }
    } catch (e: Exception) {
        if (wasEmpty && DocumentsContract.isDocumentUri(context, dest)) {
            runCatching { DocumentsContract.deleteDocument(resolver, dest) }
        }
        throw e
    }
}

@Composable
internal fun SiteAttachmentDownloadControl(client: () -> OkHttpClient, onSaved: () -> Unit): DownloadListener {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val onComplete by rememberUpdatedState(onSaved)
    var item by remember { mutableStateOf<SiteAttachment?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val results = remember { Channel<Uri?>(Channel.CONFLATED) }
    val contract = remember(item?.mime) {
        ActivityResultContracts.CreateDocument(item?.mime?.takeIf { '/' in it } ?: "application/octet-stream")
    }
    val picker = rememberLauncherForActivityResult(contract) {
        results.trySend(it)
    }
    val listener = remember {
        DownloadListener { url, _, disposition, mime, _ ->
            if (!busy) {
                item = SiteAttachment.from(url, disposition, mime)
                message = if (item == null) platformCopy("此下载链接暂不支持", "Liên kết tải xuống này hiện không được hỗ trợ") else null
            }
        }
    }
    message?.let { Text(it) }
    item?.let { attachment ->
        Text(attachment.name)
        TextButton(enabled = !busy, onClick = {
            if (busy) return@TextButton
            busy = true
            message = platformCopy("正在接收附件…", "Đang nhận tệp đính kèm...")
            val transport = client()
            scope.launch {
                try {
                    // Keep incomplete files private. Ask for the destination only after receiving the whole response.
                    val staging = File.createTempFile("lindo-download-", ".part", context.cacheDir)
                    try {
                        runInterruptible(Dispatchers.IO) { attachment.fetchTo(staging, transport) }
                        ensureActive()
                        message = platformCopy("请选择保存位置", "Vui lòng chọn nơi lưu")
                        picker.launch(attachment.name)
                        val dest = results.receive()
                        if (dest == null) { message = null; return@launch }
                        runInterruptible(Dispatchers.IO) {
                            copyAttachmentToDocument(context, staging, dest)
                        }
                        Toast.makeText(context, platformCopy("已保存 ${attachment.name}", "Đã lưu ${attachment.name}"), Toast.LENGTH_LONG).show()
                        item = null
                        message = null
                        onComplete()
                    } finally {
                        staging.delete()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    message = if (e is IOException && e.message?.startsWith(platformCopy("站点", "trang web")) == true) e.message else platformCopy("下载未完成，请重试或在浏览器中打开", "Tải xuống chưa hoàn tất, vui lòng thử lại hoặc mở trong trình duyệt")
                } finally {
                    busy = false
                }
            }
        }) { Text(platformCopy("保存附件", "Lưu tệp đính kèm")) }
        if (!busy && message != null) {
            TextButton(onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(attachment.url.toString()))) }
                    .onFailure { message = platformCopy("未找到可打开链接的浏览器", "Không tìm thấy trình duyệt để mở liên kết") }
            }) { Text(platformCopy("在浏览器中打开", "Mở trong trình duyệt")) }
        }
    }
    return listener
}
