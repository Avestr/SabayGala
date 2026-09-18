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

        if (unsyncedTrails.isEmpty()) return Result.success()

        val firebaseDb = FirebaseDatabase.getInstance("https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app/").reference

        try {
            for (trailWithNodes in unsyncedTrails) {
                val trailId = trailWithNodes.trail.id
                
                // Upload Trail Entity
                firebaseDb.child("trails").child(trailId).setValue(trailWithNodes.trail).await()
                
                // Upload Nodes
                firebaseDb.child("trail_nodes").child(trailId).setValue(trailWithNodes.nodes).await()
                
                // Mark as synced in local DB
                db.updateTrailSyncStatus(trailId, true)
            }
            return Result.success()
        } catch (e: Exception) {
            return Result.retry()
        }
    }
}
