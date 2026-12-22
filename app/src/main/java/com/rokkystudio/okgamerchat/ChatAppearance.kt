package com.rokkystudio.okgamerchat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable

/**
 * Хранит выбранный режим оформления и цветовую схему чата.
 *
 * Палитра содержит цвета системных панелей, списка диалогов, фона переписки,
 * пузырьков сообщений, редактора, вложений и подписей.
 */
internal object ChatAppearance {

    const val MODE_LIGHT = "light"
    const val MODE_DARK = "dark"

    const val STYLE_TELEGRAM = "telegram"
    const val STYLE_OCEAN = "ocean"
    const val STYLE_GRAPHITE = "graphite"
    const val STYLE_FOREST = "forest"
    const val STYLE_LAVENDER = "lavender"

    const val WALLPAPER_NONE = "none"
    const val WALLPAPER_01 = "wallpaper_01"
    const val WALLPAPER_02 = "wallpaper_02"
    const val WALLPAPER_03 = "wallpaper_03"
    const val WALLPAPER_04 = "wallpaper_04"
    const val WALLPAPER_05 = "wallpaper_05"

    private const val PREFERENCES_NAME = "chat_appearance"
    private const val PREFERENCE_MODE = "mode"
    private const val PREFERENCE_STYLE = "style"
    private const val PREFERENCE_WALLPAPER = "wallpaper"
    private const val PREFERENCE_WALLPAPER_BRIGHTNESS = "wallpaper_brightness"
    private const val PREFERENCE_WALLPAPER_CONTRAST = "wallpaper_contrast"
    private const val MAX_WALLPAPER_DECODE_DIMENSION = 1440

    /**
     * Описывает встроенный фон переписки.
     *
     * @property id Идентификатор фона, сохраняемый в настройках.
     * @property title Название фона в галерее.
     * @property resourceId Идентификатор изображения Android или null для цветового фона.
     */
    data class WallpaperOption(
        val id: String,
        val title: String,
        val resourceId: Int?
    )

    val WALLPAPER_OPTIONS = listOf(
        WallpaperOption(WALLPAPER_NONE, "Без изображения", null),
        WallpaperOption(WALLPAPER_01, "Фон 1", R.drawable.chat_wallpaper_01),
        WallpaperOption(WALLPAPER_02, "Фон 2", R.drawable.chat_wallpaper_02),
        WallpaperOption(WALLPAPER_03, "Фон 3", R.drawable.chat_wallpaper_03),
        WallpaperOption(WALLPAPER_04, "Фон 4", R.drawable.chat_wallpaper_04),
        WallpaperOption(WALLPAPER_05, "Фон 5", R.drawable.chat_wallpaper_05)
    )

    /**
     * Содержит цвета интерфейса для выбранного режима и оформления переписки.
     *
     * @property header Цвет верхней панели приложения.
     * @property headerDark Цвет системной статусной панели.
     * @property headerLight Цвет кнопок верхней панели.
     * @property accent Основной акцентный цвет.
     * @property accentDark Акцентный цвет текста и вторичных действий.
     * @property background Основной фон экранов.
     * @property statusBackground Фон строки состояния чата.
     * @property inputBackground Фон редактора сообщения.
     * @property buttonLight Фон вторичных круглых кнопок.
     * @property incomingBubble Фон входящего сообщения.
     * @property outgoingBubble Фон исходящего сообщения.
     * @property outgoingBorder Рамка исходящего сообщения.
     * @property privateBubble Фон сообщения с личным адресатом.
     * @property privateBorder Рамка сообщения с личным адресатом.
     * @property border Основной цвет границ.
     * @property text Основной цвет текста.
     * @property muted Цвет вторичного текста.
     * @property name Цвет имени участника и ссылок.
     * @property replyBackground Фон панели ответа.
     * @property recordBackground Фон панели записи голоса.
     * @property recordText Цвет текста панели записи голоса.
     * @property imagePlaceholder Фон миниатюры до загрузки изображения.
     * @property audioBackground Фон аудиоплеера.
     * @property wallpaperStart Начальный цвет градиента фона переписки.
     * @property wallpaperEnd Конечный цвет градиента фона переписки.
     */
    data class Palette(
        val header: Int,
        val headerDark: Int,
        val headerLight: Int,
        val accent: Int,
        val accentDark: Int,
        val background: Int,
        val statusBackground: Int,
        val inputBackground: Int,
        val buttonLight: Int,
        val incomingBubble: Int,
        val outgoingBubble: Int,
        val outgoingBorder: Int,
        val privateBubble: Int,
        val privateBorder: Int,
        val border: Int,
        val text: Int,
        val muted: Int,
        val name: Int,
        val replyBackground: Int,
        val recordBackground: Int,
        val recordText: Int,
        val imagePlaceholder: Int,
        val audioBackground: Int,
        val wallpaperStart: Int,
        val wallpaperEnd: Int
    )

