package com.smartattendance.app.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.smartattendance.app.data.Employee
import com.smartattendance.app.data.FirebaseRepo
import com.smartattendance.app.data.LeaveRequest
import com.smartattendance.app.data.OrgSettings
import com.smartattendance.app.data.Prefs
import com.smartattendance.app.data.Punch
import com.smartattendance.app.data.PunchType
import com.smartattendance.app.data.RequestStatus
import com.smartattendance.app.data.Role
import com.smartattendance.app.data.RosterDay
import com.smartattendance.app.data.Shift
import com.smartattendance.app.data.SyncManager
import com.smartattendance.app.data.TempCredentials
import com.smartattendance.app.data.UserProfile
import com.smartattendance.app.data.VisitRequest
import com.smartattendance.app.data.local.AppDatabase
import com.smartattendance.app.domain.FaceCheckResult
import com.smartattendance.app.domain.FaceMatcher
import com.smartattendance.app.domain.buildMonthReport
import com.smartattendance.app.domain.distanceMetres
import com.smartattendance.app.domain.formatDistance
import com.smartattendance.app.domain.generateRoster
import com.smartattendance.app.domain.insideGeofence
import com.smartattendance.app.domain.isLate
import com.smartattendance.app.domain.minutesOfDay
import com.smartattendance.app.domain.summarizeMonth
import com.smartattendance.app.data.DayReport
import com.smartattendance.app.data.MonthlySummary
import com.smartattendance.app.util.LocationHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

// ---------------------------------------------------------------------------
// Session (auth + profile + org settings)
// ---------------------------------------------------------------------------

sealed interface SessionState {
    data object Loading : SessionState
    data object SignedOut : SessionState
    data object NeedsOrg : SessionState
    data class Ready(
        val profile: UserProfile,
        val employee: Employee,
        val settings: OrgSettings,
        val shifts: List<Shift>
    ) : SessionState
}

class SessionViewModel(
    private val repo: FirebaseRepo,
    private val prefs: Prefs
) : ViewModel() {

    private val _state = MutableStateFlow<SessionState>(SessionState.Loading)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    private val _language = MutableStateFlow(prefs.language)
    val language: StateFlow<String> = _language.asStateFlow()

    /** Set by MainActivity when the language changes (activity recreates). */
    var onLanguageChanged: (() -> Unit)? = null

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            val uid = repo.currentUid
            if (uid == null) {
                _state.value = SessionState.SignedOut
                return@launch
            }
            runCatching {
                val profile = repo.getUserProfile(uid)
                if (profile == null || profile.orgId.isEmpty()) {
                    _state.value = SessionState.NeedsOrg
                } else {
                    loadReady(profile)
                }
            }.onFailure {
                _error.value = it.message
                _state.value = SessionState.SignedOut
            }
        }
    }

    private suspend fun loadReady(profile: UserProfile) {
        val employee = repo.loadEmployee(profile.orgId, profile.uid)
            ?: Employee(uid = profile.uid, orgId = profile.orgId, role = profile.role)
        val settings = repo.loadSettings(profile.orgId)
            ?: OrgSettings(orgId = profile.orgId)
        val shifts = repo.loadShifts(profile.orgId)
        prefs.lastOrgId = profile.orgId
        _state.value = SessionState.Ready(profile, employee, settings, shifts)
    }

    fun signIn(email: String, password: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            runCatching {
                repo.signIn(email, password)
                refresh()
                onDone(true)
            }.onFailure {
                _error.value = it.message
                onDone(false)
            }
        }
    }

    fun signOut() {
        repo.signOut()
        _state.value = SessionState.SignedOut
    }

    fun createOrg(name: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            runCatching {
                repo.createOrganisation(name)
                refresh()
                onDone(true)
            }.onFailure {
                _error.value = it.message
                onDone(false)
            }
        }
    }

    /** First-run registration: create the Auth account + organisation, then
     *  refresh so the new admin lands on the admin dashboard. */
    fun registerOrg(
        orgName: String,
        adminName: String,
        email: String,
        password: String,
        onDone: (Boolean) -> Unit
    ) {
        viewModelScope.launch {
            runCatching {
                repo.registerOrganisation(orgName, adminName, email, password)
                refresh()
                onDone(true)
            }.onFailure {
                _error.value = it.message
                onDone(false)
            }
        }
    }

    fun setLanguage(lang: String) {
        if (lang == prefs.language) return
        prefs.language = lang
        _language.value = lang
        onLanguageChanged?.invoke()
    }

    fun clearError() { _error.value = null }
}

