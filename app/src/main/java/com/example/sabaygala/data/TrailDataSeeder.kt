package com.example.sabaygala.data

import android.content.Context
import android.util.Log
import com.example.sabaygala.algorithms.GpxParser
import com.example.sabaygala.algorithms.TrailMathUtils
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.SphericalUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Data seeder for trails. 
 * High-density node seeding for Bataan hiking spots using GPX files.
 * Corrected to prevent "messy" mixed routes and giant straight lines.
 */
object TrailDataSeeder {

    suspend fun seedIfEmpty(context: Context) {
        withContext(Dispatchers.IO) {
            val dao = TrailDatabase.getDatabase(context).trailDao()
            
            val officialTrails = listOf(
                "tarak_ridge", "mount_natib", "pantingan_peak", "mount_samat", "mariveles_traverse"
            )

            officialTrails.forEach { trailId ->
                val nodes = dao.getAllNodes().filter { it.trailId == trailId }
                // FORCE UPDATE: If trail has manual nodes (low ID count or pattern) or legacy ID scheme
                val isLegacy = nodes.any { it.id.length < 10 || !it.id.startsWith("${trailId}_") }
                val needsUpdate = nodes.isEmpty() || nodes.size < 50 || isLegacy || trailId == "mount_natib"
                
                if (needsUpdate) {
                    Log.d("TrailDataSeeder", "Trail $trailId needs a CLEAN high-density update. Current node count: ${nodes.size}")
                    
                    // NUCLEAR CLEAN: Wipe all existing nodes/edges for this trail ID to prevent merging
                    dao.deleteNodesByTrailId(trailId)
                    dao.deleteEdgesByTrailId(trailId)
                    
                    when (trailId) {
                        "tarak_ridge" -> seedTarakRidge(context, dao)
                        "mount_natib" -> seedMountNatib(context, dao)
                        "pantingan_peak" -> seedPantinganPeak(context, dao)
                        "mount_samat" -> seedMountSamat(context, dao)
                        "mariveles_traverse" -> seedMarivelesTraverse(context, dao)
                    }
                }
            }
        }
    }

    private suspend fun seedTarakRidge(context: Context, dao: TrailDao) {
        seedTrailFromGpx(
            context, dao, "tarak_ridge", "Mount Tarak Ridge", "Mariveles, Bataan",
            "Tarak_Peak.gpx", 1135, "Major Climb", 4,
            "A classic Bataan hike known for its steep rooty trails and the iconic 'Papaya River' campsite.",
            "https://images.unsplash.com/photo-1551632811-561732d1e306?q=80&w=1000&auto=format&fit=crop"
        )
    }

    private suspend fun seedMountNatib(context: Context, dao: TrailDao) {
        seedTrailFromGpx(
            context, dao, "mount_natib", "Mount Natib", "Orani, Bataan",
            "Mount_Natib.gpx", 1253, "Major Climb", 5,
            "An ancient caldera with mossy forests and the challenging Pasukulan Falls nearby.",
            "https://upload.wikimedia.org/wikipedia/commons/thumb/c/c5/Mount_Natib.jpg/800px-Mount_Natib.jpg"
        )
    }

    private suspend fun seedPantinganPeak(context: Context, dao: TrailDao) {
        seedTrailFromGpx(
            context, dao, "pantingan_peak", "Pantingan Peak", "Bagac, Bataan",
            "Pantingan_Peak_via_Pantingan_Trail.gpx", 1388, "Very Challenging", 6,
            "The highest peak in Bataan, offering a rugged and wild trail experience.",
            "https://images.unsplash.com/photo-1501785888041-af3ef285b470?q=80&w=1000&auto=format&fit=crop"
        )
    }

    private suspend fun seedMountSamat(context: Context, dao: TrailDao) {
        seedTrailFromGpx(
            context, dao, "mount_samat", "Mount Samat (Shrine of Valor)", "Pilar, Bataan",
            "Mount_Samat.gpx", 553, "Minor Climb", 1,
            "A historical landmark with a paved trail, ideal for beginners and families.",
            "https://images.unsplash.com/photo-1506744038136-46273834b3fb?q=80&w=1000&auto=format&fit=crop"
        )
    }

    private suspend fun seedMarivelesTraverse(context: Context, dao: TrailDao) {
        seedTrailFromGpx(
            context, dao, "mariveles_traverse", "Mariveles Peaks Traverse (PanTarak)", "Bagac to Mariveles, Bataan",
            "Mariveles_Peaks_Traverse.gpx", 1388, "Hard Hike", 9,
            "The ultimate Bataan hiking challenge, crossing multiple peaks in the Mariveles caldera.",
            "https://images.unsplash.com/photo-1441974231531-c6227db76b6e?q=80&w=1000&auto=format&fit=crop"
        )
    }

