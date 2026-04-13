package com.example.sabaygala.fragments

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.work.*
import com.example.sabaygala.R
import com.example.sabaygala.data.*
import com.example.sabaygala.databinding.FragmentMapBinding
import com.example.sabaygala.services.TrackingService
import com.example.sabaygala.workers.SyncTrailWorker
import com.google.android.gms.location.*
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.*
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.card.MaterialCardView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*
import com.google.maps.android.PolyUtil
import com.google.maps.android.SphericalUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.*
import java.util.*

class MapFragment : Fragment(), OnMapReadyCallback {

    private var _binding: FragmentMapBinding? = null
    private val binding get() = _binding!!
    private lateinit var mMap: GoogleMap
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var vibrator: Vibrator
    
    private var selectedTrail: TrailWithNodesAndEdges? = null
    private var currentTrailPoints = mutableListOf<LatLng>()
    
    private var isRecording = false
    private var recordedPath = mutableListOf<LatLng>()
    private var recordedCheckpoints = mutableListOf<TrailNodeEntity>()
    private var currentRecordingPolyline: Polyline? = null
    private var totalElevationGain = 0.0
    private var lastAltitude: Double? = null
    
    private var userLocationMarker: Marker? = null
    private val buddyMarkers = mutableMapOf<String, Marker>()
    
    private val firebaseDb = FirebaseDatabase.getInstance("https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app/").reference

    private lateinit var locationCallback: LocationCallback
    private var isTracking = false
    
