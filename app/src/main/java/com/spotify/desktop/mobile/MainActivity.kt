/*
 * Spotify Desktop Mobile — unofficial Android shell for open.spotify.com
 * Copyright (c) 2026 Koshmarjk. All rights reserved.
 * Author: Koshmarjk — https://github.com/Koshmarjk
 * Original: https://github.com/Koshmarjk/spotify-desktop-mobile
 * Licensed under KANC v1.0 (see LICENSE / NOTICE). Removing this notice is prohibited.
 */

package com.spotify.desktop.mobile

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.ConsoleMessage
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.webkit.CustomHeader
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.Profile
import androidx.webkit.ProfileStore
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private companion object {
        const val TAG = "SpotifyDesktop"
        // v1.52: откат к 800 — при 440 innerWidth оставался 893 (min-width контента),
        // и страница выглядела огромной и обрезанной; 800/1.1 даёт стабильные 880.
        const val DESKTOP_WIDTH = 800

        /**
         * Точная копия UA, который Chrome на этом телефоне отдаёт в режиме
         * «Версия для ПК» (снято с самого Chrome: X11; Linux x86_64, Chrome/159).
         * Раньше был Windows Chrome/120 — другая identity.
         */
        const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/159.0.0.0 Safari/537.36"

        const val DESKTOP_CHROME_MAJOR = "159"
        const val DESKTOP_CHROME_FULL = "159.0.8154.112"

        /** Именно web player; login-хосты (accounts/challenge) сюда не входят намеренно. */
        val DESKTOP_ORIGINS = setOf(
            "https://open.spotify.com",
            "https://www.spotify.com",
            "https://spotify.com"
        )

        /** Сколько ждём сообщение JS-моста, прежде чем считать страницу зависшей. */
        const val BRIDGE_STALE_MS = 45_000L

        /** Минимальный интервал между запросами состояния при потере связи. */
        const val RECOVERY_COOLDOWN_MS = 180_000L
    }

    private lateinit var webView: WebView
    private lateinit var rootLayout: FrameLayout
    private lateinit var regionOverlay: LinearLayout

    private lateinit var bridgeStatusView: TextView
    private lateinit var nowPlayingTitle: TextView
    private lateinit var nowPlayingArtist: TextView
    private lateinit var nowPlayingTime: TextView
    private lateinit var nowPlayingProgress: ProgressBar
    private lateinit var nowPlayingPlayPause: ImageButton

    private val uiHandler = Handler(Looper.getMainLooper())
    /** elapsedRealtime последнего сообщения моста (0 — ещё не было). */
    private var lastBridgeMessageAt: Long = 0L
    private var lastRecoveryAt: Long = 0L

    private var defaultUserAgent: String = ""
    private var defaultUserAgentMetadata: UserAgentMetadata? = null
    private var desktopUserAgentMetadata: UserAgentMetadata? = null

    /** null — ещё не применяли; иначе какая identity сейчас выставлена в WebSettings. */
    private var desktopIdentity: Boolean? = null

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _: Boolean ->
        // Handle notification permission result if needed
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Команды из уведомления/MediaSession → JS внутри WebView
        PlaybackLink.onCommand = { command ->
            runOnUiThread { runPlayerCommand(command) }
        }

        // Разрешение на уведомления для Android 13+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        // Запускаем фоновый сервис для воспроизведения
        val serviceIntent = Intent(this, BackgroundAudioService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }

        // Разрешаем отладку WebView (для диагностики через chrome://inspect / adb)
        WebView.setWebContentsDebuggingEnabled((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0)

        defaultUserAgent = WebSettings.getDefaultUserAgent(this)

        rootLayout = FrameLayout(this)

        // Создаём WebView
        webView = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        // Верхний бар (навигация/обновление/фон) + WebView + нативная панель «Сейчас играет».
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        column.addView(webView)
        rootLayout.addView(column)

        regionOverlay = createRegionOverlay()
        rootLayout.addView(regionOverlay)

        setContentView(rootLayout)

        setupWebView()
        webView.loadUrl("https://open.spotify.com")
    }

    /**
     * Оверлей, который показывается, если Spotify перенаправил на why-not-available
     * (региональная блокировка по IP, например для России). Подсказывает включить VPN.
     */
    private fun createRegionOverlay(): LinearLayout {
        val pad = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 24f, resources.displayMetrics).toInt()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#121212"))
            setPadding(pad, pad, pad, pad)
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val title = TextView(this).apply {
            text = "Spotify недоступен в вашем регионе"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, pad / 2)
        }

        val body = TextView(this).apply {
            text = "Spotify блокирует подключения с IP вашей страны и перенаправляет на страницу «why-not-available».\n\n" +
                "1. Включите VPN на телефоне (любой, где выбран сервер другой страны).\n" +
                "2. Вернитесь в приложение и нажмите «Повторить».\n" +
                "3. Войдите по email и паролю Spotify (кнопка Google во встроенном браузере не работает)."
            setTextColor(Color.parseColor("#B3B3B3"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.15f)
            setPadding(0, 0, 0, pad)
        }

        val retryButton = Button(this).apply {
            text = "Повторить"
            setTextColor(Color.parseColor("#121212"))
            setBackgroundColor(Color.parseColor("#1DB954"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setOnClickListener {
                regionOverlay.visibility = View.GONE
                webView.clearCache(true)
                webView.loadUrl("https://open.spotify.com")
            }
        }

        container.addView(title)
        container.addView(body)
        container.addView(retryButton)
        return container
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    /**
     * Узкий верхний бар: назад, ручное обновление страницы и переход к настройкам
     * фоновой работы (отключение оптимизации батареи). Справа — индикатор heartbeat
     * JS-моста (зелёная точка, когда состояние плеера приходит свежим).
     */
    private fun createTopBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#0B0B0B"))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(38)
            )
            setPadding(dp(4), 0, dp(6), 0)
        }

        fun textButton(text: String, click: () -> Unit): TextView {
            return TextView(this).apply {
                this.text = text
                setTextColor(Color.parseColor("#CFCFCF"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                gravity = Gravity.CENTER
                setPadding(dp(8), 0, dp(8), 0)
                isClickable = true
                isFocusable = true
                setOnClickListener { click() }
            }
        }

        bar.addView(textButton("‹ Назад") {
            if (::webView.isInitialized && webView.canGoBack()) webView.goBack()
        })
        bar.addView(textButton("⟳ Обновить") { manualReload() })
        bar.addView(textButton("Фон") { requestIgnoreBatteryOptimization() })

        bar.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        })

        bridgeStatusView = TextView(this).apply {
            text = "○"
            setTextColor(Color.parseColor("#777777"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        }
        bar.addView(bridgeStatusView)
        return bar
    }

    /**
     * Нативная панель «Сейчас играет» под WebView: название, исполнитель, время,
     * прогресс и кнопки ⏮ ▶/⏸ ⏭. Состояние берётся из PlaybackLink (его обновляет
     * JS-монитор страницы). Команды идут тем же путём, что из уведомления.
     */
    private fun createNowPlayingBar(): View {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#181818"))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(5), dp(4), dp(5))
        }

        val textColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        nowPlayingTitle = TextView(this).apply {
            text = "Spotify Desktop"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        nowPlayingArtist = TextView(this).apply {
            text = ""
            setTextColor(Color.parseColor("#B3B3B3"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        textColumn.addView(nowPlayingTitle)
        textColumn.addView(nowPlayingArtist)

        nowPlayingTime = TextView(this).apply {
            text = "0:00 / 0:00"
            setTextColor(Color.parseColor("#B3B3B3"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(dp(6), 0, dp(4), 0)
        }

        fun mediaButton(iconRes: Int, description: String, command: String): ImageButton {
            return ImageButton(this).apply {
                setImageResource(iconRes)
                imageTintList = ColorStateList.valueOf(Color.parseColor("#CFCFCF"))
                contentDescription = description
                background = null
                setPadding(dp(7), dp(7), dp(7), dp(7))
                scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
                layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
                setOnClickListener { PlaybackLink.sendCommand(command) }
            }
        }

        val prevButton = mediaButton(android.R.drawable.ic_media_previous, "Предыдущий трек", "prev")
        nowPlayingPlayPause = mediaButton(android.R.drawable.ic_media_play, "Воспроизвести", "toggle")
        nowPlayingPlayPause.imageTintList = ColorStateList.valueOf(Color.parseColor("#1DB954"))
        val nextButton = mediaButton(android.R.drawable.ic_media_next, "Следующий трек", "next")

        row.addView(textColumn)
        row.addView(nowPlayingTime)
        row.addView(prevButton)
        row.addView(nowPlayingPlayPause)
        row.addView(nextButton)

        nowPlayingProgress = ProgressBar(
            this, null, android.R.attr.progressBarStyleHorizontal
        ).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(2)
            )
            max = 1000
            progressTintList = ColorStateList.valueOf(Color.parseColor("#1DB954"))
            progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#3A3A3A"))
        }

        container.addView(row)
        container.addView(nowPlayingProgress)
        return container
    }

    private fun formatTime(ms: Long): String {
        val total = (ms / 1000L).coerceAtLeast(0L)
        return String.format(java.util.Locale.US, "%d:%02d", total / 60, total % 60)
    }

    private fun updateNowPlayingUi() {
        if (::nowPlayingTitle.isInitialized) {
            val s = PlaybackLink.state
            nowPlayingTitle.text = if (s.title.isNotBlank()) s.title else "Spotify Desktop"
            nowPlayingArtist.text = when {
                s.artist.isNotBlank() -> s.artist
                s.hasTrack -> ""
                else -> "Нажми Play в плеере"
            }
            nowPlayingTime.text = formatTime(s.positionMs) + " / " + formatTime(s.durationMs)
            nowPlayingProgress.max = s.durationMs.coerceAtLeast(1L).toInt()
            nowPlayingProgress.progress = s.positionMs.coerceIn(0L, s.durationMs.coerceAtLeast(1L)).toInt()
            nowPlayingPlayPause.setImageResource(
                if (s.playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            )
            nowPlayingPlayPause.contentDescription = if (s.playing) "Пауза" else "Воспроизвести"
        }

        val fresh = lastBridgeMessageAt > 0 &&
            SystemClock.elapsedRealtime() - lastBridgeMessageAt <= 8000L
        if (::bridgeStatusView.isInitialized) {
            bridgeStatusView.text = if (fresh) "●" else "○"
            bridgeStatusView.setTextColor(Color.parseColor(if (fresh) "#1DB954" else "#777777"))
        }
    }

    private fun requestPlayerState() {
        webView.evaluateJavascript(
            "if(window.__spotifyDesktopSendState) window.__spotifyDesktopSendState();",
            null
        )
    }

    private fun checkBridgeHealth() {
        if (lastBridgeMessageAt == 0L || !::webView.isInitialized) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastBridgeMessageAt <= BRIDGE_STALE_MS ||
            now - lastRecoveryAt <= RECOVERY_COOLDOWN_MS) return
        if (webView.url?.let { Uri.parse(it).host } != "open.spotify.com") return
        lastRecoveryAt = now
        requestPlayerState()
    }

    /** Ручное обновление из верхнего бара (сбрасывает и watchdog-таймеры). */
    private fun manualReload() {
        if (!::webView.isInitialized) return
        val now = SystemClock.elapsedRealtime()
        lastBridgeMessageAt = now
        lastRecoveryAt = now
        Toast.makeText(this, "Перезагружаю страницу…", Toast.LENGTH_SHORT).show()
        webView.reload()
    }

    /**
     * Точечные CSS-правки интерфейса из assets/custom.css. Применяются только
     * на open.spotify.com после каждой загрузки/перезагрузки страницы; React-
     * перерисовки не сбрасывают <style>. Редактируется как обычный CSS-файл.
     */
    private fun injectCustomCss() {
        if (!::webView.isInitialized) return
        val css = try {
            assets.open("custom.css").bufferedReader().use { it.readText() }
        } catch (t: Throwable) {
            Log.w(TAG, "custom.css не найден", t)
            return
        }
        if (css.isBlank()) return
        // v2.15: если document-start уже вставил style, не перезаписываем textContent
        // (это заново собирало таблицу стилей на каждом onPageFinished). Если ранний
        // скрипт не сработал — обычная вставка; на commit documentElement/head может
        // быть ещё null, поэтому повторяем попытку на readystatechange/DOMContentLoaded/load.
        val js = "(function(){try{if(window.__sdEnsureCustomCss&&window.__sdEnsureCustomCss())return;}catch(e){}" +
            "var css=" + JSONObject.quote(css) + ",id='spotify-desktop-custom-css';" +
            "function a(){try{var r=document.head||document.documentElement;if(!r)return false;" +
            "var s=document.getElementById(id);" +
            "if(!s){s=document.createElement('style');s.id=id;s.textContent=css;r.appendChild(s);}" +
            "else if(s.textContent!==css){s.textContent=css;}" +
            "return true;}catch(e){return false;}}" +
            "if(!a()){document.addEventListener('DOMContentLoaded',a);document.addEventListener('readystatechange',a);window.addEventListener('load',a);}" +
            "})()"
        webView.evaluateJavascript(js, null)
    }

    /**
     * Samsung/Android может останавливать фон, если приложение в оптимизации батареи.
     * Кнопка «Фон» открывает системный запрос на исключение из оптимизации.
     */
    private fun requestIgnoreBatteryOptimization() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (pm.isIgnoringBatteryOptimizations(packageName)) {
            Toast.makeText(this, "Фоновая работа уже разрешена", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    .setData(Uri.parse("package:$packageName"))
            )
        } catch (t: Throwable) {
            Log.w(TAG, "Не удалось открыть запрос оптимизации батареи", t)
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (t2: Throwable) {
                Toast.makeText(this, "Откройте настройки батареи вручную", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val uiTicker = object : Runnable {
        override fun run() {
            updateNowPlayingUi()
            checkBridgeHealth()
            uiHandler.postDelayed(this, 500L)
        }
    }

    /**
     * Полный desktop-набор User-Agent Client Hints (UA-CH). Одной строки UA мало:
     * navigator.userAgentData / Sec-CH-UA-* иначе продолжают говорить Android/mobile.
     */
    private fun buildDesktopUserAgentMetadata(): UserAgentMetadata {
        val brands = listOf(
            UserAgentMetadata.BrandVersion.Builder()
                .setBrand("Google Chrome").setMajorVersion(DESKTOP_CHROME_MAJOR).setFullVersion(DESKTOP_CHROME_FULL).build(),
            UserAgentMetadata.BrandVersion.Builder()
                .setBrand("Not/A)Brand").setMajorVersion("8").setFullVersion("8.0.0.0").build(),
            UserAgentMetadata.BrandVersion.Builder()
                .setBrand("Chromium").setMajorVersion(DESKTOP_CHROME_MAJOR).setFullVersion(DESKTOP_CHROME_FULL).build()
        )
        return UserAgentMetadata.Builder()
            .setBrandVersionList(brands)
            .setFullVersion(DESKTOP_CHROME_FULL)
            .setPlatform("Linux")
            .setPlatformVersion("")
            .setArchitecture("x86")
            .setModel("")
            .setMobile(false)
            .setBitness(64)
            .setWow64(false)
            .build()
    }

    /**
     * Переключает identity WebView (UA-строка + UA-CH) между desktop-режимом и
     * нативным Android WebView. Для login-хостов нужен нативный UA (антибот),
     * для web player — десктопный. Ничего не делает, если identity уже такая.
     */
    private fun applyIdentity(desktop: Boolean) {
        if (desktopIdentity == desktop) return
        desktopIdentity = desktop

        val settings = webView.settings
        settings.userAgentString = if (desktop) DESKTOP_USER_AGENT else defaultUserAgent

        if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
            val metadata = if (desktop) desktopUserAgentMetadata else defaultUserAgentMetadata
            if (metadata != null) {
                try {
                    WebSettingsCompat.setUserAgentMetadata(settings, metadata)
                } catch (t: Throwable) {
                    Log.w(TAG, "Не удалось выставить User-Agent Metadata", t)
                }
            }
        }
    }

    private fun isDesktopHost(host: String?): Boolean {
        if (host == null) return false
        // Десктопный UA только для самого Web Player (и главной Spotify).
        // Для accounts.spotify.com (вход) и challenge.spotify.com (проверка reCAPTCHA)
        // используем родной UA WebView, чтобы антибот не отклонял вход.
        return host == "open.spotify.com" || host == "www.spotify.com" || host == "spotify.com"
    }

    /**
     * JS-шимы, запускаемые ДО скриптов страницы (только на desktop-origins):
     * - navigator.platform / maxTouchPoints / userAgentData, чтобы JS видел Windows Chrome;
     * - монитор состояния плеера, шлющий его в native через window.SpotifyDesktop.postMessage.
     */
    /**
     * v2.15: ранний <style> в document-start. В WebView скрипт выполняется, когда
     * documentElement уже создан, но head ещё нет, поэтому style кладётся в
     * documentElement — ДО первых стилей Spotify. Если корня ещё нет, ждём его
     * через MutationObserver + readystatechange/DOMContentLoaded (один
     * DOMContentLoaded на тяжёлой SPA может наступить через секунды после первой
     * отрисовки). Сторож переустанавливает style, если страница его удалит.
     */
    private fun earlyCssScript(): String {
        return try {
            val css = assets.open("custom.css").bufferedReader().use { it.readText() }
            if (css.isBlank()) return ""
            "(function(){" +
                "var css=" + JSONObject.quote(css) + ",id='spotify-desktop-custom-css',mo=null,watchedHead=null;" +
                "function root(){return document.head||document.documentElement;}" +
                "function attached(){var e=document.getElementById(id);return !!(e&&e.isConnected);}" +
                "function ensure(){try{" +
                    "var r=root();if(!r)return false;" +
                    "var s=document.getElementById(id);" +
                    "if(!s){s=document.createElement('style');s.id=id;s.textContent=css;}" +
                    "else if(s.textContent!==css){s.textContent=css;}" +
                    "if(!s.parentNode)r.appendChild(s);" +
                    "return true;" +
                "}catch(e){return false;}}" +
                "function watch(){try{" +
                    "if(mo)mo.disconnect();" +
                    "watchedHead=document.head||null;" +
                    "mo=new MutationObserver(function(){" +
                        "try{if((document.head||null)!==watchedHead)watch();if(!attached())ensure();}catch(e){}" +
                    "});" +
                    "if(document.documentElement)mo.observe(document.documentElement,{childList:true});" +
                    "if(document.head)mo.observe(document.head,{childList:true});" +
                "}catch(e){}}" +
                "function attempt(){if(!ensure())return false;if(!mo)watch();return true;}" +
                "window.__sdEnsureCustomCss=attempt;" +
                "if(!attempt()){" +
                    "try{var om=new MutationObserver(function(){if(attempt())om.disconnect();});om.observe(document,{childList:true,subtree:true});}catch(e){}" +
                    "document.addEventListener('DOMContentLoaded',attempt);" +
                "}" +
                "document.addEventListener('readystatechange',attempt);" +
                "window.addEventListener('load',attempt);" +
            "})();"
        } catch (t: Throwable) {
            ""
        }
    }

    private fun installDesktopScripts() {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            Log.w(TAG, "DOCUMENT_START_SCRIPT не поддерживается WebView")
            return
        }
        try {
            val mobile = assets.open("mobile.js").bufferedReader().use { it.readText() }
            WebViewCompat.addDocumentStartJavaScript(
                webView,
                earlyCssScript() + "\n" + mobile + "\n" + desktopDocumentStartScript + "\n" + playbackMonitorScript,
                DESKTOP_ORIGINS
            )
        } catch (t: Throwable) {
            Log.w(TAG, "Не удалось установить document-start скрипты", t)
        }

        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            try {
                WebViewCompat.addWebMessageListener(
                    webView,
                    "SpotifyDesktop",
                    DESKTOP_ORIGINS,
                    object : WebViewCompat.WebMessageListener {
                        override fun onPostMessage(
                            view: WebView,
                            message: WebMessageCompat,
                            sourceOrigin: Uri,
                            isMainFrame: Boolean,
                            replyProxy: JavaScriptReplyProxy
                        ) {
                            if (isMainFrame && sourceOrigin.host == "open.spotify.com") handlePlaybackMessage(message.data)
                        }
                    }
                )
            } catch (t: Throwable) {
                Log.w(TAG, "Не удалось установить WebMessageListener", t)
            }
        } else {
            Log.w(TAG, "WEB_MESSAGE_LISTENER не поддерживается WebView")
        }
    }

    private fun handlePlaybackMessage(data: String?) {
        if (data.isNullOrEmpty()) return
        lastBridgeMessageAt = SystemClock.elapsedRealtime()
        try {
            val json = JSONObject(data)
            val type = json.optString("t")
            if (type == "menu") { showMoreMenu(); return }
            if (type != "state") return
            PlaybackLink.updateState(
                PlaybackSnapshot(
                    playing = json.optBoolean("playing", false),
                    title = json.optString("title", ""),
                    artist = json.optString("artist", ""),
                    positionMs = json.optLong("positionMs", 0L),
                    durationMs = json.optLong("durationMs", 0L),
                    hasTrack = json.optBoolean("hasTrack", false),
                    coverUrl = json.optString("cover", "")
                )
            )
            // Команда из сценария Samsung (MediaButtonReceiver), отложенная до готовности WebView.
            val pending = PlaybackLink.pendingCommand
            // Пока страница грузится, title пуст — команду НЕ расходуем (иначе клик в пустоту).
            if (pending != null && PlaybackLink.state.title.isNotBlank()) {
                PlaybackLink.pendingCommand = null
                Log.d(TAG, "pending media command=$pending state.playing=${PlaybackLink.state.playing} title=${PlaybackLink.state.title}")
                uiHandler.postDelayed({
                    Log.d(TAG, "run pending media command=$pending state.playing=${PlaybackLink.state.playing}")
                    runPlayerCommand(pending)
                }, 900L)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Некорректное сообщение моста", t)
        }
    }

    /**
     * v1.94: меню «⋯» в мобильной шапке. Сюда переехали «Обновить» и «Фон»
     * из удалённой верхней панели «Назад · Обновить · Фон».
     */
    private fun showMoreMenu() {
        if (!::webView.isInitialized) return
        val options = arrayOf("Цветовая палитра", "Обновить страницу", "Фоновая работа (без оптимизации)")
        android.app.AlertDialog.Builder(this)
            .setTitle("Spotify Desktop")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> webView.evaluateJavascript("window.__sdPalette && window.__sdPalette()", null)
                    1 -> manualReload()
                    2 -> requestIgnoreBatteryOptimization()
                }
            }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    /** Команды из MediaSession/уведомления: кликаем кнопки web player или меняем currentTime. */
    private fun runPlayerCommand(command: String) {
        if (!::webView.isInitialized) return
        Log.d(TAG, "runPlayerCommand: $command state.playing=${PlaybackLink.state.playing}")

        val js = when {
            command == "toggle" ->
                "(function(){if(window.__spotifyDesktopClick)window.__spotifyDesktopClick('toggle');else{var b=document.querySelector('[data-testid=\"control-button-playpause\"]');if(b)b.click();}})()"

            command == "play" ->
                "(function(){var b=document.querySelector('[data-testid=\"control-button-playpause\"]');if(!b)return;var l=b.getAttribute('aria-label')||'';if(!/pause|пауз/i.test(l))b.click();})()"

            command == "pause" ->
                "(function(){var b=document.querySelector('[data-testid=\"control-button-playpause\"]');if(!b)return;var l=b.getAttribute('aria-label')||'';if(/pause|пауз/i.test(l))b.click();})()"

            command == "next" ->
                "(function(){if(window.__spotifyDesktopClick)window.__spotifyDesktopClick('next');else{var b=document.querySelector('[data-testid=\"control-button-skip-forward\"]');if(b)b.click();}})()"

            command == "prev" ->
                "(function(){if(window.__spotifyDesktopClick)window.__spotifyDesktopClick('prev');else{var b=document.querySelector('[data-testid=\"control-button-skip-back\"]');if(b)b.click();}})()"

            command.startsWith("seek:") -> {
                val ms = command.removePrefix("seek:").toLongOrNull() ?: return
                val seconds = ms / 1000.0
                "(function(){var m=document.querySelector('audio,video');" +
                    "if(m&&isFinite(m.duration)&&m.duration>30){m.currentTime=Math.max(0,Math.min(m.duration,$seconds));}})()"
            }

            else -> return
        }
        webView.evaluateJavascript(js, null)
        // v1.93: подтолкнуть state наверх — в фоне JS-таймеры могут тормозить
        uiHandler.postDelayed({
            if (::webView.isInitialized) webView.evaluateJavascript("(function(){try{if(window.__spotifyDesktopSendState)window.__spotifyDesktopSendState();}catch(e){}})()", null)
        }, 500L)
        uiHandler.postDelayed({
            if (::webView.isInitialized) webView.evaluateJavascript("(function(){try{if(window.__spotifyDesktopSendState)window.__spotifyDesktopSendState();}catch(e){}})()", null)
        }, 1300L)
    }

    /**
     * Android WebView автоматически добавляет X-Requested-With: <package> ко всем запросам.
     * Для Spotify Connect это яд: команда принимается (200 + ack_id), но не доставляется
     * игроку (ack_timeout). Пустой custom header в профиле (webkit 1.16+) перекрывает
     * автоматический заголовок; Chrome его не шлёт — поэтому там всё и работает.
     */
    private fun applyHeaderProfile() {
        try {
            val hasProfile = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
            val hasHeaders = WebViewFeature.isFeatureSupported(WebViewFeature.CUSTOM_REQUEST_HEADERS)
            Log.d(TAG, "Header profile support: MULTI_PROFILE=$hasProfile CUSTOM_REQUEST_HEADERS=$hasHeaders")
            if (hasProfile && hasHeaders) {
                val profile = ProfileStore.getInstance().getOrCreateProfile(Profile.DEFAULT_PROFILE_NAME)
                profile.addCustomHeader(CustomHeader("X-Requested-With", "", setOf("*")))
                WebViewCompat.setProfile(webView, Profile.DEFAULT_PROFILE_NAME)
                Log.d(TAG, "X-Requested-With suppression profile applied")
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Не удалось применить профиль заголовков", t)
        }
    }

    private fun setupWebView() {
        applyHeaderProfile()

        val settings = webView.settings
        settings.javaScriptEnabled = true
        // Кэш оболочки/ассетов. При наличии кэша WebView использует его даже офлайн,
        // а онлайн — берёт свежее, когда кэш недоступен.
        settings.cacheMode = WebSettings.LOAD_CACHE_ELSE_NETWORK
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.loadsImagesAutomatically = true
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        settings.mediaPlaybackRequiresUserGesture = false

        // Разрешаем открытие окон из JS (нужно для OAuth-редиректов и входа в аккаунт),
        // но окна должны открываться в этом же WebView, а не во внешнем браузере.
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.setSupportMultipleWindows(false)

        // Масштабирование десктопной страницы под экран телефона
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.setSupportZoom(true)
        settings.builtInZoomControls = true
        settings.displayZoomControls = false

        // Запоминаем нативные UA-CH до любых override, чтобы возвращать их на login-хостах
        if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
            try {
                defaultUserAgentMetadata = WebSettingsCompat.getUserAgentMetadata(settings)
            } catch (t: Throwable) {
                Log.w(TAG, "Не удалось прочитать исходные User-Agent Metadata", t)
            }
            desktopUserAgentMetadata = buildDesktopUserAgentMetadata()
        }

        // Desktop identity: UA-строка + UA-CH
        applyIdentity(true)

        // JS-шимы и монитор плеера
        installDesktopScripts()

        // Cookies важны для входа в аккаунт Spotify (включая сторонние cookies для accounts.spotify.com)
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
        }

        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (url != null) {
                    val host = Uri.parse(url).host
                    Log.d(TAG, "onPageStarted host=$host desktopIdentity=$desktopIdentity")
                    val needDesktop = isDesktopHost(host)
                    if (needDesktop != desktopIdentity) {
                        // Do not enqueue a second navigation from an already started request.
                        applyIdentity(needDesktop)
                    }
                }
            }

            override fun onPageCommitVisible(view: WebView?, url: String?) {
                super.onPageCommitVisible(view, url)
                // v2.15: самый ранний нативный хук после commit. Если document-start
                // не отработал (старый WebView/гонка), успеваем вставить CSS до onPageFinished.
                if (url != null && Uri.parse(url).host == "open.spotify.com") injectCustomCss()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                CookieManager.getInstance().flush()

                // Проверяем региональную блокировку Spotify
                if (url != null && url.contains("why-not-available")) {
                    regionOverlay.visibility = View.VISIBLE
                    return
                }
                regionOverlay.visibility = View.GONE

                // Масштабируем десктопный layout под мобильный экран (только для Web Player)
                val host = url?.let { Uri.parse(it).host } ?: ""
                if (host == "open.spotify.com") {
                    lastBridgeMessageAt = SystemClock.elapsedRealtime()
                    // Обновить состояние после входа, не пересоздавая Activity.
                    requestPlayerState()
                    // Подбираем масштаб так, чтобы десктопный layout шириной 800 CSS-px
                    // целиком помещался по ширине экрана телефона (не нужно скроллить вбок).
                    val dm = resources.displayMetrics
                    val scale = (dm.widthPixels / dm.density) / DESKTOP_WIDTH.toFloat()
                    val scaleStr = String.format(java.util.Locale.US, "%.3f", scale)
                    view?.evaluateJavascript(
                        """
                        (function() {
                            let meta = document.querySelector('meta[name="viewport"]');
                            if (!meta) {
                                meta = document.createElement('meta');
                                meta.name = 'viewport';
                                document.head.appendChild(meta);
                            }
                            meta.content = 'width=$DESKTOP_WIDTH, initial-scale=$scaleStr, maximum-scale=3.0, user-scalable=yes';
                            document.documentElement.style.zoom = '';
                        })();
                        """.trimIndent(),
                        null
                    )
                    injectCustomCss()
                }
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                Log.d(TAG, "shouldOverrideUrlLoading main=${request?.isForMainFrame} host=${Uri.parse(url).host}")
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    // Меняем identity только для основной навигации. iframe-ы (например,
                    // login внутри open.spotify.com) не должны переключать UA главной страницы.
                    if (request?.isForMainFrame == true) {
                        val needDesktop = isDesktopHost(request.url.host)
                        if (needDesktop != desktopIdentity) {
                            // Менять userAgentString прямо во время этой навигации нельзя:
                            // WebView отменяет запрос (net::ERR_ABORTED) и остаётся на старой
                            // странице. Поэтому UA меняем, отменяем переход и грузим его заново.
                            applyIdentity(needDesktop)
                            view?.post { if (!isDestroyed && desktopIdentity == needDesktop) view.loadUrl(url) }
                            return true
                        }
                    }
                    return false
                }
                // Специальные схемы (spotify://, intent:// и т.п.) пробуем передать системе
                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                    true
                } catch (e: Exception) {
                    false
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest?) {
                if (request == null) return
                val media = PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID
                val origin = request.origin
                if (origin.scheme == "https" && origin.host == "open.spotify.com" &&
                    origin.port in listOf(-1, 443) && media in request.resources
                ) request.grant(arrayOf(media)) else request.deny()
            }

            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                Log.d("SpotifyWebView", "${consoleMessage?.message()} (${consoleMessage?.sourceId()}:${consoleMessage?.lineNumber()})")
                return true
            }
        }

        // Включаем сторонние cookies (нужно для входа через аккаунт Spotify)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                webView.evaluateJavascript(
                    "(function(){var d=document.getElementById('sd-palette');if(d&&d.open){d.close();return true;}return false;})()"
                ) { closed ->
                    if (closed != "true" && !isDestroyed && !isFinishing) {
                        if (webView.canGoBack()) webView.goBack()
                        else {
                            isEnabled = false
                            onBackPressedDispatcher.onBackPressed()
                        }
                    }
                }
            }
        })
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Activity уже запущена (singleTask): просто показываем её, WebView не перезагружаем.
    }

    override fun onResume() {
        super.onResume()
        if (::webView.isInitialized && lastBridgeMessageAt > 0L) {
            // Grace-период после возврата из фона: даём JS-монитору прислать свежий state.
            lastBridgeMessageAt = SystemClock.elapsedRealtime()
        }
        uiHandler.removeCallbacks(uiTicker)
        uiHandler.post(uiTicker)
    }

    override fun onPause() {
        super.onPause()
        uiHandler.removeCallbacks(uiTicker)
        CookieManager.getInstance().flush()
    }

    override fun onDestroy() {
        uiHandler.removeCallbacksAndMessages(null)
        PlaybackLink.onCommand = null
        // Activity закрывается (не Home): плеера больше нет — снимаем playing/wake lock.
        PlaybackLink.updateState(PlaybackSnapshot())
        CookieManager.getInstance().flush()
        if (::webView.isInitialized) {
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.destroy()
        }
        super.onDestroy()
    }

    private val desktopDocumentStartScript: String = """
        (function () {
          'use strict';
          if (window !== window.top) return;
          try {
            // Офлайн-баннер + последний известный трек (сохраняется монитором в localStorage).
            (function () {
              function offlineShow() {
                var b = document.getElementById('spotify-desktop-offline');
                if (!b) {
                  b = document.createElement('div');
                  b.id = 'spotify-desktop-offline';
                  b.style.cssText = 'position:fixed;left:8px;right:8px;top:8px;z-index:2147483647;background:#1db954;color:#04150b;padding:8px 12px;border-radius:12px;font:600 13px/1.3 sans-serif;text-align:center;box-shadow:0 6px 20px rgba(0,0,0,.5);';
                  (document.documentElement || document.body).appendChild(b);
                }
                var last = null;
                try { last = JSON.parse(localStorage.getItem('spotifyDesktopLast') || 'null'); } catch (e) {}
                b.textContent = 'Нет сети — интерфейс из кэша, музыка недоступна' + (last && last.title ? ' · ' + last.title : '');
                b.style.display = 'block';
              }
              function offlineHide() {
                var b = document.getElementById('spotify-desktop-offline');
                if (b) b.style.display = 'none';
              }
              var offlineBusy = false;
              function offlineUpdate() {
                if (navigator.onLine !== false) { offlineHide(); return; }
                // navigator.onLine бывает false и при рабочей сети (например, через VPN):
                // проверяем реальным запросом, прежде чем показывать баннер.
                if (offlineBusy) return;
                offlineBusy = true;
                var done = false;
                var finish = function (ok) { if (done) return; done = true; offlineBusy = false; if (ok) offlineHide(); else offlineShow(); };
                setTimeout(function () { finish(false); }, 3500);
                try {
                  fetch(location.origin + '/favicon.ico?sdping=' + Date.now(), { cache: 'no-store' }).then(function (r) { finish(r.status < 500); }).catch(function () { finish(false); });
                } catch (e2) { finish(false); }
              }
              window.addEventListener('offline', offlineUpdate);
              window.addEventListener('online', offlineUpdate);
              if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', offlineUpdate); else offlineUpdate();
            })();
          } catch (e) {}
          try {
            // Нижняя навигация как в мобильном приложении (Figma reference): Главная / Поиск / Медиатека.
            (function () {
              var ICONS = {
                home: '<svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M12 2.7 2.4 11.2h2.8v9.1h5v-5.6h3.6v5.6h5v-9.1h2.8L12 2.7z"/></svg>',
                search: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true"><circle cx="10.5" cy="10.5" r="6.5"/><path d="M15.5 15.5 21 21" stroke-linecap="round"/></svg>',
                library: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true"><path d="M4 4v16M9 4v16M14 5l5 15" stroke-linecap="round"/></svg>'
              };
              function build() {
                if (!document.documentElement || document.getElementById('sd-bottom-nav')) return;
                var nav = document.createElement('div');
                nav.id = 'sd-bottom-nav';
                nav.innerHTML = '<button data-nav="home">' + ICONS.home + '<span>Главная</span></button>' +
                  '<button data-nav="search">' + ICONS.search + '<span>Поиск</span></button>' +
                  '<button data-nav="library">' + ICONS.library + '<span>Медиатека</span></button>';
                (document.documentElement || document.body).appendChild(nav);
                nav.addEventListener('click', function (ev) {
                  var b = ev.target && ev.target.closest ? ev.target.closest('button[data-nav]') : null;
                  if (!b) return;
                  var kind = b.getAttribute('data-nav');
                  // v1.94: если открыт полноэкранный Now Playing — сначала закрываем его,
                  // иначе вкладка меняет path, а npv остаётся висеть поверх.
                  if (document.documentElement.classList.contains('sd-npv-open')) {
                    try {
                      var npvBtns = document.querySelectorAll('button[aria-label]');
                      for (var nvi = 0; nvi < npvBtns.length; nvi++) {
                        if (/Скрыть экран/i.test(npvBtns[nvi].getAttribute('aria-label') || '') && npvBtns[nvi].offsetParent) {
                          npvBtns[nvi].click();
                          break;
                        }
                      }
                    } catch (e) {}
                  }
                  // SPA-переход через History API — без полной перезагрузки (мгновенно).
                  // Раньше полной навигацией делали из-за сдвига layout при zoom 1.1;
                  // zoom убран (v1.73) — SPA работает ровно.
                  if (kind === 'search' || kind === 'library') {
                    var spaPath = kind === 'search' ? '/search' : '/collection/tracks';
                    var fallbackUrl = 'https://open.spotify.com' + spaPath;
                    try {
                      if (location.pathname !== spaPath) {
                        history.pushState({}, '', spaPath);
                        window.dispatchEvent(new PopStateEvent('popstate'));
                      }
                      setTimeout(function () { try { markActive(); } catch (e) {} }, 60);
                      setTimeout(function () { try { markActive(); } catch (e) {} }, 500);
                    } catch (e) { location.href = fallbackUrl; }
                    return;
                  }
                  if (location.pathname !== '/') sdShowHomeSnap();
                  var want = 'Главная';
                  var all = document.querySelectorAll('button[aria-label], a[aria-label]');
                  for (var i = 0; i < all.length; i++) {
                    if ((all[i].getAttribute('aria-label') || '') === want) { all[i].click(); return; }
                  }
                  if (kind === 'home') { var h = document.querySelector('[data-testid="home-button"]'); if (h) h.click(); }
                });
                // --- v1.77: мгновенный возврат на Главную — показываем снимок, пока React рисует ---
                var sdHomeSnap = null;
                var sdSavedHomeSnap = null;
                var sdHomeRaw = null;
                try { sdHomeRaw = localStorage.getItem('sdHomeSnapV1'); } catch (e) {}
                function sdParseSavedHomeSnap() {
                  if (sdSavedHomeSnap || !sdHomeRaw) return;
                  try {
                    var sdObjSnap = JSON.parse(sdHomeRaw);
                    if (sdObjSnap && sdObjSnap.html && (Date.now() - (sdObjSnap.ts || 0) < 12 * 3600 * 1000)) sdSavedHomeSnap = sdObjSnap;
                    else { localStorage.removeItem('sdHomeSnapV1'); sdHomeRaw = null; }
                  } catch (e) {}
                }
                try {
                  if (window.requestIdleCallback) requestIdleCallback(function () { sdParseSavedHomeSnap(); }, { timeout: 2000 });
                  else setTimeout(sdParseSavedHomeSnap, 1500);
                } catch (e) {}
                var sdSnapLayer = null;
                var sdSnapTimer = null;
                var sdSnapFor = null;
                function sdHomeScroller() {
                  var m = document.querySelector('main');
                  var sc = m && m.parentElement && m.parentElement.parentElement;
                  if (!sc) return null;
                  if (getComputedStyle(sc).overflowY !== 'scroll') return null;
                  return sc;
                }
                function sdCaptureHomeSnap(force) {
                  try {
                    if (!force && location.pathname !== '/') return;
                    if (document.body.querySelector('[data-testid="skeleton-shortcut"]')) return;
                    var sc = sdHomeScroller();
                    var m = document.querySelector('main');
                    if (!sc || !m) return;
                    var r = m.getBoundingClientRect();
                    if (!r.width || !r.height) return;
                    sdHomeSnap = { node: sc.cloneNode(true), scrollTop: sc.scrollTop, x: r.x, y: r.y, w: r.width, h: r.height };
                    var sdSnapToSave = sdHomeSnap;
                    setTimeout(function () {
                      try {
                        localStorage.setItem('sdHomeSnapV1', JSON.stringify({ html: sdSnapToSave.node.outerHTML, top: sdSnapToSave.scrollTop, x: sdSnapToSave.x, y: sdSnapToSave.y, w: sdSnapToSave.w, h: sdSnapToSave.h, ts: Date.now() }));
                      } catch (e) {}
                    }, 400);
                  } catch (e) {}
                }
                function sdHideHomeSnap() {
                  try { if (sdSnapLayer && sdSnapLayer.parentNode) sdSnapLayer.parentNode.removeChild(sdSnapLayer); } catch (e) {}
                  sdSnapLayer = null;
                  sdSnapFor = null;
                  if (sdSnapTimer) { clearInterval(sdSnapTimer); sdSnapTimer = null; }
                  try { if (window.__sdNpvUpdate) window.__sdNpvUpdate(); } catch (e) {}
                }
                function sdShowHomeSnap(force) {
                  try {
                    sdParseSavedHomeSnap();
                    if (!sdHomeSnap && sdSavedHomeSnap) {
                      try {
                        var sdWrap = document.createElement('div');
                        sdWrap.innerHTML = sdSavedHomeSnap.html;
                        var sdNd = sdWrap.firstElementChild;
                        if (sdNd) sdHomeSnap = { node: sdNd, scrollTop: sdSavedHomeSnap.top || 0, x: sdSavedHomeSnap.x, y: sdSavedHomeSnap.y, w: sdSavedHomeSnap.w, h: sdSavedHomeSnap.h };
                      } catch (e) {}
                    }
                    if (!sdHomeSnap || sdSnapLayer) return;
                    if (!force && location.pathname === '/') return;
                    var clone = sdHomeSnap.node.cloneNode(true);
                    clone.style.width = '100%';
                    clone.style.height = '100%';
                    var layer = document.createElement('div');
                    layer.id = 'sd-home-snap';
                    layer.style.cssText = 'position:fixed;left:' + sdHomeSnap.x + 'px;top:' + sdHomeSnap.y + 'px;width:' + sdHomeSnap.w + 'px;height:' + sdHomeSnap.h + 'px;z-index:400;background:#000;overflow:hidden;pointer-events:none;';
                    layer.appendChild(clone);
                    (document.documentElement || document.body).appendChild(layer);
                    clone.scrollTop = sdHomeSnap.scrollTop || 0;
                    sdSnapLayer = layer;
                    sdSnapFor = '/';
                    var t0 = Date.now();
                    sdSnapTimer = setInterval(function () {
                      try {
                        var ready = location.pathname === '/' && document.body.querySelectorAll('main section[data-testid="component-shelf"]').length > 0 && !document.body.querySelector('[data-testid="skeleton-shortcut"]') && (document.body.textContent || '').indexOf('Слушаем дальше') >= 0;
                        if (ready || Date.now() - t0 > 6000) sdHideHomeSnap();
                      } catch (e) { sdHideHomeSnap(); }
                    }, 80);
                  } catch (e) {}
                }
                var sdLibSnap = null;
                var sdSavedLibSnap = null;
                var sdLibRaw = null;
                try { sdLibRaw = localStorage.getItem('sdLibSnapV1'); } catch (e) {}
                function sdParseSavedLibSnap() {
                  if (sdSavedLibSnap || !sdLibRaw) return;
                  try {
                    var sdObjLib = JSON.parse(sdLibRaw);
                    if (sdObjLib && sdObjLib.html && (Date.now() - (sdObjLib.ts || 0) < 12 * 3600 * 1000)) sdSavedLibSnap = sdObjLib;
                    else { localStorage.removeItem('sdLibSnapV1'); sdLibRaw = null; }
                  } catch (e) {}
                }
                try {
                  if (window.requestIdleCallback) requestIdleCallback(function () { sdParseSavedLibSnap(); }, { timeout: 2000 });
                  else setTimeout(sdParseSavedLibSnap, 1500);
                } catch (e) {}
                function sdCaptureLibSnap(force) {
                  try {
                    if (!force && location.pathname !== '/collection/tracks') return;
                    if (!document.body.querySelector('main [data-testid="playlist-page"]')) return;
                    if (document.body.querySelectorAll('main [data-testid="tracklist-row"]').length === 0) return;
                    var sc = sdHomeScroller();
                    var m = document.querySelector('main');
                    if (!sc || !m) return;
                    var r = m.getBoundingClientRect();
                    if (!r.width || !r.height) return;
                    sdLibSnap = { node: sc.cloneNode(true), scrollTop: sc.scrollTop, x: r.x, y: r.y, w: r.width, h: r.height };
                    var sdLibToSave = sdLibSnap;
                    setTimeout(function () {
                      try {
                        localStorage.setItem('sdLibSnapV1', JSON.stringify({ html: sdLibToSave.node.outerHTML, top: sdLibToSave.scrollTop, x: sdLibToSave.x, y: sdLibToSave.y, w: sdLibToSave.w, h: sdLibToSave.h, ts: Date.now() }));
                      } catch (e) {}
                    }, 400);
                  } catch (e) {}
                }
                function sdShowLibSnap(force) {
                  try {
                    sdParseSavedLibSnap();
                    if (!sdLibSnap && sdSavedLibSnap) {
                      try {
                        var sdWrapLib = document.createElement('div');
                        sdWrapLib.innerHTML = sdSavedLibSnap.html;
                        var sdNdLib = sdWrapLib.firstElementChild;
                        if (sdNdLib) sdLibSnap = { node: sdNdLib, scrollTop: sdSavedLibSnap.top || 0, x: sdSavedLibSnap.x, y: sdSavedLibSnap.y, w: sdSavedLibSnap.w, h: sdSavedLibSnap.h };
                      } catch (e) {}
                    }
                    if (!sdLibSnap || sdSnapLayer) return;
                    if (!force && location.pathname !== '/collection/tracks') return;
                    var clone = sdLibSnap.node.cloneNode(true);
                    clone.style.width = '100%';
                    clone.style.height = '100%';
                    var layer = document.createElement('div');
                    layer.id = 'sd-lib-snap';
                    layer.style.cssText = 'position:fixed;left:' + sdLibSnap.x + 'px;top:' + sdLibSnap.y + 'px;width:' + sdLibSnap.w + 'px;height:' + sdLibSnap.h + 'px;z-index:400;background:#000;overflow:hidden;pointer-events:none;';
                    layer.appendChild(clone);
                    (document.documentElement || document.body).appendChild(layer);
                    clone.scrollTop = sdLibSnap.scrollTop || 0;
                    sdSnapLayer = layer;
                    sdSnapFor = '/collection/tracks';
                    var t0 = Date.now();
                    sdSnapTimer = setInterval(function () {
                      try {
                        var ready = location.pathname === '/collection/tracks' && !!document.body.querySelector('main [data-testid="playlist-page"]') && document.body.querySelectorAll('main [data-testid="tracklist-row"]').length > 0;
                        if (ready || Date.now() - t0 > 6000) sdHideHomeSnap();
                      } catch (e) { sdHideHomeSnap(); }
                    }, 80);
                  } catch (e) {}
                }
                var sdPageSnaps = {};
                function sdIsCardPath(p) { return /^\/(album|playlist)\//.test(p || ''); }
                function sdCapturePageSnap(path) {
                  try {
                    if (!sdIsCardPath(path)) return;
                    if (!document.body.querySelector('main [data-testid="album-page"], main [data-testid="playlist-page"]')) return;
                    if (document.body.querySelectorAll('main [data-testid="tracklist-row"]').length === 0) return;
                    var sc = sdHomeScroller();
                    var m = document.querySelector('main');
                    if (!sc || !m) return;
                    var r = m.getBoundingClientRect();
                    if (!r.width || !r.height) return;
                    sdPageSnaps[path] = { node: sc.cloneNode(true), scrollTop: sc.scrollTop, x: r.x, y: r.y, w: r.width, h: r.height };
                    var keys = Object.keys(sdPageSnaps);
                    while (keys.length > 3) { delete sdPageSnaps[keys.shift()]; }
                    var sdPageToSave = sdPageSnaps[path];
                    setTimeout(function () {
                      try {
                        var sdPk = [];
                        for (var i3 = 0; i3 < localStorage.length; i3++) {
                          var k3 = localStorage.key(i3);
                          if (k3 && k3.indexOf('sdPageSnapV1:') === 0 && k3 !== 'sdPageSnapV1:' + path) sdPk.push(k3);
                        }
                        while (sdPk.length >= 4) { localStorage.removeItem(sdPk.shift()); }
                        localStorage.setItem('sdPageSnapV1:' + path, JSON.stringify({ html: sdPageToSave.node.outerHTML, top: sdPageToSave.scrollTop, x: sdPageToSave.x, y: sdPageToSave.y, w: sdPageToSave.w, h: sdPageToSave.h, ts: Date.now() }));
                      } catch (e) {}
                    }, 400);
                  } catch (e) {}
                }
                function sdShowPageSnap(path) {
                  try {
                    if (!sdPageSnaps[path]) {
                      try {
                        var sdRawPage = localStorage.getItem('sdPageSnapV1:' + path);
                        if (sdRawPage) {
                          var sdObjPage = JSON.parse(sdRawPage);
                          if (sdObjPage && sdObjPage.html && (Date.now() - (sdObjPage.ts || 0) < 12 * 3600 * 1000)) {
                            var sdWp = document.createElement('div');
                            sdWp.innerHTML = sdObjPage.html;
                            var sdNp = sdWp.firstElementChild;
                            if (sdNp) sdPageSnaps[path] = { node: sdNp, scrollTop: sdObjPage.top || 0, x: sdObjPage.x, y: sdObjPage.y, w: sdObjPage.w, h: sdObjPage.h };
                          } else localStorage.removeItem('sdPageSnapV1:' + path);
                        }
                      } catch (e) {}
                    }
                    var snap = sdPageSnaps[path];
                    if (!snap || sdSnapLayer) return;
                    var clone = snap.node.cloneNode(true);
                    clone.style.width = '100%';
                    clone.style.height = '100%';
                    var layer = document.createElement('div');
                    layer.id = 'sd-page-snap';
                    layer.style.cssText = 'position:fixed;left:' + snap.x + 'px;top:' + snap.y + 'px;width:' + snap.w + 'px;height:' + snap.h + 'px;z-index:400;background:#000;overflow:hidden;pointer-events:none;';
                    layer.appendChild(clone);
                    (document.documentElement || document.body).appendChild(layer);
                    clone.scrollTop = snap.scrollTop || 0;
                    sdSnapLayer = layer;
                    sdSnapFor = path;
                    var t0 = Date.now();
                    sdSnapTimer = setInterval(function () {
                      try {
                        var ready = location.pathname === path && !!(document.body.querySelector('main [data-testid="album-page"], main [data-testid="playlist-page"]')) && document.body.querySelectorAll('main [data-testid="tracklist-row"]').length > 0;
                        if (ready || Date.now() - t0 > 6000) sdHideHomeSnap();
                      } catch (e) { sdHideHomeSnap(); }
                    }, 80);
                  } catch (e) {}
                }
                window.__sdSnapDbg = function () { return { has: !!sdHomeSnap, lib: !!sdLibSnap, pages: Object.keys(sdPageSnaps), layer: !!sdSnapLayer, x: sdHomeSnap ? sdHomeSnap.x : null, hist: sdHistPath }; };
                // v1.78: снимок Главной также при уходе в карточку (pushState) и возврате «Назад» (popstate)
                var sdHistPath = location.pathname;
                function sdOnHistChange() {
                  try {
                    var np = location.pathname;
                    if (np === sdHistPath) return;
                    var prev = sdHistPath;
                    sdHistPath = np;
                    // v2.15: SPA-переход (pushState/replaceState/popstate) — сразу меняем
                    // html.sd-home/sd-search/sd-tracks и шапку, не ждём тика 1200 мс.
                    try { markActive(); } catch (e) {}
                    if (prev === '/' && np !== '/') sdCaptureHomeSnap(true);
                    if (np === '/' && prev !== '/') sdShowHomeSnap(true);
                    if (prev === '/collection/tracks' && np !== '/collection/tracks') sdCaptureLibSnap(true);
                    if (np === '/collection/tracks' && prev !== '/collection/tracks') sdShowLibSnap(true);
                    if (sdIsCardPath(prev)) sdCapturePageSnap(prev);
                    if (sdIsCardPath(np)) sdShowPageSnap(np);
                    if (sdSnapLayer && sdSnapFor !== np) sdHideHomeSnap();
                  } catch (e) {}
                }
                try {
                  var sdOrigPush = history.pushState;
                  history.pushState = function () { var r = sdOrigPush.apply(history, arguments); sdOnHistChange(); return r; };
                  var sdOrigReplace = history.replaceState;
                  history.replaceState = function () { var r = sdOrigReplace.apply(history, arguments); sdOnHistChange(); return r; };
                  window.addEventListener('popstate', sdOnHistChange);
                } catch (e) {}
                // The WebView keeps a desktop layout even on phones. Track the visible
                // height independently of Spotify's asynchronously mounted footer.
                function place() {
                  var vp = window.visualViewport;
                  var height = vp ? vp.height : window.innerHeight;
                  if (height > 0) document.documentElement.style.setProperty('--sd-view', height + 'px');
                  if (document.documentElement.classList.contains('sd-npv-open')) {
                    var width = vp ? vp.width : window.innerWidth;
                    if (width > 0) document.documentElement.style.setProperty('--sd-npv-w', width + 'px');
                    if (height > 0) document.documentElement.style.setProperty('--sd-npv-h', height + 'px');
                  }
                }
                place();
                window.addEventListener('resize', place);
                if (window.visualViewport) window.visualViewport.addEventListener('resize', place);
                nav.setAttribute('role', 'navigation');
                nav.setAttribute('aria-label', 'Основные разделы');
                // v2.15: сразу применяем маршрут (sd-home/sd-search/sd-tracks + шапка),
                // не дожидаясь первого тика setInterval(markActive, 1200).
                try { markActive(); } catch (e) {}
              }
              var sdLastPath = null;
              build();
              if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', build);
              setTimeout(build, 1500);
              setTimeout(build, 5000);
                function markActive() {
                  var navEl = document.getElementById('sd-bottom-nav');
                  if (!navEl) return;
                  var p = location.pathname;
                  // v2.06: запоминаем последнее место (страница + скролл) для возврата после reload/перезапуска
                  try {
                    if (Date.now() >= (window.__sdLocHoldUntil || 0) && document.querySelector('main') &&
                        !document.documentElement.classList.contains('sd-error') && !location.search) {
                      var sdMainEl = document.querySelector('main');
                      var sdScEl = sdMainEl && sdMainEl.parentElement ? sdMainEl.parentElement.parentElement : null;
                      var sdLocU = location.pathname;
                      var sdLocY = sdScEl ? Math.round(sdScEl.scrollTop || 0) : 0;
                      var sdLocKey = sdLocU + '|' + sdLocY;
                      if (window.__sdLocLast !== sdLocKey) {
                        window.__sdLocLast = sdLocKey;
                        localStorage.setItem('sdLastLocV1', JSON.stringify({ u: sdLocU, y: sdLocY, t: Date.now() }));
                      }
                    }
                  } catch (e) {}
                  if (p !== sdLastPath) {
                    sdLastPath = p;
                    document.documentElement.classList.remove('sd-hdr-hide');
                    if (window.__sdHdrScroll) { window.__sdHdrScroll.last = 0; window.__sdHdrScroll.hidden = false; }
                  }
                  var cur = p.indexOf('/search') === 0 ? 'search' : (p === '/' ? 'home' : 'library');
                  var btns = navEl.querySelectorAll('button[data-nav]');
                  for (var j = 0; j < btns.length; j++) {
                    var active = btns[j].getAttribute('data-nav') === cur;
                    btns[j].classList.toggle('active', active);
                    if (active) btns[j].setAttribute('aria-current', 'page');
                    else btns[j].removeAttribute('aria-current');
                  }
                  // --- v1.94: мобильные шапки (Главная / внутренние страницы) ---
                  var root = document.documentElement;
                  var isHome = p === '/';
                  var isSearch = p.indexOf('/search') === 0;
                  var isTracks = isSearch || p.indexOf('/collection') === 0 ||
                    p.indexOf('/playlist/') === 0 || p.indexOf('/album/') === 0 ||
                    p.indexOf('/artist/') === 0;
                  root.classList.toggle('sd-home', isHome);
                  root.classList.toggle('sd-search', isSearch);
                  root.classList.toggle('sd-tracks', isTracks);
                  var avLink2 = document.querySelector('[data-testid="user-widget-link"]');
                  var ini2 = ((avLink2 && (avLink2.textContent || '')) || 'K').trim().slice(0, 1) || 'K';
                  var hdr = document.getElementById('sd-home-header');
                  var phdr = document.getElementById('sd-page-header');
                  var wantHomeHdr = isHome;
                  var wantPageHdr = !isHome && !isSearch;
                  if (wantHomeHdr) {
                    if (phdr) phdr.remove();
                    if (!hdr) {
                      hdr = document.createElement('div');
                      hdr.id = 'sd-home-header';
                      hdr.innerHTML = '<div class="hi"></div><button type="button" class="sd-theme-button" aria-label="Цветовая палитра"></button><button class="more" aria-label="Меню">⋯</button><div class="av"></div>';
                      (document.documentElement || document.body).appendChild(hdr);
                    }
                    var hh2 = new Date().getHours();
                    var hi = (hh2 >= 5 && hh2 < 12) ? 'Доброе утро' : (hh2 >= 12 && hh2 < 17) ? 'Добрый день' : (hh2 >= 17 && hh2 < 23) ? 'Добрый вечер' : 'Доброй ночи';
                    var hiEl = hdr.querySelector('.hi');
                    if (hiEl && hiEl.textContent !== hi) hiEl.textContent = hi;
                    var avEl = hdr.querySelector('.av');
                    if (avEl && avEl.textContent !== ini2) avEl.textContent = ini2;
                  } else if (hdr) { hdr.remove(); }
                  if (wantPageHdr) {
                    if (!phdr) {
                      phdr = document.createElement('div');
                      phdr.id = 'sd-page-header';
                      phdr.innerHTML = '<button class="bk" aria-label="Назад">‹</button><div class="ttl"></div><button class="more" aria-label="Меню">⋯</button><div class="av"></div>';
                      (document.documentElement || document.body).appendChild(phdr);
                      var bk = phdr.querySelector('.bk');
                      if (bk) bk.addEventListener('click', function () { if (window.history.length > 1) window.history.back(); else location.href = '/'; });
                    }
                    var ttl = phdr.querySelector('.ttl');
                    var h1s = document.querySelector('main h1');
                    var ttlText = h1s ? (h1s.textContent || '').trim() : '';
                    if (!ttlText) ttlText = 'Spotify';
                    if (ttl && ttl.textContent !== ttlText) ttl.textContent = ttlText;
                    var avEl2 = phdr.querySelector('.av');
                    if (avEl2 && avEl2.textContent !== ini2) avEl2.textContent = ini2;
                  } else if (phdr) { phdr.remove(); }
                  // v2.15: маршрутные классы и шапка применяются сразу, даже если
                  // вкладка ещё скрыта; тяжёлые кнопки/back-float — только видимой.
                  if (document.visibilityState === 'hidden') return;
                  // ⋯ в шапках → нативное меню (Обновить / Фон)
                  var mores = document.querySelectorAll('#sd-home-header .more, #sd-page-header .more');
                  for (var mi = 0; mi < mores.length; mi++) {
                    if (mores[mi].getAttribute('data-sd-bound') !== '1') {
                      mores[mi].setAttribute('data-sd-bound', '1');
                      mores[mi].addEventListener('click', function () {
                        try { window.SpotifyDesktop.postMessage(JSON.stringify({ t: 'menu' })); } catch (e) {}
                      });
                    }
                  }
                  // v1.96: плавающая кнопка «Назад» — если нет видимой page-шапки
                  // (Главная, Поиск, полноэкранный Now Playing).
                  var sdBackFloat = document.getElementById('sd-back-float');
                  var sdPageHdrExists = !!document.getElementById('sd-page-header');
                  var sdNpvNow = document.documentElement.classList.contains('sd-npv-open');
                  if ((!sdPageHdrExists && !isSearch) || sdNpvNow) {
                    if (!sdBackFloat) {
                      sdBackFloat = document.createElement('button');
                      sdBackFloat.id = 'sd-back-float';
                      sdBackFloat.setAttribute('aria-label', 'Назад');
                      sdBackFloat.textContent = '‹';
                      (document.documentElement || document.body).appendChild(sdBackFloat);
                      sdBackFloat.addEventListener('click', function () {
                        if (document.getElementById('sd-lyrics-screen')) { if (window.__sdLfsClose) window.__sdLfsClose(); return; }
                        if (document.documentElement.classList.contains('sd-npv-open')) {
                          var vb = document.querySelectorAll('button[aria-label]');
                          for (var vi = 0; vi < vb.length; vi++) {
                            // v2.14: кнопка Spotify «Скрыть экран» может иметь offsetParent=null/0×0
                            // (рекламный экран) — клик по ней всё равно работает и сворачивает ad/Now Playing.
                            if (/Скрыть экран/i.test(vb[vi].getAttribute('aria-label') || '')) { vb[vi].click(); return; }
                          }
                        }
                        if (window.history.length > 1) window.history.back();
                        else if (location.pathname !== '/') location.href = '/';
                      });
                    }
                    sdBackFloat.style.setProperty('display', 'flex', 'important');
                    document.documentElement.classList.add('sd-has-float');
                  } else {
                    if (sdBackFloat) sdBackFloat.style.setProperty('display', 'none', 'important');
                    document.documentElement.classList.remove('sd-has-float');
                  }
                }
                setInterval(markActive, 1200);
                // v2.15: не ждём первого тика 1200 мс на старте/перезагрузке.
                try { markActive(); } catch (e) {}
                // v2.06: после reload/перезапуска на "/" вернуть на сохранённую страницу; скролл восстановить
                try {
                  var sdRlRaw = localStorage.getItem('sdLastLocV1');
                  var firstVisit = !sessionStorage.getItem('sdVisitedV3');
                  sessionStorage.setItem('sdVisitedV3', '1');
                  if (sdRlRaw) {
                    var sdRl = JSON.parse(sdRlRaw);
                    if (sdRl && sdRl.u && (Date.now() - (sdRl.t || 0) < 24 * 3600 * 1000)) {
                      var sdRlCur = location.pathname + location.search;
                      // Only restore an internal route once on a clean launch.
                      // Never replace a deep link, login callback or error fallback.
                      var restore = firstVisit && sdRlCur === '/' &&
                        /^\/(?:collection(?:\/tracks)?|search|(?:playlist|album|artist)\/[a-zA-Z0-9]+)$/.test(sdRl.u);
                      if (restore || sdRlCur === sdRl.u && sdRl.y > 0) {
                        window.__sdLocHoldUntil = Date.now() + 15000;
                        var sdRlTries = 0;
                        var sdRlTimer = setInterval(function () {
                          sdRlTries++;
                          if (restore && location.pathname === '/' && document.querySelector('main') &&
                              !document.documentElement.classList.contains('sd-error')) {
                            restore = false;
                            try {
                              history.replaceState(history.state, '', sdRl.u);
                              window.dispatchEvent(new PopStateEvent('popstate'));
                            } catch (_) {}
                            return;
                          }
                          if ((!restore && location.pathname + location.search !== sdRl.u) ||
                              (restore && location.pathname !== '/') || sdRlTries > 30) {
                            clearInterval(sdRlTimer);
                            window.__sdLocHoldUntil = 0;
                            return;
                          }
                          if (restore) return;
                          try {
                            var sdRm = document.querySelector('main');
                            var sdRs = sdRm && sdRm.parentElement ? sdRm.parentElement.parentElement : null;
                            if (sdRs && sdRs.scrollHeight > sdRs.clientHeight + sdRl.y) sdRs.scrollTop = sdRl.y;
                            if (sdRs && Math.abs(sdRs.scrollTop - sdRl.y) < 20) {
                              clearInterval(sdRlTimer);
                              window.__sdLocHoldUntil = 0;
                            }
                          } catch (e) {}

                        }, 500);
                      }
                    }
                  }
                } catch (e) {}
                // v1.94: шапка прячется при скролле вниз и возвращается при скролле вверх
                if (!window.__sdHdrScrollBound) {
                  window.__sdHdrScrollBound = true;
                  window.__sdHdrScroll = { last: 0, hidden: false };
                  document.addEventListener('scroll', function (e) {
                    var t = e.target;
                    var y = 0;
                    if (t === document || t === document.documentElement || t === document.body) y = window.scrollY || document.documentElement.scrollTop || 0;
                    else if (t && t.scrollTop !== undefined) y = t.scrollTop;
                    else return;
                    var hs = window.__sdHdrScroll;
                    var hhide = hs.hidden;
                    if (y <= 8) hhide = false;
                    else if (y > hs.last + 14) hhide = true;
                    else if (y < hs.last - 14) hhide = false;
                    hs.last = y;
                    if (hhide !== hs.hidden) {
                      hs.hidden = hhide;
                      document.documentElement.classList.toggle('sd-hdr-hide', hhide);
                    }
                  }, true);
                }
            })();
          } catch (e) {}
          try {
            // Полноэкранный Now Playing (v1.40): штатный экран Spotify (data-npv-root) открывается
            // в правом aside. Когда его обёртка получает aria-hidden="false" — ставим html.sd-npv-open,
            // CSS показывает узел fixed на весь visualViewport. DOM НЕ переносим (React-события целы).
            (function () {
              var wasOpen = false;
              var npvTick = 0;
              // v1.98: Figma-панель внутри карточки Now Playing — прогресс, таймкоды, контролы.
              function sdFigTime(ms) { var s = Math.max(0, Math.round(ms / 1000)); return Math.floor(s / 60) + ':' + ('0' + (s % 60)).slice(-2); }
              function sdFigSvg(d) { return '<svg viewBox="0 0 24 24" width="24" height="24" fill="currentColor" aria-hidden="true"><path d="' + d + '"/></svg>'; }
              var SD_FIG_PATHS = {
                shuffle: 'M10.59 9.17 5.41 4 4 5.41l5.17 5.17 1.42-1.41zM14.5 4l2.04 2.04L4 18.59 5.41 20 17.96 7.46 20 9.5V4h-5.5zm.33 9.41-1.41 1.41 3.13 3.13L14.5 20H20v-5.5l-2.04 2.04-3.13-3.13z',
                prev: 'M6 6h2v12H6zm3.5 6 8.5 6V6z',
                next: 'm6 18 8.5-6L6 6v12zM16 6v12h2V6h-2z',
                play: 'M8 5v14l11-7z',
                pause: 'M6 19h4V5H6v14zm8-14v14h4V5h-4z',
                repeat: 'M7 7h10v3l4-4-4-4v3H5v6h2V7zm10 10H7v-3l-4 4 4 4v-3h12v-6h-2v4z',
                devices: 'M1 18v3h3c0-1.66-1.34-3-3-3zm0-4v2c2.76 0 5 2.24 5 5h2c0-3.87-3.13-7-7-7zm0-4v2c4.97 0 9 4.03 9 9h2c0-6.08-4.93-11-11-11zm20-7H3c-1.1 0-2 .9-2 2v3h2V5h18v14h-7v2h7c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2z',
                share: 'M18 16.08c-.76 0-1.44.3-1.96.77L8.91 12.7c.05-.23.09-.46.09-.7s-.04-.47-.09-.7l7.05-4.11c.54.5 1.25.81 2.04.81 1.66 0 3-1.34 3-3s-1.34-3-3-3-3 1.34-3 3c0 .24.04.47.09.7L8.04 9.81C7.5 9.31 6.79 9 6 9c-1.66 0-3 1.34-3 3s1.34 3 3 3c.79 0 1.5-.31 2.04-.81l7.12 4.16c-.05.21-.08.43-.08.65 0 1.61 1.31 2.92 2.92 2.92s2.92-1.31 2.92-2.92-1.31-2.92-2.92-2.92z',
                chevronDown: 'M7.41 8.59 12 13.17l4.59-4.58L18 10l-6 6-6-6 1.41-1.41z'
              };
              function sdFigCmd(cmd) {
                var b = null;
                if (cmd === 'toggle') b = document.querySelector('[data-testid="control-button-playpause"]');
                else if (cmd === 'next') b = document.querySelector('[data-testid="control-button-skip-forward"]');
                else if (cmd === 'prev') b = document.querySelector('[data-testid="control-button-skip-back"]');
                else if (cmd === 'repeat') b = document.querySelector('[data-testid="control-button-repeat"]');
                else if (cmd === 'shuffle') b = document.querySelector('[data-testid="control-button-shuffle"]') || document.querySelector('button[aria-label*="случайн"]') || document.querySelector('button[aria-label*="Shuffle"]');
                else if (cmd === 'devices') b = document.querySelector('button[aria-label="Подключиться к устройству"]') || document.querySelector('[data-testid="control-button-queue"]');
                else if (cmd === 'share') b = document.querySelector('button[aria-label="Скопировать ссылку на трек"]') || document.querySelector('button[aria-label*="Скопировать"]');
                if (b) b.click();
                if (cmd === 'shuffle') window.__sdShuffleOn = !window.__sdShuffleOn;
              }
              function sdFigSeek(frac) {
                var inp = document.querySelector('[data-testid="playback-progressbar"] input');
                if (!inp) return;
                var k = null;
                for (var kk in inp) { if (kk.indexOf('__reactProps') === 0) k = kk; }
                if (!k) return;
                var pr = inp[k];
                var max = parseFloat(inp.max) || 0;
                if (!max) return;
                var val = max * Math.max(0, Math.min(1, frac));
                try {
                  var setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set;
                  setter.call(inp, String(val));
                  pr.onChange({ target: inp, currentTarget: inp, persist: function () {}, preventDefault: function () {}, stopPropagation: function () {}, nativeEvent: { target: inp }, isTrusted: false });
                } catch (e) {}
              }
              var sdFigLikeBusy = false;
              function sdFigLike(hb) {
                if (sdFigLikeBusy) return;
                sdFigLikeBusy = true;
                var mb = document.querySelector('[data-sd-npvmore] button[data-testid="more-button"]');
                if (!mb) { sdFigLikeBusy = false; return; }
                mb.click();
                var tries = 0;
                var lkTimer = setInterval(function () {
                  tries++;
                  var items = document.querySelectorAll('[role="menuitem"]');
                  var target = null;
                  for (var li = 0; li < items.length; li++) {
                    var ltx = (items[li].textContent || '').trim();
                    if (ltx.indexOf('Любимые треки') >= 0 && /^(Добавить|Удалить)/.test(ltx)) { target = items[li]; break; }
                  }
                  if (target) {
                    clearInterval(lkTimer);
                    var wasRemove = /^Удалить/.test((target.textContent || '').trim());
                    target.click();
                    sdFigLikeBusy = false;
                    window.__sdLiked = !wasRemove;
                    if (hb) {
                      hb.classList.toggle('sd-liked', !wasRemove);
                      hb.textContent = wasRemove ? '♡' : '♥';
                      hb.setAttribute('aria-label', wasRemove ? 'Добавить в любимые треки' : 'Удалить из любимых треков');
                    }
                  } else if (tries > 20) {
                    clearInterval(lkTimer);
                    sdFigLikeBusy = false;
                  }
                }, 100);
              }
              function sdFigBuild(panel) {
                if (!panel || panel.getAttribute('data-sd-built') === '1') return;
                panel.setAttribute('data-sd-built', '1');
                panel.innerHTML = '<div class="sd-fig-progress"><div class="sd-fig-track"><div class="sd-fig-fill"></div></div><div class="sd-fig-times"><span class="sd-fig-cur">0:00</span><span class="sd-fig-dur">0:00</span></div></div>' +
                  '<div class="sd-fig-controls">' +
                  '<button class="sd-fig-btn" data-fig="shuffle" aria-label="Перемешать">' + sdFigSvg(SD_FIG_PATHS.shuffle) + '</button>' +
                  '<button class="sd-fig-btn" data-fig="prev" aria-label="Предыдущий">' + sdFigSvg(SD_FIG_PATHS.prev) + '</button>' +
                  '<button class="sd-fig-play" data-fig="toggle" aria-label="Пауза">' + sdFigSvg(SD_FIG_PATHS.pause) + '</button>' +
                  '<button class="sd-fig-btn" data-fig="next" aria-label="Следующий">' + sdFigSvg(SD_FIG_PATHS.next) + '</button>' +
                  '<button class="sd-fig-btn" data-fig="repeat" aria-label="Повтор">' + sdFigSvg(SD_FIG_PATHS.repeat) + '</button>' +
                  '</div>' +
                  '<div class="sd-fig-bottom">' +
                  '<button class="sd-fig-mini" data-fig="devices" aria-label="Устройства">' + sdFigSvg(SD_FIG_PATHS.devices) + '</button>' +
                  '<button class="sd-fig-mini sd-fig-lyrics-btn" data-fig="lyrics" aria-label="Текст песни">' + sdFigSvg(SD_FIG_PATHS.chevronDown) + '<span>Текст песни</span></button>' +
                  '<button class="sd-fig-mini" data-fig="share" aria-label="Поделиться">' + sdFigSvg(SD_FIG_PATHS.share) + '</button>' +
                  '</div>';
                panel.addEventListener('click', function (e) {
                  var btn = e.target && e.target.closest ? e.target.closest('[data-fig]') : null;
                  if (btn) {
                    var figCmd = btn.getAttribute('data-fig');
                    if (figCmd === 'lyrics') {
                      // v2.15: «Текст песни» показывает небольшой блок под контролами
                      // (предпросмотр). Кнопка «Развернуть» внутри него → полноэкранный режим.
                      var lyOnNow = document.documentElement.classList.toggle('sd-fig-lyrics-on');
                      btn.setAttribute('aria-pressed', String(lyOnNow));
                      if (lyOnNow) {
                        if (sdLfsOverlay) sdLfsClose();
                        setTimeout(function () {
                          var lyb = document.querySelector('.sd-fig-lyrics-block');
                          if (!lyb) return;
                          try { lyb.scrollIntoView({ block: 'start' }); } catch (e) {}
                        }, 200);
                      }
                      return;
                    }
                    sdFigCmd(figCmd);
                    // v2.05: сразу перерисовать индикацию после команды (нативная aria меняется ~45мс)
                    setTimeout(function () { sdFigPaint(panel); }, 60);
                    setTimeout(function () { sdFigPaint(panel); }, 250);
                    setTimeout(function () { sdFigPaint(panel); }, 700);
                  }
                });
                var tr = panel.querySelector('.sd-fig-track');
                if (tr) {
                  tr.addEventListener('pointerdown', function (e) {
                    var r = tr.getBoundingClientRect();
                    if (r.width > 0) sdFigSeek((e.clientX - r.left) / r.width);
                });
              }
              }
              // v2.03: подтянуть состояние лайка при открытии карточки (трек уже в «Любимых треках»)
              function sdFigSyncLike() {
                if (sdFigLikeBusy || window.__sdLiked !== undefined) return;
                var mb = document.querySelector('[data-sd-npvmore] button[data-testid="more-button"]');
                if (!mb) return;
                sdFigLikeBusy = true;
                mb.click();
                var stry = 0;
                var stm = setInterval(function () {
                  stry++;
                  var items = document.querySelectorAll('[role="menuitem"]');
                  var found = null;
                  for (var si = 0; si < items.length; si++) {
                    var stx = (items[si].textContent || '').trim();
                    if (stx.indexOf('Любимые треки') >= 0 && /^(Добавить|Удалить)/.test(stx)) { found = stx; break; }
                  }
                  if (found) {
                    clearInterval(stm);
                    window.__sdLiked = /^Удалить/.test(found);
                    var shb = document.querySelector('.sd-fig-heart');
                    if (shb) {
                      shb.classList.toggle('sd-liked', window.__sdLiked);
                      shb.textContent = window.__sdLiked ? '♥' : '♡';
                      shb.setAttribute('aria-label', window.__sdLiked ? 'Удалить из любимых треков' : 'Добавить в любимые треки');
                    }
                    try { mb.click(); } catch (e) {}
                    sdFigLikeBusy = false;
                  } else if (stry > 20) {
                    clearInterval(stm);
                    try { mb.click(); } catch (e) {}
                    sdFigLikeBusy = false;
                  }
                }, 100);
              }
              function sdFigPaint(panel) {
                if (!panel) return;
                var st = window.__sdLastState || {};
                var dur = st.durationMs || 0, pos = st.positionMs || 0;
                var cur = panel.querySelector('.sd-fig-cur'); if (cur) cur.textContent = sdFigTime(pos);
                var dd = panel.querySelector('.sd-fig-dur'); if (dd) dd.textContent = sdFigTime(dur);
                var fill = panel.querySelector('.sd-fig-fill'); if (fill) fill.style.width = (dur > 0 ? Math.max(0, Math.min(100, pos / dur * 100)) : 0) + '%';
                var pb = panel.querySelector('.sd-fig-play');
                if (pb) {
                  var want = st.playing ? SD_FIG_PATHS.pause : SD_FIG_PATHS.play;
                  if (pb.getAttribute('data-icon') !== want) { pb.setAttribute('data-icon', want); pb.innerHTML = sdFigSvg(want); pb.setAttribute('aria-label', st.playing ? 'Пауза' : 'Воспроизвести'); }
                }
                // v2.03: подсветка активных shuffle / repeat (repeat читаем из нативной кнопки)
                var shB = panel.querySelector('.sd-fig-btn[data-fig="shuffle"]');
                if (shB) {
                  var shOn = !!window.__sdShuffleOn;
                  if (shB.classList.contains('sd-on') !== shOn) {
                    shB.classList.toggle('sd-on', shOn);
                    shB.setAttribute('aria-pressed', shOn ? 'true' : 'false');
                  }
                }
                var rpB = panel.querySelector('.sd-fig-btn[data-fig="repeat"]');
                var rpN = document.querySelector('[data-testid="control-button-repeat"]');
                if (rpB && rpN) {
                  // v2.06: реальные состояния по aria-checked (проверено по цвету/SVG):
                  // false = выключено, true = повтор всех, mixed = повтор одного трека.
                  var rc = rpN.getAttribute('aria-checked');
                  var rOne = rc === 'mixed';
                  var rOn = rOne || rc === 'true';
                  rpB.classList.toggle('sd-on', rOn);
                  rpB.classList.toggle('sd-one', rOne);
                  rpB.setAttribute('aria-pressed', rOn ? 'true' : 'false');
                }
              }
              // Keep Spotify's own buttons, links and seek input in their React tree.
              // Only flatten wrappers between these controls and the footer.
              var miniNodes = [];
              function layoutMini(bar) {
                var song = bar.querySelector('[data-testid="now-playing-widget"], .now-playing-widget-v2, [data-testid="context-item-info"]');
                var art = bar.querySelector('[data-testid="cover-art-image"]');
                var title = bar.querySelector('[data-testid="context-item-link"], [data-testid="context-item-info-title"], [data-testid="nowplaying-track-link"]');
                if (!title) title = bar.querySelector('a[href*="/track/"], a[href*="/episode/"]');
                if (!art) art = bar.querySelector('img');
                if (!song) song = (title || art || {}).parentElement;
                while (song && song !== bar && ((art && !song.contains(art)) || (title && !song.contains(title)))) {
                  song = song.parentElement;
                }
                var parts = [
                  song && song !== bar && !song.querySelector('[data-testid="control-button-playpause"]') ? song : null,
                  bar.querySelector('[data-testid="control-button-skip-back"], button[aria-label="Назад"], button[aria-label="Previous"]'),
                  bar.querySelector('[data-testid="control-button-playpause"], button[aria-label="Пауза"], button[aria-label="Слушать"], button[aria-label="Play"], button[aria-label="Pause"]'),
                  bar.querySelector('[data-testid="control-button-skip-forward"], button[aria-label="Далее"], button[aria-label="Next"]'),
                  bar.querySelector('[data-testid="playback-progressbar"], .playback-bar input[type="range"]')
                ];
                if (parts.every(function (node, i) { return node === miniNodes[i]; })) return;
                bar.classList.remove('sd-mini');
                bar.querySelectorAll('[data-sd-part]').forEach(function (el) { el.removeAttribute('data-sd-part'); });
                miniNodes = parts;
                if (!parts[0] || !parts[2] || parts[0].contains(parts[2])) return;
                var names = ['song', 'prev', 'play', 'next', 'seek'];
                parts.forEach(function (el, i) {
                  if (!el) return;
                  el.setAttribute('data-sd-part', names[i]);
                  for (var p = el.parentElement; p && p !== bar; p = p.parentElement) {
                    p.setAttribute('data-sd-part', 'wrap');
                  }
                });
                bar.classList.add('sd-mini');
              }
              function npvUpdate() {
                if (document.visibilityState === 'hidden') return;
                npvTick = (npvTick + 1) % 4;
                var panelAside = document.querySelector('aside:not([data-testid="now-playing-bar"])');
                var anc = panelAside ? panelAside.closest('[aria-hidden]') : null;
                var open = !!(panelAside && anc && anc.getAttribute('aria-hidden') === 'false');
                var html = document.documentElement;
                // Прячем зелёную строку «Играет здесь: <устройство>» внутри now-playing bar —
                // она обрезается и дублирует инфу.
                var barEl = document.querySelector('[data-testid="now-playing-bar"]');
                if (barEl) {
                  layoutMini(barEl);
                  for (var i = 0; i < barEl.children.length; i++) {
                    var ch = barEl.children[i];
                    if (!ch.querySelector('button') && ch.style.display !== 'none' && (ch.textContent || '').indexOf('Играет здесь') >= 0) {
                      ch.style.setProperty('display', 'none', 'important');
                    }
                  }
                }
                // «Показать все» рядом с h2 съедает место — заголовки обрезаются. В мобильном
                // референсе этих ссылок нет; скрываем их, чтобы заголовки влезали целиком.
                if (npvTick === 0) {
                  var seeAll = document.querySelectorAll('main button, main a');
                  for (var k = 0; k < seeAll.length; k++) {
                    if ((seeAll[k].textContent || '').trim() === 'Показать все' && !seeAll[k].classList.contains('sd-seeall')) {
                      seeAll[k].classList.add('sd-seeall');
                    }
                  }
                }
                if (open) {
                  if (!wasOpen) {
                    var z = parseFloat(getComputedStyle(html).zoom) || 1;
                    var r = anc.getBoundingClientRect();
                    var vw = window.visualViewport ? window.visualViewport.width : window.innerWidth;
                    var vh = window.visualViewport ? window.visualViewport.height : window.innerHeight;
                    html.style.setProperty('--sd-npv-l', (-r.left / z) + 'px');
                    html.style.setProperty('--sd-npv-t', (-r.top / z) + 'px');
                    html.style.setProperty('--sd-npv-w', (vw / z) + 'px');
                    html.style.setProperty('--sd-npv-h', (vh / z) + 'px');
                    html.classList.add('sd-npv-open');
                    var pa = panelAside.parentElement;
                    while (pa && pa !== document.body && pa !== document.documentElement) {
                      pa.classList.add('sd-panel-anc');
                      pa = pa.parentElement;
                    }
                  }
                  // v1.97: Figma-style Now Playing — крупная обложка по центру с тенью,
                  // только название/артист (lyrics/кредиты/очередь скрыты), фон — градиент из арта.
                  try {
                    var sdNr = document.querySelector('[data-npv-root="true"]');
                    var sdContent = sdNr && sdNr.children[1] && sdNr.children[1].children[0] ? sdNr.children[1].children[0].children[0] : null;
                    if (sdContent && sdContent.children.length >= 2) {
                      var sdCover = sdContent.children[0];
                      var sdInfo = sdContent.children[1];
                      sdCover.classList.add('sd-fig-cover');
                      sdInfo.classList.add('sd-fig-info');
                      for (var sdi = 0; sdi < sdInfo.children.length; sdi++) {
                      if (sdInfo.children[sdi].id === 'sd-fig-panel') continue;
                        if (sdi !== 1) sdInfo.children[sdi].classList.add('sd-fig-extra');
                        else sdInfo.children[sdi].classList.add('sd-fig-title');
                      }
                      // v2.01: сердечко — настоящая кнопка лайка (через контекстное меню Spotify)
                      var sdTitleEl = sdInfo.children[1];
                      var sdLikeTitle = (document.querySelector('[data-testid="context-item-link"]') || {}).textContent || '';
                      if (sdLikeTitle !== window.__sdLikedTitle) {
                        window.__sdLikedTitle = sdLikeTitle;
                        window.__sdLiked = undefined;
                      }
                      if (window.__sdLiked === undefined && !sdFigLikeBusy) sdFigSyncLike();
                      if (sdTitleEl && !sdTitleEl.querySelector('.sd-fig-heart')) {
                        var sdLikeBtn = document.createElement('button');
                        sdLikeBtn.className = 'sd-fig-heart';
                        sdLikeBtn.setAttribute('aria-label', 'Добавить в любимые треки');
                        sdLikeBtn.textContent = '♡';
                        if (window.__sdLiked === true) {
                          sdLikeBtn.classList.add('sd-liked');
                          sdLikeBtn.textContent = '♥';
                          sdLikeBtn.setAttribute('aria-label', 'Удалить из любимых треков');
                        }
                        sdLikeBtn.addEventListener('click', function (ev) { ev.stopPropagation(); sdFigLike(sdLikeBtn); });
                        sdTitleEl.appendChild(sdLikeBtn);
                      }
                      // v1.98: Figma-панель — прогресс, таймкоды, shuffle/prev/play/next/repeat
                      var sdFigPanelEl = sdInfo.querySelector('#sd-fig-panel');
                      if (!sdFigPanelEl) {
                        sdFigPanelEl = document.createElement('div');
                        sdFigPanelEl.id = 'sd-fig-panel';
                        sdFigPanelEl.className = 'sd-fig-panel';
                        sdInfo.appendChild(sdFigPanelEl);
                      }
                      sdFigBuild(sdFigPanelEl);
                      sdFigPaint(sdFigPanelEl);
                      // v1.98: заголовок шапки по Figma + lyrics-блок для кнопки «Текст песни»
                      if (sdNr.children[0] && sdNr.children[0].children.length >= 2) {
                        sdNr.children[0].children[1].setAttribute('data-sd-npvtitle', '1');
                      }
                      if (sdNr.children[0] && sdNr.children[0].children.length >= 3) {
                        sdNr.children[0].children[2].setAttribute('data-sd-npvmore', '1');
                      }
                      var sdLy = sdInfo.querySelector('[data-testid="lyrics-npv-section"]');
                      if (sdLy) {
                        var sdLyB = sdLy;
                        while (sdLyB.parentElement && sdLyB.parentElement !== sdInfo) sdLyB = sdLyB.parentElement;
                        sdLyB.classList.add('sd-fig-lyrics-block');
                        var sdLySec = sdLyB.querySelector('section');
                        if (sdLySec) sdLySec.classList.add('sd-fig-credits');
                        // прячем и блоки «Об исполнителе»/«Сведения» в любой обёртке (не только section)
                        var sdLyHeads = sdLyB.querySelectorAll('h1, h2, h3, h4');
                        for (var lhi = 0; lhi < sdLyHeads.length; lhi++) {
                          var lhTxt = (sdLyHeads[lhi].textContent || '').trim();
                          if (/^(Сведения|Об исполнителе)/.test(lhTxt)) {
                            var lhEl = sdLyHeads[lhi].closest ? sdLyHeads[lhi].closest('section') : null;
                            if (!lhEl || !sdLyB.contains(lhEl)) {
                              lhEl = sdLyHeads[lhi];
                              while (lhEl.parentElement && lhEl.parentElement !== sdLyB) lhEl = lhEl.parentElement;
                            }
                            if (lhEl) lhEl.classList.add('sd-fig-credits');
                          }
                        }
                      }
                      var sdBackFloatEl = document.getElementById('sd-back-float');
                      if (sdBackFloatEl && sdBackFloatEl.textContent !== '⌄') sdBackFloatEl.textContent = '⌄';
                      var sdArt = '';
                      var sdImgEl = sdCover.querySelector('img[data-testid="cover-art-image"]');
                      if (sdImgEl) sdArt = sdImgEl.currentSrc || sdImgEl.src || '';
                      if (!sdArt) {
                        var sdAll = sdCover.querySelectorAll('*');
                        for (var sdk = 0; sdk < sdAll.length && !sdArt; sdk++) {
                          var sdBi = getComputedStyle(sdAll[sdk]).backgroundImage || '';
                          var sdMm = sdBi.match(/url\\(["']?([^"')]+)["']?\\)/);
                          if (sdMm) sdArt = sdMm[1];
                        }
                      }
                      if (!sdArt) {
                        var sdMiniImg = document.querySelector('[data-testid="now-playing-bar"] [data-testid="cover-art-image"]');
                        if (sdMiniImg) sdArt = sdMiniImg.currentSrc || sdMiniImg.src || '';
                      }
                      if (sdArt) {
                        sdCover.style.setProperty('--sd-fig-art', 'url("' + sdArt + '")');
                        if (sdArt !== window.__sdFigArt) {
                          window.__sdFigArt = sdArt;
                          fetch(sdArt).then(function (r) { return r.blob(); }).then(function (blob) { return createImageBitmap(blob); }).then(function (bmp) {
                            try {
                              var cv = document.createElement('canvas'); cv.width = 6; cv.height = 6;
                              var cx = cv.getContext('2d'); cx.drawImage(bmp, 0, 0, 6, 6);
                              var dd = cx.getImageData(0, 0, 6, 6).data;
                              var sr = 0, sg = 0, sb = 0, sn = 0;
                              for (var di = 0; di < dd.length; di += 4) { sr += dd[di]; sg += dd[di + 1]; sb += dd[di + 2]; sn++; }
                              sr = Math.round(sr / sn); sg = Math.round(sg / sn); sb = Math.round(sb / sn);
                              var st = document.documentElement.style;
                              st.setProperty('--sd-fig-bg1', 'rgb(' + sr + ',' + sg + ',' + sb + ')');
                              st.setProperty('--sd-fig-bg2', 'rgb(' + Math.round(sr * 0.32) + ',' + Math.round(sg * 0.32) + ',' + Math.round(sb * 0.32) + ')');
                            } catch (e) {}
                          }).catch(function () {});
                        }
                      }
                    }
                  } catch (e) {}
                } else if (wasOpen) {
                  html.classList.remove('sd-npv-open');
                  html.classList.remove('sd-fig-lyrics-on');
                  if (typeof sdLfsClose === 'function') sdLfsClose();
                  var lyricsButton = document.querySelector('.sd-fig-lyrics-btn');
                  if (lyricsButton) lyricsButton.setAttribute('aria-pressed', 'false');
                  var sdBf = document.getElementById('sd-back-float');
                  if (sdBf) sdBf.textContent = '‹';
                  var pans = document.querySelectorAll('.sd-panel-anc');
                  for (var pi = 0; pi < pans.length; pi++) pans[pi].classList.remove('sd-panel-anc');
                }
                wasOpen = open;
              }
              // v2.15: полноэкранный текст песни. Отдельный слой вне зоомнутого npv:
              // крупный заголовок, ✕ и строки [data-testid="lyrics-line"] со скроллом.
              var sdLfsOverlay = null;
              function sdLfsClose() {
                if (sdLfsOverlay && sdLfsOverlay.parentNode) sdLfsOverlay.parentNode.removeChild(sdLfsOverlay);
                sdLfsOverlay = null;
                document.documentElement.classList.remove('sd-lyrics-screen-open');
              }
              function sdLfsOpen() {
                if (sdLfsOverlay) return true;
                var lines = [];
                var els = document.querySelectorAll('[data-testid="lyrics-line"]');
                for (var i = 0; i < els.length; i++) {
                  var t = (els[i].textContent || '').trim();
                  if (!t) continue;
                  if (lines.length && lines[lines.length - 1] === t) continue;
                  lines.push(t);
                }
                if (!lines.length) return false;
                var ov = document.createElement('div');
                ov.id = 'sd-lyrics-screen';
                var head = document.createElement('div'); head.className = 'sd-lfs-head';
                var title = document.createElement('div'); title.className = 'sd-lfs-title'; title.textContent = 'Текст песни';
                var close = document.createElement('button'); close.type = 'button'; close.className = 'sd-lfs-close';
                close.setAttribute('aria-label', 'Закрыть текст песни'); close.textContent = '✕';
                close.addEventListener('click', function (ev) { ev.stopPropagation(); sdLfsClose(); });
                head.appendChild(title); head.appendChild(close);
                var body = document.createElement('div'); body.className = 'sd-lfs-body';
                for (var li = 0; li < lines.length; li++) {
                  var p = document.createElement('p'); p.className = 'sd-lfs-line'; p.textContent = lines[li]; body.appendChild(p);
                }
                ov.appendChild(head); ov.appendChild(body);
                (document.documentElement || document.body).appendChild(ov);
                sdLfsOverlay = ov;
                document.documentElement.classList.add('sd-lyrics-screen-open');
                return true;
              }
              window.__sdLfsClose = sdLfsClose;
              window.__sdLfsOpen = sdLfsOpen;
              window.__sdLfsIsOpen = function () { return !!sdLfsOverlay; };
              // Кнопка «Развернуть» в небольшом блоке текста открывает полноэкранный overlay.
              // Сначала даём Spotify раскрыть полный текст, затем читаем все lyrics-line.
              document.addEventListener('click', function (ev) {
                var lyExp = ev.target && ev.target.closest ? ev.target.closest('.sd-fig-lyrics-block button') : null;
                if (!lyExp) return;
                if ((lyExp.textContent || '').trim() !== 'Развернуть') return;
                var lfsTry = 0;
                var lfsTm = setInterval(function () {
                  lfsTry++;
                  if (sdLfsOpen()) { clearInterval(lfsTm); }
                  else if (lfsTry > 10) { clearInterval(lfsTm); }
                }, 200);
              });
              window.__sdNpvUpdate = function () { npvTick = 3; npvUpdate(); };
               setInterval(npvUpdate, 1200);
              window.addEventListener('resize', npvUpdate);
              if (window.visualViewport) window.visualViewport.addEventListener('resize', npvUpdate);
            })();
          } catch (e) {}
          try {
            // В Chrome есть window.chrome (runtime/loadTimes/csi/app), в WebView — undefined.
            // Многие сайты проверяют его как признак «настоящего Chrome».
            if (!window.chrome) {
              window.chrome = {
                runtime: {},
                loadTimes: function () { return {}; },
                csi: function () { return {}; },
                app: { isInstalled: false }
              };
            }
          } catch (e) {}
          try {
            // Более полный полифилл Media Session API (в WebView его нет, в Chrome есть).
            // Простая заглушка ломала сайт: Spotify вызывает ещё и new MediaMetadata(...).
            // Здесь есть классы MediaMetadata/MediaSession, metadata/playbackState,
            // setActionHandler/setPositionState, add/removeEventListener.
            if (!navigator.mediaSession) {
              function MediaMetadata(init) {
                init = init || {};
                this.title = init.title || '';
                this.artist = init.artist || '';
                this.album = init.album || '';
                this.artwork = init.artwork || [];
              }
              function MediaSession() { this._md = null; this._ps = 'none'; this._h = {}; }
              Object.defineProperty(MediaSession.prototype, 'metadata', {
                get: function () { return this._md; },
                set: function (v) { this._md = v; },
                configurable: true
              });
              Object.defineProperty(MediaSession.prototype, 'playbackState', {
                get: function () { return this._ps; },
                set: function (v) { this._ps = v; },
                configurable: true
              });
              MediaSession.prototype.setActionHandler = function (a, h) { this._h[a] = h; };
              MediaSession.prototype.setPositionState = function (s) { this._pos = s; };
              MediaSession.prototype.setMicrophoneActive = function (m) {};
              MediaSession.prototype.addEventListener = function () {};
              MediaSession.prototype.removeEventListener = function () {};
              window.MediaMetadata = MediaMetadata;
              window.MediaSession = MediaSession;
              var __ms = new MediaSession();
              Object.defineProperty(Navigator.prototype, 'mediaSession', {
                get: function () { return __ms; },
                configurable: true
              });
            }
          } catch (e) {}
          try {
            Object.defineProperty(Navigator.prototype, 'platform', {
              get: function () { return 'Linux armv81'; },
              configurable: true
            });
          } catch (e) {}
          try {
            Object.defineProperty(Navigator.prototype, 'maxTouchPoints', {
              get: function () { return 5; },
              configurable: true
            });
          } catch (e) {}
          try {
            if (navigator.userAgentData) {
              var brands = [
                { brand: 'Google Chrome', version: '159' },
                { brand: 'Not/A)Brand', version: '8' },
                { brand: 'Chromium', version: '159' }
              ];
              var fullBrands = [
                { brand: 'Google Chrome', version: '159.0.8154.112' },
                { brand: 'Not/A)Brand', version: '8.0.0.0' },
                { brand: 'Chromium', version: '159.0.8154.112' }
              ];
              var fakeData = {
                brands: brands,
                mobile: false,
                platform: 'Linux',
                getHighEntropyValues: function () {
                  return Promise.resolve({
                    brands: brands,
                    fullVersionList: fullBrands,
                    mobile: false,
                    platform: 'Linux',
                    platformVersion: '',
                    architecture: 'x86',
                    bitness: '64',
                    model: '',
                    uaFullVersion: '159.0.8154.112',
                    wow64: false
                  });
                },
                toJSON: function () { return { brands: brands, mobile: false, platform: 'Linux' }; }
              };
              Object.defineProperty(Navigator.prototype, 'userAgentData', {
                get: function () { return fakeData; },
                configurable: true
              });
            }
          } catch (e) {}
        })();
    """.trimIndent()

    /**
     * Раз в секунду читает состояние web player и шлёт его в native.
     * navigator.mediaSession в WebView отсутствует, поэтому опираемся на DOM и
     * на <audio>/<video> элемент. Селекторы data-testid — как в текущем web player;
     * при изменениях вёрстки есть fallback на медиа-элемент и document.title не нужен.
     */
    private val playbackMonitorScript: String = """
        (function () {
          'use strict';
          if (window !== window.top || location.hostname !== 'open.spotify.com' || window.__spotifyDesktopMonitorInstalled) return;
          window.__spotifyDesktopMonitorInstalled = true;

          function q(selectors) {
            for (var i = 0; i < selectors.length; i++) {
              var el = document.querySelector(selectors[i]);
              if (el) return el;
            }
            return null;
          }
          function text(selectors) {
            var el = q(selectors);
            if (!el) return '';
            return (el.textContent || '').replace(/\s+/g, ' ').trim();
          }
          function clockToMs(s) {
            if (!s) return 0;
            var parts = String(s).trim().split(':');
            var n = 0;
            for (var i = 0; i < parts.length; i++) {
              var v = parseInt(parts[i], 10);
              if (isNaN(v)) return 0;
              n = n * 60 + v;
            }
            return n * 1000;
          }
          function send() {
            try {
              if (!window.SpotifyDesktop || !window.SpotifyDesktop.postMessage) return;
              var media = q(['audio', 'video']);
              var btn = q(['[data-testid="control-button-playpause"]']);
              var label = btn ? (btn.getAttribute('aria-label') || btn.getAttribute('title') || '') : '';
              // На странице бывает <video> (Canvas-анимация обложки, длительностью ~4 с).
              // Поэтому playing определяем по кнопке play/pause, а не по media.paused.
              var playing = btn ? /pause|пауз/i.test(label) : !!(media && !media.paused);
              var title = text([
                '[data-testid="context-item-link"]',
                '[data-testid="context-item-info-title"]',
                '[data-testid="nowplaying-track-link"]',
                '[data-testid="now-playing-widget"] a'
              ]);
              var artist = text([
                '[data-testid="now-playing-widget-v2-byline"]',
                '[data-testid="context-item-info-artist"]',
                '[data-testid="context-item-info-subtitle"]'
              ]);
              // v1.92: обложка текущего трека — для artwork в MediaSession/уведомлении
              var coverEl = document.querySelector('[data-testid="cover-art-image"]');
              var cover = coverEl ? (coverEl.currentSrc || coverEl.src || '') : '';
              // Время берём из панели плеера (она знает про настоящий трек), а Canvas-<video>
              // используем только как fallback и только если его длительность похожа на трек.
              var positionMs = clockToMs(text(['[data-testid="playback-position"]']));
              var durationMs = clockToMs(text(['[data-testid="playback-duration"]']));
              var mediaLooksLikeTrack = !!(media && isFinite(media.duration) && media.duration > 30);
              if (!durationMs && mediaLooksLikeTrack) durationMs = Math.round(media.duration * 1000);
              if (!positionMs && mediaLooksLikeTrack && isFinite(media.currentTime)) positionMs = Math.round(media.currentTime * 1000);
              try {
                if (title) {
                  var sdLastKey = title + '\n' + artist;
                  if (sdLastKey !== window.__sdLastKey) {
                    window.__sdLastKey = sdLastKey;
                    localStorage.setItem('spotifyDesktopLast', JSON.stringify({ title: title, artist: artist }));
                  }
                }
              } catch (e) {}
              // --- рекламный режим: полностью выключаем звук рекламы ---
              try {
                var barNode = document.querySelector('[data-testid="now-playing-bar"]');
                var barText = barNode ? (barNode.textContent || '') : '';
                var isAd = /Объявление/.test(barText);
                var muteBtn = document.querySelector('[data-testid="volume-bar-toggle-mute-button"]');
                var muteLabel = muteBtn ? (muteBtn.getAttribute('aria-label') || '') : '';
                if (isAd) {
                  if (muteBtn && !/включить звук|unmute/i.test(muteLabel) && /выключить звук|mute/i.test(muteLabel)) {
                    muteBtn.click();
                    window.__spotifyAdMuted = true;
                  }
                } else if (window.__spotifyAdMuted) {
                  window.__spotifyAdMuted = false;
                  if (muteBtn && /включить звук|unmute/i.test(muteLabel)) muteBtn.click();
                }
              } catch (e) {}
              try {
                var sdBarEl = document.querySelector('[data-testid="now-playing-bar"]');
                if (sdBarEl) {
                  var sdFrac = (durationMs > 0) ? (positionMs / durationMs) : 0;
                  sdBarEl.classList.toggle('sd-playing', !!playing);
                  sdBarEl.style.setProperty('--sd-progress', Math.max(0, Math.min(1, sdFrac)).toFixed(3));
                }
              } catch (e) {}
              try { window.__sdLastState = { playing: !!playing, positionMs: positionMs, durationMs: durationMs }; } catch (e) {}
              window.SpotifyDesktop.postMessage(JSON.stringify({
                t: 'state',
                playing: !!playing,
                title: title,
                artist: artist,
                cover: cover,
                positionMs: positionMs,
                durationMs: durationMs,
                hasTrack: !!(title || playing),
                isAd: typeof isAd !== 'undefined' ? !!isAd : false
              }));
            } catch (e) {}
          }
          window.__spotifyDesktopSendState = send;
          window.__spotifyDesktopClick = function (role) {
            var map = {
              toggle: [
                '[data-testid="control-button-playpause"]',
                'button[aria-label="Пауза"]', 'button[aria-label="Слушать"]',
                'button[aria-label="Pause"]', 'button[aria-label="Play"]'
              ],
              next: [
                '[data-testid="control-button-skip-forward"]',
                'button[aria-label="Далее"]', 'button[aria-label="Next"]'
              ],
              prev: [
                '[data-testid="control-button-skip-back"]',
                'button[aria-label="Назад"]', 'button[aria-label="Previous"]'
              ]
            };
            var sels = map[role] || [];
            for (var i = 0; i < sels.length; i++) {
              var el = document.querySelector(sels[i]);
              if (el) { el.click(); return true; }
            }
            return false;
          };
          setInterval(send, 1000);
          document.addEventListener('DOMContentLoaded', send);
          window.addEventListener('load', send);
        })();
    """.trimIndent()
}