// ---------------------------------------------------------------------------
// Employee home: today's punches, monthly summary, upcoming roster
// ---------------------------------------------------------------------------

data class HomeData(
    val todayIn: Punch? = null,
    val todayOut: Punch? = null,
    val summary: MonthlySummary = MonthlySummary(),
    val upcomingRoster: List<RosterDay> = emptyList(),
    val todayActivities: List<Punch> = emptyList(),
    val pendingSync: Int = 0,
    val currentShift: Shift? = null
)

class HomeViewModel(
    private val repo: FirebaseRepo,
    private val sync: SyncManager
) : ViewModel() {

    private val _data = MutableStateFlow(HomeData())
    val data: StateFlow<HomeData> = _data.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    fun load(profile: UserProfile, employee: Employee, settings: OrgSettings, shifts: List<Shift>) {
        viewModelScope.launch {
            _loading.value = true
            runCatching {
                sync.syncPending()
                val today = LocalDate.now()
                val monthStart = today.withDayOfMonth(1)
                val monthEnd = today.withDayOfMonth(today.lengthOfMonth())
                val monthPunches = repo.loadPunches(profile.orgId, profile.uid, monthStart, monthEnd)
                val roster = repo.loadRoster(profile.orgId, monthStart, monthEnd)
                val leaves = repo.loadMyLeaves(profile.orgId, profile.uid)
                val visits = repo.loadMyVisits(profile.orgId, profile.uid)
                val shift = shifts.firstOrNull { it.id == employee.shiftId } ?: shifts.firstOrNull()
                val days = buildMonthReport(
                    today.year, today.monthValue, shift, roster, monthPunches,
                    leaves, visits, settings.weeklyOffDay, settings.lateGraceMinutes
                )
                val summary = summarizeMonth(days, settings.otRatePerHour)
                val todayPunches = monthPunches.filter { it.date == today.toString() }
                val upcoming = repo.loadRoster(
                    profile.orgId, today, today.plusDays(7)
                )
                _data.value = HomeData(
                    todayIn = todayPunches.firstOrNull { it.type == PunchType.IN },
                    todayOut = todayPunches.firstOrNull { it.type == PunchType.OUT },
                    summary = summary,
                    upcomingRoster = upcoming,
                    todayActivities = todayPunches,
                    pendingSync = sync.pendingCount.value,
                    currentShift = shift
                )
            }
            _loading.value = false
        }
    }
}

// ---------------------------------------------------------------------------
// Punch flow: location + geofence + selfie + on-device face check
// ---------------------------------------------------------------------------

sealed interface PunchUiState {
    data object Idle : PunchUiState
    data object GettingLocation : PunchUiState
    data class ReadyToCapture(
        val lat: Double,
        val lng: Double,
        val distanceFromOfficeM: Double,
        val inside: Boolean
    ) : PunchUiState
    data class Captured(
        val selfieFile: File,
        val lat: Double,
        val lng: Double,
        val distanceFromOfficeM: Double,
        val inside: Boolean,
        val face: FaceCheckResult
    ) : PunchUiState
    data object Saving : PunchUiState
    data class Done(val message: String, val offline: Boolean) : PunchUiState
    data class Error(val message: String) : PunchUiState
}

