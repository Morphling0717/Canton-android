package io.github.morphling0717.canto.remote.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.Paint
import android.graphics.Typeface
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.morphling0717.canto.remote.CantoApplication
import io.github.morphling0717.canto.remote.core.design.LocalCantoPalette
import io.github.morphling0717.canto.remote.core.model.StageSnapshot
import io.github.morphling0717.canto.remote.core.storage.RemotePreferences
import io.github.morphling0717.canto.remote.core.sync.KaraokeLayoutEngine
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 120Hz Native Canvas Wireless Stage Teleprompter:
 * - Zero Compose recomposition per frame: driven directly by `withFrameNanos` + `LyricSyncClock`
 * - Word-by-word golden liquid sweep (`clipRect`) + gentle vertical syllable lift
 * - Japanese `<ruby>` furigana rendered above kanji & highlighted in exact syllable lockstep
 * - >4s interlude 3-2-1 pulsing countdown dots
 * - Forced Landscape Lock toggle, Left-Edge Dedicated Brightness Drag, Pinch-to-Zoom,
 *   OLED Pure Black `#000000`, Horizontal Mirror, ±50ms Local Offset, Keep-Screen-On
 */
@Composable
fun TeleprompterScreen(
    app: CantoApplication,
    snapshot: StageSnapshot?,
    prefs: RemotePreferences,
    onClose: () -> Unit,
) {
    val palette = LocalCantoPalette.current
    val context = LocalContext.current
    val activity = context as? Activity

    var hudVisible by remember { mutableStateOf(true) }
    var hudInteractionMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var landscapeLocked by remember { mutableStateOf(false) }
    var screenBrightness by remember { mutableFloatStateOf(-1f) }
    var showBrightnessHud by remember { mutableStateOf(false) }
    var showZoomHud by remember { mutableStateOf(false) }
    var centerGlyphPulse by remember { mutableLongStateOf(0L) }
    var fontScale by remember(prefs.teleprompterFontScale) { mutableFloatStateOf(prefs.teleprompterFontScale) }

    val framePosSecs = remember { mutableFloatStateOf(0f) }

    fun touchHud() {
        hudVisible = true
        hudInteractionMs = System.currentTimeMillis()
    }

    BackHandler(enabled = true) { onClose() }

    // Hold FLAG_KEEP_SCREEN_ON & cleanly restore orientation + system auto brightness on exit
    DisposableEffect(activity) {
        val win = activity?.window
        val prevOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        win?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            win?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (win != null) {
                val lp = win.attributes
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                win.attributes = lp
            }
            activity?.requestedOrientation = prevOrientation
        }
    }

    LaunchedEffect(landscapeLocked, activity) {
        activity?.requestedOrientation = if (landscapeLocked) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    LaunchedEffect(showBrightnessHud, screenBrightness) {
        if (showBrightnessHud) {
            delay(1400L)
            showBrightnessHud = false
        }
    }

    LaunchedEffect(showZoomHud, fontScale) {
        if (showZoomHud) {
            delay(1600L)
            showZoomHud = false
        }
    }

    LaunchedEffect(centerGlyphPulse) {
        if (centerGlyphPulse > 0L) {
            delay(650L)
            centerGlyphPulse = 0L
        }
    }

    // 120Hz frame loop reading local PLL clock directly (zero server lag)
    LaunchedEffect(prefs.localLyricOffsetMs) {
        while (true) {
            withFrameNanos {
                framePosSecs.floatValue = app.controlSocket.syncClock.sample(prefs.localLyricOffsetMs).toFloat()
            }
        }
    }

    val output = snapshot?.stageOutput
    val np = snapshot?.nowPlaying
    val isExternal = output != null && output.source != "internal" && output.title.isNotBlank()
    val isPlaying = if (isExternal) output?.status == "playing" else snapshot?.status == "playing"
    val title = if (isExternal) output?.title.orEmpty() else np?.item?.media?.title.orEmpty()
    val artist = if (isExternal) output?.artist.orEmpty() else np?.item?.media?.artist.orEmpty()
    val lyrics = if (isExternal) output?.lyrics.orEmpty() else np?.lyrics.orEmpty()

    // Auto-hide HUD after 4.2s of inactivity while actively playing for distraction-free singing
    LaunchedEffect(hudVisible, hudInteractionMs, isPlaying) {
        if (hudVisible && isPlaying) {
            delay(4200L)
            hudVisible = false
        }
    }

    val bgColor = if (prefs.teleprompterOled) Color.Black else Color(0xFF07090D)
    val accentColor = palette.accent

    // Pre-allocate all native Paint & Typeface objects once (ZERO per-frame GC allocations at 120Hz!)
    val normalTypeface = remember { Typeface.create(Typeface.DEFAULT, Typeface.NORMAL) }
    val boldTypeface = remember { Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
    val dimPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color(0x5AFFFFFF).toArgb()
            textAlign = Paint.Align.CENTER
            typeface = normalTypeface
        }
    }
    val nextLinePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color(0x5AFFFFFF).toArgb()
            textAlign = Paint.Align.CENTER
            typeface = normalTypeface
        }
    }
    val activeBasePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color(0x4DFFFFFF).toArgb()
            textAlign = Paint.Align.LEFT
            typeface = boldTypeface
        }
    }
    val activeGoldPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.LEFT
            typeface = boldTypeface
        }
    }
    val idleGoldPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = boldTypeface
        }
    }
    val rubyBasePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color(0x66FFFFFF).toArgb()
            textAlign = Paint.Align.CENTER
            typeface = normalTypeface
        }
    }
    val rubyGoldPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = boldTypeface
        }
    }
    val auxPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color(0xB8E6E2D8).toArgb()
            textAlign = Paint.Align.CENTER
            typeface = normalTypeface
        }
    }
    val romaPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color(0x88CFD6E3).toArgb()
            textAlign = Paint.Align.CENTER
            typeface = normalTypeface
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .pointerInput(Unit) {
                detectTransformGestures { _, _, zoom, _ ->
                    if (zoom != 1f) {
                        val next = (fontScale * zoom).coerceIn(0.75f, 1.85f)
                        fontScale = next
                        showZoomHud = true
                        app.updatePrefs { it.copy(teleprompterFontScale = next) }
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        if (hudVisible) hudVisible = false else touchHud()
                    },
                    onDoubleTap = {
                        app.haptics.commit()
                        app.controlSocket.sendTogglePause()
                        centerGlyphPulse = System.currentTimeMillis()
                    },
                )
            },
    ) {
        // 120Hz Native Canvas Karaoke Stage Surface (zero allocations, supports Mirror mode!)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = if (prefs.teleprompterMirror) -1f else 1f
                }
                .padding(horizontal = 24.dp, vertical = 64.dp),
        ) {
            val nowSecs = framePosSecs.floatValue.toDouble()
            val frame = KaraokeLayoutEngine.computeFrame(lyrics, nowSecs)
            val cx = size.width * 0.5f
            val cy = size.height * 0.46f

            val baseTextPx = (30f * density * fontScale).coerceIn(22f * density, 56f * density)
            val rubyPx = baseTextPx * 0.40f
            val sidePx = baseTextPx * 0.58f
            val auxPx = baseTextPx * 0.54f
            val accentArgb = accentColor.toArgb()
            val shadowArgb = accentColor.copy(alpha = 0.55f).toArgb()

            dimPaint.textSize = sidePx
            nextLinePaint.textSize = sidePx
            activeBasePaint.textSize = baseTextPx
            activeGoldPaint.color = accentArgb
            activeGoldPaint.textSize = baseTextPx
            activeGoldPaint.setShadowLayer(12f, 0f, 0f, shadowArgb)
            idleGoldPaint.color = accentArgb
            idleGoldPaint.textSize = sidePx * 1.1f
            idleGoldPaint.setShadowLayer(12f, 0f, 0f, shadowArgb)
            rubyBasePaint.textSize = rubyPx
            rubyGoldPaint.color = accentArgb
            rubyGoldPaint.textSize = rubyPx
            auxPaint.textSize = auxPx
            romaPaint.textSize = auxPx * 0.84f

            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas

                // 1. Interlude 3-2-1 Countdown Dots (>4s gap before next line)
                if (frame.interludeCountdown != null && frame.interludeCountdown > 0) {
                    val dotsY = cy - baseTextPx * 1.65f
                    for (d in 1..3) {
                        val lit = d <= frame.interludeCountdown
                        drawCircle(
                            color = if (lit) accentColor else Color(0x33FFFFFF),
                            radius = if (lit) 7.dp.toPx() else 5.dp.toPx(),
                            center = Offset(cx + (d - 2) * 24.dp.toPx(), dotsY),
                        )
                    }
                }

                // 2. Previous Line
                frame.prevLine?.text?.takeIf { it.isNotBlank() }?.let { prev ->
                    nc.drawText(prev, cx, cy - baseTextPx * 1.45f, dimPaint)
                }

                // 3. Active Line with Word-by-Word Liquid Gold Sweep + Japanese Ruby Furigana
                val active = frame.activeLine
                if (active == null || active.text.isBlank()) {
                    val idleText = if (title.isBlank()) "歌匣 120Hz 无线舞台提词器待命" else "♪ 伴奏进行中 · $title"
                    nc.drawText(idleText, cx, cy, idleGoldPaint)
                } else {
                    val tokens = frame.activeTokens
                    val maxLineW = size.width * 0.94f
                    val totalRawW = tokens.sumOf { activeBasePaint.measureText(it.text).toDouble() }.toFloat()
                    // Auto-fit scale so long lines never clip off-screen
                    val fitScale = if (totalRawW > maxLineW && totalRawW > 1f) (maxLineW / totalRawW).coerceIn(0.45f, 1f) else 1f
                    activeBasePaint.textSize = baseTextPx * fitScale
                    activeGoldPaint.textSize = baseTextPx * fitScale
                    rubyBasePaint.textSize = rubyPx * fitScale
                    rubyGoldPaint.textSize = rubyPx * fitScale

                    val totalW = tokens.sumOf { activeBasePaint.measureText(it.text).toDouble() }.toFloat()
                    var cursorX = cx - totalW * 0.5f

                    for (tok in tokens) {
                        val w = activeBasePaint.measureText(tok.text)
                        val prog = tok.progress.coerceIn(0f, 1f)
                        val liftY = if (prog in 0.02f..0.98f) -sin(prog * PI).toFloat() * 5.dp.toPx() else 0f
                        val drawY = cy + liftY

                        // Base unlit text
                        nc.drawText(tok.text, cursorX, drawY, activeBasePaint)

                        // Golden liquid sweep via clipRect
                        if (prog > 0f) {
                            nc.save()
                            nc.clipRect(
                                cursorX,
                                drawY - activeBasePaint.textSize * 1.4f,
                                cursorX + w * prog,
                                drawY + activeBasePaint.textSize * 0.45f,
                            )
                            nc.drawText(tok.text, cursorX, drawY, activeGoldPaint)
                            nc.restore()
                        }

                        // Japanese <ruby> furigana aligned centered above kanji token
                        if (!tok.ruby.isNullOrBlank()) {
                            val rPaint = if (prog >= 0.45f) rubyGoldPaint else rubyBasePaint
                            nc.drawText(tok.ruby, cursorX + w * 0.5f, drawY - activeBasePaint.textSize * 0.96f, rPaint)
                        }

                        cursorX += w
                    }
                }

                // 4. Aligned Translation & Romaji Subtitles
                var subY = cy + baseTextPx * 0.95f
                if (prefs.teleprompterShowAux) {
                    frame.activeTrans?.takeIf { it.isNotBlank() }?.let { trans ->
                        nc.drawText(trans, cx, subY, auxPaint)
                        subY += auxPx * 1.35f
                    }
                    frame.activeRoma?.takeIf { it.isNotBlank() }?.let { roma ->
                        nc.drawText(roma, cx, subY, romaPaint)
                        subY += auxPx * 1.25f
                    }
                }

                // 5. Next 2 Upcoming Lines
                val nextStartY = subY + sidePx * 0.65f
                frame.nextLines.forEachIndexed { idx, line ->
                    nextLinePaint.alpha = if (idx == 0) 115 else 65
                    nc.drawText(line.text, cx, nextStartY + idx * sidePx * 1.55f, nextLinePaint)
                }
            }
        }

        // Left-Edge Vertical Drag Dedicated Brightness Strip (42dp wide invisible gesture rail)
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .width(44.dp)
                .fillMaxSize(0.7f)
                .pointerInput(activity) {
                    detectVerticalDragGestures { _, dragAmount ->
                        val win = activity?.window ?: return@detectVerticalDragGestures
                        val cur = if (screenBrightness < 0f) 0.6f else screenBrightness
                        val next = (cur - dragAmount / 650f).coerceIn(0.05f, 1.0f)
                        screenBrightness = next
                        val lp = win.attributes
                        lp.screenBrightness = next
                        win.attributes = lp
                        showBrightnessHud = true
                    }
                },
        )

        // Brightness Capsule HUD
        AnimatedVisibility(
            visible = showBrightnessHud,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 18.dp),
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xCC10131C))
                    .border(1.dp, accentColor.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Brightness6, contentDescription = null, tint = accentColor, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "${(screenBrightness.coerceIn(0.05f, 1f) * 100f).roundToInt()}%",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        // Pinch-to-Zoom Live Scale Pill (tap to reset to 100%)
        AnimatedVisibility(
            visible = showZoomHud,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 64.dp),
        ) {
            Text(
                text = "字号 ${(fontScale * 100f).roundToInt()}% · 点击复位",
                color = Color.White,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xCC10131C))
                    .border(1.dp, accentColor.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                    .clickable {
                        app.haptics.detent()
                        fontScale = 1.0f
                        app.updatePrefs { it.copy(teleprompterFontScale = 1.0f) }
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }

        // Double-Tap Play/Pause Center Flash Glyph
        AnimatedVisibility(
            visible = centerGlyphPulse > 0L,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(Color(0xAA0A0D14))
                    .border(1.5.dp, accentColor, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(36.dp),
                )
            }
        }

        // Top & Bottom Floating Stage HUD (single-tap toggles visibility)
        AnimatedVisibility(
            visible = hudVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(Modifier.fillMaxSize()) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(0x9912151C))
                                .clickable { onClose() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "退出提词器", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(title.ifBlank { "120Hz 舞台提词器" }, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = (if (artist.isNotBlank()) "$artist · " else "") + "左缘滑动调亮度 · 双击播停 · 双指缩放",
                                color = Color(0x99FFFFFF),
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        HudTogglePill("横屏", landscapeLocked, Icons.Rounded.ScreenRotation) {
                            touchHud()
                            app.haptics.detent()
                            landscapeLocked = !landscapeLocked
                        }
                        HudTogglePill("OLED", prefs.teleprompterOled, null) {
                            touchHud()
                            app.haptics.tick()
                            app.updatePrefs { it.copy(teleprompterOled = !it.teleprompterOled) }
                        }
                        HudTogglePill("镜像", prefs.teleprompterMirror, Icons.Rounded.Flip) {
                            touchHud()
                            app.haptics.tick()
                            app.updatePrefs { it.copy(teleprompterMirror = !it.teleprompterMirror) }
                        }
                        HudTogglePill("双语", prefs.teleprompterShowAux, Icons.Rounded.Translate) {
                            touchHud()
                            app.haptics.tick()
                            app.updatePrefs { it.copy(teleprompterShowAux = !it.teleprompterShowAux) }
                        }
                    }
                }

                // Bottom Transport + Local Lyric Offset Bar
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xCC11141C))
                        .border(1.dp, Color(0x28FFFFFF), RoundedCornerShape(18.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Local offset ±50ms
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("本机微调", color = Color(0x99FFFFFF), fontSize = 10.sp)
                        OffsetBtn("-50") {
                            touchHud()
                            app.haptics.tick()
                            app.updatePrefs { it.copy(localLyricOffsetMs = (it.localLyricOffsetMs - 50).coerceIn(-2000, 2000)) }
                        }
                        Text(
                            text = "${if (prefs.localLyricOffsetMs > 0) "+" else ""}${prefs.localLyricOffsetMs}ms",
                            color = accentColor,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable {
                                touchHud()
                                app.haptics.tick()
                                app.updatePrefs { it.copy(localLyricOffsetMs = 0) }
                            },
                        )
                        OffsetBtn("+50") {
                            touchHud()
                            app.haptics.tick()
                            app.updatePrefs { it.copy(localLyricOffsetMs = (it.localLyricOffsetMs + 50).coerceIn(-2000, 2000)) }
                        }
                    }

                    // Quick Play/Pause + Next
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(accentColor)
                                .clickable {
                                    touchHud()
                                    app.haptics.commit()
                                    app.controlSocket.sendTogglePause()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "播停",
                                tint = palette.textOnAccent,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(0x28FFFFFF))
                                .clickable {
                                    touchHud()
                                    app.haptics.detent()
                                    app.controlSocket.sendPlayNext()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.SkipNext, contentDescription = "切歌", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HudTogglePill(
    label: String,
    active: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    onClick: () -> Unit,
) {
    val palette = LocalCantoPalette.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) palette.accent else Color(0x99141822))
            .border(1.dp, if (active) palette.accent else Color(0x33FFFFFF), RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = if (active) palette.textOnAccent else Color.White, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(3.dp))
        }
        Text(label, color = if (active) palette.textOnAccent else Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun OffsetBtn(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(Color(0x26FFFFFF))
            .clickable { onClick() }
            .padding(horizontal = 7.dp, vertical = 4.dp),
    ) {
        Text(text, color = Color.White, fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
    }
}
