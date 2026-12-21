package com.rokkystudio.okgamerchat

import android.content.Context
import android.graphics.Color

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

    private const val PREFERENCES_NAME = "chat_appearance"
    private const val PREFERENCE_MODE = "mode"
    private const val PREFERENCE_STYLE = "style"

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
     * Создаёт палитру экранов и сообщений для выбранного режима и цветовой схемы.
     *
     * @param context Контекст приложения.
     * @return Набор цветов для построения интерфейса.
     */
    fun palette(context: Context): Palette {
        val dark = mode(context) == MODE_DARK

        return when (style(context)) {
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
