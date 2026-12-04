package com.example.legisly.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.legisly.MainActivity
import com.example.legisly.R
import com.example.legisly.data.UserPreferences
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.gms.tasks.Tasks
import java.util.Locale

/**
 * Runs in the background on a WorkManager schedule and posts a
 * notification when the user is physically in a new ZIP code.
 *
 * On a new ZIP it also updates the user's saved location, so the
 * notification (and the app after tapping it) reflects the new area.
 *
 * The full check is skipped quietly whenever something is missing
 * (alerts turned off, permissions revoked, GPS or geocoding failing).
 * A later scheduled run simply tries again.
 */
class LocationAlertsWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    companion object {
        // Unique work names shared with LocationFragment, which
        // schedules and cancels this worker.
        const val PERIODIC_WORK_NAME = "location_alerts"
        const val ONE_TIME_WORK_NAME = "location_alerts_now"

        private const val CHANNEL_ID = "location_alerts"
        private const val NOTIFICATION_ID = 2001

        // Posts the "New area detected" notification. Lives in the
        // companion object so other parts of the app (like
        // HomeFragment) can post the same notification.
        fun postNotification(context: Context, zipCode: String) {
            createNotificationChannel(context)

            // Starting the activity fresh makes the app show Home with
            // the newly saved ZIP, because Home reads the ZIP when it is
            // created.
            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }

            val openAppPendingIntent = PendingIntent.getActivity(
                context,
                0,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_location)
                .setContentTitle("New area detected: ZIP $zipCode")
                .setContentText("Tap to see the representatives and bills for where you are now.")
                .setContentIntent(openAppPendingIntent)
                .setAutoCancel(true)
                .build()

            val notificationManager = context.getSystemService(
                Context.NOTIFICATION_SERVICE
            ) as NotificationManager

            try {
                notificationManager.notify(NOTIFICATION_ID, notification)
            } catch (e: SecurityException) {
                Log.d("ZIP_DEBUG", "Could not post notification.", e)
            }
        }

        // A channel can be created any time before posting, so this
        // runs lazily on the first notification instead of at app start.
        private fun createNotificationChannel(context: Context) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Location alerts",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            channel.description = "Alerts you when you are in a new ZIP code."

            val notificationManager = context.getSystemService(
                Context.NOTIFICATION_SERVICE
            ) as NotificationManager

            notificationManager.createNotificationChannel(channel)
        }
    }

    override suspend fun doWork(): Result {
        val preferences = UserPreferences(applicationContext)

        if (!preferences.isAlertsEnabled()) {
            return Result.success()
        }

        // A pinned ZIP is never overwritten in the background
        // either, so the worker has nothing to watch while the
        // user has auto-update turned off.
        if (!preferences.isAutoUpdateEnabled()) {
            return Result.success()
        }

        val location = getCurrentLocation()

        if (location == null) {
            Log.d("ZIP_DEBUG", "Skipping alert check: no location available.")
            return Result.success()
        }

        Log.d(
            "ZIP_DEBUG",
            "Alert check: location ${location.latitude}, ${location.longitude}"
        )

        val zipCode = geocodeToZip(location.latitude, location.longitude)

        if (zipCode == null || zipCode == preferences.getLastAlertedZip()) {
            Log.d(
                "ZIP_DEBUG",
                "Alert check: no change (zip=$zipCode, last=${preferences.getLastAlertedZip()})"
            )
            return Result.success()
        }

        // The user is somewhere new. Update their saved location
        // before posting, so tapping the notification shows the
        // representatives and bills for the new area.
        preferences.saveZipCode(zipCode)
        preferences.saveRegionName(preferences.regionNameFor(zipCode))
        preferences.saveLastAlertedZip(zipCode)

        postNotification(applicationContext, zipCode)

        return Result.success()
    }

    private fun getCurrentLocation(): Location? {
        // Checking the background permission directly is what makes
        // the check work while the app is closed. On Android 8 to 9
        // there is no separate background permission; foreground is
        // enough there.
        val hasBackgroundPermission =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                    ContextCompat.checkSelfPermission(
                        applicationContext,
                        Manifest.permission.ACCESS_BACKGROUND_LOCATION
                    ) == PackageManager.PERMISSION_GRANTED

        if (!hasBackgroundPermission) {
            Log.d("ZIP_DEBUG", "Skipping alert check: background location permission missing.")
            return null
        }

        return try {
            val fusedLocationClient =
                LocationServices.getFusedLocationProviderClient(applicationContext)

            val token = CancellationTokenSource().token

            // Balanced power first: it serves fixes from network and
            // wifi location without turning on GPS.
            val currentLocation =
                Tasks.await(
                    fusedLocationClient.getCurrentLocation(
                        Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                        token
                    )
                )
                    ?: Tasks.await(
                        fusedLocationClient.getCurrentLocation(
                            Priority.PRIORITY_HIGH_ACCURACY,
                            CancellationTokenSource().token
                        )
                    )

            if (currentLocation != null) {
                currentLocation
            } else {
                // Fall back to the most recent known location when
                // no fresh fix is available right now.
                Tasks.await(fusedLocationClient.lastLocation)
            }
        } catch (e: Exception) {
            Log.d("ZIP_DEBUG", "Skipping alert check: could not get location.", e)
            null
        }
    }

    private fun geocodeToZip(latitude: Double, longitude: Double): String? {
        return try {
            val geocoder = Geocoder(applicationContext, Locale.getDefault())

            val addresses = geocoder.getFromLocation(latitude, longitude, 1)

            val zipCode = addresses?.firstOrNull()?.postalCode

            if (zipCode != null && zipCode.matches(Regex("^\\d{5}$"))) {
                zipCode
            } else {
                null
            }
        } catch (e: Exception) {
            Log.d("ZIP_DEBUG", "Skipping alert check: geocoding failed.", e)
            null
        }
    }
}
