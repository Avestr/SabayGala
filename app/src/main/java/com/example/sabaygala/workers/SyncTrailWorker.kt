package com.example.sabaygala.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.sabaygala.data.TrailDatabase
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.tasks.await

class SyncTrailWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val db = TrailDatabase.getDatabase(applicationContext).trailDao()
        val unsyncedTrails = db.getUnsyncedTrails()
        val unvalidatedTrails = db.getUnvalidatedTrails()

        val firebaseDb = FirebaseDatabase.getInstance("https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app/").reference

        try {
            // 1. Sync unsynced trails to main 'trails' and 'trail_nodes'
            for (trailWithNodes in unsyncedTrails) {
                val trailId = trailWithNodes.trail.id
                
                // Upload Trail Entity
                firebaseDb.child("trails").child(trailId).setValue(trailWithNodes.trail).await()
                
                // Upload Nodes
                firebaseDb.child("trail_nodes").child(trailId).setValue(trailWithNodes.nodes).await()
                
                // Mark as synced in local DB
                db.updateTrailSyncStatus(trailId, true)
            }

            // 2. Sync all unvalidated (user-recorded) trails to 'pending_trails' and 'trail_submissions' for Web Admin Dashboard
            for (trailWithNodes in unvalidatedTrails) {
                val trailId = trailWithNodes.trail.id
                val recordedPath = trailWithNodes.nodes.sortedBy { it.sequenceIndex }.map { node ->
                    mapOf(
                        "latitude" to node.latitude,
                        "longitude" to node.longitude,
                        "timestamp" to node.timestamp,
                        "altitude" to node.elevation.toDouble(),
                        "sequenceIndex" to node.sequenceIndex
                    )
                }

                val submissionMap = mutableMapOf<String, Any>(
                    "id" to trailId,
                    "userId" to (trailWithNodes.trail.creatorId ?: "anonymous"),
                    "userName" to "Hiker",
                    "creatorId" to (trailWithNodes.trail.creatorId ?: "anonymous"),
                    "creatorName" to "Hiker",
                    "trailName" to trailWithNodes.trail.name,
                    "name" to trailWithNodes.trail.name,
                    "description" to trailWithNodes.trail.description,
                    "status" to "PENDING",
                    "submittedAt" to System.currentTimeMillis(),
                    "createdAt" to System.currentTimeMillis(),
                    "updatedAt" to System.currentTimeMillis(),
                    "distance" to trailWithNodes.trail.distanceKm,
                    "distanceKm" to trailWithNodes.trail.distanceKm,
                    "elevation" to trailWithNodes.trail.elevation,
                    "elevationGain" to trailWithNodes.trail.elevation,
                    "surfaceType" to trailWithNodes.trail.surfaceType,
                    "hazards" to trailWithNodes.trail.hazards,
                    "waterAccess" to trailWithNodes.trail.waterAccess,
                    "isValidated" to false,
                    "recordedPath" to recordedPath,
                    "nodes" to recordedPath
                )

                firebaseDb.child("pending_trails").child(trailId).setValue(submissionMap).await()
                firebaseDb.child("trail_submissions").child(trailId).setValue(submissionMap).await()
            }

            return Result.success()
        } catch (e: Exception) {
            return Result.retry()
        }
    }
}
