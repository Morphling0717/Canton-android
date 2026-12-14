package io.github.morphling0717.canto.remote.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.toBitmap
import io.github.morphling0717.canto.remote.core.design.GyroTiltState
import io.github.morphling0717.canto.remote.core.design.LocalCantoPalette
import io.github.morphling0717.canto.remote.core.design.OkLabPaletteExtractor

/**
 * Native Android 3D Gyroscope Parallax Physical Song-Box (`歌匣`):
 * - Tilts smoothly in 3D space with the phone's `TYPE_GAME_ROTATION_VECTOR` sensor
 * - Dynamic diagonal specular acrylic glint sweeps across the cover as you tilt
 * - Peeking grooved vinyl disc slides out on play with spring physics & preserves exact spin angle on pause!
 */
@Composable
fun GyroPocketCase(
    coverUrl: String?,
    title: String,
    trackKey: String,
    spineCode: String,
    isPlaying: Boolean,
    isLoading: Boolean,
    ecoMode: Boolean,
    externalKind: String?, // "we_sing" | "gsmtc" | null
    gyroTilt: GyroTiltState,
    sleeveHeight: Dp = 148.dp,
    onBitmapLoaded: (String, Bitmap?) -> Unit,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCantoPalette.current
    val density = LocalDensity.current.density
    val context = LocalContext.current

    // Preserve exact vinyl angle across pause / buffer / resume (never snaps back to 0 deg!)
    val vinylAngle = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isPlaying, ecoMode) {
        if (!isPlaying || ecoMode) return@LaunchedEffect
        var lastNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                val dt = if (lastNs == 0L) 0.016f else ((frameNs - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNs = frameNs
                vinylAngle.floatValue = (vinylAngle.floatValue + dt * 38f) % 360f
            }
        }
    }

    val vinylOffsetX by animateDpAsState(
        targetValue = if (isPlaying || isLoading) 48.dp else 14.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "vinyl_slide",
    )
    val vinylAlpha by animateFloatAsState(
        targetValue = if (isPlaying) 0.98f else if (isLoading) 0.82f else 0.52f,
        label = "vinyl_alpha",
    )

    val sleeveWidth = sleeveHeight + 18.dp
    val vinylSize = sleeveHeight - 12.dp
    val (fallbackA, fallbackB) = remember(trackKey, title) {
        OkLabPaletteExtractor.derivePosterColors(trackKey.ifBlank { title })
    }
    val monogram = remember(title) { title.trim().take(1).ifEmpty { "歌" } }

    Box(
        modifier = modifier
            .padding(end = 44.dp, top = 4.dp, bottom = 4.dp)
            .graphicsLayer {
                if (!ecoMode) {
                    rotationX = -gyroTilt.tiltY * 7.5f
                    rotationY = gyroTilt.tiltX * 9.0f
                    cameraDistance = 13f * density
                }
            }
            .clickable(onClick = onTap),
        contentAlignment = Alignment.CenterStart,
    ) {
        // 1. Peeking Grooved Vinyl Disc (extra parallax offset on X)
        Box(
            modifier = Modifier
                .offset(x = vinylOffsetX + (gyroTilt.tiltX * 5f).dp)
                .size(vinylSize)
                .graphicsLayer {
                    alpha = vinylAlpha
                    rotationZ = vinylAngle.floatValue
                }
                .shadow(16.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(CircleShape)
                .background(Color(0xFF0C0E13))
                .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            // Concentric vinyl grooves & subtle anisotropic sheen
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = size.minDimension / 2f
                val center = Offset(size.width / 2f, size.height / 2f)
                var step = r * 0.42f
                while (step < r * 0.96f) {
                    drawCircle(
                        color = Color.White.copy(alpha = 0.055f),
                        radius = step,
                        center = center,
                        style = Stroke(width = 1.2f),
                    )
                    step += 5.5f
                }
                drawCircle(
                    brush = Brush.sweepGradient(
                        0f to Color.White.copy(alpha = 0.10f),
                        0.25f to Color.Transparent,
                        0.50f to Color.White.copy(alpha = 0.06f),
                        0.75f to Color.Transparent,
                        1f to Color.White.copy(alpha = 0.10f),
                    ),
                    radius = r,
                    center = center,
                )
            }

            // Center Spinning Label
            Box(
                modifier = Modifier
                    .size(vinylSize * 0.38f)
                    .clip(CircleShape)
                    .background(Color(0xFF181B22))
                    .border(1.2.dp, palette.accent.copy(alpha = 0.8f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (!coverUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = coverUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Brush.linearGradient(listOf(fallbackA, fallbackB))),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF090B0E))
                        .border(1.dp, palette.accent, CircleShape),
                )
            }
        }

        // 2. Physical Acrylic Song-Box Sleeve
        Row(
            modifier = Modifier
                .size(width = sleeveWidth, height = sleeveHeight)
                .shadow(22.dp, RoundedCornerShape(10.dp), ambientColor = Color.Black, spotColor = Color.Black)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF12151C))
                .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(10.dp)),
        ) {
            // Left Archival Spine (`CANTO // NOW`)
            Column(
                modifier = Modifier
                    .width(24.dp)
                    .fillMaxHeight()
                    .background(Color(0xB8000000))
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isLoading -> Color(0xFFFBBF24)
                                isPlaying -> palette.signalRed
                                else -> palette.accent.copy(alpha = 0.75f)
                            },
                        ),
                )
                Text(
                    text = spineCode,
                    color = Color.White.copy(alpha = 0.68f),
                    fontSize = 7.sp,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.4.sp,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.requiredWidth(68.dp).rotate(90f),
                )
                val spineIcon = when (externalKind) {
                    "we_sing" -> Icons.Rounded.Mic
                    "gsmtc" -> Icons.Rounded.Radio
                    else -> Icons.Rounded.Album
                }
                Icon(
                    imageVector = spineIcon,
                    contentDescription = null,
                    tint = when (externalKind) {
                        "we_sing" -> Color(0xFFFDA4AF)
                        "gsmtc" -> Color(0xFF7DD3FC)
                        else -> Color.White.copy(alpha = 0.5f)
                    },
                    modifier = Modifier.size(12.dp),
                )
            }

            // Cover Art Window + Dynamic Gyro Specular Glint
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.linearGradient(listOf(fallbackA, fallbackB))),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = monogram,
                            color = Color.White.copy(alpha = 0.34f),
                            fontSize = 42.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "CANTO STAGE",
                            color = Color.White.copy(alpha = 0.32f),
                            fontSize = 8.sp,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 2.sp,
                        )
                    }
                }

                if (!coverUrl.isNullOrBlank()) {
                    val req = remember(coverUrl) {
                        ImageRequest.Builder(context)
                            .data(coverUrl)
                            .build()
                    }
                    AsyncImage(
                        model = req,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        onSuccess = { result ->
                            val bmp = runCatching { result.result.image.toBitmap() }.getOrNull()
                            onBitmapLoaded(coverUrl, bmp)
                        },
                        onError = {
                            onBitmapLoaded(coverUrl, null)
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // Dynamic Gyroscope Specular Glint Overlay across Acrylic Cover
                if (!ecoMode) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cx = size.width * (0.5f + gyroTilt.tiltX * 0.45f)
                        val cy = size.height * (0.4f + gyroTilt.tiltY * 0.45f)
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(Color.White.copy(alpha = 0.16f), Color.Transparent),
                                center = Offset(cx, cy),
                                radius = size.maxDimension * 0.72f,
                            ),
                        )
                    }
                }

                if (isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.46f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            CircularProgressIndicator(
                                color = palette.accent,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                text = "装碟缓冲中...",
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(Color.Black.copy(alpha = 0.6f))
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
