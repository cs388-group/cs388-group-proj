package com.example.legisly.util

import com.example.legisly.models.Bill

/**
 * Maps the user's selected interest topics to keywords used to match
 * bill titles and descriptions. Shared by the bill feed and the
 * district-change notification worker so both filter identically.
 */
object TopicFilter {

    private val topicKeywords: Map<String, List<String>> = mapOf(
        "healthcare" to listOf(
            "health", "medicaid", "medicare", "hospital", "doctor",
            "medical", "insurance", "care", "patient"
        ),
        "education" to listOf(
            "school", "education", "student", "college", "university",
            "teacher", "academic", "tuition"
        ),
        "housing" to listOf(
            "house", "housing", "rent", "tenant", "mortgage",
            "property", "residential", "zoning"
        ),
        "taxes" to listOf(
            "tax", "revenue", "fee", "fiscal", "assessment",
            "income", "sales"
        ),
        "transportation" to listOf(
            "transit", "road", "highway", "traffic", "vehicle",
            "driver", "transportation", "rail", "bus", "bridge"
        ),
        "environment" to listOf(
            "environment", "climate", "energy", "water", "clean",
            "pollution", "solar", "conservation", "waste"
        ),
        "public_safety" to listOf(
            "police", "fire", "safety", "crime", "court",
            "justice", "emergency", "security", "firearm"
        ),
        "economy" to listOf(
            "job", "business", "economy", "economic", "employment",
            "wage", "commerce", "labor", "workforce"
        )
    )

    /**
     * Returns the bills matching any keyword of the selected interests.
     * Falls back to the full list when no interest matches so the feed
     * or notification is never empty for a legitimate reason.
     */
    fun filterByInterests(
        bills: List<Bill>,
        selectedInterests: Set<String>
    ): List<Bill> {
        val activeKeywords = selectedInterests
            .flatMap { topicKeywords[it] ?: emptyList() }

        if (activeKeywords.isEmpty()) {
            return bills
        }

        val matching = bills.filter { bill ->
            val text = "${bill.title} ${bill.description}".lowercase()
            activeKeywords.any { keyword -> text.contains(keyword) }
        }

        return if (matching.isNotEmpty()) matching else bills
    }
}