    /**
     * Возвращает сохранённый режим интерфейса.
     *
     * @param context Контекст приложения.
     * @return MODE_LIGHT или MODE_DARK; при первом запуске используется MODE_DARK.
     */
    fun mode(context: Context): String {
        return preferences(context).getString(PREFERENCE_MODE, MODE_DARK) ?: MODE_DARK
    }

    /**
     * Сохраняет режим дневного или ночного оформления.
     *
     * @param context Контекст приложения.
     * @param mode Идентификатор MODE_LIGHT или MODE_DARK.
     */
    fun setMode(context: Context, mode: String) {
        require(mode == MODE_LIGHT || mode == MODE_DARK)
        preferences(context).edit().putString(PREFERENCE_MODE, mode).apply()
    }

    /**
     * Возвращает сохранённую цветовую схему переписки.
     *
     * @param context Контекст приложения.
     * @return Идентификатор одной из поддерживаемых схем.
     */
    fun style(context: Context): String {
        return preferences(context).getString(PREFERENCE_STYLE, STYLE_TELEGRAM)
            ?: STYLE_TELEGRAM
    }

    /**
     * Сохраняет цветовую схему переписки.
     *
     * @param context Контекст приложения.
     * @param style Идентификатор поддерживаемой схемы.
     */
    fun setStyle(context: Context, style: String) {
        require(style in STYLES)
        preferences(context).edit().putString(PREFERENCE_STYLE, style).apply()
    }

    /**
     * Возвращает сохранённый фон переписки.
     *
     * @param context Контекст приложения.
     * @return Идентификатор выбранного изображения или WALLPAPER_NONE.
     */
    fun wallpaper(context: Context): String {
        val selected = preferences(context).getString(
            PREFERENCE_WALLPAPER,
            WALLPAPER_NONE
        ) ?: WALLPAPER_NONE

        return if (WALLPAPER_OPTIONS.any { it.id == selected }) {
            selected
        } else {
            WALLPAPER_NONE
        }
    }

    /**
     * Сохраняет выбранный фон переписки.
     *
     * @param context Контекст приложения.
     * @param wallpaperId Идентификатор одного из элементов WALLPAPER_OPTIONS.
     */
    fun setWallpaper(context: Context, wallpaperId: String) {
        require(WALLPAPER_OPTIONS.any { it.id == wallpaperId })
        preferences(context).edit().putString(PREFERENCE_WALLPAPER, wallpaperId).apply()
    }

    /**
     * Возвращает сохранённую яркость изображения фона.
     *
     * @param context Контекст приложения.
     * @return Значение яркости от 0 до 200; 100 соответствует исходному изображению.
     */
    fun wallpaperBrightness(context: Context): Int {
        return preferences(context).getInt(PREFERENCE_WALLPAPER_BRIGHTNESS, 100)
            .coerceIn(0, 200)
    }

    /**
     * Сохраняет яркость изображения фона.
     *
     * @param context Контекст приложения.
     * @param brightness Значение яркости от 0 до 200.
     */
    fun setWallpaperBrightness(context: Context, brightness: Int) {
        preferences(context).edit()
            .putInt(PREFERENCE_WALLPAPER_BRIGHTNESS, brightness.coerceIn(0, 200))
            .apply()
    }

