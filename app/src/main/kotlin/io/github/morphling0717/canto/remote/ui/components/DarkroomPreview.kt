package io.github.morphling0717.canto.remote.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import io.github.morphling0717.canto.remote.core.design.LocalCantoPalette
import io.github.morphling0717.canto.remote.core.model.OverlayConfig
import io.github.morphling0717.canto.remote.core.network.CantoSpectrumSocket
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Immutable
data class FoliaEffectPreset(
    val id: String,
    val name: String,
    val enName: String,
    val engine: String, // "GLSL" | "Pixi" | "Canvas"
    val accentHex: Long,
    val secondaryHex: Long,
)

val CANTO_FOLIA_PRESETS = listOf(
    FoliaEffectPreset("fume", "浮烟", "Fume", "GLSL", 0xFFDFB05B, 0xFF38BDF8),
    FoliaEffectPreset("aurora_silk", "极光丝幕", "Aurora Silk", "GLSL", 0xFF34D399, 0xFF818CF8),
    FoliaEffectPreset("halo", "光晕日蚀", "Solar Halo", "GLSL", 0xFFF59E0B, 0xFFFB7185),
    FoliaEffectPreset("velvet_wave", "丝绒波澜", "Velvet Wave", "GLSL", 0xFFC084FC, 0xFF38BDF8),
    FoliaEffectPreset("starfield", "星渊跃迁", "Starfield", "Pixi", 0xFF60A5FA, 0xFFFDE68A),
    FoliaEffectPreset("firefly_stage", "流萤夜台", "Firefly Stage", "Pixi", 0xFFEAB308, 0xFF2DD4BF),
    FoliaEffectPreset("rain_glass", "雨窗霓虹", "Rain Glass", "GLSL", 0xFF38BDF8, 0xFFF472B6),
    FoliaEffectPreset("sakura_drift", "落樱吹雪", "Sakura Drift", "Pixi", 0xFFF9A8D4, 0xFFFDE68A),
    FoliaEffectPreset("prism_refract", "棱镜折射", "Prism", "GLSL", 0xFF22D3EE, 0xFFE879F9),
    FoliaEffectPreset("ink_wash", "水墨晕染", "Ink Wash", "GLSL", 0xFFD6D3D1, 0xFFDFB05B),
    FoliaEffectPreset("cyber_grid", "赛博地平线", "Cyber Grid", "GLSL", 0xFFEC4899, 0xFF06B6D4),
    FoliaEffectPreset("vinyl_grooves", "黑胶纹浪", "Vinyl Grooves", "Canvas", 0xFFDFB05B, 0xFF94A3B8),
    FoliaEffectPreset("partita", "帕蒂塔乐章", "Partita", "Canvas", 0xFFFBBF24, 0xFFF43F5E),
    FoliaEffectPreset("diorama", "微缩剧场", "Diorama", "Pixi", 0xFF4ADE80, 0xFF60A5FA),
    FoliaEffectPreset("paper_cut", "剪纸戏台", "Paper Cut", "Canvas", 0xFFFB923C, 0xFFFEF08A),
    FoliaEffectPreset("kinetic_type", "动态排版", "Kinetic Type", "Canvas", 0xFFF8FAFC, 0xFFDFB05B),
    FoliaEffectPreset("crt_phosphor", "CRT 荧光", "Phosphor CRT", "GLSL", 0xFF4ADE80, 0xFF22D3EE),
    FoliaEffectPreset("minimal_veil", "极简薄纱", "Minimal Veil", "Canvas", 0xFFE2E8F0, 0xFF94A3B8),
)

fun parseHexColor(hex: String, fallback: Color): Color {
    val clean = hex.trim().removePrefix("#")
    val parsed = clean.toLongOrNull(16) ?: return fallback
    return when (clean.length) {
        6 -> Color((0xFF000000L or parsed).toInt())
        8 -> Color(parsed.toInt())
        else -> fallback
    }
}

/**
 * Collapsible Live Miniature OBS Monitor for `04 放映室` (CH-01 ~ CH-05).
 */
