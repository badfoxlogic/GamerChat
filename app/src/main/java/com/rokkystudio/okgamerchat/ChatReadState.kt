package com.rokkystudio.okgamerchat

import android.content.Context
import java.util.Locale

/**
 * Хранит состояние прочтения общей ленты и личных диалогов для каждой учётной записи.
 *
 * Все новые входящие сообщения учитываются в общем чате.
 * Личные счётчики и уведомления учитывают только сообщения, адресованные текущему пользователю.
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
     * @return Новые входящие сообщения, адресованные текущему пользователю.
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
        val personalMessages = ArrayList<ChatMessage>()

        fun incrementUnread(key: String) {
            val current = unreadCounts[key]
                ?: preferences.getInt(unreadPreferenceKey(username, key), 0)
            unreadCounts[key] = current + 1
        }

        newMessages.forEach { message ->
            if (message.isOwn || message.author.equals(username, ignoreCase = true)) {
                return@forEach
            }

            if (!appVisible || visibleConversationKey != GENERAL_CONVERSATION_KEY) {
                incrementUnread(GENERAL_CONVERSATION_KEY)
            }

            if (message.replyTo.equals(username, ignoreCase = true)) {
                val peerKey = conversationKey(message.author)

                if (!appVisible || visibleConversationKey != peerKey) {
                    incrementUnread(peerKey)
                }

                personalMessages.add(message)
            }
        }

        val editor = preferences.edit()
        unreadCounts.forEach { (key, count) ->
            editor.putInt(unreadPreferenceKey(username, key), count)
        }
        editor.putLong(processedKey, maxOf(lastProcessedId, highestMessageId))
        editor.apply()

        return personalMessages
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
            .apply()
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

    private companion object {
        const val PREFERENCES_NAME = "conversation_read_state"
        const val GENERAL_CONVERSATION_KEY = "general"
    }
}
