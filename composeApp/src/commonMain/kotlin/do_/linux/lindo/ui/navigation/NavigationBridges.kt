// @contract
// Owned state:    UI-scoped Compose remember/state (MainTab, FeedSortFilter, BackNavigationBridge, SplitPaneShortcutBridge, loading primitives)
// Inputs/Events:  same package do_.linux.lindo.ui
// Forbidden:      adding business/network policy logic inside UI composables; keep <60KB bytecode per @Composable
// Log tag:        [ui.navigation]
// Targeted test:  scripts/fast-verify.sh --compose-only

package do_.linux.lindo.ui.navigation
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.*
import do_.linux.lindo.ui.theme.*
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.copy.*
import do_.linux.lindo.core.model.formatPendingNewCount
import do_.linux.lindo.core.discourse.LinuxDoCategoryMeta
import do_.linux.lindo.core.compose.*
import do_.linux.lindo.ui.components.LinDoIcons
import do_.linux.lindo.ui.components.LocalLinDoListScrolling
import do_.linux.lindo.ui.components.LocalOpenInAppWebUrl
import lindo.composeapp.generated.resources.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

internal enum class MainTab(
    val title: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME(LinDoFeedCopy.TAB_HOME.text, LinDoIcons.HomeSelected, LinDoIcons.Home),
    DISCOVER(LinDoFeedCopy.TAB_DISCOVER.text, LinDoIcons.CompassSelected, LinDoIcons.Compass),
    MESSAGES(LinDoFeedCopy.TAB_MESSAGES.text, LinDoIcons.BellSelected, LinDoIcons.Bell),
    PROFILE(LinDoFeedCopy.TAB_PROFILE.text, LinDoIcons.UserSelected, LinDoIcons.User)
}

internal sealed interface MobileDetailReturnSheet {
    data object GlobalSearch : MobileDetailReturnSheet
    data object Notifications : MobileDetailReturnSheet
    data object MyTopics : MobileDetailReturnSheet
    data object Activities : MobileDetailReturnSheet
    data object Bookmarks : MobileDetailReturnSheet
    data object PinnedTopics : MobileDetailReturnSheet
    data object ReadHistory : MobileDetailReturnSheet
    data object CloudDrafts : MobileDetailReturnSheet
    data object Follow : MobileDetailReturnSheet
    data class PrivateMessages(val owner: String, val box: PrivateMessagesViewMode) : MobileDetailReturnSheet
    data class UserProfile(val username: String) : MobileDetailReturnSheet
}

internal data class PinnedBadgeVisualStyle(
    val background: Color,
    val border: Color,
    val iconTint: Color,
    val textColor: Color
)

internal fun resolvePinnedBadgeVisualStyle(palette: LinDoThemePalette): PinnedBadgeVisualStyle {
    return PinnedBadgeVisualStyle(
        background = palette.subtleSurface.copy(alpha = if (palette.isDark) 0.55f else 0.72f),
        border = palette.hairline.copy(alpha = if (palette.isDark) 0.88f else 0.92f),
        iconTint = palette.inkTertiary,
        textColor = palette.inkSecondary
    )
}

internal enum class FeedSortFilter(val label: String, val apiPath: String) {
    LATEST(LinDoFeedCopy.SORT_LATEST.text, "latest.json"),
    HOT(LinDoFeedCopy.SORT_HOT.text, "hot.json"),
    TOP(LinDoFeedCopy.SORT_TOP.text, "top.json"),
    NEW(LinDoFeedCopy.SORT_NEW.text, "new.json"),
    UNREAD(LinDoFeedCopy.SORT_UNREAD.text, "unread.json"),
    FOLLOW(LinDoFeedCopy.SORT_FOLLOW.text, "follow.json");

