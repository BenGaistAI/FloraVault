package com.example.floravault.ui.settings

import android.content.Context

object PrivacySettings {

    private fun prefs(context: Context) =
        context.getSharedPreferences("floravault_prefs", Context.MODE_PRIVATE)

    fun showLocationInCatalog(context: Context) =
        prefs(context).getBoolean("privacy_show_location", true)

    fun showDatesInCatalog(context: Context) =
        prefs(context).getBoolean("privacy_show_dates", true)

    fun showLocationInPlants(context: Context) =
        prefs(context).getBoolean("privacy_show_plant_location", true)

    fun showDatesInPlants(context: Context) =
        prefs(context).getBoolean("privacy_show_plant_dates", true)
}