    /**
     * Возвращает сохранённую контрастность изображения фона.
     *
     * @param context Контекст приложения.
     * @return Значение контрастности от 0 до 200; 100 соответствует исходному изображению.
     */
    fun wallpaperContrast(context: Context): Int {
        return preferences(context).getInt(PREFERENCE_WALLPAPER_CONTRAST, 100)
            .coerceIn(0, 200)
    }

    /**
     * Сохраняет контрастность изображения фона.
     *
     * @param context Контекст приложения.
     * @param contrast Значение контрастности от 0 до 200.
     */
    fun setWallpaperContrast(context: Context, contrast: Int) {
        preferences(context).edit()
            .putInt(PREFERENCE_WALLPAPER_CONTRAST, contrast.coerceIn(0, 200))
            .apply()
    }

    /**
     * Создаёт фон переписки с выбранным изображением и параметром применения яркости и контрастности.
     *
     * При выборе WALLPAPER_NONE используется градиент текущей цветовой схемы.
     * Яркость и контрастность применяются только при включённом applyAdjustments.
     *
     * @param context Контекст приложения.
     * @param wallpaperId Идентификатор фона; по умолчанию используется сохранённый фон.
     * @param maxDimension Максимальная сторона декодируемого изображения в пикселях.
     * @param applyAdjustments Признак применения сохранённых яркости и контрастности.
     * @return Изображение с центральным кадрированием или градиент темы, с цветовой коррекцией при включённом applyAdjustments.
     */
    fun wallpaperDrawable(
        context: Context,
        wallpaperId: String = wallpaper(context),
        maxDimension: Int = MAX_WALLPAPER_DECODE_DIMENSION,
        applyAdjustments: Boolean = true
    ): Drawable {
        val option = WALLPAPER_OPTIONS.firstOrNull { it.id == wallpaperId }
            ?: WALLPAPER_OPTIONS.first()
        val resourceId = option.resourceId
        val drawable = if (resourceId == null) {
            val colors = palette(context)
            GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(colors.wallpaperStart, colors.wallpaperEnd)
            )
        } else {
            val bounds = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeResource(context.resources, resourceId, bounds)

            var sampleSize = 1
            while (
                maxOf(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) >
                maxDimension
            ) {
                sampleSize *= 2
            }

            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val bitmap = BitmapFactory.decodeResource(context.resources, resourceId, options)
                ?: return wallpaperDrawable(context, WALLPAPER_NONE, maxDimension, applyAdjustments)

            CenterCropDrawable(bitmap)
        }

