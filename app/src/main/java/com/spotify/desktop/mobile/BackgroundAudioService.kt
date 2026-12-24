/*
 * Spotify Desktop Mobile — unofficial Android shell for open.spotify.com
 * Copyright (c) 2026 Koshmarjk. All rights reserved.
 * Author: Koshmarjk — https://github.com/Koshmarjk
 * Original: https://github.com/Koshmarjk/spotify-desktop-mobile
 * Licensed under KANC v1.0 (see LICENSE / NOTICE). Removing this notice is prohibited.
 */

package com.spotify.desktop.mobile

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import java.net.HttpURLConnection
import java.net.URL

class BackgroundAudioService : Service() {

    companion object {
        const val CHANNEL_ID = "SpotifyBackgroundChannel"
        const val NOTIFICATION_ID = 1

        private const val TAG = "SpotifyBackground"
        private const val ACTION_TOGGLE = "com.spotify.desktop.mobile.action.TOGGLE"
        private const val ACTION_NEXT = "com.spotify.desktop.mobile.action.NEXT"
        private const val ACTION_PREV = "com.spotify.desktop.mobile.action.PREV"
    }

    private var mediaSession: MediaSession? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var notificationKey: String = ""
    private var coverUrl: String = ""
    private var coverBitmap: Bitmap? = null
    private var coverLoadingUrl: String = ""
    private val mainHandler = Handler(Looper.getMainLooper())

    private val stateListener: (PlaybackSnapshot) -> Unit = { snapshot ->
        applyPlaybackState(snapshot)
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        setupMediaSession()
        PlaybackLink.onStateChanged = stateListener
    }

