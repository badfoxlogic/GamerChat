package com.rokkystudio.okgamerchat

/**
 * Содержит сообщение общей ленты OKgamer, адресата ответа, форматированное содержимое и вложения.
 *
 * @property id Идентификатор сообщения на сайте.
 * @property author Имя автора сообщения.
 * @property title Подпись автора под именем.
 * @property time Время публикации в формате сайта.
 * @property text Текстовое содержимое сообщения без HTML-разметки.
 * @property html HTML-содержимое текста, включая inline-смайлы и ссылки.
 * @property avatarUrl Абсолютный URL аватара автора.
 * @property imageUrls URL изображений-вложений сообщения, отличных от inline-смайлов.
 * @property audioUrls URL аудиофайлов, прикреплённых к сообщению.
 * @property isOwn Признак сообщения текущего пользователя.
 * @property replyTo Первый никнейм, указанный в адресатах сообщения.
 * @property recipients Все никнеймы, указанные в адресатах сообщения.
 * @property reactions Реакции сообщения и сведения о проголосовавших пользователях.
 * @property reactionsAvailable Признак наличия достоверных данных о реакциях в источнике сообщения.
 */
data class ChatMessage(
    val id: String,
    val author: String,
    val title: String,
    val time: String,
    val text: String,
    val html: String,
    val avatarUrl: String,
    val imageUrls: List<String>,
    val audioUrls: List<String>,
    val isOwn: Boolean,
    val replyTo: String,
    val recipients: List<String> = listOfNotNull(replyTo.takeIf { it.isNotBlank() }),
    val reactions: List<ChatReaction> = emptyList(),
    val reactionsAvailable: Boolean = true
) {
    /**
     * Проверяет, входит ли никнейм в список адресатов сообщения.
     *
     * @param username Проверяемый никнейм.
     * @return true, если сообщение адресовано указанному пользователю.
     */
    fun isAddressedTo(username: String): Boolean {
        return username.isNotBlank() && recipients.any {
            it.equals(username, ignoreCase = true)
        }
    }
}

/**
 * Содержит реакцию сообщения и пользователей, которые её выбрали.
 *
 * @property emoji Символ реакции.
 * @property count Количество голосов за реакцию.
 * @property voters Никнеймы пользователей, выбравших реакцию.
 */
data class ChatReaction(
    val emoji: String,
    val count: Int,
    val voters: List<String>
)
