package com.example.sabaygala.models

import com.google.firebase.auth.FirebaseUser

/**
 * Helper object to build canonical Firebase Realtime Database active hike maps.
 * Ensures compatibility with the SabayGala Admin Live Monitor schema expectations under /active_hikes/{userId}.
 */
object ActiveHikeHelper {

    fun buildActiveHikeMap(
        user: FirebaseUser,
        trailId: String?,
        trailName: String?,
        lat: Double,
        lon: Double,
        elevation: Int = 0,
        status: String = "ACTIVE",
        online: Boolean = true,
        isOnline: Boolean = true,
        startTime: Long = System.currentTimeMillis(),
        lastUpdate: Long = System.currentTimeMillis(),
        lastHeartbeat: Long = System.currentTimeMillis(),
        lastLocationUpdate: Long = System.currentTimeMillis(),
        distanceCovered: Int = 0,
        totalDistance: Int = 0,
        estimatedFinish: String = "Calculating...",
        responderPhone: String = "09707643545",
        pathPoints: List<Map<String, Any>> = emptyList()
    ): Map<String, Any> {
        return buildActiveHikeMapRaw(
            userId = user.uid,
            displayName = user.displayName,
            photoUrl = user.photoUrl?.toString(),
            trailId = trailId,
            trailName = trailName,
            lat = lat,
            lon = lon,
            elevation = elevation,
            status = status,
            online = online,
            isOnline = isOnline,
            startTime = startTime,
            lastUpdate = lastUpdate,
            lastHeartbeat = lastHeartbeat,
            lastLocationUpdate = lastLocationUpdate,
            distanceCovered = distanceCovered,
            totalDistance = totalDistance,
            estimatedFinish = estimatedFinish,
            responderPhone = responderPhone,
            pathPoints = pathPoints
        )
    }

    fun buildActiveHikeMapRaw(
        userId: String,
        displayName: String?,
        photoUrl: String?,
        trailId: String?,
        trailName: String?,
        lat: Double,
        lon: Double,
        elevation: Int = 0,
        status: String = "ACTIVE",
        online: Boolean = true,
        isOnline: Boolean = true,
        startTime: Long = System.currentTimeMillis(),
        lastUpdate: Long = System.currentTimeMillis(),
        lastHeartbeat: Long = System.currentTimeMillis(),
        lastLocationUpdate: Long = System.currentTimeMillis(),
        distanceCovered: Int = 0,
        totalDistance: Int = 0,
        estimatedFinish: String = "Calculating...",
        responderPhone: String = "09707643545",
        pathPoints: List<Map<String, Any>> = emptyList()
    ): Map<String, Any> {
        val now = System.currentTimeMillis()
        val validLastUpdate = if (lastUpdate > 0) lastUpdate else now
        val validLastHeartbeat = if (lastHeartbeat > 0) lastHeartbeat else now
        val validLastLocationUpdate = if (lastLocationUpdate > 0) lastLocationUpdate else now

        val resolvedTrailName = if (!trailName.isNullOrBlank()) trailName else "Unknown Trail"
        val resolvedTrailId = trailId ?: ""
        val resolvedFullname = displayName?.takeIf { it.isNotBlank() } ?: "Active Hiker"
        val resolvedAvatar = photoUrl ?: ""

        return mapOf(
            "id" to userId,
            "userId" to userId,
            "uid" to userId,
            "fullname" to resolvedFullname,
            "trailName" to resolvedTrailName,
            "trailId" to resolvedTrailId,
            "lat" to lat,
            "lon" to lon,
            "elevation" to elevation,
            "status" to status,
            "online" to online,
            "isOnline" to isOnline,
            "startTime" to startTime,
            "lastUpdate" to validLastUpdate,
            "lastHeartbeat" to validLastHeartbeat,
            "lastLocationUpdate" to validLastLocationUpdate,
            "timestamp" to validLastUpdate,
            "distanceCovered" to distanceCovered,
            "totalDistance" to totalDistance,
            "estimatedFinish" to estimatedFinish,
            "profileImageUrl" to resolvedAvatar,
            "role" to "active_user",
            "responderPhone" to responderPhone,
            "path" to pathPoints
        )
    }
}
