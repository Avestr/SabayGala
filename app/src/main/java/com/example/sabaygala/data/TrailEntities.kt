package com.example.sabaygala.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.google.android.gms.maps.model.LatLng

@Entity(tableName = "trails")
data class TrailEntity(
    @PrimaryKey var id: String = "",
    val name: String = "",
    val location: String = "",
    val elevation: Int = 0,
    val distanceKm: Double = 0.0,
    val estimatedTime: String = "",
    val difficulty: String = "",
    val difficultyScale: Int = 1,
    val description: String = "",
    val imageUrl: String? = null,
    @JvmField
    val isSynced: Boolean = false,
    @JvmField
    var isValidated: Boolean = false,
    val creatorId: String? = null,
    @JvmField
    val isDownloaded: Boolean = false,
    val color: String = "#4CAF50",
    val responderPhone: String = "09707643545",
    
    // Admin Review Metadata
    val routeSource: String = "",
    val sourceSubmissionId: String = "",
    val routeUpdatedAt: Long = 0L,
    
    // Safety Status (Route-wide)
    var safetyStatus: String = "SAFE", // SAFE, WARNING, HAZARD
    var safetyReason: String = "",
    var safetyExpiresAt: Long = 0L,

    // Professional Tracking Stats
    val elevationGain: Int = 0,
    val elevationLoss: Int = 0,
    val minAltitude: Int = 0,
    val maxAltitude: Int = 0,
    val avgSpeed: Double = 0.0,
    val durationSeconds: Long = 0,
    
    val surfaceType: String = "Mixed",
    val hazards: String = "",
    val waterAccess: Boolean = false,
    val shadeCoverage: String = "Medium",
    val bestSeason: String = "Year-round",
    val status: String = "active"
)

@Entity(tableName = "trail_nodes")
data class TrailNodeEntity(
    @PrimaryKey val id: String = "",
    val trailId: String = "",
    val name: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val elevation: Int = 0, 
    val isCheckpoint: Boolean = false,
    val description: String = "",
    val nodeType: String = "waypoint",
    val timestamp: Long = 0L,
    
    // Path Order
    val sequenceIndex: Int = 0,
    
    // Dynamic Safety for Checkpoints
    var hazardStatus: String = "SAFE", // SAFE, WARNING, HAZARD
    var hazardDescription: String = ""
) {
    fun toLatLng() = LatLng(latitude, longitude)
}

@Entity(tableName = "trail_raw_points")
data class TrailRawPointEntity(
    @PrimaryKey(autoGenerate = true) val pointId: Long = 0,
    val trailId: String,
    val latitude: Double,
    val longitude: Double,
    val elevation: Int,
    val timestamp: Long,
    val accuracy: Float
)

@Entity(tableName = "trail_edges")
data class TrailEdgeEntity(
    @PrimaryKey(autoGenerate = true) val edgeId: Long = 0,
    val trailId: String = "",
    val startNodeId: String = "",
    val endNodeId: String = "",
    val distanceMeters: Double = 0.0,
    val difficultyMultiplier: Double = 1.0,
    val hazardMultiplier: Double = 1.0,
    val lastHazardUpdate: Long = 0L
)

@Entity(tableName = "gear_shops")
data class GearShopEntity(
    @PrimaryKey val shopId: String,
    val name: String,
    val description: String,
    val latitude: Double,
    val longitude: Double,
    val gearList: String,
    val imageUrl: String? = null
)

@Entity(tableName = "cached_posts")
data class PostEntity(
    @PrimaryKey val postId: String,
    val userId: String,
    val userName: String,
    val userAvatar: String?,
    val trailName: String,
    val trailLocation: String,
    val content: String,
    val imageUrl: String?,
    val timestamp: Long,
    val likesCount: Int,
    val participantsCount: Int,
    val visibility: String = "public"
)

@Entity(tableName = "buddy_locations")
data class BuddyEntity(
    @PrimaryKey val userId: String,
    val fullName: String,
    val lastLat: Double,
    val lastLon: Double,
    val lastElevation: Int,
    val timestamp: Long
)

data class TrailWithNodesAndEdges(
    @Embedded val trail: TrailEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "trailId"
    )
    val nodes: List<TrailNodeEntity>,
    @Relation(
        parentColumn = "id",
        entityColumn = "trailId"
    )
    val edges: List<TrailEdgeEntity>
)
