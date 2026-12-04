package com.smartattendance.app.data

import com.smartattendance.app.data.local.AppDatabase
import com.smartattendance.app.data.local.PendingPunch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * Offline punch queue. A punch taken without internet is stored in Room
 * (with its selfie file) and uploaded as soon as the network is back.
 * The queue is never cleared except by a confirmed Firestore write.
 */
class SyncManager(
    private val db: AppDatabase,
    private val repo: FirebaseRepo
) {
    private val _pendingCount = MutableStateFlow(0)
    val pendingCount: StateFlow<Int> = _pendingCount

    suspend fun refreshCount() {
        _pendingCount.value = db.pendingPunchDao().count()
    }

    suspend fun enqueue(punch: Punch, selfieFile: File?) {
        db.pendingPunchDao().insert(
            PendingPunch(
                id = punch.id,
                orgId = punch.orgId,
                uid = punch.uid,
                employeeId = punch.employeeId,
                employeeName = punch.employeeName,
                date = punch.date,
                type = punch.type.name,
                timestampMs = punch.timestampMs,
                lat = punch.lat,
                lng = punch.lng,
                distanceFromOfficeM = punch.distanceFromOfficeM,
                selfieLocalPath = selfieFile?.absolutePath ?: "",
                faceDetected = punch.faceDetected,
                faceMatchScore = punch.faceMatchScore,
                createdAtMs = System.currentTimeMillis()
            )
        )
        refreshCount()
    }

    /** Upload every queued punch. Returns how many synced. */
    suspend fun syncPending(): Int {
        val pending = db.pendingPunchDao().getAll()
        var synced = 0
        for (p in pending) {
            try {
                var selfieUrl = ""
                val file = File(p.selfieLocalPath)
                if (file.exists()) {
                    selfieUrl = repo.uploadSelfie(p.orgId, p.uid, p.id, file)
                }
                repo.savePunch(
                    Punch(
                        id = p.id, orgId = p.orgId, uid = p.uid,
                        employeeId = p.employeeId, employeeName = p.employeeName,
                        date = p.date, type = PunchType.valueOf(p.type),
                        timestampMs = p.timestampMs, lat = p.lat, lng = p.lng,
                        distanceFromOfficeM = p.distanceFromOfficeM,
                        selfieUrl = selfieUrl, faceDetected = p.faceDetected,
                        faceMatchScore = p.faceMatchScore, synced = true
                    )
                )
                db.pendingPunchDao().delete(p.id)
                if (file.exists()) file.delete()
                synced++
            } catch (_: Exception) {
                // Stop at the first failure; the rest stays queued for next time.
                break
            }
        }
        refreshCount()
        return synced
    }
}
