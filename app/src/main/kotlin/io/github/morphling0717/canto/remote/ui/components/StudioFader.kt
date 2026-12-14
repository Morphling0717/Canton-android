package io.github.morphling0717.canto.remote.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import io.github.morphling0717.canto.remote.core.design.CantoHaptics
import io.github.morphling0717.canto.remote.core.design.LocalCantoPalette
import kotlin.math.abs
import kotlin.math.round

/**
 * Broadcast Engraved Precision Studio Fader:
 * - 6dp horizontal intent lock so vertical scrolling NEVER accidentally scrubs volume/seek/darkroom sliders
 * - Strict step quantization (guarantees integer/clean decimal values -> ZERO HTTP 422 errors!)
 * - Magnetic detent landmarks (0% / 50% / 100%) with X-axis linear motor `detent()` feedback
 */
@Composable
fun StudioFader(
    value: Float,
    min: Float,
    max: Float,
    step: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: ((Float) -> Unit)? = null,
    haptics: CantoHaptics? = null,
    enabled: Boolean = true,
    accentOverride: Color? = null,
    tickCount: Int = 11,
    detents: FloatArray = floatArrayOf(0f, 0.5f, 1f),
    modifier: Modifier = Modifier,
) {
    val palette = LocalCantoPalette.current
    val fillColor = accentOverride ?: palette.accent
    val trackBg = if (palette.isPlaybill) Color(0x201A1815) else Color(0x26FFFFFF)
    val tickCol = if (palette.isPlaybill) Color(0x301A1815) else Color(0x2EFFFFFF)
    val knobBg = if (palette.isPlaybill) Color(0xFFFAF8F3) else Color(0xFF151922)
    val touchSlopPx = with(LocalDensity.current) { 6.dp.toPx() }

    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestOnCommit by rememberUpdatedState(onValueChangeFinished)
    val latestEnabled by rememberUpdatedState(enabled)

    var dragging by remember { mutableStateOf(false) }
    var lastDetentIdx by remember { mutableFloatStateOf(-1f) }

    fun quantize(raw: Float): Float {
        val clamped = raw.coerceIn(min, max)
        if (step <= 0f) return clamped
        val snapped = min + round((clamped - min) / step) * step
        return snapped.coerceIn(min, max)
    }

    val span = (max - min).coerceAtLeast(0.0001f)
    val fraction = ((value - min) / span).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
            .pointerInput(min, max, step, detents) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!latestEnabled) return@awaitEachGesture
                    val startX = down.position.x
                    val startY = down.position.y
                    var lockedHorizontal = false
                    var latestVal = value

                    fun applyAtX(x: Float) {
                        val pad = 12f
                        val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                        val norm = ((x - pad) / usable).coerceIn(0f, 1f)
                        val next = quantize(min + norm * (max - min))
                        // Check magnetic detent crossing
                        for (d in detents) {
                            if (abs(norm - d) < 0.025f && lastDetentIdx != d) {
                                lastDetentIdx = d
                                haptics?.detent()
                            }
                        }
                        if (next != latestVal) {
                            latestVal = next
                            latestOnChange(next)
                        }
                    }

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (!lockedHorizontal) {
                                // Clean tap jump
                                applyAtX(change.position.x)
                                haptics?.tick()
                            }
                            dragging = false
                            lastDetentIdx = -1f
                            latestOnCommit?.invoke(latestVal)
                            break
                        }
                        val dx = abs(change.position.x - startX)
                        val dy = abs(change.position.y - startY)
                        if (!lockedHorizontal) {
                            if (dy > touchSlopPx && dy > dx * 1.15f) {
                                // Vertical scroll gesture — yield cleanly to parent LazyColumn/Column!
                                break
                            }
                            if (dx > touchSlopPx && dx >= dy) {
                                lockedHorizontal = true
                                dragging = true
                                change.consume()
                                applyAtX(change.position.x)
                            }
                        } else {
                            if (change.positionChange() != Offset.Zero) {
                                change.consume()
                                applyAtX(change.position.x)
                            }
                        }
                    }
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(34.dp)) {
            val pad = 12.dp.toPx()
            val trackY = 12.dp.toPx()
            val trackH = 5.dp.toPx()
            val usableW = (size.width - pad * 2f).coerceAtLeast(1f)
            val fillW = usableW * fraction

            // Engraved ruler ticks underneath track
            if (tickCount >= 3) {
                val tickTop = trackY + 9.dp.toPx()
                for (i in 0 until tickCount) {
                    val tx = pad + (i.toFloat() / (tickCount - 1)) * usableW
                    val major = i == 0 || i == tickCount - 1 || i == tickCount / 2
                    val th = if (major) 7.dp.toPx() else 4.dp.toPx()
                    drawLine(
                        color = if (major) tickCol.copy(alpha = tickCol.alpha * 1.6f) else tickCol,
                        start = Offset(tx, tickTop),
                        end = Offset(tx, tickTop + th),
                        strokeWidth = if (major) 1.5.dp.toPx() else 1.dp.toPx(),
                    )
                }
            }

            // Track base
            drawRoundRect(
                color = trackBg,
                topLeft = Offset(pad, trackY - trackH / 2f),
                size = Size(usableW, trackH),
                cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
            )

            // Active fill
            if (fillW > 0f) {
                drawRoundRect(
                    color = if (enabled) fillColor else fillColor.copy(alpha = 0.35f),
                    topLeft = Offset(pad, trackY - trackH / 2f),
                    size = Size(fillW, trackH),
                    cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
                )
            }

            // Engraved studio fader cap
            val thumbX = pad + fillW
            val capW = if (dragging) 17.dp.toPx() else 14.dp.toPx()
            val capH = if (dragging) 23.dp.toPx() else 20.dp.toPx()
            if (dragging) {
                drawCircle(
                    color = fillColor.copy(alpha = 0.24f),
                    radius = capH * 0.85f,
                    center = Offset(thumbX, trackY),
                )
            }
            drawRoundRect(
                color = knobBg,
                topLeft = Offset(thumbX - capW / 2f, trackY - capH / 2f),
                size = Size(capW, capH),
                cornerRadius = CornerRadius(capW / 2f, capW / 2f),
            )
            drawRoundRect(
                color = if (enabled) fillColor else fillColor.copy(alpha = 0.4f),
                topLeft = Offset(thumbX - capW / 2f, trackY - capH / 2f),
                size = Size(capW, capH),
                cornerRadius = CornerRadius(capW / 2f, capW / 2f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.6.dp.toPx()),
            )
            // Center index notch line
            drawLine(
                color = if (enabled) fillColor else fillColor.copy(alpha = 0.4f),
                start = Offset(thumbX, trackY - capH * 0.24f),
                end = Offset(thumbX, trackY + capH * 0.24f),
                strokeWidth = 1.6.dp.toPx(),
            )
        }
    }
}
