package com.example.legisly.network.census

import com.example.legisly.util.DistrictFormat
import com.google.gson.JsonObject
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * The data class capturing the districts a physical location falls in.
 * Each value is a raw Census GEOID such as "34015".
 */
data class DistrictTuple(
    val stateFips: String,
    val congressionalGeoid: String,
    val stateSenateGeoid: String,
    val stateHouseGeoid: String
) {
    fun asCacheKey(): String {
        return "$stateFips|$congressionalGeoid|$stateSenateGeoid|$stateHouseGeoid"
    }
}

interface CensusGeocoderService {

    @GET("geocoder/geographies/coordinates")
    suspend fun getGeographies(
        @Query("x") longitude: Double,
        @Query("y") latitude: Double,
        @Query("benchmark") benchmark: String = "Public_AR_Current",
        @Query("vintage") vintage: String = "Current_Current",
        @Query("format") format: String = "json"
    ): JsonObject
}

/**
 * Resolves a physical latitude/longitude into legislative districts
 * using the US Census Geocoder. The service is keyless and free.
 */
object CensusGeocoder {

    private val service: CensusGeocoderService = Retrofit.Builder()
        .baseUrl("https://geocoding.geo.census.gov/")
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(CensusGeocoderService::class.java)

    suspend fun resolveDistricts(
        latitude: Double,
        longitude: Double
    ): DistrictTuple {
        val response = service.getGeographies(
            longitude = longitude,
            latitude = latitude
        )

        val result = response.getAsJsonObject("result")
        val geographies = result?.getAsJsonObject("geographies")

        if (geographies == null) {
            return DistrictTuple("", "", "", "")
        }

        return DistrictTuple(
            stateFips = firstGeoidInLayer(geographies, "States"),
            congressionalGeoid = firstGeoidInLayer(
                geographies,
                "Congressional Districts"
            ),
            stateSenateGeoid = firstGeoidInLayer(
                geographies,
                "State Legislative Districts - Upper"
            ),
            stateHouseGeoid = firstGeoidInLayer(
                geographies,
                "State Legislative Districts - Lower"
            )
        )
    }

    /**
     * Layer names embed a vintage year (for example "2026 State
     * Legislative Districts - Upper"), so layers are matched by the
     * stable suffix instead of the full name.
     */
    private fun firstGeoidInLayer(
        geographies: JsonObject,
        layerSuffix: String
    ): String {
        for ((name, value) in geographies.entrySet()) {
            if (!name.endsWith(layerSuffix)) {
                continue
            }
            if (!value.isJsonArray || value.asJsonArray.size() == 0) {
                continue
            }
            val first = value.asJsonArray[0]
            if (first.isJsonObject) {
                val geoid = first.asJsonObject.get("GEOID")
                if (geoid != null && !geoid.isJsonNull) {
                    return geoid.asString
                }
            }
        }
        return ""
    }

    /**
     * Convenience wrapper returning the LegiScan-ready district
     * strings for the resolved location, or an empty list when
     * resolution failed.
     */
    suspend fun resolveLegiscanDistricts(
        latitude: Double,
        longitude: Double
    ): Pair<String, List<String>> {
        val tuple = resolveDistricts(latitude, longitude)

        if (tuple.stateFips.isBlank() ||
            tuple.stateSenateGeoid.isBlank() ||
            tuple.stateHouseGeoid.isBlank()
        ) {
            return Pair("", emptyList())
        }

        val state = DistrictFormat.stateAbbreviation(tuple.stateFips)
        if (state.isBlank()) {
            return Pair("", emptyList())
        }

        val districts = mutableListOf<String>()
        val senateDistrict = DistrictFormat.toLegiscanDistrict(
            tuple.stateSenateGeoid,
            "SD"
        )
        val houseDistrict = DistrictFormat.toLegiscanDistrict(
            tuple.stateHouseGeoid,
            "HD"
        )
        if (senateDistrict.isNotBlank()) {
            districts.add(senateDistrict)
        }
        if (houseDistrict.isNotBlank() && houseDistrict != senateDistrict) {
            districts.add(houseDistrict)
        }

        return Pair(state, districts)
    }
}
