
package com.example.legisly.network

import com.google.gson.JsonObject
import retrofit2.http.GET
import retrofit2.http.Path

interface ZipCodeApiService {

    @GET("us/{zipCode}")
    suspend fun getZipCodeInfo(
        @Path("zipCode") zipCode: String
    ): JsonObject
}
