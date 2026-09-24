package com.example.sabaygala

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.setupWithNavController
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.sabaygala.data.TrailRepository
import com.example.sabaygala.workers.SyncTrailWorker
import com.example.sabaygala.databinding.ActivityMainBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var navController: NavController
    private var alertListener: ValueEventListener? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.d("SabayGala", "Step 1: Entered onCreate")

        try {
            // Firebase Auth check
            val auth = FirebaseAuth.getInstance()
            val currentUser = auth.currentUser
            Log.d("SabayGala", "Step 1.1: Firebase Auth check done")
            
            if (currentUser == null) {
                Log.d("SabayGala", "Step 1.2: User not logged in, redirecting to LoginActivity")
                startActivity(Intent(this, LoginActivity::class.java))
                finish()
                return
            }

            // View Binding
            Log.d("SabayGala", "Step 2: Starting View Binding")
            binding = ActivityMainBinding.inflate(layoutInflater)
            setContentView(binding.root)
            Log.d("SabayGala", "Step 2: View Binding done")

            // Navigation
            Log.d("SabayGala", "Step 3: Initializing Navigation")
            initializeNavigation()
            Log.d("SabayGala", "Step 3: Navigation done")

            // App Sync
            Log.d("SabayGala", "Step 4: Triggering App Sync")
            triggerAppSync()
            Log.d("SabayGala", "Step 4: App Sync triggered")

            // Broadcast Alerts
            Log.d("SabayGala", "Step 5: Setting up Broadcast Alert Listener")
            setupBroadcastAlertListener()
            Log.d("SabayGala", "Step 5: Broadcast Alert Listener done")

            // Check for any intent extras if needed
            Log.d("SabayGala", "Step 6: Intent processing done")

        } catch (e: Exception) {
            Log.e("MainActivity", "Startup Crash in onCreate", e)
            Toast.makeText(this, "Application error during startup: ${e.message}", Toast.LENGTH_LONG).show()
            // Optionally, we could finish() here if the state is unrecoverable
        }
    }

    private fun initializeNavigation() {
        try {
            val navHostFragment = supportFragmentManager
                .findFragmentById(R.id.fragment_container) as? NavHostFragment
            
            if (navHostFragment == null) {
                Log.e("SabayGala", "Navigation Error: Fragment container not found or not a NavHostFragment")
                return
            }
            
            navController = navHostFragment.navController

            if (::binding.isInitialized) {
                binding.bottomNav.setupWithNavController(navController)
                binding.bottomNav.itemIconTintList = null
            } else {
                Log.e("SabayGala", "initializeNavigation: binding not initialized")
            }
        } catch (e: Exception) {
            Log.e("SabayGala", "initializeNavigation failed", e)
        }
    }

    private fun triggerAppSync() {
        try {
            val repository = TrailRepository(this)
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    repository.syncTrailsFromRemote()
                } catch (e: Exception) {
                    Log.e("SabayGala", "Sync failed: ${e.message}")
                }
            }
            val syncWork = OneTimeWorkRequestBuilder<SyncTrailWorker>().build()
            WorkManager.getInstance(this).enqueue(syncWork)
        } catch (e: Exception) {
            Log.e("SabayGala", "triggerAppSync failed", e)
        }
    }

    private fun setupBroadcastAlertListener() {
        try {
            val user = FirebaseAuth.getInstance().currentUser
            if (user == null) {
                Log.w("SabayGala", "setupBroadcastAlertListener: No user authenticated")
                return
            }
            val userId = user.uid
            val databaseUrl = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app/"
            val alertRef = FirebaseDatabase.getInstance(databaseUrl)
                .reference.child("user_alerts").child(userId)

            alertListener = alertRef.addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    try {
                        if (!snapshot.exists()) return
                        
                        val title = snapshot.child("title").value?.toString() ?: "Trail Alert"
                        val message = snapshot.child("message").value?.toString() ?: ""
                        
                        if (message.isNotEmpty()) {
                            showSafetyDialog(title, message)
                            // Clear the alert after showing so it doesn't pop up again
                            alertRef.removeValue()
                        }
                    } catch (e: Exception) {
                        Log.e("SabayGala", "Error in alert listener onDataChange", e)
                    }
                }
                override fun onCancelled(error: DatabaseError) {
                    Log.e("SabayGala", "Alert listener cancelled: ${error.message}")
                }
            })
        } catch (e: Exception) {
            Log.e("SabayGala", "setupBroadcastAlertListener failed", e)
        }
    }

    private fun showSafetyDialog(title: String, message: String) {
        if (isFinishing || isDestroyed) return
        try {
            AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("OK", null)
                .setIcon(R.drawable.ic_hazard_warning)
                .show()
        } catch (e: Exception) {
            Log.e("SabayGala", "showSafetyDialog failed", e)
        }
    }

    fun navigateToMap(trailId: String?) {
        try {
            if (::navController.isInitialized) {
                val bundle = Bundle().apply { putString("trailId", trailId) }
                navController.navigate(R.id.nav_map, bundle)
            } else {
                Log.e("SabayGala", "navigateToMap failed: navController not initialized")
            }
        } catch (e: Exception) {
            Log.e("SabayGala", "navigateToMap failed", e)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            alertListener?.let {
                val user = FirebaseAuth.getInstance().currentUser
                if (user != null) {
                    val userId = user.uid
                    val databaseUrl = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app/"
                    FirebaseDatabase.getInstance(databaseUrl).reference
                        .child("user_alerts").child(userId).removeEventListener(it)
                }
            }
        } catch (e: Exception) {
            Log.e("SabayGala", "onDestroy cleanup failed", e)
        }
    }
}
