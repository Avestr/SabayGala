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
import com.example.sabaygala.models.ActiveHikeHelper
import com.example.sabaygala.models.TrailNode
import com.example.sabaygala.models.TrailEdge
import kotlin.math.abs
import com.example.sabaygala.services.SmsQueueManager
import com.example.sabaygala.workers.InactivityCheckWorker
import com.google.android.gms.location.*
import com.google.android.gms.maps.model.LatLng
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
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

    // High-frequency Realtime Tracking Interval Constants (5 seconds for Admin Live Monitor)
    private val activeUpdateIntervalMillis = 5000L
    private val stationaryUpdateIntervalMillis = 10000L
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

    private var currentStatus: String = "ACTIVE"
    private var heartbeatJob: Job? = null

    companion object {
        const val CHANNEL_ID = "tracking_channel"
        const val NOTIFICATION_ID = 1
        const val ACTION_TRACKING_UPDATE = "com.example.sabaygala.TRACKING_UPDATE"
        const val ACTION_PAUSE_TRACKING = "com.example.sabaygala.ACTION_PAUSE_TRACKING"
        const val ACTION_RESUME_TRACKING = "com.example.sabaygala.ACTION_RESUME_TRACKING"
        const val ACTION_SET_STATUS_SOS = "com.example.sabaygala.ACTION_SET_STATUS_SOS"
        var isTracking = false
        var isPaused = false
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
                    lastLocation = location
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
                
                // 1. Load local nodes immediately as baseline (ensures offline reliability)
                val localNodes = db.getAllNodes().filter { it.trailId == trailId }
                    .map { TrailNode(it.id, it.name, it.latitude, it.longitude, it.isCheckpoint, it.description) }
                
                if (localNodes.isNotEmpty()) {
                    pathLatLngs = localNodes.map { it.toLatLng() }
                    Log.d("TrackingService", "Loaded baseline path from local DB: ${pathLatLngs.size} points for trail $trailId")
                }

                val trailData = db.getTrailWithNodesAndEdgesById(trailId)
                trailData?.let {
                    responderPhone = it.trail.responderPhone
                    Log.d("TrackingService", "Loaded dynamic responder for ${it.trail.name}: $responderPhone")
                }

                // 2. Try fetching approved route from Firebase (overrides local if available)
                try {
                    val remoteRouteSnap = database.child("trails").child(trailId).child("route").get().await()
                    if (remoteRouteSnap.exists()) {
                        val points = mutableListOf<LatLng>()
                        remoteRouteSnap.children.forEach { pSnap ->
                            val lat = pSnap.child("latitude").value as? Double ?: 0.0
                            val lon = pSnap.child("longitude").value as? Double ?: 0.0
                            points.add(LatLng(lat, lon))
                        }
                        if (points.isNotEmpty()) {
                            pathLatLngs = points
                            Log.d("TrackingService", "Overrode path with approved remote route from Firebase: ${points.size} points")
                        }
                    }
                } catch (firebaseEx: Exception) {
                    Log.w("TrackingService", "Firebase remote route fetch failed, using local baseline: ${firebaseEx.message}")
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
                } else {
                    Log.e("TrackingService", "CRITICAL: pathLatLngs is empty after both local and remote loading for trail $trailId!")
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
            this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        geofencingClient.addGeofences(geofencingRequest, pendingIntent).run {
            addOnSuccessListener { Log.d("TrackingService", "Geofences added successfully") }
            addOnFailureListener { Log.e("TrackingService", "Failed to add geofences: ${it.message}") }
        }
    }

    private var lastDeviationAlertTime = 0L
    private val deviationCooldownMs = 5 * 60 * 1000L // 5 minutes throttle

    private fun checkRouteDeviation(currentLocation: Location) {
        val points = if (pathLatLngs.isNotEmpty()) pathLatLngs else currentPath.map { LatLng(it.latitude, it.longitude) }
        if (points.isEmpty()) {
            Log.w("TrackingService", "Route deviation check skipped: pathLatLngs is empty for activeTrailId=$activeTrailId")
            return
        }

        var minDistance = Double.MAX_VALUE
        val currentLatLng = LatLng(currentLocation.latitude, currentLocation.longitude)
        for (pt in points) {
            val dist = SphericalUtil.computeDistanceBetween(currentLatLng, pt)
            if (dist < minDistance) {
                minDistance = dist
            }
        }

        Log.d("TrackingService", "Route deviation check: Current dist to nearest trail point = ${minDistance.toInt()}m (Threshold: ${deviationThresholdMeters}m)")

        if (minDistance > deviationThresholdMeters) {
            val currentTime = System.currentTimeMillis()
            if (currentTime - lastDeviationAlertTime >= deviationCooldownMs) {
                lastDeviationAlertTime = currentTime
                Log.w("TrackingService", "Route deviation detected! Distance: ${minDistance.toInt()}m off trail. Triggering alert & vibration...")
                sendSafetyAlert("Route Deviation Detected! You are ${minDistance.toInt()}m off the trail.")
            } else {
                Log.d("TrackingService", "Route deviation detected (${minDistance.toInt()}m), but within 5-min cooldown (${(currentTime - lastDeviationAlertTime)/1000}s elapsed).")
            }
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
            if (userId != null && currentStatus != "SOS") {
                val now = System.currentTimeMillis()
                currentStatus = "ACTIVE"
                val resets = mapOf<String, Any>(
                    "isResting" to false,
                    "lastRestingPromptTime" to 0L,
                    "status" to "ACTIVE",
                    "online" to true,
                    "isOnline" to true,
                    "lastUpdate" to now,
                    "lastHeartbeat" to now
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
                if (userId != null && currentStatus != "SOS") {
                    val now = System.currentTimeMillis()
                    currentStatus = "STATIONARY_ALERT"
                    val alertUpdates = mapOf<String, Any>(
                        "status" to "STATIONARY_ALERT",
                        "online" to true,
                        "isOnline" to true,
                        "lastUpdate" to now,
                        "lastHeartbeat" to now
                    )
                    database.child("hikers").child(userId).updateChildren(alertUpdates)
                    database.child("active_hikes").child(userId).updateChildren(alertUpdates)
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

    private fun triggerStrongVibration() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = getSystemService(VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vibratorManager?.defaultVibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 500, 200, 500, 200, 500), -1))
            } else {
                @Suppress("DEPRECATION")
                val vibrator = getSystemService(VIBRATOR_SERVICE) as? Vibrator
                @Suppress("DEPRECATION")
                vibrator?.vibrate(longArrayOf(0, 500, 200, 500, 200, 500), -1)
            }
        } catch (e: Exception) {
            Log.e("TrackingService", "Vibration failed: ${e.message}")
        }
    }

    private fun sendSafetyAlert(message: String) {
        val notification = createNotification(message)
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, notification)
        triggerStrongVibration()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_PAUSE_TRACKING) {
            pauseTracking()
            return START_STICKY
        } else if (action == ACTION_RESUME_TRACKING) {
            resumeTracking()
            return START_STICKY
        } else if (action == ACTION_SET_STATUS_SOS) {
            setSosStatus()
            return START_STICKY
        }
        
        isRecordingMode = intent?.getBooleanAction("ACTION_START_RECORDING") ?: false
        intent?.getStringExtra("trailId")?.let { activeTrailId = it }
        intent?.getStringExtra("trailName")?.let { activeTrailName = it }
        val intentStartTime = intent?.getLongExtra("startTime", 0L) ?: 0L
        if (intentStartTime > 0) {
            startTime = intentStartTime
        } else if (startTime == 0L) {
            startTime = System.currentTimeMillis()
        }

        if (currentStatus != "SOS") {
            currentStatus = "ACTIVE"
        }
        isPaused = false
        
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

        loadActiveTrail(activeTrailId)
        activeTrailId?.let { 
            startSafetyMonitoring(it)
            logActivity("hike_started", mapOf("trailId" to it, "trailName" to (activeTrailName ?: "")))
        }
        
        val interval = if (isRecordingMode) 5000L else activeUpdateIntervalMillis
        startLocationUpdates(interval)
        
        isTracking = true
        publishInitialActiveHike()
        startHeartbeatLoop()
        return START_STICKY
    }

    private fun setSosStatus() {
        currentStatus = "SOS"
        isPaused = false
        val user = auth.currentUser ?: return
        val userId = user.uid
        val now = System.currentTimeMillis()

        val updates = mapOf<String, Any>(
            "status" to "SOS",
            "online" to true,
            "isOnline" to true,
            "lastUpdate" to now,
            "lastHeartbeat" to now,
            "timestamp" to now
        )

        database.child("active_hikes").child(userId).updateChildren(updates)
            .addOnFailureListener { e -> Log.e("TrackingService", "Failed to update active_hikes SOS: ${e.message}") }
        database.child("hikers").child(userId).updateChildren(updates)
            .addOnFailureListener { e -> Log.e("TrackingService", "Failed to update hikers SOS: ${e.message}") }

        broadcastUpdateState("SOS")
    }

    private fun pauseTracking() {
        isPaused = true
        currentStatus = "PAUSED"
        val user = auth.currentUser ?: return
        val userId = user.uid
        val now = System.currentTimeMillis()

        val updates = mapOf<String, Any>(
            "status" to "PAUSED",
            "online" to false,
            "isOnline" to false,
            "lastUpdate" to now,
            "lastHeartbeat" to now,
            "timestamp" to now
        )

        database.child("active_hikes").child(userId).updateChildren(updates)
            .addOnFailureListener { e -> Log.e("TrackingService", "Failed to set active_hikes paused: ${e.message}") }
        database.child("hikers").child(userId).updateChildren(updates)
            .addOnFailureListener { e -> Log.e("TrackingService", "Failed to set hikers paused: ${e.message}") }

        broadcastUpdateState("PAUSED")
    }

    private fun resumeTracking() {
        isPaused = false
        currentStatus = "ACTIVE"
        val user = auth.currentUser ?: return
        val userId = user.uid
        val now = System.currentTimeMillis()

        val updates = mapOf<String, Any>(
            "status" to "ACTIVE",
            "online" to true,
            "isOnline" to true,
            "lastUpdate" to now,
            "lastHeartbeat" to now,
            "timestamp" to now
        )

        database.child("active_hikes").child(userId).updateChildren(updates)
            .addOnFailureListener { e -> Log.e("TrackingService", "Failed to set active_hikes resumed: ${e.message}") }
        database.child("hikers").child(userId).updateChildren(updates)
            .addOnFailureListener { e -> Log.e("TrackingService", "Failed to set hikers resumed: ${e.message}") }

        broadcastUpdateState("ACTIVE")
        startHeartbeatLoop()
    }

    private fun broadcastUpdateState(statusState: String) {
        val intent = Intent(ACTION_TRACKING_UPDATE).apply {
            putExtra("status", statusState)
            putExtra("isPaused", isPaused)
        }
        sendBroadcast(intent)
    }

    @SuppressLint("MissingPermission")
    private fun publishInitialActiveHike() {
        val user = auth.currentUser ?: return
        val userId = user.uid
        val now = System.currentTimeMillis()

        try {
            fusedLocationProviderClient.lastLocation.addOnSuccessListener { loc ->
                if (loc != null) lastLocation = loc
                val lat = loc?.latitude ?: 14.6800
                val lon = loc?.longitude ?: 120.4500
                val elevation = loc?.altitude?.toInt() ?: 0

                val hikeMap = ActiveHikeHelper.buildActiveHikeMap(
                    user = user,
                    trailId = activeTrailId,
                    trailName = activeTrailName,
                    lat = lat,
                    lon = lon,
                    elevation = elevation,
                    status = currentStatus,
                    online = !isPaused,
                    isOnline = !isPaused,
                    startTime = startTime,
                    lastUpdate = now,
                    lastHeartbeat = now,
                    lastLocationUpdate = if (loc != null) now else 0L,
                    distanceCovered = 0,
                    totalDistance = totalDistance.toInt(),
                    estimatedFinish = "Calculating...",
                    responderPhone = responderPhone
                )

                database.child("hikers").child(userId).updateChildren(hikeMap)
                val activeRef = database.child("active_hikes").child(userId)
                activeRef.updateChildren(hikeMap)
                val offlineData = mapOf<String, Any>(
                    "online" to false,
                    "isOnline" to false,
                    "status" to "OFFLINE"
                )
                activeRef.onDisconnect().updateChildren(offlineData)
            }.addOnFailureListener { e ->
                Log.e("TrackingService", "Failed to fetch last location for initial publish: ${e.message}")
                writeFallbackInitialHike(user, now)
            }
        } catch (se: SecurityException) {
            Log.e("TrackingService", "Security exception during initial publish: ${se.message}")
            writeFallbackInitialHike(user, now)
        }
    }

    private fun writeFallbackInitialHike(user: FirebaseUser, now: Long) {
        val userId = user.uid
        val hikeMap = ActiveHikeHelper.buildActiveHikeMap(
            user = user,
            trailId = activeTrailId,
            trailName = activeTrailName,
            lat = 14.6800,
            lon = 120.4500,
            status = currentStatus,
            online = !isPaused,
            isOnline = !isPaused,
            startTime = startTime,
            lastUpdate = now,
            lastHeartbeat = now,
            lastLocationUpdate = 0L,
            responderPhone = responderPhone
        )
        database.child("hikers").child(userId).updateChildren(hikeMap)
        val activeRef = database.child("active_hikes").child(userId)
        activeRef.updateChildren(hikeMap)
        val offlineData = mapOf<String, Any>(
            "online" to false,
            "isOnline" to false,
            "status" to "OFFLINE"
        )
        activeRef.onDisconnect().updateChildren(offlineData)
    }

    private fun startHeartbeatLoop() {
        heartbeatJob?.cancel()
        heartbeatJob = serviceScope.launch {
            while (isActive) {
                if (isTracking && !isPaused) {
                    sendHeartbeatToFirebase()
                }
                delay(30000L) // Periodic 30s heartbeat
            }
        }
    }

    private fun sendHeartbeatToFirebase() {
        val user = auth.currentUser ?: return
        val userId = user.uid
        val now = System.currentTimeMillis()

        val heartbeatMap = mutableMapOf<String, Any>(
            "status" to (if (isPaused) "PAUSED" else currentStatus),
            "online" to !isPaused,
            "isOnline" to !isPaused,
            "lastUpdate" to now,
            "lastHeartbeat" to now,
            "timestamp" to now
        )

        lastLocation?.let { loc ->
            heartbeatMap["lat"] = loc.latitude
            heartbeatMap["lon"] = loc.longitude
            heartbeatMap["elevation"] = loc.altitude.toInt()
            heartbeatMap["lastLocationUpdate"] = now
        }

        database.child("active_hikes").child(userId).updateChildren(heartbeatMap)
            .addOnSuccessListener { Log.d("TrackingService", "Active hikes heartbeat success for $userId") }
            .addOnFailureListener { e -> Log.e("TrackingService", "Active hikes heartbeat failed: ${e.message}", e) }
        database.child("hikers").child(userId).updateChildren(heartbeatMap)
            .addOnFailureListener { e -> Log.e("TrackingService", "Hikers heartbeat failed: ${e.message}", e) }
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
        // A) Stricter Accuracy Filter (< 8m) to avoid GPS jitter
        if (location.accuracy > 8.0) {
            Log.d("TrackingService", "Skipping point due to low accuracy: ${location.accuracy}m")
            return
        }

        // B) Minimum Distance Filter (Must move at least 4 meters from last recorded point to eliminate straight-line zigzags)
        val latLng = LatLng(location.latitude, location.longitude)
        if (rawLocations.isNotEmpty()) {
            val lastLoc = rawLocations.last()
            val lastLatLng = LatLng(lastLoc.latitude, lastLoc.longitude)
            val dist = SphericalUtil.computeDistanceBetween(lastLatLng, latLng)
            if (dist < 4.0) {
                return // Skip micro-bouncing GPS jitter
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
            putExtra("status", currentStatus)
            putExtra("isPaused", isPaused)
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
        val now = System.currentTimeMillis()

        val pathList = rawLocations.map { mapOf<String, Any>("lat" to it.latitude, "lon" to it.longitude, "timestamp" to it.time) }

        val hikerData = ActiveHikeHelper.buildActiveHikeMap(
            user = user,
            trailId = activeTrailId,
            trailName = activeTrailName,
            lat = location.latitude,
            lon = location.longitude,
            elevation = location.altitude.toInt(),
            status = if (isPaused) "PAUSED" else currentStatus,
            online = !isPaused,
            isOnline = !isPaused,
            startTime = startTime,
            lastUpdate = now,
            lastHeartbeat = now,
            lastLocationUpdate = now,
            distanceCovered = distanceCovered.toInt(),
            totalDistance = totalDistance.toInt(),
            estimatedFinish = estimatedFinish,
            responderPhone = responderPhone,
            pathPoints = pathList
        )

        database.child("hikers").child(userId).updateChildren(hikerData)
            .addOnFailureListener { e -> Log.e("TrackingService", "Failed to update hikers location: ${e.message}", e) }
        
        val activeRef = database.child("active_hikes").child(userId)
        activeRef.updateChildren(hikerData)
            .addOnFailureListener { e -> Log.e("TrackingService", "Failed to update active_hikes location: ${e.message}", e) }

        // Push breadcrumbs for admin trajectory & "where they are going" tracking
        val breadcrumb = mapOf(
            "lat" to location.latitude,
            "lon" to location.longitude,
            "timestamp" to now
        )
        database.child("hiker_breadcrumbs").child(userId).push().setValue(breadcrumb)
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
            .setVibrate(longArrayOf(0, 300, 200, 300))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel(
                CHANNEL_ID,
                "Tracking Service Channel",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 300, 200, 300)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(serviceChannel)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        heartbeatJob?.cancel()
        val userId = auth.currentUser?.uid
        
        if (userId != null) {
            activeTrailId?.let {
                logActivity("hike_completed", mapOf("trailId" to it, "distance" to totalDistance))
            }

            val now = System.currentTimeMillis()
            val finishUpdates = mapOf<String, Any>(
                "status" to "COMPLETED",
                "online" to false,
                "isOnline" to false,
                "lastUpdate" to now,
                "lastHeartbeat" to now,
                "timestamp" to now
            )

            database.child("hikers").child(userId).child("status").get().addOnSuccessListener { snapshot ->
                val currentStat = snapshot.value?.toString()
                if (currentStat != "SOS") {
                    database.child("hikers").child(userId).updateChildren(finishUpdates)
                }
            }

            val activeRef = database.child("active_hikes").child(userId)
            activeRef.onDisconnect().cancel()
            activeRef.updateChildren(finishUpdates).addOnCompleteListener {
                activeRef.removeValue()
            }
        }

        super.onDestroy()
        serviceScope.cancel()
        fusedLocationProviderClient.removeLocationUpdates(locationCallback)
        isTracking = false
        isPaused = false
    }
}
