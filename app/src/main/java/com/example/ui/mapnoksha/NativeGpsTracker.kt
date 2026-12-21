package com.example.ui.mapnoksha

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource

data class LiveGpsReading(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val bearing: Float?,
    val providerLabelBn: String,
    val timestampMs: Long,
)

/**
 * 100% free live GPS tracker built primarily on Android's native [LocationManager]
 * (direct phone GPS hardware + Network/Wi-Fi fallback) so it works even on phones
 * without Google Location Accuracy or Play Services. Zero paid APIs.
 */
class NativeGpsTracker(context: Context) {

    private val appContext = context.applicationContext
    private val locationManager = appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val fusedClient: FusedLocationProviderClient? = runCatching {
        LocationServices.getFusedLocationProviderClient(appContext)
    }.getOrNull()

    private var activeCallback: ((LiveGpsReading) -> Unit)? = null
    private var lastBestLocation: Location? = null
    private val registeredProviders = mutableSetOf<String>()
    private var fusedRegistered = false
    private var gpsCancellation: CancellationSignal? = null
    private var netCancellation: CancellationSignal? = null
    private var fusedCts: CancellationTokenSource? = null

    private val nativeListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            handleCandidate(location)
        }

        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    }

    private val fusedCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.lastLocation?.let(::handleCandidate)
        }
    }

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun isLocationEnabled(): Boolean {
        val anyProviderEnabled = runCatching {
            LocationManagerCompat.isLocationEnabled(locationManager)
        }.getOrDefault(false)
        if (anyProviderEnabled) return true
        return isProviderEnabledSafe(LocationManager.GPS_PROVIDER) ||
            isProviderEnabledSafe(LocationManager.NETWORK_PROVIDER)
    }

    private fun isProviderEnabledSafe(provider: String): Boolean {
        return runCatching { locationManager.isProviderEnabled(provider) }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun getBestLastKnownLocation(): Location? {
        if (!hasLocationPermission()) return null
        val providers = buildSet {
            add(LocationManager.GPS_PROVIDER)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
            runCatching { addAll(locationManager.getProviders(true)) }
        }
        var best: Location? = null
        for (provider in providers) {
            val loc = runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull()
                ?: continue
            if (isBetterLocation(loc, best)) {
                best = loc
            }
        }
        return best
    }

    @SuppressLint("MissingPermission")
    fun startTracking(onLocation: (LiveGpsReading) -> Unit) {
        activeCallback = onLocation
        if (!hasLocationPermission()) return

        // Deliver best cached reading immediately so the blue dot appears without waiting
        getBestLastKnownLocation()?.let { cached ->
            handleCandidate(cached)
        }

        // 1. Direct built-in phone GPS satellite receiver (works completely offline too!)
        registerProviderIfEnabled(LocationManager.GPS_PROVIDER, 1500L)

        // 2. Native Network/Wi-Fi provider (fast indoor lock while GPS satellites connect)
        registerProviderIfEnabled(LocationManager.NETWORK_PROVIDER, 2000L)

        // 3. Fused provider fallback on API 31+ (pure Android framework)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            registerProviderIfEnabled(LocationManager.FUSED_PROVIDER, 2000L)
        }

        // 4. Optional free Play Services fused boost (safe no-op if unavailable)
        if (!fusedRegistered) {
            runCatching {
                val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2500L)
                    .setMinUpdateIntervalMillis(1500L)
                    .setMinUpdateDistanceMeters(0f)
                    .build()
                fusedClient?.requestLocationUpdates(req, fusedCallback, Looper.getMainLooper())
                fusedRegistered = true
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerProviderIfEnabled(provider: String, minTimeMs: Long) {
        if (registeredProviders.contains(provider)) return
        if (!isProviderEnabledSafe(provider)) return
        runCatching {
            locationManager.requestLocationUpdates(
                provider,
                minTimeMs,
                0f,
                nativeListener,
                Looper.getMainLooper(),
            )
            registeredProviders.add(provider)
        }
    }

    @SuppressLint("MissingPermission")
    fun requestImmediateFix(onLocation: (LiveGpsReading) -> Unit) {
        activeCallback = onLocation
        if (!hasLocationPermission()) return

        // Start continuous stream if not already active
        startTracking(onLocation)

        // Cancel previous single-shot probes
        gpsCancellation?.cancel()
        netCancellation?.cancel()
        fusedCts?.cancel()

        val executor = ContextCompat.getMainExecutor(appContext)

        // Probe GPS hardware directly
        if (isProviderEnabledSafe(LocationManager.GPS_PROVIDER)) {
            val sig = CancellationSignal()
            gpsCancellation = sig
            runCatching {
                LocationManagerCompat.getCurrentLocation(
                    locationManager,
                    LocationManager.GPS_PROVIDER,
                    sig,
                    executor,
                ) { loc ->
                    if (loc != null) handleCandidate(loc)
                }
            }
        }

        // Probe Network provider directly (much faster indoors)
        if (isProviderEnabledSafe(LocationManager.NETWORK_PROVIDER)) {
            val sig = CancellationSignal()
            netCancellation = sig
            runCatching {
                LocationManagerCompat.getCurrentLocation(
                    locationManager,
                    LocationManager.NETWORK_PROVIDER,
                    sig,
                    executor,
                ) { loc ->
                    if (loc != null) handleCandidate(loc)
                }
            }
        }

        // Probe free FusedLocationProviderClient as extra fast fallback
        runCatching {
            val cts = CancellationTokenSource()
            fusedCts = cts
            fusedClient?.lastLocation?.addOnSuccessListener { loc ->
                if (loc != null) handleCandidate(loc)
            }
            fusedClient?.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token)
                ?.addOnSuccessListener { loc ->
                    if (loc != null) handleCandidate(loc)
                }
        }
    }

    fun stopTracking() {
        registeredProviders.clear()
        fusedRegistered = false
        gpsCancellation?.cancel()
        gpsCancellation = null
        netCancellation?.cancel()
        netCancellation = null
        fusedCts?.cancel()
        fusedCts = null
        runCatching { locationManager.removeUpdates(nativeListener) }
        runCatching { fusedClient?.removeLocationUpdates(fusedCallback) }
    }

    private fun handleCandidate(location: Location) {
        if (!isBetterLocation(location, lastBestLocation)) return
        lastBestLocation = location
        val bearing = if (location.hasBearing() && location.speed >= 0.6f && location.bearing.isFinite()) {
            location.bearing
        } else {
            null
        }
        val label = when (location.provider) {
            LocationManager.GPS_PROVIDER -> "GPS"
            LocationManager.NETWORK_PROVIDER -> "নেটওয়ার্ক"
            else -> "GPS"
        }
        val reading = LiveGpsReading(
            latitude = location.latitude,
            longitude = location.longitude,
            accuracyMeters = if (location.hasAccuracy()) location.accuracy else 25f,
            bearing = bearing,
            providerLabelBn = label,
            timestampMs = if (location.time > 0L) location.time else System.currentTimeMillis(),
        )
        activeCallback?.invoke(reading)
    }

    private fun isBetterLocation(candidate: Location, currentBest: Location?): Boolean {
        if (currentBest == null) return true

        val candTime = if (candidate.time > 0L) candidate.time else System.currentTimeMillis()
        val bestTime = if (currentBest.time > 0L) currentBest.time else 0L
        val timeDelta = candTime - bestTime
        val isSignificantlyNewer = timeDelta > 20_000L
        val isSignificantlyOlder = timeDelta < -20_000L
        val isNewer = timeDelta > 0L

        if (isSignificantlyNewer) return true
        if (isSignificantlyOlder) return false

        val accDelta = (candidate.accuracy - currentBest.accuracy).toInt()
        val isMoreAccurate = accDelta < 0
        val isLessAccurate = accDelta > 0
        val isSignificantlyLessAccurate = accDelta > 150

        val isFromGps = candidate.provider == LocationManager.GPS_PROVIDER
        val bestIsGps = currentBest.provider == LocationManager.GPS_PROVIDER

        // Prefer fresh GPS hardware fix over coarse network fix
        if (isFromGps && !bestIsGps && timeDelta > -10_000L && candidate.accuracy <= 60f) return true
        if (isMoreAccurate) return true
        if (isNewer && !isLessAccurate) return true
        if (isNewer && !isSignificantlyLessAccurate && isFromGps == bestIsGps) return true
        return false
    }
}
