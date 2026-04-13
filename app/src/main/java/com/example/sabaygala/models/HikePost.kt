package com.example.sabaygala.models

import com.google.firebase.database.Exclude
import com.google.firebase.database.ServerValue

data class HikePost(
    val postId: String = "",
    val userId: String = "",
    val userName: String = "",
    val userAvatar: String? = null,
    val trailName: String = "",
    val trailLocation: String = "",
    val trailImageUrl: String? = null,
    val imageUrl: String? = null, // Support both names if needed during transition
    val hikeDate: String = "",
    val hikeTime: String = "",
    val difficulty: String = "Beginner",
    val description: String = "",
    val content: String = "", // User's requested field name
    val participants: Map<String, Boolean> = emptyMap(),
    val likes: Map<String, Boolean> = emptyMap(),
    val comments: Map<String, Any>? = emptyMap(),
    val timestamp: Any = System.currentTimeMillis()
) {
    @Exclude
    fun getParticipantCount(): Int = participants.size
    
    @Exclude
    fun getLikeCount(): Int = likes.size
    
    @Exclude
    fun getCommentCount(): Int = comments?.size ?: 0
    
    @Exclude
    fun isUserJoined(userId: String): Boolean = participants.containsKey(userId)
    
    @Exclude
    fun isUserLiked(userId: String): Boolean = likes.containsKey(userId)

    @Exclude
    fun getDisplayContent(): String = if (content.isNotEmpty()) content else description

    @Exclude
    fun getDisplayImageUrl(): String? = imageUrl ?: trailImageUrl
    
    @Exclude
    fun getTimestampLong(): Long {
        return if (timestamp is Long) timestamp else 0L
    }
}