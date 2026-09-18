package com.example.sabaygala.models

import com.google.firebase.database.IgnoreExtraProperties

/**
 * Model representing an emergency SOS alert triggered by a hiker.
 * Flat structure to match Firebase Realtime Database schema.
 */
@IgnoreExtraProperties
data class SosAlert(
    val userId: String = "",
    val userName: String = "Unknown Hiker",
    val type: String = "EMERGENCY",
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val timestamp: Long = 0,
    val status: String = "Pending"
)
