package com.rokkystudio.okgamerchat

import android.content.Context
import java.util.Locale

/**
 * Хранит состояние прочтения общей ленты и адресованных текущему пользователю личных сообщений.
 *
 * Общая лента учитывает все входящие сообщения, а личные счётчики и уведомления —
 * только сообщения, адресованные текущей учётной записи.
 */
internal class ChatReadState(context: Context) {

    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    /**
     * Обрабатывает новые сообщения, обновляет непрочитанные счётчики и возвращает личные сообщения для уведомлений.
     *
     * @param username Никнейм текущей учётной записи.
     * @param authenticated Признак действующей авторизованной сессии.
     * @param messages Сообщения текущего снимка общей ленты.
     * @param visibleConversationKey Ключ диалога, который открыт на экране, либо null.
     * @param appVisible Признак того, что приложение находится на переднем плане.
     * @return Новые личные сообщения, адресованные текущему пользователю и не просмотренные в открытом диалоге.
     */
    fun processMessages(
        username: String,
        authenticated: Boolean,
        messages: List<ChatMessage>,
        visibleConversationKey: String?,
        appVisible: Boolean
    ): List<ChatMessage> {
        if (!authenticated || username.isBlank()) {
            return emptyList()
        }

        val account = username.lowercase(Locale.ROOT)
        migratePeerUnreadCounters(username)

        val initializedKey = "initialized:$account"
        val processedKey = "last_processed:$account"
        val highestMessageId = messages.mapNotNull { it.id.toLongOrNull() }.maxOrNull() ?: 0L

        if (!preferences.getBoolean(initializedKey, false)) {
            if (messages.isEmpty()) {
                return emptyList()
            }

            preferences.edit()
                .putBoolean(initializedKey, true)
                .putLong(processedKey, highestMessageId)
                .putInt(unreadPreferenceKey(username, GENERAL_CONVERSATION_KEY), 0)
                .apply()

            return emptyList()
        }

        val lastProcessedId = preferences.getLong(processedKey, 0L)
        val newMessages = messages
            .filter { (it.id.toLongOrNull() ?: 0L) > lastProcessedId }
            .sortedBy { it.id.toLongOrNull() ?: 0L }

        if (newMessages.isEmpty()) {
            return emptyList()
        }

        val unreadCounts = HashMap<String, Int>()
        val unreadMessageIds = HashMap<String, MutableSet<String>>()
        val personalMessages = ArrayList<ChatMessage>()

        fun incrementUnread(key: String, messageId: String) {
            val messageIds = unreadMessageIds.getOrPut(key) {
                preferences.getStringSet(
                    unreadMessagePreferenceKey(username, key),
                    emptySet()
                )?.toMutableSet() ?: HashSet()
            }

            if (messageId.isNotBlank() && !messageIds.add(messageId)) {
                return
            }

            val current = unreadCounts[key]
                ?: preferences.getInt(unreadPreferenceKey(username, key), 0)
            unreadCounts[key] = current + 1
        }

        newMessages.forEach { message ->
            if (message.isOwn || message.author.equals(username, ignoreCase = true)) {
                return@forEach
            }

            val isGeneralConversationVisible =
                appVisible && visibleConversationKey == GENERAL_CONVERSATION_KEY

            if (!isGeneralConversationVisible) {
                incrementUnread(GENERAL_CONVERSATION_KEY, message.id)
            }

            if (message.isAddressedTo(username)) {
                val peerKey = conversationKey(message.author)
                val isPeerConversationVisible =
                    appVisible && visibleConversationKey == peerKey
                val isPersonalMessageVisible =
                    isGeneralConversationVisible || isPeerConversationVisible

                if (!isPersonalMessageVisible) {
                    incrementUnread(peerKey, message.id)
                    personalMessages.add(message)
                }
            }
        }

        val editor = preferences.edit()
        unreadCounts.forEach { (key, count) ->
            editor.putInt(unreadPreferenceKey(username, key), count)
            editor.putStringSet(
                unreadMessagePreferenceKey(username, key),
                unreadMessageIds[key] ?: emptySet()
            )
        }
        editor.putLong(processedKey, maxOf(lastProcessedId, highestMessageId))
        editor.apply()

        return personalMessages
    }

    /**
     * Удаляет устаревшие счётчики личных диалогов, созданные без проверки адресата сообщения.
     *
     * @param username Никнейм текущей учётной записи.
     */
    private fun migratePeerUnreadCounters(username: String) {
        val account = username.lowercase(Locale.ROOT)
        val schemaKey = "peer_unread_schema:$account"
        if (preferences.getInt(schemaKey, 0) >= PEER_UNREAD_SCHEMA_VERSION) {
            return
        }

        val peerCounterPrefix = "unread:$account:peer:"
        val peerMessagePrefix = "unread_messages:$account:peer:"
        val editor = preferences.edit()

        preferences.all.keys
            .filter {
                it.startsWith(peerCounterPrefix) || it.startsWith(peerMessagePrefix)
            }
            .forEach(editor::remove)

        editor.putInt(schemaKey, PEER_UNREAD_SCHEMA_VERSION).apply()
    }

