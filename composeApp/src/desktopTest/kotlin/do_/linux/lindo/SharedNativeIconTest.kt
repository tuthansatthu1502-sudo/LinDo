package do_.linux.lindo

import do_.linux.lindo.ui.*
import java.io.File
import kotlin.test.*

class SharedNativeIconTest {
    @Test fun sharedArtworkRendersWithBothSystemBackgrounds() {
        for (dark in listOf(false, true)) {
            AppAppearance.systemDark = dark
            LinDoIconArtwork.entries.forEach { art ->
                val image = DesktopAppIconManager.render(LinDoAppIcon(art, LinDoIconBackground.System))
                assertEquals(512, image.width)
                assertEquals(if (dark) 0xff121212.toInt() else -1, image.getRGB(256, 40))
                assertEquals(0, image.getRGB(0, 0))
            }
        }
    }

    @Test fun allChoicesRenderAndHaveMatchingAndroidResources() {
        assertEquals(10, LinDoIconArtwork.entries.size)
        assertEquals(33, LinDoAppIcon.Choices.size)

        AppAppearance.systemDark = false
        LinDoAppIcon.Choices.forEach { choice ->
            val image = DesktopAppIconManager.render(choice)
            assertEquals(512, image.width)
            val expectedBg = when (choice.background) {
                LinDoIconBackground.System, LinDoIconBackground.White -> -1
                LinDoIconBackground.Black -> 0xff121212.toInt()
                LinDoIconBackground.Amber -> 0xfff6b73c.toInt()
                LinDoIconBackground.Blue -> 0xff1677ff.toInt()
                LinDoIconBackground.Green -> 0xff07c160.toInt()
            }
            assertEquals(expectedBg, image.getRGB(256, 40), "Unexpected backdrop pixel for ${choice.key}")
            assertEquals(0, image.getRGB(0, 0))
        }

        val androidMain = sequenceOf(File("src/androidMain"), File("composeApp/src/androidMain"))
            .first { it.isDirectory }
        val manifest = androidMain.resolve("AndroidManifest.xml").readText()
        val v26Dir = androidMain.resolve("res/mipmap-anydpi-v26")
        val legacyDir = androidMain.resolve("res/mipmap-anydpi")
        LinDoAppIcon.Choices.forEach { choice ->
            val iconResName = if (choice == LinDoAppIcon.Classic) "ic_launcher" else "ic_lindo_${choice.key}"
            assertEquals(
                "do_.linux.lindo.LauncherIcon_${choice.key}",
                launcherIconComponentClassName(choice),
                "Launcher icon alias class name must stay anchored to manifest namespace (safe for .preview / .christmas)"
            )
            assertTrue(
                manifest.contains("android:name=\".LauncherIcon_${choice.key}\""),
                "Missing activity-alias for ${choice.key} in AndroidManifest.xml"
            )
            assertTrue(
                manifest.contains("android:icon=\"@mipmap/$iconResName\""),
                "Missing @mipmap/$iconResName reference for ${choice.key} in AndroidManifest.xml"
            )
            assertTrue(
                v26Dir.resolve("$iconResName.xml").isFile,
                "Missing mipmap-anydpi-v26/$iconResName.xml"
            )
            if (choice != LinDoAppIcon.Classic) {
                assertTrue(
                    legacyDir.resolve("$iconResName.xml").isFile,
                    "Missing mipmap-anydpi/$iconResName.xml"
                )
            }
        }
    }
}
