
package com.example.legisly.ui

import android.Manifest
import android.content.pm.PackageManager
import android.location.Geocoder
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.example.legisly.R
import com.example.legisly.data.UserPreferences
import com.example.legisly.databinding.FragmentHomeBinding
import com.example.legisly.work.LocationAlertsWorker
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private lateinit var userPreferences: UserPreferences

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        userPreferences = UserPreferences(requireContext())

        loadUserInformation()
        setupListeners()
    }

    // Refreshing here instead of onViewCreated covers every way
    // Home can come back to the foreground: first open, switching
    // tabs inside the app, and returning after switching to another
    // app. It is silent and only acts when the ZIP actually changed.
    override fun onResume() {
        super.onResume()

        refreshLocationFromGps()
    }

    private fun loadUserInformation() {
        val zipCode = userPreferences.getZipCode()

        binding.homeLocationText.text =
            if (zipCode.isNotBlank()) {
                "ZIP Code: $zipCode"
            } else {
                "Set your location"
            }

        val interests = userPreferences.getInterests().toList()
        binding.homeInterestsText.text = if (interests.isNotEmpty()) {
            if (interests.size <= 3) {
                interests.joinToString(", ")
            } else {
                val firstThree = interests.take(3).joinToString(", ")
                val remaining = interests.size - 3
                "$firstThree, and $remaining more"
            }
        } else {
            "No interests selected"
        }
    }

    // When Home opens, quietly check where the phone is right now.
    // If the phone is in a different ZIP than the saved one, update
    // the saved ZIP. Home never asks for permission here; onboarding
    // already handled that, so a missing permission just means we
    // keep the saved ZIP. If the user turned auto-update off, their
    // typed ZIP is theirs and we leave it alone.
    private fun refreshLocationFromGps() {
        if (!userPreferences.isAutoUpdateEnabled()) {
            return
        }

        val fineGranted = ContextCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!fineGranted) {
            return
        }

        try {
            val fusedLocationClient =
                LocationServices.getFusedLocationProviderClient(requireActivity())

            fusedLocationClient.getCurrentLocation(
                Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                CancellationTokenSource().token
            ).addOnSuccessListener { location ->

                if (location == null) {
                    return@addOnSuccessListener
                }

                convertCurrentLocationToZip(
                    location.latitude,
                    location.longitude
                )
            }
        } catch (e: SecurityException) {
            // Permission was revoked between the check and the call.
        }
    }

    private fun convertCurrentLocationToZip(
        latitude: Double,
        longitude: Double
    ) {
        viewLifecycleOwner.lifecycleScope.launch {

            val zipCode = withContext(Dispatchers.IO) {
                try {
                    val geocoder = Geocoder(requireContext(), Locale.getDefault())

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

            val savedZip = userPreferences.getZipCode()

            // Only act when the phone is genuinely somewhere new,
            // and only trust a full 5-digit ZIP.
            if (zipCode == null ||
                !zipCode.matches(Regex("^\\d{5}$")) ||
                zipCode == savedZip
            ) {
                return@launch
            }

            userPreferences.saveZipCode(zipCode)

            userPreferences.saveRegionName(userPreferences.regionNameFor(zipCode))

            // Keep the background move-alert worker in sync so it
            // does not notify about a move the user just saw here.
            userPreferences.saveLastAlertedZip(zipCode)

            // Post the same "New area detected" notification the
            // background worker posts, but only when move alerts
            // are switched on.
            if (userPreferences.isAlertsEnabled()) {
                LocationAlertsWorker.postNotification(requireContext(), zipCode)
            }

            // The user may have left Home while we were geocoding.
            if (_binding == null) {
                return@launch
            }

            loadUserInformation()

            Toast.makeText(
                requireContext(),
                "Location updated to ZIP $zipCode",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun setupListeners() {
        binding.viewAllBillsButton.setOnClickListener {
            findNavController().navigate(R.id.action_home_to_bills)
        }

        binding.recentBillCard.setOnClickListener {
            findNavController().navigate(R.id.action_home_to_bills)
        }





        binding.representativesButtonCard.setOnClickListener {
            findNavController().navigate(R.id.representativesFragment)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
