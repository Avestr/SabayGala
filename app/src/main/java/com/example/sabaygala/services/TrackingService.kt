package com.example.sabaygala.services

import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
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
import com.example.sabaygala.models.TrailEdge
import com.example.sabaygala.services.SmsQueueManager
import com.google.android.gms.location.*
import com.google.android.gms.maps.model.LatLng
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.maps.android.SphericalUtil
import kotlinx.coroutines.*
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.TimeUnit

/**
 * Universal Tracking Service for both Hikers and Admins.
 * Handles background location updates, route deviation alerts, and safety monitoring.
 */
class TrackingService : Service() {

    private lateinit var fusedLocationProviderClient: FusedLocationProviderClient
    private lateinit var geofencingClient: GeofencingClient
    private lateinit var locationCallback: LocationCallback
    private lateinit var smsQueueManager: SmsQueueManager
    private val DB_URL = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app/"
    private val database = FirebaseDatabase.getInstance(DB_URL).reference
    private val auth = FirebaseAuth.getInstance()
    
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var currentPath: List<TrailNode> = emptyList()
    private var pathLatLngs: List<LatLng> = emptyList()
    private var cumulativePathLengths: List<Double> = emptyList()
    private val deviationThresholdMeters = 50.0 
    
    private var lastLocation: Location? = null
    private var lastMovementTime = System.currentTimeMillis()
    private val inactivityThresholdMillis = 15 * 60 * 1000 // 15 minutes
    private val movementMinDistance = 5.0

    // Adaptive Tracking Interval Constants
    private val activeUpdateIntervalMillis = 30000L
    private val stationaryUpdateIntervalMillis = 120000L
    private var isCurrentlyStationary = false
    
    // Abnormal Pacing Detection Constants
    private val paceCheckIntervalMillis = 10 * 60 * 1000 // Check every 10 mins
    private var lastPaceCheckTime = System.currentTimeMillis()
    private val minimumSafeSpeedMps = 0.3 // Approx 1km/h - anything lower is "abnormal" for an active hike

    private var activeTrailId: String? = null
    private var activeTrailName: String? = null
    private var responderPhone: String = "09707643545" // Default
    private var startTime: Long = 0
    private var totalDistance: Double = 0.0

    companion object {
        const val CHANNEL_ID = "tracking_channel"
        const val NOTIFICATION_ID = 1
        var isTracking = false
    }

