package io.github.morphling0717.canto.remote

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.morphling0717.canto.remote.core.design.CantoTheme
import io.github.morphling0717.canto.remote.ui.components.ShortwaveDial
import io.github.morphling0717.canto.remote.ui.components.StudioFader
import io.github.morphling0717.canto.remote.ui.components.SwipeableTrackRow
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class CantoGestureInstrumentedTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun studioFader_survivesRapidParentRecompositionDuringDrag() {
        var liveChanges = 0
        var committedValue = -1f

        composeRule.setContent {
            CantoTheme(isPlaybill = false, coverPalette = null) {
                var externalTick by remember { mutableFloatStateOf(15f) }
                // Simulate 100ms live playback progress recompositions while user drags
                LaunchedEffect(Unit) {
                    repeat(40) {
                        delay(80L)
                        externalTick += 0.25f
                    }
                }
                Box(Modifier.fillMaxWidth().padding(16.dp)) {
                    StudioFader(
                        value = externalTick,
                        min = 0f,
                        max = 200f,
                        step = 0.5f,
                        valueLabel = { "${it.toInt()}s" },
                        onValueChange = { liveChanges += 1 },
                        onValueChangeFinished = { committedValue = it },
                        modifier = Modifier.testTag("seek_fader"),
                    )
                }
            }
        }

        composeRule.onNodeWithTag("seek_fader").performTouchInput {
            val yCenter = centerY
            val startX = width * 0.15f
            val endX = width * 0.80f
            down(Offset(startX, yCenter))
            // Drag across with natural vertical thumb-arc wobble (+12px / -8px)
            val steps = 16
            for (i in 1..steps) {
                val t = i.toFloat() / steps
                val x = startX + (endX - startX) * t
                val yArc = yCenter + if (i % 2 == 0) 8f else -6f
                advanceEventTime(20L)
                moveTo(Offset(x, yArc))
            }
            advanceEventTime(20L)
            up()
        }

        composeRule.waitForIdle()
        assertTrue("Expected continuous live changes during drag, got $liveChanges", liveChanges >= 6)
        assertTrue(
            "Expected committed seek near 160s (80% of 200s), got $committedValue",
            committedValue in 135f..180f,
        )
    }

    @Test
    fun studioFader_largeTapJumpsDirectlyToTargetWithoutZeroSnap() {
        var committed = -1f
        composeRule.setContent {
            CantoTheme(isPlaybill = false, coverPalette = null) {
                Box(Modifier.fillMaxWidth().padding(16.dp)) {
                    StudioFader(
                        value = 10f,
                        min = 0f,
                        max = 240f,
                        step = 0.5f,
                        onValueChange = {},
                        onValueChangeFinished = { committed = it },
                        modifier = Modifier.testTag("tap_fader"),
                    )
                }
            }
        }

        composeRule.onNodeWithTag("tap_fader").performTouchInput {
            val targetX = width * 0.75f
            down(Offset(targetX, centerY))
            advanceEventTime(40L)
            up()
        }

        composeRule.waitForIdle()
        assertTrue("Expected tap jump near 180s, got $committed", committed in 155f..205f)
    }

    @Test
    fun studioFader_yieldsCleanlyToVerticalScroll() {
        var committedCount = 0
        var scrollPos = 0

        composeRule.setContent {
            CantoTheme(isPlaybill = false, coverPalette = null) {
                val scroll = rememberScrollState()
                scrollPos = scroll.value
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(scroll)
                        .padding(16.dp),
                ) {
                    Spacer(Modifier.height(120.dp))
                    StudioFader(
                        value = 0.5f,
                        min = 0f,
                        max = 1f,
                        step = 0.01f,
                        onValueChange = {},
                        onValueChangeFinished = { committedCount += 1 },
                        modifier = Modifier.testTag("scroll_fader"),
                    )
                    repeat(25) {
                        Text("Stage Item $it", modifier = Modifier.height(64.dp))
                    }
                }
            }
        }

        composeRule.onNodeWithTag("scroll_fader").performTouchInput {
            val x = centerX
            down(Offset(x, centerY))
            for (i in 1..12) {
                advanceEventTime(16L)
                moveTo(Offset(x, centerY - i * 26f))
            }
            up()
        }

        composeRule.waitForIdle()
        assertEquals("Pure vertical scroll must NOT trigger fader commit", 0, committedCount)
        assertTrue("Parent verticalScroll should have scrolled, got $scrollPos", scrollPos > 30)
    }

    @Test
    fun swipeableTrackRow_leftAndRightSwipeTriggerExactCallbacks() {
        var rightCount = 0
        var leftCount = 0
        composeRule.setContent {
            CantoTheme(isPlaybill = false, coverPalette = null) {
                var recomposePulse by remember { mutableIntStateOf(0) }
                LaunchedEffect(Unit) {
                    repeat(15) {
                        delay(60L)
                        recomposePulse += 1
                    }
                }
                Box(Modifier.fillMaxWidth().padding(16.dp)) {
                    SwipeableTrackRow(
                        haptics = null,
                        rightLabel = "入队",
                        leftLabel = "插播",
                        onSwipeRight = { rightCount += 1 },
                        onSwipeLeft = { leftCount += 1 },
                        modifier = Modifier.testTag("swipe_row"),
                    ) {
                        Text("Track Row #$recomposePulse", modifier = Modifier.fillMaxWidth().padding(18.dp))
                    }
                }
            }
        }

        composeRule.onNodeWithTag("swipe_row").performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        assertEquals("Swipe right should fire onSwipeRight", 1, rightCount)

        composeRule.onNodeWithTag("swipe_row").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        assertEquals("Swipe left should fire onSwipeLeft", 1, leftCount)
    }

    @Test
    fun shortwaveDial_switchesProviderCleanly() {
        var selected by mutableStateOf("all")
        composeRule.setContent {
            CantoTheme(isPlaybill = false, coverPalette = null) {
                ShortwaveDial(
                    selectedProvider = selected,
                    onSelect = { selected = it },
                    haptics = null,
                )
            }
        }

        composeRule.onNodeWithText("B站音频").performClick()
        composeRule.waitForIdle()
        assertEquals("bilibili", selected)

        composeRule.onNodeWithText("QQ音乐").performClick()
        composeRule.waitForIdle()
        assertEquals("qq", selected)
    }
}
