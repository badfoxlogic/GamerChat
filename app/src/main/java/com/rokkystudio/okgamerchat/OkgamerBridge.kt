package com.rokkystudio.okgamerchat

import android.webkit.CookieManager
import android.webkit.WebView
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Предоставляет нативному экрану доступ к сессии и штатному JavaScript-чату OKgamer.
 *
 * WebView загружает сайт, хранит cookies авторизации и выполняет операции чата.
 * Данные сообщений передаются приложению в виде структурированных объектов.
 */
class OkgamerBridge(
    private val webView: WebView
) {

    /**
     * Загружает страницу, содержащую чат OKgamer.
     */
    fun load() {
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
        webView.loadUrl(CHAT_URL)
    }

    /**
     * Возвращает актуальный снимок ленты, учётной записи и поля ввода чата.
     */
    fun loadSnapshot(callback: (ChatSnapshot?) -> Unit) {
        webView.evaluateJavascript(SNAPSHOT_SCRIPT) { result ->
            callback(parseSnapshot(result))
        }
    }

    /**
     * Передаёт текст в штатное поле и вызывает отправку сообщения сайта.
     */
    fun sendMessage(text: String, callback: (Boolean) -> Unit) {
        val script = """
            (function() {
                var input = document.getElementById('message');
                if (!input || typeof window.iChatAdd !== 'function') return false;
                input.value = ${JSONObject.quote(text)};
                input.dispatchEvent(new Event('input', { bubbles: true }));
                window.iChatAdd('site');
                return true;
            })()
        """.trimIndent()

        webView.evaluateJavascript(script) { result ->
            callback(result == "true")
        }
    }

    /**
     * Подготавливает контекст цитирования, вызывает штатный ответ сайта и возвращает текст редактора.
     */
    fun replyTo(author: String, callback: (String) -> Unit) {
        val script = """
            (function() {
                if (typeof window.iChat_reply !== 'function') return '';
                if (typeof window.iChat_copy_quote === 'function') {
                    window.iChat_copy_quote(${JSONObject.quote(author)});
                } else {
                    window.dle_txt = '';
                }
                window.iChat_reply(${JSONObject.quote(author)});
                var input = document.getElementById('message');
                return input ? input.value : '';
            })()
        """.trimIndent()

        webView.evaluateJavascript(script) { result ->
            callback(parseJavaScriptString(result))
        }
    }

    /**
     * Синхронизирует текст нативного редактора со штатным полем сайта.
     */
    fun setComposerText(text: String) {
        val script = """
            (function() {
                var input = document.getElementById('message');
                if (!input) return false;
                input.value = ${JSONObject.quote(text)};
                input.dispatchEvent(new Event('input', { bubbles: true }));
                return true;
            })()
        """.trimIndent()

        webView.evaluateJavascript(script, null)
    }

    /**
     * Возвращает CSRF-токен текущей сессии сайта.
     */
    fun getUserHash(callback: (String) -> Unit) {
        webView.evaluateJavascript(
            "(typeof window.iChat_hash === 'function' ? window.iChat_hash() : '')"
        ) { result ->
            callback(parseJavaScriptString(result))
        }
    }

    /**
     * Возвращает признак авторизованной сессии сайта.
     */
    fun checkAuthentication(callback: (Boolean) -> Unit) {
        webView.evaluateJavascript(
            "(typeof window.iChat_hash === 'function' && !!window.iChat_hash())"
        ) { result ->
            callback(result == "true")
        }
    }

    /**
     * Добавляет подготовленный BBCode вложения в нативный редактор и поле сайта.
     */
    fun appendAttachmentTag(tag: String, callback: (String) -> Unit) {
        val script = """
            (function() {
                var input = document.getElementById('message');
                if (!input) return '';
                input.value = (input.value || '') + ' ' + ${JSONObject.quote(tag)} + ' ';
                input.dispatchEvent(new Event('input', { bubbles: true }));
                return input.value;
            })()
        """.trimIndent()

        webView.evaluateJavascript(script) { result ->
            callback(parseJavaScriptString(result))
        }
    }

    /**
     * Разбирает JavaScript-результат WebView в модель снимка чата.
     */
    private fun parseSnapshot(result: String?): ChatSnapshot? {
        if (result.isNullOrBlank() || result == "null") {
            return null
        }

        return try {
            val jsonText = parseJavaScriptString(result)
            val root = JSONObject(jsonText)
            val messagesJson = root.optJSONArray("messages") ?: JSONArray()
            val messages = ArrayList<ChatMessage>(messagesJson.length())

            for (index in 0 until messagesJson.length()) {
                val item = messagesJson.optJSONObject(index) ?: continue

                messages.add(
                    ChatMessage(
                        id = item.optString("id"),
                        author = item.optString("author"),
                        title = item.optString("title"),
                        time = item.optString("time"),
                        text = item.optString("text"),
                        avatarUrl = item.optString("avatar"),
                        imageUrls = item.optStringList("images"),
                        audioUrls = item.optStringList("audio"),
                        isOwn = item.optBoolean("isOwn")
                    )
                )
            }

            ChatSnapshot(
                messages = messages,
                username = root.optString("username"),
                authenticated = root.optBoolean("authenticated"),
                composerText = root.optString("composer"),
                activityText = root.optString("activity")
            )
        } catch (exception: Exception) {
            null
        }
    }

    /**
     * Извлекает строковое значение из JSON-результата evaluateJavascript.
     */
    private fun parseJavaScriptString(value: String?): String {
        if (value.isNullOrBlank() || value == "null") {
            return ""
        }

        return try {
            JSONTokener(value).nextValue() as? String ?: ""
        } catch (exception: Exception) {
            ""
        }
    }

    private fun JSONObject.optStringList(name: String): List<String> {
        val array = optJSONArray(name) ?: return emptyList()
        return buildList(array.length()) {
            for (index in 0 until array.length()) {
                val value = array.optString(index)
                if (value.isNotBlank()) {
                    add(value)
                }
            }
        }
    }

    private companion object {
        const val CHAT_URL =
            "https://okgamer.ru/mortal-kombat-igry-onlayn/1774-ultimate-mortal-kombat-3.html#"

        val SNAPSHOT_SCRIPT = """
            (function() {
                var messages = Array.prototype.slice.call(
                    document.querySelectorAll('#iChat-messages .message')
                ).reverse().map(function(node) {
                    var body = node.querySelector('.text');
                    var avatar = node.querySelector('.avatar');
                    var audioUrls = [];

                    if (body) {
                        body.querySelectorAll('audio').forEach(function(audio) {
                            if (audio.currentSrc || audio.src) {
                                audioUrls.push(audio.currentSrc || audio.src);
                            }

                            audio.querySelectorAll('source').forEach(function(source) {
                                if (source.src) audioUrls.push(source.src);
                            });
                        });

                        body.querySelectorAll('.ichat-audio-player source').forEach(function(source) {
                            if (source.src) audioUrls.push(source.src);
                        });
                    }

                    return {
                        id: node.getAttribute('data-id') || '',
                        author: node.getAttribute('data-author') || '',
                        title: (node.querySelector('.ichat-own-title') || {}).innerText || '',
                        time: (node.querySelector('.te') || {}).innerText || '',
                        text: body ? body.innerText.trim() : '',
                        avatar: avatar ? avatar.src : '',
                        images: body ? Array.prototype.map.call(
                            body.querySelectorAll('img:not(.action)'),
                            function(image) { return image.src; }
                        ) : [],
                        audio: audioUrls.filter(function(value, index, self) {
                            return self.indexOf(value) === index;
                        }),
                        isOwn: (node.getAttribute('data-author') || '').toLowerCase() ===
                            (window.iChat_me || '').toLowerCase()
                    };
                });

                return JSON.stringify({
                    messages: messages,
                    username: window.iChat_me || '',
                    authenticated: typeof window.iChat_hash === 'function' && !!window.iChat_hash(),
                    composer: (document.getElementById('message') || {}).value || '',
                    activity: (document.querySelector('.ichat-activity') || {}).innerText || ''
                });
            })()
        """.trimIndent()
    }
}

/**
 * Содержит синхронизированное состояние нативного чата OKgamer.
 */
data class ChatSnapshot(
    val messages: List<ChatMessage>,
    val username: String,
    val authenticated: Boolean,
    val composerText: String,
    val activityText: String
)