    fun formatPendingBanner(count: Int, newTopicsOnly: Boolean = false): String {
        val countText = formatPendingNewCount(count)
        return when {
            this == LATEST && newTopicsOnly -> LinDoFeedCopy.NEW_CREATED_TOPICS_BANNER.format(countText)
            this == NEW -> LinDoFeedCopy.NEW_TOPICS_BANNER.format(countText)
            this == UNREAD -> LinDoFeedCopy.NEW_UNREAD_BANNER.format(countText)
            else -> LinDoFeedCopy.NEW_ACTIVITY_BANNER.format(countText)
        }
    }
}

internal enum class TopPeriodFilter(val label: String, val apiPeriod: String) {
    DAILY(LinDoFeedCopy.PERIOD_DAILY.text, "daily"),
    WEEKLY(LinDoFeedCopy.PERIOD_WEEKLY.text, "weekly"),
    MONTHLY(LinDoFeedCopy.PERIOD_MONTHLY.text, "monthly"),
    QUARTERLY(LinDoFeedCopy.PERIOD_QUARTERLY.text, "quarterly"),
    YEARLY(LinDoFeedCopy.PERIOD_YEARLY.text, "yearly"),
    ALL(LinDoFeedCopy.PERIOD_ALL.text, "all"),
    CUSTOM(LinDoFeedCopy.PERIOD_CUSTOM.text, "custom")
}

internal val smartUrlTopicRegex = Regex(
    """^(?:https?:)?//(?:www\.)?linux\.do/t/(?:(?:(?!\d+(?:/|$))[^/?#]+)/)?(\d+)(?:/(\d+|last))?/?(?:[?#].*)?$""",
    RegexOption.IGNORE_CASE
)
internal val workbenchHeadingPrefixRegex = Regex("^#{1,6} $")
internal val workbenchExistingHeadingRegex = Regex("^#{1,6} ")
internal val workbenchMentionTailRegex = Regex("(^|[^A-Za-z0-9._%+-@＠])([@＠][\\p{L}\\p{N}_.-]*)$")
internal val workbenchProtectedPanguRegex = Regex(
    "```[\\s\\S]*?```|`[^`\\n]+`|!?\\[[^\\]]*\\]\\([^)]*\\)|<https?://[^>]+>|https?://\\S+|@[\\p{L}\\p{N}_-]+"
)
internal val workbenchPanguPlaceholderRegex = Regex("\uE000(\\d+)\uE001")

internal fun stripWebOneQueryParam(rawUrl: String): Pair<Boolean, String> {
    val trimmed = rawUrl.trim()
    val hashIdx = trimmed.indexOf('#')
    val beforeHash = if (hashIdx >= 0) trimmed.substring(0, hashIdx) else trimmed
    val fragment = if (hashIdx >= 0) trimmed.substring(hashIdx) else ""
    val qIdx = beforeHash.indexOf('?')
    if (qIdx < 0) return false to trimmed
    val base = beforeHash.substring(0, qIdx)
    val queryParams = beforeHash.substring(qIdx + 1).split('&').filter { it.isNotBlank() }
    if (queryParams.none { it.equals("web=1", ignoreCase = true) }) {
        return false to trimmed
    }
    val remaining = queryParams.filterNot { it.equals("web=1", ignoreCase = true) }
    val cleaned = buildString {
        append(base)
        if (remaining.isNotEmpty()) {
            append('?')
            append(remaining.joinToString("&"))
        }
        append(fragment)
    }
    return true to cleaned
}

internal fun parseSmartTopicUrlTarget(url: String): Pair<Int, Int?>? {
    val topicMatch = smartUrlTopicRegex.find(url.trim()) ?: return null
    val tid = topicMatch.groupValues[1].toIntOrNull()?.takeIf { it > 0 } ?: return null
    val rawPostSeg = topicMatch.groupValues.getOrNull(2).orEmpty()
    val pnum = if (rawPostSeg.equals("last", ignoreCase = true)) 999_999 else rawPostSeg.toIntOrNull()
    return tid to pnum
}

