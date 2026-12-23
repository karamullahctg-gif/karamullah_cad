package com.example.ui.mapnoksha

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.osmdroid.util.GeoPoint
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.abs

data class SearchLocationResult(
    val point: GeoPoint,
    val title: String,
    val subtitle: String = "",
    val displayName: String = if (subtitle.isBlank()) title else "$title, $subtitle",
    val recommendedZoom: Double = 15.5,
    val sourceLabelBn: String = "ফ্রি ম্যাপ",
)

/**
 * 100% FREE, zero-billing, zero-API-key location search service.
 * NEVER uses Google Places API, Google Geocoding REST API, or MAPS_API_KEY.
 *
 * Supports:
 * 1. Offline decimal coordinates ("22.3569, 91.7832", Bengali digits "২২.৩৫৬৯, ৯১.৭৮৩২")
 * 2. Offline DMS coordinates (e.g. 22°21'24.8"N 91°47'00.0"E)
 * 3. Embedded coordinates pasted inside longer text ("লোকেশন: 22.3569, 91.7832 দেখো")
 * 4. Full & short Google Maps URLs (resolves maps.app.goo.gl / goo.gl/maps redirects locally)
 * 5. Free place-name search via OpenStreetMap Nominatim (with BD priority) + Android built-in Geocoder
 */
object PlaceSearchService {

    private val DIRECT_COORD_REGEX =
        Regex("""^\s*(-?\d+(?:\.\d+)?)\s*[,;\s]\s*(-?\d+(?:\.\d+)?)\s*$""")

    private val EMBEDDED_COORD_REGEX =
        Regex("""(-?\d{1,2}\.\d{3,})\s*[,;\s]+\s*(-?\d{1,3}\.\d{3,})""")

    private val DMS_REGEX =
        Regex(
            """(\d{1,3})\s*[°d]\s*(\d{1,2})\s*['’′m]\s*(\d{1,2}(?:\.\d+)?)\s*["”″s]?\s*([NnSs])[\s,;]+(\d{1,3})\s*[°d]\s*(\d{1,2})\s*['’′m]\s*(\d{1,2}(?:\.\d+)?)\s*["”″s]?\s*([EeWw])""",
        )

