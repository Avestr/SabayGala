package com.example.sabaygala.models

/**
 * Model representing a trail hazard reported by the community.
 */
data class CommunityHazard(
    val id: String = "",
    val reporterId: String = "",
    val reporterName: String = "",
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val timestamp: Long = 0,
    val trailId: String = ""
)
