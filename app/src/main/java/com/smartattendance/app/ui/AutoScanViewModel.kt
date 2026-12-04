package com.smartattendance.app.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.smartattendance.app.R
import com.smartattendance.app.data.Employee
import com.smartattendance.app.data.FirebaseRepo
import com.smartattendance.app.data.OrgSettings
import com.smartattendance.app.data.Punch
import com.smartattendance.app.data.PunchType
import com.smartattendance.app.data.Shift
import com.smartattendance.app.data.SyncManager
import com.smartattendance.app.data.UserProfile
import com.smartattendance.app.domain.FaceMatcher
import com.smartattendance.app.domain.distanceMetres
import com.smartattendance.app.domain.insideGeofence
import com.smartattendance.app.domain.isLate
import com.smartattendance.app.domain.minutesOfDay
import com.smartattendance.app.ui.screens.loadEnrolledPhoto
import com.smartattendance.app.util.LocationHelper
import com.smartattendance.app.util.formatTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/** What the last auto-scan produced (shown big on screen for a few seconds). */
enum class AutoScanResultKind { IN, OUT, ALREADY_DONE, COOLDOWN, NOT_RECOGNIZED }

sealed interface AutoScanUiState {
    /** Loading staff photos and building the enrolled face cache. */
    data object Loading : AutoScanUiState

    /** Getting the kiosk location for the geofence check. */
    data object GettingLocation : AutoScanUiState

    /** Camera is scanning. Location is captured once when scanning starts —
     *  the kiosk device stays at the office, so the geofence is checked here. */
    data class Scanning(
        val lat: Double,
        val lng: Double,
        val distanceFromOfficeM: Double,
        val inside: Boolean
    ) : AutoScanUiState

    /** A scan just finished. Shown big, then the screen resumes scanning. */
    data class Result(
        val employeeName: String?,
        val kind: AutoScanResultKind,
        val timeMs: Long,
        val offline: Boolean = false
    ) : AutoScanUiState

    data class Error(val message: String) : AutoScanUiState
}

/**
 * Auto face-scan punch (kiosk mode): the front camera stays on, and when a
 * face matches an enrolled employee the punch is marked automatically —
 * IN if the employee has no check-in today, OUT otherwise.
 *
 * Reuses the manual punch path end to end: the same on-device landmark
 * matcher ([FaceMatcher]), the same geofence check, the same selfie upload
 * ([FirebaseRepo.uploadSelfie]) and the same offline Room queue
 * ([SyncManager.enqueue]). Only the trigger differs (camera frame instead
 * of a button tap), and the punch is recorded under the MATCHED employee,
 * not under whoever is signed in on the kiosk device.
 */
