package com.example.legisly.util

/**
 * Converts US Census Geocoder GEOID values into the district label
 * formats LegiScan uses for its people records.
 *
 * Census GEOIDs for districts are built as: 2-digit state FIPS code
 * followed by a 3-digit district number (for example 34015 is New
 * Jersey's district 15). LegiScan labels the same district "SD-015"
 * for the upper chamber and "HD-015" for the lower chamber.
 */
object DistrictFormat {

    /**
     * Returns the LegiScan district string for a chamber given a
     * Census district GEOID. For example geoid 34015 with prefix
     * "SD" returns "SD-015".
     */
    fun toLegiscanDistrict(geoid: String, chamberPrefix: String): String {
        val districtNumber = geoid.takeLast(3).toIntOrNull() ?: 0
        if (districtNumber == 0) {
            return ""
        }
        return String.format("%s-%03d", chamberPrefix, districtNumber)
    }

    /**
     * Returns a human-readable label such as "Senate District 15"
     * or "Assembly District 15" for notification text.
     */
    fun toDisplayName(geoid: String, chamberPrefix: String): String {
        val districtNumber = geoid.takeLast(3).toIntOrNull() ?: 0
        if (districtNumber == 0) {
            return ""
        }
        val chamber = when (chamberPrefix) {
            "SD" -> "Senate"
            "HD" -> "Assembly"
            else -> chamberPrefix
        }
        return "$chamber District $districtNumber"
    }

    /**
     * Maps a 2-digit Census state FIPS code to the two-letter
     * abbreviation LegiScan expects in its state parameter.
     */
    fun stateAbbreviation(stateFips: String): String {
        val fipsToAbbreviation = mapOf(
            "01" to "AL", "02" to "AK", "04" to "AZ", "05" to "AR",
            "06" to "CA", "08" to "CO", "09" to "CT", "10" to "DE",
            "11" to "DC", "12" to "FL", "13" to "GA", "15" to "HI",
            "16" to "ID", "17" to "IL", "18" to "IN", "19" to "IA",
            "20" to "KS", "21" to "KY", "22" to "LA", "23" to "ME",
            "24" to "MD", "25" to "MA", "26" to "MI", "27" to "MN",
            "28" to "MS", "29" to "MO", "30" to "MT", "31" to "NE",
            "32" to "NV", "33" to "NH", "34" to "NJ", "35" to "NM",
            "36" to "NY", "37" to "NC", "38" to "ND", "39" to "OH",
            "40" to "OK", "41" to "OR", "42" to "PA", "44" to "RI",
            "45" to "SC", "46" to "SD", "47" to "TN", "48" to "TX",
            "49" to "UT", "50" to "VT", "51" to "VA", "53" to "WA",
            "54" to "WV", "55" to "WI", "56" to "WY"
        )
        return fipsToAbbreviation[stateFips] ?: ""
    }
}
