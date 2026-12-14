package com.example.group2mts.history

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.Gravity
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.group2mts.R
import com.example.group2mts.common.RemoveBeverageDialog
import com.example.group2mts.data.DailyTarget
import com.example.group2mts.data.DrinkLog
import com.example.group2mts.data.Profile
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.card.MaterialCardView
import com.google.android.material.datepicker.MaterialDatePicker
import com.example.group2mts.data.StreakStats
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.collections.get


private data class DayLoad(
    val profile: Profile,
    val logs: List<DrinkLog>,
    val targets: List<DailyTarget>,
    val stats: StreakStats
)

class HistoryDayFragment : Fragment(R.layout.fragment_history_day) {

    private val headerDateFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH)
    private val shortMonthFormatter = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
    private val timeFormatter = DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH)

    private val host: HistoryActivity
        get() = requireActivity() as HistoryActivity

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val dayContent = view.findViewById<View>(R.id.layoutScrollContent)
        val basePaddingTop = dayContent.paddingTop
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            val topInset = insets.getInsets(WindowInsetsCompat.Type.systemBars()).top
            dayContent.updatePadding(top = basePaddingTop + topInset)
            insets
        }
        ViewCompat.requestApplyInsets(view)

        view.findViewById<ImageButton>(R.id.btnCalendar).setOnClickListener {
            showCalendarPicker()
        }

        view.findViewById<MaterialCardView>(R.id.cardTabDay).setOnClickListener { host.switchPeriod("Day") }
        view.findViewById<MaterialCardView>(R.id.cardTabMonth).setOnClickListener { host.switchPeriod("Month") }
        view.findViewById<MaterialCardView>(R.id.cardTabYear).setOnClickListener { host.switchPeriod("Year") }

        loadDayData()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden) loadDayData()
    }

    fun loadDayData() {
        val root = view ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val startOfWeek = host.selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
                val endOfWeek = startOfWeek.plusDays(6)

                // The four requests don't depend on each other, so they run at the same time
                val loaded = coroutineScope {
                    val profileJob = async { host.repo.getProfile() }
                    val logsJob = async { host.repo.getLogsBetween(startOfWeek.toString(), endOfWeek.toString()) }
                    val targetsJob = async { host.repo.getTargetsBetween(startOfWeek.toString(), endOfWeek.toString()) }
                    val statsJob = async { runCatching { host.repo.getStreakStats() }.getOrDefault(StreakStats()) }
                    DayLoad(profileJob.await(), logsJob.await(), targetsJob.await(), statsJob.await())
                }
                val profile = loaded.profile
                val weekLogs = loaded.logs
                val weekTargets = loaded.targets
                val stats = loaded.stats
                host.fallbackGoalMl = profile.customGoalMl

                val goalByDate = weekTargets.associate { it.targetDate to it.totalGoalMl }

                val datesWithLogs = weekLogs.mapNotNull { it.loggedDate }.toSet()
                val metDates = weekLogs.groupBy { it.loggedDate }
                    .filter { (date, logs) ->
                        val goal = goalByDate[date] ?: host.fallbackGoalMl
                        date != null && goal > 0 && logs.sumOf { it.consumedMl } >= goal
                    }.keys.filterNotNull().toSet()

                renderCalendarStrip(root, datesWithLogs, metDates)

                val selectedDateStr = host.selectedDate.toString()
                val dayLogs = weekLogs.filter { it.loggedDate == selectedDateStr }
                val goalMl = goalByDate[selectedDateStr] ?: host.fallbackGoalMl

                renderDayGoalCard(root, dayLogs, goalMl)
                renderTodaysRhythm(root, dayLogs)
                renderDayBreakdown(root, dayLogs)

                root.findViewById<TextView>(R.id.tvStreakDays).text =
                    if (stats.currentStreak == 1) "1 day" else "${stats.currentStreak} days"
            } catch (e: Exception) {
                renderCalendarStrip(root, emptySet())
                host.toast(e.message ?: "Failed to load history")
            }
        }
    }

    private fun renderDayGoalCard(root: View, logs: List<DrinkLog>, goalMl: Int) {
        val total = logs.sumOf { it.consumedMl }
        val percent = if (goalMl > 0) (total * 100 / goalMl).coerceAtMost(100) else 0

        root.findViewById<TextView>(R.id.tvHistoryTotalMl).text =
            String.format(Locale.US, "%,d ml", total)
        root.findViewById<TextView>(R.id.tvHistoryGoal).text =
            String.format(Locale.US, "of %,d ml daily goal", goalMl)
        root.findViewById<TextView>(R.id.tvHistoryPercent).text = "$percent%"
    }

    private fun renderTodaysRhythm(root: View, logs: List<DrinkLog>) {
        val today = LocalDate.now()
        root.findViewById<TextView>(R.id.tvRhythmTitle).text =
            if (host.selectedDate == today) "Today’s rhythm" else "${host.selectedDate.format(shortMonthFormatter)} ${host.selectedDate.dayOfMonth} rhythm"

        val bucketKeys = listOf(8, 10, 12, 14, 16, 18)
        val bucketViews = mapOf(
            8 to root.findViewById<MaterialCardView>(R.id.bar08),
            10 to root.findViewById<MaterialCardView>(R.id.bar10),
            12 to root.findViewById<MaterialCardView>(R.id.bar12),
            14 to root.findViewById<MaterialCardView>(R.id.bar14),
            16 to root.findViewById<MaterialCardView>(R.id.bar16),
            18 to root.findViewById<MaterialCardView>(R.id.bar18),
        )

        val bucketLogs = bucketKeys.associateWith { mutableListOf<DrinkLog>() }
        logs.forEach { log ->
            val hour = log.loggedAt?.let {
                OffsetDateTime.parse(it).atZoneSameInstant(ZoneId.systemDefault()).hour
            } ?: 12
            val bucket = when {
                hour < 10 -> 8
                hour < 12 -> 10
                hour < 14 -> 12
                hour < 16 -> 14
                hour < 18 -> 16
                else -> 18
            }
            bucketLogs[bucket]?.add(log)
        }

        val bucketTotals = bucketKeys.associateWith { key ->
            bucketLogs[key]?.sumOf { it.consumedMl } ?: 0
        }
        val maxScaleMl = maxOf(800, bucketTotals.values.maxOrNull() ?: 800).toFloat()
        val maxBarHeightDp = 114f
        val emptyColor = requireContext().getColor(R.color.primary_container)
        val defaultActiveColor = requireContext().getColor(R.color.wave_blue)

        bucketKeys.forEach { key ->
            val bar = bucketViews[key] ?: return@forEach
            val totalMl = bucketTotals[key] ?: 0
            val logsInBucket = bucketLogs[key].orEmpty()

            bar.removeAllViews()
            val lp = bar.layoutParams
            if (totalMl <= 0) {
                lp.height = host.dpToPx(4f)
                bar.radius = host.dpToPx(2f).toFloat()
                bar.setCardBackgroundColor(emptyColor)
            } else {
                val ratio = (totalMl / maxScaleMl).coerceIn(0.12f, 1f)
                lp.height = host.dpToPx(maxBarHeightDp * ratio)
                bar.radius = host.dpToPx(12f).toFloat()

                // One slice per drink colour, stacked from the earliest drink at the bottom
                val slices = logsInBucket.sortedBy { it.loggedAt }
                    .groupBy { it.colorHex }
                    .map { (hex, group) ->
                        val color = hex?.let { runCatching { Color.parseColor(it) }.getOrNull() } ?: defaultActiveColor
                        color to group.sumOf { it.consumedMl }
                    }
                bar.setCardBackgroundColor(slices.first().first)
                val stack = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
                slices.asReversed().forEach { (color, ml) ->
                    stack.addView(View(requireContext()).apply { setBackgroundColor(color) },
                        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, ml.toFloat()))
                }
                bar.addView(stack, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }
            bar.layoutParams = lp
        }
    }

    private fun renderDayBreakdown(root: View, logs: List<DrinkLog>) {
        val listBreakdown = root.findViewById<LinearLayout>(R.id.listBreakdown)
        listBreakdown.removeAllViews()

        if (logs.isEmpty()) {
            listBreakdown.addView(
                host.createBreakdownCard(
                    colorHex = "#9CE3EF",
                    title = "No drinks logged",
                    subtitle = "No records found for this date",
                    rightText = "0 ml",
                    topMarginDp = 0
                )
            )
            return
        }

        val grouped = logs.groupBy { it.drinkName }
            .values
            .sortedByDescending { group -> group.sumOf { it.consumedMl } }

        grouped.forEachIndexed { index, group ->
            val first = group.first()
            val groupTotal = group.sumOf { it.consumedMl }

            val subtitle = if (group.size == 1) {
                val timeText = first.loggedAt?.let {
                    OffsetDateTime.parse(it).atZoneSameInstant(ZoneId.systemDefault())
                        .toLocalTime().format(timeFormatter)
                } ?: LocalTime.now().format(timeFormatter)
                timeText
            } else {
                "${group.size} drinks"
            }

            listBreakdown.addView(
                host.createBreakdownCard(
                    colorHex = first.colorHex,
                    title = first.drinkName,
                    subtitle = subtitle,
                    rightText = String.format(Locale.US, "%,d ml", groupTotal),
                    topMarginDp = if (index == 0) 0 else 10,
                    onClick = { showLogsSheet(first.drinkName, group) }
                )
            )
        }
    }

    /** Lists every log of one drink for the selected day, each with a delete button. */
    private fun showLogsSheet(name: String, logs: List<DrinkLog>) {
        val ctx = requireContext()
        val dialog = BottomSheetDialog(ctx)
        val pad = host.dpToPx(20f)
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        col.addView(TextView(ctx).apply {
            text = name
            textSize = 18f
            setTextColor(ctx.getColor(R.color.on_background))
            typeface = Typeface.DEFAULT_BOLD
        })
        logs.sortedBy { it.loggedAt }.forEach { log ->
            val time = log.loggedAt?.let {
                OffsetDateTime.parse(it).atZoneSameInstant(ZoneId.systemDefault())
                    .toLocalTime().format(timeFormatter)
            } ?: "--"
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, host.dpToPx(6f), 0, host.dpToPx(6f))
            }
            row.addView(TextView(ctx).apply {
                text = time
                textSize = 14f
                setTextColor(ctx.getColor(R.color.muted))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(TextView(ctx).apply {
                text = String.format(Locale.US, "%,d ml", log.consumedMl)
                textSize = 15f
                setTextColor(ctx.getColor(R.color.on_background))
                typeface = Typeface.DEFAULT_BOLD
            })
            row.addView(ImageView(ctx).apply {
                setImageResource(R.drawable.ic_delete)
                setColorFilter(ctx.getColor(R.color.logout_red))
                setPadding(host.dpToPx(12f), host.dpToPx(8f), host.dpToPx(4f), host.dpToPx(8f))
                contentDescription = "Delete"
                setOnClickListener {
                    RemoveBeverageDialog.show(
                        requireActivity(),
                        String.format(Locale.US, "%,d ml of %s", log.consumedMl, log.drinkName),
                        "It will be taken out of your history and today's total."
                    ) { deleteLog(log, dialog) }
                }
            })
            col.addView(row)
        }
        dialog.setContentView(col)
        dialog.show()
    }

    private fun deleteLog(log: DrinkLog, sheet: BottomSheetDialog) {
        val id = log.id ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                host.repo.deleteLog(id)
                sheet.dismiss()
                loadDayData()
            } catch (e: Exception) {
                host.toast(e.message ?: "Could not delete this drink")
            }
        }
    }

    private fun renderCalendarStrip(root: View, datesWithLogs: Set<String>, metDates: Set<String> = emptySet()) {
        val container = root.findViewById<LinearLayout>(R.id.layoutWeekDays)
        container.removeAllViews()

        val today = LocalDate.now()
        val startOfWeek = host.selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))

        for (i in 0..6) {
            val date = startOfWeek.plusDays(i.toLong())
            val dayView = layoutInflater.inflate(R.layout.item_week_day, container, false)

            val tvDayLabel = dayView.findViewById<TextView>(R.id.tvDayLabel)
            val cardDateCircle = dayView.findViewById<MaterialCardView>(R.id.cardDateCircle)
            val tvDayNumber = dayView.findViewById<TextView>(R.id.tvDayNumber)
            val dotHasRecord = dayView.findViewById<MaterialCardView>(R.id.dotHasRecord)
            val isToday = date == today
            val isSelected = date == host.selectedDate
            val hasRecord = datesWithLogs.contains(date.toString())

            if (isToday) {
                tvDayLabel.text = "TODAY"
                tvDayLabel.textSize = 10f
                tvDayLabel.setTextColor(requireContext().getColor(R.color.on_background))
            } else {
                tvDayLabel.text = date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.ENGLISH)
                tvDayLabel.textSize = 11f
                tvDayLabel.setTextColor(requireContext().getColor(R.color.muted))
            }

            tvDayNumber.text = date.dayOfMonth.toString()

            if (isSelected) {
                cardDateCircle.setCardBackgroundColor(requireContext().getColor(R.color.streak_orange))
                tvDayNumber.setTextColor(requireContext().getColor(R.color.white))
                dotHasRecord.visibility = View.INVISIBLE
            } else {
                cardDateCircle.setCardBackgroundColor(Color.TRANSPARENT)
                tvDayNumber.setTextColor(requireContext().getColor(R.color.on_background))
                dotHasRecord.visibility = if (hasRecord) View.VISIBLE else View.INVISIBLE
            }

            dotHasRecord.setCardBackgroundColor(
                requireContext().getColor(
                    if (metDates.contains(date.toString())) R.color.streak_orange else R.color.wave_blue
                )
            )

            dayView.setOnClickListener {
                host.selectedDate = date
                host.selectedMonth = YearMonth.from(date)
                host.selectedYear = date.year
                loadDayData()
            }

            container.addView(dayView)
        }

        val formattedDate = host.selectedDate.format(headerDateFormatter).uppercase()
        val prefix = if (host.selectedDate == today) "TODAY · " else ""
        root.findViewById<TextView>(R.id.tvSelectedDateLabel).text = "$prefix$formattedDate"
    }

    private fun showCalendarPicker() {
        val initialMillis = host.selectedDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

        val picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText("Select date")
            .setSelection(initialMillis)
            .build()

        picker.addOnPositiveButtonClickListener { millis ->
            host.selectedDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
            host.selectedMonth = YearMonth.from(host.selectedDate)
            host.selectedYear = host.selectedDate.year
            loadDayData()
        }

        picker.show(parentFragmentManager, "HISTORY_DATE_PICKER")
    }
}