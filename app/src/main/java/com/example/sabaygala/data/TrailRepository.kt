package com.example.sabaygala.data

import android.content.Context
import android.util.Log
import com.example.sabaygala.models.HikePost
import com.google.firebase.database.*
import kotlinx.coroutines.Dispatchers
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
                        @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
                        kotlinx.coroutines.GlobalScope.launch(Dispatchers.IO) {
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

    suspend fun syncTrailsFromRemote() = withContext(Dispatchers.IO) {
        try {
            Log.d("TrailRepository", "Starting full trail sync from Firebase...")
            val trailsSnapshot = firebaseDb.child("trails").get().await()
            val nodesRootSnapshot = firebaseDb.child("trail_nodes").get().await()
            val edgesRootSnapshot = firebaseDb.child("trail_edges").get().await()

            if (trailsSnapshot.exists()) {
                val newTrails = mutableListOf<TrailEntity>()
                val newNodes = mutableListOf<TrailNodeEntity>()
                val newEdges = mutableListOf<TrailEdgeEntity>()

                trailsSnapshot.children.forEach { trailSnap ->
                    val trailKey = trailSnap.key ?: return@forEach
                    val trail = trailSnap.getValue(TrailEntity::class.java)?.copy(id = trailKey)
                    
                    if (trail != null) {
                        newTrails.add(trail)
                        
                        // Sync nodes
                        val nodesSnapshot = if (nodesRootSnapshot.child(trailKey).exists()) {
                            nodesRootSnapshot.child(trailKey)
                        } else {
                            trailSnap.child("nodes")
                        }

                        nodesSnapshot.children.forEach { nodeSnap ->
                            val node = nodeSnap.getValue(TrailNodeEntity::class.java)
                            if (node != null) {
                                // Ensure ID uniqueness by prefixing with trailId if it's just an index
                                val nodeKey = nodeSnap.key ?: ""
                                val finalId = if (node.id.isNullOrEmpty() || node.id.length < 5 || node.id.toIntOrNull() != null) {
                                    "${trailKey}_${nodeKey}"
                                } else {
                                    node.id
                                }
                                newNodes.add(node.copy(id = finalId, trailId = trailKey))
                            }
                        }

                        // Sync edges
                        val edgesSnapshot = if (edgesRootSnapshot.child(trailKey).exists()) {
                            edgesRootSnapshot.child(trailKey)
                        } else {
                            trailSnap.child("edges")
                        }

                        edgesSnapshot.children.forEach { edgeSnap ->
                            val edge = edgeSnap.getValue(TrailEdgeEntity::class.java)
                            if (edge != null) {
                                newEdges.add(edge.copy(trailId = trailKey))
                            }
                        }
                    }
                }

                if (newTrails.isNotEmpty()) {
                    trailDao.insertTrail(newTrails)
                    if (newNodes.isNotEmpty()) trailDao.insertNodes(newNodes)
                    if (newEdges.isNotEmpty()) trailDao.insertEdges(newEdges)
                    Log.d("TrailRepository", "Sync successful: ${newTrails.size} trails, ${newNodes.size} nodes synced.")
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
                    // Try separate root first, then nested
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
                            nodes.add(node.copy(id = finalId, trailId = trailId))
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
                    if (nodes.isNotEmpty()) trailDao.insertNodes(nodes)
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

    suspend fun getGearShops(): List<GearShopEntity> = withContext(Dispatchers.IO) {
        trailDao.getAllGearShops()
    }

    suspend fun syncPosts() { /* ... */ }
    fun getCachedPosts(): Flow<List<PostEntity>> = trailDao.getAllPostsFlow()
    suspend fun downloadTrailForOffline(trailId: String) { trailDao.updateDownloadStatus(trailId, true) }
    suspend fun getOfflineBuddies(): List<BuddyEntity> = trailDao.getAllBuddyLocations()
}