    private suspend fun seedTrailFromGpx(
        context: Context,
        dao: TrailDao,
        trailId: String,
        name: String,
        location: String,
        gpxFileName: String,
        elevation: Int,
        difficulty: String,
        difficultyScale: Int,
        description: String,
        imageUrl: String
    ) {
        try {
            val inputStream = context.assets.open("gpx/$gpxFileName")
            val allParsedPoints = GpxParser.parse(inputStream)
            if (allParsedPoints.isEmpty()) {
                Log.e("TrailDataSeeder", "No valid points found in $gpxFileName within Bataan bounds.")
                return
            }

            // REQUIREMENT: Path Integrity
            // Separate Path Points (trkpt/rtept) from waypoints (wpt).
            // Waypoints in GPX files are often landmarks that can be miles away from the trail.
            val pathBase = allParsedPoints.filter { !it.isCheckpoint }
            val landmarks = allParsedPoints.filter { it.isCheckpoint }
            
            // If the GPX ONLY has waypoints, we have to use them. Otherwise, we use ONLY path points for the line.
            val finalPathSource = if (pathBase.isNotEmpty()) pathBase else allParsedPoints
            val rawLatLngs = finalPathSource.map { it.latLng }
            
            // Apply Douglas-Peucker (10m tolerance to really smooth out noise while keeping curves)
            val simplifiedLatLngs = TrailMathUtils.simplifyPath(rawLatLngs, 10.0)
            
            // Assign sequence indices and recover elevation
            val finalNodes = simplifiedLatLngs.mapIndexed { index, latLng ->
                // Map back to nearest original point for elevation
                val nearestRaw = finalPathSource.minByOrNull { SphericalUtil.computeDistanceBetween(latLng, it.latLng) } ?: finalPathSource.first()
                
                // If a landmark is very close to this point, use its name
                val matchingLandmark = landmarks.find { SphericalUtil.computeDistanceBetween(latLng, it.latLng) < 30.0 }
                
                TrailNodeEntity(
                    id = "${trailId}_$index",
                    trailId = trailId,
                    name = matchingLandmark?.name ?: if (index == 0) "Jump-off" else if (index == simplifiedLatLngs.size - 1) "Summit" else "",
                    latitude = latLng.latitude,
                    longitude = latLng.longitude,
                    elevation = nearestRaw.elevation.toInt(),
                    isCheckpoint = matchingLandmark != null || index == 0 || index == simplifiedLatLngs.size - 1,
                    sequenceIndex = index
                )
            }

            val distanceKm = calculateTotalDistance(simplifiedLatLngs)

            val trail = TrailEntity(
                id = trailId,
                name = name,
                location = location,
                elevation = elevation,
                distanceKm = "%.1f".format(distanceKm).toDouble(),
                difficulty = difficulty,
                difficultyScale = difficultyScale,
                isValidated = true,
                imageUrl = imageUrl,
                description = description
            )

            // Final insertion logic
            dao.insertTrail(trail)
            dao.insertNodes(finalNodes)
            
            val edges = mutableListOf<TrailEdgeEntity>()
            for (i in 0 until finalNodes.size - 1) {
                val dist = SphericalUtil.computeDistanceBetween(finalNodes[i].toLatLng(), finalNodes[i+1].toLatLng())
                edges.add(TrailEdgeEntity(
                    trailId = trailId,
                    startNodeId = finalNodes[i].id,
                    endNodeId = finalNodes[i+1].id,
                    distanceMeters = dist,
                    difficultyMultiplier = 1.0 + (difficultyScale / 10.0)
                ))
            }
            dao.insertEdges(edges)

            // OVERWRITE FIREBASE: Force remote to match this high-density data
            val repository = TrailRepository(context)
            repository.pushTrailToRemote(trailId)
            
            // Safety: Remove any legacy nested nodes if they exist
            repository.getFirebaseReference().child("trails").child(trailId).child("nodes").removeValue()
            
            Log.d("TrailDataSeeder", "Seeded $name successfully. Nodes: ${finalNodes.size}, Dist: ${distanceKm}km")

        } catch (e: Exception) {
            Log.e("TrailDataSeeder", "FATAL: Failed to seed $name from $gpxFileName: ${e.message}", e)
        }
    }

    private fun calculateTotalDistance(points: List<LatLng>): Double {
        var total = 0.0
        for (i in 0 until points.size - 1) {
            total += SphericalUtil.computeDistanceBetween(points[i], points[i+1])
        }
        return total / 1000.0
    }
}