    private val MAPS_URL_PATTERNS = listOf(
        Regex("""@(-?\d+(?:\.\d+)?),(-?\d+(?:\.\d+)?)"""),
        Regex("""[?&](?:q|query|ll|center)=(-?\d+(?:\.\d+)?)(?:%2C|,|\s)+(-?\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE),
        Regex("""!3d(-?\d+(?:\.\d+)?)!4d(-?\d+(?:\.\d+)?)"""),
        Regex("""/search/(-?\d+(?:\.\d+)?)(?:%2C|,|\s)+(-?\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE),
        Regex("""/place/(-?\d+(?:\.\d+)?)(?:%2C|,|\s)+(-?\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE),
    )

    private val SHORT_MAPS_URL_REGEX =
        Regex("""https?://(?:maps\.app\.goo\.gl|goo\.gl/maps|g\.co/maps)/[^\s"'<>]+""", RegexOption.IGNORE_CASE)

    private val placeCacheLock = Any()
    private val placeCache = object : LinkedHashMap<String, List<SearchLocationResult>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<SearchLocationResult>>?): Boolean =
            size > 30
    }

    @Volatile
    private var lastNominatimRequestMs: Long = 0L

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

    private fun validLatLng(latStr: String, lngStr: String): GeoPoint? {
        val lat = latStr.toDoubleOrNull() ?: return null
        val lng = lngStr.toDoubleOrNull() ?: return null
        if (!lat.isFinite() || !lng.isFinite()) return null
        if (lat !in -85.0..85.0 || lng !in -180.0..180.0) return null
        return GeoPoint(lat, lng)
    }

    fun tryParseCoordinates(rawQuery: String): GeoPoint? {
        val ascii = bengaliDigitsToAscii(rawQuery.trim())
        if (ascii.isEmpty()) return null

        // 1. Exact decimal pair: "22.3569, 91.7832"
        DIRECT_COORD_REGEX.matchEntire(ascii)?.let { m ->
            validLatLng(m.groupValues[1], m.groupValues[2])?.let { return it }
        }

        // 2. Full Google Maps URL patterns
        for (pattern in MAPS_URL_PATTERNS) {
            pattern.find(ascii)?.let { m ->
                validLatLng(m.groupValues[1], m.groupValues[2])?.let { return it }
            }
        }

        // 3. DMS format: 22°21'24.8"N 91°47'00.0"E
        DMS_REGEX.find(ascii)?.let { m ->
            val latDeg = m.groupValues[1].toDoubleOrNull() ?: return@let
            val latMin = m.groupValues[2].toDoubleOrNull() ?: return@let
            val latSec = m.groupValues[3].toDoubleOrNull() ?: return@let
            val latHem = m.groupValues[4].uppercase(Locale.US)
            val lngDeg = m.groupValues[5].toDoubleOrNull() ?: return@let
            val lngMin = m.groupValues[6].toDoubleOrNull() ?: return@let
            val lngSec = m.groupValues[7].toDoubleOrNull() ?: return@let
            val lngHem = m.groupValues[8].uppercase(Locale.US)
            if (latMin < 60 && latSec < 60 && lngMin < 60 && lngSec < 60) {
                var lat = latDeg + latMin / 60.0 + latSec / 3600.0
                var lng = lngDeg + lngMin / 60.0 + lngSec / 3600.0
                if (latHem == "S") lat = -lat
                if (lngHem == "W") lng = -lng
                if (lat in -85.0..85.0 && lng in -180.0..180.0) {
                    return GeoPoint(lat, lng)
                }
            }
        }

        // 4. Embedded decimal coordinates inside copied WhatsApp/SMS text
        EMBEDDED_COORD_REGEX.find(ascii)?.let { m ->
            validLatLng(m.groupValues[1], m.groupValues[2])?.let { return it }
        }

        return null
    }

    fun extractShortMapsUrl(rawQuery: String): String? =
        SHORT_MAPS_URL_REGEX.find(rawQuery.trim())?.value

    fun resolveOffline(rawQuery: String): SearchLocationResult? {
        val pt = tryParseCoordinates(rawQuery) ?: return null
        val coordText = "${"%.5f".format(Locale.US, pt.latitude)}, ${"%.5f".format(Locale.US, pt.longitude)}"
        return SearchLocationResult(
            point = pt,
            title = coordText,
            subtitle = "অফলাইন স্থানাঙ্ক",
            displayName = coordText,
            recommendedZoom = 17.8,
            sourceLabelBn = "স্থানাঙ্ক",
        )
    }

    /**
     * Resolves shortened Google Maps share links (e.g. https://maps.app.goo.gl/...) by following
     * HTTP redirects directly without any API key or billing.
     */
    suspend fun resolveShortMapsUrl(shortUrl: String): SearchLocationResult? = withContext(Dispatchers.IO) {
        runCatching {
            var currentUrl = shortUrl
            repeat(6) {
                tryParseCoordinates(currentUrl)?.let { pt ->
                    val coordText = "${"%.5f".format(Locale.US, pt.latitude)}, ${"%.5f".format(Locale.US, pt.longitude)}"
                    return@withContext SearchLocationResult(
                        point = pt,
                        title = coordText,
                        subtitle = "Google Maps লিংক",
                        displayName = coordText,
                        recommendedZoom = 17.8,
                        sourceLabelBn = "লিংক",
                    )
                }
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 6000
                    readTimeout = 6000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Android; LandSurveyApp)")
                }
                try {
                    val code = conn.responseCode
                    if (code in 300..399) {
                        val loc = conn.getHeaderField("Location") ?: return@withContext null
                        currentUrl = URL(URL(currentUrl), loc).toString()
                    } else if (code in 200..299) {
                        val snippet = conn.inputStream.use { stream ->
                            val buf = ByteArray(64 * 1024)
                            var total = 0
                            while (total < buf.size) {
                                val read = stream.read(buf, total, buf.size - total)
                                if (read <= 0) break
                                total += read
                            }
                            String(buf, 0, total, Charsets.UTF_8)
                        }
                        tryParseCoordinates(snippet)?.let { pt ->
                            val coordText = "${"%.5f".format(Locale.US, pt.latitude)}, ${"%.5f".format(Locale.US, pt.longitude)}"
                            return@withContext SearchLocationResult(
                                point = pt,
                                title = coordText,
                                subtitle = "Google Maps লিংক",
                                displayName = coordText,
                                recommendedZoom = 17.8,
                                sourceLabelBn = "লিংক",
                            )
                        }
                        return@withContext null
                    } else {
                        return@withContext null
                    }
                } finally {
                    conn.disconnect()
                }
            }
            null
        }.getOrNull()
    }

    /**
     * Searches place names for FREE (zero API key, zero paid Google APIs):
     * - First tries OpenStreetMap Nominatim (prioritizing Bangladesh, falling back globally).
     * - Supplements/falls back to Android's built-in free Geocoder service.
     */
    suspend fun searchPlacesFree(context: Context, rawQuery: String): List<SearchLocationResult> {
        val query = rawQuery.trim()
        if (query.length < 2) return emptyList()
        val cacheKey = query.lowercase(Locale.ROOT)
        synchronized(placeCacheLock) {
            placeCache[cacheKey]?.let { return it }
        }

        val appContext = context.applicationContext
        val userAgent = "${appContext.packageName}/1.0 (FreeLandSurveySearch)"

        val results = withContext(Dispatchers.IO) {
            val nominatimBd = queryNominatim(query, countryFilter = "bd", userAgent = userAgent)
            if (nominatimBd.isNotEmpty()) return@withContext nominatimBd

            val geocoderResults = queryAndroidGeocoder(appContext, query)
            if (geocoderResults.isNotEmpty()) return@withContext geocoderResults

            queryNominatim(query, countryFilter = null, userAgent = userAgent)
        }

        val deduped = deduplicateResults(results)
        if (deduped.isNotEmpty()) {
            synchronized(placeCacheLock) { placeCache[cacheKey] = deduped }
        }
        return deduped
    }

    private fun queryNominatim(
        query: String,
        countryFilter: String?,
        userAgent: String,
    ): List<SearchLocationResult> = runCatching {
        // Respect OSM Nominatim fair-use rate limit (~1 request/sec)
        val now = System.currentTimeMillis()
        val waitMs = 1050L - (now - lastNominatimRequestMs)
        if (waitMs in 1..1050L) {
            Thread.sleep(waitMs)
        }
        lastNominatimRequestMs = System.currentTimeMillis()

        val encoded = URLEncoder.encode(query, "UTF-8")
        val countryParam = if (!countryFilter.isNullOrBlank()) "&countrycodes=$countryFilter" else ""
        val urlStr = "https://nominatim.openstreetmap.org/search?format=jsonv2&limit=6&accept-language=bn,en$countryParam&q=$encoded"
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000
            readTimeout = 6000
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Accept", "application/json")
        }
        try {
            if (conn.responseCode !in 200..299) return@runCatching emptyList()
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val arr = JSONArray(body)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val lat = obj.optString("lat").toDoubleOrNull() ?: continue
                    val lon = obj.optString("lon").toDoubleOrNull() ?: continue
                    if (lat !in -85.0..85.0 || lon !in -180.0..180.0) continue
                    val display = obj.optString("display_name").trim()
                    val name = obj.optString("name").trim()
                        .ifBlank { display.substringBefore(',').trim() }
                        .ifBlank { query }
                    val subtitle = display
                        .removePrefix(name)
                        .trimStart(',', ' ')
                        .take(90)
                    val type = obj.optString("type").lowercase(Locale.US)
                    val zoom = pickZoomForType(type)
                    add(
                        SearchLocationResult(
                            point = GeoPoint(lat, lon),
                            title = name,
                            subtitle = subtitle,
                            displayName = if (subtitle.isBlank()) name else "$name, $subtitle",
                            recommendedZoom = zoom,
                            sourceLabelBn = "OSM ফ্রি",
                        )
                    )
                }
            }
        } finally {
            conn.disconnect()
        }
    }.getOrDefault(emptyList())

    private suspend fun queryAndroidGeocoder(context: Context, query: String): List<SearchLocationResult> {
        if (!Geocoder.isPresent()) return emptyList()
        val geocoder = Geocoder(context, Locale("bn", "BD"))
        val addresses: List<Address> = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocationName(query, 6) { list ->
                        if (cont.isActive) cont.resume(list)
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                geocoder.getFromLocationName(query, 6).orEmpty()
            }
        }.getOrDefault(emptyList())

        return addresses.mapNotNull { addr ->
            if (!addr.hasLatitude() || !addr.hasLongitude()) return@mapNotNull null
            val lat = addr.latitude
            val lon = addr.longitude
            if (lat !in -85.0..85.0 || lon !in -180.0..180.0) return@mapNotNull null
            val line = (0..addr.maxAddressLineIndex)
                .mapNotNull { addr.getAddressLine(it)?.takeIf { s -> s.isNotBlank() } }
                .joinToString(", ")
            val title = listOfNotNull(addr.featureName, addr.subLocality, addr.locality)
                .firstOrNull { !it.isNullOrBlank() }
                ?: line.substringBefore(',').trim().ifBlank { query }
            val subtitle = listOfNotNull(addr.subAdminArea, addr.adminArea, addr.countryName)
                .filter { it.isNotBlank() && it != title }
                .distinct()
                .joinToString(", ")
                .ifBlank { line.removePrefix(title).trimStart(',', ' ') }
            SearchLocationResult(
                point = GeoPoint(lat, lon),
                title = title,
                subtitle = subtitle.take(90),
                displayName = if (subtitle.isBlank()) title else "$title, $subtitle",
                recommendedZoom = if (!addr.subLocality.isNullOrBlank() || !addr.featureName.isNullOrBlank()) 15.5 else 13.5,
                sourceLabelBn = "ফ্রি ম্যাপ",
            )
        }
    }

    private fun pickZoomForType(osmType: String): Double = when (osmType) {
        "house", "building", "plot", "parcel", "farm" -> 17.5
        "hamlet", "neighbourhood", "quarter", "suburb", "village" -> 15.8
        "town", "city_district", "municipality" -> 14.2
        "city", "county", "district", "administrative" -> 12.6
        "state", "division", "region" -> 10.5
        "country" -> 7.2
        else -> 15.0
    }

    private fun deduplicateResults(list: List<SearchLocationResult>): List<SearchLocationResult> {
        val out = mutableListOf<SearchLocationResult>()
        for (item in list) {
            val isDup = out.any {
                abs(it.point.latitude - item.point.latitude) < 0.0008 &&
                    abs(it.point.longitude - item.point.longitude) < 0.0008
            }
            if (!isDup) out.add(item)
        }
        return out.take(6)
    }
}