    /**
     * Сохраняет нулевое количество непрочитанных сообщений выбранного диалога.
     *
     * @param username Никнейм текущей учётной записи.
     * @param key Ключ общего или личного диалога.
     */
    fun markAsRead(username: String, key: String) {
        if (username.isBlank()) {
            return
        }

        preferences.edit()
            .putInt(unreadPreferenceKey(username, key), 0)
            .remove(unreadMessagePreferenceKey(username, key))
            .apply()
    }

    /**
     * Отмечает выбранные сообщения прочитанными и уменьшает счётчик диалога на их количество.
     *
     * @param username Никнейм текущей учётной записи.
     * @param key Ключ личного диалога.
     * @param messageIds Идентификаторы просмотренных сообщений.
     */
    fun markMessagesAsRead(username: String, key: String, messageIds: Set<String>) {
        if (username.isBlank() || messageIds.isEmpty()) {
            return
        }

        val preferenceKey = unreadMessagePreferenceKey(username, key)
        val storedIds = preferences.getStringSet(preferenceKey, emptySet())
            ?.toMutableSet() ?: return
        val removedCount = storedIds.count(messageIds::contains)

        if (removedCount == 0) {
            return
        }

        storedIds.removeAll(messageIds)
        val unreadCount = (
            preferences.getInt(unreadPreferenceKey(username, key), 0) - removedCount
            ).coerceAtLeast(0)

        preferences.edit().apply {
            putInt(unreadPreferenceKey(username, key), unreadCount)
            if (storedIds.isEmpty()) {
                remove(preferenceKey)
            } else {
                putStringSet(preferenceKey, storedIds)
            }
        }.apply()
    }

    /**
     * Восстанавливает идентификаторы непрочитанных сообщений из сохранённого счётчика диалога.
     *
     * @param username Никнейм текущей учётной записи.
     * @param key Ключ общего или личного диалога.
     * @param messages Сообщения диалога, доступные в загруженной истории.
     */
    fun restoreUnreadMessageIds(
        username: String,
        key: String,
        messages: List<ChatMessage>
    ) {
        if (username.isBlank()) {
            return
        }

        val unreadCount = preferences.getInt(unreadPreferenceKey(username, key), 0)
        if (unreadCount <= 0 || unreadMessageIds(username, key).isNotEmpty()) {
            return
        }

        val messageIds = messages
            .filter { message ->
                !message.isOwn &&
                    message.id.isNotBlank() &&
                    (key == GENERAL_CONVERSATION_KEY || message.isAddressedTo(username))
            }
            .sortedBy { it.id.toLongOrNull() ?: 0L }
            .takeLast(unreadCount)
            .mapTo(LinkedHashSet()) { it.id }

        if (messageIds.isNotEmpty()) {
            preferences.edit()
                .putStringSet(unreadMessagePreferenceKey(username, key), messageIds)
                .apply()
        }
    }

    /**
     * Возвращает идентификаторы непрочитанных сообщений выбранного диалога.
     *
     * @param username Никнейм текущей учётной записи.
     * @param key Ключ общего или личного диалога.
     * @return Идентификаторы сообщений, ещё не просмотренных в этом диалоге.
     */
    fun unreadMessageIds(username: String, key: String): Set<String> {
        if (username.isBlank()) {
            return emptySet()
        }

        return preferences.getStringSet(
            unreadMessagePreferenceKey(username, key),
            emptySet()
        )?.toSet() ?: emptySet()
    }

    /**
     * Проверяет, отмечено ли сообщение как непрочитанное в выбранном диалоге.
     *
     * @param username Никнейм текущей учётной записи.
     * @param key Ключ общего или личного диалога.
     * @param messageId Идентификатор сообщения на сайте.
     * @return true, если сообщение ожидает просмотра.
     */
    fun isUnread(username: String, key: String, messageId: String): Boolean {
        return messageId.isNotBlank() && messageId in unreadMessageIds(username, key)
    }

    /**
     * Возвращает количество непрочитанных сообщений выбранного диалога.
     *
     * @param username Никнейм текущей учётной записи.
     * @param authenticated Признак действующей авторизованной сессии.
     * @param key Ключ общего или личного диалога.
     * @return Количество непрочитанных входящих сообщений.
     */
    fun unreadCount(username: String, authenticated: Boolean, key: String): Int {
        if (!authenticated || username.isBlank()) {
            return 0
        }

        return preferences.getInt(unreadPreferenceKey(username, key), 0)
    }

    /**
     * Создаёт ключ личного диалога по нормализованному никнейму собеседника.
     */
    private fun conversationKey(peer: String): String {
        return "peer:" + peer.lowercase(Locale.ROOT)
    }

    /**
     * Создаёт ключ хранения непрочитанных сообщений с учётом учётной записи.
     */
    private fun unreadPreferenceKey(username: String, key: String): String {
        return "unread:${username.lowercase(Locale.ROOT)}:$key"
    }

    /**
     * Создаёт ключ хранения идентификаторов непрочитанных сообщений выбранного диалога.
     */
    private fun unreadMessagePreferenceKey(username: String, key: String): String {
        return "unread_messages:${username.lowercase(Locale.ROOT)}:$key"
    }

    private companion object {
        const val PREFERENCES_NAME = "conversation_read_state"
        const val GENERAL_CONVERSATION_KEY = "general"
        const val PEER_UNREAD_SCHEMA_VERSION = 2
    }
}
