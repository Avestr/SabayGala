package com.example.sabaygala.algorithms

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Data structure for a Hiker Profile used in KNN matching.
 */
data class HikerProfile(
    val userId: String,
    val fullname: String,
    val skillLevel: Int, // 1 (Beginner) to 5 (Expert)
    val experienceYears: Int,
    val preferredPace: Int, // 1 (Slow) to 3 (Fast)
    val destination: String,
    val timelineTimestamp: Long, // The date they plan to hike
    val gender: String = "Unknown",
    val age: Int = 0,
    val city: String = "Unknown",
    val profileImageUrl: String? = null,
    val bio: String? = null,
    val interests: List<String>? = null
)

/**
 * Implementation of K-Nearest Neighbors (KNN) to find suitable hiking partners.
 */
class KNNMatcher {

    /**
     * Calculates the "distance" (dissimilarity) between two hikers.
     * Lower distance means better match.
     */
    private fun calculateDistance(h1: HikerProfile, h2: HikerProfile): Double {
        // Loosen destination check: Different destinations add a penalty instead of immediate exclusion
        val destPenalty = if (h1.destination.isNotEmpty() && h2.destination.isNotEmpty() && h1.destination != h2.destination) 25.0 else 0.0
        
        // Timeline difference in days - loosen to 14 days
        val dayDiff = abs(h1.timelineTimestamp - h2.timelineTimestamp).toDouble() / (1000 * 60 * 60 * 24)
        if (dayDiff > 14) return Double.MAX_VALUE 

        // Euclidean distance for skill set features
        val skillDiff = (h1.skillLevel - h2.skillLevel).toDouble().pow(2)
        val expDiff = (h1.experienceYears - h2.experienceYears).toDouble().pow(2)
        val paceDiff = (h1.preferredPace - h2.preferredPace).toDouble().pow(2)
        
        // Age difference
        val ageDiff = (h1.age - h2.age).toDouble().pow(2)
        
        // Location (city) similarity
        val cityScore = if (h1.city == h2.city && h1.city != "Unknown") 0.0 else 5.0

        return sqrt(skillDiff + expDiff + paceDiff + ageDiff + cityScore + destPenalty + (dayDiff * 1.5))
    }

    /**
     * Finds the top K matches for a given user from a list of candidates.
     */
    fun findMatches(currentUser: HikerProfile, candidates: List<HikerProfile>, k: Int = 10): List<HikerProfile> {
        return candidates
            .filter { it.userId != currentUser.userId }
            .map { it to calculateDistance(currentUser, it) }
            .filter { it.second != Double.MAX_VALUE }
            .sortedBy { it.second }
            .take(k)
            .map { it.first }
    }
}
