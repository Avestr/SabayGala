package com.example.sabaygala.workers

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.sabaygala.data.TrailDatabase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.tasks.await

class AdminTrailValidationWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private val db = TrailDatabase.getDatabase(applicationContext)
    private val firebaseDb = FirebaseDatabase.getInstance("https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app").reference
    private val auth = FirebaseAuth.getInstance()

    override suspend fun doWork(): Result {
        val trailId = inputData.getString("trailId") ?: return Result.failure()
        
        return try {
            val trailWithData = db.trailDao().getTrailWithNodesAndEdgesById(trailId) ?: return Result.failure()
            val user = auth.currentUser
            
            // Requirement: Critical Route Rule - Store as pending submission and pending_trails for admin dashboard
            val submissionRef = firebaseDb.child("trail_submissions").child(trailId)
            val pendingTrailRef = firebaseDb.child("pending_trails").child(trailId)
            
            val recordedPath = trailWithData.nodes.sortedBy { it.sequenceIndex }.map { node ->
                mapOf(
                    "latitude" to node.latitude,
                    "longitude" to node.longitude,
                    "timestamp" to node.timestamp,
                    "altitude" to node.elevation.toDouble(),
                    "sequenceIndex" to node.sequenceIndex
                )
            }

            val submission = mutableMapOf<String, Any>(
                "id" to trailId,
                "userId" to (user?.uid ?: "anonymous"),
                "userName" to (user?.displayName ?: "Anonymous Hiker"),
                "trailName" to trailWithData.trail.name,
                "name" to trailWithData.trail.name,
                "description" to trailWithData.trail.description,
                "status" to "PENDING",
                "submittedAt" to System.currentTimeMillis(),
                "updatedAt" to System.currentTimeMillis(),
                "distance" to trailWithData.trail.distanceKm,
                "distanceKm" to trailWithData.trail.distanceKm,
                "elevation" to trailWithData.trail.elevation,
                "elevationGain" to trailWithData.trail.elevation,
                "surfaceType" to trailWithData.trail.surfaceType,
                "hazards" to trailWithData.trail.hazards,
                "waterAccess" to trailWithData.trail.waterAccess,
                "isValidated" to false,
                "creatorId" to (user?.uid ?: "anonymous"),
                "creatorName" to (user?.displayName ?: "Anonymous Hiker"),
                "recordedPath" to recordedPath,
                "nodes" to recordedPath
            )
            
            submissionRef.setValue(submission).await()
            pendingTrailRef.setValue(submission).await()
            
            // Log Activity Event
            val eventId = "event_${System.currentTimeMillis()}"
            val event = mapOf(
                "userId" to (user?.uid ?: ""),
                "eventType" to "trail_submission_created",
                "submissionId" to trailId,
                "trailName" to trailWithData.trail.name,
                "timestamp" to System.currentTimeMillis(),
                "details" to "User submitted a recorded trail for administrator validation."
            )
            firebaseDb.child("user_activity").child(eventId).setValue(event)
            
            Log.d("AdminValidationWorker", "Trail $trailId submitted successfully as PENDING for admin review.")
            Result.success()
        } catch (e: Exception) {
            Log.e("AdminValidationWorker", "Upload failed: ${e.message}")
            Result.retry()
        }
    }
}
