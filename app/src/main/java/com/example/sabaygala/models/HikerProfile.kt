package com.example.sabaygala.models

data class HikerProfile(
    val userId: String = "",
    val fullname: String = "",
    val skillLevel: Int = 1,
    val experienceYears: Int = 0,
    val preferredPace: Int = 1,
    val destination: String = "",
    val timelineTimestamp: Long = 0L,
    val gender: String = "",
    val age: Int = 0,
    val city: String = "",
    val profileImageUrl: String? = null,
    val bio: String? = null,
    val interests: List<String>? = null,
    val achievements: List<String>? = null // List of earned badge IDs or names
)