    /** v1.93: команда из панели/наушников; если WebView уничтожен — pending + поднимаем Activity. */
    private fun dispatchCommand(cmd: String) {
        val handler = PlaybackLink.onCommand
        PlaybackLink.sendCommand(cmd)
        if (handler == null) {
            PlaybackLink.pendingCommand = cmd
            try {
                startActivity(Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                })
            } catch (t: Throwable) {
                Log.w(TAG, "dispatchCommand: не удалось запустить MainActivity", t)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> dispatchCommand("toggle")
            ACTION_NEXT -> dispatchCommand("next")
            ACTION_PREV -> dispatchCommand("prev")
        }

        // Обязательный startForeground для FGS mediaPlayback (заодно обновляет уведомление).
        startForeground(NOTIFICATION_ID, buildNotification(PlaybackLink.state))
        notificationKey = notificationKeyOf(PlaybackLink.state)
        applyPlaybackState(PlaybackLink.state)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    override fun onDestroy() {
        PlaybackLink.onStateChanged = null
        updateWakeLocks(false)
        try {
            mediaSession?.isActive = false
            mediaSession?.release()
        } catch (t: Throwable) {
            Log.w(TAG, "Ошибка при освобождении MediaSession", t)
        }
        mediaSession = null
        super.onDestroy()
    }

    private fun setupMediaSession() {
        val session = MediaSession(this, "SpotifyDesktop")
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() {
                dispatchCommand("play")
            }

            override fun onPause() {
                dispatchCommand("pause")
            }

            override fun onSkipToNext() {
                dispatchCommand("next")
            }

            override fun onSkipToPrevious() {
                dispatchCommand("prev")
            }

            override fun onSeekTo(pos: Long) {
                dispatchCommand("seek:$pos")
            }

            override fun onStop() {
                dispatchCommand("pause")
            }
        })
        session.isActive = true
        mediaSession = session
    }

    private fun applyPlaybackState(snapshot: PlaybackSnapshot) {
        val session = mediaSession
        if (snapshot.coverUrl != coverUrl) {
            coverUrl = snapshot.coverUrl
            coverBitmap = null
            coverLoadingUrl = ""
            notificationKey = ""
            if (coverUrl.isNotBlank()) loadCover(coverUrl)
        }
        if (session != null) {
            val metadata = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, snapshot.title.ifBlank { "Spotify Desktop" })
                .putString(MediaMetadata.METADATA_KEY_ARTIST, snapshot.artist)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, snapshot.durationMs.coerceAtLeast(0L))
            if (snapshot.coverUrl.isNotBlank()) {
                metadata.putString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI, snapshot.coverUrl)
                metadata.putString(MediaMetadata.METADATA_KEY_ART_URI, snapshot.coverUrl)
            }
            val bmp = coverBitmap
            if (bmp != null) {
                metadata.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, bmp)
                metadata.putBitmap(MediaMetadata.METADATA_KEY_ART, bmp)
            }
            session.setMetadata(metadata.build())
            val state = when {
                snapshot.playing -> PlaybackState.STATE_PLAYING
                snapshot.hasTrack -> PlaybackState.STATE_PAUSED
                else -> PlaybackState.STATE_NONE
            }
            session.setPlaybackState(
                PlaybackState.Builder()
                    .setActions(
                        PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                            PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or
                            PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO or
                            PlaybackState.ACTION_STOP
                    )
                    .setState(
                        state,
                        snapshot.positionMs.coerceAtLeast(0L),
                        if (snapshot.playing) 1f else 0f
                    )
                    .build()
            )
            session.isActive = true
        }

        updateWakeLocks(snapshot.playing)

        val key = notificationKeyOf(snapshot)
        if (key != notificationKey) {
            notificationKey = key
            val manager = getSystemService(NotificationManager::class.java)
            manager?.notify(NOTIFICATION_ID, buildNotification(snapshot))
        }
    }

    private fun notificationKeyOf(snapshot: PlaybackSnapshot): String {
        return listOf(
            snapshot.playing.toString(),
            snapshot.hasTrack.toString(),
            snapshot.title,
            snapshot.artist,
            snapshot.coverUrl
        ).joinToString("|")
    }

    /**
     * PARTIAL_WAKE_LOCK + Wi-Fi lock держим ТОЛЬКО пока JS сообщает playing=true.
     * Иначе при погашенном экране WebView/сеть может уснуть и звук прервётся.
     */
    @Suppress("DEPRECATION")
    private fun updateWakeLocks(playing: Boolean) {
        try {
            if (playing) {
                if (wakeLock == null) {
                    val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                    wakeLock = pm.newWakeLock(
                        PowerManager.PARTIAL_WAKE_LOCK,
                        "SpotifyDesktop:playback"
                    ).apply { setReferenceCounted(false) }
                }
                if (wakeLock?.isHeld != true) wakeLock?.acquire()

                if (wifiLock == null) {
                    val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                    val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                    } else {
                        WifiManager.WIFI_MODE_FULL_HIGH_PERF
                    }
                    wifiLock = wm.createWifiLock(mode, "SpotifyDesktop:playback").apply {
                        setReferenceCounted(false)
                    }
                }
                if (wifiLock?.isHeld != true) wifiLock?.acquire()
            } else {
                if (wakeLock?.isHeld == true) wakeLock?.release()
                if (wifiLock?.isHeld == true) wifiLock?.release()
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Не удалось обновить wake locks", t)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel(
                CHANNEL_ID,
                "Spotify Background Service Channel",
                NotificationManager.IMPORTANCE_LOW
            )
            serviceChannel.description = "Управление воспроизведением Spotify"
            serviceChannel.setShowBadge(false)
            serviceChannel.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(serviceChannel)
        }
    }

    private fun buildNotification(snapshot: PlaybackSnapshot): Notification {
        val hasMeta = snapshot.hasTrack && snapshot.title.isNotBlank()

        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleIcon = if (snapshot.playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val toggleLabel = if (snapshot.playing) "Пауза" else "Воспроизвести"

        val style = Notification.MediaStyle()
            .setMediaSession(mediaSession?.sessionToken)
            .setShowActionsInCompactView(0, 1, 2)

        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(if (hasMeta) snapshot.title else "Spotify Desktop")
            .setContentText(if (hasMeta && snapshot.artist.isNotBlank()) snapshot.artist else "Фоновое воспроизведение")
            .setContentIntent(contentIntent)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setStyle(style)
            .addAction(action(android.R.drawable.ic_media_previous, "Предыдущий", ACTION_PREV))
            .addAction(action(toggleIcon, toggleLabel, ACTION_TOGGLE))
            .addAction(action(android.R.drawable.ic_media_next, "Следующий", ACTION_NEXT))
        coverBitmap?.let { builder.setLargeIcon(it) }
        return builder.build()
    }

    /** v1.92: загружает обложку трека для artwork в MediaSession / шторке / экране блокировки. */
    private fun loadCover(url: String) {
        if (url.isBlank()) return
        coverLoadingUrl = url
        Thread {
            var bmp: Bitmap? = null
            try {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.connectTimeout = 5000
                conn.readTimeout = 8000
                conn.setRequestProperty("User-Agent", "Mozilla/5.0")
                conn.inputStream.use { bmp = BitmapFactory.decodeStream(it) }
                conn.disconnect()
            } catch (t: Throwable) {
                Log.w(TAG, "cover load failed", t)
            }
            val loaded = bmp
            mainHandler.post {
                if (coverLoadingUrl == url && loaded != null) {
                    coverBitmap = loaded
                    notificationKey = ""
                    applyPlaybackState(PlaybackLink.state)
                }
            }
        }.start()
    }

    private fun action(iconRes: Int, title: String, action: String): Notification.Action {
        val intent = Intent(this, BackgroundAudioService::class.java).setAction(action)
        val pendingIntent = PendingIntent.getService(
            this,
            action.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Action.Builder(
            Icon.createWithResource(this, iconRes),
            title,
            pendingIntent
        ).build()
    }
}
