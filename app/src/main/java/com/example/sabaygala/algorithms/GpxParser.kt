package com.example.sabaygala.algorithms

import android.util.Log
import com.google.android.gms.maps.model.LatLng
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream

data class GpxPoint(
    val latLng: LatLng,
    val elevation: Double,
    val name: String? = null,
    val isCheckpoint: Boolean = false
)

object GpxParser {

    fun parse(inputStream: InputStream): List<GpxPoint> {
        val points = mutableListOf<GpxPoint>()
        try {
            val factory = XmlPullParserFactory.newInstance()
            val parser = factory.newPullParser()
            parser.setInput(inputStream, null)

            var eventType = parser.eventType
            var lat: Double? = null
            var lon: Double? = null
            var ele: Double? = null
            var name: String? = null
            var currentTag: String? = null

            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        currentTag = parser.name
                        when (currentTag) {
                            "trkpt", "rtept", "wpt" -> {
                                val latVal = parser.getAttributeValue(null, "lat")?.toDoubleOrNull() ?: 0.0
                                val lonVal = parser.getAttributeValue(null, "lon")?.toDoubleOrNull() ?: 0.0
                                
                                // REQUIREMENT: Coordinate Validation
                                // Only accept valid Bataan coordinates (roughly 14.2N-14.9N, 120.2E-120.7E)
                                // Tightened range to prevent "out of nowhere" lines into the ocean.
                                if (latVal in 14.2..14.9 && lonVal in 120.2..120.7) {
                                    lat = latVal
                                    lon = lonVal
                                } else {
                                    // Log outliers to help debugging
                                    if (latVal != 0.0) Log.w("GpxParser", "Point out of Bataan bounds: $latVal, $lonVal")
                                }
                            }
                        }
                    }
                    XmlPullParser.TEXT -> {
                        val text = parser.text?.trim()
                        if (!text.isNullOrEmpty()) {
                            when (currentTag) {
                                "ele" -> ele = text.toDoubleOrNull()
                                "name" -> name = text
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val tagName = parser.name
                        if (tagName == "trkpt" || tagName == "rtept" || tagName == "wpt") {
                            if (lat != null && lon != null) {
                                points.add(GpxPoint(
                                    LatLng(lat, lon), 
                                    ele ?: 0.0,
                                    name,
                                    isCheckpoint = (tagName == "wpt")
                                ))
                            }
                            lat = null
                            lon = null
                            ele = null
                            name = null
                        }
                        currentTag = null
                    }
                }
                eventType = parser.next()
            }
        } catch (e: Exception) {
            Log.e("GpxParser", "Error parsing GPX file", e)
        }
        return points
    }
}
