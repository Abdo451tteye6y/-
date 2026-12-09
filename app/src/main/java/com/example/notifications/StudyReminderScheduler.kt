package com.example.notifications

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.StudySession
import java.util.Calendar

object NotificationChannels {
    const val CHANNEL_STUDY = "rafiq_study_reminders"
    const val CHANNEL_NEWS = "rafiq_campus_news"
    const val CHANNEL_TRANSCRIPTION = "rafiq_transcription_sync"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val studyChannel = NotificationChannel(
                CHANNEL_STUDY,
                "تذكيرات جدول المذاكرة والمحاضرات",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "تنبيهات بمواعيد المحاضرات وجلسات المذاكرة المجدولة"
            }
            val newsChannel = NotificationChannel(
                CHANNEL_NEWS,
                "أخبار الجامعة المهمة",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "تنبيهات عاجلة بالأخبار المهمة من المؤسسات التعليمية"
            }
            val transcriptionChannel = NotificationChannel(
                CHANNEL_TRANSCRIPTION,
                "مزامنة وتفريغ المحاضرات",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "إشعارات هادئة عند اكتمال تفريغ التسجيلات الصوتية تلقائياً"
                setSound(null, null)
                enableVibration(false)
            }
            manager.createNotificationChannel(studyChannel)
            manager.createNotificationChannel(newsChannel)
            manager.createNotificationChannel(transcriptionChannel)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else true
    }

    fun showImmediateNotification(
        context: Context,
        channelId: String,
        notificationId: Int,
        title: String,
        body: String
    ) {
        ensureChannels(context)
        if (!hasNotificationPermission(context)) return

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(context).notify(notificationId, notification)
    }

    fun showQuietTranscriptionNotification(
        context: Context,
        notificationId: Int,
        title: String,
        body: String
    ) {
        ensureChannels(context)
        if (!hasNotificationPermission(context)) return

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_TRANSCRIPTION)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(context).notify(notificationId, notification)
    }
}

class StudyReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "حان وقت المذاكرة"
        val body = intent.getStringExtra(EXTRA_BODY) ?: "لديك جلسة مجدولة في تطبيق رفيق"
        val id = intent.getIntExtra(EXTRA_ID, 1001)
        NotificationChannels.showImmediateNotification(
            context = context,
            channelId = NotificationChannels.CHANNEL_STUDY,
            notificationId = id,
            title = title,
            body = body
        )
    }

    companion object {
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_BODY = "extra_body"
        const val EXTRA_ID = "extra_id"
    }
}

object StudyReminderScheduler {
    fun scheduleSessionReminder(context: Context, session: StudySession) {
        if (!session.reminderEnabled || session.completed) {
            cancelSessionReminder(context, session.id)
            return
        }
        NotificationChannels.ensureChannels(context)
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val triggerTimeMillis = computeNextTriggerMillis(session.dayOfWeek.toInt(), session.startTime)
        val requestCode = session.id.hashCode()
        val intent = Intent(context, StudyReminderReceiver::class.java).apply {
            putExtra(StudyReminderReceiver.EXTRA_TITLE, "تذكير: ${session.title}")
            putExtra(
                StudyReminderReceiver.EXTRA_BODY,
                "${session.courseName.ifBlank { "المذاكرة" }} • ${session.startTime} - ${session.endTime}"
            )
            putExtra(StudyReminderReceiver.EXTRA_ID, requestCode)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTimeMillis, pendingIntent)
    }

    fun cancelSessionReminder(context: Context, sessionId: String) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, StudyReminderReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            sessionId.hashCode(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
        }
    }

    private fun computeNextTriggerMillis(dayOfWeek1MonTo7Sun: Int, startTime: String): Long {
        val parts = startTime.split(":")
        val hour = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 9
        val minute = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
        val calendarDay = when (dayOfWeek1MonTo7Sun) {
            1 -> Calendar.MONDAY
            2 -> Calendar.TUESDAY
            3 -> Calendar.WEDNESDAY
            4 -> Calendar.THURSDAY
            5 -> Calendar.FRIDAY
            6 -> Calendar.SATURDAY
            else -> Calendar.SUNDAY
        }
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            // Remind 10 minutes before session
            add(Calendar.MINUTE, -10)
            while (get(Calendar.DAY_OF_WEEK) != calendarDay || timeInMillis <= now.timeInMillis) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return target.timeInMillis
    }
}