class PunchViewModel(
    private val repo: FirebaseRepo,
    private val sync: SyncManager
) : ViewModel() {

    private val _state = MutableStateFlow<PunchUiState>(PunchUiState.Idle)
    val state: StateFlow<PunchUiState> = _state.asStateFlow()

    fun start(context: Context, settings: OrgSettings) {
        viewModelScope.launch {
            _state.value = PunchUiState.GettingLocation
            val loc = LocationHelper.currentLocation(context)
            if (loc == null) {
                _state.value = PunchUiState.Error("location_unavailable")
                return@launch
            }
            val distance = if (settings.officeLat != null && settings.officeLng != null) {
                distanceMetres(loc.lat, loc.lng, settings.officeLat, settings.officeLng)
            } else 0.0
            _state.value = PunchUiState.ReadyToCapture(
                lat = loc.lat, lng = loc.lng,
                distanceFromOfficeM = distance,
                inside = insideGeofence(
                    loc.lat, loc.lng, settings.officeLat, settings.officeLng,
                    settings.geofenceRadiusM
                )
            )
        }
    }

    /** Run the on-device face check on the captured selfie, against the
     *  stored enrolled face template (null = no face enrolled yet). */
    fun onSelfieCaptured(
        context: Context,
        file: File,
        lat: Double,
        lng: Double,
        distance: Double,
        inside: Boolean,
        enrolledVector: FloatArray?
    ) {
        viewModelScope.launch {
            val bitmap = BitmapFactory.decodeFile(file.absolutePath)
            val face = if (bitmap != null) {
                FaceMatcher.checkWithVector(context, bitmap, enrolledVector)
            } else FaceCheckResult.Error
            _state.value = PunchUiState.Captured(
                selfieFile = file, lat = lat, lng = lng,
                distanceFromOfficeM = distance, inside = inside, face = face
            )
        }
    }

    fun confirmPunch(
        context: Context,
        profile: UserProfile,
        employee: Employee,
        settings: OrgSettings,
        shift: Shift?,
        type: PunchType,
        selfieFile: File,
        lat: Double,
        lng: Double,
        distance: Double,
        face: FaceCheckResult
    ) {
        viewModelScope.launch {
            _state.value = PunchUiState.Saving
            val now = System.currentTimeMillis()
            val punch = Punch(
                id = UUID.randomUUID().toString(),
                orgId = profile.orgId, uid = profile.uid,
                employeeId = employee.employeeId, employeeName = employee.name,
                date = LocalDate.now().toString(), type = type,
                timestampMs = now, lat = lat, lng = lng,
                distanceFromOfficeM = distance,
                faceDetected = face !is FaceCheckResult.NoFace && face !is FaceCheckResult.Error,
                faceMatchScore = when (face) {
                    is FaceCheckResult.Matched -> face.score
                    is FaceCheckResult.NotMatched -> face.score
                    else -> -1f
                },
                synced = false
            )
            runCatching {
                // Online path: upload selfie, then write the punch.
                val selfieUrl = repo.uploadSelfie(profile.orgId, profile.uid, punch.id, selfieFile)
                repo.savePunch(punch.copy(selfieUrl = selfieUrl, synced = true))
                // Late alert to admin.
                if (type == PunchType.IN && shift != null) {
                    val inMinutes = minutesOfDay(LocalTime.now())
                    if (isLate(inMinutes, shift.startMinutes, settings.lateGraceMinutes)) {
                        repo.addNotification(
                            profile.orgId, "admin",
                            "Late check-in",
                            "${employee.name} checked in late"
                        )
                    }
                }
                _state.value = PunchUiState.Done("punch_saved", offline = false)
            }.onFailure {
                // Offline path: queue locally, sync later. Never lose a punch.
                sync.enqueue(punch, selfieFile)
                _state.value = PunchUiState.Done("punch_saved_offline", offline = true)
            }
        }
    }

    fun reset() { _state.value = PunchUiState.Idle }

    fun distanceText(distanceM: Double): String = formatDistance(distanceM)
}

// ---------------------------------------------------------------------------
// Leave / visit requests
// ---------------------------------------------------------------------------

class RequestsViewModel(private val repo: FirebaseRepo) : ViewModel() {

