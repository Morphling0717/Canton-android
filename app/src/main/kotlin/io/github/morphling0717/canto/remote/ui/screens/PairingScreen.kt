package io.github.morphling0717.canto.remote.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import io.github.morphling0717.canto.remote.CantoApplication
import io.github.morphling0717.canto.remote.core.design.LocalCantoPalette
import io.github.morphling0717.canto.remote.core.model.StoredHostSession
import io.github.morphling0717.canto.remote.core.network.DiscoveredCantoHost
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class ParsedPairPayload(
    val host: String? = null,
    val port: Int? = null,
    val pairCode: String? = null,
)

fun parseCantoQrOrLink(raw: String): ParsedPairPayload {
    val trimmed = raw.trim()
    if (trimmed.matches(Regex("^\\d{6}$"))) {
        return ParsedPairPayload(pairCode = trimmed)
    }
    return runCatching {
        val uri = Uri.parse(trimmed)
        val host = uri.host?.takeIf { it.isNotBlank() }
        val port = uri.port.takeIf { it in 1..65535 }
        val code = uri.getQueryParameter("pair")
            ?: uri.getQueryParameter("code")
            ?: uri.getQueryParameter("pair_code")
        ParsedPairPayload(host = host, port = port, pairCode = code)
    }.getOrDefault(ParsedPairPayload())
}

