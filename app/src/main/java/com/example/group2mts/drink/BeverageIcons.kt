package com.example.group2mts.drink

import android.graphics.Color
import androidx.annotation.DrawableRes
import com.example.group2mts.R

/** The simple one-colour icons a beverage can use. The beverage colour tints them. */
object BeverageIcons {

    data class Option(val key: String, val label: String, @DrawableRes val res: Int)

    val options = listOf(
        Option("glass", "Glass", R.drawable.ic_drink_glass),
        Option("mug", "Mug", R.drawable.ic_drink_mug),
        Option("bottle", "Bottle", R.drawable.ic_drink_bottle),
        Option("cup", "Cup", R.drawable.ic_drink_cup),
        Option("drop", "Drop", R.drawable.ic_water_drop)
    )

    // Older rows may store the drink name as the icon key, so map those to an icon too.
    private val aliases = mapOf(
        "water" to "glass",
        "juice" to "glass",
        "tea" to "mug",
        "coffee" to "mug",
        "milk" to "bottle",
        "soda" to "cup"
    )

    fun resolve(iconKey: String?, category: String?): Option {
        fun find(k: String?): Option? {
            val key = k?.trim()?.lowercase() ?: return null
            val canonical = aliases[key] ?: key
            return options.firstOrNull { it.key == canonical }
        }
        return find(iconKey) ?: find(category) ?: options.first { it.key == "bottle" }
    }

    fun parseColor(hex: String, fallback: Int): Int =
        runCatching { Color.parseColor(hex) }.getOrDefault(fallback)

    fun colorName(hex: String): String = when (hex.uppercase()) {
        "#5EC6EC", "#1FB6D5" -> "Water blue"
        "#88CA95", "#7FB685", "#7DBB87" -> "Tea green"
        "#A88467", "#A68A7B" -> "Coffee brown"
        "#F6B669", "#F3B562" -> "Juice orange"
        "#F0EDE6", "#EDE2B5", "#9AD1EA" -> "Milk white"
        "#EE9CAF", "#E598A8" -> "Soda pink"
        "#E47C75", "#E57373" -> "Berry red"
        "#BBA3E8", "#B59BE0" -> "Lavender"
        else -> "Custom"
    }
}