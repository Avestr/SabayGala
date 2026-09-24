package com.example.sabaygala

import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.tasks.await
import timber.log.Timber

object GoogleProfileHelper {
    
    suspend fun createMinimalProfile(
        userId: String,
        email: String,
        fullname: String,
        phone: String,
        emergencyName: String,
        emergencyPhone: String,
        photoUrl: String? = null
    ): Boolean {
        return try {
            val database = FirebaseDatabase.getInstance(
                "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app"
            ).reference
            
            val profile = mapOf<String, Any>(
                "fullname" to fullname,
                "email" to email,
                "phone" to phone,
                "birthdate" to "1990-01-01",
                "age" to 34,
                "gender" to "any",
                "emergencyContactName" to emergencyName,
                "emergencyContactPhone" to emergencyPhone,
                "locationFrom" to "",
                "destination" to "Mount Tarak Ridge",
                "skillLevel" to "beginner",
                "role" to "hiker",
                "userId" to userId,
                "profileImageUrl" to (photoUrl ?: "")
            )
            
            database.child("hikers")
                .child(userId)
                .setValue(profile)
                .await()
            
            Timber.d("Minimal profile created successfully for $userId")
            true
        } catch (e: Exception) {
            Timber.e(e, "Failed to create minimal profile")
            false
        }
    }
}
