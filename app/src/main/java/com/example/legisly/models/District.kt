package com.example.legisly.models

data class District(
    val state: String,
    val senateDistrict: String?,
    val assemblyDistrict: String?,
    val matchedAddress: String
)