internal data class GuestLoginPrompt(
    val title: String,
    val subtitle: String
)

internal fun GuestGateScenario.toPrompt(): GuestLoginPrompt =
    GuestLoginPrompt(title = titleCopy.text, subtitle = subtitleCopy.text)

internal fun shouldGateCategoryForGuest(
    isAuthorized: Boolean,
    category: LinuxDoCategoryMeta?
): Boolean = !isAuthorized && category != null && category.readRestricted

internal fun isGuestLoginRequiredError(
    isAuthorized: Boolean,
    errorMessage: String?
): Boolean = !isAuthorized && UiErrorKind.classify(errorMessage, isAuthorized) == UiErrorKind.GUEST_LOGIN_REQUIRED

internal const val CONNECT_WEB_URL = "https://connect.linux.do/"
internal val connectWebUrlPattern = Regex("""^https?://connect\.linux\.do(?:[/?#].*)?$""", RegexOption.IGNORE_CASE)

internal fun isConnectWebUrl(url: String) = connectWebUrlPattern.matches(url)

internal fun resolveGuestLoginPromptForUrl(rawUrl: String): GuestLoginPrompt? {
    val (_, cleaned) = stripWebOneQueryParam(rawUrl.trim())
    val target = cleaned.trim()
    if (target.isEmpty()) return null
    val scenario = when {
        isConnectWebUrl(target) ->
            GuestGateScenario.CONNECT
        Regex("""^https?://credit\.linux\.do(?:[/?#].*)?$""", RegexOption.IGNORE_CASE).matches(target) ->
            GuestGateScenario.CREDIT
        Regex("""^https?://cdk\.linux\.do(?:[/?#].*)?$""", RegexOption.IGNORE_CASE).matches(target) ->
            GuestGateScenario.CDK
        Regex("""^https?://hub\.linux\.do(?:[/?#].*)?$""", RegexOption.IGNORE_CASE).matches(target) ->
            GuestGateScenario.LD_HUB
        Regex("""^https?://lottery\.linux\.do(?:[/?#].*)?$""", RegexOption.IGNORE_CASE).matches(target) ->
            GuestGateScenario.LOTTERY
        Regex("""^https?://(?:www\.)?linux\.do/(?:login|session|auth|oauth2)(?:[/?#].*)?$""", RegexOption.IGNORE_CASE).matches(target) ->
            GuestGateScenario.DEFAULT
        Regex("""^https?://(?:www\.)?linux\.do/(?:new-topic|new-message)(?:[/?#].*)?$""", RegexOption.IGNORE_CASE).matches(target) ->
            GuestGateScenario.PUBLISH_CONTENT
        Regex("""^https?://(?:www\.)?linux\.do/chat(?:[/?#].*)?$""", RegexOption.IGNORE_CASE).matches(target) ->
            GuestGateScenario.CHAT
        Regex("""^https?://(?:www\.)?linux\.do/u/[^/?#]+/follow(?:[/?#].*)?$""", RegexOption.IGNORE_CASE).matches(target) ->
            GuestGateScenario.FOLLOW_LIST
        Regex("""^https?://(?:www\.)?linux\.do/(?:my|u/[^/?#]+)/preferences/profile(?:[/?#].*)?$""", RegexOption.IGNORE_CASE).matches(target) ->
            GuestGateScenario.EDIT_PROFILE_WEB
        Regex("""^https?://(?:www\.)?linux\.do/(?:my|u/[^/?#]+)/preferences(?:[/?#].*)?$""", RegexOption.IGNORE_CASE).matches(target) ->
            GuestGateScenario.PREFERENCES
        Regex("""^https?://(?:www\.)?linux\.do/(?:my(?:/.*)?|bookmarks(?:[/?#].*)?|notifications(?:[/?#].*)?|u/[^/?#]+/(?:messages|notifications|bookmarks|activity/(?:bookmarks|drafts))(?:[/?#].*)?)$""", RegexOption.IGNORE_CASE).matches(target) ->
            GuestGateScenario.PERSONAL_CENTER
        else -> null
    }
    return scenario?.toPrompt()
}

