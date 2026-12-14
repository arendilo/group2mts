package com.example.group2mts.data

import com.example.group2mts.service.Coordinates
import com.example.group2mts.service.GoalCalculator
import com.example.group2mts.service.WeatherService
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class HydrationRepository {
    private val db = SupabaseProvider.client
    private val uid get() = db.auth.currentUserOrNull()?.id
        ?: error("Not signed in")

    // Profile
    suspend fun getProfile(): Profile =
        db.from("profiles").select { filter { eq("id", uid) } }.decodeSingle()

    suspend fun updateProfile(block: io.github.jan.supabase.postgrest.query.PostgrestUpdate.() -> Unit) =
        db.from("profiles").update(block) { filter { eq("id", uid) } }

    // Beverages
    suspend fun getBeverages(): List<Beverage> =
        db.from("beverages").select {
            filter { eq("user_id", uid) }
            order("created_at", Order.ASCENDING)
        }.decodeList()

    /** The account's drinks. A brand-new account with none gets the six starter drinks first. */
    suspend fun getOrSeedBeverages(): List<Beverage> {
        val existing = getBeverages()
        if (existing.isNotEmpty()) return existing
        STARTER_BEVERAGES.forEach { addBeverage(it) }
        return getBeverages()
    }

    suspend fun addBeverage(b: Beverage) {
        db.from("beverages").insert(b.copy(userId = uid))
    }

    suspend fun deleteBeverage(id: String) {
        db.from("beverages").delete { filter { eq("id", id) } }
    }

    /**
     * Removes a drink without touching history. Logs keep their own copy of the name,
     * colour and amount, so they are detached first. That way a cascading foreign key
     * can't take them along. Every step is read back, because a blocked write returns
     * success with zero rows.
     */
    suspend fun removeBeverage(id: String) {
        db.from("drink_logs").update(buildJsonObject { put("beverage_id", JsonNull) }) {
            filter { eq("beverage_id", id) }
        }
        val stillLinked = db.from("drink_logs").select {
            filter { eq("beverage_id", id) }
            limit(1)
        }.decodeList<DrinkLog>()
        if (stillLinked.isNotEmpty()) {
            error("Not removed: the logs could not be detached (check the drink_logs UPDATE policy)")
        }

        deleteBeverage(id)
        if (getBeverages().any { it.id == id }) {
            error("Not removed: the database ignored the delete (check the beverages DELETE policy)")
        }
    }

    suspend fun updateBeverage(
        id: String,
        block: io.github.jan.supabase.postgrest.query.PostgrestUpdate.() -> Unit
    ) = db.from("beverages").update(block) { filter { eq("id", id) } }

    // Drink logs
    suspend fun logDrink(
        name: String, category: String, colorHex: String,
        consumedMl: Int, beverageId: String? = null,
        loggedDate: String = java.time.LocalDate.now().toString(),   // tanggal lokal
        loggedAt: String? = null                                      // ISO instant; null = now()
    ) {
        db.from("drink_logs").insert(
            DrinkLog(
                userId = uid, beverageId = beverageId, drinkName = name,
                category = category, colorHex = colorHex, consumedMl = consumedMl,
                hydrationFactorPct = 100, creditedMl = consumedMl,   // kolom lama, selalu 1:1
                loggedDate = loggedDate, loggedAt = loggedAt
            )
        )
    }

    /** Deletes one log. Read back, because a blocked delete returns success with zero rows. */
    suspend fun deleteLog(id: String) {
        db.from("drink_logs").delete { filter { eq("id", id); eq("user_id", uid) } }
        val left = db.from("drink_logs").select { filter { eq("id", id) } }.decodeList<DrinkLog>()
        if (left.isNotEmpty()) error("Not deleted: the database ignored the delete (check the drink_logs DELETE policy)")
    }

    suspend fun getLogsForDate(date: String): List<DrinkLog> =
        db.from("drink_logs").select {
            filter { eq("user_id", uid); eq("logged_date", date) }
            order("logged_at", Order.DESCENDING)
        }.decodeList()

    // Daily target
    suspend fun upsertTodayTarget(t: DailyTarget) {
        db.from("daily_hydration_targets").upsert(t) {
            onConflict = "user_id,target_date"
        }
    }

    suspend fun getTarget(date: String): DailyTarget? =
        db.from("daily_hydration_targets").select {
            filter { eq("user_id", uid); eq("target_date", date) }
        }.decodeSingleOrNull()

    suspend fun ensureTodayTarget(
        profile: Profile? = null,
        forceRecalc: Boolean = false,
        locate: suspend () -> Coordinates? = { null }
    ): DailyTarget {
        val today = java.time.LocalDate.now().toString()
        val existing = getTarget(today)
        val weatherMissing = existing?.weatherTempC == null

        if (existing != null && !forceRecalc && !weatherMissing) return existing

        var temp = existing?.weatherTempC
        var humidity = existing?.weatherHumidityPct
        var condition = existing?.weatherCondition

        if (weatherMissing) {
            val coords = locate()
            val forecast = if (coords != null) {
                WeatherService.fetchTodayForecast(coords.latitude, coords.longitude)
            } else {
                WeatherService.fetchTodayForecast()
            }
            forecast?.let {
                temp = it.tempC
                humidity = it.humidityPct
                condition = it.condition
            }
        }

        if (existing != null && !forceRecalc && temp == null) return existing

        val target = GoalCalculator.build(
            p = profile ?: getProfile(),
            date = today,
            environmentType = existing?.environmentType ?: "outdoor",
            tempC = temp,
            humidityPct = humidity,
            condition = condition
        )
        upsertTodayTarget(target)
        return target
    }

    suspend fun getLogsBetween(startDate: String, endDate: String): List<DrinkLog> =
        db.from("drink_logs").select {
            filter {
                eq("user_id", uid)
                gte("logged_date", startDate)
                lte("logged_date", endDate)
            }
            order("logged_at", Order.ASCENDING)
        }.decodeList()

    suspend fun getTargetsBetween(startDate: String, endDate: String): List<DailyTarget> =
        db.from("daily_hydration_targets").select {
            filter {
                eq("user_id", uid)
                gte("target_date", startDate)
                lte("target_date", endDate)
            }
            order("target_date", Order.ASCENDING)
        }.decodeList()

    // Streak RPC
    suspend fun getStreakStats(): StreakStats =
        db.postgrest.rpc(
            "get_streak_stats",
            buildJsonObject {
                put("p_user_id", uid)
                put("p_today", java.time.LocalDate.now().toString())
            }
        ).decodeList<StreakStats>().firstOrNull() ?: StreakStats()
}

private val STARTER_BEVERAGES = listOf(
    Beverage(userId = "", name = "Water", subtitle = "Your everyday essential", category = "Water",
        iconKey = "glass", colorHex = "#5EC6EC", isDefault = true),
    Beverage(userId = "", name = "Green tea", subtitle = "Light & soothing", category = "Tea",
        iconKey = "mug", colorHex = "#88CA95", isDefault = true),
    Beverage(userId = "", name = "Coffee", subtitle = "Morning boost", category = "Coffee",
        iconKey = "mug", colorHex = "#A88467", isDefault = true),
    Beverage(userId = "", name = "Juice", subtitle = "Fruity refreshment", category = "Juice",
        iconKey = "glass", colorHex = "#F6B669", isDefault = true),
    Beverage(userId = "", name = "Milk", subtitle = "Creamy & nourishing", category = "Milk",
        iconKey = "bottle", colorHex = "#F0EDE6", isDefault = true),
    Beverage(userId = "", name = "Soda", subtitle = "Fizzy treat", category = "Soda",
        iconKey = "cup", colorHex = "#EE9CAF", isDefault = true)
)
