package com.rokkystudio.okgamerchat

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import java.util.Locale

/**
 * Создаёт сгруппированные уведомления о личных сообщениях и фоновой синхронизации OKGamerChat.
 */
internal object ChatNotificationCenter {

    const val EXTRA_PEER = "com.rokkystudio.okgamerchat.extra.PEER"
    const val EXTRA_MESSAGE_ID = "com.rokkystudio.okgamerchat.extra.MESSAGE_ID"

    const val SYNC_NOTIFICATION_ID = 7100
    const val MESSAGES_CHANNEL_ID = "private_messages"
    const val SYNC_CHANNEL_ID = "background_sync_status"

    private const val NOTIFICATION_GROUP_KEY = "com.rokkystudio.okgamerchat.MESSAGES"
    private const val EXTRA_MESSAGE_ORDER = "com.rokkystudio.okgamerchat.extra.MESSAGE_ORDER"
    private const val MAX_MESSAGE_NOTIFICATIONS = 3

    private const val PREFERENCES_NAME = "chat_sync_control"
    private const val PREFERENCE_ENABLED = "enabled"
    private const val PREFERENCE_NOTIFICATION_ID_PREFIX = "notification_id:"
    private const val ACTION_SYNC_DISABLED = "com.rokkystudio.okgamerchat.SYNC_DISABLED"

    /**
     * Содержит последнюю запись уведомления отправителя для сортировки и обновления группы.
     *
     * @property peer Никнейм отправителя.
     * @property order Порядок последнего сообщения в общей ленте.
     * @property message Новое сообщение для публикации либо null для активного уведомления.
     */
    private data class PendingMessageNotification(
        val peer: String,
        val order: Long,
        val message: ChatMessage?
    )

