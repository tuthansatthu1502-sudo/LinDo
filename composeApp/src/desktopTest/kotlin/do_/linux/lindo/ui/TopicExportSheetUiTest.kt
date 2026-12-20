package do_.linux.lindo.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import do_.linux.lindo.core.model.PostItemModel
import do_.linux.lindo.core.model.TopicDetailModel
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
class TopicExportSheetUiTest {
    private val sampleDetail = TopicDetailModel(
        id = 77701,
        title = "窄屏导出弹窗按钮单行防截断回归测试标题",
        categoryName = "开发调优",
        postsCount = 2,
        posts = listOf(
            PostItemModel(
                id = 1,
                postNumber = 1,
                userId = 1,
                username = "alice",
                displayName = "Alice",
                avatarTemplate = "",
                cookedHtml = "<p>First floor content</p>",
                createdAtText = "刚刚"
            ),
            PostItemModel(
                id = 2,
                postNumber = 2,
                userId = 2,
                username = "bob",
                displayName = "Bob",
                avatarTemplate = "",
                cookedHtml = "<p>Second floor content</p>",
                createdAtText = "刚刚"
            )
        ),
        streamIds = listOf(1, 2)
    )

    @Test
    fun narrow360dpFooterKeepsAllButtonsSingleLineWithoutClipping() = assertFooterSingleLine(width = 360)

    @Test
    fun narrow320dpFooterKeepsAllButtonsSingleLineWithoutClipping() = assertFooterSingleLine(width = 320)

    private fun assertFooterSingleLine(width: Int) = runDesktopComposeUiTest(width = width, height = 740) {
        val palette = buildLinDoPalette(isDark = false)
        setContent {
            CompositionLocalProvider(
                LocalPalette provides palette,
                LocalLinDoAnimations provides false
            ) {
                MaterialTheme(colorScheme = buildMaterialSchemeFromPalette(palette)) {
                    TopicExportSheet(
                        detail = sampleDetail,
                        opUsernameFallback = "alice",
                        onDismiss = {},
                        onExportFeedback = {}
                    )
                }
            }
        }
        waitForIdle()

        val copyBtn = onNodeWithTag("topic_export_copy_md_btn")
        val cancelBtn = onNodeWithTag("topic_export_cancel_btn")
        val confirmBtn = onNodeWithTag("topic_export_confirm_btn")
        copyBtn.assertIsDisplayed()
        cancelBtn.assertIsDisplayed()
        confirmBtn.assertIsDisplayed()
        onNodeWithText("复制 Markdown").assertIsDisplayed()
        onNodeWithText("取消").assertIsDisplayed()
        onNodeWithText("保存 .md").assertIsDisplayed()

        val copyBounds = copyBtn.fetchSemanticsNode().boundsInRoot
        val cancelBounds = cancelBtn.fetchSemanticsNode().boundsInRoot
        val confirmBounds = confirmBtn.fetchSemanticsNode().boundsInRoot
        assertTrue(confirmBounds.width >= 96f, "保存 .md width too narrow: ${confirmBounds.width}")
        assertTrue(confirmBounds.height <= 42f, "保存 .md wrapped vertically: ${confirmBounds.height}")
        assertTrue(copyBounds.height <= 52f, "复制 Markdown wrapped vertically: ${copyBounds.height}")
        assertTrue(cancelBounds.bottom <= confirmBounds.bottom + 12f)
        // Secondary copy button sits above bottom cancel+confirm row on <400dp screens
        assertTrue(copyBounds.bottom <= confirmBounds.top + 4f, "Expected copy row above confirm row on ${width}dp")
        assertTrue(cancelBounds.right <= confirmBounds.left + 2f, "取消 must not overlap 保存 .md")

        // Switch to PDF mode and verify single-line full label
        onNodeWithTag("topic_export_format_pdf").performClick()
        waitForIdle()
        onNodeWithTag("topic_export_copy_md_btn").assertDoesNotExist()
        onNodeWithText("打印 / 导出 PDF").assertIsDisplayed()
        val pdfConfirmBounds = onNodeWithTag("topic_export_confirm_btn").fetchSemanticsNode().boundsInRoot
        assertTrue(pdfConfirmBounds.width >= 104f, "PDF CTA width too narrow: ${pdfConfirmBounds.width}")
        assertTrue(pdfConfirmBounds.height <= 42f, "PDF CTA wrapped vertically: ${pdfConfirmBounds.height}")
    }
}