@Composable
fun DarkroomLiveMonitor(
    channel: Int,
    overlay: OverlayConfig,
    trackTitle: String,
    trackArtist: String,
    lyricLine: String,
    lyricAux: String,
    coverUrl: String?,
    spectrumSocket: CantoSpectrumSocket,
    collapsed: Boolean,
    onToggleCollapse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCantoPalette.current
    val channelLabels = listOf(
        "CH-01 点歌总板",
        "CH-02 视频剧场",
        "CH-03 歌词字幕",
        "CH-04 声波频谱",
        "CH-05 全屏特效",
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF090B10))
            .border(1.dp, palette.hairlineStrong, RoundedCornerShape(16.dp)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggleCollapse() }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(palette.signalRed),
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = "OBS MONITOR · ${channelLabels.getOrElse(channel) { "CH-01" }}",
                    color = Color(0xFFE5E2DA),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (collapsed) "展开监看" else "收起监看",
                    color = Color(0xFF9A9AA4),
                    fontSize = 10.sp,
                )
                Icon(
                    imageVector = if (collapsed) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                    contentDescription = null,
                    tint = Color(0xFF9A9AA4),
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        if (!collapsed) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                when (channel) {
                    0 -> BoardPreview(overlay, trackTitle, trackArtist, lyricLine, coverUrl)
                    1 -> VideoPreview(overlay, trackTitle, trackArtist, coverUrl)
                    2 -> LyricsPreview(overlay, lyricLine, lyricAux)
                    3 -> SpectrumPreview(overlay, spectrumSocket)
                    else -> EffectPreview(overlay, trackTitle, lyricLine, spectrumSocket)
                }
            }
        }
    }
}

