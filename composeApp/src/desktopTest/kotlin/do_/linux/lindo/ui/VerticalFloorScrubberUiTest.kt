package do_.linux.lindo.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class VerticalFloorScrubberUiTest {

    @Test
    fun scrubberHasRightEdgeSafeMarginAndJumpsOnceOnRelease() =
        runDesktopComposeUiTest(width = 360, height = 640) {
            val jumped = mutableListOf<Int>()
            setContent {
                MaterialTheme {
                    Box(modifier = Modifier.size(width = 360.dp, height = 640.dp)) {
                        VerticalFloorScrubber(
                            enabled = true,
                            currentFloor = 1,
                            totalFloors = 100,
                            onJump = { jumped.add(it) },
                            modifier = Modifier.align(Alignment.CenterEnd)
                        )
                    }
                }
            }

            val scrubber = onNodeWithTag("vertical_floor_scrubber")
            scrubber.assertIsDisplayed()
            val bounds = scrubber.getUnclippedBoundsInRoot()
            assertTrue(
                360.dp - bounds.right >= 8.dp,
                "Expected >= 8.dp right-edge safe margin for back gesture, got ${360.dp - bounds.right}"
            )

            scrubber.performTouchInput {
                down(topCenter)
                moveBy(Offset(0f, height * 0.5f))
            }
            waitForIdle()
            assertTrue(jumped.isEmpty(), "Must not jump mid-drag, got $jumped")
            onNodeWithTag("vertical_floor_scrubber_bubble").assertIsDisplayed()

            scrubber.performTouchInput { up() }
            waitForIdle()
            assertEquals(1, jumped.size, "Expected exactly 1 jump on release, got $jumped")
            assertTrue(jumped.single() in 45..60, "Expected midpoint floor in 45..60, got ${jumped.single()}")
        }

    @Test
    fun scrubberHiddenWhenDisabledOrSingleFloor() =
        runDesktopComposeUiTest(width = 360, height = 640) {
            setContent {
                MaterialTheme {
                    Box(modifier = Modifier.size(width = 360.dp, height = 640.dp)) {
                        VerticalFloorScrubber(
                            enabled = false,
                            currentFloor = 1,
                            totalFloors = 50,
                            onJump = {},
                            modifier = Modifier.align(Alignment.CenterEnd)
                        )
                        VerticalFloorScrubber(
                            enabled = true,
                            currentFloor = 1,
                            totalFloors = 1,
                            onJump = {},
                            modifier = Modifier.align(Alignment.BottomEnd)
                        )
                    }
                }
            }
            waitForIdle()
            assertEquals(0, onAllNodesWithTag("vertical_floor_scrubber").fetchSemanticsNodes().size)
        }
}
