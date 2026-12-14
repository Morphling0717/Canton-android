package io.github.morphling0717.canto.remote.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

val CantoJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
    encodeDefaults = true
    explicitNulls = false
}

@Serializable
data class Picture(
    val url: String = "",
)

@Serializable
data class MediaMeta(
    val provider: String = "",
    val identifier: String = "",
)

@Serializable
data class MediaInfo(
    val title: String = "",
    val artist: String = "",
    val artists: List<String> = emptyList(),
    val album: String = "",
    val cover: Picture = Picture(),
    @SerialName("duration_secs") val durationSecs: Long? = null,
    @SerialName("media_kind") val mediaKind: String = "audio",
    val meta: MediaMeta = MediaMeta(),
)

@Serializable
data class LyricWord(
    val start: Double = 0.0,
    val duration: Double = 0.0,
    val text: String = "",
)

@Serializable
data class FuriganaSegment(
    val text: String = "",
    val ruby: String? = null,
)

@Serializable
data class LyricLine(
    val time: Double = 0.0,
    @SerialName("end_time") val endTime: Double? = null,
    val text: String = "",
    val words: List<LyricWord> = emptyList(),
    @SerialName("roma_words") val romaWords: List<LyricWord> = emptyList(),
    val furigana: List<FuriganaSegment> = emptyList(),
)

@Serializable
data class LyricsTrack(
    val lang: String = "",
    val lines: List<LyricLine> = emptyList(),
)

@Serializable
data class LyricContext(
    val now: LyricLine = LyricLine(),
    val index: Int = 0,
    val total: Int = 0,
    val prev: List<LyricLine> = emptyList(),
    val next: List<LyricLine> = emptyList(),
)

@Serializable
data class LiveUser(
    val uid: String = "",
    val name: String = "",
    @SerialName("is_anchor") val isAnchor: Boolean = false,
    @SerialName("is_admin") val isAdmin: Boolean = false,
    @SerialName("guard_level") val guardLevel: Int = 0,
)

@Serializable
data class DanmakuMessage(
    @SerialName("room_id") val roomId: Long = 0,
    val text: String = "",
    val user: LiveUser = LiveUser(),
    @SerialName("timestamp_ms") val timestampMs: Long = 0,
    @SerialName("sc_price_cny") val scPriceCny: Double? = null,
)

@Serializable
data class QueueItem(
    val id: String = "",
    val media: MediaInfo = MediaInfo(),
    val requester: LiveUser = LiveUser(),
    @SerialName("playback_mode") val playbackMode: String = "audio_only",
    val priority: String = "normal",
    @SerialName("requested_at_ms") val requestedAtMs: Long = 0,
    @SerialName("is_idle") val isIdle: Boolean = false,
    @SerialName("is_album") val isAlbum: Boolean = false,
    @SerialName("album_request_title") val albumRequestTitle: String? = null,
    @SerialName("sc_price_cny") val scPriceCny: Double? = null,
)

@Serializable
data class PausedAlbumTrack(
    val item: QueueItem = QueueItem(),
    @SerialName("position_secs") val positionSecs: Double = 0.0,
)

@Serializable
data class SavedPlaylist(
    val id: String = "",
    val name: String = "",
    val items: List<QueueItem> = emptyList(),
    @SerialName("source_uri") val sourceUri: String? = null,
    @SerialName("auto_daily_sync") val autoDailySync: Boolean = false,
    @SerialName("last_synced_date") val lastSyncedDate: String? = null,
    @SerialName("updated_at_ms") val updatedAtMs: Long = 0,
)

@Serializable
data class NowPlaying(
    val item: QueueItem = QueueItem(),
    @SerialName("effective_mode") val effectiveMode: String = "audio_only",
    @SerialName("duration_secs") val durationSecs: Double = 0.0,
    @SerialName("position_secs") val positionSecs: Double = 0.0,
    @SerialName("position_at_ms") val positionAtMs: Long = 0L,
    @SerialName("source_label") val sourceLabel: String? = null,
    @SerialName("video_quality_label") val videoQualityLabel: String? = null,
    @SerialName("measured_lufs") val measuredLufs: Double? = null,
    @SerialName("loudness_gain_db") val loudnessGainDb: Double? = null,
    val lyrics: List<LyricsTrack> = emptyList(),
    @SerialName("lyric_now") val lyricNow: LyricContext? = null,
    @SerialName("lyric_trans") val lyricTrans: LyricLine? = null,
    @SerialName("lyric_roma") val lyricRoma: LyricLine? = null,
)