    /**
     * Создаёт каналы уведомлений для личных сообщений и фоновой синхронизации.
     */
    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return
        }

        val manager = context.getSystemService(NotificationManager::class.java)

        val messagesChannel = NotificationChannel(
            MESSAGES_CHANNEL_ID,
            "Личные сообщения",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Новые сообщения, адресованные вам в GamerChat"
            enableVibration(true)
            setShowBadge(true)
        }

        val syncChannel = NotificationChannel(
            SYNC_CHANNEL_ID,
            "Фоновая синхронизация",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Чат постоянно обновляет сообщения"
            setShowBadge(false)
            setSound(null, null)
        }

        manager.createNotificationChannel(messagesChannel)
        manager.createNotificationChannel(syncChannel)
    }

    /**
     * Возвращает признак включённой фоновой синхронизации.
     */
    /**
     * Удаляет личные уведомления, опубликованные до перехода на общую группу уведомлений.
     *
     * @param context Контекст приложения для доступа к активным системным уведомлениям.
     */
    fun clearLegacyPrivateMessageNotifications(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)

        manager.activeNotifications
            .filter {
                it.id != SYNC_NOTIFICATION_ID &&
                    it.notification.group != NOTIFICATION_GROUP_KEY
            }
            .forEach { manager.cancel(it.id) }
    }

    fun isSyncEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .getBoolean(PREFERENCE_ENABLED, true)
    }

    /**
     * Сохраняет состояние фоновой синхронизации.
     */
    fun setSyncEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(PREFERENCE_ENABLED, enabled)
            .apply()
    }

    /**
     * Удаляет системное уведомление последнего сообщения выбранного отправителя.
     *
     * @param context Контекст приложения для доступа к системным уведомлениям.
     * @param peer Никнейм отправителя просмотренных личных сообщений.
     */
    fun clearPrivateMessageNotification(context: Context, peer: String) {
        if (peer.isBlank()) {
            return
        }

        val manager = context.getSystemService(NotificationManager::class.java)
        manager.activeNotifications
            .filter { active ->
                active.id != SYNC_NOTIFICATION_ID &&
                    active.notification.extras.getString(EXTRA_PEER)
                        ?.equals(peer, ignoreCase = true) == true
            }
            .forEach { active ->
                manager.cancel(active.id)
            }
    }

    /**
     * Создаёт постоянное уведомление-сводку фонового сервиса с действием остановки синхронизации.
     */
    fun buildSyncNotification(context: Context): Notification {
        val openIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            context,
            1,
            Intent(context, ChatSyncService::class.java).apply {
                action = ChatSyncService.ACTION_STOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = notificationBuilder(context, SYNC_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_joystick)
            .setContentTitle("GamerChat")
            .setContentText("Чат постоянно обновляет сообщения")
            .setContentIntent(openIntent)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setPriority(Notification.PRIORITY_DEFAULT)
            .setGroup(NOTIFICATION_GROUP_KEY)
            .setGroupSummary(true)
            .addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    "ОТКЛЮЧИТЬ",
                    stopIntent
                ).build()
            )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
        }

        return builder.build()
    }

    /**
     * Обновляет уведомления личных сообщений, оставляя по одному последнему сообщению от трёх самых активных отправителей.
     *
     * Нажатие на уведомление открывает переписку с автором и передаёт идентификатор последнего сообщения.
     *
     * @param context Контекст приложения для управления системными уведомлениями.
     * @param messages Новые личные сообщения, адресованные текущему пользователю.
     */
    fun showPrivateMessages(context: Context, messages: List<ChatMessage>) {
        if (messages.isEmpty() ||
            (Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED)
        ) {
            return
        }

        val manager = context.getSystemService(NotificationManager::class.java)
        val activeNotifications = manager.activeNotifications.toList()
        val activeMessageNotifications = activeNotifications.filter {
            it.id != SYNC_NOTIFICATION_ID &&
                it.notification.group == NOTIFICATION_GROUP_KEY &&
                (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0
        }

        val pendingByPeer = LinkedHashMap<String, PendingMessageNotification>()

        activeMessageNotifications.forEach { active ->
            val extras = active.notification.extras
            val peer = extras.getString(EXTRA_PEER).orEmpty()
            if (peer.isBlank()) {
                return@forEach
            }

            val key = peer.lowercase(Locale.ROOT)
            pendingByPeer[key] = PendingMessageNotification(
                peer = peer,
                order = extras.getLong(EXTRA_MESSAGE_ORDER, System.currentTimeMillis()),
                message = null
            )
        }

        messages.forEach { message ->
            if (message.author.isBlank()) {
                return@forEach
            }

            val key = message.author.lowercase(Locale.ROOT)
            val order = message.id.toLongOrNull() ?: System.currentTimeMillis()
            val existing = pendingByPeer[key]

            if (existing == null || order >= existing.order) {
                pendingByPeer[key] = PendingMessageNotification(
                    peer = message.author,
                    order = order,
                    message = message
                )
            }
        }

        val latestNotifications = pendingByPeer.values
            .sortedWith(
                compareByDescending<PendingMessageNotification> { it.order }
                    .thenBy { it.peer.lowercase(Locale.ROOT) }
            )
            .take(MAX_MESSAGE_NOTIFICATIONS)
        val retainedPeers = latestNotifications
            .mapTo(HashSet()) { it.peer.lowercase(Locale.ROOT) }

        activeMessageNotifications
            .filter { active ->
                active.notification.extras.getString(EXTRA_PEER)
                    ?.lowercase(Locale.ROOT) !in retainedPeers
            }
            .forEach { active ->
                manager.cancel(active.id)
            }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            activeNotifications
                .filter {
                    it.id != SYNC_NOTIFICATION_ID &&
                        it.notification.group != NOTIFICATION_GROUP_KEY &&
                        it.notification.channelId == MESSAGES_CHANNEL_ID
                }
                .forEach { manager.cancel(it.id) }
        }

        latestNotifications.forEach { pending ->
            pending.message?.let { message ->
                manager.notify(
                    notificationId(context, pending.peer),
                    buildPrivateMessageNotification(context, message, pending.order)
                )
            }
        }
    }

    /**
     * Создаёт уведомление последнего личного сообщения выбранного отправителя.
     *
     * @param context Контекст приложения для создания PendingIntent.
     * @param message Личное сообщение, адресованное текущему пользователю.
     * @param order Порядок сообщения в общей ленте.
     * @return Уведомление, входящее в группу фоновой синхронизации.
     */
    private fun buildPrivateMessageNotification(
        context: Context,
        message: ChatMessage,
        order: Long
    ): Notification {
        val id = notificationId(context, message.author)
        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse(
                "okgamerchat://message/" +
                    Uri.encode(message.author) + "/" + Uri.encode(message.id)
            )
            putExtra(EXTRA_PEER, message.author)
            putExtra(EXTRA_MESSAGE_ID, message.id)
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val body = message.recipients.fold(message.text) { text, recipient ->
            text.removePrefix(recipient + ",").trim()
        }
            .replace('\n', ' ')
            .ifBlank { "Вам отправлено личное сообщение" }
            .take(180)

        val extras = Bundle().apply {
            putString(EXTRA_PEER, message.author)
            putString(EXTRA_MESSAGE_ID, message.id)
            putLong(EXTRA_MESSAGE_ORDER, order)
        }

        val builder = notificationBuilder(context, MESSAGES_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(message.author)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setWhen(System.currentTimeMillis())
            .setGroup(NOTIFICATION_GROUP_KEY)
            .addExtras(extras)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
        }

        return builder.build()
    }

    /**
     * Создаёт системное уведомление с указанным каналом.
     */
    private fun notificationBuilder(context: Context, channelId: String): Notification.Builder {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, channelId)
        } else {
            Notification.Builder(context)
        }
    }

    /**
     * Возвращает уникальный постоянный идентификатор уведомления для никнейма отправителя.
     *
     * @param context Контекст для чтения и хранения соответствия никнейма идентификатору.
     * @param peer Никнейм отправителя.
     * @return Положительный идентификатор, не совпадающий с идентификатором фоновой синхронизации.
     */
    private fun notificationId(context: Context, peer: String): Int {
        val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        val preferenceKey = PREFERENCE_NOTIFICATION_ID_PREFIX + peer.lowercase(Locale.ROOT)
        val existingId = preferences.getInt(preferenceKey, 0)

        if (existingId > 0 && existingId != SYNC_NOTIFICATION_ID) {
            return existingId
        }

        val usedIds = preferences.all
            .filterKeys { it.startsWith(PREFERENCE_NOTIFICATION_ID_PREFIX) }
            .values
            .mapNotNull { it as? Int }
            .toMutableSet()
            .apply { add(SYNC_NOTIFICATION_ID) }

        var id = (peer.lowercase(Locale.ROOT).hashCode() and Int.MAX_VALUE).coerceAtLeast(1)
        while (id in usedIds) {
            id = if (id == Int.MAX_VALUE) 1 else id + 1
        }

        preferences.edit()
            .putInt(preferenceKey, id)
            .apply()

        return id
    }

    /**
     * Передаёт Activity событие отключения фоновой синхронизации.
     */
    fun broadcastSyncDisabled(context: Context) {
        context.sendBroadcast(
            Intent(ACTION_SYNC_DISABLED).setPackage(context.packageName)
        )
    }

    /**
     * Возвращает Intent-фильтр события отключения фоновой синхронизации.
     */
    fun syncDisabledAction(): String {
        return ACTION_SYNC_DISABLED
    }
}
