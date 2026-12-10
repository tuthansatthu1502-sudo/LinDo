package do_.linux.lindo

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class AndroidMiniAppCrashGuardTest {

    @Test
    fun idempotentReleaseRegistryPreventsDoubleDestroyAcrossRendererCrashAndOnRelease() {
        val registry = IdempotentReleaseRegistry<Any>()
        val modalViewA = Any()
        val modalViewB = Any()

        assertFalse(registry.isReleased(modalViewA))
        assertTrue(registry.tryClaimRelease(modalViewA))
        assertTrue(registry.isReleased(modalViewA))

        // Second release (e.g. AndroidView.onRelease after onRenderProcessGone) must be a no-op
        assertFalse(registry.tryClaimRelease(modalViewA))
        assertTrue(registry.isReleased(modalViewA))

        // Unrelated instance remains unaffected
        assertFalse(registry.isReleased(modalViewB))
        assertTrue(registry.tryClaimRelease(modalViewB))
    }

    @Test
    fun contextFallbackRecoversWhenAndroid16Or17ActivityResourcesRedirectFails() {
        var fallbackCalls = 0
        val primaryOk = createWithContextFallback(
            hasDistinctFallbackContext = true,
            createPrimary = { "activity-webview" },
            createFallback = {
                fallbackCalls++
                "app-webview"
            }
        )
        assertEquals("activity-webview", primaryOk.value)
        assertFalse(primaryOk.usedApplicationContextFallback)
        assertNull(primaryOk.primaryError)
        assertEquals(0, fallbackCalls)

        val simulatedResFailure = RuntimeException("Resources\$NotFoundException: failed to redirect ResourcesImpl")
        val recovered = createWithContextFallback(
            hasDistinctFallbackContext = true,
            createPrimary = { throw simulatedResFailure },
            createFallback = {
                fallbackCalls++
                "app-webview"
            }
        )
        assertEquals("app-webview", recovered.value)
        assertTrue(recovered.usedApplicationContextFallback)
        assertSame(simulatedResFailure, recovered.primaryError)
        assertNull(recovered.fallbackError)
        assertEquals(1, fallbackCalls)

        val fallbackFailure = IllegalStateException("MissingWebViewPackageException")
        val totalFailure = createWithContextFallback<String>(
            hasDistinctFallbackContext = true,
            createPrimary = { throw simulatedResFailure },
            createFallback = { throw fallbackFailure }
        )
        assertNull(totalFailure.value)
        assertTrue(totalFailure.usedApplicationContextFallback)
        assertSame(simulatedResFailure, totalFailure.primaryError)
        assertSame(fallbackFailure, totalFailure.fallbackError)

        var skippedFallbackCalls = 0
        val noDistinctFallback = createWithContextFallback<String>(
            hasDistinctFallbackContext = false,
            createPrimary = { throw simulatedResFailure },
            createFallback = {
                skippedFallbackCalls++
                "should-not-run"
            }
        )
        assertNull(noDistinctFallback.value)
        assertFalse(noDistinctFallback.usedApplicationContextFallback)
        assertNotNull(noDistinctFallback.primaryError)
        assertEquals(0, skippedFallbackCalls)
    }

    @Test
    fun composeWebViewKeyDispatchClassifierMatchesOnlyFocusAndKeyNodeRaces() {
        assertTrue(
            isComposeWebViewKeyDispatchCrash(
                IllegalStateException("KeyEvent can't be processed because this key input node is not active.")
            )
        )
        assertTrue(
            isComposeWebViewKeyDispatchCrash(
                IllegalStateException("FocusTarget node is detached")
            )
        )

        val syntheticStackErr = IllegalStateException("unexpected inactive node").apply {
            stackTrace = arrayOf(
                StackTraceElement(
                    "androidx.compose.ui.input.key.KeyInputModifier",
                    "processKeyInput",
                    "KeyInputModifier.kt",
                    88
                )
            )
        }
        assertTrue(isComposeWebViewKeyDispatchCrash(syntheticStackErr))

        assertFalse(isComposeWebViewKeyDispatchCrash(IllegalStateException("Unrelated database state error")))
        assertFalse(isComposeWebViewKeyDispatchCrash(IllegalArgumentException("KeyEvent invalid arg")))
    }

    @Test
    fun videoPreviewPreflightBlocksMiniAppsRedEnvelopesHtmlAndNonVideoAssets() {
        val blockedUrls = listOf(
            "",
            "   ",
            "javascript:alert(1)",
            "data:text/html;base64,PGh0bWw+",
            "blob:https://linux.do/1234",
            "https://linux.do/apps/019a2a58-0000-7000-8000-000000000001",
            "https://linux.do/apps-sandbox/widget?id=1",
            "https://linux.do/mapp/demo",
            "https://mapp.linux.do/app/1",
            "https://app.linux.do/tool",
            "https://credit.linux.do/redenvelope/123456",
            "https://cdk.linux.do/receive/abc",
            "https://connect.linux.do/",
            "https://linux.do/t/topic/12345",
            "https://linux.do/challenge",
            "https://example.com/miniapp/index.html",
            "https://example.com/api/data.json",
            "https://cdn.example.com/icon.svg",
            "https://cdn.example.com/cover.png",
            "https://cdn.example.com/archive.zip"
        )
        for (u in blockedUrls) {
            assertTrue(isProbableNonVideoPreviewUrl(u), "Expected non-video preview block for: $u")
        }

        val allowedUrls = listOf(
            "https://linux.do/uploads/short-url/abc123.mp4",
            "https://linux.do/uploads/default/original/4X/demo.webm",
            "https://cdn.ldstatic.com/uploads/clip.mov",
            "https://video.example.com/stream/12345?token=xyz"
        )
        for (u in allowedUrls) {
            assertFalse(isProbableNonVideoPreviewUrl(u), "Expected video preview allowed for: $u")
        }
    }

    @Test
    fun videoPreviewContentTypeGuardRejectsHtmlJsonSvgAndAcceptsVideoStreams() {
        assertTrue(isAcceptableVideoPreviewContentType(null))
        assertTrue(isAcceptableVideoPreviewContentType(""))
        assertTrue(isAcceptableVideoPreviewContentType("video/mp4"))
        assertTrue(isAcceptableVideoPreviewContentType("video/webm; codecs=vp9"))
        assertTrue(isAcceptableVideoPreviewContentType("application/octet-stream"))
        assertTrue(isAcceptableVideoPreviewContentType("application/vnd.apple.mpegurl"))

        assertFalse(isAcceptableVideoPreviewContentType("text/html; charset=utf-8"))
        assertFalse(isAcceptableVideoPreviewContentType("application/xhtml+xml"))
        assertFalse(isAcceptableVideoPreviewContentType("application/json"))
        assertFalse(isAcceptableVideoPreviewContentType("text/plain"))
        assertFalse(isAcceptableVideoPreviewContentType("image/svg+xml"))
        assertFalse(isAcceptableVideoPreviewContentType("image/png"))
        assertFalse(isAcceptableVideoPreviewContentType("audio/mpeg"))
        assertFalse(isAcceptableVideoPreviewContentType("application/pdf"))
    }

    @Test
    fun mediaProbeDecisionAllowsRedirectedCdnVideosAndRejectsHtmlOrHttpErrors() {
        // Redirected CDN video (statusCode/contentType cleared when advancing off linux.do)
        assertTrue(
            shouldExtractVideoPreviewFromProbe(
                ResolvedMediaPlaybackProbe("https://cdn.ldstatic.com/uploads/clip.mp4")
            )
        )
        // Direct 302 probe with Discourse's text/html redirect body still allowed
        assertTrue(
            shouldExtractVideoPreviewFromProbe(
                ResolvedMediaPlaybackProbe(
                    url = "https://cdn.ldstatic.com/uploads/clip.mp4",
                    statusCode = 302,
                    contentType = "text/html; charset=utf-8"
                )
            )
        )
        // Terminal 200 text/html (e.g. Cloudflare page or mini-app page) must NEVER enter MediaMetadataRetriever
        assertFalse(
            shouldExtractVideoPreviewFromProbe(
                ResolvedMediaPlaybackProbe(
                    url = "https://linux.do/uploads/short-url/fake.mp4",
                    statusCode = 200,
                    contentType = "text/html; charset=utf-8"
                )
            )
        )
        // Terminal 403/404 must NEVER enter MediaMetadataRetriever
        assertFalse(
            shouldExtractVideoPreviewFromProbe(
                ResolvedMediaPlaybackProbe(
                    url = "https://linux.do/uploads/short-url/missing.mp4",
                    statusCode = 403,
                    contentType = "video/mp4"
                )
            )
        )
    }
}
