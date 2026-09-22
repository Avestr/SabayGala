package com.example.sabaygala.fragments

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.location.Location
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.bumptech.glide.Glide
import com.example.sabaygala.MainActivity
import com.example.sabaygala.R
import com.example.sabaygala.adapters.TrailCardAdapter
import com.example.sabaygala.data.TrailRepository
import com.example.sabaygala.data.TrailWithNodesAndEdges
import com.example.sabaygala.databinding.FragmentDashboardBinding
import com.example.sabaygala.ui.BaseFragment
import com.example.sabaygala.ui.ElevationProfileView
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.tabs.TabLayout
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Fragment that displays a dashboard of trails.
 * Allows users to view official trails, recommended trails based on skill, and their own recorded trails.
 */
class DashboardFragment : BaseFragment<FragmentDashboardBinding>(
    { inflater, container, attach -> FragmentDashboardBinding.inflate(inflater, container, attach) }
) {

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var adapter: TrailCardAdapter
    private lateinit var repository: TrailRepository
    private var allTrails = listOf<TrailWithNodesAndEdges>()
    private val currentUserId = FirebaseAuth.getInstance().currentUser?.uid
    private var userSkillLevel: Int = 1 // Default to Beginner
    // Unified URL format (no trailing slash)
    private val DB_URL = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app"

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity())
        repository = TrailRepository(requireContext())

        setupRecyclerView()
        loadUserSkillAndObserve()

        binding.tabLayoutTrails.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                filterTrailsByTab(tab?.position ?: 0)
            }
            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) {}
        })

        binding.searchTrails.setOnEditorActionListener { _, _, _ ->
            performSearch(binding.searchTrails.text.toString())
            true
        }

        syncData()
    }

    private fun setupRecyclerView() {
        adapter = TrailCardAdapter(emptyList()) { trail ->
            showTrailDetails(trail)
        }
        binding.recyclerTrails.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerTrails.adapter = adapter
    }

    private fun loadUserSkillAndObserve() {
        viewLifecycleOwner.lifecycleScope.launch {
            currentUserId?.let { uid ->
                try {
                    // FIXED: Changed "users" to "hikers"
                    val snapshot = FirebaseDatabase.getInstance(DB_URL)
                        .reference.child("hikers").child(uid).get().await()
                    val skillStr = snapshot.child("skillLevel").value?.toString() ?: "Beginner"
                    userSkillLevel = when(skillStr) {
                        "Expert" -> 5
                        "Advanced" -> 4
                        "Intermediate" -> 3
                        else -> 1
                    }
                } catch (e: Exception) {
                    userSkillLevel = 1
                    Log.e("DashboardFragment", "Error loading user skill: ${e.message}")
                }
            }

            repository.getAllTrails().collectLatest { trails ->
                Log.d("DashboardFragment", "Trails received from repository: ${trails.size} trails")
                trails.forEachIndexed { index, trail ->
                    Log.d("DashboardFragment", "Trail $index: ${trail.trail.name}, isValidated: ${trail.trail.isValidated}")
                }
                allTrails = trails
                filterTrailsByTab(binding.tabLayoutTrails.selectedTabPosition)
                updateUIState(isLoading = false)
            }
        }
    }

    private fun filterTrailsByTab(position: Int) {
        val filtered = when (position) {
            0 -> allTrails.filter { it.trail.isValidated }
            1 -> getRecommendedTrails()
            2 -> allTrails.filter { it.trail.creatorId == currentUserId && !it.trail.isValidated }
            3 -> allTrails.filter { it.trail.isDownloaded }
            else -> allTrails
        }
        Log.d("DashboardFragment", "Filtered trails for tab $position: ${filtered.size} trails")
        adapter.updateTrails(filtered)
        
        if (filtered.isEmpty()) {
            binding.emptyState.visibility = View.VISIBLE
            val emptyMsg = when(position) {
                0 -> getString(R.string.no_official_trails)
                1 -> getString(R.string.adjust_skill_recommendations)
                2 -> getString(R.string.no_recorded_trails)
                3 -> "No offline trails available. Download a trail to see it here."
                else -> getString(R.string.no_trails_found)
            }
            binding.emptyState.findViewById<TextView>(R.id.empty_state_text)?.text = emptyMsg
            Log.d("DashboardFragment", "Displaying empty state with message: $emptyMsg")
        } else {
            binding.emptyState.visibility = View.GONE
            Log.d("DashboardFragment", "Empty state hidden, trails are visible.")
        }
    }

    private fun getRecommendedTrails(): List<TrailWithNodesAndEdges> {
        return allTrails.filter { it.trail.isValidated }.filter { trail ->
            val difficulty = trail.trail.difficulty.lowercase(Locale.ROOT)
            when (userSkillLevel) {
                1 -> difficulty.contains("minor") || difficulty.contains("easy")
                3 -> difficulty.contains("minor") || difficulty.contains("moderate") || (difficulty.contains("major") && trail.trail.distanceKm < 6)
                4, 5 -> true
                else -> true
            }
        }.sortedByDescending { 
            if (userSkillLevel >= 4) it.trail.elevation else -it.trail.elevation
        }
    }

    private fun syncData() {
        updateUIState(isLoading = true)
        viewLifecycleOwner.lifecycleScope.launch {
            repository.syncTrailsFromRemote()
        }
    }

    private fun updateUIState(isLoading: Boolean) {
        binding.loadingProgress.visibility = if (isLoading && allTrails.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun showTrailDetails(trail: TrailWithNodesAndEdges) {
        // Sync full trail data (nodes/edges) in background when selected
        viewLifecycleOwner.lifecycleScope.launch {
            repository.syncSingleTrail(trail.trail.id)
        }

        val dialog = BottomSheetDialog(requireContext())
        // FIX: Pass the binding root as the parent for inflation to respect layout params
        val view = layoutInflater.inflate(R.layout.bottom_sheet_trail_details, binding.root as? ViewGroup, false)
        
        val trailImage = view.findViewById<ImageView>(R.id.detail_trail_image)
        val difficultyTag = view.findViewById<TextView>(R.id.detail_trail_difficulty)
        val validationBadge = view.findViewById<ImageView>(R.id.iv_validation_badge)
        val descriptionView = view.findViewById<TextView>(R.id.detail_trail_description)
        val btnDownload = view.findViewById<ImageButton>(R.id.btn_download_offline)
        val elevationProfile = view.findViewById<ElevationProfileView>(R.id.elevation_profile_view)

        view.findViewById<TextView>(R.id.detail_trail_name).text = trail.trail.name
        view.findViewById<TextView>(R.id.detail_trail_location).text = trail.trail.location
        
        // Requirement: LGU Validation Badge
        validationBadge.visibility = if (trail.trail.isValidated) View.VISIBLE else View.GONE
        
        // Requirement: Elevation Gain Label
        view.findViewById<TextView>(R.id.detail_trail_elevation).text = getString(R.string.elevation_format, trail.trail.elevation)
        
        view.findViewById<TextView>(R.id.detail_trail_distance).text = getString(R.string.distance_km_format, trail.trail.distanceKm.toString())
        view.findViewById<TextView>(R.id.detail_trail_time).text = trail.trail.estimatedTime
        
        descriptionView.text = trail.trail.description.ifEmpty { 
            getString(R.string.default_trail_description, trail.trail.name, trail.trail.difficulty)
        }

        // Requirement: Difficulty Scale (1/9 to 9/9)
        difficultyTag.text = getString(R.string.difficulty_scale_format, trail.trail.difficulty, trail.trail.difficultyScale)
        val difficultyColor = when {
            trail.trail.difficultyScale <= 3 -> R.color.forest_green
            trail.trail.difficultyScale <= 6 -> R.color.difficulty_intermediate
            trail.trail.difficultyScale <= 8 -> R.color.difficulty_advanced
            else -> android.R.color.black
        }
        difficultyTag.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(requireContext(), difficultyColor))

        Glide.with(this).load(trail.trail.imageUrl).placeholder(R.drawable.ic_trail_placeholder).into(trailImage)

        val elevations = trail.nodes.map { it.elevation }
        if (elevations.isNotEmpty()) {
            elevationProfile.setElevations(elevations)
            elevationProfile.visibility = View.VISIBLE
        } else {
            elevationProfile.visibility = View.GONE
        }

        if (trail.trail.isDownloaded) {
            btnDownload.setImageResource(R.drawable.ic_check_circle)
            btnDownload.isEnabled = false
        }

        btnDownload.setOnClickListener {
            viewLifecycleOwner.lifecycleScope.launch {
                btnDownload.isEnabled = false
                Toast.makeText(requireContext(), getString(R.string.downloading_trail_data), Toast.LENGTH_SHORT).show()
                repository.downloadTrailForOffline(trail.trail.id)
                withContext(Dispatchers.Main) {
                    btnDownload.setImageResource(R.drawable.ic_check_circle)
                    Toast.makeText(requireContext(), getString(R.string.trail_available_offline_format, trail.trail.name), Toast.LENGTH_LONG).show()
                }
            }
        }

        view.findViewById<Button>(R.id.go_to_hike_btn).setOnClickListener {
            dialog.dismiss()
            (activity as? MainActivity)?.navigateToMap(trail.trail.id)
        }

        dialog.setContentView(view)
        dialog.show()
    }

    private fun performSearch(query: String) {
        if (query.isBlank()) {
            filterTrailsByTab(binding.tabLayoutTrails.selectedTabPosition)
            return
        }

        val lowerQuery = query.lowercase(Locale.getDefault())
        val currentTab = binding.tabLayoutTrails.selectedTabPosition
        val contextList = when(currentTab) {
            0 -> allTrails.filter { it.trail.isValidated }
            1 -> getRecommendedTrails()
            else -> allTrails.filter { it.trail.creatorId == currentUserId }
        }

        val filtered = contextList.filter {
            it.trail.name.lowercase(Locale.getDefault()).contains(lowerQuery) ||
            it.trail.location.lowercase(Locale.getDefault()).contains(lowerQuery)
        }
        adapter.updateTrails(filtered)
    }
}
