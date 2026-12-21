package com.rokkystudio.okgamerchat

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Animatable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.LevelListDrawable
import android.graphics.drawable.Drawable
import android.text.Html
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.style.URLSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.autofill.AutofillManager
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
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Space
import android.widget.TextView
import android.widget.Toast
import android.view.animation.DecelerateInterpolator
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.Collections
import java.util.WeakHashMap
import java.util.regex.Pattern
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Нативный интерфейс чата OKgamer в стиле мобильных мессенджеров.
 *
 * Экран отображает сообщения, профили, изображения и аудиоплееры нативными
 * Android-компонентами. Скрытый WebView хранит сессию OKgamer и вызывает API сайта.
 */
class MainActivity : Activity(), SettingsFragment.Listener {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val imageExecutor: ExecutorService = Executors.newFixedThreadPool(3)
    private val ioExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    private lateinit var bridge: OkgamerBridge
    private lateinit var uploader: OkgamerUploader
    private lateinit var mediaCache: MediaCache

    private lateinit var rootLayout: LinearLayout
    private lateinit var toolbarTitle: TextView
    private lateinit var toolbarLogo: TextView
    private lateinit var toolbarSubtitle: TextView
    private lateinit var accountButton: Button
    private lateinit var cacheSettingsButton: Button

    private lateinit var contentFrame: FrameLayout
    private lateinit var settingsContainer: FrameLayout
    private lateinit var loginContainer: FrameLayout
    private lateinit var chatContent: LinearLayout
    private lateinit var chatListPanel: LinearLayout
    private lateinit var chatListContainer: LinearLayout
    private lateinit var conversationPanel: LinearLayout
    private lateinit var webView: WebView

    private lateinit var statusText: TextView
    private lateinit var chatReadState: ChatReadState
    private lateinit var messagesScroll: ScrollView
    private lateinit var historyLoadButton: TextView
    private lateinit var messagesContainer: LinearLayout

    private lateinit var composerPanel: LinearLayout
    private lateinit var replyPanel: LinearLayout
    private lateinit var replyText: TextView
    private lateinit var recordingPanel: LinearLayout
    private lateinit var recordingText: TextView
    private lateinit var composerInput: EditText
    private lateinit var formattingRow: LinearLayout
    private lateinit var attachmentButton: ImageButton
    private lateinit var microphoneButton: ImageButton
    private lateinit var sendButton: ImageButton
    private lateinit var sendCooldownText: TextView

    private var currentMessages: List<ChatMessage> = emptyList()
    private var allMessages: List<ChatMessage> = emptyList()
    private var currentConversations: List<ChatConversation> = emptyList()
    private var currentConversationKey = GENERAL_CONVERSATION_KEY
    private var currentConversationPeer: String? = null
    private var isConversationOpen = false
    private var isSettingsOpen = false
    private var mediaSettingsRefreshPending = false
    private var historyPage = 1
    private var historyHasMore = false
    private var historyLoadStarted = false
    private var isLoadingHistory = false
    private var isFollowingLatestMessages = true
    private var currentUsername = ""
    private var isAuthenticated = false
    private var loginMode = false
    private var isActivityVisible = false
    private var notificationReceiverRegistered = false
    private var pendingNotificationPeer: String? = null
    private var pendingNotificationMessageId: String? = null
    private var updatingComposer = false
    private var pendingPickerKind = PICKER_NONE
    private var replyAuthor = ""
    private var restoreScreenPending = false
    private var restoreSettingsOpen = false
    private var restoreConversationOpen = false
    private var restoreConversationPeer: String? = null
    private var voiceRecorder: VoiceRecorder? = null
    private var mediaPlayer: MediaPlayer? = null
    private var activeAudioUrl = ""
    private var activeAudioButton: Button? = null
    private var activeAudioCacheLease: MediaCache.Lease? = null
    private var isAudioPreparing = false
    private var refreshTask: Runnable? = null
    private var sendCooldownTask: Runnable? = null
    private var sendCooldownUntilMs = 0L
    private var isMessageSending = false
    private val activeAnimatedDrawables = Collections.newSetFromMap(
        WeakHashMap<Animatable, Boolean>()
    )

