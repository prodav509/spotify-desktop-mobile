/*
 * Spotify Desktop Mobile — unofficial Android shell for open.spotify.com
 * Copyright (c) 2026 Koshmarjk. All rights reserved.
 * Author: Koshmarjk — https://github.com/Koshmarjk
 * Original: https://github.com/Koshmarjk/spotify-desktop-mobile
 * Licensed under KANC v1.0 (see LICENSE / NOTICE). Removing this notice is prohibited.
 */

package com.spotify.desktop.mobile

/** Состояние web player, как его видит JS-мост. */
data class PlaybackSnapshot(
    val playing: Boolean = false,
    val title: String = "",
    val artist: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val hasTrack: Boolean = false,
    val coverUrl: String = ""
)

/**
 * Простой внутрипроцессный мост между Activity (WebView) и foreground-сервисом.
 * Оба компонента живут в одном процессе, поэтому статический объект удобнее Binder.
 * Все вызовы происходят на main thread.
 */
object PlaybackLink {
    @Volatile
    var state: PlaybackSnapshot = PlaybackSnapshot()

    /** Сервис подписывается, чтобы обновлять MediaSession, уведомление и wake locks. */
    @Volatile
    var onStateChanged: ((PlaybackSnapshot) -> Unit)? = null

    /** Activity подписывается, чтобы исполнять команды MediaSession внутри WebView. */
    @Volatile
    var onCommand: ((String) -> Unit)? = null

    /**
     * Отложенная команда из сценария Samsung (MediaButtonReceiver), когда Activity/WebView
     * ещё не готовы её исполнить. MainActivity забирает её после первого state-сообщения.
     */
    @Volatile
    var pendingCommand: String? = null

    fun updateState(snapshot: PlaybackSnapshot) {
        state = snapshot
        onStateChanged?.invoke(snapshot)
    }

    fun sendCommand(command: String) {
        val handler = onCommand
        if (handler != null) handler(command) else pendingCommand = command
    }
}
