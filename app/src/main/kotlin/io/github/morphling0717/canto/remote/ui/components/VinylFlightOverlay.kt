package io.github.morphling0717.canto.remote.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.morphling0717.canto.remote.core.design.LocalCantoPalette
import kotlin.math.roundToInt

data class VinylFlightRequest(
    val id: Long,
    val start: Offset,
    val coverUrl: String?,
    val isPlayNow: Boolean,
)

/**
 * Cross-screen Quadratic Bezier flying mini vinyl disc overlay:
 * Launches from tapped enqueue/play button and curves cleanly into the `01 台前` dock target,
 * firing `onLanded()` for linear motor thud + dock spring bounce!
 */
@Composable
fun VinylFlightOverlay(
    flights: List<VinylFlightRequest>,
    target: Offset,
    onLanded: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCantoPalette.current
    Box(modifier = modifier.fillMaxSize()) {
        for (flight in flights) {
            SingleVinylFlight(
                flight = flight,
                target = target,
                accent = palette.accent,
                onLanded = { onLanded(flight.id) },
            )
        }
    }
}

@Composable
private fun SingleVinylFlight(
    flight: VinylFlightRequest,
    target: Offset,
    accent: Color,
    onLanded: () -> Unit,
) {
    val progress = remember(flight.id) { Animatable(0f) }

    LaunchedEffect(flight.id) {
        progress.animateTo(1f, tween(durationMillis = 560, easing = FastOutSlowInEasing))
        onLanded()
    }

    val t = progress.value
    val p0 = flight.start
    val p2 = target
    val ctrl = Offset(
        x = (p0.x + p2.x) * 0.5f - 60f,
        y = minOf(p0.y, p2.y) - 180f,
    )
    val u = 1f - t
    val x = u * u * p0.x + 2f * u * t * ctrl.x + t * t * p2.x
    val y = u * u * p0.y + 2f * u * t * ctrl.y + t * t * p2.y
    val scale = 1.1f - t * 0.62f
    val alpha = if (t < 0.85f) 1f else ((1f - t) / 0.15f).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .offset { IntOffset((x - 42f).roundToInt(), (y - 42f).roundToInt()) }
            .size(42.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                rotationZ = t * 520f
                this.alpha = alpha
            }
            .clip(CircleShape)
            .background(Color(0xFF0E1118))
            .border(1.5.dp, accent, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (!flight.coverUrl.isNullOrBlank()) {
            AsyncImage(
                model = flight.coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(Color(0xFF090B0E))
                .border(1.dp, accent, CircleShape),
        )
    }
}
