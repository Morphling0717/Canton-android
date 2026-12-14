package io.github.morphling0717.canto.remote.core.network

import io.github.morphling0717.canto.remote.core.model.AudioDeviceInfo
import io.github.morphling0717.canto.remote.core.model.CantoJson
import io.github.morphling0717.canto.remote.core.model.EffectModInfo
import io.github.morphling0717.canto.remote.core.model.MediaInfo
import io.github.morphling0717.canto.remote.core.model.OverlayConfig
import io.github.morphling0717.canto.remote.core.model.PairExchangeResult
import io.github.morphling0717.canto.remote.core.model.QueueItem
import io.github.morphling0717.canto.remote.core.model.SavedPlaylist
import io.github.morphling0717.canto.remote.core.model.SearchResponse
import io.github.morphling0717.canto.remote.core.model.StageSnapshot
import io.github.morphling0717.canto.remote.core.model.StoredHostSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

class UnauthorizedDeviceException(message: String) : Exception(message)

/**
 * Dedicated high-priority HTTP client for Canto Tier 0/1 endpoints.
 * Completely isolated from Coil's image OkHttpClient so thumbnails can never stall control commands.
 */
class CantoApiClient(
    private val http: OkHttpClient,
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val configWriteMutex = Mutex()
    @Volatile
    private var cachedRawConfig: JsonObject? = null
    @Volatile
    var lastEnqueueMs: Long? = null
        private set

    fun updateCachedRawConfig(raw: JsonObject?) {
        if (raw != null) cachedRawConfig = raw
    }

    suspend fun pairWithCode(
        host: String,
        port: Int,
        pairCode: String,
        deviceName: String,
    ): PairExchangeResult = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("pair_code", pairCode.trim())
            put("device_name", deviceName.trim())
            put("platform", "android")
        }.toString()
        val req = Request.Builder()
            .url("http://$host:$port/api/remote/pair")
            .post(body.toRequestBody(jsonMediaType))
            .build()
        http.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw Exception(extractServerError(raw, "配对失败 (${resp.code})"))
            }
            CantoJson.decodeFromString<PairExchangeResult>(raw)
        }
    }

    suspend fun fetchSlimSnapshot(session: StoredHostSession): StageSnapshot = withContext(Dispatchers.IO) {
        val raw = getRaw(session, "/api/snapshot?slim=1")
        // Capture full raw `config` JSON object so Darkroom updates preserve all non-overlay fields
        runCatching {
            val root = CantoJson.parseToJsonElement(raw).jsonObject
            root["config"]?.jsonObject?.let { cachedRawConfig = it }
        }
        CantoJson.decodeFromString<StageSnapshot>(raw)
    }

    suspend fun search(
        session: StoredHostSession,
        provider: String,
        query: String,
        page: Int = 1,
        size: Int = 20,
    ): List<MediaInfo> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val p = URLEncoder.encode(provider, StandardCharsets.UTF_8.name())
        val raw = getRaw(session, "/api/search?provider=$p&q=$q&page=$page&size=$size")
        CantoJson.decodeFromString<SearchResponse>(raw).items
    }

    suspend fun enqueue(
        session: StoredHostSession,
        media: MediaInfo,
        mode: String,
        playNow: Boolean,
    ): Long = withContext(Dispatchers.IO) {
        val t0 = System.nanoTime()
        val mediaElem = CantoJson.encodeToJsonElement(MediaInfo.serializer(), media)
        val payload = buildJsonObject {
            put("media", mediaElem)
            put("mode", mode)
            put("play_now", playNow)
        }.toString()
        postJson(session, "/api/queue/enqueue", payload)
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
        lastEnqueueMs = elapsedMs
        elapsedMs
    }

    suspend fun fetchHistory(session: StoredHostSession): List<QueueItem> = withContext(Dispatchers.IO) {
        val raw = getRaw(session, "/api/history")
        CantoJson.decodeFromString<List<QueueItem>>(raw)
    }

    suspend fun fetchAudioDevices(session: StoredHostSession): List<AudioDeviceInfo> = withContext(Dispatchers.IO) {
        val raw = getRaw(session, "/api/audio/devices")
        CantoJson.decodeFromString<List<AudioDeviceInfo>>(raw)
    }

    suspend fun setAudioDevice(session: StoredHostSession, deviceName: String?) {
        val payload = buildJsonObject {
            if (deviceName.isNullOrBlank()) put("device_name", JsonPrimitive(null as String?))
            else put("device_name", deviceName)
        }.toString()
        postJson(session, "/api/audio/device", payload)
    }

    suspend fun reorderQueue(session: StoredHostSession, id: String, toIndex: Int) {
        val payload = buildJsonObject {
            put("id", id)
            put("to_index", toIndex)
        }.toString()
        postJson(session, "/api/queue/reorder", payload)
    }

    suspend fun toggleQueueMode(session: StoredHostSession, id: String) {
        postJson(session, "/api/queue/toggle_mode", buildJsonObject { put("id", id) }.toString())
    }

    suspend fun addBlacklist(session: StoredHostSession, kind: String, value: String, reason: String) {
        val payload = buildJsonObject {
            put("kind", kind)
            put("value", value)
            put("exact", true)
            put("reason", reason)
        }.toString()
        postJson(session, "/api/blacklist/add", payload)
    }

    suspend fun createPlaylist(session: StoredHostSession, name: String): SavedPlaylist = withContext(Dispatchers.IO) {
        val raw = postJson(session, "/api/playlists/create", buildJsonObject { put("name", name) }.toString())
        CantoJson.decodeFromString<SavedPlaylist>(raw)
    }

    suspend fun renamePlaylist(session: StoredHostSession, id: String, name: String) {
        postJson(session, "/api/playlists/rename", buildJsonObject { put("id", id); put("name", name) }.toString())
    }

    suspend fun deletePlaylist(session: StoredHostSession, id: String) {
        postJson(session, "/api/playlists/delete", buildJsonObject { put("id", id) }.toString())
    }

    suspend fun activatePlaylist(session: StoredHostSession, id: String) {
        postJson(session, "/api/playlists/activate", buildJsonObject { put("id", id) }.toString())
    }

    suspend fun addMediaToPlaylist(session: StoredHostSession, playlistId: String, media: MediaInfo) {
        val mediaElem = CantoJson.encodeToJsonElement(MediaInfo.serializer(), media)
        val payload = buildJsonObject {
            put("playlist_id", playlistId)
            put("media", mediaElem)
        }.toString()
        postJson(session, "/api/playlists/add_media", payload)
    }

    suspend fun importPlaylist(
        session: StoredHostSession,
        uri: String,
        playlistId: String? = null,
        createNew: Boolean = false,
    ): String = postJson(
        session,
        "/api/playlists/import",
        buildJsonObject {
            put("uri", uri)
            if (!playlistId.isNullOrBlank()) put("playlist_id", playlistId)
            put("create_new", createNew)
        }.toString(),
    )

    suspend fun refreshPlaylist(session: StoredHostSession, id: String): String =
        postJson(session, "/api/playlists/refresh", buildJsonObject { put("id", id) }.toString())

    suspend fun syncNetEaseDaily(session: StoredHostSession): String =
        postJson(session, "/api/playlists/sync_netease_daily", "{}")

    suspend fun playPlaylistItem(session: StoredHostSession, playlistId: String, itemId: String, playNow: Boolean) {
        val payload = buildJsonObject {
            put("playlist_id", playlistId)
            put("item_id", itemId)
            put("play_now", playNow)
        }.toString()
        postJson(session, "/api/playlists/play_item", payload)
    }

    suspend fun removePlaylistItem(session: StoredHostSession, playlistId: String, itemId: String) {
        val payload = buildJsonObject {
            put("playlist_id", playlistId)
            put("item_id", itemId)
        }.toString()
        postJson(session, "/api/playlists/remove_item", payload)
    }

    suspend fun setVideoRate(session: StoredHostSession, rate: Double) {
        postJson(session, "/api/player/video_rate", buildJsonObject { put("rate", rate) }.toString())
    }

    suspend fun setVideoQuality(session: StoredHostSession, quality: String) {
        postJson(session, "/api/player/video_quality", buildJsonObject { put("quality", quality) }.toString())
    }

    suspend fun setLyricOffset(session: StoredHostSession, offsetMs: Int) {
        postJson(session, "/api/config/lyric_offset", buildJsonObject { put("offset_ms", offsetMs) }.toString())
    }

    suspend fun toggleDesktopLyrics(session: StoredHostSession) {
        postJson(session, "/api/desktop_lyrics/toggle", "{}")
    }

    suspend fun resetDeveloperPriority(session: StoredHostSession) {
        postJson(session, "/api/developer/reset_priority", "{}")
    }

    suspend fun fetchSystemFonts(session: StoredHostSession): List<String> = withContext(Dispatchers.IO) {
        val raw = getRaw(session, "/api/system/fonts")
        val elem = CantoJson.parseToJsonElement(raw)
        when (elem) {
            is JsonArray -> elem.mapNotNull { (it as? JsonPrimitive)?.content }
            is JsonObject -> (elem["fonts"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }.orEmpty()
            else -> emptyList()
        }
    }

    suspend fun fetchEffectMods(session: StoredHostSession): List<EffectModInfo> = withContext(Dispatchers.IO) {
        val raw = getRaw(session, "/api/effects/mods")
        CantoJson.decodeFromString<List<EffectModInfo>>(raw)
    }

    /**
     * Single-flight serialized overlay config write preserving every non-overlay host field.
     */
    suspend fun updateOverlayConfig(session: StoredHostSession, overlay: OverlayConfig) {
        configWriteMutex.withLock {
            val baseConfig = cachedRawConfig ?: run {
                val raw = getRaw(session, "/api/snapshot?slim=1")
                CantoJson.parseToJsonElement(raw).jsonObject["config"]?.jsonObject
                    ?: throw Exception("无法读取主机基础配置")
            }
            val overlayElem = CantoJson.encodeToJsonElement(OverlayConfig.serializer(), overlay)
            val merged = LinkedHashMap<String, JsonElement>(baseConfig.size + 1)
            merged.putAll(baseConfig)
            merged["overlay"] = overlayElem
            val nextObj = JsonObject(merged)
            cachedRawConfig = nextObj
            postJson(session, "/api/config", nextObj.toString())
        }
    }

    suspend fun updateUseIdlePlaylist(session: StoredHostSession, enabled: Boolean) {
        configWriteMutex.withLock {
            val baseConfig = cachedRawConfig ?: run {
                val raw = getRaw(session, "/api/snapshot?slim=1")
                CantoJson.parseToJsonElement(raw).jsonObject["config"]?.jsonObject
                    ?: throw Exception("无法读取主机基础配置")
            }
            val merged = LinkedHashMap<String, JsonElement>(baseConfig.size + 1)
            merged.putAll(baseConfig)
            merged["use_idle_playlist"] = JsonPrimitive(enabled)
            val nextObj = JsonObject(merged)
            cachedRawConfig = nextObj
            postJson(session, "/api/config", nextObj.toString())
        }
    }

    suspend fun uploadDiagnostics(session: StoredHostSession, payload: JsonObject) {
        postJson(session, "/api/remote/diag", payload.toString())
    }

    suspend fun selfDisconnect(session: StoredHostSession) {
        runCatching { postJson(session, "/api/remote/self_disconnect", "{}") }
    }

    private suspend fun getRaw(session: StoredHostSession, path: String): String = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("${session.baseUrl}$path")
            .header("X-Canto-Token", session.deviceToken)
            .get()
            .build()
        http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (resp.code == 401) throw UnauthorizedDeviceException("设备凭据已失效或被主机踢出")
            if (!resp.isSuccessful) throw Exception(extractServerError(body, "请求失败 (${resp.code})"))
            body
        }
    }

    private suspend fun postJson(session: StoredHostSession, path: String, jsonBody: String): String =
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url("${session.baseUrl}$path")
                .header("X-Canto-Token", session.deviceToken)
                .post(jsonBody.toRequestBody(jsonMediaType))
                .build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 401) throw UnauthorizedDeviceException("设备凭据已失效或被主机踢出")
                if (!resp.isSuccessful) throw Exception(extractServerError(body, "请求失败 (${resp.code})"))
                body
            }
        }

    private fun extractServerError(body: String, fallback: String): String {
        return runCatching {
            val obj = CantoJson.parseToJsonElement(body).jsonObject
            (obj["error"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() } ?: fallback
        }.getOrDefault(fallback)
    }
}
