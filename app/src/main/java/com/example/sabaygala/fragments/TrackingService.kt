package com.example.sabaygala.fragments

import android.R
import android.app.*
import android.content.Intent
import android.location.Location
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.google.android.gms.location.*

class TrackingService : Service() {

    private lateinit var fusedLocationClient: FusedLocationProviderClient

    override fun onCreate() {
        super.onCreate()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        startForegroundService()
    }

    private fun startForegroundService() {
        val channelId = "tracking_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel =
                NotificationChannel(channelId, "Hike Tracking", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("SabayGala is Active")
            .setContentText("Tracking your hike in the background...")
            .setSmallIcon(R.drawable.ic_menu_mylocation)
            .build()

        startForeground(1, notification)
        requestLocationUpdates()
    }

    private fun requestLocationUpdates() {
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5000).build()
        // Note: In a real app, you'd send these locations back to the Fragment via a Broadcast or Shared ViewModel
        fusedLocationClient.requestLocationUpdates(request, object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                // Background logic here (e.g., save to local DB)
            }
        }, mainLooper)
    }

    override fun onBind(intent: Intent?): IBinder? = null
}