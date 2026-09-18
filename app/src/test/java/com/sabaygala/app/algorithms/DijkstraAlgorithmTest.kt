package com.example.sabaygala.algorithms

import com.example.sabaygala.models.TrailEdge
import com.example.sabaygala.models.TrailNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DijkstraAlgorithmTest {

    @Test
    fun `findPath should avoid high hazard segments`() {
        // Setup a simple diamond graph: A -> B -> D (Safe) vs A -> C -> D (High Hazard)
        val nodes = listOf(
            TrailNode(id = "A", name = "Start"),
            TrailNode(id = "B", name = "Safe Midpoint"),
            TrailNode(id = "C", name = "Hazardous Midpoint"),
            TrailNode(id = "D", name = "End")
        )

        val edges = listOf(
            TrailEdge(startNodeId = "A", endNodeId = "B", distanceMeters = 100.0),
            TrailEdge(startNodeId = "B", endNodeId = "D", distanceMeters = 100.0),
            TrailEdge(startNodeId = "A", endNodeId = "C", distanceMeters = 50.0), // Shorter but...
            TrailEdge(startNodeId = "C", endNodeId = "D", distanceMeters = 50.0, hazardMultiplier = 60.0) // ...Extremely Hazardous (Blocked)
        )

        val algorithm = DijkstraAlgorithm(nodes, edges)
        val path = algorithm.findPath("A", "D")

        // Should choose A -> B -> D despite being longer (200m vs 100m) because C-D is "Blocked"
        assertEquals(3, path.size)
        assertEquals("A", path[0].id)
        assertEquals("B", path[1].id)
        assertEquals("D", path[2].id)
    }

    @Test
    fun `findPath should take hazardous route if it is the only option (Fail-Safe)`() {
        // Setup: A -> C -> D is the ONLY route, and it is hazardous
        val nodes = listOf(
            TrailNode(id = "A", name = "Start"),
            TrailNode(id = "C", name = "Hazardous Midpoint"),
            TrailNode(id = "D", name = "End")
        )

        val edges = listOf(
            TrailEdge(startNodeId = "A", endNodeId = "C", distanceMeters = 50.0),
            TrailEdge(startNodeId = "C", endNodeId = "D", distanceMeters = 50.0, hazardMultiplier = 100.0) // Blocked
        )

        val algorithm = DijkstraAlgorithm(nodes, edges)
        val path = algorithm.findPath("A", "D")

        // Fail-Safe: Should still return a path because it's better than being trapped
        assertEquals(3, path.size)
        assertEquals("D", path.last().id)
    }
}
