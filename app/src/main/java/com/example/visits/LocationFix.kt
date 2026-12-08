package com.example.visits

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

sealed interface FixResult {
    data class Ok(val draft: VisitDraft) : FixResult
    data object NoPermission : FixResult
    data object LocationOff : FixResult
    data object Timeout : FixResult
}

fun hasLocationPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

/** One location fix for a check-in: GPS first, then network. No listener is left running afterwards. */
@SuppressLint("MissingPermission")
suspend fun currentFix(context: Context, timeoutMs: Long = 20_000): FixResult {
    if (!hasLocationPermission(context)) return FixResult.NoPermission
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return FixResult.LocationOff
    val gps = runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
    val network = runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)
    val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val providers = usableProviders(gps, network, hasFine, Build.VERSION.SDK_INT)
    if (providers.isEmpty()) return FixResult.LocationOff

    var location: Location? = null
    for ((i, provider) in providers.withIndex()) {
        val share = if (providers.size == 1) timeoutMs else if (i == 0) timeoutMs * 6 / 10 else timeoutMs * 4 / 10
        location = withTimeoutOrNull(share) {
            try {
                singleUpdate(context, lm, provider)
            } catch (e: SecurityException) {
                null // permission taken away between the check and the request
            } catch (e: IllegalArgumentException) {
                null // this phone has no such provider
            }
        }
        if (location != null) break
    }
    return location?.let {
        FixResult.Ok(VisitDraft(it.latitude, it.longitude, if (it.hasAccuracy()) it.accuracy else UNKNOWN_ACCURACY_M))
    } ?: FixResult.Timeout
}

@SuppressLint("MissingPermission")
private suspend fun singleUpdate(context: Context, lm: LocationManager, provider: String): Location? =
    suspendCancellableCoroutine { cont ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val signal = CancellationSignal()
            cont.invokeOnCancellation { signal.cancel() }
            lm.getCurrentLocation(provider, signal, ContextCompat.getMainExecutor(context)) { loc ->
                if (cont.isActive) cont.resume(loc)
            }
        } else {
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    if (cont.isActive) cont.resume(location)
                }
                @Deprecated("Required below API 29")
                override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
                override fun onProviderEnabled(provider: String) = Unit
                override fun onProviderDisabled(provider: String) = Unit
            }
            cont.invokeOnCancellation { runCatching { lm.removeUpdates(listener) } }
            @Suppress("DEPRECATION")
            lm.requestSingleUpdate(provider, listener, context.mainLooper)
        }
    }
