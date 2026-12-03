package com.example.legisly.network.ny

import com.google.gson.JsonObject
import retrofit2.http.GET
import retrofit2.http.Query

interface CensusApiService {

    @GET("geographies/onelineaddress")
    suspend fun getDistricts(
        @Query("address") address: String,
        @Query("benchmark") benchmark: String = "Public_AR_Current",
        @Query("vintage") vintage: String = "Current_Current",
        @Query("format") format: String = "json"
    ): JsonObject

    // The Census geocoder does not accept a bare ZIP code as an
    // address, so ZIP lookups go through this coordinates endpoint
    // instead, using the latitude and longitude already returned
    // by the ZIP code API.
    @GET("geographies/coordinates")
    suspend fun getDistrictsByCoordinates(
        @Query("x") longitude: String,
        @Query("y") latitude: String,
        @Query("benchmark") benchmark: String = "Public_AR_Current",
        @Query("vintage") vintage: String = "Current_Current",
        @Query("format") format: String = "json"
    ): JsonObject
}