@Serializable
data class StageOutputView(
    val source: String = "internal",
    @SerialName("source_id") val sourceId: String = "",
    @SerialName("source_label") val sourceLabel: String = "",
    val status: String = "idle",
    @SerialName("track_key") val trackKey: String = "",
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    @SerialName("cover_url") val coverUrl: String = "",
    @SerialName("requester_name") val requesterName: String? = null,
    @SerialName("duration_secs") val durationSecs: Double = 0.0,
    @SerialName("position_secs") val positionSecs: Double = 0.0,
    @SerialName("position_at_ms") val positionAtMs: Long = 0L,
    @SerialName("playback_rate") val playbackRate: Double = 1.0,
    val lyrics: List<LyricsTrack> = emptyList(),
    @SerialName("lyric_now") val lyricNow: LyricContext? = null,
    @SerialName("lyric_trans") val lyricTrans: LyricLine? = null,
    @SerialName("lyric_roma") val lyricRoma: LyricLine? = null,
)

@Serializable
data class CaptureSourceStatus(
    val kind: String = "",
    val id: String = "",
    val label: String = "",
    val enabled: Boolean = false,
    val phase: String = "idle",
    @SerialName("active_title") val activeTitle: String? = null,
    @SerialName("active_artist") val activeArtist: String? = null,
)

@Serializable
data class CaptureOverview(
    @SerialName("active_source") val activeSource: String = "internal",
    @SerialName("active_source_id") val activeSourceId: String = "",
    @SerialName("active_source_label") val activeSourceLabel: String = "歌匣点歌台",
    val sources: List<CaptureSourceStatus> = emptyList(),
)

@Serializable
data class DiangeConfig(
    @SerialName("manual_only_mode") val manualOnlyMode: Boolean = false,
    @SerialName("auto_play_mode") val autoPlayMode: String = "auto_all",
) {
    fun resolvedAutoPlayMode(): String {
        if (autoPlayMode.isNotBlank() && autoPlayMode != "auto_all") return autoPlayMode
        if (manualOnlyMode) return "manual_all"
        return autoPlayMode.ifBlank { "auto_all" }
    }
}

@Serializable
data class VideoWidgetConfig(
    val theme: String = "firefly",
    @SerialName("accent_color") val accentColor: String = "#38bdf8",
    @SerialName("fill_canvas") val fillCanvas: Boolean = true,
    val width: Int = 960,
    val scale: Double = 1.0,
    @SerialName("font_scale") val fontScale: Double = 1.1,
    val opacity: Double = 1.0,
    @SerialName("corner_radius") val cornerRadius: Int = 16,
    @SerialName("show_hud") val showHud: Boolean = true,
    @SerialName("show_requester") val showRequester: Boolean = true,
    @SerialName("show_progress") val showProgress: Boolean = true,
    @SerialName("enable_animations") val enableAnimations: Boolean = true,
    @SerialName("font_family") val fontFamily: String = "",
)

@Serializable
data class LyricsWidgetConfig(
    val theme: String = "transparent",
    @SerialName("accent_color") val accentColor: String = "#f5b95f",
    @SerialName("text_color") val textColor: String = "#ffffff",
    val width: Int = 780,
    val scale: Double = 1.0,
    @SerialName("font_scale") val fontScale: Double = 1.2,
    val opacity: Double = 0.98,
    @SerialName("corner_radius") val cornerRadius: Int = 18,
    val align: String = "center",
    @SerialName("show_prev_next") val showPrevNext: Boolean = true,
    @SerialName("show_translation") val showTranslation: Boolean = true,
    @SerialName("enable_animations") val enableAnimations: Boolean = true,
    @SerialName("font_family") val fontFamily: String = "",
    @SerialName("effect_style") val effectStyle: String = "karaoke_sweep",
    @SerialName("show_roma") val showRoma: Boolean = true,
    @SerialName("show_furigana") val showFurigana: Boolean = true,
    @SerialName("stroke_width") val strokeWidth: Double = 2.0,
    @SerialName("active_glow") val activeGlow: Boolean = true,
)