class AutoScanViewModel(
    private val repo: FirebaseRepo,
    private val sync: SyncManager
) : ViewModel() {

    private val _state = MutableStateFlow<AutoScanUiState>(AutoScanUiState.Loading)
    val state: StateFlow<AutoScanUiState> = _state.asStateFlow()

    /** Enrolled staff with a usable face vector, built once per start. */
    private var enrolled: List<Pair<Employee, FloatArray>> = emptyList()
    private var shifts: List<Shift> = emptyList()
    private var orgId: String = ""
    private var settings: OrgSettings? = null

    /** Today's punch state per employee uid (one loadTodayPunches at start). */
    private val todayIn = mutableMapOf<String, Long>()
    private val todayOut = mutableMapOf<String, Long>()
    private val lastPunchMs = mutableMapOf<String, Long>()

    /** True while one frame is being matched/saved; the camera thread gates on it. */
    private val processing = AtomicBoolean(false)

    private var lastUnknownNotifiedMs = 0L

    private var scanLat = 0.0
    private var scanLng = 0.0
    private var scanDistance = 0.0
    private var scanInside = false

    companion object {
        /** One employee is not punched twice within this window. */
        private const val COOLDOWN_MS = 5 * 60 * 1000L

        /** Unrecognised-face admin alerts are throttled to at most one a minute. */
        private const val UNKNOWN_NOTIFY_COOLDOWN_MS = 60 * 1000L
    }

    fun start(context: Context, profile: UserProfile, settings: OrgSettings, shifts: List<Shift>) {
        orgId = profile.orgId
        this.settings = settings
        this.shifts = shifts
        viewModelScope.launch {
            _state.value = AutoScanUiState.Loading
            todayIn.clear()
            todayOut.clear()
            lastPunchMs.clear()
            // Build the enrolled face cache once: one feature vector per staff photo.
            // Staff without a photo (or whose photo has no detectable face) simply
            // cannot be auto-matched and must use manual check-in.
            val emps = runCatching { repo.loadEmployees(profile.orgId) }.getOrDefault(emptyList())
                .filter { it.active && it.photoUrl.isNotBlank() }
            val vectors = ArrayList<Pair<Employee, FloatArray>>()
            for (emp in emps) {
                val photo = loadEnrolledPhoto(emp.photoUrl)
                if (photo != null) {
                    val vec = runCatching { FaceMatcher.featureVector(context, photo) }.getOrNull()
                    if (vec != null) vectors += emp to vec
                }
            }
            enrolled = vectors
            // Today's punches for the whole org, in one call — drives the
            // IN/OUT decision and the cooldown, even across app restarts.
            runCatching { repo.loadTodayPunches(profile.orgId, LocalDate.now().toString()) }
                .onSuccess { punches ->
                    for (p in punches) {
                        if (p.type == PunchType.IN) todayIn[p.uid] = p.timestampMs
                        else todayOut[p.uid] = p.timestampMs
                        lastPunchMs[p.uid] = maxOf(lastPunchMs[p.uid] ?: 0L, p.timestampMs)
                    }
                }
            _state.value = AutoScanUiState.GettingLocation
            val loc = LocationHelper.currentLocation(context)
            if (loc == null) {
                _state.value = AutoScanUiState.Error("location_unavailable")
                return@launch
            }
            val distance = if (settings.officeLat != null && settings.officeLng != null) {
                distanceMetres(loc.lat, loc.lng, settings.officeLat, settings.officeLng)
            } else 0.0
            scanLat = loc.lat
            scanLng = loc.lng
            scanDistance = distance
            scanInside = insideGeofence(
                loc.lat, loc.lng, settings.officeLat, settings.officeLng,
                settings.geofenceRadiusM
            )
            _state.value = AutoScanUiState.Scanning(scanLat, scanLng, scanDistance, scanInside)
        }
    }

    /** True when a frame may be analysed (camera thread calls this first, so
     *  frames are dropped cheaply while a result is showing or a punch saves). */
    fun canAnalyze(): Boolean {
        val s = _state.value
        return s is AutoScanUiState.Scanning && s.inside && !processing.get()
    }

    /** One camera frame in which the cheap on-frame detector found a face.
     *  The bitmap is owned by this call and recycled when processing ends. */
    fun onFaceFrame(context: Context, bitmap: Bitmap) {
        if (!processing.compareAndSet(false, true)) {
            bitmap.recycle()
            return
        }
        viewModelScope.launch {
            try {
                processFrame(context, bitmap)
            } finally {
                runCatching { bitmap.recycle() }
                processing.set(false)
            }
        }
    }

    private suspend fun processFrame(context: Context, bitmap: Bitmap) {
        val s = _state.value
        if (s !is AutoScanUiState.Scanning || !s.inside) return
        val frameVec = FaceMatcher.featureVector(context, bitmap) ?: return
        var bestEmp: Employee? = null
        var bestScore = 0f
        for ((emp, vec) in enrolled) {
            val score = FaceMatcher.similarity(frameVec, vec)
            if (score > bestScore) {
                bestScore = score
                bestEmp = emp
            }
        }
        if (bestEmp == null || bestScore < FaceMatcher.MATCH_THRESHOLD) {
            notifyUnknownOnce(context)
            _state.value = AutoScanUiState.Result(
                null, AutoScanResultKind.NOT_RECOGNIZED, System.currentTimeMillis()
            )
            return
        }
        val emp = bestEmp
        val now = System.currentTimeMillis()
        val last = lastPunchMs[emp.uid] ?: 0L
        if (now - last < COOLDOWN_MS) {
            _state.value = AutoScanUiState.Result(emp.name, AutoScanResultKind.COOLDOWN, now)
            return
        }
        val hasIn = todayIn.containsKey(emp.uid)
        val hasOut = todayOut.containsKey(emp.uid)
        if (hasIn && hasOut) {
            _state.value = AutoScanUiState.Result(emp.name, AutoScanResultKind.ALREADY_DONE, now)
            return
        }
        val type = if (!hasIn) PunchType.IN else PunchType.OUT
        saveAutoPunch(context, emp, type, bitmap, bestScore, now)
    }

    /** Same save path as the manual punch: selfie upload, then the punch
     *  record (with the match score, for admin review); offline it queues
     *  in Room exactly like a manual punch. */
    private suspend fun saveAutoPunch(
        context: Context,
        emp: Employee,
        type: PunchType,
        bitmap: Bitmap,
        score: Float,
        now: Long
    ) {
        val punchId = UUID.randomUUID().toString()
        val file = File(context.cacheDir, "autoscan_$punchId.jpg")
        runCatching {
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
        }
        val punch = Punch(
            id = punchId, orgId = orgId, uid = emp.uid,
            employeeId = emp.employeeId, employeeName = emp.name,
            date = LocalDate.now().toString(), type = type,
            timestampMs = now, lat = scanLat, lng = scanLng,
            distanceFromOfficeM = scanDistance,
            faceDetected = true, faceMatchScore = score, synced = false
        )
        var offline = false
        runCatching {
            val selfieUrl = repo.uploadSelfie(orgId, emp.uid, punch.id, file)
            repo.savePunch(punch.copy(selfieUrl = selfieUrl, synced = true))
            if (type == PunchType.IN) {
                val shift = shifts.firstOrNull { it.id == emp.shiftId } ?: shifts.firstOrNull()
                val st = settings
                if (shift != null && st != null &&
                    isLate(minutesOfDay(LocalTime.now()), shift.startMinutes, st.lateGraceMinutes)
                ) {
                    repo.addNotification(orgId, "admin", "Late check-in", "${emp.name} checked in late")
                }
            }
        }.onFailure {
            sync.enqueue(punch, file)
            offline = true
        }
        if (type == PunchType.IN) todayIn[emp.uid] = now else todayOut[emp.uid] = now
        lastPunchMs[emp.uid] = now
        _state.value = AutoScanUiState.Result(
            emp.name,
            if (type == PunchType.IN) AutoScanResultKind.IN else AutoScanResultKind.OUT,
            now, offline
        )
    }

    /** Unrecognised faces are recorded for admin review as an admin
     *  notification — the same channel the manual flow uses for alerts. */
    private suspend fun notifyUnknownOnce(context: Context) {
        val now = System.currentTimeMillis()
        if (now - lastUnknownNotifiedMs < UNKNOWN_NOTIFY_COOLDOWN_MS) return
        lastUnknownNotifiedMs = now
        runCatching {
            repo.addNotification(
                orgId, "admin",
                context.getString(R.string.auto_scan_unknown_title),
                context.getString(R.string.auto_scan_unknown_body, formatTime(now))
            )
        }
    }

    /** Dismiss the result card and resume scanning. */
    fun resume() {
        if (_state.value is AutoScanUiState.Result) {
            _state.value = AutoScanUiState.Scanning(scanLat, scanLng, scanDistance, scanInside)
        }
    }

    fun reset() {
        _state.value = AutoScanUiState.Loading
    }
}
