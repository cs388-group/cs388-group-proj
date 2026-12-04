
package com.example.legisly.ui

import android.Manifest
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.location.Geocoder
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.legisly.R
import com.example.legisly.data.UserPreferences
import com.example.legisly.databinding.FragmentLocationBinding
import com.example.legisly.work.LocationAlertsWorker
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.TimeUnit

class LocationFragment : Fragment() {

    private var _binding: FragmentLocationBinding? = null
    private val binding get() = _binding!!

    private lateinit var userPreferences: UserPreferences

    private var isEditMode = false

    private val locationPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { permissions ->

            val granted =
                permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
                        permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true

            if (granted) {
                getCurrentLocation()
            } else {
                showToast("Location permission denied. Enter your ZIP code manually.")
            }
        }

    // The three launchers below run the permission sequence for
    // move alerts: notifications, then foreground location, then
    // background location. Each continues to the next step on grant
    // and turns the switch back off on denial.
    private val notificationPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) {
                requestAlertsLocationPermission()
            } else {
                revertAlertsSwitch("Notifications are needed for move alerts.")
            }
        }

    private val alertsLocationLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { permissions ->

            val granted =
                permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
                        permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true

            if (granted) {
                showBackgroundLocationExplainer()
            } else {
                revertAlertsSwitch("Location permission is needed for move alerts.")
            }
        }

    private val backgroundLocationLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) {
                finishEnableAlerts()
            } else {
                revertAlertsSwitch(
                    "Turn on \"Allow all the time\" in Settings > Apps > Legisly > Permissions."
                )
            }
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentLocationBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        userPreferences = UserPreferences(requireContext())

        isEditMode = arguments?.getBoolean("isEditMode") ?: false
        setupUI()
        setupListeners()
    }

    private fun setupUI() {
        binding.zipCodeInput.setText(userPreferences.getZipCode())

        binding.alertsSwitch.isChecked = userPreferences.isAlertsEnabled()

        binding.autoUpdateSwitch.isChecked = userPreferences.isAutoUpdateEnabled()

        if (isEditMode) {
            binding.stepLabel.text = "LOCATION SETTINGS"
            binding.locationTitle.text = "Change your location."
            binding.locationSubtitle.text =
                "Update your ZIP code to see legislation affecting your community."
            binding.continueButton.text = "Save Location"
        } else {
            binding.stepLabel.text = "SETUP 1 OF 2"
            binding.locationTitle.text = "Start with where you live."
            binding.locationSubtitle.text =
                "Find the state and local decisions that affect your community."
            binding.continueButton.text = "Continue"
        }
    }

    private fun setupListeners() {
        binding.backButton.setOnClickListener {
            findNavController().navigateUp()
        }

        binding.currentLocationButton.setOnClickListener {
            requestLocationPermission()
        }

        binding.continueButton.setOnClickListener {
            saveLocation()
        }

        binding.alertsSwitch.setOnCheckedChangeListener { _, checked ->
            if (checked) {
                enableAlerts()
            } else {
                disableAlerts()
            }
        }

        binding.autoUpdateSwitch.setOnCheckedChangeListener { _, checked ->
            userPreferences.saveAutoUpdateEnabled(checked)
        }
    }

    // Turning move alerts on needs up to three permissions. They are
    // requested in order, and each step only runs once the previous
    // one was granted.
    private fun enableAlerts() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }

        requestAlertsLocationPermission()
    }

    private fun requestAlertsLocationPermission() {
        val locationGranted =
            ContextCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(
                        requireContext(),
                        Manifest.permission.ACCESS_FINE_LOCATION
                    ) == PackageManager.PERMISSION_GRANTED

        if (locationGranted) {
            showBackgroundLocationExplainer()
        } else {
            alertsLocationLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION
                )
            )
        }
    }

    // Android 10 and up treat background location as its own
    // permission tier. The system dialog or settings page that this
    // request opens is where the user picks "Allow all the time".
    private fun showBackgroundLocationExplainer() {
        AlertDialog.Builder(requireContext())
            .setTitle("Location alerts")
            .setMessage(
                "Legisly checks your location once in a while, even when the app " +
                        "is closed, so it can notice when you move. Android will ask " +
                        "you to choose. Pick \"Allow all the time\"."
            )
            .setPositiveButton("Continue") { _, _ ->
                backgroundLocationLauncher.launch(
                    Manifest.permission.ACCESS_BACKGROUND_LOCATION
                )
            }
            .setNegativeButton("Cancel") { _, _ ->
                revertAlertsSwitch("Move alerts were not enabled.")
            }
            .show()
    }

    private fun finishEnableAlerts() {
        userPreferences.saveAlertsEnabled(true)

        // Don't alert about the ZIP the user already chose.
        userPreferences.saveLastAlertedZip(userPreferences.getZipCode())

        val workManager = WorkManager.getInstance(requireContext())

        workManager.enqueueUniquePeriodicWork(
            LocationAlertsWorker.PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<LocationAlertsWorker>(15, TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()
        )

        // Run one check right away so the next move is noticed
        // without waiting for the periodic cycle. REPLACE so a
        // fresh re-enable always schedules a new check, even when
        // the previous one was cancelled.
        workManager.enqueueUniqueWork(
            LocationAlertsWorker.ONE_TIME_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<LocationAlertsWorker>().build()
        )

        showToast("Move alerts are on.")
    }

    // Also runs when the switch is turned back off programmatically
    // after a denial; the guard keeps that from doing anything.
    private fun disableAlerts() {
        if (!userPreferences.isAlertsEnabled()) {
            return
        }

        userPreferences.saveAlertsEnabled(false)

        val workManager = WorkManager.getInstance(requireContext())
        workManager.cancelUniqueWork(LocationAlertsWorker.PERIODIC_WORK_NAME)
        workManager.cancelUniqueWork(LocationAlertsWorker.ONE_TIME_WORK_NAME)

        showToast("Move alerts are off.")
    }

    private fun revertAlertsSwitch(message: String) {
        if (_binding != null) {
            binding.alertsSwitch.isChecked = false
        }

        showToast(message)
    }

    private fun requestLocationPermission() {
        val coarseGranted = ContextCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val fineGranted = ContextCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (coarseGranted || fineGranted) {
            getCurrentLocation()
        } else {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION
                )
            )
        }
    }

    private fun getCurrentLocation() {
        showToast("Getting your location...")

        val fusedLocationClient =
            LocationServices.getFusedLocationProviderClient(requireActivity())

        val cancellationTokenSource = CancellationTokenSource()

        try {
            fusedLocationClient.getCurrentLocation(
                Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                cancellationTokenSource.token
            ).addOnSuccessListener { location ->

                if (location == null) {
                    showToast("Unable to get location. Try again or enter ZIP manually.")
                    return@addOnSuccessListener
                }

                convertLocationToZip(
                    location.latitude,
                    location.longitude
                )

            }.addOnFailureListener {
                showToast("Location failed. Enter your ZIP code manually.")
            }

        } catch (e: SecurityException) {
            showToast("Location permission is required.")
        }
    }

    private fun convertLocationToZip(
        latitude: Double,
        longitude: Double
    ) {
        viewLifecycleOwner.lifecycleScope.launch {

            val zipCode = withContext(Dispatchers.IO) {
                try {
                    val geocoder = Geocoder(
                        requireContext(),
                        Locale.getDefault()
                    )

                    val addresses = geocoder.getFromLocation(
                        latitude,
                        longitude,
                        1
                    )

                    addresses?.firstOrNull()?.postalCode

                } catch (e: Exception) {
                    null
                }
            }

            if (!zipCode.isNullOrBlank() &&
                zipCode.matches(Regex("^\\d{5}$"))
            ) {
                binding.zipCodeInput.setText(zipCode)
                binding.zipCodeInputLayout.error = null

                showToast("ZIP code found: $zipCode")
            } else {
                showToast("Couldn't find a ZIP code. Please enter it manually.")
            }
        }
    }

    private fun saveLocation() {
        val zipCode = binding.zipCodeInput.text
            ?.toString()
            ?.trim()
            .orEmpty()

        if (!zipCode.matches(Regex("^\\d{5}$"))) {
            binding.zipCodeInputLayout.error =
                "Enter a valid 5-digit ZIP code"
            return
        }

        binding.zipCodeInputLayout.error = null

        userPreferences.saveZipCode(zipCode)

        userPreferences.saveRegionName(userPreferences.regionNameFor(zipCode))

        if (isEditMode) {
            // User changed location from Home or Bills.
            // Return to the screen they came from.
            findNavController().navigateUp()

        } else {
            // First-time onboarding.
            // Continue to interests.
            findNavController().navigate(
                R.id.action_location_to_interests
            )
        }
    }

    private fun showToast(message: String) {
        Toast.makeText(
            requireContext(),
            message,
            Toast.LENGTH_SHORT
        ).show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
