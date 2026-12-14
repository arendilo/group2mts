package com.example.group2mts.drink

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.example.group2mts.R
import com.example.group2mts.data.Beverage
import com.example.group2mts.data.HydrationRepository
import com.example.group2mts.common.friendlyError
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.datepicker.CalendarConstraints
import com.google.android.material.datepicker.CompositeDateValidator
import com.google.android.material.datepicker.DateValidatorPointBackward
import com.google.android.material.datepicker.DateValidatorPointForward
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

class LogDrinkActivity : AppCompatActivity() {

    private val repo = HydrationRepository()
    private var beverages: List<Beverage> = emptyList()
    private var selected: Beverage? = null

    // Shown as "now" until the user picks a day or time. Only a picked one is sent to the database.
    private var date: LocalDate = LocalDate.now()
    private var time: LocalTime = LocalTime.now().withSecond(0).withNano(0)
    private var timePicked = false

    // Drink ids before the user went to add one, so the new drink can be selected on return
    private var idsBeforeAdd: Set<String?>? = null
    private var selectedCard: View? = null

    private lateinit var scrollDrinks: HorizontalScrollView
    private lateinit var listDrinks: LinearLayout
    private lateinit var etAmount: EditText
    private lateinit var tvTime: TextView
    private lateinit var tvCredit: TextView
    private lateinit var tvCreditSub: TextView
    private lateinit var btnLog: MaterialButton
    private val amountButtons = mutableMapOf<Int, MaterialButton>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_log_drink)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        scrollDrinks = findViewById(R.id.scrollDrinks)
        listDrinks = findViewById(R.id.listDrinks)
        etAmount = findViewById(R.id.etAmountMl)
        tvTime = findViewById(R.id.tvTime)
        tvCredit = findViewById(R.id.tvCredit)
        tvCreditSub = findViewById(R.id.tvCreditSub)
        btnLog = findViewById(R.id.btnLog)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.tvAllDrinks).setOnClickListener { showDrinkSheet() }
        findViewById<View>(R.id.rowTime).setOnClickListener { pickDay() }
        btnLog.setOnClickListener { save() }

        mapOf(
            100 to R.id.btnAmt100,
            200 to R.id.btnAmt200,
            250 to R.id.btnAmt250,
            500 to R.id.btnAmt500
        ).forEach { (ml, id) ->
            val btn = findViewById<MaterialButton>(id)
            amountButtons[ml] = btn
            btn.setOnClickListener {
                etAmount.setText(ml.toString())
                etAmount.setSelection(etAmount.text.length)
            }
        }

        etAmount.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = updateSummary()
            override fun afterTextChanged(s: Editable?) {}
        })

        updateTime()
        updateSummary()
    }

    override fun onResume() {
        super.onResume()
        // Reload so a drink added or edited in the shelf shows up here
        lifecycleScope.launch {
            try {
                beverages = repo.getOrSeedBeverages()
                selected = beverages.firstOrNull { it.id == selected?.id } ?: beverages.firstOrNull()
                var jump = false
                idsBeforeAdd?.let { before ->
                    beverages.firstOrNull { it.id !in before }?.let {
                        selected = it
                        jump = true
                    }
                    idsBeforeAdd = null
                }
                renderDrinks()
                updateSummary()
                if (jump) scrollToSelected()
            } catch (e: Exception) {
                toast(friendlyError(e, "Couldn't load your drinks. Please try again."))
            }
        }
    }

    private fun scrollToSelected() {
        scrollDrinks.post { selectedCard?.let { scrollDrinks.smoothScrollTo(it.left, 0) } }
    }

    private fun showDrinkSheet() {
        val dialog = BottomSheetDialog(this)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        beverages.forEach { b ->
            val isSelected = b.id == selected?.id
            val row = MaterialCardView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
                radius = dp(14).toFloat()
                cardElevation = 0f
                strokeWidth = dp(1)
                strokeColor = color(if (isSelected) R.color.wave_blue else R.color.tab_border)
                setCardBackgroundColor(color(if (isSelected) R.color.primary_container else R.color.white))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    selected = b
                    renderDrinks()
                    updateSummary()
                    scrollToSelected()
                    dialog.dismiss()
                }
            }
            val inner = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
            }
            inner.addView(ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
                setImageResource(BeverageIcons.resolve(b.iconKey, b.category).res)
                imageTintList = ColorStateList.valueOf(
                    BeverageIcons.parseColor(b.colorHex, color(R.color.wave_blue))
                )
            })
            inner.addView(TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { marginStart = dp(14) }
                text = b.name
                textSize = 16f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(color(R.color.on_background))
            })
            inner.addView(TextView(this).apply {
                text = BeverageTypes.label(b.category)
                textSize = 14f
                setTextColor(color(R.color.muted))
            })
            row.addView(inner)
            list.addView(row)
        }

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                if (beverages.size > 6) dp(380) else ViewGroup.LayoutParams.WRAP_CONTENT
            )
            addView(list)
        }
        val addButton = MaterialButton(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
            text = "+ Add new drink"
            setTextColor(color(R.color.white))
            backgroundTintList = ColorStateList.valueOf(color(R.color.wave_blue))
            setOnClickListener {
                idsBeforeAdd = beverages.map { it.id }.toSet()
                dialog.dismiss()
                startActivity(Intent(this@LogDrinkActivity, AddBeverageActivity::class.java))
            }
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.color.white))
            setPadding(dp(20), dp(20), dp(20), dp(24))
        }
        root.addView(TextView(this).apply {
            text = "All drinks"
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(color(R.color.on_background))
        })
        root.addView(scroll)
        root.addView(addButton)
        dialog.setContentView(root)
        dialog.show()
    }

    private fun renderDrinks() {
        listDrinks.removeAllViews()
        beverages.forEach { b ->
            val isSelected = b.id == selected?.id
            val card = MaterialCardView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(74), dp(92)).apply {
                    if (listDrinks.childCount > 0) marginStart = dp(8)
                }
                radius = dp(16).toFloat()
                cardElevation = 0f
                strokeWidth = 0
                setCardBackgroundColor(color(if (isSelected) R.color.wave_blue else R.color.white))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    selected = b
                    renderDrinks()
                    updateSummary()
                }
            }
            if (isSelected) selectedCard = card
            val inner = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(4), 0, dp(4), 0)
            }
            inner.addView(ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
                setImageResource(BeverageIcons.resolve(b.iconKey, b.category).res)
                imageTintList = ColorStateList.valueOf(
                    if (isSelected) color(R.color.white)
                    else BeverageIcons.parseColor(b.colorHex, color(R.color.wave_blue))
                )
            })
            inner.addView(TextView(this).apply {
                text = b.name
                textSize = 13f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(color(if (isSelected) R.color.white else R.color.on_background))
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(8), 0, 0)
            })
            card.addView(
                inner,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            listDrinks.addView(card)
        }
    }

    private fun amountMl(): Int = etAmount.text.toString().toIntOrNull() ?: 0

    private fun updateSummary() {
        val ml = amountMl()
        val name = selected?.name ?: "drink"
        tvCredit.text = "$ml ml toward your goal"
        tvCreditSub.text = "$name · $ml ml"
        btnLog.text = if (ml > 0) "Log $ml ml $name" else "Log drink"
        amountButtons.forEach { (value, btn) ->
            val on = value == ml
            btn.backgroundTintList = ColorStateList.valueOf(color(if (on) R.color.wave_blue else R.color.white))
            btn.setTextColor(color(if (on) R.color.white else R.color.on_background))
        }
    }

    private fun updateTime() {
        val today = LocalDate.now()
        val day = when (date) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            today.plusDays(1) -> "Tomorrow"
            else -> date.toString()
        }
        tvTime.text = day + ", " + time.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH))
    }

    // Yesterday, today or tomorrow, then the time of day
    private fun pickDay() {
        val today = LocalDate.now()
        fun utc(d: LocalDate) = d.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val first = utc(today.minusDays(1))
        val last = utc(today.plusDays(1))
        val constraints = CalendarConstraints.Builder()
            .setStart(first)
            .setEnd(last)
            .setValidator(
                CompositeDateValidator.allOf(
                    listOf(DateValidatorPointForward.from(first), DateValidatorPointBackward.before(last))
                )
            )
            .build()
        val picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText("Which day?")
            .setSelection(utc(date))
            .setCalendarConstraints(constraints)
            .build()
        picker.addOnPositiveButtonClickListener { millis ->
            date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
            timePicked = true
            updateTime()
            pickTime()
        }
        picker.show(supportFragmentManager, "day")
    }

    private fun pickTime() {
        val picker = MaterialTimePicker.Builder()
            .setTimeFormat(TimeFormat.CLOCK_12H)
            .setHour(time.hour)
            .setMinute(time.minute)
            .setTitleText("What time?")
            .build()
        picker.addOnPositiveButtonClickListener {
            time = LocalTime.of(picker.hour, picker.minute)
            timePicked = true
            updateTime()
        }
        picker.show(supportFragmentManager, "time")
    }

    private fun save() {
        val drink = selected
        if (drink == null) {
            toast("Pick a drink first")
            return
        }
        val ml = amountMl()
        if (ml !in 1..5000) {
            toast("Enter an amount between 1 and 5000 ml")
            return
        }
        var loggedAt: String? = null
        var loggedDate = LocalDate.now().toString()
        if (timePicked) {
            loggedAt = date.atTime(time).atZone(ZoneId.systemDefault()).toInstant().toString()
            loggedDate = date.toString()
        }

        btnLog.isEnabled = false
        lifecycleScope.launch {
            try {
                repo.logDrink(
                    name = drink.name,
                    category = drink.category,
                    colorHex = drink.colorHex,
                    consumedMl = ml,
                    beverageId = drink.id,
                    loggedDate = loggedDate,
                    loggedAt = loggedAt
                )
                toast("Logged $ml ml of ${drink.name}!")
                finish()
            } catch (e: Exception) {
                toast(friendlyError(e, "Couldn't log your drink. Please try again."))
                btnLog.isEnabled = true
            }
        }
    }

    private fun color(id: Int) = ContextCompat.getColor(this, id)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()
    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}