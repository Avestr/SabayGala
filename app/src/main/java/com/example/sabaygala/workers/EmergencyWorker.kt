package com.example.sabaygala.workers

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.sabaygala.services.SmsDispatcher
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class EmergencyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val type = inputData.getString("type") ?: "EMERGENCY"
        val lat = inputData.getDouble("lat", 0.0)
        val lon = inputData.getDouble("lon", 0.0)
        val mapsLink = "https://maps.google.com/?q=$lat,$lon"
        
        val user = FirebaseAuth.getInstance().currentUser
        val userId = user?.uid ?: "anonymous"
        val userName = user?.displayName ?: "A Hiker"

        // Log to Firebase for LGU Web Dashboard
        val firebaseDb = FirebaseDatabase.getInstance("https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app/").reference
        
        val alertData = mapOf(
            "userId" to userId,
            "userName" to userName,
            "type" to type,
            "lat" to lat,
            "lon" to lon,
            "timestamp" to ServerValue.TIMESTAMP,
            "status" to "Pending"
        )
        
        try {
            // Push to Firebase
            firebaseDb.child("sos_alerts").child(userId).setValue(alertData).await()
            
            // Dispatch SMS to all registered responders from Firebase (/responders)
            val message = "🚨 SABAYGALA SOS!\nHiker: $userName\nIssue: $type\nLocation: $mapsLink"
            SmsDispatcher.dispatchSosToAllResponders(message)
            
            Result.success()
        } catch (e: Exception) {
            Log.e("EmergencyWorker", "SOS failed: ${e.message}")
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }
}