@Serializable
data class SpectrumWidgetConfig(
    val style: String = "mirror",
    val theme: String = "transparent",
    val width: Int = 760,
    val height: Int = 120,
    @SerialName("bar_count") val barCount: Int = 32,
    @SerialName("color_mode") val colorMode: String = "accent",
    @SerialName("accent_color") val accentColor: String = "#f5b95f",
    @SerialName("secondary_color") val secondaryColor: String = "#38bdf8",
    val opacity: Double = 0.95,
    val scale: Double = 1.0,
    val sensitivity: Double = 1.0,
    val glow: Boolean = true,
    @SerialName("corner_radius") val cornerRadius: Int = 16,
)

@Serializable
data class EffectWidgetConfig(
    val mode: String = "fume",
    val transparent: Boolean = true,
    @SerialName("background_mode") val backgroundMode: String = "latent",
    @SerialName("is_daylight") val isDaylight: Boolean = false,
    @SerialName("color_mode") val colorMode: String = "cover_auto",
    @SerialName("primary_color") val primaryColor: String = "#ffffff",
    @SerialName("accent_color") val accentColor: String = "#f5b95f",
    @SerialName("secondary_color") val secondaryColor: String = "#38bdf8",
    @SerialName("background_color") val backgroundColor: String = "#090b0e",
    @SerialName("font_family") val fontFamily: String = "",
    @SerialName("font_weight") val fontWeight: Int = 700,
    @SerialName("lyrics_font_scale") val lyricsFontScale: Double = 1.0,
    @SerialName("subtitle_font_scale") val subtitleFontScale: Double = 1.0,
    val opacity: Double = 1.0,
    @SerialName("subtitle_content_mode") val subtitleContentMode: String = "both",
    @SerialName("subtitle_overlay_background") val subtitleOverlayBackground: Boolean = false,
    @SerialName("audio_reactive") val audioReactive: Boolean = true,
    @SerialName("beat_strength") val beatStrength: Double = 1.0,
    @SerialName("render_scale") val renderScale: Double = 1.0,
    val antialias: String = "auto",
    @SerialName("static_mode") val staticMode: Boolean = false,
    @SerialName("show_now_playing_card") val showNowPlayingCard: Boolean = false,
    val width: Int = 1920,
    val height: Int = 1080,
    @SerialName("mode_tunings") val modeTunings: JsonObject = JsonObject(emptyMap()),
)

@Serializable
data class OverlayConfig(
    val theme: String = "firefly",
    val opacity: Double = 0.88,
    val scale: Double = 1.0,
    @SerialName("corner_radius") val cornerRadius: Int = 16,
    @SerialName("accent_color") val accentColor: String = "#dfb05b",
    @SerialName("show_lyrics") val showLyrics: Boolean = true,
    @SerialName("show_translation") val showTranslation: Boolean = true,
    @SerialName("show_queue") val showQueue: Boolean = true,
    @SerialName("max_visible_queue") val maxVisibleQueue: Int = 5,
    @SerialName("show_requester") val showRequester: Boolean = true,
    @SerialName("video_layout") val videoLayout: String = "fullscreen",
    @SerialName("font_scale") val fontScale: Double = 1.0,
    @SerialName("enable_animations") val enableAnimations: Boolean = true,
    @SerialName("board_title") val boardTitle: String = "歌匣 · 直播点歌台",
    @SerialName("title_font_scale") val titleFontScale: Double = 1.0,
    @SerialName("card_width") val cardWidth: Int = 480,
    @SerialName("show_marquee") val showMarquee: Boolean = false,
    @SerialName("marquee_speed") val marqueeSpeed: Double = 1.0,
    @SerialName("marquee_font_size") val marqueeFontSize: Int = 14,
    @SerialName("marquee_custom_text") val marqueeCustomText: String = "",
    @SerialName("font_family") val fontFamily: String = "",
    @SerialName("queue_auto_scroll") val queueAutoScroll: Boolean = true,
    @SerialName("separate_video_source") val separateVideoSource: Boolean = false,
    @SerialName("lyrics_mode") val lyricsMode: String = "embedded",
    @SerialName("lyrics_width") val lyricsWidth: Int = 780,
    val video: VideoWidgetConfig = VideoWidgetConfig(),
    val lyrics: LyricsWidgetConfig = LyricsWidgetConfig(),
    val spectrum: SpectrumWidgetConfig = SpectrumWidgetConfig(),
    val effect: EffectWidgetConfig = EffectWidgetConfig(),
    @SerialName("cover_ambient_glow") val coverAmbientGlow: Boolean = true,
)

