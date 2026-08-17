package com.swara.ai.domain.travel

import kotlinx.coroutines.flow.Flow

// ─────────────────────────────────────────────────────────────────────────────
// Phase 40 — Travel domain models & repository interface
// ─────────────────────────────────────────────────────────────────────────────

data class TripPlan(
    val id: String,
    val destination: String,
    val startDate: String,
    val endDate: String,
    val itinerary: List<ItineraryDay>,
    val packingList: List<PackingItem>,
    val notes: String,
    val budgetUsd: Double,
    val createdAt: Long
)

data class ItineraryDay(
    val day: Int,
    val date: String,
    val activities: List<String>
)

data class PackingItem(
    val name: String,
    val packed: Boolean = false
)

data class Expense(
    val id: String,
    val tripId: String?,
    val title: String,
    val amount: Double,
    val currency: String,
    val category: String,
    val date: String,
    val notes: String,
    val createdAt: Long
)

interface TravelRepository {
    suspend fun createTripPlan(
        destination: String, startDate: String, endDate: String,
        itinerary: List<ItineraryDay>, packingList: List<PackingItem>,
        budgetUsd: Double, notes: String
    ): String

    fun getAllTrips(): Flow<List<TripPlan>>
    suspend fun getTripById(id: String): TripPlan?
    suspend fun updatePackingItem(tripId: String, itemName: String, packed: Boolean)
    suspend fun deleteTrip(id: String)

    suspend fun addExpense(
        title: String, amount: Double, currency: String,
        category: String, date: String, notes: String, tripId: String? = null
    ): String

    fun getAllExpenses(): Flow<List<Expense>>
    fun getExpensesForTrip(tripId: String): Flow<List<Expense>>
    suspend fun getTotalSpentOnTrip(tripId: String): Double
    suspend fun deleteExpense(id: String)
}
