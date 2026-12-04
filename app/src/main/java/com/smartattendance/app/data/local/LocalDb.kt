package com.smartattendance.app.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase

/**
 * A punch saved while offline. The selfie is stored as a local file path
 * (cache dir) until the punch syncs; the file is deleted after a successful
 * upload. Nothing is ever lost: a punch stays in this queue until Firestore
 * confirms it.
 */
@Entity(tableName = "pending_punches")
data class PendingPunch(
    @PrimaryKey val id: String,
    val orgId: String,
    val uid: String,
    val employeeId: String,
    val employeeName: String,
    val date: String,
    val type: String, // "IN" / "OUT"
    val timestampMs: Long,
    val lat: Double,
    val lng: Double,
    val distanceFromOfficeM: Double,
    val selfieLocalPath: String,
    val faceDetected: Boolean,
    val faceMatchScore: Float,
    val createdAtMs: Long
)

@Dao
interface PendingPunchDao {
    @Insert
    suspend fun insert(punch: PendingPunch)

    @Query("SELECT * FROM pending_punches ORDER BY timestampMs ASC")
    suspend fun getAll(): List<PendingPunch>

    @Query("SELECT COUNT(*) FROM pending_punches")
    suspend fun count(): Int

    @Query("DELETE FROM pending_punches WHERE id = :id")
    suspend fun delete(id: String)
}

@Database(entities = [PendingPunch::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun pendingPunchDao(): PendingPunchDao
}
