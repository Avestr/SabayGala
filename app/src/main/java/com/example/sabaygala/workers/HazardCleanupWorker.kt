package com.example.sabaygala.workers

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.sabaygala.data.TrailDatabase
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Worker that periodically clears expired hazards from the local and remote database.
 * Requirement: Dynamic Hazard Expiration (Phase 5)
 * Hazards older than 48 hours are reset to ensure trail data accuracy.
 */
class HazardCleanupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val dao = TrailDatabase.getDatabase(applicationContext).trailDao()
            val firebaseDb = FirebaseDatabase.getInstance("https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app/").reference
            
            // 48 hours in milliseconds
            val expirationThreshold = 48 * 60 * 60 * 1000L
            val thresholdTime = System.currentTimeMillis() - expirationThreshold
            
            Log.d("HazardCleanupWorker", "Checking for hazards older than $thresholdTime")

            // 1. Identify hazards that are about to expire to sync with Firebase
            val allEdges = dao.getAllEdges()
            val expiredEdges = allEdges.filter { 
                it.hazardMultiplier > 1.0 && it.lastHazardUpdate != 0L && it.lastHazardUpdate < thresholdTime 
            }

            for (edge in expiredEdges) {
                try {
                    val trailId = dao.getTrailIdForEdge(edge.startNodeId, edge.endNodeId)
                    if (trailId != null) {
                        // Reset hazard in Firebase for the entire community
                        val edgesSnapshot = firebaseDb.child("trails").child(trailId).child("edges").get().await()
                        for (edgeSnap in edgesSnapshot.children) {
                            val sId = edgeSnap.child("startNodeId").value?.toString()
                            val eId = edgeSnap.child("endNodeId").value?.toString()
                            
                            if (sId == edge.startNodeId && eId == edge.endNodeId) {
                                edgeSnap.ref.child("hazardMultiplier").setValue(1.0)
                                edgeSnap.ref.child("lastHazardUpdate").setValue(0)
                                break
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.e("HazardCleanupWorker", "Failed to sync expired hazard to Firebase: ${e.message}")
                }
            }

            // 2. Clear locally in Room
            dao.expireOldHazards(thresholdTime)
            
            Result.success()
        } catch (e: Exception) {
            Log.e("HazardCleanupWorker", "Failed to cleanup hazards: ${e.message}")
            Result.retry()
        }
    }
}
