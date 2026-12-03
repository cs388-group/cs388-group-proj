package com.example.legisly.models

data class Bill(
    val billId: Int,
    val number: String,
    val title: String,
    val description: String,
    val lastAction: String,
    val lastActionDate: String,
    val status: String = "Unknown",
    val isLocal: Boolean = false
)