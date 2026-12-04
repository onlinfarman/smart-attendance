package com.smartattendance.app.data

import android.content.Context
import android.net.Uri
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.storage.FirebaseStorage
import com.smartattendance.app.data.local.AppDatabase
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.time.LocalDate
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Await a Play-services Task inside a coroutine (no extra dependency). */
suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
    addOnCanceledListener { cont.cancel() }
}

/** Result of creating an employee: the temp password is shown ONCE to the admin. */
data class TempCredentials(val email: String, val tempPassword: String)

/**
 * All Firebase access (Auth + Firestore + Storage) in one place.
 * Firestore offline persistence is ON, so reads work offline and writes
 * queue automatically; the Room queue in [SyncManager] additionally guards
 * punches + selfies, which Firestore cannot queue (selfie files live in
 * Storage, not Firestore).
 */
class FirebaseRepo(context: Context) {

    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance().apply {
        try {
            firestoreSettings = FirebaseFirestoreSettings.Builder()
                .setPersistenceEnabled(true)
                .build()
        } catch (_: IllegalStateException) {
            // Settings were already set (e.g. after process restart) — fine.
        }
    }
    private val storage: FirebaseStorage = FirebaseStorage.getInstance()
    private val appContext = context.applicationContext

    val currentUid: String? get() = auth.currentUser?.uid
    val currentEmail: String? get() = auth.currentUser?.email

    // ---------- Auth ----------

    suspend fun signIn(email: String, password: String) {
        auth.signInWithEmailAndPassword(email, password).await()
    }

    fun signOut() = auth.signOut()

    suspend fun changePassword(current: String, new: String) {
        val user = auth.currentUser ?: error("Not signed in")
        val email = user.email ?: error("No email on account")
        auth.signInWithEmailAndPassword(email, current).await() // re-authenticate
        user.updatePassword(new).await()
    }

    /** Delete the signed-in account + its Firestore records (Play Store rule). */
    suspend fun deleteMyAccount(profile: UserProfile) {
        val user = auth.currentUser ?: return
        db.collection("users").document(user.uid).delete().await()
        if (profile.orgId.isNotEmpty()) {
            db.collection("organizations").document(profile.orgId)
                .collection("employees").document(user.uid).delete().await()
        }
        user.delete().await()
    }

    // ---------- User profile / organisation ----------

    suspend fun getUserProfile(uid: String): UserProfile? =
        db.collection("users").document(uid).get().await()
            .toObject(UserProfile::class.java)

    /** First-run: create an organisation and make the signed-in user its admin.
     *  The user's own profile document is written FIRST: the security rules
     *  only let an ADMIN of an org write its settings/employees/shifts, and
     *  that check reads users/{uid} — so the profile must exist before the
     *  org documents are written. */
    suspend fun createOrganisation(name: String, adminName: String = "Admin"): String {
        val uid = auth.currentUser?.uid ?: error("Not signed in")
        val orgId = db.collection("organizations").document().id
        val settings = OrgSettings(
            orgId = orgId,
            name = name,
            createdAtMs = System.currentTimeMillis()
        )
        // 1. Own profile first (allowed: a user writes their own users/{uid}).
        db.collection("users").document(uid).set(
            UserProfile(uid = uid, orgId = orgId, employeeId = "ADMIN-001", role = Role.ADMIN)
        ).await()
        // 2. Now this user IS the org admin, so the rules allow the rest.
        db.collection("organizations").document(orgId).set(settings).await()
        db.collection("organizations").document(orgId)
            .collection("settings").document("config").set(settings).await()
        val admin = Employee(
            uid = uid, orgId = orgId, employeeId = "ADMIN-001",
            name = adminName, email = currentEmail ?: "",
            designation = "Administrator", role = Role.ADMIN,
            createdAtMs = System.currentTimeMillis()
        )
        db.collection("organizations").document(orgId)
            .collection("employees").document(uid).set(admin).await()
        // Default Morning shift, so the roster can be published immediately.
        val shift = Shift(
            id = "shift-morning", orgId = orgId, name = "Morning Shift",
            startMinutes = 8 * 60, endMinutes = 14 * 60
        )
        db.collection("organizations").document(orgId)
            .collection("shifts").document(shift.id).set(shift).await()
        return orgId
    }

