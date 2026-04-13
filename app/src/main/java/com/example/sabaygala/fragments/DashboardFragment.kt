package com.example.sabaygala.fragments

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.location.Location
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.bumptech.glide.Glide
import com.example.sabaygala.MainActivity
import com.example.sabaygala.R
import com.example.sabaygala.adapters.TrailCardAdapter
import com.example.sabaygala.data.TrailDataSeeder
import com.example.sabaygala.data.TrailDatabase
import com.example.sabaygala.data.TrailWithNodesAndEdges
import com.example.sabaygala.databinding.FragmentDashboardBinding
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DashboardFragment : Fragment() {

    private var _binding: FragmentDashboardBinding? = null
    private val binding get() = _binding!!

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var adapter: TrailCardAdapter
    private var allTrails = listOf<TrailWithNodesAndEdges>()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentDashboardBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity())

        setupRecyclerView()
        loadTrails()

        binding.searchTrails.setOnEditorActionListener { _, _, _ ->
            performSearch(binding.searchTrails.text.toString())
            true
        }
    }

    private fun setupRecyclerView() {
        adapter = TrailCardAdapter(emptyList()) { trail ->
            showTrailDetails(trail)
        }
        binding.recyclerTrails.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerTrails.adapter = adapter
    }

    private fun showTrailDetails(trail: TrailWithNodesAndEdges) {
        val dialog = BottomSheetDialog(requireContext())
        val view = layoutInflater.inflate(R.layout.bottom_sheet_trail_details, null)
        
        val trailImage = view.findViewById<ImageView>(R.id.detail_trail_image)
        val difficultyTag = view.findViewById<TextView>(R.id.detail_trail_difficulty)
        view.findViewById<TextView>(R.id.detail_trail_name).text = trail.trail.name
        view.findViewById<TextView>(R.id.detail_trail_location).text = trail.trail.location
        view.findViewById<TextView>(R.id.detail_trail_elevation).text = "${trail.trail.elevation}m"
        view.findViewById<TextView>(R.id.detail_trail_distance).text = "${trail.trail.distanceKm} km"
        view.findViewById<TextView>(R.id.detail_trail_time).text = trail.trail.estimatedTime
        
        // Setup Difficulty Tag
        difficultyTag.text = trail.trail.difficulty
        val difficultyColor = when {
            trail.trail.difficulty.contains("Minor", ignoreCase = true) || 
            trail.trail.difficulty.contains("1/9", ignoreCase = true) -> R.color.difficulty_beginner
            
            trail.trail.difficulty.contains("Major", ignoreCase = true) || 
            trail.trail.difficulty.contains("5/9", ignoreCase = true) ||
            trail.trail.difficulty.contains("6/9", ignoreCase = true) -> R.color.difficulty_intermediate
            
            trail.trail.difficulty.contains("Very Challenging", ignoreCase = true) || 
            trail.trail.difficulty.contains("Hard", ignoreCase = true) ||
            trail.trail.difficulty.contains("9/9", ignoreCase = true) -> R.color.difficulty_advanced
            
            else -> R.color.forest_green
        }
        difficultyTag.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(requireContext(), difficultyColor))

        // Load Image using Glide
        Glide.with(this)
            .load(trail.trail.imageUrl)
            .placeholder(R.drawable.ic_trail_placeholder)
            .into(trailImage)

        // Custom descriptions based on trail ID
        val description = when(trail.trail.id) {
            "tarak_ridge" -> "A stunning ridge hike offering panoramic views of the Bataan peninsula and Manila Bay. Known for its challenging ascent and the iconic Papaya River campsite."
            "mount_natib" -> "An inactive volcano and caldera. It is a major climb known for its lush forests and the possibility of seeing local wildlife. Great for bird watching."
            "pantingan_peak" -> "The highest point of Mt. Mariveles. A very challenging climb featuring leeches (limatik) and dense jungle. Recommended for experienced hikers."
            "mount_samat" -> "A historical trek leading to the Dambana ng Kagitingan (Shrine of Valor). The trail ends at the giant Memorial Cross, a landmark for the Battle of Bataan."
            "mariveles_traverse" -> "An extremely challenging point-to-point traverse linking multiple peaks including Pantingan and Tarak. A test of endurance for elite hikers."
            else -> "Explore the beauty of this Bataan trail. Ensure you have proper gear and a local guide for the best experience."
        }
        view.findViewById<TextView>(R.id.detail_trail_description).text = description

        view.findViewById<Button>(R.id.go_to_hike_btn).setOnClickListener {
            dialog.dismiss()
            (activity as? MainActivity)?.navigateToMap(trail.trail.id)
        }

        dialog.setContentView(view)
        dialog.show()
    }

    private fun loadTrails() {
        lifecycleScope.launch(Dispatchers.IO) {
            TrailDataSeeder.seedIfEmpty(requireContext())
            val db = TrailDatabase.getDatabase(requireContext()).trailDao()
            val trails = db.getAllTrailsWithNodesAndEdges()
            allTrails = trails
            withContext(Dispatchers.Main) {
                adapter.updateTrails(trails)
            }
        }
    }

    private fun performSearch(query: String) {
        if (query.isBlank()) {
            adapter.updateTrails(allTrails)
            return
        }

        when {
            query.equals("near me", ignoreCase = true) -> {
                sortTrailsByProximity()
            }
            else -> {
                val lowerQuery = query.lowercase()
                val filtered = allTrails.filter {
                    it.trail.name.lowercase().contains(lowerQuery) ||
                    it.trail.location.lowercase().contains(lowerQuery)
                }
                adapter.updateTrails(filtered)
                if (filtered.isEmpty()) {
                    Toast.makeText(requireContext(), "No trails found", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun sortTrailsByProximity() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(requireContext(), "Location permission needed for 'near me'", Toast.LENGTH_SHORT).show()
            return
        }

        fusedLocationClient.lastLocation.addOnSuccessListener { location ->
            location?.let { userLoc ->
                val trailsWithDistance = allTrails.map { trail ->
                    val trailStart = trail.nodes.firstOrNull()
                    if (trailStart != null) {
                        val distance = FloatArray(1)
                        Location.distanceBetween(
                            userLoc.latitude, userLoc.longitude,
                            trailStart.latitude, trailStart.longitude,
                            distance
                        )
                        trail to distance[0]
                    } else {
                        trail to Float.MAX_VALUE
                    }
                }.sortedBy { it.second }

                adapter.updateTrails(trailsWithDistance.map { it.first })
            } ?: run {
                Toast.makeText(requireContext(), "Unable to get current location", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
