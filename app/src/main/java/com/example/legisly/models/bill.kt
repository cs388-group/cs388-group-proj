package com.example.legisly.models

data class Bill(
    val billId: Int,
    val number: String,
    val title: String,
    val description: String,
    val lastAction: String,
    val lastActionDate: String,
    val status: String = "Unknown",
    val isLocal: Boolean = false,

    // Which API this bill came from. NJ bills come from
    // LegiScan, NY bills come from the NY Senate API.
    // The detail screen uses this to pick the right call.
    val source: String = "LEGISCAN"
)