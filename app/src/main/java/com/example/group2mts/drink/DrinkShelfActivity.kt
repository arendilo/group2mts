package com.example.group2mts.drink

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import com.example.group2mts.common.BottomNav
import com.example.group2mts.history.HistoryActivity
import com.example.group2mts.profile.ProfileActivity
import com.example.group2mts.R
import com.example.group2mts.common.RemoveBeverageDialog
import com.example.group2mts.data.Beverage
import com.example.group2mts.data.HydrationRepository
import com.example.group2mts.common.friendlyError
import com.example.group2mts.home.MainActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class DrinkShelfActivity : AppCompatActivity() {

    private val repo = HydrationRepository()
    private var beverages: List<Beverage> = emptyList()
    private var filter = "All drinks"

    private var filters = listOf("All drinks")
    private val chips = mutableListOf<Chip>()

    private lateinit var listBeverages: LinearLayout
    private lateinit var tvEmpty: TextView
    private lateinit var btnRetry: MaterialButton
    private lateinit var progress: ProgressBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_drink_shelf)

        BottomNav.setActive(this, R.id.navShelf)
        val navBar = findViewById<View>(R.id.navBar)
        val navBasePadding = navBar.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, 0)
            navBar.updatePadding(bottom = navBasePadding + bars.bottom)
            insets
        }

        listBeverages = findViewById(R.id.listBeverages)
        tvEmpty = findViewById(R.id.tvEmpty)
        btnRetry = findViewById(R.id.btnRetry)
        progress = findViewById(R.id.progress)
        btnRetry.setOnClickListener { load() }

        findViewById<MaterialButton>(R.id.btnAddNew).setOnClickListener {
            startActivity(Intent(this, AddBeverageActivity::class.java))
        }

        // Bottom navigation. This screen is the Drink Shelf tab, so it replaces itself when you leave it.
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
        findViewById<View>(R.id.navProfile).setOnClickListener {
            startActivity(Intent(this, ProfileActivity::class.java))
            finish()
        }
        findViewById<View>(R.id.fabAdd).setOnClickListener {
            startActivity(Intent(this, LogDrinkActivity::class.java))
        }

    }

    override fun onResume() {
        super.onResume()
        load()
    }

    // The chips are the built-in types plus any type you made
    private fun buildChips() {
        val group = findViewById<ChipGroup>(R.id.chipGroup)
        group.removeAllViews()
        chips.clear()
        filters = listOf("All drinks") + BeverageTypes.available(beverages.map { it.category })
        if (filter !in filters) filter = "All drinks"
        filters.forEach { name ->
            val chip = Chip(this).apply {
                text = name
                isCheckable = false
                isCheckedIconVisible = false
                chipStrokeWidth = dp(1).toFloat()
                chipCornerRadius = dp(18).toFloat()
                chipMinHeight = dp(36).toFloat()
                ensureAccessibleTouchTarget(dp(36))
                setOnClickListener {
                    filter = name
                    render()
                }
            }
            chips.add(chip)
            group.addView(chip)
        }
        styleChips()
    }

    private fun styleChips() {
        chips.forEachIndexed { i, chip ->
            val selected = filters[i] == filter
            chip.chipBackgroundColor =
                ColorStateList.valueOf(color(if (selected) R.color.on_background else R.color.white))
            chip.setTextColor(color(if (selected) R.color.white else R.color.on_background))
            chip.chipStrokeColor =
                ColorStateList.valueOf(color(if (selected) R.color.on_background else R.color.tab_border))
        }
    }

    private fun load() {
        progress.visibility = View.VISIBLE
        tvEmpty.visibility = View.GONE
        btnRetry.visibility = View.GONE
        lifecycleScope.launch {
            try {
                beverages = repo.getOrSeedBeverages()
                progress.visibility = View.GONE
                buildChips()
                render()
            } catch (e: Exception) {
                progress.visibility = View.GONE
                if (beverages.isEmpty()) {
                    listBeverages.removeAllViews()
                    tvEmpty.text = "Couldn't load your drinks."
                    tvEmpty.visibility = View.VISIBLE
                    btnRetry.visibility = View.VISIBLE
                } else {
                    toast(friendlyError(e, "Couldn't refresh your drinks. Please try again."))
                }
            }
        }
    }

    private fun removeDrink(b: Beverage) {
        val id = b.id ?: return
        progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            try {
                repo.removeBeverage(id)
                load()
            } catch (e: Exception) {
                Log.e("Gluggo", e.message.orEmpty())
                progress.visibility = View.GONE
                toast("Couldn't remove this drink. Please try again later.")
            }
        }
    }

    private fun render() {
        styleChips()
        listBeverages.removeAllViews()

        val shown = beverages.filter {
            filter == "All drinks" || BeverageTypes.label(it.category).equals(filter, ignoreCase = true)
        }
        tvEmpty.text = "No drinks here yet."
        btnRetry.visibility = View.GONE
        tvEmpty.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE

        shown.forEach { b ->
            val row = layoutInflater.inflate(R.layout.item_beverage, listBeverages, false)
            val icon = BeverageIcons.resolve(b.iconKey, b.category)
            row.findViewById<ImageView>(R.id.ivIcon).apply {
                setImageResource(icon.res)
                imageTintList = ColorStateList.valueOf(
                    BeverageIcons.parseColor(b.colorHex, color(R.color.wave_blue))
                )
            }
            row.findViewById<TextView>(R.id.tvName).text = b.name
            row.findViewById<TextView>(R.id.tvSubtitle).apply {
                text = b.subtitle
                visibility = if (b.subtitle.isBlank()) View.GONE else View.VISIBLE
            }
            row.findViewById<TextView>(R.id.tvType).text = BeverageTypes.label(b.category)
            row.findViewById<View>(R.id.btnDelete).apply {
                // Only drinks you made can be removed. The starter drinks stay.
                visibility = if (b.isDefault) View.GONE else View.VISIBLE
                setOnClickListener { RemoveBeverageDialog.show(this@DrinkShelfActivity, b.name) { removeDrink(b) } }
            }
            row.setOnClickListener {
                startActivity(
                    Intent(this, AddBeverageActivity::class.java)
                        .putExtra(AddBeverageActivity.EXTRA_DRAFT, BeverageDraft.from(b))
                )
            }
            listBeverages.addView(row)
        }
    }

    private fun color(id: Int) = ContextCompat.getColor(this, id)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()
    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}