package com.example.sabaygala.services

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.sabaygala.MainActivity
import com.example.sabaygala.R
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener

/**
 * Receiver for geofencing events. 
 * Handles transitions like entering a geofenced area (checkpoints), 
 * updates hiker progress, and awards achievement badges.
 */
class GeofenceBroadcastReceiver : BroadcastReceiver() {

    private val DB_URL = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app"

    companion object {
        private val SUMMIT_BADGES = mapOf(
            "tarak_4" to "Tarak Peak Conqueror",
            "natib_4" to "Mount Natib Summit Master",
            "pantingan_3" to "Pantingan Peak Hero",
            "samat_2" to "Shrine of Valor Pilgrim",
            "traverse_2" to "Mariveles Peaks Pioneer",
            "traverse_3" to "Mariveles Peaks Pioneer"
        )
    }

    override fun onReceive(context: Context, intent: Intent) {
        val geofencingEvent = GeofencingEvent.fromIntent(intent) ?: return

        if (geofencingEvent.hasError()) {
            Log.e("GeofenceReceiver", "Error code: ${geofencingEvent.errorCode}")
            return
        }

        if (geofencingEvent.geofenceTransition == Geofence.GEOFENCE_TRANSITION_ENTER) {
            val triggeringGeofences = geofencingEvent.triggeringGeofences ?: return
            for (geofence in triggeringGeofences) {
                val checkpointId = geofence.requestId
                updateFirebaseCheckIn(checkpointId)
                checkAndAwardBadge(context, checkpointId)
                sendCheckpointNotification(context, checkpointId)
                logCheckpointActivity(checkpointId)
            }
        }
    }

    private fun updateFirebaseCheckIn(checkpointName: String) {
        val userId = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val db = FirebaseDatabase.getInstance(DB_URL).reference
        val now = System.currentTimeMillis()
        
        val checkInData = mapOf<String, Any>(
            "lastCheckpoint" to checkpointName,
            "lastCheckInTime" to now,
            "lastUpdate" to now,
            "lastHeartbeat" to now,
            "timestamp" to now,
            "status" to "ACTIVE",
            "online" to true,
            "isOnline" to true
        )
        
        db.child("hikers").child(userId).updateChildren(checkInData)
        db.child("active_hikes").child(userId).updateChildren(checkInData)
            .addOnSuccessListener { Log.d("GeofenceReceiver", "Checkpoint updated: $checkpointName") }
    }

    private fun checkAndAwardBadge(context: Context, checkpointId: String) {
        val badgeName = SUMMIT_BADGES[checkpointId] ?: return
        val userId = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val db = FirebaseDatabase.getInstance(DB_URL).reference
        
        // FIXED: Changed "users" to "hikers"
        val userAchievementsRef = db.child("hikers").child(userId).child("achievements")
        
        userAchievementsRef.addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val achievements = mutableListOf<String>()
                if (snapshot.exists()) {
                    snapshot.children.forEach { it.value?.toString()?.let { badge -> achievements.add(badge) } }
                }
                
                if (!achievements.contains(badgeName)) {
                    achievements.add(badgeName)
                    userAchievementsRef.setValue(achievements).addOnSuccessListener {
                        sendBadgeNotification(context, badgeName)
                    }
                }
            }
            override fun onCancelled(error: DatabaseError) {
                Log.e("GeofenceReceiver", "Badge check failed: ${error.message}")
            }
        })
    }

    private fun sendBadgeNotification(context: Context, badgeName: String) {
        val channelId = "achievement_channel"
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Achievements", NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 300, 200, 300)
            }
            notificationManager.createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_shield_24dp)
            .setContentTitle("🏆 New Achievement Unlocked!")
            .setContentText("Congratulations! You've earned the '$badgeName' badge.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVibrate(longArrayOf(0, 300, 200, 300))
            .setAutoCancel(true)
            .build()

        notificationManager.notify(badgeName.hashCode(), notification)
    }

    private fun sendCheckpointNotification(context: Context, checkpointId: String) {
        val channelId = "checkpoint_channel"
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Checkpoint Alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 300, 200, 300)
            }
            notificationManager.createNotificationChannel(channel)
        }

        val intent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_shield_24dp)
            .setContentTitle("🚩 Checkpoint Reached!")
            .setContentText("You've successfully reached $checkpointId.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVibrate(longArrayOf(0, 300, 200, 300))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(checkpointId.hashCode(), notification)
    }

    private fun logCheckpointActivity(checkpointId: String) {
        val userId = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val db = FirebaseDatabase.getInstance(DB_URL).reference
        val eventId = "event_${System.currentTimeMillis()}"
        val event = mapOf(
            "userId" to userId,
            "eventType" to "checkpoint_reached",
            "checkpointId" to checkpointId,
            "timestamp" to ServerValue.TIMESTAMP
        )
        db.child("user_activity").child(eventId).setValue(event)
    }
}
