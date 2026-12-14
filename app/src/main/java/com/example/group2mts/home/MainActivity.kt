package com.example.group2mts.home

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.Manifest
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import com.example.group2mts.drink.BeverageIcons
import com.example.group2mts.common.BottomNav
import com.example.group2mts.drink.DrinkShelfActivity
import com.example.group2mts.history.HistoryActivity
import com.example.group2mts.drink.LogDrinkActivity
import com.example.group2mts.profile.ProfileActivity
import com.example.group2mts.R
import com.example.group2mts.service.ReminderScheduler
import com.example.group2mts.common.RemoveBeverageDialog
import com.example.group2mts.auth.WelcomeActivity
import com.example.group2mts.data.DailyTarget
import com.example.group2mts.data.DrinkLog
import com.example.group2mts.data.HydrationRepository
import com.example.group2mts.service.LocationHelper
import com.example.group2mts.data.Profile
import com.example.group2mts.data.StreakStats
import com.example.group2mts.data.SupabaseProvider
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.jan.supabase.auth.auth
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt


// One "sip" the user logged. consumedMl = volume yang diminum (dan dihitung ke target)
data class DrinkRecord(
    val id: String?,          // the row id in the database, needed to delete it
    val name: String,
    val colorHex: String,
    val consumedMl: Int,
    val time: LocalTime
)
class MainActivity : AppCompatActivity() {

    private val repo = HydrationRepository()
    private var dailyGoalMl = 2000
    private var records: List<DrinkRecord> = emptyList()
    private var isFirstResume = true

    private var logsLoaded = false

    private val timeFormat = DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH)

    private var loadJob: Job? = null

    private val locationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
            loadToday()
        }
    private lateinit var chips: Map<MaterialButton, Int>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        BottomNav.setActive(this, R.id.navHome)

        // Keep content out from under the status bar, and push the nav bar above the gesture bar.
        val navBar = findViewById<View>(R.id.navBar)
        val navBarBasePadding = navBar.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, 0)
            navBar.updatePadding(bottom = navBarBasePadding + systemBars.bottom)
            insets
        }

        // Header date, e.g. "SUNDAY, NOVEMBER 15"
        findViewById<TextView>(R.id.tvDate).text = LocalDate.now()
            .format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.ENGLISH))
            .uppercase()

        // Chips: tapping one just remembers the amount and re-colors the row.
        chips = mapOf(
            findViewById<MaterialButton>(R.id.chip100) to 100,
            findViewById<MaterialButton>(R.id.chip200) to 200,
            findViewById<MaterialButton>(R.id.chip350) to 350,
            findViewById<MaterialButton>(R.id.chip500) to 500,
        )
        chips.forEach { (button, ml) ->
            button.setOnClickListener {
                quickLogWater(button, ml)
            }
        }

        // The round "+" button logs a new drink using the selected amount.
