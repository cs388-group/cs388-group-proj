package com.example.legisly.models

data class Representative(
    val memberId: Int,
    val fullName: String,
    val shortName: String,
    val chamber: String,
    val districtCode: String,
    val email: String?,
    val imageName: String?,
    val imageUrl: String? = null
)