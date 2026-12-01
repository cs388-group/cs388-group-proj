
package com.example.legisly.repository

import com.example.legisly.models.District
import com.example.legisly.network.ApiClient
import com.google.gson.JsonObject
import android.util.Log

class LocationRepository {

    suspend fun getLocationDistricts(
        address: String
    ): District {
        Log.d("CENSUS_DEBUG", "getLocationDistricts() was called")

        require(address.isNotBlank()) {
            "Please enter a street address."
        }

        val response = ApiClient.censusApi.getDistricts(
            address = address
        )

        val result = response.getAsJsonObject("result")
            ?: throw Exception("Missing Census result.")

        val matches = result.getAsJsonArray("addressMatches")
            ?: throw Exception("Missing address matches.")

        if (matches.size() == 0) {
            throw Exception("Address not found.")
        }

        val match = matches[0].asJsonObject

        val matchedAddress = match.get("matchedAddress")
            ?.asString ?: address

        val components = match.getAsJsonObject("addressComponents")
            ?: throw Exception("Missing address components.")

        val state = components.get("state")
            ?.asString
            ?: throw Exception("Unable to determine state.")

        val geographies = match.getAsJsonObject("geographies")
            ?: throw Exception("Missing geographic information.")


        val senateKey = geographies.keySet().find {
            it.endsWith("State Legislative Districts - Upper")
        }

        val assemblyKey = geographies.keySet().find {
            it.endsWith("State Legislative Districts - Lower")
        }

        val senateDistrict = senateKey?.let {
            getDistrictNumber(geographies, it)
        }

        val assemblyDistrict = assemblyKey?.let {
            getDistrictNumber(geographies, it)
        }

        android.util.Log.d(
            "CENSUS_DEBUG",
            "Geography keys: ${geographies.keySet()}"
        )

        Log.d(
            "CENSUS_DEBUG",
            "State: $state, Senate: $senateDistrict, Assembly: $assemblyDistrict"
        )

        return District(
            state = state,
            senateDistrict = senateDistrict,
            assemblyDistrict = assemblyDistrict,
            matchedAddress = matchedAddress
        )
    }

    private fun getDistrictNumber(
        geographies: JsonObject,
        geographyName: String
    ): String? {

        val districts = geographies.getAsJsonArray(geographyName)
            ?: return null

        if (districts.size() == 0) return null

        val district = districts[0].asJsonObject

        return district.get("BASENAME")
            ?.asString
            ?: district.get("NAME")
                ?.asString
                ?.let { Regex("""\d+""").find(it)?.value }
    }
}
