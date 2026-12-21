package com.rokkystudio.okgamerchat

import android.os.SystemClock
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
     * Загружает выбранную страницу серверной истории OKgamer и возвращает сообщения в хронологическом порядке.
     */
    fun loadHistoryPage(page: Int, callback: (ChatHistoryPage?) -> Unit) {
        require(page > 0)

        val script = """
            (function() {
                if (!window.jQuery || typeof window.jQuery.post !== 'function') {
                    return false;
                }

                window.__okgNativeHistoryResult = { status: 'loading' };

                window.jQuery.post(
                    window.dle_root + 'engine/modules/iChat/ajax/history.php',
                    {
                        action: 'history',
                        page: $page,
                        search: '',
                        search_author: ''
                    },
                    function(response) {
                        var root = document.createElement('div');
                        root.innerHTML = String(response || '');

                        var container = root.querySelector('#history_c') || root;
                        var messages = Array.prototype.slice.call(
                            container.querySelectorAll('.message[data-id]')
                        ).reverse().map(function(node) {
                            var body = node.querySelector('.text');
                            var content = body ? body.cloneNode(true) : null;
                            var avatar = node.querySelector('.avatar');
                            var audioUrls = [];
                            var imageUrls = [];
                            var replyTo = '';

                            if (body) {
                                body.querySelectorAll('img:not(.action)').forEach(function(image) {
                                    var imageSource = image.currentSrc || image.src;
                                    if (!imageSource ||
                                        /\/engine\/data\/(?:emoticons|emochat)\//i.test(imageSource)) {
                                        return;
                                    }

                                    var attachment = image.closest('a.ichat-img');
                                    imageUrls.push(attachment ? attachment.href : imageSource);
                                });

                                if (content) {
                                    content.querySelectorAll('a.ichat-img').forEach(function(link) {
                                        link.remove();
                                    });
                                    content.querySelectorAll(
                                        'img:not([src*="/engine/data/emoticons/"]):not([src*="/engine/data/emochat/"])'
                                    ).forEach(function(image) {
                                        image.remove();
                                    });
                                    content.querySelectorAll('img').forEach(function(image) {
                                        image.setAttribute('src', image.src);
                                    });
                                    content.querySelectorAll('audio, video').forEach(function(media) {
                                        media.remove();
                                    });
                                }
                                var firstNode = body.firstChild;
                                while (firstNode && firstNode.nodeType === 3 &&
                                    !firstNode.nodeValue.trim()) {
                                    firstNode = firstNode.nextSibling;
                                }

                                if (firstNode && firstNode.nodeType === 1 &&
                                    firstNode.tagName.toLowerCase() === 'b') {
                                    var separatorNode = firstNode.nextSibling;
                                    if (separatorNode && separatorNode.nodeType === 3 &&
                                        /^\s*,/.test(separatorNode.nodeValue)) {
                                        replyTo = firstNode.innerText.trim();
                                    }
                                }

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
                                text: content ? content.innerText.trim() : '',
                                html: content ? content.innerHTML : '',
                                avatar: avatar ? avatar.src : '',
                                images: imageUrls.filter(function(value, index, self) {
                                    return self.indexOf(value) === index;
                                }),
                                audio: audioUrls.filter(function(value, index, self) {
                                    return self.indexOf(value) === index;
                                }),
                                isOwn: (node.getAttribute('data-author') || '').toLowerCase() ===
                                    (window.iChat_me || '').toLowerCase(),
                                replyTo: replyTo
                            };
                        });

                        var nextPage = $page + 1;
                        var nextButton = container.querySelector(
                            'input[onclick*="iChatHistory(' + nextPage + ',"]'
                        );

                        window.__okgNativeHistoryResult = {
                            status: 'done',
                            page: $page,
                            hasMore: !!nextButton,
                            messages: messages
                        };
                    }
                ).fail(function() {
                    window.__okgNativeHistoryResult = {
                        status: 'error',
                        page: $page,
                        hasMore: false,
                        messages: []
                    };
                });

                return true;
            })()
        """.trimIndent()

        webView.evaluateJavascript(script) { started ->
            if (started != "true") {
                callback(null)
                return@evaluateJavascript
            }

            pollHistoryPage(
                startedAt = android.os.SystemClock.elapsedRealtime(),
                callback = callback
            )
        }
    }

    /**
     * Отправляет сообщение через iChat, проверяет ответ сервера и сохраняет исходное состояние ленты при отказе.
     */
    /**
     * Отправляет сообщение через штатный механизм iChat, проверяет серверный ответ и подтверждает адресата.
     */
    fun sendMessage(
        text: String,
        replyTo: String = "",
        callback: (MessageSendResult) -> Unit
    ) {
        val script = """
            (function() {
                var input = document.getElementById('message');
                if (!input || typeof window.iChatAdd !== 'function' ||
                    !window.jQuery || typeof window.jQuery.post !== 'function') {
                    return false;
                }

                var baseline = {};
                document.querySelectorAll('#iChat-messages .message[data-id]').forEach(function(node) {
                    var id = node.getAttribute('data-id');
                    if (id) baseline[id] = true;
                });

                var replyTarget = ${JSONObject.quote(replyTo)};
                var outgoingText = ${JSONObject.quote(text)};

                if (replyTarget) {
                    var replyPrefix = '[b]' + replyTarget + '[/b],';
                    var trimmedText = outgoingText.replace(/^\s*/, '');

                    if (trimmedText.indexOf(replyPrefix) !== 0) {
                        outgoingText = replyPrefix + '\n' + outgoingText;
                    }
                }

                window.dle_txt = '';

                window.__okgNativeSendBaseline = baseline;
                window.__okgNativeSendResult = {
                    status: 'starting',
                    message: '',
                    retryAfterSeconds: 0
                };

                var originalPost = window.jQuery.post;
                window.jQuery.post = function(url, data, success) {
                    if (typeof url !== 'string' ||
                        url.indexOf('engine/modules/iChat/ajax/add.php') === -1) {
                        return originalPost.apply(this, arguments);
                    }

                    window.jQuery.post = originalPost;
                    window.__okgNativeSendResult.status = 'pending';

                    var request = originalPost.call(this, url, data, function(response) {
                        var body = String(response || '').trim();
                        var errorMatch = body.match(/^\[\[ichat_err:([\s\S]*?)\]\]$/);

                        if (errorMatch) {
                            var errorMessage = errorMatch[1];
                            try {
                                var parsedError = JSON.parse(errorMatch[1]);
                                if (typeof parsedError === 'string') {
                                    errorMessage = parsedError;
                                } else if (parsedError && typeof parsedError === 'object') {
                                    errorMessage = parsedError.message || parsedError.error ||
                                        JSON.stringify(parsedError);
                                }
                            } catch (exception) {
                            }

                            var secondsMatch = errorMessage.match(
                                /(\d+)\s*(?:seconds?|secs?|s\b|секунд[а-я]*|сек\.?|с\b)/i
                            );
                            var minutesMatch = errorMessage.match(
                                /(\d+)\s*(?:minutes?|mins?|минут[а-я]*|мин\.?)/i
                            );
                            var retryAfterSeconds =
                                (secondsMatch ? Number(secondsMatch[1]) : 0) +
                                (minutesMatch ? Number(minutesMatch[1]) * 60 : 0);

                            window.__okgNativeSendResult = {
                                status: 'rejected',
                                message: errorMessage,
                                retryAfterSeconds: retryAfterSeconds
                            };
                            window.iChat_ping_state = null;

                            if (typeof window.iHideLoading === 'function') {
                                window.iHideLoading('');
                            }
                            return;
                        }

                        var responseRoot = document.createElement('div');
                        responseRoot.innerHTML = body;

                        var currentUser = String(window.iChat_me || '').toLowerCase();
                        var accepted = Array.prototype.some.call(
                            responseRoot.querySelectorAll('.message[data-id]'),
                            function(node) {
                                var id = node.getAttribute('data-id') || '';
                                var author = String(node.getAttribute('data-author') || '').toLowerCase();
                                if (!id || window.__okgNativeSendBaseline[id] ||
                                    !currentUser || author !== currentUser) {
                                    return false;
                                }

                                if (!replyTarget) {
                                    return true;
                                }

                                var messageBody = node.querySelector('.text');
                                var messageText = messageBody
                                    ? messageBody.innerText.replace(/^\s+/, '').toLowerCase()
                                    : '';

                                return messageText.indexOf(replyTarget.toLowerCase() + ',') === 0;
                            }
                        );

                        if (accepted) {
                            window.__okgNativeSendResult = {
                                status: 'sent',
                                message: '',
                                retryAfterSeconds: 0
                            };

                            if (typeof success === 'function') {
                                success(response);
                            }
                        } else {
                            window.__okgNativeSendResult = {
                                status: 'uncertain',
                                message: 'Сервер не вернул новую запись с текущим пользователем и ожидаемым адресатом.',
                                retryAfterSeconds: 0
                            };

                            if (typeof window.iHideLoading === 'function') {
                                window.iHideLoading('');
                            }
                        }
                    });

                    request.fail(function() {
                        window.__okgNativeSendResult = {
                            status: 'network_error',
                            message: 'Не удалось получить ответ сервера. Проверьте ленту перед повторной отправкой.',
                            retryAfterSeconds: 0
                        };
                        window.iChat_ping_state = null;

                        if (typeof window.iHideLoading === 'function') {
                            window.iHideLoading('');
                        }
                    });

                    return request;
                };

                input.value = outgoingText;
                input.dispatchEvent(new Event('input', { bubbles: true }));
                window.iChatAdd('site');

                if (window.__okgNativeSendResult.status === 'starting') {
                    window.jQuery.post = originalPost;
                    return false;
                }

                return true;
            })()
        """.trimIndent()

        webView.evaluateJavascript(script) { started ->
            if (started != "true") {
                callback(
                    MessageSendResult(
                        status = "not_ready",
                        message = "Редактор чата ещё не готов."
                    )
                )
                return@evaluateJavascript
            }

            pollSendResult(
                startedAt = android.os.SystemClock.elapsedRealtime(),
                callback = callback
            )
        }
    }
    /**
     * Ожидает результат AJAX-отправки и возвращает неопределённый статус по истечении тайм-аута.
     */
    private fun pollSendResult(
        startedAt: Long,
        callback: (MessageSendResult) -> Unit
    ) {
        webView.evaluateJavascript(
            """
                (function() {
                    var result = window.__okgNativeSendResult;
                    return result ? JSON.stringify(result) : '';
                })()
            """.trimIndent()
        ) { value ->
            val result = parseSendResult(value)

            if (result != null && result.status != "pending" && result.status != "starting") {
                callback(result)
                return@evaluateJavascript
            }

            if (android.os.SystemClock.elapsedRealtime() - startedAt >= SEND_RESULT_TIMEOUT_MS) {
                callback(
                    MessageSendResult(
                        status = "uncertain",
                        message = "Не удалось подтвердить отправку. Текст сохранён; проверьте чат перед повтором."
                    )
                )
                return@evaluateJavascript
            }

            webView.postDelayed(
                {
                    pollSendResult(startedAt, callback)
                },
                SEND_RESULT_POLL_INTERVAL_MS
            )
        }
    }

    /**
     * Разбирает состояние отправки, полученное из JavaScript-контекста сайта.
     */
    private fun parseSendResult(value: String?): MessageSendResult? {
        val jsonText = parseJavaScriptString(value)
        if (jsonText.isBlank()) {
            return null
        }

        return try {
            val result = JSONObject(jsonText)
            MessageSendResult(
                status = result.optString("status"),
                message = result.optString("message"),
                retryAfterSeconds = result.optLong("retryAfterSeconds", 0L)
            )
        } catch (exception: Exception) {
            null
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

            private fun parseSnapshot(result: String?): ChatSnapshot? {
        if (result.isNullOrBlank() || result == "null") {
            return null
        }

        return try {
            val jsonText = parseJavaScriptString(result)
            val root = JSONObject(jsonText)

            ChatSnapshot(
                messages = parseMessages(root.optJSONArray("messages") ?: JSONArray()),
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
     * Разбирает коллекцию сообщений, полученную из снимка или страницы истории сайта.
     */
    private fun parseMessages(messagesJson: JSONArray): List<ChatMessage> {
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
                    html = item.optString("html"),
                    avatarUrl = item.optString("avatar"),
                    imageUrls = item.optStringList("images"),
                    audioUrls = item.optStringList("audio"),
                    isOwn = item.optBoolean("isOwn"),
                    replyTo = item.optString("replyTo")
                )
            )
        }

        return messages
    }

    /**
     * Ожидает завершения запроса страницы истории и возвращает структурированные сообщения.
     */
    private fun pollHistoryPage(
        startedAt: Long,
        callback: (ChatHistoryPage?) -> Unit
    ) {
        webView.evaluateJavascript(
            """
                (function() {
                    var result = window.__okgNativeHistoryResult;
                    return result ? JSON.stringify(result) : '';
                })()
            """.trimIndent()
        ) { value ->
            val jsonText = parseJavaScriptString(value)

            if (jsonText.isNotBlank()) {
                try {
                    val root = JSONObject(jsonText)
                    val status = root.optString("status")

                    if (status == "done") {
                        callback(
                            ChatHistoryPage(
                                page = root.optInt("page"),
                                messages = parseMessages(root.optJSONArray("messages") ?: JSONArray()),
                                hasMore = root.optBoolean("hasMore")
                            )
                        )
                        return@evaluateJavascript
                    }

                    if (status == "error") {
                        callback(null)
                        return@evaluateJavascript
                    }
                } catch (exception: Exception) {
                    callback(null)
                    return@evaluateJavascript
                }
            }

            if (android.os.SystemClock.elapsedRealtime() - startedAt >= HISTORY_RESULT_TIMEOUT_MS) {
                callback(null)
                return@evaluateJavascript
            }

            webView.postDelayed(
                {
                    pollHistoryPage(startedAt, callback)
                },
                SEND_RESULT_POLL_INTERVAL_MS
            )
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
        const val SEND_RESULT_TIMEOUT_MS = 20000L
        const val HISTORY_RESULT_TIMEOUT_MS = 30000L
        const val SEND_RESULT_POLL_INTERVAL_MS = 250L

        const val CHAT_URL =
            "https://okgamer.ru/mortal-kombat-igry-onlayn/1774-ultimate-mortal-kombat-3.html#"

        val SNAPSHOT_SCRIPT = """
            (function() {
                var messages = Array.prototype.slice.call(
                    document.querySelectorAll('#iChat-messages .message')
                ).reverse().map(function(node) {
                    var body = node.querySelector('.text');
                    var content = body ? body.cloneNode(true) : null;
                    var avatar = node.querySelector('.avatar');
                    var audioUrls = [];
                    var imageUrls = [];
                    var replyTo = '';

                    if (body) {
                        body.querySelectorAll('img:not(.action)').forEach(function(image) {
                            var imageSource = image.currentSrc || image.src;
                            if (!imageSource ||
                                /\/engine\/data\/(?:emoticons|emochat)\//i.test(imageSource)) {
                                return;
                            }

                            var attachment = image.closest('a.ichat-img');
                            imageUrls.push(attachment ? attachment.href : imageSource);
                        });

                        if (content) {
                            content.querySelectorAll('a.ichat-img').forEach(function(link) {
                                link.remove();
                            });
                            content.querySelectorAll(
                                'img:not([src*="/engine/data/emoticons/"]):not([src*="/engine/data/emochat/"])'
                            ).forEach(function(image) {
                                image.remove();
                            });
                            content.querySelectorAll('img').forEach(function(image) {
                                image.setAttribute('src', image.src);
                            });
                            content.querySelectorAll('audio, video').forEach(function(media) {
                                media.remove();
                            });
                        }
                        var firstNode = body.firstChild;
                        while (firstNode && firstNode.nodeType === 3 &&
                            !firstNode.nodeValue.trim()) {
                            firstNode = firstNode.nextSibling;
                        }

                        if (firstNode && firstNode.nodeType === 1 &&
                            firstNode.tagName.toLowerCase() === 'b') {
                            var separatorNode = firstNode.nextSibling;
                            if (separatorNode && separatorNode.nodeType === 3 &&
                                /^\s*,/.test(separatorNode.nodeValue)) {
                                replyTo = firstNode.innerText.trim();
                            }
                        }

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
                        text: content ? content.innerText.trim() : '',
                        html: content ? content.innerHTML : '',
                        avatar: avatar ? avatar.src : '',
                        images: imageUrls.filter(function(value, index, self) {
                            return self.indexOf(value) === index;
                        }),
                        audio: audioUrls.filter(function(value, index, self) {
                            return self.indexOf(value) === index;
                        }),
                        isOwn: (node.getAttribute('data-author') || '').toLowerCase() ===
                            (window.iChat_me || '').toLowerCase(),
                        replyTo: replyTo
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
 * Содержит страницу истории сообщений, загруженную через endpoint OKgamer.
 *
 * @property page Номер страницы серверной истории.
 * @property messages Сообщения страницы в хронологическом порядке.
 * @property hasMore Признак наличия более старой страницы.
 */
data class ChatHistoryPage(
    val page: Int,
    val messages: List<ChatMessage>,
    val hasMore: Boolean
)

/**
 * Содержит результат отправки сообщения через штатный обработчик iChat.

 *
 * @property status Состояние: sent, rejected, uncertain, network_error или not_ready.
 * @property message Текст ошибки или пояснение к результату.
 * @property retryAfterSeconds Время ожидания, указанное сервером, в секундах.
 */
data class MessageSendResult(
    val status: String,
    val message: String = "",
    val retryAfterSeconds: Long = 0L
)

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
