package com.smartattendance.app.domain

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Haversine distance in metres between two GPS points. */
fun distanceMetres(
    lat1: Double,
    lng1: Double,
    lat2: Double,
    lng2: Double
): Double {
    val earthRadius = 6_371_000.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLng = Math.toRadians(lng2 - lng1)
    val a = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
        sin(dLng / 2) * sin(dLng / 2)
    val c = 2 * atan2(sqrt(a), sqrt(1 - a))
    return earthRadius * c
}

/** True when the punch location is inside the office geofence. */
fun insideGeofence(
    punchLat: Double,
    punchLng: Double,
    officeLat: Double?,
    officeLng: Double?,
    radiusM: Int
): Boolean {
    // No office set yet (admin has not configured it): do not block punches.
    if (officeLat == null || officeLng == null) return true
    return distanceMetres(punchLat, punchLng, officeLat, officeLng) <= radiusM
}

/** Human distance, e.g. "120 m" or "1.2 km". */
fun formatDistance(metres: Double): String =
    if (metres < 1000) "${metres.toInt()} m" else "%.1f km".format(metres / 1000)