@Composable
fun PairingScreen(
    app: CantoApplication,
    revokedNotice: String?,
    initialDeepLink: String?,
    onDeepLinkConsumed: () -> Unit,
    onPaired: (StoredHostSession) -> Unit,
) {
    val palette = LocalCantoPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var hosts by remember { mutableStateOf<List<DiscoveredCantoHost>>(emptyList()) }
    var scanningLan by remember { mutableStateOf(true) }
    var hostInput by remember { mutableStateOf("canto.local") }
    var portInput by remember { mutableStateOf("29580") }
    var pairCode by remember { mutableStateOf("") }
    var deviceName by remember {
        mutableStateOf(
            "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}".trim(),
        )
    }
    var pairing by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showQrScanner by remember { mutableStateOf(false) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            showQrScanner = true
        } else {
            errorMsg = "未授予相机权限，可直接输入主机 IP 与 6 位配对码。"
        }
    }

    fun triggerLanScan() {
        scope.launch {
            scanningLan = true
            val found = app.discovery.scanOnce()
            hosts = found
            if (found.isNotEmpty() && (hostInput == "canto.local" || hostInput.isBlank())) {
                hostInput = found.first().host
                portInput = found.first().port.toString()
            }
            scanningLan = false
        }
    }

    fun executePair(targetHost: String, targetPort: Int, code: String) {
        val cleanHost = targetHost.trim()
        val cleanCode = code.trim()
        if (cleanHost.isBlank()) {
            errorMsg = "请先选择或输入歌匣主机地址"
            return
        }
        if (cleanCode.length < 4) {
            errorMsg = "请输入电脑端显示的 6 位配对码"
            return
        }
        scope.launch {
            pairing = true
            errorMsg = null
            runCatching {
                val res = app.apiClient.pairWithCode(
                    host = cleanHost,
                    port = targetPort,
                    pairCode = cleanCode,
                    deviceName = deviceName.ifBlank { "Android 手机" },
                )
                val matched = hosts.firstOrNull { it.host == cleanHost }
                val session = StoredHostSession(
                    hostId = res.mdnsHost.ifBlank { matched?.mdnsHost ?: cleanHost },
                    activeHost = cleanHost,
                    port = res.port.takeIf { it in 1..65535 } ?: targetPort,
                    mdnsHost = res.mdnsHost.ifBlank { matched?.mdnsHost ?: "canto.local" },
                    lanIps = res.lanIps.ifEmpty { matched?.lanIps ?: listOf(cleanHost) },
                    deviceId = res.deviceId,
                    deviceToken = res.deviceToken,
                    deviceName = res.deviceName.ifBlank { deviceName },
                )
                app.haptics.commit()
                onPaired(session)
            }.onFailure { err ->
                app.haptics.warning()
                errorMsg = err.message ?: "配对失败，请确认与电脑在同一局域网"
            }
            pairing = false
        }
    }

    LaunchedEffect(Unit) {
        triggerLanScan()
    }

    LaunchedEffect(initialDeepLink) {
        if (!initialDeepLink.isNullOrBlank()) {
            val parsed = parseCantoQrOrLink(initialDeepLink)
            parsed.host?.let { hostInput = it }
            parsed.port?.let { portInput = it.toString() }
            parsed.pairCode?.let { pairCode = it }
            onDeepLinkConsumed()
            if (!parsed.host.isNullOrBlank() && !parsed.pairCode.isNullOrBlank()) {
                executePair(parsed.host, parsed.port ?: 29580, parsed.pairCode)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Top Brand Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "CANTO STAGEHOUSE · NATIVE",
                        color = palette.accent,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.6.sp,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "歌匣无线遥控器",
                        color = palette.inkPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.accent)
                        .clickable {
                            app.haptics.detent()
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.CAMERA,
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) showQrScanner = true
                            else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QrCodeScanner,
                        contentDescription = "扫码配对",
                        tint = palette.textOnAccent,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }

            if (!revokedNotice.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.signalRed.copy(alpha = 0.14f))
                        .border(1.dp, palette.signalRed.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = revokedNotice,
                        color = palette.signalRed,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            // Dual-Radar LAN Discovery Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(palette.surface1)
                    .border(1.dp, palette.hairlineStrong, RoundedCornerShape(18.dp))
                    .padding(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    ) {
                        RadarPulseBadge(scanning = scanningLan, accent = palette.accent)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "局域网双雷达发现",
                                color = palette.inkPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                            Text(
                                text = "UDP :29581 + mDNS",
                                color = palette.inkMuted,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.surface2)
                            .clickable(enabled = !scanningLan) {
                                app.haptics.tick()
                                triggerLanScan()
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = palette.accent, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (scanningLan) "扫描中" else "重扫",
                                color = palette.accent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                if (hosts.isEmpty()) {
                    Text(
                        text = if (scanningLan) "正在搜寻局域网内的歌匣主机…" else "暂未自动发现主机，请确保电脑已启动歌匣并处于同一 Wi-Fi，或直接扫码/手动输入 IP。",
                        color = palette.inkSecondary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (h in hosts) {
                            val selected = hostInput == h.host && portInput == h.port.toString()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) palette.accent.copy(alpha = 0.14f) else palette.surface2)
                                    .border(
                                        1.dp,
                                        if (selected) palette.accent else palette.hairline,
                                        RoundedCornerShape(12.dp),
                                    )
                                    .clickable {
                                        app.haptics.detent()
                                        hostInput = h.host
                                        portInput = h.port.toString()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                ) {
                                    Icon(Icons.Rounded.Wifi, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = "${h.app} ${h.version}".trim(),
                                            color = palette.inkPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                        )
                                        Text(
                                            text = "${h.host}:${h.port} · ${h.mdnsHost}",
                                            color = palette.inkSecondary,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Text(
                                    text = h.sourceTag,
                                    color = palette.accent,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(palette.accent.copy(alpha = 0.15f))
                                        .padding(horizontal = 7.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Pairing Form Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(palette.surface1)
                    .border(1.dp, palette.hairlineStrong, RoundedCornerShape(18.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("连接凭据配对", color = palette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)

                val fieldColors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = palette.hairlineStrong,
                    focusedTextColor = palette.inkPrimary,
                    unfocusedTextColor = palette.inkPrimary,
                    focusedLabelColor = palette.accent,
                    unfocusedLabelColor = palette.inkMuted,
                    cursorColor = palette.accent,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = hostInput,
                        onValueChange = { hostInput = it },
                        label = { Text("主机地址 / IP") },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.weight(2.2f),
                    )
                    OutlinedTextField(
                        value = portInput,
                        onValueChange = { portInput = it.filter { ch -> ch.isDigit() }.take(5) },
                        label = { Text("端口") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = fieldColors,
                        modifier = Modifier.weight(1f),
                    )
                }

                OutlinedTextField(
                    value = pairCode,
                    onValueChange = { pairCode = it.filter { ch -> ch.isDigit() }.take(6) },
                    label = { Text("电脑端 6 位配对码") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = deviceName,
                    onValueChange = { deviceName = it.take(28) },
                    label = { Text("本机显示名称") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (!errorMsg.isNullOrBlank()) {
                    Text(errorMsg!!, color = palette.signalRed, fontSize = 12.sp)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            app.haptics.detent()
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.CAMERA,
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) showQrScanner = true
                            else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.surface2,
                            contentColor = palette.inkPrimary,
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("扫码直连", fontWeight = FontWeight.SemiBold)
                    }

                    Button(
                        onClick = {
                            app.haptics.detent()
                            executePair(hostInput, portInput.toIntOrNull() ?: 29580, pairCode)
                        },
                        enabled = !pairing,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = palette.textOnAccent,
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.25f).height(48.dp),
                    ) {
                        if (pairing) {
                            CircularProgressIndicator(
                                color = palette.textOnAccent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            Text("立即配对上线", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Fullscreen Native CameraX + ML Kit Darkroom QR Scanner Overlay
        if (showQrScanner) {
            NativeQrScannerOverlay(
                onClose = { showQrScanner = false },
                onBarcodeScanned = { raw ->
                    val parsed = parseCantoQrOrLink(raw)
                    if (!parsed.host.isNullOrBlank() || !parsed.pairCode.isNullOrBlank()) {
                        showQrScanner = false
                        app.haptics.commit()
                        parsed.host?.let { hostInput = it }
                        parsed.port?.let { portInput = it.toString() }
                        parsed.pairCode?.let { pairCode = it }
                        if (!parsed.pairCode.isNullOrBlank()) {
                            executePair(
                                targetHost = parsed.host ?: hostInput,
                                targetPort = parsed.port ?: (portInput.toIntOrNull() ?: 29580),
                                code = parsed.pairCode,
                            )
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun RadarPulseBadge(scanning: Boolean, accent: Color) {
    val inf = rememberInfiniteTransition(label = "radar")
    val progress by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
        label = "radar_ring",
    )
    Box(modifier = Modifier.size(34.dp), contentAlignment = Alignment.Center) {
        if (scanning) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(
                    color = accent.copy(alpha = (1f - progress) * 0.65f),
                    radius = size.minDimension * 0.48f * progress,
                    style = Stroke(width = 2.dp.toPx()),
                )
            }
        }
        Icon(Icons.Rounded.Radar, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
    }
}

@OptIn(ExperimentalGetImage::class)
@Composable
private fun NativeQrScannerOverlay(
    onClose: () -> Unit,
    onBarcodeScanned: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val palette = LocalCantoPalette.current
    var torchOn by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<androidx.camera.core.Camera?>(null) }
    val consumed = remember { AtomicBoolean(false) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember { BarcodeScanning.getClient() }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { scanner.close() }
            runCatching { executor.shutdown() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val previewView = PreviewView(ctx)
                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                cameraProviderFuture.addListener(
                    {
                        val provider = cameraProviderFuture.get()
                        val preview = Preview.Builder().build().also {
                            it.surfaceProvider = previewView.surfaceProvider
                        }
                        val analysis = ImageAnalysis.Builder()
                            .setTargetResolution(Size(1280, 720))
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                        analysis.setAnalyzer(executor) { imageProxy ->
                            val mediaImage = imageProxy.image
                            if (mediaImage == null || consumed.get()) {
                                imageProxy.close()
                                return@setAnalyzer
                            }
                            val input = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                            scanner.process(input)
                                .addOnSuccessListener { barcodes ->
                                    val hit = barcodes.firstNotNullOfOrNull { it.rawValue }
                                    if (!hit.isNullOrBlank() && consumed.compareAndSet(false, true)) {
                                        previewView.post { onBarcodeScanned(hit) }
                                    }
                                }
                                .addOnCompleteListener {
                                    imageProxy.close()
                                }
                        }
                        runCatching {
                            provider.unbindAll()
                            boundCamera = provider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                analysis,
                            )
                        }
                    },
                    ContextCompat.getMainExecutor(ctx),
                )
                previewView
            },
        )

        // Darkroom viewfinder brackets
        Canvas(Modifier.fillMaxSize()) {
            val boxSize = size.minDimension * 0.66f
            val left = (size.width - boxSize) * 0.5f
            val top = (size.height - boxSize) * 0.46f
            val corner = 26.dp.toPx()
            val sw = 3.5.dp.toPx()
            val c = palette.accent
            // Top-left
            drawLine(c, Offset(left, top), Offset(left + corner, top), sw)
            drawLine(c, Offset(left, top), Offset(left, top + corner), sw)
            // Top-right
            drawLine(c, Offset(left + boxSize, top), Offset(left + boxSize - corner, top), sw)
            drawLine(c, Offset(left + boxSize, top), Offset(left + boxSize, top + corner), sw)
            // Bottom-left
            drawLine(c, Offset(left, top + boxSize), Offset(left + corner, top + boxSize), sw)
            drawLine(c, Offset(left, top + boxSize), Offset(left, top + boxSize - corner), sw)
            // Bottom-right
            drawLine(c, Offset(left + boxSize, top + boxSize), Offset(left + boxSize - corner, top + boxSize), sw)
            drawLine(c, Offset(left + boxSize, top + boxSize), Offset(left + boxSize, top + boxSize - corner), sw)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color(0x99000000))
                    .clickable { onClose() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "关闭扫码", tint = Color.White)
            }
            Text("对准电脑端歌匣配对二维码", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color(0x99000000))
                    .clickable {
                        torchOn = !torchOn
                        boundCamera?.cameraControl?.enableTorch(torchOn)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (torchOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                    contentDescription = "补光灯",
                    tint = if (torchOn) palette.accent else Color.White,
                )
            }
        }
    }
}
