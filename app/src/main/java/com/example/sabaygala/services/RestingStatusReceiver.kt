package com.example.sabaygala.services

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase

/**
 * Handles actions from the inactivity notification, specifically when the user 
 * clicks the "I am resting" button to suppress automatic responder SMS notifications.
 */
class RestingStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == "ACTION_CONFIRM_RESTING") {
            Log.d("RestingStatusReceiver", "User confirmed they are resting. Suppressing SMS alert.")
            
            // Dismiss the notification prompt
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.cancel(1001) // Unique prompt ID

            val currentUserId = FirebaseAuth.getInstance().currentUser?.uid ?: return
            val database = FirebaseDatabase.getInstance("https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app").reference

            val now = System.currentTimeMillis()
            val updates = mapOf<String, Any>(
                "isResting" to true,
                "status" to "RESTING",
                "online" to true,
                "isOnline" to true,
                "lastUpdate" to now,
                "lastHeartbeat" to now,
                "timestamp" to now
            )

            // Update Firebase to mark user as safely resting
            database.child("active_hikes").child(currentUserId).updateChildren(updates)
            database.child("hikers").child(currentUserId).updateChildren(updates)
        }
    }
}
