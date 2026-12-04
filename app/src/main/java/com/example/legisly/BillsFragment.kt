
package com.example.legisly

import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.PopupMenu
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.legisly.adapters.BillAdapter
import com.example.legisly.data.UserPreferences
import com.example.legisly.databinding.FragmentBillsBinding
import com.example.legisly.models.Bill
import com.example.legisly.network.ApiClient
import com.example.legisly.repository.LocationRepository
import com.google.gson.JsonSyntaxException
import kotlinx.coroutines.launch

class BillsFragment : Fragment(R.layout.fragment_bills) {

    private var _binding: FragmentBillsBinding? = null
    private val binding get() = _binding!!

    private var allBills: List<Bill> = emptyList()

    // Bills sponsored by the user's district representatives.
    // Kept separate from allBills so "All Bills" stays the same
    // statewide list for every ZIP code.
    private var localBills: List<Bill> = emptyList()
    private var selectedCategory: String = "All Bills"
    private var selectedStatus: String = "All Statuses"
    private var currentState: String = ""


    private lateinit var billAdapter: BillAdapter
    private lateinit var userPreferences: UserPreferences

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        Log.e("FRAGMENT_DEBUG", "BillsFragment onViewCreated called")

        _binding = FragmentBillsBinding.bind(view)

        userPreferences = UserPreferences(requireContext())

        // Set up the category menu
        // Set up the status filter menu
        // Set up the category dropdown
        binding.billsCategoryMenu.setOnClickListener { anchor ->

            val popupMenu = PopupMenu(requireContext(), anchor)

            popupMenu.menu.add("All Bills")
            popupMenu.menu.add("Senate Bills")
            popupMenu.menu.add("House / Assembly Bills")

            // LegiScan (NJ) has no sponsor data, so the
            // local bills filter is only shown for New York.
            if (currentState == "NY") {
                popupMenu.menu.add("Local Bills")
            }

            popupMenu.setOnMenuItemClickListener { item ->
                binding.billsCategoryMenu.text = "${item.title}  ⌄"
                showBillsByCategory(item.title.toString())
                true
            }

            popupMenu.show()
        }

// Set up the status dropdown
        binding.billsStatusMenu.setOnClickListener { anchor ->

            val popupMenu = PopupMenu(requireContext(), anchor)

            popupMenu.menu.add("All Statuses")
            popupMenu.menu.add("Passed")
            popupMenu.menu.add("Introduced")
            popupMenu.menu.add("Engrossed")
            popupMenu.menu.add("Enrolled")
            popupMenu.menu.add("Failed")
            popupMenu.menu.add("Vetoed")

            popupMenu.setOnMenuItemClickListener { item ->
                selectedStatus = item.title.toString()
                binding.billsStatusMenu.text = "$selectedStatus  ⌄"
                showBillsByCategory(selectedCategory)
                true
            }

            popupMenu.show()
        }

        // Set up bill adapter and bill details navigation
        billAdapter = BillAdapter { bill ->

            val bundle = Bundle().apply {
                putInt("billId", bill.billId)
                putString("billNumber", bill.number)
                putString("billTitle", bill.title)
                putString("description", bill.description)
                putString("lastAction", bill.lastAction)
                putString("lastActionDate", bill.lastActionDate)
                putString("source", bill.source)
            }

            findNavController().navigate(
                R.id.action_bills_to_bill_details,
                bundle
            )
        }

