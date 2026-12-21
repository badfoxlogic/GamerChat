package com.rokkystudio.okgamerchat

import android.content.ContentResolver
import android.net.Uri
import android.webkit.CookieManager
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Передаёт изображения и аудиофайлы штатным загрузчикам чата OKgamer.
 *
 * @param contentResolver Открывает URI файлов, выбранных пользователем в Android.
 */
class OkgamerUploader(
    private val contentResolver: ContentResolver
) {

    /**
     * Загружает изображение размером не более 2 МБ в архив вложений чата.
     */
    fun uploadImage(uri: Uri, userHash: String): UploadResult {
        val mimeType = contentResolver.getType(uri) ?: "image/jpeg"

        if (!mimeType.startsWith("image/")) {
            return UploadResult(false, error = "Выбранный файл не является изображением")
        }

        val bytes = contentResolver.openInputStream(uri)?.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var totalBytes = 0L

            while (true) {
                val bytesRead = input.read(buffer)
                if (bytesRead < 0) {
                    break
                }

                totalBytes += bytesRead
                if (totalBytes > MAX_IMAGE_SIZE_BYTES) {
                    return UploadResult(false, error = "Изображение превышает 2 МБ")
                }

                output.write(buffer, 0, bytesRead)
            }

            output.toByteArray()
        } ?: return UploadResult(false, error = "Не удалось открыть изображение")

        val extension = when (mimeType.lowercase()) {
            "image/png" -> "png"
            "image/gif" -> "gif"
            "image/webp" -> "webp"
            else -> "jpg"
        }

        return upload(
            endpoint = IMAGE_UPLOAD_URL,
            fieldName = "image",
            filename = "image-" + System.currentTimeMillis() + "." + extension,
            mimeType = mimeType,
            bytes = bytes,
            userHash = userHash
        )
    }

    /**
     * Загружает MP3-файл или запись с микрофона в аудиоархив чата.
     */
    fun uploadAudio(file: File, userHash: String): UploadResult {
        if (!file.isFile || !file.name.endsWith(".mp3", ignoreCase = true)) {
            return UploadResult(false, error = "Для аудиосообщений требуется MP3")
        }

        if (file.length() > MAX_AUDIO_SIZE_BYTES) {
            return UploadResult(false, error = "Аудиофайл превышает 6 МБ")
        }

        val bytes = file.readBytes()

        return upload(
            endpoint = AUDIO_UPLOAD_URL,
            fieldName = "audio",
            filename = file.name,
            mimeType = "audio/mpeg",
            bytes = bytes,
            userHash = userHash
        )
    }

    /**
     * Выполняет multipart-запрос с cookies и CSRF-токеном текущей сессии.
     */
    private fun upload(
        endpoint: String,
        fieldName: String,
        filename: String,
        mimeType: String,
        bytes: ByteArray,
        userHash: String
    ): UploadResult {
        val boundary = "OKGamerChat-" + System.currentTimeMillis()
        val connection = URL(endpoint).openConnection() as HttpURLConnection

        return try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.connectTimeout = 20000
            connection.readTimeout = 60000
            connection.useCaches = false
            connection.setRequestProperty(
                "Content-Type",
                "multipart/form-data; boundary=" + boundary
            )
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("X-Requested-With", "XMLHttpRequest")
            connection.setRequestProperty("Origin", SITE_ORIGIN)
            connection.setRequestProperty("Referer", CHAT_PAGE_URL)
            CookieManager.getInstance().getCookie(SITE_ORIGIN)?.let {
                connection.setRequestProperty("Cookie", it)
            }

            connection.outputStream.use { output ->
                writeFilePart(
                    output = output,
                    boundary = boundary,
                    fieldName = fieldName,
                    filename = filename,
                    mimeType = mimeType,
                    bytes = bytes
                )
                writeTextPart(
                    output = output,
                    boundary = boundary,
                    fieldName = "user_hash",
                    value = userHash
                )
                writeUtf8(output, "--" + boundary + "--\r\n")
            }

            val responseCode = connection.responseCode
            val responseStream = if (responseCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val responseText = responseStream?.bufferedReader(Charsets.UTF_8)?.use {
                it.readText()
            }.orEmpty()

            val json = try {
                JSONObject(responseText.removePrefix("\uFEFF").trim())
            } catch (exception: Exception) {
                val responsePreview = responseText
                    .replace(Regex("\\s+"), " ")
                    .trim()
                    .take(220)

                return UploadResult(
                    false,
                    error = if (responsePreview.isBlank()) {
                        "Сервер вернул пустой ответ: HTTP $responseCode"
                    } else {
                        "Сервер вернул неожиданный ответ HTTP $responseCode: $responsePreview"
                    }
                )
            }

            if (responseCode !in 200..299 || !json.optBoolean("ok")) {
                UploadResult(
                    false,
                    error = json.optString("error").ifBlank {
                        "Сайт отклонил загрузку файла: HTTP $responseCode"
                    }
                )
            } else {
                val uploadedFile = json.optString("file")

                if (uploadedFile.isBlank() || uploadedFile == "null") {
                    UploadResult(
                        false,
                        error = "Сервер подтвердил запрос без адреса загруженного файла"
                    )
                } else {
                    UploadResult(
                        success = true,
                        file = uploadedFile
                    )
                }
            }
        } catch (exception: Exception) {
            UploadResult(
                false,
                error = exception.message ?: "Ошибка соединения с OKgamer"
            )
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Записывает файловую часть multipart-тела.
     */
    private fun writeFilePart(
        output: OutputStream,
        boundary: String,
        fieldName: String,
        filename: String,
        mimeType: String,
        bytes: ByteArray
    ) {
        val safeFilename = filename
            .replace("\\", "_")
            .replace("\"", "_")
            .replace("\r", "")
            .replace("\n", "")

        writeUtf8(output, "--" + boundary + "\r\n")
        writeUtf8(
            output,
            "Content-Disposition: form-data; name=\"" + fieldName +
                "\"; filename=\"" + safeFilename + "\"\r\n"
        )
        writeUtf8(output, "Content-Type: " + mimeType + "\r\n\r\n")
        output.write(bytes)
        writeUtf8(output, "\r\n")
    }

    /**
     * Записывает текстовое поле multipart-тела.
     */
    private fun writeTextPart(
        output: OutputStream,
        boundary: String,
        fieldName: String,
        value: String
    ) {
        writeUtf8(output, "--" + boundary + "\r\n")
        writeUtf8(
            output,
            "Content-Disposition: form-data; name=\"" + fieldName + "\"\r\n\r\n"
        )
        writeUtf8(output, value)
        writeUtf8(output, "\r\n")
    }

    /**
     * Записывает строку в UTF-8.
     */
    private fun writeUtf8(output: OutputStream, value: String) {
        output.write(value.toByteArray(Charsets.UTF_8))
    }

    private companion object {
        const val SITE_ORIGIN = "https://okgamer.ru"
        const val CHAT_PAGE_URL =
            "https://okgamer.ru/mortal-kombat-igry-onlayn/1774-ultimate-mortal-kombat-3.html"

        const val IMAGE_UPLOAD_URL =
            "https://okgamer.ru/engine/modules/iChat/ajax/upload.php"

        const val AUDIO_UPLOAD_URL =
            "https://okgamer.ru/engine/modules/iChat/ajax/upload_audio.php"

        const val MAX_IMAGE_SIZE_BYTES = 2L * 1024L * 1024L
        const val MAX_AUDIO_SIZE_BYTES = 6L * 1024L * 1024L
    }
}

/**
 * Содержит результат загрузки вложения на OKgamer.
 */
data class UploadResult(
    val success: Boolean,
    val file: String = "",
    val error: String = ""
)
