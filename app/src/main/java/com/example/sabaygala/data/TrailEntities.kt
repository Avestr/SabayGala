package com.example.sabaygala.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.google.android.gms.maps.model.LatLng

@Entity(tableName = "trails")
data class TrailEntity(
    @PrimaryKey val id: String,
    val name: String,
    val location: String,
    val elevation: Int,
    val distanceKm: Double,
    val estimatedTime: String,
    val difficulty: String,
    val imageUrl: String? = null,
    val isSynced: Boolean = false
)

@Entity(tableName = "trail_nodes")
data class TrailNodeEntity(
    @PrimaryKey val id: String,
    val trailId: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val isCheckpoint: Boolean,
    val description: String
) {
    fun toLatLng() = LatLng(latitude, longitude)
}

@Entity(tableName = "trail_edges")
data class TrailEdgeEntity(
    @PrimaryKey(autoGenerate = true) val edgeId: Long = 0,
    val trailId: String,
    val startNodeId: String,
    val endNodeId: String,
    val distanceMeters: Double,
    val difficultyMultiplier: Double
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
