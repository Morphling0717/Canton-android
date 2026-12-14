package io.github.morphling0717.canto.remote.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.morphling0717.canto.remote.core.design.LocalCantoPalette
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Expanding golden ink-ring ripple emitted from the exact finger tap coordinate
 * whenever the user switches between Nocturne (dark velvet) and Playbill (warm paper).
 */
@Composable
fun InkWaveRippleOverlay(
    triggerId: Long,
    origin: Offset,
    targetIsPlaybill: Boolean,
    modifier: Modifier = Modifier,
) {
    if (triggerId == 0L) return
    val progress = remember(triggerId) { Animatable(0f) }

    LaunchedEffect(triggerId) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(durationMillis = 540, easing = FastOutSlowInEasing))
    }

    val p = progress.value
    if (p >= 0.999f) return

    val waveColor = if (targetIsPlaybill) Color(0xFFF2EFE8) else Color(0xFF090B0E)
    val rimColor = if (targetIsPlaybill) Color(0xFFB8781F) else Color(0xFFDFB05B)

    Canvas(modifier = modifier.fillMaxSize()) {
        val maxR = hypot(size.width.toDouble(), size.height.toDouble()).toFloat() * 1.05f
        val r = maxR * p
        val alpha = (1f - p).coerceIn(0f, 1f)
        drawCircle(
            color = waveColor.copy(alpha = alpha * 0.28f),
            radius = r,
            center = origin,
        )
        drawCircle(
            color = rimColor.copy(alpha = alpha * 0.85f),
            radius = r,
            center = origin,
            style = Stroke(width = 4.dp.toPx() * (1f - p * 0.5f)),
        )
    }
}

/**
 * Floating OLED Hardware Volume Side HUD shown when the user presses physical
 * Android Volume Up / Down keys to adjust desktop host playback volume.
 */
@Composable
fun HardwareVolumeHud(
    visible: Boolean,
    volume: Float,
    muted: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCantoPalette.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(140)) + slideInHorizontally { it / 2 },
        exit = fadeOut(tween(220)) + slideOutHorizontally { it / 2 },
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(22.dp))
                .background(palette.surfaceGlass)
                .border(1.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
                .padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "HOST",
                color = palette.accent,
                fontSize = 8.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .width(8.dp)
                    .height(110.dp)
                    .clip(CircleShape)
                    .background(palette.surface2),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Box(
                    modifier = Modifier
                        .width(8.dp)
                        .height((110f * if (muted) 0f else volume.coerceIn(0f, 1f)).dp)
                        .clip(CircleShape)
                        .background(if (muted) palette.signalRed else palette.accent),
                )
            }
            Spacer(Modifier.height(6.dp))
            Icon(
                imageVector = if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                contentDescription = null,
                tint = if (muted) palette.signalRed else palette.accent,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "${(volume.coerceIn(0f, 1f) * 100f).roundToInt()}%",
                color = palette.inkPrimary,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
