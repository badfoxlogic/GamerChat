package com.rokkystudio.okgamerchat

import android.content.Context
import java.io.Closeable
import java.io.File
import java.security.MessageDigest

/**
 * Управляет локальным LRU-кешем медиафайлов с ограничением размера и фиксацией активного использования.
 *
 * Файлы идентифицируются по URL, а лимит кеша сохраняется в настройках приложения.
 * При нехватке места удаляются самые давно использовавшиеся файлы, которые не открыты плеером.
 */
class MediaCache(context: Context) {

    private val cacheDirectory = File(context.cacheDir, "okgamer_media")
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val lock = Any()
    private val activeFiles = HashMap<String, Int>()

    init {
        cacheDirectory.mkdirs()
        trimToLimit()
    }

    /**
     * Возвращает файл кеша по URL и обновляет время последнего доступа.
     */
    fun getFile(url: String): File? {
        synchronized(lock) {
            val file = fileFor(url)
            if (!file.isFile) {
                return null
            }

            file.setLastModified(System.currentTimeMillis())
            return file
        }
    }

    /**
     * Сохраняет содержимое по URL, предварительно освобождая место в соответствии с лимитом кеша.
     */
    fun put(url: String, content: ByteArray): File? {
        if (content.isEmpty()) {
            return null
        }

        synchronized(lock) {
            val target = fileFor(url)
            if (target.isFile) {
                target.setLastModified(System.currentTimeMillis())
                return target
            }

            val limit = maxBytes
            if (content.size.toLong() > limit || !makeRoom(content.size.toLong())) {
                return null
            }

            if (!cacheDirectory.exists() && !cacheDirectory.mkdirs()) {
                return null
            }

            val temporary = File(cacheDirectory, target.name + ".tmp")
            return try {
                temporary.outputStream().buffered().use { output ->
                    output.write(content)
                }

                if (!temporary.renameTo(target)) {
                    temporary.copyTo(target, overwrite = true)
                    temporary.delete()
                }

                target.setLastModified(System.currentTimeMillis())
                target
            } catch (exception: Exception) {
                temporary.delete()
                target.delete()
                null
            }
        }
    }

    /**
     * Открывает кешированный файл и фиксирует его использование до закрытия возвращённого объекта.
     */
    fun acquire(url: String): Lease? {
        synchronized(lock) {
            val file = fileFor(url)
            if (!file.isFile) {
                return null
            }

            file.setLastModified(System.currentTimeMillis())
            activeFiles[file.name] = (activeFiles[file.name] ?: 0) + 1
            return Lease(file)
        }
    }

    /**
     * Возвращает настройку воспроизведения анимированных изображений и смайлов.
     */
    fun areAnimationsEnabled(): Boolean {
        return preferences.getBoolean(KEY_ANIMATIONS_ENABLED, true)
    }

    /**
     * Сохраняет настройку воспроизведения анимированных изображений и смайлов.
     */
    fun setAnimationsEnabled(enabled: Boolean) {
        preferences.edit().putBoolean(KEY_ANIMATIONS_ENABLED, enabled).apply()
    }

    /**
     * Возвращает текущий объём данных и установленный лимит кеша.
     */
    fun stats(): Stats {
        synchronized(lock) {
            return Stats(
                sizeBytes = cachedFiles().sumOf(File::length),
                limitBytes = maxBytes,
                activeFiles = activeFiles.size
            )
        }
    }

    /**
     * Сохраняет новый лимит кеша и удаляет самые старые неиспользуемые файлы при необходимости.
     */
    fun setLimitBytes(value: Long): Stats {
        val limit = value.coerceIn(MIN_LIMIT_BYTES, MAX_LIMIT_BYTES)
        preferences.edit().putLong(KEY_LIMIT_BYTES, limit).apply()
        trimToLimit()
        return stats()
    }

    /**
     * Удаляет неиспользуемые файлы кеша, сохраняя открытые аудиоплеером ресурсы.
     */
    fun clearUnused(): Stats {
        synchronized(lock) {
            cachedFiles()
                .filterNot { activeFiles.containsKey(it.name) }
                .forEach(File::delete)
        }

        return stats()
    }

    /**
     * Освобождает место до установленного лимита, не затрагивая активные файлы.
     */
    private fun trimToLimit() {
        synchronized(lock) {
            var excess = cachedFiles().sumOf(File::length) - maxBytes
            if (excess <= 0L) {
                return
            }

            cachedFiles()
                .filterNot { activeFiles.containsKey(it.name) }
                .sortedBy(File::lastModified)
                .forEach { file ->
                    if (excess > 0L) {
                        val size = file.length()
                        if (file.delete()) {
                            excess -= size
                        }
                    }
                }
        }
    }

    /**
     * Удаляет старые неиспользуемые файлы, пока не освободится место для новой записи.
     */
    private fun makeRoom(requiredBytes: Long): Boolean {
        var excess = cachedFiles().sumOf(File::length) + requiredBytes - maxBytes
        if (excess <= 0L) {
            return true
        }

        cachedFiles()
            .filterNot { activeFiles.containsKey(it.name) }
            .sortedBy(File::lastModified)
            .forEach { file ->
                if (excess > 0L) {
                    val size = file.length()
                    if (file.delete()) {
                        excess -= size
                    }
                }
            }

        return excess <= 0L
    }

    /**
     * Возвращает список завершённых файлов кеша без временных файлов записи.
     */
    private fun cachedFiles(): List<File> {
        return cacheDirectory.listFiles()
            ?.filter { it.isFile && !it.name.endsWith(".tmp") }
            .orEmpty()
    }

    /**
     * Создаёт стабильное имя файла кеша на основе URL ресурса.
     */
    private fun fileFor(url: String): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(url.toByteArray(Charsets.UTF_8))
        val key = buildString(digest.size * 2) {
            digest.forEach { byte ->
                append("%02x".format(byte.toInt() and 0xff))
            }
        }

        return File(cacheDirectory, "$key.media")
    }

    /**
     * Уменьшает счётчик активных обращений к файлу после завершения воспроизведения.
     */
    private fun release(file: File) {
        synchronized(lock) {
            val count = activeFiles[file.name] ?: return
            if (count <= 1) {
                activeFiles.remove(file.name)
            } else {
                activeFiles[file.name] = count - 1
            }

            trimToLimit()
        }
    }

    /**
     * Содержит ссылку на кешированный файл, исключённый из LRU-очистки на время использования.
     */
    inner class Lease internal constructor(
        val file: File
    ) : Closeable {

        private var closed = false

        /**
         * Освобождает активную ссылку на файл и делает его доступным для очистки кеша.
         */
        override fun close() {
            if (closed) {
                return
            }

            closed = true
            release(file)
        }
    }

    /**
     * Содержит размер кеша, его лимит и число файлов, используемых в данный момент.
     */
    data class Stats(
        val sizeBytes: Long,
        val limitBytes: Long,
        val activeFiles: Int
    )

    private val maxBytes: Long
        get() = preferences.getLong(KEY_LIMIT_BYTES, DEFAULT_LIMIT_BYTES)

    private companion object {
        const val PREFERENCES_NAME = "media_cache_settings"
        const val KEY_LIMIT_BYTES = "limit_bytes"
        const val KEY_ANIMATIONS_ENABLED = "animations_enabled"

        const val DEFAULT_LIMIT_BYTES = 128L * 1024L * 1024L
        const val MIN_LIMIT_BYTES = 16L * 1024L * 1024L
        const val MAX_LIMIT_BYTES = 1024L * 1024L * 1024L
    }
}
