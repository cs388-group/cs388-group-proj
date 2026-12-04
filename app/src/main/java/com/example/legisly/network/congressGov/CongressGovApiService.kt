package com.example.legisly.network.congressGov

import com.google.gson.JsonObject
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface CongressGovApiService {

    @GET("member/{stateCode}")
    suspend fun getMembersByState(
        @Path("stateCode") stateCode: String,
        @Query("api_key") apiKey: String,
        @Query("format") format: String = "json",
        @Query("currentMember") currentMember: Boolean = true,
        @Query("limit") limit: Int = 250
    ): JsonObject
}