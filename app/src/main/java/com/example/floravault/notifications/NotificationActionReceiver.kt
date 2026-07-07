package com.example.floravault.notifications

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.floravault.data.local.PlantDatabase
import com.example.floravault.data.local.displayName
import com.example.floravault.data.repository.PlantRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                handle(context, intent)
            } finally {
                result.finish()
            }
        }
    }

    private suspend fun handle(context: Context, intent: Intent) {
        val plantId = intent.getIntExtra(EXTRA_PLANT_ID, -1)
        val groupId = intent.getLongExtra(EXTRA_GROUP_ID, -1L)
        val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, -1)
        val type = intent.getStringExtra(EXTRA_TYPE) ?: ""

        val db = PlantDatabase.getInstance(context)
        val repo = PlantRepository(db.plantDao(), db.logEntryDao(), db.plantGroupDao())
        val prefs = context.getSharedPreferences("floravault_prefs", Context.MODE_PRIVATE)
        val snoozeMinutes = prefs.getInt(PREF_SNOOZE_DURATION, 30)

        when (intent.action) {
            ACTION_MARK_DONE -> {
                if (plantId > 0) {
                    when (type) {
                        ReminderScheduler.TYPE_WATER -> repo.logWatering(plantId)
                        ReminderScheduler.TYPE_FERTILIZE -> repo.logFertilizing(plantId)
                    }
                    val plant = repo.getPlantById(plantId)
                    if (plant != null && plant.reminderMode == "CYCLE") {
                        ReminderScheduler.schedulePlantReminders(context, plant)
                    }
                }
                cancelNotif(context, notifId)
            }

            ACTION_SNOOZE -> {
                if (plantId > 0) {
                    val plant = repo.getPlantById(plantId)
                    if (plant != null) {
                        val req = OneTimeWorkRequestBuilder<ReminderWorker>()
                            .setInitialDelay(snoozeMinutes.toLong(), TimeUnit.MINUTES)
                            .setInputData(workDataOf(
                                ReminderScheduler.KEY_PLANT_ID to plantId,
                                ReminderScheduler.KEY_PLANT_NAME to plant.name,
                                ReminderScheduler.KEY_REMINDER_TYPE to type
                            ))
                            .build()
                        WorkManager.getInstance(context).enqueue(req)
                    }
                }
                cancelNotif(context, notifId)
            }

            ACTION_DISMISSED -> {
                if (plantId > 0) {
                    val plant = repo.getPlantById(plantId) ?: return
                    when (plant.reminderMode) {
                        "CYCLE" -> {
                            val delayDays = when (type) {
                                ReminderScheduler.TYPE_WATER -> plant.wateringIntervalDays
                                ReminderScheduler.TYPE_FERTILIZE -> plant.fertilizingIntervalDays
                                else -> 0
                            }
                            val workName = if (type == ReminderScheduler.TYPE_WATER)
                                "water_plant_$plantId" else "fert_plant_$plantId"
                            if (delayDays > 0) {
                                enqueueDelayed(context, workName,
                                    delayDays * 86_400_000L,
                                    workDataOf(
                                        ReminderScheduler.KEY_PLANT_ID to plantId,
                                        ReminderScheduler.KEY_PLANT_NAME to plant.displayName(),
                                        ReminderScheduler.KEY_REMINDER_TYPE to type
                                    )
                                )
                            }
                        }
                        "TIME_BASED" -> ReminderScheduler.schedulePlantReminders(context, plant)
                    }
                } else if (groupId > 0) {
                    GroupNotifBuilder.clearCheckedState(context, notifId)
                    val db = PlantDatabase.getInstance(context)
                    val group = db.plantGroupDao().getGroupById(groupId) ?: return
                    val plants = db.plantDao().getPlantsByGroupSuspend(groupId)
                    when (group.reminderMode) {
                        "CYCLE" -> {
                            if (group.groupWateringIntervalDays > 0) {
                                enqueueDelayed(context, "group_$groupId",
                                    group.groupWateringIntervalDays * 86_400_000L,
                                    workDataOf(
                                        ReminderScheduler.KEY_GROUP_ID to groupId,
                                        ReminderScheduler.KEY_REMINDER_TYPE to ReminderScheduler.TYPE_GROUP_WATER,
                                        ReminderScheduler.KEY_GROUP_NAME to group.name,
                                        ReminderScheduler.KEY_PLANT_COUNT to plants.size
                                    )
                                )
                            }
                        }
                        "TIME_BASED" -> ReminderScheduler.scheduleGroupReminder(context, group, plants.size)
                    }
                }
            }

            // Logs ALL plants in the group, regardless of checklist checked state
            ACTION_MARK_ALL_GROUP -> {
                if (groupId > 0) {
                    val plants = db.plantDao().getPlantsByGroupSuspend(groupId)
                    plants.forEach { repo.logWatering(it.id) }
                    val group = db.plantGroupDao().getGroupById(groupId)
                    if (group != null) {
                        val updated = group.copy(lastGroupWatered = System.currentTimeMillis())
                        db.plantGroupDao().updateGroup(updated)
                        ReminderScheduler.scheduleGroupReminder(context, updated, plants.size)
                    }
                }
                GroupNotifBuilder.clearCheckedState(context, notifId)
                cancelNotif(context, notifId)
            }

            ACTION_SNOOZE_GROUP -> {
                if (groupId > 0) {
                    val req = OneTimeWorkRequestBuilder<ReminderWorker>()
                        .setInitialDelay(snoozeMinutes.toLong(), TimeUnit.MINUTES)
                        .setInputData(workDataOf(
                            ReminderScheduler.KEY_GROUP_ID to groupId,
                            ReminderScheduler.KEY_REMINDER_TYPE to ReminderScheduler.TYPE_GROUP_WATER
                        ))
                        .build()
                    WorkManager.getInstance(context).enqueue(req)
                }
                GroupNotifBuilder.clearCheckedState(context, notifId)
                cancelNotif(context, notifId)
            }

        }

    }

    private fun enqueueDelayed(context: Context, uniqueName: String, delayMs: Long, data: androidx.work.Data) {
        val req = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setInputData(data)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(uniqueName, ExistingWorkPolicy.REPLACE, req)
    }

    private fun cancelNotif(context: Context, notifId: Int) {
        if (notifId > 0) {
            (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(notifId)
        }
    }

    companion object {
        const val ACTION_MARK_DONE = "com.example.floravault.ACTION_MARK_DONE"
        const val ACTION_SNOOZE = "com.example.floravault.ACTION_SNOOZE"
        const val ACTION_DISMISSED = "com.example.floravault.ACTION_DISMISSED"
        const val ACTION_MARK_ALL_GROUP = "com.example.floravault.ACTION_MARK_ALL_GROUP"
        const val ACTION_SNOOZE_GROUP = "com.example.floravault.ACTION_SNOOZE_GROUP"

        const val EXTRA_PLANT_ID = "plant_id"
        const val EXTRA_GROUP_ID = "group_id"
        const val EXTRA_TYPE = "type"
        const val EXTRA_NOTIF_ID = "notif_id"

        const val PREF_SNOOZE_DURATION = "snooze_duration_minutes"
    }
}