@Composable
private fun BoardPreview(
    overlay: OverlayConfig,
    title: String,
    artist: String,
    lyricLine: String,
    coverUrl: String?,
) {
    val accent = parseHexColor(overlay.accentColor, Color(0xFFDFB05B))
    val isLightSkin = overlay.theme == "minimal_light" || overlay.theme == "playbill"
    val cardBg = if (isLightSkin) Color(0xFFF4F1EA) else Color(0xFF141822)
    val fg = if (isLightSkin) Color(0xFF1A1815) else Color(0xFFF4F1EA)
    val sub = if (isLightSkin) Color(0xFF5C574D) else Color(0xFF9DA3B0)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(overlay.cornerRadius.coerceIn(6, 24).dp))
            .background(cardBg.copy(alpha = overlay.opacity.toFloat().coerceIn(0.45f, 1f)))
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(overlay.cornerRadius.coerceIn(6, 24).dp))
            .padding(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = overlay.boardTitle.ifBlank { "歌匣 · 直播点歌台" },
                color = accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = overlay.theme.uppercase(),
                color = sub,
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF1D2230)),
            ) {
                if (!coverUrl.isNullOrBlank()) {
                    AsyncImage(model = coverUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title.ifBlank { "等待演奏曲目" },
                    color = fg,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = artist.ifBlank { "歌匣无线暗房实时监看" },
                    color = sub,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (overlay.showLyrics) {
            Spacer(Modifier.height(7.dp))
            Text(
                text = lyricLine.ifBlank { "♪ 实时同步歌词将显示于此" },
                color = accent,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun VideoPreview(
    overlay: OverlayConfig,
    title: String,
    artist: String,
    coverUrl: String?,
) {
    val accent = parseHexColor(overlay.video.accentColor, Color(0xFF38BDF8))
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(overlay.video.cornerRadius.coerceIn(4, 24).dp))
            .background(Color(0xFF0E121B))
            .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(overlay.video.cornerRadius.coerceIn(4, 24).dp)),
    ) {
        if (!coverUrl.isNullOrBlank()) {
            AsyncImage(
                model = coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.45f,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (overlay.video.showHud) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC06080C))))
                    .padding(10.dp),
            ) {
                Text(title.ifBlank { "16:9 舞台视频监视器" }, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(artist.ifBlank { "BV / MV 直通画面" }, color = Color(0xFFB4B9C6), fontSize = 10.sp, maxLines = 1)
                if (overlay.video.showProgress) {
                    Spacer(Modifier.height(5.dp))
                    Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(Color(0x33FFFFFF))) {
                        Box(Modifier.fillMaxWidth(0.45f).height(3.dp).clip(CircleShape).background(accent))
                    }
                }
            }
        }
        Text(
            text = "16:9 · ${overlay.video.theme.uppercase()}",
            color = accent,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xAA090B0E))
                .padding(horizontal = 5.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun LyricsPreview(
    overlay: OverlayConfig,
    lyricLine: String,
    lyricAux: String,
) {
    val accent = parseHexColor(overlay.lyrics.accentColor, Color(0xFFF5B95F))
    val textColor = parseHexColor(overlay.lyrics.textColor, Color.White)
    val align = when (overlay.lyrics.align) {
        "left" -> TextAlign.Start
        "right" -> TextAlign.End
        else -> TextAlign.Center
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(overlay.lyrics.cornerRadius.coerceIn(6, 24).dp))
            .background(Color(0xFF10131C))
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(overlay.lyrics.cornerRadius.coerceIn(6, 24).dp))
            .padding(horizontal = 14.dp, vertical = 14.dp),
        horizontalAlignment = when (overlay.lyrics.align) {
            "left" -> Alignment.Start
            "right" -> Alignment.End
            else -> Alignment.CenterHorizontally
        },
    ) {
        if (overlay.lyrics.showPrevNext) {
            Text("上一句舞台台词预览", color = textColor.copy(alpha = 0.35f), fontSize = 10.sp, textAlign = align)
            Spacer(Modifier.height(4.dp))
        }
        Text(
            text = lyricLine.ifBlank { "星火点亮夜空 · 卡拉OK逐字扫光" },
            color = accent,
            fontSize = (15f * overlay.lyrics.fontScale.toFloat().coerceIn(0.8f, 1.4f)).sp,
            fontWeight = FontWeight.Bold,
            textAlign = align,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (overlay.lyrics.showTranslation || overlay.lyrics.showRoma) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = lyricAux.ifBlank { "Translation / Romaji · 副轨实时同步" },
                color = textColor.copy(alpha = 0.72f),
                fontSize = 11.sp,
                textAlign = align,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SpectrumPreview(
    overlay: OverlayConfig,
    spectrumSocket: CantoSpectrumSocket,
) {
    val accent = parseHexColor(overlay.spectrum.accentColor, Color(0xFFF5B95F))
    val secondary = parseHexColor(overlay.spectrum.secondaryColor, Color(0xFF38BDF8))
    val frameTick = remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { ns -> frameTick.longValue = ns }
        }
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp)
            .clip(RoundedCornerShape(overlay.spectrum.cornerRadius.coerceIn(6, 24).dp))
            .background(Color(0xFF0C0F16))
            .border(1.dp, accent.copy(alpha = 0.32f), RoundedCornerShape(overlay.spectrum.cornerRadius.coerceIn(6, 24).dp))
            .padding(10.dp),
    ) {
        val t = (frameTick.longValue / 1_000_000_000.0).toFloat()
        val live = spectrumSocket.latestFrame()
        val bars = overlay.spectrum.barCount.coerceIn(12, 48)
        val sens = overlay.spectrum.sensitivity.toFloat().coerceIn(0.3f, 2.5f)
        val style = overlay.spectrum.style

        if (style == "ring" || style == "radial") {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val baseR = size.minDimension * 0.25f
            for (i in 0 until bars) {
                val frac = i.toFloat() / bars.toFloat()
                val raw = if (live != null && live.bands.isNotEmpty()) {
                    live.bands[(frac * (live.bands.size - 1)).toInt().coerceIn(0, live.bands.lastIndex)] / 255f
                } else {
                    0.22f + 0.18f * sin(t * 2.8f + i * 0.45f)
                }
                val mag = (raw * sens).coerceIn(0.05f, 1f) * (size.minDimension * 0.22f)
                val angle = (frac * 2.0 * PI).toFloat()
                val p1 = Offset(cx + cos(angle) * baseR, cy + sin(angle) * baseR)
                val p2 = Offset(cx + cos(angle) * (baseR + mag), cy + sin(angle) * (baseR + mag))
                drawLine(
                    color = if (i % 2 == 0) accent else secondary,
                    start = p1,
                    end = p2,
                    strokeWidth = 2.5f,
                    cap = StrokeCap.Round,
                )
            }
        } else {
            val step = size.width / bars.toFloat()
            val barW = (step * 0.58f).coerceAtLeast(2f)
            val midY = size.height * 0.5f
            for (i in 0 until bars) {
                val frac = i.toFloat() / bars.toFloat()
                val raw = if (live != null && live.bands.isNotEmpty()) {
                    live.bands[(frac * (live.bands.size - 1)).toInt().coerceIn(0, live.bands.lastIndex)] / 255f
                } else {
                    0.18f + 0.18f * (sin(t * 3.1f + i * 0.35f) * 0.5f + 0.5f)
                }
                val h = (raw * sens).coerceIn(0.06f, 1f) * size.height * 0.84f
                val x = i * step + (step - barW) * 0.5f
                val color = if (overlay.spectrum.colorMode == "gradient" || overlay.spectrum.colorMode == "rainbow") {
                    Color(
                        red = accent.red + (secondary.red - accent.red) * frac,
                        green = accent.green + (secondary.green - accent.green) * frac,
                        blue = accent.blue + (secondary.blue - accent.blue) * frac,
                        alpha = 0.95f,
                    )
                } else {
                    accent
                }
                val topY = if (style == "mirror") midY - h * 0.5f else size.height - h
                drawRoundRect(
                    color = color,
                    topLeft = Offset(x, topY),
                    size = Size(barW, h),
                    cornerRadius = CornerRadius(barW * 0.5f, barW * 0.5f),
                )
            }
        }
    }
}

