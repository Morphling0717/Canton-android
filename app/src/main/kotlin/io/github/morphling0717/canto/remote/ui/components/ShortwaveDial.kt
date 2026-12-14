package io.github.morphling0717.canto.remote.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.morphling0717.canto.remote.core.design.CantoHaptics
import io.github.morphling0717.canto.remote.core.design.LocalCantoPalette

@Immutable
data class ShortwaveProvider(
    val id: String,
    val label: String,
    val freq: String,
    val tag: String,
)

val CANTO_SEARCH_PROVIDERS = listOf(
    ShortwaveProvider("all", "全源聚合", "88.0", "MULTI"),
    ShortwaveProvider("netease", "网易云", "91.4", "NCM"),
    ShortwaveProvider("qq", "QQ音乐", "94.2", "QQM"),
    ShortwaveProvider("bilibili", "B站音频", "97.6", "B-AU"),
    ShortwaveProvider("bilibili-video", "B站影播", "99.8", "B-MV"),
    ShortwaveProvider("kugou", "酷狗", "101.5", "KG"),
    ShortwaveProvider("kuwo", "酷我", "103.2", "KW"),
    ShortwaveProvider("migu", "咪咕", "105.0", "MG"),
    ShortwaveProvider("youtube", "YouTube", "107.4", "YT"),
    ShortwaveProvider("local", "本地曲库", "AUX", "LOCAL"),
)

/**
 * Engraved Shortwave Broadcast Receiver Dial (88.0 MHz ~ AUX).
 * Every frequency click fires a crisp X-axis linear motor `tick()` impulse.
 */
@Composable
fun ShortwaveDial(
    selectedProvider: String,
    onSelect: (String) -> Unit,
    haptics: CantoHaptics? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCantoPalette.current
    val scrollState = rememberScrollState()
    val current = CANTO_SEARCH_PROVIDERS.firstOrNull { it.id == selectedProvider } ?: CANTO_SEARCH_PROVIDERS.first()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surface1)
            .border(1.dp, palette.hairline, RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "SW TUNER",
                    color = palette.inkMuted,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.4.sp,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (current.freq == "AUX") "AUX · LINE-IN" else "${current.freq} MHz",
                    color = palette.accent,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                text = "${current.label} · ${current.tag}",
                color = palette.inkSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            )
        }

        Spacer(Modifier.height(6.dp))

        // Engraved frequency ticks strip
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp),
        ) {
            val count = 44
            val step = size.width / count.toFloat()
            val selectedIdx = CANTO_SEARCH_PROVIDERS.indexOfFirst { it.id == selectedProvider }.coerceAtLeast(0)
            val needleX = ((selectedIdx + 0.5f) / CANTO_SEARCH_PROVIDERS.size.toFloat()) * size.width
            for (i in 0..count) {
                val x = i * step
                val major = i % 5 == 0
                val h = if (major) size.height * 0.85f else size.height * 0.45f
                drawLine(
                    color = if (major) palette.inkMuted.copy(alpha = 0.6f) else palette.hairlineStrong,
                    start = Offset(x, size.height - h),
                    end = Offset(x, size.height),
                    strokeWidth = if (major) 1.5f else 1f,
                    cap = StrokeCap.Round,
                )
            }
            // Glowing tuning needle
            drawLine(
                color = palette.signalRed,
                start = Offset(needleX, 0f),
                end = Offset(needleX, size.height),
                strokeWidth = 3f,
                cap = StrokeCap.Round,
            )
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scrollState),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (prov in CANTO_SEARCH_PROVIDERS) {
                val selected = prov.id == selectedProvider
                val bgColor by animateColorAsState(
                    if (selected) palette.accent else palette.surface2,
                    tween(180),
                    label = "sw_bg_${prov.id}",
                )
                val fgColor by animateColorAsState(
                    if (selected) palette.textOnAccent else palette.inkSecondary,
                    tween(180),
                    label = "sw_fg_${prov.id}",
                )
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(bgColor)
                        .border(
                            1.dp,
                            if (selected) palette.accent else palette.hairline,
                            RoundedCornerShape(10.dp),
                        )
                        .clickable {
                            if (!selected) {
                                haptics?.tick()
                                onSelect(prov.id)
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = prov.freq,
                        color = if (selected) palette.textOnAccent.copy(alpha = 0.82f) else palette.inkMuted,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = prov.label,
                        color = fgColor,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
