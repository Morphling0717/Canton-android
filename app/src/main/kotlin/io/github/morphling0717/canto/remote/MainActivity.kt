package io.github.morphling0717.canto.remote

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import io.github.morphling0717.canto.remote.core.design.CantoTheme
import io.github.morphling0717.canto.remote.ui.screens.MainShellScreen
import io.github.morphling0717.canto.remote.ui.screens.PairingScreen

class MainActivity : ComponentActivity() {
    private val cantoApp: CantoApplication get() = application as CantoApplication

    private var pendingDeepLink by mutableStateOf<String?>(null)
    private var hwVolHudPulse by mutableLongStateOf(0L)
    private var hwVolLevel by mutableFloatStateOf(0.5f)
    private var hwVolMuted by mutableStateOf(false)
    private var teleprompterActive by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIncomingIntent(intent)
        enableEdgeToEdge()

        setContent {
            val session by cantoApp.session.collectAsState()
            val prefs by cantoApp.prefs.collectAsState()
            val revokedNotice by cantoApp.revokedNotice.collectAsState()
            val coverPalette by cantoApp.coverPalette.collectAsState()

            val notifLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) { }

            // Dynamic status bar & nav bar icon contrast for Nocturne <-> Playbill
            // Always force dark (light icons) while fullscreen OLED Teleprompter is open!
            LaunchedEffect(prefs.isPlaybillTheme, teleprompterActive) {
                if (prefs.isPlaybillTheme && !teleprompterActive) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
                    )
                } else {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                    )
                }
            }

            // WakeLock window flag synced with preference
            LaunchedEffect(prefs.wakeLockEnabled) {
                if (prefs.wakeLockEnabled) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            // Request POST_NOTIFICATIONS on Android 13+ when paired so MediaSession notification is visible
            LaunchedEffect(session != null) {
                if (session != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val ok = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!ok) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            CantoTheme(
                isPlaybill = prefs.isPlaybillTheme,
                coverPalette = coverPalette,
            ) {
                val activeSession = session
                if (activeSession == null) {
                    PairingScreen(
                        app = cantoApp,
                        revokedNotice = revokedNotice,
                        initialDeepLink = pendingDeepLink,
                        onDeepLinkConsumed = { pendingDeepLink = null },
                        onPaired = { newSession ->
                            cantoApp.activatePairedSession(newSession)
                        },
                    )
                } else {
                    MainShellScreen(
                        app = cantoApp,
                        session = activeSession,
                        hwVolHudPulse = hwVolHudPulse,
                        hwVolLevel = hwVolLevel,
                        hwVolMuted = hwVolMuted,
                        onTeleprompterOpenChange = { teleprompterActive = it },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        cantoApp.controlSocket.onAppForeground()
    }

    /**
     * Android-Exclusive Hardware Volume Key Interception:
     * Physical Volume Up / Down adjusts desktop Canto host playback volume in crisp 5% steps
     * with tactile X-axis linear motor tick and floating side OLED volume HUD!
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val activeSession = cantoApp.session.value
        val prefs = cantoApp.prefs.value
        if (activeSession != null && prefs.hardwareVolumeControl &&
            (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
        ) {
            val snap = cantoApp.controlSocket.snapshot.value
            val currentVol = snap?.config?.volume ?: hwVolLevel
            val delta = if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) 0.05f else -0.05f
            val nextVol = (currentVol + delta).coerceIn(0f, 1f)

            if (snap?.config?.muted == true && keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                cantoApp.controlSocket.sendMuted(false)
            }
            cantoApp.controlSocket.sendVolume(nextVol)
            cantoApp.controlSocket.patchSnapshot { s ->
                s.copy(config = s.config.copy(volume = nextVol, muted = if (delta > 0f) false else s.config.muted))
            }
            hwVolLevel = nextVol
            hwVolMuted = if (delta > 0f) false else (snap?.config?.muted ?: false)
            hwVolHudPulse = System.nanoTime()
            cantoApp.haptics.tick()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val data = intent?.dataString ?: return
        if (data.startsWith("canto://", ignoreCase = true) || data.contains("pair=", ignoreCase = true)) {
            pendingDeepLink = data
        }
    }
}
