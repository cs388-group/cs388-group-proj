
package com.example.legisly.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.View
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.example.legisly.BuildConfig
import com.example.legisly.R
import com.example.legisly.databinding.FragmentBillDetailsBinding
import com.example.legisly.network.ApiClient
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import kotlinx.coroutines.launch

class BillDetailsFragment : Fragment(R.layout.fragment_bill_details) {

    private var _binding: FragmentBillDetailsBinding? = null
    private val binding get() = _binding!!

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        _binding = FragmentBillDetailsBinding.bind(view)

        binding.billDetailsBackButton.setOnClickListener {
            findNavController().navigateUp()
        }

        val args = arguments
        val billId = args?.getInt("billId", -1) ?: -1
        val source = args?.getString("source") ?: "LEGISCAN"

        binding.billDetailsNumber.text =
            args?.getString("billNumber") ?: "Unknown bill"

        binding.billDetailsTitle.text =
            args?.getString("billTitle") ?: "Title unavailable"

        binding.billDetailsDescription.text =
            args?.getString("description")
                ?.ifBlank { "Description unavailable." }
                ?: "Description unavailable."

        binding.billDetailsLastAction.text =
            args?.getString("lastAction")
                ?.ifBlank { "Action unavailable." }
                ?: "Action unavailable."

        binding.billDetailsActionDate.text =
            args?.getString("lastActionDate")
                ?.ifBlank { "Date unavailable." }
                ?: "Date unavailable."
//chooses what api is called
        if (billId <= 0 && source != "NY") {
            binding.billDetailsAdditionalInfo.text =
                "A valid bill ID was not provided."
            return
        }

