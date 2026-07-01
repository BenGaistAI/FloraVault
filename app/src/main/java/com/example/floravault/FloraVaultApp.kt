package com.example.floravault

import android.app.Application
import com.example.floravault.notifications.NotificationChannels
import com.example.floravault.notifications.ReminderScheduler
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class FloraVaultApp : Application() {
    override fun onCreate() {
        super.onCreate()
        FirebaseDatabase.getInstance().setPersistenceEnabled(true)
        NotificationChannels.create(this)

        // Re-schedule all reminders on login (ensures grouped/ungrouped state is consistent)
        FirebaseAuth.getInstance().addAuthStateListener { auth ->
            auth.currentUser?.uid?.let { uid ->
                CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
                    ReminderScheduler.runStartupReminderAudit(applicationContext, uid)
                }
            }
        }
    }
}
