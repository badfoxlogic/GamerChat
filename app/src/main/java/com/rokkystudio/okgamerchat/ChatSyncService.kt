package com.rokkystudio.okgamerchat

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * Поддерживает сессию OKgamer в отдельном WebView и обновляет общую ленту в фоне.
 *
 * Сервис работает как foreground service, показывает постоянное уведомление с действием
 * отключения и создаёт отдельные системные уведомления для сообщений, адресованных пользователю.
 */
class ChatSyncService : Service() {

    private val serviceHandler = Handler(Looper.getMainLooper())
    private val readState by lazy { ChatReadState(this) }

    private lateinit var webView: WebView
    private lateinit var bridge: OkgamerBridge

    private var pageLoaded = false
    private var appVisible = false
    private var refreshInProgress = false

    private val refreshTask = object : Runnable {
        override fun run() {
            if (!ChatNotificationCenter.isSyncEnabled(this@ChatSyncService)) {
                stopSync()
                return
            }

            if (!appVisible) {
                refreshChat()
            }

            serviceHandler.postDelayed(this, SYNC_INTERVAL_MS)
        }
    }

    /**
     * Создаёт каналы уведомлений, запускает foreground notification и подготавливает WebView.
     */
    override fun onCreate() {
        super.onCreate()

        ChatNotificationCenter.createChannels(this)
        ChatNotificationCenter.clearLegacyPrivateMessageNotifications(this)

        val notification = ChatNotificationCenter.buildSyncNotification(this)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                ChatNotificationCenter.SYNC_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(ChatNotificationCenter.SYNC_NOTIFICATION_ID, notification)
        }

        configureWebView()
    }

    /**
     * Обрабатывает изменение видимости Activity и команду отключения фоновой синхронизации.
     */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            ChatNotificationCenter.setSyncEnabled(this, false)
            ChatNotificationCenter.broadcastSyncDisabled(this)
            stopSync()
            return START_NOT_STICKY
        }

        if (intent?.hasExtra(EXTRA_APP_VISIBLE) == true) {
            appVisible = intent.getBooleanExtra(EXTRA_APP_VISIBLE, false)
        }

        if (appVisible &&
            intent?.getBooleanExtra(EXTRA_RELOAD_SESSION, false) == true &&
            pageLoaded
        ) {
            pageLoaded = false
            refreshInProgress = false
            serviceHandler.removeCallbacks(refreshTask)
            webView.reload()
        }

        if (!ChatNotificationCenter.isSyncEnabled(this)) {
            stopSync()
            return START_NOT_STICKY
        }

        return START_STICKY
    }

    /**
     * Возвращает null, поскольку сервис управляется командами запуска.
     */
    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    /**
     * Настраивает скрытый WebView, который использует cookies и JavaScript-сессию OKgamer.
     */
    private fun configureWebView() {
        CookieManager.getInstance().setAcceptCookie(true)

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.mediaPlaybackRequiresUserGesture = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW

            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                /**
                 * Получает первый снимок чата после загрузки страницы OKgamer.
                 */
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)

                    if (url.isNullOrBlank() || pageLoaded) {
                        return
                    }

                    pageLoaded = true
                    Log.d(TAG, "OKgamer page loaded: $url")
                    bridge.loadSnapshot { snapshot ->
                        Log.d(
                            TAG,
                            "Initial snapshot: authenticated=${snapshot?.authenticated}, messages=${snapshot?.messages?.size ?: 0}"
                        )
                        snapshot?.let(::processSnapshot)
                    }

                    serviceHandler.removeCallbacks(refreshTask)
                    serviceHandler.postDelayed(refreshTask, SYNC_INTERVAL_MS)
                }
            }
        }

        bridge = OkgamerBridge(webView)
        bridge.load()
    }

    /**
     * Вызывает штатное обновление iChat и получает актуальный снимок общей ленты.
     */
    private fun refreshChat() {
        if (!pageLoaded || refreshInProgress) {
            return
        }

        refreshInProgress = true
        webView.evaluateJavascript(
            "(function(){if(typeof window.iChatRefresh==='function'){window.iChatRefresh('site');}return true;})()"
        ) {
            serviceHandler.postDelayed({
                if (!pageLoaded) {
                    refreshInProgress = false
                    return@postDelayed
                }

                bridge.loadSnapshot { snapshot ->
                    refreshInProgress = false
                    Log.d(TAG, "Background snapshot: authenticated=${snapshot?.authenticated}, messages=${snapshot?.messages?.size ?: 0}")
                    if (snapshot != null) {
                        processSnapshot(snapshot)
                    }
                }
            }, SNAPSHOT_DELAY_MS)
        }
    }

    /**
     * Сохраняет новые входящие сообщения и уведомляет об адресованных сообщениях от не скрытых участников.
     */
    private fun processSnapshot(snapshot: ChatSnapshot) {
        if (appVisible || !ChatNotificationCenter.isSyncEnabled(this)) {
            return
        }

        val personalMessages = readState.processMessages(
            username = snapshot.username,
            authenticated = snapshot.authenticated,
            messages = snapshot.messages.filterNot { message ->
                snapshot.ignoredAuthors.any { it.equals(message.author, ignoreCase = true) }
            },
            visibleConversationKey = null,
            appVisible = false
        )

        if (personalMessages.isNotEmpty()) {
            ChatNotificationCenter.showPrivateMessages(this, personalMessages)
        }
    }

    /**
     * Останавливает фоновый опрос, удаляет постоянное уведомление и завершает сервис.
     */
    private fun stopSync() {
        serviceHandler.removeCallbacks(refreshTask)

        if (Build.VERSION.SDK_INT >= 24) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }

        stopSelf()
    }

    /**
     * Останавливает WebView и периодические задачи при завершении сервиса.
     */
    override fun onDestroy() {
        serviceHandler.removeCallbacksAndMessages(null)

        if (::webView.isInitialized) {
            webView.stopLoading()
            webView.destroy()
        }

        super.onDestroy()
    }

    companion object {
        private const val TAG = "ChatSyncService"

        const val ACTION_STOP = "com.rokkystudio.okgamerchat.action.STOP_SYNC"
        const val ACTION_UPDATE_VISIBILITY = "com.rokkystudio.okgamerchat.action.UPDATE_VISIBILITY"
        const val EXTRA_APP_VISIBLE = "com.rokkystudio.okgamerchat.extra.APP_VISIBLE"
        const val EXTRA_RELOAD_SESSION = "com.rokkystudio.okgamerchat.extra.RELOAD_SESSION"

        private const val SYNC_INTERVAL_MS = 5000L
        private const val SNAPSHOT_DELAY_MS = 650L
    }
}