        return if (applyAdjustments) {
            applyWallpaperAdjustments(
                drawable,
                wallpaperBrightness(context),
                wallpaperContrast(context)
            )
        } else {
            drawable
        }
    }

    /**
     * Применяет яркость и контрастность к растровому или градиентному фону.
     *
     * @param drawable Исходное изображение или градиент.
     * @param brightness Яркость от 0 до 200.
     * @param contrast Контрастность от 0 до 200.
     * @return Drawable с матрицей цветовой коррекции.
     */
    /**
     * Создаёт цветовой фильтр яркости и контрастности фона.
     *
     * @param brightness Яркость от 0 до 200.
     * @param contrast Контрастность от 0 до 200.
     * @return Фильтр цветовой коррекции с сохранением прозрачности изображения.
     */
    fun wallpaperColorFilter(brightness: Int, contrast: Int): ColorFilter {
        val contrastFactor = contrast.coerceIn(0, 200) / 100f
        val brightnessOffset = (brightness.coerceIn(0, 200) - 100) * 1.28f
        val offset = (1f - contrastFactor) * 128f + brightnessOffset
        val colorMatrix = ColorMatrix(
            floatArrayOf(
                contrastFactor, 0f, 0f, 0f, offset,
                0f, contrastFactor, 0f, 0f, offset,
                0f, 0f, contrastFactor, 0f, offset,
                0f, 0f, 0f, 1f, 0f
            )
        )

        return ColorMatrixColorFilter(colorMatrix)
    }

    /**
     * Применяет сохранённые настройки цветовой коррекции к изображению или градиенту фона.
     *
     * @param drawable Исходное изображение или градиент.
     * @param brightness Яркость от 0 до 200.
     * @param contrast Контрастность от 0 до 200.
     * @return Drawable с матрицей цветовой коррекции.
     */
    private fun applyWallpaperAdjustments(
        drawable: Drawable,
        brightness: Int,
        contrast: Int
    ): Drawable {
        drawable.colorFilter = wallpaperColorFilter(brightness, contrast)
        return drawable
    }

    /**
     * Создаёт градиентный фон пузырька сообщения в стиле выбранной цветовой схемы.
     *
     * @param context Контекст приложения для расчёта размеров.
     * @param colors Палитра текущего оформления.
     * @param color Базовый цвет пузырька.
     * @param borderColor Цвет границы пузырька.
     * @param isOutgoing Признак исходящего сообщения.
     * @param isUnread Признак непрочитанного сообщения.
     * @return Градиентный фон пузырька с закруглением и угловым акцентом.
     */
    fun messageBubbleDrawable(
        context: Context,
        colors: Palette,
        color: Int,
        borderColor: Int,
        isOutgoing: Boolean,
        isUnread: Boolean = false
    ): GradientDrawable {
        val intensity = if (isUnread) 1.45f else 1f
        val startTarget = if (isOutgoing) colors.accent else colors.background
        val endTarget = if (isOutgoing) colors.accentDark else colors.background
        val startRatio = (if (isOutgoing) 0.30f else 0.025f) * intensity
        val endRatio = (if (isOutgoing) 0.20f else 0.065f) * intensity
        val density = context.resources.displayMetrics.density
        val radius = 18f * density
        val tailRadius = 6f * density

        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                blendBubbleColors(color, startTarget, startRatio),
                blendBubbleColors(color, endTarget, endRatio)
            )
        ).apply {
            setStroke(
                (if (isUnread) 2f else 1f).times(density).toInt().coerceAtLeast(1),
                if (isUnread) colors.accent else borderColor
            )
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

    /**
     * Смешивает цвета градиента пузырька с сохранением исходной прозрачности.
     *
     * @param color Исходный цвет сообщения.
     * @param target Цвет направления градиента.
     * @param ratio Доля целевого цвета в диапазоне от 0 до 1.
     * @return Цвет промежуточной точки градиента.
     */
    private fun blendBubbleColors(color: Int, target: Int, ratio: Float): Int {
        val amount = ratio.coerceIn(0f, 1f)
        val inverse = 1f - amount

        return Color.argb(
            (Color.alpha(color) * inverse + Color.alpha(target) * amount).toInt(),
            (Color.red(color) * inverse + Color.red(target) * amount).toInt(),
            (Color.green(color) * inverse + Color.green(target) * amount).toInt(),
            (Color.blue(color) * inverse + Color.blue(target) * amount).toInt()
        )
    }

    /**
     * Создаёт палитру экранов и сообщений для сохранённого режима и цветовой схемы.
     *
     * @param context Контекст приложения.
     * @return Набор цветов для построения интерфейса.
     */
    fun palette(context: Context): Palette {
        return palette(context, style(context))
    }

    /**
     * Создаёт палитру экранов и сообщений для указанной цветовой схемы и сохранённого режима.
     *
     * @param context Контекст приложения.
     * @param styleId Идентификатор цветовой схемы из набора STYLES.
     * @return Набор цветов для предварительного просмотра выбранной схемы.
     */
    fun palette(context: Context, styleId: String): Palette {
        require(styleId in STYLES)

        val dark = mode(context) == MODE_DARK

        return when (styleId) {
            STYLE_OCEAN -> if (dark) {
                palette(
                    "#173247", "#102536", "#25445D", "#4BA7C8", "#73C5DF",
                    "#101F2B", "#172B3A", "#1B2C3A", "#21394B",
                    "#1C3447", "#245B70", "#347A91", "#493C26", "#9A7842",
                    "#2D4352", "#F0F5F8", "#91A6B5", "#83C8E2",
                    "#20394B", "#492B2D", "#F0A3A0", "#263C4B", "#1B3545",
                    "#0C1D2A", "#163247"
                )
            } else {
                palette(
                    "#24627D", "#1B4D65", "#347D9C", "#2786AA", "#176B8A",
                    "#EDF4F8", "#F5F9FC", "#FFFFFF", "#E1EDF3",
                    "#FFFFFF", "#D9EFF7", "#B8DCE9", "#FFF2D9", "#E6C47E",
                    "#D8E4EA", "#233C4B", "#7A929F", "#24708E",
                    "#DDEBF2", "#FFE9E6", "#A44D49", "#DDE9EF", "#E8F1F5",
                    "#D8E7EF", "#E8F1F5"
                )
            }

            STYLE_GRAPHITE -> if (dark) {
                palette(
                    "#30343A", "#202328", "#41464E", "#8EA4BB", "#B4C5D5",
                    "#171A1F", "#20242A", "#252A31", "#30363F",
                    "#262B32", "#3B4856", "#596B7E", "#4A3A25", "#967746",
                    "#353B44", "#F0F2F5", "#929AA5", "#AABDD1",
                    "#292E35", "#4A2B2A", "#F0A09A", "#2D333B", "#282E36",
                    "#15181D", "#20252B"
                )
            } else {
                palette(
                    "#4C5663", "#37414D", "#667381", "#627E9B", "#435E7A",
                    "#F0F2F4", "#F8F9FA", "#FFFFFF", "#E5E9ED",
                    "#FFFFFF", "#E2EAF1", "#CBD7E0", "#FFF1D9", "#E4C17A",
                    "#DCE1E5", "#28333D", "#78838D", "#526A80",
                    "#E7EBEF", "#FFE9E6", "#A44D49", "#E4E8EC", "#E5EAEE",
                    "#E8EBEF", "#F1F3F5"
                )
            }

            STYLE_FOREST -> if (dark) {
                palette(
                    "#1C3A31", "#142A23", "#285244", "#59B88C", "#7CD3AA",
                    "#101F1A", "#172820", "#1C2C24", "#21382D",
                    "#20372D", "#315D47", "#4C896A", "#4A3C24", "#927544",
                    "#2C4538", "#EFF6F0", "#93A99B", "#7AC9A1",
                    "#223B30", "#482C2B", "#F0A09A", "#2A4034", "#20382D",
                    "#0D1C16", "#173025"
                )
            } else {
                palette(
                    "#28624C", "#1E4B39", "#347C60", "#2E9667", "#23784F",
                    "#EEF5F0", "#F7FAF7", "#FFFFFF", "#E1EEE5",
                    "#FFFFFF", "#DDF1E4", "#BFDCCB", "#FFF1D9", "#E3C27E",
                    "#D8E6DC", "#263C30", "#7E9485", "#2F805A",
                    "#E0EDE4", "#FFE9E6", "#A44D49", "#DFEBE3", "#E4EFE7",
                    "#D9E8DF", "#EAF3EC"
                )
            }

            STYLE_LAVENDER -> if (dark) {
                palette(
                    "#382F4C", "#292238", "#493C62", "#A88BD6", "#C7ADEB",
                    "#1C1728", "#282136", "#2C253B", "#372D49",
                    "#342B45", "#514069", "#715A91", "#4C3B27", "#9B7C4C",
                    "#40354F", "#F5F0FA", "#A99CB9", "#C0A5E8",
                    "#362E48", "#4B2D32", "#F0A1AA", "#3A304B", "#372D47",
                    "#191525", "#282137"
                )
            } else {
                palette(
                    "#65527F", "#4D3F65", "#796294", "#8869AD", "#6C508F",
                    "#F3EFF8", "#FAF8FC", "#FFFFFF", "#EAE3F2",
                    "#FFFFFF", "#E9E0F4", "#D2C3E5", "#FFF1DB", "#E6C47E",
                    "#E2DAEC", "#342A40", "#8E819C", "#765994",
                    "#EBE4F3", "#FFE9E8", "#A44D49", "#E7E0EF", "#ECE5F3",
                    "#EAE4F1", "#F4F0F8"
                )
            }

            else -> if (dark) {
                palette(
                    "#17212B", "#101820", "#243343", "#5AA7E8", "#83C5F5",
                    "#0E1721", "#17212B", "#1B2733", "#223244",
                    "#182533", "#2B5278", "#3C709D", "#473B25", "#937744",
                    "#293846", "#F2F5F8", "#8B9AA8", "#78B7E8",
                    "#1D2B38", "#482A2A", "#F0A09A", "#243442", "#1B2B38",
                    "#0C1620", "#152330"
                )
            } else {
                palette(
                    "#2875A6", "#1F5C85", "#398BBE", "#2993C8", "#1679AA",
                    "#EEF3F6", "#F8FAFC", "#FFFFFF", "#E3EDF3",
                    "#FFFFFF", "#D9F0F5", "#B9DCE4", "#FFF1D9", "#E6C47E",
                    "#DCE5EA", "#283A45", "#81929D", "#287CA7",
                    "#E1EDF2", "#FFE9E6", "#A44D49", "#E3EDF1", "#E5EEF2",
                    "#DCE8EE", "#EAF1F5"
                )
            }
        }
    }

    private fun palette(
        header: String,
        headerDark: String,
        headerLight: String,
        accent: String,
        accentDark: String,
        background: String,
        statusBackground: String,
        inputBackground: String,
        buttonLight: String,
        incomingBubble: String,
        outgoingBubble: String,
        outgoingBorder: String,
        privateBubble: String,
        privateBorder: String,
        border: String,
        text: String,
        muted: String,
        name: String,
        replyBackground: String,
        recordBackground: String,
        recordText: String,
        imagePlaceholder: String,
        audioBackground: String,
        wallpaperStart: String,
        wallpaperEnd: String
    ): Palette {
        return Palette(
            Color.parseColor(header),
            Color.parseColor(headerDark),
            Color.parseColor(headerLight),
            Color.parseColor(accent),
            Color.parseColor(accentDark),
            Color.parseColor(background),
            Color.parseColor(statusBackground),
            Color.parseColor(inputBackground),
            Color.parseColor(buttonLight),
            Color.parseColor(incomingBubble),
            Color.parseColor(outgoingBubble),
            Color.parseColor(outgoingBorder),
            Color.parseColor(privateBubble),
            Color.parseColor(privateBorder),
            Color.parseColor(border),
            Color.parseColor(text),
            Color.parseColor(muted),
            Color.parseColor(name),
            Color.parseColor(replyBackground),
            Color.parseColor(recordBackground),
            Color.parseColor(recordText),
            Color.parseColor(imagePlaceholder),
            Color.parseColor(audioBackground),
            Color.parseColor(wallpaperStart),
            Color.parseColor(wallpaperEnd)
        )
    }

    private fun preferences(context: Context) =
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    private val STYLES = setOf(
        STYLE_TELEGRAM,
        STYLE_OCEAN,
        STYLE_GRAPHITE,
        STYLE_FOREST,
        STYLE_LAVENDER
    )
}