    private val _leaves = MutableStateFlow<List<LeaveRequest>>(emptyList())
    val leaves: StateFlow<List<LeaveRequest>> = _leaves.asStateFlow()

    private val _visits = MutableStateFlow<List<VisitRequest>>(emptyList())
    val visits: StateFlow<List<VisitRequest>> = _visits.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    fun load(profile: UserProfile) {
        viewModelScope.launch {
            _leaves.value = runCatching { repo.loadMyLeaves(profile.orgId, profile.uid) }.getOrDefault(emptyList())
            _visits.value = runCatching { repo.loadMyVisits(profile.orgId, profile.uid) }.getOrDefault(emptyList())
        }
    }

    fun submitLeave(profile: UserProfile, employee: Employee, request: LeaveRequest, onDone: () -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            runCatching { repo.submitLeave(request.copy(orgId = profile.orgId, uid = profile.uid, employeeId = employee.employeeId, employeeName = employee.name, createdAtMs = System.currentTimeMillis())) }
            _busy.value = false
            load(profile)
            onDone()
        }
    }

    fun submitVisit(profile: UserProfile, employee: Employee, request: VisitRequest, onDone: () -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            runCatching { repo.submitVisit(request.copy(orgId = profile.orgId, uid = profile.uid, employeeId = employee.employeeId, employeeName = employee.name, createdAtMs = System.currentTimeMillis())) }
            _busy.value = false
            load(profile)
            onDone()
        }
    }
}

// ---------------------------------------------------------------------------
// Reports (employee monthly + admin team)
// ---------------------------------------------------------------------------

data class EmployeeMonthData(
    val employee: Employee,
    val days: List<DayReport>,
    val summary: MonthlySummary
)

class ReportViewModel(private val repo: FirebaseRepo) : ViewModel() {

    private val _myData = MutableStateFlow<EmployeeMonthData?>(null)
    val myData: StateFlow<EmployeeMonthData?> = _myData.asStateFlow()

    private val _teamData = MutableStateFlow<List<EmployeeMonthData>>(emptyList())
    val teamData: StateFlow<List<EmployeeMonthData>> = _teamData.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    fun loadMine(profile: UserProfile, employee: Employee, settings: OrgSettings, shifts: List<Shift>, year: Int, month: Int) {
        viewModelScope.launch {
            _loading.value = true
            _myData.value = runCatching {
                loadOne(profile.orgId, employee, settings, shifts, year, month)
            }.getOrNull()
            _loading.value = false
        }
    }

    fun loadTeam(profile: UserProfile, settings: OrgSettings, shifts: List<Shift>, year: Int, month: Int) {
        viewModelScope.launch {
            _loading.value = true
            _teamData.value = runCatching {
                val employees = repo.loadEmployees(profile.orgId).filter { it.active }
                employees.mapNotNull { emp ->
                    runCatching { loadOne(profile.orgId, emp, settings, shifts, year, month) }.getOrNull()
                }
            }.getOrDefault(emptyList())
            _loading.value = false
        }
    }

    private suspend fun loadOne(
        orgId: String, employee: Employee, settings: OrgSettings,
        shifts: List<Shift>, year: Int, month: Int
    ): EmployeeMonthData {
        val first = LocalDate.of(year, month, 1)
        val last = first.withDayOfMonth(first.lengthOfMonth())
        val punches = repo.loadPunches(orgId, employee.uid, first, last)
        val roster = repo.loadRoster(orgId, first, last)
        val leaves = repo.loadMyLeaves(orgId, employee.uid)
        val visits = repo.loadMyVisits(orgId, employee.uid)
        val shift = shifts.firstOrNull { it.id == employee.shiftId } ?: shifts.firstOrNull()
        val days = buildMonthReport(year, month, shift, roster, punches, leaves, visits, settings.weeklyOffDay, settings.lateGraceMinutes)
        return EmployeeMonthData(employee, days, summarizeMonth(days, settings.otRatePerHour))
    }
}

