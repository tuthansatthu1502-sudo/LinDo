package do_.linux.lindo.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import do_.linux.lindo.core.model.UserFullProfileSummary
import javax.swing.SwingUtilities
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Multi-breakpoint & fontScale layout invariant suite for Compose UI.
 *
 * Catches clipped/ellipsized quick-chip labels (`didOverflowWidth`), sibling clickable overlap,
 * and grid/row alignment crushes across compact phones (`360dp @ 1.15x`), standard phones
 * (`390dp @ 1.0x`), and wide/tablet layouts (`760dp @ 1.0x`, where Profile uses inline shortcuts).
 */
@OptIn(ExperimentalTestApi::class)
class UiLayoutInvariantsRegressionTest {

    private var capturedDensity: Float = 1f

    @Composable
    private fun TestTheme(fontScale: Float = 1f, content: @Composable () -> Unit) {
        val baseDensity = LocalDensity.current.density
        capturedDensity = baseDensity
        val palette = buildLinDoPalette(false, BrandThemeOption.OFFICIAL_GOLD)
        CompositionLocalProvider(
            LocalDensity provides Density(density = baseDensity, fontScale = fontScale),
            LocalPalette provides palette,
            LocalLinDoDarkTheme provides false,
            LocalLinDoAnimations provides false
        ) {
            MaterialTheme(colorScheme = buildMaterialSchemeFromPalette(palette), content = content)
        }
    }

