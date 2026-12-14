package com.example.group2mts.profile

import android.Manifest
import android.app.Dialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import com.example.group2mts.common.BottomNav
import com.example.group2mts.R
import com.example.group2mts.service.ReminderScheduler
import com.example.group2mts.auth.WelcomeActivity
import com.example.group2mts.service.GoalCalculator
import com.example.group2mts.data.HydrationRepository
import com.example.group2mts.data.Profile
import com.example.group2mts.data.StreakStats
import com.example.group2mts.data.SupabaseProvider
import com.example.group2mts.drink.DrinkShelfActivity
import com.example.group2mts.drink.LogDrinkActivity
import com.example.group2mts.history.HistoryActivity
import com.example.group2mts.home.MainActivity
import com.example.group2mts.onboarding.OnboardingActivity
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import io.github.jan.supabase.auth.auth
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

class ProfileActivity : AppCompatActivity() {

    private val repo = HydrationRepository()

    private var profile: Profile? = null
    private var unit = "ml"
    private var settingSwitchFromCode = false

    private lateinit var tvName: TextView
    private lateinit var tvEmail: TextView
    private lateinit var tvStreak: TextView
    private lateinit var tvSex: TextView
    private lateinit var tvWeight: TextView
    private lateinit var tvActivity: TextView
    private lateinit var tvGoal: TextView
    private lateinit var tvReminderRange: TextView
    private lateinit var switchAuto: MaterialSwitch
    private lateinit var unitMl: TextView
    private lateinit var unitOz: TextView

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            enableReminders(granted)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_profile)

        BottomNav.setActive(this, R.id.navProfile)
        val navBar = findViewById<View>(R.id.navBar)
        val navBasePadding = navBar.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, 0)
            navBar.updatePadding(bottom = navBasePadding + bars.bottom)
            insets
        }

        tvName = findViewById(R.id.tvProfileName)
        tvEmail = findViewById(R.id.tvProfileEmail)
        tvStreak = findViewById(R.id.tvStreak)
        tvSex = findViewById(R.id.tvSex)
        tvWeight = findViewById(R.id.tvWeight)
        tvActivity = findViewById(R.id.tvActivity)
        tvGoal = findViewById(R.id.tvGoal)
        tvReminderRange = findViewById(R.id.tvReminderRange)
        switchAuto = findViewById(R.id.switchAuto)
        unitMl = findViewById(R.id.unitMl)
        unitOz = findViewById(R.id.unitOz)

        setupGoalRows()
        setupAutoRecalculate()
        setupUnitToggle()
        setupReminder()
        setupLogout()
        setupBottomNav()

        findViewById<View>(R.id.btnEditAvatar).setOnClickListener {
            Toast.makeText(this, "Avatar editing is coming soon", Toast.LENGTH_SHORT).show()
        }

        renderReminderRange()
    }

    override fun onResume() {
        super.onResume()
        loadProfile()
    }

    private fun loadProfile() {
        lifecycleScope.launch {
            try {
                val p = repo.getProfile()
                profile = p
                ReminderScheduler.syncFromProfile(this@ProfileActivity, p)
                renderReminderRange()
                unit = if (p.unitPreference == "oz") "oz" else "ml"

                tvName.text = p.fullName.ifBlank { "Gluggo User" }
                tvEmail.text = SupabaseProvider.client.auth.currentUserOrNull()?.email.orEmpty()

                setSwitch(p.autoRecalculate)
                renderUnitToggle()
                renderBody(p)

                val stats = runCatching { repo.getStreakStats() }.getOrDefault(StreakStats())
                val streak = stats.currentStreak
                val current = when (streak) {
                    0 -> "Start your sip streak"
                    1 -> "1 day of good sips"
                    else -> "$streak days of good sips"
                }
                // Only mention the record when it beats the current run
                tvStreak.text = if (stats.longestStreak > streak) "$current · Best ${stats.longestStreak}" else current
            } catch (e: Exception) {
                Toast.makeText(this@ProfileActivity, e.message ?: "Failed to load profile", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun renderBody(p: Profile) {
        tvSex.text = when (p.gender?.lowercase(Locale.US)) {
            "female" -> "Female"
            "male" -> "Male"
            else -> "Not set"
        }
        val w = p.weightKg
        tvWeight.text = if (w % 1.0 == 0.0) "${w.toInt()} kg" else String.format(Locale.US, "%.1f kg", w)
        tvActivity.text = when (p.activityLevel) {
            "low" -> "Light"
            "high" -> "Heavy"
            else -> "Medium"
        }
        val goalMl = GoalCalculator.build(p, LocalDate.now().toString()).totalGoalMl
        tvGoal.text = formatVolume(goalMl)
    }

    private fun formatVolume(ml: Int): String =
        if (unit == "oz") {
            String.format(Locale.US, "%,d oz", (ml / 29.5735).roundToInt())
        } else {
            String.format(Locale.US, "%,d ml", ml)
        }

    private fun setupGoalRows() {
        val open = View.OnClickListener {
            startActivity(
                Intent(this, OnboardingActivity::class.java)
                    .putExtra(OnboardingActivity.EXTRA_EDIT_MODE, true)
            )
        }
        listOf(R.id.rowSex, R.id.rowWeight, R.id.rowActivity, R.id.rowGoal).forEach {
            findViewById<View>(it).setOnClickListener(open)
        }
    }

    private fun setupAutoRecalculate() {
        switchAuto.setOnCheckedChangeListener { _, checked ->
            if (settingSwitchFromCode) return@setOnCheckedChangeListener
            lifecycleScope.launch {
                try {
                    repo.updateProfile { set("auto_recalculate", checked) }
                    profile = profile?.copy(autoRecalculate = checked)
                    profile?.let { renderBody(it) }
                } catch (e: Exception) {
                    setSwitch(!checked)
                    Toast.makeText(this@ProfileActivity, e.message ?: "Failed to save", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun setSwitch(checked: Boolean) {
        settingSwitchFromCode = true
        switchAuto.isChecked = checked
        settingSwitchFromCode = false
    }

    private fun setupUnitToggle() {
        unitMl.setOnClickListener { changeUnit("ml") }
        unitOz.setOnClickListener { changeUnit("oz") }
    }

    private fun changeUnit(newUnit: String) {
        if (newUnit == unit) return
        val previous = unit
        unit = newUnit
        renderUnitToggle()
        profile?.let { renderBody(it) }
        lifecycleScope.launch {
            try {
                repo.updateProfile { set("unit_preference", newUnit) }
                profile = profile?.copy(unitPreference = newUnit)
            } catch (e: Exception) {
                unit = previous
                renderUnitToggle()
                profile?.let { renderBody(it) }
                Toast.makeText(this@ProfileActivity, e.message ?: "Failed to save", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun renderUnitToggle() {
        val ml = unit == "ml"
        unitMl.setBackgroundResource(if (ml) R.drawable.bg_unit_selected else 0)
        unitOz.setBackgroundResource(if (!ml) R.drawable.bg_unit_selected else 0)
        unitMl.setTextColor(color(if (ml) R.color.on_background else R.color.muted))
        unitOz.setTextColor(color(if (!ml) R.color.on_background else R.color.muted))
        unitMl.setTypeface(unitMl.typeface, if (ml) Typeface.BOLD else Typeface.NORMAL)
        unitOz.setTypeface(unitOz.typeface, if (!ml) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun setupReminder() {
        findViewById<View>(R.id.cardReminder).setOnClickListener { showReminderSheet() }
    }

    private fun renderReminderRange() {
        tvReminderRange.text = "${formatTime(ReminderScheduler.getStartMinutes(this))} – " +
                formatTime(ReminderScheduler.getEndMinutes(this))
    }

    private fun showReminderSheet() {
        val dialog = BottomSheetDialog(this)
        val v = layoutInflater.inflate(R.layout.sheet_reminder_schedule, null)
        var start = ReminderScheduler.getStartMinutes(this)
        var end = ReminderScheduler.getEndMinutes(this)
        val tvStart = v.findViewById<TextView>(R.id.tvStartTime)
        val tvEnd = v.findViewById<TextView>(R.id.tvEndTime)
        tvStart.text = formatTime(start)
        tvEnd.text = formatTime(end)

        v.findViewById<View>(R.id.fieldStart).setOnClickListener {
            pickTime("Start time", start) { minutes ->
                start = minutes
                tvStart.text = formatTime(start)
            }
        }
        v.findViewById<View>(R.id.fieldEnd).setOnClickListener {
            pickTime("End time", end) { minutes ->
                end = minutes
                tvEnd.text = formatTime(end)
            }
        }
        v.findViewById<View>(R.id.btnReminderClose).setOnClickListener { dialog.dismiss() }
        v.findViewById<MaterialButton>(R.id.btnReminderSave).setOnClickListener {
            if (end <= start) {
                Toast.makeText(this, "End time must be after start time", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            ReminderScheduler.setWindow(this, start, end)
            renderReminderRange()
            dialog.dismiss()
            lifecycleScope.launch {
                runCatching {
                    repo.updateProfile {
                        set("reminder_start_time", ReminderScheduler.minutesToSqlTime(start))
                        set("reminder_end_time", ReminderScheduler.minutesToSqlTime(end))
                    }
                }
            }
            if (!ReminderScheduler.isEnabled(this)) askToEnableReminders()
        }
        dialog.setContentView(v)
        dialog.show()
    }

    private fun pickTime(title: String, initialMinutes: Int, onPicked: (Int) -> Unit) {
        val picker = MaterialTimePicker.Builder()
            .setTimeFormat(TimeFormat.CLOCK_12H)
            .setHour(initialMinutes / 60)
            .setMinute(initialMinutes % 60)
            .setTitleText(title)
            .build()
        picker.addOnPositiveButtonClickListener { onPicked(picker.hour * 60 + picker.minute) }
        picker.show(supportFragmentManager, "reminder_time")
    }

    private fun askToEnableReminders() {
        val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    this, Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
        if (needsPermission) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            enableReminders(true)
        }
    }

    private fun enableReminders(enabled: Boolean) {
        ReminderScheduler.setEnabled(this, enabled)
        lifecycleScope.launch {
            runCatching { repo.updateProfile { set("reminder_enabled", enabled) } }
        }
        if (!enabled) {
            Toast.makeText(this, "Allow notifications to get reminders", Toast.LENGTH_SHORT).show()
        }
    }

    private fun formatTime(totalMinutes: Int): String {
        val h24 = (totalMinutes / 60) % 24
        val m = totalMinutes % 60
        val h12 = if (h24 % 12 == 0) 12 else h24 % 12
        val suffix = if (h24 < 12) "AM" else "PM"
        return String.format(Locale.US, "%02d:%02d %s", h12, m, suffix)
    }

    private fun setupLogout() {
        findViewById<View>(R.id.btnLogout).setOnClickListener { showLogoutDialog() }
    }

    private fun showLogoutDialog() {
        val dialog = Dialog(this)
        val v = layoutInflater.inflate(R.layout.dialog_logout_confirm, null)
        dialog.setContentView(v)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(
                (resources.displayMetrics.widthPixels * 0.86).toInt(),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val btnYes = v.findViewById<MaterialButton>(R.id.btnLogoutYes)
        val btnNo = v.findViewById<MaterialButton>(R.id.btnLogoutNo)
        btnNo.setOnClickListener { dialog.dismiss() }
        btnYes.setOnClickListener {
            btnYes.isEnabled = false
            btnNo.isEnabled = false
            ReminderScheduler.onLogout(this@ProfileActivity)
            lifecycleScope.launch {
                runCatching { SupabaseProvider.client.auth.signOut() }
                dialog.dismiss()
                startActivity(Intent(this@ProfileActivity, WelcomeActivity::class.java))
                finishAffinity()
            }
        }
        dialog.show()
    }

    private fun setupBottomNav() {
        findViewById<View>(R.id.navHome).setOnClickListener {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
            finish()
        }
        findViewById<View>(R.id.navHistory).setOnClickListener {
            startActivity(Intent(this, HistoryActivity::class.java))
            finish()
        }
        findViewById<View>(R.id.navShelf).setOnClickListener {
            startActivity(Intent(this, DrinkShelfActivity::class.java))
        }
        findViewById<View>(R.id.fabAdd).setOnClickListener {
            startActivity(Intent(this, LogDrinkActivity::class.java))
        }
    }

    private fun color(id: Int) = ContextCompat.getColor(this, id)
}