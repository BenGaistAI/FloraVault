package com.example.floravault.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.floravault.data.local.PlantDatabase
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

// Re-schedules all active reminders after device reboot (AlarmManager alarms are lost).
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

        val result = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return@launch
                val db = PlantDatabase.getInstance(context)

                val plants = db.plantDao().getAllPlantsSuspend(uid)
                plants.filter { it.reminderMode != "NONE" }.forEach { plant ->
                    ReminderScheduler.schedulePlantReminders(context, plant)
                }

                val groups = db.plantGroupDao().getAllGroupsSuspend(uid)
                groups.filter { it.reminderMode != "NONE" && it.notificationsEnabled }.forEach { group ->
                    val count = db.plantDao().getPlantsByGroupSuspend(group.id).size
                    ReminderScheduler.scheduleGroupReminder(context, group, count)
                }
            } finally {
                result.finish()
            }
        }
    }
}