    /** Brand-new Firebase project: create the Auth account first, then the
     *  organisation — the new user becomes its admin. Signing up with
     *  createUserWithEmailAndPassword signs the new user in automatically,
     *  so createOrganisation() below sees them as the current user. */
    suspend fun registerOrganisation(
        orgName: String,
        adminName: String,
        email: String,
        password: String
    ): String {
        val result = auth.createUserWithEmailAndPassword(email, password).await()
        result.user ?: error("Could not create account")
        return createOrganisation(orgName, adminName)
    }

    /** Create an employee Auth account WITHOUT signing the admin out
     *  (secondary FirebaseApp), then write the employee + user docs. */
    suspend fun createEmployee(
        orgId: String,
        name: String,
        email: String,
        phone: String,
        designation: String,
        department: String,
        shiftId: String,
        role: Role,
        employeeId: String
    ): TempCredentials {
        val tempPassword = UUID.randomUUID().toString().take(8) + "A1!"
        val options = FirebaseOptions.fromResource(appContext)
            ?: error("Firebase is not configured (google-services.json missing)")
        val creatorApp = try {
            FirebaseApp.initializeApp(appContext, options, "employee-creator")
        } catch (_: IllegalStateException) {
            FirebaseApp.getInstance("employee-creator")
        }
        val creatorAuth = FirebaseAuth.getInstance(creatorApp)
        val result = creatorAuth.createUserWithEmailAndPassword(email, tempPassword).await()
        val uid = result.user?.uid ?: error("Could not create employee account")
        creatorAuth.signOut()
        val employee = Employee(
            uid = uid, orgId = orgId, employeeId = employeeId, name = name,
            email = email, phone = phone, designation = designation,
            department = department, shiftId = shiftId, role = role,
            createdAtMs = System.currentTimeMillis()
        )
        db.collection("organizations").document(orgId)
            .collection("employees").document(uid).set(employee).await()
        db.collection("users").document(uid).set(
            UserProfile(uid = uid, orgId = orgId, employeeId = employeeId, role = role)
        ).await()
        return TempCredentials(email, tempPassword)
    }

    suspend fun loadEmployee(orgId: String, uid: String): Employee? =
        db.collection("organizations").document(orgId)
            .collection("employees").document(uid).get().await()
            .toObject(Employee::class.java)

    suspend fun loadEmployees(orgId: String): List<Employee> =
        db.collection("organizations").document(orgId)
            .collection("employees")
            .orderBy("name").get().await()
            .toObjects(Employee::class.java)

    suspend fun saveEmployee(employee: Employee) {
        db.collection("organizations").document(employee.orgId)
            .collection("employees").document(employee.uid).set(employee).await()
    }

    /** Save only the face template for one employee (single-field update).
     *  The rules let an employee update their OWN faceVector this way, so
     *  self-enrollment from the Profile screen works without admin help. */
    suspend fun saveFaceVector(orgId: String, uid: String, vector: List<Float>) {
        db.collection("organizations").document(orgId)
            .collection("employees").document(uid).update("faceVector", vector).await()
    }

    // ---------- Settings / shifts / roster ----------

    suspend fun loadSettings(orgId: String): OrgSettings? =
        db.collection("organizations").document(orgId)
            .collection("settings").document("config").get().await()
            .toObject(OrgSettings::class.java)

    suspend fun saveSettings(settings: OrgSettings) {
        db.collection("organizations").document(settings.orgId)
            .collection("settings").document("config").set(settings).await()
    }

    suspend fun loadShifts(orgId: String): List<Shift> =
        db.collection("organizations").document(orgId)
            .collection("shifts").whereEqualTo("active", true)
            .get().await().toObjects(Shift::class.java)

    suspend fun saveShift(shift: Shift) {
        db.collection("organizations").document(shift.orgId)
            .collection("shifts").document(shift.id).set(shift).await()
    }

    suspend fun publishRoster(orgId: String, days: List<com.smartattendance.app.data.RosterDay>) {
        val batch = db.batch()
        val col = db.collection("organizations").document(orgId).collection("roster")
        days.forEach { day -> batch.set(col.document(day.date), day) }
        batch.commit().await()
    }

    suspend fun loadRoster(orgId: String, from: LocalDate, to: LocalDate): List<RosterDay> =
        db.collection("organizations").document(orgId)
            .collection("roster")
            .whereGreaterThanOrEqualTo("date", from.toString())
            .whereLessThanOrEqualTo("date", to.toString())
            .orderBy("date").get().await()
            .toObjects(RosterDay::class.java)

