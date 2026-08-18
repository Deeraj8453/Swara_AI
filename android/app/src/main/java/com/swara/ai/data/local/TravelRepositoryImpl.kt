package com.swara.ai.data.local

import com.swara.ai.domain.travel.Expense
import com.swara.ai.domain.travel.ItineraryDay
import com.swara.ai.domain.travel.PackingItem
import com.swara.ai.domain.travel.TravelRepository
import com.swara.ai.domain.travel.TripPlan
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 40 — Room-backed implementation of [TravelRepository].
 *
 * Complex nested data (itinerary, packing list) is serialised to JSON
 * stored in a single column — simpler than junction tables for data that
 * is always read in its entirety.
 */
@Singleton
class TravelRepositoryImpl @Inject constructor(
    private val db: SwaraDatabase
) : TravelRepository {

    // ── Trip Plans ─────────────────────────────────────────────────────────────

    override suspend fun createTripPlan(
        destination: String, startDate: String, endDate: String,
        itinerary: List<ItineraryDay>, packingList: List<PackingItem>,
        budgetUsd: Double, notes: String
    ): String {
        val id = UUID.randomUUID().toString()
        db.tripPlanDao().insert(
            TripPlanEntity(
                id = id,
                destination = destination,
                startDate = startDate,
                endDate = endDate,
                itineraryJson = itinerary.toItineraryJson(),
                packingListJson = packingList.toPackingListJson(),
                budgetUsd = budgetUsd,
                notes = notes
            )
        )
        return id
    }

    override fun getAllTrips(): Flow<List<TripPlan>> =
        db.tripPlanDao().getAllTrips().map { list -> list.map { it.toDomain() } }

    override suspend fun getTripById(id: String): TripPlan? =
        db.tripPlanDao().getById(id)?.toDomain()

    override suspend fun updatePackingItem(tripId: String, itemName: String, packed: Boolean) {
        val trip = db.tripPlanDao().getById(tripId) ?: return
        val arr = JSONArray(trip.packingListJson)
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            if (obj.getString("name") == itemName) {
                obj.put("packed", packed)
                break
            }
        }
        db.tripPlanDao().update(trip.copy(packingListJson = arr.toString()))
    }

    override suspend fun deleteTrip(id: String) = db.tripPlanDao().delete(id)

    // ── Expenses ───────────────────────────────────────────────────────────────

    override suspend fun addExpense(
        title: String, amount: Double, currency: String,
        category: String, date: String, notes: String, tripId: String?
    ): String {
        val id = UUID.randomUUID().toString()
        db.expenseDao().insert(
            ExpenseEntity(
                id = id, tripId = tripId, title = title, amount = amount,
                currency = currency, category = category, date = date, notes = notes
            )
        )
        return id
    }

    override fun getAllExpenses(): Flow<List<Expense>> =
        db.expenseDao().getAllExpenses().map { list -> list.map { it.toDomain() } }

    override fun getExpensesForTrip(tripId: String): Flow<List<Expense>> =
        db.expenseDao().getExpensesForTrip(tripId).map { list -> list.map { it.toDomain() } }

    override suspend fun getTotalSpentOnTrip(tripId: String): Double =
        db.expenseDao().getTotalForTrip(tripId) ?: 0.0

    override suspend fun deleteExpense(id: String) = db.expenseDao().delete(id)

    // ── Mapping helpers ────────────────────────────────────────────────────────

    private fun TripPlanEntity.toDomain(): TripPlan = TripPlan(
        id = id, destination = destination,
        startDate = startDate, endDate = endDate,
        itinerary = parseItinerary(itineraryJson),
        packingList = parsePackingList(packingListJson),
        notes = notes, budgetUsd = budgetUsd, createdAt = createdAt
    )

    private fun ExpenseEntity.toDomain(): Expense = Expense(
        id = id, tripId = tripId, title = title, amount = amount,
        currency = currency, category = category, date = date,
        notes = notes, createdAt = createdAt
    )

    private fun List<ItineraryDay>.toItineraryJson(): String {
        val arr = JSONArray()
        forEach { day ->
            arr.put(JSONObject().apply {
                put("day", day.day)
                put("date", day.date)
                put("activities", JSONArray(day.activities))
            })
        }
        return arr.toString()
    }

    private fun List<PackingItem>.toPackingListJson(): String {
        val arr = JSONArray()
        forEach { item ->
            arr.put(JSONObject().apply {
                put("name", item.name)
                put("packed", item.packed)
            })
        }
        return arr.toString()
    }

    private fun parseItinerary(json: String): List<ItineraryDay> {
        val arr = JSONArray(json)
        return (0 until arr.length()).map { i ->
            val obj = arr.getJSONObject(i)
            val acts = obj.getJSONArray("activities")
            ItineraryDay(
                day = obj.getInt("day"),
                date = obj.getString("date"),
                activities = (0 until acts.length()).map { acts.getString(it) }
            )
        }
    }

    private fun parsePackingList(json: String): List<PackingItem> {
        val arr = JSONArray(json)
        return (0 until arr.length()).map { i ->
            val obj = arr.getJSONObject(i)
            PackingItem(name = obj.getString("name"), packed = obj.getBoolean("packed"))
        }
    }
}
