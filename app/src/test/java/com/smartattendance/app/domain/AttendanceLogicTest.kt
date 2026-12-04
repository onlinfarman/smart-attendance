package com.smartattendance.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class AttendanceLogicTest {

    @Test
    fun `late when check-in is after shift start plus grace`() {
        assertTrue(isLate(checkInMinutes = 8 * 60 + 20, shiftStartMinutes = 8 * 60, graceMinutes = 15))
        assertFalse(isLate(checkInMinutes = 8 * 60 + 10, shiftStartMinutes = 8 * 60, graceMinutes = 15))
        assertFalse(isLate(checkInMinutes = 8 * 60 + 15, shiftStartMinutes = 8 * 60, graceMinutes = 15))
    }

    @Test
    fun `overtime is only time beyond shift end`() {
        assertEquals(35, otMinutes(checkOutMinutes = 14 * 60 + 35, shiftEndMinutes = 14 * 60))
        assertEquals(0, otMinutes(checkOutMinutes = 13 * 60 + 50, shiftEndMinutes = 14 * 60))
    }

    @Test
    fun `overtime pay rounds to whole rupees`() {
        assertEquals(250, otPayRs(otMinutes = 30, ratePerHour = 500))
        assertEquals(750, otPayRs(otMinutes = 90, ratePerHour = 500))
    }

    @Test
    fun `roster marks weekly off day`() {
        val shift = com.smartattendance.app.data.Shift(
            id = "s1", name = "Morning", startMinutes = 480, endMinutes = 840
        )
        val roster = generateRoster(
            LocalDate.of(2026, 12, 4), 7, shift, DayOfWeek.SUNDAY
        )
        assertEquals(7, roster.size)
        val sunday = roster.first { it.date == "2026-12-06" }
        assertTrue(sunday.isOff)
        val friday = roster.first { it.date == "2026-12-04" }
        assertFalse(friday.isOff)
        assertEquals("Morning", friday.shiftName)
    }

    @Test
    fun `geofence blocks far punches and allows near ones`() {
        // Office at (34.0, 71.5); ~50 m away is inside a 150 m fence.
        assertTrue(insideGeofence(34.0004, 71.5, 34.0, 71.5, 150))
        // ~2 km away is outside.
        assertFalse(insideGeofence(34.018, 71.5, 34.0, 71.5, 150))
        // No office configured yet: never block.
        assertTrue(insideGeofence(34.018, 71.5, null, null, 150))
    }

    @Test
    fun `distance is sane`() {
        // ~111 m per 0.001 degrees of latitude.
        val d = distanceMetres(34.0, 71.5, 34.001, 71.5)
        assertTrue(d in 100.0..125.0)
    }
}
