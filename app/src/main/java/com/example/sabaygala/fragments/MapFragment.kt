package com.example.sabaygala.fragments

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.widget.Button
import com.example.sabaygala.algorithms.TrailMathUtils
import android.provider.Settings
import android.util.Log
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.*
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
import com.example.sabaygala.models.ActiveHikeHelper
import com.example.sabaygala.R
import com.example.sabaygala.data.TrailNodeEntity
import com.example.sabaygala.data.TrailRepository
import com.example.sabaygala.data.TrailWithNodesAndEdges
import com.example.sabaygala.databinding.FragmentMapBinding
import com.example.sabaygala.services.SmsQueueManager
import com.example.sabaygala.services.TrackingService
import com.example.sabaygala.models.TrailNode
import com.example.sabaygala.models.TrailEdge
import com.example.sabaygala.models.HikePost
import com.example.sabaygala.algorithms.DijkstraAlgorithm
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.widget.EditText
import android.widget.LinearLayout
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import com.example.sabaygala.data.TrailEntity
import com.example.sabaygala.data.TrailDatabase
import com.example.sabaygala.workers.AdminTrailValidationWorker
import com.google.maps.android.SphericalUtil
import com.example.sabaygala.workers.EmergencyWorker
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.maps.android.PolyUtil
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
    private var safestPathPolyline: Polyline? = null
    private val currentTrailPoints = mutableListOf<LatLng>()
    private val recordedTrailPoints = mutableListOf<LatLng>()

    // Recording Stats Tracking
    private var recordingDistanceMeters = 0.0
    private var recordingElevationGainMeters = 0
    private var recordingLastElevation: Double? = null
    private var recordingMaxAccuracyError = 0f
    
    // Live Activity Stats (from Service)
    private var lastServiceDistanceMeters = 0.0
    private var lastServiceElevationGain = 0
    private var lastServiceSpeed = 0f
    private var lastServiceAccuracy = 0f

    private var lastKnownLocation: Location? = null
    private var adminAlertListener: ValueEventListener? = null
    private var safetyStatusListener: ValueEventListener? = null
    private var checkpointStatusListener: ValueEventListener? = null
    private var buddyTrackingListener: ValueEventListener? = null
    private var accuracyCircle: Circle? = null
    
    private val trackingReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == TrackingService.ACTION_TRACKING_UPDATE) {
                val lat = intent.getDoubleExtra("lat", 0.0)
                val lon = intent.getDoubleExtra("lon", 0.0)
                val accuracy = intent.getFloatExtra("accuracy", 0f)
                val speed = intent.getFloatExtra("speed", 0f)
                val dist = intent.getDoubleExtra("dist", 0.0)
                val gain = intent.getIntExtra("gain", 0)
                val isRec = intent.getBooleanExtra("isRecording", false)
                val waypointsCount = intent.getIntExtra("waypointsCount", 0)

                lastServiceDistanceMeters = dist
                lastServiceElevationGain = gain
                lastServiceSpeed = speed
                lastServiceAccuracy = accuracy

                updateTrackingUIState()
                updateLiveUI(lat, lon, accuracy, speed, dist, gain, isRec, waypointsCount)
            }
        }
    }
    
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
        clearStaleBuddiesFromDb()
        
        // REQUIREMENT J: Register Receiver for Background Updates
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requireContext().registerReceiver(trackingReceiver, IntentFilter(TrackingService.ACTION_TRACKING_UPDATE), Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            requireContext().registerReceiver(trackingReceiver, IntentFilter(TrackingService.ACTION_TRACKING_UPDATE))
        }
        
        // Sync UI with TrackingService state
        isTracking = TrackingService.isTracking
        updateTrackingUIState()
        if (isTracking) {
            startLocationUpdates()
        }

        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        // Handle argument-based trail selection
        pendingTrailId = arguments?.getString("trailId")
    }

    private fun updateTrackingUIState() {
        if (_binding == null) return
        if (isTracking) {
            binding.startHikeBtn.text = getString(R.string.finish_active_hike)
            binding.hikingProgressContainer.visibility = View.VISIBLE
            binding.btnPauseHike.visibility = View.VISIBLE
            if (TrackingService.isPaused) {
                binding.btnPauseHike.text = getString(R.string.resume_hike)
                binding.btnPauseHike.backgroundTintList = ContextCompat.getColorStateList(requireContext(), R.color.forest_green)
                binding.trailStatusText.text = "Hike Paused"
            } else {
                binding.btnPauseHike.text = getString(R.string.pause_hike)
                binding.btnPauseHike.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FF9800"))
                binding.trailStatusText.text = if (selectedTrail != null) "Hiking on ${selectedTrail?.trail?.name}" else "Hiking Active"
            }
        } else {
            binding.startHikeBtn.text = getString(R.string.start_active_hike)
            binding.hikingProgressContainer.visibility = View.GONE
            binding.btnPauseHike.visibility = View.GONE
        }
    }

    private fun setupUI() {
        binding.startHikeBtn.setOnClickListener {
            if (!isTracking) {
                showSafetyDisclosureDialog { startTracking() }
            } else {
                stopTracking()
            }
        }

        binding.btnPauseHike.setOnClickListener {
            if (!isTracking) return@setOnClickListener
            val intent = Intent(requireContext(), TrackingService::class.java).apply {
                action = if (!TrackingService.isPaused) TrackingService.ACTION_PAUSE_TRACKING else TrackingService.ACTION_RESUME_TRACKING
            }
            requireContext().startService(intent)
            updateTrackingUIState()
        }

        binding.searchTrailsMap.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                performTrailSearch(binding.searchTrailsMap.text.toString().trim())
                true
            } else false
        }

        binding.btnDownloadMap.setOnClickListener {
            selectedTrail?.let {
                viewLifecycleOwner.lifecycleScope.launch {
                    repository.downloadTrailForOffline(it.trail.id)
                    primeMapCache(it.nodes)
                    binding.trailStatusText.text = getString(R.string.label_trail_saved_offline)
                    Toast.makeText(requireContext(), getString(R.string.msg_trail_saved_offline_format, it.trail.name), Toast.LENGTH_LONG).show()
                }
            }
        }

        binding.sideBtnRecord.setOnClickListener {
            binding.bottomPanel.visibility = View.GONE
            binding.recordingPanel.visibility = View.VISIBLE
        }

        binding.sideBtnEmergency.setOnClickListener {
            showEmergencyBottomSheet()
        }

        binding.btnFindGear.setOnClickListener {
            showNearbyGearShops()
        }

        binding.btnCloseRecording.setOnClickListener {
            binding.recordingPanel.visibility = View.GONE
            binding.bottomPanel.visibility = View.VISIBLE
        }

        binding.btnCollapseRecording.setOnClickListener {
            binding.recordingPanel.visibility = View.GONE
            binding.sideBtnExpand.visibility = View.VISIBLE
        }

        binding.btnRecordStartStop.setOnClickListener {
            if (!isRecording) startRecordingTrailPro()
            else stopRecordingTrailPro()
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
                    } ?: Toast.makeText(requireContext(), getString(R.string.msg_gps_waiting), Toast.LENGTH_SHORT).show()
                }
            } else {
                lastKnownLocation?.let {
                    mMap.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(it.latitude, it.longitude), 15f))
                }
            }
        }
        
        binding.btnCollapseToggle.setOnClickListener {
            // Minimize logic: Completely hide bottom panel
            binding.bottomPanel.visibility = View.GONE
            binding.sideBtnExpand.visibility = View.VISIBLE
        }

        binding.sideBtnExpand.setOnClickListener {
            // Expand logic: Restore bottom panel
            binding.bottomPanel.visibility = View.VISIBLE
            binding.sideBtnExpand.visibility = View.GONE
        }
    }

    private fun startRecordingTrailPro() {
        clearMapArtifacts()
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            checkLocationPermissions()
            return
        }
        if (!isLocationEnabled()) {
            showLocationSettingsDialog()
            return
        }

        val intent = Intent(requireContext(), TrackingService::class.java).apply {
            action = "ACTION_START_RECORDING"
            putExtra("startTime", System.currentTimeMillis())
        }
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            requireContext().startForegroundService(intent)
        } else {
            requireContext().startService(intent)
        }

        isRecording = true
        isTracking = true
        binding.btnRecordStartStop.text = getString(R.string.stop_recording)
        binding.recordingStatus.text = getString(R.string.recording_path)
        binding.recChronometer.base = SystemClock.elapsedRealtime()
        binding.recChronometer.start()
        binding.gpsStatusPanel.visibility = View.VISIBLE
        
        Toast.makeText(requireContext(), "Pro Recording Started!", Toast.LENGTH_SHORT).show()
    }

    private fun stopRecordingTrailPro() {
        // Logic to stop the service for recording
        requireContext().stopService(Intent(requireContext(), TrackingService::class.java))
        isRecording = false
        isTracking = false
        binding.btnRecordStartStop.text = getString(R.string.start_recording)
        binding.recChronometer.stop()
        binding.gpsStatusPanel.visibility = View.GONE
        
        // Show summary but marked as recording-based (for admin validation form)
        showHikeSummaryDialog(isFromActivity = false)
    }

    private fun updateLiveUI(lat: Double, lon: Double, accuracy: Float, speed: Float, dist: Double, gain: Int, isRec: Boolean, waypoints: Int) {
        if (!::mMap.isInitialized || _binding == null) return
        
        val latLng = LatLng(lat, lon)
        
        // G) GPS Accuracy Indicator & Halo
        updateAccuracyHalo(latLng, accuracy)
        binding.tvGpsAccuracy.text = "GPS: ±${accuracy.toInt()}m"
        val signalColor = when {
            accuracy < 10 -> Color.GREEN
            accuracy < 20 -> Color.YELLOW
            else -> Color.RED
        }
        binding.ivGpsSignal.setColorFilter(signalColor)

        if (isRec) {
            if (accuracy > recordingMaxAccuracyError) recordingMaxAccuracyError = accuracy
            
            binding.recLiveDistance.text = "%.2fkm".format(dist / 1000.0)
            binding.recLiveElevation.text = "+${gain}m"
            binding.recLiveSpeed.text = "%.1f km/h".format(speed * 3.6)
            binding.recLiveAccuracy.text = "±${accuracy.toInt()}m"
            binding.recLiveWaypoints.text = waypoints.toString()

            // Draw real-time path (smoothed to prevent zigzag visual artifacts)
            recordedTrailPoints.add(latLng)
            val smoothedPoints = TrailMathUtils.filterPointsByDistance(recordedTrailPoints, 4.0)
            if (recordingPolyline == null) {
                recordingPolyline = mMap.addPolyline(PolylineOptions().color(Color.RED).width(10f).zIndex(200f))
            }
            recordingPolyline?.points = smoothedPoints
        }
    }

    private fun updateAccuracyHalo(position: LatLng, accuracy: Float) {
        if (accuracyCircle == null) {
            accuracyCircle = mMap.addCircle(CircleOptions()
                .center(position)
                .radius(accuracy.toDouble())
                .fillColor(Color.argb(50, 0, 150, 255))
                .strokeColor(Color.argb(100, 0, 150, 255))
                .strokeWidth(2f)
                .zIndex(100f))
        } else {
            accuracyCircle?.center = position
            accuracyCircle?.radius = accuracy.toDouble()
        }
    }

    private fun showHikeSummaryDialog(isFromActivity: Boolean) {
        val dialog = BottomSheetDialog(requireContext())
        val view = layoutInflater.inflate(R.layout.dialog_hike_summary, binding.root as? ViewGroup, false)
        dialog.setContentView(view)

        // REQUIREMENT: Differentiate Activity vs Recording
        val adminDisclaimer = view.findViewById<TextView>(R.id.tv_admin_disclaimer)
        val etTrailName = view.findViewById<EditText>(R.id.et_sum_trail_name)
        val tvShareVisibilityLabel = view.findViewById<TextView>(R.id.tv_label_share_visibility)
        val visibilitySpinner = view.findViewById<Spinner>(R.id.spinner_share_visibility)
        val btnSubmit = view.findViewById<Button>(R.id.btn_sum_post)
        
        if (isFromActivity) {
            adminDisclaimer.visibility = View.GONE
            tvShareVisibilityLabel?.visibility = View.VISIBLE
            visibilitySpinner.visibility = View.VISIBLE
            btnSubmit.text = getString(R.string.btn_share_adventure)
            etTrailName.setText(selectedTrail?.trail?.name ?: "My Hike")
            etTrailName.isEnabled = false // User shouldn't change trail name for an existing trail activity
        } else {
            adminDisclaimer.visibility = View.VISIBLE
            tvShareVisibilityLabel?.visibility = View.GONE
            visibilitySpinner.visibility = View.GONE
            btnSubmit.text = getString(R.string.btn_submit_for_approval)
            etTrailName.hint = "New Trail Name"
        }

        // Requirement: Accuracy warning
        if (recordingMaxAccuracyError > 20f || lastServiceAccuracy > 20f) {
            view.findViewById<TextView>(R.id.tv_sum_gps_warning).visibility = View.VISIBLE
        }

        // Populate with final stats
        val finalDist = if (isFromActivity) {
            "%.2f km".format(lastServiceDistanceMeters / 1000.0)
        } else {
            "%.2f km".format(recordingDistanceMeters / 1000.0)
        }
        
        val finalGain = if (isFromActivity) {
            "+${lastServiceElevationGain}m"
        } else {
            "+${recordingElevationGainMeters}m"
        }

        view.findViewById<TextView>(R.id.sum_distance).text = finalDist
        view.findViewById<TextView>(R.id.sum_gain).text = finalGain
        
        // Fix Time Calculation
        val elapsedMillis = if (isFromActivity) {
            if (startTime > 0) System.currentTimeMillis() - startTime else 0L
        } else {
            SystemClock.elapsedRealtime() - binding.recChronometer.base
        }
        
        // Safety check for negative or extreme values
        val sanitizedMillis = if (elapsedMillis < 0 || elapsedMillis > 86400000) 0L else elapsedMillis
        
        val totalSeconds = sanitizedMillis / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        
        val timeString = if (hours > 0) {
            String.format(Locale.getDefault(), "%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
        }
        view.findViewById<TextView>(R.id.sum_time).text = timeString

        // Set up Spinners
        val surfaceSpinner = view.findViewById<Spinner>(R.id.spinner_surface)
        val surfaceOptions = arrayOf("Dirt", "Rocky", "Paved", "Mixed", "Technical")
        val surfaceAdapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, surfaceOptions)
        surfaceAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        surfaceSpinner.adapter = surfaceAdapter

        val visibilityOptions = arrayOf("Public Community", "Matches Only", "Private (Save Only)")
        val visibilityAdapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, visibilityOptions)
        visibilityAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        visibilitySpinner.adapter = visibilityAdapter

        val hazardGroup = view.findViewById<ChipGroup>(R.id.chip_group_hazards)
        val waterSwitch = view.findViewById<SwitchMaterial>(R.id.switch_water_access)

        btnSubmit.setOnClickListener {
            val name = etTrailName.text.toString().trim()
            val note = view.findViewById<EditText>(R.id.et_sum_note).text.toString().trim()
            val surface = surfaceSpinner.selectedItem.toString()
            
            val selectedHazards = mutableListOf<String>()
            for (i in 0 until hazardGroup.childCount) {
                val chip = hazardGroup.getChildAt(i) as? Chip
                if (chip?.isChecked == true) {
                    selectedHazards.add(chip.text.toString())
                }
            }
            val hazardStr = selectedHazards.joinToString(", ")
            val waterAccess = waterSwitch.isChecked

            if (name.isEmpty()) {
                Toast.makeText(requireContext(), "Please enter a trail name", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (isFromActivity) {
                val visibility = if (visibilitySpinner.selectedItemPosition == 0) "public" else "matches"
                postActivityToCommunity(name, note, surface, visibility, timeString, hazardStr, waterAccess)
            } else {
                saveAndUploadTrail(name, note, surface, timeString, hazardStr, waterAccess)
            }
            dialog.dismiss()
        }
        
        view.findViewById<Button>(R.id.btn_sum_discard).setOnClickListener {
            clearMapArtifacts()
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun postActivityToCommunity(name: String, note: String, surface: String, visibility: String, duration: String, hazards: String, waterAccess: Boolean) {
        val user = FirebaseAuth.getInstance().currentUser ?: return
        val postId = "activity_${System.currentTimeMillis()}"
        
        // Build rich content including surface and hazards
        val richContent = buildString {
            append(note)
            if (hazards.isNotEmpty()) append("\n\nHazards: $hazards")
            if (waterAccess) append("\nWater Source: Available")
            append("\nSurface: $surface")
            append("\nDuration: $duration")
        }

        val durationMillis = if (startTime > 0) System.currentTimeMillis() - startTime else 0L
        val durationMinutes = durationMillis / 60000L
        val distanceKm = lastServiceDistanceMeters / 1000.0
        val elevationGain = lastServiceElevationGain
        val simplifiedPoints = TrailMathUtils.simplifyPath(recordedTrailPoints, 2.0)
        val encodedPolyline = if (simplifiedPoints.isNotEmpty()) PolyUtil.encode(simplifiedPoints) else ""

        val hikePost = HikePost(
            postId = postId,
            userId = user.uid,
            userName = user.displayName ?: "Hiker",
            userAvatar = user.photoUrl?.toString(),
            trailName = name,
            content = richContent,
            trailLocation = selectedTrail?.trail?.location ?: "Bataan",
            difficulty = selectedTrail?.trail?.difficulty ?: "Moderate",
            visibility = visibility,
            hikeTime = duration,
            timestamp = ServerValue.TIMESTAMP,
            distanceKm = distanceKm,
            elevationGain = elevationGain,
            durationMinutes = durationMinutes,
            encodedPolyline = encodedPolyline
        )
        
        firebaseDb.child("posts").child(postId).setValue(hikePost)
        
        Toast.makeText(requireContext(), "Activity shared with the community!", Toast.LENGTH_LONG).show()
        clearMapArtifacts()
        binding.trailStatsContainer.visibility = View.GONE
        binding.btnDownloadMap.visibility = View.GONE
        binding.mtnName.text = getString(R.string.select_trail)
        binding.trailStatusText.text = getString(R.string.select_trail_to_begin)
        
        // Reset activity state
        startTime = 0
        lastServiceDistanceMeters = 0.0
        lastServiceElevationGain = 0
    }

    private fun saveAndUploadTrail(name: String, note: String, surface: String, duration: String, hazards: String, waterAccess: Boolean) {
        val trailId = "trail_${System.currentTimeMillis()}"
        val finalDistance = calculatePathDistance(recordedTrailPoints)
        val currentUserId = FirebaseAuth.getInstance().currentUser?.uid
        
        // Dougals-Peucker Smoothing
        val smoothedPoints = TrailMathUtils.simplifyPath(recordedTrailPoints, 2.0)
        
        val fullDescription = buildString {
            append(note)
            if (duration.isNotEmpty()) append("\nDuration: $duration")
            if (hazards.isNotEmpty()) append("\nHazards: $hazards")
            if (waterAccess) append("\nWater Source: Available")
        }

        lifecycleScope.launch(Dispatchers.IO) {
            val db = TrailDatabase.getDatabase(requireContext())
            
            val trail = TrailEntity(
                id = trailId,
                name = name,
                description = fullDescription,
                distanceKm = finalDistance,
                durationSeconds = (SystemClock.elapsedRealtime() - binding.recChronometer.base) / 1000,
                elevationGain = recordingElevationGainMeters,
                surfaceType = surface,
                hazards = hazards,
                waterAccess = waterAccess,
                status = "pending",
                isValidated = false,
                creatorId = currentUserId
            )
            
            val nodes = smoothedPoints.mapIndexed { index: Int, p: LatLng ->
                TrailNodeEntity(
                    id = "${trailId}_$index",
                    trailId = trailId,
                    latitude = p.latitude,
                    longitude = p.longitude,
                    isCheckpoint = index == 0 || index == smoothedPoints.size - 1,
                    sequenceIndex = index
                )
            }
            
            // 1. Save locally to Room DB -> appears under "My Recorded" in DashboardFragment
            db.trailDao().insertTrail(trail)
            db.trailDao().insertNodes(nodes)
            
            // 2. Sync to Firebase 'pending_trails' node for Web Admin
            val remoteRef = firebaseDb.child("pending_trails").child(trailId)
            val remoteMap = mutableMapOf<String, Any>(
                "id" to trailId,
                "name" to name,
                "description" to fullDescription,
                "distanceKm" to finalDistance,
                "elevationGain" to recordingElevationGainMeters,
                "surfaceType" to surface,
                "hazards" to hazards,
                "waterAccess" to waterAccess,
                "status" to "pending",
                "isValidated" to false,
                "creatorId" to (currentUserId ?: ""),
                "creatorName" to (FirebaseAuth.getInstance().currentUser?.displayName ?: "Hiker"),
                "createdAt" to ServerValue.TIMESTAMP,
                "nodes" to nodes
            )
            remoteRef.setValue(remoteMap)

            // 3. Trigger background worker to upload trail submission for admin review
            val workRequest = OneTimeWorkRequestBuilder<AdminTrailValidationWorker>()
                .setInputData(Data.Builder().putString("trailId", trailId).build())
                .build()
            WorkManager.getInstance(requireContext()).enqueue(workRequest)
            
            withContext(Dispatchers.Main) {
                Toast.makeText(requireContext(), "Trail saved to 'My Recorded' and submitted for Admin Approval!", Toast.LENGTH_LONG).show()
                clearMapArtifacts()
                binding.recordingPanel.visibility = View.GONE
                binding.bottomPanel.visibility = View.VISIBLE
            }
        }
    }

    private fun addManualCheckpoint() {
        lastKnownLocation?.let { loc ->
            val context = requireContext()
            val et = EditText(context)
            et.hint = getString(R.string.hint_checkpoint_name)
            
            val container = LinearLayout(context)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            val margin = (24 * resources.displayMetrics.density).toInt()
            lp.setMargins(margin, margin / 2, margin, 0)
            container.addView(et, lp)

            AlertDialog.Builder(context)
                .setTitle(getString(R.string.dialog_checkpoint_title))
                .setMessage(getString(R.string.dialog_checkpoint_msg))
                .setView(container)
                .setPositiveButton(getString(R.string.btn_add)) { _, _ ->
                    val name = et.text.toString().trim().takeIf { it.isNotBlank() } ?: "Checkpoint ${recordedTrailPoints.size}"
                    val pos = LatLng(loc.latitude, loc.longitude)
                    val marker = mMap.addMarker(MarkerOptions()
                        .position(pos)
                        .title(name)
                        .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE)))
                    marker?.showInfoWindow()
                    
                    Toast.makeText(context, getString(R.string.msg_checkpoint_added_format, name), Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton(getString(R.string.btn_cancel), null)
                .show()
        }
    }

    private fun showSaveTrailDialog() {
        val dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_save_trail, binding.root as? ViewGroup, false)
        val etName = dialogView.findViewById<EditText>(R.id.etTrailName)
        val etDesc = dialogView.findViewById<EditText>(R.id.etTrailDescription)

        AlertDialog.Builder(requireContext())
            .setTitle(getString(R.string.dialog_save_recorded_title))
            .setView(dialogView)
            .setPositiveButton(getString(R.string.btn_save_trail)) { _, _ ->
                val name = etName.text.toString().trim()
                val desc = etDesc.text.toString().trim()
                if (name.isNotEmpty()) {
                    saveRecordedTrail(name, desc)
                } else {
                    Toast.makeText(requireContext(), getString(R.string.error_name_required), Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(getString(R.string.btn_cancel), null)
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
                isCheckpoint = index == 0 || index == recordedTrailPoints.size - 1,
                sequenceIndex = index
            )
        }

        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                TrailDatabase.getDatabase(requireContext()).trailDao().insertTrail(trailEntity)
                TrailDatabase.getDatabase(requireContext()).trailDao().insertNodes(nodeEntities)
                
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), getString(R.string.msg_trail_save_success), Toast.LENGTH_LONG).show()
                    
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
                    Toast.makeText(requireContext(), getString(R.string.error_save_failed_format, e.message), Toast.LENGTH_SHORT).show()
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
                Toast.makeText(requireContext(), getString(R.string.error_trail_not_found), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setupAdminAlertListener() {
        adminAlertListener = firebaseDb.child("admin_alerts").addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!isAdded) return
                val alert = snapshot.child("current_message").value?.toString()
                if (!alert.isNullOrEmpty()) {
                    Toast.makeText(requireContext(), getString(R.string.msg_admin_alert_format, alert), Toast.LENGTH_LONG).show()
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
        
        mMap.uiSettings.isZoomControlsEnabled = false
        mMap.uiSettings.isCompassEnabled = true
        mMap.uiSettings.isMyLocationButtonEnabled = false
        
        // Turn map view to Hybrid / Satellite view for trails/mountains visualization
        mMap.mapType = GoogleMap.MAP_TYPE_HYBRID
        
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
            Toast.makeText(requireContext(), getString(R.string.error_location_required_tracking), Toast.LENGTH_LONG).show()
            checkLocationPermissions()
            return
        }
        
        // 2. GPS ENABLED CHECK
        if (!isLocationEnabled()) {
            showLocationSettingsDialog()
            return
        }

        startTime = System.currentTimeMillis()
        val intent = Intent(requireContext(), TrackingService::class.java).apply {
            putExtra("trailId", selectedTrail?.trail?.id)
            putExtra("trailName", selectedTrail?.trail?.name)
            putExtra("startTime", startTime)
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

        val currentUser = FirebaseAuth.getInstance().currentUser
        if (currentUser != null) {
            val initialHikeMap = ActiveHikeHelper.buildActiveHikeMap(
                user = currentUser,
                trailId = selectedTrail?.trail?.id,
                trailName = selectedTrail?.trail?.name,
                lat = lastKnownLocation?.latitude ?: 14.6800,
                lon = lastKnownLocation?.longitude ?: 120.4500,
                status = "ACTIVE",
                online = true,
                isOnline = true,
                startTime = startTime,
                lastUpdate = startTime,
                lastHeartbeat = startTime,
                lastLocationUpdate = if (lastKnownLocation != null) startTime else 0L,
                responderPhone = selectedTrail?.trail?.responderPhone ?: "09707643545"
            )
            firebaseDb.child("hikers").child(currentUser.uid).updateChildren(initialHikeMap)
            val activeRef = firebaseDb.child("active_hikes").child(currentUser.uid)
            activeRef.updateChildren(initialHikeMap)
            val offlineData = mapOf<String, Any>(
                "online" to false,
                "isOnline" to false,
                "status" to "OFFLINE"
            )
            activeRef.onDisconnect().updateChildren(offlineData)
        }
    }

    private fun isLocationEnabled(): Boolean {
        val lm = requireContext().getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
    }

    private fun showLocationSettingsDialog() {
        AlertDialog.Builder(requireContext())
            .setTitle(getString(R.string.dialog_location_disabled_title))
            .setMessage(getString(R.string.dialog_location_disabled_msg))
            .setPositiveButton(getString(R.string.btn_settings)) { _, _ ->
                startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            }
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .show()
    }

    private fun showSafetyDisclosureDialog(onAccept: () -> Unit) {
        AlertDialog.Builder(requireContext())
            .setTitle(getString(R.string.dialog_safety_disclosure_title))
            .setMessage(getString(R.string.dialog_safety_disclosure_msg))
            .setPositiveButton(getString(R.string.btn_start)) { _, _ -> onAccept() }
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .show()
    }

    private fun stopTracking() {
        requireContext().stopService(Intent(requireContext(), TrackingService::class.java))
        isTracking = false
        binding.startHikeBtn.text = getString(R.string.start_active_hike)
        binding.hikingProgressContainer.visibility = View.GONE
        stopLocationUpdates()
        
        val user = FirebaseAuth.getInstance().currentUser
        if (user != null) {
            val now = System.currentTimeMillis()
            val finishUpdates = mapOf<String, Any>(
                "status" to "COMPLETED",
                "online" to false,
                "isOnline" to false,
                "lastUpdate" to now,
                "lastHeartbeat" to now,
                "timestamp" to now
            )
            firebaseDb.child("hikers").child(user.uid).updateChildren(finishUpdates)
            val activeRef = firebaseDb.child("active_hikes").child(user.uid)
            activeRef.updateChildren(finishUpdates).addOnCompleteListener {
                activeRef.removeValue()
            }
        }
        
        // Trigger the Post-Hike Summary flow after the hiking activity
        showHikeSummaryDialog(isFromActivity = true)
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
            val smoothedPoints = TrailMathUtils.filterPointsByDistance(recordedTrailPoints, 4.0)
            recordingPolyline?.points = smoothedPoints
            
            // Update UI Labels
            activity?.runOnUiThread {
                if (_binding != null) {
                    val distKm = recordingDistanceMeters / 1000.0
                    binding.recLiveDistance.text = getString(R.string.distance_km_format, String.format(Locale.getDefault(), "%.1f", distKm))
                    binding.recLiveElevation.text = getString(R.string.elevation_format, recordingElevationGainMeters)
                }
            }
        }
    }

    private fun updateLocationInFirebase(location: Location) {
        val user = FirebaseAuth.getInstance().currentUser ?: return
        val userId = user.uid
        val now = System.currentTimeMillis()
        
        // If TrackingService is active, TrackingService handles continuous Firebase updates and presence
        if (TrackingService.isTracking) return

        val locData = ActiveHikeHelper.buildActiveHikeMap(
            user = user,
            trailId = selectedTrail?.trail?.id,
            trailName = selectedTrail?.trail?.name,
            lat = location.latitude,
            lon = location.longitude,
            elevation = location.altitude.toInt(),
            status = "ACTIVE",
            online = true,
            isOnline = true,
            startTime = if (startTime > 0) startTime else now,
            lastUpdate = now,
            lastHeartbeat = now,
            lastLocationUpdate = now,
            distanceCovered = lastServiceDistanceMeters.toInt(),
            responderPhone = selectedTrail?.trail?.responderPhone ?: "09707643545"
        )
        
        firebaseDb.child("hikers").child(userId).updateChildren(locData)
        val ref = firebaseDb.child("active_hikes").child(userId)
        ref.updateChildren(locData)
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
                binding.tvProgressPercentage.text = getString(R.string.progress_status_format, percentage, minutesToFinish)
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

    private fun clearStaleBuddiesFromDb() {
        // One-time cleanup of extremely old entries from DB to avoid cluttering the UI on start
        firebaseDb.child("active_hikes").get().addOnSuccessListener { snapshot ->
            val now = System.currentTimeMillis()
            snapshot.children.forEach { buddySnap ->
                val timestamp = buddySnap.child("timestamp").getValue(Long::class.java) ?: 0L
                if (timestamp == 0L || now - timestamp > 3600000) { // Older than 1 hour or no timestamp
                    buddySnap.ref.removeValue()
                }
            }
        }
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
                    val imageUrl = buddySnap.child("profileImageUrl").getValue(String::class.java) ?: ""
                    val timestamp = buddySnap.child("timestamp").getValue(Long::class.java) ?: 0L
                    
                    // REQUIREMENT: Stale Data Filter
                    // If a buddy hasn't updated in 15 minutes, or has NO timestamp, they are likely offline
                    if (timestamp == 0L || System.currentTimeMillis() - timestamp > 900000) {
                        return@forEach
                    }

                    activeBuddyIds.add(buddyId)
                    updateBuddyOnMap(buddyId, name, LatLng(lat, lon), imageUrl = imageUrl)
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

    private fun updateBuddyOnMap(id: String, name: String, position: LatLng, isOffline: Boolean = false, imageUrl: String = "") {
        val existingMarker = buddyMarkers[id]
        if (existingMarker != null) {
            existingMarker.position = position
            if (imageUrl.isNotEmpty() && !isOffline && existingMarker.tag == null) {
                existingMarker.remove()
                buddyMarkers.remove(id)
                loadProfileMarker(id, name, position, imageUrl)
            }
        } else {
            val label = if (isOffline) getString(R.string.hiker_last_seen_format, name) else name
            
            if (imageUrl.isNotEmpty() && !isOffline) {
                loadProfileMarker(id, label, position, imageUrl)
            } else {
                val icon = bitmapDescriptorFromVector(requireContext(), if (isOffline) R.drawable.ic_hiker_offline else R.drawable.ic_hiker_buddy)
                val marker = mMap.addMarker(MarkerOptions().position(position).title(label).icon(icon))
                if (marker != null) {
                    marker.tag = null 
                    buddyMarkers[id] = marker
                }
            }
        }
    }

    private fun loadProfileMarker(id: String, name: String, position: LatLng, url: String) {
        Glide.with(this)
            .asBitmap()
            .load(url)
            .circleCrop()
            .override(120, 120)
            .into(object : CustomTarget<Bitmap>() {
                override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                    if (_binding == null || !isAdded) return
                    
                    val borderSize = 10
                    val size = resource.width + borderSize * 2
                    val result = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(result)
                    
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                    paint.color = Color.WHITE
                    canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
                    
                    canvas.drawBitmap(resource, borderSize.toFloat(), borderSize.toFloat(), null)
                    
                    val markerIcon = BitmapDescriptorFactory.fromBitmap(result)
                    buddyMarkers[id]?.remove()
                    
                    val marker = mMap.addMarker(MarkerOptions().position(position).title(name).icon(markerIcon))
                    if (marker != null) {
                        marker.tag = url 
                        buddyMarkers[id] = marker
                    }
                }
                override fun onLoadCleared(placeholder: Drawable?) {}
                override fun onLoadFailed(errorDrawable: Drawable?) {
                    if (!isAdded) return
                    val icon = bitmapDescriptorFromVector(requireContext(), R.drawable.ic_hiker_buddy)
                    val marker = mMap.addMarker(MarkerOptions().position(position).title(name).icon(icon))
                    if (marker != null) {
                        marker.tag = null
                        buddyMarkers[id] = marker
                    }
                }
            })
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
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            checkLocationPermissions()
            return
        }
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(requireActivity(), arrayOf(Manifest.permission.SEND_SMS, Manifest.permission.READ_PHONE_STATE), 1002)
        }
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
                val now = System.currentTimeMillis()
                val sosUpdates = mapOf<String, Any>(
                    "status" to "SOS",
                    "online" to true,
                    "isOnline" to true,
                    "lastUpdate" to now,
                    "lastHeartbeat" to now,
                    "timestamp" to now,
                    "lat" to it.latitude,
                    "lon" to it.longitude
                )
                if (userId.isNotEmpty()) {
                    firebaseDb.child("hikers").child(userId).updateChildren(sosUpdates)
                    firebaseDb.child("active_hikes").child(userId).updateChildren(sosUpdates)
                    try {
                        val sosIntent = Intent(requireContext(), TrackingService::class.java).apply {
                            action = TrackingService.ACTION_SET_STATUS_SOS
                        }
                        requireContext().startService(sosIntent)
                    } catch (e: Exception) {
                        Log.e("MapFragment", "Failed to send SOS action to TrackingService: ${e.message}")
                    }
                }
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
            Toast.makeText(requireContext(), getString(R.string.msg_safest_path_calculated), Toast.LENGTH_LONG).show()
        }
    }

    data class GearShopData(
        val name: String,
        val description: String,
        val gearList: List<String>,
        val imageUrl: String = "https://images.unsplash.com/photo-1521334884684-d80222895322?q=80&w=1000&auto=format&fit=crop"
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
        val view = layoutInflater.inflate(R.layout.bottom_sheet_gear_shop, binding.root as? ViewGroup, false)
        
        val tvName = view.findViewById<TextView>(R.id.shop_name)
        val tvDesc = view.findViewById<TextView>(R.id.shop_description)
        val chipGroup = view.findViewById<ChipGroup>(R.id.shop_gear_chips)
        val ivImage = view.findViewById<ImageView>(R.id.shop_image)
        val btnDirections = view.findViewById<Button>(R.id.btn_shop_directions)

        tvName.text = shop.name
        tvDesc.text = shop.description
        
        Glide.with(view.context)
            .load(shop.imageUrl)
            .placeholder(R.drawable.ic_trail_placeholder)
            .error(R.drawable.ic_trail_placeholder)
            .into(ivImage)

        btnDirections.setOnClickListener {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(shop.name + " outdoor gear Bataan")}"))
            try {
                view.context.startActivity(intent)
            } catch (e: Exception) {
                Toast.makeText(view.context, "Could not open map navigation", Toast.LENGTH_SHORT).show()
            }
        }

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

    private fun loadAndSelectTrail(trailId: String, animateCamera: Boolean = true) {
        if (selectedTrail?.trail?.id != trailId) {
            clearMapArtifacts()
        }
        
        // Requirement: Real-time Admin Sync for Safety
        startSafetyStatusListeners(trailId)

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
                
                // Requirement: Approved Route Rule
                if (!trail.trail.isValidated) {
                    binding.trailStatusText.text = getString(R.string.trail_under_review)
                    binding.startHikeBtn.isEnabled = false
                    binding.startHikeBtn.alpha = 0.5f
                } else {
                    binding.trailStatusText.text = "📍 Trail Selected: ${trail.trail.name}"
                    binding.startHikeBtn.isEnabled = true
                    binding.startHikeBtn.alpha = 1.0f
                }

                // Initial safety check
                updateSafetyBanner(trail.trail.safetyStatus, trail.trail.safetyReason)
                
                trailPolyline?.remove()
                nodeMarkers.forEach { it.remove() }
                nodeMarkers.clear()
                currentTrailPoints.clear()
                
                // Requirement: Route coloring based on safety
                val baseColor = try { trail.trail.color.toColorInt() } catch (_: Exception) { Color.parseColor("#4CAF50") }
                val routeColor = when (trail.trail.safetyStatus) {
                    "HAZARD" -> Color.RED
                    "WARNING" -> Color.parseColor("#FB8C00") // Orange
                    else -> baseColor
                }
                
                val polyOptions = PolylineOptions().width(14f).color(routeColor).geodesic(true).zIndex(100f)
                
                // REQUIREMENT: High-Precision Trail Pathing
                // Sort by sequenceIndex to ensure paths don't jump around
                val sortedNodes = trail.nodes.sortedBy { it.sequenceIndex }
                
                sortedNodes.forEach { node ->
                    val latLng = LatLng(node.latitude, node.longitude)
                    polyOptions.add(latLng)
                    currentTrailPoints.add(latLng)
                    
                    if (node.isCheckpoint || node.name.isNotEmpty()) {
                        // Requirement: Marker colors based on hazard status
                        val markerHue = when (node.hazardStatus) {
                            "HAZARD" -> BitmapDescriptorFactory.HUE_RED
                            "WARNING" -> BitmapDescriptorFactory.HUE_ORANGE
                            else -> BitmapDescriptorFactory.HUE_GREEN
                        }

                        val marker = mMap.addMarker(MarkerOptions()
                            .position(latLng)
                            .title(node.name)
                            .snippet(node.description)
                            .icon(BitmapDescriptorFactory.defaultMarker(markerHue)))
                        marker?.let { 
                            it.tag = node.id
                            nodeMarkers.add(it) 
                        }
                    }
                }

                // Point-to-Point Markers (Start and End of the trail path)
                if (sortedNodes.isNotEmpty()) {
                    val startNode = sortedNodes.first()
                    val endNode = sortedNodes.last()
                    
                    val startMarker = mMap.addMarker(MarkerOptions()
                        .position(LatLng(startNode.latitude, startNode.longitude))
                        .title("Trail Start")
                        .snippet("${startNode.latitude}, ${startNode.longitude}")
                        .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN)))
                    startMarker?.let { nodeMarkers.add(it) }

                    if (sortedNodes.size > 1) {
                        val endMarker = mMap.addMarker(MarkerOptions()
                            .position(LatLng(endNode.latitude, endNode.longitude))
                            .title("Trail End")
                            .snippet("${endNode.latitude}, ${endNode.longitude}")
                            .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_RED)))
                        endMarker?.let { nodeMarkers.add(it) }
                    }
                }

                // Wire up Graphical Elevation Profile and Option C zoom interaction
                val elevationsList = sortedNodes.map { it.elevation }
                if (elevationsList.isNotEmpty()) {
                    binding.elevationProfileView.setElevations(elevationsList)
                    binding.elevationProfileView.visibility = View.VISIBLE
                    
                    binding.elevationProfileView.setOnTouchListener { v, event ->
                        if (event.action == MotionEvent.ACTION_UP) {
                            if (event.x < v.width / 2) {
                                val startNode = sortedNodes.first()
                                mMap.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(startNode.latitude, startNode.longitude), 17f))
                                Toast.makeText(requireContext(), "Zoomed to Trail Start", Toast.LENGTH_SHORT).show()
                            } else {
                                val endNode = sortedNodes.last()
                                mMap.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(endNode.latitude, endNode.longitude), 17f))
                                Toast.makeText(requireContext(), "Zoomed to Trail End", Toast.LENGTH_SHORT).show()
                            }
                            v.performClick()
                        }
                        true
                    }
                } else {
                    binding.elevationProfileView.visibility = View.GONE
                }
                
                if (currentTrailPoints.isNotEmpty()) {
                    trailPolyline = mMap.addPolyline(polyOptions)
                    
                    if (animateCamera) {
                        val boundsBuilder = LatLngBounds.builder()
                        currentTrailPoints.forEach { boundsBuilder.include(it) }
                        mMap.animateCamera(CameraUpdateFactory.newLatLngBounds(boundsBuilder.build(), 150))
                    }
                    Log.d("MapFragment", "Polyline drawn with ${currentTrailPoints.size} points")
                } else {
                    Toast.makeText(requireContext(), getString(R.string.error_no_path_data), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun startSafetyStatusListeners(trailId: String) {
        // Clear previous listeners
        safetyStatusListener?.let { firebaseDb.child("trail_route_status").child(trailId).removeEventListener(it) }
        checkpointStatusListener?.let { firebaseDb.child("trail_nodes").child(trailId).removeEventListener(it) }

        safetyStatusListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val status = snapshot.child("status").value?.toString() ?: "SAFE"
                val reason = snapshot.child("reason").value?.toString() ?: ""
                updateSafetyBanner(status, reason)
                
                // Redraw polyline if status changed
                trailPolyline?.let { poly ->
                    val color = when (status) {
                        "HAZARD" -> Color.RED
                        "WARNING" -> Color.parseColor("#FB8C00")
                        else -> selectedTrail?.trail?.color?.toColorInt() ?: Color.GREEN
                    }
                    poly.color = color
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        }

        checkpointStatusListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                // OPTIMIZED: Update only markers instead of full reload to prevent flickering
                snapshot.children.forEach { nodeSnap ->
                    val nodeId = nodeSnap.key ?: return@forEach
                    val status = nodeSnap.child("hazardStatus").value?.toString() ?: "SAFE"
                    
                    val marker = nodeMarkers.find { it.tag == nodeId }
                    marker?.let { m ->
                        activity?.runOnUiThread {
                            val markerHue = when (status) {
                                "HAZARD" -> BitmapDescriptorFactory.HUE_RED
                                "WARNING" -> BitmapDescriptorFactory.HUE_ORANGE
                                else -> BitmapDescriptorFactory.HUE_GREEN
                            }
                            m.setIcon(BitmapDescriptorFactory.defaultMarker(markerHue))
                        }
                    }
                }
                
                // If a new node was added or structure changed significantly, then reload
                // but usually admins just update safety status
            }
            override fun onCancelled(error: DatabaseError) {}
        }

        firebaseDb.child("trail_route_status").child(trailId).addValueEventListener(safetyStatusListener!!)
        firebaseDb.child("trail_nodes").child(trailId).addValueEventListener(checkpointStatusListener!!)
    }

    private fun updateSafetyBanner(status: String, reason: String) {
        activity?.runOnUiThread {
            if (_binding == null) return@runOnUiThread
            
            when (status) {
                "HAZARD" -> {
                    binding.safetyBanner.visibility = View.VISIBLE
                    binding.safetyBanner.setCardBackgroundColor(Color.parseColor("#FFEBEE"))
                    binding.safetyBannerIcon.setImageResource(R.drawable.ic_safety)
                    binding.safetyBannerIcon.setColorFilter(Color.RED)
                    binding.safetyBannerText.text = if (reason.isNotEmpty()) reason else getString(R.string.trail_under_hazard)
                    binding.startHikeBtn.isEnabled = false
                    binding.startHikeBtn.alpha = 0.5f
                }
                "WARNING" -> {
                    binding.safetyBanner.visibility = View.VISIBLE
                    binding.safetyBanner.setCardBackgroundColor(Color.parseColor("#FFF3E0"))
                    binding.safetyBannerIcon.setImageResource(R.drawable.ic_safety)
                    binding.safetyBannerIcon.setColorFilter(Color.parseColor("#FB8C00"))
                    binding.safetyBannerText.text = if (reason.isNotEmpty()) reason else getString(R.string.default_safety_warning)
                    binding.startHikeBtn.isEnabled = true
                    binding.startHikeBtn.alpha = 1.0f
                }
                else -> {
                    binding.safetyBanner.visibility = View.GONE
                    if (selectedTrail?.trail?.isValidated == true) {
                        binding.startHikeBtn.isEnabled = true
                        binding.startHikeBtn.alpha = 1.0f
                    }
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
        try {
            requireContext().unregisterReceiver(trackingReceiver)
        } catch (_: Exception) {}
        
        adminAlertListener?.let { firebaseDb.child("admin_alerts").removeEventListener(it) }
        safetyStatusListener?.let { selectedTrail?.trail?.id?.let { tid -> firebaseDb.child("trail_route_status").child(tid).removeEventListener(it) } }
        checkpointStatusListener?.let { selectedTrail?.trail?.id?.let { tid -> firebaseDb.child("trail_nodes").child(tid).removeEventListener(it) } }
        buddyTrackingListener?.let { firebaseDb.child("active_hikes").removeEventListener(it) }
        
        stopLocationUpdates()
        buddyMarkers.forEach { it.value.remove() }
        buddyMarkers.clear()
        super.onDestroyView()
        _binding = null
    }
}
