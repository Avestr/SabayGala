package com.example.sabaygala

import android.media.RingtoneManager
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.sabaygala.adapters.AlertAdapter
import com.example.sabaygala.databinding.ActivityResponderDashboardBinding
import com.example.sabaygala.models.SosAlert
import com.google.firebase.database.*

/**
 * Dashboard for Responders (LGU/Rangers) to monitor SOS alerts in real-time.
 * Requirement: Responder SOS "Red Alert" System (Phase 2/6)
 */
class ResponderDashboardActivity : AppCompatActivity() {

    private lateinit var binding: ActivityResponderDashboardBinding
    private lateinit var database: DatabaseReference
    private lateinit var alertAdapter: AlertAdapter
    private var sosListener: ValueEventListener? = null
    private val activeAlerts = mutableListOf<SosAlert>()
    private var lastAlarmTime: Long = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityResponderDashboardBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.responderToolbar)
        supportActionBar?.title = "Bataan Rescue Command"

        // Initialize DB with explicit URL to avoid initialization errors
        database = FirebaseDatabase.getInstance("https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app/").reference
        
        setupAlertList()
        startListeningForSos()
    }

    private fun setupAlertList() {
        alertAdapter = AlertAdapter(
            activeAlerts,
            onLocateClick = { alert ->
                // Fixed: Use flat lat/lon from updated SosAlert model
                val latitude = alert.lat
                val longitude = alert.lon
                Log.d("ResponderDash", "Locating hiker: ${alert.userName} at $latitude, $longitude")
                Toast.makeText(this, "Locating ${alert.userName}...", Toast.LENGTH_SHORT).show()
            },
            onAcknowledgeClick = { alert ->
                acknowledgeAlert(alert)
            }
        )
        binding.alertRecyclerView.layoutManager = LinearLayoutManager(this)
        binding.alertRecyclerView.adapter = alertAdapter
    }

    private fun acknowledgeAlert(alert: SosAlert) {
        if (alert.userId.isEmpty()) return
        
        val alertRef = database.child("sos_alerts").child(alert.userId)
        val userAlertRef = database.child("user_alerts").child(alert.userId)
        
        val update = mapOf(
            "status" to "ACKNOWLEDGED",
            "responderId" to "Ranger_Bataan_01",
            "acknowledgedAt" to ServerValue.TIMESTAMP
        )

        alertRef.updateChildren(update).addOnSuccessListener {
            userAlertRef.setValue(mapOf(
                "message" to "Help is on the way! Bataan Rescue has acknowledged your SOS.",
                "type" to "ACK",
                "timestamp" to ServerValue.TIMESTAMP
            ))
            Toast.makeText(this, "Alert Acknowledged. Hiker notified.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun startListeningForSos() {
        // DETACH check: Ensure we don't attach multiple listeners
        sosListener?.let { database.child("sos_alerts").removeEventListener(it) }

        sosListener = database.child("sos_alerts").addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val newAlerts = mutableListOf<SosAlert>()
                for (alertSnap in snapshot.children) {
                    try {
                        val alert = alertSnap.getValue(SosAlert::class.java)
                        if (alert != null) {
                            newAlerts.add(alert)
                        }
                    } catch (e: Exception) {
                        Log.e("ResponderDash", "Error parsing SOS alert: ${e.message}")
                    }
                }

                // UI Update logic
                activeAlerts.clear()
                activeAlerts.addAll(newAlerts)
                
                if (activeAlerts.isNotEmpty()) {
                    binding.alertRecyclerView.visibility = View.VISIBLE
                    binding.emptyAlertsState.visibility = View.GONE
                    
                    // AUDIBLE ALARM: Check if there are unacknowledged alerts
                    if (activeAlerts.any { it.status.equals("PENDING", ignoreCase = true) }) {
                        playEmergencyAlarm()
                    }
                } else {
                    binding.alertRecyclerView.visibility = View.GONE
                    binding.emptyAlertsState.visibility = View.VISIBLE
                }
                
                alertAdapter.updateAlerts(activeAlerts)
                Log.d("ResponderDash", "Sync Complete. Active SOS Alerts: ${activeAlerts.size}")
            }

            override fun onCancelled(error: DatabaseError) {
                Log.e("ResponderDash", "Firebase Listener Broken: ${error.message}")
            }
        })
    }

    /**
     * Requirement: Red Alert Audible Notification
     * Plays the system alarm sound when a new SOS is received.
     */
    private fun playEmergencyAlarm() {
        val currentTime = System.currentTimeMillis()
        // Throttling: Don't scream every second if the location updates, but enough to be noticed (every 30s)
        if (currentTime - lastAlarmTime > 30000) {
            try {
                val notification = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                val r = RingtoneManager.getRingtone(applicationContext, notification)
                r.play()
                lastAlarmTime = currentTime
                Log.w("ResponderDash", "EMERGENCY ALARM TRIGGERED")
            } catch (e: Exception) {
                Log.e("ResponderDash", "Failed to play alarm: ${e.message}")
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        // DETACH LISTENER: Critical to prevent background battery drain and crashes
        sosListener?.let { 
            database.child("sos_alerts").removeEventListener(it) 
            Log.d("ResponderDash", "SOS Listener detached safely.")
        }
    }
}
