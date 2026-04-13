package com.example.sabaygala.models

data class Post(
    val postId: String = "",
    val userId: String = "",
    val userName: String = "",
    val userAvatarUrl: String = "",
    val text: String = "",
    val imageUrl: String = "",
    val timestamp: Long = 0L,
    val likeCount: Int = 0,
    val difficulty: String = "Beginner",
    val trailName: String = "",
    val trailLocation: String = "",
    val participantsCount: Int = 0,
    val participantsAvatars: List<String> = emptyList()
)