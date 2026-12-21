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
 * @property replyTo Никнейм, вставленный штатной кнопкой ответа перед текстом сообщения.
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
    val replyTo: String
)