//        val fab = findViewById<View>(R.id.fabAdd)
//        fab.setOnClickListener {
//            fab.isEnabled = false
//            lifecycleScope.launch {
//                try {
//                    repo.logDrink("Water", "Water", "#5EC6EC", selectedMl, 100)
//                    reloadLogs()
//                } catch (e: Exception) {
//                    toast(e.message ?: "Failed to save drink")
//                } finally {
//                    fab.isEnabled = true
//                }
//            }
//        }
        findViewById<View>(R.id.fabAdd).setOnClickListener {
            startActivity(Intent(this, LogDrinkActivity::class.java))
        }

        // Bottom Navigation
        findViewById<View>(R.id.navHistory).setOnClickListener {
            startActivity(Intent(this, HistoryActivity::class.java))
        }
        findViewById<View>(R.id.navShelf).setOnClickListener {
            startActivity(Intent(this, DrinkShelfActivity::class.java))
        }
        findViewById<View>(R.id.navProfile).setOnClickListener {
            startActivity(Intent(this, ProfileActivity::class.java))
        }

        render()
        startWithLocation()

    }

    private fun startWithLocation() {
        if (LocationHelper.hasPermission(this) || LocationHelper.alreadyAsked(this)) {
            loadToday()
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Local weather")
            .setMessage(
                "Gluggo uses your approximate location to check today's weather and adjust your water goal."
            )
            .setCancelable(false)
            .setPositiveButton("Allow") { _, _ ->
                LocationHelper.markAsked(this)
                locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
            .setNegativeButton("Not now") { _, _ ->
                LocationHelper.markAsked(this)
                loadToday()
            }
            .show()
    }

    override fun onResume() {
        super.onResume()
        if (isFirstResume) {
            isFirstResume = false
            return
        }
        // Refresh today's logs after returning from LogDrinkActivity
        lifecycleScope.launch {
            runCatching { reloadLogs() }
        }
    }

    private fun quickLogWater(clickedButton: MaterialButton, ml: Int) {
        setChipsEnabled(false)
        clickedButton.backgroundTintList = ColorStateList.valueOf(getColor(R.color.primary))

        lifecycleScope.launch {
            try {
                repo.logDrink(
                    name = "Water",
                    category = "Water",
                    colorHex = "#5EC6EC",
                    consumedMl = ml
                )
                reloadLogs()
                toast("+$ml ml Water logged!")
            } catch (e: Exception) {
                toast(e.message ?: "Failed to save drink")
            } finally {
                clickedButton.backgroundTintList = ColorStateList.valueOf(getColor(R.color.surface))
                setChipsEnabled(true)
            }
        }
    }

    private fun setChipsEnabled(enabled: Boolean) {
        chips.keys.forEach { it.isEnabled = enabled }
    }

    // Cek sesi, pastikan target hari ini ada, lalu ambil log hari ini
    private fun loadToday() {
        loadJob?.cancel()
        loadJob = lifecycleScope.launch {
            try {
                val auth = SupabaseProvider.client.auth
                auth.awaitInitialization()
                if (auth.currentSessionOrNull() == null) {
                    startActivity(Intent(this@MainActivity, WelcomeActivity::class.java))
                    finish()
                    return@launch
                }

                val profile = repo.getProfile()
                ReminderScheduler.syncFromProfile(this@MainActivity, profile)
                val displayName = profile.fullName.trim().split(" ")[0].ifEmpty { "Hydration Buddy" }
                findViewById<TextView>(R.id.tvGreeting).text = "Hey, $displayName!"

                val target = repo.ensureTodayTarget(profile) {
                    LocationHelper.getCoordinates(this@MainActivity)
                }
                dailyGoalMl = target.totalGoalMl
                renderWeatherCard(profile, target)

                reloadLogs()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(e.message ?: "Failed to load data")
            }
        }
    }

    private fun renderWeatherCard(profile: Profile, target: DailyTarget) {
        val tvTitle = findViewById<TextView>(R.id.tvWeatherTempCondition)
        val tvAdvice = findViewById<TextView>(R.id.tvWeatherAdvice)

        val tempText = target.weatherTempC?.let { "${it.roundToInt()}°C" } ?: "--°C"
        tvTitle.text = "High $tempText"

        tvAdvice.text = when {
            !profile.autoRecalculate ->
                "Custom goal active · +0 ml weather adjustment"
            target.environmentAddonMl > 0 ->
                "Hot weather! +${target.environmentAddonMl} ml recommended today"
            else ->
                "Mild weather · +0 ml extra needed today"
        }
    }

    private suspend fun reloadLogs() {

        val before = records.sumOf { it.consumedMl }
        val firstLoad = !logsLoaded

        records = repo.getLogsForDate(LocalDate.now().toString()).map { it.toRecord() }
        logsLoaded = true
        render()

        val stats = runCatching { repo.getStreakStats() }.getOrNull()
        updateStreakChip(stats)

        val after = records.sumOf { it.consumedMl }
        if (!firstLoad && dailyGoalMl > 0 && before < dailyGoalMl && after >= dailyGoalMl) {
            val n = stats?.currentStreak ?: 0
            toast(
                when {
                    n in setOf(3, 7, 14, 30, 50, 100) -> "$n-day streak!"
                    n > 1 -> "Goal reached! $n-day streak"
                    else -> "Daily goal reached!"
                }
            )
        }
    }

    private fun updateStreakChip(stats: StreakStats?) {
        val chip = findViewById<TextView>(R.id.tvStreakChip)
        if (stats == null || stats.currentStreak == 0) {
            chip.isVisible = false
            return
        }
        chip.text = if (stats.todayMet) "${stats.currentStreak}-day streak"
        else "${stats.currentStreak}-day streak, hit your goal today to keep it"
        chip.isVisible = true
    }

    private fun DrinkLog.toRecord() = DrinkRecord(
        id = id,
        name = drinkName,
        colorHex = colorHex,
        consumedMl = consumedMl,
        time = loggedAt?.let {
            OffsetDateTime.parse(it).atZoneSameInstant(ZoneId.systemDefault()).toLocalTime()
        } ?: LocalTime.now()
    )

    // Re-draws everything that depends on `records`. Call it after any change.
    private fun render() {
        val total = records.sumOf { it.consumedMl }
        val percent = if (dailyGoalMl > 0) (total * 100 / dailyGoalMl).coerceAtMost(100) else 0

        findViewById<TextView>(R.id.tvTotal).text = String.format(Locale.US, "%,d ml", total)
        findViewById<TextView>(R.id.tvGoal).text =
            String.format(Locale.US, "of %,d ml daily goal", dailyGoalMl)
        findViewById<TextView>(R.id.tvPercent).text = "$percent%"
        findViewById<TextView>(R.id.tvSips).text = "${records.size} sips today"

        // The glass: one colour layer per drink, in the order they were drunk
        findViewById<GlassProgressView>(R.id.glassProgress).setData(
            records.sortedBy { it.time }.map {
                GlassProgressView.Segment(
                    BeverageIcons.parseColor(it.colorHex, getColor(R.color.primary)),
                    it.consumedMl
                )
            },
            dailyGoalMl
        )

        val list = findViewById<LinearLayout>(R.id.listRecords)
        list.removeAllViews()

        if (records.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = "No drinks logged yet today. Tap a quick chip or + below!"
                setTextColor(getColor(R.color.muted))
                textSize = 13f
                setPadding(0, 16, 0, 8)
            }
            list.addView(emptyTv)
            return
        }

        records.forEachIndexed { index, record ->
            val row = layoutInflater.inflate(R.layout.item_drink_record, list, false)
            row.findViewById<View>(R.id.divider).isVisible = index > 0
            row.findViewById<TextView>(R.id.tvRecordName).text = record.name
            row.findViewById<TextView>(R.id.tvRecordTime).text = record.time.format(timeFormat)

            val parsedColor = runCatching { Color.parseColor(record.colorHex) }
                .getOrDefault(getColor(R.color.primary))
            row.findViewById<MaterialCardView>(R.id.cardRecordIcon).setCardBackgroundColor(parsedColor)

            row.findViewById<TextView>(R.id.tvRecordAmount).text =
                String.format(Locale.US, "%,d ml", record.consumedMl)

            row.findViewById<View>(R.id.btnRecordDelete).setOnClickListener {
                RemoveBeverageDialog.show(
                    this,
                    String.format(Locale.US, "%,d ml of %s", record.consumedMl, record.name),
                    "It will be taken out of your history and today's total."
                ) { deleteRecord(record) }
            }
            list.addView(row)
        }
    }

    // Deletes one log in the database, then reloads today's list so the total,
    // the percent and the glass all update together.
    private fun deleteRecord(record: DrinkRecord) {
        val id = record.id ?: return
        lifecycleScope.launch {
            try {
                repo.deleteLog(id)
                reloadLogs()
                toast("Drink removed")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(e.message ?: "Could not delete this drink")
            }
        }
    }
    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}