@Composable
private fun EffectPreview(
    overlay: OverlayConfig,
    trackTitle: String,
    lyricLine: String,
    spectrumSocket: CantoSpectrumSocket,
) {
    val preset = CANTO_FOLIA_PRESETS.firstOrNull { it.id == overlay.effect.mode } ?: CANTO_FOLIA_PRESETS.first()
    val ratio = (overlay.effect.width.toFloat() / overlay.effect.height.coerceAtLeast(1).toFloat()).coerceIn(0.56f, 2.35f)
    val accent = parseHexColor(overlay.effect.accentColor, Color(preset.accentHex))
    val secondary = parseHexColor(overlay.effect.secondaryColor, Color(preset.secondaryHex))

    Box(
        modifier = Modifier
            .fillMaxWidth(if (ratio < 1f) 0.52f else 1f)
            .aspectRatio(ratio)
            .clip(RoundedCornerShape(12.dp))
            .background(if (overlay.effect.isDaylight) Color(0xFFF3EFE6) else Color(0xFF0B0E14))
            .border(1.dp, accent.copy(alpha = 0.6f), RoundedCornerShape(12.dp)),
    ) {
        EffectArtSignature(
            presetId = preset.id,
            accent = accent,
            secondary = secondary,
            animated = !overlay.effect.staticMode,
            spectrumSocket = spectrumSocket,
            modifier = Modifier.fillMaxSize(),
        )
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = lyricLine.ifBlank { "${preset.name} · ${preset.enName}" },
                color = if (overlay.effect.isDaylight) Color(0xFF1A1815) else Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (overlay.effect.showNowPlayingCard && trackTitle.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = trackTitle,
                    color = accent,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            text = "${overlay.effect.width}×${overlay.effect.height} · ${preset.engine}",
            color = accent,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xAA090B0E))
                .padding(horizontal = 5.dp, vertical = 2.dp),
        )
    }
}

/**
 * Distinct procedural vector signature art for each of the 18 Folia presets — used in both
 * the CH-05 live viewfinder and the 35mm contact-sheet filmstrip selector.
 */
@Composable
fun EffectArtSignature(
    presetId: String,
    accent: Color,
    secondary: Color,
    animated: Boolean = false,
    spectrumSocket: CantoSpectrumSocket? = null,
    modifier: Modifier = Modifier,
) {
    val phase = remember { mutableLongStateOf(0L) }
    LaunchedEffect(animated) {
        if (!animated) return@LaunchedEffect
        while (true) {
            withFrameNanos { ns -> phase.longValue = ns }
        }
    }

    Canvas(modifier = modifier) {
        val t = if (animated) (phase.longValue / 1_000_000_000.0).toFloat() else 0.8f
        val bass = if (animated) (spectrumSocket?.latestFrame()?.bass ?: 0.2f) else 0.15f
        val hash = presetId.hashCode()

        drawRect(
            Brush.radialGradient(
                colors = listOf(accent.copy(alpha = 0.34f + bass * 0.2f), secondary.copy(alpha = 0.16f), Color.Transparent),
                center = Offset(size.width * (0.3f + (hash and 3) * 0.14f), size.height * 0.42f),
                radius = size.maxDimension * (0.72f + bass * 0.15f),
            ),
        )

        when (presetId) {
            "halo", "vinyl_grooves", "partita" -> {
                val c = Offset(size.width * 0.5f, size.height * 0.5f)
                for (r in 1..4) {
                    drawCircle(
                        color = if (r % 2 == 0) accent.copy(alpha = 0.45f) else secondary.copy(alpha = 0.35f),
                        radius = size.minDimension * (0.12f * r.toFloat() + bass * 0.05f),
                        center = c,
                        style = Stroke(width = 1.6f),
                    )
                }
            }
            "cyber_grid", "crt_phosphor", "prism_refract" -> {
                val rows = 5
                for (i in 1..rows) {
                    val y = size.height * (0.35f + i * 0.12f)
                    drawLine(accent.copy(alpha = 0.35f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                }
                for (i in -3..3) {
                    drawLine(
                        secondary.copy(alpha = 0.32f),
                        Offset(size.width * 0.5f + i * size.width * 0.08f, size.height * 0.35f),
                        Offset(size.width * 0.5f + i * size.width * 0.26f, size.height),
                        strokeWidth = 1f,
                    )
                }
            }
            else -> {
                val path = Path()
                val steps = 18
                for (s in 0..steps) {
                    val frac = s.toFloat() / steps.toFloat()
                    val x = frac * size.width
                    val y = size.height * 0.55f +
                        sin((frac * 5.2f + t * 1.8f + (hash and 7).toFloat()).toDouble()).toFloat() * size.height * (0.18f + bass * 0.08f)
                    if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color = accent.copy(alpha = 0.65f), style = Stroke(width = 2.2f, cap = StrokeCap.Round))
            }
        }
    }
}
