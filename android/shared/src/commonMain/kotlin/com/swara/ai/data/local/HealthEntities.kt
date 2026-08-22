package com.swara.ai.data.local

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.util.UUID

// ─────────────────────────────────────────────────────────────────────────────
// Phase 39 — Health & Fitness Room Entity + DAO
// ─────────────────────────────────────────────────────────────────────────────

/** Tracks daily habits (water, workout, meditation, etc.). */
@Entity(tableName = "habits")
data class HabitEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "description") val description: String = "",
    @ColumnInfo(name = "category") val category: String = "general",  // water | workout | sleep | meditation | custom
    @ColumnInfo(name = "target_per_day") val targetPerDay: Int = 1,
    @ColumnInfo(name = "current_streak") val currentStreak: Int = 0,
    @ColumnInfo(name = "best_streak") val bestStreak: Int = 0,
    @ColumnInfo(name = "completions_json") val completionsJson: String = "[]", // list of epoch-day strings
    @ColumnInfo(name = "reminder_time") val reminderTime: String? = null,       // "HH:mm" or null
    @ColumnInfo(name = "active") val active: Boolean = true,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis()
)

@Dao
interface HabitDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(habit: HabitEntity)

    @Update
    suspend fun update(habit: HabitEntity)

    @Query("SELECT * FROM habits WHERE active = 1 ORDER BY created_at ASC")
    fun getActiveHabits(): Flow<List<HabitEntity>>

    @Query("SELECT * FROM habits ORDER BY created_at ASC")
    fun getAllHabits(): Flow<List<HabitEntity>>

    @Query("SELECT * FROM habits WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): HabitEntity?

    @Query("UPDATE habits SET active = 0 WHERE id = :id")
    suspend fun archive(id: String)

    @Query("DELETE FROM habits WHERE id = :id")
    suspend fun delete(id: String)
}
