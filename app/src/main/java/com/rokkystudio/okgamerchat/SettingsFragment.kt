package com.rokkystudio.okgamerchat

import android.app.Fragment
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import java.util.Locale

/**
 * Предоставляет настройки оформления чата, медиа-кеша и воспроизведения анимации.
 *
 * Сохраняет режим дня или ночи, цветовую схему пузырьков и фона, лимит дискового кеша
 * и настройку анимации медиафайлов.
 */
class SettingsFragment : Fragment() {

    /**
     * Уведомляет экран приложения об изменении внешнего вида или параметров медиа.
     */
    interface Listener {
        fun onMediaSettingsChanged()
        fun onAppearanceChanged()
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

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            setBackgroundColor(palette.background)
            clipToPadding = false
        }

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(28))
        }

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

        val appearanceHeading = sectionTitle(context, "Оформление", palette)
        val modeLabel = TextView(context).apply {
            text = "Тема приложения"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(palette.text)
        }

        val modeGroup = RadioGroup(context).apply {
            orientation = RadioGroup.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val lightMode = RadioButton(context).apply {
            id = MODE_LIGHT_ID
            text = "День"
            textSize = 14f
            setTextColor(palette.text)
            isChecked = ChatAppearance.mode(context) == ChatAppearance.MODE_LIGHT
        }

        val darkMode = RadioButton(context).apply {
            id = MODE_DARK_ID
            text = "Ночь"
            textSize = 14f
            setTextColor(palette.text)
            isChecked = !lightMode.isChecked
        }

        modeGroup.addView(lightMode)
        modeGroup.addView(darkMode)

        modeGroup.setOnCheckedChangeListener { _, checkedId ->
            val mode = if (checkedId == MODE_LIGHT_ID) {
                ChatAppearance.MODE_LIGHT
            } else {
                ChatAppearance.MODE_DARK
            }

            if (ChatAppearance.mode(context) != mode) {
                ChatAppearance.setMode(context, mode)
                (activity as? Listener)?.onAppearanceChanged()
            }
        }

        val styleLabel = TextView(context).apply {
            text = "Фон и облачка сообщений"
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

        val stylePicker = Button(context).apply {
            text = styleNames[styleValues.indexOf(ChatAppearance.style(context)).coerceAtLeast(0)]
            textSize = 14f
            isAllCaps = false
            setTextColor(palette.text)
            background = roundedDrawable(
                context,
                palette.inputBackground,
                palette.border
            )
            setOnClickListener {
                val selectedIndex = styleValues.indexOf(ChatAppearance.style(context))
                    .coerceAtLeast(0)

                android.app.AlertDialog.Builder(context)
                    .setTitle("Фон и облачка сообщений")
                    .setSingleChoiceItems(styleNames, selectedIndex) { dialog, position ->
                        dialog.dismiss()
                        val style = styleValues[position]
                        if (ChatAppearance.style(context) != style) {
                            ChatAppearance.setStyle(context, style)
                            (activity as? Listener)?.onAppearanceChanged()
                        }
                    }
                    .setNegativeButton("Отмена", null)
                    .show()
            }
        }

        val styleDescription = TextView(context).apply {
            text = "Схема меняет фон переписки, цвета входящих и исходящих сообщений, акценты и элементы редактора."
            textSize = 13f
            setTextColor(palette.muted)
        }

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

        content.addView(heading)
        content.addView(
            description,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(5)
                bottomMargin = dp(24)
            }
        )
        content.addView(appearanceHeading)
        content.addView(
            modeLabel,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(12)
            }
        )
        content.addView(
            modeGroup,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(4)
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
            stylePicker,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(50)
            ).apply {
                topMargin = dp(4)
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

        return scroll
    }

    /**
     * Создаёт заголовок раздела настроек с цветом текущей палитры.
     */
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
        const val MODE_LIGHT_ID = 1001
        const val MODE_DARK_ID = 1002
    }
}
