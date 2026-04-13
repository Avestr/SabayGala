package com.example.sabaygala.data

import androidx.room.*

@Dao
interface TrailDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrail(trail: TrailEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNodes(nodes: List<TrailNodeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEdges(edges: List<TrailEdgeEntity>)

    @Transaction
    @Query("SELECT * FROM trails")
    suspend fun getAllTrailsWithNodesAndEdges(): List<TrailWithNodesAndEdges>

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

    @Query("UPDATE trails SET isSynced = :status WHERE id = :trailId")
    suspend fun updateTrailSyncStatus(trailId: String, status: Boolean)

    // SMS Queue Operations
    @Insert
    suspend fun enqueueSms(sms: SmsQueueEntity)

    @Query("SELECT * FROM sms_queue WHERE isSent = 0")
    suspend fun getPendingSms(): List<SmsQueueEntity>

    @Update
    suspend fun updateSms(sms: SmsQueueEntity)

    @Delete
    suspend fun deleteSms(sms: SmsQueueEntity)
}
