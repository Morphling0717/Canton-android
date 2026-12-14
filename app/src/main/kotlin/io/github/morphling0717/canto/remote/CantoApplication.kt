package io.github.morphling0717.canto.remote

import android.app.Application
import android.graphics.Bitmap
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.allowHardware
import io.github.morphling0717.canto.remote.core.design.CantoHaptics
import io.github.morphling0717.canto.remote.core.design.CoverOkLabPalette
import io.github.morphling0717.canto.remote.core.design.OkLabPaletteExtractor
import io.github.morphling0717.canto.remote.core.network.CantoApiClient
import io.github.morphling0717.canto.remote.core.network.CantoControlSocket
import io.github.morphling0717.canto.remote.core.network.CantoSpectrumSocket
import io.github.morphling0717.canto.remote.core.network.CoverUrlOptimizer
import io.github.morphling0717.canto.remote.core.network.LanDiscoveryEngine
import io.github.morphling0717.canto.remote.core.network.RemoteConnState
import io.github.morphling0717.canto.remote.core.model.StoredHostSession
import io.github.morphling0717.canto.remote.core.storage.HostSessionVault
import io.github.morphling0717.canto.remote.core.storage.RemotePreferences
import io.github.morphling0717.canto.remote.core.system.CantoRemoteService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath
import java.io.File
import java.util.concurrent.TimeUnit

class CantoApplication : Application(), SingletonImageLoader.Factory {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Dedicated high-priority OkHttp client strictly for API and WebSocket endpoints (never starved by covers!). */
    val controlHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dispatcher(Dispatcher().apply { maxRequestsPerHost = 12 })
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }

    /** Isolated OkHttp pool strictly for Coil cover thumbnails & OKLab extraction. */
    val imageHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dispatcher(Dispatcher().apply { maxRequestsPerHost = 6 })
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    val vault: HostSessionVault by lazy { HostSessionVault(this) }
    val haptics: CantoHaptics by lazy { CantoHaptics(this) }
    val discovery: LanDiscoveryEngine by lazy { LanDiscoveryEngine(this, controlHttpClient) }
    val apiClient: CantoApiClient by lazy { CantoApiClient(controlHttpClient) }

    private val _session = MutableStateFlow<StoredHostSession?>(null)
    val session: StateFlow<StoredHostSession?> = _session.asStateFlow()

    private val _prefs = MutableStateFlow(RemotePreferences())
    val prefs: StateFlow<RemotePreferences> = _prefs.asStateFlow()

    private val _revokedNotice = MutableStateFlow<String?>(null)
    val revokedNotice: StateFlow<String?> = _revokedNotice.asStateFlow()

    private val _coverPalette = MutableStateFlow<CoverOkLabPalette?>(null)
    val coverPalette: StateFlow<CoverOkLabPalette?> = _coverPalette.asStateFlow()

    private val _latestCoverBitmap = MutableStateFlow<Bitmap?>(null)
    val latestCoverBitmap: StateFlow<Bitmap?> = _latestCoverBitmap.asStateFlow()

    val controlSocket: CantoControlSocket by lazy {
        CantoControlSocket(
            http = controlHttpClient,
            api = apiClient,
            discovery = discovery,
            scope = appScope,
            onSessionRelocated = { relocated ->
                vault.saveSession(relocated)
                _session.value = relocated
            },
            onDeviceRevoked = { reason ->
                vault.saveSession(null)
                _session.value = null
                _revokedNotice.value = reason
                spectrumSocket.setActive(null, false)
                CantoRemoteService.stop(this)
                haptics.warning()
            },
        )
    }

    val spectrumSocket: CantoSpectrumSocket by lazy {
        CantoSpectrumSocket(controlHttpClient, appScope)
    }

    override fun onCreate() {
        super.onCreate()
        _prefs.value = vault.loadPrefs()
        val stored = vault.loadSession()
        if (stored != null) {
            _session.value = stored
            controlSocket.start(stored)
            CantoRemoteService.start(this)
        }
    }

    override fun newImageLoader(context: android.content.Context): ImageLoader {
        return ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { imageHttpClient }))
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "canto_cover_cache").toOkioPath())
                    .maxSizeBytes(48L * 1024L * 1024L)
                    .build()
            }
            .allowHardware(false) // allows zero-copy OKLab pixel sampling & MediaSession bitmap reuse
            .build()
    }

    fun activatePairedSession(newSession: StoredHostSession) {
        _revokedNotice.value = null
        vault.saveSession(newSession)
        _session.value = newSession
        controlSocket.start(newSession)
        CantoRemoteService.start(this)
    }

    fun updatePrefs(transform: (RemotePreferences) -> RemotePreferences) {
        val next = transform(_prefs.value)
        _prefs.value = next
        vault.savePrefs(next)
    }

    fun unpairAndDisconnect() {
        val cur = _session.value
        appScope.launch {
            if (cur != null) {
                apiClient.selfDisconnect(cur)
            }
        }
        vault.saveSession(null)
        _session.value = null
        _revokedNotice.value = null
        _coverPalette.value = null
        _latestCoverBitmap.value = null
        spectrumSocket.setActive(null, false)
        controlSocket.stop(RemoteConnState.UNPAIRED)
        CantoRemoteService.stop(this)
    }

    fun resolveCoverUrl(rawUrl: String?, size: Int = 500): String? {
        val base = _session.value?.baseUrl ?: return null
        return CoverUrlOptimizer.resolveForHost(rawUrl, base, size)
    }

    fun onHeroCoverBitmapLoaded(cacheKey: String, bitmap: Bitmap?) {
        _latestCoverBitmap.value = bitmap
        if (bitmap == null) {
            _coverPalette.value = null
            return
        }
        appScope.launch(Dispatchers.Default) {
            val extracted = OkLabPaletteExtractor.extract(cacheKey, bitmap)
            if (extracted != null) {
                _coverPalette.value = extracted
                controlSocket.logDiag("oklab", "picked ${extracted.hex} (native bitmap)")
            }
        }
    }
}
