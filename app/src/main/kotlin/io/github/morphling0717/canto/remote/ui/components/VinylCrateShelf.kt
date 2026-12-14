package io.github.morphling0717.canto.remote.ui.components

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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import io.github.morphling0717.canto.remote.core.design.CantoHaptics
import io.github.morphling0717.canto.remote.core.design.LocalCantoPalette
import io.github.morphling0717.canto.remote.core.model.SavedPlaylist

/**
 * 3D Perspective Vinyl Crate Shelf for `03 曲目册`:
 * - Active crate raises with peeking vinyl disc behind its sleeve
 * - Populated crates show a 2x2 mosaic of album covers; empty crates render a crisp bronze architectural poster
 * - Spine number (`BOX-01`) + track count + active LIVE badge + trailing `+ 新建曲目册` card
 */
@Composable
fun VinylCrateShelf(
    playlists: List<SavedPlaylist>,
    selectedId: String?,
    activeIdleId: String?,
    resolveCover: (String?) -> String?,
    onSelect: (SavedPlaylist) -> Unit,
    onCreateClick: () -> Unit,
    haptics: CantoHaptics,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCantoPalette.current

    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(playlists, key = { _, p -> p.id }) { idx, playlist ->
            val isSelected = playlist.id == selectedId
            val isActiveIdle = playlist.id == activeIdleId
            val peekOffset by animateDpAsState(
                targetValue = if (isSelected) (-14).dp else (-2).dp,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                label = "crate_peek",
            )
            val rotY by animateFloatAsState(
                targetValue = if (isSelected) 0f else -8f,
                animationSpec = spring(stiffness = Spring.StiffnessLow),
                label = "crate_rotY",
            )

            Box(
                modifier = Modifier
                    .width(126.dp)
                    .height(152.dp)
                    .padding(top = 14.dp)
                    .clickable {
                        haptics.tick()
                        onSelect(playlist)
                    },
            ) {
                // Peeking black vinyl disc above selected crate
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = peekOffset)
                        .size(86.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(Color(0xFF232733), Color(0xFF0A0C10), Color(0xFF1A1D26), Color(0xFF07080B)),
                            ),
                        )
                        .border(1.dp, palette.accent.copy(alpha = if (isSelected) 0.7f else 0.25f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(palette.accent.copy(alpha = 0.85f)),
                    )
                }

                // 3D sleeve card
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            rotationY = rotY
                            cameraDistance = 12f * density
                            shadowElevation = if (isSelected) 16f else 4f
                        }
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.surface1)
                        .border(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) palette.accent else palette.hairlineStrong,
                            shape = RoundedCornerShape(14.dp),
                        ),
                ) {
                    // Top sleeve cover collage or bronze architectural poster
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(82.dp)
                            .background(palette.surface2),
                    ) {
                        val covers = playlist.items
                            .mapNotNull { resolveCover(it.media.cover.url) }
                            .distinct()
                            .take(4)

                        if (covers.isNotEmpty()) {
                            Column(Modifier.fillMaxSize()) {
                                Row(Modifier.weight(1f).fillMaxWidth()) {
                                    CrateTile(covers.getOrNull(0), Modifier.weight(1f).fillMaxHeight())
                                    CrateTile(covers.getOrNull(1) ?: covers.getOrNull(0), Modifier.weight(1f).fillMaxHeight())
                                }
                                Row(Modifier.weight(1f).fillMaxWidth()) {
                                    CrateTile(covers.getOrNull(2) ?: covers.getOrNull(0), Modifier.weight(1f).fillMaxHeight())
                                    CrateTile(covers.getOrNull(3) ?: covers.getOrNull(1) ?: covers.getOrNull(0), Modifier.weight(1f).fillMaxHeight())
                                }
                            }
                        } else {
                            // Architectural bronze sleeve poster for empty crates
                            Canvas(Modifier.fillMaxSize()) {
                                drawRect(
                                    Brush.linearGradient(
                                        listOf(
                                            palette.accent.copy(alpha = 0.22f),
                                            palette.surface2,
                                        ),
                                    ),
                                )
                                val cx = size.width * 0.5f
                                val cy = size.height * 0.5f
                                drawCircle(
                                    color = palette.accent.copy(alpha = 0.35f),
                                    radius = size.minDimension * 0.34f,
                                    center = Offset(cx, cy),
                                    style = Stroke(width = 1.5f),
                                )
                                drawCircle(
                                    color = palette.accent.copy(alpha = 0.18f),
                                    radius = size.minDimension * 0.18f,
                                    center = Offset(cx, cy),
                                    style = Stroke(width = 1.2f),
                                )
                            }
                        }

                        // Spine index badge
                        Text(
                            text = "BOX-${(idx + 1).toString().padStart(2, '0')}",
                            color = Color.White,
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(6.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color(0xB8090B0E))
                                .padding(horizontal = 5.dp, vertical = 2.dp),
                        )

                        if (isActiveIdle) {
                            Text(
                                text = "空闲源",
                                color = palette.textOnAccent,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(palette.accent)
                                    .padding(horizontal = 5.dp, vertical = 2.dp),
                            )
                        }
                    }

                    // Bottom title & track count
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = playlist.name.ifBlank { "未命名曲目册" },
                            color = palette.inkPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "${playlist.items.size} 首" + if (playlist.autoDailySync) " · 日推" else "",
                            color = if (isSelected) palette.accent else palette.inkMuted,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
        }

        // Trailing + New Crate card
        item(key = "create_new_crate") {
            Box(
                modifier = Modifier
                    .width(96.dp)
                    .height(152.dp)
                    .padding(top = 14.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.surface1.copy(alpha = 0.72f))
                    .border(1.dp, palette.hairlineStrong, RoundedCornerShape(14.dp))
                    .clickable {
                        haptics.detent()
                        onCreateClick()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(palette.accent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "新建曲目册",
                            tint = palette.accent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "新建曲目册",
                        color = palette.inkSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun CrateTile(url: String?, modifier: Modifier) {
    if (url.isNullOrBlank()) {
        Box(modifier.background(Color(0xFF151923)))
    } else {
        AsyncImage(
            model = url,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    }
}
