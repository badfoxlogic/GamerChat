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
                            if (body) {
                                body.querySelectorAll('a, button, [role="button"], [onclick]').forEach(function(control) {
                                    if (control.classList.contains('ichat-long-more')) {
                                        control.setAttribute('data-okg-native-expanded-control', '1');
                                    }
                                });
                            }
                            var content = body ? body.cloneNode(true) : null;
                            var avatar = node.querySelector('.avatar');
                            var audioUrls = [];
                            var imageUrls = [];
                            var replyTo = '';
                            var recipients = [];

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
                                    content.querySelectorAll('[data-okg-native-expanded-control="1"]').forEach(function(control) {
                                        control.remove();
                                    });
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
                                        firstNode.innerText.split(',').forEach(function(value) {
                                            var nickname = value.trim();
                                            if (nickname && recipients.indexOf(nickname) === -1) {
                                                recipients.push(nickname);
                                            }
                                        });
                                        replyTo = recipients.length ? recipients[0] : '';

                                        var prefixNode = separatorNode;
                                        while (prefixNode) {
                                            var remainingText = prefixNode.nodeValue.replace(/^\s*,\s*/, '');
                                            if (remainingText.trim()) {
                                                break;
                                            }

                                            var nextNode = prefixNode.nextSibling;
                                            while (nextNode && nextNode.nodeType === 3 &&
                                                !nextNode.nodeValue.trim()) {
                                                nextNode = nextNode.nextSibling;
                                            }

                                            if (!nextNode || nextNode.nodeType !== 1 ||
                                                nextNode.tagName.toLowerCase() !== 'b') {
                                                break;
                                            }

                                            var nextSeparator = nextNode.nextSibling;
                                            if (!nextSeparator || nextSeparator.nodeType !== 3 ||
                                                !/^\s*,/.test(nextSeparator.nodeValue)) {
                                                break;
                                            }

                                            nextNode.innerText.split(',').forEach(function(value) {
                                                var nickname = value.trim();
                                                if (nickname && recipients.indexOf(nickname) === -1) {
                                                    recipients.push(nickname);
                                                }
                                            });

                                            prefixNode = nextSeparator;
                                        }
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
                                replyTo: replyTo,
                                recipients: recipients,
                                reactionsAvailable: !!node.querySelector('.ichat-reactions'),
                                reactions: Array.prototype.map.call(
                                    node.querySelectorAll('.ichat-reactions .ichat-react'),
                                    function(reaction) {
                                        var emoji = Array.prototype.filter.call(
                                            reaction.childNodes,
                                            function(child) {
                                                return child.nodeType === 3;
                                            }
                                        ).map(function(child) {
                                            return child.nodeValue;
                                        }).join('').trim();
                                        var countNode = reaction.querySelector('i');
                                        var voters = (reaction.getAttribute('title') || '')
                                            .split(',')
                                            .map(function(value) {
                                                return value.trim();
                                            })
                                            .filter(Boolean);

                                        return {
                                            emoji: emoji,
                                            count: parseInt(countNode ? countNode.innerText : '0', 10) || 0,
                                            voters: voters
                                        };
                                    }
                                )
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

                    var request = originalPost.call(this, url, data, function() {
                        var body = String(arguments[0] || '').trim();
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
                                success.apply(this, arguments);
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
     * Заполняет редактор ответом автору или цитатой сообщения через штатный обработчик iChat.
     *
     * @param author Автор сообщения, на которое формируется ответ.
     * @param quoteText Текст сообщения для цитирования; null формирует обычное упоминание автора.
     * @param callback Текст редактора после подготовки ответа.
     */
    fun replyTo(author: String, quoteText: String?, callback: (String) -> Unit) {
        val quoteAssignment = quoteText?.let {
            "window.dle_txt = '[quote=' + ${JSONObject.quote(author)} + ']' + " +
                "${JSONObject.quote(it)} + '[/quote]\\n';"
        } ?: "window.dle_txt = '';"

        val script = """
            (function() {
                if (typeof window.iChat_reply !== 'function') return '';
                $quoteAssignment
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
     * Добавляет сообщение в серверный список закладок через штатную функцию iChat.
     *
     * @param messageId Идентификатор сообщения на сайте.
     * @param callback Признак доступности сообщения и обработчика закладок.
     */
    fun addBookmark(messageId: String, callback: (Boolean) -> Unit) {
        val script = """
            (function() {
                if (typeof window.iChatMark !== 'function' || !/^\d+$/.test(${JSONObject.quote(messageId)})) {
                    return false;
                }

                var message = Array.prototype.find.call(
                    document.querySelectorAll('#iChat-messages .message[data-id]'),
                    function(node) {
                        return node.getAttribute('data-id') === ${JSONObject.quote(messageId)};
                    }
                );
                var action = message ? message.querySelector('.ichat-mark') : null;
                if (!action) action = document.createElement('span');

                window.iChatMark(action, Number(${JSONObject.quote(messageId)}));
                return true;
            })()
        """.trimIndent()

        webView.evaluateJavascript(script) { result ->
            callback(result == "true")
        }
    }

    /**
     * Скрывает сообщения автора через серверную функцию списка игнорирования iChat.
     *
     * @param author Никнейм автора скрываемых сообщений.
     * @param callback Признак доступности обработчика скрытия автора.
     */
    fun hideAuthor(author: String, callback: (Boolean) -> Unit) {
        val script = """
            (function() {
                if (typeof window.iChatIgnore !== 'function' ||
                    typeof window.DLEconfirm !== 'function') {
                    return false;
                }

                var originalConfirm = window.DLEconfirm;
                window.DLEconfirm = function(message, title, onConfirm) {
                    window.DLEconfirm = originalConfirm;
                    if (typeof onConfirm === 'function') onConfirm();
                };

                try {
                    window.iChatIgnore(${JSONObject.quote(author)});
                } finally {
                    window.DLEconfirm = originalConfirm;
                }

                return true;
            })()
        """.trimIndent()

        webView.evaluateJavascript(script) { result ->
            callback(result == "true")
        }
    }

    /**
     * Отправляет реакцию штатным AJAX-обработчиком iChat и ожидает завершения последующего refresh.php.
     *
     * @param messageId Идентификатор сообщения на сайте.
     * @param emoji Символ выбранной реакции.
     * @param callback Результат серверного переключения и обновления DOM сайта.
     */
    fun reactToMessage(
        messageId: String,
        emoji: String,
        callback: (MessageReactionResult) -> Unit
    ) {
        val requestId = "reaction_${SystemClock.elapsedRealtimeNanos()}"
        val script = """
            (function() {
                var messageId = ${JSONObject.quote(messageId)};
                var requestId = ${JSONObject.quote(requestId)};
                if (typeof window.iChatReact !== 'function' ||
                    !(/^[0-9]+$/).test(messageId) ||
                    !window.jQuery ||
                    typeof window.jQuery.post !== 'function') {
                    return false;
                }

                window.__okgNativeReactionResults = window.__okgNativeReactionResults || {};
                window.__okgNativeReactionResults[requestId] = {
                    status: 'starting',
                    message: ''
                };

                var originalPost = window.jQuery.post;
                window.__okgNativeReactionOriginalPost = originalPost;
                window.jQuery.post = function(url, data, success) {
                    if (typeof url !== 'string' ||
                        url.indexOf('engine/modules/iChat/ajax/react.php') === -1) {
                        return originalPost.apply(this, arguments);
                    }

                    window.__okgNativeReactionResults[requestId].status = 'pending';
                    window.jQuery.post = function(refreshUrl, refreshData, refreshSuccess) {
                        var isRefreshNow = typeof refreshUrl === 'string' &&
                            refreshUrl.indexOf('refresh.php') !== -1;
                        if (!isRefreshNow) {
                            return originalPost.apply(this, arguments);
                        }

                        window.jQuery.post = originalPost;
                        var args = Array.prototype.slice.call(arguments);
                        var successIndex = typeof args[1] === 'function' ? 1 :
                            typeof args[2] === 'function' ? 2 : -1;
                        if (successIndex >= 0) {
                            var originalRefreshSuccess = args[successIndex];
                            args[successIndex] = function() {
                                var refreshResult = originalRefreshSuccess.apply(this, arguments);
                                window.__okgNativeReactionResults[requestId] = {
                                    status: 'confirmed',
                                    message: 'ok'
                                };
                                delete window.__okgNativeReactionOriginalPost;
                                return refreshResult;
                            };
                        }

                        var refreshRequest = originalPost.apply(this, args);
                        if (successIndex < 0 && refreshRequest &&
                            typeof refreshRequest.done === 'function') {
                            refreshRequest.done(function() {
                                window.__okgNativeReactionResults[requestId] = {
                                    status: 'confirmed',
                                    message: 'ok'
                                };
                                delete window.__okgNativeReactionOriginalPost;
                            });
                        }
                        if (refreshRequest && typeof refreshRequest.fail === 'function') {
                            refreshRequest.fail(function() {
                                window.__okgNativeReactionResults[requestId] = {
                                    status: 'network_error',
                                    message: 'Не удалось обновить ленту после реакции.'
                                };
                                window.jQuery.post = originalPost;
                                delete window.__okgNativeReactionOriginalPost;
                            });
                        }
                        return refreshRequest;
                    };

                    var request = originalPost.call(this, url, data, function() {
                        var body = String(arguments[0] || '').trim();
                        if (body !== 'ok') {
                            window.jQuery.post = originalPost;
                            delete window.__okgNativeReactionOriginalPost;
                            window.__okgNativeReactionResults[requestId] = {
                                status: 'rejected',
                                message: body
                            };
                            return;
                        }

                        window.__okgNativeReactionResults[requestId] = {
                            status: 'refresh_pending',
                            message: 'ok'
                        };
                        if (typeof success === 'function') {
                            success.apply(this, arguments);
                        }
                    });

                    if (request && typeof request.fail === 'function') {
                        request.fail(function() {
                            window.jQuery.post = originalPost;
                            delete window.__okgNativeReactionOriginalPost;
                            window.__okgNativeReactionResults[requestId] = {
                                status: 'network_error',
                                message: 'Не удалось получить ответ сервера.'
                            };
                        });
                    }

                    return request;
                };

                try {
                    window.iChatReact(
                        Number(messageId),
                        ${JSONObject.quote(emoji)}
                    );
                } catch (error) {
                    window.jQuery.post = originalPost;
                    delete window.__okgNativeReactionOriginalPost;
                    window.__okgNativeReactionResults[requestId] = {
                        status: 'rejected',
                        message: String(error)
                    };
                    return false;
                }

                if (window.__okgNativeReactionResults[requestId].status === 'starting') {
                    window.jQuery.post = originalPost;
                    delete window.__okgNativeReactionOriginalPost;
                    window.__okgNativeReactionResults[requestId] = {
                        status: 'not_started',
                        message: 'Штатный обработчик не отправил запрос реакции.'
                    };
                    return false;
                }

                return true;
            })()
        """.trimIndent()

        webView.evaluateJavascript(script) { started ->
            if (started != "true") {
                callback(
                    MessageReactionResult(
                        status = "not_ready",
                        message = "Обработчик реакции сайта не запустил запрос."
                    )
                )
                return@evaluateJavascript
            }

            pollReactionResult(
                requestId = requestId,
                startedAt = SystemClock.elapsedRealtime(),
                callback = callback
            )
        }
    }
    /**
     * Ожидает завершения AJAX-обработчика реакции и обновления серверной ленты в контексте WebView.
     *
     * @param requestId Уникальный идентификатор AJAX-запроса реакции.
     * @param startedAt Время запуска запроса по монотонным часам устройства.
     * @param callback Результат подтверждения реакции и обновления DOM сайта.
     */
    private fun pollReactionResult(
        requestId: String,
        startedAt: Long,
        callback: (MessageReactionResult) -> Unit
    ) {
        val script = """
            (function() {
                var results = window.__okgNativeReactionResults || {};
                var requestId = ${JSONObject.quote(requestId)};
                var result = results[requestId];
                if (!result) return '';
                if (result.status !== 'pending' &&
                    result.status !== 'starting' &&
                    result.status !== 'refresh_pending') {
                    delete results[requestId];
                }
                return JSON.stringify(result);
            })()
        """.trimIndent()

        webView.evaluateJavascript(script) { value ->
            val result = parseReactionResult(value)

            if (result != null &&
                result.status != "pending" &&
                result.status != "starting" &&
                result.status != "refresh_pending"
            ) {
                callback(result)
                return@evaluateJavascript
            }

            if (SystemClock.elapsedRealtime() - startedAt >= REACTION_RESULT_TIMEOUT_MS) {
                webView.evaluateJavascript(
                    "if (window.__okgNativeReactionResults) delete window.__okgNativeReactionResults[${JSONObject.quote(requestId)}];" +
                        "if (window.__okgNativeReactionOriginalPost && window.jQuery) window.jQuery.post = window.__okgNativeReactionOriginalPost;" +
                        "delete window.__okgNativeReactionOriginalPost;",
                    null
                )
                callback(
                    MessageReactionResult(
                        status = "uncertain",
                        message = "Сервер не подтвердил реакцию и обновление ленты за отведённое время."
                    )
                )
                return@evaluateJavascript
            }

            webView.postDelayed(
                {
                    pollReactionResult(requestId, startedAt, callback)
                },
                REACTION_RESULT_POLL_INTERVAL_MS
            )
        }
    }
    /**
     * Разбирает результат AJAX-обработчика реакции.
     *
     * @param value JSON-строка, возвращённая JavaScript-контекстом WebView.
     * @return Статус ответа сервера или null при отсутствии корректного результата.
     */
    private fun parseReactionResult(value: String?): MessageReactionResult? {
        val jsonText = parseJavaScriptString(value)
        if (jsonText.isBlank()) {
            return null
        }

        return try {
            val result = JSONObject(jsonText)
            MessageReactionResult(
                status = result.optString("status"),
                message = result.optString("message")
            )
        } catch (exception: Exception) {
            null
        }
    }

    /**
     * Отправляет жалобу на сообщение через штатную функцию iChat.
     *
     * @param messageId Идентификатор сообщения на сайте.
     * @param callback Признак доступности обработчика жалоб.
     */
    fun reportMessage(messageId: String, callback: (Boolean) -> Unit) {
        val script = """
            (function() {
                if (typeof window.iChatReport !== 'function' ||
                    !/^\d+$/.test(${JSONObject.quote(messageId)})) {
                    return false;
                }

                var originalConfirm = window.DLEconfirm;
                if (typeof originalConfirm !== 'function') return false;

                window.DLEconfirm = function(message, title, onConfirm) {
                    window.DLEconfirm = originalConfirm;
                    if (typeof onConfirm === 'function') onConfirm();
                };

                try {
                    window.iChatReport(Number(${JSONObject.quote(messageId)}));
                } finally {
                    window.DLEconfirm = originalConfirm;
                }

                return true;
            })()
        """.trimIndent()

        webView.evaluateJavascript(script) { result ->
            callback(result == "true")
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
     * Загружает список смайликов через штатный диалог вставки iChat.
     *
     * @param callback Список кодов смайликов, адресов изображений и индексов штатных элементов.
     */
    fun loadSmileys(callback: (List<ChatSmiley>) -> Unit) {
        val script = """
            (function() {
                var button = document.querySelector(
                    '.iChat_bbeditor span[onclick*="iChat_ins_emo"]'
                );

                if (!document.getElementById('message') ||
                    typeof window.iChat_ins_emo !== 'function' ||
                    !button) {
                    return false;
                }

                window.iChat_ins_emo(button);
                return true;
            })()
        """.trimIndent()

        webView.evaluateJavascript(script) { result ->
            if (result != "true") {
                callback(emptyList())
                return@evaluateJavascript
            }

            readSmileys(0, callback)
        }
    }

    /**
     * Читает коды и изображения смайликов из штатного списка iChat.
     *
     * @param attempt Номер проверки наличия списка.
     * @param callback Список смайликов, поддерживаемых обработчиком iChat_smiley.
     */
    private fun readSmileys(attempt: Int, callback: (List<ChatSmiley>) -> Unit) {
        val script = """
            (function() {
                var root = document.getElementById('iChat_emos');
                if (!root) return '';

                var smileys = Array.prototype.slice.call(
                    root.querySelectorAll('a[title]')
                ).map(function(item) {
                    var image = item.querySelector('img');

                    return {
                        code: item.getAttribute('title') || '',
                        imageUrl: image ? (image.currentSrc || image.src) : ''
                    };
                }).filter(function(item) {
                    return item.code && item.imageUrl;
                });

                var dialog = window.jQuery ? window.jQuery('#iChat_emo') : null;
                if (dialog && dialog.length &&
                    dialog.hasClass('ui-dialog-content')) {
                    dialog.dialog('close');
                }

                return JSON.stringify(smileys);
            })()
        """.trimIndent()

        webView.evaluateJavascript(script) { result ->
            val jsonText = parseJavaScriptString(result)

            if (jsonText.isBlank()) {
                if (attempt < SMILEY_RESULT_MAX_ATTEMPTS) {
                    webView.postDelayed(
                        {
                            readSmileys(attempt + 1, callback)
                        },
                        SMILEY_RESULT_POLL_INTERVAL_MS
                    )
                } else {
                    callback(emptyList())
                }

                return@evaluateJavascript
            }

            val smileys = try {
                val array = JSONArray(jsonText)
                buildList(array.length()) {
                    for (index in 0 until array.length()) {
                        val item = array.optJSONObject(index) ?: continue
                        val code = item.optString("code")
                        val imageUrl = item.optString("imageUrl")

                        if (code.isNotBlank() && imageUrl.isNotBlank()) {
                            add(ChatSmiley(code, imageUrl))
                        }
                    }
                }
            } catch (exception: Exception) {
                emptyList()
            }

            callback(smileys)
        }
    }

    /**
     * Вставляет смайлик в позицию курсора через штатный обработчик iChat_smiley.
     *
     * @param smileyCode Код выбранного смайлика из штатного списка iChat.
     * @param text Текущий текст нативного редактора.
     * @param selectionStart Начало выделения в нативном редакторе.
     * @param selectionEnd Конец выделения в нативном редакторе.
     * @param callback Результат вставки с новой позицией курсора.
     */
    fun insertSmiley(
        smileyCode: String,
        text: String,
        selectionStart: Int,
        selectionEnd: Int,
        callback: (ComposerInsertion?) -> Unit
    ) {
        val script = """
            (function() {
                var input = document.getElementById('message');

                if (!input || typeof window.iChat_smiley !== 'function') {
                    return '';
                }

                input.value = ${JSONObject.quote(text)};
                input.focus();
                input.selectionStart = Math.max(
                    0,
                    Math.min(input.value.length, $selectionStart)
                );
                input.selectionEnd = Math.max(
                    input.selectionStart,
                    Math.min(input.value.length, $selectionEnd)
                );

                window.iChat_smiley(${JSONObject.quote(smileyCode)});
                input.dispatchEvent(new Event('input', { bubbles: true }));

                return JSON.stringify({
                    text: input.value,
                    selectionStart: input.selectionStart,
                    selectionEnd: input.selectionEnd
                });
            })()
        """.trimIndent()

        webView.evaluateJavascript(script) { result ->
            val jsonText = parseJavaScriptString(result)
            val insertion = try {
                val value = JSONObject(jsonText)
                ComposerInsertion(
                    text = value.optString("text"),
                    selectionStart = value.optInt("selectionStart"),
                    selectionEnd = value.optInt("selectionEnd")
                )
            } catch (exception: Exception) {
                null
            }

            callback(insertion)
        }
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
                activityText = root.optString("activity"),
                availableReactions = root.optStringList("reactionEmojis"),
                ignoredAuthors = root.optStringList("ignoredAuthors")
            )
        } catch (exception: Exception) {
            null
        }
    }

    /**
     * Разбирает сообщения сайта, включая адресатов, вложения и реакции с голосами участников.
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
                    replyTo = item.optString("replyTo"),
                    recipients = item.optStringList("recipients").ifEmpty {
                        listOfNotNull(item.optString("replyTo").takeIf { it.isNotBlank() })
                    },
                    reactions = parseReactions(item.optJSONArray("reactions") ?: JSONArray()),
                    reactionsAvailable = item.optBoolean("reactionsAvailable", true)
                )
            )
        }

        return messages
    }

    /**
     * Разбирает реакции сообщения и список пользователей, выбравших каждый эмодзи.
     *
     * @param reactionsJson JSON-массив реакций из DOM чата.
     * @return Реакции с количеством голосов и никнеймами участников.
     */
    private fun parseReactions(reactionsJson: JSONArray): List<ChatReaction> {
        return buildList(reactionsJson.length()) {
            for (index in 0 until reactionsJson.length()) {
                val item = reactionsJson.optJSONObject(index) ?: continue
                val emoji = item.optString("emoji")
                if (emoji.isBlank()) {
                    continue
                }

                add(
                    ChatReaction(
                        emoji = emoji,
                        count = item.optInt("count"),
                        voters = item.optStringList("voters")
                    )
                )
            }
        }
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
        const val REACTION_RESULT_TIMEOUT_MS = 20000L
        const val SEND_RESULT_POLL_INTERVAL_MS = 250L
        const val REACTION_RESULT_POLL_INTERVAL_MS = 250L
        const val SMILEY_RESULT_MAX_ATTEMPTS = 40
        const val SMILEY_RESULT_POLL_INTERVAL_MS = 150L

        const val CHAT_URL =
            "https://okgamer.ru/mortal-kombat-igry-onlayn/1774-ultimate-mortal-kombat-3.html#"

        val SNAPSHOT_SCRIPT = """
            (function() {
                var messages = Array.prototype.slice.call(
                    document.querySelectorAll('#iChat-messages .message')
                ).reverse().map(function(node) {
                    var body = node.querySelector('.text');
                    if (body) {
                        body.querySelectorAll('a, button, [role="button"], [onclick]').forEach(function(control) {
                            if (control.classList.contains('ichat-long-more')) {
                                control.setAttribute('data-okg-native-expanded-control', '1');
                            }
                        });
                    }
                    var content = body ? body.cloneNode(true) : null;
                    var avatar = node.querySelector('.avatar');
                    var audioUrls = [];
                    var imageUrls = [];
                    var replyTo = '';
                    var recipients = [];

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
                            content.querySelectorAll('[data-okg-native-expanded-control="1"]').forEach(function(control) {
                                control.remove();
                            });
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
                                firstNode.innerText.split(',').forEach(function(value) {
                                    var nickname = value.trim();
                                    if (nickname && recipients.indexOf(nickname) === -1) {
                                        recipients.push(nickname);
                                    }
                                });
                                replyTo = recipients.length ? recipients[0] : '';

                                var prefixNode = separatorNode;
                                while (prefixNode) {
                                    var remainingText = prefixNode.nodeValue.replace(/^\s*,\s*/, '');
                                    if (remainingText.trim()) {
                                        break;
                                    }

                                    var nextNode = prefixNode.nextSibling;
                                    while (nextNode && nextNode.nodeType === 3 &&
                                        !nextNode.nodeValue.trim()) {
                                        nextNode = nextNode.nextSibling;
                                    }

                                    if (!nextNode || nextNode.nodeType !== 1 ||
                                        nextNode.tagName.toLowerCase() !== 'b') {
                                        break;
                                    }

                                    var nextSeparator = nextNode.nextSibling;
                                    if (!nextSeparator || nextSeparator.nodeType !== 3 ||
                                        !/^\s*,/.test(nextSeparator.nodeValue)) {
                                        break;
                                    }

                                    nextNode.innerText.split(',').forEach(function(value) {
                                        var nickname = value.trim();
                                        if (nickname && recipients.indexOf(nickname) === -1) {
                                            recipients.push(nickname);
                                        }
                                    });

                                    prefixNode = nextSeparator;
                                }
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
                        replyTo: replyTo,
                                recipients: recipients,
                                reactionsAvailable: true,
                                reactions: Array.prototype.map.call(
                                    node.querySelectorAll('.ichat-reactions .ichat-react'),
                                    function(reaction) {
                                        var emoji = Array.prototype.filter.call(
                                            reaction.childNodes,
                                            function(child) {
                                                return child.nodeType === 3;
                                            }
                                        ).map(function(child) {
                                            return child.nodeValue;
                                        }).join('').trim();
                                        var countNode = reaction.querySelector('i');
                                        var voters = (reaction.getAttribute('title') || '')
                                            .split(',')
                                            .map(function(value) {
                                                return value.trim();
                                            })
                                            .filter(Boolean);

                                        return {
                                            emoji: emoji,
                                            count: parseInt(countNode ? countNode.innerText : '0', 10) || 0,
                                            voters: voters
                                        };
                                    }
                                )
                    };
                });

                return JSON.stringify({
                    messages: messages,
                    username: window.iChat_me || '',
                    authenticated: typeof window.iChat_hash === 'function' && !!window.iChat_hash(),
                    composer: (document.getElementById('message') || {}).value || '',
                    activity: (document.querySelector('.ichat-activity') || {}).innerText || '',
                    reactionEmojis: window.iChat_emoji_list || [],
                    ignoredAuthors: window.iChat_ignored || []
                });
            })()
        """.trimIndent()
    }
}

/**
 * Содержит код смайлика из штатного списка iChat и адрес его изображения.
 *
 * @property code Код, передаваемый обработчику iChat_smiley.
 * @property imageUrl URL GIF-изображения смайлика.
 */
data class ChatSmiley(
    val code: String,
    val imageUrl: String
)

/**
 * Содержит текст редактора и диапазон курсора после вставки смайлика.
 *
 * @property text Текст поля ввода после вставки.
 * @property selectionStart Начало позиции курсора.
 * @property selectionEnd Конец позиции курсора.
 */
data class ComposerInsertion(
    val text: String,
    val selectionStart: Int,
    val selectionEnd: Int
)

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
 * Содержит результат серверной обработки реакции сообщения.
 *
 * @property status Состояние: confirmed после обновления DOM, rejected, network_error, uncertain или not_ready.
 * @property message Текст ответа сервера или пояснение к ошибке.
 */
data class MessageReactionResult(
    val status: String,
    val message: String = ""
)

/**
 * Содержит синхронизированное состояние нативного чата OKgamer.
 *
 * @property messages Сообщения текущей ленты с адресатами, вложениями и реакциями.
 * @property username Никнейм авторизованного пользователя.
 * @property authenticated Признак действующей авторизованной сессии сайта.
 * @property composerText Текст серверного поля ввода.
 * @property activityText Строка активности чата.
 * @property availableReactions Эмодзи, доступные для добавления реакций.
 * @property ignoredAuthors Никнеймы участников, скрытых в текущей сессии сайта.
 */
data class ChatSnapshot(
    val messages: List<ChatMessage>,
    val username: String,
    val authenticated: Boolean,
    val composerText: String,
    val activityText: String,
    val availableReactions: List<String> = emptyList(),
    val ignoredAuthors: List<String> = emptyList()
)
