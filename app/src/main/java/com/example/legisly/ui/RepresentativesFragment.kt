package com.example.legisly.ui

import android.graphics.Typeface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.legisly.BuildConfig
import com.example.legisly.R
import com.example.legisly.data.UserPreferences
import com.example.legisly.databinding.FragmentRepresentativesBinding
import com.example.legisly.repository.LocationRepository
import com.example.legisly.network.ApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RepresentativesFragment : Fragment() {

    private var _binding: FragmentRepresentativesBinding? = null
    private val binding get() = _binding!!

    private lateinit var userPreferences: UserPreferences

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentRepresentativesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        userPreferences = UserPreferences(requireContext())

        loadRepresentatives()
    }

    private fun loadRepresentatives() {
        val zipCode = userPreferences.getZipCode()
        if (zipCode.isBlank()) {
            binding.statusText.visibility = View.VISIBLE
            binding.statusText.text = "Please set your ZIP code in Location settings first."
            return
        }

        binding.representativesSubtitle.text = "Based on ZIP Code: $zipCode"
        binding.progressBar.visibility = View.VISIBLE
        binding.statusText.visibility = View.GONE

        lifecycleScope.launch {
            try {
                val repository = LocationRepository()

                // 1. Fetch Federal Representatives via WhoIsMyRepresentative API (Works for ALL states/ZIPs)
                val congressResponse = withContext(Dispatchers.IO) {
                    ApiClient.congressApi.getRepresentatives(zipCode)
                }

                val results = congressResponse.getAsJsonArray("results")
                val federalReps = mutableListOf<JsonObjectRep>()

                if (results != null) {
                    for (elem in results) {
                        if (elem.isJsonObject) {
                            val obj = elem.asJsonObject
                            federalReps.add(
                                JsonObjectRep(
                                    name = obj.get("name")?.asString ?: "Unknown",
                                    state = obj.get("state")?.asString ?: "",
                                    district = obj.get("district")?.asString ?: "",
                                    party = obj.get("party")?.asString ?: "",
                                    office = obj.get("office")?.asString ?: "",
                                    link = obj.get("link")?.asString ?: "",
                                    phone = obj.get("phone")?.asString ?: ""
                                )
                            )
                        }
                    }
                }

                // Also fetch zip location to check state abbreviation
                val zipLocation = withContext(Dispatchers.IO) {
                    repository.getZipLocation(zipCode)
                }

                withContext(Dispatchers.Main) {
                    binding.progressBar.visibility = View.GONE

                    // Separate Senators vs House Representatives
                    // Senators usually have district "senator" or similar, but let's be flexible:
                    // If district contains "senator" or name/role indicates senator, or show all federal reps in Senate and House sections.
                    val senators = federalReps.filter { 
                        it.district.equals("senator", true) || 
                        it.district.equals("senate", true) ||
                        it.name.contains("Senator", true)
                    }
                    
                    val houseReps = federalReps.filter { !senators.contains(it) }

                    // Populate Senate Container
                    binding.senateContainer.removeAllViews()
                    if (senators.isNotEmpty()) {
                        for (senator in senators) {
                            val itemView = layoutInflater.inflate(R.layout.item_representative_detail, binding.senateContainer, false)
                            itemView.findViewById<TextView>(R.id.repName).text = "${senator.name} (${senator.party})"
                            itemView.findViewById<TextView>(R.id.repDetails).text = "U.S. Senator — State: ${senator.state}\nOffice: ${senator.office}\nPhone: ${senator.phone}"
                            val linkView = itemView.findViewById<TextView>(R.id.repLink)
                            if (senator.link.isNotBlank()) {
                                linkView.visibility = View.VISIBLE
                                linkView.text = "Website: ${senator.link}"
                            }
                            binding.senateContainer.addView(itemView)
                        }
                    } else if (federalReps.isNotEmpty()) {
                        // Fallback: if district filtering was strict, list all federal reps or first 2 as senators if none matched specifically
                        val fallbackSenators = federalReps.take(2)
                        for (senator in fallbackSenators) {
                            val itemView = layoutInflater.inflate(R.layout.item_representative_detail, binding.senateContainer, false)
                            itemView.findViewById<TextView>(R.id.repName).text = "${senator.name} (${senator.party})"
                            itemView.findViewById<TextView>(R.id.repDetails).text = "U.S. Senator / Official — State: ${senator.state}\nOffice: ${senator.office}\nPhone: ${senator.phone}"
                            val linkView = itemView.findViewById<TextView>(R.id.repLink)
                            if (senator.link.isNotBlank()) {
                                linkView.visibility = View.VISIBLE
                                linkView.text = "Website: ${senator.link}"
                            }
                            binding.senateContainer.addView(itemView)
                        }
                    } else {
                        val tv = TextView(requireContext()).apply {
                            text = "No U.S. Senators found for this ZIP code."
                            setTextColor(resources.getColor(R.color.body_text, null))
                            textSize = 14f
                        }
                        binding.senateContainer.addView(tv)
                    }

                    // Populate House Container
                    binding.houseContainer.removeAllViews()
                    val remainingReps = if (senators.isNotEmpty()) houseReps else federalReps.drop(2)
                    if (remainingReps.isNotEmpty()) {
                        for (rep in remainingReps) {
                            val itemView = layoutInflater.inflate(R.layout.item_representative_detail, binding.houseContainer, false)
                            itemView.findViewById<TextView>(R.id.repName).text = "${rep.name} (${rep.party})"
                            itemView.findViewById<TextView>(R.id.repDetails).text = "U.S. House Representative — District: ${rep.district}\nOffice: ${rep.office}\nPhone: ${rep.phone}"
                            val linkView = itemView.findViewById<TextView>(R.id.repLink)
                            if (rep.link.isNotBlank()) {
                                linkView.visibility = View.VISIBLE
                                linkView.text = "Website: ${rep.link}"
                            }
                            binding.houseContainer.addView(itemView)
                        }
                    } else {
                        val tv = TextView(requireContext()).apply {
                            text = "No U.S. House Representative found for this ZIP code."
                            setTextColor(resources.getColor(R.color.body_text, null))
                            textSize = 14f
                        }
                        binding.houseContainer.addView(tv)
                    }
                }

                // 2. If NY, also fetch NY State Legislative District & Legislators
                if (zipLocation.stateAbbreviation == "NY") {
                    val district = withContext(Dispatchers.IO) {
                        repository.getLocationDistrictsForZip(zipCode)
                    }
                    val nyReps = withContext(Dispatchers.IO) {
                        repository.getRepresentatives(district, BuildConfig.NY_API_KEY)
                    }

                    withContext(Dispatchers.Main) {
                        binding.nyDistrictLayout.visibility = View.VISIBLE
                        binding.nyDistrictContainer.removeAllViews()

                        val infoTv = TextView(requireContext()).apply {
                            text = "NY Senate District: ${district.senateDistrict ?: "N/A"}\n" +
                                    "NY Assembly District: ${district.assemblyDistrict ?: "N/A"}\n" +
                                    "Location: ${district.matchedAddress}\n"
                            setTextColor(resources.getColor(R.color.navy, null))
                            textSize = 14f
                            setTypeface(null, Typeface.BOLD)
                        }
                        binding.nyDistrictContainer.addView(infoTv)

                        for (rep in nyReps) {
                            val itemView = layoutInflater.inflate(R.layout.item_representative_detail, binding.nyDistrictContainer, false)
                            itemView.findViewById<TextView>(R.id.repName).text = rep.fullName
                            itemView.findViewById<TextView>(R.id.repDetails).text = "NY State ${rep.chamber} — District: ${rep.districtCode}"
                            val emailView = itemView.findViewById<TextView>(R.id.repLink)
                            if (!rep.email.isNullOrBlank()) {
                                emailView.visibility = View.VISIBLE
                                emailView.text = "Email: ${rep.email}"
                            }
                            binding.nyDistrictContainer.addView(itemView)
                        }
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        binding.nyDistrictLayout.visibility = View.GONE
                    }
                }

            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    binding.progressBar.visibility = View.GONE
                    binding.statusText.visibility = View.VISIBLE
                    binding.statusText.text = "Unable to load representatives: ${e.localizedMessage}"
                }
            }
        }
    }

    data class JsonObjectRep(
        val name: String,
        val state: String,
        val district: String,
        val party: String,
        val office: String,
        val link: String,
        val phone: String
    )

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
