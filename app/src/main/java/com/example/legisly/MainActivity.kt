package com.example.legisly

import com.example.legisly.BuildConfig
import android.os.Bundle
import android.util.Log
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import com.example.legisly.databinding.ActivityMainBinding
import com.example.legisly.data.UserPreferences
import com.example.legisly.network.ApiClient
import com.example.legisly.notify.NotificationHelper
import com.example.legisly.worker.LocationCheckWorker
import kotlinx.coroutines.launch
import androidx.navigation.NavOptions
import androidx.navigation.ui.setupWithNavController

/**
 * The oone Activity that hosts all Legisly onboarding Fragments.
 * heree Navigation between screens is defined in res/navigation/nav_graph.xml.
 */


class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var navController: NavController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.d("LEGISLY_TEST", "MAIN ACTIVITY STARTED!")
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        lifecycleScope.launch {
            try {

                // Check that the API key exists
                if (BuildConfig.LEGISCAN_API_KEY.isBlank()) {
                    Log.e("LEGISLY_TEST", "API KEY IS EMPTY!")
                    return@launch
                }

                Log.d("LEGISLY_TEST", "Connecting to LegiScan...")

                // Request Connecticut legislative sessions
                val response = ApiClient.legiscanApi.getSessionList(
                    apiKey = BuildConfig.LEGISCAN_API_KEY,
                    state = "CT"
                )

                // Print the response in Logcat
                Log.d("LEGISLY_TEST", "API RESPONSE: $response")

                // Check API status
                val status = response.get("status")?.asString

                if (status == "OK") {
                    Log.d("LEGISLY_TEST", "SUCCESS! LegiScan connected.")
                } else {
                    Log.e("LEGISLY_TEST", "API ERROR: $status")
                }

            } catch (e: Exception) {
                Log.e("LEGISLY_TEST", "CONNECTION FAILED", e)
            }
        }


        val navHost = supportFragmentManager
            .findFragmentById(R.id.navHostFragment) as NavHostFragment
        navController = navHost.navController

        binding.bottomNavigation.setupWithNavController(navController)

        NotificationHelper.ensureChannel(this)

        skipOnboardingIfPreferencesExist()
        LocationCheckWorker.schedule(this)
        LocationCheckWorker.runNow(this)
    }

    /**
     * Returning users who completed onboarding land directly on Home
     * instead of being asked for their location and interests again.
     */
    private fun skipOnboardingIfPreferencesExist() {
        if (navController.currentDestination?.id != R.id.welcomeFragment) {
            return
        }

        val preferences = UserPreferences(this)
        val hasZipCode = preferences.getZipCode().isNotBlank()
        val hasInterests = preferences.getInterests().isNotEmpty()

        if (!hasZipCode || !hasInterests) {
            return
        }

        val navOptions = NavOptions.Builder()
            .setPopUpTo(R.id.welcomeFragment, true)
            .build()

        navController.navigate(R.id.homeFragment, null, navOptions)
    }

    override fun onSupportNavigateUp(): Boolean {
        return navController.navigateUp() || super.onSupportNavigateUp()
    }
}
