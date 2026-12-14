package io.github.morphling0717.canto.remote.core.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class CantoPalette(
    val isPlaybill: Boolean,
    val bg: Color,
    val surface1: Color,
    val surface2: Color,
    val surfaceGlass: Color,
    val hairline: Color,
    val hairlineStrong: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkMuted: Color,
    val accent: Color,
    val accentSecondary: Color,
    val textOnAccent: Color,
    val signalRed: Color,
    val emerald: Color,
    val sky: Color,
    val rose: Color,
)

val SignatureNocturneAccent = Color(0xFFDFB05B)
val SignaturePlaybillAccent = Color(0xFFB8781F)
val CantoSignalRed = Color(0xFFE62E26)

val LocalCantoPalette = staticCompositionLocalOf {
    buildCantoPalette(isPlaybill = false, coverPalette = null)
}

fun buildCantoPalette(
    isPlaybill: Boolean,
    coverPalette: CoverOkLabPalette?,
): CantoPalette {
    val rawAccent = coverPalette?.primary ?: if (isPlaybill) SignaturePlaybillAccent else SignatureNocturneAccent
    val accent = if (coverPalette != null) {
        OkLabPaletteExtractor.adaptAccent(rawAccent, isPlaybill)
    } else {
        rawAccent
    }
    val secondary = if (coverPalette != null) {
        OkLabPaletteExtractor.adaptAccent(coverPalette.secondary, isPlaybill)
    } else {
        if (isPlaybill) Color(0xFF8C5A1C) else Color(0xFF38BDF8)
    }
    val onAccent = OkLabPaletteExtractor.readableOnAccent(accent)

    return if (isPlaybill) {
        CantoPalette(
            isPlaybill = true,
            bg = Color(0xFFF2EFE8),
            surface1 = Color(0xFFFAF8F3),
            surface2 = Color(0xFFEBE6DB),
            surfaceGlass = Color(0xF5FAF8F3),
            hairline = Color(0x1C1C1914),
            hairlineStrong = Color(0x321C1914),
            inkPrimary = Color(0xFF1A1815),
            inkSecondary = Color(0xFF565148),
            inkMuted = Color(0xFF867F73),
            accent = accent,
            accentSecondary = secondary,
            textOnAccent = onAccent,
            signalRed = CantoSignalRed,
            emerald = Color(0xFF0E8F64),
            sky = Color(0xFF0284C7),
            rose = Color(0xFFD63251),
        )
    } else {
        CantoPalette(
            isPlaybill = false,
            bg = Color(0xFF090B0E),
            surface1 = Color(0xFF12151C),
            surface2 = Color(0xFF1B1F29),
            surfaceGlass = Color(0xF211141B),
            hairline = Color(0x1CFFFFFF),
            hairlineStrong = Color(0x30FFFFFF),
            inkPrimary = Color(0xFFF4F1EA),
            inkSecondary = Color(0xFFB3B0A8),
            inkMuted = Color(0xFF74767E),
            accent = accent,
            accentSecondary = secondary,
            textOnAccent = onAccent,
            signalRed = CantoSignalRed,
            emerald = Color(0xFF34D399),
            sky = Color(0xFF38BDF8),
            rose = Color(0xFFFB7185),
        )
    }
}

@Composable
fun CantoTheme(
    isPlaybill: Boolean,
    coverPalette: CoverOkLabPalette?,
    content: @Composable () -> Unit,
) {
    val target = buildCantoPalette(isPlaybill, coverPalette)
    val animAccent by animateColorAsState(target.accent, tween(520), label = "canto_accent")
    val animSecondary by animateColorAsState(target.accentSecondary, tween(520), label = "canto_sec")
    val animBg by animateColorAsState(target.bg, tween(340), label = "canto_bg")
    val animSurf1 by animateColorAsState(target.surface1, tween(340), label = "canto_s1")
    val animSurf2 by animateColorAsState(target.surface2, tween(340), label = "canto_s2")

    val live = target.copy(
        bg = animBg,
        surface1 = animSurf1,
        surface2 = animSurf2,
        accent = animAccent,
        accentSecondary = animSecondary,
        textOnAccent = OkLabPaletteExtractor.readableOnAccent(animAccent),
    )

    val m3Scheme = if (isPlaybill) {
        lightColorScheme(
            primary = live.accent,
            onPrimary = live.textOnAccent,
            background = live.bg,
            onBackground = live.inkPrimary,
            surface = live.surface1,
            onSurface = live.inkPrimary,
            surfaceVariant = live.surface2,
            onSurfaceVariant = live.inkSecondary,
            outline = live.hairlineStrong,
        )
    } else {
        darkColorScheme(
            primary = live.accent,
            onPrimary = live.textOnAccent,
            background = live.bg,
            onBackground = live.inkPrimary,
            surface = live.surface1,
            onSurface = live.inkPrimary,
            surfaceVariant = live.surface2,
            onSurfaceVariant = live.inkSecondary,
            outline = live.hairlineStrong,
        )
    }

    CompositionLocalProvider(LocalCantoPalette provides live) {
        MaterialTheme(colorScheme = m3Scheme, content = content)
    }
}