@Serializable
data class AppConfig(
    @SerialName("server_port") val serverPort: Int = 29580,
    val volume: Float = 0.5f,
    val muted: Boolean = false,
    @SerialName("audio_output_device") val audioOutputDevice: String? = null,
    @SerialName("play_order_mode") val playOrderMode: String = "sequential",
    @SerialName("active_playlist_id") val activePlaylistId: String = "default",
    @SerialName("global_video_enabled") val globalVideoEnabled: Boolean = true,
    @SerialName("video_quality") val videoQuality: String = "1080p",
    @SerialName("video_playback_rate") val videoPlaybackRate: Double = 1.0,
    @SerialName("use_idle_playlist") val useIdlePlaylist: Boolean = true,
    @SerialName("lyric_offset_ms") val lyricOffsetMs: Int = 0,
    val diange: DiangeConfig = DiangeConfig(),
    val overlay: OverlayConfig = OverlayConfig(),
)

@Serializable
data class StageSnapshot(
    val status: String = "idle",
    @SerialName("now_playing") val nowPlaying: NowPlaying? = null,
    val queue: List<QueueItem> = emptyList(),
    @SerialName("album_queue") val albumQueue: List<QueueItem> = emptyList(),
    @SerialName("paused_album_track") val pausedAlbumTrack: PausedAlbumTrack? = null,
    @SerialName("developer_priority_override") val developerPriorityOverride: String? = null,
    @SerialName("saved_playlists") val savedPlaylists: List<SavedPlaylist> = emptyList(),
    @SerialName("active_playlist_id") val activePlaylistId: String = "default",
    val history: List<QueueItem> = emptyList(),
    @SerialName("recent_danmaku") val recentDanmaku: List<DanmakuMessage> = emptyList(),
    @SerialName("stage_output") val stageOutput: StageOutputView? = null,
    val capture: CaptureOverview? = null,
    val config: AppConfig = AppConfig(),
)

@Serializable
data class ToastNotice(
    val id: String = "",
    val level: String = "info",
    val title: String = "",
    val detail: String = "",
    @SerialName("timestamp_ms") val timestampMs: Long = 0,
)

@Serializable
data class SpectrumFrame(
    @SerialName("ts_ms") val tsMs: Long = 0,
    val bands: List<Int> = emptyList(),
    val rms: Float = 0f,
    @SerialName("peak_l") val peakL: Float = 0f,
    @SerialName("peak_r") val peakR: Float = 0f,
    val active: Boolean = false,
    val bass: Float = 0f,
    @SerialName("low_mid") val lowMid: Float = 0f,
    val mid: Float = 0f,
    val vocal: Float = 0f,
    val treble: Float = 0f,
    @SerialName("beat_pulse") val beatPulse: Float = 0f,
    @SerialName("downbeat_pulse") val downbeatPulse: Float = 0f,
)

@Serializable
data class RemoteDiscoverInfo(
    val app: String = "Canto",
    val version: String = "",
    @SerialName("protocol_version") val protocolVersion: Int = 1,
    @SerialName("mdns_host") val mdnsHost: String = "canto.local",
    @SerialName("preferred_ip") val preferredIp: String = "",
    @SerialName("lan_ips") val lanIps: List<String> = emptyList(),
    val port: Int = 29580,
    @SerialName("apk_available") val apkAvailable: Boolean = false,
    @SerialName("apk_download_path") val apkDownloadPath: String? = null,
)

@Serializable
data class PairExchangeResult(
    @SerialName("device_id") val deviceId: String,
    @SerialName("device_token") val deviceToken: String,
    @SerialName("device_name") val deviceName: String,
    val platform: String = "android",
    @SerialName("mdns_host") val mdnsHost: String = "canto.local",
    @SerialName("lan_ips") val lanIps: List<String> = emptyList(),
    val port: Int = 29580,
)

@Serializable
data class StoredHostSession(
    val hostId: String,
    val activeHost: String,
    val port: Int = 29580,
    val mdnsHost: String = "canto.local",
    val lanIps: List<String> = emptyList(),
    val deviceId: String,
    val deviceToken: String,
    val deviceName: String,
) {
    val baseUrl: String get() = "http://$activeHost:$port"
    val wsBaseUrl: String get() = "ws://$activeHost:$port"
}