// ---------------------------------------------------------------------------
// Admin: dashboard, staff, approvals, settings
// ---------------------------------------------------------------------------

data class TodayOverview(
    val present: Int = 0,
    val absent: Int = 0,
    val onLeave: Int = 0,
    val late: Int = 0,
    val otMinutesToday: Int = 0,
    val staffToday: List<Pair<Employee, Punch?>> = emptyList()
)

class AdminViewModel(private val repo: FirebaseRepo) : ViewModel() {

    private val _employees = MutableStateFlow<List<Employee>>(emptyList())
    val employees: StateFlow<List<Employee>> = _employees.asStateFlow()

    private val _overview = MutableStateFlow(TodayOverview())
    val overview: StateFlow<TodayOverview> = _overview.asStateFlow()

    private val _pendingLeaves = MutableStateFlow<List<LeaveRequest>>(emptyList())
    val pendingLeaves: StateFlow<List<LeaveRequest>> = _pendingLeaves.asStateFlow()

    private val _pendingVisits = MutableStateFlow<List<VisitRequest>>(emptyList())
    val pendingVisits: StateFlow<List<VisitRequest>> = _pendingVisits.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun loadAll(profile: UserProfile, settings: OrgSettings, shifts: List<Shift>) {
        viewModelScope.launch {
            _busy.value = true
            runCatching {
                val emps = repo.loadEmployees(profile.orgId)
                _employees.value = emps
                _pendingLeaves.value = repo.loadPendingLeaves(profile.orgId)
                _pendingVisits.value = repo.loadPendingVisits(profile.orgId)
                val today = LocalDate.now().toString()
                val todayPunches = repo.loadTodayPunches(profile.orgId, today)
                val inByUid = todayPunches.filter { it.type == PunchType.IN }.associateBy { it.uid }
                val outByUid = todayPunches.filter { it.type == PunchType.OUT }.associateBy { it.uid }
                val leavesToday = _pendingLeaves.value // approved leaves checked below
                val approvedLeaves = emps.flatMap { emp ->
                    runCatching { repo.loadMyLeaves(profile.orgId, emp.uid) }.getOrDefault(emptyList())
                }.filter { it.status == RequestStatus.APPROVED }
                val onLeaveUids = approvedLeaves.filter {
                    today >= it.fromDate && today <= it.toDate
                }.map { it.uid }.toSet()
                var present = 0
                var late = 0
                var otToday = 0
                val staffToday = emps.filter { it.active }.map { emp ->
                    val punch = inByUid[emp.uid]
                    val shift = shifts.firstOrNull { it.id == emp.shiftId } ?: shifts.firstOrNull()
                    if (punch != null) {
                        present++
                        val inMinutes = minutesOfDay(
                            java.time.Instant.ofEpochMilli(punch.timestampMs)
                                .atZone(java.time.ZoneId.systemDefault()).toLocalTime()
                        )
                        if (shift != null && isLate(inMinutes, shift.startMinutes, settings.lateGraceMinutes)) late++
                        val out = outByUid[emp.uid]
                        if (shift != null && out != null) {
                            val outMinutes = minutesOfDay(
                                java.time.Instant.ofEpochMilli(out.timestampMs)
                                    .atZone(java.time.ZoneId.systemDefault()).toLocalTime()
                            )
                            otToday += com.smartattendance.app.domain.otMinutes(outMinutes, shift.endMinutes)
                        }
                    }
                    emp to punch
                }
                val activeCount = emps.count { it.active }
                _overview.value = TodayOverview(
                    present = present,
                    absent = (activeCount - present - onLeaveUids.size).coerceAtLeast(0),
                    onLeave = onLeaveUids.size,
                    late = late,
                    otMinutesToday = otToday,
                    staffToday = staffToday
                )
            }
            _busy.value = false
        }
    }

    fun reviewLeave(profile: UserProfile, request: LeaveRequest, approve: Boolean) {
        viewModelScope.launch {
            runCatching { repo.reviewLeave(profile.orgId, request, approve, profile.uid) }
            loadAll(profile, OrgSettings(orgId = profile.orgId), emptyList())
        }
    }

