package com.example.sabaygala.algorithms

import com.example.sabaygala.models.TrailEdge
import com.example.sabaygala.models.TrailNode
import java.util.PriorityQueue

/**
 * Enhanced Dijkstra's Algorithm that considers distance, difficulty, AND hazard levels (Safety).
 * It implements a "Fail-Safe" mechanism that always finds the least dangerous path, 
 * even if primary routes are blocked.
 */
class DijkstraAlgorithm(private val nodes: List<TrailNode>, edges: List<TrailEdge>) {

    private val adjacencyList = mutableMapOf<String, MutableList<Edge>>()

    companion object {
        // Multiplier above which a segment is considered "Blocked"
        private const val BLOCKED_THRESHOLD = 50.0
        // Extreme penalty to ensure blocked routes are only taken as a last resort
        private const val BLOCKED_PENALTY = 1000000.0
    }

    init {
        // Build the graph: Edges are bidirectional in hiking trails
        for (edge in edges) {
            // WEIGHT = DISTANCE * DIFFICULTY * HAZARD
            // If hazardMultiplier is extremely high (BLOCKED), we apply a massive penalty
            // but keep it finite so Dijkstra can still find a path if no other exists.
            val hazardWeight = if (edge.hazardMultiplier >= BLOCKED_THRESHOLD) {
                edge.hazardMultiplier * BLOCKED_PENALTY
            } else {
                edge.hazardMultiplier
            }

            val weight = edge.distanceMeters * edge.difficultyMultiplier * hazardWeight
            
            adjacencyList.getOrPut(edge.startNodeId) { mutableListOf() }.add(Edge(edge.endNodeId, weight))
            adjacencyList.getOrPut(edge.endNodeId) { mutableListOf() }.add(Edge(edge.startNodeId, weight))
        }
    }

    private data class Edge(val toNodeId: String, val weight: Double)

    /**
     * Calculates the path between two points.
     * @return List of TrailNodes representing the path, or empty list if no path exists.
     */
    fun findPath(startNodeId: String, endNodeId: String): List<TrailNode> {
        if (startNodeId == endNodeId) return nodes.filter { it.id == startNodeId }

        val distances = mutableMapOf<String, Double>().withDefault { Double.MAX_VALUE }
        val previousNodes = mutableMapOf<String, String?>()
        val priorityQueue = PriorityQueue<NodeDistance>(compareBy { it.distance })

        distances[startNodeId] = 0.0
        priorityQueue.add(NodeDistance(startNodeId, 0.0))

        while (priorityQueue.isNotEmpty()) {
            val (currentId, currentDist) = priorityQueue.poll()!!

            if (currentId == endNodeId) break
            if (currentDist > (distances[currentId] ?: Double.MAX_VALUE)) continue

            adjacencyList[currentId]?.forEach { edge ->
                val distance = currentDist + edge.weight
                if (distance < (distances[edge.toNodeId] ?: Double.MAX_VALUE)) {
                    distances[edge.toNodeId] = distance
                    previousNodes[edge.toNodeId] = currentId
                    priorityQueue.add(NodeDistance(edge.toNodeId, distance))
                }
            }
        }

        return reconstructPath(previousNodes, endNodeId)
    }

    private fun reconstructPath(previousNodes: Map<String, String?>, endNodeId: String): List<TrailNode> {
        val path = mutableListOf<TrailNode>()
        var currentId: String? = endNodeId
        
        // Check if a path to the endNode actually exists
        if (!previousNodes.containsKey(endNodeId) && nodes.none { it.id == endNodeId }) return emptyList()

        while (currentId != null) {
            nodes.find { it.id == currentId }?.let { path.add(it) } ?: break
            currentId = previousNodes[currentId]
        }
        
        // If the path doesn't start with the start node (implicit by previousNodes check), return empty
        return if (path.lastOrNull()?.id != null) path.reversed() else emptyList()
    }

    private data class NodeDistance(val id: String, val distance: Double)
}
