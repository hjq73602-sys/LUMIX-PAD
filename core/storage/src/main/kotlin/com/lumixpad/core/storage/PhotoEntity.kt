package com.lumixpad.core.storage

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "photos",
    indices = [Index(value = ["dedupKey"], unique = true)]
)
data class PhotoEntity(
    @PrimaryKey val id: String,
    val dedupKey: String,
    val baseName: String,
    val rawFileName: String?,
    val jpegFileName: String?,
    val localRawPath: String?,
    val localJpegPath: String?,
    val formatName: String,
    val totalSizeBytes: Long,
    val capturedAtEpochMs: Long,
    val exifSummary: String,
    val rating: Int = 0,
    val isEdited: Boolean = false,
    val cachedSkinMaskPath: String? = null
)

@Dao
interface PhotoDao {
    @Query("SELECT * FROM photos ORDER BY capturedAtEpochMs DESC")
    fun observeAll(): Flow<List<PhotoEntity>>

    @Query("SELECT dedupKey FROM photos")
    suspend fun getAllDedupKeys(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PhotoEntity)

    @Query("UPDATE photos SET rating = :rating WHERE id = :id")
    suspend fun updateRating(id: String, rating: Int)

    @Query("UPDATE photos SET isEdited = :edited WHERE id = :id")
    suspend fun updateEdited(id: String, edited: Boolean)

    @Query("UPDATE photos SET cachedSkinMaskPath = :maskPath WHERE id = :id")
    suspend fun updateCachedMask(id: String, maskPath: String?)
}

@Database(entities = [PhotoEntity::class], version = 1, exportSchema = false)
abstract class LumixDatabase : RoomDatabase() {
    abstract fun photoDao(): PhotoDao
}
