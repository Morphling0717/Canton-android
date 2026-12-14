package io.github.morphling0717.canto.remote.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.github.morphling0717.canto.remote.core.design.CantoHaptics
import io.github.morphling0717.canto.remote.core.design.LocalCantoPalette
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.roundToInt

val DEFAULT_FADER_DETENTS = floatArrayOf(0f, 0.5f, 1f)

internal fun quantizeFaderValue(raw: Float, min: Float, max: Float, step: Float): Float {
    val clamped = raw.coerceIn(min, max)
    if (step <= 0f) return clamped
    val snapped = min + round((clamped - min) / step) * step
    return snapped.coerceIn(min, max)
}

internal fun xToFaderValue(
    x: Float,
    widthPx: Float,
    padPx: Float,
    min: Float,
    max: Float,
    step: Float,
): Float {
    val usable = (widthPx - padPx * 2f).coerceAtLeast(1f)
    val norm = ((x - padPx) / usable).coerceIn(0f, 1f)
    return quantizeFaderValue(min + norm * (max - min), min, max, step)
}

/**
 * Broadcast Engraved Precision Studio Fader (120Hz zero-latency tactile):
 * - Zero-cancellation `pointerInput(Unit)` using `rememberUpdatedState` so live playback ticks
 *   or parent recompositions NEVER kill an in-progress drag or tap!
 * - Exact `dp.toPx()` track padding alignment between touch coordinates and drawn thumb
 * - 3dp horizontal intent lock yields cleanly to vertical scrolling (>14dp) while tracking 1:1
 * - Floating live value pill above thumb while dragging + spring thumb scale & glow
 * - Strict step quantization + throttled micro-ticks (60ms) + magnetic detent landmarks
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
    detents: FloatArray = DEFAULT_FADER_DETENTS,
    valueLabel: ((Float) -> String)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCantoPalette.current
    val fillColor = accentOverride ?: palette.accent
    val trackBg = if (palette.isPlaybill) Color(0x221A1815) else Color(0x2AFFFFFF)
    val tickCol = if (palette.isPlaybill) Color(0x321A1815) else Color(0x2EFFFFFF)
    val knobBg = if (palette.isPlaybill) Color(0xFFFAF8F3) else Color(0xFF151922)

    val density = LocalDensity.current
    val touchSlopPx = with(density) { 3.dp.toPx() }
    val verticalYieldPx = with(density) { 14.dp.toPx() }
    val padPx = with(density) { 12.dp.toPx() }

    val latestMin by rememberUpdatedState(min)
    val latestMax by rememberUpdatedState(max)
    val latestStep by rememberUpdatedState(step)
    val latestDetents by rememberUpdatedState(detents)
    val latestValue by rememberUpdatedState(value)
    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestOnCommit by rememberUpdatedState(onValueChangeFinished)
    val latestEnabled by rememberUpdatedState(enabled)
    val latestHaptics by rememberUpdatedState(haptics)

    var dragging by remember { mutableStateOf(false) }
    var localDragValue by remember { mutableFloatStateOf(value) }
    var lastDetentIdx by remember { mutableFloatStateOf(-1f) }
    var lastStepTickMs by remember { mutableLongStateOf(0L) }
    var widthPx by remember { mutableIntStateOf(0) }

    val dragAnim by animateFloatAsState(
        targetValue = if (dragging) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "fader_drag_anim",
    )

    val displayValue = if (dragging) localDragValue else value
    val span = (max - min).coerceAtLeast(0.0001f)
    val fraction = ((displayValue - min) / span).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .onSizeChanged { widthPx = it.width }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!latestEnabled) return@awaitEachGesture

                    val startX = down.position.x
                    val startY = down.position.y
                    var lockedHorizontal = false
                    var latestVal = latestValue
                    localDragValue = latestValue

                    fun computeAtX(x: Float): Float {
                        val lo = latestMin
                        val hi = latestMax
                        val usable = (size.width - padPx * 2f).coerceAtLeast(1f)
                        val norm = ((x - padPx) / usable).coerceIn(0f, 1f)
                        val next = quantizeFaderValue(lo + norm * (hi - lo), lo, hi, latestStep)
                        var hitDetent = false
                        for (d in latestDetents) {
                            if (abs(norm - d) < 0.025f && lastDetentIdx != d) {
                                lastDetentIdx = d
                                latestHaptics?.detent()
                                hitDetent = true
                            }
                        }
                        if (!hitDetent && next != latestVal) {
                            val nowMs = System.currentTimeMillis()
                            if (nowMs - lastStepTickMs >= 65L) {
                                lastStepTickMs = nowMs
                                latestHaptics?.tick()
                            }
                        }
                        return next
                    }

                    fun applyAtX(x: Float) {
                        val next = computeAtX(x)
                        localDragValue = next
                        if (next != latestVal) {
                            latestVal = next
                            latestOnChange(next)
                        }
                    }

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            applyAtX(change.position.x)
                            if (!lockedHorizontal) {
                                latestHaptics?.tick()
                            }
                            dragging = false
                            lastDetentIdx = -1f
                            latestOnCommit?.invoke(latestVal)
                            break
                        }

                        val dx = abs(change.position.x - startX)
                        val dy = abs(change.position.y - startY)
                        if (!lockedHorizontal) {
                            if (dy > verticalYieldPx && dy > dx * 1.8f) {
                                dragging = false
                                lastDetentIdx = -1f
                                break
                            }
                            if (dx > touchSlopPx && dx >= dy * 0.65f) {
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
        Canvas(modifier = Modifier.fillMaxWidth().height(42.dp)) {
            val pad = 12.dp.toPx()
            val trackY = 17.dp.toPx()
            val trackH = 5.5.dp.toPx()
            val usableW = (size.width - pad * 2f).coerceAtLeast(1f)
            val fillW = usableW * fraction

            // Engraved ruler ticks underneath track
            if (tickCount >= 3) {
                val tickTop = trackY + 11.dp.toPx()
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

            // Engraved studio fader cap with spring enlargement & glow
            val thumbX = pad + fillW
            val capW = (15f + 4.5f * dragAnim).dp.toPx()
            val capH = (21f + 5f * dragAnim).dp.toPx()
            if (dragAnim > 0.02f) {
                drawCircle(
                    color = fillColor.copy(alpha = 0.28f * dragAnim),
                    radius = capH * (0.78f + 0.16f * dragAnim),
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
                style = Stroke(width = 1.6.dp.toPx()),
            )
            drawLine(
                color = if (enabled) fillColor else fillColor.copy(alpha = 0.4f),
                start = Offset(thumbX, trackY - capH * 0.24f),
                end = Offset(thumbX, trackY + capH * 0.24f),
                strokeWidth = 1.6.dp.toPx(),
            )
        }

        // Floating Live Value Pill above thumb while dragging
        if (valueLabel != null && dragAnim > 0.04f && widthPx > 0) {
            val usableW = (widthPx - padPx * 2f).coerceAtLeast(1f)
            val thumbCenterPx = padPx + usableW * fraction
            val halfPillPx = with(density) { 28.dp.toPx() }
            val clampedLeftPx = (thumbCenterPx - halfPillPx).coerceIn(0f, (widthPx - halfPillPx * 2f).coerceAtLeast(0f))
            val liftPx = with(density) { (26f + 6f * dragAnim).dp.toPx() }
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .zIndex(20f)
                    .offset { IntOffset(clampedLeftPx.roundToInt(), -liftPx.roundToInt()) }
                    .graphicsLayer {
                        alpha = dragAnim.coerceIn(0f, 1f)
                        scaleX = 0.85f + 0.15f * dragAnim
                        scaleY = 0.85f + 0.15f * dragAnim
                    }
                    .clip(RoundedCornerShape(10.dp))
                    .background(fillColor)
                    .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    text = valueLabel(displayValue),
                    color = palette.textOnAccent,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
    }
}
