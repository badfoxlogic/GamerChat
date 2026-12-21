package com.rokkystudio.okgamerchat

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.content.pm.PackageManager

/**
 * Создаёт уведомления о личных сообщениях и о состоянии фоновой синхронизации OKGamerChat.
 */
internal object ChatNotificationCenter {

    const val EXTRA_PEER = "com.rokkystudio.okgamerchat.extra.PEER"
    const val EXTRA_MESSAGE_ID = "com.rokkystudio.okgamerchat.extra.MESSAGE_ID"

    const val SYNC_NOTIFICATION_ID = 7100
    const val MESSAGES_CHANNEL_ID = "private_messages"
    const val SYNC_CHANNEL_ID = "background_sync_status"

    private const val PREFERENCES_NAME = "chat_sync_control"
    private const val PREFERENCE_ENABLED = "enabled"
    private const val ACTION_SYNC_DISABLED = "com.rokkystudio.okgamerchat.SYNC_DISABLED"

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
            description = "Новые сообщения, адресованные вам в OKGamerChat"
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
     * Создаёт постоянное уведомление фонового сервиса с действием остановки синхронизации.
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

        return notificationBuilder(context, SYNC_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_joystick)
            .setContentTitle("OKGamerChat")
            .setContentText("Чат постоянно обновляет сообщения")
            .setContentIntent(openIntent)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setPriority(Notification.PRIORITY_DEFAULT)
            .addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    "ОТКЛЮЧИТЬ",
                    stopIntent
                ).build()
            )
            .build()
    }

    /**
     * Показывает уведомление о сообщении, адресованном текущему пользователю.
     *
     * Нажатие открывает переписку с автором и передаёт идентификатор сообщения для прокрутки.
     */
    fun showPrivateMessage(context: Context, message: ChatMessage) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val notificationId = notificationId(message.id)
        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse(
                "okgamerchat://message/${Uri.encode(message.author)}/${Uri.encode(message.id)}"
            )
            putExtra(EXTRA_PEER, message.author)
            putExtra(EXTRA_MESSAGE_ID, message.id)
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val body = message.text
            .removePrefix(message.replyTo + ",")
            .trim()
            .replace('\n', ' ')
            .ifBlank { "Вам отправлено личное сообщение" }
            .take(180)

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

        context.getSystemService(NotificationManager::class.java)
            .notify(notificationId, builder.build())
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
     * Создаёт положительный стабильный идентификатор уведомления на основе ID сообщения.
     */
    private fun notificationId(messageId: String): Int {
        return (messageId.hashCode() and Int.MAX_VALUE).coerceAtLeast(1)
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