internal fun toggleMarkdownLinePrefix(text: String, cursorPos: Int, prefix: String): Pair<String, Int> {
    val pos = cursorPos.coerceIn(0, text.length)
    val lineStart = if (pos == 0) 0 else text.lastIndexOf('\n', pos - 1) + 1
    val lineEnd = text.indexOf('\n', pos).let { if (it == -1) text.length else it }
    val currentLine = text.substring(lineStart, lineEnd)
    val updatedLine = if (workbenchHeadingPrefixRegex.matches(prefix)) {
        if (currentLine.startsWith(prefix)) {
            currentLine.removePrefix(prefix)
        } else {
            "$prefix${currentLine.replaceFirst(workbenchExistingHeadingRegex, "")}"
        }
    } else if (currentLine.startsWith(prefix)) {
        currentLine.removePrefix(prefix)
    } else {
        "$prefix$currentLine"
    }
    val newText = text.replaceRange(lineStart, lineEnd, updatedLine)
    val newCursor = (lineStart + updatedLine.length).coerceIn(0, newText.length)
    return newText to newCursor
}

internal fun insertSnippetAtCursorWithMentionBoundary(
    text: String,
    selectionMin: Int,
    selectionMax: Int,
    snippet: String,
    replaceMention: Boolean
): Pair<String, Int> {
    val cursor = selectionMin.coerceIn(0, text.length)
    val mentionMatch = if (replaceMention) workbenchMentionTailRegex.find(text.substring(0, cursor)) else null
    val start = mentionMatch?.groups?.get(2)?.range?.first ?: cursor
    val end = selectionMax.coerceIn(0, text.length).coerceAtLeast(start)
    val newText = text.replaceRange(start, end, snippet)
    val newCursor = (start + snippet.length).coerceIn(0, newText.length)
    return newText to newCursor
}

internal fun optimizePanguSpacingText(raw: String): String {
    if (raw.isBlank()) return raw
    val placeholders = mutableListOf<String>()
    val masked = workbenchProtectedPanguRegex.replace(raw) { match ->
        val idx = placeholders.size
        placeholders.add(match.value)
        "\uE000${idx}\uE001"
    }
    val spaced = masked
        .replace(Regex("([\\u4e00-\\u9fa5])([A-Za-z0-9])"), "$1 $2")
        .replace(Regex("([A-Za-z0-9])([\\u4e00-\\u9fa5])"), "$1 $2")
    return workbenchPanguPlaceholderRegex.replace(spaced) { match ->
        placeholders.getOrElse(match.groupValues[1].toInt()) { match.value }
    }
}

internal fun buildWorkbenchPollBbCode(
    pollType: WorkbenchPollType,
    pollResults: WorkbenchPollResultsVisibility,
    pollPublic: Boolean,
    pollTitle: String,
    options: List<String>,
    numMin: Int = 1,
    numMax: Int = 10,
    numStep: Int = 1
): String? {
    val headerLine = if (pollTitle.isNotBlank()) "# ${pollTitle.trim()}\n" else ""
    return if (pollType == WorkbenchPollType.NUMBER) {
        val pubAttr = if (pollPublic) " public=true" else ""
        "\n[poll type=${pollType.wireType} results=${pollResults.wireValue} min=$numMin max=$numMax step=$numStep$pubAttr]\n$headerLine[/poll]\n"
    } else {
        val cleanOpts = options.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanOpts.size < 2) return null
        val extraAttrs = buildString {
            append(" type=${pollType.wireType} results=${pollResults.wireValue}")
            if (pollType == WorkbenchPollType.MULTIPLE) append(" min=1 max=${cleanOpts.size}")
            if (pollPublic) append(" public=true")
            append(" chartType=bar")
        }
        val optLines = cleanOpts.joinToString("\n") { "- $it" }
        "\n[poll$extraAttrs]\n$headerLine$optLines\n[/poll]\n"
    }
}

