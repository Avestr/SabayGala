package com.example.sabaygala.models

data class UserMatch(
    val userId: String = "",
    val fullname: String = "",
    val lastMessage: String = "",
    val timestamp: Long = 0L,
    val profileImageUrl: String? = null
)
