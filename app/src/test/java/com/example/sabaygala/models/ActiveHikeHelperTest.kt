package com.example.sabaygala.models

import org.junit.Assert.*
import org.junit.Test

class ActiveHikeHelperTest {

    @Test
    fun `buildActiveHikeMapRaw creates map with all required fields for admin live monitor`() {
        val startTime = 1760000000000L
        val lastUpdate = 1760000030000L

        val map = ActiveHikeHelper.buildActiveHikeMapRaw(
            userId = "test_uid_123",
            displayName = "Juan Dela Cruz",
            photoUrl = "https://example.com/avatar.jpg",
            trailId = "trail_tarak_001",
            trailName = "Tarak Ridge",
            lat = 14.6800,
            lon = 120.4500,
            elevation = 350,
            status = "ACTIVE",
            online = true,
            isOnline = true,
            startTime = startTime,
            lastUpdate = lastUpdate,
            lastHeartbeat = lastUpdate,
            lastLocationUpdate = lastUpdate,
            distanceCovered = 1200,
            totalDistance = 5000,
            estimatedFinish = "04:30 PM",
            responderPhone = "09707643545",
            pathPoints = listOf(mapOf("lat" to 14.6800, "lon" to 120.4500))
        )

        // Verify key requirements
        assertEquals("test_uid_123", map["id"])
        assertEquals("test_uid_123", map["userId"])
        assertEquals("test_uid_123", map["uid"])
        assertEquals("Juan Dela Cruz", map["fullname"])
        assertEquals("Tarak Ridge", map["trailName"])
        assertEquals("trail_tarak_001", map["trailId"])
        assertEquals(14.6800, map["lat"])
        assertEquals(120.4500, map["lon"])
        assertEquals("ACTIVE", map["status"])
        assertEquals(true, map["online"])
        assertEquals(true, map["isOnline"])
        assertEquals(startTime, map["startTime"])
        assertEquals(lastUpdate, map["lastUpdate"])
        assertEquals(lastUpdate, map["lastHeartbeat"])
        assertEquals(lastUpdate, map["lastLocationUpdate"])
        assertEquals(lastUpdate, map["timestamp"])
        assertNotNull(map["path"])
    }

    @Test
    fun `buildActiveHikeMapRaw supports paused and completed statuses with offline flags`() {
        val pausedMap = ActiveHikeHelper.buildActiveHikeMapRaw(
            userId = "test_uid_456",
            displayName = "Maria Clara",
            photoUrl = null,
            trailId = "trail_natib_002",
            trailName = "Mount Natib",
            lat = 14.7000,
            lon = 120.4000,
            status = "PAUSED",
            online = false,
            isOnline = false
        )

        assertEquals("PAUSED", pausedMap["status"])
        assertEquals(false, pausedMap["online"])
        assertEquals(false, pausedMap["isOnline"])

        val completedMap = ActiveHikeHelper.buildActiveHikeMapRaw(
            userId = "test_uid_456",
            displayName = "Maria Clara",
            photoUrl = null,
            trailId = "trail_natib_002",
            trailName = "Mount Natib",
            lat = 14.7000,
            lon = 120.4000,
            status = "COMPLETED",
            online = false,
            isOnline = false
        )

        assertEquals("COMPLETED", completedMap["status"])
        assertEquals(false, completedMap["online"])
        assertEquals(false, completedMap["isOnline"])
    }

    @Test
    fun `buildActiveHikeMapRaw falls back safely when user display name or trail name is null`() {
        val fallbackMap = ActiveHikeHelper.buildActiveHikeMapRaw(
            userId = "anon_uid_789",
            displayName = null,
            photoUrl = null,
            trailId = null,
            trailName = null,
            lat = 0.0,
            lon = 0.0
        )

        assertEquals("Active Hiker", fallbackMap["fullname"])
        assertEquals("Unknown Trail", fallbackMap["trailName"])
        assertEquals("", fallbackMap["trailId"])
    }
}