internal fun buildWorkbenchPollBbCode(
    pollType: String,
    pollResults: String,
    pollPublic: Boolean,
    pollTitle: String,
    options: List<String>,
    numMin: Int = 1,
    numMax: Int = 10,
    numStep: Int = 1
): String? = buildWorkbenchPollBbCode(
    pollType = WorkbenchPollType.fromWire(pollType),
    pollResults = WorkbenchPollResultsVisibility.fromWire(pollResults),
    pollPublic = pollPublic,
    pollTitle = pollTitle,
    options = options,
    numMin = numMin,
    numMax = numMax,
    numStep = numStep
)

/**
 * Linear 风格流光加载细线（黑·琥珀金·黑微光扫掠动画，取代生硬的默认进度条）
 */
@Composable
internal fun LinearLuminanceBar(modifier: Modifier = Modifier) {
    LinDoLoadingIndicator(modifier = modifier, label = LinDoCommonCopy.LOADING.text)
}

/**
 * 隔离 `LazyListState.isScrollInProgress` 快照读取到最小作用域，避免列表起停滚动时触发外层
 * Feed / Reader 大组件整树重组。
 */
@Composable
internal fun ListScrollingProvider(
    listState: androidx.compose.foundation.lazy.LazyListState,
    vararg extraValues: androidx.compose.runtime.ProvidedValue<*>,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(
        LocalLinDoListScrolling provides listState.isScrollInProgress,
        *extraValues,
        content = content
    )
}

/**
 * 底部加载与收尾条（支持分页加载中、网络异常手动重试、点击加载更多、已加载全部四种状态）
 */
