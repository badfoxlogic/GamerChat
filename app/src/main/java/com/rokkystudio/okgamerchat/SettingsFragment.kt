package com.rokkystudio.okgamerchat

import android.app.Fragment
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import java.util.Locale

/**
 * Предоставляет настройки темы, фона и его цветовой коррекции, медиа-кеша и анимации.
 *
 * Сохраняет режим тёмной темы, цветовую схему пузырьков и фона, лимит дискового кеша
 * и настройку анимации медиафайлов.
 */
class SettingsFragment : Fragment() {

    /**
     * Уведомляет экран приложения об изменении внешнего вида или параметров медиа.
     */
    interface Listener {
        fun onMediaSettingsChanged()
        fun onAppearanceChanged()
        fun onWallpaperChanged()
    }

    /**
     * Создаёт экран настроек оформления, лимита кеша и воспроизведения анимации медиа.
     */
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val context = activity
            ?: throw IllegalStateException("SettingsFragment requires an attached Activity")
        val cache = MediaCache(context)
        val palette = ChatAppearance.palette(context)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.background)
        }

        val pinnedPreview = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(8))
            setBackgroundColor(palette.background)
        }

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            setBackgroundColor(palette.background)
            clipToPadding = false
        }

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(28))
        }

        var refreshChatPreview: (() -> Unit)? = null

        val heading = TextView(context).apply {
            text = "Настройки"
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(palette.text)
        }

        val description = TextView(context).apply {
            text = "Оформление переписки, хранение медиафайлов и анимация."
            textSize = 14f
            setTextColor(palette.muted)
        }

        val darkThemeSwitch = Switch(context).apply {
            text = "Темная тема"
            textSize = 15f
            setTextColor(palette.text)
            isChecked = ChatAppearance.mode(context) == ChatAppearance.MODE_DARK
            setOnCheckedChangeListener { _, enabled ->
                val mode = if (enabled) {
                    ChatAppearance.MODE_DARK
                } else {
                    ChatAppearance.MODE_LIGHT
                }

                if (ChatAppearance.mode(context) != mode) {
                    ChatAppearance.setMode(context, mode)
                    refreshChatPreview?.invoke()
                    (activity as? Listener)?.onAppearanceChanged()
                }
            }
        }

        val styleLabel = TextView(context).apply {
            text = "Цветовая схема сообщений"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(palette.text)
        }

        val styleNames = arrayOf(
            "Telegram",
            "Океан",
            "Графит",
            "Лес",
            "Лаванда"
        )
        val styleValues = arrayOf(
            ChatAppearance.STYLE_TELEGRAM,
            ChatAppearance.STYLE_OCEAN,
            ChatAppearance.STYLE_GRAPHITE,
            ChatAppearance.STYLE_FOREST,
            ChatAppearance.STYLE_LAVENDER
        )

        val styleGrid = createStyleGrid(context, palette, styleNames, styleValues) {
            refreshChatPreview?.invoke()
            (activity as? Listener)?.onAppearanceChanged()
        }

        val styleDescription = TextView(context).apply {
            text = "Схема задаёт цвета входящих и исходящих сообщений, акценты и элементы редактора."
            textSize = 13f
            setTextColor(palette.muted)
        }

        var wallpaperBrightness = (
            (ChatAppearance.wallpaperBrightness(context) + 5) / 10 * 10
        ).coerceIn(0, 200)
        var wallpaperContrast = (
            (ChatAppearance.wallpaperContrast(context) + 5) / 10 * 10
        ).coerceIn(0, 200)
        ChatAppearance.setWallpaperBrightness(context, wallpaperBrightness)
        ChatAppearance.setWallpaperContrast(context, wallpaperContrast)

        val previewHeading = sectionTitle(context, "Предпросмотр чата", palette)
        val previewSlot = FrameLayout(context)
        var previewWallpaper = ImageView(context)
        var chatPreview = createChatPreview(context, palette, previewWallpaper)

        previewSlot.addView(
            chatPreview,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        refreshChatPreview = {
            previewSlot.removeAllViews()
            previewWallpaper = ImageView(context)
            chatPreview = createChatPreview(
                context,
                ChatAppearance.palette(context),
                previewWallpaper
            )
            previewSlot.addView(
                chatPreview,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }
        val wallpaperHeading = sectionTitle(context, "Фон переписки", palette)
        val wallpaperDescription = TextView(context).apply {
            text = "Выберите изображение или оставьте цветовой градиент текущей темы."
            textSize = 13f
            setTextColor(palette.muted)
        }

        fun updateWallpaperPreview(reloadImage: Boolean = false) {
            if (reloadImage || previewWallpaper.drawable == null) {
                previewWallpaper.setImageDrawable(
                    ChatAppearance.wallpaperDrawable(context, maxDimension = 960)
                )
            } else {
                previewWallpaper.drawable?.colorFilter = ChatAppearance.wallpaperColorFilter(
                    wallpaperBrightness,
                    wallpaperContrast
                )
                previewWallpaper.invalidate()
            }

            (activity as? Listener)?.onWallpaperChanged()
        }

        val wallpaperGrid = createWallpaperGrid(context, palette) {
            updateWallpaperPreview(reloadImage = true)
        }

        val wallpaperBrightnessLabel = TextView(context).apply {
            text = "Яркость фона: $wallpaperBrightness%"
            textSize = 14f
            setTextColor(palette.text)
        }
        val wallpaperBrightnessSlider = SeekBar(context).apply {
            max = 20
            progress = wallpaperBrightness / 10
        }
        wallpaperBrightnessSlider.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    seekBar: SeekBar?,
                    progress: Int,
                    fromUser: Boolean
                ) {
                    wallpaperBrightness = progress * 10
                    wallpaperBrightnessLabel.text = "Яркость фона: $wallpaperBrightness%"
                    ChatAppearance.setWallpaperBrightness(context, wallpaperBrightness)
                    updateWallpaperPreview()
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {
                }

                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                }
            }
        )

        val wallpaperContrastLabel = TextView(context).apply {
            text = "Контрастность фона: $wallpaperContrast%"
            textSize = 14f
            setTextColor(palette.text)
        }
        val wallpaperContrastSlider = SeekBar(context).apply {
            max = 20
            progress = wallpaperContrast / 10
        }
        wallpaperContrastSlider.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    seekBar: SeekBar?,
                    progress: Int,
                    fromUser: Boolean
                ) {
                    wallpaperContrast = progress * 10
                    wallpaperContrastLabel.text = "Контрастность фона: $wallpaperContrast%"
                    ChatAppearance.setWallpaperContrast(context, wallpaperContrast)
                    updateWallpaperPreview()
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {
                }

                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                }
            }
        )

        val cacheHeading = sectionTitle(context, "Медиа-кеш", palette)
        val cacheUsage = TextView(context).apply {
            textSize = 14f
            setTextColor(palette.text)
        }

        val cacheLimit = TextView(context).apply {
            textSize = 14f
            setTextColor(palette.text)
        }

        val minimumLimitMb = MIN_CACHE_LIMIT_MB
        val maximumLimitMb = MAX_CACHE_LIMIT_MB
        var selectedLimitMb = (cache.stats().limitBytes / MEGABYTE_BYTES)
            .toInt()
            .coerceIn(minimumLimitMb, maximumLimitMb)

        val limitSlider = SeekBar(context).apply {
            max = maximumLimitMb - minimumLimitMb
            progress = selectedLimitMb - minimumLimitMb
        }

        fun updateCacheLabels() {
            val stats = cache.stats()
            cacheUsage.text = "Занято: ${formatSize(stats.sizeBytes)}"
            cacheLimit.text = "Максимальный размер: $selectedLimitMb МБ"
        }

        limitSlider.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    seekBar: SeekBar?,
                    progress: Int,
                    fromUser: Boolean
                ) {
                    selectedLimitMb = minimumLimitMb + progress
                    cacheLimit.text = "Максимальный размер: $selectedLimitMb МБ"
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {
                }

                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    cache.setLimitBytes(selectedLimitMb * MEGABYTE_BYTES)
                    updateCacheLabels()
                }
            }
        )

        val animationHeading = sectionTitle(context, "Анимация", palette)
        val animationSwitch = Switch(context).apply {
            text = "Анимированные GIF и смайлики"
            textSize = 15f
            setTextColor(palette.text)
            isChecked = cache.areAnimationsEnabled()
            setOnCheckedChangeListener { _, enabled ->
                cache.setAnimationsEnabled(enabled)
                (activity as? Listener)?.onMediaSettingsChanged()
            }
        }

        val animationDescription = TextView(context).apply {
            text = "При выключении GIF и анимированные смайлики отображаются первым кадром."
            textSize = 13f
            setTextColor(palette.muted)
        }

        val cacheStatus = TextView(context).apply {
            textSize = 13f
            setTextColor(palette.muted)
        }

        val clearCacheButton = Button(context).apply {
            text = "Очистить кеш"
            isAllCaps = false
            setOnClickListener {
                val before = cache.stats().sizeBytes
                val after = cache.clearUnused().sizeBytes
                val removed = (before - after).coerceAtLeast(0L)
                cacheStatus.text = "Освобождено: ${formatSize(removed)}"
                updateCacheLabels()
            }
        }

        pinnedPreview.addView(heading)
        pinnedPreview.addView(
            description,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(5)
                bottomMargin = dp(8)
            }
        )
        pinnedPreview.addView(previewHeading)
        pinnedPreview.addView(
            previewSlot,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(190)
            ).apply {
                topMargin = dp(8)
            }
        )

        root.addView(
            pinnedPreview,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        content.addView(
            darkThemeSwitch,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(2)
                bottomMargin = dp(12)
            }
        )
        content.addView(
            wallpaperBrightnessLabel,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(4)
            }
        )
        content.addView(
            wallpaperBrightnessSlider,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(6)
            }
        )
        content.addView(
            wallpaperContrastLabel,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(4)
            }
        )
        content.addView(
            wallpaperContrastSlider,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(20)
            }
        )
        content.addView(wallpaperHeading)
        content.addView(
            wallpaperDescription,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(5)
            }
        )
        content.addView(
            wallpaperGrid,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10)
                bottomMargin = dp(10)
            }
        )
        content.addView(
            styleLabel,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(15)
            }
        )
        content.addView(
            styleGrid,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10)
                bottomMargin = dp(10)
            }
        )
        content.addView(
            styleDescription,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(4)
                bottomMargin = dp(26)
            }
        )
        content.addView(cacheHeading)
        content.addView(
            cacheUsage,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(12)
            }
        )
        content.addView(
            cacheLimit,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(6)
            }
        )
        content.addView(
            limitSlider,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(6)
            }
        )
        content.addView(
            clearCacheButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8)
            }
        )
        content.addView(
            cacheStatus,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(4)
                bottomMargin = dp(25)
            }
        )
        content.addView(animationHeading)
        content.addView(
            animationSwitch,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(12)
            }
        )
        content.addView(
            animationDescription,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(6)
            }
        )

        updateCacheLabels()
        scroll.addView(
            content,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        return root
    }

    /**
     * Создаёт уменьшенный макет переписки с выбранным фоном и двумя примерами сообщений.
     *
     * @param context Контекст экрана настроек.
     * @param palette Цветовая схема элементов предпросмотра.
     * @param wallpaperView Изображение, обновляемое при выборе другого фона.
     * @return Контейнер предпросмотра с заголовком и примерами сообщений.
     */
    private fun createChatPreview(
        context: Context,
        palette: ChatAppearance.Palette,
        wallpaperView: ImageView
    ): View {
        val preview = FrameLayout(context).apply {
            background = roundedDrawable(context, Color.TRANSPARENT, palette.border)
            clipToOutline = true
            elevation = dp(2).toFloat()
        }

        val wallpaper = wallpaperView.apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageDrawable(ChatAppearance.wallpaperDrawable(context, maxDimension = 960))
        }

        preview.addView(
            wallpaper,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        val window = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(3), dp(12), dp(3))
            setBackgroundColor(palette.header)
        }

        val headerTitle = TextView(context).apply {
            text = "Общий чат"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }

        val headerSubtitle = TextView(context).apply {
            text = "2 участника онлайн"
            textSize = 10f
            setTextColor(Color.rgb(225, 235, 242))
        }

        header.addView(headerTitle)
        header.addView(headerSubtitle)

        val messages = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.BOTTOM
            setPadding(dp(10), dp(8), dp(10), dp(10))
        }

        val incomingMessage = TextView(context).apply {
            text = "Привет! Как тебе новый фон?"
            textSize = 12f
            setTextColor(palette.text)
            setPadding(dp(11), dp(8), dp(11), dp(8))
            background = ChatAppearance.messageBubbleDrawable(
                context,
                palette,
                palette.incomingBubble,
                palette.border,
                isOutgoing = false
            )
        }

        val outgoingMessage = TextView(context).apply {
            text = "Отлично смотрится 🙂"
            textSize = 12f
            setTextColor(palette.text)
            setPadding(dp(11), dp(8), dp(11), dp(8))
            background = ChatAppearance.messageBubbleDrawable(
                context,
                palette,
                palette.outgoingBubble,
                palette.outgoingBorder,
                isOutgoing = true
            )
        }

        messages.addView(
            incomingMessage,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.START
                bottomMargin = dp(8)
            }
        )

        messages.addView(
            outgoingMessage,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.END
            }
        )

        window.addView(
            header,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(42)
            )
        )
        window.addView(
            messages,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        preview.addView(
            window,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        return preview
    }

    /**
     * Создаёт трёхколоночную сетку фонов и обновляет отметки выбранной миниатюры.
     *
     * @param context Контекст экрана настроек.
     * @param palette Цветовая схема плиток галереи.
     * @param onWallpaperSelected Действие после сохранения нового фона.
     * @return Сетка из миниатюр встроенных изображений и цветового фона.
     */
    private fun createWallpaperGrid(
        context: Context,
        palette: ChatAppearance.Palette,
        onWallpaperSelected: () -> Unit
    ): LinearLayout {
        val grid = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun populate() {
            grid.removeAllViews()

            ChatAppearance.WALLPAPER_OPTIONS.chunked(3).forEach { rowOptions ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                }

                rowOptions.forEachIndexed { index, option ->
                    row.addView(
                        createWallpaperTile(context, option, palette) {
                            populate()
                            onWallpaperSelected()
                        },
                        LinearLayout.LayoutParams(
                            0,
                            dp(88),
                            1f
                        ).apply {
                            if (index < 2) {
                                marginEnd = dp(6)
                            }
                        }
                    )
                }

                repeat(3 - rowOptions.size) { index ->
                    row.addView(
                        View(context),
                        LinearLayout.LayoutParams(
                            0,
                            dp(88),
                            1f
                        ).apply {
                            if (rowOptions.size + index < 2) {
                                marginEnd = dp(6)
                            }
                        }
                    )
                }

                grid.addView(
                    row,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dp(88)
                    ).apply {
                        bottomMargin = dp(8)
                    }
                )
            }
        }

        populate()
        return grid
    }

    /**
     * Создаёт трёхколоночную галерею цветовых схем с миниатюрами сообщений.
     *
     * @param context Контекст экрана настроек.
     * @param palette Цвета границ и элементов галереи.
     * @param styleNames Названия цветовых схем в порядке идентификаторов.
     * @param styleValues Идентификаторы поддерживаемых цветовых схем.
     * @param onStyleSelected Действие после сохранения выбранной схемы.
     * @return Сетка из прямоугольных плиток с образцами оформления чата.
     */
    private fun createStyleGrid(
        context: Context,
        palette: ChatAppearance.Palette,
        styleNames: Array<String>,
        styleValues: Array<String>,
        onStyleSelected: () -> Unit
    ): LinearLayout {
        require(styleNames.size == styleValues.size)

        val grid = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun populate() {
            grid.removeAllViews()

            styleValues.toList().chunked(3).forEach { rowStyles ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                }

                rowStyles.forEachIndexed { index, style ->
                    val styleIndex = styleValues.indexOf(style)
                    row.addView(
                        createStyleTile(
                            context,
                            style,
                            styleNames[styleIndex],
                            palette
                        ) {
                            if (ChatAppearance.style(context) != style) {
                                ChatAppearance.setStyle(context, style)
                                populate()
                                onStyleSelected()
                            }
                        },
                        LinearLayout.LayoutParams(
                            0,
                            dp(88),
                            1f
                        ).apply {
                            if (index < 2) {
                                marginEnd = dp(6)
                            }
                        }
                    )
                }

                repeat(3 - rowStyles.size) { index ->
                    row.addView(
                        View(context),
                        LinearLayout.LayoutParams(
                            0,
                            dp(88),
                            1f
                        ).apply {
                            if (rowStyles.size + index < 2) {
                                marginEnd = dp(6)
                            }
                        }
                    )
                }

                grid.addView(
                    row,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dp(88)
                    ).apply {
                        bottomMargin = dp(8)
                    }
                )
            }
        }

        populate()
        return grid
    }

    /**
     * Создаёт прямоугольную плитку цветовой схемы с заголовком и двумя образцами сообщений.
     *
     * @param context Контекст экрана настроек.
     * @param style Идентификатор отображаемой цветовой схемы.
     * @param title Название цветовой схемы.
     * @param palette Цветовая схема границ галереи.
     * @param onSelected Действие после выбора плитки.
     * @return Нажимаемая плитка с образцами входящего и исходящего пузырьков.
     */
    private fun createStyleTile(
        context: Context,
        style: String,
        title: String,
        palette: ChatAppearance.Palette,
        onSelected: () -> Unit
    ): View {
        val previewPalette = ChatAppearance.palette(context, style)
        val selected = ChatAppearance.style(context) == style
        val borderColor = if (selected) palette.accent else palette.border

        val tile = FrameLayout(context).apply {
            background = roundedDrawable(
                context,
                previewPalette.background,
                borderColor
            )
            foreground = roundedDrawable(context, Color.TRANSPARENT, borderColor)
            clipToOutline = true
            isClickable = true
            isFocusable = true
            contentDescription = title
            setOnClickListener { onSelected() }
        }

        val sample = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(previewPalette.background)
        }

        val header = TextView(context).apply {
            text = title
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(7), 0, dp(7), 0)
            setTextColor(Color.WHITE)
            setBackgroundColor(previewPalette.header)
        }

        val messages = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(5), dp(3), dp(5), dp(3))
        }

        val incomingMessage = TextView(context).apply {
            text = "Привет!"
            textSize = 9f
            setTextColor(previewPalette.text)
            setPadding(dp(6), dp(3), dp(6), dp(3))
            background = ChatAppearance.messageBubbleDrawable(
                context,
                previewPalette,
                previewPalette.incomingBubble,
                previewPalette.border,
                isOutgoing = false
            )
        }

        val outgoingMessage = TextView(context).apply {
            text = "Отлично 🙂"
            textSize = 9f
            setTextColor(previewPalette.text)
            setPadding(dp(6), dp(3), dp(6), dp(3))
            background = ChatAppearance.messageBubbleDrawable(
                context,
                previewPalette,
                previewPalette.outgoingBubble,
                previewPalette.outgoingBorder,
                isOutgoing = true
            )
        }

        messages.addView(
            incomingMessage,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.START
                bottomMargin = dp(3)
            }
        )

        messages.addView(
            outgoingMessage,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.END
            }
        )

        sample.addView(
            header,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(20)
            )
        )
        sample.addView(
            messages,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        tile.addView(
            sample,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        return tile
    }

    /**
     * Создаёт миниатюру фона с названием и отметкой текущего выбора.
     *
     * @param context Контекст экрана настроек.
     * @param option Параметры отображаемого фона.
     * @param palette Цветовая схема плитки.
     * @param onSelected Действие после сохранения выбранного фона.
     * @return Нажимаемая плитка галереи.
     */
    private fun createWallpaperTile(
        context: Context,
        option: ChatAppearance.WallpaperOption,
        palette: ChatAppearance.Palette,
        onSelected: () -> Unit
    ): View {
        val selected = ChatAppearance.wallpaper(context) == option.id
        val isImage = option.resourceId != null
        val borderColor = if (selected) palette.accent else palette.border
        val tile = FrameLayout(context).apply {
            background = if (isImage) {
                roundedDrawable(context, Color.TRANSPARENT, borderColor)
            } else {
                ChatAppearance.wallpaperDrawable(
                    context,
                    option.id,
                    maxDimension = 480,
                    applyAdjustments = false
                )
            }
            foreground = roundedDrawable(context, Color.TRANSPARENT, borderColor)
            clipToOutline = true
            isClickable = true
            isFocusable = true
            contentDescription = option.title
            setOnClickListener {
                if (ChatAppearance.wallpaper(context) != option.id) {
                    ChatAppearance.setWallpaper(context, option.id)
                    onSelected()
                }
            }
        }

        if (isImage) {
            val image = ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageDrawable(
                    ChatAppearance.wallpaperDrawable(
                        context,
                        option.id,
                        maxDimension = 480,
                        applyAdjustments = false
                    )
                )
            }

            tile.addView(
                image,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }

        val title = TextView(context).apply {
            text = option.title + if (selected) "  ✓" else ""
            textSize = 11f
            typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(5), 0, dp(4), 0)
            setTextColor(if (isImage) Color.WHITE else palette.text)
            background = if (isImage) {
                GradientDrawable().apply {
                    setColor(Color.argb(185, 0, 0, 0))
                }
            } else {
                GradientDrawable().apply {
                    setColor(
                        Color.argb(
                            45,
                            Color.red(palette.background),
                            Color.green(palette.background),
                            Color.blue(palette.background)
                        )
                    )
                }
            }
        }

        tile.addView(
            title,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(28),
                Gravity.BOTTOM
            )
        )

        return tile
    }

    /**
     * Создаёт скруглённый фон элемента выбора цветовой схемы.
     */
    private fun roundedDrawable(
        context: Context,
        color: Int,
        borderColor: Int
    ): android.graphics.drawable.GradientDrawable {
        return android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            setStroke(dp(1), borderColor)
            cornerRadius = dp(10).toFloat()
        }
    }

    /**
     * Создаёт заголовок раздела настроек с цветом текущей палитры.
     */
    private fun sectionTitle(
        context: Context,
        value: String,
        palette: ChatAppearance.Palette
    ): TextView {
        return TextView(context).apply {
            text = value
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(palette.accent)
        }
    }

    /**
     * Преобразует значение в пикселях в плотностно-независимые единицы Android.
     */
    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    /**
     * Форматирует объём дискового кеша в мегабайтах.
     */
    private fun formatSize(bytes: Long): String {
        return String.format(
            Locale.getDefault(),
            "%.1f МБ",
            bytes.toDouble() / MEGABYTE_BYTES
        )
    }

    private companion object {
        const val MEGABYTE_BYTES = 1024L * 1024L
        const val MIN_CACHE_LIMIT_MB = 32
        const val MAX_CACHE_LIMIT_MB = 512
    }
}
