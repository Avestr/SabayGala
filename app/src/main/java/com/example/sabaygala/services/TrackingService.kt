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
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.*
import com.example.sabaygala.MainActivity
import com.example.sabaygala.R
import com.example.sabaygala.algorithms.DijkstraAlgorithm
import com.example.sabaygala.algorithms.TrailMathUtils
import com.example.sabaygala.data.TrailDatabase
import com.example.sabaygala.data.TrailNodeEntity
import com.example.sabaygala.data.TrailRawPointEntity
import com.example.sabaygala.models.TrailNode
import com.example.sabaygala.models.TrailEdge
import kotlin.math.abs
import com.example.sabaygala.services.SmsQueueManager
import com.example.sabaygala.workers.InactivityCheckWorker
import com.google.android.gms.location.*
import com.google.android.gms.maps.model.LatLng
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*
import com.google.maps.android.SphericalUtil
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await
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
    private val minimumSafeSpeedMps = 0.3

    private var activeTrailId: String? = null
    private var activeTrailName: String? = null
    private var safetyStatusListener: ValueEventListener? = null
    private var responderPhone: String = "09707643545"
    private var startTime: Long = 0
    private var totalDistance: Double = 0.0

    // PRO RECORDING STATE
    private var isRecordingMode = false
    private val rawLocations = mutableListOf<Location>()
    private val detectedWaypoints = mutableListOf<TrailNodeEntity>()
    private var elevationGain = 0
    private var elevationLoss = 0
    private var minAlt = Int.MAX_VALUE
    private var maxAlt = Int.MIN_VALUE
    private var lastRecordedAltitude: Double? = null

    companion object {
        const val CHANNEL_ID = "tracking_channel"
        const val NOTIFICATION_ID = 1
        const val ACTION_TRACKING_UPDATE = "com.example.sabaygala.TRACKING_UPDATE"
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
                    if (isRecordingMode) {
                        processRecordingPoint(location)
                    } else {
                        // Only check deviation if NOT recording a new trail
                        checkRouteDeviation(location)
                    }
                    updateLocationInFirebase(location)
                    checkInactivity(location)
                    checkAbnormalPacing(location)
                    broadcastUpdate(location)
                }
            }
        }
        
        scheduleSmsWorker()
    }

    private fun loadActiveTrail(trailId: String?) {
        // IMPORTANT: Clear previous trail data if starting fresh or recording
        if (trailId == null) {
            currentPath = emptyList()
            pathLatLngs = emptyList()
            cumulativePathLengths = emptyList()
            return
        }

        serviceScope.launch {
            try {
                val db = TrailDatabase.getDatabase(applicationContext).trailDao()
                
                // Fetch dynamic responder phone if available
                val trailData = db.getTrailWithNodesAndEdgesById(trailId)
                trailData?.let {
                    responderPhone = it.trail.responderPhone
                    Log.d("TrackingService", "Loaded dynamic responder for $activeTrailName: $responderPhone")
                }

                // Requirement: Admin Route Contract
                // Fetch the approved route from Firebase if possible, otherwise use local nodes
                val remoteRouteSnap = database.child("trails").child(trailId).child("route").get().await()
                
                if (remoteRouteSnap.exists()) {
                    val points = mutableListOf<LatLng>()
                    remoteRouteSnap.children.forEach { pSnap ->
                        val lat = pSnap.child("latitude").value as? Double ?: 0.0
                        val lon = pSnap.child("longitude").value as? Double ?: 0.0
                        points.add(LatLng(lat, lon))
                    }
                    pathLatLngs = points
                    Log.d("TrackingService", "Loaded approved path from Firebase: ${points.size} points")
                } else {
                    val nodes = db.getAllNodes().filter { it.trailId == trailId }
                        .map { TrailNode(it.id, it.name, it.latitude, it.longitude, it.isCheckpoint, it.description) }
                    
                    if (nodes.isNotEmpty()) {
                        pathLatLngs = nodes.map { it.toLatLng() }
                        Log.d("TrackingService", "Falling back to local nodes for path: ${nodes.size} nodes")
                    }
                }
                
                if (pathLatLngs.isNotEmpty()) {
                    // Pre-calculate cumulative lengths for O(1) distance calculation
                    var accumulated = 0.0
                    val lengths = mutableListOf(0.0)
                    for (i in 0 until pathLatLngs.size - 1) {
                        accumulated += SphericalUtil.computeDistanceBetween(pathLatLngs[i], pathLatLngs[i+1])
                        lengths.add(accumulated)
                    }
                    cumulativePathLengths = lengths
                    totalDistance = accumulated
                    
                    // Setup geofences for nodes
                    val nodes = db.getAllNodes().filter { it.trailId == trailId && it.isCheckpoint }
                    setupGeofences(nodes.map { TrailNode(it.id, it.name, it.latitude, it.longitude, it.isCheckpoint, it.description) })
                }
            } catch (e: Exception) {
                Log.e("TrackingService", "Error loading trail data: ${e.message}")
            }
        }
    }

    /**
     * Requirement: Real-Time Route Hazard Alerting
     * Monitors route-wide status changes during an active hike.
     */
    private fun startSafetyMonitoring(trailId: String) {
        safetyStatusListener?.let { 
            database.child("trail_route_status").child(trailId).removeEventListener(it)
        }
        
        safetyStatusListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val status = snapshot.child("status").value?.toString() ?: "SAFE"
                val reason = snapshot.child("reason").value?.toString() ?: ""
                
                if (status == "HAZARD") {
                    sendSafetyAlert("URGENT: Route Closed! $reason")
                    logActivity("hike_hazard_alert", mapOf("trailId" to trailId, "status" to "HAZARD", "reason" to reason))
                } else if (status == "WARNING") {
                    sendSafetyAlert("Safety Warning: $reason")
                    logActivity("hike_hazard_alert", mapOf("trailId" to trailId, "status" to "WARNING", "reason" to reason))
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        
        database.child("trail_route_status").child(trailId).addValueEventListener(safetyStatusListener!!)
    }

    private fun logActivity(eventType: String, details: Map<String, Any>) {
        val userId = auth.currentUser?.uid ?: return
        val eventId = "event_${System.currentTimeMillis()}"
        val event = mutableMapOf<String, Any>(
            "userId" to userId,
            "eventType" to eventType,
            "timestamp" to ServerValue.TIMESTAMP
        )
        event.putAll(details)
        database.child("user_activity").child(eventId).setValue(event)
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
            if (userId != null) {
                val resets = mapOf(
                    "isResting" to false,
                    "lastRestingPromptTime" to 0L,
                    "status" to "ACTIVE"
                )
                database.child("hikers").child(userId).updateChildren(resets)
                database.child("active_hikes").child(userId).updateChildren(resets)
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
        if (isTracking && intent?.action != "ACTION_START_RECORDING") return START_STICKY 
        
        isRecordingMode = intent?.getBooleanAction("ACTION_START_RECORDING") ?: false
        activeTrailId = intent?.getStringExtra("trailId")
        activeTrailName = intent?.getStringExtra("trailName")
        startTime = intent?.getLongExtra("startTime", System.currentTimeMillis()) ?: System.currentTimeMillis()
        
        if (isRecordingMode) {
            resetRecordingStats()
        }

        // Start the background Inactivity Check Worker
        InactivityCheckWorker.scheduleNextCheck(this)

        createNotificationChannel()
        val statusMsg = if (isRecordingMode) "Recording new trail..." else "SabayGala Safety Monitor is active"
        val notification = createNotification(statusMsg + (if (activeTrailName != null) " on $activeTrailName" else ""))
        
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.e("TrackingService", "Failed to start foreground service: ${e.message}")
            stopSelf()
            return START_NOT_STICKY
        }

        val userId = auth.currentUser?.uid
        if (userId != null) {
            database.child("active_hikes").child(userId).onDisconnect().removeValue()
        }

        loadActiveTrail(activeTrailId)
        activeTrailId?.let { 
            startSafetyMonitoring(it)
            logActivity("hike_started", mapOf("trailId" to it, "trailName" to (activeTrailName ?: "")))
        }
        
        val interval = if (isRecordingMode) 5000L else activeUpdateIntervalMillis
        startLocationUpdates(interval)
        
        isTracking = true
        return START_STICKY
    }

    private fun Intent.getBooleanAction(action: String): Boolean = this.action == action

    private fun resetRecordingStats() {
        rawLocations.clear()
        detectedWaypoints.clear()
        elevationGain = 0
        elevationLoss = 0
        minAlt = Int.MAX_VALUE
        maxAlt = Int.MIN_VALUE
        lastRecordedAltitude = null
        totalDistance = 0.0
    }

    private fun processRecordingPoint(location: Location) {
        // A) Accuracy Filter (< 10m)
        if (location.accuracy > 10.0) {
            Log.d("TrackingService", "Skipping point due to low accuracy: ${location.accuracy}m")
            return
        }

        // Stationary Check (skip if user hasn't moved 3m in 15s)
        rawLocations.lastOrNull()?.let { last ->
            if (location.distanceTo(last) < 3.0 && location.time - last.time > 15000) {
                return
            }
        }

        // C) Elevation Tracking
        val alt = location.altitude
        if (lastRecordedAltitude != null) {
            val diff = alt - lastRecordedAltitude!!
            if (diff > 0.5) elevationGain += diff.toInt()
            else if (diff < -0.5) elevationLoss += abs(diff).toInt()
        }
        lastRecordedAltitude = alt
        if (alt < minAlt) minAlt = alt.toInt()
        if (alt > maxAlt) maxAlt = alt.toInt()

        // D) Waypoint Intelligence
        checkIntelligentWaypoints(location)

        rawLocations.add(location)
        
        // Update distance
        if (rawLocations.size > 1) {
            totalDistance += location.distanceTo(rawLocations[rawLocations.size - 2])
        }
        
        updateForegroundNotification()
    }

    private fun checkIntelligentWaypoints(location: Location) {
        val latLng = LatLng(location.latitude, location.longitude)
        
        // Sharp Turn (> 30°)
        if (rawLocations.size >= 2) {
            val p1 = LatLng(rawLocations[rawLocations.size - 2].latitude, rawLocations[rawLocations.size - 2].longitude)
            val p2 = LatLng(rawLocations.last().latitude, rawLocations.last().longitude)
            if (TrailMathUtils.isSharpTurn(p1, p2, latLng)) {
                addDetectedWaypoint("Sharp Turn", "sharp_turn", location)
            }
        }

        // Significant Elevation Change (> 50m from start or last checkpoint)
        val lastCheckpointAlt = detectedWaypoints.lastOrNull()?.elevation ?: rawLocations.firstOrNull()?.altitude?.toInt() ?: 0
        if (abs(location.altitude - lastCheckpointAlt) > 50) {
            addDetectedWaypoint("Elevation Change", "elevation_change", location)
        }
    }

    private fun addDetectedWaypoint(name: String, type: String, loc: Location) {
        val wp = TrailNodeEntity(
            id = "wp_${System.currentTimeMillis()}",
            name = name,
            latitude = loc.latitude,
            longitude = loc.longitude,
            elevation = loc.altitude.toInt(),
            nodeType = type,
            timestamp = System.currentTimeMillis()
        )
        detectedWaypoints.add(wp)
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = getSystemService(VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vibratorManager?.defaultVibrator?.vibrate(VibrationEffect.createOneShot(100, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            val vibrator = getSystemService(VIBRATOR_SERVICE) as? Vibrator
            @Suppress("DEPRECATION")
            vibrator?.vibrate(100)
        }
    }

    private fun broadcastUpdate(location: Location) {
        val intent = Intent(ACTION_TRACKING_UPDATE).apply {
            putExtra("lat", location.latitude)
            putExtra("lon", location.longitude)
            putExtra("accuracy", location.accuracy)
            putExtra("speed", location.speed)
            putExtra("dist", totalDistance)
            putExtra("gain", elevationGain)
            putExtra("isRecording", isRecordingMode)
            putExtra("waypointsCount", detectedWaypoints.size)
        }
        sendBroadcast(intent)
    }

    private fun updateForegroundNotification() {
        val msg = if (isRecordingMode) {
            "Recording: %.2f km | +%d m".format(totalDistance / 1000.0, elevationGain)
        } else {
            "SabayGala Safety Monitor is active"
        }
        val notification = createNotification(msg)
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, notification)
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
            "role" to "active_user",
            "responderPhone" to responderPhone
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
        val userId = auth.currentUser?.uid ?: return
        
        activeTrailId?.let {
            logActivity("hike_completed", mapOf("trailId" to it, "distance" to totalDistance))
        }

        database.child("active_hikes").child(userId).removeValue()
        database.child("hikers").child(userId).child("status").get().addOnSuccessListener { 
            if (it.value != "SOS") {
                database.child("hikers").child(userId).child("status").setValue("COMPLETED")
            }
        }

        super.onDestroy()
        serviceScope.cancel()
        fusedLocationProviderClient.removeLocationUpdates(locationCallback)
        isTracking = false
    }
}
