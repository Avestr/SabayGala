package com.example.sabaygala.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface TrailDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrail(trail: TrailEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrail(trails: List<TrailEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNodes(nodes: List<TrailNodeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEdges(edges: List<TrailEdgeEntity>)

    @Transaction
    @Query("SELECT * FROM trails")
    suspend fun getAllTrailsWithNodesAndEdges(): List<TrailWithNodesAndEdges>

    @Transaction
    @Query("SELECT * FROM trails")
    fun getAllTrailsFlow(): Flow<List<TrailWithNodesAndEdges>>

    @Transaction
    @Query("SELECT * FROM trails WHERE id = :trailId")
    suspend fun getTrailWithNodesAndEdgesById(trailId: String): TrailWithNodesAndEdges?

    @Query("SELECT * FROM trail_nodes")
    suspend fun getAllNodes(): List<TrailNodeEntity>

    @Query("SELECT * FROM trail_edges")
    suspend fun getAllEdges(): List<TrailEdgeEntity>

    @Transaction
    @Query("SELECT * FROM trails WHERE isSynced = 0")
    suspend fun getUnsyncedTrails(): List<TrailWithNodesAndEdges>

    @Transaction
    @Query("SELECT * FROM trails WHERE isValidated = 0")
    suspend fun getUnvalidatedTrails(): List<TrailWithNodesAndEdges>

    @Query("UPDATE trails SET isSynced = :status WHERE id = :trailId")
    suspend fun updateTrailSyncStatus(trailId: String, status: Boolean)

    @Query("UPDATE trails SET isDownloaded = :status WHERE id = :trailId")
    suspend fun updateDownloadStatus(trailId: String, status: Boolean)

    // HikePost Caching
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPosts(posts: List<PostEntity>)

    @Query("SELECT * FROM cached_posts ORDER BY timestamp DESC")
    fun getAllPostsFlow(): Flow<List<PostEntity>>

    @Query("DELETE FROM cached_posts")
    suspend fun clearAllPosts()

    // Buddy Location Caching
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBuddyLocation(buddy: BuddyEntity)

    @Query("SELECT * FROM buddy_locations")
    suspend fun getAllBuddyLocations(): List<BuddyEntity>

    @Query("DELETE FROM buddy_locations")
    suspend fun clearAllBuddyLocations()

    // LGU Admin: Trail Validation
    @Query("UPDATE trails SET isValidated = :status WHERE id = :trailId")
    suspend fun updateTrailValidation(trailId: String, status: Boolean)

    @Query("UPDATE trails SET safetyStatus = :status, safetyReason = :reason, safetyExpiresAt = :expiresAt WHERE id = :trailId")
    suspend fun updateTrailSafetyStatus(trailId: String, status: String, reason: String, expiresAt: Long)

    @Query("UPDATE trail_nodes SET hazardStatus = :status, description = :description WHERE id = :nodeId")
    suspend fun updateNodeHazardStatus(nodeId: String, status: String, description: String)

    // LGU Admin: Route Maintenance
    @Query("UPDATE trail_edges SET hazardMultiplier = :multiplier, lastHazardUpdate = :timestamp WHERE startNodeId = :startId AND endNodeId = :endId")
    suspend fun updateRouteHazard(startId: String, endId: String, multiplier: Double, timestamp: Long)

    @Query("SELECT trailId FROM trail_edges WHERE startNodeId = :startId AND endNodeId = :endId LIMIT 1")
    suspend fun getTrailIdForEdge(startId: String, endId: String): String?

    // Dynamic Hazard Expiration: Reset hazards older than threshold
    @Query("UPDATE trail_edges SET hazardMultiplier = 1.0, lastHazardUpdate = 0 WHERE hazardMultiplier > 1.0 AND lastHazardUpdate > 0 AND lastHazardUpdate < :threshold")
    suspend fun expireOldHazards(threshold: Long)

    // SMS Queue Operations
    @Insert
    suspend fun enqueueSms(sms: SmsQueueEntity)

    // Optimized: High priority first, then oldest first
    @Query("SELECT * FROM sms_queue WHERE isSent = 0 ORDER BY isHighPriority DESC, timestamp ASC")
    suspend fun getPendingSms(): List<SmsQueueEntity>

    @Update
    suspend fun updateSms(sms: SmsQueueEntity)

    @Delete
    suspend fun deleteSms(sms: SmsQueueEntity)

    // Gear Shop Operations
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGearShops(shops: List<GearShopEntity>)

    @Query("SELECT * FROM gear_shops")
    suspend fun getAllGearShops(): List<GearShopEntity>

    @Query("DELETE FROM gear_shops")
    suspend fun clearGearShops()

    @Query("DELETE FROM trails")
    suspend fun clearAllTrails()

    @Query("DELETE FROM trail_nodes")
    suspend fun clearAllNodes()

    @Query("DELETE FROM trail_edges")
    suspend fun clearAllEdges()

    @Query("DELETE FROM trail_nodes WHERE trailId = :trailId")
    suspend fun deleteNodesByTrailId(trailId: String)

    @Query("DELETE FROM trail_edges WHERE trailId = :trailId")
    suspend fun deleteEdgesByTrailId(trailId: String)

    @Query("DELETE FROM trail_nodes WHERE id = :nodeId")
    suspend fun deleteNodeById(nodeId: String)
}
