
package com.example.legisly.repository

import com.example.legisly.models.District
import com.example.legisly.network.ApiClient
import com.example.legisly.models.Representative
import com.example.legisly.models.Bill
import com.example.legisly.models.ZipLocation
import com.google.gson.JsonObject
import android.util.Log

class LocationRepository {

    suspend fun getZipLocation(zipCode: String): ZipLocation {

        require(zipCode.matches(Regex("^\\d{5}$"))) {
            "Please enter a valid 5-digit ZIP code."
        }

        val response = ApiClient.zipCodeApi.getZipCodeInfo(zipCode)

        val places = response.getAsJsonArray("places")
            ?: throw Exception("No location information found.")

        if (places.size() == 0) {
            throw Exception("No location found for this ZIP code.")
        }

        val place = places[0].asJsonObject

        val location = ZipLocation(
            zipCode = zipCode,
            placeName = place.get("place name").asString,
            state = place.get("state").asString,
            stateAbbreviation = place.get("state abbreviation").asString,
            latitude = place.get("latitude").asString.toDouble(),
            longitude = place.get("longitude").asString.toDouble()
        )

        Log.d(
            "ZIP_DEBUG",
            "ZIP: ${location.zipCode}, State: ${location.stateAbbreviation}"
        )

        return location
    }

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

