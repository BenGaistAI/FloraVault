package com.example.floravault.notifications

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.floravault.R
import com.example.floravault.data.local.Plant
import com.example.floravault.data.local.PlantGroup
import com.example.floravault.data.local.displayName

object GroupNotifBuilder {

    private const val TAG = AlarmReceiver.TAG
    private const val PREF_NAME = "floravault_notif_state"
    private const val PREF_CHECKED_PREFIX = "group_checked_"

    suspend fun buildAndPost(
        context: Context,
        notifId: Int,
        group: PlantGroup,
        plants: List<Plant>,
        isChecklistMode: Boolean
    ) {
        Log.d(TAG, "buildAndPost: notifId=$notifId group='${group.name}' plants=${plants.size} isChecklistMode=$isChecklistMode")

        val snoozePi = makePi(context, notifId, NotificationActionReceiver.ACTION_SNOOZE_GROUP, group.id, slot = 1)
        val markAllPi = makePi(context, notifId, NotificationActionReceiver.ACTION_MARK_ALL_GROUP, group.id, slot = 2)
        val dismissPi = makePi(context, notifId, NotificationActionReceiver.ACTION_DISMISSED, group.id, slot = 3)

        val builder = NotificationCompat.Builder(context, NotificationChannels.CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_notifications)
            .setContentTitle("${group.name} needs watering 💧")
            .setContentText(bodyText(plants))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(!isChecklistMode)
            .setDeleteIntent(dismissPi)
            .addAction(0, "⏰ Snooze All", snoozePi)
            .addAction(0, "Mark All Watered ✓", markAllPi)

        if (isChecklistMode) {
            val style = NotificationCompat.InboxStyle()
                .setBigContentTitle("${group.name} needs watering 💧")
            plants.take(7).forEach { plant -> style.addLine("○ ${plant.displayName()}") }
            if (plants.size > 7) style.setSummaryText("+${plants.size - 7} more plants")
            builder.setStyle(style).setAutoCancel(false)
        }

        notifManager(context).notify(notifId, builder.build())
        Log.d(TAG, "buildAndPost: notify() done")
    }

    fun clearCheckedState(context: Context, notifId: Int) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().remove("$PREF_CHECKED_PREFIX$notifId").apply()
    }

    private fun bodyText(plants: List<Plant>): String {
        val names = plants.take(3).joinToString(", ") { it.displayName() }
        return if (plants.size > 3) "$names +${plants.size - 3} more" else names
    }

    private fun makePi(
        context: Context, notifId: Int, action: String, groupId: Long, slot: Int
    ): PendingIntent {
        val intent = Intent(context, NotificationActionReceiver::class.java).apply {
            this.action = action
            putExtra(NotificationActionReceiver.EXTRA_GROUP_ID, groupId)
            putExtra(NotificationActionReceiver.EXTRA_NOTIF_ID, notifId)
            putExtra(NotificationActionReceiver.EXTRA_TYPE, ReminderScheduler.TYPE_GROUP_WATER)
        }
        return PendingIntent.getBroadcast(
            context, notifId * 10 + slot, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun notifManager(context: Context) =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
}