    override fun onCreate() {
        super.onCreate()
        fusedLocationProviderClient = LocationServices.getFusedLocationProviderClient(this)
        geofencingClient = LocationServices.getGeofencingClient(this)
        smsQueueManager = SmsQueueManager(this)

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                super.onLocationResult(locationResult)
                locationResult.lastLocation?.let { location ->
                    updateLocationInFirebase(location)
                    checkRouteDeviation(location)
                    checkInactivity(location)
                    checkAbnormalPacing(location)
                }
            }
        }
        
        scheduleSmsWorker()
    }

    private fun loadActiveTrail(trailId: String?) {
        serviceScope.launch {
            try {
                val db = TrailDatabase.getDatabase(applicationContext).trailDao()
                
                // Fetch dynamic responder phone if available
                trailId?.let { id ->
                    val trailData = db.getTrailWithNodesAndEdgesById(id)
                    trailData?.let {
                        responderPhone = it.trail.responderPhone
                        Log.d("TrackingService", "Loaded dynamic responder for $activeTrailName: $responderPhone")
                    }
                }

                val nodes = db.getAllNodes().map { TrailNode(it.id, it.name, it.latitude, it.longitude, it.isCheckpoint, it.description) }
                val edges = db.getAllEdges().map { 
                    TrailEdge(
                        it.startNodeId, 
                        it.endNodeId, 
                        it.distanceMeters, 
                        it.difficultyMultiplier,
                        it.hazardMultiplier
                    ) 
                }
                
                if (nodes.isNotEmpty() && edges.isNotEmpty()) {
                    val algorithm = DijkstraAlgorithm(nodes, edges)
                    currentPath = algorithm.findPath(nodes.first().id, nodes.last().id)
                    pathLatLngs = currentPath.map { LatLng(it.latitude, it.longitude) }
                    
                    // Pre-calculate cumulative lengths for O(1) distance calculation
                    var accumulated = 0.0
                    val lengths = mutableListOf(0.0)
                    for (i in 0 until pathLatLngs.size - 1) {
                        accumulated += SphericalUtil.computeDistanceBetween(pathLatLngs[i], pathLatLngs[i+1])
                        lengths.add(accumulated)
                    }
                    cumulativePathLengths = lengths
                    
                    totalDistance = accumulated
                    setupGeofences(nodes.filter { it.isCheckpoint })
                }
            } catch (e: Exception) {
                Log.e("TrackingService", "Error loading trail data: ${e.message}")
            }
        }
    }

    private fun scheduleSmsWorker() {
        val smsWorkRequest = PeriodicWorkRequestBuilder<SmsWorker>(15, TimeUnit.MINUTES)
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
                .setCircularRegion(it.latitude, it.longitude, 50f) 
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
            if (isCurrentlyStationary) {
                isCurrentlyStationary = false
                startLocationUpdates(activeUpdateIntervalMillis)
            }
            
            val userId = auth.currentUser?.uid
            if (userId != null && lastMovementTime != 0L) {
                val currentTime = System.currentTimeMillis()
                if (currentTime - lastMovementTime > inactivityThresholdMillis) {
                   // If recovering from inactivity, reset status to ACTIVE
                   database.child("hikers").child(userId).child("status").setValue("ACTIVE")
                   database.child("active_hikes").child(userId).child("status").setValue("ACTIVE")
                }
            }
            
            lastLocation = currentLocation
            lastMovementTime = System.currentTimeMillis()
        } else {
            val elapsed = System.currentTimeMillis() - lastMovementTime
            if (elapsed > inactivityThresholdMillis) {
                if (!isCurrentlyStationary) {
                    isCurrentlyStationary = true
                    startLocationUpdates(stationaryUpdateIntervalMillis)
                }

                sendSafetyAlert("Inactivity Detected! Are you okay?")
                sendSmsAlert("INACTIVITY", currentLocation)
                
                // Update Firebase Status for Admin Detection
                val userId = auth.currentUser?.uid
                if (userId != null) {
                    database.child("hikers").child(userId).child("status").setValue("STATIONARY_ALERT")
                    database.child("active_hikes").child(userId).child("status").setValue("STATIONARY_ALERT")
                }
            }
        }
    }

    private fun sendSmsAlert(type: String, location: Location) {
        val mapsLink = "https://maps.google.com/?q=${location.latitude},${location.longitude}"
        val user = auth.currentUser
        val userName = user?.displayName ?: "A Hiker"
        val message = "🚨 SABAYGALA SAFETY ALERT!\nHiker: $userName\nIssue: $type\nLocation: $mapsLink"
        
        // Use dynamic Responder Number
        smsQueueManager.sendSms(responderPhone, message, isHighPriority = true)
    }

    /**
     * Requirement: Abnormal Pacing Detection (Phase 6)
     * Detects if the hiker is moving significantly slower than a safe threshold 
     * for a sustained period, indicating exhaustion or injury.
     */
    private fun checkAbnormalPacing(currentLocation: Location) {
        val currentTime = System.currentTimeMillis()
        if (currentTime - lastPaceCheckTime < paceCheckIntervalMillis) return

        if (currentLocation.hasSpeed() && currentLocation.speed < minimumSafeSpeedMps && currentLocation.speed > 0) {
            sendSafetyAlert("Abnormal Pacing Detected: You are moving very slowly. Do you need assistance?")
            sendSmsAlert("ABNORMAL_PACING", currentLocation)
            lastPaceCheckTime = currentTime
        }
    }

    private fun sendSafetyAlert(message: String) {
        val notification = createNotification(message)
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, notification)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (isTracking) return START_STICKY // Prevent re-initialization
        
        activeTrailId = intent?.getStringExtra("trailId")
        activeTrailName = intent?.getStringExtra("trailName")
        startTime = intent?.getLongExtra("startTime", System.currentTimeMillis()) ?: System.currentTimeMillis()
        
        createNotificationChannel()
        val notification = createNotification("SabayGala Safety Monitor is active" + (if (activeTrailName != null) " on $activeTrailName" else ""))
        
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.e("TrackingService", "Failed to start foreground service: ${e.message}")
            // Fallback or stop
            stopSelf()
            return START_NOT_STICKY
        }

        // Setup onDisconnect only once
        val userId = auth.currentUser?.uid
        if (userId != null) {
            database.child("active_hikes").child(userId).onDisconnect().removeValue()
        }

        loadActiveTrail(activeTrailId)
        startLocationUpdates(activeUpdateIntervalMillis)
        isTracking = true
        return START_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates(interval: Long) {
        try {
            // Remove previous updates before applying new interval
            fusedLocationProviderClient.removeLocationUpdates(locationCallback)

            val locationRequest = LocationRequest.Builder(interval)
                .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
                .setMinUpdateIntervalMillis(interval / 2)
                .build()

            fusedLocationProviderClient.requestLocationUpdates(
                locationRequest,
                locationCallback,
                Looper.getMainLooper()
            )
        } catch (e: SecurityException) {
            Log.e("TrackingService", "Location permission missing: ${e.message}")
            stopSelf()
        }
    }

    private fun updateLocationInFirebase(location: Location) {
        val user = auth.currentUser ?: return
        val userId = user.uid
        
        val distanceCovered = calculateDistanceCovered(location)
        val estimatedFinish = calculateETA(location, distanceCovered)

        val hikerData = mutableMapOf(
            "fullname" to (user.displayName ?: "Active Hiker"),
            "trailName" to (activeTrailName ?: "Unknown Trail"),
            "lat" to location.latitude,
            "lon" to location.longitude,
            "elevation" to location.altitude.toInt(),
            "startTime" to startTime,
            "distanceCovered" to distanceCovered.toInt(),
            "totalDistance" to totalDistance.toInt(),
            "estimatedFinish" to estimatedFinish,
            "status" to "ACTIVE",
            "profileImageUrl" to (user.photoUrl?.toString() ?: ""),
            "timestamp" to ServerValue.TIMESTAMP,
            "role" to "active_user"
        )
        
        activeTrailId?.let { hikerData["trailId"] = it }

        database.child("hikers").child(userId).updateChildren(hikerData)
        
        val activeRef = database.child("active_hikes").child(userId)
        activeRef.updateChildren(hikerData)
        activeRef.onDisconnect().removeValue()
    }

    private fun calculateDistanceCovered(location: Location): Double {
        if (pathLatLngs.isEmpty() || cumulativePathLengths.isEmpty()) return 0.0
        val currentLatLng = LatLng(location.latitude, location.longitude)
        
        var minDistance = Double.MAX_VALUE
        var closestIndex = 0
        for (i in pathLatLngs.indices) {
            val d = SphericalUtil.computeDistanceBetween(currentLatLng, pathLatLngs[i])
            if (d < minDistance) {
                minDistance = d
                closestIndex = i
            }
        }
        return cumulativePathLengths.getOrElse(closestIndex) { 0.0 }
    }

    private fun calculateETA(location: Location, distanceCovered: Double): String {
        val remainingDistance = totalDistance - distanceCovered
        if (remainingDistance <= 0) return "Arrived"
        
        val speedMps = if (location.speed > 0.5) location.speed.toDouble() else 0.97 
        val secondsToFinish = (remainingDistance / speedMps).toLong()
        
        val finishTime = System.currentTimeMillis() + (secondsToFinish * 1000)
        val sdf = SimpleDateFormat("hh:mm a", Locale.getDefault())
        return sdf.format(Date(finishTime))
    }

    private fun createNotification(contentText: String): Notification {
        val notificationIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, notificationIntent,
            PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Hike Safety Monitoring Active")
            .setContentText(contentText)
            .setSubText("SabayGala uses your location to keep you safe on the trail.")
            .setSmallIcon(R.drawable.ic_shield_24dp)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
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
        val userId = auth.currentUser?.uid
        if (userId != null) {
            database.child("active_hikes").child(userId).removeValue()
            database.child("hikers").child(userId).child("status").get().addOnSuccessListener { 
                if (it.value != "SOS") {
                    database.child("hikers").child(userId).child("status").setValue("COMPLETED")
                }
            }
        }

        super.onDestroy()
        serviceScope.cancel()
        fusedLocationProviderClient.removeLocationUpdates(locationCallback)
        isTracking = false
    }
}
