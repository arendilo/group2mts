package com.example.group2mts.drink

import com.example.group2mts.data.Beverage
import java.io.Serializable

/** What the add/edit screen works on. */
data class BeverageDraft(
    val id: String? = null,
    var name: String = "",
    var iconKey: String = "bottle",
    var colorHex: String = "#BBA3E8",
    val isDefault: Boolean = false,
    var category: String = "Other"
) : Serializable {

    companion object {
        fun from(b: Beverage) = BeverageDraft(
            id = b.id,
            name = b.name,
            iconKey = BeverageIcons.resolve(b.iconKey, b.category).key,
            colorHex = b.colorHex,
            isDefault = b.isDefault,
            category = BeverageTypes.label(b.category)
        )
    }
}