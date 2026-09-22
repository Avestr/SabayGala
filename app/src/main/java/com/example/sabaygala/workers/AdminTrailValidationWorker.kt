package com.example.sabaygala.workers

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.sabaygala.data.TrailDatabase
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.tasks.await

class AdminTrailValidationWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private val db = TrailDatabase.getDatabase(applicationContext)
    private val firebaseDb = FirebaseDatabase.getInstance("https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app").reference

    override suspend fun doWork(): Result {
        val trailId = inputData.getString("trailId") ?: return Result.failure()
        
        return try {
            val trailWithData = db.trailDao().getTrailWithNodesAndEdgesById(trailId) ?: return Result.failure()
            
            // Push to Firebase for Admin Review
            val pendingRef = firebaseDb.child("pending_trails").child(trailId)
            
            val data = mutableMapOf<String, Any>(
                "trail" to trailWithData.trail,
                "nodes" to trailWithData.nodes,
                "edges" to trailWithData.edges,
                "submittedAt" to System.currentTimeMillis()
            )
            
            pendingRef.setValue(data).await()
            
            Log.d("AdminValidationWorker", "Trail $trailId submitted successfully for validation.")
            Result.success()
        } catch (e: Exception) {
            Log.e("AdminValidationWorker", "Upload failed: ${e.message}")
            Result.retry()
        }
    }
}
