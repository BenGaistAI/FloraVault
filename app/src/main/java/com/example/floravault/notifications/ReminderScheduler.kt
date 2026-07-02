package com.example.floravault.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.floravault.data.local.Plant
import com.example.floravault.data.local.PlantDatabase
import com.example.floravault.data.local.PlantGroup
import com.example.floravault.data.local.displayName
import java.util.Calendar
import java.util.concurrent.TimeUnit

object ReminderScheduler {

    const val KEY_PLANT_ID = "plant_id"
    const val KEY_GROUP_ID = "group_id"
    const val KEY_REMINDER_TYPE = "reminder_type"
    const val KEY_PLANT_NAME = "plant_name"
    const val KEY_GROUP_NAME = "group_name"
    const val KEY_PLANT_COUNT = "plant_count"

    const val TYPE_WATER = "water"
    const val TYPE_FERTILIZE = "fertilize"
    const val TYPE_GROUP_WATER = "group_water"

    const val NOTIF_WATER_BASE = 1000
    const val NOTIF_FERT_BASE = 10000
    const val NOTIF_GROUP_BASE = 100000

    private const val REQ_WATER_BASE = 20000
    private const val REQ_FERT_BASE = 30000
    private const val REQ_GROUP_BASE = 40000

    // Minimum delay to prevent re-notifying immediately after a mark-done/watering action
    private val MIN_DELAY_MS = TimeUnit.MINUTES.toMillis(2)

    // If plant belongs to a group with bundled notifications on, individual reminder is suppressed.
    suspend fun schedulePlantReminders(context: Context, plant: Plant) {
        cancelPlantReminders(context, plant.id)
        if (plant.reminderMode == "NONE") return

        if (plant.groupId != null) {
            val group = PlantDatabase.getInstance(context).plantGroupDao().getGroupById(plant.groupId)
            if (group != null && group.notificationsEnabled) return
        }

        when (plant.reminderMode) {
            "CYCLE" -> schedulePlantCycle(context, plant)
            "TIME_BASED" -> schedulePlantTimeBased(context, plant)
        }
    }

    fun cancelPlantReminders(context: Context, plantId: Int) {
        WorkManager.getInstance(context).cancelUniqueWork("water_plant_$plantId")
        WorkManager.getInstance(context).cancelUniqueWork("fert_plant_$plantId")
        cancelAlarm(context, REQ_WATER_BASE + plantId,
            Intent(context, AlarmReceiver::class.java).apply { action = AlarmReceiver.ACTION_PLANT_WATER })
        cancelAlarm(context, REQ_FERT_BASE + plantId,
            Intent(context, AlarmReceiver::class.java).apply { action = AlarmReceiver.ACTION_PLANT_FERTILIZE })
    }

    fun scheduleGroupReminder(context: Context, group: PlantGroup, plantCount: Int) {
        cancelGroupReminder(context, group.id)
        if (!group.notificationsEnabled || group.reminderMode == "NONE") return

        when (group.reminderMode) {
            "CYCLE" -> {
                val now = System.currentTimeMillis()
                // lastGroupWatered == 0L means never watered — schedule one full interval from now
                // rather than firing immediately (which would happen if treated as Jan 1 1970).
                val nextFire = if (group.lastGroupWatered == 0L) {
                    now + group.groupWateringIntervalDays * 86_400_000L
                } else {
                    group.lastGroupWatered + group.groupWateringIntervalDays * 86_400_000L
                }
                val delay = (nextFire - now).coerceAtLeast(MIN_DELAY_MS)
                val req = OneTimeWorkRequestBuilder<ReminderWorker>()
                    .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                    .setInputData(workDataOf(
                        KEY_GROUP_ID to group.id,
                        KEY_REMINDER_TYPE to TYPE_GROUP_WATER,
                        KEY_GROUP_NAME to group.name,
                        KEY_PLANT_COUNT to plantCount
                    ))
                    .build()
                WorkManager.getInstance(context)
                    .enqueueUniqueWork("group_${group.id}", ExistingWorkPolicy.REPLACE, req)
            }
            "TIME_BASED" -> {
                val triggerMs = nextAlarmMs(
                    group.groupWaterReminderTimeHour,
                    group.groupWaterReminderTimeMinute,
                    group.groupWaterReminderDays
                )
                val intent = Intent(context, AlarmReceiver::class.java).apply {
                    action = AlarmReceiver.ACTION_GROUP_WATER
                    putExtra(KEY_GROUP_ID, group.id)
                }
                setExactAlarm(context, triggerMs, REQ_GROUP_BASE + group.id.toInt(), intent)
            }
        }
    }

    fun cancelGroupReminder(context: Context, groupId: Long) {
        WorkManager.getInstance(context).cancelUniqueWork("group_$groupId")
        cancelAlarm(context, REQ_GROUP_BASE + groupId.toInt(),
            Intent(context, AlarmReceiver::class.java).apply { action = AlarmReceiver.ACTION_GROUP_WATER })
    }

