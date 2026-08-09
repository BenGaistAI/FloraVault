package com.example.floravault.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Best-effort location + reverse-geocode lookup for Catalog entries.
 * Returns (latitude, longitude, locationName) — all null when permission is
 * missing, location is unavailable, or geocoding fails.
 */
object CatalogLocationHelper {

    suspend fun getCurrentLocationName(context: Context): Triple<Double?, Double?, String?> {
        if (!hasLocationPermission(context)) return Triple(null, null, null)
        val location = getLastLocation(context) ?: return Triple(null, null, null)
        val locationName = reverseGeocode(context, location.latitude, location.longitude)
        return Triple(location.latitude, location.longitude, locationName)
    }

    /** Raw lat/lng without reverse-geocoding — null if permission missing or location unavailable. */
    suspend fun getCurrentLatLng(context: Context): Pair<Double, Double>? {
        if (!hasLocationPermission(context)) return null
        val location = getLastLocation(context) ?: return null
        return location.latitude to location.longitude
    }

    fun hasLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private suspend fun getLastLocation(context: Context): Location? =
        suspendCancellableCoroutine { cont ->
            try {
                LocationServices.getFusedLocationProviderClient(context).lastLocation
                    .addOnSuccessListener { location -> if (cont.isActive) cont.resume(location) }
                    .addOnFailureListener { if (cont.isActive) cont.resume(null) }
            } catch (_: SecurityException) {
                if (cont.isActive) cont.resume(null)
            }
        }

    @Suppress("DEPRECATION")
    private suspend fun reverseGeocode(context: Context, lat: Double, lng: Double): String? =
        withContext(Dispatchers.IO) {
            try {
                val geocoder = Geocoder(context, Locale.getDefault())
                val addresses = geocoder.getFromLocation(lat, lng, 1)
                addresses?.firstOrNull()?.let { address ->
                    listOf(address.locality, address.countryName)
                        .filterNotNull()
                        .joinToString(", ")
                }?.takeIf { it.isNotBlank() }
            } catch (_: Exception) {
                null
            }
        }
}