    private fun <T> edt(block: () -> T): T {
        if (SwingUtilities.isEventDispatchThread()) return block()
        var result: Result<T>? = null
        SwingUtilities.invokeAndWait { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    private fun assertNoSiblingOverlap(nodes: List<SemanticsNode>, groupLabel: String) {
        val byParent = nodes.groupBy { it.parent?.id ?: -1 }
        for ((_, siblings) in byParent) {
            for (i in siblings.indices) {
                for (j in i + 1 until siblings.size) {
                    val a = siblings[i].boundsInRoot
                    val b = siblings[j].boundsInRoot
                    val overlapX = min(a.right, b.right) - max(a.left, b.left)
                    val overlapY = min(a.bottom, b.bottom) - max(a.top, b.top)
                    assertFalse(
                        overlapX > 1.5f && overlapY > 1.5f,
                        "$groupLabel sibling overlap detected: ${a} vs ${b} (${overlapX}x${overlapY}px)"
                    )
                }
            }
        }
    }

    private fun ComposeUiTest.assertTextNotOverflowed(text: String, context: String) {
        val matching = onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue(matching.isNotEmpty(), "$context: missing text node '$text'")
        for (node in matching) {
            val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action
            assertTrue(action != null, "$context: text '$text' missing GetTextLayoutResult action")
            val layouts = mutableListOf<TextLayoutResult>()
            val ok = action(layouts)
            assertTrue(ok && layouts.isNotEmpty(), "$context: failed to query TextLayoutResult for '$text'")
            for (layout in layouts) {
                val ellipsized = (0 until layout.lineCount).any { layout.isLineEllipsized(it) }
                assertFalse(
                    ellipsized,
                    "$context: text '$text' was ellipsized (size=${layout.size}, paraWidth=${layout.multiParagraph.width})"
                )
                assertFalse(
                    layout.multiParagraph.didExceedMaxLines,
                    "$context: text '$text' exceeded maxLines (lineCount=${layout.lineCount}, size=${layout.size})"
                )
                val renderedLineWidth = (0 until layout.lineCount).maxOfOrNull { i ->
                    layout.getLineRight(i) - layout.getLineLeft(i)
                } ?: 0f
                assertTrue(
                    renderedLineWidth <= layout.size.width + 0.75f,
                    "$context: text '$text' overflowed horizontally (renderedWidth=$renderedLineWidth > sizeWidth=${layout.size.width})"
                )
                assertTrue(
                    layout.multiParagraph.height <= layout.size.height + 0.75f,
                    "$context: text '$text' overflowed vertically (paraHeight=${layout.multiParagraph.height} > sizeHeight=${layout.size.height})"
                )
            }
        }
    }

    private fun assertProfileLayout(
        width: Int,
        height: Int,
        fontScale: Float,
        trustLevel: Int,
        expectedConnectLabel: String
    ) = runDesktopComposeUiTest(width = width, height = height) {
        val ctx = "Profile(${width}x${height} @ ${fontScale}x, Lv.$trustLevel)"
        setContent {
            TestTheme(fontScale = fontScale) {
                CommunityProfileScreen(
                    isDarkTheme = false,
                    fontScale = fontScale,
                    enableAnimations = false,
                    isAuthorized = true,
                    currentUser = null,
                    fullProfile = UserFullProfileSummary(
                        username = "kingkare",
                        displayName = "kingkare",
                        trustLevel = trustLevel,
                        title = "不二之选"
                    ),
                    onAutoRefreshProfile = {},
                    onToggleDark = {},
                    onChangeFontScale = {},
                    onToggleAnimations = {},
                    onOpenNotifications = {},
                    onOpenMyTopics = {},
                    onOpenActivities = {},
                    onOpenBookmarks = {},
                    onOpenReadHistory = {},
                    onOpenCloudDrafts = {},
                    onOpenPrivateMessages = {},
                    onInspectBadge = {},
                    onOpenAuthSheet = {},
                    onOpenWebUrl = {},
                    onOpenDebugDiagnostics = {},
                    onOpenAboutSheet = {},
                    onRequestLogin = {},
                    onLogout = {}
                )
            }
        }
        edt {
            val d = capturedDensity
            val connectNode = onNodeWithTag("profile_asset_connect").fetchSemanticsNode()
            val creditNode = onNodeWithTag("profile_asset_credit").fetchSemanticsNode()
            val cdkNode = onNodeWithTag("profile_asset_cdk").fetchSemanticsNode()
            val assetNodes = listOf(connectNode, creditNode, cdkNode)
            assertNoSiblingOverlap(assetNodes, "$ctx asset row")

            val cRect = connectNode.boundsInRoot
            val crRect = creditNode.boundsInRoot
            val kRect = cdkNode.boundsInRoot

            assertTrue(cRect.right <= crRect.left + 1.5f, "$ctx: Connect overlaps Credit ($cRect vs $crRect)")
            assertTrue(crRect.right <= kRect.left + 1.5f, "$ctx: Credit overlaps CDK ($crRect vs $kRect)")
            assertTrue(abs(crRect.top - cRect.top) <= 2f * d, "$ctx: Connect/Credit misaligned vertically")
            assertTrue(abs(kRect.top - cRect.top) <= 2f * d, "$ctx: Connect/CDK misaligned vertically")
            assertTrue(abs(crRect.width - cRect.width) <= 2.5f * d, "$ctx: asset chips unequal width ($cRect vs $crRect)")
            assertTrue(abs(kRect.width - cRect.width) <= 2.5f * d, "$ctx: asset chips unequal width ($cRect vs $kRect)")

            // Asset row must span the full profile content width (never crushed into col 1 at 760dp inline mode).
            val shortcutLabels = listOf("我的帖子", "收藏", "历史", "草稿", "活动")
            val shortcutNodes = shortcutLabels.map { onNodeWithText(it).fetchSemanticsNode() }
            assertNoSiblingOverlap(shortcutNodes, "$ctx shortcut row")
            val lastShortcutRight = shortcutNodes.last().boundsInRoot.right
            val expectedLeft = LinDoTokens.PageHorizontalPadding.value * d
            assertTrue(
                abs(cRect.left - expectedLeft) <= 4f * d,
                "$ctx: Connect left (${cRect.left}) should align with page padding ($expectedLeft)"
            )
            assertTrue(
                abs(kRect.right - lastShortcutRight) <= 10f * d,
                "$ctx: CDK right (${kRect.right}) should align with full-row shortcut right ($lastShortcutRight)"
            )

            // Duplicate legacy row must stay gone.
            assertEquals(
                0,
                onAllNodesWithText("Connect 保级与成长", useUnmergedTree = true).fetchSemanticsNodes().size,
                "$ctx: duplicate 'Connect 保级与成长' row must not exist"
            )

            // Zero text overflow / ellipsis across quick-asset chips and top shortcuts.
            assertTextNotOverflowed(expectedConnectLabel, ctx)
            assertTextNotOverflowed("Credit 积分", ctx)
            assertTextNotOverflowed("CDK", ctx)
            shortcutLabels.forEach { assertTextNotOverflowed(it, ctx) }
        }
    }

    @Test
    fun profileQuickAssetsAndShortcutsNeverOverflowOrCrushAcrossBreakpoints() {
        assertProfileLayout(width = 360, height = 800, fontScale = 1.15f, trustLevel = 1, expectedConnectLabel = "Connect 进度")
        assertProfileLayout(width = 390, height = 844, fontScale = 1.0f, trustLevel = 3, expectedConnectLabel = "Connect")
        assertProfileLayout(width = 760, height = 820, fontScale = 1.0f, trustLevel = 1, expectedConnectLabel = "Connect 进度")
    }

    @Test
    fun feedToolbarTabsNeverOverlapOrOverflowAcrossBreakpoints() {
        val cases = listOf(
            Triple(360, 1.15f, FeedSortFilter.LATEST to LatestFeedSubFilter.CREATED),
            Triple(760, 1.0f, FeedSortFilter.NEW to LatestFeedSubFilter.UNANSWERED)
        )
        for ((width, fontScale, sortPair) in cases) {
            val (sort, sub) = sortPair
            runDesktopComposeUiTest(width = width, height = 200) {
                val ctx = "FeedToolbar(${width}dp @ ${fontScale}x, ${sort.name}/${sub.name})"
                setContent {
                    TestTheme(fontScale = fontScale) {
                        FeedToolbar(
                            authorized = true,
                            wide = width >= 640,
                            currentSort = sort,
                            categoryOpen = false,
                            categorySelected = false,
                            tagOpen = false,
                            tagSelected = false,
                            loading = false,
                            failed = false,
                            compact = false,
                            onSort = {},
                            onCategory = {},
                            onTag = {},
                            onRefresh = {},
                            onLayout = {},
                            selectedSubFilter = sub,
                            subFilterDropdownEnabled = true
                        )
                    }
                }
                edt {
                    val tabNodes = FeedSortFilter.entries.mapNotNull { entry ->
                        onAllNodes(hasTestTag("feed_sort_tab_${entry.name.lowercase()}")).fetchSemanticsNodes().firstOrNull()
                    }
                    assertTrue(tabNodes.isNotEmpty(), "$ctx: expected feed sort tabs")
                    assertNoSiblingOverlap(tabNodes, "$ctx sort tabs")
                    assertTextNotOverflowed("动态", ctx)
                    assertTextNotOverflowed("热门", ctx)
                    assertTextNotOverflowed("排行榜", ctx)
                }
            }
        }
    }
}