    private val LOCATION_PERMISSION_REQUEST = 1001

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
            toggleTracking()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMapBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity())
        vibrator = requireContext().getSystemService(Context.VIBRATOR_SERVICE) as Vibrator

        val mapFragment = childFragmentManager.findFragmentById(R.id.google_map) as SupportMapFragment
        mapFragment.getMapAsync(this)

        initLocationTracking()
        setupListeners()

        val trailId = arguments?.getString("trailId")
        if (!trailId.isNullOrEmpty()) {
            loadAndSelectTrail(trailId)
        }
        
        setupBuddyTracking()
    }

    private fun initLocationTracking() {
        locationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                locationResult.lastLocation?.let { location ->
                    updateUserLocationOnMap(location)
                    if (isTracking) {
                        checkTrailDeviation(location)
                        updateLocationInFirebase(location)
                    }
                    if (isRecording) handlePathRecording(location)
                }
            }
        }
    }

    private fun setupListeners() {
        binding.startHikeBtn.setOnClickListener {
            checkPermissionsAndToggleTracking()
        }

        binding.emergencyFab.setOnClickListener {
            showEmergencyBottomSheet()
        }

        binding.searchTrailsMap.setOnEditorActionListener { _, _, _ ->
            val query = binding.searchTrailsMap.text.toString()
            searchAndSelectTrail(query)
            true
        }

        binding.btnMyLocation.setOnClickListener {
            if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                fusedLocationClient.lastLocation.addOnSuccessListener { location ->
                    location?.let {
                        mMap.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(it.latitude, it.longitude), 15f))
                    }
                }
            }
        }

        binding.btnOpenRecordPanel.setOnClickListener { showRecordingPanel(true) }
        binding.btnCloseRecording.setOnClickListener { if (isRecording) Toast.makeText(requireContext(), "Stop recording first", Toast.LENGTH_SHORT).show() else showRecordingPanel(false) }
        binding.btnRecordStartStop.setOnClickListener { if (isRecording) stopPathRecording() else startPathRecording() }
        binding.btnRecordAddCheckpoint.setOnClickListener { addCheckpointDuringRecording() }
        binding.btnSaveTrail.setOnClickListener { showSaveTrailDialog() }
    }

    override fun onMapReady(googleMap: GoogleMap) {
        mMap = googleMap
        mMap.mapType = GoogleMap.MAP_TYPE_TERRAIN
        mMap.uiSettings.isMyLocationButtonEnabled = false
        enableMyLocation()
    }

    private fun showRecordingPanel(show: Boolean) {
        if (show) {
            binding.bottomPanel.visibility = View.GONE
            binding.recordingPanel.visibility = View.VISIBLE
        } else {
            binding.bottomPanel.visibility = View.VISIBLE
            binding.recordingPanel.visibility = View.GONE
            recordedPath.clear()
            recordedCheckpoints.clear()
            totalElevationGain = 0.0
            lastAltitude = null
            currentRecordingPolyline?.remove()
            mMap.clear()
            binding.recChronometer.stop()
        }
    }

    private fun startPathRecording() {
        isRecording = true
        recordedPath.clear()
        recordedCheckpoints.clear()
        totalElevationGain = 0.0
        lastAltitude = null
        mMap.clear()
        currentRecordingPolyline = null
        
        binding.btnRecordStartStop.text = "Stop Recording"
        binding.btnRecordStartStop.backgroundTintList = ContextCompat.getColorStateList(requireContext(), android.R.color.holo_red_dark)
        binding.recordingStatus.text = "🔴 Recording path..."
        binding.btnSaveTrail.visibility = View.GONE
        
        binding.recChronometer.base = SystemClock.elapsedRealtime()
        binding.recChronometer.start()
        binding.recLiveElevation.text = "0m"
        binding.recLiveDistance.text = "0.0km"
        
        startLocationUpdates()
        Toast.makeText(requireContext(), "Recording started!", Toast.LENGTH_SHORT).show()
    }

    private fun handlePathRecording(location: Location) {
        val latLng = LatLng(location.latitude, location.longitude)
        
        // Handle Elevation Calculation
        if (location.hasAltitude()) {
            val currentAltitude = location.altitude
            lastAltitude?.let { last ->
                if (currentAltitude > last) {
                    totalElevationGain += (currentAltitude - last)
                }
            }
            lastAltitude = currentAltitude
            binding.recLiveElevation.text = "${totalElevationGain.toInt()}m"
        }

        if (recordedPath.isEmpty() || SphericalUtil.computeDistanceBetween(recordedPath.last(), latLng) > 5.0) {
            recordedPath.add(latLng)
            
            // Update Live Distance
            val totalDistance = SphericalUtil.computeLength(recordedPath) / 1000.0
            binding.recLiveDistance.text = "%.2fkm".format(totalDistance)

            if (currentRecordingPolyline == null) {
                currentRecordingPolyline = mMap.addPolyline(PolylineOptions().addAll(recordedPath).color(ContextCompat.getColor(requireContext(), R.color.sunrise_orange)).width(10f))
            } else {
                currentRecordingPolyline?.points = recordedPath
            }
        }
    }

    private fun addCheckpointDuringRecording() {
        if (!isRecording) return
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            fusedLocationClient.lastLocation.addOnSuccessListener { location ->
                location?.let {
                    val checkpoint = TrailNodeEntity(UUID.randomUUID().toString(), "temp", "Checkpoint ${recordedCheckpoints.size + 1}", it.latitude, it.longitude, true, "User added checkpoint")
                    recordedCheckpoints.add(checkpoint)
                    
                    // Custom marker icon for recorded checkpoints
                    mMap.addMarker(MarkerOptions()
                        .position(LatLng(it.latitude, it.longitude))
                        .title(checkpoint.name)
                        .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_ORANGE)))
                    
                    Toast.makeText(requireContext(), "Checkpoint added!", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun stopPathRecording() {
        isRecording = false
        binding.btnRecordStartStop.text = "Start Recording"
        binding.btnRecordStartStop.backgroundTintList = ContextCompat.getColorStateList(requireContext(), R.color.forest_green)
        binding.recordingStatus.text = "Recording stopped"
        if (recordedPath.size > 2) binding.btnSaveTrail.visibility = View.VISIBLE
        binding.recChronometer.stop()
        stopLocationUpdates()
    }

    private fun showSaveTrailDialog() {
        val input = EditText(requireContext())
        input.hint = "Enter Trail Name"
        AlertDialog.Builder(requireContext()).setTitle("Save New Trail").setMessage("Please provide a name for your recorded trail.").setView(input).setPositiveButton("Save") { _, _ ->
            val name = input.text.toString().trim()
            if (name.isNotEmpty()) performTrailSave(name) else Toast.makeText(requireContext(), "Name cannot be empty", Toast.LENGTH_SHORT).show()
        }.setNegativeButton("Cancel", null).show()
    }

    private fun performTrailSave(trailName: String) {
        val trailId = UUID.randomUUID().toString()
        val totalDistance = SphericalUtil.computeLength(recordedPath) / 1000.0
        val elevation = totalElevationGain.toInt()
        val newTrail = TrailEntity(trailId, trailName, "Recorded Trail", elevation, "%.2f".format(totalDistance).toDouble(), "Calculated later", "Easy", isSynced = false)
        
        lifecycleScope.launch(Dispatchers.IO) {
            val db = TrailDatabase.getDatabase(requireContext()).trailDao()
            db.insertTrail(newTrail)
            val nodes = recordedPath.mapIndexed { index, latLng -> TrailNodeEntity(UUID.randomUUID().toString(), trailId, "Node $index", latLng.latitude, latLng.longitude, false, "") }
            db.insertNodes(nodes + recordedCheckpoints.map { it.copy(trailId = trailId) })
            
            // Schedule WorkManager for background sync
            scheduleSync()

            withContext(Dispatchers.Main) {
                Toast.makeText(requireContext(), "Trail '$trailName' saved locally! Syncing in background...", Toast.LENGTH_LONG).show()
                showRecordingPanel(false)
            }
        }
    }

    private fun scheduleSync() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val syncRequest = OneTimeWorkRequestBuilder<SyncTrailWorker>()
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(requireContext()).enqueueUniqueWork("TrailSync", ExistingWorkPolicy.KEEP, syncRequest)
    }

    private fun loadAndSelectTrail(trailId: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            val db = TrailDatabase.getDatabase(requireContext()).trailDao()
            val trail = db.getTrailWithNodesAndEdgesById(trailId)
            withContext(Dispatchers.Main) {
                trail?.let {
                    selectedTrail = it
                    drawTrailOnMap(it)
                    updateUI(it)
                    val boundsBuilder = LatLngBounds.Builder()
                    it.nodes.forEach { node -> boundsBuilder.include(node.toLatLng()) }
                    if (it.nodes.isNotEmpty()) mMap.animateCamera(CameraUpdateFactory.newLatLngBounds(boundsBuilder.build(), 150))
                }
            }
        }
    }

    private fun searchAndSelectTrail(query: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            val db = TrailDatabase.getDatabase(requireContext()).trailDao()
            val allTrails = db.getAllTrailsWithNodesAndEdges()
            val match = allTrails.find { it.trail.name.contains(query, ignoreCase = true) }
            withContext(Dispatchers.Main) { if (match != null) loadAndSelectTrail(match.trail.id) else Toast.makeText(requireContext(), "Trail not found", Toast.LENGTH_SHORT).show() }
        }
    }

    private fun drawTrailOnMap(trail: TrailWithNodesAndEdges) {
        mMap.clear()
        userLocationMarker = null 
        buddyMarkers.clear()
        currentTrailPoints.clear()
        
        trail.nodes.forEach { node ->
            val latLng = node.toLatLng()
            currentTrailPoints.add(latLng)
            
            // Custom icons based on node description/name
            val iconHue = when {
                node.isCheckpoint -> BitmapDescriptorFactory.HUE_AZURE
                node.description.contains("Water", ignoreCase = true) -> BitmapDescriptorFactory.HUE_CYAN
                node.description.contains("Danger", ignoreCase = true) -> BitmapDescriptorFactory.HUE_ORANGE
                else -> BitmapDescriptorFactory.HUE_RED
            }
            
            mMap.addMarker(MarkerOptions()
                .position(latLng)
                .title(node.name)
                .snippet(node.description)
                .icon(BitmapDescriptorFactory.defaultMarker(iconHue)))
        }
        
        if (currentTrailPoints.size >= 2) {
            mMap.addPolyline(PolylineOptions()
                .addAll(currentTrailPoints)
                .color(ContextCompat.getColor(requireContext(), R.color.forest_green))
                .width(12f)
                .jointType(JointType.ROUND))
        }
    }

    private fun updateUI(trail: TrailWithNodesAndEdges) {
        binding.mtnName.text = trail.trail.name
        binding.trailStatusText.text = "📍 Ready to start hike"
        binding.mtnElevation.text = "${trail.trail.elevation}m"
        binding.mtnDistance.text = "${trail.trail.distanceKm} km"
        binding.mtnDifficulty.text = trail.trail.difficulty
        binding.trailStatsContainer.visibility = View.VISIBLE
    }

    private fun checkPermissionsAndToggleTracking() {
        val permissions = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        val allGranted = permissions.all { ContextCompat.checkSelfPermission(requireContext(), it) == PackageManager.PERMISSION_GRANTED }
        if (allGranted) toggleTracking() else requestPermissionLauncher.launch(permissions.toTypedArray())
    }

    private fun toggleTracking() { if (isTracking) stopTracking() else startTracking() }

    private fun startTracking() {
        if (selectedTrail == null) {
            Toast.makeText(requireContext(), "Please select a trail first", Toast.LENGTH_SHORT).show()
            return
        }
        isTracking = true

        // START THE BACKGROUND SERVICE
        val intent = Intent(requireContext(), TrackingService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            requireContext().startForegroundService(intent)
        } else {
            requireContext().startService(intent)
        }

        startLocationUpdates()
        binding.startHikeBtn.text = "Finish Active Hike"
        binding.startHikeBtn.backgroundTintList = ContextCompat.getColorStateList(requireContext(), android.R.color.holo_red_dark)
        Toast.makeText(requireContext(), "Background Tracking Enabled!", Toast.LENGTH_SHORT).show()
    }

    private fun stopTracking() {
        isTracking = false

        // STOP THE BACKGROUND SERVICE
        val intent = Intent(requireContext(), TrackingService::class.java)
        requireContext().stopService(intent)

        stopLocationUpdates()
        binding.startHikeBtn.text = "Start Active Hike"
        binding.startHikeBtn.backgroundTintList = ContextCompat.getColorStateList(requireContext(), R.color.forest_green)
        binding.trailStatusText.text = "📍 Hike ended"
        
        // Remove user from active hikes in Firebase
        val userId = FirebaseAuth.getInstance().currentUser?.uid
        if (userId != null) firebaseDb.child("active_hikes").child(userId).removeValue()
    }

    private fun startLocationUpdates() {
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 3000).setMinUpdateIntervalMillis(2000).build()
        fusedLocationClient.requestLocationUpdates(locationRequest, locationCallback, Looper.getMainLooper())
    }

    private fun stopLocationUpdates() { fusedLocationClient.removeLocationUpdates(locationCallback) }

    private fun updateUserLocationOnMap(location: Location) {
        val latLng = LatLng(location.latitude, location.longitude)
        if (userLocationMarker == null) {
            userLocationMarker = mMap.addMarker(
                MarkerOptions()
                    .position(latLng)
                    .title("You are here")
                    .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE))
            )
        } else {
            userLocationMarker?.position = latLng
        }
    }

    private fun updateLocationInFirebase(location: Location) {
        val userId = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val locData = mapOf(
            "lat" to location.latitude,
            "lon" to location.longitude,
            "timestamp" to ServerValue.TIMESTAMP,
            "fullname" to (FirebaseAuth.getInstance().currentUser?.displayName ?: "Buddy")
        )
        firebaseDb.child("active_hikes").child(userId).child("current_location").setValue(locData)
    }

    private fun setupBuddyTracking() {
        val currentUserId = FirebaseAuth.getInstance().currentUser?.uid ?: return
        
        // Listen to all active hikes
        firebaseDb.child("active_hikes").addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!isAdded) return
                
                snapshot.children.forEach { buddySnap ->
                    val buddyId = buddySnap.key ?: return@forEach
                    if (buddyId == currentUserId) return@forEach
                    
                    val locSnap = buddySnap.child("current_location")
                    val lat = locSnap.child("lat").getValue(Double::class.java) ?: return@forEach
                    val lon = locSnap.child("lon").getValue(Double::class.java) ?: return@forEach
                    val name = locSnap.child("fullname").getValue(String::class.java) ?: "Buddy"
                    
                    val buddyLatLng = LatLng(lat, lon)
                    
                    if (buddyMarkers.containsKey(buddyId)) {
                        buddyMarkers[buddyId]?.position = buddyLatLng
                    } else {
                        val marker = mMap.addMarker(
                            MarkerOptions()
                                .position(buddyLatLng)
                                .title(name)
                                .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_VIOLET))
                        )
                        if (marker != null) buddyMarkers[buddyId] = marker
                    }
                }
                
                // Remove markers for buddies who stopped tracking
                val activeIds = snapshot.children.mapNotNull { it.key }
                val toRemove = buddyMarkers.keys.filter { !activeIds.contains(it) }
                toRemove.forEach {
                    buddyMarkers[it]?.remove()
                    buddyMarkers.remove(it)
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
    }

    private fun checkTrailDeviation(location: Location) {
        if (currentTrailPoints.isEmpty()) return
        val userLatLng = LatLng(location.latitude, location.longitude)
        val isOnTrail = PolyUtil.isLocationOnPath(userLatLng, currentTrailPoints, true, 30.0)
        binding.trailStatusText.text = if (isOnTrail) "✅ On trail" else "⚠️ OFF TRAIL!"
        val bgColor = if (isOnTrail) R.color.pale_green else R.color.soft_red
        binding.trailStatusText.backgroundTintList = ContextCompat.getColorStateList(requireContext(), bgColor)
        if (!isOnTrail) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) vibrator.vibrate(VibrationEffect.createOneShot(500, VibrationEffect.DEFAULT_AMPLITUDE)) else vibrator.vibrate(500)
        }
    }

    private fun showEmergencyBottomSheet() {
        val dialog = BottomSheetDialog(requireContext())
        val view = layoutInflater.inflate(R.layout.bottom_sheet_emergency, null)
        view.findViewById<MaterialCardView>(R.id.alert_injury).setOnClickListener { sendEmergencyAlert("INJURY"); dialog.dismiss() }
        view.findViewById<MaterialCardView>(R.id.alert_medical).setOnClickListener { sendEmergencyAlert("MEDICAL"); dialog.dismiss() }
        view.findViewById<MaterialCardView>(R.id.alert_lost).setOnClickListener { sendEmergencyAlert("LOST"); dialog.dismiss() }
        view.findViewById<MaterialCardView>(R.id.alert_weather).setOnClickListener { sendEmergencyAlert("WEATHER"); dialog.dismiss() }
        view.findViewById<View>(R.id.cancel_alert_btn).setOnClickListener { dialog.dismiss() }
        dialog.setContentView(view)
        dialog.show()
    }

    private fun sendEmergencyAlert(type: String) {
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(requireContext(), "GPS Permission Required", Toast.LENGTH_SHORT).show(); return
        }
        fusedLocationClient.lastLocation.addOnSuccessListener { location ->
            val lat = location?.latitude ?: 0.0
            val lon = location?.longitude ?: 0.0
            val mapsLink = "https://maps.google.com/?q=$lat,$lon"
            val userId = FirebaseAuth.getInstance().currentUser?.uid ?: "anonymous"
            
            // 1. FREE: Firebase Alert (Internet)
            val alertData = mapOf("userId" to userId, "type" to type, "location" to mapOf("lat" to lat, "lon" to lon), "timestamp" to ServerValue.TIMESTAMP, "status" to "active")
            firebaseDb.child("emergency_alerts").push().setValue(alertData).addOnSuccessListener {
                Toast.makeText(requireContext(), "📡 Firebase SOS Sent!", Toast.LENGTH_SHORT).show()
            }

            // 2. FREE FOR HIKER: Send via Twilio (Internet API)
            sendSosViaTwilio(type, mapsLink)
        }
    }

    private fun sendSosViaTwilio(type: String, mapsLink: String) {
        val accountSid = "AC551090f98a723feb15b45d8413236c1a"
        val authToken = "84a5d4388bd3a3797f102ad5edc50831"
        val fromNumber = "+16624994614"
        val toNumber = "+639707643545" // Your TNT number
        
        val message = "🚨 SOS SabayGala!\nIssue: $type\nLoc: $mapsLink"

        val client = OkHttpClient()
        val formBody = FormBody.Builder()
            .add("From", fromNumber)
            .add("To", toNumber)
            .add("Body", message)
            .build()

        val auth = Credentials.basic(accountSid, authToken)

        val request = Request.Builder()
            .url("https://api.twilio.com/2010-04-01/Accounts/$accountSid/Messages.json")
            .post(formBody)
            .addHeader("Authorization", auth)
            .build()

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = client.newCall(request).execute()
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        Toast.makeText(requireContext(), "✅ Twilio SMS Sent!", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(requireContext(), "❌ Twilio Error: ${response.code}", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), "❌ API Connection Failed", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun enableMyLocation() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            mMap.isMyLocationEnabled = true
        } else {
            ActivityCompat.requestPermissions(requireActivity(), arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), LOCATION_PERMISSION_REQUEST)
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}
