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
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue

class GeofenceBroadcastReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val geofencingEvent = GeofencingEvent.fromIntent(intent) ?: return

        if (geofencingEvent.hasError()) {
            Log.e("GeofenceReceiver", "Error code: ${geofencingEvent.errorCode}")
            return
        }

        val transitionType = geofencingEvent.geofenceTransition

        if (transitionType == Geofence.GEOFENCE_TRANSITION_ENTER) {
            val triggeringGeofences = geofencingEvent.triggeringGeofences ?: return
            
            for (geofence in triggeringGeofences) {
                val checkpointId = geofence.requestId
                Log.d("GeofenceReceiver", "Hiker entered Checkpoint: $checkpointId")
                
                updateFirebaseCheckIn(checkpointId)
                sendCheckpointNotification(context, checkpointId)
            }
        }
    }

    private fun updateFirebaseCheckIn(checkpointId: String) {
        val userId = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val db = FirebaseDatabase.getInstance("https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app/").reference
        
        val checkInData = mapOf(
            "lastCheckpointId" to checkpointId,
            "lastCheckInTime" to ServerValue.TIMESTAMP,
            "status" to "safe"
        )
        
        db.child("active_hikes").child(userId).updateChildren(checkInData)
    }

    private fun sendCheckpointNotification(context: Context, checkpointId: String) {
        val channelId = "checkpoint_channel"
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Checkpoint Alerts", NotificationManager.IMPORTANCE_DEFAULT)
            notificationManager.createNotificationChannel(channel)
        }

        val intent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_shield_24dp)
            .setContentTitle("Checkpoint Reached!")
            .setContentText("You have successfully reached a checkpoint. Your progress has been updated.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(checkpointId.hashCode(), notification)
    }
}