        Log.d(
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

    // Look up districts using only a ZIP code. The Census geocoder
    // rejects a bare ZIP as an address, so first resolve the ZIP
    // into latitude and longitude (the same API the fragment uses
    // to detect the state) and query the coordinates endpoint.
    suspend fun getLocationDistrictsForZip(
        zipCode: String
    ): District {
        val location = getZipLocation(zipCode)

        val response = ApiClient.censusApi.getDistrictsByCoordinates(
            longitude = location.longitude.toString(),
            latitude = location.latitude.toString()
        )

        val geographies = response
            .getAsJsonObject("result")
            ?.getAsJsonObject("geographies")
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

        Log.d(
            "CENSUS_DEBUG",
            "ZIP: $zipCode, Senate: $senateDistrict, Assembly: $assemblyDistrict"
        )

        return District(
            state = location.stateAbbreviation,
            senateDistrict = senateDistrict,
            assemblyDistrict = assemblyDistrict,
            matchedAddress = location.placeName
        )
    }

    private fun findMemberId(
        response: JsonObject,
        districtCode: String?
    ): Int? {
        if (districtCode.isNullOrBlank()) return null

        val items = response
            .getAsJsonObject("result")
            ?.getAsJsonArray("items")
            ?: return null

        return items.firstOrNull { item ->
            item.isJsonObject &&
                    item.asJsonObject.get("districtCode")?.asString == districtCode
        }?.asJsonObject?.get("memberId")?.asInt
    }

    private suspend fun getRepresentativeDetails(
        apiKey: String,
        sessionYear: Int,
        memberId: Int,
        chamber: String
    ): Representative {

        val response = ApiClient.nySenateApi.getMemberDetails(
            sessionYear = sessionYear,
            memberId = memberId,
            apiKey = apiKey
        )

        val member = response.getAsJsonObject("result")
            ?: throw Exception("Member details were missing.")

        val person = member.getAsJsonObject("person")

        return Representative(
            memberId = member.get("memberId").asInt,
            fullName = member.get("fullName").asString,
            shortName = member.get("shortName").asString,
            chamber = chamber,
            districtCode = member.get("districtCode").asString,
            email = person?.get("email")?.takeUnless { it.isJsonNull }?.asString,
            imageName = person?.get("imgName")
                ?.takeUnless { it.isJsonNull }
                ?.asString
        )
    }

    suspend fun getRepresentatives(
        district: District,
        apiKey: String

    ): List<Representative> {

        val sessionYear = 2025

        val senateResponse = ApiClient.nySenateApi.getSenateMembers(
            sessionYear = sessionYear,
            apiKey = apiKey
        )

        val assemblyResponse = ApiClient.nySenateApi.getAssemblyMembers(
            sessionYear = sessionYear,
            apiKey = apiKey
        )
        Log.d("NY_MEMBER_DEBUG", "Senate response: $senateResponse")
        Log.d("NY_MEMBER_DEBUG", "Assembly response: $assemblyResponse")
        Log.d("NY_MEMBER_DEBUG", "Looking for Senate district: ${district.senateDistrict}")
        Log.d("NY_MEMBER_DEBUG", "Looking for Assembly district: ${district.assemblyDistrict}")

        val representatives = mutableListOf<Representative>()

        // Find the Senate representative
        val senateMemberId = findMemberId(
            senateResponse,
            district.senateDistrict
        )

        if (senateMemberId != null) {
            representatives.add(
                getRepresentativeDetails(
                    apiKey,
                    sessionYear,
                    senateMemberId,
                    "Senate"
                )
            )
        }

        // Find the Assembly representative
        val assemblyMemberId = findMemberId(
            assemblyResponse,
            district.assemblyDistrict
        )

        if (assemblyMemberId != null) {
            representatives.add(
                getRepresentativeDetails(
                    apiKey,
                    sessionYear,
                    assemblyMemberId,
                    "Assembly"
                )
            )
        }

        Log.d(
            "NY_MEMBER_DEBUG",
            "Retrieved ${representatives.size} representatives"
        )

        Log.d(
            "NY_MEMBER_DEBUG",
            "Final representatives: $representatives"
        )

        return representatives}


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

    fun parseNyStatewideBills(response: JsonObject): List<Bill> {
        val items = response
            .getAsJsonObject("result")
            ?.getAsJsonArray("items")
            ?: return emptyList()

        return items.mapNotNull { element ->
            if (!element.isJsonObject) {
                return@mapNotNull null
            }

            val bill = element.asJsonObject
            val status = bill.getAsJsonObject("status")

            Bill(
                billId = bill.get("basePrintNoStr")
                    ?.asString
                    ?.hashCode() ?: 0,

                number = bill.get("printNo")
                    ?.asString.orEmpty(),

                title = bill.get("title")
                    ?.asString.orEmpty(),

                description = bill.get("summary")
                    ?.asString.orEmpty(),

                lastAction = status
                    ?.get("statusDesc")
                    ?.asString.orEmpty(),

                lastActionDate = status
                    ?.get("actionDate")
                    ?.asString.orEmpty(),

                // NY has no status that matches the LegiScan
                // codes, so leave it empty. The adapter hides
                // the status chip when it is empty.
                status = "",

                source = "NY"
            )
        }
    }
    fun parseNySponsoredBills(response: JsonObject): List<Bill> {
        val items = response
            .getAsJsonObject("result")
            ?.getAsJsonArray("items")
            ?: return emptyList()

        return items.mapNotNull { item ->
            if (!item.isJsonObject) return@mapNotNull null

            val bill = item.asJsonObject
                .getAsJsonObject("result")
                ?: return@mapNotNull null

            val status = bill.getAsJsonObject("status")

            val billNumber = bill.get("printNo")
                ?.takeUnless { it.isJsonNull }
                ?.asString
                ?: "Unknown bill"

            val basePrintNo = bill.get("basePrintNoStr")
                ?.takeUnless { it.isJsonNull }
                ?.asString
                ?: billNumber

            Bill(
                billId = basePrintNo.hashCode(),
                number = billNumber,
                title = bill.get("title")
                    ?.takeUnless { it.isJsonNull }
                    ?.asString
                    ?: "Title unavailable",
                description = bill.get("summary")
                    ?.takeUnless { it.isJsonNull }
                    ?.asString
                    ?: "",
                lastAction = status?.get("statusDesc")
                    ?.takeUnless { it.isJsonNull }
                    ?.asString
                    ?: "Status unavailable",
                lastActionDate = status?.get("actionDate")
                    ?.takeUnless { it.isJsonNull }
                    ?.asString
                    ?: "",

                // Bills sponsored by the user's district
                // representatives are the "local" bills.
                isLocal = true,

                status = "",

                source = "NY"
            )
        }
    }

    suspend fun getDistrictSponsoredBills(
        representatives: List<Representative>,
        apiKey: String
    ): List<Bill> {
        val allBills = mutableListOf<Bill>()

        for (representative in representatives) {
            val response = ApiClient.nySenateApi.getBillsBySponsorInSession(
                sessionYear = 2025,
                apiKey = apiKey,
                term = "sponsor.member.shortName:${representative.shortName}"
            )

            val bills = parseNySponsoredBills(response)
            allBills.addAll(bills)

            Log.d(
                "NY_BILLS_DEBUG",
                "${representative.fullName}: added ${bills.size} bills"
            )
        }

        return allBills.distinctBy { it.number }
    }

    suspend fun getStatewideBills(apiKey: String, limit: Int = 10): List<Bill> {
        val response = ApiClient.nySenateApi.getStatewideBills(
            sessionYear = 2025,
            apiKey = apiKey,
            limit = limit
        )
        return parseNyStatewideBills(response)
    }

    suspend fun testStatewideBills(apiKey: String) {
        val response = ApiClient.nySenateApi.getStatewideBills(
            sessionYear = 2025,
            apiKey = apiKey,
            limit = 5
        )

        val items = response
            .getAsJsonObject("result")
            ?.getAsJsonArray("items")

        Log.d(
            "NY_STATEWIDE_DEBUG",
            "Total available: ${response.get("total")?.asInt}"
        )

        Log.d(
            "NY_STATEWIDE_DEBUG",
            "Retrieved: ${items?.size() ?: 0}"
        )

        if (items != null && items.size() > 0) {
            val firstBill = items[0].asJsonObject

            Log.d(
                "NY_STATEWIDE_DEBUG",
                "First bill keys: ${firstBill.keySet()}"
            )

            Log.d(
                "NY_STATEWIDE_DEBUG",
                "First bill: ${firstBill}"
            )
        }
    }

    suspend fun testSponsoredBills(
        representative: Representative,
        apiKey: String
    ) {
        val response = ApiClient.nySenateApi.getBillsBySponsorInSession(
            sessionYear = 2025,
            apiKey = apiKey,
            term = "sponsor.member.shortName:${representative.shortName}"
        )

        val result = response.getAsJsonObject("result")
        val items = result?.getAsJsonArray("items")
        val total = response.get("total")?.asInt ?: 0
        val bills = parseNySponsoredBills(response)

        Log.d(
            "NY_BILLS_DEBUG",
            "${representative.fullName}: ${items?.size() ?: 0} retrieved, $total total available"
        )


        bills.take(3).forEach { bill ->
            Log.d(
                "NY_BILLS_DEBUG",
                "${bill.number} | ${bill.title} | ${bill.lastAction}"
            )
        }
    }
}
