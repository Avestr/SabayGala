package com.example.sabaygala.algorithms

import com.example.sabaygala.models.HikerProfile
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Implementation of K-Nearest Neighbors (KNN) to find suitable hiking partners.
 * Updated with Feature Normalization to ensure balanced matching across different scales.
 */
class KNNMatcher {

    companion object {
        // WEIGHTS: Prioritize pace and destination for logistical compatibility
        private const val WEIGHT_SKILL = 3.0
        private const val WEIGHT_EXP = 2.0
        private const val WEIGHT_PACE = 4.0
        private const val WEIGHT_AGE = 0.5
        private const val WEIGHT_DAY_DIFF = 2.0
        private const val WEIGHT_CITY = 5.0
        private const val WEIGHT_DESTINATION = 25.0
        
        // NORMALIZATION CONSTANTS
        private const val MIN_AGE = 18.0
        private const val MAX_AGE = 70.0
        private const val MAX_EXP = 30.0
        private const val MIN_SKILL = 1.0
        private const val MAX_SKILL = 5.0
        private const val MIN_PACE = 1.0
        private const val MAX_PACE = 3.0
        private const val MAX_DAY_DIFF = 14.0 

        // Derived constant for match percentage
        private val MAX_POSSIBLE_DISTANCE = sqrt(
            WEIGHT_SKILL + WEIGHT_EXP + WEIGHT_PACE + WEIGHT_AGE + 
            WEIGHT_DAY_DIFF + WEIGHT_CITY + WEIGHT_DESTINATION
        )
    }

    /**
     * Calculates the "distance" (dissimilarity) between two hikers using normalized features.
     */
    private fun calculateDistance(h1: HikerProfile, h2: HikerProfile): Double {
        // 1. Categorical: Destination check (Binary)
        val destPenalty = if (h1.destination.isNotEmpty() && h2.destination.isNotEmpty() && 
            !h1.destination.equals(h2.destination, ignoreCase = true)) WEIGHT_DESTINATION else 0.0
        
        // 2. Timeline difference (Min-Max Normalized to 0-1)
        val rawDayDiff = abs(h1.timelineTimestamp - h2.timelineTimestamp).toDouble() / (1000 * 60 * 60 * 24)
        if (rawDayDiff > MAX_DAY_DIFF) return Double.MAX_VALUE 
        val dayDiffNorm = (rawDayDiff / MAX_DAY_DIFF).pow(2) * WEIGHT_DAY_DIFF

        // 3. Skill & Experience (Min-Max Normalized and Clamped)
        val s1 = ((h1.skillLevel - MIN_SKILL) / (MAX_SKILL - MIN_SKILL)).coerceIn(0.0, 1.0)
        val s2 = ((h2.skillLevel - MIN_SKILL) / (MAX_SKILL - MIN_SKILL)).coerceIn(0.0, 1.0)
        val skillDiff = (s1 - s2).pow(2) * WEIGHT_SKILL

        val e1 = (h1.experienceYears.toDouble() / MAX_EXP).coerceIn(0.0, 1.0)
        val e2 = (h2.experienceYears.toDouble() / MAX_EXP).coerceIn(0.0, 1.0)
        val expDiff = (e1 - e2).pow(2) * WEIGHT_EXP

        val p1 = ((h1.preferredPace - MIN_PACE) / (MAX_PACE - MIN_PACE)).coerceIn(0.0, 1.0)
        val p2 = ((h2.preferredPace - MIN_PACE) / (MAX_PACE - MIN_PACE)).coerceIn(0.0, 1.0)
        val paceDiff = (p1 - p2).pow(2) * WEIGHT_PACE
        
        // 4. Age difference (Normalized 18-70 range)
        val a1 = ((h1.age - MIN_AGE) / (MAX_AGE - MIN_AGE)).coerceIn(0.0, 1.0)
        val a2 = ((h2.age - MIN_AGE) / (MAX_AGE - MIN_AGE)).coerceIn(0.0, 1.0)
        val ageDiff = (a1 - a2).pow(2) * WEIGHT_AGE
        
        // 5. Location (city) similarity
        val cityScore = if (h1.city.equals(h2.city, ignoreCase = true) && h1.city != "Unknown") 0.0 else WEIGHT_CITY

        return sqrt(skillDiff + expDiff + paceDiff + ageDiff + cityScore + destPenalty + dayDiffNorm)
    }

    fun findMatches(currentUser: HikerProfile, candidates: List<HikerProfile>, k: Int = 10): List<Pair<HikerProfile, Int>> {
        return candidates
            .filter { it.userId != currentUser.userId }
            .map { it to calculateDistance(currentUser, it) }
            .filter { it.second != Double.MAX_VALUE }
            .sortedBy { it.second }
            .take(k)
            .map { pair ->
                val profile = pair.first
                val distance = pair.second
                profile to calculateMatchPercentage(distance)
            }
    }

    private fun calculateMatchPercentage(distance: Double): Int {
        if (distance == Double.MAX_VALUE) return 0
        // FIXED: Use dynamic normalization against MAX_POSSIBLE_DISTANCE for accurate percentage
        val score = ((1.0 - (distance / MAX_POSSIBLE_DISTANCE)) * 100).toInt()
        return score.coerceIn(0, 100)
    }
}
