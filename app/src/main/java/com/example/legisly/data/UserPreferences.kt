
package com.example.legisly.data

import android.content.Context

class UserPreferences(context: Context) {

    private val preferences = context.getSharedPreferences(
        "legisly_preferences",
        Context.MODE_PRIVATE
    )

    fun saveInterests(interests: List<String>) {
        preferences.edit()
            .putStringSet("selected_interests", interests.toSet())
            .apply()
    }

    fun getInterests(): Set<String> {
        return preferences.getStringSet(
            "selected_interests",
            emptySet()
        )?.toSet() ?: emptySet()
    }

    fun saveZipCode(zipCode: String) {
        preferences.edit()
            .putString("zip_code", zipCode)
            .apply()
    }

    fun getZipCode(): String {
        return preferences.getString("zip_code", "") ?: ""
    }

    fun saveRegionName(regionName: String) {
        preferences.edit()
            .putString("region_name", regionName)
            .apply()
    }

    fun getRegionName(): String {
        return preferences.getString("region_name", "") ?: ""
    }

    // The friendly place name shown on Home and the completion
    // screen. 08901 is special-cased until we geocode place names.
    fun regionNameFor(zipCode: String): String {
        return if (zipCode == "08901") {
            "New Brunswick, New Jersey"
        } else {
            "ZIP code $zipCode"
        }
    }

    // Whether the user opted in to "moved to a new ZIP" alerts.
    fun saveAlertsEnabled(enabled: Boolean) {
        preferences.edit()
            .putBoolean("location_alerts_enabled", enabled)
            .apply()
    }

    fun isAlertsEnabled(): Boolean {
        return preferences.getBoolean("location_alerts_enabled", false)
    }

    // Whether the saved ZIP should follow the phone's GPS location.
    // When off, a ZIP the user typed stays exactly as saved.
    fun saveAutoUpdateEnabled(enabled: Boolean) {
        preferences.edit()
            .putBoolean("auto_update_enabled", enabled)
            .apply()
    }

    fun isAutoUpdateEnabled(): Boolean {
        return preferences.getBoolean("auto_update_enabled", true)
    }

    // The ZIP we last alerted about. A location fix matching this
    // ZIP is not a change, so we stay quiet.
    fun saveLastAlertedZip(zipCode: String) {
        preferences.edit()
            .putString("last_alerted_zip", zipCode)
            .apply()
    }

    fun getLastAlertedZip(): String {
        return preferences.getString("last_alerted_zip", "") ?: ""
    }

    // A user who has picked a ZIP and at least one interest
    // has already finished onboarding.
    fun isOnboardingComplete(): Boolean {
        return getZipCode().isNotBlank() && getInterests().isNotEmpty()
    }
}
