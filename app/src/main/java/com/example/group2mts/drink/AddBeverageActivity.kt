package com.example.group2mts.drink

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.os.BundleCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.example.group2mts.R
import com.example.group2mts.common.RemoveBeverageDialog
import com.example.group2mts.data.Beverage
import com.example.group2mts.data.HydrationRepository
import com.example.group2mts.common.friendlyError
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Add a drink, or edit an existing one: name, type, icon and color. */
class AddBeverageActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_DRAFT = "beverage_draft"
        private const val STATE_DRAFT = "draft_state"
        val COLORS = listOf(
            "#EE9CAF", "#E47C75", "#A88467", "#F6B669",
            "#F0EDE6", "#88CA95", "#5EC6EC", "#BBA3E8"
        )
    }

    private val repo = HydrationRepository()
    private lateinit var draft: BeverageDraft
    // Picking a type fills in an icon and colour, until the user chooses their own
    private var iconTouched = false
    private var colorTouched = false
    // Every type on the account, so the type sheet can offer the ones you made before
    private var knownCategories: List<String?> = emptyList()
    private var customDrinkCount = 0
    private lateinit var etName: TextInputEditText
    private lateinit var tvTypeLabel: TextView
    private lateinit var ivPreview: ImageView
    private lateinit var tvPill: TextView
    private lateinit var ivIconSmall: ImageView
    private lateinit var tvIconLabel: TextView
    private lateinit var rowColors: LinearLayout
    private lateinit var btnSave: MaterialButton
    private lateinit var btnRemove: MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_add_beverage)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        draft = savedInstanceState?.let {
            BundleCompat.getSerializable(it, STATE_DRAFT, BeverageDraft::class.java)
        } ?: IntentCompat.getSerializableExtra(intent, EXTRA_DRAFT, BeverageDraft::class.java)
                ?: BeverageDraft()
        iconTouched = draft.id != null
        colorTouched = draft.id != null

        etName = findViewById(R.id.etName)
        tvTypeLabel = findViewById(R.id.tvTypeLabel)
        ivPreview = findViewById(R.id.ivPreview)
        tvPill = findViewById(R.id.tvPreviewPill)
        ivIconSmall = findViewById(R.id.ivIconSmall)
        tvIconLabel = findViewById(R.id.tvIconLabel)
        rowColors = findViewById(R.id.rowColors)

        if (draft.id != null) {
            findViewById<TextView>(R.id.tvTitle).text = "Edit your sip"
        }

        etName.setText(draft.name)
        etName.doAfterTextChanged { updatePreview() }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.rowIcon).setOnClickListener { showIconSheet() }
        // The starter drinks keep their type; only drinks you made can change it.
        findViewById<View>(R.id.rowType).apply {
            if (draft.isDefault) visibility = View.GONE
            else setOnClickListener { showTypeSheet() }
        }
        btnSave = findViewById(R.id.btnSave)
        btnRemove = findViewById(R.id.btnRemove)
        btnSave.setOnClickListener { save() }
        // Only a drink the user created can be removed. The six starter drinks stay.
        if (draft.id != null && !draft.isDefault) {
            btnRemove.visibility = View.VISIBLE
            btnRemove.setOnClickListener { confirmRemove() }
        }

        buildColorDots()
        updateIconRow()
        updateTypeRow()
        updatePreview()

        // A failed fetch is fine here: the sheet still offers the built-in types.
        lifecycleScope.launch {
            try {
                val all = repo.getBeverages()
                knownCategories = all.map { it.category }
                customDrinkCount = all.count { !it.isDefault }
            } catch (_: Exception) {
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        readFields()
        outState.putSerializable(STATE_DRAFT, draft)
    }

    private fun readFields() {
        draft.name = etName.text.toString().trim()
    }

    private fun save() {
        readFields()
        if (draft.name.isEmpty()) {
            toast("Give your drink a name")
            return
        }
        setBusy(true)
        lifecycleScope.launch {
            try {
                val all = repo.getBeverages()
                val taken = all.any {
                    it.id != draft.id && it.name.trim().equals(draft.name, ignoreCase = true)
                }
                if (draft.id == null && all.count { !it.isDefault } >= BeverageTypes.MAX_CUSTOM_DRINKS) {
                    toast("You can have up to ${BeverageTypes.MAX_CUSTOM_DRINKS} drinks of your own. Remove one to add another.")
                    setBusy(false)
                    return@launch
                }
                if (taken) {
                    toast("You already have a drink called ${draft.name}")
                    setBusy(false)
                    return@launch
                }
                val id = draft.id
                if (id == null) insertNew() else updateExisting(id)
                finish()
            } catch (e: Exception) {
                toast(errorMessage(e, "Couldn't save this drink. Please try again."))
                setBusy(false)
            }
        }
    }

    private suspend fun insertNew() {
        repo.addBeverage(
            Beverage(
                userId = "",
                name = draft.name,
                subtitle = "",
                category = draft.category,
                iconKey = draft.iconKey,
                colorHex = draft.colorHex,
                isDefault = false
            )
        )
    }

    private suspend fun updateExisting(id: String) {
        repo.updateBeverage(id) {
            set("name", draft.name)
            set("icon_key", draft.iconKey)
            set("color_hex", draft.colorHex)
            if (!draft.isDefault) {
                set("category", draft.category)
                set("subtitle", "")
            }
        }
        // An update that RLS blocks reports success but changes nothing, so read it back
        val saved = repo.getBeverages().firstOrNull { it.id == id }
        if (saved == null ||
            saved.name != draft.name ||
            (!draft.isDefault && BeverageTypes.label(saved.category) != draft.category) ||
            saved.iconKey != draft.iconKey ||
            !saved.colorHex.equals(draft.colorHex, ignoreCase = true)
        ) {
            error("Not saved: the database ignored the update (check the beverages UPDATE policy)")
        }
    }

    private fun confirmRemove() {
        RemoveBeverageDialog.show(this, draft.name) { remove() }
    }

    private fun remove() {
        val id = draft.id ?: return
        setBusy(true)
        lifecycleScope.launch {
            try {
                repo.removeBeverage(id)
                finish()
            } catch (e: Exception) {
                toast(errorMessage(e, "Couldn't remove this drink. Please try again."))
                setBusy(false)
            }
        }
    }

    private fun setBusy(busy: Boolean) {
        btnSave.isEnabled = !busy
        btnRemove.isEnabled = !busy
    }

    private fun errorMessage(e: Exception, fallback: String): String {
        val msg = e.message.orEmpty()
        return when {
            msg.startsWith("Not saved") -> {
                Log.e("Gluggo", msg)
                "Couldn't save your changes. Please try again later."
            }
            msg.startsWith("Not removed") -> {
                Log.e("Gluggo", msg)
                "Couldn't remove this drink. Please try again later."
            }
            else -> friendlyError(e, fallback)
        }
    }

    private fun updatePreview() {
        tvPill.text = etName.text.toString().trim().ifEmpty { "Your drink" }
        ivPreview.setImageResource(BeverageIcons.resolve(draft.iconKey, null).res)
        ivPreview.imageTintList = ColorStateList.valueOf(
            BeverageIcons.parseColor(draft.colorHex, color(R.color.wave_blue))
        )
    }

    private fun updateIconRow() {
        val option = BeverageIcons.resolve(draft.iconKey, null)
        ivIconSmall.setImageResource(option.res)
        ivIconSmall.imageTintList = ColorStateList.valueOf(color(R.color.on_background))
        tvIconLabel.text = option.label
    }

    private fun updateTypeRow() {
        tvTypeLabel.text = draft.category
    }

    private fun chooseType(type: String) {
        draft.category = type
        val style = BeverageTypes.style(type)
        if (!iconTouched) draft.iconKey = style.iconKey
        if (!colorTouched) draft.colorHex = style.colorHex
        updateTypeRow()
        updateIconRow()
        buildColorDots()
        updatePreview()
    }

    private fun showTypeSheet() {
        val dialog = BottomSheetDialog(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.color.white))
            setPadding(dp(20), dp(20), dp(20), dp(24))
        }
        root.addView(TextView(this).apply {
            text = "What kind of drink is it?"
            textSize = 18f
            setTextColor(color(R.color.on_background))
            setTypeface(null, Typeface.BOLD)
        })
        val types = BeverageTypes.available(knownCategories + draft.category)
        types.forEach { type ->
            val selected = type == draft.category
            root.addView(MaterialCardView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
                radius = dp(14).toFloat()
                cardElevation = 0f
                strokeWidth = dp(1)
                strokeColor = color(if (selected) R.color.wave_blue else R.color.tab_border)
                setCardBackgroundColor(color(if (selected) R.color.primary_container else R.color.white))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    chooseType(type)
                    dialog.dismiss()
                }
                addView(TextView(this@AddBeverageActivity).apply {
                    text = type
                    textSize = 16f
                    setTextColor(color(R.color.on_background))
                    setPadding(dp(16), dp(14), dp(16), dp(14))
                })
            })
        }
        root.addView(MaterialCardView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
            radius = dp(14).toFloat()
            cardElevation = 0f
            strokeWidth = dp(1)
            strokeColor = color(R.color.wave_blue)
            setCardBackgroundColor(color(R.color.white))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                dialog.dismiss()
                NewTypeDialog.show(this@AddBeverageActivity) { name ->
                    knownCategories = knownCategories + name
                    chooseType(name)
                }
            }
            addView(TextView(this@AddBeverageActivity).apply {
                text = "+ New type"
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
                setTextColor(color(R.color.wave_blue))
                setPadding(dp(16), dp(14), dp(16), dp(14))
            })
        })
        dialog.setContentView(root)
        dialog.show()
    }

    private fun buildColorDots() {
        rowColors.removeAllViews()
        COLORS.forEach { hex ->
            val selected = draft.colorHex.equals(hex, ignoreCase = true)
            val dot = MaterialCardView(this).apply {
                layoutParams = FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER)
                radius = dp(14).toFloat()
                cardElevation = 0f
                setCardBackgroundColor(Color.parseColor(hex))
                strokeColor = color(if (selected) R.color.on_background else R.color.tab_border)
                strokeWidth = if (selected) dp(2) else dp(1)
                isClickable = false
            }
            // The touch area is 44dp tall and as wide as its share of the row, larger than the 28dp dot you see
            val target = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f)
                contentDescription = BeverageIcons.colorName(hex)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    draft.colorHex = hex
                    colorTouched = true
                    buildColorDots()
                    updatePreview()
                }
                addView(dot)
            }
            rowColors.addView(target)
        }
    }

    private fun showIconSheet() {
        val dialog = BottomSheetDialog(this)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(12), dp(16), dp(28))
        }
        BeverageIcons.options.forEach { option ->
            val selected = option.key == draft.iconKey
            val card = MaterialCardView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(76), 1f).apply {
                    marginStart = dp(4)
                    marginEnd = dp(4)
                }
                radius = dp(16).toFloat()
                cardElevation = 0f
                setCardBackgroundColor(
                    color(if (selected) R.color.primary_container else R.color.white)
                )
                strokeColor = color(if (selected) R.color.wave_blue else R.color.tab_border)
                strokeWidth = dp(if (selected) 2 else 1)
                setOnClickListener {
                    draft.iconKey = option.key
                    iconTouched = true
                    updateIconRow()
                    updatePreview()
                    dialog.dismiss()
                }
            }
            val inner = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
            }
            inner.addView(ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
                setImageResource(option.res)
                imageTintList = ColorStateList.valueOf(color(R.color.on_background))
            })
            inner.addView(TextView(this).apply {
                text = option.label
                textSize = 12f
                setTextColor(color(R.color.muted))
                gravity = Gravity.CENTER
                setPadding(0, dp(4), 0, 0)
            })
            card.addView(
                inner,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            row.addView(card)
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.color.white))
            setPadding(dp(20), dp(20), dp(20), 0)
        }
        root.addView(TextView(this).apply {
            text = "Choose an icon"
            textSize = 18f
            setTextColor(color(R.color.on_background))
            setTypeface(null, Typeface.BOLD)
        })
        root.addView(row)
        dialog.setContentView(root)
        dialog.show()
    }

    private fun color(id: Int) = ContextCompat.getColor(this, id)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()
    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}