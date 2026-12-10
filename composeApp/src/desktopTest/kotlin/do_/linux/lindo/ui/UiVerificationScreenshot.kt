package do_.linux.lindo.ui

import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import java.io.File
import javax.imageio.ImageIO
import javax.swing.SwingUtilities

/**
 * Saves a real Skiko-rendered PNG snapshot from a Compose Multiplatform desktop UI test into
 * `<repoRoot>/build/ui-verify/compose/<name>.png` (or `LINDO_UI_SCREENSHOT_DIR` when overridden).
 *
 * Set `LINDO_UI_SCREENSHOTS=0` to disable writing files.
 */
@OptIn(ExperimentalTestApi::class)
internal fun DesktopComposeUiTest.captureVerificationScreenshot(name: String): File? {
    if (System.getenv("LINDO_UI_SCREENSHOTS") == "0" ||
        System.getProperty("lindo.ui.screenshots") == "false"
    ) {
        return null
    }
    val dir = resolveVerificationScreenshotDir()
    dir.mkdirs()
    val safeName = name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
    val outputFile = File(dir, "$safeName.png")

    waitForIdle()
    val bufferedImage = if (SwingUtilities.isEventDispatchThread()) {
        captureToImage().toAwtImage()
    } else {
        var captured: java.awt.image.BufferedImage? = null
        var failure: Throwable? = null
        SwingUtilities.invokeAndWait {
            try {
                captured = captureToImage().toAwtImage()
            } catch (t: Throwable) {
                failure = t
            }
        }
        failure?.let { throw it }
        captured!!
    }
    ImageIO.write(bufferedImage, "png", outputFile)
    println("[ui-verify] saved Compose screenshot: ${outputFile.absolutePath}")
    return outputFile
}

private fun resolveVerificationScreenshotDir(): File {
    val explicit = System.getProperty("lindo.ui.screenshotDir")?.trim()?.takeIf { it.isNotEmpty() }
        ?: System.getenv("LINDO_UI_SCREENSHOT_DIR")?.trim()?.takeIf { it.isNotEmpty() }
    if (explicit != null) {
        return File(explicit)
    }
    val cwd = File(System.getProperty("user.dir")).canonicalFile
    val repoRoot = if (cwd.name == "composeApp" && cwd.parentFile != null) {
        cwd.parentFile
    } else {
        cwd
    }
    return File(repoRoot, "build/ui-verify/compose")
}