    // ---------- Punches ----------

    /** Upload a selfie file to Storage under the employee's own path. */
    suspend fun uploadSelfie(orgId: String, uid: String, punchId: String, file: File): String {
        val ref = storage.reference
            .child("orgs/$orgId/punches/$uid/$punchId.jpg")
        ref.putFile(Uri.fromFile(file)).await()
        return ref.downloadUrl.await().toString()
    }

    suspend fun savePunch(punch: Punch): Punch {
        val id = punch.id.ifEmpty { db.collection("x").document().id }
        val saved = punch.copy(id = id)
        db.collection("organizations").document(punch.orgId)
            .collection("punches").document(id).set(saved).await()
        return saved
    }

    suspend fun loadPunches(
        orgId: String,
        uid: String,
        from: LocalDate,
        to: LocalDate
    ): List<Punch> =
        db.collection("organizations").document(orgId)
            .collection("punches")
            .whereEqualTo("uid", uid)
            .whereGreaterThanOrEqualTo("date", from.toString())
            .whereLessThanOrEqualTo("date", to.toString())
            .get().await().toObjects(Punch::class.java)
            // Sorted in memory: avoids a composite Firestore index on first run.
            .sortedWith(compareBy({ it.date }, { it.timestampMs }))

    suspend fun loadTodayPunches(orgId: String, date: String): List<Punch> =
        db.collection("organizations").document(orgId)
            .collection("punches")
            .whereEqualTo("date", date)
            .get().await().toObjects(Punch::class.java)
            .sortedBy { it.timestampMs }

    // ---------- Leave / visit requests ----------

    suspend fun submitLeave(request: LeaveRequest): LeaveRequest {
        val id = db.collection("x").document().id
        val saved = request.copy(id = id)
        db.collection("organizations").document(request.orgId)
            .collection("leaveRequests").document(id).set(saved).await()
        return saved
    }

    suspend fun submitVisit(request: VisitRequest): VisitRequest {
        val id = db.collection("x").document().id
        val saved = request.copy(id = id)
        db.collection("organizations").document(request.orgId)
            .collection("visitRequests").document(id).set(saved).await()
        return saved
    }

    suspend fun loadMyLeaves(orgId: String, uid: String): List<LeaveRequest> =
        db.collection("organizations").document(orgId)
            .collection("leaveRequests")
            .whereEqualTo("uid", uid)
            .get().await().toObjects(LeaveRequest::class.java)
            .sortedByDescending { it.createdAtMs }

    suspend fun loadMyVisits(orgId: String, uid: String): List<VisitRequest> =
        db.collection("organizations").document(orgId)
            .collection("visitRequests")
            .whereEqualTo("uid", uid)
            .get().await().toObjects(VisitRequest::class.java)
            .sortedByDescending { it.createdAtMs }

    suspend fun loadPendingLeaves(orgId: String): List<LeaveRequest> =
        db.collection("organizations").document(orgId)
            .collection("leaveRequests")
            .whereEqualTo("status", RequestStatus.PENDING.name)
            .get().await()
            .toObjects(LeaveRequest::class.java)
            .sortedBy { it.createdAtMs }

    suspend fun loadPendingVisits(orgId: String): List<VisitRequest> =
        db.collection("organizations").document(orgId)
            .collection("visitRequests")
            .whereEqualTo("status", RequestStatus.PENDING.name)
            .get().await()
            .toObjects(VisitRequest::class.java)
            .sortedBy { it.createdAtMs }

    /** Approve/reject a leave; on approval, deduct the leave balance. */
    suspend fun reviewLeave(orgId: String, request: LeaveRequest, approve: Boolean, reviewer: String) {
        val status = if (approve) RequestStatus.APPROVED else RequestStatus.REJECTED
        db.collection("organizations").document(orgId)
            .collection("leaveRequests").document(request.id)
            .update(mapOf("status" to status.name, "reviewedBy" to reviewer)).await()
        if (approve) {
            val employee = loadEmployee(orgId, request.uid)
            if (employee != null) {
                val days = LocalDate.parse(request.toDate).toEpochDay() -
                    LocalDate.parse(request.fromDate).toEpochDay() + 1
                val updated = when (request.type) {
                    "Sick" -> employee.copy(sickLeaveBalance = (employee.sickLeaveBalance - days).toInt().coerceAtLeast(0))
                    "Casual" -> employee.copy(casualLeaveBalance = (employee.casualLeaveBalance - days).toInt().coerceAtLeast(0))
                    else -> employee.copy(annualLeaveBalance = (employee.annualLeaveBalance - days).toInt().coerceAtLeast(0))
                }
                saveEmployee(updated)
            }
        }
        addNotification(
            orgId, request.uid,
            if (approve) "Leave approved" else "Leave rejected",
            "${request.type} leave ${request.fromDate} – ${request.toDate}: ${status.name.lowercase()}"
        )
    }