    // Audits all plants/groups to ensure individual reminders match group bundling state.
    // Call on login and when global notifications are turned back on.
    suspend fun runStartupReminderAudit(context: Context, userId: String) {
        val db = PlantDatabase.getInstance(context)
        val plants = db.plantDao().getAllPlantsSuspend(userId)
        val groups = db.plantGroupDao().getAllGroupsSuspend(userId)
        val groupMap = groups.associateBy { it.id }

        plants.forEach { plant ->
            val group = plant.groupId?.let { groupMap[it] }
            if (group != null && group.notificationsEnabled) {
                cancelPlantReminders(context, plant.id)
            } else {
                schedulePlantReminders(context, plant)
            }
        }

        groups.filter { it.notificationsEnabled && it.reminderMode != "NONE" }.forEach { group ->
            val count = plants.count { it.groupId == group.id }
            scheduleGroupReminder(context, group, count)
        }
    }

    private fun schedulePlantCycle(context: Context, plant: Plant) {
        val now = System.currentTimeMillis()

        if (plant.wateringIntervalDays > 0) {
            val nextFire = if (plant.lastWatered == 0L) {
                now + plant.wateringIntervalDays * 86_400_000L
            } else {
                plant.lastWatered + plant.wateringIntervalDays * 86_400_000L
            }
            val delay = (nextFire - now).coerceAtLeast(MIN_DELAY_MS)
            enqueueWorker(context, "water_plant_${plant.id}", delay,
                workDataOf(KEY_PLANT_ID to plant.id, KEY_REMINDER_TYPE to TYPE_WATER, KEY_PLANT_NAME to plant.displayName()))
        }

        if (plant.fertilizingIntervalDays > 0) {
            val nextFire = if (plant.lastFertilized == 0L) {
                now + plant.fertilizingIntervalDays * 86_400_000L
            } else {
                plant.lastFertilized + plant.fertilizingIntervalDays * 86_400_000L
            }
            val delay = (nextFire - now).coerceAtLeast(MIN_DELAY_MS)
            enqueueWorker(context, "fert_plant_${plant.id}", delay,
                workDataOf(KEY_PLANT_ID to plant.id, KEY_REMINDER_TYPE to TYPE_FERTILIZE, KEY_PLANT_NAME to plant.displayName()))
        }
    }

    private fun schedulePlantTimeBased(context: Context, plant: Plant) {
        val waterMs = nextAlarmMs(plant.waterReminderTimeHour, plant.waterReminderTimeMinute, plant.waterReminderDays)
        val waterIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_PLANT_WATER
            putExtra(KEY_PLANT_ID, plant.id)
            putExtra(KEY_PLANT_NAME, plant.displayName())
        }
        setExactAlarm(context, waterMs, REQ_WATER_BASE + plant.id, waterIntent)

        if (plant.fertilizingIntervalDays > 0 && plant.fertilizeReminderDays.isNotBlank()) {
            val fertMs = nextAlarmMs(plant.fertilizeReminderTimeHour, plant.fertilizeReminderTimeMinute, plant.fertilizeReminderDays)
            val fertIntent = Intent(context, AlarmReceiver::class.java).apply {
                action = AlarmReceiver.ACTION_PLANT_FERTILIZE
                putExtra(KEY_PLANT_ID, plant.id)
                putExtra(KEY_PLANT_NAME, plant.displayName())
            }
            setExactAlarm(context, fertMs, REQ_FERT_BASE + plant.id, fertIntent)
        }
    }

    private fun enqueueWorker(context: Context, uniqueName: String, delayMs: Long, data: androidx.work.Data) {
        val req = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setInputData(data)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(uniqueName, ExistingWorkPolicy.REPLACE, req)
    }

    // daysStr: comma-separated 1=Mon … 7=Sun; empty means daily
    fun nextAlarmMs(hour: Int, minute: Int, daysStr: String): Long {
        val now = System.currentTimeMillis()

        if (daysStr.isBlank()) {
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            if (cal.timeInMillis <= now) cal.add(Calendar.DAY_OF_MONTH, 1)
            return cal.timeInMillis
        }

        val targetDays = daysStr.split(",").mapNotNull { it.trim().toIntOrNull() }
            .map { d -> if (d == 7) Calendar.SUNDAY else d + 1 }.toSet()

        for (offset in 0..7) {
            val candidate = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_MONTH, offset)
                set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            if (candidate.get(Calendar.DAY_OF_WEEK) in targetDays && candidate.timeInMillis > now) {
                return candidate.timeInMillis
            }
        }
        return now + 86_400_000L
    }

    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
    }

    private fun setExactAlarm(context: Context, triggerMs: Long, requestCode: Int, intent: Intent) {
        val pi = PendingIntent.getBroadcast(context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        // USE_EXACT_ALARM (API 33+) is auto-granted, making canScheduleExactAlarms() return true.
        // SCHEDULE_EXACT_ALARM (API 31-32) is auto-granted at install but can be revoked.
        // Fallback: setAndAllowWhileIdle is still non-exact but fires during Doze maintenance windows.
        if (canScheduleExact(context)) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
        }
    }

    // cancelAlarm requires the same action as was used when the alarm was set so that
    // PendingIntent.FLAG_NO_CREATE can find and return the existing PendingIntent.
    // A no-action Intent will never match an action-bearing one, so the cancel silently does nothing.
    private fun cancelAlarm(context: Context, requestCode: Int, intent: Intent) {
        val pi = PendingIntent.getBroadcast(context, requestCode, intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE) ?: return
        (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pi)
    }
}