    private val syncDisabledReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            stopRefreshLoop()
        }
    }

    /**
     * Создаёт нативный интерфейс, настраивает WebView и загружает данные чата.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        applyWindowAppearance()

        uploader = OkgamerUploader(contentResolver)
        mediaCache = MediaCache(this)
        chatReadState = ChatReadState(this)
        ChatNotificationCenter.createChannels(this)

        if (savedInstanceState == null) {
            ChatNotificationCenter.setSyncEnabled(this, true)
        }

        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(
                syncDisabledReceiver,
                IntentFilter(ChatNotificationCenter.syncDisabledAction()),
                Context.RECEIVER_NOT_EXPORTED
            )
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(
                syncDisabledReceiver,
                IntentFilter(ChatNotificationCenter.syncDisabledAction())
            )
        }
        notificationReceiverRegistered = true

        handleNotificationIntent(intent)

        buildInterface()
        configureWebView()

        bridge = OkgamerBridge(webView)

        if (savedInstanceState != null) {
            loginMode = savedInstanceState.getBoolean(STATE_LOGIN_MODE, false)
            restoreSettingsOpen = savedInstanceState.getBoolean(STATE_SETTINGS_OPEN, false)
            restoreConversationOpen = savedInstanceState.getBoolean(STATE_CONVERSATION_OPEN, false)
            restoreConversationPeer = savedInstanceState.getString(STATE_CONVERSATION_PEER)
            restoreScreenPending = restoreSettingsOpen || restoreConversationOpen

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

        settingsContainer = FrameLayout(this).apply {
            id = R.id.settings_container
            visibility = View.GONE
        }

        contentFrame.addView(
            settingsContainer,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        loginContainer = FrameLayout(this).apply {
            visibility = View.GONE
        }

        contentFrame.addView(
            loginContainer,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        buildLoginContent()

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
     * Создаёт адаптивную нативную форму входа с фоновым изображением Sonic.
     */
    private fun buildLoginContent() {
        val wallpaper = ImageView(this).apply {
            setImageResource(R.drawable.sonic_login_background)
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = null
        }

        loginContainer.addView(
            wallpaper,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    /**
     * Создаёт верхнюю панель списка диалогов и открытой переписки.
     */
    private fun buildToolbar() {
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(8), dp(10), dp(8))
            setBackgroundColor(COLOR_HEADER)
            elevation = dp(3).toFloat()
        }

        toolbarLogo = TextView(this).apply {
            text = "🕹"
            textSize = 23f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = circleDrawable(COLOR_ACCENT)
            contentDescription = "OKGamerChat"
            isClickable = false
        }

        toolbar.addView(
            toolbarLogo,
            LinearLayout.LayoutParams(dp(42), dp(42)).apply {
                marginEnd = dp(11)
            }
        )

        val titleColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }

        toolbarTitle = TextView(this).apply {
            text = "Чаты"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }

        toolbarSubtitle = TextView(this).apply {
            text = "Подключение к OKgamer…"
            textSize = 12f
            setTextColor(Color.rgb(207, 229, 231))
            maxLines = 1
        }

        titleColumn.addView(toolbarTitle)
        titleColumn.addView(toolbarSubtitle)

        toolbar.addView(
            titleColumn,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        cacheSettingsButton = toolbarButton("Настройки", COLOR_HEADER_LIGHT) {
            showSettingsPage()
        }

        accountButton = toolbarButton("Войти", COLOR_HEADER_LIGHT) {
            toggleLoginPage()
        }

        toolbar.addView(
            cacheSettingsButton,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42)).apply {
                marginEnd = dp(6)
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
     * Создаёт список диалогов и область сообщений выбранной переписки.
     */
    private fun buildChatContent() {
        chatListPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(COLOR_BACKGROUND)
        }

        val chatListScroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            background = chatWallpaperDrawable()
        }

        chatListContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(8))
        }

        chatListScroll.addView(
            chatListContainer,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        chatListPanel.addView(
            chatListScroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        conversationPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(COLOR_BACKGROUND)
            visibility = View.GONE
        }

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

        conversationPanel.addView(
            statusRow,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        historyLoadButton = TextView(this).apply {
            text = "Загрузить предыдущие сообщения"
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(COLOR_ACCENT_DARK)
            setPadding(dp(12), dp(9), dp(12), dp(9))
            visibility = View.GONE
            setOnClickListener {
                loadOlderHistory()
            }
        }

        conversationPanel.addView(
            historyLoadButton,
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
            background = chatWallpaperDrawable()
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

        conversationPanel.addView(
            messagesScroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        messagesScroll.setOnScrollChangeListener { _, scrollY, _, oldScrollY, _ ->
            if (scrollY < oldScrollY) {
                isFollowingLatestMessages = false
            } else if (scrollY + messagesScroll.height >= messagesContainer.height - dp(BOTTOM_FOLLOW_THRESHOLD_DP)) {
                isFollowingLatestMessages = true
            }

            if (scrollY <= dp(28) && scrollY < oldScrollY) {
                loadOlderHistory()
            }
        }

        buildComposer()

        chatContent.addView(
            chatListPanel,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        chatContent.addView(
            conversationPanel,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )
    }

    /**
     * Создаёт панель ответов, статуса записи, выбора вложений и отправки сообщения.
     */
    private fun buildComposer() {
        composerPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = roundedDrawable(COLOR_BACKGROUND, 0, COLOR_BORDER, 1)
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

        sendCooldownText = TextView(this).apply {
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(COLOR_MUTED)
            visibility = View.GONE
            setPadding(dp(4), dp(3), dp(4), dp(6))
        }

        composerPanel.addView(
            sendCooldownText,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        formattingRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        listOf(
            Triple("B", "[b]", "[/b]"),
            Triple("I", "[i]", "[/i]"),
            Triple("U", "[u]", "[/u]"),
            Triple("S", "[s]", "[/s]"),
            Triple("Цитата", "[quote]", "[/quote]"),
            Triple("Ссылка", "[url]", "[/url]")
        ).forEach { (label, openingTag, closingTag) ->
            val action = TextView(this).apply {
                text = label
                textSize = if (label.length > 1) 12f else 15f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(COLOR_ACCENT_DARK)
                background = roundedDrawable(COLOR_BUTTON_LIGHT, 8)
                setPadding(dp(11), dp(7), dp(11), dp(7))
                setOnClickListener {
                    applyComposerFormat(openingTag, closingTag)
                }
            }

            formattingRow.addView(
                action,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    dp(34)
                ).apply {
                    marginEnd = dp(6)
                }
            )
        }

        val formattingScroll = android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(
                formattingRow,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        composerPanel.addView(
            formattingScroll,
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

        attachmentButton = roundIconButton(
            R.drawable.ic_add_24,
            "Добавить вложение",
            COLOR_BUTTON_LIGHT,
            COLOR_ACCENT_DARK
        ) {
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

        microphoneButton = roundIconButton(
            R.drawable.ic_mic_24,
            "Записать голосовое сообщение",
            COLOR_BUTTON_LIGHT,
            COLOR_ACCENT_DARK
        ) {
            toggleVoiceRecording()
        }

        composerRow.addView(
            microphoneButton,
            LinearLayout.LayoutParams(dp(42), dp(42)).apply {
                marginEnd = dp(7)
            }
        )

        sendButton = roundIconButton(
            R.drawable.ic_send_24,
            "Отправить сообщение",
            COLOR_ACCENT,
            Color.WHITE
        ) {
            sendCurrentMessage()
        }

        composerRow.addView(
            sendButton,
            LinearLayout.LayoutParams(dp(42), dp(42))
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

        conversationPanel.addView(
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
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_YES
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
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    getSystemService(AutofillManager::class.java)?.commit()
                                }

                                showChatPage()
                            } else {
                                if (loginMode && url.contains(LOGIN_PAGE_PATH)) {
                                    showLoginPage()
                                }

                                updateAccountStatus()
                                if (!loginMode) {
                                    startRefreshLoop()
                                }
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

        if (!isActivityVisible ||
            loginMode ||
            !ChatNotificationCenter.isSyncEnabled(this) ||
            !::bridge.isInitialized
        ) {
            return
        }

        refreshTask = object : Runnable {
            override fun run() {
                if (isActivityVisible &&
                    !loginMode &&
                    ChatNotificationCenter.isSyncEnabled(this@MainActivity) &&
                    ::bridge.isInitialized
                ) {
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
        if (!::bridge.isInitialized ||
            loginMode ||
            !ChatNotificationCenter.isSyncEnabled(this)
        ) {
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
     * Применяет снимок общей ленты, обновляет счётчики непрочитанного и активный диалог.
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

        allMessages = mergeMessages(allMessages, snapshot.messages)
        processUnreadMessages(snapshot.messages)
        updateChatList()
        restoreSavedScreen()
        openPendingNotificationConversation()

        if (isConversationOpen && !isSettingsOpen) {
            val visibleMessages = messagesForConversation(currentConversationKey)
            if (visibleMessages != currentMessages) {
                renderMessages(visibleMessages)
            }

            markConversationAsRead(currentConversationKey)
            updateChatList()
        }

        if (!historyLoadStarted) {
            loadInitialHistory()
        }
    }

    /**
     * Загружает первую страницу истории и объединяет её с автоматически обновляемой лентой.
     */
    private fun loadInitialHistory() {
        if (historyLoadStarted || isLoadingHistory || !::bridge.isInitialized) {
            return
        }

        historyLoadStarted = true
        isLoadingHistory = true

        bridge.loadHistoryPage(1) { page ->
            runOnUiThread {
                isLoadingHistory = false

                if (page == null) {
                    historyLoadStarted = false
                    return@runOnUiThread
                }

                historyPage = page.page
                historyHasMore = page.hasMore && historyPage < MAX_HISTORY_PAGES
                historyLoadButton.visibility = if (historyHasMore) View.VISIBLE else View.GONE
                allMessages = mergeMessages(allMessages, page.messages)
                processUnreadMessages(page.messages)
                updateChatList()

                if (isConversationOpen && !isSettingsOpen) {
                    renderMessages(
                        messagesForConversation(currentConversationKey),
                        animateNewMessages = false
                    )
                    markConversationAsRead(currentConversationKey)
                    updateChatList()
                }

                pendingNotificationMessageId?.let(::scrollToMessage)
            }
        }
    }

    /**
     * Загружает следующую более старую страницу, когда пользователь достигает верхней границы ленты.
     */
    private fun loadOlderHistory() {
        if (!isConversationOpen || isLoadingHistory || !historyHasMore ||
            historyPage >= MAX_HISTORY_PAGES) {
            return
        }

        isLoadingHistory = true
        historyLoadButton.isEnabled = false
        historyLoadButton.text = "Загружаю историю…"
        statusText.text = "Загружаю историю сообщений…"

        val nextPage = historyPage + 1
        bridge.loadHistoryPage(nextPage) { page ->
            runOnUiThread {
                isLoadingHistory = false

                if (page == null) {
                    statusText.text = "Не удалось загрузить историю"
                    historyLoadButton.isEnabled = true
                    historyLoadButton.text = "Загрузить предыдущие сообщения"
                    Toast.makeText(
                        this,
                        "Не удалось загрузить старые сообщения",
                        Toast.LENGTH_SHORT
                    ).show()
                    return@runOnUiThread
                }

                historyPage = page.page
                historyHasMore = page.hasMore && historyPage < MAX_HISTORY_PAGES
                historyLoadButton.isEnabled = true
                historyLoadButton.text = "Загрузить предыдущие сообщения"
                historyLoadButton.visibility = if (historyHasMore) View.VISIBLE else View.GONE
                allMessages = mergeMessages(allMessages, page.messages)
                processUnreadMessages(page.messages)
                updateChatList()
                renderMessages(
                    messagesForConversation(currentConversationKey),
                    animateNewMessages = false
                )
                markConversationAsRead(currentConversationKey)
                updateChatList()
                pendingNotificationMessageId?.let(::scrollToMessage)

                statusText.text = if (historyHasMore) {
                    "История сообщений · страница $historyPage"
                } else {
                    "Загружены последние $MAX_HISTORY_PAGES страниц истории"
                }
            }
        }
    }

    /**
     * Объединяет сообщения по идентификатору сайта и возвращает ограниченное хронологическое окно.
     */
    private fun mergeMessages(
        existing: List<ChatMessage>,
        incoming: List<ChatMessage>
    ): List<ChatMessage> {
        val messagesById = LinkedHashMap<String, ChatMessage>()

        existing.forEachIndexed { index, message ->
            val key = message.id.ifBlank {
                "legacy:$index:${message.author}:${message.time}"
            }
            messagesById[key] = message
        }

        incoming.forEachIndexed { index, message ->
            val key = message.id.ifBlank {
                "legacy:$index:${message.author}:${message.time}"
            }
            messagesById[key] = message
        }

        return messagesById.values
            .sortedBy(::messageOrder)
            .takeLast(MAX_HISTORY_MESSAGES)
    }

        /**
     * Обновляет сообщения диалога, последовательно показывает новые строки и сохраняет позицию просмотра.
     */
    private fun renderMessages(
        messages: List<ChatMessage>,
        animateNewMessages: Boolean = true,
        preserveScrollY: Int? = null
    ) {
        val wasAtBottom = preserveScrollY == null && (
            isFirstRender ||
                messagesScroll.scrollY + messagesScroll.height >=
                messagesContainer.height - dp(120)
            )
        if (preserveScrollY == null) {
            isFollowingLatestMessages = wasAtBottom
        }

        val previousScrollY = preserveScrollY ?: messagesScroll.scrollY
        val anchorView = if (preserveScrollY == null) {
            (0 until messagesContainer.childCount)
                .asSequence()
                .map(messagesContainer::getChildAt)
                .firstOrNull { it.bottom > previousScrollY }
        } else {
            null
        }
        val anchorKey = anchorView?.tag as? String
        val anchorOffset = anchorView?.top?.minus(previousScrollY) ?: 0

        fun messageKey(index: Int, message: ChatMessage): String {
            return message.id.ifBlank {
                "message:$index:${message.author}:${message.time}"
            }
        }

        val previousMessages = currentMessages.mapIndexed { index, message ->
            messageKey(index, message) to message
        }.toMap()
        val keyedMessages = messages.mapIndexed { index, message ->
            messageKey(index, message) to message
        }
        val nextKeys = keyedMessages.mapTo(HashSet()) { it.first }
        val newRows = ArrayList<Pair<Int, View>>()

        for (index in messagesContainer.childCount - 1 downTo 0) {
            val child = messagesContainer.getChildAt(index)
            val key = child.tag as? String

            if (key == null || key !in nextKeys) {
                messagesContainer.removeViewAt(index)
            }
        }

        if (messages.isEmpty()) {
            if (messagesContainer.childCount == 0) {
                messagesContainer.addView(createEmptyState())
            }
        } else {
            keyedMessages.forEachIndexed { index, (key, message) ->
                var row = messagesContainer.findViewWithTag<View>(key)
                val isNewMessage = previousMessages[key] == null

                if (row == null || previousMessages[key] != message) {
                    if (row != null) {
                        messagesContainer.removeView(row)
                    }

                    row = buildMessageRow(message).apply {
                        tag = key
                    }

                    if (isNewMessage && animateNewMessages && !isFirstRender) {
                        row.alpha = 0f
                        row.translationY = dp(12).toFloat()
                        newRows.add(index to row)
                    } else {
                        messagesContainer.addView(
                            row,
                            index.coerceAtMost(messagesContainer.childCount)
                        )
                    }
                }

                if (messagesContainer.indexOfChild(row) >= 0) {
                    val currentIndex = messagesContainer.indexOfChild(row)
                    if (currentIndex != index) {
                        messagesContainer.removeView(row)
                        messagesContainer.addView(
                            row,
                            index.coerceAtMost(messagesContainer.childCount)
                        )
                    }
                }
            }
        }

        currentMessages = messages
        isFirstRender = false

        messagesScroll.post {
            if (preserveScrollY != null) {
                messagesScroll.scrollTo(0, preserveScrollY)
                return@post
            }

            if (wasAtBottom) {
                messagesScroll.post {
                    if (newRows.isEmpty()) {
                        messagesScroll.smoothScrollTo(0, messagesContainer.height)
                    } else {
                        newRows.forEachIndexed { animationIndex, (position, row) ->
                            val targetIndex = position.coerceAtMost(messagesContainer.childCount)
                            messagesContainer.addView(row, targetIndex)

                            row.animate()
                                .alpha(1f)
                                .translationY(0f)
                                .setStartDelay(animationIndex * MESSAGE_INSERT_INTERVAL_MS)
                                .setDuration(MESSAGE_INSERT_ANIMATION_MS)
                                .setInterpolator(DecelerateInterpolator())
                                .withEndAction {
                                    if (isFollowingLatestMessages) {
                                        val targetScrollY = (
                                            row.bottom - messagesScroll.height + dp(20)
                                            ).coerceAtLeast(0)
                                        messagesScroll.smoothScrollTo(0, targetScrollY)
                                    }
                                }
                                .start()
                        }
                    }
                }
            } else {
                val currentAnchor = anchorKey?.let {
                    messagesContainer.findViewWithTag<View>(it)
                }

                if (currentAnchor != null) {
                    messagesScroll.scrollTo(
                        0,
                        (currentAnchor.top - anchorOffset).coerceAtLeast(0)
                    )
                } else {
                    messagesScroll.scrollTo(0, previousScrollY)
                }

                newRows.forEachIndexed { animationIndex, (position, row) ->
                    val targetIndex = position.coerceAtMost(messagesContainer.childCount)
                    messagesContainer.addView(row, targetIndex)
                    row.animate()
                        .alpha(1f)
                        .translationY(0f)
                        .setStartDelay(animationIndex * MESSAGE_INSERT_INTERVAL_MS)
                        .setDuration(MESSAGE_INSERT_ANIMATION_MS)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                }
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
     * Добавляет кликабельные ссылки к URL в тексте, сохраняя ссылки из HTML-разметки.
     *
     * @param text Содержимое сообщения после преобразования HTML.
     * @return Текст с URLSpan для адресов, которые ещё не имеют ссылки.
     */
    private fun linkifyMessageText(text: CharSequence): CharSequence {
        val result = SpannableString(text)
        val matcher = MESSAGE_URL_PATTERN.matcher(result)

        while (matcher.find()) {
            val start = matcher.start()
            val end = matcher.end()
            val existingLinks = result.getSpans(start, end, URLSpan::class.java)

            if (existingLinks.isEmpty()) {
                val url = result.subSequence(start, end).toString()
                result.setSpan(
                    URLSpan(url),
                    start,
                    end,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }

        return result
    }

    /**
     * Преобразует цветовые CSS-span сайта в HTML-теги, поддерживаемые Android Html.fromHtml.
     *
     * @param html Исходная HTML-разметка содержимого сообщения.
     * @return HTML с сохранённым цветом текста и остальными тегами сообщения.
     */
    private fun normalizeChatHtml(html: String): String {
        val coloredSpan = Regex(
            """<span\b[^>]*style=["'][^"']*color\s*:\s*(#[0-9a-fA-F]{3,8})[^"']*["'][^>]*>(.*?)</span>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )

        return coloredSpan.replace(html) { match ->
            "<font color=\"${match.groupValues[1]}\">${match.groupValues[2]}</font>"
        }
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
            val isPrivateMessage = currentConversationPeer?.let { peer ->
                if (message.isOwn) {
                    message.replyTo.equals(peer, ignoreCase = true)
                } else {
                    message.replyTo.equals(currentUsername, ignoreCase = true)
                }
            } ?: false

            val bubbleColor = when {
                isPrivateMessage -> COLOR_PRIVATE_BUBBLE
                message.isOwn -> COLOR_OUTGOING_BUBBLE
                else -> palette.incomingBubble
            }
            val borderColor = when {
                isPrivateMessage -> COLOR_PRIVATE_BORDER
                message.isOwn -> COLOR_OUTGOING_BORDER
                else -> COLOR_BORDER
            }

            background = messageBubbleDrawable(
                color = bubbleColor,
                borderColor = borderColor,
                isOutgoing = message.isOwn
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

        if (message.text.isNotBlank() || message.html.isNotBlank()) {
            val body = TextView(this)
            body.text = linkifyMessageText(
                if (message.html.isNotBlank()) {
                    Html.fromHtml(
                        normalizeChatHtml(message.html),
                        Html.FROM_HTML_MODE_COMPACT,
                        Html.ImageGetter { source ->
                            createInlineImageDrawable(source, body)
                        },
                        null
                    )
                } else {
                    message.text
                }
            )
            body.textSize = 15f
            body.setTextColor(COLOR_TEXT)
            body.setLinkTextColor(COLOR_NAME)
            body.setLineSpacing(dp(2).toFloat(), 1f)
            body.linksClickable = true
            body.movementMethod = android.text.method.LinkMovementMethod.getInstance()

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
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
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
            visibility = if (message.isOwn) View.GONE else View.VISIBLE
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
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = roundedDrawable(COLOR_IMAGE_PLACEHOLDER, 10)
            clipToOutline = true
            tag = imageUrl
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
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
     * Загружает статичное или анимированное изображение из кеша либо сайта.
     */
    private fun loadRemoteImage(url: String, target: ImageView) {
        imageExecutor.execute {
            val cachedLease = mediaCache.acquire(url)
            val drawable = try {
                if (cachedLease != null) {
                    decodeMediaDrawable(cachedLease.file) {
                        target.invalidate()
                    }
                } else {
                    val content = downloadRemoteBytes(url, MAX_IMAGE_DOWNLOAD_BYTES)
                    if (content != null) {
                        val cachedFile = mediaCache.put(url, content)
                        if (cachedFile != null) {
                            decodeMediaDrawable(cachedFile) {
                                target.invalidate()
                            }
                        } else {
                            val bitmap = BitmapFactory.decodeByteArray(content, 0, content.size)
                            bitmap?.let { BitmapDrawable(resources, it) }
                        }
                    } else {
                        null
                    }
                }
            } catch (exception: Exception) {
                null
            } finally {
                cachedLease?.close()
            }

            if (drawable != null) {
                mainHandler.post {
                    if (target.tag == url) {
                        if (target.adjustViewBounds) {
                            target.layoutParams?.let { imageLayoutParams ->
                                val naturalWidth = drawable.intrinsicWidth.takeIf { it > 0 }
                                    ?: dp(1)
                                val naturalHeight = drawable.intrinsicHeight.takeIf { it > 0 }
                                    ?: dp(1)
                                val maximumWidth =
                                    (resources.displayMetrics.widthPixels * 0.78f).toInt() - dp(24)
                                val maximumHeight = dp(MAX_IMAGE_PREVIEW_HEIGHT_DP)
                                val scale = minOf(
                                    1f,
                                    maximumWidth.toFloat() / naturalWidth,
                                    maximumHeight.toFloat() / naturalHeight
                                )

                                imageLayoutParams.width =
                                    (naturalWidth * scale).toInt().coerceAtLeast(1)
                                imageLayoutParams.height =
                                    (naturalHeight * scale).toInt().coerceAtLeast(1)
                                target.layoutParams = imageLayoutParams
                            }
                        }

                        target.setImageDrawable(drawable)
                        startDrawableAnimation(drawable)
                    }
                }
            }
        }
    }

    /**
     * Создаёт inline-изображение смайла с компактными границами и асинхронной загрузкой.
     */
    private fun createInlineImageDrawable(source: String, target: TextView): Drawable {
        val url = source.trim()
        val result = LevelListDrawable()
        val placeholder = ColorDrawable(Color.TRANSPARENT)
        val placeholderSize = dp(INLINE_EMOJI_SIZE_DP)

        placeholder.setBounds(0, 0, placeholderSize, placeholderSize)
        result.addLevel(0, 0, placeholder)
        result.setBounds(0, 0, placeholderSize, placeholderSize)

        imageExecutor.execute {
            val cachedLease = mediaCache.acquire(url)
            val drawable = try {
                if (cachedLease != null) {
                    decodeMediaDrawable(cachedLease.file) {
                        target.invalidate()
                    }
                } else {
                    val content = downloadRemoteBytes(url, MAX_INLINE_IMAGE_DOWNLOAD_BYTES)
                    if (content != null) {
                        val cachedFile = mediaCache.put(url, content)
                        if (cachedFile != null) {
                            decodeMediaDrawable(cachedFile) {
                                target.invalidate()
                            }
                        } else {
                            val bitmap = BitmapFactory.decodeByteArray(content, 0, content.size)
                            bitmap?.let { BitmapDrawable(resources, it) }
                        }
                    } else {
                        null
                    }
                }
            } catch (exception: Exception) {
                null
            } finally {
                cachedLease?.close()
            }

            if (drawable != null) {
                mainHandler.post {
                    val naturalWidth = drawable.intrinsicWidth.takeIf { it > 0 } ?: placeholderSize
                    val naturalHeight = drawable.intrinsicHeight.takeIf { it > 0 } ?: placeholderSize
                    val maximumSize = dp(MAX_INLINE_IMAGE_SIZE_DP).toFloat()
                    val scale = minOf(
                        1f,
                        maximumSize / naturalWidth,
                        maximumSize / naturalHeight
                    )
                    val width = (naturalWidth * scale).toInt().coerceAtLeast(dp(12))
                    val height = (naturalHeight * scale).toInt().coerceAtLeast(dp(12))

                    drawable.setBounds(0, 0, width, height)
                    result.addLevel(1, 1, drawable)
                    result.level = 1
                    result.setBounds(0, 0, width, height)
                    startDrawableAnimation(drawable)
                    target.invalidate()
                }
            }
        }

        return result
    }

        /**
     * Декодирует GIF и другие изображения с учётом текущей настройки анимации.
     */
    private fun decodeMediaDrawable(
        file: java.io.File,
        onInvalidate: (() -> Unit)? = null
    ): Drawable? {
        val animationsEnabled = mediaCache.areAnimationsEnabled()
        val isGif = file.inputStream().buffered().use { input ->
            val header = ByteArray(GIF_HEADER_SIZE)
            var readBytes = 0

            while (readBytes < header.size) {
                val count = input.read(header, readBytes, header.size - readBytes)
                if (count < 0) {
                    break
                }
                readBytes += count
            }

            readBytes == GIF_HEADER_SIZE &&
                header.toString(Charsets.US_ASCII).startsWith("GIF8")
        }

        if (isGif && animationsEnabled) {
            val movie = file.inputStream().use { input ->
                android.graphics.Movie.decodeStream(input)
            }

            if (movie != null) {
                return AnimatedGifDrawable(movie, onInvalidate)
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && animationsEnabled) {
            try {
                val drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(file))
                if (drawable is AnimatedImageDrawable) {
                    drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                }
                return drawable
            } catch (exception: Exception) {
            }
        }

        val bitmap = BitmapFactory.decodeFile(file.absolutePath) ?: return null
        return BitmapDrawable(resources, bitmap)
    }
    /**
     * Запускает анимированное изображение, если воспроизведение анимации включено в настройках.
     */
    private fun startDrawableAnimation(drawable: Drawable) {
        val animation = drawable as? Animatable ?: return
        if (mediaCache.areAnimationsEnabled()) {
            activeAnimatedDrawables.add(animation)
            animation.start()
        } else {
            animation.stop()
        }
    }
    /**
     * Загружает содержимое URL с cookies текущей сессии и ограничением объёма ответа.
     */
    private fun downloadRemoteBytes(url: String, maxBytes: Long): ByteArray? {
        var connection: HttpURLConnection? = null

        return try {
            connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 10000
            connection.readTimeout = 20000
            connection.setRequestProperty("Accept", "*/*")
            CookieManager.getInstance().getCookie(url)?.let {
                connection.setRequestProperty("Cookie", it)
            }

            if (connection.responseCode !in 200..299) {
                return null
            }

            val output = java.io.ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(8192)
                var totalBytes = 0L

                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) {
                        break
                    }

                    totalBytes += count
                    if (totalBytes > maxBytes) {
                        return null
                    }

                    output.write(buffer, 0, count)
                }
            }

            output.toByteArray()
        } catch (exception: Exception) {
            null
        } finally {
            connection?.disconnect()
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
     * Воспроизводит аудиофайл из дискового кеша или загружает его перед локальным воспроизведением.
     */
    private fun toggleAudioPlayback(url: String, button: Button) {
        if (activeAudioUrl == url && mediaPlayer != null) {
            if (isAudioPreparing) {
                return
            }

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
        isAudioPreparing = true
        button.text = "…"

        val headers = HashMap<String, String>()
        CookieManager.getInstance().getCookie(url)?.let {
            headers["Cookie"] = it
        }

        imageExecutor.execute {
            val lease = mediaCache.acquire(url) ?: run {
                val content = downloadRemoteBytes(url, MAX_AUDIO_DOWNLOAD_BYTES)
                if (content != null) {
                    mediaCache.put(url, content)
                }
                mediaCache.acquire(url)
            }

            runOnUiThread {
                if (mediaPlayer !== player) {
                    lease?.close()
                    return@runOnUiThread
                }

                activeAudioCacheLease = lease

                try {
                    if (lease != null) {
                        player.setDataSource(lease.file.absolutePath)
                    } else {
                        player.setDataSource(this, Uri.parse(url), headers)
                    }

                    player.setOnPreparedListener {
                        isAudioPreparing = false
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
                        Toast.makeText(
                            this,
                            "Не удалось воспроизвести аудио",
                            Toast.LENGTH_SHORT
                        ).show()
                        true
                    }
                    player.prepareAsync()
                } catch (exception: Exception) {
                    button.text = "▶"
                    releaseAudioPlayer()
                    Toast.makeText(this, "Не удалось открыть аудио", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    /**
     * Останавливает аудиоплеер и освобождает активную ссылку на кешированный файл.
     */
    private fun releaseAudioPlayer() {
        isAudioPreparing = false

        try {
            mediaPlayer?.stop()
        } catch (exception: IllegalStateException) {
            // Player can already be stopped or released.
        }

        mediaPlayer?.release()
        mediaPlayer = null
        activeAudioCacheLease?.close()
        activeAudioCacheLease = null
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
     * Отправляет сообщение через iChat и сохраняет черновик до подтверждения сервером.
     */
    private fun sendCurrentMessage() {
        val text = composerInput.text.toString()

        if (text.isBlank() || isMessageSending ||
            sendCooldownUntilMs > SystemClock.elapsedRealtime()) {
            return
        }

        if (!isAuthenticated) {
            showLoginPage()
            return
        }

        isMessageSending = true
        composerInput.isEnabled = false
        updateSendButton()

        val messageTarget = replyAuthor.ifBlank { currentConversationPeer.orEmpty() }
        bridge.sendMessage(text, messageTarget) { result ->
            runOnUiThread {
                isMessageSending = false
                composerInput.isEnabled = true

                when (result.status) {
                    "sent" -> {
                        if (composerInput.text.toString() == text) {
                            setComposerValue("")
                        }

                        clearReply()
                        hideKeyboard()
                        startSendCooldown(DEFAULT_SEND_COOLDOWN_SECONDS)
                        mainHandler.postDelayed({
                            refreshChat()
                        }, SEND_REFRESH_DELAY_MS)
                    }

                    "rejected" -> {
                        val cooldown = result.retryAfterSeconds
                            .takeIf { it > 0L }
                            ?: DEFAULT_SEND_COOLDOWN_SECONDS

                        startSendCooldown(cooldown)
                        Toast.makeText(
                            this,
                            result.message.ifBlank { "Сайт отклонил отправку. Текст сохранён." },
                            Toast.LENGTH_LONG
                        ).show()
                    }

                    "uncertain", "network_error" -> {
                        startSendCooldown(DEFAULT_SEND_COOLDOWN_SECONDS)
                        mainHandler.postDelayed({
                            refreshChat()
                        }, SEND_REFRESH_DELAY_MS)
                        Toast.makeText(
                            this,
                            result.message.ifBlank {
                                "Отправка не подтверждена. Текст сохранён; проверьте ленту перед повтором."
                            },
                            Toast.LENGTH_LONG
                        ).show()
                    }

                    else -> {
                        Toast.makeText(
                            this,
                            result.message.ifBlank { "Редактор чата ещё не готов" },
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }

                updateSendButton()
            }
        }
    }

    /**
     * Строит список диалогов из общей ленты, закрепляя общий чат и сортируя переписки по последнему сообщению.
     */
    private fun buildConversations(): List<ChatConversation> {
        val generalConversation = ChatConversation(
            key = GENERAL_CONVERSATION_KEY,
            title = "Общий чат",
            peer = null,
            messages = allMessages,
            lastMessage = allMessages.maxByOrNull(::messageOrder),
            unreadCount = unreadCount(GENERAL_CONVERSATION_KEY),
            isGeneral = true
        )

        val peers = LinkedHashMap<String, String>()
        allMessages.forEach { message ->
            val peer = if (message.isOwn) message.replyTo else message.author

            if (peer.isNotBlank() && !peer.equals(currentUsername, ignoreCase = true)) {
                peers.putIfAbsent(conversationKey(peer), peer)
            }
        }

        val privateConversations = peers.map { (key, peer) ->
            val messages = allMessages.filter { message ->
                isMessageInConversation(message, peer)
            }

            ChatConversation(
                key = key,
                title = peer,
                peer = peer,
                messages = messages,
                lastMessage = messages.maxByOrNull(::messageOrder),
                unreadCount = unreadCount(key),
                isGeneral = false
            )
        }.sortedWith(
            compareByDescending<ChatConversation> {
                it.lastMessage?.let(::messageOrder) ?: 0L
            }.thenBy { it.title.lowercase(Locale.ROOT) }
        )

        return listOf(generalConversation) + privateConversations
    }

        /**
     * Анимирует изменение порядка диалогов и обновляет их превью и непрочитанные счётчики.
     */
    private fun updateChatList() {
        if (!::chatListContainer.isInitialized) {
            return
        }

        val conversations = buildConversations()
        if (conversations != currentConversations) {
            TransitionManager.beginDelayedTransition(
                chatListContainer,
                AutoTransition().apply {
                    duration = CHAT_LIST_ANIMATION_MS
                    interpolator = DecelerateInterpolator()
                }
            )

            val existingRows = HashMap<String, View>()
            for (index in 0 until chatListContainer.childCount) {
                val row = chatListContainer.getChildAt(index)
                val key = row.tag as? String ?: continue
                existingRows[key] = row
            }

            val nextKeys = conversations.mapTo(HashSet()) { it.key }

            for (index in chatListContainer.childCount - 1 downTo 0) {
                val row = chatListContainer.getChildAt(index)
                val key = row.tag as? String

                if (key == null || key !in nextKeys) {
                    chatListContainer.removeViewAt(index)
                }
            }

            conversations.forEachIndexed { index, conversation ->
                val row = existingRows[conversation.key]
                    ?: buildConversationRow(conversation)

                updateConversationRow(row, conversation)

                if (row.parent !== chatListContainer) {
                    chatListContainer.addView(
                        row,
                        index.coerceAtMost(chatListContainer.childCount)
                    )
                } else {
                    val currentIndex = chatListContainer.indexOfChild(row)
                    if (currentIndex != index) {
                        chatListContainer.removeView(row)
                        chatListContainer.addView(
                            row,
                            index.coerceAtMost(chatListContainer.childCount)
                        )
                    }
                }
            }

            currentConversations = conversations
        }

        if (!isConversationOpen && !isSettingsOpen) {
            val dialogCount = conversations.size
            toolbarTitle.text = "Чаты"
            toolbarSubtitle.text = when {
                isAuthenticated && currentUsername.isNotBlank() ->
                    "$currentUsername · $dialogCount диалогов"
                isAuthenticated -> "$dialogCount диалогов"
                else -> "Общий чат · требуется вход для отправки"
            }
        }
    }

    /**
     * Создаёт строку диалога с аватаром, превью сообщения, временем и счётчиком непрочитанного.
     */
    private fun buildConversationRow(conversation: ChatConversation): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(16), dp(10))
            minimumHeight = dp(76)
            setBackgroundColor(COLOR_STATUS_BACKGROUND)
            isClickable = true
            isFocusable = true
            tag = conversation.key
        }

        val avatarMessage = conversation.peer?.let { peer ->
            conversation.messages.lastOrNull {
                !it.isOwn && it.author.equals(peer, ignoreCase = true)
            } ?: conversation.lastMessage
        } ?: conversation.lastMessage

        row.addView(
            createAvatar(
                conversation.peer ?: "OKGAMER",
                avatarMessage?.avatarUrl.orEmpty(),
                52
            ),
            LinearLayout.LayoutParams(dp(52), dp(52)).apply {
                marginEnd = dp(12)
            }
        )

        val textColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(COLOR_TEXT)
            maxLines = 1
        }

        val preview = TextView(this).apply {
            textSize = 13f
            setTextColor(COLOR_MUTED)
            maxLines = 1
        }

        textColumn.addView(title)
        textColumn.addView(
            preview,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(4)
            }
        )

        row.addView(
            textColumn,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        val metadataColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }

        val time = TextView(this).apply {
            textSize = 11f
            setTextColor(COLOR_MUTED)
        }

        metadataColumn.addView(time)
        row.addView(
            metadataColumn,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        updateConversationRow(row, conversation)
        return row
    }

    /**
     * Применяет актуальные данные диалога к существующей строке списка без пересоздания её представлений.
     */
    private fun updateConversationRow(row: View, conversation: ChatConversation) {
        row.tag = conversation.key
        row.setOnClickListener {
            openConversation(conversation)
        }

        val rowContainer = row as ViewGroup
        val textColumn = rowContainer.getChildAt(1) as LinearLayout
        val title = textColumn.getChildAt(0) as TextView
        val preview = textColumn.getChildAt(1) as TextView
        title.text = conversation.title
        preview.text = conversation.lastMessage?.let(::conversationPreview)
            ?: if (conversation.isGeneral) "Сообщения общей ленты" else "Переписка в общем чате"

        val metadataColumn = rowContainer.getChildAt(2) as LinearLayout
        val time = metadataColumn.getChildAt(0) as TextView
        time.text = conversation.lastMessage?.time.orEmpty()

        val unreadBadge = metadataColumn.getChildAt(1) as? TextView
        if (conversation.unreadCount > 0) {
            val badge = unreadBadge ?: TextView(this).apply {
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                background = roundedDrawable(COLOR_ACCENT, 14)
                minWidth = dp(22)
                minHeight = dp(22)
                setPadding(dp(5), 0, dp(5), 0)
            }

            badge.text = if (conversation.unreadCount > 99) {
                "99+"
            } else {
                conversation.unreadCount.toString()
            }

            if (badge.parent == null) {
                metadataColumn.addView(
                    badge,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        dp(22)
                    ).apply {
                        topMargin = dp(5)
                    }
                )
            }
        } else if (unreadBadge != null) {
            metadataColumn.removeView(unreadBadge)
        }
    }

    /**
     * Формирует короткое превью сообщения для списка диалогов без префикса адресата.
     */
    private fun conversationPreview(message: ChatMessage): String {
        val body = if (message.replyTo.isNotBlank()) {
            message.text.removePrefix(message.replyTo + ",").trim()
        } else {
            message.text.trim()
        }
        val prefix = if (message.isOwn) "Вы: " else message.author + ": "
        return prefix + body.replace('\n', ' ')
    }

    /**
     * Открывает общий или персональный диалог и отмечает его сообщения просмотренными.
     */
    private fun openConversation(conversation: ChatConversation) {
        currentConversationKey = conversation.key
        currentConversationPeer = conversation.peer
        isConversationOpen = true

        chatListPanel.visibility = View.GONE
        conversationPanel.visibility = View.VISIBLE

        toolbarLogo.text = "‹"
        toolbarLogo.isClickable = true
        toolbarLogo.setOnClickListener {
            showConversationList()
        }

        toolbarTitle.text = conversation.title
        toolbarSubtitle.text = if (conversation.isGeneral) {
            "Общая лента OKgamer"
        } else {
            "Личная переписка · сообщения общей ленты"
        }

        composerInput.hint = conversation.peer?.let { "Сообщение для $it" } ?: "Сообщение…"
        clearReply()
        isFirstRender = true
        historyLoadButton.visibility = if (historyHasMore) View.VISIBLE else View.GONE
        renderMessages(conversation.messages, animateNewMessages = false)
        markConversationAsRead(conversation.key)
        updateChatList()
        updateSendButton()
    }

    /**
     * Возвращает пользователя к списку диалогов и обновляет непрочитанные счётчики.
     */
    private fun showConversationList() {
        isConversationOpen = false
        currentConversationKey = GENERAL_CONVERSATION_KEY
        currentConversationPeer = null

        conversationPanel.visibility = View.GONE
        chatListPanel.visibility = View.VISIBLE

        toolbarLogo.text = "🕹"
        toolbarLogo.isClickable = false
        toolbarLogo.setOnClickListener(null)

        toolbarTitle.text = "Чаты"
        composerInput.hint = "Сообщение…"
        clearReply()
        hideKeyboard()
        updateChatList()
    }

    /**
     * Возвращает все сообщения выбранного участника и собственные сообщения, адресованные ему.
     */
    private fun messagesForConversation(key: String): List<ChatMessage> {
        if (key == GENERAL_CONVERSATION_KEY) {
            return allMessages
        }

        val peer = currentConversations.firstOrNull { it.key == key }?.peer
            ?: currentConversationPeer
            ?: return emptyList()

        return allMessages.filter { message ->
            isMessageInConversation(message, peer)
        }
    }

    /**
     * Проверяет, принадлежит ли сообщение выбранному собеседнику или адресовано ему от текущего пользователя.
     */
    private fun isMessageInConversation(message: ChatMessage, peer: String): Boolean {
        return if (message.isOwn) {
            message.replyTo.equals(peer, ignoreCase = true)
        } else {
            message.author.equals(peer, ignoreCase = true)
        }
    }

    /**
     * Обновляет счётчики прочтения и показывает системные уведомления о новых личных сообщениях.
     */
    private fun processUnreadMessages(messages: List<ChatMessage>) {
        val visibleConversationKey = if (isActivityVisible && isConversationOpen && !isSettingsOpen) {
            currentConversationKey
        } else {
            null
        }

        val personalMessages = chatReadState.processMessages(
            username = currentUsername,
            authenticated = isAuthenticated,
            messages = messages,
            visibleConversationKey = visibleConversationKey,
            appVisible = isActivityVisible
        )

        personalMessages.forEach { message ->
            ChatNotificationCenter.showPrivateMessage(this, message)
        }
    }

    /**
     * Сохраняет нулевой счётчик непрочитанного для открытого диалога.
     */
    private fun markConversationAsRead(key: String) {
        chatReadState.markAsRead(currentUsername, key)
    }

    /**
     * Возвращает сохранённое число непрочитанных сообщений указанного диалога.
     */
    private fun unreadCount(key: String): Int {
        return chatReadState.unreadCount(currentUsername, isAuthenticated, key)
    }

    /**
     * Создаёт ключ настроек и счётчиков личной переписки по нормализованному никнейму.
     */
    private fun conversationKey(peer: String): String {
        return "peer:" + peer.lowercase(Locale.ROOT)
    }

     /**
     * Возвращает числовой порядок сообщения, основанный на идентификаторе сайта.
     */
    private fun messageOrder(message: ChatMessage): Long {
        return message.id.toLongOrNull() ?: 0L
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
            microphoneButton.setImageResource(R.drawable.ic_stop_24)
            microphoneButton.contentDescription = "Остановить запись"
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
        microphoneButton.setImageResource(R.drawable.ic_mic_24)
        microphoneButton.contentDescription = "Записать голосовое сообщение"
        microphoneButton.isEnabled = true
        updateSendButton()
        statusText.text = "Запись отменена"
    }

    /**
     * Обрабатывает готовый MP3-файл после завершения записи.
     */
    private fun onVoiceRecordingFinished(file: java.io.File?) {
        voiceRecorder = null
        recordingPanel.visibility = View.GONE
        microphoneButton.setImageResource(R.drawable.ic_mic_24)
        microphoneButton.contentDescription = "Записать голосовое сообщение"
        microphoneButton.isEnabled = true
        updateSendButton()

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

        if (enabled) {
            updateSendButton()
        } else {
            sendButton.isEnabled = false
        }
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
     * Обрабатывает результаты запросов разрешений Android для уведомлений и записи аудио.
     */
    @Deprecated("Используется для совместимости с запросом разрешений Android")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)

        if (requestCode == NOTIFICATION_PERMISSION_REQUEST_CODE) {
            return
        }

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
     * Открывает штатное окно входа OKgamer и оставляет исходные поля HTML для автозаполнения паролей.
     */
    private fun prepareLoginForm() {
        webView.post {
            webView.evaluateJavascript(
                """
                    (function() {
                        var loginButton = document.getElementById('topmenu-btn-login');
                        var loginDrop = document.getElementById('topmenu-drop-login');

                        if (!loginDrop) {
                            return false;
                        }

                        if (window.getComputedStyle(loginDrop).display === 'none' &&
                            loginButton) {
                            loginButton.click();
                        }

                        var form = loginDrop.querySelector('form');
                        var usernameInput = loginDrop.querySelector('input[name="login_name"]');
                        var passwordInput = loginDrop.querySelector('input[name="login_password"]');

                        if (!form || !usernameInput || !passwordInput) {
                            return false;
                        }

                        form.setAttribute('autocomplete', 'on');
                        usernameInput.setAttribute('autocomplete', 'username');
                        passwordInput.setAttribute('autocomplete', 'current-password');

                        var branch = loginDrop;
                        while (branch && branch !== document.body) {
                            var parent = branch.parentElement;
                            if (!parent) {
                                break;
                            }

                            Array.prototype.forEach.call(parent.children, function(sibling) {
                                if (sibling !== branch) {
                                    sibling.style.setProperty('display', 'none', 'important');
                                }
                            });

                            if (parent !== document.body) {
                                parent.style.setProperty('background', 'transparent', 'important');
                                parent.style.setProperty('background-color', 'transparent', 'important');
                                parent.style.setProperty('border', '0', 'important');
                                parent.style.setProperty('box-shadow', 'none', 'important');
                                parent.style.setProperty('margin', '0', 'important');
                                parent.style.setProperty('padding', '0', 'important');
                                parent.style.setProperty('min-height', '0', 'important');
                                parent.style.setProperty('height', '0', 'important');
                                parent.style.setProperty('overflow', 'visible', 'important');
                            }

                            branch = parent;
                        }

                        document.documentElement.style.setProperty(
                            'background',
                            'transparent',
                            'important'
                        );
                        document.documentElement.style.setProperty(
                            'background-color',
                            'transparent',
                            'important'
                        );
                        document.body.style.setProperty('background', 'transparent', 'important');
                        document.body.style.setProperty(
                            'background-color',
                            'transparent',
                            'important'
                        );
                        document.body.style.setProperty('margin', '0', 'important');
                        document.body.style.setProperty('padding', '0', 'important');
                        document.body.style.setProperty('overflow', 'hidden', 'important');

                        loginDrop.style.setProperty('display', 'block', 'important');
                        loginDrop.style.setProperty('visibility', 'visible', 'important');
                        loginDrop.style.setProperty('opacity', '1', 'important');
                        loginDrop.style.setProperty('position', 'fixed', 'important');
                        loginDrop.style.setProperty('top', '50%', 'important');
                        loginDrop.style.setProperty('left', '50%', 'important');
                        loginDrop.style.setProperty('right', 'auto', 'important');
                        loginDrop.style.setProperty('bottom', 'auto', 'important');
                        loginDrop.style.setProperty(
                            'transform',
                            'translate(-50%, -50%)',
                            'important'
                        );
                        loginDrop.style.setProperty('margin', '0', 'important');
                        loginDrop.style.setProperty('z-index', '2147483647', 'important');
                        loginDrop.style.setProperty('max-width', 'calc(100vw - 28px)', 'important');
                        loginDrop.style.setProperty('max-height', 'calc(100vh - 32px)', 'important');
                        loginDrop.style.setProperty('overflow-y', 'auto', 'important');

                        window.dispatchEvent(new Event('resize'));
                        return true;
                    })()
                """.trimIndent(),
                null
            )
        }
    }

    /**
     * Показывает штатное окно входа сайта на фоне Sonic и сохраняет WebView-сессию.
     */
    private fun showLoginPage() {
        loginMode = true
        stopRefreshLoop()

        isSettingsOpen = false
        settingsContainer.visibility = View.GONE
        loginContainer.visibility = View.VISIBLE
        cacheSettingsButton.visibility = View.GONE
        accountButton.visibility = View.VISIBLE
        chatContent.visibility = View.GONE
        webView.visibility = View.VISIBLE
        webView.alpha = 1f
        webView.setBackgroundColor(Color.TRANSPARENT)
        webView.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )

        toolbarLogo.text = "🕹"
        toolbarLogo.isClickable = false
        toolbarLogo.setOnClickListener(null)
        toolbarTitle.text = "OKGAMER"
        toolbarSubtitle.text = "Вход или регистрация"
        accountButton.text = "Назад"

        if (webView.url?.contains(LOGIN_PAGE_PATH) == true) {
            prepareLoginForm()
        }
    }

    /**
     * Возвращает пользователя к списку диалогов или открытой переписке и запускает автоматическую синхронизацию.
     */
    private fun showChatPage() {
        loginMode = false
        isSettingsOpen = false

        webView.visibility = View.INVISIBLE
        webView.alpha = 0.01f
        webView.layoutParams = FrameLayout.LayoutParams(dp(1), dp(1), Gravity.TOP or Gravity.START)

        settingsContainer.visibility = View.GONE
        loginContainer.visibility = View.GONE
        chatContent.visibility = View.VISIBLE
        cacheSettingsButton.visibility = View.VISIBLE
        accountButton.visibility = View.VISIBLE
        accountButton.text = if (isAuthenticated) "Аккаунт" else "Войти"

        if (isConversationOpen) {
            chatListPanel.visibility = View.GONE
            conversationPanel.visibility = View.VISIBLE
            toolbarLogo.text = "‹"
            toolbarLogo.isClickable = true
            toolbarLogo.setOnClickListener {
                showConversationList()
            }
            toolbarTitle.text = currentConversationPeer ?: "Общий чат"
            composerInput.hint = currentConversationPeer?.let {
                "Сообщение для $it"
            } ?: "Сообщение…"
        } else {
            chatListPanel.visibility = View.VISIBLE
            conversationPanel.visibility = View.GONE
            toolbarLogo.text = "🕹"
            toolbarLogo.isClickable = false
            toolbarLogo.setOnClickListener(null)
            toolbarTitle.text = "Чаты"
        }

        updateAccountStatus()
        updateChatList()
        refreshChatMediaIfNeeded()
        startImageAnimations()

        if (isActivityVisible) {
            updateBackgroundSyncVisibility(true)
        }

        startRefreshLoop()
        refreshChat()
    }

        /**
     * Показывает отдельный фрагмент настроек, сохраняя периодическое обновление ленты.
     */
    private fun showSettingsPage() {
        if (loginMode || isSettingsOpen) {
            return
        }

        isSettingsOpen = true
        stopImageAnimations()
        chatContent.visibility = View.GONE
        settingsContainer.visibility = View.VISIBLE
        toolbarLogo.text = "‹"
        toolbarLogo.isClickable = true
        toolbarLogo.setOnClickListener {
            showChatPage()
        }
        toolbarTitle.text = "Настройки"
        toolbarSubtitle.text = "Тема, оформление и медиа"
        cacheSettingsButton.visibility = View.GONE
        accountButton.visibility = View.GONE

        if (fragmentManager.findFragmentById(settingsContainer.id) == null) {
            fragmentManager.beginTransaction()
                .add(settingsContainer.id, SettingsFragment())
                .commit()
        }
    }

        /**
     * Применяет настройку анимации к текущему содержимому и откладывает перерисовку скрытого экрана.
     */
    override fun onMediaSettingsChanged() {
        if (!mediaCache.areAnimationsEnabled()) {
            stopImageAnimations()
            activeAnimatedDrawables.clear()
        }

        mediaSettingsRefreshPending = true
        if (isSettingsOpen) {
            return
        }

        refreshChatMediaIfNeeded()
    }

    /**
     * Применяет выбранную палитру к существующим экранам без пересоздания WebView и его сессии.
     */
    override fun onAppearanceChanged() {
        applyWindowAppearance()

        rootLayout.setBackgroundColor(COLOR_BACKGROUND)
        (rootLayout.getChildAt(0) as? View)?.setBackgroundColor(COLOR_HEADER)
        toolbarLogo.background = circleDrawable(COLOR_ACCENT)
        toolbarTitle.setTextColor(Color.WHITE)
        toolbarSubtitle.setTextColor(Color.rgb(207, 229, 231))
        cacheSettingsButton.background = roundedDrawable(COLOR_HEADER_LIGHT, 10)
        accountButton.background = roundedDrawable(COLOR_HEADER_LIGHT, 10)

        chatContent.setBackgroundColor(COLOR_BACKGROUND)
        chatListPanel.setBackgroundColor(COLOR_BACKGROUND)
        conversationPanel.setBackgroundColor(COLOR_BACKGROUND)
        chatListContainer.setBackgroundColor(Color.TRANSPARENT)
        messagesScroll.background = chatWallpaperDrawable()
        statusText.setTextColor(COLOR_MUTED)
        (statusText.parent as? View)?.setBackgroundColor(COLOR_STATUS_BACKGROUND)

        composerPanel.background = roundedDrawable(COLOR_BACKGROUND, 0, COLOR_BORDER, 1)
        composerInput.background = roundedDrawable(COLOR_INPUT_BACKGROUND, 22)
        composerInput.setTextColor(COLOR_TEXT)
        composerInput.setHintTextColor(COLOR_MUTED)
        replyPanel.background = roundedDrawable(COLOR_REPLY_BACKGROUND, 7)
        replyText.setTextColor(COLOR_TEXT)
        recordingPanel.background = roundedDrawable(COLOR_RECORD_BACKGROUND, 8)
        recordingText.setTextColor(COLOR_RECORD_TEXT)
        sendCooldownText.setTextColor(COLOR_MUTED)

        for (index in 0 until formattingRow.childCount) {
            (formattingRow.getChildAt(index) as? TextView)?.apply {
                setTextColor(COLOR_ACCENT_DARK)
                background = roundedDrawable(COLOR_BUTTON_LIGHT, 8)
            }
        }

        attachmentButton.background = circleDrawable(COLOR_BUTTON_LIGHT)
        attachmentButton.imageTintList =
            android.content.res.ColorStateList.valueOf(COLOR_ACCENT_DARK)
        microphoneButton.background = circleDrawable(COLOR_BUTTON_LIGHT)
        microphoneButton.imageTintList =
            android.content.res.ColorStateList.valueOf(COLOR_ACCENT_DARK)
        sendButton.background = circleDrawable(COLOR_ACCENT)

        currentConversations = emptyList()
        updateChatList()

        if (isConversationOpen) {
            val previousScrollY = messagesScroll.scrollY
            messagesContainer.removeAllViews()
            currentMessages = emptyList()
            isFirstRender = false
            renderMessages(
                messagesForConversation(currentConversationKey),
                animateNewMessages = false,
                preserveScrollY = previousScrollY
            )
        }

        if (isSettingsOpen) {
            fragmentManager.beginTransaction()
                .replace(settingsContainer.id, SettingsFragment())
                .commitNow()
        }
    }

    /**
     * Перерисовывает изображения диалога или аватары списка после изменения настроек медиа.
     */
    private fun refreshChatMediaIfNeeded() {
        if (!mediaSettingsRefreshPending) {
            return
        }

        if (isConversationOpen && ::messagesContainer.isInitialized) {
            val previousScrollY = messagesScroll.scrollY
            messagesContainer.removeAllViews()
            currentMessages = emptyList()
            isFirstRender = false
            renderMessages(
                messagesForConversation(currentConversationKey),
                animateNewMessages = false,
                preserveScrollY = previousScrollY
            )
        } else {
            reloadChatListAvatars()
        }

        mediaSettingsRefreshPending = false
    }

    /**
     * Повторно загружает изображения аватаров для применения текущего режима анимации.
     */
    private fun reloadChatListAvatars() {
        if (!::chatListContainer.isInitialized) {
            return
        }

        for (index in 0 until chatListContainer.childCount) {
            val row = chatListContainer.getChildAt(index) as? ViewGroup ?: continue
            val avatarFrame = row.getChildAt(0) as? ViewGroup ?: continue
            val avatar = avatarFrame.getChildAt(1) as? ImageView ?: continue
            val url = avatar.tag as? String ?: continue

            loadRemoteImage(url, avatar)
        }
    }

    /**
     * Запускает все доступные анимированные изображения, если анимация включена в настройках.
     */
    private fun startImageAnimations() {
        if (!mediaCache.areAnimationsEnabled()) {
            return
        }

        activeAnimatedDrawables.forEach { it.start() }
    }

    /**
     * Приостанавливает все анимированные изображения, сохраняя возможность их возобновления.
     */
    private fun stopImageAnimations() {
        activeAnimatedDrawables.forEach { it.stop() }
    }

    private fun toggleLoginPage() {
        if (loginMode) {
            showChatPage()
        } else {
            showLoginPage()
        }
    }

        /**
     * Обновляет подпись учётной записи и текст кнопки авторизации.
     */
    private fun updateAccountStatus() {
        if (loginMode) {
            accountButton.text = "Назад"
            return
        }

        accountButton.text = if (isAuthenticated) "Аккаунт" else "Войти"

        if (isConversationOpen) {
            toolbarSubtitle.text = if (currentConversationPeer == null) {
                "Общая лента OKgamer"
            } else {
                "Личная переписка · сообщения общей ленты"
            }
        } else {
            updateChatList()
        }
    }
    /**
     * Оборачивает выделенный текст тегами BBCode или вставляет парные теги в позицию курсора.
     */
    private fun applyComposerFormat(openingTag: String, closingTag: String) {
        val value = composerInput.text.toString()
        val start = composerInput.selectionStart.coerceAtLeast(0)
        val end = composerInput.selectionEnd.coerceAtLeast(0)

        if (start != end) {
            val selectedText = value.substring(start, end)
            val replacement = openingTag + selectedText + closingTag
            val updatedText = value.replaceRange(start, end, replacement)

            setComposerValue(updatedText)
            composerInput.setSelection(start + openingTag.length + selectedText.length + closingTag.length)
        } else {
            val insertion = openingTag + closingTag
            val updatedText = value.substring(0, start) + insertion + value.substring(start)

            setComposerValue(updatedText)
            composerInput.setSelection(start + openingTag.length)
        }

        composerInput.requestFocus()
        updateSendButton()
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
     * Обновляет доступность отправки с учётом текста, длины сообщения и таймера антифлуда.
     */
    private fun updateSendButton() {
        val hasText = composerInput.text?.isNotBlank() == true
        val withinLimit = (composerInput.text?.length ?: 0) <= MAX_MESSAGE_LENGTH
        val coolingDown = sendCooldownUntilMs > SystemClock.elapsedRealtime()
        val recording = ::recordingPanel.isInitialized && recordingPanel.visibility == View.VISIBLE
        val canSend = hasText && withinLimit && !isMessageSending && !coolingDown && !recording

        sendButton.isEnabled = canSend
        sendButton.alpha = if (canSend) 1f else 0.72f

        if (isMessageSending) {
            sendCooldownText.text = "Отправка сообщения…"
            sendCooldownText.visibility = View.VISIBLE
        } else if (!coolingDown) {
            sendCooldownText.visibility = View.GONE
        }
    }

    /**
     * Запускает обратный отсчёт до следующей отправки и блокирует повторный запрос на это время.
     */
    private fun startSendCooldown(seconds: Long) {
        val cooldownSeconds = seconds.coerceIn(1L, MAX_SEND_COOLDOWN_SECONDS)
        sendCooldownTask?.let(mainHandler::removeCallbacks)
        sendCooldownUntilMs = SystemClock.elapsedRealtime() + cooldownSeconds * 1000L

        sendCooldownTask = object : Runnable {
            override fun run() {
                val remainingMs = sendCooldownUntilMs - SystemClock.elapsedRealtime()

                if (remainingMs <= 0L) {
                    sendCooldownUntilMs = 0L
                    sendCooldownTask = null
                    sendCooldownText.visibility = View.GONE
                    updateSendButton()
                    return
                }

                val remainingSeconds = (remainingMs + 999L) / 1000L
                val minutes = remainingSeconds / 60L
                val secondsPart = (remainingSeconds % 60L).toString().padStart(2, '0')
                val time = if (minutes > 0L) {
                    "${minutes}:${secondsPart}"
                } else {
                    "00:${secondsPart}"
                }

                sendCooldownText.text = "Следующая отправка через $time"
                sendCooldownText.visibility = View.VISIBLE
                updateSendButton()
                mainHandler.postDelayed(this, SEND_COOLDOWN_TICK_MS)
            }
        }

        mainHandler.post(sendCooldownTask!!)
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
     * Создаёт круглую кнопку редактора с векторной Material-иконкой.
     */
    private fun roundIconButton(
        iconResource: Int,
        description: String,
        backgroundColor: Int,
        tintColor: Int,
        action: () -> Unit
    ): ImageButton {
        return ImageButton(this).apply {
            contentDescription = description
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(11), dp(11), dp(11), dp(11))
            background = circleDrawable(backgroundColor)
            setImageResource(iconResource)
            imageTintList = android.content.res.ColorStateList.valueOf(tintColor)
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
     * Запускает foreground service или передаёт ему состояние видимости Activity.
     */
    private fun updateBackgroundSyncVisibility(isVisible: Boolean) {
        if (!ChatNotificationCenter.isSyncEnabled(this)) {
            return
        }

        val intent = Intent(this, ChatSyncService::class.java).apply {
            action = ChatSyncService.ACTION_UPDATE_VISIBILITY
            putExtra(ChatSyncService.EXTRA_APP_VISIBLE, isVisible)
            putExtra(ChatSyncService.EXTRA_RELOAD_SESSION, isVisible)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    /**
     * Запрашивает разрешение Android на показ уведомлений о личных сообщениях.
     */
    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val preferences = getSharedPreferences(NOTIFICATION_PREFERENCES, MODE_PRIVATE)
        if (preferences.getBoolean(NOTIFICATION_PERMISSION_REQUESTED, false)) {
            return
        }

        preferences.edit()
            .putBoolean(NOTIFICATION_PERMISSION_REQUESTED, true)
            .apply()

        requestPermissions(
            arrayOf(Manifest.permission.POST_NOTIFICATIONS),
            NOTIFICATION_PERMISSION_REQUEST_CODE
        )
    }

    /**
     * Сохраняет адресата и идентификатор сообщения, переданные системным уведомлением.
     */
    private fun handleNotificationIntent(intent: Intent?) {
        pendingNotificationPeer = intent?.getStringExtra(ChatNotificationCenter.EXTRA_PEER)
        pendingNotificationMessageId =
            intent?.getStringExtra(ChatNotificationCenter.EXTRA_MESSAGE_ID)
    }

    /**
     * Открывает переписку с автором личного сообщения и прокручивает ленту к этому сообщению.
     */
    private fun openPendingNotificationConversation() {
        val peer = pendingNotificationPeer ?: return
        val conversation = buildConversations().firstOrNull {
            it.peer.equals(peer, ignoreCase = true)
        } ?: ChatConversation(
            key = conversationKey(peer),
            title = peer,
            peer = peer,
            messages = allMessages.filter { isMessageInConversation(it, peer) },
            lastMessage = allMessages
                .filter { isMessageInConversation(it, peer) }
                .maxByOrNull(::messageOrder),
            unreadCount = unreadCount(conversationKey(peer)),
            isGeneral = false
        )

        pendingNotificationPeer = null
        val messageId = pendingNotificationMessageId

        openConversation(conversation)

        if (!messageId.isNullOrBlank()) {
            scrollToMessage(messageId)
        }
    }

    /**
     * Прокручивает открытую переписку к сообщению с указанным ID сайта.
     */
    private fun scrollToMessage(messageId: String) {
        messagesScroll.post {
            val messageView = messagesContainer.findViewWithTag<View>(messageId)

            if (messageView != null) {
                messagesScroll.smoothScrollTo(
                    0,
                    (messageView.top - dp(24)).coerceAtLeast(0)
                )

                if (pendingNotificationMessageId == messageId) {
                    pendingNotificationMessageId = null
                }
            } else if (historyHasMore && !isLoadingHistory) {
                loadOlderHistory()
            } else if (!historyLoadStarted || !historyHasMore) {
                if (historyLoadStarted && !historyHasMore) {
                    pendingNotificationMessageId = null
                }
            }
        }
    }

    /**
     * Преобразует размер в dp с учётом плотности экрана.
     */
    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    /**
     * Сохраняет режим входа и выбранный экран для восстановления после пересоздания Activity.
     */
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(STATE_LOGIN_MODE, loginMode)
        outState.putBoolean(STATE_SETTINGS_OPEN, isSettingsOpen)
        outState.putBoolean(STATE_CONVERSATION_OPEN, isConversationOpen)
        outState.putString(STATE_CONVERSATION_PEER, currentConversationPeer)
        super.onSaveInstanceState(outState)
    }

        /**
     * Возобновляет WebView, анимацию медиа и автоматическую синхронизацию чата.
     */
    override fun onResume() {
        super.onResume()

        if (::webView.isInitialized) {
            webView.onResume()
        }

        startImageAnimations()

        isActivityVisible = true

        if (!ChatNotificationCenter.isSyncEnabled(this)) {
            ChatNotificationCenter.setSyncEnabled(this, true)
        }

        if (::bridge.isInitialized && !loginMode) {
            updateBackgroundSyncVisibility(true)
            startRefreshLoop()
        }

        requestNotificationPermission()
    }

        /**
     * Передаёт фоновому сервису управление синхронизацией и приостанавливает ресурсоёмкие UI-анимации.
     */
    override fun onPause() {
        isActivityVisible = false
        stopRefreshLoop()

        if (ChatNotificationCenter.isSyncEnabled(this)) {
            updateBackgroundSyncVisibility(false)
        }

        stopImageAnimations()

        if (::webView.isInitialized) {
            CookieManager.getInstance().flush()
            webView.onPause()
        }

        super.onPause()
    }

    /**
     * Восстанавливает настройки или личную переписку, открытую до смены оформления.
     */
    private fun restoreSavedScreen() {
        if (!restoreScreenPending) {
            return
        }

        restoreScreenPending = false

        if (restoreSettingsOpen) {
            showSettingsPage()
            return
        }

        if (restoreConversationOpen) {
            val conversations = buildConversations()
            val conversation = conversations.firstOrNull { item ->
                item.peer.equals(restoreConversationPeer, ignoreCase = true)
            } ?: conversations.first()

            openConversation(conversation)
        }
    }

    /**
     * Открывает личную переписку по уведомлению и прокручивает её к выбранному сообщению.
     */
    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)

        if (::bridge.isInitialized) {
            updateChatList()
            openPendingNotificationConversation()
            refreshChat()
        }
    }

    /**
     * Возвращает из страницы входа к чату или закрывает приложение.
     */
    @Deprecated("Используется для совместимости с системной кнопкой Назад")
    override fun onBackPressed() {
        if (loginMode && webView.canGoBack()) {
            webView.goBack()
        } else if (loginMode || isSettingsOpen) {
            showChatPage()
        } else if (isConversationOpen) {
            showConversationList()
        } else if (webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }

    /**
     * Освобождает запись, медиаплеер, WebView и локальные задачи Activity.
     */
    override fun onDestroy() {
        stopRefreshLoop()
        stopImageAnimations()
        sendCooldownTask?.let(mainHandler::removeCallbacks)
        sendCooldownTask = null
        voiceRecorder?.cancel()
        voiceRecorder = null
        releaseAudioPlayer()

        if (::webView.isInitialized) {
            webView.stopLoading()
            webView.destroy()
        }

        imageExecutor.shutdownNow()
        ioExecutor.shutdownNow()

        if (notificationReceiverRegistered) {
            unregisterReceiver(syncDisabledReceiver)
            notificationReceiverRegistered = false
        }

        super.onDestroy()
    }

    /**
     * Содержит диалог, построенный из сообщений общей ленты OKgamer.
     *
     * @property key Устойчивый ключ диалога для выбранного пользователя и хранения счётчика прочтения.
     * @property title Заголовок диалога в списке.
     * @property peer Никнейм собеседника для личного диалога; null для общего чата.
     * @property messages Сообщения общей ленты, входящие в этот диалог.
     * @property lastMessage Последнее сообщение диалога по идентификатору сайта.
     * @property unreadCount Количество входящих сообщений, не просмотренных в этом диалоге.
     * @property isGeneral Признак общего чата.
     */
    private data class ChatConversation(
        val key: String,
        val title: String,
        val peer: String?,
        val messages: List<ChatMessage>,
        val lastMessage: ChatMessage?,
        val unreadCount: Int,
        val isGeneral: Boolean
    )

    private val palette: ChatAppearance.Palette
        get() = ChatAppearance.palette(this)

    private val COLOR_HEADER get() = palette.header
    private val COLOR_HEADER_DARK get() = palette.headerDark
    private val COLOR_HEADER_LIGHT get() = palette.headerLight
    private val COLOR_ACCENT get() = palette.accent
    private val COLOR_ACCENT_DARK get() = palette.accentDark
    private val COLOR_BACKGROUND get() = palette.background
    private val COLOR_STATUS_BACKGROUND get() = palette.statusBackground
    private val COLOR_INPUT_BACKGROUND get() = palette.inputBackground
    private val COLOR_BUTTON_LIGHT get() = palette.buttonLight
    private val COLOR_OUTGOING_BUBBLE get() = palette.outgoingBubble
    private val COLOR_OUTGOING_BORDER get() = palette.outgoingBorder
    private val COLOR_PRIVATE_BUBBLE get() = palette.privateBubble
    private val COLOR_PRIVATE_BORDER get() = palette.privateBorder
    private val COLOR_BORDER get() = palette.border
    private val COLOR_TEXT get() = palette.text
    private val COLOR_MUTED get() = palette.muted
    private val COLOR_NAME get() = palette.name
    private val COLOR_REPLY_BACKGROUND get() = palette.replyBackground
    private val COLOR_RECORD_BACKGROUND get() = palette.recordBackground
    private val COLOR_RECORD_TEXT get() = palette.recordText
    private val COLOR_IMAGE_PLACEHOLDER get() = palette.imagePlaceholder
    private val COLOR_AUDIO_BACKGROUND get() = palette.audioBackground

    /**
     * Применяет палитру к системным панелям и выбирает контрастный цвет системных значков.
     */
    private fun applyWindowAppearance() {
        window.statusBarColor = COLOR_HEADER_DARK
        window.navigationBarColor = COLOR_BACKGROUND
        window.decorView.systemUiVisibility =
            if (ChatAppearance.mode(this) == ChatAppearance.MODE_LIGHT) {
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            } else {
                0
            }
        window.decorView.setBackgroundColor(COLOR_BACKGROUND)
    }

    /**
     * Создаёт градиентный фон переписки для выбранной цветовой схемы.
     */
    private fun chatWallpaperDrawable(): Drawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(palette.wallpaperStart, palette.wallpaperEnd)
        )
    }

    /**
     * Создаёт пузырёк сообщения с нижним углом, соответствующим стороне отправителя.
     *
     * @param color Цвет заливки пузырька.
     * @param borderColor Цвет рамки пузырька.
     * @param isOutgoing Признак исходящего сообщения.
     * @return Фон сообщения с закруглёнными углами и небольшим угловым акцентом.
     */
    private fun messageBubbleDrawable(
        color: Int,
        borderColor: Int,
        isOutgoing: Boolean
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            setStroke(dp(1), borderColor)
            val radius = dp(15).toFloat()
            val tailRadius = dp(5).toFloat()
            setCornerRadii(
                if (isOutgoing) {
                    floatArrayOf(
                        radius, radius,
                        radius, radius,
                        tailRadius, tailRadius,
                        radius, radius
                    )
                } else {
                    floatArrayOf(
                        radius, radius,
                        radius, radius,
                        radius, radius,
                        tailRadius, tailRadius
                    )
                }
            )
        }
    }

    private companion object {
        val MESSAGE_URL_PATTERN = Pattern.compile("""(?i)https?://[^\s<>"']+""")
        const val LOGIN_PAGE_PATH = "/1774-ultimate-mortal-kombat-3.html"
        const val REFRESH_INTERVAL_MS = 5000L
        const val MAX_HISTORY_PAGES = 6
        const val MAX_HISTORY_MESSAGES = 420
        const val CHAT_LIST_ANIMATION_MS = 260L
        const val MESSAGE_INSERT_ANIMATION_MS = 220L
        const val MESSAGE_INSERT_INTERVAL_MS = 240L
        const val BOTTOM_FOLLOW_THRESHOLD_DP = 48
        const val GENERAL_CONVERSATION_KEY = "general"
        const val SNAPSHOT_DELAY_MS = 650L
        const val SEND_REFRESH_DELAY_MS = 900L
        const val SEND_COOLDOWN_TICK_MS = 1000L
        const val DEFAULT_SEND_COOLDOWN_SECONDS = 30L
        const val MAX_SEND_COOLDOWN_SECONDS = 86400L

        const val FILE_PICKER_REQUEST_CODE = 1401
        const val RECORD_AUDIO_PERMISSION_REQUEST_CODE = 1402
        const val NOTIFICATION_PERMISSION_REQUEST_CODE = 1403

        const val PICKER_NONE = 0
        const val PICKER_IMAGE = 1
        const val PICKER_AUDIO = 2

        const val MENU_IMAGE = 1
        const val MENU_AUDIO = 2

        const val STATE_LOGIN_MODE = "login_mode"
        const val STATE_SETTINGS_OPEN = "settings_open"
        const val STATE_CONVERSATION_OPEN = "conversation_open"
        const val STATE_CONVERSATION_PEER = "conversation_peer"
        const val NOTIFICATION_PREFERENCES = "notification_permission"
        const val NOTIFICATION_PERMISSION_REQUESTED = "permission_requested"
        const val MAX_MESSAGE_LENGTH = 450
        const val MAX_AUDIO_SIZE_BYTES = 6L * 1024L * 1024L
        const val MAX_IMAGE_DOWNLOAD_BYTES = 16L * 1024L * 1024L
        const val MAX_IMAGE_PREVIEW_HEIGHT_DP = 280
        const val MAX_INLINE_IMAGE_DOWNLOAD_BYTES = 2L * 1024L * 1024L
        const val INLINE_EMOJI_SIZE_DP = 20
        const val GIF_HEADER_SIZE = 6
        const val MAX_INLINE_IMAGE_SIZE_DP = 28
        const val MAX_AUDIO_DOWNLOAD_BYTES = 8L * 1024L * 1024L

        const val CACHE_MEGABYTE_BYTES = 1024L * 1024L
        const val MIN_CACHE_LIMIT_MB = 32
        const val MAX_CACHE_LIMIT_MB = 512


    }

    private var isFirstRender = true
}
