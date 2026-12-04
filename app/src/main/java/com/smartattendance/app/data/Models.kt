package com.smartattendance.app.data

import java.time.DayOfWeek

/** User roles. */
enum class Role { ADMIN, EMPLOYEE }

/** Request status shared by leave + visit requests. */
enum class RequestStatus { PENDING, APPROVED, REJECTED }

/** Punch type. */
enum class PunchType { IN, OUT }

/** Minimal user -> organisation mapping (top-level `users` collection). */
data class UserProfile(
    val uid: String = "",
    val orgId: String = "",
    val employeeId: String = "",
    val role: Role = Role.EMPLOYEE
)

/** Organisation-wide settings, stored at organizations/{orgId}/settings/config. */
data class OrgSettings(
    val orgId: String = "",
    val name: String = "",
    val officeLat: Double? = null,
    val officeLng: Double? = null,
    /** Geofence radius in metres around the office. Default 150 m. */
    val geofenceRadiusM: Int = 150,
    /** Overtime pay per hour in PKR. */
    val otRatePerHour: Int = 500,
    /** Minutes after shift start before a check-in counts as late. */
    val lateGraceMinutes: Int = 15,
    /** Weekly off day (e.g. SUNDAY). */
    val weeklyOffDay: DayOfWeek = DayOfWeek.SUNDAY,
    val createdAtMs: Long = 0L
)

/** One employee. Stored at organizations/{orgId}/employees/{uid}. */
data class Employee(
    val uid: String = "",
    val orgId: String = "",
    val employeeId: String = "",
    val name: String = "",
    val email: String = "",
    val phone: String = "",
    val designation: String = "",
    val department: String = "",
    val shiftId: String = "",
    val role: Role = Role.EMPLOYEE,
    val active: Boolean = true,
    /** Clearly-marked demo staff (seed data for testing); admin can delete. */
    val isDemo: Boolean = false,
    val photoUrl: String = "",
    /** On-device face template (normalised landmark distances) for auto
     *  face-scan and the manual punch face check. Just numbers — stored in
     *  Firestore like any other field, no photo upload needed. Empty until
     *  the employee (or an admin) enrolls a face photo. */
    val faceVector: List<Float> = emptyList(),
    val annualLeaveBalance: Int = 14,
    val sickLeaveBalance: Int = 10,
    val casualLeaveBalance: Int = 10,
    val createdAtMs: Long = 0L
)

/** A shift, e.g. Morning 08:00–14:00. Times are minutes from midnight. */
data class Shift(
    val id: String = "",
    val orgId: String = "",
    val name: String = "",
    val startMinutes: Int = 8 * 60,
    val endMinutes: Int = 14 * 60,
    val active: Boolean = true
)

/** One day of the published roster. Doc id = date "yyyy-MM-dd". */
data class RosterDay(
    val date: String = "", // yyyy-MM-dd
    val shiftId: String = "",
    val shiftName: String = "",
    val isOff: Boolean = false
)

/** One check-in / check-out punch. */
data class Punch(
    val id: String = "",
    val orgId: String = "",
    val uid: String = "",
    val employeeId: String = "",
    val employeeName: String = "",
    val date: String = "", // yyyy-MM-dd
    val type: PunchType = PunchType.IN,
    val timestampMs: Long = 0L,
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val distanceFromOfficeM: Double = 0.0,
    val selfieUrl: String = "",
    /** ML Kit found a face in the selfie. */
    val faceDetected: Boolean = false,
    /** On-device similarity vs enrolled profile photo (0..1), -1 = not compared. */
    val faceMatchScore: Float = -1f,
    val synced: Boolean = true
)

/** Leave request. */
data class LeaveRequest(
    val id: String = "",
    val orgId: String = "",
    val uid: String = "",
    val employeeId: String = "",
    val employeeName: String = "",
    val type: String = "Annual", // Annual / Sick / Casual
    val fromDate: String = "",
    val toDate: String = "",
    val reason: String = "",
    val status: RequestStatus = RequestStatus.PENDING,
    val reviewedBy: String = "",
    val createdAtMs: Long = 0L
)

/** Visit / outdoor-duty request. Approved visit counts as "On Duty". */
data class VisitRequest(
    val id: String = "",
    val orgId: String = "",
    val uid: String = "",
    val employeeId: String = "",
    val employeeName: String = "",
    val purpose: String = "",
    val place: String = "",
    val date: String = "",
    val timeMinutes: Int = 9 * 60,
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val status: RequestStatus = RequestStatus.PENDING,
    val reviewedBy: String = "",
    val createdAtMs: Long = 0L
)

/** In-app notification. targetUid = employee uid, or "admin" for admin alerts. */
data class NotificationItem(
    val id: String = "",
    val orgId: String = "",
    val targetUid: String = "",
    val title: String = "",
    val body: String = "",
    val timestampMs: Long = 0L,
    val read: Boolean = false
)

/** One row of a monthly attendance report. */
data class DayReport(
    val date: String = "",
    val isOff: Boolean = false,
    val checkInMs: Long? = null,
    val checkOutMs: Long? = null,
    val workedMinutes: Int = 0,
    val otMinutes: Int = 0,
    val isLate: Boolean = false,
    val leaveType: String? = null,
    val onDuty: Boolean = false
)

/** Monthly summary shown on Home (KPITB-style card + Late + OT). */
data class MonthlySummary(
    val present: Int = 0,
    val absent: Int = 0,
    val leaves: Int = 0,
    val onDuty: Int = 0,
    val late: Int = 0,
    val otMinutes: Int = 0,
    val otPayRs: Int = 0,
    val workedMinutes: Int = 0
)