    fun reviewVisit(profile: UserProfile, request: VisitRequest, approve: Boolean) {
        viewModelScope.launch {
            runCatching { repo.reviewVisit(profile.orgId, request, approve, profile.uid) }
            loadAll(profile, OrgSettings(orgId = profile.orgId), emptyList())
        }
    }

    fun saveEmployee(employee: Employee, onDone: () -> Unit) {
        viewModelScope.launch {
            runCatching { repo.saveEmployee(employee) }
            _message.value = "employee_saved"
            onDone()
        }
    }

    /** Save an enrolled face template for one employee (admin-side
     *  enrollment from the staff editor). Updates the list in place so the
     *  form shows the new enrolled status without a reload. */
    fun saveFaceVector(employee: Employee, vector: List<Float>, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = runCatching {
                repo.saveFaceVector(employee.orgId, employee.uid, vector)
            }.isSuccess
            if (ok) {
                _employees.value = _employees.value.map {
                    if (it.uid == employee.uid) it.copy(faceVector = vector) else it
                }
            }
            onDone(ok)
        }
    }

    /** Create a new employee login account (secondary FirebaseApp, so the
     *  admin stays signed in). Returns the one-time temp credentials. */
    suspend fun createEmployeeAccount(
        profile: UserProfile,
        name: String,
        email: String,
        phone: String,
        designation: String,
        department: String,
        shiftId: String,
        role: Role,
        employeeId: String
    ): TempCredentials {
        val creds = repo.createEmployee(
            orgId = profile.orgId,
            name = name, email = email, phone = phone,
            designation = designation, department = department,
            shiftId = shiftId, role = role, employeeId = employeeId
        )
        _employees.value = repo.loadEmployees(profile.orgId)
        return creds
    }

    fun setEmployeeActive(employee: Employee, active: Boolean) {
        viewModelScope.launch {
            runCatching { repo.saveEmployee(employee.copy(active = active)) }
            _employees.value = _employees.value.map {
                if (it.uid == employee.uid) it.copy(active = active) else it
            }
        }
    }

    fun saveSettings(settings: OrgSettings) {
        viewModelScope.launch {
            runCatching { repo.saveSettings(settings) }
            _message.value = "settings_saved"
        }
    }

    fun saveShift(shift: Shift) {
        viewModelScope.launch { runCatching { repo.saveShift(shift) } }
    }

    fun publishRoster(profile: UserProfile, shift: Shift, settings: OrgSettings, days: Int = 14) {
        viewModelScope.launch {
            runCatching {
                val roster = generateRoster(LocalDate.now(), days, shift, settings.weeklyOffDay)
                repo.publishRoster(profile.orgId, roster)
                _message.value = "roster_published:$days"
            }
        }
    }

    fun seedDemo(profile: UserProfile, shift: Shift?) {
        viewModelScope.launch {
            runCatching {
                val s = shift ?: Shift(id = "shift-morning", orgId = profile.orgId, name = "Morning Shift")
                repo.seedDemoData(profile.orgId, s)
                _message.value = "demo_data_loaded"
                _employees.value = repo.loadEmployees(profile.orgId)
            }
        }
    }

    fun clearMessage() { _message.value = null }
}

// ---------------------------------------------------------------------------
// Simple factory (no DI framework — keeps the app light)
// ---------------------------------------------------------------------------

class ViewModelFactory(
    private val repo: FirebaseRepo,
    private val sync: SyncManager,
    private val prefs: Prefs,
    @Suppress("UNUSED_PARAMETER") private val db: AppDatabase
) {
    fun session() = SessionViewModel(repo, prefs)
    fun home() = HomeViewModel(repo, sync)
    fun punch() = PunchViewModel(repo, sync)
    fun autoScan() = AutoScanViewModel(repo, sync)
    fun requests() = RequestsViewModel(repo)
    fun report() = ReportViewModel(repo)
    fun admin() = AdminViewModel(repo)
}
