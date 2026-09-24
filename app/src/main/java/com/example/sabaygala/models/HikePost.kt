package com.example.sabaygala.models

import com.google.firebase.database.Exclude
import com.google.firebase.database.IgnoreExtraProperties

@IgnoreExtraProperties
data class HikePost(
    val postId: String = "",
    val userId: String = "",
    val userName: String = "",
    val userAvatar: String? = null,
    val trailName: String = "",
    val trailLocation: String = "",
    val trailImageUrl: String? = null,
    val imageUrl: String? = null, 
    val hikeDate: String = "",
    val hikeTime: String = "",
    val difficulty: String = "Beginner",
    val description: String = "",
    val content: String = "", 
    val visibility: String = "public",
    val participants: Map<String, Boolean> = emptyMap(),
    val likes: Map<String, Boolean> = emptyMap(),
    val comments: Map<String, Any>? = emptyMap(),
    val timestamp: Any? = null,
    val distanceKm: Double = 0.0,
    val elevationGain: Int = 0,
    val durationMinutes: Long = 0L,
    val encodedPolyline: String = ""
) {
    // Firebase needs this no-arg constructor which is provided by default values above
    
    @Exclude
    fun getParticipantCount(): Int = participants.size
    
    @Exclude
    fun getLikeCount(): Int = likes.size
    
    @Exclude
    fun getCommentCount(): Int = comments?.size ?: 0
    
    @Exclude
    fun isUserJoined(uid: String): Boolean = participants.containsKey(uid)
    
    @Exclude
    fun isUserLiked(uid: String): Boolean = likes.containsKey(uid)

    @Exclude
    fun getDisplayContent(): String = if (content.isNotEmpty()) content else description

    @Exclude
    fun getDisplayImageUrl(): String? = imageUrl ?: trailImageUrl
    
    @Exclude
    fun getTimestampLong(): Long {
        return when (val t = timestamp) {
            is Long -> t
            is Double -> t.toLong()
            is Number -> t.toLong()
            is Map<*, *> -> (t["timestamp"] as? Long) ?: 0L
            else -> 0L
        }
    }
}
