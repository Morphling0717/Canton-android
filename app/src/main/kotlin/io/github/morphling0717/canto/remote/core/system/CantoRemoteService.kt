package io.github.morphling0717.canto.remote.core.system

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.os.Build
import android.os.IBinder
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.media.app.NotificationCompat.MediaStyle
import io.github.morphling0717.canto.remote.CantoApplication
import io.github.morphling0717.canto.remote.MainActivity
import io.github.morphling0717.canto.remote.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground MediaPlayback Service + `MediaSessionCompat`:
 * - Keeps `/ws/control` alive when screen locks or user switches apps
 * - Displays live cover art, track title, artist & current lyric on Android Lock Screen / Quick Settings
 * - Routes Lock Screen buttons & Bluetooth headphone double-tap straight to Canto Desktop!
 */
class CantoRemoteService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaSession: MediaSessionCompat? = null
    private var lastTitle: String = "歌匣 · Canto 遥控台"
    private var lastSubtitle: String = "已连接局域网舞台"
    private var lastPlaying: Boolean = false
    private var lastCover: Bitmap? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        val app = application as CantoApplication
        val session = MediaSessionCompat(this, "CantoRemoteMediaSession").apply {
            setCallback(
                object : MediaSessionCompat.Callback() {
                    override fun onPlay() {
                        app.controlSocket.sendSimpleCmd("resume")
                    }
                    override fun onPause() {
                        app.controlSocket.sendSimpleCmd("pause")
                    }
                    override fun onSkipToNext() {
                        app.controlSocket.sendSimpleCmd("play_next")
                    }
                    override fun onStop() {
                        app.controlSocket.sendSimpleCmd("stop")
                    }
                },
            )
            isActive = true
        }
        mediaSession = session

        val initNotif = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, initNotif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIF_ID, initNotif)
        }

        serviceScope.launch {
            app.controlSocket.snapshot.collectLatest { snap ->
                if (snap == null) {
                    lastTitle = "歌匣 · Canto 遥控台"
                    lastSubtitle = "等待连接电脑端"
                    lastPlaying = false
                } else {
                    val stage = snap.stageOutput
                    val isExt = stage != null && stage.source != "internal"
                    val np = snap.nowPlaying
                    lastTitle = if (isExt) stage!!.title.ifBlank { "外部舞台" } else np?.item?.media?.title ?: "等待开场曲目"
                    val artist = if (isExt) stage!!.artist else np?.item?.media?.artist ?: "点歌队列空闲"
                    val lyric = if (isExt) stage!!.lyricNow?.now?.text else np?.lyricNow?.now?.text
                    lastSubtitle = lyric?.takeIf { it.isNotBlank() } ?: artist
                    lastPlaying = if (isExt) stage!!.status == "playing" else snap.status == "playing"
                }
                lastCover = app.latestCoverBitmap.value
                updateMediaSessionAndNotification()
            }
        }
        serviceScope.launch {
            app.latestCoverBitmap.collectLatest { bmp ->
                lastCover = bmp
                updateMediaSessionAndNotification()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as CantoApplication
        when (intent?.action) {
            ACTION_TOGGLE_PAUSE -> app.controlSocket.sendSimpleCmd("toggle_pause")
            ACTION_NEXT -> app.controlSocket.sendSimpleCmd("play_next")
            ACTION_STOP -> app.controlSocket.sendSimpleCmd("stop")
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        serviceScope.cancel()
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }

    private fun updateMediaSessionAndNotification() {
        val ms = mediaSession ?: return
        val meta = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, lastTitle)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, lastSubtitle)
            .apply {
                lastCover?.let { putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, it) }
            }
            .build()
        ms.setMetadata(meta)

        val stateCode = if (lastPlaying) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED
        val pb = PlaybackStateCompat.Builder()
            .setActions(
                PlaybackStateCompat.ACTION_PLAY or
                    PlaybackStateCompat.ACTION_PAUSE or
                    PlaybackStateCompat.ACTION_PLAY_PAUSE or
                    PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                    PlaybackStateCompat.ACTION_STOP,
            )
            .setState(stateCode, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, 1.0f)
            .build()
        ms.setPlaybackState(pb)

        val nm = getSystemService(NotificationManager::class.java)
        nm?.notify(NOTIF_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val pauseIntent = actionPendingIntent(ACTION_TOGGLE_PAUSE, 1)
        val nextIntent = actionPendingIntent(ACTION_NEXT, 2)
        val stopIntent = actionPendingIntent(ACTION_STOP, 3)

        val toggleIcon = if (lastPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val toggleLabel = if (lastPlaying) "暂停" else "播放"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_canto_mark)
            .setContentTitle(lastTitle)
            .setContentText(lastSubtitle)
            .setLargeIcon(lastCover)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(toggleIcon, toggleLabel, pauseIntent)
            .addAction(android.R.drawable.ic_media_next, "下一首", nextIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "停止", stopIntent)
            .setStyle(
                MediaStyle()
                    .setMediaSession(mediaSession?.sessionToken)
                    .setShowActionsInCompactView(0, 1),
            )
            .build()
    }

    private fun actionPendingIntent(action: String, reqCode: Int): PendingIntent {
        val intent = Intent(this, CantoRemoteService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            this,
            reqCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val ch = NotificationChannel(
            CHANNEL_ID,
            "歌匣无线导播保活与锁屏控制",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "保持局域网播控连接并在锁屏展示当前曲目与切歌控制"
            setShowBadge(false)
        }
        nm.createNotificationChannel(ch)
    }

    companion object {
        private const val CHANNEL_ID = "canto_remote_media_v1"
        private const val NOTIF_ID = 29580
        private const val ACTION_TOGGLE_PAUSE = "io.github.morphling0717.canto.remote.TOGGLE_PAUSE"
        private const val ACTION_NEXT = "io.github.morphling0717.canto.remote.NEXT"
        private const val ACTION_STOP = "io.github.morphling0717.canto.remote.STOP"

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, CantoRemoteService::class.java))
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, CantoRemoteService::class.java))
            }
        }
    }
}
