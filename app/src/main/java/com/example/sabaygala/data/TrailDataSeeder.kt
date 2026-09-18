package com.example.sabaygala.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Data seeder for trails. 
 * High-density node seeding for Bataan hiking spots to improve safety tracking and geofencing.
 * Updated with standardized 1/9 difficulty scale and elevation gain data.
 */
object TrailDataSeeder {

    suspend fun seedIfEmpty(context: Context) {
        withContext(Dispatchers.IO) {
            val dao = TrailDatabase.getDatabase(context).trailDao()
            
            // Check if trails already exist to avoid unnecessary clearing
            val existingTrails = dao.getAllNodes() // Use nodes as a proxy for data presence
            if (existingTrails.isNotEmpty()) {
                Log.d("TrailDataSeeder", "Database already has data. Skipping seed.")
                return@withContext
            }
            
            Log.d("TrailDataSeeder", "Database is empty. Seeding Bataan trails...")
            
            seedTarakRidge(dao)
            seedMountNatib(dao)
            seedPantinganPeak(dao)
            seedMountSamat(dao)
            seedMarivelesTraverse(dao)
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
            difficultyScale = 4,
            isValidated = true,
            imageUrl = "https://images.unsplash.com/photo-1551632811-561732d1e306?q=80&w=1000&auto=format&fit=crop",
            description = "A classic Bataan hike known for its steep rooty trails and the iconic 'Papaya River' campsite."
        )

        val nodes = listOf(
            TrailNodeEntity(id = "tarak_1", trailId = trailId, name = "Jump-off (Brgy. Alas-asin)", latitude = 14.5025, longitude = 120.5014, elevation = 50, isCheckpoint = true, description = "Registration area"),
            TrailNodeEntity(id = "tarak_1_5", trailId = trailId, name = "Nipa Hut Rest Area", latitude = 14.5035, longitude = 120.5022, elevation = 150, isCheckpoint = false, description = "First major rest stop"),
            TrailNodeEntity(id = "tarak_2", trailId = trailId, name = "Papaya River", latitude = 14.5050, longitude = 120.5030, elevation = 320, isCheckpoint = true, description = "Water source and campsite"),
            TrailNodeEntity(id = "tarak_2_5", trailId = trailId, name = "Rooty Trail Ascent", latitude = 14.5065, longitude = 120.5040, elevation = 650, isCheckpoint = false, description = "Start of steep ridge climb"),
            TrailNodeEntity(id = "tarak_3", trailId = trailId, name = "Tarak Ridge Viewpoint", latitude = 14.5080, longitude = 120.5050, elevation = 1010, isCheckpoint = true, description = "Stunning view of Bataan and Manila Bay"),
            TrailNodeEntity(id = "tarak_4", trailId = trailId, name = "Tarak Peak", latitude = 14.5100, longitude = 120.5065, elevation = 1135, isCheckpoint = true, description = "Highest point of the ridge")
        )

        val edges = listOf(
            TrailEdgeEntity(trailId = trailId, startNodeId = "tarak_1", endNodeId = "tarak_1_5", distanceMeters = 2500.0, difficultyMultiplier = 1.0),
            TrailEdgeEntity(trailId = trailId, startNodeId = "tarak_1_5", endNodeId = "tarak_2", distanceMeters = 2500.0, difficultyMultiplier = 1.2),
            TrailEdgeEntity(trailId = trailId, startNodeId = "tarak_2", endNodeId = "tarak_2_5", distanceMeters = 800.0, difficultyMultiplier = 2.0),
            TrailEdgeEntity(trailId = trailId, startNodeId = "tarak_2_5", endNodeId = "tarak_3", distanceMeters = 1200.0, difficultyMultiplier = 3.0),
            TrailEdgeEntity(trailId = trailId, startNodeId = "tarak_3", endNodeId = "tarak_4", distanceMeters = 600.0, difficultyMultiplier = 1.5)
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
            difficulty = "Major Climb",
            difficultyScale = 5,
            isValidated = true,
            imageUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/c/c5/Mount_Natib.jpg/800px-Mount_Natib.jpg",
            description = "An ancient caldera with mossy forests and the challenging Pasukulan Falls nearby."
        )

        val nodes = listOf(
            TrailNodeEntity(id = "natib_1", trailId = trailId, name = "Tala Jump-off", latitude = 14.7167, longitude = 120.4667, elevation = 300, isCheckpoint = true, description = "Trailhead in Orani"),
            TrailNodeEntity(id = "natib_1_5", trailId = trailId, name = "View Deck", latitude = 14.7140, longitude = 120.4500, elevation = 550, isCheckpoint = false, description = "First landmark after gradual ascent"),
            TrailNodeEntity(id = "natib_2", trailId = trailId, name = "Pinagmutukan Junction", latitude = 14.7120, longitude = 120.4300, elevation = 820, isCheckpoint = true, description = "Junction towards caldera"),
            TrailNodeEntity(id = "natib_3", trailId = trailId, name = "Natib Bunkhouse", latitude = 14.7110, longitude = 120.4100, elevation = 1050, isCheckpoint = true, description = "Pre-summit campsite"),
            TrailNodeEntity(id = "natib_4", trailId = trailId, name = "Summit/Caldera", latitude = 14.7100, longitude = 120.3900, elevation = 1253, isCheckpoint = true, description = "Inactive volcano peak")
        )

        val edges = listOf(
            TrailEdgeEntity(trailId = trailId, startNodeId = "natib_1", endNodeId = "natib_1_5", distanceMeters = 5000.0, difficultyMultiplier = 1.0),
            TrailEdgeEntity(trailId = trailId, startNodeId = "natib_1_5", endNodeId = "natib_2", distanceMeters = 6000.0, difficultyMultiplier = 1.5),
            TrailEdgeEntity(trailId = trailId, startNodeId = "natib_2", endNodeId = "natib_3", distanceMeters = 2000.0, difficultyMultiplier = 2.0),
            TrailEdgeEntity(trailId = trailId, startNodeId = "natib_3", endNodeId = "natib_4", distanceMeters = 1250.0, difficultyMultiplier = 3.5)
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
            difficulty = "Very Challenging",
            difficultyScale = 6,
            isValidated = true,
            imageUrl = "https://images.unsplash.com/photo-1501785888041-af3ef285b470?q=80&w=1000&auto=format&fit=crop",
            description = "The highest peak in Bataan, offering a rugged and wild trail experience."
        )

        val nodes = listOf(
            TrailNodeEntity(id = "pantingan_1", trailId = trailId, name = "Sitio Gabon Jump-off", latitude = 14.4833, longitude = 120.4167, elevation = 200, isCheckpoint = true, description = "Starting point in Bagac"),
            TrailNodeEntity(id = "pantingan_1_5", trailId = trailId, name = "River Crossing", latitude = 14.4820, longitude = 120.4250, elevation = 180, isCheckpoint = false, description = "Water source 1"),
            TrailNodeEntity(id = "pantingan_2", trailId = trailId, name = "Bakwat River", latitude = 14.4810, longitude = 120.4350, elevation = 500, isCheckpoint = true, description = "Major campsite"),
            TrailNodeEntity(id = "pantingan_3", trailId = trailId, name = "Pantingan Peak", latitude = 14.4800, longitude = 120.4500, elevation = 1388, isCheckpoint = true, description = "Highest point of Mt. Mariveles")
        )

        val edges = listOf(
            TrailEdgeEntity(trailId = trailId, startNodeId = "pantingan_1", endNodeId = "pantingan_1_5", distanceMeters = 4000.0, difficultyMultiplier = 1.5),
            TrailEdgeEntity(trailId = trailId, startNodeId = "pantingan_1_5", endNodeId = "pantingan_2", distanceMeters = 4500.0, difficultyMultiplier = 2.5),
            TrailEdgeEntity(trailId = trailId, startNodeId = "pantingan_2", endNodeId = "pantingan_3", distanceMeters = 3000.0, difficultyMultiplier = 3.5)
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
            difficulty = "Minor Climb",
            difficultyScale = 1,
            isValidated = true,
            imageUrl = "https://images.unsplash.com/photo-1506744038136-46273834b3fb?q=80&w=1000&auto=format&fit=crop",
            description = "A historical landmark with a paved trail, ideal for beginners and families."
        )

        val nodes = listOf(
            TrailNodeEntity(id = "samat_1", trailId = trailId, name = "Base Gate", latitude = 14.6042, longitude = 120.5147, elevation = 100, isCheckpoint = true, description = "Historical site entrance"),
            TrailNodeEntity(id = "samat_2", trailId = trailId, name = "Memorial Cross", latitude = 14.6061, longitude = 120.5122, elevation = 553, isCheckpoint = true, description = "Historical Landmark")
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
            difficulty = "Hard Hike",
            difficultyScale = 9,
            isValidated = true,
            imageUrl = "https://images.unsplash.com/photo-1441974231531-c6227db76b6e?q=80&w=1000&auto=format&fit=crop",
            description = "The ultimate Bataan hiking challenge, crossing multiple peaks in the Mariveles caldera."
        )

        val nodes = listOf(
            TrailNodeEntity(id = "traverse_1", trailId = trailId, name = "Sitio Gabon (Bagac)", latitude = 14.4833, longitude = 120.4167, elevation = 200, isCheckpoint = true, description = "Entry point"),
            TrailNodeEntity(id = "traverse_2", trailId = trailId, name = "Pantingan Peak", latitude = 14.4800, longitude = 120.4500, elevation = 1388, isCheckpoint = true, description = "Peak 1"),
            TrailNodeEntity(id = "traverse_3", trailId = trailId, name = "Tarak Ridge", latitude = 14.5080, longitude = 120.5050, elevation = 1010, isCheckpoint = true, description = "Peak 2"),
            TrailNodeEntity(id = "traverse_4", trailId = trailId, name = "Brgy. Alas-asin (Mariveles)", latitude = 14.5025, longitude = 120.5014, elevation = 50, isCheckpoint = true, description = "Exit point")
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
