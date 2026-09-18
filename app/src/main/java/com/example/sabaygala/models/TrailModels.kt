package com.example.sabaygala.models

import com.google.android.gms.maps.model.LatLng

/**
 * Represents a specific point on the trail (Checkpoints, Peaks, or Trailheads).
 * These serve as the "Nodes" in our Dijkstra graph.
 */
data class TrailNode(
    val id: String = "",
    val name: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val isCheckpoint: Boolean = false,
    val description: String = ""
) {
    fun toLatLng() = LatLng(latitude, longitude)
}

/**
 * Represents the path between two nodes.
 * These serve as the "Edges" in our Dijkstra graph.
 */
data class TrailEdge(
    val startNodeId: String = "",
    val endNodeId: String = "",
    val distanceMeters: Double = 0.0,
    val difficultyMultiplier: Double = 1.0, // 1.0 is normal, higher is harder/slower
    val hazardMultiplier: Double = 1.0     // Added for dynamic safety (closures, hazards, etc.)
)

/**
 * Represents a complete mountain trail consisting of nodes and edges.
 */
data class MountainTrail(
    val id: String = "",
    val name: String = "",
    val location: String = "",
    val difficulty: String = "", // e.g., "Major Climb", "Minor Climb"
    val nodes: List<TrailNode> = emptyList(),
    val edges: List<TrailEdge> = emptyList()
)
