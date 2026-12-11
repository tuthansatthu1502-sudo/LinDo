package do_.linux.lindo.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runDesktopComposeUiTest
import do_.linux.lindo.core.copy.LinDoComposerCopy
import do_.linux.lindo.core.render.DiscourseAstParser
import do_.linux.lindo.core.render.MarkdownPreview
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class InputDebounceAndPreviewUiTest {

    private fun <T> edt(block: () -> T): T {
        if (SwingUtilities.isEventDispatchThread()) return block()
        var result: Result<T>? = null
        SwingUtilities.invokeAndWait { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    @Test
    fun workbenchPreviewRendersImmediatelyOnMountAndDebouncesRapidUpdatesWithoutFlicker() =
        runDesktopComposeUiTest(width = 480, height = 640) {
            var rawMarkdown by mutableStateOf("初始预览段落")
            val compileCount = AtomicInteger(0)
            val compiledInputs = CopyOnWriteArrayList<String>()

            setContent {
                val palette = buildLinDoPalette(false, BrandThemeOption.OFFICIAL_GOLD)
                CompositionLocalProvider(LocalPalette provides palette, LocalLinDoAnimations provides false) {
                    MaterialTheme(colorScheme = buildMaterialSchemeFromPalette(palette)) {
                        Column(Modifier.fillMaxSize()) {
                            WorkbenchAstLivePreviewBox(
                                rawMarkdown = rawMarkdown,
                                debounceMs = COMPOSER_PREVIEW_DEBOUNCE_MS,
                                modifier = Modifier.fillMaxSize(),
                                astCompiler = { raw ->
                                    compileCount.incrementAndGet()
                                    compiledInputs.add(raw)
                                    val html = MarkdownPreview.render(raw)
                                    DiscourseAstParser.parseOrGetCached(-999998, html)
                                }
                            )
                        }
                    }
                }
            }

            // 1. Initial mount renders immediately (0ms debounce delay)
            waitUntil(timeoutMillis = 3_000L) {
                compileCount.get() == 1 &&
                    edt { onAllNodesWithText("初始预览段落", substring = true).fetchSemanticsNodes().isNotEmpty() }
            }
            assertEquals(listOf("初始预览段落"), compiledInputs.toList())

            // 2. Burst 8 rapid edits within < debounce window -> must NOT recompile per keystroke or flash loading
            mainClock.autoAdvance = false
            for (i in 1..8) {
                edt { rawMarkdown = "高频编辑内容_$i" }
                mainClock.advanceTimeBy(20L)
                mainClock.advanceTimeByFrame()
            }
            assertEquals(1, compileCount.get(), "Rapid keystrokes within 220ms must not trigger intermediate AST compiles")
            assertTrue(
                edt { onAllNodesWithText(LinDoComposerCopy.GENERATING_PREVIEW.text).fetchSemanticsNodes().isEmpty() },
                "Incremental preview update must keep previous AST visible without flashing loading state"
            )

            // 3. Advance past 220ms debounce -> compiles ONCE with only the final value
            mainClock.advanceTimeBy(COMPOSER_PREVIEW_DEBOUNCE_MS + 60L)
            mainClock.advanceTimeByFrame()
            mainClock.autoAdvance = true
            waitUntil(timeoutMillis = 3_000L) {
                compileCount.get() == 2 &&
                    edt { onAllNodesWithText("高频编辑内容_8", substring = true).fetchSemanticsNodes().isNotEmpty() }
            }
            assertEquals(listOf("初始预览段落", "高频编辑内容_8"), compiledInputs.toList())

            // 4. Clearing to empty immediately shows empty state without waiting for debounce
            mainClock.autoAdvance = false
            edt { rawMarkdown = "" }
            mainClock.advanceTimeByFrame()
            mainClock.advanceTimeByFrame()
            onNodeWithText(LinDoComposerCopy.EMPTY_PREVIEW.text).assertIsDisplayed()
            assertEquals(2, compileCount.get(), "Clearing preview must not run Markdown/AST compiler")
        }

    @Test
    fun rememberDebouncedValueCoalescesRapidEditsAndClearsImmediately() =
        runDesktopComposeUiTest(width = 320, height = 160) {
            var input by mutableStateOf("")
            val emitted = CopyOnWriteArrayList<String>()

            setContent {
                val debounced by rememberDebouncedValue(input, delayMs = 160L)
                LaunchedEffect(debounced) {
                    emitted.add(debounced)
                }
                Text("debounced=$debounced")
            }

            waitForIdle()
            assertEquals(listOf(""), emitted.toList())

            mainClock.autoAdvance = false
            for (next in listOf("k", "ke", "key", "keyw", "keyword")) {
                edt { input = next }
                mainClock.advanceTimeBy(25L)
                mainClock.advanceTimeByFrame()
            }
            // Still inside debounce window after last edit -> none of the intermediate strings emitted
            assertEquals(listOf(""), emitted.toList())

            mainClock.advanceTimeBy(200L)
            mainClock.advanceTimeByFrame()
            assertEquals(listOf("", "keyword"), emitted.toList())

            // Clearing immediately resets without waiting 160ms
            edt { input = "" }
            mainClock.advanceTimeByFrame()
            mainClock.advanceTimeByFrame()
            assertEquals(listOf("", "keyword", ""), emitted.toList())
        }
}
