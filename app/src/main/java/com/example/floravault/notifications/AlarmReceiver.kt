package com.example.floravault.notifications

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.floravault.MainActivity
import com.example.floravault.R
import com.example.floravault.data.local.PlantDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        Log.d(TAG, "onReceive: action=${intent.action}")

        val notifEnabled = context
            .getSharedPreferences("floravault_prefs", Context.MODE_PRIVATE)
            .getBoolean("notifications_enabled", true)
        Log.d(TAG, "onReceive: notifications_enabled=$notifEnabled")
        if (!notifEnabled) {
            Log.d(TAG, "onReceive: RETURNING EARLY — notifications disabled")
            return
        }

        val result = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ACTION_PLANT_WATER -> {
                        val plantId = intent.getIntExtra(ReminderScheduler.KEY_PLANT_ID, -1)
                        val plantName = intent.getStringExtra(ReminderScheduler.KEY_PLANT_NAME) ?: ""
                        Log.d(TAG, "ACTION_PLANT_WATER: plantId=$plantId plantName=$plantName")
                        if (plantId > 0) {
                            postPlantNotif(context, plantId, plantName, ReminderScheduler.TYPE_WATER)
                            Log.d(TAG, "ACTION_PLANT_WATER: postPlantNotif done")
                        } else {
                            Log.w(TAG, "ACTION_PLANT_WATER: invalid plantId=$plantId, skipping")
                        }
                    }
                    ACTION_PLANT_FERTILIZE -> {
                        val plantId = intent.getIntExtra(ReminderScheduler.KEY_PLANT_ID, -1)
                        val plantName = intent.getStringExtra(ReminderScheduler.KEY_PLANT_NAME) ?: ""
                        Log.d(TAG, "ACTION_PLANT_FERTILIZE: plantId=$plantId plantName=$plantName")
                        if (plantId > 0) {
                            postPlantNotif(context, plantId, plantName, ReminderScheduler.TYPE_FERTILIZE)
                            Log.d(TAG, "ACTION_PLANT_FERTILIZE: postPlantNotif done")
                        } else {
                            Log.w(TAG, "ACTION_PLANT_FERTILIZE: invalid plantId=$plantId, skipping")
                        }
                    }
                    ACTION_GROUP_WATER -> {
                        val groupId = intent.getLongExtra(ReminderScheduler.KEY_GROUP_ID, -1L)
                        Log.d(TAG, "ACTION_GROUP_WATER: groupId=$groupId")
                        if (groupId > 0) {
                            val db = PlantDatabase.getInstance(context)
                            val group = db.plantGroupDao().getGroupById(groupId)
                            if (group == null) {
                                Log.w(TAG, "ACTION_GROUP_WATER: group not found for id=$groupId, returning")
                                return@launch
                            }
                            Log.d(TAG, "ACTION_GROUP_WATER: group='${group.name}' reminderMode=${group.reminderMode} notificationsEnabled=${group.notificationsEnabled}")
                            val plants = db.plantDao().getPlantsByGroupSuspend(groupId)
                            Log.d(TAG, "ACTION_GROUP_WATER: plants.size=${plants.size}")
                            val isChecklist = context
                                .getSharedPreferences("floravault_prefs", Context.MODE_PRIVATE)
                                .getBoolean("group_checklist_mode", false)
                            Log.d(TAG, "ACTION_GROUP_WATER: isChecklist=$isChecklist")
                            Log.d(TAG, "ACTION_GROUP_WATER: calling GroupNotifBuilder.buildAndPost")
                            GroupNotifBuilder.buildAndPost(
                                context,
                                notifId = ReminderScheduler.NOTIF_GROUP_BASE + groupId.toInt(),
                                group = group,
                                plants = plants,
                                isChecklistMode = isChecklist
                            )
                            Log.d(TAG, "ACTION_GROUP_WATER: buildAndPost returned")
                        } else {
                            Log.w(TAG, "ACTION_GROUP_WATER: invalid groupId=$groupId, skipping")
                        }
                    }
                    else -> {
                        Log.w(TAG, "onReceive: unhandled action=${intent.action}")
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "onReceive: UNCAUGHT EXCEPTION in coroutine: ${e::class.simpleName}: ${e.message}", e)
            } finally {
                Log.d(TAG, "onReceive: calling result.finish()")
                result.finish()
            }
        }
    }

    private fun postPlantNotif(context: Context, plantId: Int, plantName: String, type: String) {
        val isWater = type == ReminderScheduler.TYPE_WATER
        val notifId = if (isWater) ReminderScheduler.NOTIF_WATER_BASE + plantId
                      else ReminderScheduler.NOTIF_FERT_BASE + plantId

        val snoozePi = actionPi(context, notifId, NotificationActionReceiver.ACTION_SNOOZE, plantId, type, slot = 1)
        val donePi = actionPi(context, notifId, NotificationActionReceiver.ACTION_MARK_DONE, plantId, type, slot = 2)
        val dismissPi = actionPi(context, notifId, NotificationActionReceiver.ACTION_DISMISSED, plantId, type, slot = 3)
        val openPi = openPlantPi(context, notifId, plantId)

        val builder = NotificationCompat.Builder(context, NotificationChannels.CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_notifications)
            .setContentTitle(if (isWater) "Time to water $plantName! 💧" else "Fertilize $plantName! 🌱")
            .setContentText(if (isWater) "Your plant needs watering today." else "Your plant is due for fertilizing.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openPi)
            .setAutoCancel(true)
            .setDeleteIntent(dismissPi)
            .addAction(0, "⏰ Snooze", snoozePi)
            .addAction(0, "Done ✓", donePi)

        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .notify(notifId, builder.build())
    }

    private fun actionPi(
        context: Context, notifId: Int, action: String,
        plantId: Int, type: String, slot: Int
    ): PendingIntent {
        val intent = Intent(context, NotificationActionReceiver::class.java).apply {
            this.action = action
            putExtra(NotificationActionReceiver.EXTRA_PLANT_ID, plantId)
            putExtra(NotificationActionReceiver.EXTRA_TYPE, type)
            putExtra(NotificationActionReceiver.EXTRA_NOTIF_ID, notifId)
        }
        return PendingIntent.getBroadcast(
            context, notifId * 10 + slot, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun openPlantPi(context: Context, notifId: Int, plantId: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_PLANT_ID, plantId)
        }
        return PendingIntent.getActivity(
            context, notifId, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val TAG = "FV_Notif"
        const val ACTION_PLANT_WATER = "com.example.floravault.ACTION_PLANT_WATER"
        const val ACTION_PLANT_FERTILIZE = "com.example.floravault.ACTION_PLANT_FERTILIZE"
        const val ACTION_GROUP_WATER = "com.example.floravault.ACTION_GROUP_WATER"
    }
}
