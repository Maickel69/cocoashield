package com.cocoashield.app.utils

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat

data class GeoCoordinates(
    val latitude: Double,
    val longitude: Double,
    val isRealGps: Boolean
)

object LocationHelper {

    private const val DEFAULT_LAT = -1.0234
    private const val DEFAULT_LNG = -77.5432

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    fun getBestLastKnownLocation(context: Context): GeoCoordinates {
        if (!hasLocationPermission(context)) {
            return GeoCoordinates(DEFAULT_LAT, DEFAULT_LNG, isRealGps = false)
        }

        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return GeoCoordinates(DEFAULT_LAT, DEFAULT_LNG, isRealGps = false)

        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )

        var bestLocation: Location? = null
        for (provider in providers) {
            val loc = runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull() ?: continue
            if (bestLocation == null || loc.time > bestLocation.time) {
                bestLocation = loc
            }
        }

        return if (bestLocation != null) {
            GeoCoordinates(
                latitude = bestLocation.latitude,
                longitude = bestLocation.longitude,
                isRealGps = true
            )
        } else {
            GeoCoordinates(DEFAULT_LAT, DEFAULT_LNG, isRealGps = false)
        }
    }
}
