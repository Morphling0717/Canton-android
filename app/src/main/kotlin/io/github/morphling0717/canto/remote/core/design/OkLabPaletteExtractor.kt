package io.github.morphling0717.canto.remote.core.design

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class CoverOkLabPalette(
    val primary: Color,
    val secondary: Color,
    val hex: String,
)

/**
 * Pure-Kotlin OKLab perceptual cover color extractor + WCAG contrast adapter.
 * Decodes directly from Coil's in-memory Bitmap — 100% immune to browser CORS cache taint!
 */
object OkLabPaletteExtractor {
    private val cache = object : LinkedHashMap<String, CoverOkLabPalette>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CoverOkLabPalette>?): Boolean = size > 64
    }

    fun getCached(key: String): CoverOkLabPalette? = synchronized(cache) { cache[key] }

    fun extract(cacheKey: String, bitmap: Bitmap): CoverOkLabPalette? {
        getCached(cacheKey)?.let { return it }
        val scaled = if (bitmap.width > 48 || bitmap.height > 48) {
            Bitmap.createScaledBitmap(bitmap, 48, 48, true)
        } else {
            bitmap
        }
        val w = scaled.width
        val h = scaled.height
        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        if (scaled !== bitmap) scaled.recycle()

        val palette = extractFromArgbPixels(pixels) ?: return null
        synchronized(cache) { cache[cacheKey] = palette }
        return palette
    }

    /** Pure JVM-testable OKLab pixel sampler (no Android framework dependency). */
    fun extractFromArgbPixels(pixels: IntArray): CoverOkLabPalette? {
        if (pixels.isEmpty()) return null

        // 24 hue buckets in OKLab space, weighted by chroma & mid-lightness
        val bucketWeight = DoubleArray(24)
        val bucketL = DoubleArray(24)
        val bucketA = DoubleArray(24)
        val bucketB = DoubleArray(24)

        var fallbackR = 0.0
        var fallbackG = 0.0
        var fallbackB = 0.0
        var fallbackCount = 0

        for (px in pixels) {
            val alpha = (px ushr 24) and 0xFF
            if (alpha < 140) continue
            val r = ((px ushr 16) and 0xFF) / 255.0
            val g = ((px ushr 8) and 0xFF) / 255.0
            val b = (px and 0xFF) / 255.0

            fallbackR += r; fallbackG += g; fallbackB += b; fallbackCount++

            val lab = srgbToOkLab(r, g, b)
            val chroma = hypot(lab[1], lab[2])
            if (chroma < 0.035 || lab[0] < 0.16 || lab[0] > 0.94) continue

            val hueRad = kotlin.math.atan2(lab[2], lab[1])
            val normHue = ((hueRad / (2.0 * Math.PI)) + 1.0) % 1.0
            val bin = (normHue * 24.0).toInt().coerceIn(0, 23)
            val lBell = 1.0 - abs(lab[0] - 0.62) * 1.15
            val weight = chroma.pow(1.65) * max(0.2, lBell)

            bucketWeight[bin] += weight
            bucketL[bin] += lab[0] * weight
            bucketA[bin] += lab[1] * weight
            bucketB[bin] += lab[2] * weight
        }

        val ranked = (0 until 24)
            .filter { bucketWeight[it] > 0.0 }
            .sortedByDescending { bucketWeight[it] }

        if (ranked.isEmpty()) {
            if (fallbackCount == 0) return null
            val rgb = srgbClamp(fallbackR / fallbackCount, fallbackG / fallbackCount, fallbackB / fallbackCount)
            val c = Color(rgb[0], rgb[1], rgb[2])
            return CoverOkLabPalette(primary = c, secondary = c, hex = toHex(c))
        }

        val top = ranked.first()
        val pLab = doubleArrayOf(
            bucketL[top] / bucketWeight[top],
            bucketA[top] / bucketWeight[top],
            bucketB[top] / bucketWeight[top],
        )
        // Pick secondary bucket at least 3 hue bins away
        val second = ranked.firstOrNull { idx ->
            val d = abs(idx - top)
            min(d, 24 - d) >= 3
        } ?: top
        val sLab = doubleArrayOf(
            bucketL[second] / bucketWeight[second],
            bucketA[second] / bucketWeight[second],
            bucketB[second] / bucketWeight[second],
        )

        val pRgb = okLabToSrgb(pLab[0].coerceIn(0.55, 0.84), pLab[1], pLab[2])
        val sRgb = okLabToSrgb(sLab[0].coerceIn(0.48, 0.80), sLab[1], sLab[2])
        val primary = Color(pRgb[0], pRgb[1], pRgb[2])
        val secondary = Color(sRgb[0], sRgb[1], sRgb[2])
        return CoverOkLabPalette(primary = primary, secondary = secondary, hex = toHex(primary))
    }

    /** Adapt extracted OKLab primary color for WCAG-crisp accent in Nocturne (dark) or Playbill (light). */
    fun adaptAccent(raw: Color, isPlaybill: Boolean): Color {
        val lab = srgbToOkLab(raw.red.toDouble(), raw.green.toDouble(), raw.blue.toDouble())
        val chroma = hypot(lab[1], lab[2])
        val targetL = if (isPlaybill) lab[0].coerceIn(0.42, 0.56) else lab[0].coerceIn(0.72, 0.86)
        val targetC = if (isPlaybill) chroma.coerceIn(0.08, 0.16) else chroma.coerceIn(0.09, 0.17)
        val scale = if (chroma > 1e-5) targetC / chroma else 0.0
        val rgb = okLabToSrgb(targetL, lab[1] * scale, lab[2] * scale)
        return Color(rgb[0], rgb[1], rgb[2])
    }

    fun readableOnAccent(accent: Color): Color {
        val lum = 0.2126f * linearize(accent.red) + 0.7152f * linearize(accent.green) + 0.0722f * linearize(accent.blue)
        return if (lum > 0.36f) Color(0xFF0A0C10) else Color(0xFFFAF8F4)
    }

    fun toHex(color: Color): String {
        val argb = color.toArgb()
        return "#%06x".format(argb and 0xFFFFFF)
    }

    private fun linearize(c: Float): Float =
        if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)

    private fun srgbToLinear(c: Double): Double =
        if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

    private fun linearToSrgb(c: Double): Double {
        val clamped = c.coerceIn(0.0, 1.0)
        return if (clamped <= 0.0031308) 12.92 * clamped else 1.055 * clamped.pow(1.0 / 2.4) - 0.055
    }

    fun srgbToOkLab(r: Double, g: Double, b: Double): DoubleArray {
        val lr = srgbToLinear(r)
        val lg = srgbToLinear(g)
        val lb = srgbToLinear(b)
        val l = cbrt(0.4122214708 * lr + 0.5363325363 * lg + 0.0514459929 * lb)
        val m = cbrt(0.2119034982 * lr + 0.6806995451 * lg + 0.1073969566 * lb)
        val s = cbrt(0.0883024619 * lr + 0.2817188376 * lg + 0.6299787005 * lb)
        return doubleArrayOf(
            0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
            1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
            0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s,
        )
    }

    fun okLabToSrgb(L: Double, a: Double, b: Double): FloatArray {
        val l_ = L + 0.3963377774 * a + 0.2158037573 * b
        val m_ = L - 0.1055613458 * a - 0.0638541728 * b
        val s_ = L - 0.0894841775 * a - 1.2914855480 * b
        val l = l_ * l_ * l_
        val m = m_ * m_ * m_
        val s = s_ * s_ * s_
        val lr = +4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s
        val lg = -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s
        val lb = -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s
        return srgbClamp(linearToSrgb(lr), linearToSrgb(lg), linearToSrgb(lb))
    }

    private fun srgbClamp(r: Double, g: Double, b: Double): FloatArray = floatArrayOf(
        r.coerceIn(0.0, 1.0).toFloat(),
        g.coerceIn(0.0, 1.0).toFloat(),
        b.coerceIn(0.0, 1.0).toFloat(),
    )

    /** Deterministic architectural gradient seed for empty / coverless crates & tracks. */
    fun derivePosterColors(seed: String): Pair<Color, Color> {
        var hash = 2166136261L
        for (ch in seed) {
            hash = (hash xor ch.code.toLong()) * 16777619L
        }
        val hue = (abs(hash % 360)).toDouble() * Math.PI / 180.0
        val c1 = okLabToSrgb(0.30, 0.065 * cos(hue), 0.065 * sin(hue))
        val c2 = okLabToSrgb(0.18, 0.045 * cos(hue + 0.7), 0.045 * sin(hue + 0.7))
        return Color(c1[0], c1[1], c1[2]) to Color(c2[0], c2[1], c2[2])
    }
}
