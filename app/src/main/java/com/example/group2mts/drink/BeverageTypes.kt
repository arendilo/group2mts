package com.example.group2mts.drink

/** The kinds of drink a beverage can be filed under. */
object BeverageTypes {
    val builtIn = listOf("Water", "Tea", "Coffee", "Juice", "Milk", "Soda", "Other")

    const val MAX_CUSTOM_DRINKS = 30

    data class Style(val iconKey: String, val colorHex: String)

    /** The icon and colour a new drink starts with, picked from its type. */
    fun style(type: String): Style = when (type) {
        "Water" -> Style("glass", "#5EC6EC")
        "Tea" -> Style("mug", "#88CA95")
        "Coffee" -> Style("mug", "#A88467")
        "Juice" -> Style("glass", "#F6B669")
        "Milk" -> Style("bottle", "#F0EDE6")
        "Soda" -> Style("cup", "#EE9CAF")
        else -> Style("bottle", "#BBA3E8")
    }

    /** Tidies a type name. Built-in names keep their spelling; "Custom" and blank mean "Other". */
    fun normalize(raw: String?): String {
        val c = raw.orEmpty().trim().replace(Regex("\\s+"), " ")
        if (c.isEmpty() || c.equals("Custom", ignoreCase = true)) return "Other"
        builtIn.firstOrNull { it.equals(c, ignoreCase = true) }?.let { return it }
        return c.replaceFirstChar { it.uppercase() }
    }

    fun label(category: String?): String = normalize(category)

    /** Built-in types, then the ones the user made, with "Other" last. */
    fun available(categories: Collection<String?>): List<String> {
        val custom = categories.map { normalize(it) }
            .filter { it !in builtIn }
            .distinctBy { it.lowercase() }
            .sortedBy { it.lowercase() }
        return builtIn.dropLast(1) + custom + "Other"
    }
}