package do_.linux.lindo.core.network
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.core.render.DiscourseAstParser
import java.net.URI

/** The entry intent survives redirects; visiting Connect must never complete app login. */
internal enum class WebPagePurpose { LOGIN, VERIFICATION, BROWSE }

internal fun webPagePurpose(url: String): WebPagePurpose {
    val uri = runCatching { URI(url) }.getOrNull() ?: return WebPagePurpose.BROWSE
    if (uri.scheme != "https" || !uri.host.equals("linux.do", true)) return WebPagePurpose.BROWSE
    val path = uri.path.orEmpty()
    if (uri.fragment == "lindo-verify" || uri.fragment == "lindo-verify-force" || path == "/challenge" || path.startsWith("/challenge/")) {
        return WebPagePurpose.VERIFICATION
    }
    return if (path == "/login" || path.startsWith("/login/") ||
        path.startsWith("/session/otp/") || path.startsWith("/user-api-key/")) {
        WebPagePurpose.LOGIN
    } else WebPagePurpose.BROWSE
}

internal fun isCompactBrowseWebUrl(url: String): Boolean =
    webPagePurpose(url) == WebPagePurpose.BROWSE && DiscourseAstParser.isCompactWebBrowseUrl(url)

internal fun webPageToolbarLabel(initialUrl: String, currentUrl: String, pageTitle: String? = null): String {
    val purpose = webPagePurpose(initialUrl)
    val cleanTitle = pageTitle?.trim().orEmpty()
    if (purpose == WebPagePurpose.BROWSE && cleanTitle.isNotBlank() && !cleanTitle.startsWith("http", ignoreCase = true)) {
        return cleanTitle
    }
    val host = runCatching { URI(currentUrl).host }.getOrNull().orEmpty()
    if (purpose == WebPagePurpose.BROWSE) {
        DiscourseAstParser.classifyForumSpecialEmbed(currentUrl)?.let { return it.title }
    }
    // Preserve the actual origin on third-party auth pages; never duplicate their page heading.
    if (!host.equals("linux.do", true)) return host
    return when (purpose) {
        WebPagePurpose.LOGIN -> platformCopy("登录", "Đăng nhập")
        WebPagePurpose.VERIFICATION -> host
        WebPagePurpose.BROWSE -> host
    }
}
