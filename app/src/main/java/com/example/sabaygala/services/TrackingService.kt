package com.example.sabaygala.services

import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.Intent
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.*
import com.example.sabaygala.MainActivity
import com.example.sabaygala.R
import com.example.sabaygala.algorithms.DijkstraAlgorithm
import com.example.sabaygala.data.TrailDatabase
import com.example.sabaygala.models.TrailNode
import com.google.android.gms.location.*
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.*
import java.util.concurrent.TimeUnit

class TrackingService : Service() {

    private lateinit var fusedLocationProviderClient: FusedLocationProviderClient
    private lateinit var geofencingClient: GeofencingClient
    private lateinit var locationCallback: LocationCallback
    private val DB_URL = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app/"
    private val database = FirebaseDatabase.getInstance(DB_URL).reference
    private val auth = FirebaseAuth.getInstance()
    
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var currentPath: List<TrailNode> = emptyList()
    private val deviationThresholdMeters = 50.0 
    
    // Inactivity Tracking
    private var lastLocation: Location? = null
    private var lastMovementTime = System.currentTimeMillis()
    private val inactivityThresholdMillis = 15 * 60 * 1000 // 15 minutes
    private val movementMinDistance = 5.0 // 5 meters

    companion object {
        const val CHANNEL_ID = "tracking_channel"
        const val NOTIFICATION_ID = 1
        var isTracking = false
    }

    override fun onCreate() {
        super.onCreate()
        fusedLocationProviderClient = LocationServices.getFusedLocationProviderClient(this)
        geofencingClient = LocationServices.getGeofencingClient(this)

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                super.onLocationResult(locationResult)
                locationResult.lastLocation?.let { location ->
                    updateLocationInFirebase(location)
                    checkRouteDeviation(location)
                    checkInactivity(location)
                }
            }
        }
        
        loadActiveTrail()
        scheduleSmsWorker()
    }

    private fun loadActiveTrail() {
        serviceScope.launch {
            val db = TrailDatabase.getDatabase(applicationContext).trailDao()
            val nodes = db.getAllNodes().map { TrailNode(it.id, it.name, it.latitude, it.longitude, it.isCheckpoint, it.description) }
            val edges = db.getAllEdges().map { com.example.sabaygala.models.TrailEdge(it.startNodeId, it.endNodeId, it.distanceMeters, it.difficultyMultiplier) }
            
            if (nodes.isNotEmpty() && edges.isNotEmpty()) {
                val algorithm = DijkstraAlgorithm(nodes, edges)
                currentPath = algorithm.findPath(nodes.first().id, nodes.last().id)
                setupGeofences(nodes.filter { it.isCheckpoint })
            }
        }
    }

    private fun scheduleSmsWorker() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val smsWorkRequest = PeriodicWorkRequestBuilder<SmsWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "SmsWorker",
            ExistingPeriodicWorkPolicy.KEEP,
            smsWorkRequest
        )
    }

    @SuppressLint("MissingPermission")
    private fun setupGeofences(checkpoints: List<TrailNode>) {
        if (checkpoints.isEmpty()) return

        val geofenceList = checkpoints.map {
            Geofence.Builder()
                .setRequestId(it.id)
                .setCircularRegion(it.latitude, it.longitude, 30f) 
                .setExpirationDuration(Geofence.NEVER_EXPIRE)
                .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER)
                .build()
        }

        val geofencingRequest = GeofencingRequest.Builder()
            .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
            .addGeofences(geofenceList)
            .build()

        val intent = Intent(this, GeofenceBroadcastReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )

        geofencingClient.addGeofences(geofencingRequest, pendingIntent).run {
            addOnSuccessListener { Log.d("TrackingService", "Geofences added successfully") }
            addOnFailureListener { Log.e("TrackingService", "Failed to add geofences: ${it.message}") }
        }
    }

    private fun checkRouteDeviation(currentLocation: Location) {
        if (currentPath.isEmpty()) return

        var minDistance = Double.MAX_VALUE
        for (node in currentPath) {
            val results = FloatArray(1)
            Location.distanceBetween(currentLocation.latitude, currentLocation.longitude, node.latitude, node.longitude, results)
            if (results[0] < minDistance) {
                minDistance = results[0].toDouble()
            }
        }

        if (minDistance > deviationThresholdMeters) {
            sendSafetyAlert("Route Deviation Detected! Please stay on the trail.")
        }
    }

    private fun checkInactivity(currentLocation: Location) {
        if (lastLocation == null) {
            lastLocation = currentLocation
            lastMovementTime = System.currentTimeMillis()
            return
        }

        val distance = currentLocation.distanceTo(lastLocation!!)
        if (distance > movementMinDistance) {
            lastLocation = currentLocation
            lastMovementTime = System.currentTimeMillis()
        } else {
            val elapsed = System.currentTimeMillis() - lastMovementTime
            if (elapsed > inactivityThresholdMillis) {
                sendSafetyAlert("Inactivity Detected! Are you okay? Tap the emergency button if you need help.")
            }
        }
    }

    private fun sendSafetyAlert(message: String) {
        val notification = createNotification(message)
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, notification)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createNotificationChannel()
        val notification = createNotification("Hike is active. Monitoring your safety...")
        startForeground(NOTIFICATION_ID, notification)

        startLocationUpdates()
        isTracking = true
        return START_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5000)
            .setMinUpdateIntervalMillis(2000)
            .build()

        fusedLocationProviderClient.requestLocationUpdates(
            locationRequest,
            locationCallback,
            Looper.getMainLooper()
        )
    }

    private fun updateLocationInFirebase(location: Location) {
        val userId = auth.currentUser?.uid ?: return
        val locationData = mapOf(
            "latitude" to location.latitude,
            "longitude" to location.longitude,
            "timestamp" to System.currentTimeMillis()
        )
        database.child("active_hikes").child(userId).child("current_location").setValue(locationData)
    }

    private fun createNotification(contentText: String): Notification {
        val notificationIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, notificationIntent,
            PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("SabayGala Safety Monitor")
            .setContentText(contentText)
            .setSmallIcon(R.drawable.ic_shield_24dp)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel(
                CHANNEL_ID,
                "Tracking Service Channel",
                NotificationManager.IMPORTANCE_HIGH
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(serviceChannel)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
        fusedLocationProviderClient.removeLocationUpdates(locationCallback)
        isTracking = false
    }
}
