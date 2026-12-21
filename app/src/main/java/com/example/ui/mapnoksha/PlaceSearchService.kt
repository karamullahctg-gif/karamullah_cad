package com.example.ui.mapnoksha

import org.osmdroid.util.GeoPoint

data class SearchLocationResult(
    val point: GeoPoint,
    val displayName: String,
    val recommendedZoom: Double,
)

/**
 * 100% offline, unlimited coordinate parser — zero external requests, zero rate limits, zero cost.
 * Supports:
 * - Standard decimal degrees: "22.3569, 91.7832" or "22.3569 91.7832"
 * - Bengali digits: "২২.৩৫৬৯, ৯১.৭৮৩২"
 * - Google Maps URLs containing "@lat,lng", "q=lat,lng", "query=lat,lng", or "ll=lat,lng"
 */
object PlaceSearchService {

    private fun bengaliDigitsToAscii(raw: String): String {
        val out = StringBuilder(raw.length)
        for (ch in raw) {
            out.append(
                when (ch) {
                    '০' -> '0'
                    '১' -> '1'
                    '২' -> '2'
                    '৩' -> '3'
                    '৪' -> '4'
                    '৫' -> '5'
                    '৬' -> '6'
                    '৭' -> '7'
                    '৮' -> '8'
                    '৯' -> '9'
                    else -> ch
                }
            )
        }
        return out.toString()
    }

    private val DIRECT_COORD_REGEX =
        Regex("""^\s*(-?\d+(?:\.\d+)?)\s*[,;\s]\s*(-?\d+(?:\.\d+)?)\s*$""")

    private val MAPS_URL_PATTERNS = listOf(
        Regex("""@(-?\d+(?:\.\d+)?),(-?\d+(?:\.\d+)?)"""),
        Regex("""[?&](?:q|query|ll)=(-?\d+(?:\.\d+)?)(?:%2C|,|\s)+(-?\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE),
        Regex("""!3d(-?\d+(?:\.\d+)?)!4d(-?\d+(?:\.\d+)?)"""),
    )

    private fun validLatLng(latStr: String, lngStr: String): GeoPoint? {
        val lat = latStr.toDoubleOrNull() ?: return null
        val lng = lngStr.toDoubleOrNull() ?: return null
        if (lat !in -85.0..85.0 || lng !in -180.0..180.0) return null
        return GeoPoint(lat, lng)
    }

    fun tryParseCoordinates(rawQuery: String): GeoPoint? {
        val ascii = bengaliDigitsToAscii(rawQuery.trim())
        if (ascii.isEmpty()) return null

        DIRECT_COORD_REGEX.matchEntire(ascii)?.let { m ->
            validLatLng(m.groupValues[1], m.groupValues[2])?.let { return it }
        }

        for (pattern in MAPS_URL_PATTERNS) {
            pattern.find(ascii)?.let { m ->
                validLatLng(m.groupValues[1], m.groupValues[2])?.let { return it }
            }
        }
        return null
    }

    fun resolveOffline(rawQuery: String): SearchLocationResult? {
        val pt = tryParseCoordinates(rawQuery) ?: return null
        return SearchLocationResult(
            point = pt,
            displayName = "${"%.5f".format(pt.latitude)}, ${"%.5f".format(pt.longitude)}",
            recommendedZoom = 17.8,
        )
    }
}
