package do_.linux.lindo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import do_.linux.lindo.core.network.DetectedMobileVpnApp
import do_.linux.lindo.core.network.EchRoutingPolicy
import do_.linux.lindo.core.network.EchRuntimeSnapshot
import do_.linux.lindo.core.network.MobileVpnBypassSnapshot
import do_.linux.lindo.core.network.VpnBypassAssistantBridge
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class VpnBypassAssistantUiTest {
    @BeforeTest
    fun prepare() {
        EchRoutingPolicy.resetForTest()
        EchRoutingPolicy.publishSnapshot(EchRuntimeSnapshot(supported = true))
        VpnBypassAssistantBridge.resetForTest()
    }

    @AfterTest
    fun tearDown() {
        VpnBypassAssistantBridge.resetForTest()
        EchRoutingPolicy.resetForTest()
    }

    @Test
    fun expandsShowsBlockedStateRechecksToBypassedAndOpensApp() = runDesktopComposeUiTest(width = 390, height = 640) {
        val openedPackages = mutableListOf<String>()
        var recheckCount = 0
        EchRoutingPolicy.publishSnapshot(
            EchRuntimeSnapshot(
                supported = true,
                active = false,
                vpnActive = true,
                vpnLockdownYielded = true
            )
        )
        VpnBypassAssistantBridge.scanProvider = {
            MobileVpnBypassSnapshot(
                appPackageName = "do_.linux.lindo",
                vpnTransportActive = true,
                installedApps = listOf(
                    DetectedMobileVpnApp(
                        id = "flclash",
                        name = "FlClash",
                        packageName = "com.follow.clash",
                        guideZh = "工具 → 访问控制 → 黑名单勾选 Lindo 后重连",
                        ruleSnippet = "rules:\n  - PROCESS-NAME,do_.linux.lindo,DIRECT"
                    ),
                    DetectedMobileVpnApp(
                        id = "v2rayng",
                        name = "v2rayNG",
                        packageName = "com.v2ray.ang",
                        guideZh = "设置 → 分应用代理 → 绕过模式勾选 Lindo 后重连",
                        ruleSnippet = "do_.linux.lindo"
                    )
                )
            )
        }
        VpnBypassAssistantBridge.recheckHandler = {
            recheckCount++
            EchRoutingPolicy.publishSnapshot(
                EchRuntimeSnapshot(
                    supported = true,
                    active = true,
                    vpnActive = true,
                    bypassVpnBound = true,
                    vpnLockdownYielded = false
                )
            )
            VpnBypassAssistantBridge.scanProvider?.invoke()
        }
        VpnBypassAssistantBridge.openAppHandler = { pkg ->
            openedPackages += pkg
            true
        }

        val palette = buildLinDoPalette(false)
        setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalPalette provides palette, LocalLinDoAnimations provides false) {
                    Column(Modifier.fillMaxSize().background(palette.canvas).padding(12.dp)) {
                        NetworkRoutingSetting(initialExpanded = true)
                    }
                }
            }
        }

        onAllNodesWithTag(VpnBypassTestTags.CONTENT).assertCountEquals(0)
        onNodeWithText("需放行").assertIsDisplayed()
        onNodeWithTag(VpnBypassTestTags.TOGGLE).performClick()
        waitForIdle()

        onNodeWithTag(VpnBypassTestTags.CONTENT).assertIsDisplayed()
        onNodeWithText("直连被拦截，按步骤放行后点「重新检测」").assertIsDisplayed()
        onNodeWithText("FlClash").assertIsDisplayed()
        onNodeWithText("v2rayNG").assertIsDisplayed()

        onNodeWithText("复制包名并打开 FlClash").performClick()
        waitForIdle()
        assertEquals(listOf("com.follow.clash"), openedPackages)

        onNodeWithTag(VpnBypassTestTags.RECHECK).performClick()
        waitForIdle()

        assertEquals(1, recheckCount)
        onNodeWithText("已绕过").assertIsDisplayed()
        onNodeWithText("直连已生效，无需配置").assertIsDisplayed()
        onNodeWithText("直连已生效").assertIsDisplayed()
    }
}
