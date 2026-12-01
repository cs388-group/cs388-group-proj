package com.example.legisly.models

data class ZipLocation(
    val zipCode: String,
    val placeName: String,
    val state: String,
    val stateAbbreviation: String,
    val latitude: Double,
    val longitude: Double
)