    suspend fun reviewVisit(orgId: String, request: VisitRequest, approve: Boolean, reviewer: String) {
        val status = if (approve) RequestStatus.APPROVED else RequestStatus.REJECTED
        db.collection("organizations").document(orgId)
            .collection("visitRequests").document(request.id)
            .update(mapOf("status" to status.name, "reviewedBy" to reviewer)).await()
        addNotification(
            orgId, request.uid,
            if (approve) "Visit approved" else "Visit rejected",
            "${request.purpose} at ${request.place} on ${request.date}: ${status.name.lowercase()}"
        )
    }

    // ---------- Notifications ----------

    suspend fun addNotification(orgId: String, targetUid: String, title: String, body: String) {
        val id = db.collection("x").document().id
        val item = NotificationItem(
            id = id, orgId = orgId, targetUid = targetUid,
            title = title, body = body, timestampMs = System.currentTimeMillis()
        )
        db.collection("organizations").document(orgId)
            .collection("notifications").document(id).set(item).await()
    }

    suspend fun loadNotifications(orgId: String, targetUid: String): List<NotificationItem> =
        db.collection("organizations").document(orgId)
            .collection("notifications")
            .whereEqualTo("targetUid", targetUid)
            .limit(50).get().await()
            .toObjects(NotificationItem::class.java)
            .sortedByDescending { it.timestampMs }

    suspend fun markNotificationsRead(orgId: String, items: List<NotificationItem>) {
        val batch = db.batch()
        val col = db.collection("organizations").document(orgId).collection("notifications")
        items.filter { !it.read }.forEach { batch.update(col.document(it.id), "read", true) }
        batch.commit().await()
    }

    // ---------- Demo seed data (clearly marked DEMO, admin can delete) ----------

    suspend fun seedDemoData(orgId: String, shift: Shift) {
        val now = System.currentTimeMillis()
        val demos = listOf(
            Triple("demo-001", "DEMO Ahmed", "Ward Attendant"),
            Triple("demo-002", "DEMO Sara", "Receptionist"),
            Triple("demo-003", "DEMO Bilal", "Pharmacist")
        )
        demos.forEachIndexed { i, (uid, name, designation) ->
            val employee = Employee(
                uid = uid, orgId = orgId, employeeId = "DEMO-00${i + 1}",
                name = name, email = "demo${i + 1}@example.com",
                designation = designation, department = "General",
                shiftId = shift.id, isDemo = true, createdAtMs = now
            )
            db.collection("organizations").document(orgId)
                .collection("employees").document(uid).set(employee).await()
        }
        // Punches for the past 4 working days, so reports are not empty.
        var date = LocalDate.now().minusDays(1)
        var made = 0
        while (made < 4) {
            if (date.dayOfWeek != java.time.DayOfWeek.SUNDAY) {
                demos.forEach { (uid, name, _) ->
                    val inMs = date.atTime(8, 5).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                    val outMs = date.atTime(14, 35).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                    val inId = db.collection("x").document().id
                    val outId = db.collection("x").document().id
                    val col = db.collection("organizations").document(orgId).collection("punches")
                    col.document(inId).set(
                        Punch(id = inId, orgId = orgId, uid = uid, employeeId = "DEMO", employeeName = name,
                            date = date.toString(), type = PunchType.IN, timestampMs = inMs,
                            faceDetected = true, faceMatchScore = 0.9f)
                    ).await()
                    col.document(outId).set(
                        Punch(id = outId, orgId = orgId, uid = uid, employeeId = "DEMO", employeeName = name,
                            date = date.toString(), type = PunchType.OUT, timestampMs = outMs,
                            faceDetected = true, faceMatchScore = 0.9f)
                    ).await()
                }
                made++
            }
            date = date.minusDays(1)
        }
    }
}
