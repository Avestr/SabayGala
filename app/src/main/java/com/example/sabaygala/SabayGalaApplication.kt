package com.example.sabaygala

import android.app.Application
import android.util.Log
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.sabaygala.data.TrailDataSeeder
import com.example.sabaygala.workers.HazardCleanupWorker
import com.google.firebase.FirebaseApp
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * Main Application class for the SabayGala project.
 * Handles global initializations such as Firebase, database seeding, and background workers.
 */
class SabayGalaApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        Log.d("SabayGala", "Application: onCreate started")
        
        try {
            // Initialize Firebase explicitly to ensure all components are ready
            Log.d("SabayGala", "Application: Initializing Firebase")
            FirebaseApp.initializeApp(this)
            
            // NEW: Enable Firebase Offline Persistence
            // This allows the app to load data from local cache instantly while syncing
            val db = FirebaseDatabase.getInstance("https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app/")
            db.setPersistenceEnabled(true)
            
            Log.d("SabayGala", "Application: Firebase initialized with persistence")
            
            // Seed database if empty (Requirement: Pre-loaded Bataan trails)
            Log.d("SabayGala", "Application: Starting TrailDataSeeder")
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    TrailDataSeeder.seedIfEmpty(this@SabayGalaApplication)
                    Log.d("SabayGala", "Application: Seeding completed successfully")
                } catch (e: Exception) {
                    Log.e("SabayGala", "Application: Seeding failed: ${e.message}", e)
                }
            }

            // REQUIREMENT: Dynamic Hazard Expiration (Phase 5)
            // Schedule periodic cleanup of expired hazards every 6 hours
            Log.d("SabayGala", "Application: Scheduling Hazard Cleanup")
            scheduleHazardCleanup()
            Log.d("SabayGala", "Application: Hazard cleanup scheduled")

        } catch (e: Exception) {
            Log.e("SabayGala", "Application: Critical error in onCreate: ${e.message}", e)
        }
    }

    private fun scheduleHazardCleanup() {
        try {
            val cleanupRequest = PeriodicWorkRequestBuilder<HazardCleanupWorker>(6, TimeUnit.HOURS)
                .build()

            WorkManager.getInstance(this).enqueueUniquePeriodicWork(
                "HazardCleanupWork",
                ExistingPeriodicWorkPolicy.KEEP,
                cleanupRequest
            )
        } catch (e: Exception) {
            Log.e("SabayGala", "Application: Failed to schedule cleanup: ${e.message}")
        }
    }
}
