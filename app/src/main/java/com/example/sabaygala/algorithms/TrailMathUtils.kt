package com.example.sabaygala.algorithms

import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.SphericalUtil
import kotlin.math.abs

object TrailMathUtils {

    /**
     * Douglas-Peucker Algorithm for path smoothing.
     * Reduces the number of points in a curve while preserving its shape.
     */
    fun simplifyPath(points: List<LatLng>, toleranceMeters: Double): List<LatLng> {
        if (points.size <= 2) return points

        var maxDistance = 0.0
        var index = 0
        val lastIndex = points.size - 1

        for (i in 1 until lastIndex) {
            val distance = calculatePerpendicularDistance(points[i], points[0], points[lastIndex])
            if (distance > maxDistance) {
                maxDistance = distance
                index = i
            }
        }

        return if (maxDistance > toleranceMeters) {
            val res1 = simplifyPath(points.subList(0, index + 1), toleranceMeters)
            val res2 = simplifyPath(points.subList(index, points.size), toleranceMeters)
            res1.subList(0, res1.size - 1) + res2
        } else {
            listOf(points[0], points[lastIndex])
        }
    }

    private fun calculatePerpendicularDistance(p: LatLng, start: LatLng, end: LatLng): Double {
        return getCrossTrackDistance(p, start, end)
    }
    
    /**
     * Proper Cross-Track Distance calculation for precision.
     */
    fun getCrossTrackDistance(p: LatLng, start: LatLng, end: LatLng): Double {
        val d13 = SphericalUtil.computeDistanceBetween(start, p)
        val brng13 = Math.toRadians(SphericalUtil.computeHeading(start, p))
        val brng12 = Math.toRadians(SphericalUtil.computeHeading(start, end))
        return abs(Math.asin(Math.sin(d13 / 6371000.0) * Math.sin(brng13 - brng12)) * 6371000.0)
    }

    /**
     * Filters out points that are too close together (GPS noise).
     */
    fun filterPointsByDistance(points: List<LatLng>, minDistanceMeters: Double): List<LatLng> {
        if (points.isEmpty()) return emptyList()
        val result = mutableListOf(points[0])
        for (i in 1 until points.size) {
            val dist = SphericalUtil.computeDistanceBetween(result.last(), points[i])
            if (dist >= minDistanceMeters) {
                result.add(points[i])
            }
        }
        return result
    }

    /**
     * Detects sharp turns (> 30 degrees) between three consecutive points.
     */
    fun isSharpTurn(p1: LatLng, p2: LatLng, p3: LatLng, thresholdDegrees: Double = 30.0): Boolean {
        val heading1 = SphericalUtil.computeHeading(p1, p2)
        val heading2 = SphericalUtil.computeHeading(p2, p3)
        var diff = abs(heading1 - heading2)
        if (diff > 180) diff = 360 - diff
        return diff > thresholdDegrees
    }

    /**
     * Calculates cumulative elevation gain and loss.
     */
    fun calculateElevationDelta(altitudes: List<Double>): Pair<Int, Int> {
        var gain = 0.0
        var loss = 0.0
        for (i in 1 until altitudes.size) {
            val diff = altitudes[i] - altitudes[i - 1]
            if (diff > 0) gain += diff else loss += abs(diff)
        }
        return Pair(gain.toInt(), loss.toInt())
    }
}
