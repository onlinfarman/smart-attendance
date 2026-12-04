package com.smartattendance.app.util

import android.annotation.SuppressLint
import android.content.Context
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class LatLng(val lat: Double, val lng: Double)

/**
 * Foreground-only location, captured at the moment of punch.
 * No background location is ever requested.
 */
object LocationHelper {

    @SuppressLint("MissingPermission")
    suspend fun currentLocation(context: Context): LatLng? = withContext(Dispatchers.IO) {
        try {
            val client = LocationServices.getFusedLocationProviderClient(context)
            val token = CancellationTokenSource().token
            val location = Tasks.await(
                client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, token)
            ) ?: Tasks.await(client.lastLocation)
            location?.let { LatLng(it.latitude, it.longitude) }
        } catch (_: Exception) {
            null
        }
    }
}
