package com.example.floravault

import android.app.Application
import com.google.firebase.database.FirebaseDatabase

class FloraVaultApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Must be called before any DatabaseReference is created.
        // Queues writes to disk so they survive process death and are retried on next launch.
        FirebaseDatabase.getInstance().setPersistenceEnabled(true)
    }
}
