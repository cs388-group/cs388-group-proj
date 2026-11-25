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
}