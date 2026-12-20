package do_.linux.lindo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import do_.linux.lindo.core.render.PostBlockNode
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
class PostSelectionAndQuotePillUiTest {
    @Test
    fun floorSelectionHostAllowsCrossParagraphSelectionAndKeepsCodeCopyInteractive() =
        runDesktopComposeUiTest(width = 480, height = 720) {
            val palette = buildLinDoPalette(isDark = false)
            var quoted: String? = null
            val selectionOwner = mutableStateOf<Any?>(null)
            val nodes = listOf(
                PostBlockNode.Paragraph(text = "Alpha first paragraph text"),
                PostBlockNode.Paragraph(text = "Beta second paragraph text"),
                PostBlockNode.CodeBlock(
                    language = "kotlin",
                    code = "val answer = 42"
                )
            )
            setContent {
                val clipboard = LocalClipboardManager.current
                CompositionLocalProvider(
                    LocalPalette provides palette,
                    LocalLinDoAnimations provides false,
                    LocalActiveSelectionOwner provides selectionOwner
                ) {
                    MaterialTheme(colorScheme = buildMaterialSchemeFromPalette(palette)) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .background(palette.cardSurface)
                                .padding(16.dp)
                        ) {
                            PostRichContent(
                                nodes = nodes,
                                palette = palette,
                                onOpenLink = {},
                                onQuoteSelection = { quoted = it }
                            )
                        }
                        // Read clipboard lazily inside test via button assertion below
                        SideEffect { val _unused = clipboard }
                    }
                }
            }
            waitForIdle()

            // Drag across paragraph 1 down into paragraph 2
            val p1 = onNodeWithText("Alpha first paragraph text").fetchSemanticsNode().boundsInRoot
            val p2 = onNodeWithText("Beta second paragraph text").fetchSemanticsNode().boundsInRoot
            onRoot().performMouseInput {
                moveTo(Offset(p1.left + 1f, p1.center.y))
                press()
                moveTo(Offset(p2.right - 1f, p2.center.y))
                release()
            }
            waitUntil(timeoutMillis = 3_000L) {
                onAllNodesWithTag("quote_and_reply_pill").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("引用并回复").performClick()
            waitForIdle()
            val captured = assertNotNull(quoted)
            assertTrue(captured.contains("Alpha"), "Expected cross-paragraph start slice, got: $captured")
            assertTrue(captured.contains("Beta"), "Expected cross-paragraph end slice, got: $captured")
            assertTrue(captured.contains("\n"), "Expected newline join across paragraphs, got: $captured")
            onAllNodesWithTag("quote_and_reply_pill").assertCountEquals(0)

            // Re-select and confirm clearing shared selection owner hides the pill (scroll/blank-tap contract)
            onRoot().performMouseInput {
                moveTo(Offset(p1.left + 1f, p1.center.y))
                press()
                moveTo(Offset(p1.right - 1f, p1.center.y))
                release()
            }
            waitUntil(timeoutMillis = 3_000L) {
                onAllNodesWithTag("quote_and_reply_pill").fetchSemanticsNodes().isNotEmpty()
            }
            runOnIdle { selectionOwner.value = null }
            waitForIdle()
            onAllNodesWithTag("quote_and_reply_pill").assertCountEquals(0)

            // Code block copy button remains interactive inside DisableSelection toolbar
            onNodeWithText("复制代码").performClick()
            waitForIdle()
            onNodeWithText("已复制").assertIsDisplayed()
        }
}
