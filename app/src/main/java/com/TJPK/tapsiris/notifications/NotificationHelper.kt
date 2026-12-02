
package com.TJPK.tapsiris.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.TJPK.tapsiris.MainActivity
import com.TJPK.tapsiris.R

object NotificationHelper {

    const val CHANNEL_SCHEDULE_ID = "channel_schedule_notifications"

    private const val NOTIFICATION_TEST_ID = 1001
    private const val NOTIFICATION_LESSON_ID = 1002
    private const val NOTIFICATION_REPLACEMENT_ID = 1003
    private const val NOTIFICATION_DELAY_ID = 1004

    fun createNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channelName =
                context.getString(R.string.notification_channel_name)

            val channelDescription =
                context.getString(R.string.notification_channel_desc)

            val channel = NotificationChannel(
                CHANNEL_SCHEDULE_ID,
                channelName,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = channelDescription
                enableVibration(true)
                setShowBadge(true)
            }

            val notificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE)
                        as? NotificationManager

            notificationManager?.createNotificationChannel(channel)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ActivityCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    @SuppressLint("MissingPermission")
    private fun postNotification(
        context: Context,
        notificationId: Int,
        title: String,
        body: String,
        type: String
    ): Boolean {
        if (!hasNotificationPermission(context)) return false

        val builder = NotificationCompat.Builder(
            context,
            CHANNEL_SCHEDULE_ID
        )
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(createContentIntent(context))
            .setAutoCancel(true)

        return try {
            NotificationManagerCompat.from(context)
                .notify(notificationId, builder.build())

            NotificationHistoryManager.add(
                context = context,
                title = title,
                body = body,
                type = type
            )

            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun sendTestNotification(context: Context): Boolean {
        createNotificationChannels(context)

        val title = context.getString(R.string.notification_test_title)
        val body = context.getString(R.string.notification_test_body)

        return postNotification(
            context,
            NOTIFICATION_TEST_ID,
            title,
            body,
            "Тестовое уведомление"
        )
    }

    fun sendLessonReminderNotification(
        context: Context,
        lessonName: String,
        room: String,
        teacher: String,
        minutesBefore: Int = 15
    ): Boolean {
        createNotificationChannels(context)

        val title = context.getString(
            R.string.notification_lesson_reminder_title,
            lessonName
        )

        val body = context.getString(
            R.string.notification_lesson_reminder_body,
            minutesBefore,
            room,
            teacher
        )

        return postNotification(
            context,
            NOTIFICATION_LESSON_ID,
            title,
            body,
            "Напоминание о паре"
        )
    }

    fun sendReplacementNotification(
        context: Context,
        details: String = ""
    ): Boolean {
        createNotificationChannels(context)

        val title =
            context.getString(R.string.notification_replacement_title)

        val body = if (details.isNotBlank()) {
            details
        } else {
            context.getString(R.string.notification_replacement_body)
        }

        return postNotification(
            context,
            NOTIFICATION_REPLACEMENT_ID,
            title,
            body,
            "Замена в расписании"
        )
    }

    fun sendDelayNotification(
        context: Context,
        lessonName: String,
        details: String
    ): Boolean {
        createNotificationChannels(context)

        val title =
            context.getString(R.string.notification_delay_title)

        val body = context.getString(
            R.string.notification_delay_body,
            lessonName,
            details
        )

        return postNotification(
            context,
            NOTIFICATION_DELAY_ID,
            title,
            body,
            "Задержка пары"
        )
    }

    private fun createContentIntent(context: Context): PendingIntent {
        val intent = Intent(
            context,
            MainActivity::class.java
        ).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TASK
        }

        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_IMMUTABLE or
                    PendingIntent.FLAG_UPDATE_CURRENT
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }

        return PendingIntent.getActivity(
            context,
            0,
            intent,
            flags
        )
    }
}
