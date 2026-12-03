
package com.example.legisly.ui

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

        if (billId <= 0) {
            binding.billDetailsAdditionalInfo.text =
                "A valid bill ID was not provided."
            return
        }

        loadBillDetails(billId)
    }

    private fun loadBillDetails(billId: Int) {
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

        val title = string("title")
        if (title.isNotBlank()) {
            binding.billDetailsTitle.text = title
        }

        val description = string("description")
        binding.billDetailsDescription.text =
            description.ifBlank {
                "No bill summary is currently available."
            }

        val status = getStatusText(string("status"))
        val statusDate = string("status_date")

        binding.billDetailsStatus.text =
            "Current Status: $status" +
                    if (statusDate.isNotBlank()) " ($statusDate)" else ""

        val history = bill.getAsJsonArray("history")
        val latestAction = history
            ?.lastOrNull()
            ?.takeIf { it.isJsonObject }
            ?.asJsonObject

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
