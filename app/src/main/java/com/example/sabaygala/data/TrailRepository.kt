package com.example.sabaygala.data

import android.content.Context
import android.util.Log
import com.example.sabaygala.models.HikePost
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Repository class responsible for managing trail data.
 */
class TrailRepository(private val context: Context) {

    private val trailDao = TrailDatabase.getDatabase(context).trailDao()
    private val databaseUrl = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app"
    private val firebaseDb = FirebaseDatabase.getInstance(databaseUrl).reference
    private val auth = FirebaseAuth.getInstance()

    fun getFirebaseReference() = firebaseDb

    fun getAllTrails(): Flow<List<TrailWithNodesAndEdges>> = trailDao.getAllTrailsFlow()

    suspend fun getTrailById(trailId: String): TrailWithNodesAndEdges? = withContext(Dispatchers.IO) {
        trailDao.getTrailWithNodesAndEdgesById(trailId)
    }

    /**
     * Requirement: Real-time Admin Sync
     * Listens for hazard updates from the Admin Dashboard and reflects them locally.
     */
    fun startRealtimeHazardListener() {
        firebaseDb.child("trail_hazards").addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                snapshot.children.forEach { hazardSnap ->
                    val startId = hazardSnap.child("startNodeId").value?.toString() ?: ""
                    val endId = hazardSnap.child("endNodeId").value?.toString() ?: ""
                    val multiplier = (hazardSnap.child("multiplier").value as? Number)?.toDouble() ?: 1.0
                    val timestamp = (hazardSnap.child("timestamp").value as? Number)?.toLong() ?: System.currentTimeMillis()

                    if (startId.isNotEmpty() && endId.isNotEmpty()) {
                        @OptIn(DelicateCoroutinesApi::class)
                        GlobalScope.launch(Dispatchers.IO) {
                            trailDao.updateRouteHazard(startId, endId, multiplier, timestamp)
                            trailDao.updateRouteHazard(endId, startId, multiplier, timestamp)
                        }
                    }
                }
            }
            override fun onCancelled(error: DatabaseError) {
                Log.e("TrailRepository", "Hazard listener failed: ${error.message}")
            }
        })
    }

    /**
     * Requirement: Route-Wide Hazard Status Sync
     * Listens for overall trail safety updates (SAFE, WARNING, HAZARD).
     */
    fun startSafetyStatusListener(trailId: String) {
        firebaseDb.child("trail_route_status").child(trailId).addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val status = snapshot.child("status").value?.toString() ?: "SAFE"
                val reason = snapshot.child("reason").value?.toString() ?: ""
                val expiresAt = (snapshot.child("expiresAt").value as? Number)?.toLong() ?: 0L
                
                @OptIn(DelicateCoroutinesApi::class)
                GlobalScope.launch(Dispatchers.IO) {
                    trailDao.updateTrailSafetyStatus(trailId, status, reason, expiresAt)
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
    }

    /**
     * Requirement: Checkpoint Status Sync
     * Listens for hazard status updates on specific trail nodes.
     */
    fun startCheckpointStatusListener(trailId: String) {
        firebaseDb.child("trail_nodes").child(trailId).addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                snapshot.children.forEach { nodeSnap ->
                    val nodeId = nodeSnap.key ?: return@forEach
                    val status = nodeSnap.child("hazardStatus").value?.toString() ?: "SAFE"
                    val desc = nodeSnap.child("description").value?.toString() ?: ""
                    
                    @OptIn(DelicateCoroutinesApi::class)
                    GlobalScope.launch(Dispatchers.IO) {
                        trailDao.updateNodeHazardStatus(nodeId, status, desc)
                    }
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
    }

    suspend fun syncTrailsFromRemote() = withContext(Dispatchers.IO) {
        try {
            Log.d("TrailRepository", "Syncing lightweight trail list from Firebase...")
            // OPTIMIZATION: Only fetch the basic trail metadata for the dashboard
            // Don't download nodes and edges for everything at once to save data and speed up sync
            val trailsSnapshot = firebaseDb.child("trails").get().await()

            if (trailsSnapshot.exists()) {
                val newTrails = mutableListOf<TrailEntity>()

                trailsSnapshot.children.forEach { trailSnap ->
                    val trailKey = trailSnap.key ?: return@forEach
                    val trail = trailSnap.getValue(TrailEntity::class.java)?.copy(id = trailKey)
                    if (trail != null) {
                        newTrails.add(trail)
                    }
                }

                if (newTrails.isNotEmpty()) {
                    trailDao.insertTrail(newTrails)
                    Log.d("TrailRepository", "Lightweight sync successful: ${newTrails.size} trails updated.")
                }
            }
        } catch (e: Exception) {
            Log.e("TrailRepository", "Sync failed: ${e.message}", e)
        }
    }

    /**
     * Syncs a single trail and its components.
     * Guaranteed to fetch the latest nodes from Firebase for the given trail.
     */
    suspend fun syncSingleTrail(trailId: String) = withContext(Dispatchers.IO) {
        try {
            Log.d("TrailRepository", "Syncing single trail from remote: $trailId")
            val trailSnap = firebaseDb.child("trails").child(trailId).get().await()
            if (trailSnap.exists()) {
                val trail = trailSnap.getValue(TrailEntity::class.java)?.copy(id = trailId)
                if (trail != null) {
                    // Check for route property (contract with admin website)
                    if (trailSnap.hasChild("route")) {
                        // In a real app, we might store the path in a separate table
                        // For now, we update the trail entity metadata
                        val routeUpdated = (trailSnap.child("routeUpdatedAt").value as? Number)?.toLong() ?: 0L
                        trailDao.insertTrail(trail.copy(routeUpdatedAt = routeUpdated))
                    }

                    // Try separate root first, then nested for nodes
                    var nodesSnap = firebaseDb.child("trail_nodes").child(trailId).get().await()
                    if (!nodesSnap.exists()) {
                        nodesSnap = trailSnap.child("nodes")
                    }
                    
                    val nodes = mutableListOf<TrailNodeEntity>()
                    nodesSnap.children.forEach { nodeSnap ->
                        nodeSnap.getValue(TrailNodeEntity::class.java)?.let { node ->
                            val nodeKey = nodeSnap.key ?: ""
                            val finalId = if (node.id.isNullOrEmpty() || node.id.length < 5 || node.id.toIntOrNull() != null) {
                                "${trailId}_${nodeKey}"
                            } else {
                                node.id
                            }
                            // Capture hazard status and sequence index from admin/remote
                            val hazardStatus = nodeSnap.child("hazardStatus").value?.toString() ?: "SAFE"
                            val remoteSequence = nodeSnap.child("sequenceIndex").getValue(Int::class.java) 
                                ?: nodeKey.toIntOrNull() 
                                ?: node.sequenceIndex
                            
                            nodes.add(node.copy(
                                id = finalId, 
                                trailId = trailId, 
                                hazardStatus = hazardStatus,
                                sequenceIndex = remoteSequence
                            ))
                        }
                    }
                    
                    var edgesSnap = firebaseDb.child("trail_edges").child(trailId).get().await()
                    if (!edgesSnap.exists()) {
                        edgesSnap = trailSnap.child("edges")
                    }
                    
                    val edges = mutableListOf<TrailEdgeEntity>()
                    edgesSnap.children.forEach { edgeSnap ->
                        edgeSnap.getValue(TrailEdgeEntity::class.java)?.let { edge ->
                            edges.add(edge.copy(trailId = trailId))
                        }
                    }
                    
                    trailDao.insertTrail(trail)
                    if (nodes.isNotEmpty()) {
                        // REQUIREMENT: Clean Sync
                        // Delete old local nodes before inserting fresh ones from Firebase
                        // to prevent mixing different path versions.
                        trailDao.deleteNodesByTrailId(trailId)
                        trailDao.deleteEdgesByTrailId(trailId)
                        trailDao.insertNodes(nodes)
                    }
                    if (edges.isNotEmpty()) trailDao.insertEdges(edges)
                    Log.d("TrailRepository", "Single trail sync complete: ${nodes.size} nodes found for $trailId")
                }
            }
        } catch (e: Exception) {
            Log.e("TrailRepository", "Single trail sync failed for $trailId: ${e.message}")
        }
    }

    suspend fun updateHazardMultiplier(startId: String, endId: String, multiplier: Double) = withContext(Dispatchers.IO) {
        val timestamp = System.currentTimeMillis()
        trailDao.updateRouteHazard(startId, endId, multiplier, timestamp)
        trailDao.updateRouteHazard(endId, startId, multiplier, timestamp)
        
        val trailId = trailDao.getTrailIdForEdge(startId, endId)
        if (trailId != null) {
            val syncData = mapOf(
                "trailId" to trailId,
                "startNodeId" to startId,
                "endNodeId" to endId,
                "multiplier" to multiplier,
                "timestamp" to timestamp
            )
            firebaseDb.child("trail_hazards").child("${startId}_${endId}").setValue(syncData)
        }
    }

    suspend fun syncGearShops() = withContext(Dispatchers.IO) {
        try {
            Log.d("TrailRepository", "Syncing Gear Shops from Firebase...")
            val snapshot = firebaseDb.child("gear_shops").get().await()
            if (snapshot.exists()) {
                val shops = mutableListOf<GearShopEntity>()
                snapshot.children.forEach { snap ->
                    val shop = snap.getValue(GearShopEntity::class.java)
                    if (shop != null) shops.add(shop)
                }
                if (shops.isNotEmpty()) {
                    trailDao.clearGearShops()
                    trailDao.insertGearShops(shops)
                }
            }
        } catch (e: Exception) {
            Log.e("TrailRepository", "Gear shop sync failed: ${e.message}")
        }
    }

    /**
     * Requirement: User Trail Submission
     * Uploads a user-recorded trail to /trail_submissions for admin validation.
     */
    suspend fun submitTrailSubmission(submissionId: String, data: Map<String, Any>) = withContext(Dispatchers.IO) {
        firebaseDb.child("trail_submissions").child(submissionId).setValue(data).await()
        logUserActivity("trail_submission_created", mapOf("submissionId" to submissionId))
    }

    /**
     * Requirement: User Activity Events
     * Logs significant hike events for admin monitoring.
     */
    fun logUserActivity(eventType: String, details: Map<String, Any>) {
        val userId = auth.currentUser?.uid ?: return
        val eventId = "event_${System.currentTimeMillis()}"
        val event = mutableMapOf<String, Any>(
            "userId" to userId,
            "eventType" to eventType,
            "timestamp" to ServerValue.TIMESTAMP
        )
        event.putAll(details)
        firebaseDb.child("user_activity").child(eventId).setValue(event)
    }

    suspend fun getGearShops(): List<GearShopEntity> = withContext(Dispatchers.IO) {
        trailDao.getAllGearShops()
    }

    suspend fun syncPosts() { /* ... */ }
    fun getCachedPosts(): Flow<List<PostEntity>> = trailDao.getAllPostsFlow()
    suspend fun downloadTrailForOffline(trailId: String) { trailDao.updateDownloadStatus(trailId, true) }
    suspend fun getOfflineBuddies(): List<BuddyEntity> = trailDao.getAllBuddyLocations()

    /**
     * Overwrites remote Firebase data with local high-density trail data.
     * Used after GPX seeding to ensure messy old routes are replaced.
     */
    suspend fun pushTrailToRemote(trailId: String) = withContext(Dispatchers.IO) {
        try {
            val trailWithNodes = trailDao.getTrailWithNodesAndEdgesById(trailId) ?: return@withContext
            
            // Overwrite trail metadata
            firebaseDb.child("trails").child(trailId).setValue(trailWithNodes.trail).await()
            
            // Overwrite all nodes for this trail to replace messy old points
            firebaseDb.child("trail_nodes").child(trailId).setValue(trailWithNodes.nodes).await()
            
            // Also push the route array expected by the Admin Web Dashboard Trail Route Editor
            val sortedNodes = trailWithNodes.nodes.sortedBy { it.sequenceIndex }
            val routeList = sortedNodes.map { node ->
                mapOf(
                    "latitude" to node.latitude,
                    "longitude" to node.longitude,
                    "altitude" to node.elevation.toDouble()
                )
            }
            firebaseDb.child("trails").child(trailId).child("route").setValue(routeList).await()
            firebaseDb.child("trails").child(trailId).child("routeUpdatedAt").setValue(System.currentTimeMillis()).await()
            
            // Mark as synced locally
            trailDao.updateTrailSyncStatus(trailId, true)
            Log.d("TrailRepository", "Successfully pushed high-density path & web route for $trailId to Firebase.")
        } catch (e: Exception) {
            Log.e("TrailRepository", "Failed to push $trailId to Firebase: ${e.message}")
        }
    }
}
