package io.github.morphling0717.canto.remote.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import io.github.morphling0717.canto.remote.core.design.CantoHaptics
import io.github.morphling0717.canto.remote.core.design.LocalCantoPalette

enum class CantoMainTab(
    val code: String,
    val label: String,
    val icon: ImageVector,
) {
    STAGE("01", "台前", Icons.Rounded.Album),
    REQUEST("02", "点播", Icons.Rounded.Search),
    ARCHIVE("03", "曲目册", Icons.Rounded.LibraryMusic),
    DARKROOM("04", "放映室", Icons.Rounded.Tune),
}

/**
 * Persistent bottom chrome:
 * - Optional compact `MiniTapeStrip` shown on Tabs 02–04 (spinning vinyl cover + live lyric ticker + play/next + teleprompter launch)
 * - Floating Frosted Glass 4-Tab Dock with spring bounce upon VinylFlight arrival!
 */
@Composable
fun FloatingGlassDockWithMiniTape(
    activeTab: CantoMainTab,
    onSelectTab: (CantoMainTab) -> Unit,
    stageDockBouncePulse: Int,
    onStageDockTargetPositioned: (Offset) -> Unit,
    queueCount: Int,
    showMiniTape: Boolean,
    trackTitle: String,
    liveLyricLine: String,
    coverUrl: String?,
    isPlaying: Boolean,
    progressFraction: Float = 0f,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onReplay: () -> Unit = {},
    onOpenTeleprompter: () -> Unit,
    haptics: CantoHaptics,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCantoPalette.current
    val bounceScale = remember { Animatable(1f) }

    LaunchedEffect(stageDockBouncePulse) {
        if (stageDockBouncePulse > 0) {
            bounceScale.snapTo(1.18f)
            bounceScale.animateTo(
                1f,
                spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showMiniTape && trackTitle.isNotBlank()) {
            MiniTapeStrip(
                title = trackTitle,
                lyricLine = liveLyricLine,
                coverUrl = coverUrl,
                isPlaying = isPlaying,
                progressFraction = progressFraction,
                onTapBody = {
                    haptics.tick()
                    onSelectTab(CantoMainTab.STAGE)
                },
                onTogglePlay = {
                    haptics.detent()
                    onTogglePlay()
                },
                onNext = {
                    haptics.detent()
                    onNext()
                },
                onReplay = {
                    haptics.detent()
                    onReplay()
                },
                onOpenTeleprompter = {
                    haptics.detent()
                    onOpenTeleprompter()
                },
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(palette.surfaceGlass)
                .border(1.dp, palette.hairlineStrong, RoundedCornerShape(22.dp))
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (tab in CantoMainTab.entries) {
                val selected = tab == activeTab
                val isStage = tab == CantoMainTab.STAGE
                val bg by animateColorAsState(
                    if (selected) palette.accent.copy(alpha = 0.16f) else Color.Transparent,
                    tween(180),
                    label = "dock_bg_${tab.code}",
                )
                val fg by animateColorAsState(
                    if (selected) palette.accent else palette.inkSecondary,
                    tween(180),
                    label = "dock_fg_${tab.code}",
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            if (isStage) {
                                Modifier
                                    .onGloballyPositioned { coords ->
                                        val pos = coords.positionInRoot()
                                        onStageDockTargetPositioned(
                                            Offset(
                                                pos.x + coords.size.width * 0.5f,
                                                pos.y + coords.size.height * 0.5f,
                                            ),
                                        )
                                    }
                                    .graphicsLayer {
                                        scaleX = bounceScale.value
                                        scaleY = bounceScale.value
                                    }
                            } else {
                                Modifier
                            },
                        )
                        .clip(RoundedCornerShape(16.dp))
                        .background(bg)
                        .clickable {
                            if (!selected) {
                                haptics.tick()
                                onSelectTab(tab)
                            }
                        }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = fg,
                                modifier = Modifier.size(20.dp),
                            )
                            if (isStage && queueCount > 0) {
                                Text(
                                    text = if (queueCount > 99) "99" else queueCount.toString(),
                                    color = palette.textOnAccent,
                                    fontSize = 8.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(start = 14.dp)
                                        .clip(CircleShape)
                                        .background(palette.accent)
                                        .padding(horizontal = 4.dp, vertical = 0.5.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = tab.code,
                                color = fg.copy(alpha = 0.65f),
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = tab.label,
                                color = fg,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniTapeStrip(
    title: String,
    lyricLine: String,
    coverUrl: String?,
    isPlaying: Boolean,
    progressFraction: Float,
    onTapBody: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onReplay: () -> Unit,
    onOpenTeleprompter: () -> Unit,
) {
    val palette = LocalCantoPalette.current
    val density = LocalDensity.current
    val swipeThresholdPx = with(density) { 48.dp.toPx() }
    val spinDeg = remember { mutableFloatStateOf(0f) }
    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    val latestOnNext by rememberUpdatedState(onNext)
    val latestOnReplay by rememberUpdatedState(onReplay)

    LaunchedEffect(isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        var lastNs = 0L
        while (true) {
            withFrameNanos { ns ->
                val dt = if (lastNs == 0L) 0.016f else ((ns - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNs = ns
                spinDeg.floatValue = (spinDeg.floatValue + dt * 42f) % 360f
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { translationX = dragOffsetX * 0.25f }
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surfaceGlass)
            .border(1.dp, palette.accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        when {
                            dragOffsetX <= -swipeThresholdPx -> latestOnNext()
                            dragOffsetX >= swipeThresholdPx -> latestOnReplay()
                        }
                        dragOffsetX = 0f
                    },
                    onDragCancel = { dragOffsetX = 0f },
                    onHorizontalDrag = { _, dragAmount ->
                        dragOffsetX = (dragOffsetX + dragAmount).coerceIn(-swipeThresholdPx * 1.6f, swipeThresholdPx * 1.6f)
                    },
                )
            }
            .clickable { onTapBody() },
    ) {
        // Subtle 1.5dp top progress hairline
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .align(Alignment.TopStart)
                .background(palette.hairline),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                    .height(2.dp)
                    .background(palette.accent),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .graphicsLayer { rotationZ = spinDeg.floatValue }
                .clip(CircleShape)
                .background(Color(0xFF0E1118))
                .border(1.dp, palette.accent.copy(alpha = 0.7f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (!coverUrl.isNullOrBlank()) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(34.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF090B0E)),
            )
        }

        Spacer(Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = palette.inkPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = lyricLine.ifBlank { if (isPlaying) "正在演奏中…" else "已暂停" },
                color = palette.accent,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(palette.surface2)
                .clickable { onOpenTeleprompter() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Fullscreen, contentDescription = "提词器", tint = palette.inkSecondary, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(palette.accent)
                .clickable { onTogglePlay() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (isPlaying) "暂停" else "播放",
                tint = palette.textOnAccent,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(4.dp))
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable { onNext() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.SkipNext, contentDescription = "切歌", tint = palette.inkSecondary, modifier = Modifier.size(20.dp))
        }
        }
    }
}
