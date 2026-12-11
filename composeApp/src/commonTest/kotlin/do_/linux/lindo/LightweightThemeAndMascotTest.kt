package do_.linux.lindo

import androidx.compose.ui.graphics.Color
import do_.linux.lindo.core.network.UserApiKeyAuthManager
import do_.linux.lindo.ui.BrandThemeOption
import do_.linux.lindo.ui.CommunityCustomization
import do_.linux.lindo.ui.LinDoVisualStyle
import do_.linux.lindo.ui.buildLinDoPalette
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LightweightThemeAndMascotTest {

    @AfterTest
    fun tearDown() {
        UserApiKeyAuthManager.onPersistThemeStyle = null
        UserApiKeyAuthManager.uiThemeStyle = "STANDARD"
        CommunityCustomization.onPersist = null
        CommunityCustomization.restore(false, false, null, false, true, null, false)
    }

    @Test
    fun visualStyleKeyNormalizationDefaultsToStandard() {
        assertEquals(LinDoVisualStyle.STANDARD, LinDoVisualStyle.fromKey(null))
        assertEquals(LinDoVisualStyle.STANDARD, LinDoVisualStyle.fromKey(""))
        assertEquals(LinDoVisualStyle.STANDARD, LinDoVisualStyle.fromKey("unknown"))
        assertEquals(LinDoVisualStyle.LIGHTWEIGHT, LinDoVisualStyle.fromKey("LIGHTWEIGHT"))
        assertEquals(LinDoVisualStyle.LIGHTWEIGHT, LinDoVisualStyle.fromKey(" lightweight "))
    }

    @Test
    fun buildLinDoPaletteDistinguishesStandardAndLightweightCleanly() {
        val stdLight = buildLinDoPalette(isDark = false, option = BrandThemeOption.WARM_ORANGE)
        assertFalse(stdLight.isLightweight)
        assertEquals(Color(0xFFF4F6F8), stdLight.canvas)

        val liteLight = buildLinDoPalette(
            isDark = false,
            option = BrandThemeOption.WARM_ORANGE,
            visualStyle = LinDoVisualStyle.LIGHTWEIGHT
        )
        assertTrue(liteLight.isLightweight)
        assertEquals(Color(0xFFFFFFFF), liteLight.canvas)
        assertEquals(Color(0xFFFAFAFB), liteLight.feedSurface)
        assertEquals(Color(0xFF111827), liteLight.accent)
        assertEquals(Color(0xFFF3F4F6), liteLight.successContainer)
        assertEquals(Color(0xFF111827), liteLight.onSuccessContainer)

        val liteDark = buildLinDoPalette(
            isDark = true,
            option = BrandThemeOption.WARM_ORANGE,
            visualStyle = LinDoVisualStyle.LIGHTWEIGHT
        )
        assertTrue(liteDark.isLightweight)
        assertEquals(Color(0xFF111214), liteDark.canvas)
        assertEquals(Color(0xFF141619), liteDark.feedSurface)
        assertEquals(Color(0xFFECEEF2), liteDark.accent)
        assertEquals(Color(0xFF1A1D22), liteDark.successContainer)
        assertEquals(Color(0xFFECEEF2), liteDark.onSuccessContainer)
    }

    @Test
    fun themeStylePreferenceNormalizesAndInvokesPersistenceCallback() {
        val written = mutableListOf<String>()
        UserApiKeyAuthManager.onPersistThemeStyle = { written.add(it) }

        UserApiKeyAuthManager.updateThemeStylePref("lightweight")
        assertEquals("LIGHTWEIGHT", UserApiKeyAuthManager.uiThemeStyle)
        assertEquals(listOf("LIGHTWEIGHT"), written)

        UserApiKeyAuthManager.updateThemeStylePref("bogus")
        assertEquals("STANDARD", UserApiKeyAuthManager.uiThemeStyle)
        assertEquals(listOf("LIGHTWEIGHT", "STANDARD"), written)
    }

    @Test
    fun hideMascotDefaultsOffAndRestoresCleanly() {
        assertFalse(CommunityCustomization.preferences.hideMascot)
        CommunityCustomization.restore(false, false, null, false, true, null, hideMascot = true)
        assertTrue(CommunityCustomization.preferences.hideMascot)
    }
}
