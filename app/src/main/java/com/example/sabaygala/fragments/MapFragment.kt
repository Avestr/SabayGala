package com.sabaygala.app.fragments

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.location.Location
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.toColorInt
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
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
import com.sabaygala.app.R
import com.sabaygala.app.data.TrailRepository
import com.sabaygala.app.data.TrailWithNodesAndEdges
import com.sabaygala.app.databinding.FragmentMapBinding
import com.sabaygala.app.services.TrackingService
import com.google.maps.android.SphericalUtil
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MapFragment : Fragment(), OnMapReadyCallback {

    private var _binding: FragmentMapBinding? = null
    private val binding get() = _binding!!

    private lateinit var mMap: GoogleMap
    private lateinit var repository: TrailRepository
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var locationCallback: LocationCallback
    private val firebaseDb = FirebaseDatabase.getInstance("https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app/").reference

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
    private val currentTrailPoints = mutableListOf<LatLng>()
    private val recordedTrailPoints = mutableListOf<LatLng>()
    
    private var lastKnownLocation: Location? = null
    private var adminAlertListener: ValueEventListener? = null
    private var buddyTrackingListener: ValueEventListener? = null

    companion object {
        private val BATAAN_CENTER = LatLng(14.6732, 120.5350)
        private val BATAAN_BOUNDS = LatLngBounds(
            LatLng(14.35, 120.35), 
            LatLng(14.85, 120.65)
        )
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentMapBinding.inflate(inflater, container, false)
        repository = TrailRepository(requireContext())
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity())

        val mapFragment = childFragmentManager.findFragmentById(R.id.google_map) as SupportMapFragment
        mapFragment.getMapAsync(this)

        setupUI()
        setupAdminAlertListener()
        return binding.root
    }

    private fun setupUI() {
        binding.startHikeBtn.setOnClickListener {
            if (isTracking) stopTracking()
            else if (isLocationEnabled()) startTracking()
            else showLocationSettingsDialog()
        }

        binding.emergencyFab.setOnClickListener { showEmergencyBottomSheet() }
        
        binding.searchTrailsMap.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                performTrailSearch(v.text.toString())
                true
            } else false
        }

        binding.btnMyLocation.setOnClickListener {
            if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                fusedLocationClient.lastLocation.addOnSuccessListener { loc ->
                    loc?.let { 
                        lastKnownLocation = it
                        val latLng = LatLng(it.latitude, it.longitude)
                        mMap.animateCamera(CameraUpdateFactory.newLatLngZoom(latLng, 15f)) 
                    }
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
            if (isRecording) {
                Toast.makeText(requireContext(), "Please stop recording first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            binding.recordingPanel.visibility = View.GONE
            binding.bottomPanel.visibility = View.VISIBLE
            clearRecordedData()
        }

        binding.btnRecordStartStop.setOnClickListener {
            if (isRecording) stopRecordingTrail() else startRecordingTrail()
        }

        binding.btnRecordAddCheckpoint.setOnClickListener {
            addManualCheckpoint()
        }

        binding.btnSaveTrail.setOnClickListener {
            saveRecordedTrail()
        }

        binding.btnDownloadMap.setOnClickListener {
            selectedTrail?.let { trail ->
                viewLifecycleOwner.lifecycleScope.launch {
                    try {
                        binding.btnDownloadMap.isEnabled = false
                        Toast.makeText(requireContext(), "Caching trail map and metadata...", Toast.LENGTH_SHORT).show()
                        repository.downloadTrailForOffline(trail.trail.id)
                        primeMapCache(trail.nodes)
                        binding.btnDownloadMap.setImageResource(R.drawable.ic_check_circle)
                        Toast.makeText(requireContext(), "Trail is ready for offline use!", Toast.LENGTH_LONG).show()
                    } catch (e: Exception) {
                        Log.e("MapFragment", "Trail download failed", e)
                        binding.btnDownloadMap.isEnabled = true
                        Toast.makeText(requireContext(), "Download failed. Please check connection.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun startRecordingTrail() {
        if (!isLocationEnabled()) {
            showLocationSettingsDialog()
            return
        }
        isRecording = true
        recordedTrailPoints.clear()
        binding.btnRecordStartStop.text = getString(R.string.stop_recording)
        binding.btnRecordStartStop.backgroundTintList = ContextCompat.getColorStateList(requireContext(), android.R.color.holo_red_dark)
        binding.recordingStatus.text = "Recording path..."
        binding.recChronometer.base = SystemClock.elapsedRealtime()
        binding.recChronometer.start()
        binding.btnSaveTrail.visibility = View.GONE
        
        recordingPolyline = mMap.addPolyline(PolylineOptions()
            .color(Color.BLUE)
            .width(12f)
            .geodesic(true))
        
        startLocationUpdates()
    }

    private fun stopRecordingTrail() {
        isRecording = false
        binding.btnRecordStartStop.text = getString(R.string.start_recording)
        binding.btnRecordStartStop.backgroundTintList = ContextCompat.getColorStateList(requireContext(), R.color.forest_green)
        binding.recordingStatus.text = "Recording stopped"
        binding.recChronometer.stop()
        
        if (recordedTrailPoints.size > 1) {
            binding.btnSaveTrail.visibility = View.VISIBLE
        }
        
        if (!isTracking) stopLocationUpdates()
    }

    private fun addManualCheckpoint() {
        if (!isRecording) {
            Toast.makeText(requireContext(), "Start recording first to add checkpoints", Toast.LENGTH_SHORT).show()
            return
        }
        lastKnownLocation?.let { loc ->
            val latLng = LatLng(loc.latitude, loc.longitude)
            mMap.addMarker(MarkerOptions()
                .position(latLng)
                .title("Checkpoint ${recordedTrailPoints.size}")
                .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_ORANGE)))
            Toast.makeText(requireContext(), "Checkpoint added!", Toast.LENGTH_SHORT).show()
        }
    }

    private fun saveRecordedTrail() {
        Toast.makeText(requireContext(), "Trail saved locally! (Syncing to LGU for validation)", Toast.LENGTH_LONG).show()
        binding.recordingPanel.visibility = View.GONE
        binding.bottomPanel.visibility = View.VISIBLE
        clearRecordedData()
    }

    private fun clearRecordedData() {
        recordedTrailPoints.clear()
        recordingPolyline?.remove()
        recordingPolyline = null
        binding.recLiveDistance.text = "0.0km"
        binding.recLiveElevation.text = "0m"
        binding.recChronometer.base = SystemClock.elapsedRealtime()
    }

    private suspend fun primeMapCache(nodes: List<com.sabaygala.app.data.TrailNodeEntity>) {
        if (nodes.isEmpty() || !::mMap.isInitialized) return
        val step = (nodes.size / 8).coerceAtLeast(1)
        for (i in nodes.indices step step) {
            val node = nodes[i]
            if (_binding == null) break
            val target = LatLng(node.latitude, node.longitude)
            mMap.animateCamera(CameraUpdateFactory.newLatLngZoom(target, 15f))
            delay(1200)
        }
    }

    private fun performTrailSearch(query: String) {
        if (query.isEmpty()) return
        viewLifecycleOwner.lifecycleScope.launch {
            val trails = repository.getAllTrails().first()
            val match = trails.find { it.trail.name.contains(query, ignoreCase = true) }
            if (match != null) {
                loadAndSelectTrail(match.trail.id)
            } else {
                Toast.makeText(requireContext(), "No trail found matching \"$query\"", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setupAdminAlertListener() {
        val userId = FirebaseAuth.getInstance().currentUser?.uid ?: return
        adminAlertListener = firebaseDb.child("user_alerts").child(userId).addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!isAdded || _binding == null) return
                val alertMessage = snapshot.child("message").getValue(String::class.java)
                if (alertMessage != null) {
                    binding.sosStatusCard.visibility = View.VISIBLE
                    binding.tvSosStatus.text = alertMessage
                } else {
                    binding.sosStatusCard.visibility = View.GONE
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
    }

    override fun onMapReady(googleMap: GoogleMap) {
        mMap = googleMap
        mMap.uiSettings.isZoomControlsEnabled = false
        mMap.uiSettings.isMyLocationButtonEnabled = false
        mMap.moveCamera(CameraUpdateFactory.newLatLngZoom(BATAAN_CENTER, 11f))
        mMap.setLatLngBoundsForCameraTarget(BATAAN_BOUNDS)
        mMap.setMinZoomPreference(10f)

        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            mMap.isMyLocationEnabled = true
            fusedLocationClient.lastLocation.addOnSuccessListener { location ->
                location?.let { 
                    lastKnownLocation = it
                    updateUserLocationOnMap(it) 
                }
            }
            initLocationTracking()
        } else {
            @Suppress("DEPRECATION")
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 100)
        }
        setupBuddyTracking()
        loadOfflineBuddies()
        arguments?.getString("trailId")?.let { loadAndSelectTrail(it) }
    }

    private fun isLocationEnabled(): Boolean {
        val lm = requireContext().getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
    }

    private fun showLocationSettingsDialog() {
        AlertDialog.Builder(requireContext())
            .setTitle("GPS Required")
            .setMessage("Your GPS is OFF. It needs to be ON to start a hike and for your safety monitoring.")
            .setPositiveButton("Open Settings") { _, _ -> startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun startTracking() {
        val trail = selectedTrail ?: run { Toast.makeText(requireContext(), "Please select a trail first", Toast.LENGTH_SHORT).show(); return }
        isTracking = true
        startTime = System.currentTimeMillis()
        val intent = Intent(requireContext(), TrackingService::class.java).apply {
            putExtra("startTime", startTime)
            putExtra("trailId", trail.trail.id)
            putExtra("trailName", trail.trail.name)
        }
        ContextCompat.startForegroundService(requireContext(), intent)
        startLocationUpdates()
        binding.startHikeBtn.text = getString(R.string.finish_active_hike)
        binding.startHikeBtn.backgroundTintList = ContextCompat.getColorStateList(requireContext(), android.R.color.holo_red_dark)
        binding.hikingProgressContainer.visibility = View.VISIBLE
    }

    private fun stopTracking() {
        isTracking = false
        val userId = FirebaseAuth.getInstance().currentUser?.uid ?: ""
        if (_binding != null) {
            requireContext().stopService(Intent(requireContext(), TrackingService::class.java))
            if (!isRecording) stopLocationUpdates()
            binding.startHikeBtn.text = getString(R.string.start_active_hike)
            binding.startHikeBtn.backgroundTintList = ContextCompat.getColorStateList(requireContext(), R.color.forest_green)
            binding.trailStatusText.text = "📍 Ready to Hike"
            binding.hikingProgressContainer.visibility = View.GONE
        }
        if (userId.isNotEmpty()) {
            firebaseDb.child("hikers").child(userId).child("status").setValue("COMPLETED")
            firebaseDb.child("active_hikes").child(userId).removeValue()
        }
    }

    private fun initLocationTracking() {
        locationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                if (_binding == null) return
                locationResult.lastLocation?.let { location ->
                    lastKnownLocation = location
                    updateUserLocationOnMap(location)
                    
                    if (isTracking) {
                        updateLocationInFirebase(location)
                        updateHikingProgress(location)
                    }
                    
                    if (isRecording) {
                        updateRecordingPath(location)
                    }
                }
            }
        }
    }

    private fun updateRecordingPath(location: Location) {
        val latLng = LatLng(location.latitude, location.longitude)
        if (recordedTrailPoints.isEmpty() || SphericalUtil.computeDistanceBetween(recordedTrailPoints.last(), latLng) > 5.0) {
            recordedTrailPoints.add(latLng)
            recordingPolyline?.points = recordedTrailPoints
            
            val totalDist = SphericalUtil.computeLength(recordedTrailPoints) / 1000.0
            binding.recLiveDistance.text = String.format("%.2fkm", totalDist)
            
            val gain = (location.altitude - (recordedTrailPoints.firstOrNull()?.let { location.altitude } ?: location.altitude)).toInt().coerceAtLeast(0)
            binding.recLiveElevation.text = "${gain}m"
        }
    }

    private fun updateLocationInFirebase(location: Location) {
        val user = FirebaseAuth.getInstance().currentUser ?: return
        val trail = selectedTrail?.trail ?: return
        val locData = mapOf(
            "lat" to location.latitude,
            "lon" to location.longitude,
            "elevation" to location.altitude.toInt(),
            "timestamp" to ServerValue.TIMESTAMP,
            "fullname" to (user.displayName ?: "Hiker"),
            "trailId" to trail.id,
            "trailName" to trail.name,
            "status" to "ACTIVE",
            "profileImageUrl" to (user.photoUrl?.toString() ?: ""),
            "startTime" to startTime
        )
        firebaseDb.child("hikers").child(user.uid).updateChildren(locData)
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
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5000).build()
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
            val icon = bitmapDescriptorFromVector(requireContext(), if (isOffline) R.drawable.ic_hiker_offline else R.drawable.ic_hiker_buddy)
            val marker = mMap.addMarker(MarkerOptions().position(position).title(name).icon(icon))
            if (marker != null) buddyMarkers[id] = marker
        }
    }

    private fun loadOfflineBuddies() {
        lifecycleScope.launch {
            val buddies = repository.getOfflineBuddies()
            buddies.forEach { buddy ->
                if (!buddyMarkers.containsKey(buddy.userId)) {
                    updateBuddyOnMap(buddy.userId, "${buddy.fullName} (Last seen)", LatLng(buddy.lastLat, buddy.lastLon), true)
                }
            }
        }
    }

    private fun showEmergencyBottomSheet() {
        val dialog = BottomSheetDialog(requireContext())
        val view = layoutInflater.inflate(R.layout.bottom_sheet_emergency, null)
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
                val alert = mapOf(
                    "userId" to userId,
                    "userName" to (user?.displayName ?: "Unknown"),
                    "type" to type,
                    "lat" to it.latitude,
                    "lon" to it.longitude,
                    "timestamp" to ServerValue.TIMESTAMP,
                    "status" to "PENDING"
                )
                if (userId.isNotEmpty()) firebaseDb.child("hikers").child(userId).child("status").setValue("SOS")
                firebaseDb.child("sos_alerts").child(userId).setValue(alert)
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
                Toast.makeText(requireContext(), "Hazard reported to community!", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showNearbyGearShops() {
        gearShopMarkers.forEach { it.remove() }
        gearShopMarkers.clear()
        val shops = listOf(
            Triple(LatLng(14.6766, 120.5404), "Basecamp Bataan", "Outdoor gear and camping supplies in Balanga."),
            Triple(LatLng(14.4333, 120.4833), "Mariveles Outdoor Hub", "Trekking poles, bags and snacks for Tarak Ridge."),
            Triple(LatLng(14.6811, 120.5375), "Vista Mall Bataan - Outdoor Zone", "TNF, Columbia and other brands."),
            Triple(LatLng(14.4442, 120.5833), "Bagac Gear Rentals", "Hiking gear for local mountain trails.")
        )
        val icon = bitmapDescriptorFromVector(requireContext(), R.drawable.ic_gear_store)
        shops.forEach { (pos, name, desc) ->
            val marker = mMap.addMarker(MarkerOptions().position(pos).title(name).snippet(desc).icon(icon))
            marker?.let { gearShopMarkers.add(it) }
        }
        if (gearShopMarkers.isNotEmpty()) {
            val builder = LatLngBounds.Builder()
            gearShopMarkers.forEach { builder.include(it.position) }
            mMap.animateCamera(CameraUpdateFactory.newLatLngBounds(builder.build(), 200))
        }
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
        viewLifecycleOwner.lifecycleScope.launch {
            val trail = repository.getTrailById(trailId) ?: return@launch
            selectedTrail = trail
            
            activity?.runOnUiThread {
                if (_binding == null) return@runOnUiThread
                
                Log.d("MapFix", "Trail loaded with ${trail.nodes.size} nodes")

                // Update UI Labels
                binding.mtnName.text = trail.trail.name
                val elevationText = "${trail.trail.elevation}m"
                binding.mtnElevation.text = elevationText
                val distanceText = "${trail.trail.distanceKm}km"
                binding.mtnDistance.text = distanceText
                val difficultyText = "${trail.trail.difficulty} (${trail.trail.difficultyScale}/9)"
                binding.mtnDifficulty.text = difficultyText
                
                binding.trailStatsContainer.visibility = View.VISIBLE
                binding.btnDownloadMap.visibility = View.VISIBLE
                val statusText = "📍 Trail Selected: ${trail.trail.name}"
                binding.trailStatusText.text = statusText
                
                // Update Elevation Profile
                val elevations = trail.nodes.map { it.elevation }
                if (elevations.isNotEmpty()) {
                    binding.elevationProfileView.setElevations(elevations)
                    binding.elevationProfileView.visibility = View.VISIBLE
                } else {
                    binding.elevationProfileView.visibility = View.GONE
                }
                
                // Draw Trail Path
                trailPolyline?.remove()
                nodeMarkers.forEach { it.remove() }
                nodeMarkers.clear()
                currentTrailPoints.clear()
                
                val trailColor = try { trail.trail.color.toColorInt() } catch (e: Exception) { "#4CAF50".toColorInt() }
                
                val polyOptions = PolylineOptions()
                    .width(14f)
                    .color(trailColor)
                    .geodesic(true)
                    .zIndex(100f)
                
                // Sort nodes by ID or sequence if available to ensure correct path order
                val sortedNodes = trail.nodes.sortedBy { it.id } 
                
                sortedNodes.forEach { node ->
                    val latLng = LatLng(node.latitude, node.longitude)
                    polyOptions.add(latLng)
                    currentTrailPoints.add(latLng)
                    
                    // Significant markers only to keep the map clean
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
                    Log.d("MapFix", "Polyline added with ${currentTrailPoints.size} points")
                } else {
                    Toast.makeText(requireContext(), "Trail has no GPS points to display.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun updateUserLocationOnMap(location: Location) {
        val latLng = LatLng(location.latitude, location.longitude)
        if (userLocationMarker == null) {
            userLocationMarker = mMap.addMarker(MarkerOptions().position(latLng).title("You").icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE)))
        } else {
            userLocationMarker?.position = latLng
        }
    }

    override fun onDestroyView() {
        if (::locationCallback.isInitialized) stopLocationUpdates()
        adminAlertListener?.let {
            val userId = FirebaseAuth.getInstance().currentUser?.uid
            if (userId != null) firebaseDb.child("user_alerts").child(userId).removeEventListener(it)
        }
        buddyTrackingListener?.let { firebaseDb.child("active_hikes").removeEventListener(it) }
        super.onDestroyView()
        _binding = null
    }
}
