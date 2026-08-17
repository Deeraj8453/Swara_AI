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
// Phase 40 — Travel Assistant Room entities + DAOs
// ─────────────────────────────────────────────────────────────────────────────

@Entity(tableName = "trip_plans")
data class TripPlanEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    @ColumnInfo(name = "destination") val destination: String,
    @ColumnInfo(name = "start_date") val startDate: String,      // ISO-8601 date "YYYY-MM-DD"
    @ColumnInfo(name = "end_date") val endDate: String,
    @ColumnInfo(name = "itinerary_json") val itineraryJson: String = "[]",
    @ColumnInfo(name = "packing_list_json") val packingListJson: String = "[]",
    @ColumnInfo(name = "notes") val notes: String = "",
    @ColumnInfo(name = "budget_usd") val budgetUsd: Double = 0.0,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "expenses")
data class ExpenseEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    @ColumnInfo(name = "trip_id") val tripId: String? = null,     // null = general expense
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "amount") val amount: Double,
    @ColumnInfo(name = "currency") val currency: String = "USD",
    @ColumnInfo(name = "category") val category: String = "other", // food | transport | hotel | activity | other
    @ColumnInfo(name = "date") val date: String,                   // ISO-8601
    @ColumnInfo(name = "notes") val notes: String = "",
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis()
)

@Dao
interface TripPlanDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(trip: TripPlanEntity)

    @Update
    suspend fun update(trip: TripPlanEntity)

    @Query("SELECT * FROM trip_plans ORDER BY start_date DESC")
    fun getAllTrips(): Flow<List<TripPlanEntity>>

    @Query("SELECT * FROM trip_plans WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): TripPlanEntity?

    @Query("DELETE FROM trip_plans WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface ExpenseDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(expense: ExpenseEntity)

    @Update
    suspend fun update(expense: ExpenseEntity)

    @Query("SELECT * FROM expenses ORDER BY date DESC")
    fun getAllExpenses(): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses WHERE trip_id = :tripId ORDER BY date DESC")
    fun getExpensesForTrip(tripId: String): Flow<List<ExpenseEntity>>

    @Query("SELECT SUM(amount) FROM expenses WHERE trip_id = :tripId")
    suspend fun getTotalForTrip(tripId: String): Double?

    @Query("DELETE FROM expenses WHERE id = :id")
    suspend fun delete(id: String)
}
