package com.example.sabaygala.algorithms

import android.util.Log
import com.google.android.gms.maps.model.LatLng
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream
import java.util.Locale

data class GpxPoint(
    val latLng: LatLng,
    val elevation: Double,
    val name: String? = null,
    val isCheckpoint: Boolean = false
)

object GpxParser {

    private fun getAttribute(parser: XmlPullParser, name: String): String? {
        for (i in 0 until parser.attributeCount) {
            val attrName = parser.getAttributeName(i)
            if (attrName.equals(name, ignoreCase = true) || attrName.endsWith(":$name", ignoreCase = true)) {
                return parser.getAttributeValue(i)
            }
        }
        return null
    }

    fun parse(inputStream: InputStream): List<GpxPoint> {
        val points = mutableListOf<GpxPoint>()
        try {
            val factory = XmlPullParserFactory.newInstance().apply {
                isNamespaceAware = false
            }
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
                        currentTag = parser.name?.lowercase(Locale.getDefault())
                        when (currentTag) {
                            "trkpt", "rtept", "wpt" -> {
                                val latVal = getAttribute(parser, "lat")?.toDoubleOrNull() ?: 0.0
                                val lonVal = getAttribute(parser, "lon")?.toDoubleOrNull() ?: 0.0
                                
                                // Accept valid Bataan / regional coordinates (13.5N-15.5N, 119.5E-121.5E)
                                if (latVal in 13.5..15.5 && lonVal in 119.5..121.5) {
                                    lat = latVal
                                    lon = lonVal
                                } else {
                                    if (latVal != 0.0) Log.w("GpxParser", "Point out of bounds: $latVal, $lonVal")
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
                        val tagName = parser.name?.lowercase(Locale.getDefault())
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
        Log.d("GpxParser", "Parsed total points: ${points.size}")
        return points
    }
}
