package com.example.group2mts.service

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

data class Coordinates(val latitude: Double, val longitude: Double)

object LocationHelper {
    private const val PREFS = "gluggo_location"
    private const val KEY_LAT = "last_lat"
    private const val KEY_LON = "last_lon"
    private const val KEY_ASKED = "permission_asked"

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    fun alreadyAsked(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ASKED, false)

    fun markAsked(context: Context) {
        prefs(context).edit().putBoolean(KEY_ASKED, true).apply()
    }

    /**
     * Device location (rounded to ~1 km) -> last saved location -> null.
     * A null result means the caller should fall back to default coordinates.
     */
    suspend fun getCoordinates(context: Context): Coordinates? {
        val app = context.applicationContext
        if (hasPermission(app)) {
            val loc = withTimeoutOrNull(4_000) { currentLocation(app) } ?: lastLocation(app)
            if (loc != null) {
                val c = Coordinates(round2(loc.latitude), round2(loc.longitude))
                save(app, c)
                return c
            }
        }
        return cached(app)
    }

    @SuppressLint("MissingPermission")
    private suspend fun currentLocation(context: Context): Location? =
        suspendCancellableCoroutine { cont ->
            val cts = CancellationTokenSource()
            cont.invokeOnCancellation { cts.cancel() }
            LocationServices.getFusedLocationProviderClient(context)
                .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cts.token)
                .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                .addOnFailureListener { if (cont.isActive) cont.resume(null) }
        }

    @SuppressLint("MissingPermission")
    private suspend fun lastLocation(context: Context): Location? =
        withTimeoutOrNull(2_000) {
            suspendCancellableCoroutine<Location?> { cont ->
                LocationServices.getFusedLocationProviderClient(context).lastLocation
                    .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                    .addOnFailureListener { if (cont.isActive) cont.resume(null) }
            }
        }

    private fun round2(v: Double) = Math.round(v * 100) / 100.0

    private fun save(context: Context, c: Coordinates) {
        prefs(context).edit()
            .putString(KEY_LAT, c.latitude.toString())
            .putString(KEY_LON, c.longitude.toString())
            .apply()
    }

    private fun cached(context: Context): Coordinates? {
        val p = prefs(context)
        val lat = p.getString(KEY_LAT, null)?.toDoubleOrNull() ?: return null
        val lon = p.getString(KEY_LON, null)?.toDoubleOrNull() ?: return null
        return Coordinates(lat, lon)
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}