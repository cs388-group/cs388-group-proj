package com.example.legisly.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.example.legisly.R
import com.example.legisly.data.UserPreferences
import com.example.legisly.databinding.FragmentWelcomeBinding

class WelcomeFragment : Fragment() {

    private var _binding: FragmentWelcomeBinding? = null
    private val binding get() = _binding!!

    private lateinit var userPreferences: UserPreferences

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentWelcomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        userPreferences = UserPreferences(requireContext())

        // Returning users skip the welcome flow entirely. They go
        // straight to the home screen; back from there exits the app.
        if (userPreferences.isOnboardingComplete()) {
            findNavController().navigate(R.id.action_welcome_to_home)
            return
        }

        binding.getStartedButton.setOnClickListener {
            findNavController().navigate(R.id.action_welcome_to_location)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