@Composable
internal fun LinearPulseLoadingFooter(
    isLoadingMore: Boolean,
    hasMore: Boolean,
    loadedCount: Int,
    isError: Boolean = false,
    autoLoadWhenVisible: Boolean = true,
    showLoadingDots: Boolean = true,
    errorText: String = LinDoCommonCopy.NETWORK_ERROR.text,
    errorIsChallenge429: Boolean = false,
    doneText: String = LinDoCommonCopy.NO_MORE.text,
    onRefreshAtEnd: (() -> Unit)? = null,
    isRefreshingAtEnd: Boolean = false,
    endStatusText: String? = null,
    onLoadMore: () -> Unit
) {
    val palette = LocalPalette.current
    val openWebUrl = LocalOpenInAppWebUrl.current
    val hasActiveCountdown = rememberHasActiveRateLimitCountdown()
    val needsVerify = isError && errorText.isSiteVerificationError() && openWebUrl != null
    val offerDualVerify = isError &&
        !needsVerify &&
        openWebUrl != null &&
        shouldOfferChallenge429ManualVerifyAction(
            message = errorText,
            isChallenge429 = errorIsChallenge429,
            hasActiveRateLimitCountdown = hasActiveCountdown
        )
    val currentOnLoadMore by androidx.compose.runtime.rememberUpdatedState(onLoadMore)
    LaunchedEffect(autoLoadWhenVisible, hasMore, isLoadingMore, isError, loadedCount) {
        if (autoLoadWhenVisible && hasMore && !isLoadingMore && !isError && loadedCount > 0) {
            delay(160L)
            currentOnLoadMore()
        }
    }
    val atEnd = !hasMore && !isLoadingMore && !isError
    val animateTailRefreshSpin = atEnd &&
        onRefreshAtEnd != null &&
        isRefreshingAtEnd &&
        LocalLinDoAnimations.current &&
        LocalWindowInfo.current.isWindowFocused
    val spinAngleState = if (animateTailRefreshSpin) {
        rememberInfiniteTransition(label = "tailRefreshSpin").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "tailRefreshAngle"
        )
    } else null
    val state = when {
        isError -> LinDoMascotState.NetworkError
        isLoadingMore || isRefreshingAtEnd -> LinDoMascotState.Loading
        !hasMore -> LinDoMascotState.End
        else -> LinDoMascotState.Refreshing
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(
                enabled = !isLoadingMore && (hasMore || isError),
                onClickLabel = when {
                    needsVerify -> LinDoCommonCopy.GO_VERIFY.text
                    isError -> LinDoCommonCopy.RETRY.text
                    else -> null
                },
                onClick = {
                    if (needsVerify) openWebUrl?.invoke("https://linux.do/") else onLoadMore()
                }
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (atEnd) {
            Box(
                modifier = Modifier
                    .width(24.dp)
                    .height(0.5.dp)
                    .background(palette.hairline)
            )
            Spacer(Modifier.width(10.dp))
        }
        LinDoMascot(
            state = state,
            compact = true,
            size = 22.dp,
            animate = isLoadingMore || isRefreshingAtEnd
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = when {
                isError -> errorText
                isLoadingMore -> LinDoCommonCopy.LOADING.text
                isRefreshingAtEnd -> platformCopy("正在检查新回复…", "Đang kiểm tra trả lời mới…")
                !hasMore -> endStatusText?.takeIf { it.isNotBlank() } ?: doneText
                else -> LinDoCommonCopy.LOAD_MORE.text
            },
            modifier = if (isError) Modifier.weight(1f, fill = false) else Modifier,
            color = palette.inkSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Normal,
            lineHeight = 18.sp
        )
        if (atEnd && onRefreshAtEnd != null) {
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(palette.subtleSurface)
                    .border(0.5.dp, palette.hairline, CircleShape)
                    .clickable(
                        enabled = !isRefreshingAtEnd,
                        onClickLabel = platformCopy("刷新后续评论", "Làm mới các bình luận tiếp theo"),
                        onClick = onRefreshAtEnd
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = LinDoIcons.Refresh,
                    contentDescription = platformCopy("刷新后续评论", "Làm mới các bình luận tiếp theo"),
                    tint = palette.inkSecondary,
                    modifier = Modifier
                        .size(13.dp)
                        .graphicsLayer {
                            rotationZ = spinAngleState?.value ?: 0f
                        }
                )
            }
        }
        if (isLoadingMore && showLoadingDots) {
            Spacer(Modifier.width(4.dp))
            LinDoWaveDots(color = palette.inkSecondary, dotSize = 3.5.dp)
        }
        if (isError) {
            Spacer(Modifier.width(8.dp))
            if (needsVerify) {
                Text(
                    text = LinDoCommonCopy.GO_VERIFY.text,
                    color = palette.activeChipText,
                    fontSize = 11.8.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            } else {
                if (offerDualVerify) {
                    Text(
                        text = LinDoCommonCopy.GO_VERIFY.text,
                        color = palette.activeChipText,
                        fontSize = 11.8.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .clickable { openWebUrl?.invoke("https://linux.do/challenge#lindo-verify") }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = LinDoIcons.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(13.dp),
                        tint = palette.inkSecondary
                    )
                    Text(
                        text = LinDoCommonCopy.RETRY.text,
                        color = palette.inkSecondary,
                        fontSize = 11.8.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
        if (atEnd) {
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .width(24.dp)
                    .height(0.5.dp)
                    .background(palette.hairline)
            )
        }
    }
}

/**
 * 全局统一的屏幕居中品牌 Logo 轨道 Loading 视图
 */
@Composable
internal fun LinearShimmerTopicSkeletonList() {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        LinDoLoadingIndicator(
            color = palette.inkSecondary,
            label = LinDoCommonCopy.LOADING.text
        )
    }
}

object BackNavigationBridge {
    private val interceptors = androidx.compose.runtime.mutableStateListOf<() -> Unit>()
    val hasActiveInterceptors: Boolean
        get() = interceptors.isNotEmpty()
    var canGoBack: Boolean = false
    var onBack: (() -> Boolean)? = null

    fun pushInterceptor(handler: () -> Unit): () -> Unit {
        interceptors.add(handler)
        return { interceptors.remove(handler) }
    }

    @Composable
    fun Handler(enabled: Boolean = true, onBack: () -> Unit) {
        val latestOnBack by rememberUpdatedState(onBack)
        DisposableEffect(enabled) {
            if (!enabled) {
                onDispose { }
            } else {
                val remove = pushInterceptor { latestOnBack() }
                onDispose { remove() }
            }
        }
    }

    fun dispatchBack(): Boolean {
        val top = interceptors.lastOrNull()
        if (top != null) {
            top.invoke()
            return true
        }
        return onBack?.invoke() ?: false
    }

    internal fun resetForTest() {
        do_.linux.lindo.core.runUiSafeStateWrite {
            interceptors.clear()
        }
        canGoBack = false
        onBack = null
    }
}

internal const val MAIN_TAB_DOUBLE_TAP_WINDOW_MS = 450L
internal const val HOME_TAB_DOUBLE_TAP_COOLDOWN_MS = 500L

/**
 * 宽屏分栏方向快捷键（macOS ⌘+← / ⌘+→，Win/Linux Ctrl+← / Ctrl+→）的三态状态机：
 * - 双栏分屏 + 往左(←) -> 收起左侧列表（仅当右侧有打开帖子时）
 * - 右侧已收起 + 往左(←) -> 恢复双栏分屏
 * - 双栏分屏 + 往右(→) -> 收起右侧阅读栏
 * - 左侧已收起 + 往右(→) -> 恢复双栏分屏
 */
internal fun resolveSplitPaneArrowShortcut(
    isFeedCollapsed: Boolean,
    isReaderCollapsed: Boolean,
    canFoldLeft: Boolean,
    foldLeft: Boolean
): Pair<Boolean, Boolean> = if (foldLeft) {
    when {
        isReaderCollapsed -> false to false
        !isFeedCollapsed && canFoldLeft -> true to false
        else -> isFeedCollapsed to isReaderCollapsed
    }
} else {
    when {
        isFeedCollapsed -> false to false
        !isReaderCollapsed -> false to true
        else -> isFeedCollapsed to isReaderCollapsed
    }
}

internal fun resolveSplitPaneKeyEventDirection(event: KeyEvent): Boolean? {
    if (event.type != KeyEventType.KeyDown) return null
    val hasMod = event.isMetaPressed || event.isCtrlPressed
    if (!hasMod || event.isAltPressed || event.isShiftPressed) return null
    return when (event.key) {
        Key.DirectionLeft -> true
        Key.DirectionRight -> false
        else -> null
    }
}

object SplitPaneShortcutBridge {
    var onDirectionShortcut: ((foldLeft: Boolean) -> Boolean)? = null
    fun dispatch(foldLeft: Boolean): Boolean = onDirectionShortcut?.invoke(foldLeft) ?: false
}

@Composable
internal fun LinDoFullScreenPage(
    onBack: () -> Unit,
    containerColor: Color = LocalPalette.current.cardSurface,
    imePadding: Boolean = true,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    val latestOnBack by androidx.compose.runtime.rememberUpdatedState(onBack)
    DisposableEffect(Unit) {
        val remove = BackNavigationBridge.pushInterceptor { latestOnBack() }
        onDispose { remove() }
    }
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = containerColor
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .then(if (imePadding) Modifier.windowInsetsPadding(WindowInsets.ime) else Modifier)
                .windowInsetsPadding(WindowInsets.navigationBars),
            content = content
        )
    }
}

/**
 * LinDo 全局统一设计规范令牌（7 级字阶 · 4 级圆角 · 4 级图标 · 16dp 统一页面水平边距）
 */
