package com.example.legisly.network.ny

import com.google.gson.JsonObject
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface NySenateApiService {
    @GET("bills/{sessionYear}")
    suspend fun getStatewideBills(
        @Path("sessionYear") sessionYear: Int,
        @Query("key") apiKey: String,
        @Query("limit") limit: Int = 1000,
        @Query("offset") offset: Int = 1,
        @Query("sort") sort: String = "publishedDateTime:DESC"
    ): JsonObject

    @GET("bills/{sessionYear}/{printNo}")
    suspend fun getBillDetails(
        @Path("sessionYear") sessionYear: Int,
        @Path("printNo") printNo: String,
        @Query("key") apiKey: String
    ): JsonObject

    @GET("members/{sessionYear}/senate")
    suspend fun getSenateMembers(
        @Path("sessionYear") sessionYear: Int,
        @Query("key") apiKey: String,
        @Query("limit") limit: Int = 1000,
        @Query("full") full: Boolean = true
    ): JsonObject

    @GET("members/{sessionYear}/assembly")
    suspend fun getAssemblyMembers(
        @Path("sessionYear") sessionYear: Int,
        @Query("key") apiKey: String,
        @Query("limit") limit: Int = 1000,
        @Query("full") full: Boolean = true
    ): JsonObject

    @GET("bills/search")
    suspend fun getBillsBySponsor(
        @Query("key") apiKey: String,
        @Query("term") term: String,
        @Query("limit") limit: Int = 100
    ): JsonObject

    @GET("members/{sessionYear}/{memberId}")
    suspend fun getMemberDetails(
        @Path("sessionYear") sessionYear: Int,
        @Path("memberId") memberId: Int,
        @Query("key") apiKey: String
    ): JsonObject

    @GET("bills/{sessionYear}/search")
    suspend fun getBillsBySponsorInSession(
        @Path("sessionYear") sessionYear: Int,
        @Query("key") apiKey: String,
        @Query("term") term: String,
        @Query("limit") limit: Int = 1000
    ): JsonObject
}