        // NY bills and NJ bills come from different APIs, so
        // the detail screen fetches from whichever one the
        // bill actually came from.
        if (source == "NY") {
            val billNumber = args?.getString("billNumber") ?: ""

            if (billNumber.isBlank()) {
                binding.billDetailsAdditionalInfo.text =
                    "A valid bill number was not provided."
                return
            }

            loadNyBillDetails(billNumber)
        } else {
            loadLegiscanBillDetails(billId)
        }
    }

    // Detail fetch for NJ bills, which come from LegiScan.
    private fun loadLegiscanBillDetails(billId: Int) {
        viewLifecycleOwner.lifecycleScope.launch {

            binding.billDetailsAdditionalInfo.text =
                "Loading bill information and voting records..."

            try {
                val apiKey = BuildConfig.LEGISCAN_API_KEY

                if (apiKey.isBlank()) {
                    binding.billDetailsAdditionalInfo.text =
                        "LegiScan API key is missing."
                    return@launch
                }

                val response = ApiClient.legiscanApi.getBill(
                    apiKey = apiKey,
                    billId = billId
                )

                if (response.get("status")?.asString != "OK") {
                    binding.billDetailsAdditionalInfo.text =
                        "LegiScan could not retrieve this bill."
                    return@launch
                }

                val bill = response.getAsJsonObject("bill")

                if (bill == null) {
                    binding.billDetailsAdditionalInfo.text =
                        "The bill record was missing from the response."
                    return@launch
                }

                displayBill(bill, apiKey)

            } catch (e: Exception) {
                Log.e("LEGISLY_BILL_DETAILS", "Failed to load bill", e)

                binding.billDetailsAdditionalInfo.text =
                    "Unable to load bill details.\n\n" +
                            (e.localizedMessage ?: "Unknown error")
            }
        }
    }

    // Detail fetch for NY bills, which come from the NY
    // Senate API instead of LegiScan. NY bills have a fake
    // numeric ID, so this uses the bill number instead.
    private fun loadNyBillDetails(billNumber: String) {
        viewLifecycleOwner.lifecycleScope.launch {

            binding.billDetailsAdditionalInfo.text =
                "Loading bill information..."

            try {
                val apiKey = BuildConfig.NY_API_KEY

                if (apiKey.isBlank()) {
                    binding.billDetailsAdditionalInfo.text =
                        "NY API key is missing."
                    return@launch
                }

                val response = ApiClient.nySenateApi.getBillDetails(
                    sessionYear = 2025,
                    printNo = billNumber,
                    apiKey = apiKey
                )

                val bill = response.getAsJsonObject("result")

                if (bill == null) {
                    binding.billDetailsAdditionalInfo.text =
                        "The bill record was missing from the response."
                    return@launch
                }

                displayNyBill(bill)

            } catch (e: Exception) {
                Log.e("LEGISLY_BILL_DETAILS", "Failed to load bill", e)

                binding.billDetailsAdditionalInfo.text =
                    "Unable to load bill details.\n\n" +
                            (e.localizedMessage ?: "Unknown error")
            }
        }
    }

    private suspend fun displayBill(
        bill: JsonObject,
        apiKey: String
    ) {
        fun string(field: String): String {
            val value = bill.get(field)

            return if (value == null || value.isJsonNull) {
                ""
            } else {
                try {
                    value.asString
                } catch (e: Exception) {
                    value.toString()
                }
            }
        }

        fun getStatusText(status: String): String {
            return when (status) {
                "1" -> "Introduced"
                "2" -> "Engrossed"
                "3" -> "Enrolled"
                "4" -> "Passed"
                "5" -> "Vetoed"
                "6" -> "Failed"
                "7" -> "Pending"
                else -> status.ifBlank { "Not available" }
            }
        }

        val billNumber = string("bill_number")
        if (billNumber.isNotBlank()) {
            binding.billDetailsNumber.text = billNumber
        }

        // LegiScan often returns the bill title as the summary.
        // Showing the title twice is worse than showing nothing,
        // so treat a blank or duplicated summary as "no summary".
        val title = string("title")
        if (title.isNotBlank()) {
            binding.billDetailsTitle.text = title
        }

        val description = string("description")
        binding.billDetailsDescription.text =
            if (description.isBlank() ||
                description.trim().equals(title.trim(), ignoreCase = true)
            ) {
                "The official summary for this bill has not been published yet."
            } else {
                description
            }
//If there is no useful status, it hides the status view.
        val status = getStatusText(string("status"))
        val statusDate = string("status_date")

        if (status.isBlank() || status == "Not available") {
            binding.billDetailsStatus.visibility = View.GONE
        } else {
            binding.billDetailsStatus.visibility = View.VISIBLE
            binding.billDetailsStatus.text =
                "Current Status: $status" +
                        if (statusDate.isNotBlank()) " ($statusDate)" else ""
        }

        // Link to the bill's page on the official state site.
        val stateLink = string("state_link")
        if (stateLink.isNotBlank()) {
            showLink(stateLink)
        }

        val history = bill.getAsJsonArray("history")
        val latestAction = history
            ?.lastOrNull()
            ?.takeIf { it.isJsonObject }
            ?.asJsonObject
//It extracts the action description and date.
        if (latestAction != null) {
            val actionText = latestAction.get("action")
                ?.takeIf { !it.isJsonNull }
                ?.asString
                ?: ""

            val actionDate = latestAction.get("date")
                ?.takeIf { !it.isJsonNull }
                ?.asString
                ?: ""

            if (actionText.isNotBlank()) {
                binding.billDetailsLastAction.text = actionText
            }

            if (actionDate.isNotBlank()) {
                binding.billDetailsActionDate.text = actionDate
            }
        }

        val sections = mutableListOf<String>()

        // GENERAL BILL INFORMATION
        sections.add("BILL INFORMATION")

        addField(sections, "Bill ID", string("bill_id"))
        addField(sections, "Bill Type", string("bill_type"))
        addField(sections, "State", string("state"))
        addField(sections, "Status Date", statusDate)

        // VOTING RESULTS
        sections.add("\nVOTING RESULTS")

        val rollCalls = bill.getAsJsonArray("votes")

        if (rollCalls == null || rollCalls.size() == 0) {
            sections.add("No roll-call voting records are available for this bill.")
        } else {
            // Cache names so the same legislator does not need to be looked up twice.
            val personNames = mutableMapOf<Int, String>()

            rollCalls.forEachIndexed { index, element ->

                if (!element.isJsonObject) return@forEachIndexed

                val rollCallReference = element.asJsonObject
                val rollCallId = rollCallReference.get("roll_call_id")
                    ?.takeIf { !it.isJsonNull }
                    ?.asInt ?: -1

                if (rollCallId <= 0) return@forEachIndexed

                try {
                    val rollCallResponse =
                        ApiClient.legiscanApi.getRollCall(
                            apiKey = apiKey,
                            rollCallId = rollCallId
                        )

                    if (rollCallResponse.get("status")?.asString != "OK") {
                        sections.add(
                            "\nVote ${index + 1}: Unable to retrieve this voting record."
                        )
                        return@forEachIndexed
                    }

                    val rollCall =
                        rollCallResponse.getAsJsonObject("roll_call")

                    if (rollCall == null) return@forEachIndexed

                    val date = getValue(rollCall, "date")
                    val description = getValue(rollCall, "desc")
                    val chamber = getValue(rollCall, "chamber")

                    val yea = getValue(rollCall, "yea")
                    val nay = getValue(rollCall, "nay")
                    val absent = getValue(rollCall, "absent")
                    val notVoting = getValue(rollCall, "nv")
                    val total = getValue(rollCall, "total")

                    sections.add(
                        "\nVOTE ${index + 1}" +
                                "\n$description" +
                                "\nDate: $date" +
                                if (chamber != "Unavailable") "\nChamber: $chamber" else ""
                    )

                    sections.add(
                        "RESULTS" +
                                "\nYes: $yea" +
                                "\nNo: $nay" +
                                "\nAbsent: $absent" +
                                "\nNot voting: $notVoting" +
                                "\nTotal: $total"
                    )

                    val individualVotes =
                        rollCall.getAsJsonArray("votes")

                    if (individualVotes == null ||
                        individualVotes.size() == 0
                    ) {
                        sections.add("Individual legislator votes unavailable.")
                        return@forEachIndexed
                    }

                    val yesVotes = mutableListOf<String>()
                    val noVotes = mutableListOf<String>()
                    val absentVotes = mutableListOf<String>()
                    val otherVotes = mutableListOf<String>()

                    individualVotes.forEach { voteElement ->

                        if (!voteElement.isJsonObject) return@forEach

                        val vote = voteElement.asJsonObject

                        val personId = vote.get("people_id")
                            ?.takeIf { !it.isJsonNull }
                            ?.asInt ?: -1

                        val voteText = getValue(vote, "vote_text")
                        var personName = "Unknown legislator"

                        if (personId > 0) {
                            personName = personNames[personId]
                                ?: try {
                                    val personResponse =
                                        ApiClient.legiscanApi.getPerson(
                                            apiKey = apiKey,
                                            personId = personId
                                        )

                                    val person =
                                        personResponse.getAsJsonObject("person")

                                    val name = person?.get("name")
                                        ?.takeIf { !it.isJsonNull }
                                        ?.asString
                                        ?: "Unknown legislator"

                                    personNames[personId] = name
                                    name

                                } catch (e: Exception) {
                                    Log.e(
                                        "LEGISLY_BILL_DETAILS",
                                        "Could not retrieve legislator $personId",
                                        e
                                    )
                                    "Unknown legislator (ID: $personId)"
                                }
                        }

                        val voteEntry = "$personName ($voteText)"

                        when (voteText.lowercase()) {
                            "yea", "yes" -> yesVotes.add(voteEntry)
                            "nay", "no" -> noVotes.add(voteEntry)
                            "absent" -> absentVotes.add(voteEntry)
                            else -> otherVotes.add(voteEntry)
                        }
                    }

                    sections.add("\nYES VOTES")
                    sections.add(
                        yesVotes.takeIf { it.isNotEmpty() }
                            ?.joinToString("\n")
                            ?: "No Yes votes listed."
                    )

                    sections.add("\nNO VOTES")
                    sections.add(
                        noVotes.takeIf { it.isNotEmpty() }
                            ?.joinToString("\n")
                            ?: "No No votes listed."
                    )

                    sections.add("\nABSENT")
                    sections.add(
                        absentVotes.takeIf { it.isNotEmpty() }
                            ?.joinToString("\n")
                            ?: "No absent legislators listed."
                    )

                    if (otherVotes.isNotEmpty()) {
                        sections.add("\nOTHER / NOT VOTING")
                        sections.add(otherVotes.joinToString("\n"))
                    }

                } catch (e: Exception) {
                    Log.e(
                        "LEGISLY_BILL_DETAILS",
                        "Failed to load roll call $rollCallId",
                        e
                    )

                    sections.add(
                        "\nVote ${index + 1}: Could not load individual voting details."
                    )
                }
            }
        }

        binding.billDetailsAdditionalInfo.text =
            sections.joinToString("\n\n")
    }

    private fun addField(
        sections: MutableList<String>,
        label: String,
        value: String
    ) {
        if (value.isNotBlank()) {
            sections.add("$label: $value")
        }
    }

    // Render a NY bill from the NY Senate API's detail
    // response. The structure is completely different from
    // LegiScan's, so this has its own display function.
    private fun displayNyBill(bill: JsonObject) {

        fun string(field: String): String {
            val value = bill.get(field)

            return if (value == null || value.isJsonNull) {
                ""
            } else {
                try {
                    value.asString
                } catch (e: Exception) {
                    value.toString()
                }
            }
        }

        val number = string("printNo")
        if (number.isNotBlank()) {
            binding.billDetailsNumber.text = number
        }

        val title = string("title")
        if (title.isNotBlank()) {
            binding.billDetailsTitle.text = title
        }

        // The NY API often publishes the title as the summary
        // too, so apply the same rule as the LegiScan screen.
        val summary = string("summary")
        binding.billDetailsDescription.text =
            if (summary.isBlank() ||
                summary.trim().equals(title.trim(), ignoreCase = true)
            ) {
                "The official summary for this bill has not been published yet."
            } else {
                summary
            }

        // Status. The NY API stores this as an object with a
        // human-readable description inside it.
        val statusObject = bill.getAsJsonObject("status")
        val statusDesc = statusObject?.get("statusDesc")
            ?.takeIf { !it.isJsonNull }
            ?.asString ?: ""

        val statusDate = statusObject?.get("actionDate")
            ?.takeIf { !it.isJsonNull }
            ?.asString ?: ""

        if (statusDesc.isBlank()) {
            binding.billDetailsStatus.visibility = View.GONE
        } else {
            binding.billDetailsStatus.visibility = View.VISIBLE
            binding.billDetailsStatus.text =
                "Current Status: $statusDesc" +
                        if (statusDate.isNotBlank()) " ($statusDate)" else ""
        }

        val sponsor = bill.getAsJsonObject("sponsor")
        val sponsorMember = sponsor?.getAsJsonObject("member")
        val sponsorName = sponsorMember?.get("fullName")
            ?.takeIf { !it.isJsonNull }
            ?.asString ?: ""

        val committeeName = statusObject?.get("committeeName")
            ?.takeIf { !it.isJsonNull }
            ?.asString ?: ""

        val sections = mutableListOf<String>()

        sections.add("BILL INFORMATION")
        addField(sections, "Sponsor", sponsorName)
        addField(sections, "Committee", committeeName)

        // Action history. The NY API returns actions inside an
        // "actions" object with an "items" array, oldest first.
        val actions = bill.getAsJsonObject("actions")
            ?.getAsJsonArray("items")

        if (actions != null && actions.size() > 0) {

            // The list screen already showed the newest action.
            // Update it with the exact wording from the API.
            val latest = actions.get(actions.size() - 1).asJsonObject

            val latestText = latest.get("text")
                ?.takeIf { !it.isJsonNull }
                ?.asString ?: ""

            val latestDate = latest.get("date")
                ?.takeIf { !it.isJsonNull }
                ?.asString ?: ""

            if (latestText.isNotBlank()) {
                binding.billDetailsLastAction.text = latestText
            }

            if (latestDate.isNotBlank()) {
                binding.billDetailsActionDate.text = latestDate
            }

            sections.add("\nACTION HISTORY")

            actions.forEach { element ->
                if (!element.isJsonObject) return@forEach

                val action = element.asJsonObject

                val actionText = action.get("text")
                    ?.takeIf { !it.isJsonNull }
                    ?.asString ?: ""

                val actionDate = action.get("date")
                    ?.takeIf { !it.isJsonNull }
                    ?.asString ?: ""

                if (actionText.isNotBlank()) {
                    sections.add("$actionDate - $actionText")
                }
            }
        }

        binding.billDetailsAdditionalInfo.text =
            sections.joinToString("\n\n")

        // The NY API has no link field, but every bill has a
        // page on the NY Senate site built from its year and
        // print number. The session here is just a plain year.
        val sessionYear = bill.get("session")
            ?.takeIf { !it.isJsonNull }
            ?.asInt ?: 2025

        if (number.isNotBlank()) {
            showLink(
                "https://www.nysenate.gov/legislation/bills/$sessionYear/$number"
            )
        }
    }

    // Show the "Read the full text" row and make it open the
    // given page in the browser.
    private fun showLink(url: String) {
        binding.billDetailsLink.visibility = View.VISIBLE
        binding.billDetailsLink.setOnClickListener {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            startActivity(intent)
        }
    }

    private fun getValue(
        json: JsonObject,
        field: String
    ): String {
        val value: JsonElement? = json.get(field)

        return if (value == null || value.isJsonNull) {
            "Unavailable"
        } else {
            try {
                value.asString
            } catch (e: Exception) {
                value.toString()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
