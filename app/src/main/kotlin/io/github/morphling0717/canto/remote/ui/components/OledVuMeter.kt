package io.github.morphling0717.canto.remote.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.morphling0717.canto.remote.core.design.LocalCantoPalette
import io.github.morphling0717.canto.remote.core.network.CantoSpectrumSocket

/**
 * Recessed Obsidian OLED Stereo L/R Peak Meter + 22-Band Live Oscilloscope + LUFS readout.
 * Reads `CantoSpectrumSocket` directly inside 120Hz `Canvas` with zero layout/tree recomposition!
 */
@Composable
fun OledVuMeter(
    spectrumSocket: CantoSpectrumSocket,
    isPlaying: Boolean,
    ecoMode: Boolean,
    suspended: Boolean,
    measuredLufs: Double?,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCantoPalette.current
    val tickState = remember { mutableLongStateOf(0L) }
    val smoothBands = remember { FloatArray(22) }
    val smoothLR = remember { FloatArray(2) }
    val peakHold = remember { FloatArray(2) }

    LaunchedEffect(isPlaying, ecoMode, suspended) {
        if (ecoMode || suspended) {
            smoothBands.fill(0f)
            smoothLR.fill(0f)
            peakHold.fill(0f)
            tickState.longValue++
            return@LaunchedEffect
        }
        while (true) {
            withFrameNanos { frameNs ->
                val f = spectrumSocket.latestFrame()
                val live = f.active && isPlaying
                val rawL = if (live) f.peakL.coerceIn(0f, 1f) else 0f
                val rawR = if (live) f.peakR.coerceIn(0f, 1f) else 0f
                smoothLR[0] += (rawL - smoothLR[0]) * if (rawL > smoothLR[0]) 0.45f else 0.16f
                smoothLR[1] += (rawR - smoothLR[1]) * if (rawR > smoothLR[1]) 0.45f else 0.16f
                peakHold[0] = if (smoothLR[0] >= peakHold[0]) smoothLR[0] else (peakHold[0] - 0.008f).coerceAtLeast(0f)
                peakHold[1] = if (smoothLR[1] >= peakHold[1]) smoothLR[1] else (peakHold[1] - 0.008f).coerceAtLeast(0f)

                var residual = smoothLR[0] + smoothLR[1]
                for (i in 0 until 22) {
                    val src = ((i / 22f) * 28f).toInt().coerceIn(0, 31)
                    val target = if (live && src < f.bands.size) (f.bands[src] / 255f).coerceIn(0f, 1f) else 0f
                    smoothBands[i] += (target - smoothBands[i]) * if (target > smoothBands[i]) 0.45f else 0.18f
                    residual += smoothBands[i]
                }
                if (live || residual > 0.01f) {
                    tickState.longValue = frameNs
                }
            }
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF0A0C12))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(
                    when {
                        ecoMode -> Color(0xFF34D399)
                        isPlaying -> palette.emerald
                        else -> palette.accent.copy(alpha = 0.65f)
                    },
                ),
        )
        Text(
            text = if (ecoMode) "ECO" else "VU",
            color = Color.White.copy(alpha = 0.58f),
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
        )

        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(22.dp),
        ) {
            // Observe frame tick exclusively inside DrawScope
            @Suppress("UNUSED_VARIABLE")
            val frame = tickState.longValue

            val w = size.width
            val h = size.height
            val splitX = w * 0.44f

            // Left: Stereo L/R 12-segment LED bars
            val segs = 12
            val segGap = 2.5f
            val segW = ((splitX - 10f) - (segs - 1) * segGap) / segs
            val barH = (h - 6f) / 2f
            for (ch in 0..1) {
                val y = if (ch == 0) 1.5f else h - barH - 1.5f
                val level = smoothLR[ch]
                val litCount = (level * segs).toInt()
                val peakIdx = (peakHold[ch] * segs).toInt().coerceIn(0, segs - 1)
                for (i in 0 until segs) {
                    val x = i * (segW + segGap)
                    val lit = i < litCount || (peakHold[ch] > 0.05f && i == peakIdx)
                    val segColor = when {
                        !lit -> Color.White.copy(alpha = 0.10f)
                        i >= 10 -> Color(0xFFFB7185)
                        i >= 8 -> Color(0xFFFBBF24)
                        else -> palette.accent
                    }
                    drawRoundRect(
                        color = segColor,
                        topLeft = Offset(x, y),
                        size = Size(segW.coerceAtLeast(2f), barH),
                        cornerRadius = CornerRadius(2f, 2f),
                    )
                }
            }

            // Divider
            drawLine(
                color = Color.White.copy(alpha = 0.14f),
                start = Offset(splitX, 2f),
                end = Offset(splitX, h - 2f),
                strokeWidth = 1.5f,
            )

            // Right: 22-band mirrored center oscilloscope
            val rightStart = splitX + 8f
            val rightW = w - rightStart
            val gap = 2.5f
            val bw = ((rightW - (22 - 1) * gap) / 22f).coerceAtLeast(2f)
            val cy = h / 2f
            for (i in 0 until 22) {
                val v = smoothBands[i]
                val halfH = (v * (h * 0.48f)).coerceAtLeast(1.4f)
                val x = rightStart + i * (bw + gap)
                val barCol = if (v > 0.72f) Color.White else palette.accent.copy(alpha = 0.42f + v * 0.58f)
                drawRoundRect(
                    color = barCol,
                    topLeft = Offset(x, cy - halfH),
                    size = Size(bw, halfH * 2f),
                    cornerRadius = CornerRadius(bw / 2f, bw / 2f),
                )
            }
        }

        if (measuredLufs != null && measuredLufs.isFinite()) {
            Text(
                text = "%.1f LUFS".format(measuredLufs),
                color = Color.White.copy(alpha = 0.52f),
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}
