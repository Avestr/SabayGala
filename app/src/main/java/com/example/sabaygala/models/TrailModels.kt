package com.example.sabaygala.models

import com.google.android.gms.maps.model.LatLng

/**
 * Represents a basic coordinate point used in Firebase.
 */
data class TrailPoint(
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val timestamp: Long? = null,
    val accuracy: Float? = null,
    val altitude: Double? = null
) {
    fun toLatLng() = LatLng(latitude, longitude)
}

/**
 * Represents a specific point on the trail (Checkpoints, Peaks, or Trailheads).
 * These serve as the "Nodes" in our Dijkstra graph and safety status system.
 */
data class TrailNode(
    val id: String = "",
    val name: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val isCheckpoint: Boolean = false,
    val description: String = "",
    val hazardStatus: String = "SAFE", // SAFE, WARNING, HAZARD
    val hazardDescription: String = "",
    val sequenceIndex: Int = 0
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
    val difficultyMultiplier: Double = 1.0,
    val hazardMultiplier: Double = 1.0
)

/**
 * Represents a complete mountain trail consisting of nodes and edges.
 */
data class MountainTrail(
    val id: String = "",
    val name: String = "",
    val location: String = "",
    val description: String = "",
    val difficulty: String = "",
    val distance: Double = 0.0,
    val elevation: Int = 0,
    val estimatedTime: Int = 0,
    val isValidated: Boolean = false,
    val routeSource: String = "",
    val sourceSubmissionId: String = "",
    val routeUpdatedAt: Long = 0L,
    val route: List<TrailPoint> = emptyList(),
    val nodes: List<TrailNode> = emptyList(),
    val edges: List<TrailEdge> = emptyList(),
    val safetyStatus: RouteSafetyStatus? = null
)

/**
 * Represents the overall safety status of a trail route.
 */
data class RouteSafetyStatus(
    val status: String = "SAFE", // SAFE, WARNING, HAZARD
    val multiplier: Int = 0,
    val reason: String = "",
    val expiresAt: Long = 0L,
    val updatedAt: Long = 0L,
    val updatedBy: String = ""
)

/**
 * Represents a user's trail recording submitted for validation.
 */
data class TrailSubmission(
    val id: String = "",
    val userId: String = "",
    val userName: String = "",
    val trailName: String = "",
    val description: String = "",
    val status: String = "PENDING", // PENDING, UNDER_REVIEW, APPROVED, REJECTED
    val submittedAt: Long = 0L,
    val updatedAt: Long = 0L,
    val distance: Double = 0.0,
    val elevation: Int = 0,
    val recordedPath: List<TrailPoint> = emptyList()
)
