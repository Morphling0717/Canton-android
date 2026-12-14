package io.github.morphling0717.canto.remote.core.network

import io.github.morphling0717.canto.remote.core.model.CantoJson
import io.github.morphling0717.canto.remote.core.model.SpectrumFrame
import io.github.morphling0717.canto.remote.core.model.StoredHostSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.atomic.AtomicReference

/**
 * Lock-free on-demand `/ws/spectrum?source=auto&fps=30` audio feed.
 * Zero Compose state triggers: Canvas / AGSL shaders sample `latestFrame()` directly at 120Hz!
 */
class CantoSpectrumSocket(
    private val http: OkHttpClient,
    private val scope: CoroutineScope,
) {
    private val latest = AtomicReference(SpectrumFrame())
    @Volatile
    private var activeSession: StoredHostSession? = null
    @Volatile
    private var enabled: Boolean = false
    @Volatile
    private var socket: WebSocket? = null
    private var reconnectJob: Job? = null

    fun latestFrame(): SpectrumFrame = latest.get()

    fun setActive(session: StoredHostSession?, shouldStream: Boolean) {
        val sameTarget = activeSession?.wsBaseUrl == session?.wsBaseUrl
        activeSession = session
        enabled = shouldStream && session != null
        if (!enabled) {
            disconnect()
            latest.set(SpectrumFrame(active = false))
            return
        }
        if (socket != null && sameTarget) return
        connect(session!!)
    }

    private fun disconnect() {
        reconnectJob?.cancel()
        reconnectJob = null
        runCatching { socket?.close(1000, "idle_suspend") }
        socket = null
    }

    private fun connect(session: StoredHostSession) {
        disconnect()
        val req = Request.Builder()
            .url("${session.wsBaseUrl}/ws/spectrum?source=auto&fps=30")
            .build()
        val ws = http.newWebSocket(
            req,
            object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (socket !== webSocket) return
                    runCatching {
                        val frame = CantoJson.decodeFromString<SpectrumFrame>(text)
                        latest.set(frame)
                    }
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    if (socket !== webSocket) return
                    socket = null
                    scheduleReconnect()
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (socket !== webSocket) return
                    socket = null
                    latest.set(SpectrumFrame(active = false))
                    scheduleReconnect()
                }
            },
        )
        socket = ws
    }

    private fun scheduleReconnect() {
        if (!enabled) return
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(2000L)
            val s = activeSession
            if (enabled && s != null) connect(s)
        }
    }
}