@Serializable
data class AudioDeviceInfo(
    val name: String = "",
    @SerialName("is_default") val isDefault: Boolean = false,
)

@Serializable
data class EffectModInfo(
    val id: String = "",
    val name: String = "",
    val version: String = "",
    val author: String = "",
    val description: String = "",
    val enabled: Boolean = false,
    @SerialName("needs_reapproval") val needsReapproval: Boolean = false,
)

@Serializable
data class SearchResponse(
    val items: List<MediaInfo> = emptyList(),
)

@Serializable
data class SyncPongData(
    @SerialName("client_ms") val clientMs: Long = 0,
    @SerialName("server_ms") val serverMs: Long = 0,
    @SerialName("position_secs") val positionSecs: Double = 0.0,
    @SerialName("duration_secs") val durationSecs: Double = 0.0,
    val playing: Boolean = false,
    val rate: Double = 1.0,
)

@Serializable
data class ProgressTickData(
    @SerialName("position_secs") val positionSecs: Double = 0.0,
    @SerialName("duration_secs") val durationSecs: Double = 0.0,
    @SerialName("lyric_now") val lyricNow: LyricContext? = null,
    @SerialName("lyric_trans") val lyricTrans: LyricLine? = null,
    @SerialName("lyric_roma") val lyricRoma: LyricLine? = null,
    @SerialName("server_ts_ms") val serverTsMs: Long? = null,
    @SerialName("is_paused") val isPaused: Boolean? = null,
    @SerialName("playback_rate") val playbackRate: Double? = null,
)

@Serializable
data class StageProgressTickData(
    val source: String = "internal",
    @SerialName("source_id") val sourceId: String = "",
    @SerialName("position_secs") val positionSecs: Double = 0.0,
    @SerialName("duration_secs") val durationSecs: Double = 0.0,
    @SerialName("lyric_now") val lyricNow: LyricContext? = null,
    @SerialName("lyric_trans") val lyricTrans: LyricLine? = null,
    @SerialName("lyric_roma") val lyricRoma: LyricLine? = null,
    @SerialName("server_ts_ms") val serverTsMs: Long? = null,
    @SerialName("is_paused") val isPaused: Boolean? = null,
    @SerialName("playback_rate") val playbackRate: Double? = null,
)

@Serializable
data class StageOutputChangedData(
    @SerialName("auto_view") val autoView: StageOutputView? = null,
    val capture: CaptureOverview? = null,
)

@Serializable
data class RawWsEnvelope(
    val event: String = "",
    val data: JsonElement? = null,
)

fun formatTimeMmSs(secs: Double?): String {
    if (secs == null || !secs.isFinite() || secs < 0.0) return "00:00"
    val total = secs.toLong()
    val m = total / 60
    val s = total % 60
    return "%02d:%02d".format(m, s)
}

fun providerDisplayLabel(provider: String, fallback: String? = null): String = when (provider) {
    "netease" -> "网易云"
    "qq" -> "QQ音乐"
    "kuwo" -> "酷我"
    "kugou" -> "酷狗"
    "kugou-instr" -> "酷狗伴奏"
    "migu" -> "咪咕"
    "bilibili-video" -> "B站 BV"
    "bilibili" -> "B站音频"
    "local" -> "本地"
    "manual" -> "手动点歌"
    "wesing" -> "全民K歌"
    "gsmtc:apple_music" -> "Apple Music"
    "gsmtc:qqmusic" -> "QQ音乐 · 外源"
    "gsmtc:netease" -> "网易云 · 外源"
    "gsmtc:kugou" -> "酷狗 · 外源"
    "gsmtc:kuwo" -> "酷我 · 外源"
    else -> fallback?.takeIf { it.isNotBlank() } ?: provider.ifBlank { "未知音源" }
}

fun priorityShortLabel(priority: String?, scPriceCny: Double? = null): String? = when (priority) {
    "developer" -> "开发者"
    "host" -> "主播"
    "gift" -> if (scPriceCny != null && scPriceCny > 0) "SC ¥${scPriceCny.toInt()}" else "SC"
    "admin" -> "房管"
    "governor" -> "总督"
    "admiral" -> "提督"
    "captain", "guard" -> "舰长"
    "medal" -> "灯牌"
    else -> null
}
