
package com.example.legisly.ui

import android.os.Bundle
import android.util.Log
import android.view.View
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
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

        val args = arguments

        val billId = args?.getInt("billId", -1) ?: -1

        // Show the basic information passed from the Bills page.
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
                "Loading full bill information..."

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

                Log.d("LEGISLY_BILL_DETAILS", response.toString())

                val responseStatus = response.get("status")
                    ?.takeIf { !it.isJsonNull }
                    ?.asString

                if (responseStatus != "OK") {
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

                displayBill(bill)

            } catch (e: Exception) {
                Log.e("LEGISLY_BILL_DETAILS", "Failed to load bill", e)

                binding.billDetailsAdditionalInfo.text =
                    "Unable to load full bill details.\n\n" +
                            (e.localizedMessage ?: "Unknown error")
            }
        }
    }

    private fun displayBill(bill: JsonObject) {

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

        binding.billDetailsNumber.text =
            string("bill_number").ifBlank {
                binding.billDetailsNumber.text.toString()
            }

        binding.billDetailsTitle.text =
            string("title").ifBlank {
                binding.billDetailsTitle.text.toString()
            }

        val status = string("status")
        val statusDate = string("status_date")

        binding.billDetailsStatus.text =
            if (status.isNotBlank()) {
                "Current Status: $status" +
                        if (statusDate.isNotBlank()) " ($statusDate)" else ""
            } else {
                "Current Status: Not available"
            }

        val description = string("description")

        binding.billDetailsDescription.text =
            description.ifBlank {
                "No bill description is currently available."
            }

        val history = bill.getAsJsonArray("history")
        val sponsors = bill.getAsJsonArray("sponsors")
        val votes = bill.getAsJsonArray("votes")
        val texts = bill.getAsJsonArray("texts")
        val amendments = bill.getAsJsonArray("amendments")

        val sections = mutableListOf<String>()

        // GENERAL BILL INFORMATION
        sections.add("BILL INFORMATION")

        addField(sections, "Bill ID", string("bill_id"))
        addField(sections, "Bill Type", string("bill_type"))
        addField(sections, "Session", string("session"))
        addField(sections, "State", string("state"))
        addField(sections, "Status Date", statusDate)
        addField(sections, "Bill URL", string("url"))

        // SPONSORS
        sections.add("\nSPONSORS")

        if (sponsors != null && sponsors.size() > 0) {
            sponsors.forEachIndexed { index, element ->
                if (element.isJsonObject) {
                    val sponsor = element.asJsonObject

                    val name = sponsor.get("name")
                        ?.takeIf { !it.isJsonNull }
                        ?.asString ?: "Unknown"

                    val party = sponsor.get("party")
                        ?.takeIf { !it.isJsonNull }
                        ?.asString ?: ""

                    val role = sponsor.get("role")
                        ?.takeIf { !it.isJsonNull }
                        ?.asString ?: ""

                    sections.add(
                        "${index + 1}. $name" +
                                if (party.isNotBlank() || role.isNotBlank()) {
                                    " ($party $role)".trim()
                                } else {
                                    ""
                                }
                    )
                }
            }
        } else {
            sections.add("Sponsor information unavailable.")
        }

        // LEGISLATIVE HISTORY
        sections.add("\nLEGISLATIVE HISTORY")

        if (history != null && history.size() > 0) {
            history.forEachIndexed { index, element ->
                if (element.isJsonObject) {
                    val action = element.asJsonObject

                    val date = action.get("date")
                        ?.takeIf { !it.isJsonNull }
                        ?.asString ?: ""

                    val descriptionText = action.get("action")
                        ?.takeIf { !it.isJsonNull }
                        ?.asString ?: "Action unavailable"

                    sections.add(
                        "${index + 1}. $date\n$descriptionText"
                    )
                }
            }
        } else {
            sections.add("Legislative history unavailable.")
        }

        // VOTING RECORDS
        sections.add("\nVOTING RECORDS")

        if (votes != null && votes.size() > 0) {
            votes.forEachIndexed { index, element ->
                if (element.isJsonObject) {
                    val vote = element.asJsonObject

                    sections.add(
                        "${index + 1}. " +
                                getValue(vote, "date") + "\n" +
                                getValue(vote, "desc") + "\n" +
                                "Yea: ${getValue(vote, "yea")}, " +
                                "Nay: ${getValue(vote, "nay")}, " +
                                "Absent: ${getValue(vote, "absent")}"
                    )
                }
            }
        } else {
            sections.add("No voting records available.")
        }

        // BILL TEXT VERSIONS
        sections.add("\nBILL TEXT VERSIONS")

        if (texts != null && texts.size() > 0) {
            texts.forEachIndexed { index, element ->
                if (element.isJsonObject) {
                    val textVersion = element.asJsonObject

                    sections.add(
                        "${index + 1}. " +
                                getValue(textVersion, "date") + "\n" +
                                getValue(textVersion, "type") + "\n" +
                                getValue(textVersion, "url")
                    )
                }
            }
        } else {
            sections.add("Bill text versions unavailable.")
        }

        // AMENDMENTS
        sections.add("\nAMENDMENTS")

        if (amendments != null && amendments.size() > 0) {
            amendments.forEachIndexed { index, element ->
                if (element.isJsonObject) {
                    val amendment = element.asJsonObject

                    sections.add(
                        "${index + 1}. " +
                                getValue(amendment, "date") + "\n" +
                                getValue(amendment, "title") + "\n" +
                                getValue(amendment, "description")
                    )
                }
            }
        } else {
            sections.add("No amendments listed.")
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
