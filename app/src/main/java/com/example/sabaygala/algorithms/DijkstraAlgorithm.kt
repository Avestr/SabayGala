package com.example.sabaygala.algorithms

import com.example.sabaygala.models.TrailEdge
import com.example.sabaygala.models.TrailNode
import java.util.PriorityQueue

/**
 * Implementation of Dijkstra's Algorithm to find the safest and shortest path
 * through the mountain trails.
 */
class DijkstraAlgorithm(private val nodes: List<TrailNode>, private val edges: List<TrailEdge>) {

    private val adjacencyList = mutableMapOf<String, MutableList<Edge>>()

    init {
        // Build the graph: Edges are bidirectional in hiking trails
        for (edge in edges) {
            val weight = edge.distanceMeters * edge.difficultyMultiplier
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
        
        // If the end node was never reached, return empty
        if (!previousNodes.containsKey(endNodeId) && nodes.none { it.id == endNodeId }) return emptyList()

        while (currentId != null) {
            nodes.find { it.id == currentId }?.let { path.add(it) } ?: break
            currentId = previousNodes[currentId]
        }
        
        return if (path.lastOrNull()?.id != null) path.reversed() else emptyList()
    }

    private data class NodeDistance(val id: String, val distance: Double)
}
