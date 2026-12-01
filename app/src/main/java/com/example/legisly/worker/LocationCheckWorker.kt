package com.example.legisly.worker

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.legisly.BuildConfig
import com.example.legisly.data.UserPreferences
import com.example.legisly.models.Bill
import com.example.legisly.network.ApiClient
import com.example.legisly.network.census.CensusGeocoder
import com.example.legisly.notify.NotificationHelper
import com.example.legisly.util.TopicFilter
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.gson.JsonSyntaxException
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Background check that resolves the user's current location into
 * legislative districts with the keyless US Census Geocoder, detects
 * when the district tuple changed since the last run, and when it
 * did, fetches the new district's legislators and their sponsored
 * bills from LegiScan and posts a local notification.
 *
 * All failures are logged and swallowed: a failed check must never
 * crash the app and simply waits for the next scheduled run.
 */
class LocationCheckWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val preferences = UserPreferences(applicationContext)

        return try {
            val coordinates = getCoordinates(preferences)
            if (coordinates == null) {
                Log.d(TAG, "No location fix or ZIP available; skipping check")
                return Result.success()
            }
            val (latitude, longitude) = coordinates

            val resolved = CensusGeocoder.resolveLegiscanDistricts(
                latitude,
                longitude
            )
            val state = resolved.first
            val districts = resolved.second

            if (state.isBlank() || districts.isEmpty()) {
                Log.d(TAG, "Census Geocoder returned no districts; skipping")
                return Result.success()
            }

            val newTuple = districtCacheKey(state, districts, latitude, longitude)
            val previousTuple = preferences.getLastDistrictTuple()

            if (previousTuple == newTuple) {
                Log.d(TAG, "District unchanged ($newTuple); no notification")
                return Result.success()
            }

            Log.d(TAG, "District changed: $previousTuple -> $newTuple")

            notifyForNewDistrict(preferences, state, districts)
            preferences.saveLastDistrictTuple(newTuple)

            Result.success()
        } catch (e: JsonSyntaxException) {
            Log.e(TAG, "API response format error", e)
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "District check failed", e)
            Result.success()
        }
    }

    /**
     * Prefers a live GPS fix, then geocodes the saved ZIP code to
     * coordinates when GPS is unavailable.
     */
    @SuppressLint("MissingPermission")
    private suspend fun getCoordinates(
        preferences: UserPreferences
    ): Pair<Double, Double>? {
        val fineGranted = ContextCompat.checkSelfPermission(
            applicationContext,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (fineGranted) {
            try {
                val fusedClient = LocationServices
                    .getFusedLocationProviderClient(applicationContext)

                val location = fusedClient.awaitCurrentLocation()
                if (location != null) {
                    return Pair(location.latitude, location.longitude)
                }
            } catch (e: Exception) {
                Log.d(TAG, "Live location fix failed", e)
            }
        }

        val zipCode = preferences.getZipCode()
        if (zipCode.isNotBlank()) {
            return geocodeZipToCoordinates(zipCode)
        }

        return null
    }

    private fun geocodeZipToCoordinates(
        zipCode: String
    ): Pair<Double, Double>? {
        return try {
            val geocoder = Geocoder(applicationContext)
            if (!Geocoder.isPresent()) {
                return null
            }

            val addresses = geocoder.getFromLocationName("$zipCode, USA", 1)
            val address = addresses?.firstOrNull {
                it.latitude != null && it.longitude != null
            }

            if (address != null) {
                Pair(address.latitude, address.longitude)
            } else {
                null
            }
        } catch (e: Exception) {
            Log.d(TAG, "Geocoding ZIP $zipCode failed", e)
            null
        }
    }

    private suspend fun notifyForNewDistrict(
        preferences: UserPreferences,
        state: String,
        districts: List<String>
    ) {
        val apiKey = BuildConfig.LEGISCAN_API_KEY
        if (apiKey.isBlank()) {
            Log.e(TAG, "LegiScan API key is missing")
            return
        }

        // Step 1: latest regular session for the new state.
        val sessionResponse = ApiClient.legiscanApi.getSessionList(
            apiKey = apiKey,
            state = state
        )

        if (sessionResponse.get("status")?.asString != "OK") {
            Log.e(TAG, "LegiScan session list failed for $state")
            return
        }

        val sessions = sessionResponse.getAsJsonArray("sessions")
        val latestSession = sessions
            .mapNotNull { if (it.isJsonObject) it.asJsonObject else null }
            .filter { (it.get("special")?.asInt ?: 0) == 0 }
            .maxWithOrNull(
                compareBy(
                    { it.get("year_end")?.asInt ?: 0 },
                    { it.get("year_start")?.asInt ?: 0 }
                )
            )
            ?: return

        val sessionId = latestSession.get("session_id")?.asInt ?: 0
        if (sessionId == 0) {
            return
        }

        // Step 2: the people of the session, matched to our districts.
        val peopleResponse = ApiClient.legiscanApi.getSessionPeople(
            apiKey = apiKey,
            sessionId = sessionId
        )

        if (peopleResponse.get("status")?.asString != "OK") {
            Log.e(TAG, "LegiScan people lookup failed for session $sessionId")
            return
        }

        val peopleArray = peopleResponse
            .getAsJsonObject("sessionpeople")
            ?.getAsJsonArray("people")
            ?: return

        val districtSet = districts.toSet()
        val matchedPeople = peopleArray
            .mapNotNull { if (it.isJsonObject) it.asJsonObject else null }
            .filter { districtSet.contains(it.get("district")?.asString ?: "") }
            .take(MAX_PEOPLE_TO_QUERY)

        if (matchedPeople.isEmpty()) {
            Log.d(TAG, "No legislators matched districts $districts")
            return
        }

        val representativeNames = matchedPeople.mapNotNull { person ->
            val name = person.get("name")
            if (name == null || name.isJsonNull) null else name.asString
        }

        val districtLabel = labelForDistricts(districts, matchedPeople)

        // Step 3: bills sponsored by the matched legislators in the
        // current session only (the sponsored list is career-wide).
        val sponsoredBillIds = mutableSetOf<Int>()
        for (person in matchedPeople) {
            val peopleId = person.get("people_id")?.asInt ?: continue
            try {
                val sponsored = ApiClient.legiscanApi.getSponsoredList(
                    apiKey = apiKey,
                    peopleId = peopleId
                )
                if (sponsored.get("status")?.asString != "OK") {
                    continue
                }
                val bills = sponsored
                    .getAsJsonObject("sponsoredbills")
                    ?.getAsJsonArray("bills")
                    ?: continue
                bills
                    .mapNotNull { if (it.isJsonObject) it.asJsonObject else null }
                    .filter { it.get("session_id")?.asInt == sessionId }
                    .forEach { sponsoredBillIds.add(it.get("bill_id")?.asInt ?: 0) }
            } catch (e: Exception) {
                Log.d(TAG, "Sponsored list failed for people $peopleId", e)
            }
        }
        sponsoredBillIds.remove(0)

        if (sponsoredBillIds.isEmpty()) {
            NotificationHelper.postDistrictChangeNotification(
                applicationContext,
                districtLabel,
                representativeNames,
                emptyList()
            )
            return
        }

        // Step 4: join sponsored bill ids against the session master
        // list to recover titles, then apply the interest filter.
        val masterResponse = ApiClient.legiscanApi.getMasterList(
            apiKey = apiKey,
            sessionId = sessionId
        )
        if (masterResponse.get("status")?.asString != "OK") {
            NotificationHelper.postDistrictChangeNotification(
                applicationContext,
                districtLabel,
                representativeNames,
                emptyList()
            )
            return
        }

        val masterList = masterResponse.getAsJsonObject("masterlist")
            ?: return

        val districtBills = mutableListOf<Bill>()
        for ((_, element) in masterList.entrySet()) {
            if (!element.isJsonObject) {
                continue
            }
            val item = element.asJsonObject
            val billId = item.get("bill_id")?.takeIf { !it.isJsonNull }
                ?.asInt ?: continue

            if (!sponsoredBillIds.contains(billId)) {
                continue
            }

            fun text(field: String): String {
                val value = item.get(field)
                return if (value == null || value.isJsonNull) "" else value.asString
            }

            districtBills.add(
                Bill(
                    billId = billId,
                    number = text("number").ifBlank { "Unknown bill" },
                    title = text("title").ifBlank { "Title unavailable" },
                    description = text("description"),
                    lastAction = text("last_action"),
                    lastActionDate = text("last_action_date")
                )
            )
        }

        val selectedInterests = preferences.getInterests()
        val matchingBills = TopicFilter.filterByInterests(
            districtBills,
            selectedInterests
        )

        NotificationHelper.postDistrictChangeNotification(
            applicationContext,
            districtLabel,
            representativeNames,
            matchingBills
        )
    }

    companion object {
        private const val TAG = "DISTRICT_CHECK"
        private const val PERIODIC_WORK_NAME = "district_check"
        private const val ONE_TIME_WORK_NAME = "district_check_now"
        private const val MAX_PEOPLE_TO_QUERY = 6

        /**
         * Builds the human label for the notification from the
         * matched people's LegiScan district strings, preferring the
         * senate chamber ("SD-015" -> "Senate District 15").
         */
        private fun labelForDistricts(
            districts: List<String>,
            matchedPeople: List<com.google.gson.JsonObject>
        ): String {
            val matchedDistrict = matchedPeople
                .firstOrNull()
                ?.get("district")?.asString
                ?: districts.firstOrNull()
                ?: return "your new district"

            val prefix = matchedDistrict.substringBefore("-", "")
            val number = matchedDistrict.substringAfter("-", "")
                .trimStart('0').ifBlank { "0" }

            val chamber = when (prefix) {
                "SD" -> "Senate District"
                "HD" -> "Assembly District"
                else -> "District"
            }
            return "$chamber $number"
        }

        /**
         * Identifies the last resolved location for change detection.
         * The tuple mixes the LegiScan state and district strings with
         * rounded coordinates so a real move triggers the refresh
         * while GPS jitter does not.
         */
        private fun districtCacheKey(
            state: String,
            districts: List<String>,
            latitude: Double,
            longitude: Double
        ): String {
            val roundedLat = (latitude * 100).toInt()
            val roundedLon = (longitude * 100).toInt()
            return "$state|${districts.joinToString(",")}|$roundedLat|$roundedLon"
        }

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val periodic = PeriodicWorkRequestBuilder<LocationCheckWorker>(
                15, TimeUnit.MINUTES
            )
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                periodic
            )
        }

        fun runNow(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val oneTime = OneTimeWorkRequestBuilder<LocationCheckWorker>()
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                ONE_TIME_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                oneTime
            )
        }
    }
}

/**
 * Wraps the Play Services Task API in a suspending call so worker
 * code can await a one-shot location fix.
 */
@SuppressLint("MissingPermission")
private suspend fun FusedLocationProviderClient.awaitCurrentLocation(): Location? {
    return suspendCancellableCoroutine { continuation ->
        try {
            getCurrentLocation(
                Priority.PRIORITY_HIGH_ACCURACY,
                CancellationTokenSource().token
            )
                .addOnSuccessListener { location -> continuation.resume(location) }
                .addOnFailureListener { continuation.resume(null) }
        } catch (e: Exception) {
            continuation.resume(null)
        }
    }
}
