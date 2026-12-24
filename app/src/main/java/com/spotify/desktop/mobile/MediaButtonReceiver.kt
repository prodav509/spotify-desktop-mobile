/*
 * Spotify Desktop Mobile — unofficial Android shell for open.spotify.com
 * Copyright (c) 2026 Koshmarjk. All rights reserved.
 * Author: Koshmarjk — https://github.com/Koshmarjk
 * Original: https://github.com/Koshmarjk/spotify-desktop-mobile
 * Licensed under KANC v1.0 (see LICENSE / NOTICE). Removing this notice is prohibited.
 */

package com.spotify.desktop.mobile

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import android.view.KeyEvent

/**
 * Статический приёмник MEDIA_BUTTON: по нему Samsung «Режимы и рутины»
 * (PlayMediaSingleAppPickerActivity) добавляет приложение в список «Воспроизведение музыки».
 * Команды play/pause/toggle/next/prev/stop превращаем в команды нашему WebView-плееру.
 *
 * Дополнительно action ACTION_MEDIA_COMMAND + string extra "command" позволяет управлять
 * из Tasker/MacroDroid/adb:
 *   adb shell am broadcast -n com.spotify.desktop.mobile/.MediaButtonReceiver \
 *       -a com.spotify.desktop.mobile.MEDIA_COMMAND --es command play
 */
class MediaButtonReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_MEDIA_BUTTON -> {
                val key = intent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT) ?: return
                if (key.action != KeyEvent.ACTION_DOWN) return
                val cmd = when (key.keyCode) {
                    KeyEvent.KEYCODE_MEDIA_PLAY -> "play"
                    KeyEvent.KEYCODE_MEDIA_PAUSE -> "pause"
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> "toggle"
                    KeyEvent.KEYCODE_MEDIA_STOP -> "pause"
                    KeyEvent.KEYCODE_MEDIA_NEXT -> "next"
                    KeyEvent.KEYCODE_MEDIA_PREVIOUS -> "prev"
                    else -> return
                }
                Log.d(TAG, "MediaButtonReceiver: key=${key.keyCode} -> $cmd")
                handleCommand(context, cmd)
            }
            ACTION_MEDIA_COMMAND -> {
                val raw = intent.getStringExtra(EXTRA_COMMAND)?.trim()?.lowercase() ?: return
                val cmd = when (raw) {
                    "play", "pause", "toggle", "next", "prev" -> raw
                    "stop" -> "pause"
                    else -> return
                }
                Log.d(TAG, "MediaButtonReceiver: external command -> $cmd")
                handleCommand(context, cmd)
            }
        }
    }

    private fun handleCommand(context: Context, cmd: String) {
        // Единый путь: глобальная pending-команда; MainActivity заберёт её после
        // ближайшего state-сообщения монитора (или сразу после загрузки страницы).
        PlaybackLink.pendingCommand = cmd
        try {
            // singleTask: если Activity жива — она выходит вперёд (WebView не заморожен),
            // если нет — создаётся и после загрузки страницы выполнит pendingCommand.
            val launch = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            context.startActivity(launch)
        } catch (t: Throwable) {
            Log.w(TAG, "MediaButtonReceiver: не удалось запустить MainActivity", t)
        }
    }

    companion object {
        private const val TAG = "SpotifyDesktop"
        const val ACTION_MEDIA_COMMAND = "com.spotify.desktop.mobile.MEDIA_COMMAND"
        const val EXTRA_COMMAND = "command"
    }
}
