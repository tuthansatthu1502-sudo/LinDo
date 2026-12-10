package do_.linux.lindo.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import do_.linux.lindo.core.network.WebPagePurpose
import do_.linux.lindo.core.render.DiscourseAstParser
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class RedEnvelopeAndCompactSheetUiTest {
    private fun <T> edt(block: () -> T): T {
        if (SwingUtilities.isEventDispatchThread()) return block()
        var result: Result<T>? = null
        SwingUtilities.invokeAndWait { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    @Test
    fun iframeMiniAppRendersNativeSpecialCardNeverVideoPlayer() =
        runDesktopComposeUiTest(width = 412, height = 840) {
            val opened = mutableListOf<String>()
            val nodes = DiscourseAstParser.parseCookedHtml(
                """
                <iframe src="https://linux.do/apps/019a" title="❄LDC红包分发"></iframe>
                <iframe src="https://player.bilibili.com/player.html?bvid=BV1xx"></iframe>
                <p><a href="https://credit.linux.do/redenvelope/777">https://credit.linux.do/redenvelope/777</a></p>
                """.trimIndent()
            )
            setContent {
                PostRichContent(
                    nodes = nodes,
                    palette = LocalPalette.current,
                    onOpenLink = { opened += it }
                )
            }
            waitForIdle()
            edt {
                // Neither LINUX DO mini-app iframe nor Bilibili iframe should render the dark video player box
                onAllNodesWithTag("inline_video_player_card").assertCountEquals(0)
                onAllNodesWithTag("forum_special_embed_card_red_envelope").assertCountEquals(2)
                onNodeWithTag("generic_iframe_embed_card").assertIsDisplayed()
            }
            edt {
                onAllNodesWithTag("forum_special_embed_card_red_envelope")[0].performClick()
            }
            waitForIdle()
            assertEquals(listOf("https://linux.do/apps/019a"), opened)
        }

    @Test
    fun compactBrowseSheetExposesBackAndExternalBrowserControls() =
        runDesktopComposeUiTest(width = 412, height = 915) {
            var backClicks = 0
            var externalClicks = 0
            setContent {
                VerificationModalScaffold(
                    purpose = WebPagePurpose.BROWSE,
                    host = "credit.linux.do",
                    toolbarTitle = "LDC 积分红包",
                    compactSheet = true,
                    canGoBack = true,
                    onGoBack = { backClicks++ },
                    onOpenExternal = { externalClicks++ },
                    onReload = {},
                    onDismiss = {}
                ) {
                    Box(Modifier.fillMaxSize())
                }
            }
            waitForIdle()
            edt {
                onNodeWithTag(VerificationModalTestTags.COMPACT_SHEET).assertIsDisplayed()
                onNodeWithTag(VerificationModalTestTags.BACK_BUTTON).assertIsDisplayed()
                onNodeWithTag(VerificationModalTestTags.EXTERNAL_BUTTON).assertIsDisplayed()
                onNodeWithTag(VerificationModalTestTags.BACK_BUTTON).performClick()
                onNodeWithTag(VerificationModalTestTags.EXTERNAL_BUTTON).performClick()
            }
            assertEquals(1, backClicks)
            assertEquals(1, externalClicks)
        }

    @Test
    fun externalOneboxRendersCoverPreviewImageAndRoutesClickToLink() =
        runDesktopComposeUiTest(width = 412, height = 840) {
            val pngBytes = java.io.ByteArrayOutputStream().also { out ->
                val img = java.awt.image.BufferedImage(160, 90, java.awt.image.BufferedImage.TYPE_INT_ARGB)
                javax.imageio.ImageIO.write(img, "png", out)
            }.toByteArray()
            val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
            server.createContext("/og-cover.png") { ex ->
                ex.responseHeaders.add("Content-Type", "image/png")
                ex.sendResponseHeaders(200, pngBytes.size.toLong())
                ex.responseBody.use { it.write(pngBytes) }
            }
            server.start()
            val coverUrl = "http://127.0.0.1:${server.address.port}/og-cover.png"
            try {
                val opened = mutableListOf<String>()
                val nodes = DiscourseAstParser.parseCookedHtml(
                    """
                    <aside class="onebox allowlistedgeneric" data-onebox-src="https://fm.example.com/">
                      <header class="source">
                        <img src="https://fm.example.com/favicon.ico" class="site-icon" width="32" height="32">
                        <a href="https://fm.example.com/">李志 FM</a>
                      </header>
                      <article class="onebox-body">
                        <div class="aspect-image-full-size"><img src="$coverUrl" class="thumbnail"></div>
                        <h3><a href="https://fm.example.com/">李志 FM</a></h3>
                        <p>李志 黑胶在线播放器</p>
                      </article>
                    </aside>
                    """.trimIndent()
                )
                setContent {
                    PostRichContent(
                        nodes = nodes,
                        palette = LocalPalette.current,
                        onOpenLink = { opened += it }
                    )
                }
                waitForIdle()
                edt {
                    onNodeWithTag("onebox_cover_image", useUnmergedTree = true).assertIsDisplayed()
                    onNodeWithText("李志 黑胶在线播放器", useUnmergedTree = true).assertIsDisplayed()
                    onNodeWithText("李志 FM", substring = true).performClick()
                }
                assertEquals(listOf("https://fm.example.com/"), opened)
            } finally {
                server.stop(0)
            }
        }
}
