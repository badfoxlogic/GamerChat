package com.rokkystudio.okgamerchat

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.Space
import android.widget.TextView
import android.widget.Toast
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Нативный интерфейс чата OKgamer в стиле мобильных мессенджеров.
 *
 * Экран отображает сообщения, профили, изображения и аудиоплееры нативными
 * Android-компонентами. Скрытый WebView хранит сессию OKgamer и вызывает API сайта.
 */
class MainActivity : Activity() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val imageExecutor: ExecutorService = Executors.newFixedThreadPool(3)
    private val ioExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    private lateinit var bridge: OkgamerBridge
    private lateinit var uploader: OkgamerUploader

    private lateinit var rootLayout: LinearLayout
    private lateinit var toolbarTitle: TextView
    private lateinit var toolbarSubtitle: TextView
    private lateinit var accountButton: Button
    private lateinit var refreshButton: Button

    private lateinit var contentFrame: FrameLayout
    private lateinit var chatContent: LinearLayout
    private lateinit var webView: WebView

    private lateinit var statusText: TextView
    private lateinit var messagesScroll: ScrollView
    private lateinit var messagesContainer: LinearLayout

    private lateinit var composerPanel: LinearLayout
    private lateinit var replyPanel: LinearLayout
    private lateinit var replyText: TextView
    private lateinit var recordingPanel: LinearLayout
    private lateinit var recordingText: TextView
    private lateinit var composerInput: EditText
    private lateinit var attachmentButton: Button
    private lateinit var microphoneButton: Button
    private lateinit var sendButton: Button

    private var currentMessages: List<ChatMessage> = emptyList()
    private var currentUsername = ""
    private var isAuthenticated = false
    private var loginMode = false
    private var updatingComposer = false
    private var pendingPickerKind = PICKER_NONE
    private var replyAuthor = ""
    private var voiceRecorder: VoiceRecorder? = null
    private var mediaPlayer: MediaPlayer? = null
    private var activeAudioUrl = ""
    private var activeAudioButton: Button? = null
    private var refreshTask: Runnable? = null

    /**
     * Создаёт нативный интерфейс, настраивает WebView и загружает данные чата.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = COLOR_HEADER_DARK
        window.navigationBarColor = COLOR_BACKGROUND
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

        uploader = OkgamerUploader(contentResolver)

        buildInterface()
        configureWebView()

        bridge = OkgamerBridge(webView)

        if (savedInstanceState != null) {
            loginMode = savedInstanceState.getBoolean(STATE_LOGIN_MODE, false)
            if (loginMode) {
                showLoginPage()
            }
        }

        bridge.load()
    }

    /**
     * Создаёт верхнюю панель, ленту сообщений, редактор и область авторизации.
     */
    private fun buildInterface() {
        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(COLOR_BACKGROUND)
        }

        buildToolbar()

        contentFrame = FrameLayout(this)

        chatContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(COLOR_BACKGROUND)
        }

        buildChatContent()

        contentFrame.addView(
            chatContent,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        rootLayout.addView(
            contentFrame,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        setContentView(rootLayout)
    }

    /**
     * Создаёт верхнюю панель с названием чата, статусом и действиями.
     */
    private fun buildToolbar() {
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(8), dp(10), dp(8))
            setBackgroundColor(COLOR_HEADER)
            elevation = dp(3).toFloat()
        }

        val logo = TextView(this).apply {
            text = "O"
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = circleDrawable(COLOR_ACCENT)
        }

        toolbar.addView(
            logo,
            LinearLayout.LayoutParams(dp(42), dp(42)).apply {
                marginEnd = dp(11)
            }
        )

        val titleColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }

        toolbarTitle = TextView(this).apply {
            text = "OKGAMER"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }

        toolbarSubtitle = TextView(this).apply {
            text = "Подключение к чату…"
            textSize = 12f
            setTextColor(Color.rgb(207, 229, 231))
        }

        titleColumn.addView(toolbarTitle)
        titleColumn.addView(toolbarSubtitle)

        toolbar.addView(
            titleColumn,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        refreshButton = toolbarButton("↻", COLOR_HEADER_LIGHT) {
            refreshChat()
        }

        accountButton = toolbarButton("Войти", COLOR_HEADER_LIGHT) {
            toggleLoginPage()
        }

        toolbar.addView(
            refreshButton,
            LinearLayout.LayoutParams(dp(42), dp(42)).apply {
                marginEnd = dp(7)
            }
        )

        toolbar.addView(
            accountButton,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42))
        )

        rootLayout.addView(
            toolbar,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(64)
            )
        )
    }

    /**
     * Создаёт область ленты и закреплённую панель ввода сообщения.
     */
    private fun buildChatContent() {
        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
            setBackgroundColor(COLOR_STATUS_BACKGROUND)
        }

        statusText = TextView(this).apply {
            text = "Чат OKgamer"
            textSize = 12f
            setTextColor(COLOR_MUTED)
        }

        statusRow.addView(
            statusText,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        chatContent.addView(
            statusRow,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        messagesScroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            setPadding(0, dp(8), 0, dp(12))
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }

        messagesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }

        messagesScroll.addView(
            messagesContainer,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        chatContent.addView(
            messagesScroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        buildComposer()
    }

    /**
     * Создаёт панель ответов, статуса записи, выбора вложений и отправки сообщения.
     */
    private fun buildComposer() {
        composerPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = roundedDrawable(Color.WHITE, 0, COLOR_BORDER, 1)
            elevation = dp(8).toFloat()
        }

        replyPanel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(5), dp(8), dp(5))
            background = roundedDrawable(COLOR_REPLY_BACKGROUND, 7)
            visibility = View.GONE
        }

        val replyColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val replyCaption = TextView(this).apply {
            text = "ОТВЕТ"
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(COLOR_ACCENT_DARK)
        }

        replyText = TextView(this).apply {
            textSize = 13f
            setTextColor(COLOR_TEXT)
            maxLines = 1
        }

        replyColumn.addView(replyCaption)
        replyColumn.addView(replyText)

        replyPanel.addView(
            replyColumn,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        val cancelReply = smallActionButton("×", COLOR_MUTED) {
            clearReply()
        }

        replyPanel.addView(cancelReply)

        composerPanel.addView(
            replyPanel,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(7)
            }
        )

        recordingPanel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = roundedDrawable(COLOR_RECORD_BACKGROUND, 8)
            visibility = View.GONE
        }

        recordingText = TextView(this).apply {
            text = "Идёт запись голосового сообщения"
            textSize = 13f
            setTextColor(COLOR_RECORD_TEXT)
        }

        val cancelRecording = smallActionButton("Отмена", COLOR_RECORD_TEXT) {
            cancelVoiceRecording()
        }

        recordingPanel.addView(
            recordingText,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        recordingPanel.addView(cancelRecording)

        composerPanel.addView(
            recordingPanel,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(7)
            }
        )

        val composerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM or Gravity.CENTER_VERTICAL
        }

        attachmentButton = roundActionButton("+", COLOR_BUTTON_LIGHT, COLOR_ACCENT_DARK) {
            showAttachmentMenu()
        }

        composerRow.addView(
            attachmentButton,
            LinearLayout.LayoutParams(dp(42), dp(42)).apply {
                marginEnd = dp(7)
            }
        )

        composerInput = EditText(this).apply {
            hint = "Сообщение…"
            textSize = 16f
            minLines = 1
            maxLines = 4
            setTextColor(COLOR_TEXT)
            setHintTextColor(COLOR_MUTED)
            setPadding(dp(13), dp(10), dp(13), dp(10))
            background = roundedDrawable(COLOR_INPUT_BACKGROUND, 22)
            imeOptions = EditorInfo.IME_ACTION_SEND
            setSingleLine(false)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            filters = arrayOf(android.text.InputFilter.LengthFilter(MAX_MESSAGE_LENGTH))
        }

        composerRow.addView(
            composerInput,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(7)
            }
        )

        microphoneButton = roundActionButton("🎙", COLOR_BUTTON_LIGHT, COLOR_ACCENT_DARK) {
            toggleVoiceRecording()
        }

        composerRow.addView(
            microphoneButton,
            LinearLayout.LayoutParams(dp(42), dp(42)).apply {
                marginEnd = dp(7)
            }
        )

        sendButton = roundActionButton("➤", COLOR_ACCENT, Color.WHITE) {
            sendCurrentMessage()
        }

        composerRow.addView(
            sendButton,
            LinearLayout.LayoutParams(dp(46), dp(46))
        )

        composerPanel.addView(
            composerRow,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        composerInput.addTextChangedListener(
            object : android.text.TextWatcher {
                override fun beforeTextChanged(
                    text: CharSequence?,
                    start: Int,
                    count: Int,
                    after: Int
                ) {
                }

                override fun onTextChanged(
                    text: CharSequence?,
                    start: Int,
                    before: Int,
                    count: Int
                ) {
                    if (!updatingComposer && ::bridge.isInitialized) {
                        bridge.setComposerText(text?.toString().orEmpty())
                    }

                    updateSendButton()
                }

                override fun afterTextChanged(editable: android.text.Editable?) {
                }
            }
        )

        composerInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendCurrentMessage()
                true
            } else {
                false
            }
        }

        chatContent.addView(
            composerPanel,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        updateSendButton()
    }

    /**
     * Настраивает невидимый WebView, который поддерживает сайт и его авторизованную сессию.
     */
    private fun configureWebView() {
        webView = WebView(this).apply {
            visibility = View.INVISIBLE
            alpha = 0.01f
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.mediaPlaybackRequiresUserGesture = true
            settings.allowFileAccess = false
            settings.allowContentAccess = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                settings.safeBrowsingEnabled = true
            }
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW

            webViewClient = object : WebViewClient() {

                /**
                 * Оставляет HTTPS-навигацию внутри WebView для сохранения cookies сайта.
                 */
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val uri = request?.url ?: return false
                    val scheme = uri.scheme?.lowercase() ?: return true
                    return scheme != "https" && scheme != "http"
                }

                /**
                 * Проверяет сессию после перехода на страницу сайта.
                 */
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)

                    if (url.isNullOrBlank()) {
                        return
                    }

                    bridge.checkAuthentication { authenticated ->
                        runOnUiThread {
                            isAuthenticated = authenticated

                            if (loginMode && authenticated) {
                                showChatPage()
                            } else {
                                updateAccountStatus()
                            }

                            refreshChat()
                        }
                    }
                }
            }

            webChromeClient = object : WebChromeClient() {

                /**
                 * Обрабатывает запрос страницы на захват звука с микрофона.
                 */
                override fun onPermissionRequest(request: PermissionRequest?) {
                    request?.deny()
                }
            }
        }

        contentFrame.addView(
            webView,
            FrameLayout.LayoutParams(dp(1), dp(1), Gravity.TOP or Gravity.START)
        )
    }

    /**
     * Запускает периодическое чтение ленты и обновление сообщений сайта.
     */
    private fun startRefreshLoop() {
        stopRefreshLoop()

        refreshTask = object : Runnable {
            override fun run() {
                if (!loginMode && ::bridge.isInitialized) {
                    refreshChat()
                    mainHandler.postDelayed(this, REFRESH_INTERVAL_MS)
                }
            }
        }

        mainHandler.post(refreshTask!!)
    }

    /**
     * Останавливает периодическое обновление чата.
     */
    private fun stopRefreshLoop() {
        refreshTask?.let(mainHandler::removeCallbacks)
        refreshTask = null
    }

    /**
     * Вызывает штатное обновление сайта и получает снимок ленты сообщений.
     */
    private fun refreshChat() {
        if (!::bridge.isInitialized || loginMode) {
            return
        }

        webView.evaluateJavascript(
            "(function(){if(typeof window.iChatRefresh==='function'){window.iChatRefresh('site');}return true;})()"
        ) {
            mainHandler.postDelayed({
                if (!loginMode) {
                    bridge.loadSnapshot { snapshot ->
                        snapshot ?: return@loadSnapshot

                        runOnUiThread {
                            applySnapshot(snapshot)
                        }
                    }
                }
            }, SNAPSHOT_DELAY_MS)
        }
    }

    /**
     * Применяет снимок сайта к нативному интерфейсу.
     */
    private fun applySnapshot(snapshot: ChatSnapshot) {
        currentUsername = snapshot.username
        isAuthenticated = snapshot.authenticated
        toolbarSubtitle.text = when {
            isAuthenticated && currentUsername.isNotBlank() ->
                "Вы вошли как " + currentUsername
            isAuthenticated -> "Вы вошли в OKgamer"
            else -> "Просмотр чата · требуется вход для отправки"
        }

        statusText.text = snapshot.activityText.ifBlank {
            if (isAuthenticated) "Вы авторизованы" else "Гостевой просмотр"
        }

        updateAccountStatus()

        if (snapshot.composerText != composerInput.text.toString()) {
            setComposerValue(snapshot.composerText)
        }

        if (snapshot.messages != currentMessages) {
            renderMessages(snapshot.messages)
        }
    }

    /**
     * Обновляет список сообщений, сохраняя позицию чтения при получении новых данных.
     */
    private fun renderMessages(messages: List<ChatMessage>) {
        val wasAtBottom = isFirstRender ||
            messagesScroll.scrollY + messagesScroll.height >=
            messagesContainer.height - dp(120)

        currentMessages = messages
        messagesContainer.removeAllViews()

        if (messages.isEmpty()) {
            messagesContainer.addView(createEmptyState())
        } else {
            messages.forEach { message ->
                messagesContainer.addView(buildMessageRow(message))
            }
        }

        isFirstRender = false

        if (wasAtBottom) {
            messagesScroll.post {
                messagesScroll.fullScroll(View.FOCUS_DOWN)
            }
        }
    }

    /**
     * Создаёт пустое состояние ленты с приглашением войти в чат.
     */
    private fun createEmptyState(): View {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(50), dp(28), dp(50))
        }

        val icon = TextView(this).apply {
            text = "💬"
            textSize = 42f
            gravity = Gravity.CENTER
        }

        val title = TextView(this).apply {
            text = "Чат OKgamer"
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(COLOR_TEXT)
            gravity = Gravity.CENTER
        }

        val description = TextView(this).apply {
            text = "Сообщения появятся здесь. Войдите на сайт, чтобы общаться, отвечать и отправлять вложения."
            textSize = 14f
            setTextColor(COLOR_MUTED)
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }

        container.addView(icon)
        container.addView(title)
        container.addView(description)
        return container
    }

    /**
     * Создаёт строку сообщения с аватаром и пузырём входящего или исходящего сообщения.
     */
    private fun buildMessageRow(message: ChatMessage): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            setPadding(0, dp(3), 0, dp(7))
        }

        val bubbleWidth = (resources.displayMetrics.widthPixels * 0.78f).toInt()
        val bubble = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(9), dp(12), dp(7))
            background = roundedDrawable(
                if (message.isOwn) COLOR_OUTGOING_BUBBLE else Color.WHITE,
                15,
                if (message.isOwn) COLOR_OUTGOING_BORDER else COLOR_BORDER,
                1
            )
            elevation = dp(1).toFloat()
        }

        if (message.isOwn) {
            row.addView(
                Space(this),
                LinearLayout.LayoutParams(0, 1, 1f)
            )
        } else {
            row.addView(
                createAvatar(message.author, message.avatarUrl, 36),
                LinearLayout.LayoutParams(dp(36), dp(36)).apply {
                    marginEnd = dp(7)
                }
            )
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val author = TextView(this).apply {
            text = if (message.isOwn) "Вы" else message.author
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (message.isOwn) COLOR_ACCENT_DARK else COLOR_NAME)
            maxLines = 1
        }

        header.addView(
            author,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        if (message.title.isNotBlank()) {
            val badge = TextView(this).apply {
                text = message.title
                textSize = 10f
                setTextColor(COLOR_MUTED)
                maxLines = 1
            }

            header.addView(badge)
        }

        bubble.addView(
            header,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(4)
            }
        )

        if (message.text.isNotBlank()) {
            val body = TextView(this).apply {
                text = message.text
                textSize = 15f
                setTextColor(COLOR_TEXT)
                setLinkTextColor(COLOR_NAME)
                setLineSpacing(dp(2).toFloat(), 1f)
                autoLinkMask = android.text.util.Linkify.WEB_URLS
                linksClickable = true
                movementMethod = android.text.method.LinkMovementMethod.getInstance()
            }

            bubble.addView(
                body,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        message.imageUrls.forEach { imageUrl ->
            bubble.addView(
                buildImagePreview(imageUrl),
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(172)
                ).apply {
                    topMargin = dp(7)
                }
            )
        }

        message.audioUrls.forEach { audioUrl ->
            bubble.addView(
                buildAudioPlayer(audioUrl),
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(48)
                ).apply {
                    topMargin = dp(7)
                }
            )
        }

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val replyButton = TextView(this).apply {
            text = "↩ Ответить"
            textSize = 11f
            setTextColor(COLOR_ACCENT_DARK)
            setPadding(0, dp(5), dp(8), dp(2))
            setOnClickListener {
                replyToMessage(message.author)
            }
        }

        footer.addView(
            replyButton,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        val time = TextView(this).apply {
            text = message.time
            textSize = 10f
            setTextColor(COLOR_MUTED)
        }

        footer.addView(time)

        bubble.addView(
            footer,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(3)
            }
        )

        row.addView(
            bubble,
            LinearLayout.LayoutParams(
                bubbleWidth.coerceAtMost(resources.displayMetrics.widthPixels - dp(76)),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        return row
    }

    /**
     * Создаёт круглый аватар с инициалом и загружает изображение автора.
     */
    private fun createAvatar(author: String, imageUrl: String, size: Int): View {
        val frame = FrameLayout(this)
        val avatar = TextView(this).apply {
            text = author.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = circleDrawable(avatarColor(author))
        }

        frame.addView(
            avatar,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        if (imageUrl.isNotBlank()) {
            val image = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = circleDrawable(avatarColor(author))
                clipToOutline = true
                tag = imageUrl
            }

            frame.addView(
                image,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )

            loadRemoteImage(imageUrl, image)
        }

        frame.layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
        return frame
    }

    /**
     * Создаёт миниатюру изображения с открытием полноэкранного просмотра.
     */
    private fun buildImagePreview(imageUrl: String): View {
        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = roundedDrawable(COLOR_IMAGE_PLACEHOLDER, 10)
            clipToOutline = true
            tag = imageUrl
            setOnClickListener {
                showImagePreview(imageUrl)
            }
        }

        loadRemoteImage(imageUrl, image)
        return image
    }

    /**
     * Создаёт компактный аудиоплеер для вложенного голосового сообщения.
     */
    private fun buildAudioPlayer(audioUrl: String): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(5), dp(8), dp(5))
            background = roundedDrawable(COLOR_AUDIO_BACKGROUND, 10)
        }

        val playButton = Button(this).apply {
            text = "▶"
            textSize = 15f
            isAllCaps = false
            minWidth = 0
            minHeight = 0
            setPadding(0, 0, 0, 0)
            setTextColor(Color.WHITE)
            background = circleDrawable(COLOR_ACCENT)
            setOnClickListener {
                toggleAudioPlayback(audioUrl, this)
            }
        }

        row.addView(
            playButton,
            LinearLayout.LayoutParams(dp(36), dp(36)).apply {
                marginEnd = dp(9)
            }
        )

        val audioTitle = TextView(this).apply {
            text = "Голосовое сообщение"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(COLOR_TEXT)
        }

        row.addView(
            audioTitle,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        val audioIcon = TextView(this).apply {
            text = "♫"
            textSize = 19f
            setTextColor(COLOR_ACCENT_DARK)
            gravity = Gravity.CENTER
        }

        row.addView(
            audioIcon,
            LinearLayout.LayoutParams(dp(28), ViewGroup.LayoutParams.MATCH_PARENT)
        )

        return row
    }

    /**
     * Загружает изображение по URL в фоновом потоке.
     */
    private fun loadRemoteImage(url: String, target: ImageView) {
        imageExecutor.execute {
            var connection: HttpURLConnection? = null

            val bitmap = try {
                connection = URL(url).openConnection() as HttpURLConnection
                connection.connectTimeout = 10000
                connection.readTimeout = 15000
                connection.setRequestProperty("Accept", "image/*")
                CookieManager.getInstance().getCookie(url)?.let {
                    connection.setRequestProperty("Cookie", it)
                }

                connection.inputStream.use { input ->
                    BitmapFactory.decodeStream(input)
                }
            } catch (exception: Exception) {
                null
            } finally {
                connection?.disconnect()
            }

            if (bitmap != null) {
                mainHandler.post {
                    if (target.tag == url) {
                        target.setImageBitmap(bitmap)
                    }
                }
            }
        }
    }

    /**
     * Открывает изображение в отдельном полноэкранном диалоге.
     */
    private fun showImagePreview(url: String) {
        val image = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.BLACK)
            tag = url
        }

        val dialog = AlertDialog.Builder(this)
            .setView(image)
            .setPositiveButton("Закрыть", null)
            .create()

        dialog.window?.setBackgroundDrawableResource(android.R.color.black)
        loadRemoteImage(url, image)
        dialog.show()
    }

    /**
     * Переключает воспроизведение аудиофайла и останавливает предыдущий плеер.
     */
    private fun toggleAudioPlayback(url: String, button: Button) {
        if (activeAudioUrl == url && mediaPlayer != null) {
            val player = mediaPlayer!!

            if (player.isPlaying) {
                player.pause()
                button.text = "▶"
            } else {
                player.start()
                button.text = "Ⅱ"
            }

            return
        }

        releaseAudioPlayer()

        val player = MediaPlayer()
        mediaPlayer = player
        activeAudioUrl = url
        activeAudioButton = button
        button.text = "…"

        try {
            val headers = HashMap<String, String>()
            CookieManager.getInstance().getCookie(url)?.let {
                headers["Cookie"] = it
            }

            player.setDataSource(this, Uri.parse(url), headers)
            player.setOnPreparedListener {
                it.start()
                button.text = "Ⅱ"
            }
            player.setOnCompletionListener {
                button.text = "▶"
                releaseAudioPlayer()
            }
            player.setOnErrorListener { _, _, _ ->
                button.text = "▶"
                releaseAudioPlayer()
                Toast.makeText(this, "Не удалось воспроизвести аудио", Toast.LENGTH_SHORT).show()
                true
            }
            player.prepareAsync()
        } catch (exception: Exception) {
            button.text = "▶"
            releaseAudioPlayer()
            Toast.makeText(this, "Не удалось открыть аудио", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Освобождает активный аудиоплеер.
     */
    private fun releaseAudioPlayer() {
        try {
            mediaPlayer?.stop()
        } catch (exception: IllegalStateException) {
            // Player can already be stopped or released.
        }

        mediaPlayer?.release()
        mediaPlayer = null
        activeAudioButton?.text = "▶"
        activeAudioButton = null
        activeAudioUrl = ""
    }

    /**
     * Вызывает штатную функцию ответа сайта и показывает цитату в редакторе.
     */
    private fun replyToMessage(author: String) {
        if (!isAuthenticated) {
            showLoginPage()
            return
        }

        bridge.replyTo(author) { text ->
            runOnUiThread {
                replyAuthor = author
                replyText.text = author
                replyPanel.visibility = View.VISIBLE
                setComposerValue(text)
                composerInput.requestFocus()
                composerInput.setSelection(composerInput.text.length)
            }
        }
    }

    /**
     * Очищает состояние ответа и скрывает плашку цитирования.
     */
    private fun clearReply() {
        replyAuthor = ""
        replyPanel.visibility = View.GONE
    }

    /**
     * Передаёт текст сообщения штатному обработчику iChat.
     */
    private fun sendCurrentMessage() {
        val text = composerInput.text.toString()

        if (text.isBlank()) {
            return
        }

        if (!isAuthenticated) {
            showLoginPage()
            return
        }

        sendButton.isEnabled = false
        bridge.sendMessage(text) { accepted ->
            runOnUiThread {
                sendButton.isEnabled = true

                if (!accepted) {
                    Toast.makeText(
                        this,
                        "Редактор чата ещё не готов",
                        Toast.LENGTH_SHORT
                    ).show()
                    return@runOnUiThread
                }

                setComposerValue("")
                clearReply()
                hideKeyboard()
                mainHandler.postDelayed({
                    refreshChat()
                }, SEND_REFRESH_DELAY_MS)
            }
        }
    }

    /**
     * Отображает системное меню выбора изображения или MP3-файла.
     */
    private fun showAttachmentMenu() {
        val menu = PopupMenu(this, attachmentButton)
        menu.menu.add(0, MENU_IMAGE, 0, "Изображение")
        menu.menu.add(0, MENU_AUDIO, 1, "MP3-файл")

        menu.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                MENU_IMAGE -> {
                    openImagePicker()
                    true
                }
                MENU_AUDIO -> {
                    openAudioPicker()
                    true
                }
                else -> false
            }
        }

        menu.show()
    }

    /**
     * Открывает системный выбор изображения.
     */
    private fun openImagePicker() {
        if (!isAuthenticated) {
            showLoginPage()
            return
        }

        pendingPickerKind = PICKER_IMAGE

        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }

        launchPicker(intent)
    }

    /**
     * Открывает системный выбор MP3-файла.
     */
    private fun openAudioPicker() {
        if (!isAuthenticated) {
            showLoginPage()
            return
        }

        pendingPickerKind = PICKER_AUDIO

        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "audio/mpeg"
            addCategory(Intent.CATEGORY_OPENABLE)
        }

        launchPicker(intent)
    }

    /**
     * Запускает системный выбор файла.
     */
    private fun launchPicker(intent: Intent) {
        try {
            startActivityForResult(intent, FILE_PICKER_REQUEST_CODE)
        } catch (exception: ActivityNotFoundException) {
            pendingPickerKind = PICKER_NONE
            Toast.makeText(this, "Не найдено приложение для выбора файла", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Получает выбранный URI и передаёт файл загрузчику OKgamer.
     */
    @Deprecated("Используется для совместимости с системным выбором файлов")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode != FILE_PICKER_REQUEST_CODE) {
            return
        }

        val kind = pendingPickerKind
        pendingPickerKind = PICKER_NONE

        if (resultCode != Activity.RESULT_OK) {
            return
        }

        val uri = data?.data ?: return

        when (kind) {
            PICKER_IMAGE -> uploadImage(uri)
            PICKER_AUDIO -> uploadAudio(uri)
            else -> Unit
        }
    }

    /**
     * Загружает выбранное изображение и добавляет тег изображения в редактор.
     */
    private fun uploadImage(uri: Uri) {
        setAttachmentControlsEnabled(false)
        statusText.text = "Загрузка изображения…"

        bridge.getUserHash { userHash ->
            ioExecutor.execute {
                val result = uploader.uploadImage(uri, userHash)

                runOnUiThread {
                    setAttachmentControlsEnabled(true)

                    if (!result.success) {
                        showUploadError(result.error)
                        refreshChat()
                        return@runOnUiThread
                    }

                    appendAttachment("[img]" + result.file + "[/img]")
                    statusText.text = "Изображение готово к отправке"
                }
            }
        }
    }

    /**
     * Загружает выбранный MP3-файл и добавляет аудиотег в редактор.
     */
    private fun uploadAudio(uri: Uri) {
        setAttachmentControlsEnabled(false)
        statusText.text = "Загрузка аудио…"

        bridge.getUserHash { userHash ->
            ioExecutor.execute {
                val file = copyUriToCache(uri, "audio-" + System.currentTimeMillis() + ".mp3")
                val result = if (file != null) {
                    uploader.uploadAudio(file, userHash)
                } else {
                    UploadResult(false, error = "Не удалось открыть MP3-файл")
                }

                file?.delete()

                runOnUiThread {
                    setAttachmentControlsEnabled(true)

                    if (!result.success) {
                        showUploadError(result.error)
                        refreshChat()
                        return@runOnUiThread
                    }

                    appendAttachment("[audio]" + result.file + "[/audio]")
                    statusText.text = "Аудио готово к отправке"
                }
            }
        }
    }

    /**
     * Копирует MP3-файл во временный каталог с ограничением размера сайта.
     */
    private fun copyUriToCache(uri: Uri, filename: String): java.io.File? {
        val file = java.io.File(cacheDir, filename)

        return try {
            contentResolver.openInputStream(uri)?.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(8192)
                    var totalBytes = 0L

                    while (true) {
                        val bytesRead = input.read(buffer)
                        if (bytesRead < 0) {
                            break
                        }

                        totalBytes += bytesRead
                        if (totalBytes > MAX_AUDIO_SIZE_BYTES) {
                            throw IllegalArgumentException("Аудиофайл превышает 6 МБ")
                        }

                        output.write(buffer, 0, bytesRead)
                    }
                }
            } ?: return null

            file
        } catch (exception: Exception) {
            file.delete()
            null
        }
    }

    /**
     * Добавляет BBCode вложения в поле ввода и синхронизирует его с WebView.
     */
    private fun appendAttachment(tag: String) {
        bridge.appendAttachmentTag(tag) { value ->
            runOnUiThread {
                setComposerValue(value)
                composerInput.requestFocus()
                composerInput.setSelection(composerInput.text.length)
                updateSendButton()
            }
        }
    }

    /**
     * Запрашивает разрешение микрофона или переключает состояние записи MP3.
     */
    private fun toggleVoiceRecording() {
        if (voiceRecorder?.isRecording == true) {
            stopVoiceRecording()
            return
        }

        if (!isAuthenticated) {
            showLoginPage()
            return
        }

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.RECORD_AUDIO),
                RECORD_AUDIO_PERMISSION_REQUEST_CODE
            )
            return
        }

        startVoiceRecording()
    }

    /**
     * Запускает MP3-рекордер и показывает состояние записи.
     */
    private fun startVoiceRecording() {
        try {
            voiceRecorder = VoiceRecorder(cacheDir) { file ->
                runOnUiThread {
                    onVoiceRecordingFinished(file)
                }
            }

            voiceRecorder?.start()
            recordingPanel.visibility = View.VISIBLE
            recordingText.text = "Идёт запись. Нажмите микрофон для завершения."
            microphoneButton.text = "■"
            sendButton.isEnabled = false
            statusText.text = "Запись голосового сообщения"
        } catch (exception: Exception) {
            voiceRecorder = null
            Toast.makeText(
                this,
                exception.message ?: "Не удалось начать запись",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    /**
     * Останавливает запись и передаёт готовый MP3-файл загрузчику сайта.
     */
    private fun stopVoiceRecording() {
        recordingText.text = "Кодирование MP3…"
        microphoneButton.isEnabled = false
        voiceRecorder?.stop()
    }

    /**
     * Отменяет текущую запись без загрузки аудиофайла.
     */
    private fun cancelVoiceRecording() {
        voiceRecorder?.cancel()
        voiceRecorder = null
        recordingPanel.visibility = View.GONE
        microphoneButton.text = "🎙"
        microphoneButton.isEnabled = true
        sendButton.isEnabled = true
        statusText.text = "Запись отменена"
    }

    /**
     * Обрабатывает готовый MP3-файл после завершения записи.
     */
    private fun onVoiceRecordingFinished(file: java.io.File?) {
        voiceRecorder = null
        recordingPanel.visibility = View.GONE
        microphoneButton.text = "🎙"
        microphoneButton.isEnabled = true
        sendButton.isEnabled = true

        if (file == null) {
            statusText.text = "Запись не сохранена"
            Toast.makeText(this, "Не удалось создать MP3", Toast.LENGTH_SHORT).show()
            return
        }

        uploadRecordedAudio(file)
    }

    /**
     * Загружает MP3-запись и добавляет голосовое сообщение в редактор.
     */
    private fun uploadRecordedAudio(file: java.io.File) {
        setAttachmentControlsEnabled(false)
        statusText.text = "Загрузка голосового сообщения…"

        bridge.getUserHash { userHash ->
            ioExecutor.execute {
                val result = uploader.uploadAudio(file, userHash)
                file.delete()

                runOnUiThread {
                    setAttachmentControlsEnabled(true)

                    if (!result.success) {
                        showUploadError(result.error)
                        return@runOnUiThread
                    }

                    appendAttachment("[audio]" + result.file + "[/audio]")
                    statusText.text = "Голосовое сообщение готово к отправке"
                }
            }
        }
    }

    /**
     * Включает или отключает кнопки вложений на время загрузки.
     */
    private fun setAttachmentControlsEnabled(enabled: Boolean) {
        attachmentButton.isEnabled = enabled
        microphoneButton.isEnabled = enabled
        sendButton.isEnabled = enabled
    }

    /**
     * Отображает ошибку загрузки файла.
     */
    private fun showUploadError(message: String) {
        val error = message.ifBlank { "Не удалось загрузить файл" }
        statusText.text = error
        Toast.makeText(this, error, Toast.LENGTH_LONG).show()
    }

    /**
     * Передаёт разрешение микрофона ожидающему действию записи.
     */
    @Deprecated("Используется для совместимости с запросом разрешения микрофона")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)

        if (requestCode != RECORD_AUDIO_PERMISSION_REQUEST_CODE) {
            return
        }

        if (grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {
            startVoiceRecording()
        } else {
            Toast.makeText(this, "Для записи голосовых сообщений нужен микрофон", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Показывает страницу OKgamer для входа или регистрации с сохранением cookies.
     *
     * Масштабирует страницу под ширину устройства и открывает штатную форму профиля.
     */
    private fun showLoginPage() {
        loginMode = true
        stopRefreshLoop()

        chatContent.visibility = View.GONE
        webView.visibility = View.VISIBLE
        webView.alpha = 1f
        webView.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )

        toolbarTitle.text = "OKGAMER"
        toolbarSubtitle.text = "Вход или регистрация"
        accountButton.text = "Назад"
        refreshButton.visibility = View.GONE

        webView.post {
            webView.evaluateJavascript(
                """
                    (function() {
                        var viewport = document.querySelector('meta[name="viewport"]');
                        if (viewport) {
                            viewport.setAttribute(
                                'content',
                                'width=device-width, initial-scale=1.0'
                            );
                        }

                        window.dispatchEvent(new Event('resize'));

                        var button = document.getElementById('topmenu-profile-btn');
                        if (button) button.click();

                        return true;
                    })()
                """.trimIndent(),
                null
            )
        }
    }

    /**
     * Возвращает пользователя к нативной ленте чата.
     */
    private fun showChatPage() {
        loginMode = false

        webView.visibility = View.INVISIBLE
        webView.alpha = 0.01f
        webView.layoutParams = FrameLayout.LayoutParams(dp(1), dp(1), Gravity.TOP or Gravity.START)

        chatContent.visibility = View.VISIBLE
        toolbarTitle.text = "OKGAMER"
        refreshButton.visibility = View.VISIBLE
        accountButton.text = if (isAuthenticated) "Аккаунт" else "Войти"

        updateAccountStatus()
        startRefreshLoop()
        refreshChat()
    }

    /**
     * Переключает нативный экран чата и страницу входа.
     */
    private fun toggleLoginPage() {
        if (loginMode) {
            showChatPage()
        } else {
            showLoginPage()
        }
    }

    /**
     * Обновляет подпись аккаунта в верхней панели.
     */
    private fun updateAccountStatus() {
        if (loginMode) {
            accountButton.text = "Назад"
            return
        }

        accountButton.text = if (isAuthenticated) "Аккаунт" else "Войти"

        if (isAuthenticated && currentUsername.isNotBlank()) {
            toolbarSubtitle.text = "Вы вошли как " + currentUsername
        } else if (!isAuthenticated) {
            toolbarSubtitle.text = "Просмотр чата · гостевой режим"
        }
    }

    /**
     * Переносит текст из моста сайта в нативный редактор без повторной синхронизации.
     */
    private fun setComposerValue(value: String) {
        updatingComposer = true
        composerInput.setText(value)
        composerInput.setSelection(composerInput.text.length)
        updatingComposer = false
        bridge.setComposerText(value)
        updateSendButton()
    }

    /**
     * Обновляет состояние кнопки отправки по содержимому редактора.
     */
    private fun updateSendButton() {
        val hasText = composerInput.text?.isNotBlank() == true
        val withinLimit = (composerInput.text?.length ?: 0) <= MAX_MESSAGE_LENGTH
        sendButton.alpha = if (hasText && withinLimit) 1f else 0.72f
    }

    /**
     * Прячет экранную клавиатуру после отправки сообщения.
     */
    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        imm.hideSoftInputFromWindow(composerInput.windowToken, 0)
    }

    /**
     * Создаёт стилизованную текстовую кнопку верхней панели.
     */
    private fun toolbarButton(textValue: String, color: Int, action: () -> Unit): Button {
        return Button(this).apply {
            text = textValue
            textSize = 13f
            isAllCaps = false
            minWidth = 0
            minHeight = 0
            setPadding(dp(10), 0, dp(10), 0)
            setTextColor(Color.WHITE)
            background = roundedDrawable(color, 10)
            setOnClickListener { action() }
        }
    }

    /**
     * Создаёт компактную круглую кнопку редактора.
     */
    private fun roundActionButton(
        textValue: String,
        backgroundColor: Int,
        textColor: Int,
        action: () -> Unit
    ): Button {
        return Button(this).apply {
            text = textValue
            textSize = 18f
            isAllCaps = false
            minWidth = 0
            minHeight = 0
            setPadding(0, 0, 0, 0)
            setTextColor(textColor)
            background = circleDrawable(backgroundColor)
            setOnClickListener { action() }
        }
    }

    /**
     * Создаёт компактную текстовую кнопку для дополнительных действий.
     */
    private fun smallActionButton(
        textValue: String,
        color: Int,
        action: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = textValue
            textSize = 13f
            setTextColor(color)
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setOnClickListener { action() }
        }
    }

    /**
     * Создаёт скруглённый фон с указанным цветом и необязательной рамкой.
     */
    private fun roundedDrawable(
        color: Int,
        radius: Int,
        strokeColor: Int = Color.TRANSPARENT,
        strokeWidth: Int = 0
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()

            if (strokeWidth > 0) {
                setStroke(dp(strokeWidth), strokeColor)
            }
        }
    }

    /**
     * Создаёт круглый фон элемента интерфейса.
     */
    private fun circleDrawable(color: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }
    }

    /**
     * Возвращает постоянный цвет аватара для имени участника.
     */
    private fun avatarColor(author: String): Int {
        val colors = intArrayOf(
            Color.rgb(68, 139, 128),
            Color.rgb(95, 119, 168),
            Color.rgb(161, 112, 143),
            Color.rgb(190, 132, 75),
            Color.rgb(102, 137, 151),
            Color.rgb(131, 124, 178)
        )

        return colors[(author.hashCode() and Int.MAX_VALUE) % colors.size]
    }

    /**
     * Преобразует размер в dp с учётом плотности экрана.
     */
    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    /**
     * Сохраняет состояние экрана при пересоздании Activity.
     */
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(STATE_LOGIN_MODE, loginMode)
        super.onSaveInstanceState(outState)
    }

    /**
     * Возобновляет WebView и периодическую синхронизацию ленты чата.
     */
    override fun onResume() {
        super.onResume()

        if (::webView.isInitialized) {
            webView.onResume()
        }

        if (::bridge.isInitialized && !loginMode) {
            startRefreshLoop()
        }
    }

    /**
     * Сохраняет cookies сайта и приостанавливает WebView при уходе приложения в фон.
     */
    override fun onPause() {
        stopRefreshLoop()

        if (::webView.isInitialized) {
            CookieManager.getInstance().flush()
            webView.onPause()
        }

        super.onPause()
    }

    /**
     * Возвращает из страницы входа к чату или закрывает приложение.
     */
    @Deprecated("Используется для совместимости с системной кнопкой Назад")
    override fun onBackPressed() {
        if (loginMode) {
            showChatPage()
        } else if (webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }

    /**
     * Останавливает запись, медиаплеер, WebView и фоновые задачи.
     */
    override fun onDestroy() {
        stopRefreshLoop()
        voiceRecorder?.cancel()
        voiceRecorder = null
        releaseAudioPlayer()

        if (::webView.isInitialized) {
            webView.stopLoading()
            webView.destroy()
        }

        imageExecutor.shutdownNow()
        ioExecutor.shutdownNow()

        super.onDestroy()
    }

    private companion object {
        const val REFRESH_INTERVAL_MS = 5000L
        const val SNAPSHOT_DELAY_MS = 650L
        const val SEND_REFRESH_DELAY_MS = 900L

        const val FILE_PICKER_REQUEST_CODE = 1401
        const val RECORD_AUDIO_PERMISSION_REQUEST_CODE = 1402

        const val PICKER_NONE = 0
        const val PICKER_IMAGE = 1
        const val PICKER_AUDIO = 2

        const val MENU_IMAGE = 1
        const val MENU_AUDIO = 2

        const val STATE_LOGIN_MODE = "login_mode"
        const val MAX_MESSAGE_LENGTH = 450
        const val MAX_AUDIO_SIZE_BYTES = 6L * 1024L * 1024L

        val COLOR_HEADER = Color.rgb(32, 99, 109)
        val COLOR_HEADER_DARK = Color.rgb(24, 76, 84)
        val COLOR_HEADER_LIGHT = Color.rgb(45, 119, 128)
        val COLOR_ACCENT = Color.rgb(35, 157, 145)
        val COLOR_ACCENT_DARK = Color.rgb(25, 119, 111)
        val COLOR_BACKGROUND = Color.rgb(239, 244, 246)
        val COLOR_STATUS_BACKGROUND = Color.rgb(247, 250, 251)
        val COLOR_INPUT_BACKGROUND = Color.rgb(245, 248, 249)
        val COLOR_BUTTON_LIGHT = Color.rgb(229, 241, 242)
        val COLOR_OUTGOING_BUBBLE = Color.rgb(220, 246, 229)
        val COLOR_OUTGOING_BORDER = Color.rgb(205, 235, 216)
        val COLOR_BORDER = Color.rgb(226, 232, 235)
        val COLOR_TEXT = Color.rgb(34, 45, 50)
        val COLOR_MUTED = Color.rgb(126, 140, 146)
        val COLOR_NAME = Color.rgb(49, 116, 132)
        val COLOR_REPLY_BACKGROUND = Color.rgb(224, 241, 241)
        val COLOR_RECORD_BACKGROUND = Color.rgb(255, 237, 235)
        val COLOR_RECORD_TEXT = Color.rgb(183, 68, 59)
        val COLOR_IMAGE_PLACEHOLDER = Color.rgb(228, 235, 237)
        val COLOR_AUDIO_BACKGROUND = Color.rgb(236, 245, 245)
    }

    private var isFirstRender = true
}
