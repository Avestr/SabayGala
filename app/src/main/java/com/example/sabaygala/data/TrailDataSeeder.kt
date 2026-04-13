package com.example.sabaygala.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object TrailDataSeeder {

    suspend fun seedIfEmpty(context: Context) {
        withContext(Dispatchers.IO) {
            val dao = TrailDatabase.getDatabase(context).trailDao()
            val existing = dao.getAllTrailsWithNodesAndEdges()
            
            if (existing.isEmpty()) {
                seedTarakRidge(dao)
                seedPicoDeLoro(dao)
                seedMountNatib(dao)
                seedPantinganPeak(dao)
                seedMountSamat(dao)
                seedMarivelesTraverse(dao)
            }
        }
    }

    private suspend fun seedTarakRidge(dao: TrailDao) {
        val trailId = "tarak_ridge"
        
        val trail = TrailEntity(
            id = trailId,
            name = "Mount Tarak Ridge",
            location = "Mariveles, Bataan",
            elevation = 1135,
            distanceKm = 14.2,
            estimatedTime = "5-6 hrs",
            difficulty = "Major Climb",
            imageUrl = "https://images.unsplash.com/photo-1551632811-561732d1e306?q=80&w=1000&auto=format&fit=crop"
        )

        val nodes = listOf(
            TrailNodeEntity("tarak_1", trailId, "Jump-off (Brgy. Alas-asin)", 14.5025, 120.5014, true, "Registration area"),
            TrailNodeEntity("tarak_2", trailId, "Papaya River", 14.5050, 120.5030, true, "Water source and campsite"),
            TrailNodeEntity("tarak_3", trailId, "Tarak Ridge Viewpoint", 14.5080, 120.5050, true, "Stunning view of Bataan and Manila Bay")
        )

        val edges = listOf(
            TrailEdgeEntity(trailId = trailId, startNodeId = "tarak_1", endNodeId = "tarak_2", distanceMeters = 5000.0, difficultyMultiplier = 1.0),
            TrailEdgeEntity(trailId = trailId, startNodeId = "tarak_2", endNodeId = "tarak_3", distanceMeters = 2000.0, difficultyMultiplier = 2.5)
        )

        dao.insertTrail(trail)
        dao.insertNodes(nodes)
        dao.insertEdges(edges)
    }

    private suspend fun seedPicoDeLoro(dao: TrailDao) {
        val trailId = "pico_de_loro"
        
        val trail = TrailEntity(
            id = trailId,
            name = "Mount Pico de Loro",
            location = "Ternate, Cavite",
            elevation = 664,
            distanceKm = 5.0,
            estimatedTime = "2-3 hrs",
            difficulty = "Minor Climb",
            imageUrl = "https://images.unsplash.com/photo-1464822759023-fed622ff2c3b?q=80&w=1000&auto=format&fit=crop"
        )

        val nodes = listOf(
            TrailNodeEntity("pico_1", trailId, "Magnetic Hill Jump-off", 14.2833, 120.6167, true, "Starting point"),
            TrailNodeEntity("pico_2", trailId, "Campsite", 14.2790, 120.6200, true, "Rest area"),
            TrailNodeEntity("pico_3", trailId, "Summit (Parrot's Beak)", 14.2750, 120.6250, true, "Iconic monolith and summit")
        )

        val edges = listOf(
            TrailEdgeEntity(trailId = trailId, startNodeId = "pico_1", endNodeId = "pico_2", distanceMeters = 3000.0, difficultyMultiplier = 1.2),
            TrailEdgeEntity(trailId = trailId, startNodeId = "pico_2", endNodeId = "pico_3", distanceMeters = 2000.0, difficultyMultiplier = 2.0)
        )

        dao.insertTrail(trail)
        dao.insertNodes(nodes)
        dao.insertEdges(edges)
    }

    private suspend fun seedMountNatib(dao: TrailDao) {
        val trailId = "mount_natib"
        val trail = TrailEntity(
            id = trailId,
            name = "Mount Natib",
            location = "Orani, Bataan",
            elevation = 1253,
            distanceKm = 28.5,
            estimatedTime = "13.5 hrs",
            difficulty = "Major Climb (5/9)",
            imageUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/c/c5/Mount_Natib.jpg/800px-Mount_Natib.jpg"
        )

        val nodes = listOf(
            TrailNodeEntity("natib_1", trailId, "Tala Jump-off", 14.7167, 120.4667, true, "Trailhead in Orani"),
            TrailNodeEntity("natib_2", trailId, "Summit/Caldera", 14.7100, 120.3900, true, "Inactive volcano peak")
        )

        val edges = listOf(
            TrailEdgeEntity(trailId = trailId, startNodeId = "natib_1", endNodeId = "natib_2", distanceMeters = 14250.0, difficultyMultiplier = 2.0)
        )

        dao.insertTrail(trail)
        dao.insertNodes(nodes)
        dao.insertEdges(edges)
    }

    private suspend fun seedPantinganPeak(dao: TrailDao) {
        val trailId = "pantingan_peak"
        val trail = TrailEntity(
            id = trailId,
            name = "Pantingan Peak",
            location = "Bagac, Bataan",
            elevation = 1388,
            distanceKm = 23.0,
            estimatedTime = "20-23 hrs",
            difficulty = "Very Challenging (6/9)",
            imageUrl = "https://images.unsplash.com/photo-1501785888041-af3ef285b470?q=80&w=1000&auto=format&fit=crop"
        )

        val nodes = listOf(
            TrailNodeEntity("pantingan_1", trailId, "Sitio Gabon Jump-off", 14.4833, 120.4167, true, "Starting point in Bagac"),
            TrailNodeEntity("pantingan_2", trailId, "Pantingan Peak", 14.4800, 120.4500, true, "Highest point of Mt. Mariveles")
        )

        val edges = listOf(
            TrailEdgeEntity(trailId = trailId, startNodeId = "pantingan_1", endNodeId = "pantingan_2", distanceMeters = 11500.0, difficultyMultiplier = 3.0)
        )

        dao.insertTrail(trail)
        dao.insertNodes(nodes)
        dao.insertEdges(edges)
    }

    private suspend fun seedMountSamat(dao: TrailDao) {
        val trailId = "mount_samat"
        val trail = TrailEntity(
            id = trailId,
            name = "Mount Samat (Shrine of Valor)",
            location = "Pilar, Bataan",
            elevation = 553,
            distanceKm = 8.0,
            estimatedTime = "1-2 hrs",
            difficulty = "Minor Climb (1/9)",
            imageUrl = "https://images.unsplash.com/photo-1506744038136-46273834b3fb?q=80&w=1000&auto=format&fit=crop"
        )

        val nodes = listOf(
            TrailNodeEntity("samat_1", trailId, "Base Gate", 14.6042, 120.5147, true, "Historical site entrance"),
            TrailNodeEntity("samat_2", trailId, "Memorial Cross", 14.6061, 120.5122, true, "Historical Landmark")
        )

        val edges = listOf(
            TrailEdgeEntity(trailId = trailId, startNodeId = "samat_1", endNodeId = "samat_2", distanceMeters = 4000.0, difficultyMultiplier = 1.0)
        )

        dao.insertTrail(trail)
        dao.insertNodes(nodes)
        dao.insertEdges(edges)
    }

    private suspend fun seedMarivelesTraverse(dao: TrailDao) {
        val trailId = "mariveles_traverse"
        val trail = TrailEntity(
            id = trailId,
            name = "Mariveles Peaks Traverse (PanTarak)",
            location = "Bagac to Mariveles, Bataan",
            elevation = 1388,
            distanceKm = 37.2,
            estimatedTime = "18.5-20.5 hrs",
            difficulty = "Hard Hike (9/9)",
            imageUrl = "https://images.unsplash.com/photo-1441974231531-c6227db76b6e?q=80&w=1000&auto=format&fit=crop"
        )

        val nodes = listOf(
            TrailNodeEntity("traverse_1", trailId, "Sitio Gabon (Bagac)", 14.4833, 120.4167, true, "Entry point"),
            TrailNodeEntity("traverse_2", trailId, "Pantingan Peak", 14.4800, 120.4500, true, "Peak 1"),
            TrailNodeEntity("traverse_3", trailId, "Tarak Ridge", 14.5080, 120.5050, true, "Peak 2"),
            TrailNodeEntity("traverse_4", trailId, "Brgy. Alas-asin (Mariveles)", 14.5025, 120.5014, true, "Exit point")
        )

        val edges = listOf(
            TrailEdgeEntity(trailId = trailId, startNodeId = "traverse_1", endNodeId = "traverse_2", distanceMeters = 11500.0, difficultyMultiplier = 3.0),
            TrailEdgeEntity(trailId = trailId, startNodeId = "traverse_2", endNodeId = "traverse_3", distanceMeters = 15000.0, difficultyMultiplier = 3.5),
            TrailEdgeEntity(trailId = trailId, startNodeId = "traverse_3", endNodeId = "traverse_4", distanceMeters = 10700.0, difficultyMultiplier = 2.0)
        )

        dao.insertTrail(trail)
        dao.insertNodes(nodes)
        dao.insertEdges(edges)
    }
}
