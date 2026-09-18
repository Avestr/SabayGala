package com.example.sabaygala.models

data class Comment(
    val commentId: String = "",
    val userId: String = "",
    val userName: String = "",
    val profileImageUrl: String? = null,
    val text: String = "",
    val timestamp: Long = 0L
)
