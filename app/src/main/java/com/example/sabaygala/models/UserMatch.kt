package com.sabaygala.app.models

data class UserMatch(
    val userId: String = "",
    val fullname: String = "",
    val lastMessage: String = "",
    val timestamp: Long = 0L
)
