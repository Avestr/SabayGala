package com.example.sabaygala.fragments

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.toColorInt
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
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
import com.example.sabaygala.R
import com.example.sabaygala.data.TrailNodeEntity
import com.example.sabaygala.data.TrailRepository
import com.example.sabaygala.data.TrailWithNodesAndEdges
import com.example.sabaygala.databinding.FragmentMapBinding
import com.example.sabaygala.services.SmsQueueManager
import com.example.sabaygala.services.TrackingService
import com.example.sabaygala.models.TrailNode
import com.example.sabaygala.models.TrailEdge
import com.example.sabaygala.algorithms.DijkstraAlgorithm
import com.example.sabaygala.data.GearShopEntity
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.example.sabaygala.data.TrailEntity
import com.example.sabaygala.data.TrailDatabase
import com.google.maps.android.SphericalUtil
import com.example.sabaygala.workers.EmergencyWorker
import kotlinx.coroutines.flow.first
import java.util.Locale

class MapFragment : Fragment(), OnMapReadyCallback {

    private var _binding: FragmentMapBinding? = null
    private val binding get() = _binding!!

    private lateinit var mMap: GoogleMap
    private lateinit var repository: TrailRepository
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var locationCallback: LocationCallback
    private lateinit var smsQueueManager: SmsQueueManager
    private lateinit var firebaseDb: DatabaseReference

    private var selectedTrail: TrailWithNodesAndEdges? = null
    private var isTracking = false
    private var isRecording = false
    private var startTime: Long = 0
    private var userLocationMarker: Marker? = null
    private var trailPolyline: Polyline? = null
    private var recordingPolyline: Polyline? = null
    private val nodeMarkers = mutableListOf<Marker>()
    private val buddyMarkers = mutableMapOf<String, Marker>()
    private val gearShopMarkers = mutableListOf<Marker>()
    private val hazardMarkers = mutableListOf<Marker>()
    private var safestPathPolyline: Polyline? = null
    private val currentTrailPoints = mutableListOf<LatLng>()
    private val recordedTrailPoints = mutableListOf<LatLng>()

    // Recording Stats Tracking
    private var recordingDistanceMeters = 0.0
    private var recordingElevationGainMeters = 0
    private var recordingLastElevation: Double? = null

    private var lastKnownLocation: Location? = null
    private var adminAlertListener: ValueEventListener? = null
    private var buddyTrackingListener: ValueEventListener? = null
    
    private var pendingTrailId: String? = null

    companion object {
        private val BATAAN_CENTER = LatLng(14.6766, 120.5404)
        private val BATAAN_BOUNDS = LatLngBounds(
            LatLng(14.3, 120.2),
            LatLng(15.0, 120.8)
        )
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentMapBinding.inflate(inflater, container, false)
        repository = TrailRepository(requireContext())
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity())
        smsQueueManager = SmsQueueManager(requireContext())
        firebaseDb = FirebaseDatabase.getInstance("https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app/").reference

        val mapFragment = childFragmentManager.findFragmentById(R.id.google_map) as SupportMapFragment
        mapFragment.getMapAsync(this)

