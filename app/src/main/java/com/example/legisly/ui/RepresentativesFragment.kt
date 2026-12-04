
package com.example.legisly.ui

import android.graphics.Typeface
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.legisly.BuildConfig
import com.example.legisly.R
import com.example.legisly.data.UserPreferences
import com.example.legisly.databinding.FragmentRepresentativesBinding
import com.example.legisly.network.ApiClient
import com.example.legisly.repository.LocationRepository
import coil.load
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
            binding.statusText.text =
                "Please set your ZIP code in Location settings first."
            return
        }

        binding.representativesSubtitle.text = "Based on ZIP Code: $zipCode"
        binding.progressBar.visibility = View.VISIBLE
        binding.statusText.visibility = View.GONE

        lifecycleScope.launch {
            try {
                val repository = LocationRepository()

                // 1. Get federal representatives using the ZIP code.
                val congressResponse = withContext(Dispatchers.IO) {
                    ApiClient.congressApi.getRepresentatives(zipCode)
                }

                val results = congressResponse.getAsJsonArray("results")
                val federalReps = mutableListOf<JsonObjectRep>()

                if (results != null) {
                    for (element in results) {
                        if (!element.isJsonObject) continue

                        val obj = element.asJsonObject

                        federalReps.add(
                            JsonObjectRep(
                                name = obj.get("name")
                                    ?.takeUnless { it.isJsonNull }
                                    ?.asString ?: "Unknown",
                                state = obj.get("state")
                                    ?.takeUnless { it.isJsonNull }
                                    ?.asString ?: "",
                                district = obj.get("district")
                                    ?.takeUnless { it.isJsonNull }
                                    ?.asString ?: "",
                                party = obj.get("party")
                                    ?.takeUnless { it.isJsonNull }
                                    ?.asString ?: "",
                                office = obj.get("office")
                                    ?.takeUnless { it.isJsonNull }
                                    ?.asString ?: "",
                                link = obj.get("link")
                                    ?.takeUnless { it.isJsonNull }
                                    ?.asString ?: "",
                                phone = obj.get("phone")
                                    ?.takeUnless { it.isJsonNull }
                                    ?.asString ?: "",
                                imageUrl = null
                            )
                        )
                    }
                }

                // 2. Get the state abbreviation for the ZIP code.
                val zipLocation = withContext(Dispatchers.IO) {
                    repository.getZipLocation(zipCode)
                }

                // 3. Fetch official portraits from Congress.gov.
                val imageByName: Map<String, String> = try {
                    if (BuildConfig.CONGRESS_API_KEY.isBlank()) {
                        Log.w("REP_PHOTOS", "Congress.gov API key is missing.")
                        emptyMap()
                    } else {
                        withContext(Dispatchers.IO) {
                            val response = ApiClient.congressGovApi.getMembersByState(
                                stateCode = zipLocation.stateAbbreviation,
                                apiKey = BuildConfig.CONGRESS_API_KEY
                            )

                            val membersArray = response.getAsJsonArray("members")
                            Log.d("REP_PHOTOS", "Congress.gov response: $response")
                            Log.d("REP_PHOTOS", "Members returned: ${membersArray?.size()}")
                            val images = mutableMapOf<String, String>()

                            if (membersArray != null) {
                                for (element in membersArray) {
                                    if (!element.isJsonObject) continue

                                    val member = element.asJsonObject
                                    Log.d("REP_PHOTOS", "Congress member: $member")

                                    val memberName = member.get("name")
                                        ?.takeUnless { it.isJsonNull }
                                        ?.asString
                                        ?: continue

                                    val imageUrl = member
                                        .getAsJsonObject("depiction")
                                        ?.get("imageUrl")
                                        ?.takeUnless { it.isJsonNull }
                                        ?.asString

                                    if (!imageUrl.isNullOrBlank()) {
                                        images[
                                            normalizeRepresentativeName(memberName)
                                        ] = imageUrl
                                    }
                                }
                            }

                            images
                        }
                    }
                } catch (e: Exception) {
                    Log.e(
                        "REP_PHOTOS",
                        "Unable to fetch Congress.gov portraits.",
                        e
                    )
                    emptyMap()
                }

                // 4. Match portraits to the representatives from the ZIP lookup.
                for (rep in federalReps) {
                    rep.imageUrl =
                        imageByName[normalizeRepresentativeName(rep.name)]
                }

                // 5. Display federal representatives.
                withContext(Dispatchers.Main) {
                    binding.progressBar.visibility = View.GONE

                    val senators = federalReps.filter {
                        it.district.equals("senator", ignoreCase = true) ||
                                it.district.equals("senate", ignoreCase = true) ||
                                it.name.contains("Senator", ignoreCase = true)
                    }

                    val houseReps = federalReps.filter {
                        !senators.contains(it)
                    }

                    // Senate section.
                    binding.senateContainer.removeAllViews()

                    if (senators.isNotEmpty()) {
                        for (senator in senators) {
                            val itemView = layoutInflater.inflate(
                                R.layout.item_representative_detail,
                                binding.senateContainer,
                                false
                            )

                            loadRepresentativeImage(itemView, senator.imageUrl)

                            itemView.findViewById<TextView>(R.id.repName).text =
                                "${senator.name} (${senator.party})"

                            itemView.findViewById<TextView>(R.id.repDetails).text =
                                "U.S. Senator — State: ${senator.state}\n" +
                                        "Office: ${senator.office}\n" +
                                        "Phone: ${senator.phone}"

                            val linkView =
                                itemView.findViewById<TextView>(R.id.repLink)

                            if (senator.link.isNotBlank()) {
                                linkView.visibility = View.VISIBLE
                                linkView.text = "Website: ${senator.link}"
                            } else {
                                linkView.visibility = View.GONE
                            }

                            binding.senateContainer.addView(itemView)
                        }
                    } else if (federalReps.isNotEmpty()) {
                        // Fallback when the ZIP lookup does not identify senators.
                        val fallbackSenators = federalReps.take(2)

                        for (senator in fallbackSenators) {
                            val itemView = layoutInflater.inflate(
                                R.layout.item_representative_detail,
                                binding.senateContainer,
                                false
                            )

                            loadRepresentativeImage(itemView, senator.imageUrl)

                            itemView.findViewById<TextView>(R.id.repName).text =
                                "${senator.name} (${senator.party})"

                            itemView.findViewById<TextView>(R.id.repDetails).text =
                                "U.S. Senator / Official — State: ${senator.state}\n" +
                                        "Office: ${senator.office}\n" +
                                        "Phone: ${senator.phone}"

                            val linkView =
                                itemView.findViewById<TextView>(R.id.repLink)

                            if (senator.link.isNotBlank()) {
                                linkView.visibility = View.VISIBLE
                                linkView.text = "Website: ${senator.link}"
                            } else {
                                linkView.visibility = View.GONE
                            }

                            binding.senateContainer.addView(itemView)
                        }
                    } else {
                        addMessage(
                            binding.senateContainer,
                            "No U.S. Senators found for this ZIP code."
                        )
                    }

                    // House section.
                    binding.houseContainer.removeAllViews()

                    val remainingReps = if (senators.isNotEmpty()) {
                        houseReps
                    } else {
                        federalReps.drop(2)
                    }

                    if (remainingReps.isNotEmpty()) {
                        for (rep in remainingReps) {
                            val itemView = layoutInflater.inflate(
                                R.layout.item_representative_detail,
                                binding.houseContainer,
                                false
                            )

                            loadRepresentativeImage(itemView, rep.imageUrl)

                            itemView.findViewById<TextView>(R.id.repName).text =
                                "${rep.name} (${rep.party})"

                            itemView.findViewById<TextView>(R.id.repDetails).text =
                                "U.S. House Representative — District: ${rep.district}\n" +
                                        "Office: ${rep.office}\n" +
                                        "Phone: ${rep.phone}"

                            val linkView =
                                itemView.findViewById<TextView>(R.id.repLink)

                            if (rep.link.isNotBlank()) {
                                linkView.visibility = View.VISIBLE
                                linkView.text = "Website: ${rep.link}"
                            } else {
                                linkView.visibility = View.GONE
                            }

                            binding.houseContainer.addView(itemView)
                        }
                    } else {
                        addMessage(
                            binding.houseContainer,
                            "No U.S. House Representative found for this ZIP code."
                        )
                    }
                }

                // 6. If the ZIP code is in NY, fetch NY state legislators.
                if (zipLocation.stateAbbreviation == "NY") {
                    val district = withContext(Dispatchers.IO) {
                        repository.getLocationDistrictsForZip(zipCode)
                    }

                    val nyReps = withContext(Dispatchers.IO) {
                        repository.getRepresentatives(
                            district,
                            BuildConfig.NY_API_KEY
                        )
                    }

                    withContext(Dispatchers.Main) {
                        binding.nyDistrictLayout.visibility = View.VISIBLE
                        binding.nyDistrictContainer.removeAllViews()

                        val infoTv = TextView(requireContext()).apply {
                            text =
                                "NY Senate District: ${district.senateDistrict ?: "N/A"}\n" +
                                        "NY Assembly District: ${district.assemblyDistrict ?: "N/A"}\n" +
                                        "Location: ${district.matchedAddress}\n"

                            setTextColor(resources.getColor(R.color.navy, null))
                            textSize = 14f
                            setTypeface(null, Typeface.BOLD)
                        }

                        binding.nyDistrictContainer.addView(infoTv)

                        for (rep in nyReps) {

                            val itemView = layoutInflater.inflate(
                                R.layout.item_representative_detail,
                                binding.nyDistrictContainer,
                                false
                            )

                            itemView.findViewById<ImageView>(R.id.repImage).visibility = View.GONE

                            itemView.findViewById<TextView>(R.id.repName).text =
                                rep.fullName

                            itemView.findViewById<TextView>(R.id.repDetails).text =
                                "NY State ${rep.chamber} — District: ${rep.districtCode}"

                            val emailView = itemView.findViewById<TextView>(R.id.repLink)

                            if (!rep.email.isNullOrBlank()) {
                                emailView.visibility = View.VISIBLE
                                emailView.text = "Email: ${rep.email}"
                            } else {
                                emailView.visibility = View.GONE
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
                Log.e("REPRESENTATIVES", "Unable to load representatives.", e)

                withContext(Dispatchers.Main) {
                    binding.progressBar.visibility = View.GONE
                    binding.statusText.visibility = View.VISIBLE
                    binding.statusText.text =
                        "Unable to load representatives: ${e.localizedMessage}"
                }
            }
        }
    }

    private fun loadRepresentativeImage(
        itemView: View,
        imageUrl: String?
    ) {
        itemView.findViewById<ImageView>(R.id.repImage).load(imageUrl) {
            crossfade(true)
            placeholder(R.drawable.ic_profile)
            error(R.drawable.ic_profile)
            transformations(coil.transform.CircleCropTransformation())
        }
    }

    private fun addMessage(
        container: ViewGroup,
        message: String
    ) {
        val textView = TextView(requireContext()).apply {
            text = message
            setTextColor(resources.getColor(R.color.body_text, null))
            textSize = 14f
        }

        container.addView(textView)
    }

    private fun normalizeRepresentativeName(name: String): String {
        val parts = name.lowercase()
            .replace(Regex("[^a-z ]"), " ")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.length > 1 }

        if (parts.size < 2) {
            return parts.joinToString(" ")
        }

        return listOf(parts.first(), parts.last())
            .sorted()
            .joinToString(" ")
    }

    data class JsonObjectRep(
        val name: String,
        val state: String,
        val district: String,
        val party: String,
        val office: String,
        val link: String,
        val phone: String,
        var imageUrl: String? = null
    )

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