        binding.billsRecyclerView.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = billAdapter
        }

        // Determine the user's state using their saved ZIP code
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val savedZip = userPreferences.getZipCode()
                val location = LocationRepository().getZipLocation(savedZip)

                Log.d(
                    "ZIP_DEBUG",
                    "Saved ZIP: $savedZip, Detected state: ${location.stateAbbreviation}"
                )

                when (location.stateAbbreviation) {

                    "NY" -> {
                        Log.d("STATE_DEBUG", "Loading New York bills")
                        currentState = "NY"
                        binding.sessionTitle.text = "New York"

                        // NY bills have no matching status data, so
                        // the status filter would always return
                        // nothing. Hide it for NY.
                        binding.billsStatusMenu.visibility = View.GONE

                        loadNyStatewideBills(savedZip)
                    }

                    "NJ" -> {
                        Log.d("STATE_DEBUG", "Loading New Jersey bills")
                        currentState = "NJ"
                        binding.sessionTitle.text = "New Jersey"
                        loadNewJerseyBills()
                    }

                    else -> {
                        showError(
                            "Currently, only NY and NJ are supported. " +
                                    "Detected: ${location.state}"
                        )
                    }
                }

            } catch (e: Exception) {
                Log.e("ZIP_DEBUG", "ZIP lookup failed", e)
                showError("Unable to determine your location.")
            }
        }
    }

    // Filter the loaded bills based on the selected category
    // Filter bills using both category and status
    private fun showBillsByCategory(category: String) {

        selectedCategory = category

        // First filter by category
        val categoryFilteredBills = when (category) {

            "Senate Bills" -> {
                allBills.filter {
                    it.number.trim().startsWith("S", ignoreCase = true)
                }
            }

            "House / Assembly Bills" -> {
                allBills.filter {
                    it.number.trim().startsWith("A", ignoreCase = true)
                }
            }

            "Local Bills" -> {
                localBills
            }

            else -> {
                allBills
            }
        }

        // Then filter by status
        val filteredBills = if (selectedStatus == "All Statuses") {
            categoryFilteredBills
        } else {
            categoryFilteredBills.filter {
                it.status.equals(selectedStatus, ignoreCase = true)
            }
        }

        billAdapter.updateBills(filteredBills)

        binding.resultsSubtitle.text =
            "${filteredBills.size} bills found"
    }

    // Load New Jersey statewide bills
    private fun loadNewJerseyBills() {

        viewLifecycleOwner.lifecycleScope.launch {

            binding.progressBar.visibility = View.VISIBLE
            binding.statusText.visibility = View.GONE

            try {
                val apiKey = BuildConfig.LEGISCAN_API_KEY

                if (apiKey.isBlank()) {
                    showError("LegiScan API key is missing.")
                    return@launch
                }

                // STEP 1: Retrieve New Jersey sessions
                val sessionResponse =
                    ApiClient.legiscanApi.getSessionList(
                        apiKey = apiKey,
                        state = "NJ"
                    )

                Log.d("LEGISCAN_DEBUG", "Session response: $sessionResponse")

                val statusStr = try {
                    sessionResponse.get("status")?.asString
                } catch (e: Exception) {
                    null
                }

                if (statusStr != "OK") {
                    showError("Unable to retrieve New Jersey sessions.")
                    return@launch
                }

                val sessions = try {
                    sessionResponse.getAsJsonArray("sessions")
                } catch (e: Exception) {
                    null
                } ?: run {
                    showError("No legislative sessions were returned.")
                    return@launch
                }

                if (sessions.size() == 0) {
                    showError("No New Jersey sessions were found.")
                    return@launch
                }

                // STEP 2: Find the newest session
                val latestSession = sessions
                    .mapNotNull {
                        if (it.isJsonObject) it.asJsonObject else null
                    }
                    .maxWithOrNull(
                        compareBy(
                            { it.get("year_end")?.asInt ?: 0 },
                            { it.get("year_start")?.asInt ?: 0 }
                        )
                    ) ?: run {
                    showError("Unable to identify the latest session.")
                    return@launch
                }

                val sessionId = latestSession.get("session_id")?.asInt ?: 0

                val sessionName = latestSession.get("session_name")?.asString
                    ?: "New Jersey Legislative Session"

                if (sessionId == 0) {
                    showError("The session ID was missing.")
                    return@launch
                }

                binding.sessionTitle.text = sessionName

                // STEP 3: Retrieve the session's bills
                val billResponse =
                    ApiClient.legiscanApi.getMasterList(
                        apiKey = apiKey,
                        sessionId = sessionId
                    )

                val billStatusStr = try {
                    billResponse.get("status")?.asString
                } catch (e: Exception) {
                    null
                }

                if (billStatusStr != "OK") {
                    showError("Unable to retrieve New Jersey bills.")
                    return@launch
                }

                val masterList = try {
                    billResponse.getAsJsonObject("masterlist")
                } catch (e: Exception) {
                    null
                } ?: run {
                    showError("The bill list was empty.")
                    return@launch
                }

                Log.d(
                    "LEGISCAN_DEBUG",
                    "Masterlist count: ${masterList.entrySet().size}"
                )

                // STEP 4: Convert JSON objects into Bill models
                val fetchedBills = masterList.entrySet()
                    .filter { it.key != "session" }
                    .mapNotNull { entry ->

                        val item = entry.value

                        if (!item.isJsonObject) return@mapNotNull null

                        val billData = item.asJsonObject

                        fun getString(field: String): String {
                            val value = billData.get(field)

                            return if (value == null || value.isJsonNull) {
                                ""
                            } else {
                                value.asString
                            }
                        }

                        val billIdValue = billData.get("bill_id")

                        if (billIdValue == null || billIdValue.isJsonNull) {
                            return@mapNotNull null
                        }

                        val statusCode = billData.get("status")?.asInt ?: 0

                        val statusText = when (statusCode) {
                            1 -> "Introduced"
                            2 -> "Engrossed"
                            3 -> "Enrolled"
                            4 -> "Passed"
                            5 -> "Vetoed"
                            6 -> "Failed"
                            else -> "Unknown"
                        }

                        Bill(
                            billId = billIdValue.asInt,
                            number = getString("number").ifBlank { "Unknown bill" },
                            title = getString("title").ifBlank { "Title unavailable" },
                            description = getString("description"),
                            lastAction = getString("last_action"),
                            lastActionDate = getString("last_action_date"),
                            status = statusText
                        )
                    }

                // STEP 5: Filter bills based on selected interests
                val selectedInterests = userPreferences.getInterests()

                val topicKeywords = mapOf(
                    "healthcare" to listOf(
                        "health", "medicaid", "medicare", "hospital",
                        "doctor", "medical", "insurance", "care", "patient"
                    ),
                    "education" to listOf(
                        "school", "education", "student", "college",
                        "university", "teacher", "academic", "tuition"
                    ),
                    "housing" to listOf(
                        "house", "housing", "rent", "tenant",
                        "mortgage", "property", "residential", "zoning"
                    ),
                    "taxes" to listOf(
                        "tax", "revenue", "fee", "fiscal",
                        "assessment", "income", "sales"
                    ),
                    "transportation" to listOf(
                        "transit", "road", "highway", "traffic",
                        "vehicle", "driver", "transportation",
                        "rail", "bus", "bridge"
                    ),
                    "environment" to listOf(
                        "environment", "climate", "energy", "water",
                        "clean", "pollution", "solar", "conservation", "waste"
                    ),
                    "public_safety" to listOf(
                        "police", "fire", "safety", "crime",
                        "court", "justice", "emergency", "security", "firearm"
                    ),
                    "economy" to listOf(
                        "job", "business", "economy", "economic",
                        "employment", "wage", "commerce", "labor", "workforce"
                    )
                )

                val activeKeywords = selectedInterests.flatMap {
                    topicKeywords[it] ?: emptyList()
                }

                val displayBills = if (activeKeywords.isNotEmpty()) {

                    val matching = fetchedBills.filter { bill ->
                        val text = "${bill.title} ${bill.description}".lowercase()

                        activeKeywords.any { keyword ->
                            text.contains(keyword)
                        }
                    }

                    if (matching.isNotEmpty()) matching else fetchedBills

                } else {
                    fetchedBills
                }.sortedBy { it.number }

                Log.d(
                    "LEGISCAN_DEBUG",
                    "Total bills: ${fetchedBills.size}, Displayed bills: ${displayBills.size}"
                )

                // STEP 6: Save the full displayed list and apply category filter
                if (displayBills.isEmpty()) {

                    showError("No bills were found for your selected topics.")

                } else {

                    allBills = displayBills
                    showBillsByCategory(selectedCategory)

                    binding.statusText.visibility = View.GONE
                }

            } catch (e: JsonSyntaxException) {
                Log.e("LEGISCAN_DEBUG", "JSON parse error", e)
                showError("Server response format error. Please try again.")

            } catch (e: Exception) {
                Log.e("LEGISCAN_DEBUG", "Bill loading failed", e)
                showError(
                    "Unable to load bills: ${e.localizedMessage ?: e.message}"
                )

            } finally {
                binding.progressBar.visibility = View.GONE
            }
        }
    }

    // Load New York statewide bills
    private fun loadNyStatewideBills(savedZip: String) {

        viewLifecycleOwner.lifecycleScope.launch {

            binding.progressBar.visibility = View.VISIBLE

            try {
                binding.statusText.text = "Loading NY statewide bills..."

                // 1000 is the API's max page size. A smaller limit
                // makes "All Bills" a tiny slice of the session, so
                // the Local Bills filter barely shrinks the list.
                val bills = LocationRepository().getStatewideBills(
                    apiKey = BuildConfig.NY_API_KEY,
                    limit = 1000
                )

                allBills = bills
                showBillsByCategory(selectedCategory)

                Log.d(
                    "NY_STATEWIDE_DEBUG",
                    "Displayed ${bills.size} statewide bills"
                )

            } catch (e: Exception) {
                Log.e(
                    "NY_STATEWIDE_DEBUG",
                    "Failed to load statewide bills",
                    e
                )

                showError("Unable to load NY statewide bills.")

            } finally {
                binding.progressBar.visibility = View.GONE
            }

            // Then try to add the local bills: bills sponsored by
            // the user's district senator and assembly member.
            // If anything fails here, the statewide list above
            // is still shown, so this must not surface an error.
            try {
                val repository = LocationRepository()

                val district = repository.getLocationDistrictsForZip(savedZip)

                val representatives = repository.getRepresentatives(
                    district = district,
                    apiKey = BuildConfig.NY_API_KEY
                )

                val districtBills = repository.getDistrictSponsoredBills(
                    representatives,
                    BuildConfig.NY_API_KEY
                )

                localBills = districtBills

                // Re-apply the filter in case the user already
                // selected "Local Bills" while this was loading.
                showBillsByCategory(selectedCategory)

                Log.d(
                    "NY_LOCAL_DEBUG",
                    "Added ${districtBills.size} local bills from " +
                            "${representatives.size} representatives"
                )

            } catch (e: Exception) {
                Log.e("NY_LOCAL_DEBUG", "Failed to load local bills", e)
            }
        }
    }

    // Test NY statewide bill loading
    private fun testStatewideBills() {

        viewLifecycleOwner.lifecycleScope.launch {

            try {
                val bills = LocationRepository().getStatewideBills(
                    apiKey = BuildConfig.NY_API_KEY,
                    limit = 5
                )

                Log.d(
                    "NY_STATEWIDE_DEBUG",
                    "Parsed bills: ${bills.size}"
                )

                bills.forEach { bill ->
                    Log.d(
                        "NY_STATEWIDE_DEBUG",
                        "${bill.number} | ${bill.title} | ${bill.lastAction}"
                    )
                }

            } catch (e: Exception) {
                Log.e("NY_STATEWIDE_DEBUG", "Statewide bills test failed", e)
            }
        }
    }

    private fun showError(message: String) {
        binding.statusText.text = message
        binding.statusText.visibility = View.VISIBLE
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
