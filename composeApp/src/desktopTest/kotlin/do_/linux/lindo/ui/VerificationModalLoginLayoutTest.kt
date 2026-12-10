package do_.linux.lindo.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import do_.linux.lindo.core.network.WebPagePurpose
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class VerificationModalLoginLayoutTest {
    private fun <T> edt(block: () -> T): T {
        if (SwingUtilities.isEventDispatchThread()) return block()
        var result: Result<T>? = null
        SwingUtilities.invokeAndWait { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    @Test
    fun loginModalTopBarExposesHideKeyboardEscapeHatchWithoutAffectingVerificationCard() =
        runDesktopComposeUiTest(width = 412, height = 915) {
            var imeVisible by mutableStateOf(true)
            var hideClicks = 0
            setContent {
                VerificationModalScaffold(
                    purpose = WebPagePurpose.LOGIN,
                    host = "linux.do",
                    toolbarTitle = "登录 linux.do",
                    onReload = {},
                    onDismiss = {},
                    topBarAction = if (imeVisible) {
                        {
                            TextButton(
                                onClick = {
                                    hideClicks++
                                    imeVisible = false
                                },
                                modifier = Modifier
                                    .heightIn(min = 36.dp)
                                    .testTag(VerificationModalTestTags.HIDE_KEYBOARD_BUTTON),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("收起键盘")
                            }
                        }
                    } else null
                ) {
                    Box(Modifier.fillMaxSize())
                }
            }
            waitForIdle()
            edt {
                onNodeWithTag(VerificationModalTestTags.TOP_BAR).assertIsDisplayed()
                onNodeWithTag(VerificationModalTestTags.HIDE_KEYBOARD_BUTTON).assertIsDisplayed()
            }
            captureVerificationScreenshot("mobile-login-topbar-hide-keyboard")
            edt {
                onNodeWithTag(VerificationModalTestTags.HIDE_KEYBOARD_BUTTON).performClick()
            }
            waitForIdle()
            assertEquals(1, hideClicks)
            edt {
                onAllNodesWithTag(VerificationModalTestTags.HIDE_KEYBOARD_BUTTON).assertCountEquals(0)
            }
        }
}
