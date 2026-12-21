package com.rokkystudio.okgamerchat

/**
 * Содержит сообщение чата OKgamer и ссылки на его вложения.
 *
 * @property id Идентификатор сообщения на сайте.
 * @property author Имя автора сообщения.
 * @property title Подпись автора под именем.
 * @property time Время публикации в формате сайта.
 * @property text Текстовое содержимое сообщения.
 * @property avatarUrl Абсолютный URL аватара автора.
 * @property imageUrls URL изображений, прикреплённых к сообщению.
 * @property audioUrls URL аудиофайлов, прикреплённых к сообщению.
 * @property isOwn Признак сообщения текущего пользователя.
 */
data class ChatMessage(
    val id: String,
    val author: String,
    val title: String,
    val time: String,
    val text: String,
    val avatarUrl: String,
    val imageUrls: List<String>,
    val audioUrls: List<String>,
    val isOwn: Boolean
)
