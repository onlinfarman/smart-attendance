package com.smartattendance.app.domain

import com.smartattendance.app.data.DayReport
import com.smartattendance.app.data.LeaveRequest
import com.smartattendance.app.data.MonthlySummary
import com.smartattendance.app.data.Punch
import com.smartattendance.app.data.PunchType
import com.smartattendance.app.data.RequestStatus
import com.smartattendance.app.data.RosterDay
import com.smartattendance.app.data.Shift
import com.smartattendance.app.data.VisitRequest
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.max

/** Minutes from midnight for a [LocalTime]. */
fun minutesOfDay(time: LocalTime): Int = time.hour * 60 + time.minute

/** True when a check-in is late (after shift start + grace minutes). */
fun isLate(checkInMinutes: Int, shiftStartMinutes: Int, graceMinutes: Int): Boolean =
    checkInMinutes > shiftStartMinutes + graceMinutes

/** Overtime minutes: time worked beyond the shift end. Never negative. */
fun otMinutes(checkOutMinutes: Int, shiftEndMinutes: Int): Int =
    max(0, checkOutMinutes - shiftEndMinutes)

/** Overtime pay in PKR, rounded to whole rupees. */
fun otPayRs(otMinutes: Int, ratePerHour: Int): Int =
    ((otMinutes / 60.0) * ratePerHour).toInt()

/** Build a dated roster for [days] days starting at [start] for one shift.
 *  The weekly off day is marked off (no shift). */
fun generateRoster(
    start: LocalDate,
    days: Int,
    shift: Shift,
    weeklyOffDay: DayOfWeek
): List<RosterDay> {
    val out = ArrayList<RosterDay>(days)
    var date = start
    repeat(days) {
        val off = date.dayOfWeek == weeklyOffDay
        out += RosterDay(
            date = date.toString(),
            shiftId = if (off) "" else shift.id,
            shiftName = if (off) "" else shift.name,
            isOff = off
        )
        date = date.plusDays(1)
    }
    return out
}

/** Build the per-day report for one employee for one month. */
fun buildMonthReport(
    year: Int,
    month: Int,
    shift: Shift?,
    roster: List<RosterDay>,
    punches: List<Punch>,
    leaves: List<LeaveRequest>,
    visits: List<VisitRequest>,
    weeklyOffDay: DayOfWeek,
    graceMinutes: Int
): List<DayReport> {
    val first = LocalDate.of(year, month, 1)
    val daysInMonth = first.lengthOfMonth()
    val punchesByDate = punches.groupBy { it.date }
    val rosterByDate = roster.associateBy { it.date }
    val leaveByDate = HashMap<String, String>()
    leaves.filter { it.status == RequestStatus.APPROVED }.forEach { leave ->
        var d = LocalDate.parse(leave.fromDate)
        val end = LocalDate.parse(leave.toDate)
        while (!d.isAfter(end)) {
            leaveByDate[d.toString()] = leave.type
            d = d.plusDays(1)
        }
    }
    val onDutyDates = visits
        .filter { it.status == RequestStatus.APPROVED }
        .map { it.date }.toSet()

    val out = ArrayList<DayReport>(daysInMonth)
    var date = first
    val today = LocalDate.now()
    repeat(daysInMonth) {
        val key = date.toString()
        val rosterDay = rosterByDate[key]
        val isOff = rosterDay?.isOff ?: (date.dayOfWeek == weeklyOffDay)
        val dayPunches = punchesByDate[key].orEmpty()
        val inPunch = dayPunches.firstOrNull { it.type == PunchType.IN }
        val outPunch = dayPunches.firstOrNull { it.type == PunchType.OUT }
        val inMinutes = inPunch?.let { minutesOfDay(it.timestampMs.toLocalTime()) }
        val outMinutes = outPunch?.let { minutesOfDay(it.timestampMs.toLocalTime()) }
        val worked = if (inMinutes != null && outMinutes != null) {
            max(0, outMinutes - inMinutes)
        } else 0
        val ot = if (shift != null && outMinutes != null) otMinutes(outMinutes, shift.endMinutes) else 0
        val late = shift != null && inMinutes != null &&
            isLate(inMinutes, shift.startMinutes, graceMinutes)
        out += DayReport(
            date = key,
            isOff = isOff,
            checkInMs = inPunch?.timestampMs,
            checkOutMs = outPunch?.timestampMs,
            workedMinutes = worked,
            otMinutes = ot,
            isLate = late,
            leaveType = leaveByDate[key],
            onDuty = key in onDutyDates
        )
        date = date.plusDays(1)
    }
    // Days after today are not "absent" yet — the summary counts only up to today.
    return out.filter { LocalDate.parse(it.date) <= today || it.checkInMs != null }
}

/** Monthly summary from the per-day report. */
fun summarizeMonth(days: List<DayReport>, otRatePerHour: Int): MonthlySummary {
    var present = 0
    var absent = 0
    var leaves = 0
    var onDuty = 0
    var late = 0
    var ot = 0
    var worked = 0
    days.forEach { d ->
        when {
            d.isOff -> Unit // weekly off: neither present nor absent
            d.leaveType != null -> leaves++
            d.onDuty -> onDuty++
            d.checkInMs != null -> {
                present++
                if (d.isLate) late++
                ot += d.otMinutes
                worked += d.workedMinutes
            }
            else -> absent++
        }
    }
    return MonthlySummary(
        present = present,
        absent = absent,
        leaves = leaves,
        onDuty = onDuty,
        late = late,
        otMinutes = ot,
        otPayRs = otPayRs(ot, otRatePerHour),
        workedMinutes = worked
    )
}

/** Epoch millis -> LocalTime in the device timezone. */
fun Long.toLocalTime(): LocalTime =
    java.time.Instant.ofEpochMilli(this)
        .atZone(java.time.ZoneId.systemDefault())
        .toLocalTime()
