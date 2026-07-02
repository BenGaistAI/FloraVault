package com.example.floravault.notifications

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.floravault.MainActivity
import com.example.floravault.R
import com.example.floravault.data.local.PlantDatabase
import com.example.floravault.notifications.ReminderScheduler.KEY_GROUP_ID
import com.example.floravault.notifications.ReminderScheduler.KEY_PLANT_ID
import com.example.floravault.notifications.ReminderScheduler.KEY_PLANT_NAME
import com.example.floravault.notifications.ReminderScheduler.KEY_REMINDER_TYPE
import com.example.floravault.notifications.ReminderScheduler.NOTIF_FERT_BASE
import com.example.floravault.notifications.ReminderScheduler.NOTIF_GROUP_BASE
import com.example.floravault.notifications.ReminderScheduler.NOTIF_WATER_BASE
import com.example.floravault.notifications.ReminderScheduler.TYPE_FERTILIZE
import com.example.floravault.notifications.ReminderScheduler.TYPE_GROUP_WATER
import com.example.floravault.notifications.ReminderScheduler.TYPE_WATER

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        Log.d(TAG, "ReminderWorker.doWork: START")
        val notifEnabled = applicationContext
            .getSharedPreferences("floravault_prefs", Context.MODE_PRIVATE)
            .getBoolean("notifications_enabled", true)
        Log.d(TAG, "ReminderWorker.doWork: notifications_enabled=$notifEnabled")
        if (!notifEnabled) return Result.success()

        val plantId = inputData.getInt(KEY_PLANT_ID, -1)
        val groupId = inputData.getLong(KEY_GROUP_ID, -1L)
        val type = inputData.getString(KEY_REMINDER_TYPE) ?: return Result.failure()
        val plantName = inputData.getString(KEY_PLANT_NAME) ?: "Your plant"
        Log.d(TAG, "ReminderWorker.doWork: type=$type plantId=$plantId groupId=$groupId plantName=$plantName")

        when (type) {
            TYPE_WATER -> postWaterNotif(plantId, plantName)
            TYPE_FERTILIZE -> postFertNotif(plantId, plantName)
            TYPE_GROUP_WATER -> {
                if (groupId <= 0L) {
                    Log.w(TAG, "ReminderWorker.doWork: invalid groupId=$groupId, returning failure")
                    return Result.failure()
                }
                val db = PlantDatabase.getInstance(applicationContext)
                val group = db.plantGroupDao().getGroupById(groupId)
                if (group == null) {
                    Log.w(TAG, "ReminderWorker.doWork: group not found for id=$groupId, returning failure")
                    return Result.failure()
                }
                val plants = db.plantDao().getPlantsByGroupSuspend(groupId)
                val isChecklist = applicationContext
                    .getSharedPreferences("floravault_prefs", Context.MODE_PRIVATE)
                    .getBoolean("group_checklist_mode", false)
                Log.d(TAG, "ReminderWorker.doWork: group='${group.name}' plants=${plants.size} isChecklist=$isChecklist")
                Log.d(TAG, "ReminderWorker.doWork: calling buildAndPost")
                GroupNotifBuilder.buildAndPost(
                    applicationContext,
                    notifId = NOTIF_GROUP_BASE + groupId.toInt(),
                    group = group,
                    plants = plants,
                    isChecklistMode = isChecklist
                )
                Log.d(TAG, "ReminderWorker.doWork: buildAndPost returned")
            }
        }
        Log.d(TAG, "ReminderWorker.doWork: DONE returning success")
        return Result.success()
    }

    companion object {
        private const val TAG = AlarmReceiver.TAG
    }

    // Button order: Snooze (least committal, left) | Done (confirm, right)
    private fun postWaterNotif(plantId: Int, plantName: String) {
        val notifId = NOTIF_WATER_BASE + plantId
        val snoozePi = actionPi(notifId, NotificationActionReceiver.ACTION_SNOOZE, plantId, TYPE_WATER, slot = 1)
        val donePi = actionPi(notifId, NotificationActionReceiver.ACTION_MARK_DONE, plantId, TYPE_WATER, slot = 2)
        notify(
            notifId = notifId,
            title = "Time to water $plantName! 💧",
            body = "Your plant needs watering today.",
            contentPi = openPlantPi(notifId, plantId),
            actions = listOf("⏰ Snooze" to snoozePi, "Done ✓" to donePi)
        )
    }

    private fun postFertNotif(plantId: Int, plantName: String) {
        val notifId = NOTIF_FERT_BASE + plantId
        val snoozePi = actionPi(notifId, NotificationActionReceiver.ACTION_SNOOZE, plantId, TYPE_FERTILIZE, slot = 1)
        val donePi = actionPi(notifId, NotificationActionReceiver.ACTION_MARK_DONE, plantId, TYPE_FERTILIZE, slot = 2)
        notify(
            notifId = notifId,
            title = "Fertilize $plantName! 🌱",
            body = "Your plant is due for fertilizing.",
            contentPi = openPlantPi(notifId, plantId),
            actions = listOf("⏰ Snooze" to snoozePi, "Done ✓" to donePi)
        )
    }

    private fun actionPi(notifId: Int, action: String, plantId: Int, type: String, slot: Int): PendingIntent {
        val intent = Intent(applicationContext, NotificationActionReceiver::class.java).apply {
            this.action = action
            putExtra(NotificationActionReceiver.EXTRA_PLANT_ID, plantId)
            putExtra(NotificationActionReceiver.EXTRA_TYPE, type)
            putExtra(NotificationActionReceiver.EXTRA_NOTIF_ID, notifId)
        }
        return PendingIntent.getBroadcast(
            applicationContext, notifId * 10 + slot, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun openPlantPi(notifId: Int, plantId: Int): PendingIntent {
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_PLANT_ID, plantId)
        }
        return PendingIntent.getActivity(
            applicationContext, notifId, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun notify(
        notifId: Int, title: String, body: String,
        contentPi: PendingIntent,
        actions: List<Pair<String, PendingIntent>>
    ) {
        val builder = NotificationCompat.Builder(applicationContext, NotificationChannels.CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_notifications)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(contentPi)
            .setAutoCancel(true)

        actions.forEach { (label, pi) -> builder.addAction(0, label, pi) }

        (applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .notify(notifId, builder.build())
    }
}