        setupUI()
        initLocationTracking()
        setupAdminAlertListener()

        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        // Handle argument-based trail selection
        pendingTrailId = arguments?.getString("trailId")
    }

    private fun setupUI() {
        binding.startHikeBtn.setOnClickListener {
            if (!isTracking) {
                showSafetyDisclosureDialog { startTracking() }
            } else {
                stopTracking()
            }
        }

        binding.searchTrailsMap.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                performTrailSearch(binding.searchTrailsMap.text.toString().trim())
                true
            } else false
        }

        binding.emergencyFab.setOnClickListener {
            showEmergencyBottomSheet()
        }

        binding.btnDownloadMap.setOnClickListener {
            selectedTrail?.let {
                viewLifecycleOwner.lifecycleScope.launch {
                    repository.downloadTrailForOffline(it.trail.id)
                    primeMapCache(it.nodes)
                    binding.trailStatusText.text = "✅ Trail Saved Offline"
                    Toast.makeText(requireContext(), "${it.trail.name} saved to your 'Offline' tab.", Toast.LENGTH_LONG).show()
                }
            }
        }

        binding.btnFindGear.setOnClickListener {
            showNearbyGearShops()
        }
        
        binding.btnOpenRecordPanel.setOnClickListener {
            binding.bottomPanel.visibility = View.GONE
            binding.recordingPanel.visibility = View.VISIBLE
        }

        binding.btnCloseRecording.setOnClickListener {
            binding.recordingPanel.visibility = View.GONE
            binding.bottomPanel.visibility = View.VISIBLE
        }

        binding.btnRecordStartStop.setOnClickListener {
            if (!isRecording) startRecordingTrail()
            else stopRecordingTrail()
        }
        
        binding.btnRecordAddCheckpoint.setOnClickListener {
            addManualCheckpoint()
        }

        binding.btnSaveTrail.setOnClickListener {
            if (recordedTrailPoints.size > 2) {
                showSaveTrailDialog()
            } else {
                Toast.makeText(requireContext(), "No recorded paths available to save.", Toast.LENGTH_SHORT).show()
            }
        }
        
        binding.btnMyLocation.setOnClickListener {
            if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                checkLocationPermissions()
                return@setOnClickListener
            }
            
            // Try to get immediate location if lastKnown is null
            if (lastKnownLocation == null) {
                fusedLocationClient.lastLocation.addOnSuccessListener { loc ->
                    loc?.let {
                        lastKnownLocation = it
                        mMap.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(it.latitude, it.longitude), 15f))
                    } ?: Toast.makeText(requireContext(), "Waiting for GPS signal...", Toast.LENGTH_SHORT).show()
                }
            } else {
                lastKnownLocation?.let {
                    mMap.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(it.latitude, it.longitude), 15f))
                }
            }
        }
    }

    private fun startRecordingTrail() {
        clearMapArtifacts()
        
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            checkLocationPermissions()
            return
        }
        if (!isLocationEnabled()) {
            showLocationSettingsDialog()
            return
        }

        isRecording = true
        recordedTrailPoints.clear()
        recordingDistanceMeters = 0.0
        recordingElevationGainMeters = 0
        recordingLastElevation = null

        recordingPolyline?.remove()
        recordingPolyline = mMap.addPolyline(PolylineOptions().color(Color.RED).width(12f).zIndex(100f))
        
        binding.btnRecordStartStop.text = "Stop Recording"
        binding.recordingStatus.text = "Recording path..."
        binding.recChronometer.base = SystemClock.elapsedRealtime()
        binding.recChronometer.start()
        
        // Reset labels
        binding.recLiveDistance.text = "0.0km"
        binding.recLiveElevation.text = "0m"
        
        startLocationUpdates() // Force high-accuracy updates for recording
        Toast.makeText(requireContext(), "Recording trail path...", Toast.LENGTH_SHORT).show()
    }

    private fun stopRecordingTrail() {
        isRecording = false
        binding.btnRecordStartStop.text = "Record Trail"
        binding.recordingStatus.text = "Recording stopped"
        binding.recChronometer.stop()
        
        if (recordedTrailPoints.size > 1) { // Accept points to show the save panel dialog option
            binding.btnSaveTrail.visibility = View.VISIBLE
            Toast.makeText(requireContext(), "Recording complete. You can now save the trail.", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(requireContext(), "Recording too short to save.", Toast.LENGTH_SHORT).show()
            clearRecordedData()
        }
    }

    private fun addManualCheckpoint() {
        lastKnownLocation?.let { loc ->
            val context = requireContext()
            val et = EditText(context)
            et.hint = "e.g. Base Camp or Rest Area"
            
            val container = LinearLayout(context)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            val margin = (24 * resources.displayMetrics.density).toInt()
            lp.setMargins(margin, margin / 2, margin, 0)
            container.addView(et, lp)

            AlertDialog.Builder(context)
                .setTitle("Name your Checkpoint")
                .setMessage("Give this location a specific name for the trail record.")
                .setView(container)
                .setPositiveButton("Add") { _, _ ->
                    val name = et.text.toString().trim().takeIf { it.isNotBlank() } ?: "Checkpoint ${recordedTrailPoints.size}"
                    val pos = LatLng(loc.latitude, loc.longitude)
                    val marker = mMap.addMarker(MarkerOptions()
                        .position(pos)
                        .title(name)
                        .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE)))
                    marker?.showInfoWindow()
                    
                    Toast.makeText(context, "$name added to path", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    private fun showSaveTrailDialog() {
        val dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_save_trail, null)
        val etName = dialogView.findViewById<EditText>(R.id.etTrailName)
        val etDesc = dialogView.findViewById<EditText>(R.id.etTrailDescription)

        AlertDialog.Builder(requireContext())
            .setTitle("Save Recorded Trail")
            .setView(dialogView)
            .setPositiveButton("Save") { _, _ ->
                val name = etName.text.toString().trim()
                val desc = etDesc.text.toString().trim()
                if (name.isNotEmpty()) {
                    saveRecordedTrail(name, desc)
                } else {
                    Toast.makeText(requireContext(), "Name is required", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun saveRecordedTrail(name: String, description: String) {
        val currentUserId = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val trailId = "rec_" + System.currentTimeMillis()
        
        val trailEntity = TrailEntity(
            id = trailId,
            name = name,
            description = description,
            creatorId = currentUserId,
            isValidated = false,
            isSynced = false,
            distanceKm = calculatePathDistance(recordedTrailPoints)
        )

        val nodeEntities = recordedTrailPoints.mapIndexed { index, point ->
            TrailNodeEntity(
                id = "${trailId}_$index",
                trailId = trailId,
                latitude = point.latitude,
                longitude = point.longitude,
                isCheckpoint = index == 0 || index == recordedTrailPoints.size - 1
            )
        }

        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                TrailDatabase.getDatabase(requireContext()).trailDao().insertTrail(trailEntity)
                TrailDatabase.getDatabase(requireContext()).trailDao().insertNodes(nodeEntities)
                
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), "Trail saved! Waiting for LGU validation.", Toast.LENGTH_LONG).show()
                    
                    // Requirement: Admin Web Dashboard Sync
                    // Directly sync the new trail to Firebase under a 'pending_trails' node for the website
                    val remoteRef = firebaseDb.child("pending_trails").child(trailId)
                    val remoteMap = mutableMapOf<String, Any>(
                        "trail" to trailEntity,
                        "nodes" to nodeEntities
                    )
                    remoteRef.setValue(remoteMap)

                    clearRecordedData()
                    binding.recordingPanel.visibility = View.GONE
                    binding.bottomPanel.visibility = View.VISIBLE
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), "Failed to save: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun calculatePathDistance(points: List<LatLng>): Double {
        var total = 0.0
        for (i in 0 until points.size - 1) {
            val results = FloatArray(1)
            Location.distanceBetween(
                points[i].latitude, points[i].longitude,
                points[i + 1].latitude, points[i + 1].longitude,
                results
            )
            total += results[0]
        }
        return total / 1000.0
    }

    private fun clearRecordedData() {
        recordingPolyline?.remove()
        recordedTrailPoints.clear()
        binding.btnSaveTrail.visibility = View.GONE
        binding.recChronometer.base = SystemClock.elapsedRealtime()
    }

    private fun primeMapCache(nodes: List<TrailNodeEntity>) {
        if (nodes.isEmpty()) return
        val builder = LatLngBounds.Builder()
        nodes.forEach { builder.include(LatLng(it.latitude, it.longitude)) }
        val bounds = builder.build()
        Log.d("MapCache", "Priming tiles for bounds: $bounds")
    }

    private fun performTrailSearch(query: String) {
        viewLifecycleOwner.lifecycleScope.launch {
            val trails = repository.getAllTrails().first()
            val match = trails.find { it.trail.name.contains(query, ignoreCase = true) }
            if (match != null) {
                loadAndSelectTrail(match.trail.id)
            } else {
                Toast.makeText(requireContext(), "Trail not found in Bataan database.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setupAdminAlertListener() {
        adminAlertListener = firebaseDb.child("admin_alerts").addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!isAdded) return
                val alert = snapshot.child("current_message").value?.toString()
                if (!alert.isNullOrEmpty()) {
                    Toast.makeText(requireContext(), "Admin Alert: $alert", Toast.LENGTH_LONG).show()
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
    }

    override fun onMapReady(googleMap: GoogleMap) {
        mMap = googleMap
        
        // Load pending trail if any
        pendingTrailId?.let { 
            loadAndSelectTrail(it)
            pendingTrailId = null
        }

        mMap.moveCamera(CameraUpdateFactory.newLatLngZoom(BATAAN_CENTER, 10.5f))
        
        // Strict Bounds for Bataan area only
        mMap.setLatLngBoundsForCameraTarget(BATAAN_BOUNDS)
        mMap.setMinZoomPreference(10.0f) // Prevent zooming out to whole world
        mMap.setMaxZoomPreference(19.0f)
        
        mMap.uiSettings.isZoomControlsEnabled = true
        mMap.uiSettings.isCompassEnabled = true
        mMap.uiSettings.isMyLocationButtonEnabled = true
        
        checkLocationPermissions()
        setupBuddyTracking()
        loadOfflineBuddies()

        mMap.setOnMarkerClickListener { marker ->
            val tag = marker.tag
            if (tag is GearShopData) {
                showGearShopDetailsBottomSheet(tag)
                true
            } else false
        }
    }

    private fun checkLocationPermissions() {
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(requireActivity(), arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 1001)
        } else {
            mMap.isMyLocationEnabled = true
            fusedLocationClient.lastLocation.addOnSuccessListener { location ->
                location?.let {
                    updateUserLocationOnMap(it)
                    lastKnownLocation = it
                }
            }
        }
    }

    private fun startTracking() {
        // 1. PERMISSION CHECK
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(requireContext(), "Location permission is required to start hike tracking.", Toast.LENGTH_LONG).show()
            checkLocationPermissions()
            return
        }
        
        // 2. GPS ENABLED CHECK
        if (!isLocationEnabled()) {
            showLocationSettingsDialog()
            return
        }

        val intent = Intent(requireContext(), TrackingService::class.java).apply {
            putExtra("trailId", selectedTrail?.trail?.id)
            putExtra("trailName", selectedTrail?.trail?.name)
            putExtra("startTime", System.currentTimeMillis())
        }
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            requireContext().startForegroundService(intent)
        } else {
            requireContext().startService(intent)
        }

        isTracking = true
        binding.startHikeBtn.text = getString(R.string.finish_active_hike)
        binding.hikingProgressContainer.visibility = View.VISIBLE
        startLocationUpdates()
    }

    private fun isLocationEnabled(): Boolean {
        val lm = requireContext().getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
    }

    private fun showLocationSettingsDialog() {
        AlertDialog.Builder(requireContext())
            .setTitle("Location Services Disabled")
            .setMessage("Your GPS/Location is turned off. SabayGala needs it to keep you safe and track your progress. Please enable it in Settings.")
            .setPositiveButton("Settings") { _, _ ->
                startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showSafetyDisclosureDialog(onAccept: () -> Unit) {
        AlertDialog.Builder(requireContext())
            .setTitle("Hiking Safety")
            .setMessage("By starting tracking, your location will be shared with Bataan Responders in real-time.")
            .setPositiveButton("Start") { _, _ -> onAccept() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun stopTracking() {
        requireContext().stopService(Intent(requireContext(), TrackingService::class.java))
        isTracking = false
        binding.startHikeBtn.text = getString(R.string.start_active_hike)
        binding.hikingProgressContainer.visibility = View.GONE
        stopLocationUpdates()
        firebaseDb.child("active_hikes").child(FirebaseAuth.getInstance().currentUser?.uid ?: "").removeValue()
        clearMapArtifacts()
    }

    private fun initLocationTracking() {
        locationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                if (_binding == null) return
                
                locationResult.lastLocation?.let { location ->
                    if (::mMap.isInitialized) {
                        updateUserLocationOnMap(location)
                        updateRecordingPath(location)
                        updateHikingProgress(location)
                    }
                    updateLocationInFirebase(location)
                    lastKnownLocation = location
                }
            }
        }
    }

    private fun updateRecordingPath(location: Location) {
        if (isRecording) {
            val latLng = LatLng(location.latitude, location.longitude)
            
            // Calculate distance if there's a previous point
            if (recordedTrailPoints.isNotEmpty()) {
                val prev = recordedTrailPoints.last()
                val results = FloatArray(1)
                Location.distanceBetween(prev.latitude, prev.longitude, latLng.latitude, latLng.longitude, results)
                recordingDistanceMeters += results[0]
            }

            // Calculate elevation gain
            val currentElevation = location.altitude
            recordingLastElevation?.let { last ->
                if (currentElevation > last) {
                    recordingElevationGainMeters += (currentElevation - last).toInt()
                }
            }
            recordingLastElevation = currentElevation

            recordedTrailPoints.add(latLng)
            recordingPolyline?.points = recordedTrailPoints
            
            // Update UI Labels
            activity?.runOnUiThread {
                if (_binding != null) {
                    val distKm = recordingDistanceMeters / 1000.0
                    binding.recLiveDistance.text = String.format(Locale.getDefault(), "%.1fkm", distKm)
                    binding.recLiveElevation.text = "${recordingElevationGainMeters}m"
                }
            }
        }
    }

    private fun updateLocationInFirebase(location: Location) {
        val user = FirebaseAuth.getInstance().currentUser ?: return
        val locData = mapOf("lat" to location.latitude, "lon" to location.longitude, "fullname" to (user.displayName ?: "Hiker"))
        firebaseDb.child("active_hikes").child(user.uid).updateChildren(locData)
    }

    private fun updateHikingProgress(location: Location) {
        if (selectedTrail == null || currentTrailPoints.isEmpty()) return
        val currentLatLng = LatLng(location.latitude, location.longitude)
        val totalLength = SphericalUtil.computeLength(currentTrailPoints)
        var minDistance = Double.MAX_VALUE
        var closestPointIndex = 0
        for (i in currentTrailPoints.indices) {
            val dist = SphericalUtil.computeDistanceBetween(currentLatLng, currentTrailPoints[i])
            if (dist < minDistance) {
                minDistance = dist
                closestPointIndex = i
            }
        }
        val distanceCovered = SphericalUtil.computeLength(currentTrailPoints.subList(0, closestPointIndex + 1))
        val percentage = (distanceCovered / totalLength * 100.0).toInt().coerceIn(0, 100)
        val remainingDistance = totalLength - distanceCovered
        val speedMps = if (location.speed > 0.5) location.speed.toDouble() else 0.97
        val minutesToFinish = (remainingDistance / speedMps / 60.0).toInt()
        activity?.runOnUiThread {
            if (_binding != null) {
                val progressText = "$percentage% • Finish in ${minutesToFinish}m"
                binding.tvProgressPercentage.text = progressText
                binding.progressBarHiking.progress = percentage
            }
        }
    }

    private fun startLocationUpdates() {
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        val req = LocationRequest.Builder(5000)
            .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
            .build()
        fusedLocationClient.requestLocationUpdates(req, locationCallback, Looper.getMainLooper())
    }

    private fun stopLocationUpdates() {
        fusedLocationClient.removeLocationUpdates(locationCallback)
    }

    private fun setupBuddyTracking() {
        buddyTrackingListener = firebaseDb.child("active_hikes").addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!isAdded || _binding == null) return
                val currentUserId = FirebaseAuth.getInstance().currentUser?.uid
                val activeBuddyIds = mutableSetOf<String>()
                snapshot.children.forEach { buddySnap ->
                    val buddyId = buddySnap.key ?: return@forEach
                    if (buddyId == currentUserId) return@forEach
                    activeBuddyIds.add(buddyId)
                    val lat = buddySnap.child("lat").getValue(Double::class.java) ?: return@forEach
                    val lon = buddySnap.child("lon").getValue(Double::class.java) ?: return@forEach
                    val name = buddySnap.child("fullname").getValue(String::class.java) ?: "Buddy"
                    updateBuddyOnMap(buddyId, name, LatLng(lat, lon))
                }
                val toRemove = buddyMarkers.keys.filter { it !in activeBuddyIds }
                toRemove.forEach { id ->
                    buddyMarkers[id]?.remove()
                    buddyMarkers.remove(id)
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
    }

    private fun updateBuddyOnMap(id: String, name: String, position: LatLng, isOffline: Boolean = false) {
        if (buddyMarkers.containsKey(id)) {
            buddyMarkers[id]?.position = position
        } else {
            val label = if (isOffline) getString(R.string.hiker_last_seen_format, name) else name
            val icon = bitmapDescriptorFromVector(requireContext(), if (isOffline) R.drawable.ic_hiker_offline else R.drawable.ic_hiker_buddy)
            val marker = mMap.addMarker(MarkerOptions().position(position).title(label).icon(icon))
            if (marker != null) buddyMarkers[id] = marker
        }
    }

    private fun loadOfflineBuddies() {
        lifecycleScope.launch {
            val buddies = repository.getOfflineBuddies()
            buddies.forEach { buddy ->
                if (!buddyMarkers.containsKey(buddy.userId)) {
                    updateBuddyOnMap(buddy.userId, buddy.fullName, LatLng(buddy.lastLat, buddy.lastLon), true)
                }
            }
        }
    }

    private fun showEmergencyBottomSheet() {
        val dialog = BottomSheetDialog(requireContext())
        val view = layoutInflater.inflate(R.layout.bottom_sheet_emergency, binding.root as? ViewGroup, false)
        view.findViewById<MaterialCardView>(R.id.alert_sos).setOnClickListener { sendEmergencyAlert("SOS"); dialog.dismiss() }
        view.findViewById<MaterialCardView>(R.id.alert_hazard).setOnClickListener { reportCommunityHazard(); dialog.dismiss() }
        view.findViewById<MaterialCardView>(R.id.alert_medical).setOnClickListener { sendEmergencyAlert("MEDICAL"); dialog.dismiss() }
        view.findViewById<View>(R.id.cancel_alert_btn).setOnClickListener { dialog.dismiss() }
        dialog.setContentView(view)
        dialog.show()
    }

    private fun sendEmergencyAlert(type: String) {
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        fusedLocationClient.lastLocation.addOnSuccessListener { location ->
            location?.let {
                val user = FirebaseAuth.getInstance().currentUser
                val userId = user?.uid ?: ""
                val userName = user?.displayName ?: "Hiker"
                val alert = mapOf(
                    "userId" to userId,
                    "userName" to userName,
                    "type" to type,
                    "lat" to it.latitude,
                    "lon" to it.longitude,
                    "timestamp" to ServerValue.TIMESTAMP,
                    "status" to "PENDING"
                )
                if (userId.isNotEmpty()) firebaseDb.child("hikers").child(userId).child("status").setValue("SOS")
                firebaseDb.child("sos_alerts").child(userId).setValue(alert)
                
                val mapsLink = "https://maps.google.com/?q=${it.latitude},${it.longitude}"
                val message = "🚨 SOS: $type ALERT!\nHiker: $userName\nLocation: $mapsLink\n(Sent via SabayGala Safety Monitor)"
                
                val responderNumber = selectedTrail?.trail?.responderPhone ?: "09707643545" 
                smsQueueManager.sendSms(responderNumber, message, isHighPriority = true)

                val inputData = Data.Builder()
                    .putString("type", type)
                    .putDouble("lat", it.latitude)
                    .putDouble("lon", it.longitude)
                    .build()
                val emergencyWork = OneTimeWorkRequestBuilder<EmergencyWorker>()
                    .setInputData(inputData)
                    .build()
                WorkManager.getInstance(requireContext()).enqueue(emergencyWork)

                Toast.makeText(requireContext(), "Emergency Alert Sent!", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun reportCommunityHazard() {
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        fusedLocationClient.lastLocation.addOnSuccessListener { location ->
            location?.let {
                val user = FirebaseAuth.getInstance().currentUser
                val hazard = mapOf(
                    "reporterId" to (user?.uid ?: ""),
                    "reporterName" to (user?.displayName ?: "Hiker"),
                    "lat" to it.latitude,
                    "lon" to it.longitude,
                    "timestamp" to ServerValue.TIMESTAMP,
                    "trailId" to (selectedTrail?.trail?.id ?: "Unknown")
                )
                firebaseDb.child("community_hazards").push().setValue(hazard)
                Toast.makeText(requireContext(), getString(R.string.hazard_reported_community), Toast.LENGTH_LONG).show()
                
                calculateSafestPath(it)
            }
        }
    }

    private fun calculateSafestPath(currentLocation: Location) {
        if (selectedTrail == null) return
        
        viewLifecycleOwner.lifecycleScope.launch {
            val nodes = selectedTrail!!.nodes.map { TrailNode(it.id, it.name, it.latitude, it.longitude, it.isCheckpoint, it.description) }
            val edges = selectedTrail!!.edges.map { TrailEdge(it.startNodeId, it.endNodeId, it.distanceMeters, it.difficultyMultiplier, it.hazardMultiplier) }
            
            val algorithm = DijkstraAlgorithm(nodes, edges)
            val startNode = nodes.minByOrNull { node ->
                val results = FloatArray(1)
                Location.distanceBetween(currentLocation.latitude, currentLocation.longitude, node.latitude, node.longitude, results)
                results[0]
            }
            
            val endNodeId = nodes.lastOrNull()?.id ?: return@launch
            
            if (startNode != null) {
                val path = algorithm.findPath(startNode.id, endNodeId)
                if (path.isNotEmpty()) {
                    drawSafestPath(path)
                }
            }
        }
    }

    private fun drawSafestPath(path: List<TrailNode>) {
        activity?.runOnUiThread {
            safestPathPolyline?.remove()
            val polyOptions = PolylineOptions()
                .width(18f)
                .color(Color.YELLOW)
                .pattern(listOf(Dash(30f), Gap(20f)))
                .zIndex(150f)
            
            path.forEach { node ->
                polyOptions.add(LatLng(node.latitude, node.longitude))
            }
            
            safestPathPolyline = mMap.addPolyline(polyOptions)
            Toast.makeText(requireContext(), "Safest path calculated and shown in yellow.", Toast.LENGTH_LONG).show()
        }
    }

    data class GearShopData(
        val name: String,
        val description: String,
        val gearList: List<String>
    )

    private fun showNearbyGearShops() {
        gearShopMarkers.forEach { it.remove() }
        gearShopMarkers.clear()
        
        viewLifecycleOwner.lifecycleScope.launch {
            val shops = repository.getGearShops()
            
            if (shops.isEmpty()) {
                // FALLBACK: If Firebase is empty, use the established Bataan gear shop data
                val fallbackShops = listOf(
                    GearShopData("Basecamp Bataan", "Outdoor gear and camping supplies in Balanga.", listOf("Tents", "Backpacks", "Sleeping Bags")),
                    GearShopData("Mariveles Outdoor Hub", "Trekking poles and snacks for Tarak Ridge.", listOf("Poles", "First Aid", "Headlamps")),
                    GearShopData("Vista Mall Bataan", "Premium brands like The North Face and Columbia.", listOf("Hiking Shoes", "Jackets", "GPS Watches")),
                    GearShopData("Bagac Gear Rentals", "Affordable local rental options.", listOf("Mats", "Cookware", "Hammocks"))
                )
                
                val fallbackLocs = listOf(
                    LatLng(14.6766, 120.5404),
                    LatLng(14.4333, 120.4833),
                    LatLng(14.6811, 120.5375),
                    LatLng(14.4442, 120.5833)
                )

                val icon = bitmapDescriptorFromVector(requireContext(), R.drawable.ic_gear_store)
                for (i in fallbackShops.indices) {
                    val marker = mMap.addMarker(MarkerOptions().position(fallbackLocs[i]).title(fallbackShops[i].name).icon(icon))
                    marker?.let {
                        it.tag = fallbackShops[i]
                        gearShopMarkers.add(it)
                    }
                }
                
                // Still try to sync for next time
                repository.syncGearShops()
                return@launch
            }

            val icon = bitmapDescriptorFromVector(requireContext(), R.drawable.ic_gear_store)
            
            shops.forEach { shop ->
                val pos = LatLng(shop.latitude, shop.longitude)
                val marker = mMap.addMarker(
                    MarkerOptions()
                        .position(pos)
                        .title(shop.name)
                        .snippet(shop.description)
                        .icon(icon)
                )
                marker?.let {
                    it.tag = GearShopData(shop.name, shop.description, shop.gearList.split(",").map { it.trim() })
                    gearShopMarkers.add(it)
                }
            }

            if (gearShopMarkers.isNotEmpty()) {
                val builder = LatLngBounds.Builder()
                gearShopMarkers.forEach { builder.include(it.position) }
                mMap.animateCamera(CameraUpdateFactory.newLatLngBounds(builder.build(), 200))
            }
        }
    }

    private fun showGearShopDetailsBottomSheet(shop: GearShopData) {
        val dialog = BottomSheetDialog(requireContext())
        val view = layoutInflater.inflate(R.layout.bottom_sheet_gear_shop, null)
        
        val tvName = view.findViewById<TextView>(R.id.shop_name)
        val tvDesc = view.findViewById<TextView>(R.id.shop_description)
        val chipGroup = view.findViewById<ChipGroup>(R.id.shop_gear_chips)
        val ivImage = view.findViewById<ImageView>(R.id.shop_image)

        tvName.text = shop.name
        tvDesc.text = shop.description
        ivImage.setImageResource(R.drawable.ic_trail_placeholder)

        chipGroup.removeAllViews()
        shop.gearList.forEach { gearItem ->
            val chip = Chip(requireContext()).apply {
                text = gearItem
                isCheckable = false
                chipBackgroundColor = ContextCompat.getColorStateList(requireContext(), R.color.pale_green)
                setTextColor(ContextCompat.getColor(requireContext(), R.color.forest_green))
            }
            chipGroup.addView(chip)
        }

        dialog.setContentView(view)
        dialog.show()
    }

    private fun bitmapDescriptorFromVector(context: Context, vectorResId: Int): BitmapDescriptor? {
        val vectorDrawable = ContextCompat.getDrawable(context, vectorResId) ?: return null
        vectorDrawable.setBounds(0, 0, vectorDrawable.intrinsicWidth, vectorDrawable.intrinsicHeight)
        val bitmap = Bitmap.createBitmap(vectorDrawable.intrinsicWidth, vectorDrawable.intrinsicHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        vectorDrawable.draw(canvas)
        return BitmapDescriptorFactory.fromBitmap(bitmap)
    }

    private fun loadAndSelectTrail(trailId: String) {
        clearMapArtifacts()
        viewLifecycleOwner.lifecycleScope.launch {
            Log.d("MapFragment", "Loading trail: $trailId")
            val trail = repository.getTrailById(trailId) ?: return@launch
            selectedTrail = trail
            
            activity?.runOnUiThread {
                if (_binding == null || !::mMap.isInitialized) return@runOnUiThread
                
                binding.mtnName.text = trail.trail.name
                binding.mtnElevation.text = "${trail.trail.elevation}m"
                binding.mtnDistance.text = "${trail.trail.distanceKm}km"
                binding.mtnDifficulty.text = "${trail.trail.difficulty} (${trail.trail.difficultyScale}/9)"
                
                binding.trailStatsContainer.visibility = View.VISIBLE
                binding.btnDownloadMap.visibility = View.VISIBLE
                binding.trailStatusText.text = "📍 Trail Selected: ${trail.trail.name}"
                
                trailPolyline?.remove()
                nodeMarkers.forEach { it.remove() }
                nodeMarkers.clear()
                currentTrailPoints.clear()
                
                val trailColor = try { trail.trail.color.toColorInt() } catch (e: Exception) { Color.parseColor("#4CAF50") }
                
                val polyOptions = PolylineOptions().width(14f).color(trailColor).geodesic(true).zIndex(100f)
                
                // FIXED: Use a more stable sorting for trail nodes (natural string sort for tarak_1, tarak_2)
                val sortedNodes = trail.nodes.sortedBy { node ->
                    node.id.filter { it.isDigit() }.toIntOrNull() ?: 0
                }
                
                if (sortedNodes.isEmpty()) {
                    Log.w("MapFragment", "Trail nodes are empty for $trailId")
                }

                sortedNodes.forEach { node ->
                    val latLng = LatLng(node.latitude, node.longitude)
                    polyOptions.add(latLng)
                    currentTrailPoints.add(latLng)
                    
                    if (node.isCheckpoint || node.name.isNotEmpty()) {
                        val marker = mMap.addMarker(MarkerOptions()
                            .position(latLng)
                            .title(node.name)
                            .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN)))
                        marker?.let { nodeMarkers.add(it) }
                    }
                }
                
                if (currentTrailPoints.isNotEmpty()) {
                    trailPolyline = mMap.addPolyline(polyOptions)
                    val boundsBuilder = LatLngBounds.builder()
                    currentTrailPoints.forEach { boundsBuilder.include(it) }
                    mMap.animateCamera(CameraUpdateFactory.newLatLngBounds(boundsBuilder.build(), 150))
                    Log.d("MapFragment", "Polyline drawn with ${currentTrailPoints.size} points")
                } else {
                    Toast.makeText(requireContext(), "Trail has no path data.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun updateUserLocationOnMap(location: Location) {
        if (!::mMap.isInitialized) return
        val latLng = LatLng(location.latitude, location.longitude)
        if (userLocationMarker == null) {
            userLocationMarker = mMap.addMarker(MarkerOptions().position(latLng).title("You").icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_BLUE)))
        } else {
            userLocationMarker?.position = latLng
        }
    }

    private fun clearMapArtifacts() {
        if (!::mMap.isInitialized) return
        
        // Remove polylines
        trailPolyline?.remove()
        trailPolyline = null
        recordingPolyline?.remove()
        recordingPolyline = null
        safestPathPolyline?.remove()
        safestPathPolyline = null

        // Remove node markers
        nodeMarkers.forEach { it.remove() }
        nodeMarkers.clear()
        
        // Clear data lists
        currentTrailPoints.clear()
        recordedTrailPoints.clear()
    }

    override fun onDestroyView() {
        adminAlertListener?.let { firebaseDb.child("admin_alerts").removeEventListener(it) }
        buddyTrackingListener?.let { firebaseDb.child("active_hikes").removeEventListener(it) }
        stopLocationUpdates()
        super.onDestroyView()
        _binding = null
    }
}