/**
 * Отображает растровое изображение фона с центральным кадрированием под размеры области.
 *
 * @property bitmap Декодированное изображение фона.
 */
private class CenterCropDrawable(
    private val bitmap: Bitmap
) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    /**
     * Рисует изображение с сохранением пропорций и заполнением всех границ Drawable.
     */
    override fun draw(canvas: Canvas) {
        val bounds = bounds
        if (bounds.width() <= 0 || bounds.height() <= 0) {
            return
        }

        val scale = maxOf(
            bounds.width().toFloat() / bitmap.width,
            bounds.height().toFloat() / bitmap.height
        )
        val width = bitmap.width * scale
        val height = bitmap.height * scale
        val left = bounds.centerX() - width / 2f
        val top = bounds.centerY() - height / 2f

        canvas.drawBitmap(
            bitmap,
            null,
            RectF(left, top, left + width, top + height),
            paint
        )
    }

    /**
     * Возвращает исходную ширину декодированного изображения.
     */
    override fun getIntrinsicWidth(): Int {
        return bitmap.width
    }

    /**
     * Возвращает исходную высоту декодированного изображения.
     */
    override fun getIntrinsicHeight(): Int {
        return bitmap.height
    }

    /**
     * Устанавливает прозрачность изображения.
     */
    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    /**
     * Устанавливает цветовой фильтр изображения.
     */
    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    /**
     * Возвращает формат непрозрачного растрового изображения.
     */
    @Suppress("DEPRECATION")
    override fun getOpacity(): Int {
        return PixelFormat.OPAQUE
    }
}
